package com.mclauncher.ui;

import com.mclauncher.config.ConfigManager;
import com.mclauncher.config.LauncherConfig;
import com.mclauncher.core.JavaDetector;
import com.mclauncher.download.DownloadCenter;
import com.mclauncher.download.JavaDownloader;
import javafx.application.Platform;

import java.util.List;

/** 自动下载 Java 的统一入口：设置页与启动失败提示共用 */
public final class JavaSetup {

    private JavaSetup() {
    }

    public static void prompt(javafx.stage.Window owner, LauncherConfig config,
                              ConfigManager configManager, java.util.function.Consumer<String> onDone) {
        JavaDownloadDialog.show(owner, major -> {
                    DownloadCenter.start("Java " + major, "准备下载…", task -> {
                        try {
                            var exe = JavaDownloader.install(major, task);
                            Platform.runLater(() -> {
                                config.setJavaPath(exe.toString());
                                configManager.save(config);
                                com.mclauncher.AuditLog.write("java",
                                        "installed " + major + " -> " + exe);
                                if (onDone != null) {
                                    onDone.accept(exe.toString());
                                }
                            });
                        } catch (Exception ex) {
                            throw new RuntimeException(ex);
                        }
                    });
        });
    }


    /**
     * 一键修复：自动挑一个满足要求的 64 位 Java；一个都没有就自动下载。
     * 成功后直接回调，让调用方重新启动游戏，不需要用户选文件。
     */
    public static void quickFix(javafx.stage.Window owner, LauncherConfig config,
                                ConfigManager configManager, int requiredMajor,
                                java.util.function.Consumer<String> log,
                                Runnable onReady) {
        int need = requiredMajor <= 0 ? 21 : requiredMajor;
        JavaDetector.JavaInfo best = null;
        for (JavaDetector.JavaInfo info : JavaDetector.detectAll()) {
            if (!info.is64Bit() || info.majorVersion() < need) {
                continue;
            }
            if (best == null
                    || info.majorVersion() > best.majorVersion()
                    || (info.majorVersion() == best.majorVersion()
                    && best.path().toLowerCase(java.util.Locale.ROOT).contains("zulu")
                    && !info.path().toLowerCase(java.util.Locale.ROOT).contains("zulu"))) {
                best = info;
            }
        }
        if (best != null) {
            JavaDetector.JavaInfo chosen = best;
            Platform.runLater(() -> {
                config.setJavaPath(chosen.path());
                configManager.save(config);
                com.mclauncher.AuditLog.write("java", "quickFix -> " + chosen.path());
                if (log != null) {
                    log.accept("已自动选择 Java " + chosen.majorVersion() + "：" + chosen.path());
                }
                com.mclauncher.ui.Toast.show(owner != null ? owner.getScene().getRoot() : null,
                        "已自动选择 Java " + chosen.majorVersion());
                if (onReady != null) {
                    onReady.run();
                }
            });
            return;
        }
        // 一个可用 Java 都没有：直接下载，不再弹选择框
        int major = need >= 25 ? 25 : 21;
        if (log != null) {
            log.accept("没有可用的 Java，自动下载 Java " + major + "…");
        }
        DownloadCenter.start("Java " + major, "自动下载 Java " + major + "…", task -> {
            try {
                var exe = JavaDownloader.install(major, task);
                Platform.runLater(() -> {
                    config.setJavaPath(exe.toString());
                    configManager.save(config);
                    com.mclauncher.AuditLog.write("java", "quickFix downloaded -> " + exe);
                    com.mclauncher.ui.Toast.show(
                            owner != null ? owner.getScene().getRoot() : null,
                            "Java " + major + " 已就绪");
                    if (onReady != null) {
                        onReady.run();
                    }
                });
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        });
    }

    /** 给启动失败提示用：下载完成后顺便刷新设置页里的 Java 列表 */
    public static void promptAfterFailure(javafx.stage.Window owner, LauncherConfig config,
                                          ConfigManager configManager, Runnable onInstalled) {
        prompt(owner, config, configManager, path -> {
            JavaDetector.JavaInfo info = JavaDetector.verify(path);
            com.mclauncher.ui.Toast.show(owner != null ? owner.getScene().getRoot() : null,
                    "Java 已安装：" + (info == null ? path : info.toString()));
            if (onInstalled != null) {
                onInstalled.run();
            }
        });
    }
}
