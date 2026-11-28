package com.mclauncher.version;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class WorldBackupTest {

    @Test
    void backupAndRestoreSingleWorld(@TempDir Path game) throws Exception {
        String inst = "inst";
        Path world = game.resolve("versions").resolve(inst).resolve("saves").resolve("world1");
        Files.createDirectories(world.resolve("region"));
        Files.writeString(world.resolve("level.dat"), "data");
        Files.writeString(world.resolve("region").resolve("r.0.0.mca"), "region");

        Path zip = WorldBackup.backup(game, inst, "world1");
        assertTrue(Files.isRegularFile(zip));
        assertEquals(1, WorldBackup.list(game, inst).size());

        Files.writeString(world.resolve("level.dat"), "changed");
        WorldBackup.restore(game, inst, zip, "world1");
        assertEquals("data", Files.readString(world.resolve("level.dat")));
        assertEquals("region", Files.readString(world.resolve("region").resolve("r.0.0.mca")));
    }
}
