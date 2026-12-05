package com.mclauncher.ui;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.mclauncher.AuditLog;
import com.mclauncher.config.ConfigManager;
import com.mclauncher.config.LauncherConfig;
import com.mclauncher.server.ServerList;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/** 服务器列表页：读写游戏目录的 servers.dat，点“加入”用 quickPlay 直连。 */
public class ServerPage extends VBox {

    private final LauncherConfig config;
    private final ConfigManager configManager;
    private final Consumer<String> onJoin;
    private final VBox rows = new VBox(8);
    private final Label status = new Label();

    public ServerPage(LauncherConfig config, ConfigManager configManager,
                      Consumer<String> onJoin) {
        this.config = config;
        this.configManager = configManager;
        this.onJoin = onJoin;
        getStyleClass().add("page");
        setSpacing(14);
        setPadding(new Insets(24, 26, 24, 28));

        Label title = new Label("服务器");
        title.getStyleClass().add("page-title");

        Button add = new Button("添加服务器");
        add.getStyleClass().add("btn-primary");
        add.setGraphic(LucideIcons.node(LucideIcons.PLUS, 15));
        add.setGraphicTextGap(6);
        add.setOnAction(e -> showEditor(null));

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        status.getStyleClass().add("hint");

        HBox head = new HBox(12, title, spacer, status, add);
        head.setAlignment(Pos.CENTER_LEFT);

        rows.setPadding(new Insets(4, 0, 0, 0));
        ScrollPane scroll = new ScrollPane(rows);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("inst-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        getChildren().addAll(head, scroll);
        refresh();
    }

    public void refresh() {
        rows.getChildren().clear();
        List<ServerList.Entry> servers = ServerList.load(gameDir());
        if (servers.isEmpty()) {
            Label empty = new Label("还没有服务器，点右上角“添加服务器”。");
            empty.getStyleClass().add("hint");
            empty.setPadding(new Insets(18));
            rows.getChildren().add(empty);
            status.setText("");
            return;
        }
        status.setText(servers.size() + " 个服务器");
        for (ServerList.Entry entry : servers) {
            rows.getChildren().add(buildRow(entry));
        }
    }

    private HBox buildRow(ServerList.Entry entry) {
        StackPane icon = new StackPane();
        icon.setMinSize(36, 36);
        icon.setPrefSize(36, 36);
        icon.setMaxSize(36, 36);
        ImageView view = iconImage(entry.icon());
        if (view != null) {
            icon.getChildren().add(view);
        } else {
            Label fallback = new Label("S");
            fallback.setStyle("-fx-font-weight: bold;");
            icon.getChildren().add(fallback);
        }

        Label name = new Label(entry.name().isBlank() ? entry.ip() : entry.name());
        name.getStyleClass().add("instance-name");
        Label ip = new Label(entry.ip());
        ip.getStyleClass().add("instance-type");
        VBox text = new VBox(3, name, ip);
        HBox.setHgrow(text, Priority.ALWAYS);

        Button join = new Button("加入");
        join.getStyleClass().add("btn-primary");
        join.setOnAction(e -> join(entry));

        Button delete = new Button();
        delete.getStyleClass().add("row-icon-btn");
        delete.setGraphic(LucideIcons.node(LucideIcons.TRASH, 16));
        delete.setOnAction(e -> ConfirmDialog.show(this, "删除服务器 " + ip.getText(),
                "只从 servers.dat 移除，不影响游戏文件。", "删除", true, () -> {
                    List<ServerList.Entry> list = new ArrayList<>(ServerList.load(gameDir()));
                    list.removeIf(s -> s.ip().equals(entry.ip())
                            && s.name().equals(entry.name()));
                    try {
                        ServerList.save(gameDir(), list);
                    } catch (Exception ex) {
                        AuditLog.write("server", "save failed: " + ex);
                    }
                    refresh();
                }));

        HBox row = new HBox(12, icon, text, join, delete);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("inst-card");
        row.setPadding(new Insets(12, 14, 12, 14));
        row.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                join(entry);
            }
        });
        return row;
    }

    private ImageView iconImage(String base64) {
        if (base64 == null || base64.isBlank()) {
            return null;
        }
        try {
            String data = base64;
            int comma = data.indexOf(',');
            if (data.startsWith("data:image") && comma > 0) {
                data = data.substring(comma + 1);
            }
            byte[] bytes = java.util.Base64.getDecoder().decode(data);
            Image img = new Image(new java.io.ByteArrayInputStream(bytes), 36, 36, true, true);
            ImageView view = new ImageView(img);
            view.setFitWidth(36);
            view.setFitHeight(36);
            return view;
        } catch (Exception e) {
            return null;
        }
    }

    private void join(ServerList.Entry entry) {
        try {
            config.setQuickPlayTarget("server:" + entry.ip());
            configManager.save(config);
            onJoin.accept(entry.ip());
            status.setText("正在启动并连接 " + entry.ip());
        } catch (Exception e) {
            status.setText("启动失败：" + e.getMessage());
        }
    }

    private void showEditor(ServerList.Entry editing) {
        Window owner = getScene() == null ? null : getScene().getWindow();
        javafx.stage.Stage dialog = new javafx.stage.Stage();
        dialog.initOwner(owner);
        dialog.initModality(javafx.stage.Modality.WINDOW_MODAL);
        dialog.setTitle(editing == null ? "添加服务器" : "编辑服务器");

        TextField name = new TextField(editing == null ? "" : editing.name());
        name.setPromptText("名称（可选）");
        TextField ip = new TextField(editing == null ? "" : editing.ip());
        ip.setPromptText("地址，例如 play.example.com:25565");

        Label error = new Label();
        error.getStyleClass().add("hint");

        Button cancel = new Button("取消");
        cancel.setOnAction(e -> dialog.close());
        Button ok = new Button("保存");
        ok.getStyleClass().add("btn-primary");
        ok.setDefaultButton(true);
        ok.setOnAction(e -> {
            String address = ip.getText() == null ? "" : ip.getText().trim();
            if (address.isBlank()) {
                error.setText("地址不能为空");
                return;
            }
            List<ServerList.Entry> list = new ArrayList<>(ServerList.load(gameDir()));
            if (editing != null) {
                list.removeIf(s -> s.ip().equals(editing.ip())
                        && s.name().equals(editing.name()));
            }
            list.add(new ServerList.Entry(
                    name.getText() == null ? "" : name.getText().trim(),
                    address, editing == null ? "" : editing.icon()));
            try {
                ServerList.save(gameDir(), list);
            } catch (Exception ex) {
                error.setText("保存失败：" + ex.getMessage());
                return;
            }
            dialog.close();
            refresh();
        });

        VBox form = new VBox(10, new Label("名称"), name, new Label("地址"), ip,
                error, new HBox(10, cancel, ok));
        ((HBox) form.getChildren().get(form.getChildren().size() - 1))
                .setAlignment(Pos.CENTER_RIGHT);
        form.setPadding(new Insets(18));
        dialog.setScene(new javafx.scene.Scene(form));
        dialog.show();
    }

    private Path gameDir() {
        return Path.of(config.getGameDir()).toAbsolutePath();
    }
}
