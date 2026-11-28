package com.mclauncher.ui;

import com.mclauncher.config.ConfigManager;
import com.mclauncher.config.LauncherConfig;
import com.mclauncher.core.JavaDetector;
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

/** Java 管理：列出已检测 Java，可设为默认/删除（仅删除启动器下载的） */
public final class JavaManagerDialog {

    private JavaManagerDialog() {
    }

    public static void show(javafx.stage.Window owner, LauncherConfig config,
                            ConfigManager configManager) {
        VBox list = new VBox(0);
        Label status = new Label();
        status.getStyleClass().add("hint");

        Runnable[] reload = new Runnable[1];
        reload[0] = () -> {
            list.getChildren().clear();
            List<JavaDetector.JavaInfo> javas = JavaDetector.detectAll();
            if (javas.isEmpty()) {
                Label empty = new Label("没有检测到 Java，可先使用「自动下载」");
                empty.getStyleClass().add("hint");
                list.getChildren().add(empty);
                return;
            }
            for (JavaDetector.JavaInfo info : javas) {
                Label name = new Label("Java " + info.majorVersion()
                        + (info.is64Bit() ? " · 64 位" : ""));
                name.getStyleClass().add("mpw-item-name");
                Label path = new Label(info.path());
                path.getStyleClass().add("mpw-item-meta");
                VBox texts = new VBox(2, name, path);
                Region gap = new Region();
                HBox.setHgrow(gap, Priority.ALWAYS);
                boolean current = info.path().equalsIgnoreCase(config.getJavaPath());
                Button setDefault = new Button(current ? "当前" : "设为默认");
                setDefault.getStyleClass().add(current ? "history-clear" : "btn-secondary");
                setDefault.setDisable(current);
                setDefault.setOnAction(e -> {
                    config.setJavaPath(info.path());
                    configManager.save(config);
                    status.setText("已设为默认：" + info.path());
                });
                HBox row = new HBox(10, texts, gap, setDefault);
                boolean managed = info.path().replace('\\', '/')
                        .contains("/ACL-data/java/");
                if (managed) {
                    Button delete = new Button("删除");
                    delete.getStyleClass().add("history-clear");
                    delete.setOnAction(e -> {
                        try {
                            Path dir = Path.of(info.path()).getParent().getParent();
                            deleteDir(dir);
                            status.setText("已删除：" + dir.getFileName());
                            reload[0].run();
                        } catch (Exception ex) {
                            status.setText("删除失败：" + ex.getMessage());
                        }
                    });
                    row.getChildren().add(delete);
                }
                row.setAlignment(Pos.CENTER_LEFT);
                row.getStyleClass().add("mpw-item-row");
                list.getChildren().add(row);
            }
        };
        reload[0].run();

        Label title = new Label("Java 管理");
        title.getStyleClass().add("dialog-title");
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        Button close = new Button("关闭");
        close.getStyleClass().add("history-clear");
        HBox head = new HBox(10, title, gap, close);
        head.setAlignment(Pos.CENTER_LEFT);

        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.setPrefHeight(320);
        scroll.getStyleClass().add("inst-scroll");

        VBox card = new VBox(12, head, scroll, status);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(20, 22, 18, 22));
        card.setPrefWidth(520);
        card.setMaxWidth(520);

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
                JavaManagerDialog.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.showAndWait();
    }

    private static void deleteDir(Path dir) throws Exception {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (var walk = Files.walk(dir)) {
            for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }
}
