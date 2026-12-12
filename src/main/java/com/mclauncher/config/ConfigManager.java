package com.mclauncher.config;

import com.mclauncher.AppInfo;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * 配置管理：负责 LauncherConfig 的 JSON 持久化。
 *
 * <p>配置与游戏目录都固定在 {@code %APPDATA%\ACL} 下，不再跟随进程工作目录。
 * 之前它们都是相对路径，而启动器进程的工作目录可能是 bin/、lib/ 或任意位置，
 * 更致命的是 build/install 每次重新打包会被 Gradle 同步清空 —— 表现为
 * “下载了版本，重新打包后就不见了 / 启动不了”。</p>
 */
public class ConfigManager {

    /** 启动器数据根目录（默认 %APPDATA%\ACL；测试可显式指定） */
    private final Path home;
    private final Path configPath;
    private final Path defaultGameDir;
    /** 旧版配置：工作目录下的 acl-config.json / launcher-config.json，仅用于一次性迁移 */
    private final Path legacyLocal;
    private final Path legacyConfig;

    public ConfigManager() {
        this(resolveHome());
    }

    /** 测试用：显式指定数据目录 */
    ConfigManager(Path home) {
        this.home = home;
        this.configPath = home.resolve(AppInfo.ID + "-config.json");
        this.defaultGameDir = home.resolve("minecraft");
        this.legacyLocal = Paths.get(AppInfo.ID + "-config.json");
        this.legacyConfig = Paths.get("launcher-config.json");
    }

    private static Path resolveHome() {
        String portable = System.getProperty("acl.home");
        if (portable != null && !portable.isBlank()) {
            return Paths.get(portable);
        }
        return Paths.get(System.getenv().getOrDefault("APPDATA",
                System.getProperty("user.home")), "ACL");
    }

    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    /** 读取配置；文件缺失或损坏时回退到默认配置。新文件不存在时兼容读取旧配置文件，不丢既有设置 */
    public LauncherConfig load() {
        LauncherConfig config = read(configPath);
        if (config == null) {
            config = read(legacyLocal);
        }
        if (config == null) {
            config = read(legacyConfig);
        }
        if (config == null) {
            config = new LauncherConfig();
        }
        String before = config.getGameDir();
        normalizeGameDir(config);
        if (before == null || !before.equals(config.getGameDir())) {
            save(config);   // 首次启动即把相对路径固化，避免每次启动都重新猜目录
        }
        return config;
    }

    /** 保存失败的提示通道：由 UI 注入（Toast/弹窗），避免只写 stderr */
    private static volatile java.util.function.Consumer<String> failureReporter;

    public static void setFailureReporter(java.util.function.Consumer<String> reporter) {
        failureReporter = reporter;
    }

    private static void reportFailure(String message) {
        System.err.println(message);
        com.mclauncher.AuditLog.write("config", message);
        java.util.function.Consumer<String> reporter = failureReporter;
        if (reporter != null) {
            try {
                javafx.application.Platform.runLater(() -> reporter.accept(message));
            } catch (IllegalStateException toolkitNotReady) {
                // 启动早期（JavaFX 尚未初始化）只能留在 stderr/审计日志
                System.err.println(message);
            }
        }
    }

    /**
     * 保存配置（顺带把相对游戏目录落成绝对路径）。
     *
     * @return true = 已落盘；false = 失败（已通过 failureReporter 通知）
     */
    public boolean save(LauncherConfig config) {
        try {
            Files.createDirectories(home);
            normalizeGameDir(config);
            // 写盘前临时加密账号令牌与 CurseForge Key，内存里仍保持明文
            String plainKey = config.getCurseForgeApiKey();
            java.util.IdentityHashMap<Account, String[]> plain = new java.util.IdentityHashMap<>();
            for (Account a : config.getAccounts()) {
                plain.put(a, new String[]{a.getAccessToken(), a.getRefreshToken()});
            }
            try {
                config.setCurseForgeApiKey(encryptOrFail(plainKey));
                for (Account a : config.getAccounts()) {
                    a.setAccessToken(encryptOrFail(a.getAccessToken()));
                    a.setRefreshToken(encryptOrFail(a.getRefreshToken()));
                }
                // 原子写：先写临时文件再替换，避免多开时互相写坏 JSON
                Path tmp = configPath.getParent().resolve("acl-config.json.tmp");
                Path lockFile = configPath.getParent().resolve("acl-config.lock");
                Files.writeString(tmp, gson.toJson(config), StandardCharsets.UTF_8);
                try (var ch = java.nio.channels.FileChannel.open(lockFile,
                        java.nio.file.StandardOpenOption.CREATE,
                        java.nio.file.StandardOpenOption.WRITE);
                     var ignored = ch.lock()) {
                    replaceAtomically(tmp);
                } catch (java.nio.channels.OverlappingFileLockException sameJvm) {
                    // 同一个 JVM 里的并发保存：通道锁不可重入，退化为文件级原子替换
                    replaceAtomically(tmp);
                }
                return true;
            } catch (ConfigSaveException encryptFailed) {
                reportFailure("保存配置失败：" + encryptFailed.getMessage());
                return false;
            } catch (IOException ioFailed) {
                reportFailure("保存配置失败（写入磁盘）：" + ioFailed.getMessage());
                return false;
            } finally {
                // 按对象引用还原，避免账号列表变化时下标错位
                for (java.util.Map.Entry<Account, String[]> e : plain.entrySet()) {
                    e.getKey().setAccessToken(e.getValue()[0]);
                    e.getKey().setRefreshToken(e.getValue()[1]);
                }
                config.setCurseForgeApiKey(plainKey);
            }
        } catch (IOException e) {
            reportFailure("保存配置失败（准备目录）：" + e.getMessage());
            return false;
        }
    }

    /** 临时文件替换到正式路径：优先原子移动，失败退回普通替换 */
    private void replaceAtomically(Path tmp) throws IOException {
        try {
            Files.move(tmp, configPath,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception atomicFailed) {
            Files.move(tmp, configPath,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** 加密失败只抛这一种异常，避免与写盘/序列化异常混为一谈 */
    private static String encryptOrFail(String value) {
        try {
            return TokenCipher.encrypt(value);
        } catch (IllegalStateException e) {
            throw new ConfigSaveException("令牌加密失败", e);
        }
    }

    private LauncherConfig read(Path path) {
        if (path == null || !Files.exists(path)) {
            return null;
        }
        try {
            String json = Files.readString(path, StandardCharsets.UTF_8);
            LauncherConfig config = gson.fromJson(json, LauncherConfig.class);
            if (config != null) {
                if (!json.contains("allowMultiInstance")) {
                    config.setAllowMultiInstance(true);
                }
                // 旧配置里的布尔隔离开关迁移成策略值（字段已删除）
                if (json.contains("\"versionIsolation\": true")
                        && !"isolate".equalsIgnoreCase(config.getIsolationPolicy())) {
                    config.setIsolationPolicy("isolate");
                }
                for (Account a : config.getAccounts()) {
                    String at = TokenCipher.decrypt(a.getAccessToken());
                    String rt = TokenCipher.decrypt(a.getRefreshToken());
                    if (at != null) {
                        a.setAccessToken(at);
                    } else {
                        a.setNeedsRelogin(true);
                    }
                    if (rt != null) {
                        a.setRefreshToken(rt);
                    } else {
                        a.setNeedsRelogin(true);
                    }
                }
                String key = TokenCipher.decrypt(config.getCurseForgeApiKey());
                if (key != null) {
                    config.setCurseForgeApiKey(key);
                }
            }
            return config;
        } catch (IOException | RuntimeException e) {
            System.err.println("读取配置失败: " + e.getMessage());
            return null;
        }
    }

    /**
     * 把相对的游戏目录解析成固定绝对路径，并迁移工作目录下的旧 .minecraft。
     * 迁移只做一次：目标已存在时不覆盖，避免把新装的版本冲掉。
     */
    private void normalizeGameDir(LauncherConfig config) {
        String raw = config.getGameDir();
        if (raw == null || raw.isBlank()) {
            config.setGameDir(defaultGameDir.toString());
            return;
        }
        Path configured = Paths.get(raw);
        if (configured.isAbsolute()) {
            return;
        }
        Path legacy = configured.toAbsolutePath();
        try {
            Files.createDirectories(home);
            if (Files.isDirectory(legacy) && !Files.exists(defaultGameDir)) {
                try {
                    Files.move(legacy, defaultGameDir);
                    System.err.println("[ACL] 已迁移游戏目录: " + legacy + " -> " + defaultGameDir);
                } catch (IOException moveFailed) {
                    copyTree(legacy, defaultGameDir);
                    System.err.println("[ACL] 已复制游戏目录（移动失败）: " + moveFailed.getMessage());
                }
            }
        } catch (IOException ignored) {
            // 迁移失败不阻塞启动，用户仍可在设置里手动指定目录
        }
        config.setGameDir(defaultGameDir.toString());
    }

    private void copyTree(Path from, Path to) throws IOException {
        try (var walk = Files.walk(from)) {
            for (Path src : (Iterable<Path>) walk::iterator) {
                Path dst = to.resolve(from.relativize(src).toString());
                if (Files.isDirectory(src)) {
                    Files.createDirectories(dst);
                } else {
                    Files.createDirectories(dst.getParent());
                    Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }
}
