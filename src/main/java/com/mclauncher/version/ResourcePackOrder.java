package com.mclauncher.version;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 资源包顺序：原版按 options.txt 里 resourcePacks 的先后覆盖，
 * 这里负责读取/调整顺序（只改 resourcePacks 这一行，其余行原样保留）。
 */
public final class ResourcePackOrder {

    private ResourcePackOrder() {
    }

    public static Path optionsFile(Path gameDir) {
        return gameDir.resolve("options.txt");
    }

    /** 读取当前顺序（"vanilla" 固定在最前，不在结果里） */
    public static List<String> read(Path gameDir) {
        List<String> packs = new ArrayList<>();
        try {
            Path file = optionsFile(gameDir);
            if (!Files.isRegularFile(file)) {
                return packs;
            }
            for (String line : Files.readAllLines(file)) {
                if (line.startsWith("resourcePacks:")) {
                    String json = line.substring("resourcePacks:".length()).trim();
                    var arr = com.google.gson.JsonParser.parseString(json).getAsJsonArray();
                    for (var e : arr) {
                        String v = e.getAsString();
                        if (!"vanilla".equals(v)) {
                            packs.add(v);
                        }
                    }
                    break;
                }
            }
        } catch (Exception ignored) {
        }
        return packs;
    }

    /** 把指定资源包上移/下移一位，返回是否发生变化 */
    public static boolean move(Path gameDir, String packId, int delta) {
        List<String> packs = read(gameDir);
        int index = packs.indexOf(packId);
        if (index < 0) {
            // 允许用文件名（不带 file/ 前缀）
            for (int i = 0; i < packs.size(); i++) {
                if (packs.get(i).endsWith("/" + packId)) {
                    index = i;
                    break;
                }
            }
        }
        if (index < 0) {
            packs.add(packId);
            index = packs.size() - 1;
        }
        int target = index + delta;
        if (target < 0 || target >= packs.size()) {
            return false;
        }
        String moved = packs.remove(index);
        packs.add(target, moved);
        write(gameDir, packs);
        com.mclauncher.AuditLog.write("resourcepack",
                "order " + moved + " -> index " + target);
        return true;
    }

    /** 写回 options.txt（没有该行则追加） */
    public static void write(Path gameDir, List<String> packs) {
        try {
            Path file = optionsFile(gameDir);
            if (!Files.isRegularFile(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, "");
            }
            List<String> lines = new ArrayList<>(Files.readAllLines(file));
            var arr = new com.google.gson.JsonArray();
            arr.add("vanilla");
            for (String p : packs) {
                arr.add(p);
            }
            String line = "resourcePacks:" + arr;
            boolean replaced = false;
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).startsWith("resourcePacks:")) {
                    lines.set(i, line);
                    replaced = true;
                    break;
                }
            }
            if (!replaced) {
                lines.add(line);
            }
            Files.write(file, lines);
        } catch (Exception e) {
            com.mclauncher.AuditLog.write("resourcepack", "write failed: " + e);
        }
    }
}
