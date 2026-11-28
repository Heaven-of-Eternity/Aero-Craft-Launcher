package com.mclauncher;

import java.nio.file.Path;

/**
 * 缓存根目录。默认放在项目目录下（可用 -Dacl.cache.dir=... 覆盖），
 * 便于开发期集中查看与清理；正式发布可改回系统用户目录。
 */
public final class CachePaths {

    private CachePaths() {
    }

    public static Path root() {
        String custom = System.getProperty("acl.cache.dir");
        if (custom == null || custom.isBlank()) {
            custom = com.mclauncher.AppHome.home().resolve("cache").toString();
        }
        try {
            Path path = Path.of(custom);
            java.nio.file.Files.createDirectories(path);
            return path;
        } catch (Exception e) {
            return Path.of(System.getProperty("user.home"), ".acl-cache");
        }
    }

    public static Path sub(String name) {
        Path dir = root().resolve(name);
        try {
            java.nio.file.Files.createDirectories(dir);
        } catch (Exception ignored) {
        }
        return dir;
    }
}
