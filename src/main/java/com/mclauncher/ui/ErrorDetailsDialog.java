package com.mclauncher.ui;

import com.mclauncher.AppInfo;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

/** 失败详情：一句人话 + 可选堆栈，默认收起 */
public final class ErrorDetailsDialog {

    private ErrorDetailsDialog() {
    }

    public static void show(javafx.scene.Node ownerNode, String title, String summary,
                            String detail) {
        javafx.stage.Window owner = ownerNode == null || ownerNode.getScene() == null
                ? null : ownerNode.getScene().getWindow();

        Label heading = new Label(title);
        heading.getStyleClass().add("dialog-title");
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        Button close = new Button("关闭");
        close.getStyleClass().add("history-clear");
        HBox head = new HBox(10, heading, gap, close);
        head.setAlignment(Pos.CENTER_LEFT);

        Label message = new Label(summary == null || summary.isBlank() ? "未知错误" : summary);
        message.getStyleClass().add("integrity-status");
        message.setWrapText(true);
        message.setMaxWidth(400);

        Label hint = new Label("可以先重试；反复失败请检查网络或文件是否完整。");
        hint.getStyleClass().add("integrity-detail");
        hint.setWrapText(true);
        hint.setMaxWidth(400);

        Label toggle = new Label("查看详情 ▸");
        toggle.getStyleClass().add("history-clear");

        Label stack = new Label(detail == null || detail.isBlank() ? "无详细信息" : detail);
        stack.getStyleClass().add("error-stack");
        stack.setWrapText(false);
        ScrollPane stackScroll = new ScrollPane(stack);
        stackScroll.setFitToWidth(true);
        stackScroll.setPrefHeight(150);
        stackScroll.getStyleClass().add("inst-scroll");
        stackScroll.setVisible(false);
        stackScroll.setManaged(false);

        toggle.setOnMouseClicked(e -> {
            boolean show = !stackScroll.isVisible();
            stackScroll.setVisible(show);
            stackScroll.setManaged(show);
            toggle.setText(show ? "收起详情 ▾" : "查看详情 ▸");
        });

        Button copy = new Button("复制错误");
        copy.getStyleClass().add("btn-secondary");
        copy.setOnAction(e -> {
            ClipboardContent content = new ClipboardContent();
            content.putString((summary == null ? "" : summary) + "\n\n"
                    + (detail == null ? "" : detail) + "\n\nACL " + AppInfo.VERSION);
            Clipboard.getSystemClipboard().setContent(content);
            copy.setText("已复制");
            copy.setDisable(true);
        });

        Region actionGap = new Region();
        HBox.setHgrow(actionGap, Priority.ALWAYS);
        HBox actions = new HBox(8, toggle, actionGap, copy);
        actions.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(12, head, message, hint, actions, stackScroll);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(20, 22, 18, 22));
        card.setPrefWidth(460);
        card.setMaxWidth(460);

        Stage stage = new Stage();
        stage.initOwner(owner);
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        close.setOnAction(e -> stage.close());

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(16));
        ThemeManager.applyTo(root);
        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                ErrorDetailsDialog.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.showAndWait();
    }
}
