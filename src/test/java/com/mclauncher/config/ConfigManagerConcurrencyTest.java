package com.mclauncher.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ConfigManagerConcurrencyTest {

    @TempDir
    Path tempDir;

    @Test
    void concurrentSavesLeaveParsableFile() throws Exception {
        Path dir = tempDir.resolve("concurrent");
        Files.createDirectories(dir);
        int threads = 8;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicInteger failures = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            final int n = i;
            new Thread(() -> {
                try {
                    start.await();
                    ConfigManager cm = new ConfigManager(dir);
                    LauncherConfig cfg = new LauncherConfig();
                    cfg.setMaxMemory(1024 + n);
                    cm.save(cfg);
                } catch (Exception e) {
                    failures.incrementAndGet();
                } finally {
                    done.countDown();
                }
            }).start();
        }
        start.countDown();
        assertTrue(done.await(10, TimeUnit.SECONDS), "并发保存不能在 10 秒内卡死");
        assertEquals(0, failures.get(), "并发保存不应抛异常");

        Path f = dir.resolve("acl-config.json");
        assertTrue(Files.isRegularFile(f));
        assertDoesNotThrow(() -> com.google.gson.JsonParser.parseString(Files.readString(f)),
                "并发保存后文件必须是合法 JSON（不能半截）");
    }
}
