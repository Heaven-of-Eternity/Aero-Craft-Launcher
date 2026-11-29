package com.mclauncher.download;

import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 通用多线程（分段）HTTP 下载器：
 * HEAD 探测 -> 切段 -> 每段 Range GET 写入同一个 .part -> 完成后改名。
 * 不支持 Range 时自动降级为单流。
 */
public final class HttpFileDownloader {

    public interface Listener {
        void onProgress(long received, long total, double bytesPerSecond);

        default void onMessage(String message) {
        }
    }

    private static final int MAX_RETRY = 3;

    private final URI uri;
    private final Path target;
    private final int threads;
    /** 全局限速（KB/s，0 = 不限速） */
    private final int limitKbps;
    /** CDN 通常要求带 UA，否则可能 403/400 */
    private final String userAgent;
    private final HttpClient client;
    private final AtomicLong received = new AtomicLong();
    /** 活动中的响应流：取消时直接关闭，否则线程会卡在 read() 上一直不退出 */
    private final java.util.List<InputStream> activeStreams =
            java.util.Collections.synchronizedList(new java.util.ArrayList<>());
    private volatile boolean cancelled;
    /** 限速用：已发送字节与起始时间 */
    private final AtomicLong throttledBytes = new AtomicLong();
    private volatile long throttleStart = System.currentTimeMillis();
    /** 期望的并发线程数：可在下载过程中调整（工作线程抢块模型） */
    private volatile int desiredThreads;
    private volatile long total = -1;

    private static final String DEFAULT_UA = "ACL/1.0.0 (Windows; +https://github.com)";

    public HttpFileDownloader(String url, Path target, int threads) {
        this(url, target, threads, 0, DEFAULT_UA);
    }

    public HttpFileDownloader(String url, Path target, int threads, int limitKbps) {
        this(url, target, threads, limitKbps, DEFAULT_UA);
    }

    public HttpFileDownloader(String url, Path target, int threads, int limitKbps,
                              String userAgent) {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("下载地址不能为空");
        }
        URI parsed = URI.create(url.trim());
        if (parsed.getScheme() == null || parsed.getHost() == null) {
            throw new IllegalArgumentException("下载地址需要是 http(s) 链接");
        }
        this.uri = parsed;
        this.target = target;
        this.threads = Math.max(1, Math.min(64, threads));
        this.limitKbps = Math.max(0, limitKbps);
        this.userAgent = userAgent == null || userAgent.isBlank() ? DEFAULT_UA : userAgent;
        // 强制 HTTP/1.1：HTTP/2 会在单连接上多路复用，很多 CDN 对同一连接限流，
        // 反而比"每段一条独立连接"慢得多（实测同一文件 2.7MB/s -> 两位数）
        this.client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    /** 中途调整线程数：不重排已下数据，只是改变抢块的并发数 */
    public void setThreads(int n) {
        desiredThreads = Math.max(1, Math.min(64, n));
    }

    public void cancel() {
        cancelled = true;
        // 关闭所有在途连接，让阻塞中的 read() 立刻抛异常退出
        synchronized (activeStreams) {
            for (InputStream in : activeStreams) {
                try {
                    in.close();
                } catch (Exception ignored) {   // 关闭流/写日志/future 汇总失败，无需处理
                }
            }
            activeStreams.clear();
        }
    }

    public long totalBytes() {
        return total;
    }

    /** 阻塞执行，直到完成、取消或抛异常 */
    public void run(Listener listener) throws Exception {
        // HEAD 与 Range 探测并行：原来串行要 2 秒左右，且小文件下载本身只要 1 秒
        boolean noRangeHost = uri.getHost() != null
                && uri.getHost().contains("forgecdn.net");
        // ForgeCDN 不支持 Range，HEAD 也要多花 1 秒：直接单流，长度从 GET 响应头取
        var headProbe = noRangeHost
                ? java.util.concurrent.CompletableFuture.completedFuture(-1L)
                : java.util.concurrent.CompletableFuture.supplyAsync(this::probeLength);
        var rangeProbe = threads > 1 && !noRangeHost
                ? java.util.concurrent.CompletableFuture.supplyAsync(this::probeAcceptsRanges)
                : java.util.concurrent.CompletableFuture.completedFuture(false);
        total = headProbe.get(30, java.util.concurrent.TimeUnit.SECONDS);
        boolean ranged = total > 0 && threads > 1
                && rangeProbe.get(30, java.util.concurrent.TimeUnit.SECONDS);
        // 每个线程/进程使用独立临时文件，避免多开或重复任务抢同一个 .part
        Path part = target.resolveSibling(target.getFileName() + ".part-"
                + ProcessHandle.current().pid() + "-"
                + Thread.currentThread().getId());
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        long[] lastBytes = {0};
        long[] lastTime = {System.currentTimeMillis()};
        try {
            if (ranged) {
                listener.onMessage("分段下载：" + threads + " 线程");
                try {
                    downloadSegmented(part, listener, lastBytes, lastTime);
                } catch (Exception segFailed) {
                    if (cancelled) {
                        throw segFailed;
                    }
                    com.mclauncher.AuditLog.write("mtdl",
                            "segmented failed, fallback single: " + segFailed.getMessage());
                    received.set(0);
                    Files.deleteIfExists(part);
                    Files.deleteIfExists(part.resolveSibling(part.getFileName() + ".meta"));
                    listener.onMessage("分段不受支持，改为单流下载");
                    downloadSingle(part, listener, lastBytes, lastTime);
                }
            } else {
                listener.onMessage(total > 0 ? "单流下载（服务端不支持分段）" : "单流下载（大小未知）");
                downloadSingle(part, listener, lastBytes, lastTime);
            }
            if (cancelled) {
                throw new IOException("已取消");
            }
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
            Files.deleteIfExists(part.resolveSibling(part.getFileName() + ".meta"));
            listener.onProgress(received.get(), total > 0 ? total : received.get(), 0);
        } finally {
            // 取消时保留 .part 与 .meta，下次运行可续传
        }
    }

    private HttpResponse<Void> head() throws Exception {
        return client.send(HttpRequest.newBuilder(uri)
                .header("User-Agent", userAgent)
                .method("HEAD", HttpRequest.BodyPublishers.noBody())
                .timeout(Duration.ofSeconds(20)).build(),
                HttpResponse.BodyHandlers.discarding());
    }

    /** 服务端忽略 Range（返回 200 全量）：直接放弃分段，避免各线程反复重试 */
    private static final class UnsupportedRangeException extends IOException {
        UnsupportedRangeException(String message) {
            super(message);
        }
    }

    private long probeLength() {
        try {
            return head().headers().firstValueAsLong("content-length").orElse(-1L);
        } catch (Exception e) {
            return -1;
        }
    }

    private boolean probeAcceptsRanges() {
        try {
            // 只看 accept-ranges 不可靠：ForgeCDN 会声明 bytes 但实际对 Range 返回 404，
            // 于是所有分块线程永远重试、进度一直是 0。必须以真实 206 响应为准。
            HttpResponse<InputStream> probe = client.send(HttpRequest.newBuilder(uri)
                    .header("User-Agent", userAgent)
                    .header("Range", "bytes=0-0")
                    .timeout(Duration.ofSeconds(20)).build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = probe.body()) {
                in.readAllBytes();
            }
            return probe.statusCode() == 206;
        } catch (Exception e) {
            return false;
        }
    }

    private void downloadSegmented(Path part, Listener listener,
                                   long[] lastBytes, long[] lastTime) throws Exception {
        long length = total;
        // 固定小分块 + 工作线程抢块：线程数可以在下载中途增减，
        // 只会改变"同时有几个线程在抢"，不会重排已下载的数据
        // 分块大小：大文件 4MB，小文件按线程数切细（否则 2MB 文件只有 1 块 = 单线程）
        long chunkSize = Math.min(4L * 1024 * 1024,
                Math.max(256L * 1024, length / Math.max(1, threads * 2)));
        int chunks = (int) Math.ceil((double) length / chunkSize);
        // 断点续传：读已完成块索引
        Path metaPath = part.resolveSibling(part.getFileName() + ".meta");
        java.util.Set<Integer> done = new java.util.HashSet<>();
        try {
            if (Files.isRegularFile(metaPath)) {
                var meta = com.google.gson.JsonParser.parseString(
                        Files.readString(metaPath)).getAsJsonObject();
                if (meta.has("total") && meta.get("total").getAsLong() == length
                        && meta.has("chunkSize") && meta.get("chunkSize").getAsLong() == chunkSize
                        && meta.has("url") && uri.toString().equals(meta.get("url").getAsString())) {
                    for (var e : meta.getAsJsonArray("done")) {
                        done.add(e.getAsInt());
                    }
                }
            }
        } catch (Exception ignored) {   // 关闭流/写日志/future 汇总失败，无需处理
        }
        if (!done.isEmpty()) {
            listener.onMessage("续传：已完成 " + done.size() + " / " + chunks + " 段");
        }
        received.set((long) done.size() * chunkSize);
        final java.util.Set<Integer> doneSet = java.util.Collections.synchronizedSet(done);
        final Object metaLock = new Object();
        try (RandomAccessFile raf = new RandomAccessFile(part.toFile(), "rw")) {
            raf.setLength(length);
        }
        listener.onProgress(0, length, 0);
        java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger();
        desiredThreads = Math.max(1, Math.min(threads, chunks));
        Thread reporter = startReporter(listener, length, lastBytes, lastTime);
        java.util.List<Thread> workers =
                java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        try {
            while (true) {
                synchronized (workers) {
                    workers.removeIf(t -> !t.isAlive());
                    while (workers.size() < desiredThreads && next.get() < chunks) {
                        Thread w = new Thread(() -> work(next, chunks, chunkSize, length, part),
                                "mtdl-seg");
                        w.setDaemon(true);
                        w.start();
                        workers.add(w);
                    }
                    if (next.get() >= chunks && workers.isEmpty()) {
                        break;
                    }
                }
                Thread.sleep(120);
            }
        } finally {
            reporter.interrupt();
        }
        if (received.get() != length) {
            throw new IOException("分片不完整：" + received.get() + " / " + length);
        }
    }

    /** 抢块循环：取下一个分块并下载，没有剩余块就退出 */
    private void work(java.util.concurrent.atomic.AtomicInteger next, int chunks,
                      long chunkSize, long length, Path part) {
        while (true) {
            if (cancelled) {
                return;
            }
            int index = next.getAndIncrement();
            if (index >= chunks) {
                return;
            }
            long start = index * chunkSize;
            long end = Math.min(length - 1, start + chunkSize - 1);
            try {
                downloadRange(start, end, part);
            } catch (IOException e) {
                if (!cancelled) {
                    com.mclauncher.AuditLog.write("mtdl",
                            "chunk " + index + " failed: " + e.getMessage());
                }
                // 把块还回去，让其它线程重试
                next.decrementAndGet();
                return;
            }
        }
    }

    private void downloadRange(long start, long end, Path part) throws IOException {
        long pos = start;
        int attempt = 0;
        while (pos <= end) {
            if (cancelled) {
                throw new IOException("已取消");
            }
            try {
                HttpResponse<InputStream> resp = client.send(HttpRequest.newBuilder(uri)
                        .header("User-Agent", userAgent)
                        .header("Range", "bytes=" + pos + "-" + end)
                        .timeout(Duration.ofMinutes(30)).build(),
                        HttpResponse.BodyHandlers.ofInputStream());
                if (resp.statusCode() == 200) {
                    throw new UnsupportedRangeException("服务器忽略了 Range");
                }
                if (resp.statusCode() != 206) {
                    throw new IOException("HTTP " + resp.statusCode());
                }
                try (RandomAccessFile raf = new RandomAccessFile(part.toFile(), "rw");
                     InputStream in = resp.body()) {
                    activeStreams.add(in);
                    raf.seek(pos);
                    byte[] buf = new byte[256 * 1024];
                    int read;
                    while (pos <= end && (read = in.read(buf)) > 0) {
                        if (cancelled) {
                            throw new IOException("已取消");
                        }
                        int writable = (int) Math.min(read, end - pos + 1);
                        raf.write(buf, 0, writable);
                        pos += writable;
                        received.addAndGet(writable);
                        throttle(writable);
                    }
                } finally {
                    activeStreams.removeIf(x -> true);
                }
                attempt = 0;
            } catch (java.io.IOException e) {
                if (cancelled || ++attempt > MAX_RETRY) {
                    throw e;
                }
                try {
                    Thread.sleep(500L * attempt);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new IOException("中断", ie);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("中断", e);
            }
        }
    }

    private void downloadSingle(Path part, Listener listener,
                                long[] lastBytes, long[] lastTime) throws Exception {
        HttpResponse<InputStream> resp = client.send(HttpRequest.newBuilder(uri)
                .header("User-Agent", userAgent)
                .timeout(Duration.ofMinutes(30)).build(),
                HttpResponse.BodyHandlers.ofInputStream());
        if (resp.statusCode() >= 400) {
            throw new IOException("HTTP " + resp.statusCode());
        }
        long length = total > 0 ? total
                : resp.headers().firstValueAsLong("content-length").orElse(-1L);
        total = length;
        Thread reporter = startReporter(listener, length, lastBytes, lastTime);
        try (InputStream in = resp.body();
             java.io.OutputStream out = Files.newOutputStream(part)) {
            activeStreams.add(in);
            byte[] buf = new byte[256 * 1024];
            int read;
            while ((read = in.read(buf)) > 0) {
                if (cancelled) {
                    throw new IOException("已取消");
                }
                out.write(buf, 0, read);
                received.addAndGet(read);
            }
        } finally {
            reporter.interrupt();
        }
    }

    /** 每 400ms 汇报一次进度与瞬时速度 */
    /** 限速：按已发送字节数计算应耗时，超出则 sleep（多线程共享一个预算） */
    private void throttle(long bytes) {
        if (limitKbps <= 0) {
            return;
        }
        long sent = throttledBytes.addAndGet(bytes);
        long expectedMs = sent * 1000L / (limitKbps * 1024L);
        long actualMs = System.currentTimeMillis() - throttleStart;
        long sleep = expectedMs - actualMs;
        if (sleep > 5) {
            try {
                Thread.sleep(Math.min(sleep, 200));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private Thread startReporter(Listener listener, long length,
                                 long[] lastBytes, long[] lastTime) {
        Thread t = new Thread(() -> {
            try {
                // 速度做指数平滑：单次 400ms 采样受分片调度影响，抖动会非常大
                double smoothed = -1;
                while (!Thread.currentThread().isInterrupted()) {
                    Thread.sleep(500);
                    long now = System.currentTimeMillis();
                    long bytes = received.get();
                    double seconds = Math.max(0.001, (now - lastTime[0]) / 1000.0);
                    double instant = (bytes - lastBytes[0]) / seconds;
                    lastBytes[0] = bytes;
                    lastTime[0] = now;
                    if (smoothed < 0) {
                        smoothed = instant;
                    } else {
                        smoothed = smoothed * 0.75 + instant * 0.25;
                    }
                    listener.onProgress(bytes, length > 0 ? length : -1, smoothed);
                }
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }, "mtdl-report");
        t.setDaemon(true);
        t.start();
        return t;
    }
}
