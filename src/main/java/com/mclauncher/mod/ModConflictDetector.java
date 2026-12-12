package com.mclauncher.mod;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 启动前模组冲突检测（参考 HMCL 的校验思路）：
 * 重复 modId、加载器与实例不匹配、缺失强依赖。只读 jar 元数据，不改动文件。
 */
public final class ModConflictDetector {

    /** 一条冲突：level = 错误 / 警告 */
    public record Conflict(String level, String title, String detail) {
        @Override
        public String toString() {
            return "[" + level + "] " + title + (detail.isEmpty() ? "" : "：" + detail);
        }
    }

    private record ModMeta(String id, String name, String version, String loader,
                           Map<String, Boolean> requirements) {
    }

    private static final Pattern JSON_STR =
            Pattern.compile("\"([A-Za-z0-9_]+)\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern TOML_STR =
            Pattern.compile("(?m)^\\s*([A-Za-z0-9_]+)\\s*=\\s*\"([^\"]*)\"");

    /** 嵌套 jar 里的 fabric.mod.json id */
    private static final Pattern NESTED_MOD_ID =
            Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"");

    /** JSON/TOML 里的裸 key */
    private static final Pattern JSON_KEY =
            Pattern.compile("\"([A-Za-z0-9_.\\-]+)\"\\s*:");

    private ModConflictDetector() {
    }

    /**
     * @param modsDir 模组目录
     * @param loader  实例加载器：fabric / forge / neoforge / quilt / vanilla
     */
    public static List<Conflict> scan(Path modsDir, String loader) {
        List<Conflict> conflicts = new ArrayList<>();
        List<ModMeta> mods = readAll(modsDir);
        if (mods.isEmpty()) {
            return conflicts;
        }
        String instanceLoader = loader == null ? "" : loader.toLowerCase(Locale.ROOT);

        if (instanceLoader.isBlank() || "vanilla".equals(instanceLoader)) {
            conflicts.add(new Conflict("错误", "原版实例无法加载模组",
                    "当前实例没有安装 Forge / Fabric / NeoForge，mods 里却有 " + mods.size()
                            + " 个模组。请先安装加载器，或移除这些模组。"));
            return conflicts;
        }

        Map<String, List<ModMeta>> byId = new LinkedHashMap<>();
        for (ModMeta m : mods) {
            byId.computeIfAbsent(m.id().toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(m);
        }
        // 重复安装（同 modId 多文件）不再提示：用户明确不需要这类警告

        for (ModMeta m : mods) {
            String l = m.loader();
            if (l.isEmpty()) {
                continue;
            }
            boolean ok = switch (instanceLoader) {
                case "fabric" -> l.contains("fabric");
                case "quilt" -> l.contains("fabric") || l.contains("quilt");
                case "forge" -> l.contains("forge") && !l.contains("neo");
                case "neoforge" -> l.contains("neo");
                default -> true;
            };
            if (!ok) {
                conflicts.add(new Conflict("警告", "加载器不匹配：" + m.name(),
                        "该模组是 " + l + " 版本，但实例使用的是 " + instanceLoader));
            }
        }

        Set<String> present = new HashSet<>(byId.keySet());
        present.add("minecraft");
        present.add("forge");
        present.add("neoforge");
        present.add("fabricloader");
        // Fabric Loader 0.15+ 内置提供，模组声明依赖它们并不代表缺文件
        present.add("mixinextras");
        present.add("mixinextras-fabric");
        present.add("quilt_loader");
        // Fabric 的 Jar-in-Jar：依赖经常被打包在别的模组里，不能当成"缺失"
        present.addAll(nestedModIds(modsDir));
        // 归一化索引：cloth-config2 与 cloth-config、lambdynlights_api 与 lambdynlights 视为同一个
        Set<String> presentNorm = new HashSet<>();
        for (String id : present) {
            presentNorm.add(normalizeModId(id));
        }
        for (ModMeta m : mods) {
            for (Map.Entry<String, Boolean> req : m.requirements().entrySet()) {
                if (!Boolean.TRUE.equals(req.getValue())) {
                    continue;
                }
                String dep = req.getKey().toLowerCase(Locale.ROOT);
                if (dep.contains(":") || dep.startsWith("java") || dep.startsWith("fml")
                        || dep.startsWith("fabric-") || present.contains(dep)
                        || presentNorm.contains(normalizeModId(dep))) {
                    continue;
                }
                // 缺前置只作提示：加载器/运行时可能自带，或玩家可以后补，
                // HMCL 也不会因此阻止启动
                conflicts.add(new Conflict("警告", "缺少前置：" + dep,
                        m.name() + " 依赖 " + dep + "，但 mods 目录里没有它"));
            }
        }
        return conflicts;
    }

    /** 冲突列表转成可读文本（弹窗 / 导出共用） */
    public static String describe(List<Conflict> conflicts) {
        StringBuilder sb = new StringBuilder();
        for (Conflict c : conflicts) {
            sb.append("· ").append(c.level()).append("｜").append(c.title()).append('\n')
                    .append("   ").append(c.detail()).append('\n');
        }
        return sb.toString().trim();
    }

    /** id 归一化：去掉分隔符、尾部数字与 api/core/base/common 这类后缀 */
    private static String normalizeModId(String id) {
        if (id == null) {
            return "";
        }
        String s = id.toLowerCase(Locale.ROOT)
                .replace("-", "").replace("_", "")
                .replaceAll("[0-9]+$", "")
                .replaceAll("(api|core|base|common)$", "");
        return s;
    }

    /** 扫描所有 jar 内的嵌套模组（META-INF/jars/*.jar），收集它们的 modId */
    private static Set<String> nestedModIds(Path modsDir) {
        Set<String> ids = new HashSet<>();
        if (modsDir == null || !Files.isDirectory(modsDir)) {
            return ids;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(modsDir, "*.jar")) {
            for (Path jar : stream) {
                try (ZipFile zf = new ZipFile(jar.toFile())) {
                    var entries = zf.entries();
                    while (entries.hasMoreElements()) {
                        ZipEntry e = entries.nextElement();
                        String name = e.getName();
                        if (!name.endsWith(".jar") || !name.contains("jars/")) {
                            continue;
                        }
                        java.io.File tmpJar = null;
                        try (var in = zf.getInputStream(e)) {
                            tmpJar = toTemp(in);
                            try (ZipFile inner = new ZipFile(tmpJar)) {
                            ZipEntry fmj = inner.getEntry("fabric.mod.json");
                            if (fmj == null) {
                                continue;
                            }
                            String json = new String(inner.getInputStream(fmj).readAllBytes(),
                                    StandardCharsets.UTF_8);
                            Matcher m = NESTED_MOD_ID.matcher(json);
                            if (m.find()) {
                                ids.add(m.group(1).toLowerCase(Locale.ROOT));
                            }
                            }
                        } catch (Exception ignored) {
                        } finally {
                            if (tmpJar != null) {
                                Files.deleteIfExists(tmpJar.toPath());
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (IOException ignored) {
        }
        return ids;
    }

    /** 嵌套 jar 不能直接从 ZipFile 读，先落到临时文件 */
    private static java.io.File toTemp(InputStream in) throws IOException {
        java.io.File tmp = java.io.File.createTempFile("acl-jij", ".jar");
        tmp.deleteOnExit();   // 兜底：正常路径在 finally 里删除
        Files.copy(in, tmp.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return tmp;
    }

    private static List<ModMeta> readAll(Path modsDir) {
        List<ModMeta> list = new ArrayList<>();
        if (modsDir == null || !Files.isDirectory(modsDir)) {
            return list;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(modsDir, "*.jar")) {
            for (Path jar : stream) {
                ModMeta meta = readMeta(jar);
                if (meta != null) {
                    list.add(meta);
                }
            }
        } catch (IOException ignored) {
            // 目录不可读按无模组处理
        }
        return list;
    }

    private static ModMeta readMeta(Path jar) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry fabric = zip.getEntry("fabric.mod.json");
            if (fabric != null) {
                String json = read(zip, fabric);
                Map<String, String> fields = jsonFields(json);
                Map<String, Boolean> reqs = new HashMap<>();
                for (String dep : jsonObjectKeys(json, "depends")) {
                    reqs.put(dep, Boolean.TRUE);
                }
                return new ModMeta(or(fields.get("id"), stripExt(jar)),
                        or(fields.get("name"), or(fields.get("id"), stripExt(jar))),
                        or(fields.get("version"), "?"), "fabric", reqs);
            }
            for (String entry : List.of("META-INF/neoforge.mods.toml", "META-INF/mods.toml")) {
                ZipEntry toml = zip.getEntry(entry);
                if (toml != null) {
                    String text = read(zip, toml);
                    Map<String, String> fields = tomlFields(text);
                    return new ModMeta(or(fields.get("modId"), stripExt(jar)),
                            or(fields.get("displayName"), or(fields.get("modId"), stripExt(jar))),
                            or(fields.get("version"), "?"),
                            entry.contains("neoforge") ? "neoforge" : "forge",
                            tomlMandatoryDeps(text));
                }
            }
        } catch (Exception ignored) {
            // 损坏的 jar 跳过
        }
        return null;
    }

    private static String read(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream in = zip.getInputStream(entry)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return out.toString(StandardCharsets.UTF_8);
        }
    }

    private static Map<String, String> jsonFields(String json) {
        Map<String, String> map = new HashMap<>();
        Matcher m = JSON_STR.matcher(json);
        while (m.find()) {
            map.putIfAbsent(m.group(1), m.group(2));
        }
        return map;
    }

    private static Map<String, String> tomlFields(String toml) {
        Map<String, String> map = new HashMap<>();
        Matcher m = TOML_STR.matcher(toml);
        while (m.find()) {
            map.putIfAbsent(m.group(1), m.group(2));
        }
        return map;
    }

    private static List<String> jsonObjectKeys(String json, String key) {
        List<String> keys = new ArrayList<>();
        int i = json.indexOf('"' + key + '"');
        if (i < 0) {
            return keys;
        }
        int brace = json.indexOf('{', i);
        if (brace < 0) {
            return keys;
        }
        int depth = 0;
        int end = brace;
        for (; end < json.length(); end++) {
            char c = json.charAt(end);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    break;
                }
            }
        }
        String body = json.substring(brace + 1, Math.min(end, json.length()));
        Matcher m = JSON_KEY.matcher(body);
        while (m.find()) {
            keys.add(m.group(1));
        }
        return keys;
    }

    private static Map<String, Boolean> tomlMandatoryDeps(String toml) {
        Map<String, Boolean> deps = new HashMap<>();
        String[] blocks = toml.split("\\[\\[dependencies");
        for (int i = 1; i < blocks.length; i++) {
            Map<String, String> fields = tomlFields(blocks[i]);
            String modId = fields.get("modId");
            if (modId != null && !modId.isBlank()) {
                deps.put(modId, "true".equalsIgnoreCase(fields.get("mandatory")));
            }
        }
        return deps;
    }

    private static String or(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String stripExt(Path jar) {
        String n = jar.getFileName().toString();
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }
}
