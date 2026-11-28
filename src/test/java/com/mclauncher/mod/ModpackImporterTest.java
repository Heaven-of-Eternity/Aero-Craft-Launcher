package com.mclauncher.mod;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ModpackImporterTest {

    private Path makeMcbbsZip(Path dir, boolean withGameVersion) throws Exception {
        Path zip = dir.resolve("pack.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zip))) {
            zos.putNextEntry(new ZipEntry("mcbbs.packmeta"));
            String json = withGameVersion
                    ? "{\"name\":\"TestPack\",\"version\":\"1.0\",\"gameVersion\":\"1.21.11\"}"
                    : "{\"name\":\"TestPack\",\"version\":\"1.0\"}";
            zos.write(json.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("overrides/mods/demo.jar"));
            zos.write(new byte[]{1, 2, 3});
            zos.closeEntry();
        }
        return zip;
    }

    @Test
    void importsMcbbsOverrides(@TempDir Path game) throws Exception {
        Path zip = makeMcbbsZip(game, false);
        var result = ModpackImporter.importZip(zip, game, (m, p) -> {
        });
        Path mods = game.resolve("versions").resolve(result.instanceId()).resolve("mods");
        assertTrue(Files.isRegularFile(mods.resolve("demo.jar")), "overrides 应被解压");
        assertEquals("TestPack", result.packName());
    }

    @Test
    void writesInstanceJsonWhenBaseExists(@TempDir Path game) throws Exception {
        Path versions = game.resolve("versions");
        Files.createDirectories(versions.resolve("1.21.11"));
        Files.createDirectories(versions.resolve("inst"));
        ModpackImporter.ensureInstanceJson(game, "inst", "1.21.11", "", "");
        Path json = versions.resolve("inst").resolve("inst.json");
        assertTrue(Files.isRegularFile(json), "应生成实例 json");
        String content = Files.readString(json);
        assertTrue(content.contains("inheritsFrom") && content.contains("1.21.11"), content);
    }

    @Test
    void skipsInstanceJsonWhenBaseMissing(@TempDir Path game) throws Exception {
        Files.createDirectories(game.resolve("versions").resolve("inst"));
        ModpackImporter.ensureInstanceJson(game, "inst", "9.9.9", "", "");
        assertFalse(Files.isRegularFile(
                game.resolve("versions").resolve("inst").resolve("inst.json")));
    }
}
