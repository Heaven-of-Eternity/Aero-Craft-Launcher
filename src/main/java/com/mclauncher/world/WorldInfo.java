package com.mclauncher.world;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/** 从 level.dat 读出世界信息；读不到时字段为空/0，界面自行降级。 */
public record WorldInfo(
        String name,
        String version,
        String seed,
        double spawnX,
        double spawnY,
        double spawnZ,
        String lastPlayed,
        String playTime,
        boolean cheats,
        boolean generateStructures,
        String difficulty,
        boolean locked,
        String iconPath) {

    public static WorldInfo read(Path saveDir) {
        Path levelDat = saveDir.resolve("level.dat");
        String name = saveDir.getFileName().toString();
        String version = "—";
        String seed = "—";
        double sx = 0, sy = 0, sz = 0;
        String lastPlayed = "—";
        String playTime = "—";
        boolean cheats = false;
        boolean structures = true;
        String difficulty = "—";
        boolean locked = false;
        try {
            Map<String, Object> root = NbtReader.readGzip(levelDat);
            Map<String, Object> data = NbtReader.child(root, "Data");
            if (data != null) {
                name = NbtReader.str(data, "LevelName", name);
                Map<String, Object> ver = NbtReader.child(data, "Version");
                version = ver == null ? "—" : NbtReader.str(ver, "Name", "—");
                long s = NbtReader.num(data, "RandomSeed", 0);
                if (s == 0) {
                    // 1.16+：种子在 Data.WorldGenSettings.seed
                    Map<String, Object> wgs = NbtReader.child(data, "WorldGenSettings");
                    if (wgs != null) {
                        s = NbtReader.num(wgs, "seed", 0);
                    }
                }
                seed = String.valueOf(s);
                Map<String, Object> spawn = NbtReader.child(data, "Spawn");
                if (spawn != null) {
                    sx = NbtReader.dbl(spawn, "X", 0);
                    sy = NbtReader.dbl(spawn, "Y", 0);
                    sz = NbtReader.dbl(spawn, "Z", 0);
                }
                long lp = NbtReader.num(data, "LastPlayed", 0);
                lastPlayed = lp > 0
                        ? DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
                        .format(java.time.LocalDateTime.ofInstant(
                                Instant.ofEpochMilli(lp), ZoneId.systemDefault()))
                        : "—";
                long ticks = NbtReader.num(data, "Time", 0);
                long days = ticks / 24000L;
                long hours = (ticks % 24000L) * 24 / 24000L;
                playTime = days + " 天 " + hours + " 小时";
                cheats = NbtReader.bool(data, "allowCommands", false);
                structures = NbtReader.bool(data, "initialized", true)
                        && NbtReader.bool(data, "MapFeatures", true);
                int diff = (int) NbtReader.num(data, "Difficulty", 2);
                difficulty = switch (diff) {
                    case 0 -> "和平";
                    case 1 -> "简单";
                    case 2 -> "普通";
                    case 3 -> "困难";
                    default -> "普通";
                };
                locked = NbtReader.bool(data, "DifficultyLocked", false);
            }
        } catch (Exception | StackOverflowError | OutOfMemoryError e) {
            // level.dat 损坏（嵌套过深/长度异常）时不再让界面崩，返回带提示的默认值
            com.mclauncher.AuditLog.write("world", "read failed: " + saveDir + " : " + e);
            version = "读取失败（存档可能损坏）";
        }
        Path icon = saveDir.resolve("icon.png");
        return new WorldInfo(name, version, seed, sx, sy, sz, lastPlayed, playTime,
                cheats, structures, difficulty, locked,
                Files.isRegularFile(icon) ? icon.toString() : null);
    }

    private static Map<String, Object> readFirstDat(Path dir) {
        try (var stream = Files.list(dir)) {
            Path dat = stream.filter(p -> p.getFileName().toString().endsWith(".dat"))
                    .findFirst().orElse(null);
            return dat == null ? null : NbtReader.readGzip(dat);
        } catch (Exception | StackOverflowError | OutOfMemoryError e) {
            com.mclauncher.AuditLog.write("world", "level.dat read failed: " + dir + " : " + e);
            return null;
        }
    }

    /** 写回可编辑字段（先备份 level.dat.bak） */
    public static boolean write(Path saveDir, String name, int difficulty,
                                boolean cheats, boolean structures, boolean locked) {
        Path levelDat = saveDir.resolve("level.dat");
        try {
            Map<String, Object> root = NbtReader.readGzip(levelDat);
            Map<String, Object> data = NbtReader.child(root, "Data");
            if (data == null) {
                return false;
            }
            data.put("LevelName", name);
            data.put("Difficulty", (byte) difficulty);
            data.put("allowCommands", (byte) (cheats ? 1 : 0));
            data.put("MapFeatures", (byte) (structures ? 1 : 0));
            data.put("DifficultyLocked", (byte) (locked ? 1 : 0));
            Files.copy(levelDat, levelDat.resolveSibling("level.dat.bak"),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            NbtWriter.writeGzip(levelDat, root);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 玩家数据（playerdata 或新版 players/data/<uuid>.dat）；多人存档可能取第一个 */
    public static Map<String, Object> readPlayer(Path saveDir) {
        Path modern = saveDir.resolve("players").resolve("data");
        if (Files.isDirectory(modern)) {
            Map<String, Object> data = readFirstDat(modern);
            if (data != null) {
                return data;
            }
        }
        Path playerDir = saveDir.resolve("playerdata");
        if (!Files.isDirectory(playerDir)) {
            return null;
        }
        try (var stream = Files.list(playerDir)) {
            Path dat = stream.filter(p -> p.getFileName().toString().endsWith(".dat"))
                    .findFirst().orElse(null);
            if (dat == null) {
                return null;
            }
            return NbtReader.readGzip(dat);
        } catch (Exception e) {
            return null;
        }
    }
}
