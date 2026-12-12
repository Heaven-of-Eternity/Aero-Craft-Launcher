package com.mclauncher.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ConfigManagerLoadTest {

    @TempDir
    Path tempDir;

    @Test
    void missingConfigReturnsDefaultsNotThrow() {
        ConfigManager cm = new ConfigManager(tempDir);
        assertNotNull(cm.load());
    }

    @Test
    void corruptJsonFallsBackToDefaults() throws Exception {
        Files.writeString(tempDir.resolve("acl-config.json"), "{ 这不是 JSON");
        ConfigManager cm = new ConfigManager(tempDir);
        assertNotNull(cm.load(), "损坏的 JSON 应回退默认值，不能抛异常");
    }

    @Test
    void brokenCiphertextDoesNotWipeAccount() throws Exception {
        ConfigManager cm = new ConfigManager(tempDir);
        LauncherConfig cfg = new LauncherConfig();
        cfg.getAccounts().add(new Account("a1", "Steve", "microsoft", "u1", "tok", "ref"));
        assertTrue(cm.save(cfg));

        Path f = tempDir.resolve("acl-config.json");
        String json = Files.readString(f).replaceAll("enc:v1:[A-Za-z0-9+/=]+", "enc:v1:AAAA");
        Files.writeString(f, json);

        LauncherConfig reloaded = new ConfigManager(tempDir).load();
        assertEquals(1, reloaded.getAccounts().size(), "账号不能被静默删除");
        String token = reloaded.getAccounts().get(0).getAccessToken();
        assertNotNull(token, "解不开时令牌不能是 null");
        assertNotEquals("", token, "解不开时令牌不能是空串");
    }
}
