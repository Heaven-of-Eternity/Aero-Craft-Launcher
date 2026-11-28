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

        Label dot = new Label();
        dot.getStyleClass().addAll("integrity-dot", "integrity-dot-idle");
        Label status = new Label("尚未检查");
        status.getStyleClass().add("integrity-status");
        HBox statusLine = new HBox(8, dot, status);
        statusLine.setAlignment(Pos.CENTER_LEFT);

        Label detail = new Label("检查实例的 jar / json 是否完整，发现损坏可重新下载。");
        detail.getStyleClass().add("integrity-detail");
        detail.setWrapText(true);
        detail.setMaxWidth(360);

        Button check = new Button("开始检查");
        check.getStyleClass().add("btn-primary");
        Button repair = new Button("重新下载修复");
        repair.getStyleClass().add("btn-secondary");
        repair.setDisable(true);
        Button close = new Button("关闭");
        close.getStyleClass().add("history-clear");

        check.setOnAction(e -> {
            check.setDisable(true);
            setState(dot, status, "正在校验…", "idle");
            detail.setText("正在比对文件哈希，请稍候。");
            new Thread(() -> {
                String problem = IntegrityCheck.verify(versionDir, instanceId);
                Platform.runLater(() -> {
                    check.setDisable(false);
                    check.setText("重新检查");
                    if (problem == null) {
                        setState(dot, status, "文件完整", "ok");
                        detail.setText("jar 与版本 json 校验通过，可以正常启动。");
                        repair.setDisable(true);
                    } else {
                        setState(dot, status, "发现问题", "bad");
                        detail.setText(problem);
                        repair.setDisable(false);
                    }
                });
            }, "integrity-check").start();
        });

        repair.setOnAction(e -> {
            repair.setDisable(true);
            setState(dot, status, "正在重新下载…", "idle");
            detail.setText("正在从下载源重新获取版本文件。");
            com.mclauncher.download.DownloadCenter.start("修复 " + instanceId,
                    "重新下载版本文件…", task -> {
                        try {
                            new com.mclauncher.download.DownloadManager().installVersion(
                                    instanceId, gameDir, (msg, pct) -> {
                                        task.setSubtitle(msg);
                                        task.progressProperty().set(pct / 100.0);
                                    }, true);
                            Platform.runLater(() -> {
                                setState(dot, status, "已重新下载", "ok");
                                detail.setText("修复完成，建议再点一次「重新检查」复核。");
                            });
                        } catch (Exception ex) {
                            throw new RuntimeException(ex);
                        }
                    });
        });

        Label title = new Label("校验与修复");
        title.getStyleClass().add("dialog-title");
        Label sub = new Label(instanceId);
        sub.getStyleClass().add("integrity-sub");
        Region headGap = new Region();
        HBox.setHgrow(headGap, Priority.ALWAYS);
        HBox head = new HBox(10, title, sub, headGap, close);
        head.setAlignment(Pos.CENTER_LEFT);

        VBox info = new VBox(6, statusLine, detail);
        info.getStyleClass().add("integrity-panel");

        Region actionGap = new Region();
        HBox.setHgrow(actionGap, Priority.ALWAYS);
        HBox actions = new HBox(8, repair, check, actionGap);
        actions.setAlignment(Pos.CENTER_RIGHT);

        VBox card = new VBox(16, head, info, actions);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(20, 22, 18, 22));
        card.setPrefWidth(420);
        card.setMaxWidth(420);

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

    private static void setState(Label dot, Label status, String text, String state) {
        status.setText(text);
        dot.getStyleClass().removeAll("integrity-dot-idle", "integrity-dot-ok",
                "integrity-dot-bad");
        dot.getStyleClass().add("integrity-dot-" + state);
    }
}
