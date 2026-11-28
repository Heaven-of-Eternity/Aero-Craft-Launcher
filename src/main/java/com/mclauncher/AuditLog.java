package com.mclauncher;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** 简单审计日志：把关键动作写进 ACL-data/logs/audit.log，便于排查"做了却没发生"。 */
public final class AuditLog {

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("MM-dd HH:mm:ss");

    private AuditLog() {
    }

    /** 单个日志文件上限 5MB，超出后滚动为 audit.log.1 / audit.log.2 */
    private static final long MAX_BYTES = 5L * 1024 * 1024;

    private static void rotateIfNeeded(Path dir, Path log) {
        try {
            if (!Files.isRegularFile(log) || Files.size(log) < MAX_BYTES) {
                return;
            }
            Path second = dir.resolve("audit.log.2");
            Files.deleteIfExists(second);
            Path first = dir.resolve("audit.log.1");
            if (Files.isRegularFile(first)) {
                Files.move(first, second, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            Files.move(log, first, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception ignored) {
        }
    }

    public static void write(String tag, String message) {
        try {
            Path dir = AppHome.home().resolve("logs");
            Files.createDirectories(dir);
            Path log = dir.resolve("audit.log");
            rotateIfNeeded(dir, log);
            Files.writeString(log,
                    LocalDateTime.now().format(TIME) + " [" + tag + "] " + message
                            + System.lineSeparator(),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception ignored) {
        }
    }
}
