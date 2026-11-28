package com.mclauncher.ui;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/** 整合包清单生成：从实例的版本 JSON 推断 MC/加载器，并生成各格式的 manifest。 */
final class ModpackSpecs {

    record Meta(String mcVersion, String loader, String loaderVersion) {
    }

    private ModpackSpecs() {
    }

    /** 从 versions/<id>/<id>.json 读取 MC 版本与加载器（fabric/quilt/forge/neoforge） */
    static Meta detect(Path instanceDir, String id) {
        String mc = id;
        String loader = "vanilla";
        String loaderVersion = "";
        Path json = instanceDir.resolve(id + ".json");
        try {
            String text = Files.readString(json);
            var root = com.google.gson.JsonParser.parseString(text).getAsJsonObject();
            if (root.has("inheritsFrom") && !root.get("inheritsFrom").isJsonNull()) {
                mc = root.get("inheritsFrom").getAsString();
            } else if (root.has("id")) {
                mc = root.get("id").getAsString();
            }
            if (root.has("libraries")) {
                for (var el : root.getAsJsonArray("libraries")) {
                    String name = el.getAsJsonObject().has("name")
                            ? el.getAsJsonObject().get("name").getAsString() : "";
                    if (name.startsWith("net.fabricmc:fabric-loader:")) {
                        loader = "fabric";
                        loaderVersion = name.split(":")[2];
                    } else if (name.startsWith("org.quiltmc:quilt-loader:")) {
                        loader = "quilt";
                        loaderVersion = name.split(":")[2];
                    } else if (name.startsWith("net.neoforged:neoforge:")) {
                        loader = "neoforge";
                        loaderVersion = name.split(":")[2];
                    } else if (name.startsWith("net.minecraftforge:forge:")) {
                        loader = "forge";
                        loaderVersion = name.split(":")[2];
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return new Meta(mc, loader, loaderVersion);
    }

    /** .mrpack 的 modrinth.index.json（files 记录 path/hashes/size，downloads 留空由导入器补） */
    static String modrinthIndex(Path instanceDir, String name, String version, Meta meta,
                                java.util.Map<String, Boolean> selection) {
        // HMCL/Modrinth 要求必须有 dependencies，否则报 missing dependencies.minecraft
        StringBuilder deps = new StringBuilder("{\"minecraft\":\"")
                .append(esc(meta.mcVersion())).append("\"");
        String loaderKey = switch (meta.loader()) {
            case "fabric" -> "fabric-loader";
            case "quilt" -> "quilt-loader";
            case "forge" -> "forge";
            case "neoforge" -> "neoforge";
            default -> "";
        };
        if (!loaderKey.isEmpty() && meta.loaderVersion() != null
                && !meta.loaderVersion().isBlank()) {
            deps.append(",\"").append(loaderKey).append("\":\"")
                    .append(esc(meta.loaderVersion())).append("\"");
        }
        deps.append("}");
        // 文件已打包进 overrides/，files 留空，避免空下载地址
        return "{\"formatVersion\":1,\"game\":\"minecraft\",\"versionId\":\""
                + esc(meta.mcVersion()) + "\",\"name\":\"" + esc(name)
                + "\",\"summary\":\"" + esc(version)
                + "\",\"files\":[],\"dependencies\":" + deps + "}";
    }

    /** MultiMC 的 mmc-pack.json：net.minecraft + 加载器组件 */
    static String mmcPack(Meta meta) {
        StringBuilder sb = new StringBuilder("{\"formatVersion\":1,\"components\":[");
        sb.append("{\"uid\":\"net.minecraft\",\"version\":\"").append(meta.mcVersion())
                .append("\"}");
        String uid = switch (meta.loader()) {
            case "fabric" -> "net.fabricmc.fabric-loader";
            case "quilt" -> "org.quiltmc.quilt-loader";
            case "forge" -> "net.minecraftforge";
            case "neoforge" -> "net.neoforged";
            default -> "";
        };
        if (!uid.isEmpty()) {
            sb.append(",{\"uid\":\"").append(uid).append("\",\"version\":\"")
                    .append(meta.loaderVersion()).append("\"}");
        }
        return sb.append("]}").toString();
    }

    private static String hex(Path file, String algorithm) throws Exception {
        MessageDigest md = MessageDigest.getInstance(algorithm);
        try (var in = Files.newInputStream(file)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
