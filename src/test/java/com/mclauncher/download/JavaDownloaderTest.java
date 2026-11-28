package com.mclauncher.download;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class JavaDownloaderTest {

    @Test
    void extractsJdkAndFindsJavaExe(@TempDir Path dir) throws Exception {
        Path zip = dir.resolve("jdk.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zip))) {
            zos.putNextEntry(new ZipEntry("jdk-21/bin/java.exe"));
            zos.write(new byte[]{1, 2, 3});
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("jdk-21/bin/java.dll"));
            zos.write(new byte[]{4});
            zos.closeEntry();
        }
        Path target = dir.resolve("out");
        Files.createDirectories(target);
        Path exe = JavaDownloader.extractArchive(zip, target);
        assertTrue(Files.isRegularFile(exe), "应找到 java.exe");
        assertTrue(exe.toString().replace('\\', '/').endsWith("jdk-21/bin/java.exe"), exe.toString());
        assertTrue(Files.isRegularFile(target.resolve("jdk-21").resolve("bin").resolve("java.dll")),
                "其它文件也应解压");
    }
}
