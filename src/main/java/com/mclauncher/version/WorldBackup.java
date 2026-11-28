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

/** 存档级备份：只备份单个世界目录，存到 backups/worlds/&lt;实例&gt;/ */
public final class WorldBackup {

    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private WorldBackup() {
    }

    public static Path dir(Path gameDir, String instanceId) {
        return gameDir.resolve("backups").resolve("worlds").resolve(instanceId);
    }

    public static List<Path> list(Path gameDir, String instanceId) {
        List<Path> out = new ArrayList<>();
        Path dir = dir(gameDir, instanceId);
        if (!Files.isDirectory(dir)) {
            return out;
        }
        try (var stream = Files.list(dir)) {
            stream.filter(p -> p.getFileName().toString().endsWith(".zip"))
                    .sorted((a, b) -> b.getFileName().toString()
                            .compareTo(a.getFileName().toString()))
                    .forEach(out::add);
        } catch (IOException ignored) {
        }
        return out;
    }

    public static Path backup(Path gameDir, String instanceId, String world) throws IOException {
        Path src = gameDir.resolve("versions").resolve(instanceId).resolve("saves").resolve(world);
        if (!Files.isDirectory(src)) {
            throw new IOException("存档不存在：" + world);
        }
        Path dir = dir(gameDir, instanceId);
        Files.createDirectories(dir);
        String safe = world.replaceAll("[\\\\/:*?\"<>|]", "-");
        Path zip = dir.resolve(safe + "-" + LocalDateTime.now().format(STAMP) + ".zip");
        try (OutputStream out = Files.newOutputStream(zip);
             ZipOutputStream zout = new ZipOutputStream(out)) {
            try (var walk = Files.walk(src)) {
                for (Path p : walk.toList()) {
                    if (Files.isDirectory(p)) {
                        continue;
                    }
                    String rel = src.relativize(p).toString().replace('\\', '/');
                    zout.putNextEntry(new ZipEntry(rel));
                    Files.copy(p, zout);
                    zout.closeEntry();
                }
            }
        }
        com.mclauncher.AuditLog.write("backup", "world backup " + instanceId + "/" + world + " -> "
                + zip.getFileName());
        return zip;
    }

    public static void restore(Path gameDir, String instanceId, Path zip, String world)
            throws IOException {
        Path target = gameDir.resolve("versions").resolve(instanceId)
                .resolve("saves").resolve(world);
        if (Files.isDirectory(target)) {
            Path trash = gameDir.resolve(".trash").resolve(LocalDateTime.now()
                    .format(STAMP) + "-world");
            Files.createDirectories(trash);
            Files.move(target, trash.resolve(world));
        }
        Files.createDirectories(target);
        try (ZipFile zf = new ZipFile(zip.toFile())) {
            var en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                Path out = target.resolve(e.getName()).normalize();
                if (!out.startsWith(target)) {
                    continue;
                }
                if (e.isDirectory()) {
                    Files.createDirectories(out);
                } else {
                    Files.createDirectories(out.getParent());
                    try (InputStream in = zf.getInputStream(e)) {
                        Files.copy(in, out);
                    }
                }
            }
        }
        com.mclauncher.AuditLog.write("backup", "world restore " + instanceId + "/" + world);
    }
}
