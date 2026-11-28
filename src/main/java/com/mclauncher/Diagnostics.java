package com.mclauncher;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** 一键诊断包：日志 + 配置（脱敏）+ 环境信息 */
public final class Diagnostics {

    private Diagnostics() {
    }

    public static Path export() throws Exception {
        Path home = AppHome.home();
        Path out = home.resolve("diagnostics-"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                + ".zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(out))) {
            addLogs(zos, home.resolve("logs"));
            addConfig(zos, home.resolve("acl-config.json"));
            addText(zos, "environment.txt", environment());
        }
        return out;
    }

    private static void addLogs(ZipOutputStream zos, Path logs) {
        if (!Files.isDirectory(logs)) {
            return;
        }
        try (var stream = Files.list(logs)) {
            for (Path f : stream.toList()) {
                try {
                    if (Files.isRegularFile(f)) {
                        addText(zos, "logs/" + f.getFileName(),
                                Files.readString(f));
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static void addConfig(ZipOutputStream zos, Path config) {
        try {
            if (!Files.isRegularFile(config)) {
                return;
            }
            String json = Files.readString(config);
            json = json.replaceAll("(\"accessToken\"\\s*:\\s*\")[^\"]*", "$1***")
                    .replaceAll("(\"refreshToken\"\\s*:\\s*\")[^\"]*", "$1***")
                    .replaceAll("(\"curseForgeApiKey\"\\s*:\\s*\")[^\"]*", "$1***");
            addText(zos, "acl-config.json", json);
        } catch (Exception ignored) {
        }
    }

    private static String environment() {
        return "version=" + AppInfo.VERSION + "\n"
                + "java=" + System.getProperty("java.version") + "\n"
                + "os=" + System.getProperty("os.name") + " " + System.getProperty("os.version")
                + "\n" + "home=" + AppHome.home() + "\n";
    }

    private static void addText(ZipOutputStream zos, String name, String text) throws Exception {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        zos.closeEntry();
    }
}
