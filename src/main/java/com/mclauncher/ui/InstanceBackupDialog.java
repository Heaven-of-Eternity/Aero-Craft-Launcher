package com.mclauncher.ui;

import com.mclauncher.config.ConfigManager;
import com.mclauncher.config.LauncherConfig;
import com.mclauncher.version.InstanceBackup;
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

/** 实例备份与还原：从实例卡片的「更多」菜单打开 */
public final class InstanceBackupDialog {

    private InstanceBackupDialog() {
    }

    public static void show(javafx.stage.Window owner, Path gameDir, String instanceId,
                            LauncherConfig config, ConfigManager configManager,
                            Runnable onChanged) {
        VBox listBox = new VBox(6);
        listBox.setFillWidth(true);
        Label status = new Label();
        status.getStyleClass().add("hint");

        Runnable[] reload = new Runnable[1];
        reload[0] = () -> {
            listBox.getChildren().clear();
            List<Path> backups = InstanceBackup.list(gameDir, instanceId);
            if (backups.isEmpty()) {
                Label empty = new Label("还没有备份（最多保留最近 5 份）");
                empty.getStyleClass().add("hint");
                listBox.getChildren().add(empty);
                return;
            }
            for (Path zip : backups) {
                String name = zip.getFileName().toString();
                String size = "";
                try {
                    long bytes = Files.size(zip);
                    size = bytes < 1024 * 1024
                            ? String.format("%.1f KB", bytes / 1024.0)
                            : String.format("%.1f MB", bytes / 1048576.0);
                } catch (Exception ignored) {
                }
                Label label = new Label(name + (size.isEmpty() ? "" : "  ·  " + size));
                label.getStyleClass().add("history-name");
                Region gap = new Region();
                HBox.setHgrow(gap, Priority.ALWAYS);
                Button restore = new Button("还原");
                restore.getStyleClass().add("btn-secondary");
                restore.setOnAction(e -> {
                    try {
                        InstanceBackup.restore(gameDir, zip, instanceId);
                        status.setText("已还原：" + name);
                        reload[0].run();
                        if (onChanged != null) {
                            onChanged.run();
                        }
                    } catch (Exception ex) {
                        status.setText("还原失败：" + ex.getMessage());
                    }
                });
                Button del = new Button("删除");
                del.getStyleClass().add("history-clear");
                del.setOnAction(e -> ConfirmDialog.show(null, "删除备份 " + name,
                        "备份文件会被永久删除。", "删除", true, () -> {
                            try {
                                Files.deleteIfExists(zip);
                                status.setText("已删除：" + name);
                                reload[0].run();
                            } catch (Exception ex) {
                                status.setText("删除失败：" + ex.getMessage());
                            }
                        }));
                HBox row = new HBox(10, label, gap, restore, del);
                row.setAlignment(Pos.CENTER_LEFT);
                row.getStyleClass().add("history-row");
                listBox.getChildren().add(row);
            }
        };
        reload[0].run();

        ScrollPane scroll = new ScrollPane(listBox);
        scroll.setFitToWidth(true);
        scroll.setPrefHeight(300);
        scroll.getStyleClass().add("inst-scroll");

        Label title = new Label("备份与还原");
        title.getStyleClass().add("dialog-title");
        Label sub = new Label(instanceId);
        sub.getStyleClass().add("hint");
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        Button backup = new Button("立即备份");
        backup.getStyleClass().add("btn-primary");
        Button close = new Button("关闭");
        close.getStyleClass().add("btn-secondary");
        HBox header = new HBox(10, title, sub, gap, backup, close);
        header.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(12, header, scroll, status);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(18, 20, 16, 20));
        card.setPrefWidth(560);
        card.setMaxWidth(560);

        Stage stage = new Stage();
        stage.initOwner(owner);
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        backup.setOnAction(e -> {
            backup.setDisable(true);
            status.setText("正在备份…");
            new Thread(() -> {
                try {
                    Path zip = InstanceBackup.create(gameDir, instanceId);
                    javafx.application.Platform.runLater(() -> {
                        backup.setDisable(false);
                        status.setText("已备份：" + zip.getFileName());
                        reload[0].run();
                    });
                } catch (Exception ex) {
                    javafx.application.Platform.runLater(() -> {
                        backup.setDisable(false);
                        status.setText("备份失败：" + ex.getMessage());
                    });
                }
            }, "instance-backup").start();
        });
        close.setOnAction(e -> stage.close());

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(16));
        ThemeManager.applyTo(root);
        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                InstanceBackupDialog.class.getResource("/styles/theme.css").toExternalForm());
        scene.setOnKeyPressed(ev -> {
            if (ev.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                stage.close();
            }
        });
        stage.setScene(scene);
        stage.showAndWait();
    }
}
