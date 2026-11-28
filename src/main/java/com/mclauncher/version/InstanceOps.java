package com.mclauncher.version;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.stream.Stream;

/** 实例目录级操作：重命名、复制（同时修正版本 json 的文件名与 id 字段） */
public final class InstanceOps {

    private InstanceOps() {
    }

    public static boolean rename(Path gameDir, String from, String to) throws IOException {
        Path src = gameDir.resolve("versions").resolve(from);
        Path dst = gameDir.resolve("versions").resolve(to);
        if (!Files.isDirectory(src) || Files.exists(dst)) {
            return false;
        }
        try (var lock = InstanceLock.acquire(src)) {
            Files.move(src, dst);
        }
        fixJsonId(dst, to);
        // 关键：其它实例若 inheritsFrom 指向旧 id，必须同步改名，否则会断链
        fixChildren(gameDir, from, to);
        com.mclauncher.AuditLog.write("instance", "rename " + from + " -> " + to);
        return true;
    }

    public static boolean copy(Path gameDir, String from, String to) throws IOException {
        Path src = gameDir.resolve("versions").resolve(from);
        Path dst = gameDir.resolve("versions").resolve(to);
        if (!Files.isDirectory(src) || Files.exists(dst)) {
            return false;
        }
        try (var lock = InstanceLock.acquire(src);
             Stream<Path> stream = Files.walk(src)) {
            for (Path p : stream.toList()) {
                Path rel = src.relativize(p);
                Path target = dst.resolve(rel);
                if (Files.isDirectory(p)) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        fixJsonId(dst, to);
        com.mclauncher.AuditLog.write("instance", "copy " + from + " -> " + to);
        return true;
    }

    /** 把所有实例 json 中 inheritsFrom == oldId 的引用改成 newId */
    private static void fixChildren(Path gameDir, String oldId, String newId) {
        Path versions = gameDir.resolve("versions");
        if (!Files.isDirectory(versions)) {
            return;
        }
        try (Stream<Path> stream = Files.list(versions)) {
            for (Path dir : stream.filter(Files::isDirectory).toList()) {
                String id = dir.getFileName().toString();
                if (id.equals(newId)) {
                    continue;
                }
                Path json = dir.resolve(id + ".json");
                if (!Files.isRegularFile(json)) {
                    continue;
                }
                try {
                    var root = com.google.gson.JsonParser.parseString(
                            Files.readString(json)).getAsJsonObject();
                    if (root.has("inheritsFrom")
                            && oldId.equals(root.get("inheritsFrom").getAsString())) {
                        root.addProperty("inheritsFrom", newId);
                        Files.writeString(json, root.toString());
                        com.mclauncher.AuditLog.write("instance",
                                "reparent " + id + " : " + oldId + " -> " + newId);
                    }
                } catch (Exception ignored) {
                    com.mclauncher.AuditLog.write("instance", "reparent failed: " + ignored);
                }
            }
        } catch (Exception ignored) {
            com.mclauncher.AuditLog.write("instance", "rename scan failed: " + ignored);
        }
    }

    /** 找到目录中的版本 json（含 mainClass/inheritsFrom），改名为 newId.json 并同步 id 字段 */
    private static void fixJsonId(Path dir, String newId) throws IOException {
        Path versionJson = null;
        try (Stream<Path> stream = Files.list(dir)) {
            for (Path f : stream.filter(p -> p.getFileName().toString().endsWith(".json")).toList()) {
                try {
                    var root = com.google.gson.JsonParser.parseString(
                            Files.readString(f)).getAsJsonObject();
                    if (root.has("mainClass") || root.has("inheritsFrom")) {
                        versionJson = f;
                        break;
                    }
                } catch (Exception ignored) {
                    com.mclauncher.AuditLog.write("instance", "reparent failed: " + ignored);
                }
            }
        }
        if (versionJson == null) {
            return;
        }
        try {
            var root = com.google.gson.JsonParser.parseString(
                    Files.readString(versionJson)).getAsJsonObject();
            root.addProperty("id", newId);
            Files.writeString(versionJson, root.toString());
        } catch (Exception ignored) {
            com.mclauncher.AuditLog.write("instance", "rename scan failed: " + ignored);
        }
        Path newJson = dir.resolve(newId + ".json");
        if (!versionJson.equals(newJson)) {
            Files.move(versionJson, newJson, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
