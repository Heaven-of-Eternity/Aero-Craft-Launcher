package com.mclauncher;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 更新落地后的"自举切换"：启动最早期检查 next.txt，若指向的 jar 不是当前运行的 jar，
 * 直接用显式 classpath 拉起新进程并退出当前进程。
 * 这样不依赖 Restart 的参数构造，也不受 lib/* 通配符顺序影响。
 */
public final class Bootstrap {

    private Bootstrap() {
    }

    /** @return true 表示已经拉起新进程，当前进程应退出 */
    public static boolean switchToPendingJar() {
        try {
            Path updateDir = AppHome.home().resolve("update");
            Path marker = updateDir.resolve("next.txt");
            if (!Files.isRegularFile(marker)) {
                return false;
            }
            String name = Files.readString(marker).trim();
            Path libDir = runningLibDir();
            if (libDir == null || name.isEmpty()) {
                return false;
            }
            Path target = libDir.resolve(name);
            if (!Files.isRegularFile(target)) {
                Files.deleteIfExists(marker);
                return false;
            }
            Path running = runningJar();
            if (running != null && running.getFileName().toString().equals(name)) {
                Files.deleteIfExists(marker);
                return false;
            }
            String cp = classpathFor(target);
            String javaw = Path.of(System.getProperty("java.home"), "bin", "javaw.exe").toString();
            List<String> cmd = new ArrayList<>();
            cmd.add(Files.isRegularFile(Path.of(javaw))
                    ? javaw
                    : Path.of(System.getProperty("java.home"), "bin", "java.exe").toString());
            for (String arg : java.lang.management.ManagementFactory.getRuntimeMXBean()
                    .getInputArguments()) {
                if (arg.startsWith("-agentlib") || arg.startsWith("-javaagent")
                        || arg.startsWith("-Xdebug")) {
                    continue;
                }
                cmd.add(arg);
            }
            cmd.add("-cp");
            cmd.add(cp);
            cmd.add("com.mclauncher.LauncherApplication");
            new ProcessBuilder(cmd).directory(new java.io.File(System.getProperty("user.dir")))
                    .start();
            Files.deleteIfExists(marker);
            AuditLog.write("update", "bootstrap switched to " + name);
            return true;
        } catch (Exception e) {
            AuditLog.write("update", "bootstrap failed: " + e);
            return false;
        }
    }

    private static Path runningLibDir() {
        try {
            var src = Bootstrap.class.getProtectionDomain().getCodeSource();
            Path p = Path.of(src.getLocation().toURI()).toAbsolutePath();
            return Files.isDirectory(p) ? p : p.getParent();
        } catch (Exception e) {
            return null;
        }
    }

    private static Path runningJar() {
        try {
            var src = Bootstrap.class.getProtectionDomain().getCodeSource();
            Path p = Path.of(src.getLocation().toURI()).toAbsolutePath();
            return Files.isRegularFile(p) ? p : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 新 jar 放最前，其余依赖照旧，但排除其它 ACL-*.jar */
    private static String classpathFor(Path target) throws Exception {
        StringBuilder sb = new StringBuilder(target.toString());
        try (var stream = Files.list(target.getParent())) {
            for (Path p : stream.sorted().toList()) {
                String n = p.getFileName().toString();
                if (!n.endsWith(".jar") || p.equals(target)) {
                    continue;
                }
                if (n.startsWith("ACL-")) {
                    continue;
                }
                sb.append(java.io.File.pathSeparator).append(p);
            }
        }
        return sb.toString();
    }
}
