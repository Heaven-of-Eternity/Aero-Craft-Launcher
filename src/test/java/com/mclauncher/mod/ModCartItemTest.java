package com.mclauncher.mod;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ModCartItemTest {

    @Test
    void sourceSurvivesJsonRoundTrip() {
        var gson = new com.google.gson.Gson();
        var item = new ModCart.Item("238222", "jei", "Just Enough Items",
                "https://cdn.modrinth.com/x.png", java.util.List.of("API"),
                "curseforge");
        String json = gson.toJson(item);
        var back = gson.fromJson(json, ModCart.Item.class);
        assertEquals("curseforge", back.sourceOrModrinth());
        assertEquals("238222", back.projectId());
    }

    @Test
    void legacyItemWithoutSourceDefaultsToModrinth() {
        var gson = new com.google.gson.Gson();
        var back = gson.fromJson("{\"projectId\":\"AANobbMI\",\"slug\":\"sodium\"}",
                ModCart.Item.class);
        assertEquals("modrinth", back.sourceOrModrinth());
    }
}
