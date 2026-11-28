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
import javafx.scene.control.Tooltip;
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

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** 实例备份与还原：从实例卡片的「更多」菜单打开 */
public final class InstanceBackupDialog {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private InstanceBackupDialog() {
    }

    public static void show(javafx.stage.Window owner, Path gameDir, String instanceId,
                            LauncherConfig config, ConfigManager configManager,
                            Runnable onChanged) {
        VBox listBox = new VBox(0);
        listBox.setFillWidth(true);
        Label status = new Label();
        status.getStyleClass().add("hint");
        status.setVisible(false);
        status.setManaged(false);

        ScrollPane scroll = new ScrollPane(listBox);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("inst-scroll");
        scroll.setVisible(false);
        scroll.setManaged(false);

        VBox empty = new VBox(8);
        empty.setAlignment(Pos.CENTER);
        empty.setPadding(new Insets(30, 16, 28, 16));
        SVGPath glyph = new SVGPath();
        glyph.setContent("M 4 6 H 9 L 11 8 H 16 V 15 H 4 Z");
        glyph.getStyleClass().add("about-avatar-glyph");
        glyph.setScaleX(1.4);
        glyph.setScaleY(1.4);
        Label emptyTitle = new Label("还没有备份");
        emptyTitle.getStyleClass().add("mpw-item-name");
        Label emptyHint = new Label("备份会把整个实例打包，最多保留最近 5 份。");
        emptyHint.getStyleClass().add("mpw-item-meta");
        empty.getChildren().addAll(glyph, emptyTitle, emptyHint);

        Runnable[] reload = new Runnable[1];
        reload[0] = () -> {
            listBox.getChildren().clear();
            List<Path> backups = InstanceBackup.list(gameDir, instanceId);
            boolean hasData = !backups.isEmpty();
            scroll.setVisible(hasData);
            scroll.setManaged(hasData);
            empty.setVisible(!hasData);
            empty.setManaged(!hasData);
            if (!hasData) {
                return;
            }
            scroll.setPrefHeight(Math.min(320, backups.size() * 58 + 4));
            for (Path zip : backups) {
                String fileName = zip.getFileName().toString();
                String size = "";
                try {
                    long bytes = Files.size(zip);
                    size = bytes < 1024 * 1024
                            ? String.format("%.1f KB", bytes / 1024.0)
                            : String.format("%.1f MB", bytes / 1048576.0);
                } catch (Exception ignored) {
                }
                Label name = new Label(friendlyName(fileName, instanceId));
                name.getStyleClass().add("mpw-item-name");
                Label meta = new Label(size + "  ·  实例备份");
                meta.getStyleClass().add("mpw-item-meta");
                VBox texts = new VBox(2, name, meta);
                HBox.setHgrow(texts, Priority.ALWAYS);
                texts.setMaxWidth(Double.MAX_VALUE);

                Button restore = new Button("还原");
                restore.getStyleClass().add("history-clear");
                restore.setMinWidth(Region.USE_PREF_SIZE);
                restore.setOnAction(e -> {
                    try {
                        InstanceBackup.restore(gameDir, zip, instanceId);
                        setStatus(status, "已还原：" + friendlyName(fileName, instanceId));
                        reload[0].run();
                        if (onChanged != null) {
                            onChanged.run();
                        }
                    } catch (Exception ex) {
                        setStatus(status, "还原失败：" + ex.getMessage());
                    }
                });
                Button del = iconButton("M 5 5 L 15 15 M 15 5 L 5 15");
                del.setTooltip(new Tooltip("删除备份"));
                del.setOnAction(e -> ConfirmDialog.show(null, "删除备份",
                        "备份文件会被永久删除，不能恢复。", "删除", true, () -> {
                            try {
                                Files.deleteIfExists(zip);
                                setStatus(status, "已删除：" + friendlyName(fileName, instanceId));
                                reload[0].run();
                            } catch (Exception ex) {
                                setStatus(status, "删除失败：" + ex.getMessage());
                            }
                        }));
                HBox row = new HBox(10, texts, restore, del);
                row.setAlignment(Pos.CENTER_LEFT);
                row.getStyleClass().add("history-row");
                row.setPadding(new Insets(8, 4, 8, 4));
                listBox.getChildren().add(row);
            }
        };
        reload[0].run();

        Label title = new Label("备份与还原");
        title.getStyleClass().add("dialog-title");
        Label sub = new Label(instanceId);
        sub.getStyleClass().add("hmcl-row-desc");
        sub.setMaxWidth(260);
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        Button backup = new Button("立即备份");
        backup.getStyleClass().add("btn-primary");
        Button close = new Button("关闭");
        close.getStyleClass().add("history-clear");
        HBox header = new HBox(10, title, sub, gap, backup, close);
        header.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(14, header, empty, scroll, status);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(22, 24, 20, 24));
        card.setPrefWidth(540);
        card.setMaxWidth(540);

        Stage stage = new Stage();
        stage.initOwner(owner);
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        close.setOnAction(e -> stage.close());
        backup.setOnAction(e -> {
            backup.setDisable(true);
            setStatus(status, "正在备份…");
            new Thread(() -> {
                try {
                    Path zip = InstanceBackup.create(gameDir, instanceId);
                    javafx.application.Platform.runLater(() -> {
                        backup.setDisable(false);
                        setStatus(status, "已备份：" + friendlyName(
                                zip.getFileName().toString(), instanceId));
                        reload[0].run();
                        if (onChanged != null) {
                            onChanged.run();
                        }
                    });
                } catch (Exception ex) {
                    javafx.application.Platform.runLater(() -> {
                        backup.setDisable(false);
                        setStatus(status, "备份失败：" + ex.getMessage());
                    });
                }
            }, "instance-backup").start();
        });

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
        // 限制在启动器窗口内，避免弹窗超出应用
        stage.setOnShown(ev -> {
            if (owner == null) {
                return;
            }
            double w = stage.getWidth();
            double h = stage.getHeight();
            double x = owner.getX() + (owner.getWidth() - w) / 2;
            double y = owner.getY() + (owner.getHeight() - h) / 2;
            x = Math.max(owner.getX(), Math.min(x, owner.getX() + owner.getWidth() - w));
            y = Math.max(owner.getY(), Math.min(y, owner.getY() + owner.getHeight() - h));
            stage.setX(x);
            stage.setY(y);
        });
        stage.showAndWait();
    }

    private static void setStatus(Label status, String text) {
        status.setText(text);
        status.setVisible(true);
        status.setManaged(true);
    }

    /** fabric-loader-1.21.11-20261128-191521.zip → 2026-11-28 19:15 */
    private static String friendlyName(String fileName, String instanceId) {
        String base = fileName.endsWith(".zip")
                ? fileName.substring(0, fileName.length() - 4) : fileName;
        String prefix = instanceId + "-";
        if (base.startsWith(prefix)) {
            base = base.substring(prefix.length());
        }
        try {
            LocalDateTime time = LocalDateTime.parse(base, STAMP);
            return time.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        } catch (Exception ignored) {
            return fileName;
        }
    }

    private static Button iconButton(String path) {
        Button button = new Button();
        button.getStyleClass().add("history-clear");
        SVGPath glyph = new SVGPath();
        glyph.setContent(path);
        glyph.getStyleClass().add("menu-glyph");
        button.setGraphic(glyph);
        button.setMinWidth(Region.USE_PREF_SIZE);
        return button;
    }
}
