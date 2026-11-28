package com.mclauncher.version;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * NeoForge 安装后的“补全”：官方安装器在被喂了预取库时会跳过写清单属性，
 * 导致 FML 把补丁 jar 当成开发环境（dev environment）而拒绝启动。
 *
 * 这里保证两件事：
 * 1. libraries/net/neoforged/minecraft-client-patched/&lt;ver&gt;/…jar 存在；
 * 2. 它的 MANIFEST 含 Minecraft-Dists: client 与 Minecraft-Version；
 * 3. versions/&lt;id&gt;/&lt;id&gt;.jar 与之一致（部分启动方式按版本 jar 取游戏本体）。
 */
public final class NeoForgeFixup {

    private NeoForgeFixup() {
    }

    public static void ensure(Path gameDir, String versionId) {
        if (versionId == null || !versionId.toLowerCase(java.util.Locale.ROOT)
                .startsWith("neoforge-")) {
            return;
        }
        String ver = versionId.substring("neoforge-".length());
        // Minecraft-Version 必须写原版版本号（从 inheritsFrom 读），不是 NeoForge 版本
        String mcVersion = ver;
        Path json = gameDir.resolve("versions").resolve(versionId).resolve(versionId + ".json");
        try {
            if (Files.isRegularFile(json)) {
                var root = com.google.gson.JsonParser.parseString(
                        Files.readString(json)).getAsJsonObject();
                if (root.has("inheritsFrom")) {
                    mcVersion = root.get("inheritsFrom").getAsString();
                }
                // 版本 json 里必须有 patched 库条目，否则 FML 找不到
                var libraries = root.has("libraries")
                        ? root.getAsJsonArray("libraries") : new com.google.gson.JsonArray();
                boolean present = false;
                for (var el : libraries) {
                    if (el.isJsonObject() && el.getAsJsonObject().has("name")
                            && el.getAsJsonObject().get("name").getAsString()
                            .contains("minecraft-client-patched")) {
                        present = true;
                        break;
                    }
                }
                if (!present) {
                    var entry = new com.google.gson.JsonObject();
                    entry.addProperty("name", "net.neoforged:minecraft-client-patched:" + ver);
                    libraries.add(entry);
                    root.add("libraries", libraries);
                    Files.writeString(json, root.toString());
                    com.mclauncher.AuditLog.write("neoforge",
                            "added patched library entry to " + versionId);
                }
            }
        } catch (Exception ignored) {
        }
        Path patched = gameDir.resolve("libraries").resolve("net/neoforged")
                .resolve("minecraft-client-patched").resolve(ver)
                .resolve("minecraft-client-patched-" + ver + ".jar");
        Path versionJar = gameDir.resolve("versions").resolve(versionId)
                .resolve(versionId + ".jar");
        try {
            if (Files.isRegularFile(patched)) {
                rewriteManifest(patched, mcVersion);
                if (!Files.isRegularFile(versionJar)
                        || Files.size(versionJar) != Files.size(patched)) {
                    Files.createDirectories(versionJar.getParent());
                    Files.copy(patched, versionJar, StandardCopyOption.REPLACE_EXISTING);
                }
            } else if (Files.isRegularFile(versionJar)) {
                rewriteManifest(versionJar, mcVersion);
            }
        } catch (Exception e) {
            com.mclauncher.AuditLog.write("neoforge", "fixup failed: " + e);
        }
    }

    /** 补写 Minecraft-Dists / Minecraft-Version（已存在且正确则跳过，避免每次重写 38MB） */
    private static void rewriteManifest(Path jar, String mcVersion) throws IOException {
        String current = readManifest(jar);
        boolean hasDists = current != null && current.matches("(?is).*Minecraft-Dists:\s*client\s*(\r?\n|$).*");
        boolean hasVersion = current != null && current.contains("Minecraft-Version:");
        if (hasDists && hasVersion) {
            return;
        }
        Path tmp = jar.resolveSibling(jar.getFileName() + ".fix");
        try (ZipFile zin = new ZipFile(jar.toFile());
             var zout = new java.util.zip.ZipOutputStream(Files.newOutputStream(tmp))) {
            var entries = zin.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                zout.putNextEntry(new ZipEntry(entry.getName()));
                if ("META-INF/MANIFEST.MF".equalsIgnoreCase(entry.getName())) {
                    String text = current == null ? "Manifest-Version: 1.0\r\n\r\n" : current;
                    text = text.replaceAll("(?im)^Minecraft-Dists:.*\r?\n", "");
                    text = text.replaceAll("(?im)^Minecraft-Version:.*\r?\n", "");
                    int blank = text.indexOf("\r\n\r\n");
                    String head = blank >= 0 ? text.substring(0, blank) : text.trim();
                    String rest = blank >= 0 ? text.substring(blank + 4) : "";
                    head += "\r\nMinecraft-Dists: client\r\nMinecraft-Version: " + mcVersion;
                    zout.write((head + "\r\n\r\n" + rest).getBytes(StandardCharsets.UTF_8));
                } else {
                    try (InputStream in = zin.getInputStream(entry)) {
                        in.transferTo(zout);
                    }
                }
                zout.closeEntry();
            }
        }
        try {
            Files.move(tmp, jar, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
        com.mclauncher.AuditLog.write("neoforge", "manifest fixed: " + jar.getFileName());
    }

    private static String readManifest(Path jar) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry entry = zip.getEntry("META-INF/MANIFEST.MF");
            if (entry == null) {
                return null;
            }
            try (InputStream in = zip.getInputStream(entry)) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            return null;
        }
    }
}
