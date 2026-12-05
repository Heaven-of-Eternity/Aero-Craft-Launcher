package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

/** 应用内确认弹窗：标题 + 说明 + 危险操作确认（替代系统 Alert）。 */
public final class ConfirmDialog {

    private ConfirmDialog() {
    }

    /** 兼容旧接口：确认后执行回调 */
    public static void show(javafx.scene.Node ownerNode, String title, String message,
                            String confirmText, boolean danger, Runnable onConfirm) {
        javafx.stage.Window owner = ownerNode != null && ownerNode.getScene() != null
                ? ownerNode.getScene().getWindow() : null;
        if (ask(owner, title, message, confirmText, danger) && onConfirm != null) {
            onConfirm.run();
        }
    }

    /** 兼容旧接口：只有一个"知道了"按钮的提示弹窗 */
    public static void info(javafx.scene.Node ownerNode, String title, String message) {
        if (!javafx.application.Platform.isFxApplicationThread()) {
            javafx.application.Platform.runLater(() -> info(ownerNode, title, message));
            return;
        }
        javafx.stage.Window owner = ownerNode != null && ownerNode.getScene() != null
                ? ownerNode.getScene().getWindow() : null;
        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        if (owner != null) {
            stage.initOwner(owner);
        }
        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("dialog-title");
        Label messageLabel = new Label(message);
        messageLabel.getStyleClass().add("confirm-message");
        messageLabel.setWrapText(true);
        messageLabel.setMaxWidth(340);
        Button ok = new Button("知道了");
        ok.getStyleClass().add("btn-primary");
        ok.setDefaultButton(true);
        ok.setOnAction(e -> stage.close());
        Region spacer = new Region();
        HBox.setHgrow(spacer, javafx.scene.layout.Priority.ALWAYS);
        HBox footer = new HBox(8, spacer, ok);
        footer.setAlignment(Pos.CENTER_RIGHT);
        VBox card = new VBox(12, titleLabel, messageLabel, footer);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(22, 24, 18, 24));
        card.setPrefWidth(380);
        card.setMaxWidth(380);
        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(16));
        javafx.scene.Scene scene = new javafx.scene.Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                ConfirmDialog.class.getResource("/styles/theme.css").toExternalForm());
        ThemeManager.applyTo(root);
        stage.setScene(scene);
        PopupFx.showAndWait(stage, scene.getRoot());
        
    }

    /** @return true = 用户确认 */
    public static boolean ask(javafx.stage.Window owner, String title, String message,
                              String confirmText, boolean danger) {
        // 可能在启动线程里被调用（启动失败提示），Stage 只能在 FX 线程创建
        if (!javafx.application.Platform.isFxApplicationThread()) {
            boolean[] result = {false};
            java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
            javafx.application.Platform.runLater(() -> {
                try {
                    result[0] = ask(owner, title, message, confirmText, danger);
                } finally {
                    latch.countDown();
                }
            });
            try {
                latch.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return result[0];
        }
        boolean[] ok = {false};
        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        if (owner != null) {
            stage.initOwner(owner);
        }

        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("dialog-title");

        Label messageLabel = new Label(message);
        messageLabel.getStyleClass().add("confirm-message");
        messageLabel.setWrapText(true);
        messageLabel.setMaxWidth(340);

        Button cancel = new Button("取消");
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> stage.close());

        Button confirm = new Button(confirmText);
        confirm.getStyleClass().add("btn-primary");
        if (danger) {
            confirm.getStyleClass().add("btn-danger");
        }
        confirm.setDefaultButton(true);
        confirm.setOnAction(e -> {
            ok[0] = true;
            com.mclauncher.AuditLog.write("dialog", "confirm " + title);
            stage.close();
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, javafx.scene.layout.Priority.ALWAYS);
        HBox footer = new HBox(8, spacer, cancel, confirm);
        footer.setAlignment(Pos.CENTER_RIGHT);

        VBox card = new VBox(12, titleLabel, messageLabel, footer);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(22, 24, 18, 24));
        card.setPrefWidth(380);
        card.setMaxWidth(380);

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(16));
        javafx.scene.Scene scene = new javafx.scene.Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                ConfirmDialog.class.getResource("/styles/theme.css").toExternalForm());
        // 必须注入当前主题色，否则 -mc-primary 会回落到 theme.css 默认的琥珀
        ThemeManager.applyTo(root);
        stage.setScene(scene);
        stage.showAndWait();
        return ok[0];
    }
}
