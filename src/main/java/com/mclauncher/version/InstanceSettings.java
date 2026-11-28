package com.mclauncher.version;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;

/**
 * 实例级启动设置：存放在 versions/&lt;id&gt;/acl-instance.json。
 * 值为空 / 0 时表示"跟随全局设置"，不覆盖。
 */
public final class InstanceSettings {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public String javaPath = "";
    public int maxMemory = 0;
    public int minMemory = 0;
    public int windowWidth = 0;
    public int windowHeight = 0;
    public String extraJvmArgs = "";
    public String extraGameArgs = "";
    public String preLaunchCommand = "";
    public String postLaunchCommand = "";

    public static Path fileOf(Path gameDir, String versionId) {
        return gameDir.resolve("versions").resolve(versionId).resolve("acl-instance.json");
    }

    public static InstanceSettings load(Path gameDir, String versionId) {
        try {
            Path file = fileOf(gameDir, versionId);
            if (!Files.isRegularFile(file)) {
                return new InstanceSettings();
            }
            InstanceSettings s = GSON.fromJson(Files.readString(file), InstanceSettings.class);
            return s == null ? new InstanceSettings() : s;
        } catch (Exception e) {
            return new InstanceSettings();
        }
    }

    public boolean hasOverrides() {
        return !javaPath.isBlank() || maxMemory > 0 || minMemory > 0
                || windowWidth > 0 || windowHeight > 0
                || !extraJvmArgs.isBlank() || !extraGameArgs.isBlank()
                || !preLaunchCommand.isBlank() || !postLaunchCommand.isBlank();
    }

    public void save(Path gameDir, String versionId) throws IOException {
        Path file = fileOf(gameDir, versionId);
        Files.createDirectories(file.getParent());
        Files.writeString(file, GSON.toJson(this));
    }

    public static void delete(Path gameDir, String versionId) {
        try {
            Files.deleteIfExists(fileOf(gameDir, versionId));
        } catch (IOException ignored) {
        }
    }
}
