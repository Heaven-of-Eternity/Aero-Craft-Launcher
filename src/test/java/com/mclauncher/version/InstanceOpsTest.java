package com.mclauncher.version;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class InstanceOpsTest {

    @Test
    void copyFixesJsonIdAndFileName() throws Exception {
        Path game = Files.createTempDirectory("acl-game");
        Path src = game.resolve("versions").resolve("1.21.11");
        Files.createDirectories(src);
        Files.writeString(src.resolve("1.21.11.json"),
                "{\"id\":\"1.21.11\",\"mainClass\":\"a.B\"}");
        try {
            assertTrue(InstanceOps.copy(game, "1.21.11", "my-copy"));
            Path copied = game.resolve("versions").resolve("my-copy");
            assertTrue(Files.isRegularFile(copied.resolve("my-copy.json")),
                    "json 应改名为新 id");
            String content = Files.readString(copied.resolve("my-copy.json"));
            assertTrue(content.contains("\"id\": \"my-copy\"")
                    || content.contains("\"id\":\"my-copy\""), "json 内 id 应同步");
        } finally {
            deleteDir(game);
        }
    }

    @Test
    void renameReparentsChildren() throws Exception {
        Path game = Files.createTempDirectory("acl-game2");
        Path base = game.resolve("versions").resolve("26.3");
        Files.createDirectories(base);
        Files.writeString(base.resolve("26.3.json"),
                "{\"id\":\"26.3\",\"mainClass\":\"a.B\"}");
        Path child = game.resolve("versions").resolve("fabric-loader-0.20-26.3");
        Files.createDirectories(child);
        Files.writeString(child.resolve("fabric-loader-0.20-26.3.json"),
                "{\"id\":\"fabric-loader-0.20-26.3\",\"inheritsFrom\":\"26.3\",\"mainClass\":\"a.B\"}");
        try {
            assertTrue(InstanceOps.rename(game, "26.3", "26.4"));
            String childJson = Files.readString(
                    child.resolve("fabric-loader-0.20-26.3.json"));
            assertTrue(childJson.contains("\"inheritsFrom\": \"26.4\"")
                    || childJson.contains("\"inheritsFrom\":\"26.4\""),
                    "子实例 inheritsFrom 应同步改名");
        } finally {
            deleteDir(game);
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
