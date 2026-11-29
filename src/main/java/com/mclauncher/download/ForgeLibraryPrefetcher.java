package com.mclauncher.download;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Forge 安装前置：把 installer 需要的库从镜像预下载到 libraries/，
 * 这样官方安装器运行时大部分依赖已存在，不必再访问不可达的 maven.minecraftforge.net。
 */
final class ForgeLibraryPrefetcher {

    // BMCLAPI 的 /maven 会 302 到不可用节点；files.minecraftforge.net 实测可用
    private static final String MIRROR = "https://files.minecraftforge.net/maven/";
    private static final String BMCLAPI_MAVEN = "https://bmclapi2.bangbang93.com/maven/";

    private ForgeLibraryPrefetcher() {
    }

    /** processor 会自己产出的坐标（data 里的值），这些不该预下载 */
    static Set<String> generatedCoords(Path installerJar) {
        Set<String> out = new LinkedHashSet<>();
        try (ZipFile zip = new ZipFile(installerJar.toFile())) {
            ZipEntry entry = zip.getEntry("install_profile.json");
            if (entry == null) {
                return out;
            }
            try (InputStream in = zip.getInputStream(entry)) {
                JsonObject root = JsonParser.parseString(
                        new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
                if (root.has("data") && root.get("data").isJsonObject()) {
                    for (var e : root.getAsJsonObject("data").entrySet()) {
                        if (e.getValue().isJsonPrimitive()) {
                            String v = e.getValue().getAsString();
                            // 形如 "net.minecraftforge:forge:1.20.1-47.4.29:universal" 的值是产物
                            if (v.split(":").length >= 3 && !v.startsWith("[")) {
                                out.add(v);
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** 解析 installer 内的 install_profile / version，返回需要预取的 maven 坐标 */
    static Set<String> coordinates(Path installerJar) {
        Set<String> coords = new LinkedHashSet<>();
        try (ZipFile zip = new ZipFile(installerJar.toFile())) {
            for (String entryName : new String[]{"install_profile.json", "version.json"}) {
                ZipEntry entry = zip.getEntry(entryName);
                if (entry == null) {
                    continue;
                }
                try (InputStream in = zip.getInputStream(entry)) {
                    JsonObject root = JsonParser.parseString(
                            new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
                    collect(root, coords);
                }
            }
        } catch (Exception ignored) {
        }
        return coords;
    }

    private static void collect(JsonObject root, Set<String> coords) {
        JsonObject version = root.has("version") && root.get("version").isJsonObject()
                ? root.getAsJsonObject("version") : root;
        if (version.has("libraries") && version.get("libraries").isJsonArray()) {
            for (JsonElement el : version.getAsJsonArray("libraries")) {
                addCoord(el, coords);
            }
        }
        if (root.has("libraries") && root.get("libraries").isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray("libraries")) {
                addCoord(el, coords);
            }
        }
        if (root.has("processors") && root.get("processors").isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray("processors")) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject proc = el.getAsJsonObject();
                for (String key : new String[]{"jar", "classpath", "outputs", "inputs"}) {
                    if (!proc.has(key) || !proc.get(key).isJsonArray()) {
                        continue;
                    }
                    for (JsonElement sub : proc.getAsJsonArray(key)) {
                        if (sub.isJsonPrimitive() && sub.getAsString().contains(":")) {
                            String s = sub.getAsString();
                            if (!s.contains("/") && s.split(":").length >= 3) {
                                coords.add(s);
                            }
                        }
                    }
                }
            }
        }
    }

    private static void addCoord(JsonElement el, Set<String> coords) {
        if (!el.isJsonObject()) {
            return;
        }
        JsonObject lib = el.getAsJsonObject();
        if (lib.has("name")) {
            String name = lib.get("name").getAsString();
            if (name.split(":").length >= 3) {
                coords.add(name);
            }
        }
    }

    /** maven 坐标 → 仓库相对路径（支持 group:artifact:version:classifier@ext 写法） */
    static String toPath(String coord) {
        String extOverride = null;
        String c = coord;
        int at = c.indexOf('@');
        if (at > 0) {
            extOverride = c.substring(at + 1);
            c = c.substring(0, at);
        }
        String[] parts = c.split(":");
        String group = parts[0];
        String artifact = parts[1];
        String version = parts[2];
        String classifier = parts.length > 3 && !parts[3].isEmpty() && !parts[3].startsWith("@")
                ? parts[3] : "";
        String ext = extOverride != null ? extOverride
                : (parts.length > 4 && !parts[4].isEmpty() ? parts[4] : "jar");
        String file = artifact + "-" + version + (classifier.isEmpty() ? "" : "-" + classifier)
                + "." + ext;
        return group.replace('.', '/') + "/" + artifact + "/" + version + "/" + file;
    }

    /** 单文件直连下载：短超时、失败即跳过，并回报速度 */
    private static boolean fetch(String url, Path target) {
        java.net.HttpURLConnection conn = null;
        try {
            conn = (java.net.HttpURLConnection) java.net.URI.create(url).toURL().openConnection();
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("User-Agent", "ACL/" + com.mclauncher.AppInfo.VERSION);
            conn.setInstanceFollowRedirects(true);
            if (conn.getResponseCode() / 100 != 2) {
                return false;
            }
            Files.createDirectories(target.getParent());
            Path tmp = target.resolveSibling(target.getFileName() + ".part");
            try (var in = conn.getInputStream(); var out = Files.newOutputStream(tmp)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    com.mclauncher.download.SpeedMeter.addBytes(n);
                }
            }
            if (Files.size(tmp) < 512) {
                Files.deleteIfExists(tmp);
                return false;
            }
            Files.move(tmp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /** 预下载；返回成功数量 */
    static int prefetch(Path installerJar, Path gameDir, java.util.function.Consumer<String> log,
                        com.mclauncher.core.Task task) throws Exception {
        Set<String> coords = coordinates(installerJar);
        Path libRoot = gameDir.resolve("libraries");
        Files.createDirectories(libRoot);
        log.accept("[ACL] 预取 Forge 依赖 " + coords.size() + " 个");
        Set<String> generated = generatedCoords(installerJar);
        coords.removeAll(generated);
        log.accept("[ACL] 其中 " + generated.size() + " 个由安装器自行生成，无需预取");
        if (task != null) {
            task.addTotal(coords.size() + 1);
        }
        final java.util.concurrent.atomic.AtomicInteger okCount =
                new java.util.concurrent.atomic.AtomicInteger();
        java.util.List<String> todo = new java.util.ArrayList<>(coords);
        java.util.concurrent.ExecutorService pool =
                java.util.concurrent.Executors.newFixedThreadPool(6);
        java.util.List<java.util.concurrent.Future<?>> futures = new java.util.ArrayList<>();
        for (String coord : todo) {
            futures.add(pool.submit(() -> {
                try {
                    if (task != null) {
                        task.checkCancelled();
                    }
                    String rel = toPath(coord);
                    Path target = libRoot.resolve(rel);
                    if (Files.isRegularFile(target) && Files.size(target) > 512) {
                        okCount.incrementAndGet();
                        return;
                    }
                    boolean got = fetch(MIRROR + rel, target)
                            || fetch(BMCLAPI_MAVEN + rel, target)
                            || fetch("https://maven.minecraftforge.net/" + rel, target)
                            || fetch("https://libraries.minecraft.net/" + rel, target);
                    if (got) {
                        okCount.incrementAndGet();
                    } else {
                        log.accept("[ACL] 依赖跳过的坐标：" + coord);
                    }
                } catch (Exception ex) {
                    log.accept("[ACL] 预取失败：" + coord + " " + ex.getMessage());
                } finally {
                    if (task != null) {
                        task.advance(1);
                    }
                }
            }));
        }
        for (java.util.concurrent.Future<?> f : futures) {
            try {
                f.get();
            } catch (Exception ignored) {
            }
        }
        pool.shutdown();
        log.accept("[ACL] 依赖预取完成 " + okCount.get() + "/" + todo.size());
        return okCount.get();
    }
}
