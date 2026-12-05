package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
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

/**
 * 微软设备码提示窗：与启动器同一套奶油白 + 琥珀强调的视觉，替代系统 Alert。
 */
public final class MicrosoftCodeDialog {

    private final Stage stage = new Stage();
    private final Label codeLabel = new Label();
    private final javafx.scene.image.ImageView qrView = new javafx.scene.image.ImageView();
    private Runnable onCancel;
    /** 由设备码响应给出，通常是 https://microsoft.com/devicelogin */
    private String verificationUri = "https://microsoft.com/devicelogin";

    public MicrosoftCodeDialog(javafx.stage.Window owner) {
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        stage.setTitle("微软登录");
        if (owner != null) {
            stage.initOwner(owner);
        }

        Label title = new Label("微软账号登录");
        title.getStyleClass().add("ms-code-title");

        Label desc = new Label("请在浏览器打开微软登录页，并输入下面的代码");
        desc.getStyleClass().add("ms-code-desc");
        desc.setWrapText(true);

        qrView.setFitWidth(118);
        qrView.setFitHeight(118);
        qrView.setSmooth(false);
        Label qrHint = new Label("手机扫码");
        qrHint.getStyleClass().add("ms-code-hint");
        javafx.scene.layout.VBox qrBox = new javafx.scene.layout.VBox(4, qrView, qrHint);
        qrBox.setAlignment(Pos.CENTER);
        HBox qrRow = new HBox(qrBox);
        qrRow.setAlignment(Pos.CENTER);

        codeLabel.getStyleClass().add("ms-code-value");
        StackPane codeBox = new StackPane(codeLabel);
        codeBox.getStyleClass().add("ms-code-box");

        boolean[] copyUri = {false};
        Button copy = new Button("复制代码");
        copy.getStyleClass().add("btn-primary");
        copy.setOnAction(e -> {
            ClipboardContent content = new ClipboardContent();
            content.putString(copyUri[0] ? verificationUri : codeLabel.getText());
            Clipboard.getSystemClipboard().setContent(content);
            copy.setText("已复制");
        });

        Button open = new Button("打开登录页");
        open.getStyleClass().add("btn-secondary");

        HBox actions = new HBox(8, copy, open);
        actions.setAlignment(Pos.CENTER_LEFT);

        Button cancel = new Button("取消登录");
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> {
            close();
            if (onCancel != null) {
                onCancel.run();
            }
        });
        actions.getChildren().add(cancel);

        VBox card = new VBox(12, title, desc, qrRow, codeBox, actions);
        card.getStyleClass().add("ms-code-card");
        card.setPadding(new Insets(22, 24, 18, 24));
        card.setMaxWidth(400);

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(18));

        ThemeManager.applyTo(root);
        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                MicrosoftCodeDialog.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);

        open.setOnAction(e -> {
            // 不要带 otc：微软的设备码页只接受手动输入，预填会落到 consent 错误页
            String url = verificationUri;
            ClipboardContent link = new ClipboardContent();
            link.putString(url);
            Clipboard.getSystemClipboard().setContent(link);
            try {
                com.mclauncher.auth.MicrosoftAuthenticator.openSystemBrowser(url);
                com.mclauncher.auth.MicrosoftAuthenticator.bringBrowserToFront();
            } catch (Exception ex) {
                com.mclauncher.AuditLog.write("auth", "open browser failed: " + ex);
            }
        });
    }

    /** 展示设备码；expiresMinutes 为有效期 */
    public void show(String userCode, int expiresMinutes) {
        show(userCode, expiresMinutes, null);
    }

    public void show(String userCode, int expiresMinutes, String uri) {
        if (uri != null && !uri.isBlank()) {
            verificationUri = uri;
        }
        codeLabel.setText(userCode);
        String link = verificationUri.contains("microsoft.com/link")
                ? verificationUri + "?otc=" + userCode
                : verificationUri;
        javafx.scene.image.WritableImage qr = QrImages.of(link, 240);
        if (qr != null) {
            qrView.setImage(qr);
        }
        ClipboardContent content = new ClipboardContent();
        content.putString(userCode);
        Clipboard.getSystemClipboard().setContent(content);
        stage.show();
        stage.toFront();
    }

    public void setOnCancel(Runnable onCancel) {
        this.onCancel = onCancel;
    }

    public void close() {
        if (stage.isShowing()) {
            stage.close();
        }
    }
}
