package com.mclauncher;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * 旧名称数据目录安全迁移。
 * 首次启动时若检测到旧名称数据目录存在且新目录（%APPDATA%\ACL\）不存在，
 * 将旧目录整体迁移到新目录；迁移只执行一次，用标记文件 .migrated-from-<旧目录名> 表示完成。
 * 迁移失败时回退继续使用旧目录（不丢用户配置），并在日志说明原因。
 */
public final class DataMigrator {

    /** Windows 用户漫游数据根目录（%APPDATA%） */
    private static final Path APP_DATA = Paths.get(
            System.getenv("APPDATA") != null
                    ? System.getenv("APPDATA")
                    : System.getProperty("user.home") + "\\AppData\\Roaming");

    /** 新数据目录：%APPDATA%\ACL\ */
    public static final Path NEW_DATA_DIR = APP_DATA.resolve(AppInfo.SHORT);

    /** 历史旧名称候选目录（按声明顺序取第一个实际存在的迁移） */
    private static final List<String> OLD_DIR_NAMES = List.of(
            "MinecraftLauncher", "MCLauncher", "mclauncher", "MCL", "Minecraft Launcher", "TestPackB");

    private DataMigrator() {
    }

    /**
     * 迁移入口：启动时调用一次。
     *
     * @return 迁移结果描述（无需迁移时返回 null）
     */
    public static String migrateIfNeeded() {
        // 新目录已存在：视为已完成（标记文件也位于新目录内），不再迁移
        if (Files.exists(NEW_DATA_DIR)) {
            return null;
        }
        Path oldDir = findOldDir();
        if (oldDir == null) {
            return null;
        }
        try {
            // 优先整目录移动（同卷原子操作）；失败则复制后删除旧目录
            try {
                Files.move(oldDir, NEW_DATA_DIR);
            } catch (IOException moveEx) {
                copyRecursively(oldDir, NEW_DATA_DIR);
                // 旧目录删除失败不影响迁移结果（新目录已完整），仅记日志
                try {
                    deleteRecursively(oldDir);
                } catch (IOException deleteEx) {
                    System.err.println("[ACL] 旧目录删除失败（新目录已完整）：" + deleteEx.getMessage());
                }
            }
            // 迁移只做一次：写入标记文件
            Path marker = NEW_DATA_DIR.resolve(".migrated-from-" + oldDir.getFileName());
            Files.writeString(marker, "migrated from " + oldDir + "\n", StandardCharsets.UTF_8);
            String msg = "migrated from " + oldDir;
            System.out.println("[ACL] " + msg);
            return msg;
        } catch (Exception e) {
            // 迁移失败：回退继续使用旧目录，绝不丢用户数据；清理可能残留的新目录
            cleanupPartialNewDir();
            String msg = "数据迁移失败，回退继续使用旧目录 " + oldDir + "：" + e.getMessage();
            System.err.println("[ACL] " + msg);
            return msg;
        }
    }

    private static Path findOldDir() {
        for (String name : OLD_DIR_NAMES) {
            Path p = APP_DATA.resolve(name);
            if (Files.isDirectory(p)) {
                return p;
            }
        }
        return null;
    }

    /** 整目录递归复制 */
    private static void copyRecursively(Path src, Path dst) throws IOException {
        try (Stream<Path> stream = Files.walk(src)) {
            for (Path p : (Iterable<Path>) stream.sorted()::iterator) {
                Path target = dst.resolve(src.relativize(p));
                if (Files.isDirectory(p)) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(p, target);
                }
            }
        }
    }

    /** 递归删除（仅用于迁移失败后清理残留，或复制迁移成功后删除旧目录） */
    private static void deleteRecursively(Path dir) throws IOException {
        if (Files.exists(dir)) {
            try (Stream<Path> stream = Files.walk(dir)) {
                for (Path p : (Iterable<Path>) stream.sorted(Comparator.reverseOrder())::iterator) {
                    Files.deleteIfExists(p);
                }
            }
        }
    }

    /** 迁移失败时清理可能残留的新目录（数据源头仍在旧目录，删除新目录不影响用户数据） */
    private static void cleanupPartialNewDir() {
        try {
            deleteRecursively(NEW_DATA_DIR);
        } catch (IOException ignored) {
            // 清理失败不影响回退，旧目录仍完整可用
        }
    }
}
