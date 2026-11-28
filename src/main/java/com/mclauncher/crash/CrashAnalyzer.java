package com.mclauncher.crash;

import com.mclauncher.AppInfo;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 5.3 崩溃分析器：收集启动日志尾部 + hs_err_pid 崩溃日志，按规则表匹配
 * OOM / 显卡 GL / Java 不兼容等常见崩溃原因并给出建议。
 * 借鉴 PCL ModCrash 的规则匹配思路（Java 移植）。
 */
public final class CrashAnalyzer {

    /** 单个规则：关键词命中 + 原因 + 建议 */
    public record CrashRule(List<String> keywords, String cause, String suggestion) {
    }

    /** 分析结果 */
    public record CrashAnalysis(boolean crashed, String cause, String suggestion,
                                List<String> evidence) {
        public String summary() {
            if (!crashed) {
                return "[崩溃分析] 退出码非 0，但日志中未匹配到已知崩溃模式。";
            }
            return "[崩溃分析] 原因：" + cause + "；建议：" + suggestion;
        }
    }

    /** 规则表（PCL 崩溃分析规则的精简移植：OOM / GL / Java 不兼容 / 类加载 / Mod） */
    private static final List<CrashRule> RULES = List.of(
            new CrashRule(List.of("OutOfMemoryError", "There is insufficient memory",
                    "Failed to allocate memory", "unable to create native thread",
                    "GC overhead limit exceeded"),
                    "内存不足（OOM）",
                    "在「设置」页调大最大内存；若已设较大仍 OOM，请关闭不必要的后台程序后重试。"),
            // 加载器模块/补丁相关（Forge 1.20.2+ / NeoForge 的 BootstrapLauncher）
            // 必须排在显卡规则之前，否则会被误判成"显卡问题"
            new CrashRule(List.of("java.lang.module.FindException",
                    "Module .* not found",
                    "net.minecraftforge.bootstrap",
                    "BootstrapLauncher",
                    "patched Minecraft jar is missing",
                    "dev environment Minecraft jar",
                    "ModuleLayer"),
                    "加载器模块缺失 / 安装不完整",
                    "该加载器需要完整重装：到「下载」页重新安装对应加载器；"
                            + "若仍失败，请改用其它加载器版本或其它启动器。"),
            new CrashRule(List.of("OpenGL", "GLFW", "pixel format", "lwjgl",
                    "Couldn't create context", "GLXBadFBConfig"),
                    "显卡 / OpenGL 初始化失败",
                    "更新显卡驱动；核显/双显卡环境请切换独立显卡；关闭「全屏」与光影后重试。"),
            new CrashRule(List.of("UnsupportedClassVersionError",
                    "has been compiled by a more recent version of the Java Runtime",
                    "cannot be cast", "module jdk.internal"),
                    "Java 版本不兼容",
                    "该版本需要更高版本 Java，请到「设置」页切换更高版本 JDK（如 Java 21）。"),
            new CrashRule(List.of("Could not find or load main class",
                    "NoClassDefFoundError", "ClassNotFoundException"),
                    "类路径 / 库缺失",
                    "重新在「下载」页安装该版本（完整下载 libraries 与资源），或检查版本完整性。"),
            new CrashRule(List.of("mods.toml", "fabric.mod.json", "Missing mods",
                    "ModResolutionException", "Incompatible mods"),
                    "Mod 加载失败 / 依赖缺失",
                    "在版本详情中检查 Mod 启停状态；禁用不兼容或缺失依赖的 Mod 后重试。"),
            new CrashRule(List.of("Badly crafted server join packet",
                    "Internal Exception: java.io.IOException"),
                    "网络 / 服务器异常",
                    "检查网络连接；服务器列表地址或版本不匹配时请更换服务器。")
    );

    /** 分析最近的启动日志尾部（不读取游戏目录崩溃日志时的便捷入口） */
    public static CrashAnalysis analyze(List<String> logTail) {
        return analyze(logTail, null, -1);
    }

    /**
     * 分析崩溃：合并日志尾部 + 游戏目录下的 hs_err_pid 文件证据。
     *
     * @param logTail 启动日志尾部（最近 N 行）
     * @param gameDir 游戏目录（可为 null，用于查找 hs_err_pid*.log）
     * @param exitCode 进程退出码（未捕获时传 -1）
     */
    public static CrashAnalysis analyze(List<String> logTail, Path gameDir, int exitCode) {
        List<String> evidence = new ArrayList<>();
        if (logTail != null) {
            evidence.addAll(logTail);
        }
        // 收集 hs_err_pid 崩溃日志（JVM 原生崩溃时生成于工作目录/游戏目录）
        if (gameDir != null) {
            List<String> hs = readHsErrPid(gameDir);
            if (hs.isEmpty() && gameDir.getParent() != null) {
                hs = readHsErrPid(gameDir.getParent());
            }
            if (!hs.isEmpty()) {
                evidence.add("--- hs_err_pid ---");
                evidence.addAll(hs);
            }
        }

        boolean crashed = exitCode != 0 && exitCode != -1;
        String haystack = String.join("\n", evidence).toLowerCase(java.util.Locale.ROOT);
        for (CrashRule rule : RULES) {
            for (String kw : rule.keywords()) {
                if (haystack.contains(kw.toLowerCase(java.util.Locale.ROOT))) {
                    return new CrashAnalysis(true, rule.cause(), rule.suggestion(),
                            tail(evidence, 40));
                }
            }
        }
        if (crashed) {
            return new CrashAnalysis(true, "未知崩溃",
                    "请将启动日志最后 40 行反馈给整合包作者或前往 MCBBS / " + AppInfo.SHORT + " 社区求助。",
                    tail(evidence, 40));
        }
        return new CrashAnalysis(false, "", "", List.of());
    }

    /** 读取目录下最新一个 hs_err_pid*.log 的关键行 */
    private static List<String> readHsErrPid(Path dir) {
        Path latest = null;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "hs_err_pid*.log")) {
            for (Path p : stream) {
                if (latest == null || Files.getLastModifiedTime(p).compareTo(
                        Files.getLastModifiedTime(latest)) > 0) {
                    latest = p;
                }
            }
        } catch (IOException e) {
            return List.of();
        }
        if (latest == null) {
            return List.of();
        }
        try {
            List<String> lines = Files.readAllLines(latest, StandardCharsets.UTF_8);
            int max = Math.min(lines.size(), 25);
            return new ArrayList<>(lines.subList(0, max));
        } catch (IOException e) {
            return List.of();
        }
    }

    private static List<String> tail(List<String> all, int n) {
        if (all.size() <= n) {
            return all;
        }
        return new ArrayList<>(all.subList(all.size() - n, all.size()));
    }

    private CrashAnalyzer() {
    }
}
