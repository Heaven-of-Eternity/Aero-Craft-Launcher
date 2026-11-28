package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** 导入整合包时未能自动下载的文件清单（文件名 + 原始地址） */
public final class ManualDownloadsDialog {

    private ManualDownloadsDialog() {
    }

    public static void show(javafx.stage.Window owner, Path instanceDir) {
        Path file = instanceDir.resolve("manual-downloads.txt");
        List<String> lines;
        try {
            lines = Files.exists(file)
                    ? Files.readAllLines(file, StandardCharsets.UTF_8) : List.of();
        } catch (Exception ex) {
            lines = List.of();
        }
        lines.removeIf(String::isBlank);

        Label title = new Label("手动下载清单");
        title.getStyleClass().add("dialog-title");
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        Button close = new Button("关闭");
        close.getStyleClass().add("history-clear");
        HBox head = new HBox(10, title, gap, close);
        head.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(0);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(22, 24, 20, 24));
        card.setPrefWidth(520);
        card.setMaxWidth(520);
        card.getChildren().add(head);

        if (lines.isEmpty()) {
            // 空状态：不展示空列表，直接说明为什么是空的
            SVGPath glyph = new SVGPath();
            glyph.setContent("M 6 3 H 14 L 18 7 V 17 H 6 Z M 14 3 V 7 H 18");
            glyph.getStyleClass().add("about-avatar-glyph");
            glyph.setScaleX(1.3);
            glyph.setScaleY(1.3);
            Label emptyTitle = new Label("没有需要手动下载的文件");
            emptyTitle.getStyleClass().add("mpw-item-name");
            Label emptyHint = new Label("导入整合包时，无法自动下载的文件会列在这里。");
            emptyHint.getStyleClass().add("mpw-item-meta");
            emptyHint.setWrapText(true);
            VBox empty = new VBox(8, glyph, emptyTitle, emptyHint);
            empty.setAlignment(Pos.CENTER);
            empty.setPadding(new Insets(34, 16, 30, 16));
            card.getChildren().add(empty);
        } else {
            Label sub = new Label("共 " + lines.size() + " 个文件，需自行下载后放进实例目录");
            sub.getStyleClass().add("mpw-item-meta");
            VBox.setMargin(sub, new Insets(10, 0, 6, 0));
            VBox list = new VBox(0);
            for (String line : lines) {
                String[] parts = line.split("\\t", 2);
                String name = parts[0];
                String url = parts.length > 1 ? parts[1] : "";
                Label nameLabel = new Label(name);
                nameLabel.getStyleClass().add("mpw-item-name");
                Label host = new Label(hostOf(url));
                host.getStyleClass().add("mpw-item-meta");
                VBox texts = new VBox(2, nameLabel, host);
                Region rowGap = new Region();
                HBox.setHgrow(rowGap, Priority.ALWAYS);
                Hyperlink open = new Hyperlink(url.isBlank() ? "无链接" : "打开");
                open.setDisable(url.isBlank());
                open.setOnAction(e -> {
                    try {
                        java.awt.Desktop.getDesktop().browse(URI.create(url));
                    } catch (Exception ignored) {
                    }
                });
                HBox row = new HBox(12, texts, rowGap, open);
                row.setAlignment(Pos.CENTER_LEFT);
                row.getStyleClass().add("mpw-item-row");
                list.getChildren().add(row);
            }
            ScrollPane scroll = new ScrollPane(list);
            scroll.setFitToWidth(true);
            scroll.setPrefHeight(300);
            scroll.setMaxHeight(320);
            scroll.getStyleClass().add("inst-scroll");
            card.getChildren().addAll(sub, scroll);
        }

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
                ManualDownloadsDialog.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.showAndWait();
    }

    private static String hostOf(String url) {
        try {
            String host = URI.create(url).getHost();
            return host == null ? url : host;
        } catch (Exception e) {
            return url;
        }
    }
}
