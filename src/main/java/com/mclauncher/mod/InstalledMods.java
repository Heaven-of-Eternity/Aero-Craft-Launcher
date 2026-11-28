package com.mclauncher.mod;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 读取已安装模组的真实 mod id（fabric.mod.json / mods.toml），
 * 用于判断某个前置项目是否已安装——比“文件名包含 slug”可靠得多。
 */
public final class InstalledMods {

    private InstalledMods() {
    }

    /** 目录 → 已扫描 id（10 秒有效，下载完成后由调用方 clearCache 失效） */
    private static final java.util.Map<String, Set<String>> CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<String, Long> CACHE_AT =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final long TTL_MS = 10_000L;

    public static void clearCache() {
        CACHE.clear();
        CACHE_AT.clear();
    }

    /** 预热：后台把某个实例的 mods 目录扫一遍，进详情页时命中缓存 */
    public static void warm(Path... dirs) {
        new Thread(() -> ids(dirs), "mods-warm").start();
    }

    /** 扫描若干 mods 目录，返回小写 id 集合 */
    public static Set<String> ids(Path... dirs) {
        StringBuilder keyBuilder = new StringBuilder();
        for (Path dir : dirs) {
            if (dir != null) {
                keyBuilder.append(dir.toAbsolutePath()).append('|');
            }
        }
        String key = keyBuilder.toString();
        Set<String> cached = CACHE.get(key);
        Long at = CACHE_AT.get(key);
        if (cached != null && at != null && System.currentTimeMillis() - at < TTL_MS) {
            return cached;
        }
        Set<String> result = scan(dirs);
        CACHE.put(key, result);
        CACHE_AT.put(key, System.currentTimeMillis());
        return result;
    }

    private static Set<String> scan(Path... dirs) {
        Set<String> out = new LinkedHashSet<>();
        for (Path dir : dirs) {
            if (dir == null || !Files.isDirectory(dir)) {
                continue;
            }
            try (var stream = Files.list(dir)) {
                for (Path file : stream.toList()) {
                    String name = file.getFileName().toString().toLowerCase();
                    if (!name.endsWith(".jar") && !name.endsWith(".jar.disabled")) {
                        continue;
                    }
                    idsOfJar(file, out);
                }
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    private static void idsOfJar(Path jar, Set<String> out) {
        try (ZipFile zf = new ZipFile(jar.toFile())) {
            ZipEntry fabric = zf.getEntry("fabric.mod.json");
            if (fabric != null) {
                try (InputStream in = zf.getInputStream(fabric)) {
                    var root = com.google.gson.JsonParser.parseString(
                            new String(in.readAllBytes(), StandardCharsets.UTF_8))
                            .getAsJsonObject();
                    if (root.has("id")) {
                        out.add(root.get("id").getAsString().toLowerCase());
                    }
                    if (root.has("provides") && root.get("provides").isJsonArray()) {
                        for (var e : root.getAsJsonArray("provides")) {
                            out.add(e.getAsString().toLowerCase());
                        }
                    }
                }
            }
            ZipEntry quilt = zf.getEntry("quilt.mod.json");
            if (quilt != null) {
                try (InputStream in = zf.getInputStream(quilt)) {
                    var m = java.util.regex.Pattern
                            .compile("\"id\"\s*:\s*\"([^\"]+)\"")
                            .matcher(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                    if (m.find()) {
                        out.add(m.group(1).toLowerCase());
                    }
                }
            }
            ZipEntry toml = zf.getEntry("META-INF/mods.toml");
            if (toml == null) {
                toml = zf.getEntry("META-INF/neoforge.mods.toml");
            }
            if (toml != null) {
                try (InputStream in = zf.getInputStream(toml)) {
                    var m = java.util.regex.Pattern
                            .compile("(?m)^\s*modId\s*=\s*\"([^\"]+)\"")
                            .matcher(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                    while (m.find()) {
                        out.add(m.group(1).toLowerCase());
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }
}
