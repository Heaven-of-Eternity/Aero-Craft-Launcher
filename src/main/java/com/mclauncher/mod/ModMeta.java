package com.mclauncher.mod;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** 读取模组 jar 的展示信息：显示名 / 版本 / 加载器 / 图标字节。用于列表卡片。 */
public final class ModMeta {

    public record Info(String name, String version, String loader, String description, byte[] icon) {
    }

    private static final Pattern JSON_STR =
            Pattern.compile("\"([A-Za-z0-9_]+)\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern TOML_STR =
            Pattern.compile("(?m)^\\s*([A-Za-z0-9_]+)\\s*=\\s*\"([^\"]*)\"");

    private ModMeta() {
    }

    public static Info read(Path jar) {
        String name = null;
        String version = null;
        String loader = null;
        String iconPath = null;
        String description = null;
        byte[] icon = null;
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry fabric = zip.getEntry("fabric.mod.json");
            if (fabric != null) {
                String json = readEntry(zip, fabric);
                Map<String, String> f = fields(json, JSON_STR);
                name = f.get("name");
                version = f.get("version");
                iconPath = f.get("icon");
                description = f.get("description");
                loader = "Fabric";
            } else {
                for (String entry : new String[]{"META-INF/neoforge.mods.toml", "META-INF/mods.toml"}) {
                    ZipEntry toml = zip.getEntry(entry);
                    if (toml != null) {
                        String text = readEntry(zip, toml);
                        Map<String, String> f = fields(text, TOML_STR);
                        name = f.get("displayName");
                        version = f.get("version");
                        iconPath = f.get("logoFile");
                        description = tripleQuoted(text, "description");
                        loader = entry.contains("neoforge") ? "NeoForge" : "Forge";
                        break;
                    }
                }
            }
            if (iconPath != null && !iconPath.isBlank()) {
                ZipEntry entry = zip.getEntry(iconPath.replaceFirst("^/", ""));
                if (entry != null) {
                    icon = readBytes(zip, entry);
                }
            }
            if (icon == null) {
                icon = scanIcon(zip);
            }
        } catch (IOException ignored) {
            // 损坏的 jar 走兜底
        }
        if (name == null || name.isBlank()) {
            name = stripExt(jar);
        }
        if (version == null || version.isBlank()) {
            version = "";
        }
        if (loader == null) {
            loader = "";
        }
        if (description == null || description.isBlank()) {
            description = "";
        }
        return new Info(name, version, loader, description.trim(), icon);
    }

    /** 解析 toml 的多行字符串（description = 三引号 ... 三引号） */
    private static String tripleQuoted(String text, String key) {
        int i = text.indexOf(key);
        while (i >= 0) {
            int quoteStart = text.indexOf("'''", i);
            if (quoteStart >= 0 && quoteStart - i < 40) {
                int quoteEnd = text.indexOf("'''", quoteStart + 3);
                if (quoteEnd > 0) {
                    return text.substring(quoteStart + 3, quoteEnd).replaceAll("[\r\n]+", " ").trim();
                }
            }
            i = text.indexOf(key, i + 1);
        }
        return null;
    }

    /** 在 jar 里找一张像图标的 png：优先 assets/<id>/icon.png，其次 logo/icon/pack。 */
    private static byte[] scanIcon(ZipFile zip) throws IOException {
        ZipEntry best = null;
        int bestScore = Integer.MIN_VALUE;
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry e = entries.nextElement();
            String n = e.getName().toLowerCase(Locale.ROOT);
            if (e.isDirectory() || !n.endsWith(".png")) {
                continue;
            }
            int score = -1;
            if (n.endsWith("/icon.png")) {
                score = 30;
            } else if (n.contains("icon")) {
                score = 20;
            } else if (n.contains("logo")) {
                score = 15;
            } else if (n.endsWith("pack.png")) {
                score = 10;
            }
            if (score > bestScore && e.getSize() < 512 * 1024) {
                bestScore = score;
                best = e;
            }
        }
        return best == null ? null : readBytes(zip, best);
    }

    private static byte[] readBytes(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream in = zip.getInputStream(entry)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static String readEntry(ZipFile zip, ZipEntry entry) throws IOException {
        return new String(readBytes(zip, entry), StandardCharsets.UTF_8);
    }

    private static Map<String, String> fields(String text, Pattern pattern) {
        Map<String, String> map = new HashMap<>();
        Matcher m = pattern.matcher(text);
        while (m.find()) {
            map.putIfAbsent(m.group(1), m.group(2));
        }
        return map;
    }

    private static String stripExt(Path jar) {
        String n = jar.getFileName().toString();
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }
}
