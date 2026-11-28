package com.mclauncher.download;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** 从 Adoptium 下载 Temurin JDK（Windows x64），解压到 ACL-data/java/ 并返回 java.exe */
public final class JavaDownloader {

    private JavaDownloader() {
    }

    /** 查询某个大版本的最新 JDK 安装包地址 */
    public static String packageUrl(int major) throws Exception {
        // 优先 Azul Zulu（用户指定），失败再回退 Adoptium
        try {
            String zulu = "https://api.azul.com/metadata/v1/zulu/packages/?java_version="
                    + major + "&os=windows&arch=x64&java_package_type=jdk"
                    + "&archive_type=zip&latest=true&release_status=ga"
                    + "&availability_types=CA&page_size=1";
            HttpClient zc = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NORMAL).build();
            HttpResponse<String> zr = zc.send(HttpRequest.newBuilder(URI.create(zulu))
                            .timeout(Duration.ofSeconds(20))
                            .header("User-Agent", "ACL/1.0.0").GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            if (zr.statusCode() / 100 == 2) {
                var arr = com.google.gson.JsonParser.parseString(zr.body()).getAsJsonArray();
                if (!arr.isEmpty()) {
                    String url = arr.get(0).getAsJsonObject().has("download_url")
                            ? arr.get(0).getAsJsonObject().get("download_url").getAsString()
                            : "";
                    if (!url.isBlank()) {
                        com.mclauncher.AuditLog.write("java", "zulu package " + major + " -> " + url);
                        return url;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        String api = "https://api.adoptium.net/v3/assets/latest/" + major
                + "/hotspot?os=windows&architecture=x64&image_type=jdk";
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        HttpResponse<String> resp = client.send(HttpRequest.newBuilder(URI.create(api))
                        .timeout(Duration.ofSeconds(20))
                        .header("User-Agent", "ACL/1.0.0")
                        .GET().build(),
                HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() / 100 != 2) {
            throw new IllegalStateException("查不到 Java " + major + "（HTTP "
                    + resp.statusCode() + "）");
        }
        var arr = com.google.gson.JsonParser.parseString(resp.body()).getAsJsonArray();
        if (arr.isEmpty()) {
            throw new IllegalStateException("Adoptium 没有 Java " + major + " 的 Windows 构建");
        }
        return arr.get(0).getAsJsonObject().getAsJsonObject("binary")
                .getAsJsonObject("package").get("link").getAsString();
    }

    /**
     * 下载并解压，返回 java.exe 的路径。
     * 进度写入 task（下载阶段），解压阶段只更新副标题。
     */
    public static Path install(int major, DownloadCenter.TaskItem task) throws Exception {
        String url = packageUrl(major);
        Path javaRoot = com.mclauncher.AppHome.home().resolve("java");
        Files.createDirectories(javaRoot);
        Path zip = javaRoot.resolve("jdk-" + major + ".zip");
        Files.deleteIfExists(zip);
        new HttpFileDownloader(url, zip, 16, 0, "ACL/1.0.0").run(
                new HttpFileDownloader.Listener() {
                    @Override
                    public void onProgress(long received, long total, double speed) {
                        javafx.application.Platform.runLater(() -> {
                            task.progressProperty().set(total > 0
                                    ? (double) received / total : -1);
                            task.setSubtitle(String.format("%.1f / %.1f MB",
                                    received / 1048576.0, total / 1048576.0));
                        });
                    }

                    @Override
                    public void onMessage(String message) {
                        javafx.application.Platform.runLater(() -> task.setSubtitle(message));
                    }
                });
        javafx.application.Platform.runLater(() -> task.setSubtitle("正在解压…"));
        Path target = javaRoot.resolve("jdk-" + major);
        deleteDir(target);
        Files.createDirectories(target);
        Path exe = extractArchive(zip, target);
        Files.deleteIfExists(zip);
        com.mclauncher.AuditLog.write("java", "downloaded " + major + " -> " + exe);
        return exe;
    }

    /** 解压 JDK 压缩包并返回 java.exe（可单独测试） */
    static Path extractArchive(Path zip, Path target) throws Exception {
        try (ZipFile zf = new ZipFile(zip.toFile())) {
            var entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                Path out = target.resolve(entry.getName()).normalize();
                if (!out.startsWith(target)) {
                    continue;
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(out);
                } else {
                    Files.createDirectories(out.getParent());
                    try (InputStream in = zf.getInputStream(entry)) {
                        Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
        }
        // 压缩包通常有一个顶层目录，找到含 bin/java.exe 的那一层
        Path exe = findJavaExe(target);
        if (exe == null) {
            throw new IllegalStateException("解压后没有找到 java.exe");
        }
        return exe;
    }

    private static Path findJavaExe(Path root) throws Exception {
        Path direct = root.resolve("bin").resolve("java.exe");
        if (Files.isRegularFile(direct)) {
            return direct;
        }
        try (var stream = Files.list(root)) {
            for (Path child : stream.toList()) {
                Path candidate = child.resolve("bin").resolve("java.exe");
                if (Files.isRegularFile(candidate)) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private static void deleteDir(Path dir) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (var walk = Files.walk(dir)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }
}
