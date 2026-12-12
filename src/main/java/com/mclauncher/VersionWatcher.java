package com.mclauncher;

import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchService;
import java.time.LocalDateTime;

/**
 * 监视 versions/ 目录的增删，把事件写进 audit.log。
 * 用于定位"实例目录无故消失"——不管是谁删的，这里都会留下时间点。
 */
public final class VersionWatcher {

    private VersionWatcher() {
    }

    public static void start(String gameDir) {
        try {
            Path versions = Path.of(gameDir).resolve("versions");
            if (!java.nio.file.Files.isDirectory(versions)) {
                return;
            }
            WatchService service = FileSystems.getDefault().newWatchService();
            versions.register(service, StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_DELETE,
                    StandardWatchEventKinds.ENTRY_MODIFY);
            Thread t = new Thread(() -> {
                while (true) {
                    try {
                        var key = service.take();
                        for (var event : key.pollEvents()) {
                            if (event.kind() == StandardWatchEventKinds.OVERFLOW) {
                                continue;
                            }
                            String detail = event.kind().name() + " "
                                    + event.context() + " @ "
                                    + LocalDateTime.now().toLocalTime();
                            // 新增/删除是"文件去哪了"的证据，必须留 INFO；修改太频繁，降 DEBUG
                            if (event.kind() == StandardWatchEventKinds.ENTRY_MODIFY) {
                                AuditLog.debug("watch", detail);
                            } else {
                                AuditLog.write("watch", detail);
                            }
                        }
                        key.reset();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    } catch (Exception ignored) {
                    }
                }
            }, "versions-watcher");
            t.setDaemon(true);
            t.start();
            AuditLog.write("watch", "开始监视 " + versions + "（启动快照见 versions）");
        } catch (Exception e) {
            AuditLog.debug("watch", "监视启动失败：" + e);
        }
    }
}
