package com.mclauncher;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 启动器日志：写入 ACL-data/logs/audit.log，带等级过滤、按年龄清理与打包导出。
 */
public final class AuditLog {

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("MM-dd HH:mm:ss");
    private static final DateTimeFormatter FULL =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static volatile String level = "INFO";

    private AuditLog() {
    }

    /** 设置最低日志等级；WARN/ERROR 时只保留错误与崩溃相关记录 */
    public static void setLevel(String value) {
        level = value == null || value.isBlank()
                ? "INFO" : value.trim().toUpperCase(Locale.ROOT);
    }

    public static String getLevel() {
        return level;
    }

    public static Path dir() {
        return AppHome.home().resolve("logs");
    }

    private static boolean shouldWrite(String tag) {
        return switch (level) {
            case "WARN", "ERROR" -> "error".equals(tag) || "crash".equals(tag);
            default -> true;
        };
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

    /** WARN/ERROR 最多保留 3 天；滚动文件超过 3 天一并删除 */
    /**
     * 把既有日志（含轮转文件）按当前脱敏规则重写一遍。
     * 修复脱敏规则后，旧日志里的明文用户名/UUID 不能继续留着。
     */
    public static void scrubExisting() {
        Path logs = dir();
        java.util.List<Path> targets = new java.util.ArrayList<>();
        try (var stream = Files.list(logs)) {
            for (Path file : stream.toList()) {
                targets.add(file);
            }
        } catch (Exception ignored) {
        }
        Path base = com.mclauncher.AppHome.home();
        for (String extra : new String[]{"game-launch.log", "download-errors.log"}) {
            targets.add(base.resolve(extra));
        }
        for (Path file : targets) {
            try {
                String name = file.getFileName().toString();
                boolean audit = name.startsWith("audit.log");
                boolean launcherLog = name.equals("game-launch.log")
                        || name.equals("download-errors.log");
                if ((!audit && !launcherLog) || !Files.isRegularFile(file)) {
                    continue;
                }
                if (Files.size(file) > 32L * 1024 * 1024) {
                    continue;
                }
                List<String> lines = Files.readAllLines(file,
                        java.nio.charset.StandardCharsets.UTF_8);
                boolean changed = false;
                List<String> out = new java.util.ArrayList<>(lines.size());
                for (String line : lines) {
                    String clean = sanitize(line);
                    if (!clean.equals(line)) {
                        changed = true;
                    }
                    out.add(clean);
                }
                if (changed) {
                    Path tmp = file.resolveSibling(file.getFileName() + ".scrub");
                    Files.write(tmp, out, java.nio.charset.StandardCharsets.UTF_8);
                    Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (Exception e) {
                System.err.println("日志脱敏失败（" + file.getFileName() + "）：" + e.getMessage());
            }
        }
    }

    public static void cleanupOld() {
        try {
            Path dir = dir();
            if (!Files.isDirectory(dir)) {
                return;
            }
            LocalDateTime cutoff = LocalDateTime.now().minusDays(3);
            java.time.Instant cut = cutoff.atZone(java.time.ZoneId.systemDefault()).toInstant();
            try (var stream = Files.list(dir)) {
                for (Path p : stream.toList()) {
                    String name = p.getFileName().toString();
                    if (name.matches("audit\\.log\\.\\d+")
                            && Files.getLastModifiedTime(p).toInstant().isBefore(cut)) {
                        Files.deleteIfExists(p);
                    }
                }
            }
            Path log = dir.resolve("audit.log");
            if (!Files.isRegularFile(log)) {
                return;
            }
            List<String> kept = new ArrayList<>();
            for (String line : Files.readAllLines(log, StandardCharsets.UTF_8)) {
                LocalDateTime ts = parseTime(line);
                if (ts == null || ts.isAfter(cutoff)) {
                    kept.add(line);
                }
            }
            Files.write(log, kept, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (Exception ignored) {
        }
    }

    private static LocalDateTime parseTime(String line) {
        try {
            if (line.length() < 14) {
                return null;
            }
            LocalDateTime t = LocalDateTime.parse(line.substring(0, 14),
                    DateTimeFormatter.ofPattern("MM-dd HH:mm:ss"));
            return t.withYear(LocalDate.now().getYear());
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 脱敏：审计日志里可能出现完整启动命令，绝不能落盘 accessToken/refreshToken。
     */
    static String sanitize(String message) {
        if (message == null || message.isEmpty()) {
            return message;
        }
        String s = message;
        s = s.replaceAll("(--accessToken\\s+)(\\S+)", "$1***");
        s = s.replaceAll("(-DaccessToken=)(\\S+)", "$1***");
        s = s.replaceAll("(--refreshToken\\s+)(\\S+)", "$1***");
        s = s.replaceAll("(?i)(\"accessToken\"\\s*:\\s*\")([^\"]*)(\")", "$1***$3");
        s = s.replaceAll("(?i)(\"refreshToken\"\\s*:\\s*\")([^\"]*)(\")", "$1***$3");
        s = s.replaceAll("(?i)(accessToken=)([^\\s&\"]+)", "$1***");
        s = s.replaceAll("(?i)(refreshToken=)([^\\s&\"]+)", "$1***");
        s = s.replaceAll("(?i)(Bearer\\s+)([A-Za-z0-9._~+/-]+=*)", "$1***");
        s = s.replaceAll("(?i)(--username\\s+)(\\S+)", "$1***");
        s = s.replaceAll("(?i)(--uuid\\s+)(\\S+)", "$1***");
        s = s.replaceAll("(?i)(-Duser\\.name=)(\\S+)", "$1***");
        s = s.replaceAll("(?i)(-Duser\\.name=)(\\S+)", "$1***");
        s = s.replaceAll("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}",
                "***JWT***");
        return s;
    }

    /** 仅 DEBUG 级别落盘，用于高频监视日志 */
    public static void debug(String tag, String message) {
        if (!"DEBUG".equals(getLevel())) {
            return;
        }
        write(tag, message);
    }

    public static void write(String tag, String message) {
        if (!shouldWrite(tag)) {
            return;
        }
        try {
            Path dir = dir();
            Files.createDirectories(dir);
            Path log = dir.resolve("audit.log");
            rotateIfNeeded(dir, log);
            Files.writeString(log,
                    LocalDateTime.now().format(TIME) + " [" + tag + "] "
                            + sanitize(message)
                            + System.lineSeparator(),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception ignored) {
        }
    }

    /** 打包日志与诊断信息到 zip：日志、崩溃报告、各实例 latest.log、环境摘要 */
    public static void exportBundle(Path zipFile, Path gameDir) throws IOException {
        Path logs = dir();
        Files.createDirectories(logs);
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(zipFile))) {
            putText(zip, "环境摘要.txt", environmentSummary(gameDir));
            try (var stream = Files.list(logs)) {
                for (Path p : stream.sorted(Comparator.comparing(Path::toString)).toList()) {
                    if (!Files.isRegularFile(p)) {
                        continue;
                    }
                    String name = p.getFileName().toString();
                    if (name.endsWith(".log") || name.endsWith(".txt")) {
                        putFile(zip, "启动器日志/" + name, p, 8L * 1024 * 1024);
                    }
                }
            }
            // 主目录下的启动/下载日志也要进包（之前在 logs/ 之外，导出时会漏）
            Path base = com.mclauncher.AppHome.home();
            for (String extra : new String[]{"game-launch.log", "download-errors.log"}) {
                Path file = base.resolve(extra);
                if (Files.isRegularFile(file)) {
                    putFile(zip, "启动器日志/" + extra, file, 8L * 1024 * 1024);
                }
            }
            if (gameDir != null && Files.isDirectory(gameDir.resolve("versions"))) {
                try (var versions = Files.list(gameDir.resolve("versions"))) {
                    for (Path ver : versions.toList()) {
                        Path latest = ver.resolve("logs").resolve("latest.log");
                        if (Files.isRegularFile(latest)) {
                            putFile(zip, "实例日志/" + ver.getFileName() + "/latest.log",
                                    latest, 4L * 1024 * 1024);
                        }
                        Path crashes = ver.resolve("crash-reports");
                        if (Files.isDirectory(crashes)) {
                            try (var cr = Files.list(crashes)) {
                                for (Path c : cr.toList()) {
                                    if (Files.isRegularFile(c)) {
                                        putFile(zip, "崩溃报告/" + ver.getFileName()
                                                + "/" + c.getFileName(), c, 4L * 1024 * 1024);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static String environmentSummary(Path gameDir) {
        StringBuilder sb = new StringBuilder();
        sb.append("Aero Craft Launcher 日志包").append('\n');
        sb.append("生成时间: ").append(LocalDateTime.now().format(FULL)).append('\n');
        sb.append("日志等级: ").append(level).append('\n');
        sb.append("操作系统: ").append(System.getProperty("os.name")).append(' ')
                .append(System.getProperty("os.version")).append(' ')
                .append(System.getProperty("os.arch")).append('\n');
        sb.append("Java: ").append(System.getProperty("java.version")).append(' ')
                .append(System.getProperty("java.vendor")).append('\n');
        sb.append("JVM: ").append(System.getProperty("java.vm.name")).append('\n');
        sb.append("内存: 最大 ").append(Runtime.getRuntime().maxMemory() / 1048576)
                .append(" MB，当前 ").append(Runtime.getRuntime().totalMemory() / 1048576)
                .append(" MB\n");
        sb.append("启动器目录: ").append(AppHome.home().toAbsolutePath()).append('\n');
        sb.append("游戏目录: ").append(gameDir == null ? "未配置" : gameDir).append('\n');
        sb.append("CPU: ").append(Runtime.getRuntime().availableProcessors()).append(" 核\n");
        return sb.toString();
    }

    private static void putText(ZipOutputStream zip, String name, String text) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static void putFile(ZipOutputStream zip, String name, Path file, long limit)
            throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            zip.putNextEntry(new ZipEntry(name));
            byte[] buf = new byte[8192];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0 && total < limit) {
                int len = (int) Math.min(n, limit - total);
                zip.write(buf, 0, len);
                total += len;
            }
            zip.closeEntry();
        }
    }
}
