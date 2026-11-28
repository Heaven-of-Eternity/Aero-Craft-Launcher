package com.mclauncher.ui;

import javafx.animation.FadeTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/** 三选一弹窗：主操作 / 次操作 / 取消，用于「自动补齐前置」这类流程 */
public final class ChoiceDialog {

    private ChoiceDialog() {
    }

    public static void show(Node owner, String title, String message,
                            String primaryText, String secondaryText,
                            Runnable onPrimary, Runnable onSecondary) {
        show(owner, title, message == null ? null : new Label(message) {{
            setWrapText(true);
            setMaxWidth(400);
            getStyleClass().add("cdlg-msg");
        }}, primaryText, secondaryText, onPrimary, onSecondary);
    }

    /** 带自定义内容区的版本（如可展开的缺失前置列表） */
    public static void show(Node owner, String title, Node content,
                            String primaryText, String secondaryText,
                            Runnable onPrimary, Runnable onSecondary) {
        if (owner == null || owner.getScene() == null
                || !(owner.getScene().getRoot() instanceof Pane root)) {
            return;
        }
        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("cdlg-title");
        Button cancel = new Button("取消");
        cancel.getStyleClass().add("cdlg-cancel");
        Button secondary = new Button(secondaryText);
        secondary.getStyleClass().add("cdlg-cancel");
        Button primary = new Button(primaryText);
        primary.getStyleClass().add("cdlg-primary");

        Region spacer = new Region();
        HBox.setHgrow(spacer, javafx.scene.layout.Priority.ALWAYS);
        HBox buttons = new HBox(8, spacer, cancel, secondary, primary);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        VBox card = new VBox(10, titleLabel);
        if (content != null) {
            card.getChildren().add(content);
        }
        card.getChildren().add(buttons);
        card.getStyleClass().add("cdlg-card");
        card.setPadding(new Insets(18, 18, 14, 18));
        card.setMaxWidth(440);
        card.setMaxHeight(Region.USE_PREF_SIZE);

        StackPane overlay = new StackPane(card);
        overlay.getStyleClass().add("cdlg-scrim");
        overlay.setPickOnBounds(true);
        overlay.setMaxWidth(Double.MAX_VALUE);
        overlay.setMaxHeight(Double.MAX_VALUE);
        if (root instanceof Region region) {
            overlay.prefWidthProperty().bind(region.widthProperty());
            overlay.prefHeightProperty().bind(region.heightProperty());
        }

        Runnable close = () -> {
            if (!root.getChildren().contains(overlay)) {
                return;
            }
            FadeTransition fade = new FadeTransition(Duration.millis(120), overlay);
            fade.setToValue(0);
            fade.setOnFinished(e -> root.getChildren().remove(overlay));
            fade.play();
        };

        cancel.setOnAction(e -> close.run());
        secondary.setOnAction(e -> {
            close.run();
            if (onSecondary != null) {
                onSecondary.run();
            }
        });
        primary.setOnAction(e -> {
            close.run();
            if (onPrimary != null) {
                onPrimary.run();
            }
        });
        overlay.setOnMouseClicked(e -> {
            if (e.getTarget() == overlay) {
                close.run();
            }
        });

        overlay.setOpacity(0);
        root.getChildren().add(overlay);
        FadeTransition fade = new FadeTransition(Duration.millis(140), overlay);
        fade.setToValue(1);
        fade.play();
    }
}
