package com.mclauncher.update;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 签发端与验证端必须用同一份载荷实现。 */
class ManifestPayloadTest {

    @Test
    void canonicalEncodingUsesLengthPrefixAndUtf16Units() {
        String payload = ManifestPayload.canonical("1.0.0", "http://x/a.jar", "abc",
                false, "中文", List.of("https://m/{url}"));
        assertEquals("5:1.0.0\n14:http://x/a.jar\n3:abc\n5:false\n2:中文\n15:https://m/{url}\n",
                payload);
    }

    @Test
    void updaterDelegatesToManifestPayload() {
        assertEquals(ManifestPayload.canonical("1.0.0", "jar", "d", true, "n", List.of()),
                Updater.canonicalPayload("1.0.0", "jar", "d", true, "n", List.of()));
    }

    @Test
    void newlineInNotesDoesNotBreakStructure() {
        String payload = ManifestPayload.canonical("1", "j", "d", false, "a\nb", List.of());
        assertEquals("1:1\n1:j\n1:d\n5:false\n3:a\nb\n0:\n", payload);
    }
}
