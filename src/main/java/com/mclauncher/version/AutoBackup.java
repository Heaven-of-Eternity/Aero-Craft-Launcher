package com.mclauncher.version;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

/** 启动前自动备份：按间隔判断，最多保留 5 份（与手动备份同一目录） */
public final class AutoBackup {

    private AutoBackup() {
    }

    /** 强制备份（退出游戏后调用），不做时间判断 */
    public static void force(Path gameDir, String instanceId, String scope) {
        try {
            Path zip = InstanceBackup.create(gameDir, instanceId, scope);
            com.mclauncher.AuditLog.write("backup", "exit backup -> " + zip.getFileName());
        } catch (Exception e) {
            com.mclauncher.AuditLog.write("backup", "exit backup failed: " + e.getMessage());
        }
    }

    public static void maybe(Path gameDir, String instanceId, int intervalHours, String scope) {
        try {
            List<Path> backups = InstanceBackup.list(gameDir, instanceId);
            boolean due = true;
            if (!backups.isEmpty()) {
                Path latest = backups.get(0);
                Instant modified = Files.getLastModifiedTime(latest).toInstant();
                due = modified.plusSeconds(intervalHours * 3600L).isBefore(Instant.now());
            }
            if (!due) {
                return;
            }
            Path zip = InstanceBackup.create(gameDir, instanceId, scope);
            com.mclauncher.AuditLog.write("backup",
                    "auto backup -> " + zip.getFileName());
        } catch (Exception e) {
            com.mclauncher.AuditLog.write("backup", "auto backup failed: " + e.getMessage());
        }
    }
}
