package com.mclauncher.ui;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.util.Duration;

/** 右上角浮出的更新通知：从左向右滑入 + 淡入。 */
public final class UpdateToast {

    private UpdateToast() {
    }

    public static void show(StackPane host, String version, String notes,
                            Runnable onUpdate, Runnable onIgnore) {
        if (host == null) {
            return;
        }
        // 图标：细描边圆形上箭头，克制不抢戏
        SVGPath icon = new SVGPath();
        icon.setContent("M 8 5.4 A 6.6 6.6 0 1 0 8 18.6 A 6.6 6.6 0 1 0 8 5.4 Z "
                + "M 8 15 L 8 8 M 5.2 10.8 L 8 8 L 10.8 10.8");
        icon.getStyleClass().add("toast-icon");

        Label kicker = new Label("更新可用");
        kicker.getStyleClass().add("toast-kicker");
        Label title = new Label(version);
        title.getStyleClass().add("toast-version");
        HBox titleRow = new HBox(7, kicker, title);
        titleRow.setAlignment(Pos.CENTER_LEFT);

        Label body = new Label(notes == null || notes.isBlank()
                ? "包含新功能与问题修复" : notes.replace("\n", "  ·  "));
        body.getStyleClass().add("toast-sub");
        body.setWrapText(true);
        body.setMaxWidth(300);

        VBox text = new VBox(3, titleRow, body);
        HBox.setHgrow(text, Priority.ALWAYS);

        // 关闭：细线叉，贴右上
        SVGPath cross = new SVGPath();
        cross.setContent("M 1 1 L 6 6 M 6 1 L 1 6");
        cross.getStyleClass().add("toast-close-icon");
        Button close = new Button();
        close.setGraphic(cross);
        close.getStyleClass().add("toast-close");
        close.setOnAction(e -> dismiss(host, onIgnore));

        HBox head = new HBox(11, icon, text, close);
        head.setAlignment(Pos.TOP_LEFT);

        Region rule = new Region();
        rule.getStyleClass().add("toast-rule");

        Button ignore = new Button("忽略此版本");
        ignore.getStyleClass().add("toast-link");
        ignore.setOnAction(e -> dismiss(host, onIgnore));
        Button update = new Button("立即更新");
        update.getStyleClass().add("toast-action");
        update.setOnAction(e -> {
            host.getChildren().remove(host.lookup("#aclUpdateToast"));
            if (onUpdate != null) {
                onUpdate.run();
            }
        });
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox actions = new HBox(6, spacer, ignore, update);
        actions.setAlignment(Pos.CENTER_RIGHT);

        VBox card = new VBox(11, head, rule, actions);
        card.setId("aclUpdateToast");
        card.getStyleClass().add("update-toast");
        card.setPadding(new Insets(14, 14, 12, 15));
        card.setMaxWidth(360);
        card.setMaxHeight(Region.USE_PREF_SIZE);

        StackPane.setAlignment(card, Pos.TOP_RIGHT);
        StackPane.setMargin(card, new Insets(52, 20, 0, 0));
        host.getChildren().add(card);

        card.setTranslateX(-26);
        card.setOpacity(0);
        Interpolator ease = Interpolator.SPLINE(0.22, 0.72, 0.18, 1);
        new Timeline(new KeyFrame(Duration.millis(300),
                new KeyValue(card.translateXProperty(), 0, ease),
                new KeyValue(card.opacityProperty(), 1, ease))).play();
    }

    private static void dismiss(StackPane host, Runnable onIgnore) {
        javafx.scene.Node node = host.lookup("#aclUpdateToast");
        if (node == null) {
            return;
        }
        new Timeline(new KeyFrame(Duration.millis(170),
                new KeyValue(node.opacityProperty(), 0),
                new KeyValue(node.translateXProperty(), 20))).play();
        javafx.animation.PauseTransition wait =
                new javafx.animation.PauseTransition(Duration.millis(190));
        wait.setOnFinished(e -> host.getChildren().remove(node));
        wait.play();
        if (onIgnore != null) {
            onIgnore.run();
        }
    }
}
