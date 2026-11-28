package com.mclauncher.version;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class InstanceSettingsTest {

    @Test
    void saveLoadAndDelete(@TempDir Path game) throws Exception {
        InstanceSettings s = new InstanceSettings();
        s.javaPath = "C:/Java/bin/java.exe";
        s.maxMemory = 4096;
        s.windowWidth = 1280;
        s.extraJvmArgs = "-XX:+UseG1GC";
        assertTrue(s.hasOverrides());
        s.save(game, "inst");

        InstanceSettings back = InstanceSettings.load(game, "inst");
        assertEquals("C:/Java/bin/java.exe", back.javaPath);
        assertEquals(4096, back.maxMemory);
        assertEquals(1280, back.windowWidth);
        assertEquals("-XX:+UseG1GC", back.extraJvmArgs);

        InstanceSettings.delete(game, "inst");
        assertFalse(Files.isRegularFile(InstanceSettings.fileOf(game, "inst")));
        assertFalse(InstanceSettings.load(game, "inst").hasOverrides());
    }

    @Test
    void emptySettingsHaveNoOverrides() {
        assertFalse(new InstanceSettings().hasOverrides());
    }
}
