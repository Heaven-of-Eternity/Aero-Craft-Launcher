package com.mclauncher.ui;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.scene.Node;
import javafx.stage.Stage;
import javafx.util.Duration;

/** 弹窗进场动画：淡入 + 轻微缩放上浮，与主界面切换同一套曲线。 */
public final class PopupFx {

    private PopupFx() {
    }

    /** 模态弹窗：动画与阻塞等待同时进行 */
    public static void showAndWait(Stage stage, Node root) {
        if (CardAnimator.isReducedMotion()) {
            stage.showAndWait();
            return;
        }
        root.setOpacity(0);
        root.setScaleX(0.97);
        root.setScaleY(0.97);
        root.setTranslateY(10);
        Timeline t = new Timeline(new KeyFrame(Duration.millis(180),
                new KeyValue(root.opacityProperty(), 1, Motion.EASE_OUT),
                new KeyValue(root.scaleXProperty(), 1, Motion.EASE_OUT),
                new KeyValue(root.scaleYProperty(), 1, Motion.EASE_OUT),
                new KeyValue(root.translateYProperty(), 0, Motion.EASE_OUT)));
        t.play();
        stage.showAndWait();
    }

    public static void show(Stage stage, Node root) {
        if (CardAnimator.isReducedMotion()) {
            stage.show();
            return;
        }
        root.setOpacity(0);
        root.setScaleX(0.97);
        root.setScaleY(0.97);
        root.setTranslateY(10);
        stage.show();
        Timeline t = new Timeline(new KeyFrame(Duration.millis(180),
                new KeyValue(root.opacityProperty(), 1, Motion.EASE_OUT),
                new KeyValue(root.scaleXProperty(), 1, Motion.EASE_OUT),
                new KeyValue(root.scaleYProperty(), 1, Motion.EASE_OUT),
                new KeyValue(root.translateYProperty(), 0, Motion.EASE_OUT)));
        t.play();
    }
}
