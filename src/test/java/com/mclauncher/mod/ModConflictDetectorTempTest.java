package com.mclauncher.mod;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 扫描嵌套 jar 后不得在系统临时目录留下 acl-jij*.jar */
class ModConflictDetectorTempTest {

    @Test
    void nestedJarTempFileIsRemoved(@TempDir Path dir) throws Exception {
        Path mods = Files.createDirectories(dir.resolve("mods"));
        Path inner = dir.resolve("inner.jar");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(inner))) {
            out.putNextEntry(new ZipEntry("fabric.mod.json"));
            out.write("{\"id\":\"inner-mod\"}".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        Path outer = mods.resolve("outer.jar");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(outer))) {
            out.putNextEntry(new ZipEntry("META-INF/jars/inner.jar"));
            Files.copy(inner, out);
            out.closeEntry();
            out.putNextEntry(new ZipEntry("fabric.mod.json"));
            out.write("{\"id\":\"outer-mod\"}".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }

        long before = countAclTempFiles();
        ModConflictDetector.scan(mods, "fabric");
        long after = countAclTempFiles();
        assertEquals(before, after, "扫描后系统临时目录残留了 acl-jij 文件");
    }

    private static long countAclTempFiles() throws Exception {
        Path tmp = Path.of(System.getProperty("java.io.tmpdir"));
        try (Stream<Path> stream = Files.list(tmp)) {
            return stream.filter(p -> p.getFileName().toString().startsWith("acl-jij")).count();
        }
    }
}
