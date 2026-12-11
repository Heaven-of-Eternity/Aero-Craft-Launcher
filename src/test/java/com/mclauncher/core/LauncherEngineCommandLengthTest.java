package com.mclauncher.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 命令行长度阈值：超过 28000 字符必须告警（Windows 上限 32767）。 */
class LauncherEngineCommandLengthTest {

    @Test
    void belowThresholdIsFine() {
        assertFalse(LauncherEngine.commandTooLong(28000));
        assertFalse(LauncherEngine.commandTooLong(12000));
    }

    @Test
    void aboveThresholdWarns() {
        assertTrue(LauncherEngine.commandTooLong(28001));
        assertTrue(LauncherEngine.commandTooLong(32700));
    }
}
