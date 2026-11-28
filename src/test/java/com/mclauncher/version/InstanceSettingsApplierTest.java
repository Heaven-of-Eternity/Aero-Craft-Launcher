package com.mclauncher.version;

import com.mclauncher.config.LauncherConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InstanceSettingsApplierTest {

    @Test
    void applyOverridesThenRestore() {
        LauncherConfig config = new LauncherConfig();
        config.setJavaPath("global-java");
        config.setMaxMemory(2048);
        config.setWindowWidth(854);

        InstanceSettings s = new InstanceSettings();
        s.javaPath = "instance-java";
        s.maxMemory = 8192;
        s.windowWidth = 1280;
        s.windowHeight = 720;
        s.extraJvmArgs = "-XX:+UseZGC";
        s.preLaunchCommand = "echo hi";

        InstanceSettingsApplier.Snapshot snapshot = InstanceSettingsApplier.apply(config, s);
        assertEquals("instance-java", config.getJavaPath());
        assertEquals(8192, config.getMaxMemory());
        assertEquals(1280, config.getWindowWidth());
        assertEquals(720, config.getWindowHeight());
        assertTrue(config.getExtraJvmArgs().contains("-XX:+UseZGC"));
        assertTrue(config.getPreLaunchCommand().contains("echo hi"));

        snapshot.restore(config);
        assertEquals("global-java", config.getJavaPath());
        assertEquals(2048, config.getMaxMemory());
        assertEquals(854, config.getWindowWidth());
        assertFalse(config.getExtraJvmArgs().contains("-XX:+UseZGC"));
    }

    @Test
    void blankValuesKeepGlobal() {
        LauncherConfig config = new LauncherConfig();
        config.setMaxMemory(2048);
        InstanceSettings s = new InstanceSettings();
        InstanceSettingsApplier.apply(config, s);
        assertEquals(2048, config.getMaxMemory());
    }
}
