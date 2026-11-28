package com.mclauncher;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** 未捕获异常转储：写 logs/crash-时间.txt，便于用户反馈问题时直接发文件 */
public final class CrashReporter {

    private CrashReporter() {
    }

    public static void install() {
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> write(error));
        Thread.currentThread().setUncaughtExceptionHandler((thread, error) -> write(error));
    }

    public static Path write(Throwable error) {
        try {
            Path dir = AppHome.home().resolve("logs");
            Files.createDirectories(dir);
            Path file = dir.resolve("crash-"
                    + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                    + ".txt");
            StringWriter sw = new StringWriter();
            sw.append("time: ").append(LocalDateTime.now().toString()).append('\n')
                    .append("version: ").append(AppInfo.VERSION).append('\n')
                    .append("java: ").append(System.getProperty("java.version")).append('\n')
                    .append("os: ").append(System.getProperty("os.name")).append(' ')
                    .append(System.getProperty("os.version")).append('\n')
                    .append("thread: ").append(Thread.currentThread().getName()).append("\n\n");
            error.printStackTrace(new PrintWriter(sw));
            Files.writeString(file, sw.toString());
            AuditLog.write("crash", "uncaught -> " + file.getFileName());
            return file;
        } catch (Exception ignored) {
            return null;
        }
    }
}
