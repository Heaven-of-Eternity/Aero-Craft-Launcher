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

/**
 * OptiFine 安装：官方安装器只有 GUI（反射调用 doInstall/doExtract 会弹文件选择框），
 * 因此这里下载官方安装器并在游戏目录下启动它，安装完成后扫描 versions/ 找出新版本。
 */
public final class OptiFineInstaller {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private OptiFineInstaller() {
    }

    /** 返回安装后的版本目录名（未检测到返回 null） */
    public static String install(Path javaPath, Path gameDir, String mcVersion,
                                 java.util.function.Consumer<String> log) throws Exception {
        List<MetadataApi.OptiFineFile> builds = MetadataApi.optifineFor(mcVersion);
        if (builds.isEmpty()) {
            throw new java.io.IOException("OptiFine 没有适配 " + mcVersion + " 的版本");
        }
        MetadataApi.OptiFineFile build = builds.get(0);
        Path dir = com.mclauncher.CachePaths.sub("installers");
        Path jar = dir.resolve(build.filename());
        if (!Files.isRegularFile(jar) || Files.size(jar) < 1024) {
            download(build, jar, log);
        }
        java.util.Set<String> before = listVersionDirs(gameDir);
        log.accept("[ACL] 正在启动 OptiFine 安装器，请在窗口里点 Install 完成安装…");
        ProcessBuilder pb = new ProcessBuilder(javaPath.toString(), "-jar",
                jar.toAbsolutePath().toString());
        pb.directory(gameDir.toFile());
        pb.redirectErrorStream(true);
        Process process = pb.start();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                log.accept("  │ " + line);
            }
        }
        process.waitFor();
        for (String name : listVersionDirs(gameDir)) {
            if (!before.contains(name) && name.toLowerCase().contains("optifine")) {
                log.accept("[ACL] OptiFine 安装完成：" + name);
                return name;
            }
        }
        log.accept("[ACL] 未检测到新的 OptiFine 版本（可能安装被取消）");
        return null;
    }

    private static java.util.Set<String> listVersionDirs(Path gameDir) {
        java.util.Set<String> out = new java.util.HashSet<>();
        Path versions = gameDir.resolve("versions");
        if (!Files.isDirectory(versions)) {
            return out;
        }
        try (var stream = Files.list(versions)) {
            stream.filter(Files::isDirectory)
                    .forEach(p -> out.add(p.getFileName().toString()));
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void download(MetadataApi.OptiFineFile build, Path jar,
                                 java.util.function.Consumer<String> log) throws Exception {
        Exception last = null;
        for (String url : MetadataApi.optifineUrls(build.filename())) {
            try {
                log.accept("[ACL] 下载 OptiFine 安装器：" + url);
                Files.createDirectories(jar.getParent());
                HttpResponse<Path> resp = HTTP.send(HttpRequest.newBuilder(URI.create(url))
                                .timeout(Duration.ofMinutes(5)).GET().build(),
                        HttpResponse.BodyHandlers.ofFile(jar));
                if (resp.statusCode() / 100 == 2 && Files.size(jar) > 1024) {
                    return;
                }
                Files.deleteIfExists(jar);
            } catch (Exception e) {
                last = e;
                Files.deleteIfExists(jar);
            }
        }
        throw new java.io.IOException("OptiFine 安装器下载失败", last);
    }
}
