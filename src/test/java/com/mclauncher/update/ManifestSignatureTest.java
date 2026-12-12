package com.mclauncher.update;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 仓库里的 update.json 必须带有效签名，防止发布时漏签。 */
class ManifestSignatureTest {

    private static JsonObject manifest() throws Exception {
        return manifest("update.json");
    }

    private static JsonObject manifest(String name) throws Exception {
        Path file = Path.of(name);
        assertTrue(Files.isRegularFile(file), "update.json 缺失");
        return JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8))
                .getAsJsonObject();
    }

    private static String canonical(JsonObject json) {
        String digest = json.has("jarsha256") && !json.get("jarsha256").getAsString().isBlank()
                ? json.get("jarsha256").getAsString()
                : json.get("jarsha1").getAsString();
        List<String> mirrors = new ArrayList<>();
        if (json.has("mirrors")) {
            json.getAsJsonArray("mirrors").forEach(e -> mirrors.add(e.getAsString()));
        }
        return Updater.canonicalPayload(json.get("version").getAsString(),
                json.get("jar").getAsString(), digest,
                json.has("force") && json.get("force").getAsBoolean(),
                json.has("notes") ? json.get("notes").getAsString() : "", mirrors);
    }

    @Test
    void shippedManifestIsSigned() throws Exception {
        JsonObject json = manifest();
        assertTrue(json.has("sig"), "update.json 必须带签名");
        assertTrue(Updater.verifyManifest(canonical(json), json.get("sig").getAsString(),
                Updater.pinnedPublicKey()));
    }

    @Test
    void betaManifestIsSigned() throws Exception {
        assertTrue(Files.isRegularFile(Path.of("update-beta.json")),
                "update-beta.json 必须存在");
        JsonObject json = manifest("update-beta.json");
        assertTrue(json.has("sig"), "update-beta.json 必须带签名");
        assertTrue(Updater.verifyManifest(canonical(json), json.get("sig").getAsString(),
                Updater.pinnedPublicKey()));
    }

    @Test
    void tamperedManifestFailsVerification() throws Exception {
        JsonObject json = manifest();
        assertTrue(json.has("sig"), "update.json 必须带签名");
        String canonical = canonical(json);
        assertFalse(Updater.verifyManifest(canonical + "tampered",
                json.get("sig").getAsString(), Updater.pinnedPublicKey()));
    }
}
