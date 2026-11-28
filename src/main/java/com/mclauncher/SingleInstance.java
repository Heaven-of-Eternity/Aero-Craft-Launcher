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

    private SingleInstance() {
    }

    /** @return true = 拿到锁（本次是唯一实例） */
    public static boolean acquire() {
        try {
            Path home = AppHome.home().resolve("launcher.lock");
            lockFile = home;
            Files.createDirectories(home.getParent());
            channel = FileChannel.open(home, StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE);
            lock = channel.tryLock();
            if (lock == null) {
                channel.close();
                channel = null;
                return false;
            }
            channel.write(java.nio.ByteBuffer.wrap(
                    String.valueOf(ProcessHandle.current().pid()).getBytes()));
            return true;
        } catch (IOException e) {
            AuditLog.write("instance-lock", "acquire failed: " + e);
            return true;   // 锁文件不可用时不阻断启动（宁可多开也不打不开）
        }
    }

    public static void release() {
        try {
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
            if (lockFile == null || !Files.isRegularFile(lockFile)) {
                return "";
            }
            return Files.readString(lockFile).trim();
        } catch (Exception e) {
            return "";
        }
    }
}
