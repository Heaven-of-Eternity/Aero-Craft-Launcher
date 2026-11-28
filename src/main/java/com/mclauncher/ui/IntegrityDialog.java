package com.mclauncher.ui;

import com.mclauncher.version.IntegrityCheck;
import javafx.application.Platform;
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

import java.nio.file.Path;

/** 实例校验与修复：检查 jar/json 哈希，异常时重新下载版本文件 */
public final class IntegrityDialog {

    private IntegrityDialog() {
    }

    public static void show(javafx.stage.Window owner, Path gameDir, String instanceId) {
        Path versionDir = gameDir.resolve("versions").resolve(instanceId);
        Label status = new Label("尚未检查");
        status.getStyleClass().add("hint");
        Label detail = new Label();
        detail.getStyleClass().add("hint");
        detail.setWrapText(true);
        detail.setMaxWidth(460);

        Button check = new Button("检查");
        check.getStyleClass().add("btn-secondary");
        Button repair = new Button("重新下载修复");
        repair.getStyleClass().add("btn-primary");
        repair.setDisable(true);
        Button close = new Button("关闭");
        close.getStyleClass().add("btn-secondary");

        check.setOnAction(e -> {
            check.setDisable(true);
            status.setText("正在校验…");
            detail.setText("");
            new Thread(() -> {
                String problem = IntegrityCheck.verify(versionDir, instanceId);
                Platform.runLater(() -> {
                    check.setDisable(false);
                    if (problem == null) {
                        status.setText("文件完整");
                        repair.setDisable(true);
                    } else {
                        status.setText("发现问题");
                        detail.setText(problem);
                        repair.setDisable(false);
                    }
                });
            }, "integrity-check").start();
        });

        repair.setOnAction(e -> {
            repair.setDisable(true);
            status.setText("正在重新下载…");
            com.mclauncher.download.DownloadCenter.start("修复 " + instanceId,
                    "重新下载版本文件…", task -> {
                        try {
                            new com.mclauncher.download.DownloadManager().installVersion(
                                    instanceId, gameDir, (msg, pct) -> {
                                        task.setSubtitle(msg);
                                        task.progressProperty().set(pct / 100.0);
                                    }, true);
                            Platform.runLater(() -> status.setText("已重新下载，可再点「检查」复核"));
                        } catch (Exception ex) {
                            throw new RuntimeException(ex);
                        }
                    });
        });

        Label title = new Label("校验与修复");
        title.getStyleClass().add("dialog-title");
        Label sub = new Label(instanceId);
        sub.getStyleClass().add("hint");
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox head = new HBox(10, title, sub, gap, close);
        head.setAlignment(Pos.CENTER_LEFT);

        HBox actions = new HBox(8, check, repair);
        actions.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(12, head, status, detail, actions);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(18, 20, 16, 20));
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
                IntegrityDialog.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.showAndWait();
    }
}
