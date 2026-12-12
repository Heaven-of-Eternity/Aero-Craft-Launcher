package com.mclauncher.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ConfigManagerSaveTest {

    @TempDir
    Path tempDir;

    @Test
    void saveWritesFileAndReturnsTrue() throws Exception {
        ConfigManager cm = new ConfigManager(tempDir);
        LauncherConfig cfg = new LauncherConfig();
        cfg.setMaxMemory(2048);

        assertTrue(cm.save(cfg), "保存成功应返回 true");
        assertTrue(Files.isRegularFile(tempDir.resolve("acl-config.json")));
    }

    @Test
    void saveToUnwritablePathReturnsFalseAndDoesNotThrow() throws Exception {
        Path notADir = tempDir.resolve("blocked");
        Files.writeString(notADir, "x");

        ConfigManager cm = new ConfigManager(notADir.resolve("home"));
        LauncherConfig cfg = new LauncherConfig();

        assertFalse(cm.save(cfg), "写盘失败必须返回 false，不能静默成功");
    }

    @Test
    void savedConfigIsCompleteJson() throws Exception {
        ConfigManager cm = new ConfigManager(tempDir);
        assertTrue(cm.save(new LauncherConfig()));
        String good = Files.readString(tempDir.resolve("acl-config.json"));
        assertNotNull(com.google.gson.JsonParser.parseString(good));
    }

    @Test
    void savedTokensAreEncryptedOnDisk() throws Exception {
        ConfigManager cm = new ConfigManager(tempDir);
        LauncherConfig cfg = new LauncherConfig();
        cfg.getAccounts().add(new Account("id1", "Steve", "microsoft", "uuid-1",
                "PLAIN-ACCESS-TOKEN", "PLAIN-REFRESH-TOKEN"));

        assertTrue(cm.save(cfg));

        String onDisk = Files.readString(tempDir.resolve("acl-config.json"));
        assertFalse(onDisk.contains("PLAIN-ACCESS-TOKEN"), "明文令牌不能落盘");
        assertFalse(onDisk.contains("PLAIN-REFRESH-TOKEN"), "明文刷新令牌不能落盘");
        assertTrue(onDisk.contains("enc:v1:"), "应该是加密形态");
        assertEquals("PLAIN-ACCESS-TOKEN", cfg.getAccounts().get(0).getAccessToken(),
                "save() 不能污染内存中的明文");
    }
}
