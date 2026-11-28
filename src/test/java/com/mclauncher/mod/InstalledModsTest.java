package com.mclauncher.mod;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class InstalledModsTest {

    private Path jarWithFabric(Path dir, String name, String id) throws Exception {
        Path jar = dir.resolve(name);
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(jar))) {
            zos.putNextEntry(new ZipEntry("fabric.mod.json"));
            zos.write(("{\"id\":\"" + id + "\",\"provides\":[]}")
                    .getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return jar;
    }

    @Test
    void readsFabricModId() throws Exception {
        Path dir = Files.createTempDirectory("acl-mods");
        jarWithFabric(dir, "something.jar", "fabric-api");
        try {
            var ids = InstalledMods.ids(dir);
            assertTrue(ids.contains("fabric-api"), "应读到 fabric.mod.json 的 id");
        } finally {
            deleteDir(dir);
        }
    }

    @Test
    void cachesAndClears() throws Exception {
        Path dir = Files.createTempDirectory("acl-mods2");
        jarWithFabric(dir, "a.jar", "alpha");
        try {
            assertTrue(InstalledMods.ids(dir).contains("alpha"));
            jarWithFabric(dir, "b.jar", "beta");
            assertFalse(InstalledMods.ids(dir).contains("beta"), "缓存期内不应重新扫描");
            InstalledMods.clearCache();
            assertTrue(InstalledMods.ids(dir).contains("beta"), "清缓存后应重新扫描");
        } finally {
            deleteDir(dir);
        }
    }

    private void deleteDir(Path dir) throws Exception {
        try (var walk = Files.walk(dir)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignored) {
                }
            });
        }
    }
}
