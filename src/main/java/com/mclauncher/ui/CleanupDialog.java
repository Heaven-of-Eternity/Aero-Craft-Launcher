package com.mclauncher.ui;

import com.mclauncher.AppHome;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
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
import java.util.ArrayList;
import java.util.List;

/** 清理数据：Java 运行时、缓存、备份、日志、诊断包 */
public final class CleanupDialog {

    private record Target(String label, Path path, boolean directory,
                          boolean diagnosticsOnly) {
    }

    private CleanupDialog() {
    }

    public static void show(javafx.stage.Window owner, Path minecraftDir) {
        Path home = AppHome.home();
        List<Target> targets = new ArrayList<>();
        targets.add(new Target("Java 运行时", home.resolve("java"), true, false));
        targets.add(new Target("下载缓存", home.resolve("cache"), true, false));
        targets.add(new Target("实例备份", minecraftDir.resolve("backups"), true, false));
        targets.add(new Target("日志", home.resolve("logs"), true, false));
        targets.add(new Target("诊断包", home, true, true));

        VBox list = new VBox(0);
        list.setFillWidth(true);
        List<CheckBox> boxes = new ArrayList<>();
        for (Target t : targets) {
            long size = t.diagnosticsOnly() ? diagnosticsSize(t.path()) : sizeOf(t.path());
            if (size == 0) {
                continue;
            }
            CheckBox cb = new CheckBox();
            cb.getStyleClass().add("mpw-check");
            Label name = new Label(t.label());
            name.getStyleClass().add("mpw-item-name");
            Label path = new Label(t.path().toString());
            path.getStyleClass().add("mpw-item-meta");
            VBox text = new VBox(2, name, path);
            Label sizeLabel = new Label(formatSize(size));
            sizeLabel.getStyleClass().add("mpw-item-size");
            Region gap = new Region();
            HBox.setHgrow(gap, Priority.ALWAYS);
            HBox row = new HBox(10, cb, text, gap, sizeLabel);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("mpw-item-row");
            row.setOnMouseClicked(e -> {
                if (e.getTarget() != cb) {
                    cb.setSelected(!cb.isSelected());
                }
            });
            list.getChildren().add(row);
            boxes.add(cb);
            cb.setUserData(t);
        }
        if (list.getChildren().isEmpty()) {
            Label empty = new Label("没有可清理的内容");
            empty.getStyleClass().add("hint");
            list.getChildren().add(empty);
        }

        Label title = new Label("清理数据");
        title.getStyleClass().add("dialog-title");
        Label sub = new Label("删除后无法恢复；Java 运行时删掉后需要重新下载");
        sub.getStyleClass().add("hint");
        Label status = new Label();
        status.getStyleClass().add("hint");

        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        Button clean = new Button("清理选中");
        clean.getStyleClass().add("btn-primary");
        Button close = new Button("关闭");
        close.getStyleClass().add("btn-secondary");

        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.setPrefHeight(300);
        scroll.getStyleClass().add("inst-scroll");

        HBox footer = new HBox(10, status, gap, close, clean);
        footer.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(12, title, sub, scroll, footer);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(18, 20, 16, 20));
        card.setPrefWidth(560);
        card.setMaxWidth(560);

        Stage stage = new Stage();
        stage.initOwner(owner);
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);

        clean.setOnAction(e -> {
            long freed = 0;
            int count = 0;
            for (CheckBox cb : boxes) {
                if (cb.isSelected() && cb.getUserData() instanceof Target t) {
                    if (t.diagnosticsOnly()) {
                        freed += diagnosticsSize(t.path());
                        deleteDiagnostics(t.path());
                    } else {
                        freed += sizeOf(t.path());
                        deleteDir(t.path());
                    }
                    count++;
                }
            }
            status.setText(count == 0 ? "未选中任何项目"
                    : "已清理 " + count + " 项，释放 " + formatSize(freed));
            Toast.show(owner != null ? owner.getScene().getRoot() : null,
                    "清理完成，释放 " + formatSize(freed));
        });
        close.setOnAction(e -> stage.close());

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(16));
        ThemeManager.applyTo(root);
        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                CleanupDialog.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.showAndWait();
    }

    private static long diagnosticsSize(Path home) {
        long total = 0;
        try (var stream = Files.list(home)) {
            for (Path p : stream.toList()) {
                String name = p.getFileName().toString();
                if (name.startsWith("diagnostics-") && name.endsWith(".zip")) {
                    total += Files.size(p);
                }
            }
        } catch (Exception ignored) {
        }
        return total;
    }

    private static void deleteDiagnostics(Path home) {
        try (var stream = Files.list(home)) {
            for (Path p : stream.toList()) {
                String name = p.getFileName().toString();
                if (name.startsWith("diagnostics-") && name.endsWith(".zip")) {
                    Files.deleteIfExists(p);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static long sizeOf(Path path) {
        if (path == null || !Files.exists(path)) {
            return 0;
        }
        if (Files.isRegularFile(path)) {
            try {
                return Files.size(path);
            } catch (Exception e) {
                return 0;
            }
        }
        long total = 0;
        try (var walk = Files.walk(path)) {
            for (Path p : walk.toList()) {
                if (Files.isRegularFile(p)) {
                    try {
                        total += Files.size(p);
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return total;
    }

    private static void deleteDir(Path path) {
        if (path == null || !Files.exists(path)) {
            return;
        }
        try (var walk = Files.walk(path)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        if (bytes < 1024L * 1024 * 1024) {
            return String.format("%.1f MB", bytes / 1048576.0);
        }
        return String.format("%.2f GB", bytes / 1073741824.0);
    }
}
