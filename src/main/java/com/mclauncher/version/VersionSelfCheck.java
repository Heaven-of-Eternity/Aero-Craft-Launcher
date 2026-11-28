package com.mclauncher.version;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 启动前自检：把"实例装了但不能用"的问题提前写进审计日志，
 * 而不是等玩家点启动才弹错误。
 */
public final class VersionSelfCheck {

    private VersionSelfCheck() {
    }

    /** @return 有问题的实例描述（空 = 全部正常） */
    public static List<String> checkAll(Path gameDir) {
        List<String> problems = new ArrayList<>();
        Path versions = gameDir.resolve("versions");
        if (!Files.isDirectory(versions)) {
            return problems;
        }
        try (var stream = Files.list(versions)) {
            for (Path dir : stream.filter(Files::isDirectory).toList()) {
                String id = dir.getFileName().toString();
                Path json = dir.resolve(id + ".json");
                if (!Files.isRegularFile(json)) {
                    problems.add(id + "：缺少版本 json");
                    continue;
                }
                try {
                    var root = com.google.gson.JsonParser.parseString(
                            Files.readString(json)).getAsJsonObject();
                    String main = root.has("mainClass") ? root.get("mainClass").getAsString() : "";
                    if (main.isBlank()) {
                        problems.add(id + "：缺少 mainClass");
                    }
                    boolean forged = id.toLowerCase(java.util.Locale.ROOT).contains("forge");
                    if (forged) {
                        Path patched = resolvePatched(gameDir, id);
                        if (patched == null) {
                            problems.add(id + "：缺少打补丁的客户端 jar");
                        } else {
                            String manifest = readManifest(patched);
                            if (manifest != null && !manifest.contains("Minecraft-Dists")) {
                                problems.add(id + "：补丁 jar 缺少 Minecraft-Dists（FML 会判为开发环境）");
                            }
                        }
                    }
                } catch (Exception e) {
                    problems.add(id + "：版本 json 解析失败（" + e.getMessage() + "）");
                }
            }
        } catch (Exception ignored) {
        }
        for (String p : problems) {
            com.mclauncher.AuditLog.write("selfcheck", p);
        }
        return problems;
    }

    private static Path resolvePatched(Path gameDir, String id) {
        String lower = id.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("neoforge-")) {
            String ver = id.substring("neoforge-".length());
            Path p = gameDir.resolve("libraries/net/neoforged/minecraft-client-patched")
                    .resolve(ver).resolve("minecraft-client-patched-" + ver + ".jar");
            return Files.isRegularFile(p) ? p : null;
        }
        Path dir = gameDir.resolve("libraries/net/minecraftforge/forge");
        if (!Files.isDirectory(dir)) {
            return null;
        }
        try (var stream = Files.walk(dir, 2)) {
            return stream.filter(p -> p.getFileName().toString().endsWith("-client.jar"))
                    .findFirst().orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    private static String readManifest(Path jar) {
        try (var zip = new java.util.zip.ZipFile(jar.toFile())) {
            var entry = zip.getEntry("META-INF/MANIFEST.MF");
            if (entry == null) {
                return null;
            }
            try (var in = zip.getInputStream(entry)) {
                return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            return null;
        }
    }
}
