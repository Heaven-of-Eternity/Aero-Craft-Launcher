package com.mclauncher.ui;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.scene.control.ContextMenu;
import javafx.scene.layout.Region;
import javafx.util.Duration;

/** 右键菜单的进场动画：淡入 + 轻微缩放，与页面切换同一套曲线。 */
public final class MenuFx {

    private MenuFx() {
    }

    public static void attach(ContextMenu menu) {
        // 所有菜单统一挂上"预测锥"意图判定
        HoverIntent.attach(menu);
        menu.setOnShowing(e -> {
            if (CardAnimator.isReducedMotion()) {
                return;
            }
            Platform.runLater(() -> {
                try {
                    var scene = menu.getScene();
                    if (scene == null || !(scene.getRoot() instanceof Region root)) {
                        return;
                    }
                    root.setOpacity(0);
                    // 透明度走时间曲线，缩放走弹簧：观感更"有回弹"
                    Timeline t = new Timeline(new KeyFrame(Duration.millis(150),
                            new KeyValue(root.opacityProperty(), 1, Interpolator.SPLINE(0.22, 0.72, 0.16, 1))));
                    t.play();
                    SpringMotion.popScale(root, 0.96);
                } catch (Exception ignored) {
                }
            });
        });
    }
}
