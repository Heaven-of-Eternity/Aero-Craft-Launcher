package com.mclauncher.ui;

import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.TranslateTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

/** 轻量提示条：底部居中浮现，2 秒后自动消失（替代系统 Alert） */
public final class Toast {

    private Toast() {
    }

    public static void show(Node anchor, String message) {
        if (anchor == null || anchor.getScene() == null || message == null
                || message.isBlank()) {
            return;
        }
        if (!(anchor.getScene().getRoot() instanceof StackPane host)) {
            return;
        }
        Label toast = new Label(message);
        toast.getStyleClass().add("app-toast");
        toast.setMaxWidth(520);
        toast.setWrapText(true);
        StackPane.setAlignment(toast, Pos.BOTTOM_CENTER);
        StackPane.setMargin(toast, new Insets(0, 0, 28, 0));
        toast.setOpacity(0);
        toast.setTranslateY(12);
        host.getChildren().add(toast);

        FadeTransition in = new FadeTransition(Duration.millis(160), toast);
        in.setToValue(1);
        TranslateTransition up = new TranslateTransition(Duration.millis(200), toast);
        up.setToY(0);
        in.play();
        up.play();

        PauseTransition hold = new PauseTransition(Duration.millis(2000));
        hold.setOnFinished(e -> {
            FadeTransition out = new FadeTransition(Duration.millis(180), toast);
            out.setToValue(0);
            out.setOnFinished(done -> host.getChildren().remove(toast));
            out.play();
        });
        hold.play();
    }

    public static void info(Node anchor, String title, String message) {
        show(anchor, title == null || title.isBlank() ? message : title + "：" + message);
    }
}
