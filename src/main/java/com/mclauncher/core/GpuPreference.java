package com.mclauncher.core;

import java.nio.file.Path;
import java.util.Locale;

/**
 * 让 Windows 为 Java 进程优先使用高性能显卡。
 * 原理：写入 HKCU\Software\Microsoft\DirectX\UserGpuPreferences 的 per-exe 项，
 * 值 GpuPreference=2 表示“高性能”（1 为省电）。
 */
public final class GpuPreference {

    private static final String KEY =
            "HKCU\\Software\\Microsoft\\DirectX\\UserGpuPreferences";

    private GpuPreference() {
    }

    /** 按配置的 Java 路径写入/清除显卡偏好；非 Windows 直接忽略 */
    public static void apply(String javaPath, boolean highPerformance) {
        if (javaPath == null || javaPath.isBlank()) {
            return;
        }
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
            return;
        }
        Path javaHome = Path.of(javaPath);
        Path bin = javaHome.getParent();
        if (bin == null) {
            return;
        }
        String data = highPerformance ? "GpuPreference=2;" : "GpuPreference=1;";
        for (String name : new String[]{"java.exe", "javaw.exe"}) {
            Path exe = bin.resolve(name);
            try {
                if (!java.nio.file.Files.isRegularFile(exe)) {
                    continue;
                }
                String value = exe.toAbsolutePath().toString();
                if (highPerformance) {
                    exec("reg", "add", KEY, "/v", value, "/t", "REG_SZ", "/d", data, "/f");
                } else {
                    exec("reg", "add", KEY, "/v", value, "/t", "REG_SZ",
                            "/d", "GpuPreference=0;", "/f");
                }
                com.mclauncher.AuditLog.write("gpu",
                        (highPerformance ? "高性能" : "默认") + " -> " + value);
            } catch (Exception e) {
                com.mclauncher.AuditLog.write("error", "gpu preference failed: " + e);
            }
        }
    }

    private static void exec(String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        p.getInputStream().readAllBytes();
        p.waitFor();
    }
}
