package com.mclauncher.ui;

import javafx.scene.image.Image;
import javafx.stage.Stage;

/** 统一给每个自建窗口设置应用图标，避免任务栏/Alt+Tab 显示 JavaFX 默认图标。 */
public final class WindowIcons {

    private static final String[] ICONS = {
            "/images/icon.png", "/images/icon-64.png", "/images/icon-32.png"
    };

    private WindowIcons() {
    }

    public static void apply(Stage stage) {
        if (stage == null) {
            return;
        }
        for (String path : ICONS) {
            var url = WindowIcons.class.getResource(path);
            if (url == null) {
                continue;
            }
            Image image = new Image(url.toExternalForm());
            if (image.isError()) {
                // 静默加载失败会让任务栏回退成默认图标，这里至少留一条记录
                com.mclauncher.AuditLog.write("ui", "icon load failed: " + path);
                continue;
            }
            stage.getIcons().add(image);
        }
    }
}
