package com.mclauncher.mod;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ModpackImportEdgeTest {

    @Test
    void rejectsServerPack(@TempDir Path game) throws Exception {
        Path zip = game.resolve("server.zip");
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(zip))) {
            z.putNextEntry(new ZipEntry("eula.txt"));
            z.write("true".getBytes());
            z.closeEntry();
            z.putNextEntry(new ZipEntry("server.properties"));
            z.write("motd=x".getBytes());
            z.closeEntry();
        }
        assertThrows(java.io.IOException.class,
                () -> ModpackImporter.importZip(zip, game, (m, p) -> { }));
        try (var s = Files.list(game.resolve("versions"))) {
            assertEquals(0, s.count(), "失败后不应留下实例目录");
        } catch (Exception ignored) {
            // versions 不存在也算通过
        }
    }

    @Test
    void flattensSingleRootFolder(@TempDir Path game) throws Exception {
        Path zip = game.resolve("pack.zip");
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(zip))) {
            z.putNextEntry(new ZipEntry("pack/mods/a.jar"));
            z.write(new byte[]{1});
            z.closeEntry();
        }
        var r = ModpackImporter.importZip(zip, game, (m, p) -> { });
        assertTrue(Files.isRegularFile(game.resolve("versions").resolve(r.instanceId())
                .resolve("mods").resolve("a.jar")), "应剥掉单层根目录");
    }
}
