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
            if (url != null) {
                stage.getIcons().add(new Image(url.toExternalForm()));
            }
        }
    }
}
