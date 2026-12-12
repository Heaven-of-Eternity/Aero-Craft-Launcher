package com.mclauncher;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 便携模式数据根：与启动器可执行文件同目录的 {@code ACL-data}。
 * 规则与 HMCL 一致——从哪个盘/目录运行，就在那里生成数据目录；
 * 目录不可写（如只读盘、Program Files）时回退到 {@code %APPDATA%\ACL}。
 */
public final class AppHome {

    public static final String DIR_NAME = "ACL-data";

    private static Path home;
    private static boolean portable;

    /** 启动时把 versions/ 列表写进审计日志，便于事后确认"哪个目录何时消失" */
    public static void snapshotVersions(String gameDir) {
        try {
            Path versions = Path.of(gameDir).resolve("versions");
            if (!java.nio.file.Files.isDirectory(versions)) {
                return;
            }
            try (var stream = java.nio.file.Files.list(versions)) {
                String list = stream.map(p -> p.getFileName().toString())
                        .sorted().reduce((a, b) -> a + ", " + b).orElse("(空)");
                com.mclauncher.AuditLog.write("versions", "startup: " + list);
            }
        } catch (Exception ignored) {   // 指针/写探测失败时按回退目录处理，属预期
        }
    }

    private AppHome() {
    }

    /** 在启动最早阶段调用一次；之后 {@link #home()} 稳定可用 */
    public static synchronized void init() {
        if (home != null) {
            return;
        }
        Path exeDir = resolveExeDir();
        // 显式指定的数据目录优先（自动化测试 / 多实例调试）
        String explicit = System.getProperty("acl.home");
        if (explicit != null && !explicit.isBlank()) {
            try {
                Path customDir = Path.of(explicit);
                Files.createDirectories(customDir);
                home = customDir;
                portable = true;
                Files.createDirectories(home.resolve("cache"));
                Files.createDirectories(home.resolve("logs"));
                migrateOldConfig(home);
                migrateOldLogs(home);
                return;
            } catch (Exception ignored) {   // 指针/写探测失败时按回退目录处理，属预期
            }
        }
        // 用户在设置里指定的位置优先（启动器目录下的 acl-home.path 指针）
        Path pointer = exeDir == null ? null : exeDir.resolve("acl-home.path");
        if (pointer != null && Files.isRegularFile(pointer)) {
            try {
                String custom = Files.readString(pointer).trim();
                if (!custom.isBlank()) {
                    Path customDir = Path.of(custom);
                    Files.createDirectories(customDir);
                    home = customDir;
                    portable = true;
                    System.setProperty("acl.home", home.toString());
                    Files.createDirectories(home.resolve("cache"));
                    Files.createDirectories(home.resolve("logs"));
                    migrateOldConfig(home);
                    migrateOldLogs(home);
                    return;
                }
            } catch (Exception ignored) {   // 指针/写探测失败时按回退目录处理，属预期
            }
        }
        Path candidate = exeDir == null ? null : exeDir.resolve(DIR_NAME);
        Path fallback = Path.of(System.getenv().getOrDefault("APPDATA",
                System.getProperty("user.home")), "ACL");
        Path chosen = null;
        if (candidate != null) {
            try {
                Files.createDirectories(candidate);
                Path probe = candidate.resolve(".write-test");
                Files.writeString(probe, "ok");
                Files.deleteIfExists(probe);
                chosen = candidate;
                portable = true;
            } catch (Exception ignored) {   // 指针/写探测失败时按回退目录处理，属预期
                chosen = null;
            }
        }
        if (chosen == null) {
            try {
                Files.createDirectories(fallback);
            } catch (Exception ignored) {   // 指针/写探测失败时按回退目录处理，属预期
            }
            chosen = fallback;
            portable = false;
        }
        home = chosen;
        System.setProperty("acl.home", home.toString());
        try {
            Files.createDirectories(home.resolve("cache"));
            Files.createDirectories(home.resolve("logs"));
        } catch (Exception ignored) {   // 指针/写探测失败时按回退目录处理，属预期
        }
        migrateOldConfig(home);
        migrateOldLogs(home);
    }

    /** 启动器所在目录（供设置页写指针文件） */
    public static Path launcherDir() {
        init();
        return resolveExeDir();
    }

    public static Path home() {
        init();
        return home;
    }

    /** 仅测试：重置解析状态，便于用不同 -Dacl.home 重复初始化 */
    public static synchronized void resetForTest() {
        home = null;
        portable = false;
    }

    public static boolean isPortable() {
        init();
        return portable;
    }

    /** 启动器所在目录：优先 jpackage 的 app 路径，其次 jar 位置，最后工作目录 */
    private static Path resolveExeDir() {
        try {
            String appPath = System.getProperty("jpackage.app-path");
            if (appPath != null && !appPath.isBlank()) {
                return Path.of(appPath).toAbsolutePath().getParent();
            }
            var src = AppHome.class.getProtectionDomain().getCodeSource();
            if (src != null && src.getLocation() != null) {
                Path p = Path.of(src.getLocation().toURI()).toAbsolutePath();
                // .../lib/ACL-x.jar → 取启动器根目录（lib 的上一级）
                if (p.getParent() != null && "lib".equals(String.valueOf(
                        p.getParent().getFileName()))) {
                    return p.getParent().getParent();
                }
                if (Files.isDirectory(p)) {
                    // 开发/测试运行（build/classes/java/main）不要把 ACL-data 写进构建目录
                    String path = p.toString().replace(java.io.File.separatorChar, '/');
                    if (path.contains("/build/classes/")) {
                        return Path.of(System.getProperty("user.dir")).toAbsolutePath();
                    }
                    return p;
                }
                return p.getParent();
            }
        } catch (Exception ignored) {   // 指针/写探测失败时按回退目录处理，属预期
        }
        return Path.of(System.getProperty("user.dir")).toAbsolutePath();
    }

    /** 老用户数据（%APPDATA%\ACL\acl-config.json）首次便携启动时复制过来 */
    /** 旧版把 game-launch.log / download-errors.log 放在 %APPDATA%\ACL，迁移到当前数据根 */
    private static void migrateOldLogs(Path target) {
        try {
            Path legacy = Path.of(System.getenv().getOrDefault("APPDATA",
                    System.getProperty("user.home")), "ACL");
            String stamp = java.time.LocalDate.now().toString().replace("-", "");
            for (String name : new String[]{"game-launch.log", "download-errors.log"}) {
                Path old = legacy.resolve(name);
                Path now = target.resolve(name);
                if (!Files.isRegularFile(old)) {
                    continue;
                }
                if (!Files.isRegularFile(now)) {
                    Files.copy(old, now);
                    com.mclauncher.AuditLog.write("migrate", "log copied " + name
                            + " -> " + now + " size=" + Files.size(now));
                }
                try {
                    Path archived = old.resolveSibling(name + ".migrated-" + stamp);
                    Files.move(old, archived,
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    scrub(archived);
                } catch (Exception ignored) {
                }
            }
        } catch (Exception e) {
            com.mclauncher.AuditLog.write("migrate", "log migrate failed: " + e);
        }
    }

    /** 归档日志同样按当前规则脱敏，避免明文用户名/UUID 长期留在旧目录 */
    private static void scrub(Path file) throws java.io.IOException {
        java.util.List<String> lines = Files.readAllLines(file,
                java.nio.charset.StandardCharsets.UTF_8);
        java.util.List<String> cleaned = new java.util.ArrayList<>(lines.size());
        boolean changed = false;
        for (String line : lines) {
            String s = com.mclauncher.AuditLog.sanitize(line);
            changed |= !s.equals(line);
            cleaned.add(s);
        }
        if (changed) {
            Files.write(file, cleaned, java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    private static void migrateOldConfig(Path target) {
        try {
            Path old = Path.of(System.getenv().getOrDefault("APPDATA",
                    System.getProperty("user.home")), "ACL", "acl-config.json");
            Path now = target.resolve("acl-config.json");
            if (Files.isRegularFile(old) && !Files.isRegularFile(now)) {
                Files.copy(old, now);
                // 旧文件不再装成活配置，避免两套数据分叉
                try {
                    String stamp = java.time.LocalDate.now().toString().replace("-", "");
                    Files.move(old, old.resolveSibling("acl-config.json.migrated-" + stamp),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {   // 指针/写探测失败时按回退目录处理，属预期
        }
    }
}
