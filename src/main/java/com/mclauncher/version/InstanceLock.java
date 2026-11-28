package com.mclauncher.version;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * 实例级文件锁：同一实例同时只允许一个"修改者"（重命名/复制/备份/还原/导入）。
 * 与启动器级的 SingleInstance 不同，这个锁只保护单个实例目录。
 */
public final class InstanceLock {

    public static final String FILE_NAME = ".acl-instance.lock";

    private InstanceLock() {
    }

    /** 获取实例锁；已被其它进程占用时抛 IOException */
    public static Handle acquire(Path instanceDir) throws IOException {
        Files.createDirectories(instanceDir);
        // 锁文件放在 versions/.acl-locks/，避免重命名实例目录时把已锁定的文件一起移动
        Path versions = instanceDir.getParent();
        Path lockDir = versions != null ? versions.resolve(".acl-locks") : instanceDir;
        Files.createDirectories(lockDir);
        Path lockFile = lockDir.resolve(instanceDir.getFileName() + ".lock");
        FileChannel channel = FileChannel.open(lockFile,
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        FileLock lock = channel.tryLock();
        if (lock == null) {
            channel.close();
            throw new IOException("该实例正被另一个程序修改（锁文件：" + lockFile
                    + "）。请先关闭其它正在操作该实例的窗口；确认没有程序占用时，可删除该 .lock 文件后重试。");
        }
        return new Handle(channel, lock);
    }

    /** 自动关闭的锁句柄 */
    public static final class Handle implements AutoCloseable {
        private final FileChannel channel;
        private final FileLock lock;

        private Handle(FileChannel channel, FileLock lock) {
            this.channel = channel;
            this.lock = lock;
        }

        @Override
        public void close() {
            try {
                lock.release();
            } catch (Exception ignored) {
            }
            try {
                channel.close();
            } catch (Exception ignored) {
            }
        }
    }
}
