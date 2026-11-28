package com.mclauncher.core;

import org.junit.jupiter.api.Test;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 回归测试：防止再次出现
 *  - Forge 的 client/shim/universal 被误当重复项合并
 *  - asm/gson 多版本共存导致 duplicate classes
 */
class ClasspathDedupeTest {

    private static String join(String... parts) {
        return String.join(File.pathSeparator, parts);
    }

    @Test
    void keepsAllForgeClassifiersOfSameVersion() {
        String cp = join(
                "G:/mc/libraries/net/minecraftforge/forge/26.3-66.1.9/forge-26.3-66.1.9-client.jar",
                "G:/mc/libraries/net/minecraftforge/forge/26.3-66.1.9/forge-26.3-66.1.9-shim.jar",
                "G:/mc/libraries/net/minecraftforge/forge/26.3-66.1.9/forge-26.3-66.1.9-universal.jar");
        String out = ArgumentsBuilder.dedupeClasspath(cp);
        assertTrue(out.contains("client.jar"), "client jar 不能丢");
        assertTrue(out.contains("shim.jar"));
        assertTrue(out.contains("universal.jar"));
    }

    @Test
    void keepsOnlyNewestAsm() {
        String cp = join(
                "G:/mc/libraries/org/ow2/asm/asm/9.8/asm-9.8.jar",
                "G:/mc/libraries/org/ow2/asm/asm/9.11/asm-9.11.jar");
        String out = ArgumentsBuilder.dedupeClasspath(cp);
        assertTrue(out.contains("asm-9.11.jar"));
        assertFalse(out.contains("asm-9.8.jar"));
    }

    @Test
    void keepsOnlyNewestGson() {
        String cp = join(
                "G:/mc/libraries/com/google/code/gson/gson/2.10.1/gson-2.10.1.jar",
                "G:/mc/libraries/com/google/code/gson/gson/2.14.0/gson-2.14.0.jar");
        String out = ArgumentsBuilder.dedupeClasspath(cp);
        assertTrue(out.contains("gson-2.14.0.jar"));
        assertFalse(out.contains("gson-2.10.1.jar"));
    }

    @Test
    void keepsUnrelatedLibrariesUntouched() {
        String cp = join(
                "G:/mc/libraries/com/mojang/brigadier/1.3.11/brigadier-1.3.11.jar",
                "G:/mc/versions/26.3/26.3.jar");
        String out = ArgumentsBuilder.dedupeClasspath(cp);
        assertTrue(out.contains("brigadier-1.3.11.jar"));
        assertTrue(out.contains("26.3.jar"));
    }
}
