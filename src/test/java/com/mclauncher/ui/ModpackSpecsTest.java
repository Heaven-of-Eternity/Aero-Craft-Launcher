package com.mclauncher.ui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ModpackSpecsTest {

    @Test
    void detectFabricAndInheritedVersion(@TempDir Path dir) throws Exception {
        String json = "{\"id\":\"myinst\",\"inheritsFrom\":\"1.21.8\","
                + "\"libraries\":[{\"name\":\"net.fabricmc:fabric-loader:0.16.5\"}]}";
        Files.writeString(dir.resolve("myinst.json"), json);
        ModpackSpecs.Meta meta = ModpackSpecs.detect(dir, "myinst");
        assertEquals("1.21.8", meta.mcVersion());
        assertEquals("fabric", meta.loader());
        assertEquals("0.16.5", meta.loaderVersion());
    }

    @Test
    void detectFallsBackToVanilla(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("v.json"), "{\"id\":\"1.20.1\"}");
        ModpackSpecs.Meta meta = ModpackSpecs.detect(dir, "v");
        assertEquals("1.20.1", meta.mcVersion());
        assertEquals("vanilla", meta.loader());
    }

    @Test
    void mmcPackContainsModLoaderComponent(@TempDir Path dir) {
        String pack = ModpackSpecs.mmcPack(new ModpackSpecs.Meta("1.21.8", "fabric", "0.16.5"));
        JsonObject o = JsonParser.parseString(pack).getAsJsonObject();
        assertEquals(1, o.get("formatVersion").getAsInt());
        var comps = o.getAsJsonArray("components");
        assertEquals("net.minecraft", comps.get(0).getAsJsonObject().get("uid").getAsString());
        assertEquals("net.fabricmc.fabric-loader",
                comps.get(1).getAsJsonObject().get("uid").getAsString());
    }

    @Test
    void modrinthIndexIsSelfContained(@TempDir Path dir) throws Exception {
        Path mods = dir.resolve("mods");
        Files.createDirectories(mods);
        Files.write(mods.resolve("a.jar"), new byte[]{1, 2, 3});
        String index = ModpackSpecs.modrinthIndex(dir, "包名", "1.0",
                new ModpackSpecs.Meta("1.21.8", "fabric", "0.16.5"), Map.of());
        JsonObject o = JsonParser.parseString(index).getAsJsonObject();
        assertEquals("1.21.8", o.get("versionId").getAsString());
        // 文件已打进 overrides/，files 列表为空，避免出现空下载地址
        assertEquals(0, o.getAsJsonArray("files").size());
    }

    @Test
    void modrinthIndexHonoursUncheckedDirectory(@TempDir Path dir) throws Exception {
        Path mods = dir.resolve("mods");
        Files.createDirectories(mods);
        Files.write(mods.resolve("a.jar"), new byte[]{1});
        String index = ModpackSpecs.modrinthIndex(dir, "包名", "1.0",
                new ModpackSpecs.Meta("1.21.8", "fabric", "x"), Map.of("mods", false));
        JsonObject o = JsonParser.parseString(index).getAsJsonObject();
        assertEquals(0, o.getAsJsonArray("files").size());
    }
}
