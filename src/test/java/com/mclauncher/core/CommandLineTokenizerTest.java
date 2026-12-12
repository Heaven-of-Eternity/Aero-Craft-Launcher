package com.mclauncher.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandLineTokenizerTest {

    @Test
    void keepsQuotedPathAsOneToken() {
        List<String> tokens = CommandLineTokenizer.split(
                "-Xmx2G \"-Djava.library.path=C:\\Program Files\\Java\\natives\" -Dfoo=bar");
        assertEquals(3, tokens.size());
        assertTrue(tokens.get(1).startsWith("-Djava.library.path=C:"), tokens.get(1));
        assertTrue(tokens.get(1).endsWith("Program Files" + java.io.File.separator
                + "Java" + java.io.File.separator + "natives"), tokens.get(1));
    }

    @Test
    void handlesSingleQuotesAndEscapes() {
        assertEquals(List.of("a b", "c"), CommandLineTokenizer.split("'a b' c"));
        assertEquals(List.of("a b"), CommandLineTokenizer.split("a\\ b"));
    }

    @Test
    void rejectsControlCharactersInAccountFields() {
        assertThrows(IllegalArgumentException.class,
                () -> LauncherEngine.requireSafeArgument("用户名", "bad\nname", 64));
        assertThrows(IllegalArgumentException.class,
                () -> LauncherEngine.requireSafeArgument("访问令牌", "tok\"en", 64));
        assertTrue(true);
    }

    @Test
    void acceptsNormalAccountFields() {
        LauncherEngine.requireSafeArgument("用户名", "Steve_123", 64);
        LauncherEngine.requireSafeArgument("访问令牌", "eyJhbGciOi.payload.sig", 8192);
    }
}
