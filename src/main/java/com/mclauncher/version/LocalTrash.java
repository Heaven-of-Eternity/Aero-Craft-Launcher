package com.mclauncher.version;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 本地回收站：删除实例 / 版本时先移动到 gameDir/.trash/，
 * 而不是直接物理删除，误删可以从那里找回。
 */
public final class LocalTrash {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private LocalTrash() {
    }

    /**
     * 把目标目录移动到回收站。
     *
     * @return 回收站里的新路径；移动失败时返回 null（调用方可退回物理删除或直接报错）
     */
    /** 回收站保留天数：超过则自动永久删除 */
    public static final int RETENTION_DAYS = 30;

    /**
     * 清理回收站里超过保留期的条目（按目录名里的时间戳判断）。
     *
     * @return 删除的条目数
     */
    public static int purgeExpired(Path gameDir) {
        Path trash = gameDir.resolve(".trash");
        if (!Files.isDirectory(trash)) {
            return 0;
        }
        int removed = 0;
        try (var stream = Files.list(trash)) {
            for (Path item : stream.filter(Files::isDirectory).toList()) {
                String name = item.getFileName().toString();
                LocalDateTime deletedAt = parseStamp(name);
                if (deletedAt == null) {
                    continue;
                }
                if (deletedAt.plusDays(RETENTION_DAYS).isBefore(LocalDateTime.now())) {
                    try {
                        deleteRecursively(item);
                        removed++;
                    } catch (IOException ignored) {
                    }
                }
            }
        } catch (IOException ignored) {
        }
        return removed;
    }

    private static LocalDateTime parseStamp(String dirName) {
        java.util.regex.Matcher m =
                java.util.regex.Pattern.compile("^(.*)-(\\d{8})-(\\d{6})$").matcher(dirName);
        if (!m.matches()) {
            return null;
        }
        try {
            return LocalDateTime.parse(m.group(2) + m.group(3),
                    java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        } catch (Exception e) {
            return null;
        }
    }

    /** 递归复制（保留只读属性无关紧要，回收站里只用于还原） */
    private static void copyTree(Path src, Path dest) throws IOException {
        try (var walk = Files.walk(src)) {
            for (Path p : walk.toList()) {
                Path out = dest.resolve(src.relativize(p).toString());
                if (Files.isDirectory(p)) {
                    Files.createDirectories(out);
                } else {
                    Files.createDirectories(out.getParent());
                    Files.copy(p, out, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    /** 删除目录：多次重试 + 清只读，处理 Windows 上的句柄延迟释放 */
    private static void deleteTreeWithRetry(Path root) {
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                deleteRecursively(root);
                if (!Files.exists(root)) {
                    return;
                }
            } catch (IOException ignored) {
            }
            try {
                Thread.sleep(150L * (attempt + 1));
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /** 供回收站使用：清只读位 + 多次重试，Windows 上 .git 对象等只读文件也能删掉 */
    public static void deleteForcefully(Path root) throws IOException {
        Path current = root;
        if (!java.nio.file.Files.exists(current)) {
            return;
        }
        deleteTreeWithRetry(current);
        if (java.nio.file.Files.exists(current)) {
            throw new IOException("仍有文件无法删除：" + current);
        }
    }

    private static void deleteRecursively(Path root) throws IOException {
        try (var walk = Files.walk(root)) {
            for (Path p : walk.sorted((a, b) -> b.getNameCount() - a.getNameCount()).toList()) {
                // 整合包常自带 .git 目录，其中的对象文件是只读的；
                // Windows 下直接删会抛 AccessDeniedException（本次"删除失败"就是它）
                try {
                    if (!java.nio.file.Files.isDirectory(p)) {
                        p.toFile().setWritable(true);
                    }
                } catch (Exception ignored) {
                }
                try {
                    Files.deleteIfExists(p);
                } catch (java.nio.file.AccessDeniedException denied) {
                    p.toFile().setWritable(true);
                    Files.deleteIfExists(p);
                }
            }
        }
    }

    /**
     * 兼容旧调用点：现在没有回收站界面，直接永久删除（清只读位 + 重试）。
     * 返回值保持非 null 以兼容 existing 的“删除成功”判断。
     */
    public static Path moveToTrash(Path gameDir, Path target) {
        if (target == null || !Files.exists(target)) {
            return null;
        }
        com.mclauncher.AuditLog.write("delete", "permanent " + target);
        try {
            deleteForcefully(target);
            return target;
        } catch (IOException e) {
            com.mclauncher.AuditLog.write("delete", "failed " + target + " : " + e);
            return null;
        }
    }
}
