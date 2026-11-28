package com.mclauncher.version;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 删除实例后的收尾：把「没有人再继承」的原版底包一并移入回收站。
 * 之前这段逻辑散落在两个页面里、条件判断也各写一遍，容易出现
 * “删了 Fabric 又冒出一个 26.3”的问题，这里统一成一处。
 */
public final class VersionCleaner {

    private VersionCleaner() {
    }

    /** @return 被清理掉的版本 id 列表 */
    public static List<String> sweepUnusedBases(Path gameDir) {
        List<String> removed = new ArrayList<>();
        Path versions = gameDir.resolve("versions");
        if (!Files.isDirectory(versions)) {
            return removed;
        }
        for (int round = 0; round < 3; round++) {
            List<Path> dirs = new ArrayList<>();
            java.util.Set<String> referenced = new java.util.HashSet<>();
            try (var stream = Files.list(versions)) {
                for (Path dir : stream.toList()) {
                    if (!Files.isDirectory(dir)) {
                        continue;
                    }
                    dirs.add(dir);
                    String id = dir.getFileName().toString();
                    String parent = parentOf(dir, id);
                    if (parent != null) {
                        referenced.add(parent);
                    }
                }
            } catch (Exception e) {
                return removed;
            }
            boolean any = false;
            for (Path dir : dirs) {
                String id = dir.getFileName().toString();
                String lower = id.toLowerCase(java.util.Locale.ROOT);
                boolean loader = lower.contains("forge") || lower.startsWith("fabric-loader-")
                        || lower.startsWith("quilt-loader-");
                if (loader || referenced.contains(id)) {
                    continue;
                }
                // 原版底包：没人继承就移入回收站
                LocalTrash.moveToTrash(gameDir, dir);
                com.mclauncher.AuditLog.write("cleanup", "removed unused base " + id);
                removed.add(id);
                any = true;
            }
            if (!any) {
                break;
            }
        }
        return removed;
    }

    private static String parentOf(Path versionDir, String id) {
        try {
            Path json = versionDir.resolve(id + ".json");
            if (!Files.isRegularFile(json)) {
                return null;
            }
            var root = com.google.gson.JsonParser.parseString(
                    Files.readString(json)).getAsJsonObject();
            return root.has("inheritsFrom") ? root.get("inheritsFrom").getAsString() : null;
        } catch (Exception e) {
            return null;
        }
    }
}
