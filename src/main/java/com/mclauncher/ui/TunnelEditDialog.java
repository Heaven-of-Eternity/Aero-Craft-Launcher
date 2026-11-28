package com.mclauncher.ui;

import com.mclauncher.config.ConfigManager;
import com.mclauncher.config.LauncherConfig;
import com.mclauncher.download.SakuraFrpApi;
import javafx.application.Platform;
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
 * 隧道编辑弹窗：名称 / 本地 IP / 本地端口，样式与启动器一致。
 */
public final class TunnelEditDialog {

    private TunnelEditDialog() {
    }

    public static void show(javafx.stage.Window owner, LauncherConfig config,
                            ConfigManager configManager, SakuraFrpApi.Tunnel tunnel,
                            Consumer<String> onSaved) {
        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        if (owner != null) {
            stage.initOwner(owner);
        }

        Label title = new Label("编辑隧道");
        title.getStyleClass().add("dialog-title");

        TextField nameField = new TextField(tunnel.name());
        TextField ipField = new TextField(tunnel.localIp());
        TextField portField = new TextField(String.valueOf(tunnel.localPort()));
        for (TextField field : new TextField[]{nameField, ipField, portField}) {
            field.getStyleClass().add("dialog-field");
            field.setMaxWidth(Double.MAX_VALUE);
        }

        Label status = new Label();
        status.getStyleClass().add("dialog-error");

        Button cancel = new Button("取消");
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> stage.close());

        Button save = new Button("保存");
        save.getStyleClass().add("btn-primary");
        save.setOnAction(e -> {
            int port;
            try {
                port = Integer.parseInt(portField.getText().trim());
            } catch (NumberFormatException ex) {
                status.setText("端口必须是数字");
                return;
            }
            save.setDisable(true);
            status.setText("正在保存…");
            Thread worker = new Thread(() -> {
                try {
                    SakuraFrpApi.editTunnel(config.getSakuraToken(), tunnel.id(),
                            ipField.getText().trim(), port, nameField.getText().trim());
                    Platform.runLater(() -> {
                        stage.close();
                        if (onSaved != null) {
                            onSaved.accept("已保存隧道 " + nameField.getText().trim());
                        }
                    });
                } catch (Exception ex) {
                    String message = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                    Platform.runLater(() -> {
                        save.setDisable(false);
                        status.setText("保存失败：" + message);
                    });
                }
            }, "tunnel-edit");
            worker.setDaemon(true);
            worker.start();
        });

        HBox addressRow = new HBox(10, field("本地 IP", ipField), field("本地端口", portField));
        HBox.setHgrow(addressRow.getChildren().get(0), Priority.ALWAYS);
        HBox.setHgrow(addressRow.getChildren().get(1), Priority.ALWAYS);
        VBox fields = new VBox(12, field("名称", nameField), addressRow);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox footer = new HBox(8, status, spacer, cancel, save);
        footer.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(12, title, fields, footer);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(20, 22, 16, 22));
        card.setMaxWidth(340);

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(18));

        ThemeManager.applyTo(root);
        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                TunnelEditDialog.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.show();
        stage.toFront();
    }

    private static VBox field(String label, javafx.scene.Node input) {
        Label caption = new Label(label);
        caption.getStyleClass().add("dialog-label");
        VBox box = new VBox(5, caption, input);
        box.setMinWidth(0);
        HBox.setHgrow(box, Priority.ALWAYS);
        return box;
    }
}
