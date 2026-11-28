package com.mclauncher.ui;

import com.mclauncher.version.WorldBackup;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** 存档级备份与还原 */
public final class WorldBackupDialog {

    private WorldBackupDialog() {
    }

    public static void show(javafx.stage.Window owner, Path gameDir, String instanceId) {
        VBox worlds = new VBox(0);
        Label status = new Label();
        status.getStyleClass().add("hint");

        Runnable reload = () -> {
            worlds.getChildren().clear();
            Path saves = gameDir.resolve("versions").resolve(instanceId).resolve("saves");
            List<Path> dirs = List.of();
            if (Files.isDirectory(saves)) {
                try (var stream = Files.list(saves)) {
                    dirs = stream.filter(Files::isDirectory).toList();
                } catch (Exception ignored) {
                }
            }
            if (dirs.isEmpty()) {
                Label empty = new Label("这个实例还没有存档");
                empty.getStyleClass().add("hint");
                worlds.getChildren().add(empty);
            }
            for (Path dir : dirs) {
                String name = dir.getFileName().toString();
                Label label = new Label(name);
                label.getStyleClass().add("mpw-item-name");
                Region gap = new Region();
                HBox.setHgrow(gap, Priority.ALWAYS);
                Button backup = new Button("备份");
                backup.getStyleClass().add("btn-secondary");
                backup.setOnAction(e -> {
                    try {
                        Path zip = WorldBackup.backup(gameDir, instanceId, name);
                        status.setText("已备份：" + zip.getFileName());
                    } catch (Exception ex) {
                        status.setText("备份失败：" + ex.getMessage());
                    }
                });
                HBox row = new HBox(10, label, gap, backup);
                row.setAlignment(Pos.CENTER_LEFT);
                row.getStyleClass().add("mpw-item-row");
                worlds.getChildren().add(row);
            }
            // 现有存档备份
            for (Path zip : WorldBackup.list(gameDir, instanceId)) {
                String fileName = zip.getFileName().toString();
                String world = fileName.replaceAll("-\\d{8}-\\d{6}\\.zip$", "");
                Label label = new Label("备份 · " + fileName);
                label.getStyleClass().add("hint");
                Region gap = new Region();
                HBox.setHgrow(gap, Priority.ALWAYS);
                Button restore = new Button("还原");
                restore.getStyleClass().add("btn-secondary");
                restore.setOnAction(e -> {
                    try {
                        WorldBackup.restore(gameDir, instanceId, zip, world);
                        status.setText("已还原：" + world);
                    } catch (Exception ex) {
                        status.setText("还原失败：" + ex.getMessage());
                    }
                });
                HBox row = new HBox(10, label, gap, restore);
                row.setAlignment(Pos.CENTER_LEFT);
                row.getStyleClass().add("mpw-item-row");
                worlds.getChildren().add(row);
            }
        };
        reload.run();

        Label title = new Label("存档备份");
        title.getStyleClass().add("dialog-title");
        Label sub = new Label(instanceId);
        sub.getStyleClass().add("integrity-sub");
        Region headGap = new Region();
        HBox.setHgrow(headGap, Priority.ALWAYS);
        Button close = new Button("关闭");
        close.getStyleClass().add("history-clear");
        HBox head = new HBox(10, title, sub, headGap, close);
        head.setAlignment(Pos.CENTER_LEFT);

        ScrollPane scroll = new ScrollPane(worlds);
        scroll.setFitToWidth(true);
        scroll.setPrefHeight(320);
        scroll.getStyleClass().add("inst-scroll");

        VBox card = new VBox(12, head, scroll, status);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(20, 22, 18, 22));
        card.setPrefWidth(480);
        card.setMaxWidth(480);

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
                WorldBackupDialog.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.showAndWait();
    }
}
