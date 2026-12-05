package com.mclauncher.server;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** servers.dat 读写：保留未知字段，写前备份。 */
public final class ServerList {

    public record Entry(String name, String ip, String icon) {
        public Entry {
            name = name == null ? "" : name;
            ip = ip == null ? "" : ip;
            icon = icon == null ? "" : icon;
        }
    }

    private ServerList() {
    }

    public static Path file(Path gameDir) {
        return gameDir.resolve("servers.dat");
    }

    public static List<Entry> load(Path gameDir) {
        Path f = file(gameDir);
        if (!Files.isRegularFile(f)) {
            return new ArrayList<>();
        }
        try (InputStream in = Files.newInputStream(f)) {
            return parse(Nbt.read(in));
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Entry> parse(Map<String, Object> root) {
        List<Entry> out = new ArrayList<>();
        Object servers = root.get("servers");
        if (!(servers instanceof List<?> list)) {
            return out;
        }
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> m)) {
                continue;
            }
            out.add(new Entry(str(m.get("name")), str(m.get("ip")), str(m.get("icon"))));
        }
        return out;
    }

    private static String str(Object value) {
        return value instanceof String s ? s : "";
    }

    public static void save(Path gameDir, List<Entry> entries) throws IOException {
        Path f = file(gameDir);
        Map<String, Object> root = new LinkedHashMap<>();
        if (Files.isRegularFile(f)) {
            try (InputStream in = Files.newInputStream(f)) {
                root.putAll(Nbt.read(in));
            } catch (Exception ignored) {
                // 旧文件损坏：直接重建，但仍保留备份
            }
            Files.copy(f, f.resolveSibling("servers.dat.bak"),
                    StandardCopyOption.REPLACE_EXISTING);
        }
        List<Object> servers = new ArrayList<>();
        for (Entry e : entries) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", e.name());
            m.put("ip", e.ip());
            if (!e.icon().isBlank()) {
                m.put("icon", e.icon());
            }
            servers.add(m);
        }
        root.put("servers", servers);
        Files.createDirectories(f.getParent());
        try (var out = Files.newOutputStream(f)) {
            Nbt.write(out, root);
        }
    }
}
