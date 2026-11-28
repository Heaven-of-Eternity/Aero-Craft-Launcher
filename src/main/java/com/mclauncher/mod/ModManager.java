package com.mclauncher.mod;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 3.5 Mod 管理：列出版本 mods 目录中的 jar，解析 mods.toml / fabric.mod.json
 * 元数据；.disabled 后缀实现启停（重命名，不删除文件）。
 * 借鉴 PCL ModBase / ModLoader 的 Mod 信息读取与启停逻辑（Java 移植）。
 */
public final class ModManager {

    /** 单个 Mod 信息 */
    public record ModInfo(String fileName, Path file, String name, String version,
                          String loader, boolean enabled) {

        public boolean isDisabled() {
            return fileName.endsWith(".disabled");
        }
    }

    private ModManager() {
    }

    /**
     * 列出 mods 目录下的全部 Mod（含已禁用 .jar.disabled），按启用状态与文件名排序。
     *
     * @param modsDir mods 目录（版本隔离时传 versions/{id}/mods，否则传游戏目录/mods）
     */
    /** 元数据缓存：key = 文件路径 + 大小 + 修改时间，第二次进入实例直接命中 */
    private static final java.util.Map<String, String[]> META_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static List<ModInfo> listMods(Path modsDir) {
        List<ModInfo> mods = new ArrayList<>();
        if (modsDir == null || !Files.isDirectory(modsDir)) {
            return mods;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(modsDir,
                "*.jar*")) {
            for (Path p : stream) {
                if (!Files.isRegularFile(p)) {
                    continue;
                }
                String fileName = p.getFileName().toString();
                if (fileName.endsWith(".disabled") && !fileName.endsWith(".jar.disabled")) {
                    continue;
                }
                boolean enabled = !fileName.endsWith(".disabled");
                String jarName = enabled ? fileName
                        : fileName.substring(0, fileName.length() - ".disabled".length());
                // 读取 jar 元数据
                String cacheKey = p.toString() + "|" + Files.size(p) + "|" + Files.getLastModifiedTime(p);
                String[] meta = META_CACHE.get(cacheKey);
                if (meta == null) {
                    meta = readMeta(p, jarName);
                    META_CACHE.put(cacheKey, meta);
                }
                mods.add(new ModInfo(fileName, p, meta[0], meta[1], meta[2], enabled));
            }
        } catch (IOException ignored) {
            // 目录读取失败返回已解析部分
        }
        mods.sort(Comparator.comparing(ModInfo::enabled).reversed()
                .thenComparing(ModInfo::fileName));
        return mods;
    }

    /** 物理删除 Mod 文件（含 .jar 与 .disabled 后缀）。调用方须先弹确认提示。 */
    public static void delete(ModInfo mod) throws IOException {
        Path file = mod.file();
        if (!Files.exists(file)) {
            throw new IOException("Mod 文件不存在：" + file);
        }
        Files.delete(file);
    }

    /**
     * 切换 Mod 启停：enabled→false 重命名为 xxx.jar.disabled，反之恢复为 xxx.jar。
     * 不删除任何文件。
     *
     * @return 切换后的新状态（true=启用）
     */
    public static boolean toggle(ModInfo mod) throws IOException {
        Path src = mod.file();
        if (!Files.exists(src)) {
            throw new IOException("Mod 文件不存在：" + src);
        }
        String name = src.getFileName().toString();
        Path dst = src.resolveSibling(mod.isDisabled()
                ? name.substring(0, name.length() - ".disabled".length())
                : name + ".disabled");
        if (Files.exists(dst)) {
            throw new IOException("目标文件已存在，无法切换：" + dst);
        }
        Files.move(src, dst);
        return mod.isDisabled();
    }

    /** 读取 jar 内 mods.toml（Forge/NeoForge）或 fabric.mod.json 的名称与版本 */
    private static String[] readMeta(Path jar, String jarName) {
        String name = stripJarExt(jarName);
        String version = "";
        String loader = "未知";
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry forge = zip.getEntry("META-INF/mods.toml");
            if (forge != null) {
                loader = "Forge";
                String toml = readEntry(zip, forge);
                String displayName = tomlValue(toml, "displayName");
                if (displayName != null) {
                    name = displayName;
                }
                String ver = tomlValue(toml, "version");
                if (ver != null) {
                    version = ver;
                }
            } else {
                ZipEntry fabric = zip.getEntry("fabric.mod.json");
                if (fabric != null) {
                    loader = "Fabric";
                    try {
                        JsonObject json = JsonParser.parseString(readEntry(zip, fabric))
                                .getAsJsonObject();
                        if (json.has("name")) {
                            name = json.get("name").getAsString();
                        }
                        if (json.has("version")) {
                            version = json.get("version").getAsString();
                        }
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (IOException ignored) {
            // 无法读取 jar 时使用文件名
        }
        return new String[]{name, version, loader};
    }

    private static String readEntry(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream in = zip.getInputStream(entry)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** 从 TOML 片段提取 key = "value"（支持引号与裸值） */
    private static String tomlValue(String toml, String key) {
        String pattern = "^(?i)\\s*" + java.util.regex.Pattern.quote(key) + "\\s*=\\s*(.+)$";
        for (String line : toml.split("\n")) {
            if (line.matches(pattern)) {
                String val = line.replaceFirst(pattern, "$1").trim();
                if (val.length() >= 2 && val.startsWith("\"") && val.endsWith("\"")) {
                    return val.substring(1, val.length() - 1);
                }
                if (val.length() >= 2 && val.startsWith("'") && val.endsWith("'")) {
                    return val.substring(1, val.length() - 1);
                }
                return val;
            }
        }
        return null;
    }

    private static String stripJarExt(String name) {
        return name.endsWith(".jar") ? name.substring(0, name.length() - 4) : name;
    }
}
