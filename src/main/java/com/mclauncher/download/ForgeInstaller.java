package com.mclauncher.download;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/** 用 Forge 官方 installer 安装 Forge（借 HMCL 元数据拿到安装器地址）。 */
public final class ForgeInstaller {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private ForgeInstaller() {
    }

    /**
     * @param javaPath 用于运行安装器的 java.exe
     * @param gameDir  游戏根目录
     * @param build    要安装的 Forge 构建
     * @param log      日志输出
     */
    public static void install(Path javaPath, Path gameDir,
                               MetadataApi.ForgeBuild build,
                               java.util.function.Consumer<String> log) throws Exception {
        install(javaPath, gameDir, build, null, log);
    }

    /** 带统一 Task 的版本：下载 1 单位 + 安装 1 单位，进度与取消都走 Task */
    public static void install(Path javaPath, Path gameDir,
                               MetadataApi.ForgeBuild build,
                               com.mclauncher.core.Task task,
                               java.util.function.Consumer<String> log) throws Exception {
        Path installers = com.mclauncher.CachePaths.sub("installers");
        Path jar = installers.resolve("forge-" + build.version() + "-installer.jar");
        if (!Files.isRegularFile(jar) || Files.size(jar) < 1024) {
            if (task != null) {
                task.setMessage("下载 Forge 安装器 " + build.version());
            }
            download(build, jar, log);
            if (task != null) {
                task.advance(1);
            }
        }
        if (task != null) {
            task.checkCancelled();
            task.setMessage("运行 Forge 安装器 " + build.version());
        }
        // 先把依赖从镜像拉到 libraries/，绕开安装器写死的 maven.minecraftforge.net
        try {
            ForgeLibraryPrefetcher.prefetch(jar, gameDir, log, task);
        } catch (Exception e) {
            log.accept("[ACL] 依赖预取跳过：" + e.getMessage());
        }
        if (task != null) {
            task.checkCancelled();
        }
        // 官方安装器要求游戏目录已有 launcher_profiles.json，否则直接拒绝安装
        Path profiles = gameDir.resolve("launcher_profiles.json");
        // 每次都重置成最小合法结构：旧文件内容异常时安装器会报
        // "There was a problem writing the launch profile, is it write protected?"
        try {
            Files.deleteIfExists(profiles);
            Files.writeString(profiles,
                    "{\"profiles\":{},\"settings\":{\"enableSnapshots\":false},"
                            + "\"version\":3}");
        } catch (Exception ignored) {
        }
        // 按 MC 版本要求选 Java（26.3 需要 25；用 21 会在写 json 时 AccessDenied）
        try {
            javaPath = Path.of(com.mclauncher.version.LoaderInstaller.pickJavaForMc(
                    gameDir, build.mcVersion()), "bin", "java.exe");
        } catch (Exception ignored) {
        }
        // 清掉上次失败留下的只读/占用目录，否则安装器覆盖 json 会失败
        for (String name : new String[]{build.mcVersion() + "-forge-" + build.version(),
                "forge-" + build.version()}) {
            Path old = gameDir.resolve("versions").resolve(name);
            if (Files.isDirectory(old)) {
                try (var walk = Files.walk(old)) {
                    for (Path q : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                        try {
                            q.toFile().setWritable(true);
                        } catch (Exception ignored) {
                        }
                        try {
                            Files.deleteIfExists(q);
                        } catch (Exception ignored) {
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }
        log.accept("[ACL] 运行 Forge 安装器：" + jar.getFileName() + "（Java "
                + javaPath + "）");
        ProcessBuilder pb = new ProcessBuilder(
                javaPath.toString(), "-jar", jar.toString(),
                "--installClient", gameDir.toAbsolutePath().toString());
        pb.redirectErrorStream(true);
        pb.directory(gameDir.toFile());
        Process process = pb.start();
        // 保留最后若干行输出：安装失败时把原因带进异常，避免只看到"退出码 1"
        java.util.ArrayDeque<String> tail = new java.util.ArrayDeque<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                log.accept("  │ " + line);
                tail.addLast(line);
                if (tail.size() > 12) {
                    tail.removeFirst();
                }
            }
        }
        int code = process.waitFor();
        if (code != 0) {
            throw new java.io.IOException("Forge 安装器退出码 " + code + "："
                    + String.join(String.valueOf((char) 10), tail));
        }
        if (task != null) {
            task.advance(1);
        }
        log.accept("[ACL] Forge " + build.version() + " 安装完成");
    }

    /** 只下载安装器 jar 并返回路径（供 ForgeProfileInstaller 使用） */
    public static Path downloadInstaller(MetadataApi.ForgeBuild build,
                                         java.util.function.Consumer<String> log) throws Exception {
        Path installers = com.mclauncher.CachePaths.sub("installers");
        Path jar = installers.resolve("forge-" + build.version() + "-installer.jar");
        if (!Files.isRegularFile(jar) || Files.size(jar) < 200 * 1024 || !looksLikeZip(jar)) {
            Files.deleteIfExists(jar);
            download(build, jar, log);
        }
        return jar;
    }

    /** 安装器下载候选：BMCLAPI maven 镜像优先（官方 maven 国内常不可达） */
    private static List<String> installerCandidates(MetadataApi.ForgeBuild build) {
        String official = build.installerUrl();
        String mirrored = official.replace("https://maven.minecraftforge.net/maven",
                "https://bmclapi2.bangbang93.com/maven")
                .replace("https://maven.minecraftforge.net",
                        "https://bmclapi2.bangbang93.com/maven");
        // 官方 maven 经常连不上；files.minecraftforge.net（同一 CDN，路径带 /maven）实测可用；
        // BMCLAPI 的 /maven 会 302 到 openbmclapi 节点（本机 TLS 不可用），放最后
        String files = official.replace("https://maven.minecraftforge.net",
                "https://files.minecraftforge.net/maven");
        // BMCLAPI 的 Forge 下载接口实测 ~3 MB/s（maven 镜像路径反而是 302 死链）
        String bmcl = "https://bmclapi2.bangbang93.com/forge/download?mcversion="
                + build.mcVersion() + "&version=" + build.version()
                + "&category=installer&format=jar";
        // 创云镜像（mirrors.coreyun.net）国内直连很快，放在最前
        String coreyun = "https://mirrors.coreyun.net/dl/Forge/" + build.mcVersion()
                + "/" + build.version() + "/forge-" + build.mcVersion() + "-"
                + build.version() + "-installer.jar";
        return List.of(coreyun, bmcl, files);   // official / bmclapi-maven 实测不可达或极慢，直接不试
    }

    /** 能否作为 zip 正常打开（返回条目数，异常返回 -1） */
    private static int zipEntries(Path file) {
        try (var zip = new java.util.zip.ZipFile(file.toFile())) {
            return zip.size();
        } catch (Exception e) {
            return -1;
        }
    }

    /** 4 段并发下载：每段独立连接 + 独立超时，写完再合并 */
    private static void segmentedDownload(String url, Path target, long size, int parts)
            throws Exception {
        Files.createDirectories(target.getParent());
        Path tmp = target.resolveSibling(target.getFileName() + ".seg");
        try (var raf = new java.io.RandomAccessFile(tmp.toFile(), "rw")) {
            raf.setLength(size);
        }
        long partSize = size / parts;
        java.util.List<Thread> threads = new java.util.ArrayList<>();
        java.util.List<Exception> errors = java.util.Collections.synchronizedList(
                new java.util.ArrayList<>());
        for (int i = 0; i < parts; i++) {
            long start = i * partSize;
            long end = (i == parts - 1) ? size - 1 : (start + partSize - 1);
            Thread t = new Thread(() -> {
                for (int attempt = 0; attempt < 4; attempt++) {
                    java.net.HttpURLConnection conn = null;
                    try {
                        conn = (java.net.HttpURLConnection) java.net.URI.create(url).toURL()
                                .openConnection();
                        conn.setConnectTimeout(5000);
                        conn.setReadTimeout(20_000);
                        conn.setRequestProperty("Range", "bytes=" + start + "-" + end);
                        conn.setRequestProperty("User-Agent",
                                "ACL/" + com.mclauncher.AppInfo.VERSION);
                        int code = conn.getResponseCode();
                        if (code == 429) {
                            // 镜像对并发连接限流：退避后重试，而不是直接失败
                            Thread.sleep(1200L * (attempt + 1));
                            throw new java.io.IOException("HTTP 429（限流）");
                        }
                        if (code != 206) {
                            // 服务端不支持 Range 时返回 200（整份），写入偏移会破坏文件，必须放弃分段
                            throw new java.io.IOException("segment unsupported: HTTP " + code);
                        }
                        try (var in = conn.getInputStream();
                             var raf = new java.io.RandomAccessFile(tmp.toFile(), "rw")) {
                            raf.seek(start);
                            byte[] buf = new byte[64 * 1024];
                            int n;
                            while ((n = in.read(buf)) > 0) {
                                raf.write(buf, 0, n);
                            }
                        }
                        return;
                    } catch (Exception e) {
                        if (attempt == 3) {
                            errors.add(e);
                        }
                    } finally {
                        if (conn != null) {
                            conn.disconnect();
                        }
                    }
                }
            }, "forge-seg-" + i);
            t.setDaemon(true);
            threads.add(t);
            t.start();
        }
        for (Thread t : threads) {
            t.join(120_000);
        }
        if (!errors.isEmpty()) {
            throw errors.get(0);
        }
        Files.move(tmp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /** 用 Range: bytes=0-0 探测总长度（该 CDN 的 HEAD 返回 404），失败返回 -1 */
    private static long headLength(String url) {
        java.net.HttpURLConnection conn = null;
        try {
            conn = (java.net.HttpURLConnection) java.net.URI.create(url).toURL().openConnection();
            // 不带 Range：直接拿 Content-Length，避免服务端把 Range 忽略成 200
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(8000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "ACL/" + com.mclauncher.AppInfo.VERSION);
            int code = conn.getResponseCode();
            if (code != 206 && code != 200) {
                return -1;
            }
            String range = conn.getHeaderField("Content-Range");
            if (range != null && range.contains("/")) {
                try {
                    return Long.parseLong(range.substring(range.lastIndexOf('/') + 1).trim());
                } catch (Exception ignored) {
                }
            }
            long len = conn.getContentLengthLong();
            return len > 0 ? len : -1;
        } catch (Exception e) {
            return -1;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static boolean looksLikeZip(Path file) {
        try (var in = Files.newInputStream(file)) {
            byte[] head = in.readNBytes(2);
            return head.length == 2 && head[0] == 'P' && head[1] == 'K';
        } catch (Exception e) {
            return false;
        }
    }

    private static void download(MetadataApi.ForgeBuild build, Path jar,
                                 java.util.function.Consumer<String> log) throws Exception {
        download(build, jar, log, null);
    }

    /**
     * 直连下载安装器：支持断点续传 + 进度回调 + 多次重试。
     * 该 CDN 在部分网络下只有几十 KB/s，单次 120s 读超时会中途掐断，
     * 因此每次失败都保留 .part 并从已有字节继续。
     */
    private static void download(MetadataApi.ForgeBuild build, Path jar,
                                 java.util.function.Consumer<String> log,
                                 java.util.function.LongConsumer progress) throws Exception {
        Files.createDirectories(jar.getParent());
        Path part = jar.resolveSibling(jar.getFileName() + ".part");
        // 该 CDN 对单连接限速明显（实测 13 KB/s），这里自己开 4 条连接并发分段下载
        for (String url : installerCandidates(build)) {
            long size = headLength(url);
            if (size > 1024 * 1024) {
                try {
                    segmentedDownload(url, jar, size, 4);
                    if (Files.size(jar) == size && looksLikeZip(jar) && zipEntries(jar) > 10) {
                        log.accept("[ACL] Forge 安装器就绪（4 段并发，"
                                + jar.toFile().length() + " 字节）");
                        return;
                    }
                } catch (Exception e) {
                    log.accept("[ACL] 分段下载失败：" + e.getMessage());
                }
            }
        }
        java.util.List<String> urls = installerCandidates(build);
        Exception last = null;
        for (int attempt = 0; attempt < 1; attempt++) {
            String url = urls.get(attempt % urls.size());
            long existing = Files.isRegularFile(part) ? Files.size(part) : 0;
            log.accept("[ACL] 尝试下载（第 " + (attempt + 1) + " 次，已有 " + existing
                    + " 字节）：" + url);
            java.net.HttpURLConnection conn = null;
            try {
                conn = (java.net.HttpURLConnection) java.net.URI.create(url).toURL().openConnection();
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(6_000);
                conn.setInstanceFollowRedirects(true);
                conn.setRequestProperty("User-Agent", "ACL/" + com.mclauncher.AppInfo.VERSION);
                if (existing > 0) {
                    conn.setRequestProperty("Range", "bytes=" + existing + "-");
                }
                int code = conn.getResponseCode();
                log.accept("[ACL] HTTP " + code + " contentLength="
                        + conn.getContentLengthLong());
                if (code / 100 != 2) {
                    throw new java.io.IOException("HTTP " + code);
                }
                // 服务器不支持 Range（返回 200 而不是 206）时，必须清空旧的半截文件，
                // 否则会把整份内容追加到旧数据后面，永远"没下载完"。
                if (existing > 0 && code != 206) {
                    Files.deleteIfExists(part);
                    existing = 0;
                }
                long total = existing + Math.max(0, conn.getContentLengthLong());
                if (progress != null) {
                    progress.accept(existing);
                }
                try (var in = conn.getInputStream();
                     var out = Files.newOutputStream(part,
                             java.nio.file.StandardOpenOption.CREATE,
                             java.nio.file.StandardOpenOption.APPEND)) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    long written = existing;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        written += n;
                        if (progress != null) {
                            progress.accept(written);
                        }
                    }
                }
                long size = Files.size(part);
                if (size < 200 * 1024 || !looksLikeZip(part)) {
                    throw new java.io.IOException("下载内容不是有效安装器（" + size + " 字节）");
                }
                if (total > 0 && size < total) {
                    throw new java.io.IOException("下载未完成：" + size + "/" + total);
                }
                Files.move(part, jar, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                log.accept("[ACL] Forge 安装器就绪（" + size / 1024 + " KB）");
                return;
            } catch (Exception e) {
                last = e;
                log.accept("[ACL] 安装器下载中断，将续传重试：" + e.getMessage());
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        }
        throw new java.io.IOException("Forge 安装器下载失败", last);
    }

}
