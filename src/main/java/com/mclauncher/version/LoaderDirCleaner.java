package com.mclauncher.version;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 清理"加载器中间目录"（fabric-loader-… / quilt-loader-…）。
 * 这些目录由安装加载器时生成，实例列表不展示；反复安装会不断堆积。
 * 只删除同时满足以下条件的目录，避免误删正在使用的实例：
 * <ul>
 *   <li>名字以 fabric-loader- / quilt-loader- 开头；</li>
 *   <li>目录下没有 mods/ 或 mods 为空；</li>
 *   <li>没有任何其它版本的 inheritsFrom 指向它。</li>
 * </ul>
 */
public final class LoaderDirCleaner {

    private LoaderDirCleaner() {
    }

    public record Result(List<String> removed, long bytes) {
    }

    /** 找出可删除的目录（不执行删除） */
    public static List<Path> candidates(Path gameDir) {
        List<Path> out = new ArrayList<>();
        Path versions = gameDir.resolve("versions");
        if (!Files.isDirectory(versions)) {
            return out;
        }
        java.util.Set<String> referenced = new java.util.HashSet<>();
        List<Path> dirs = new ArrayList<>();
        try (var stream = Files.list(versions)) {
            for (Path dir : stream.filter(Files::isDirectory).toList()) {
                dirs.add(dir);
                String id = dir.getFileName().toString();
                Path json = dir.resolve(id + ".json");
                if (!Files.isRegularFile(json)) {
                    continue;
                }
                try {
                    var root = com.google.gson.JsonParser.parseString(
                            Files.readString(json)).getAsJsonObject();
                    if (root.has("inheritsFrom")) {
                        referenced.add(root.get("inheritsFrom").getAsString());
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (IOException e) {
            return out;
        }
        for (Path dir : dirs) {
            String id = dir.getFileName().toString().toLowerCase(Locale.ROOT);
            boolean loaderDir = id.startsWith("fabric-loader-") || id.startsWith("quilt-loader-");
            if (!loaderDir) {
                continue;
            }
            if (referenced.contains(dir.getFileName().toString())) {
                continue;
            }
            Path mods = dir.resolve("mods");
            long modCount = 0;
            if (Files.isDirectory(mods)) {
                try (var stream = Files.list(mods)) {
                    modCount = stream.count();
                } catch (IOException ignored) {
                }
            }
            if (modCount == 0) {
                out.add(dir);
            }
        }
        return out;
    }

    /** 执行清理，返回删除的数量与回收的字节数 */
    public static Result clean(Path gameDir) {
        List<String> removed = new ArrayList<>();
        long bytes = 0;
        for (Path dir : candidates(gameDir)) {
            try {
                bytes += sizeOf(dir);
                deleteTree(dir);
                removed.add(dir.getFileName().toString());
            } catch (Exception ignored) {
            }
        }
        return new Result(removed, bytes);
    }

    private static long sizeOf(Path dir) throws IOException {
        try (var walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile).mapToLong(p -> {
                try {
                    return Files.size(p);
                } catch (IOException e) {
                    return 0;
                }
            }).sum();
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        List<Path> paths;
        try (var walk = Files.walk(dir)) {
            paths = walk.sorted(java.util.Comparator.reverseOrder()).toList();
        }
        for (Path p : paths) {
            Files.deleteIfExists(p);
        }
    }
}
