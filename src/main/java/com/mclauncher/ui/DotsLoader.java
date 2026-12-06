package com.mclauncher.ui;

import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.geometry.Pos;
import javafx.scene.layout.HBox;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.List;

/** 三个跳动的点：轻量加载指示，替代一行「正在加载…」文字 */
public final class DotsLoader extends HBox {

    private final List<Timeline> animations = new ArrayList<>();
    private final boolean reduced = CardAnimator.isReducedMotion();

    public DotsLoader() {
        super(5);
        setAlignment(Pos.CENTER_LEFT);
        setVisible(false);
        setManaged(false);

        for (int i = 0; i < 3; i++) {
            Circle dot = new Circle(3);
            dot.getStyleClass().add("dots-loader-dot");
            getChildren().add(dot);

            Timeline one = new Timeline(
                    new KeyFrame(Duration.ZERO,
                            new KeyValue(dot.translateYProperty(), 0,
                                    Interpolator.EASE_BOTH)),
                    new KeyFrame(Duration.millis(260),
                            new KeyValue(dot.translateYProperty(), -4,
                                    Interpolator.EASE_BOTH)),
                    new KeyFrame(Duration.millis(520),
                            new KeyValue(dot.translateYProperty(), 0,
                                    Interpolator.EASE_BOTH)));
            one.setCycleCount(Animation.INDEFINITE);
            one.setDelay(Duration.millis(i * 110));
            animations.add(one);
        }
    }

    /** 显示并开始跳动 */
    public void start() {
        setManaged(true);
        setVisible(true);
        if (!reduced) {
            for (Timeline animation : animations) {
                animation.play();
            }
        }
    }

    /** 停止并隐藏 */
    public void stop() {
        setVisible(false);
        setManaged(false);
        for (Timeline animation : animations) {
            animation.stop();
        }
        for (var node : getChildren()) {
            node.setTranslateY(0);
        }
    }
}
