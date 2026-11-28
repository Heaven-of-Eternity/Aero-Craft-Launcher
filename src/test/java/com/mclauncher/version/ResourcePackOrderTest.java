package com.mclauncher.version;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ResourcePackOrderTest {

    @Test
    void readsAndMovesPacks() throws Exception {
        Path dir = Files.createTempDirectory("acl-rp");
        Files.writeString(dir.resolve("options.txt"),
                "version:3465\nresourcePacks:[\"vanilla\",\"file/a.zip\",\"file/b.zip\"]\n");
        try {
            assertEquals(List.of("file/a.zip", "file/b.zip"),
                    ResourcePackOrder.read(dir));
            assertTrue(ResourcePackOrder.move(dir, "b.zip", -1));
            assertEquals(List.of("file/b.zip", "file/a.zip"),
                    ResourcePackOrder.read(dir));
            String options = Files.readString(dir.resolve("options.txt"));
            assertTrue(options.contains("version:3465"), "其它行应保留");
        } finally {
            Files.deleteIfExists(dir.resolve("options.txt"));
            Files.deleteIfExists(dir);
        }
    }
}
