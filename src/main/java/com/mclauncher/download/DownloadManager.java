package com.mclauncher.download;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mclauncher.version.RuleEvaluator;
import com.mclauncher.version.VersionChain;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 下载模块（借鉴 PCL 的多源下载与任务编排策略）。
 * <ul>
 *   <li>2.1 多源候选：每个文件生成「官方 + BMCLAPI」URL 候选列表，顺序尝试失败换源；</li>
 *   <li>2.3 任务编排：安装流程按权重分阶段（清单→详情→client→libraries→索引→assets），
 *       权重归一化进度、支持取消与单项重试；</li>
 *   <li>2.4 文件预检：下载前比对本地 size/sha1 命中即跳过；版本清单 JSON 本地缓存 + 强制刷新。</li>
 * </ul>
 */
public class DownloadManager {

    public enum Mirror {
        MOJANG("Mojang 官方"),
        BMCLAPI("BMCLAPI 镜像");

        private final String label;

        Mirror(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public static final String MOJANG_MANIFEST_URL =
            "https://launchermeta.mojang.com/mc/game/version_manifest.json";
    public static final String BMCLAPI_MANIFEST_URL =
            "https://bmclapi2.bangbang93.com/mc/game/version_manifest.json";
    public static final String BMCLAPI_BASE = "https://bmclapi2.bangbang93.com";
    public static final String MOJANG_ASSETS_BASE = "https://resources.download.minecraft.net/";
    public static final String BMCLAPI_ASSETS_BASE = "https://bmclapi2.bangbang93.com/assets/";
    /** 备用镜像：MCBBS 源（部分网络下比 BMCLAPI 更快） */
    public static final String MCBBS_BASE = "https://download.mcbbs.net";
    public static final String MCBBS_ASSETS_BASE = "https://download.mcbbs.net/assets/";

    /** 版本清单本地缓存有效期（3.3 过期刷新） */
    private static final Duration MANIFEST_TTL = Duration.ofHours(6);

    /** 2.2 Range 分段续传：超过该大小走 4 段并发下载 */
    private static final long RESUME_THRESHOLD = 256L * 1024;
    /** 2.2 分段数 */
    /** 大文件并发分段数：8 段比 4 段更容易跑满带宽 */
    private static final int RESUME_SEGMENTS = 16;
    /** 2.2 单段下载超时（大文件分段需更长超时） */
    private static final Duration SEGMENT_TIMEOUT = Duration.ofMinutes(5);

    /** 待下载文件描述：多源候选 URL 列表 + 预检信息 */
    public record DownloadFile(List<String> candidates, Path target,
                               String sha1, long size) {
        public String url() {
            return candidates.get(0);
        }
    }

    /** 下载进度回调（percent 0-100） */
    public interface ProgressListener {
        void onProgress(String message, int percent);
    }

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            // 用 HTTP/1.1：JDK 的 HTTP/2 在部分镜像上会挂起且请求超时不生效
            .version(HttpClient.Version.HTTP_1_1)
            .build();

    /** 版本列表来源：auto（BMCLAPI 优先）/ mojang / bmclapi */
    private static volatile String versionListSource = "auto";

    public static void setVersionListSource(String source) {
        if (source != null && !source.isBlank()) {
            versionListSource = source;
        }
    }

    /** 设置在启动时指定的默认镜像；新建实例沿用该值 */
    private static volatile Mirror configuredDefault = Mirror.BMCLAPI;

    /** 仅用于自检：读取当前默认镜像 */
    public static Mirror defaultMirrorForTest() {
        return configuredDefault;
    }

    /** 仅用于自检：读取当前默认线程数 */
    public static int defaultThreadsForTest() {
        return configuredThreads;
    }

    public static void setDefaultMirror(Mirror mirror) {
        if (mirror != null) {
            configuredDefault = mirror;
        }
    }

    // 默认镜像优先，失败自动回落官方（候选列表顺序由 mirror 决定）
    private volatile Mirror mirror = configuredDefault;
    private volatile int threads = configuredThreads;
    /** 版本清单缓存目录（默认当前工作目录下 launcher-cache，可由 UI 重设到游戏目录） */
    private volatile Path cacheDir = Path.of("launcher-cache");

    /** 取消标记（2.3 支持取消） */
    private volatile boolean cancelRequested = false;

    /** 当前任务：Task.cancel() 后，下载循环在下一个检查点退出 */
    private volatile com.mclauncher.core.Task activeTask;

    /** 配置镜像源与线程数（UI 设置页/下载页调用） */
    private static volatile int configuredThreads = 48;

    /** 由设置页在启动时指定默认线程数 */
    public static void configureThreads(int threads) {
        configuredThreads = Math.max(1, Math.min(64, threads));
    }

    public void configure(Mirror mirror, int threads) {
        this.mirror = mirror == null ? Mirror.MOJANG : mirror;
        this.threads = Math.max(1, Math.min(32, threads));
    }

    public void setCacheDir(Path dir) {
        this.cacheDir = dir == null ? Path.of("launcher-cache") : dir;
    }

    public Mirror getMirror() {
        return mirror;
    }

    /** 请求取消当前安装任务（幂等） */
    public void requestCancel() {
        cancelRequested = true;
    }

    /** 新一轮任务前重置取消标记 */
    public void resetCancel() {
        cancelRequested = false;
    }

    public boolean isCancelRequested() {
        return cancelRequested;
    }

    /* ---------------- 2.1 多源候选 URL ---------------- */

    /** 版本清单候选：按「版本列表来源」决定顺序，始终保留另一源作为回退 */
    public List<String> manifestCandidates() {
        // 官方优先：BMCLAPI 的清单地址会 302 到 openbmclapi 节点，该节点在本机 TLS 不可用，
        // 请求会一直挂住，表现为"正在获取版本清单..."永远不动。
        return switch (versionListSource) {
            case "bmclapi" -> both(BMCLAPI_MANIFEST_URL, MOJANG_MANIFEST_URL);
            default -> both(MOJANG_MANIFEST_URL, BMCLAPI_MANIFEST_URL);
        };
    }

    /** 版本 json 双源候选 */
    public List<String> versionJsonCandidates(String versionId, String mojangUrl) {
        // 官方 piston-meta 优先：BMCLAPI 的 /version/<id>/json 会 302 到 openbmclapi 节点，
        // 该节点在本机 TLS 不可用，请求会挂住；官方地址实测 200/0.4s。
        String official = mojangUrl;
        String mirrorUrl = BMCLAPI_BASE + "/version/" + versionId + "/json";
        List<String> out = new ArrayList<>();
        out.add(official);
        if (!mirrorUrl.equals(official)) {
            out.add(mirrorUrl);
        }
        return out;
    }

    /** 客户端 jar 双源候选 */
    public List<String> clientJarCandidates(String versionId, String mojangUrl) {
        // 大文件（客户端 jar）BMCLAPI 明显更快；官方仅是兜底
        String current = BMCLAPI_BASE + "/version/" + versionId + "/client";
        String other = mirror == Mirror.BMCLAPI
                ? mojangUrl : BMCLAPI_BASE + "/version/" + versionId + "/client";
        return both(current, other);
    }

    /** library 双源候选（从官方 URL 推导 BMCLAPI 路径） */
    public List<String> libraryCandidates(String mojangUrl) {
        String bmclapi = bmclapiLibraryUrl(mojangUrl);
        return both(mirror == Mirror.BMCLAPI ? bmclapi : mojangUrl,
                mirror == Mirror.BMCLAPI ? mojangUrl : bmclapi);
    }

    /** assets 索引双源候选 */
    public List<String> assetIndexCandidates(String indexId, String mojangUrl) {
        String current = mirror == Mirror.BMCLAPI
                ? BMCLAPI_BASE + "/assets/" + indexId : mojangUrl;
        String other = mirror == Mirror.BMCLAPI
                ? mojangUrl : BMCLAPI_BASE + "/assets/" + indexId;
        return both(current, other);
    }

    /** assets 对象双源候选（按 hash 分片） */
    public List<String> assetObjectCandidates(String hash) {
        String path = hash.substring(0, 2) + "/" + hash;
        // 按镜像设置排序：国内默认 BMCLAPI 优先，官方源放最后兜底
        if (mirror == Mirror.BMCLAPI) {
            return List.of(BMCLAPI_ASSETS_BASE + path,
                    MCBBS_ASSETS_BASE + path,
                    MOJANG_ASSETS_BASE + path);
        }
        return List.of(MOJANG_ASSETS_BASE + path,
                BMCLAPI_ASSETS_BASE + path,
                MCBBS_ASSETS_BASE + path);
    }

    private String bmclapiLibraryUrl(String mojangUrl) {
        int idx = mojangUrl.indexOf("/libraries/");
        return idx >= 0 ? BMCLAPI_BASE + mojangUrl.substring(idx) : mojangUrl;
    }

    private static List<String> both(String a, String b) {
        return a.equals(b) ? List.of(a) : List.of(a, b);
    }

    /* ---------------- 基础请求 ---------------- */

    /**
     * 获取版本清单（2.4/3.3：本地 JSON 缓存 + 过期刷新；网络失败回退旧缓存）。
     *
     * @param forceRefresh true=强制刷新并写缓存；false=缓存未过期时直接读取
     */
    public JsonObject fetchVersionManifest(boolean forceRefresh) throws IOException {
        Path cache = cacheDir.resolve("version_manifest.json");
        if (!forceRefresh && isValidManifestCache(cache)) {
            return readManifestCache(cache);
        }
        IOException last = null;
        for (String url : manifestCandidates()) {
            try {
                JsonObject manifest = fetchJson(url);
                writeManifestCache(cache, manifest);
                return manifest;
            } catch (IOException e) {
                last = e;
            }
        }
        // 双源均失败：回退旧缓存（即使过期）
        if (Files.isRegularFile(cache)) {
            return readManifestCache(cache);
        }
        throw last != null ? last : new IOException("版本清单获取失败（官方与 BMCLAPI 均不可达）");
    }

    public JsonObject fetchJson(String url) throws IOException {
        traceNet("GET " + url);
        try {
            HttpResponse<String> resp = httpClient.send(
                    HttpRequest.newBuilder(URI.create(url))
                            .timeout(Duration.ofSeconds(15))
                            .GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() / 100 != 2) {
                throw new IOException("HTTP " + resp.statusCode() + " (" + url + ")");
            }
            String body = resp.body();
            SpeedMeter.addBytes(body == null ? 0 : body.getBytes(StandardCharsets.UTF_8).length);
            return JsonParser.parseString(body).getAsJsonObject();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("下载被中断", e);
        } catch (java.net.http.HttpTimeoutException e) {
            throw new IOException("请求超时（15s）：" + url, e);
        }
    }

    private static void traceNet(String line) {
        try {
            java.nio.file.Files.writeString(
                    com.mclauncher.CachePaths.root().resolve("net.log"),
                    System.currentTimeMillis() + " " + line + System.lineSeparator(),
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
        } catch (Exception ignored) {   // 关闭流/写日志/future 汇总失败，无需处理
        }
    }

    private boolean isValidManifestCache(Path cache) {
        if (!Files.isRegularFile(cache)) {
            return false;
        }
        try {
            Instant modified = Files.getLastModifiedTime(cache).toInstant();
            return modified.isAfter(Instant.now().minus(MANIFEST_TTL));
        } catch (IOException e) {
            return false;
        }
    }

    private JsonObject readManifestCache(Path cache) throws IOException {
        return JsonParser.parseString(Files.readString(cache, StandardCharsets.UTF_8))
                .getAsJsonObject();
    }

    private void writeManifestCache(Path cache, JsonObject manifest) throws IOException {
        Files.createDirectories(cacheDir);
        Files.writeString(cache, manifest.toString(), StandardCharsets.UTF_8);
    }

    /* ---------------- 2.4 下载 + 预检 ---------------- */

    /** 单源下载（兼容旧调用） */
    public void downloadFile(String url, Path target) throws IOException {
        downloadFile(List.of(url), target, null, 0);
    }

    /**
     * 多源候选顺序下载 + 预检跳过 + 校验失败换源。
     * 本地文件 size/sha1 全部命中时直接跳过；下载后再次校验，不通过则删除并尝试下一候选。
     */
    public void downloadFile(List<String> candidates, Path target,
                             String expectedSha1, long expectedSize) throws IOException {
        if (fileMatches(target, expectedSha1, expectedSize)) {
            return;
        }
        // 多源容错：大文件按实测延迟排序；小文件复用主机缓存，避免每个资源都发 HEAD 探测
        candidates = expectedSize > 0 && expectedSize < 1_048_576
                ? SourceHealth.orderForSmallFile(candidates)
                : SourceHealth.order(candidates);
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        IOException last = null;
        for (String url : candidates) {
            try {
                if (expectedSize > RESUME_THRESHOLD) {
                    // 2.2 大文件：Range 4 段并发 + .part 断点续传，失败自动回退单线程
                    downloadResumable(url, target, expectedSha1, expectedSize);
                } else {
                    downloadOnce(url, target);
                }
                if (fileMatches(target, expectedSha1, expectedSize)) {
                    return;
                }
                Files.deleteIfExists(target);
                last = new IOException("校验失败（sha1/size 不匹配）: " + url);
            } catch (IOException e) {
                last = e;
                Files.deleteIfExists(target);
            }
        }
        throw last != null ? last : new IOException("全部候选源下载失败: " + target);
    }

    private void downloadOnce(String url, Path target) throws IOException {
        java.net.HttpURLConnection conn = null;
        try {
            conn = (java.net.HttpURLConnection) java.net.URI.create(url).toURL().openConnection();
            conn.setConnectTimeout(8_000);
            // socket 读超时：服务端卡住不返回 body 时不会再无限等待
            conn.setReadTimeout(15_000);
            conn.setRequestProperty("User-Agent",
                    com.mclauncher.AppInfo.SHORT + "/" + com.mclauncher.AppInfo.VERSION);
            int code = conn.getResponseCode();
            if (code / 100 != 2) {
                throw new IOException("HTTP " + code + " (" + url + ")");
            }
            try (java.io.InputStream in = conn.getInputStream();
                 java.io.OutputStream out = java.nio.file.Files.newOutputStream(target)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    SpeedMeter.addBytes(n);
                    if (cancelRequested
                            || (activeTask != null && activeTask.isCancelled())) {
                        throw new IOException("已取消");
                    }
                }
            }
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /**
     * 2.2 Range 分段下载 + 断点续传：大文件按 4 段并发请求（bytes=start-end），
     * 各段写入同一 .part 文件对应偏移；续传时基于 .part 已有字节数继续分段。
     * 任一段失败 / 服务器不支持 Range（非 206）/ 校验失败时删除 .part 并回退单线程整文件下载。
     */
    private void downloadResumable(String url, Path target,
                                   String sha1, long size) throws IOException {
        Path part = target.resolveSibling(target.getFileName() + ".part-"
                + ProcessHandle.current().pid() + "-"
                + Thread.currentThread().getId());
        try {
            long existing = 0;
            if (Files.isRegularFile(part)) {
                existing = Files.size(part);
            }
            if (existing >= size) {
                existing = 0;
            }
            if (existing == 0) {
                Files.deleteIfExists(part);
                // 预分配目标长度，保证并发分段写入互不越界
                try (java.nio.channels.FileChannel ch = java.nio.channels.FileChannel.open(
                        part, java.nio.file.StandardOpenOption.CREATE,
                        java.nio.file.StandardOpenOption.WRITE)) {
                    ch.truncate(size);
                }
            }

            long remaining = size - existing;
            long segLen = Math.max(1, (remaining + RESUME_SEGMENTS - 1) / RESUME_SEGMENTS);
            ExecutorService pool = Executors.newFixedThreadPool(
                    Math.min(RESUME_SEGMENTS, Math.max(2, threads)));
            List<Future<Boolean>> futures = new ArrayList<>();
            try {
                for (int i = 0; i < RESUME_SEGMENTS; i++) {
                    long start = existing + i * segLen;
                    long end = Math.min(size - 1, start + segLen - 1);
                    if (start > end) {
                        continue;
                    }
                    final long s = start;
                    final long e = end;
                    futures.add(pool.submit(() -> downloadRange(url, part, s, e)));
                }
                for (Future<Boolean> f : futures) {
                    if (!f.get()) {
                        throw new IOException("分段下载失败（服务器可能不支持 Range）");
                    }
                }
            } finally {
                pool.shutdown();
            }

            if (!fileMatches(part, sha1, size)) {
                throw new IOException("分段下载校验失败");
            }
            Files.move(part, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception ex) {
            Files.deleteIfExists(part);
            // 失败回退：单线程整文件下载（不删已校验目标）
            downloadOnce(url, target);
            if (!fileMatches(target, sha1, size)) {
                Files.deleteIfExists(target);
                throw new IOException("分段下载回退单线程后仍校验失败: " + url, ex);
            }
        }
    }

    /** 下载单个 Range 分段到 .part 文件的指定偏移；成功返回 true */
    private boolean downloadRange(String url, Path part, long start, long end) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .header("Range", "bytes=" + start + "-" + end)
                    .timeout(SEGMENT_TIMEOUT)
                    .GET()
                    .build();
            HttpResponse<InputStream> resp = httpClient.send(req,
                    HttpResponse.BodyHandlers.ofInputStream());
            int code = resp.statusCode();
            // 服务器返回 200（忽略 Range）时不能多段写同一文件，判定失败走回退
            if (code != 206) {
                return false;
            }
            long expected = end - start + 1;
            try (InputStream in = resp.body();
                 java.io.RandomAccessFile raf = new java.io.RandomAccessFile(part.toFile(), "rw")) {
                raf.seek(start);
                byte[] buf = new byte[16384];
                int n;
                long total = 0;
                while ((n = in.read(buf)) > 0) {
                    raf.write(buf, 0, n);
                    SpeedMeter.addBytes(n);
                    total += n;
                    if (total > expected || cancelRequested
                            || (activeTask != null && activeTask.isCancelled())) {
                        return false;
                    }
                }
                return total == expected;
            }
        } catch (Exception e) {
            return false;
        }
    }

    /** 2.4 文件预检：本地文件是否满足 size + sha1（任一校验条件为空时放宽） */
    static boolean fileMatches(Path target, String expectedSha1, long expectedSize) {
        if (!Files.isRegularFile(target)) {
            return false;
        }
        try {
            if (expectedSize > 0 && Files.size(target) != expectedSize) {
                return false;
            }
            if (expectedSha1 != null && !expectedSha1.isBlank()) {
                return sha1(target).equalsIgnoreCase(expectedSha1);
            }
            return Files.size(target) > 0;
        } catch (Exception e) {
            return false;
        }
    }

    /** 计算文件 SHA-1 */
    private static String sha1(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-1");
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                digest.update(buf, 0, n);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : digest.digest()) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    /* ---------------- 2.3 多线程批量下载（权重进度 + 取消 + 单项重试） ---------------- */

    /**
     * 多线程批量下载。失败文件会在结束后整体重试一轮（2.3 单项重试）；
     * 仍有失败或收到取消请求时抛出 IOException。
     */
    /** 统一任务入口：进度与取消都走 {@link com.mclauncher.core.Task} */
    public void downloadAll(List<DownloadFile> files, com.mclauncher.core.Task task)
            throws IOException {
        if (files.isEmpty()) {
            return;
        }
        activeTask = task;
        SpeedMeter.reset();
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        AtomicInteger done = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        List<DownloadFile> failed = new ArrayList<>();
        try {
            for (DownloadFile f : files) {
                if (task != null && task.isCancelled()) {
                    break;
                }
                futures.add(pool.submit(() -> {
                    try {
                        downloadFile(f.candidates(), f.target(), f.sha1(), f.size());
                    } catch (Exception ex) {
                        synchronized (failed) {
                            failed.add(f);
                        }
                        if (failed.size() <= 50) {
                            com.mclauncher.AuditLog.write("download", "failed "
                                    + f.target().getFileName() + " <- "
                                    + (f.candidates().isEmpty() ? "?" : f.candidates().get(0))
                                    + " : " + ex);
                        }
                    }
                    int d = done.incrementAndGet();
                    if (task != null) {
                        task.advance(1);
                        task.setMessage(task.title() + " " + d + "/" + files.size());
                    }
                }));
            }
            for (Future<?> f : futures) {
                try {
                    f.get();
                } catch (Exception ignored) {   // 关闭流/写日志/future 汇总失败，无需处理
                }
            }
        } finally {
            pool.shutdown();
            activeTask = null;
        }
        if (task != null && task.isCancelled()) {
            throw new IOException("任务已取消：" + task.title());
        }
        if (!failed.isEmpty()) {
            throw new IOException("仍有 " + failed.size() + " 个文件下载失败");
        }
    }

    public void downloadAll(List<DownloadFile> files, ProgressListener listener, String label)
            throws IOException {
        downloadAll(files, listener, label, threads);
    }

    public void downloadAll(List<DownloadFile> files, ProgressListener listener, String label,
                            int threadCount) throws IOException {
        if (files.isEmpty()) {
            listener.onProgress(label + "：无待下载文件", 100);
            return;
        }
        SpeedMeter.reset();
        ExecutorService pool = Executors.newFixedThreadPool(
                Math.max(1, Math.min(32, threadCount)));
        AtomicInteger done = new AtomicInteger();
        AtomicInteger ok = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        List<DownloadFile> failed = new ArrayList<>();
        try {
            for (DownloadFile f : files) {
                if (cancelRequested) {
                    break;
                }
                futures.add(pool.submit(() -> {
                    boolean success = false;
                    try {
                        downloadFile(f.candidates(), f.target(), f.sha1(), f.size());
                        success = true;
                    } catch (Exception ex) {
                        synchronized (failed) {
                            failed.add(f);
                        }
                        if (failed.size() <= 50) {
                            com.mclauncher.AuditLog.write("download", "failed "
                                    + f.target().getFileName() + " <- "
                                    + (f.candidates().isEmpty() ? "?" : f.candidates().get(0))
                                    + " : " + ex);
                        }
                    }
                    int d = done.incrementAndGet();
                    int successCount = success ? ok.incrementAndGet() : ok.get();
                    listener.onProgress(label + " 下载进度 " + d + "/" + files.size()
                            + (failed.size() > 0 ? "（待重试 " + failed.size() + "）" : ""),
                            files.size() > 0 ? successCount * 100 / files.size() : 100);
                }));
            }
            for (Future<?> f : futures) {
                try {
                    f.get();
                } catch (Exception ignored) {   // 关闭流/写日志/future 汇总失败，无需处理
                }
            }
        } finally {
            pool.shutdown();
        }

        if (cancelRequested) {
            throw new IOException(label + " 已取消");
        }

        // 失败文件并行重试（最多 3 轮，4 线程），避免逐个重试看起来一直卡住
        for (int round = 1; round <= 3 && !failed.isEmpty(); round++) {
            final int roundNo = round;
            List<DownloadFile> batch = new ArrayList<>(failed);
            failed.clear();
            java.util.concurrent.atomic.AtomicInteger idx = new java.util.concurrent.atomic.AtomicInteger();
            ExecutorService retryPool = Executors.newFixedThreadPool(
                    Math.max(1, Math.min(4, batch.size())));
            List<Future<?>> retryFutures = new ArrayList<>();
            for (DownloadFile f : batch) {
                retryFutures.add(retryPool.submit(() -> {
                    int i = idx.incrementAndGet();
                    listener.onProgress(label + " 重试第 " + roundNo + "/3 轮 " + i + "/" + batch.size(),
                            files.size() > 0
                                    ? Math.max(0, (files.size() - failed.size() - batch.size())
                                            * 100 / files.size())
                                    : 100);
                    try {
                        downloadFile(f.candidates(), f.target(), f.sha1(), f.size());
                    } catch (Exception ex) {
                        synchronized (failed) {
                            failed.add(f);
                        }
                    }
                }));
            }
            for (Future<?> f : retryFutures) {
                try {
                    f.get();
                } catch (Exception ignored) {
                }
            }
            retryPool.shutdown();
            if (cancelRequested) {
                throw new IOException(label + " 已取消");
            }
        }

        if (!failed.isEmpty()) {
            listener.onProgress(label + " 完成：成功 "
                    + (files.size() - failed.size()) + " / 失败 "
                    + failed.size(), 100);
            throw new IOException(label + " 仍有 " + failed.size() + " 个文件下载失败");
        }
        listener.onProgress(label + " 完成", 100);
    }

    /* ---------------- 2.3 完整游戏安装（权重分阶段编排） ---------------- */

    /** 阶段权重：清单5 / 详情5 / client15 / libraries30 / 索引10 / assets35 = 100 */
    private static final int[] STAGE_WEIGHTS = {5, 5, 15, 30, 10, 35};

    /**
     * 下载并安装一个完整版本。任务组合：获取清单→获取详情→下载 client→下载 libraries
     * →下载资源索引→下载资源对象；子任务按权重归一化进度，支持取消与单项重试。
     */
    public void installVersion(String versionId, Path gameDir, ProgressListener listener)
            throws IOException {
        installVersion(versionId, gameDir, listener, false);
    }

    public void installVersion(String versionId, Path gameDir,
                               ProgressListener listener, boolean forceRefresh)
            throws IOException {
        resetCancel();
        RuleEvaluator.OsInfo os = RuleEvaluator.OsInfo.current();
        int stageIndex = 0;

        // 阶段1：版本清单（权重5）
        checkCancel();
        listener.onProgress("获取版本清单...", 0);
        JsonObject manifest = fetchVersionManifest(forceRefresh);
        stageIndex = advance(listener, stageIndex, "版本清单");

        String manifestVersionUrl = null;
        for (JsonElement e : manifest.getAsJsonArray("versions")) {
            JsonObject o = e.getAsJsonObject();
            if (versionId.equals(o.get("id").getAsString())) {
                manifestVersionUrl = o.get("url").getAsString();
                break;
            }
        }
        if (manifestVersionUrl == null) {
            throw new IOException("远程清单中不存在版本 " + versionId);
        }

        // 阶段2：版本详情 + 继承链合并（权重5）
        checkCancel();
        listener.onProgress("获取版本详情...", 5);
        JsonObject root = fetchJsonFirst(versionJsonCandidates(versionId, manifestVersionUrl));
        root = VersionChain.resolve(root, this::fetchParentJson);
        stageIndex = advance(listener, stageIndex, "版本详情");

        Path versionDir = gameDir.resolve("versions").resolve(versionId);
        Files.createDirectories(versionDir);
        Files.writeString(versionDir.resolve(versionId + ".json"),
                root.toString(), StandardCharsets.UTF_8);

        // 阶段3：客户端 jar（权重15）
        checkCancel();
        JsonObject client = root.getAsJsonObject("downloads")
                .getAsJsonObject("client");
        String clientUrl = client.get("url").getAsString();
        String clientSha1 = client.has("sha1") ? client.get("sha1").getAsString() : "";
        long clientSize = client.has("size") ? client.get("size").getAsLong() : 0;
        Path clientJar = versionDir.resolve(versionId + ".jar");
        // 加载器 / 整合包实例：父版本 jar 已存在时直接复用，不再重复下载 30–40MB
        String parentJarId = null;
        try {
            JsonObject raw = fetchJsonFirst(versionJsonCandidates(versionId, manifestVersionUrl));
            if (raw.has("inheritsFrom")) {
                parentJarId = raw.get("inheritsFrom").getAsString();
            }
        } catch (Exception ignored) {   // 关闭流/写日志/future 汇总失败，无需处理
        }
        if (parentJarId != null
                && Files.isRegularFile(gameDir.resolve("versions").resolve(parentJarId)
                        .resolve(parentJarId + ".jar"))) {
            listener.onProgress("复用已安装的原版客户端 jar（" + parentJarId + "）", 10);
        } else {
            listener.onProgress("下载客户端 jar ...", 10);
            downloadFile(clientJarCandidates(versionId, clientUrl), clientJar,
                    clientSha1, clientSize);
        }
        stageIndex = advance(listener, stageIndex, "客户端 jar");

        // 阶段4：libraries（权重30，rules 已过滤 + 预检跳过）
        checkCancel();
        List<DownloadFile> libs = parseLibraries(root, gameDir, os);
        listener.onProgress("下载 libraries（" + libs.size() + " 个，"
                + threads + " 线程）...", 20);
        downloadAll(libs, stageListener(listener, 20, 30), "libraries");
        stageIndex = advance(listener, stageIndex, "libraries");

        // 阶段5：assets 索引（权重10）
        checkCancel();
        JsonObject ai = root.getAsJsonObject("assetIndex");
        String indexId = ai.get("id").getAsString();
        String indexSha1 = ai.has("sha1") ? ai.get("sha1").getAsString() : "";
        long indexSize = ai.has("size") ? ai.get("size").getAsLong() : 0;
        Path indexFile = gameDir.resolve("assets").resolve("indexes")
                .resolve(indexId + ".json");
        listener.onProgress("下载 assets 索引 " + indexId + " ...", 50);
        downloadFile(assetIndexCandidates(indexId, ai.get("url").getAsString()),
                indexFile, indexSha1, indexSize);
        stageIndex = advance(listener, stageIndex, "assets 索引");

        // 阶段6：assets 对象（权重35，多线程 + 预检跳过）
        checkCancel();
        JsonObject index = JsonParser.parseString(
                Files.readString(indexFile, StandardCharsets.UTF_8)).getAsJsonObject();
        List<DownloadFile> assets = dedupe(parseAssets(index, gameDir));
        listener.onProgress("下载 assets（" + assets.size() + " 个，"
                + threads + " 线程）...", 60);
        downloadAll(assets, stageListener(listener, 60, 35), "assets",
                Math.min(32, Math.max(16, threads)));
        stageIndex = advance(listener, stageIndex, "assets");

        com.mclauncher.version.IntegrityCheck.record(versionDir, versionId);
        listener.onProgress("版本 " + versionId + " 安装完成", 100);
    }

    /** 同一目标路径只保留一份，避免重复 hash 抢同一个 .part */
    private static List<DownloadFile> dedupe(List<DownloadFile> files) {
        java.util.LinkedHashMap<Path, DownloadFile> unique = new java.util.LinkedHashMap<>();
        for (DownloadFile f : files) {
            unique.putIfAbsent(f.target().toAbsolutePath().normalize(), f);
        }
        return new java.util.ArrayList<>(unique.values());
    }

    /** 版本 json 双源候选顺序尝试获取（2.1 失败切换） */
    public JsonObject fetchVersionJson(String versionId) throws IOException {
        String mojangUrl = null;
        try {
            JsonObject manifest = fetchVersionManifest(false);
            for (JsonElement e : manifest.getAsJsonArray("versions")) {
                JsonObject o = e.getAsJsonObject();
                if (versionId.equals(o.get("id").getAsString())) {
                    mojangUrl = o.get("url").getAsString();
                    break;
                }
            }
        } catch (IOException ignored) {
        }
        List<String> candidates = mojangUrl == null
                ? List.of(BMCLAPI_BASE + "/version/" + versionId + "/json")
                : both(BMCLAPI_BASE + "/version/" + versionId + "/json", mojangUrl);
        return fetchJsonFirst(candidates);
    }

    /** 继承链父版本 json 获取（复用双源版本 json 获取） */
    private JsonObject fetchParentJson(String parentId) throws IOException {
        return fetchVersionJson(parentId);
    }

    /** 多候选顺序尝试，全部失败抛出最后一个异常 */
    private JsonObject fetchJsonFirst(List<String> candidates) throws IOException {
        IOException last = null;
        for (String url : candidates) {
            try {
                return fetchJson(url);
            } catch (IOException e) {
                last = e;
            }
        }
        throw last != null ? last : new IOException("所有候选源获取失败");
    }

    private void checkCancel() throws IOException {
        if (cancelRequested) {
            throw new IOException("任务已取消");
        }
    }

    private static int advance(ProgressListener listener, int stageIndex, String name) {
        int newIndex = stageIndex + 1;
        int percent = sumWeights(newIndex);
        listener.onProgress(name + " 完成", percent);
        return newIndex;
    }

    private static int sumWeights(int count) {
        int sum = 0;
        for (int i = 0; i < Math.min(count, STAGE_WEIGHTS.length); i++) {
            sum += STAGE_WEIGHTS[i];
        }
        return Math.min(100, sum);
    }

    /** 将阶段内进度（0-100）映射到权重区间 */
    private static ProgressListener stageListener(ProgressListener outer,
                                                  int baseWeight, int stageWeight) {
        return (msg, pct) -> outer.onProgress(msg, baseWeight + stageWeight * pct / 100);
    }

    /** 解析版本 json 的 libraries（继承链合并 + rules 过滤 + 预检跳过 + 双源候选） */
    private List<DownloadFile> parseLibraries(JsonObject root, Path gameDir,
                                              RuleEvaluator.OsInfo os) {
        List<DownloadFile> files = new ArrayList<>();
        for (VersionChain.LibraryInfo lib : VersionChain.parseLibraries(root, os)) {
            if (!lib.allowed() || lib.path().isBlank()) {
                continue;
            }
            Path target = gameDir.resolve("libraries").resolve(lib.path());
            if (fileMatches(target, lib.sha1(), lib.size())) {
                continue;
            }
            if (lib.url().isBlank()) {
                continue;
            }
            files.add(new DownloadFile(libraryCandidates(lib.url()), target,
                    lib.sha1(), lib.size()));
        }
        return files;
    }

    /** 解析 assets 索引的 objects（hash -> 目标路径，带 sha1/size 预检） */
    private List<DownloadFile> parseAssets(JsonObject index, Path gameDir) {
        List<DownloadFile> files = new ArrayList<>();
        JsonObject objects = index.getAsJsonObject("objects");
        for (Map.Entry<String, JsonElement> entry : objects.entrySet()) {
            JsonObject obj = entry.getValue().getAsJsonObject();
            String hash = obj.get("hash").getAsString();
            long size = obj.has("size") ? obj.get("size").getAsLong() : 0;
            Path target = gameDir.resolve("assets").resolve("objects")
                    .resolve(hash.substring(0, 2)).resolve(hash);
            if (fileMatches(target, hash, size)) {
                continue;
            }
            files.add(new DownloadFile(assetObjectCandidates(hash), target, hash, size));
        }
        return files;
    }

    /** 供安装流程外单独下载 assets 索引使用 */
    public List<DownloadFile> buildAssetsList(JsonObject index, Path gameDir) {
        return parseAssets(index, gameDir);
    }
}
