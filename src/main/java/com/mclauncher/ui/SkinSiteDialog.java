package com.mclauncher.ui;

import com.mclauncher.auth.LittleSkinService;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.util.function.Consumer;

/**
 * 皮肤站登录弹窗（Yggdrasil 协议，默认 LittleSkin）。
 */
public final class SkinSiteDialog {

    private SkinSiteDialog() {
    }

    /** 外链：方框 + 右上箭头图标 + 文字；点击用系统浏览器打开 */
    private static HBox extLink(String text, String url) {
        javafx.scene.shape.SVGPath icon = new javafx.scene.shape.SVGPath();
        // 方框（缺口在右上）+ 斜向箭头
        icon.setContent("M 4 2.5 L 2.5 2.5 L 2.5 13.5 L 13.5 13.5 L 13.5 12 "
                + "M 8 2.5 L 13.5 2.5 L 13.5 8 M 13.5 2.5 L 7.5 8.5");
        icon.setFill(javafx.scene.paint.Color.TRANSPARENT);
        icon.setStroke(javafx.scene.paint.Color.web("#9A948A"));
        icon.setStrokeWidth(1.2);
        icon.setStrokeLineCap(javafx.scene.shape.StrokeLineCap.ROUND);
        icon.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);

        Label label = new Label(text);
        label.getStyleClass().add("ext-link-text");

        HBox box = new HBox(5, icon, label);
        box.setAlignment(Pos.CENTER_LEFT);
        box.getStyleClass().add("ext-link");
        box.setOnMouseClicked(e -> {
            try {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
            } catch (Exception ignored) {
            }
        });
        box.setOnMouseEntered(e -> {
            icon.setStroke(javafx.scene.paint.Color.web(ThemeManager.accentHex()));
            label.getStyleClass().add("accent-text");
        });
        box.setOnMouseExited(e -> {
            icon.setStroke(javafx.scene.paint.Color.web("#9A948A"));
            label.setStyle("");
        });
        return box;
    }

    public static void show(javafx.stage.Window owner,
                            Consumer<LittleSkinService.Session> onSuccess) {
        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        if (owner != null) {
            stage.initOwner(owner);
        }

        Label title = new Label("皮肤站登录");
        title.getStyleClass().add("dialog-title");
        // 顶部：主页 / 注册 两个外链（带外链图标）
        HBox links = new HBox(14,
                extLink("主页", "https://littleskin.cn"),
                extLink("注册", "https://littleskin.cn/auth/register"));
        links.setAlignment(Pos.CENTER_LEFT);

        TextField serverField = new TextField(LittleSkinService.DEFAULT_SERVER);
        serverField.getStyleClass().add("dialog-field");
        serverField.setMaxWidth(Double.MAX_VALUE);
        javafx.scene.layout.StackPane serverBox = FloatField.wrap(serverField, "皮肤站地址", true);

        TextField emailField = new TextField();
        emailField.getStyleClass().add("dialog-field");
        emailField.setMaxWidth(Double.MAX_VALUE);
        javafx.scene.layout.StackPane emailBox = FloatField.wrap(emailField, "邮箱", false);

        PasswordField passwordField = new PasswordField();
        passwordField.getStyleClass().add("dialog-field");
        passwordField.setMaxWidth(Double.MAX_VALUE);
        javafx.scene.layout.StackPane passwordBox = FloatField.wrap(passwordField, "密码", false);

        Label error = new Label();
        error.getStyleClass().add("dialog-error");
        error.setWrapText(true);

        Button login = new Button("登录");
        login.getStyleClass().add("btn-primary");
        login.setDefaultButton(true);
        Button cancel = new Button("取消");
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> stage.close());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox footer = new HBox(8, error, spacer, cancel, login);
        footer.setAlignment(Pos.CENTER_LEFT);

        Runnable submit = () -> {
            String server = serverField.getText() == null ? "" : serverField.getText().trim();
            String email = emailField.getText() == null ? "" : emailField.getText().trim();
            String password = passwordField.getText() == null ? "" : passwordField.getText();
            if (email.isEmpty() || password.isEmpty()) {
                error.setText("请输入邮箱与密码");
                return;
            }
            error.setText("");
            login.setDisable(true);
            login.setText("登录中…");
            Task<LittleSkinService.Session> task = new Task<>() {
                @Override
                protected LittleSkinService.Session call() throws Exception {
                    return LittleSkinService.login(server, email, password);
                }
            };
            task.setOnSucceeded(e -> {
                stage.close();
                onSuccess.accept(task.getValue());
            });
            task.setOnFailed(e -> {
                login.setDisable(false);
                login.setText("登录");
                Throwable ex = task.getException();
                String message = ex == null || ex.getMessage() == null
                        ? "登录失败，请检查账号密码或站点地址" : ex.getMessage();
                error.setText(message);
            });
            Thread worker = new Thread(task, "littleskin-login");
            worker.setDaemon(true);
            worker.start();
        };
        login.setOnAction(e -> submit.run());
        passwordField.setOnAction(e -> submit.run());

        VBox card = new VBox(12, title, links, serverBox, emailBox, passwordBox, footer);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(22, 24, 18, 24));
        card.setPrefWidth(400);
        card.setMinWidth(400);
        card.setMaxWidth(400);

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(16));

        ThemeManager.applyTo(root);
        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                SkinSiteDialog.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.show();
        Platform.runLater(emailField::requestFocus);
    }
}
