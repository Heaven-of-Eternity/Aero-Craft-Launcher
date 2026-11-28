package com.mclauncher.version;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/** 从版本 json 判断实例使用的加载器（fabric / forge / neoforge / quilt / vanilla）。 */
public final class LoaderDetector {

    private LoaderDetector() {
    }

    public static String detect(Path versionDir, String versionId) {
        if (versionDir == null || !Files.isDirectory(versionDir)) {
            return "vanilla";
        }
        Path json = versionDir.resolve(versionId + ".json");
        if (!Files.isRegularFile(json)) {
            // 退化：取目录里第一个 json
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(versionDir, "*.json")) {
                for (Path p : stream) {
                    json = p;
                    break;
                }
            } catch (IOException ignored) {
                return "vanilla";
            }
        }
        if (!Files.isRegularFile(json)) {
            return "vanilla";
        }
        try {
            String text = Files.readString(json, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
            if (text.contains("neoforge")) {
                return "neoforge";
            }
            if (text.contains("fabric-loader") || text.contains("net.fabricmc.loader")) {
                return "fabric";
            }
            if (text.contains("quilt-loader") || text.contains("org.quiltmc")) {
                return "quilt";
            }
            if (text.contains("net.minecraftforge") || text.contains("forge")) {
                return "forge";
            }
        } catch (IOException ignored) {
            // 读不出来按原版处理
        }
        return "vanilla";
    }

    /** 用于日志展示的显示名 */
    public static String displayName(String loader) {
        return switch (loader == null ? "" : loader) {
            case "fabric" -> "Fabric";
            case "forge" -> "Forge";
            case "neoforge" -> "NeoForge";
            case "quilt" -> "Quilt";
            default -> "原版";
        };
    }

    /** 版本是否隔离（存在 versions/<id>/mods 时优先用它） */
    public static Path modsDir(Path gameDir, String versionId) {
        Path isolated = gameDir.resolve("versions").resolve(versionId).resolve("mods");
        if (Files.isDirectory(isolated)) {
            return isolated;
        }
        // 加载器实例（forge/fabric/neoforge…）即使没有 mods 目录，也**不能**回退到全局目录：
        // 全局 mods/ 里通常是另一套加载器的模组（例如 Forge 实例读到 Fabric 模组），
        // 会误报"缺少前置"。只有纯原版实例才共用全局目录。
        String loader = detect(gameDir.resolve("versions").resolve(versionId), versionId);
        if (!"vanilla".equals(loader)) {
            return isolated;
        }
        return gameDir.resolve("mods");
    }

    public static List<String> knownLoaders() {
        return List.of("fabric", "forge", "neoforge", "quilt", "vanilla");
    }
}
