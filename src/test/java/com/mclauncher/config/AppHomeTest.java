package com.mclauncher.config;

import com.mclauncher.AppHome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AppHomeTest {

    @TempDir
    Path tempDir;

    @Test
    void explicitHomeWins() {
        Path custom = tempDir.resolve("custom");
        String previous = System.getProperty("acl.home");
        System.setProperty("acl.home", custom.toString());
        try {
            AppHome.resetForTest();
            assertEquals(custom.toAbsolutePath().normalize(),
                    AppHome.home().toAbsolutePath().normalize());
        } finally {
            AppHome.resetForTest();
            if (previous == null) {
                System.clearProperty("acl.home");
            } else {
                System.setProperty("acl.home", previous);
            }
        }
    }
}
