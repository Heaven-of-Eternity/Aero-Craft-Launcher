package com.mclauncher.version;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class AutoBackupTest {

    @Test
    void createsBackupWhenNoneExists(@TempDir Path game) throws Exception {
        Path inst = game.resolve("versions").resolve("inst");
        Files.createDirectories(inst.resolve("mods"));
        Files.writeString(inst.resolve("mods").resolve("a.jar"), "x");

        AutoBackup.maybe(game, "inst", 12, "all");

        assertEquals(1, InstanceBackup.list(game, "inst").size(), "应生成一份备份");
    }

    @Test
    void skipsWhenRecentBackupExists(@TempDir Path game) throws Exception {
        Path inst = game.resolve("versions").resolve("inst");
        Files.createDirectories(inst.resolve("mods"));
        Files.writeString(inst.resolve("mods").resolve("a.jar"), "x");
        InstanceBackup.create(game, "inst");

        AutoBackup.maybe(game, "inst", 12, "all");

        assertEquals(1, InstanceBackup.list(game, "inst").size(), "12 小时内不应重复备份");
    }
}
