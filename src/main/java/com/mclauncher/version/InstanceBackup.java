package com.mclauncher.version;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * 实例备份：把 versions/&lt;id&gt; 打包成 backups/&lt;id&gt;-&lt;时间&gt;.zip，
 * 备份里保留相对路径，恢复时解压回 versions/&lt;id&gt;。
 */
public final class InstanceBackup {

    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private InstanceBackup() {
    }

    private static volatile Path rootOverride;

    /** 自定义备份根目录；传 null 恢复默认的 gameDir/backups */
    public static void setRoot(Path root) {
        rootOverride = root;
    }

    public static Path backupsDir(Path gameDir) {
        Path root = rootOverride;
        return root != null ? root : gameDir.resolve("backups");
    }

    /** 备份实例，返回 zip 路径 */
    public static Path create(Path gameDir, String instanceId) throws IOException {
        return create(gameDir, instanceId, "all");
    }

    /** scope: all / config / saves */
    public static Path create(Path gameDir, String instanceId, String scope) throws IOException {
        try (var lock = InstanceLock.acquire(
                gameDir.resolve("versions").resolve(instanceId))) {
            return createLocked(gameDir, instanceId, scope);
        }
    }

    private static Path createLocked(Path gameDir, String instanceId, String scope)
            throws IOException {
        Path src = gameDir.resolve("versions").resolve(instanceId);
        if (!Files.isDirectory(src)) {
            throw new IOException("实例目录不存在：" + src);
        }
        Path dir = backupsDir(gameDir);
        Files.createDirectories(dir);
        Path zip = dir.resolve(instanceId + "-" + LocalDateTime.now().format(STAMP) + ".zip");
        try (OutputStream out = Files.newOutputStream(zip);
             ZipOutputStream zout = new ZipOutputStream(out)) {
            try (var walk = Files.walk(src)) {
                for (Path p : walk.toList()) {
                    String rel = src.relativize(p).toString()
                            .replace(java.io.File.separatorChar, '/');
                    if (rel.isEmpty()) {
                        continue;
                    }
                    if (!allowed(rel, scope)) {
                        continue;
                    }
                    if (Files.isDirectory(p)) {
                        zout.putNextEntry(new ZipEntry(rel + "/"));
                        zout.closeEntry();
                    } else {
                        zout.putNextEntry(new ZipEntry(rel));
                        Files.copy(p, zout);
                        zout.closeEntry();
                    }
                }
            }
        }
        // 只保留最近 5 份，避免无限增长
        java.util.List<Path> all = list(gameDir, instanceId);
        for (int i = 5; i < all.size(); i++) {
            try {
                Files.deleteIfExists(all.get(i));
            } catch (IOException ignored) {
            }
        }
        return zip;
    }

    /** 某实例的备份列表（新的在前） */
    private static boolean allowed(String rel, String scope) {
        if (scope == null || scope.isBlank() || "all".equals(scope)) {
            return true;
        }
        String top = rel.indexOf('/') > 0 ? rel.substring(0, rel.indexOf('/')) : rel;
        if ("saves".equals(scope)) {
            return "saves".equals(top);
        }
        // config：模组/配置/资源包/光影/脚本/options.txt
        return java.util.Set.of("mods", "config", "defaultconfigs", "resourcepacks",
                "shaderpacks", "scripts", "options.txt").contains(top);
    }

    public static List<Path> list(Path gameDir, String instanceId) {
        List<Path> out = new ArrayList<>();
        Path dir = backupsDir(gameDir);
        if (!Files.isDirectory(dir)) {
            return out;
        }
        try (var stream = Files.list(dir)) {
            stream.filter(p -> p.getFileName().toString()
                            .startsWith(instanceId + "-")
                            && p.getFileName().toString().endsWith(".zip"))
                    .sorted((a, b) -> b.getFileName().toString()
                            .compareTo(a.getFileName().toString()))
                    .forEach(out::add);
        } catch (IOException ignored) {
        }
        return out;
    }

    /** 从备份 zip 还原实例目录（已存在则先改名保留） */
    public static void restore(Path gameDir, Path zip, String instanceId) throws IOException {
        try (var lock = InstanceLock.acquire(
                gameDir.resolve("versions").resolve(instanceId))) {
            restoreLocked(gameDir, zip, instanceId);
        }
    }

    private static void restoreLocked(Path gameDir, Path zip, String instanceId) throws IOException {
        Path target = gameDir.resolve("versions").resolve(instanceId);
        if (Files.isDirectory(target)) {
            Path aside = target.resolveSibling(instanceId + "-before-restore");
            LocalTrash.deleteForcefully(aside);
            Files.move(target, aside);
        }
        Files.createDirectories(target);
        try (ZipFile zf = new ZipFile(zip.toFile())) {
            var entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                Path out = target.resolve(entry.getName()).normalize();
                if (!out.startsWith(target)) {
                    continue;   // 防 zip slip
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(out);
                } else {
                    Files.createDirectories(out.getParent());
                    try (InputStream in = zf.getInputStream(entry)) {
                        Files.copy(in, out, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
        }
        com.mclauncher.AuditLog.write("backup", "restored " + instanceId
                + " from " + zip.getFileName());
    }

    /** 从备份文件名里取实例 id（去掉 -yyyyMMdd-HHmmss.zip） */
    public static String instanceIdOf(Path zip) {
        return zip.getFileName().toString().replaceAll("-\\d{8}-\\d{6}\\.zip$", "");
    }
}
