package com.mclauncher.version;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class InstanceBackupTest {

    @Test
    void createAndRestore(@TempDir Path game) throws Exception {
        Path inst = game.resolve("versions").resolve("myinst");
        Files.createDirectories(inst.resolve("mods"));
        Files.writeString(inst.resolve("mods").resolve("a.jar"), "jar");
        Files.writeString(inst.resolve("myinst.json"), "{\"id\":\"myinst\"}");

        Path zip = InstanceBackup.create(game, "myinst");
        assertTrue(Files.isRegularFile(zip), "应生成备份 zip");
        assertTrue(Files.size(zip) > 0);

        List<Path> listed = InstanceBackup.list(game, "myinst");
        assertEquals(1, listed.size());

        Files.writeString(inst.resolve("mods").resolve("a.jar"), "changed");
        InstanceBackup.restore(game, zip, "myinst");

        Path restored = game.resolve("versions").resolve("myinst");
        assertEquals("jar", Files.readString(restored.resolve("mods").resolve("a.jar")),
                "还原后内容应回到备份时");
        assertTrue(Files.isDirectory(game.resolve("versions").resolve("myinst-before-restore")),
                "旧实例应改名为 -before-restore");
    }
}
