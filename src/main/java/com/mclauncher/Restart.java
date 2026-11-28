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
            cmd.add(System.getProperty("java.class.path"));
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
