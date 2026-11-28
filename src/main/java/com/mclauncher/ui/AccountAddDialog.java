package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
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
 * 添加账号弹窗：左侧玩家名 + 右侧「添加」，下方微软登录。
 */
public final class AccountAddDialog {

    private AccountAddDialog() {
    }

    /** 选项卡：左侧图标 + 标题/副标题 + 右侧箭头，整块可点 */
    private static HBox optionCard(String title, String subtitle, String svg, boolean filled) {
        javafx.scene.shape.SVGPath icon = new javafx.scene.shape.SVGPath();
        icon.setContent(svg);
        icon.getStyleClass().add("option-icon");
        icon.setStrokeWidth(filled ? 0 : 1.3);
        icon.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);

        Label name = new Label(title);
        name.getStyleClass().add("option-title");
        Label sub = new Label(subtitle);
        sub.getStyleClass().add("option-sub");
        VBox text = new VBox(1, name, sub);
        text.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(text, Priority.ALWAYS);

        Label arrow = new Label("›");
        arrow.getStyleClass().add("option-arrow");

        HBox box = new HBox(12, icon, text, arrow);
        box.setAlignment(Pos.CENTER_LEFT);
        box.getStyleClass().add("option-card");
        return box;
    }

    public static void show(javafx.stage.Window owner,
                            Consumer<String> onAddOffline,
                            Runnable onMicrosoftLogin,
                            Runnable onSkinSiteLogin,
                            Runnable onImportAccounts) {
        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        if (owner != null) {
            stage.initOwner(owner);
        }

        Label title = new Label("添加账号");
        title.getStyleClass().add("dialog-title");
        VBox heading = new VBox(title);

        TextField nameField = new TextField();
        nameField.getStyleClass().add("dialog-field");
        nameField.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(nameField, Priority.ALWAYS);
        javafx.scene.layout.StackPane nameBox = FloatField.wrap(nameField, "名字", false);

        Label error = new Label();
        error.getStyleClass().add("dialog-error");

        Button add = new Button("添加");
        add.getStyleClass().add("btn-primary");
        // 跟随主题色（原先 btn-primary 写死藏青）
        add.setStyle("-fx-background-color: -mc-primary; -fx-text-fill: white;"
                + " -fx-background-radius: 10; -fx-padding: 7 18 7 18;");
        Runnable submit = () -> {
            String name = nameField.getText() == null ? "" : nameField.getText().trim();
            if (name.isEmpty()) {
                error.setText("请输入玩家名");
                return;
            }
            stage.close();
            onAddOffline.accept(name);
        };
        add.setOnAction(e -> submit.run());
        nameField.setOnAction(e -> submit.run());


        HBox microsoft = optionCard("微软账号", "正版登录，使用官方皮肤与披风",
                "M 3 3 L 9 3 L 9 9 L 3 9 Z M 11 3 L 17 3 L 17 9 L 11 9 Z "
                        + "M 3 11 L 9 11 L 9 17 L 3 17 Z M 11 11 L 17 11 L 17 17 L 11 17 Z",
                true);
        microsoft.setOnMouseClicked(e -> {
            stage.close();
            onMicrosoftLogin.run();
        });

        HBox skinSite = optionCard("皮肤站账号", "支持 LittleSkin 等第三方皮肤站",
                "M 10 2.5 A 3.2 3.2 0 1 1 9.99 2.5 Z M 4 17.5 "
                        + "C 4 13.4 6.7 11.5 10 11.5 C 13.3 11.5 16 13.4 16 17.5 Z",
                false);
        skinSite.setOnMouseClicked(e -> {
            stage.close();
            onSkinSiteLogin.run();
        });

        HBox importRow = optionCard("导入账号", "从 HMCL / MultiMC / Prism 的 accounts.json 导入",
                "M 10 3 V 12 M 6.5 8.5 L 10 12 L 13.5 8.5 M 4 15 H 16", false);
        importRow.setOnMouseClicked(e -> {
            stage.close();
            if (onImportAccounts != null) {
                onImportAccounts.run();
            }
        });

        Button cancel = new Button("取消");
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> stage.close());

        Region footerSpacer = new Region();
        HBox.setHgrow(footerSpacer, Priority.ALWAYS);
        HBox footer = new HBox(8, error, footerSpacer, cancel, add);
        footer.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(14, heading, nameBox, microsoft, skinSite, importRow, footer);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(22, 24, 18, 24));
        card.setMaxWidth(360);

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(16));

        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                AccountAddDialog.class.getResource("/styles/theme.css").toExternalForm());
        ThemeManager.applyTo(root);
        stage.setScene(scene);
        stage.show();
        stage.toFront();
        nameField.requestFocus();
    }
}
