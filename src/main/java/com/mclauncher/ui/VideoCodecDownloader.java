package com.mclauncher.ui;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** 按需下载 FFmpeg 解码器（JavaCV），用于更流畅的视频壁纸。 */
public final class VideoCodecDownloader {

    private static final String MAVEN = "https://repo1.maven.org/maven2/";
    private static final List<String> JARS = List.of(
            "org/bytedeco/javacv/1.5.10/javacv-1.5.10.jar",
            "org/bytedeco/javacpp/1.5.10/javacpp-1.5.10.jar",
            "org/bytedeco/javacpp/1.5.10/javacpp-1.5.10-windows-x86_64.jar",
            "org/bytedeco/ffmpeg/6.1.1-1.5.10/ffmpeg-6.1.1-1.5.10.jar",
            "org/bytedeco/ffmpeg/6.1.1-1.5.10/ffmpeg-6.1.1-1.5.10-windows-x86_64.jar");

    private VideoCodecDownloader() {
    }

    private static void trace(String msg) {
        try {
            java.nio.file.Files.writeString(
                    com.mclauncher.CachePaths.root().resolve("codec.log"),
                    System.currentTimeMillis() + " " + msg + System.lineSeparator(),
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
        } catch (Exception ignored) {
        }
    }

    public static Path dir() {
        return com.mclauncher.CachePaths.root().resolve("codec");
    }

    public static boolean isInstalled() {
        Path d = dir();
        for (String jar : JARS) {
            if (!Files.isRegularFile(d.resolve(Path.of(jar).getFileName().toString()))) {
                return false;
            }
        }
        return true;
    }

    /** 下载缺失的 jar；progress 收到 0..1 的总体进度 */
    public static void install(Consumer<String> log, Consumer<Double> progress)
            throws Exception {
        Path d = dir();
        Files.createDirectories(d);
        int done = 0;
        for (String rel : JARS) {
            String name = Path.of(rel).getFileName().toString();
            Path target = d.resolve(name);
            done++;
            trace("download " + done + "/" + JARS.size() + " " + name);
            if (log != null) {
                log.accept("正在下载解码器 " + done + "/" + JARS.size() + "：" + name);
            }
            if (!Files.isRegularFile(target) || Files.size(target) < 1024) {
                final int index = done;
                download(MAVEN + rel, target, frac -> {
                    if (progress != null) {
                        progress.accept((index - 1 + frac) / JARS.size());
                    }
                });
            }
            if (progress != null) {
                progress.accept(done / (double) JARS.size());
            }
            trace("done " + name);
        }
    }

    /** 删除已下载的解码器（回退到 JCodec） */
    public static void uninstall() throws Exception {
        Path d = dir();
        if (!Files.isDirectory(d)) {
            return;
        }
        java.util.List<Path> files;
        try (var stream = Files.list(d)) {
            files = stream.toList();
        }
        for (Path p : files) {
            boolean deleted = false;
            for (int i = 0; i < 5 && !deleted; i++) {
                try {
                    deleted = Files.deleteIfExists(p);
                } catch (Exception ex) {
                    try {
                        Thread.sleep(200);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                }
            }
            if (!deleted && Files.exists(p)) {
                throw new java.io.IOException(p.getFileName() + " 被占用");
            }
        }
    }

    private static void download(String url, Path target,
                                 java.util.function.Consumer<Double> onProgress)
            throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(15_000);
        conn.setReadTimeout(120_000);
        conn.setRequestProperty("User-Agent", "ACL/" + com.mclauncher.AppInfo.VERSION);
        conn.setInstanceFollowRedirects(true);
        long total = conn.getContentLengthLong();
        Path tmp = target.resolveSibling(target.getFileName() + ".part");
        try (InputStream in = conn.getInputStream();
             var out = Files.newOutputStream(tmp)) {
            byte[] buf = new byte[64 * 1024];
            long read = 0;
            long last = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                read += n;
                long now = System.currentTimeMillis();
                if (now - last > 80) {
                    last = now;
                    if (total > 0 && onProgress != null) {
                        onProgress.accept(Math.min(1.0, read / (double) total));
                    }
                }
            }
        } finally {
            conn.disconnect();
        }
        Files.move(tmp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }
}
