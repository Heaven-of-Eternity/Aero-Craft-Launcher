package com.mclauncher.crash;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** 崩溃 / 冲突日志导出：把分析结论、启动日志尾部、游戏日志写到 crash-reports 目录。 */
public final class CrashLogExporter {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private CrashLogExporter() {
    }

    /**
     * 导出一份崩溃报告。
     *
     * @param gameDir 游戏目录（报告写到 gameDir/crash-reports）
     * @param title   报告标题（如“模组冲突”“游戏崩溃”）
     * @param detail  分析结论 / 冲突列表
     * @param tail    启动日志尾部（可为空）
     * @return 生成的报告文件
     */
    public static Path export(Path gameDir, String title, String detail, List<String> tail)
            throws IOException {
        Path dir = gameDir.resolve("crash-reports");
        Files.createDirectories(dir);
        Path file = dir.resolve("ACL-" + title.replaceAll("[\\\\/:*?\"<>| ]", "-")
                + "-" + LocalDateTime.now().format(STAMP) + ".txt");

        StringBuilder sb = new StringBuilder();
        sb.append("ACL 崩溃报告\n");
        sb.append("时间: ").append(LocalDateTime.now()).append('\n');
        sb.append("类型: ").append(title).append('\n');
        sb.append("游戏目录: ").append(gameDir).append('\n');
        sb.append("Java: ").append(System.getProperty("java.version")).append('\n');
        sb.append("系统: ").append(System.getProperty("os.name")).append(' ')
                .append(System.getProperty("os.version")).append(" / ")
                .append(System.getProperty("os.arch")).append('\n');
        sb.append("\n===== 分析结论 =====\n").append(detail).append('\n');

        if (tail != null && !tail.isEmpty()) {
            sb.append("\n===== 启动日志（最后 ").append(tail.size()).append(" 行）=====\n");
            for (String line : tail) {
                sb.append(line).append('\n');
            }
        }

        Path latest = gameDir.resolve("logs").resolve("latest.log");
        if (Files.isRegularFile(latest)) {
            sb.append("\n===== logs/latest.log =====\n");
            List<String> lines = Files.readAllLines(latest, StandardCharsets.UTF_8);
            int from = Math.max(0, lines.size() - 400);
            for (int i = from; i < lines.size(); i++) {
                sb.append(lines.get(i)).append('\n');
            }
        }
        Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
        return file;
    }
}
