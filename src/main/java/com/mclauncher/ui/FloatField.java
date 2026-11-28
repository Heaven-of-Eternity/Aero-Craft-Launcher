package com.mclauncher.ui;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

/**
 * 浮动标签输入框：空且未聚焦时标签在框内当占位符；聚焦或有内容时升到上边框。
 *
 * <p>过渡曲线为「先快后慢」的 ease-out（前 30% 完成大部分位移），
 * 时长 220ms；同一字段上的动画可随时被打断，从当前位置续走。
 */
public final class FloatField {

    /** 快起轻收：起步就给出速度，尾巴慢慢落定 */
    private static final Interpolator EASE_OUT = Interpolator.SPLINE(0.14, 0.86, 0.24, 1);
    private static final int DURATION_MS = 220;
    private static final double ACTIVE_SCALE = 0.84;

    private FloatField() {
    }

    public static StackPane wrap(TextField field, String text, boolean initiallyFilled) {
        Label label = new Label(text);
        label.getStyleClass().add("float-label");
        label.setMouseTransparent(true);
        label.setTranslateX(14);

        StackPane box = new StackPane(field, label);
        StackPane.setAlignment(label, Pos.CENTER_LEFT);

        DoubleProperty y = new SimpleDoubleProperty(0);
        DoubleProperty scale = new SimpleDoubleProperty(1);
        label.translateYProperty().bind(y);
        label.scaleXProperty().bind(scale);
        label.scaleYProperty().bind(scale);

        final Timeline[] running = new Timeline[1];

        Runnable sync = () -> {
            boolean active = field.isFocused() || !field.getText().isEmpty();
            double h = field.getHeight() > 0 ? field.getHeight() : field.getPrefHeight();
            double targetY = active ? -(h / 2.0) + 1 : 0;
            double targetScale = active ? ACTIVE_SCALE : 1.0;

            if (running[0] != null) {
                running[0].stop();
            }
            if (Math.abs(y.get() - targetY) < 0.4 && Math.abs(scale.get() - targetScale) < 0.004) {
                return;
            }
            Timeline timeline = new Timeline(new KeyFrame(Duration.millis(DURATION_MS),
                    new KeyValue(y, targetY, EASE_OUT),
                    new KeyValue(scale, targetScale, EASE_OUT)));
            running[0] = timeline;
            timeline.play();
        };

        field.focusedProperty().addListener((o, a, b) -> sync.run());
        field.textProperty().addListener((o, a, b) -> sync.run());
        Platform.runLater(() -> {
            double h = field.getHeight() > 0 ? field.getHeight() : 36;
            boolean active = initiallyFilled || !field.getText().isEmpty();
            y.set(active ? -(h / 2.0) + 1 : 0);
            scale.set(active ? ACTIVE_SCALE : 1.0);
        });
        return box;
    }
}
