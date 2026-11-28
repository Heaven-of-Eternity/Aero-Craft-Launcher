package com.mclauncher.ui;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 实例的展示名：只保留「加载器 + 游戏版本」，不显示加载器自身版本。
 * 例如：
 *   neoforge-26.3.0.115          → NeoForge 26.3
 *   fabric-loader-0.20.1-26.3    → Fabric 26.3
 *   26.3-forge-66.1.9            → Forge 26.3
 *   quilt-loader-0.30.2-1.21.8   → Quilt 1.21.8
 *   26.3                         → 26.3
 */
public final class InstanceLabels {

    private InstanceLabels() {
    }

    public static String title(Path gameDir, String id) {
        if (id == null || id.isBlank()) {
            return "";
        }
        String mc = minecraftVersion(gameDir, id);
        String lower = id.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("neoforge-")) {
            return "NeoForge " + mc;
        }
        if (lower.startsWith("fabric-loader-")) {
            return "Fabric " + mc;
        }
        if (lower.startsWith("quilt-loader-")) {
            return "Quilt " + mc;
        }
        if (lower.contains("-forge-")) {
            return "Forge " + mc;
        }
        return id;
    }

    /** 从版本 json 的 inheritsFrom 取原版版本号；取不到时按 id 猜测 */
    private static String minecraftVersion(Path gameDir, String id) {
        try {
            Path json = gameDir.resolve("versions").resolve(id).resolve(id + ".json");
            if (Files.isRegularFile(json)) {
                var root = com.google.gson.JsonParser.parseString(
                        Files.readString(json)).getAsJsonObject();
                if (root.has("inheritsFrom")) {
                    return root.get("inheritsFrom").getAsString();
                }
            }
        } catch (Exception ignored) {
        }
        // 兜底：从 id 里抓第一段 x.y(.z) 形式的版本号
        String cleaned = id.replaceAll("(?i)[-_ ]?(copy|副本|备份|backup)$", "");
        var m = java.util.regex.Pattern.compile("(\\d+\\.\\d+(?:\\.\\d+)?)")
                .matcher(cleaned);
        String last = cleaned;
        while (m.find()) {
            last = m.group(1);
        }
        return last;
    }
}
