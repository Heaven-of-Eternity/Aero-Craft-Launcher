package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

/** 自动下载 Java：三个大版本以单选行的形式选择 */
public final class JavaDownloadDialog {

    private JavaDownloadDialog() {
    }

    public static void show(javafx.stage.Window owner, java.util.function.Consumer<Integer> onPick) {
        int[] chosen = {21};
        VBox options = new VBox(0);

        String[][] items = {
                {"25", "最新 LTS，新版本游戏", "LTS"},
                {"24", "短期版本", ""},
                {"23", "短期版本", ""},
                {"22", "短期版本", ""},
                {"21", "长期支持，兼容大多数 1.17+ 版本", "推荐 LTS"},
                {"20", "旧模组", ""},
                {"19", "旧模组", ""},
                {"18", "旧模组", ""},
                {"17", "较老的模组与整合包", "LTS"},
                {"16", "旧版本", ""},
                {"11", "老整合包", "LTS"},
                {"8", "1.12 及更早版本", "LTS"}};

        java.util.List<HBox> rows = new java.util.ArrayList<>();
        for (String[] item : items) {
            int major = Integer.parseInt(item[0]);
            Label dot = new Label();
            dot.getStyleClass().addAll("integrity-dot", "integrity-dot-idle");
            Label title = new Label("Java " + item[0]);
            title.getStyleClass().add("mpw-item-name");
            Label desc = new Label(item[1]);
            desc.getStyleClass().add("mpw-item-meta");
            VBox texts = new VBox(2, title, desc);
            Region gap = new Region();
            HBox.setHgrow(gap, Priority.ALWAYS);
            HBox row = new HBox(10, dot, texts, gap);
            if (!item[2].isEmpty()) {
                Label tag = new Label(item[2]);
                tag.getStyleClass().add("accent-text");
                row.getChildren().add(tag);
            }
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("mpw-item-row");
            row.setOnMouseClicked(e -> {
                chosen[0] = major;
                for (HBox r : rows) {
                    r.getStyleClass().remove("selected");
                }
                row.getStyleClass().add("selected");
                for (HBox r : rows) {
                    for (var n : r.getChildren()) {
                        if (n instanceof Label l && l.getStyleClass().contains("integrity-dot")) {
                            l.getStyleClass().removeAll("integrity-dot-ok", "integrity-dot-idle");
                            l.getStyleClass().add("integrity-dot-idle");
                        }
                    }
                }
                dot.getStyleClass().removeAll("integrity-dot-idle", "integrity-dot-ok");
                dot.getStyleClass().add("integrity-dot-ok");
            });
            rows.add(row);
            options.getChildren().add(row);
        }
        // 默认选中 21（列表中的第 5 项）
        rows.get(4).getStyleClass().add("selected");
        for (var n : rows.get(4).getChildren()) {
            if (n instanceof Label l && l.getStyleClass().contains("integrity-dot")) {
                l.getStyleClass().remove("integrity-dot-idle");
                l.getStyleClass().add("integrity-dot-ok");
            }
        }
        Label title = new Label("自动下载 Java");
        title.getStyleClass().add("dialog-title");
        Label sub = new Label("从 Adoptium 下载 Temurin JDK（Windows x64，约 190 MB）");
        sub.getStyleClass().add("integrity-sub");
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        Button close = new Button("关闭");
        close.getStyleClass().add("history-clear");
        HBox head = new HBox(10, title, gap, close);
        head.setAlignment(Pos.CENTER_LEFT);

        Button cancel = new Button("取消");
        cancel.getStyleClass().add("btn-secondary");
        Button ok = new Button("下载");
        ok.getStyleClass().add("btn-primary");
        Region actionGap = new Region();
        HBox.setHgrow(actionGap, Priority.ALWAYS);
        HBox actions = new HBox(8, actionGap, cancel, ok);
        actions.setAlignment(Pos.CENTER_RIGHT);

        javafx.scene.control.ScrollPane scroll =
                new javafx.scene.control.ScrollPane(options);
        scroll.setFitToWidth(true);
        scroll.setPrefHeight(300);
        scroll.getStyleClass().add("inst-scroll");
        VBox card = new VBox(14, head, sub, scroll, actions);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(20, 22, 18, 22));
        card.setPrefWidth(420);
        card.setMaxWidth(420);

        Stage stage = new Stage();
        stage.initOwner(owner);
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        close.setOnAction(e -> stage.close());
        cancel.setOnAction(e -> stage.close());
        ok.setOnAction(e -> {
            stage.close();
            onPick.accept(chosen[0]);
        });

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(16));
        ThemeManager.applyTo(root);
        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                JavaDownloadDialog.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.showAndWait();
    }
}
