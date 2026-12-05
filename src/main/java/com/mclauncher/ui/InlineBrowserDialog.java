package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.web.WebView;
import javafx.stage.Stage;
import javafx.stage.Window;

/** 应用内浏览器：系统浏览器不可用时的兜底，用于打开微软设备码登录页。 */
public final class InlineBrowserDialog {

    private InlineBrowserDialog() {
    }

    public static void open(Window owner, String url, String title) {
        Stage stage = new Stage();
        if (owner != null) {
            stage.initOwner(owner);
        }
        stage.setTitle(title == null ? "登录" : title);

        WebView view = new WebView();
        view.setContextMenuEnabled(true);
        view.getEngine().load(url);

        Label address = new Label(url);
        address.getStyleClass().add("hint");
        address.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(address, Priority.ALWAYS);

        Button external = new Button("用系统浏览器");
        external.getStyleClass().add("detail-action");
        external.setOnAction(e -> {
            try {
                com.mclauncher.auth.MicrosoftAuthenticator.openSystemBrowser(url);
            } catch (Exception ignored) {
            }
        });
        Button close = new Button("关闭");
        close.getStyleClass().add("detail-action");
        close.setOnAction(e -> stage.close());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox bar = new HBox(8, address, spacer, external, close);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(10, 12, 10, 12));
        bar.getStyleClass().add("inline-browser-bar");

        BorderPane root = new BorderPane(view);
        root.setTop(bar);
        Scene scene = new Scene(root, 980, 720);
        scene.getStylesheets().add(
                InlineBrowserDialog.class.getResource("/styles/theme.css").toExternalForm());
        ThemeManager.applyTo(root);
        stage.setScene(scene);
        stage.show();
        view.requestFocus();
    }
}
