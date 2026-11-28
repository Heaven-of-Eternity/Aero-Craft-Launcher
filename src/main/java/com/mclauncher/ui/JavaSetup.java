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
        ListPromptDialog.show(owner, "自动下载 Java",
                "从 Adoptium 下载 Temurin JDK（Windows x64）",
                List.of("21", "17", "25"), choice -> {
                    int major = Integer.parseInt(choice);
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
