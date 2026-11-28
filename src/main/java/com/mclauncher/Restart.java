package com.mclauncher;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** 以当前启动参数重启启动器（用于网络线路等需要重启的设置） */
public final class Restart {

    private Restart() {
    }

    /** 更新后显式指定要运行的新 jar，避免通配符加载到旧版本 */
    private static volatile Path preferredJar;

    public static void preferJar(Path jar) {
        preferredJar = jar;
    }

    /**
     * 只保留最新版本的 ACL jar：更新后 lib 里可能同时有新旧两个 jar，
     * 通配符顺序不可控，必须显式挑出版本号最大的那个。
     */
    private static String filteredClasspath() {
        String raw = System.getProperty("java.class.path", "");
        List<String> expanded = new ArrayList<>();
        for (String entry : raw.split(java.io.File.pathSeparator)) {
            if (entry.isEmpty()) {
                continue;
            }
            if (entry.endsWith("*")) {
                Path dir = Path.of(entry.substring(0, entry.length() - 1));
                if (Files.isDirectory(dir)) {
                    try (var stream = Files.list(dir)) {
                        stream.sorted().forEach(x -> expanded.add(x.toString()));
                    } catch (Exception ignored) {
                    }
                    continue;
                }
            }
            expanded.add(entry);
        }
        // 更新流程显式指定的新 jar 优先
        String preferred = null;
        if (preferredJar != null && Files.isRegularFile(preferredJar)) {
            preferred = preferredJar.toString();
        }
        String best = null;
        for (String e : expanded) {
            String name = Path.of(e).getFileName().toString();
            if (name.startsWith("ACL-") && name.endsWith(".jar")) {
                if (best == null || compareVersion(name, best) > 0) {
                    best = name;
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        if (preferred != null) {
            sb.append(preferred);
        }
        for (String e : expanded) {
            String name = Path.of(e).getFileName().toString();
            if (name.startsWith("ACL-") && name.endsWith(".jar")) {
                if (preferred != null) {
                    continue;   // 显式指定新 jar 时，所有 ACL jar 都不从通配符里取
                }
                if (!name.equals(best)) {
                    continue;   // 否则只保留版本号最大的那个
                }
            }
            if (sb.length() > 0) {
                sb.append(java.io.File.pathSeparator);
            }
            sb.append(e);
        }
        return sb.toString();
    }

    private static int compareVersion(String a, String b) {
        String va = a.substring("ACL-".length(), a.length() - ".jar".length());
        String vb = b.substring("ACL-".length(), b.length() - ".jar".length());
        String[] pa = va.split("[.\\-+]");
        String[] pb = vb.split("[.\\-+]");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int x = i < pa.length ? digit(pa[i]) : 0;
            int y = i < pb.length ? digit(pb[i]) : 0;
            if (x != y) {
                return Integer.compare(x, y);
            }
        }
        return 0;
    }

    private static int digit(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9]", ""));
        } catch (Exception e) {
            return 0;
        }
    }

    public static void restart() {
        try {
            String javaHome = System.getProperty("java.home");
            Path javaw = Path.of(javaHome, "bin", "javaw.exe");
            Path java = Path.of(javaHome, "bin", "java.exe");
            String exe = Files.isRegularFile(javaw) ? javaw.toString() : java.toString();

            List<String> cmd = new ArrayList<>();
            cmd.add(exe);
            for (String arg : ManagementFactory.getRuntimeMXBean().getInputArguments()) {
                if (arg.startsWith("-agentlib") || arg.startsWith("-javaagent")
                        || arg.startsWith("-Xdebug")) {
                    continue;
                }
                cmd.add(arg);
            }
            cmd.add("-cp");
            cmd.add(filteredClasspath());
            String mainClass = System.getProperty("sun.java.command", "")
                    .split("\s+")[0];
            cmd.add(mainClass == null || mainClass.isBlank()
                    ? "com.mclauncher.LauncherApplication" : mainClass);

            // 先释放单实例锁，避免新进程启动时拿不到锁
            SingleInstance.release();
            new ProcessBuilder(cmd).directory(new java.io.File(System.getProperty("user.dir")))
                    .start();
        } catch (Exception e) {
            AuditLog.write("restart", "failed: " + e);
        }
        javafx.application.Platform.exit();
        System.exit(0);
    }
}
