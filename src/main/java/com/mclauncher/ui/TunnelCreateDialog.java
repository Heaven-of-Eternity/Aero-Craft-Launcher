package com.mclauncher.ui;

import com.mclauncher.config.ConfigManager;
import com.mclauncher.config.LauncherConfig;
import com.mclauncher.download.SakuraFrpApi;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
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

import java.util.List;
import java.util.function.Consumer;

/**
 * 新建隧道弹窗：名称 / 类型 / 节点 / 本地地址 / 远程（http、https 必填）。
 */
public final class TunnelCreateDialog {

    private TunnelCreateDialog() {
    }

    public static void show(javafx.stage.Window owner, LauncherConfig config,
                            List<SakuraFrpApi.Node> nodes, Consumer<String> onCreated) {
        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        if (owner != null) {
            stage.initOwner(owner);
        }

        Label title = new Label("新建隧道");
        title.getStyleClass().add("dialog-title");

        TextField nameField = new TextField("我的世界");
        TextField ipField = new TextField("127.0.0.1");
        TextField portField = new TextField("25565");
        TextField remoteField = new TextField();
        remoteField.setPromptText("HTTP/HTTPS 必填");
        for (TextField field : new TextField[]{nameField, ipField, portField, remoteField}) {
            field.getStyleClass().add("dialog-field");
            field.setMaxWidth(Double.MAX_VALUE);
        }

        ComboBox<String> typeBox = new ComboBox<>();
        typeBox.getItems().setAll("tcp", "udp", "http", "https");
        typeBox.setValue("tcp");
        typeBox.getStyleClass().add("dialog-combo");
        typeBox.setMaxWidth(Double.MAX_VALUE);

        ComboBox<String> nodeBox = new ComboBox<>();
        nodeBox.getStyleClass().add("dialog-combo");
        nodeBox.setMaxWidth(Double.MAX_VALUE);
        for (SakuraFrpApi.Node node : nodes) {
            if (node.canCreate()) {
                nodeBox.getItems().add(node.id() + " · " + node.name());
            }
        }
        if (!nodeBox.getItems().isEmpty()) {
            nodeBox.getSelectionModel().selectFirst();
        }

        Label status = new Label();
        status.getStyleClass().add("dialog-error");

        Button cancel = new Button("取消");
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> stage.close());

        Button create = new Button("创建");
        create.getStyleClass().add("btn-primary");
        create.setOnAction(e -> {
            int port;
            try {
                port = Integer.parseInt(portField.getText().trim());
            } catch (NumberFormatException ex) {
                status.setText("端口必须是数字");
                return;
            }
            String nodeText = nodeBox.getValue();
            if (nodeText == null) {
                status.setText("请选择节点");
                return;
            }
            int nodeId;
            try {
                nodeId = Integer.parseInt(nodeText.split(" ")[0]);
            } catch (Exception ex) {
                status.setText("节点无效");
                return;
            }
            create.setDisable(true);
            status.setText("正在创建…");
            Thread worker = new Thread(() -> {
                try {
                    SakuraFrpApi.createTunnel(config.getSakuraToken(),
                            nameField.getText().trim(), typeBox.getValue(), nodeId,
                            ipField.getText().trim(), port, remoteField.getText().trim());
                    Platform.runLater(() -> {
                        stage.close();
                        if (onCreated != null) {
                            onCreated.accept("已创建隧道 " + nameField.getText().trim());
                        }
                    });
                } catch (Exception ex) {
                    String message = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                    Platform.runLater(() -> {
                        create.setDisable(false);
                        status.setText("创建失败：" + message);
                    });
                }
            }, "tunnel-create");
            worker.setDaemon(true);
            worker.start();
        });

        HBox typeRow = new HBox(10, field("类型", typeBox), field("节点", nodeBox));
        HBox.setHgrow(typeRow.getChildren().get(0), Priority.ALWAYS);
        HBox.setHgrow(typeRow.getChildren().get(1), Priority.ALWAYS);
        HBox addressRow = new HBox(10, field("本地 IP", ipField), field("本地端口", portField));
        HBox.setHgrow(addressRow.getChildren().get(0), Priority.ALWAYS);
        HBox.setHgrow(addressRow.getChildren().get(1), Priority.ALWAYS);
        VBox fields = new VBox(12,
                field("名称", nameField),
                typeRow,
                addressRow,
                field("远程 / 子域", remoteField));

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox footer = new HBox(8, status, spacer, cancel, create);
        footer.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(12, title, fields, footer);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(20, 22, 16, 22));
        card.setMaxWidth(400);

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(18));

        ThemeManager.applyTo(root);
        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                TunnelCreateDialog.class.getResource("/styles/theme.css").toExternalForm());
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
