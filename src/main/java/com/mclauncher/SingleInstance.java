package com.mclauncher;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * 单实例锁：在 ACL-data 下锁定 launcher.lock。
 * 第二个进程拿不到锁就直接退出，避免两个启动器互相覆盖 acl-config.json 与 instances。
 */
public final class SingleInstance {

    private static FileChannel channel;
    private static FileLock lock;
    private static Path lockFile;
    private static Path pidFile;

    private SingleInstance() {
    }

    /** @return true = 拿到锁（本次是唯一实例） */
    public static boolean acquire() {
        // 允许显式多开（例如同时管理两个不同数据目录的实例）
        if ("true".equalsIgnoreCase(System.getProperty("acl.multi"))) {
            return true;
        }
        try {
            Path home = AppHome.home().resolve("launcher.lock");
            lockFile = home;
            Files.createDirectories(home.getParent());
            channel = FileChannel.open(home, StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE);
            // 刚关闭的实例可能还没退出完，给最多 3 秒缓冲，避免误报“已在运行”
            for (int i = 0; i < 10; i++) {
                lock = channel.tryLock();
                if (lock != null) {
                    break;
                }
                try {
                    Thread.sleep(300);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            if (lock == null) {
                String pid = runningPid();
                if (!pid.isBlank() && !isAlive(pid)) {
                    // 记录的进程已结束，锁是残留：再试一次
                    lock = channel.tryLock();
                }
            }
            if (lock == null) {
                channel.close();
                channel = null;
                return false;
            }
            // 锁区域在 Windows 上不可被其它进程读取，PID 单独写一个不加锁的文件
            pidFile = home.resolveSibling("launcher.pid");
            try {
                Files.writeString(pidFile, String.valueOf(ProcessHandle.current().pid()));
                pidFile.toFile().deleteOnExit();
            } catch (IOException pidFailed) {
                AuditLog.write("instance-lock", "pid write failed: " + pidFailed);
            }
            return true;
        } catch (IOException e) {
            AuditLog.write("instance-lock", "acquire failed: " + e);
            // 刻意 fail open：锁文件所在磁盘不可写时，宁可多开也不要让启动器打不开
            return true;
        }
    }

    private static boolean isAlive(String pid) {
        try {
            return ProcessHandle.of(Long.parseLong(pid.trim())).map(ProcessHandle::isAlive)
                    .orElse(false);
        } catch (Exception e) {
            return false;
        }
    }

    public static void release() {
        try {
            if (pidFile != null) {
                Files.deleteIfExists(pidFile);
            }
            if (lock != null) {
                lock.release();
            }
            if (channel != null) {
                channel.close();
            }
        } catch (Exception ignored) {
        }
        lock = null;
        channel = null;
    }

    /** 读取锁文件里记录的 PID，用于提示 */
    public static String runningPid() {
        try {
            Path pid = pidFile;
            if (pid == null) {
                pid = AppHome.home().resolve("launcher.pid");
            }
            if (!Files.isRegularFile(pid)) {
                return "";
            }
            return Files.readString(pid).trim();
        } catch (Exception e) {
            return "";
        }
    }
}
