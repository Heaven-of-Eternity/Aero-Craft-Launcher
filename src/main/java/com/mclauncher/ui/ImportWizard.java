package com.mclauncher.ui;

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

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** 导入整合包：确认实例名 + 预览识别结果 */
public final class ImportWizard {

    private ImportWizard() {
    }

    public static void show(javafx.stage.Window owner, Path zip,
                            java.util.function.Consumer<String> onConfirm) {
        String base = zip.getFileName().toString().replaceAll("(?i)\\.(mrpack|zip)$", "");
        base = base.replaceAll("[\\\\/:*?\"<>|]", "-").trim();
        if (base.isEmpty()) {
            base = "modpack";
        }
        final String defaultName = base;

        Label file = new Label(zip.getFileName().toString());
        file.getStyleClass().add("integrity-status");
        Label detected = new Label("正在识别…");
        detected.getStyleClass().add("integrity-detail");

        TextField name = new TextField(base);
        name.getStyleClass().add("mt-input");

        Button confirm = new Button("开始导入");
        confirm.getStyleClass().add("btn-primary");

        Thread detect = new Thread(() -> {
            String info = detect(zip);
            javafx.application.Platform.runLater(() -> {
                detected.setText(info);
                if (info.startsWith("服务端")) {
                    confirm.setDisable(true);
                    confirm.setText("无法导入");
                }
            });
        }, "import-detect");
        detect.setDaemon(true);
        detect.start();

        Label title = new Label("导入整合包");
        title.getStyleClass().add("dialog-title");
        Label sub = new Label("确认实例名后开始导入");
        sub.getStyleClass().add("integrity-sub");
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        Button close = new Button("关闭");
        close.getStyleClass().add("history-clear");
        HBox head = new HBox(10, title, sub, gap, close);
        head.setAlignment(Pos.CENTER_LEFT);

        Label nameLabel = new Label("实例名");
        nameLabel.getStyleClass().add("settings-field-label");

        VBox form = new VBox(8, file, detected, nameLabel, name);
        form.getStyleClass().add("integrity-panel");

        Region actionGap = new Region();
        HBox.setHgrow(actionGap, Priority.ALWAYS);
        HBox actions = new HBox(8, actionGap, confirm);
        actions.setAlignment(Pos.CENTER_RIGHT);

        VBox card = new VBox(16, head, form, actions);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(20, 22, 18, 22));
        card.setPrefWidth(440);
        card.setMaxWidth(440);

        Stage stage = new Stage();
        stage.initOwner(owner);
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        close.setOnAction(e -> stage.close());
        confirm.setOnAction(e -> {
            // 导入前确认加载器与版本，避免导错
            var alert = new javafx.scene.control.Alert(
                    javafx.scene.control.Alert.AlertType.CONFIRMATION);
            alert.setTitle("确认导入");
            alert.setHeaderText("将按以下信息导入，请确认加载器与版本");
            alert.setContentText(detect(zip));
            alert.initOwner(stage);
            var result = alert.showAndWait();
            if (result.isEmpty()
                    || result.get() != javafx.scene.control.ButtonType.OK) {
                return;
            }
            String value = name.getText() == null ? "" : name.getText().trim();
            onConfirm.accept(value.isEmpty() ? defaultName : value);
            stage.close();
        });

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(16));
        ThemeManager.applyTo(root);
        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                ImportWizard.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.showAndWait();
    }

    private static String detect(Path zip) {
        try (ZipFile zf = com.mclauncher.mod.ModpackImporter.openZip(zip)) {
            if (zf.getEntry("eula.txt") != null && zf.getEntry("server.properties") != null
                    || zf.getEntry("fabric-server-launch.jar") != null) {
                return "服务端整合包 · 不能作为客户端实例导入";
            }
            ZipEntry mcbbs = zf.getEntry("mcbbs.packmeta");
            if (mcbbs != null) {
                var o = com.google.gson.JsonParser.parseString(read(zf, mcbbs)).getAsJsonObject();
                return "识别为 MCBBS 整合包 · MC " + str(o, "gameVersion");
            }
            ZipEntry mr = zf.getEntry("modrinth.index.json");
            if (mr != null) {
                var o = com.google.gson.JsonParser.parseString(read(zf, mr)).getAsJsonObject();
                String mc = "";
                String loader = "";
                if (o.has("dependencies")) {
                    var d = o.getAsJsonObject("dependencies");
                    mc = str(d, "minecraft");
                    for (String k : new String[]{"fabric-loader", "quilt-loader", "forge",
                            "neoforge"}) {
                        if (d.has(k)) {
                            loader = k.replace("-loader", "");
                        }
                    }
                }
                return "识别为 Modrinth 整合包 · MC " + mc
                        + (loader.isEmpty() ? "" : " · " + loader);
            }
            ZipEntry cf = zf.getEntry("manifest.json");
            if (cf != null) {
                var o = com.google.gson.JsonParser.parseString(read(zf, cf)).getAsJsonObject();
                String mc = "";
                if (o.has("minecraft") && o.getAsJsonObject("minecraft").has("version")) {
                    mc = o.getAsJsonObject("minecraft").get("version").getAsString();
                }
                return "识别为 CurseForge 整合包 · MC " + mc;
            }
            ZipEntry mmc = zf.getEntry("mmc-pack.json");
            if (mmc != null) {
                return "识别为 MultiMC 实例包";
            }
            return "未识别清单，将按普通压缩包解压";
        } catch (Exception e) {
            return "无法读取压缩包（可能已损坏或未下载完整）：" + e.getMessage();
        }
    }

    private static String read(ZipFile zf, ZipEntry entry) throws Exception {
        try (var in = zf.getInputStream(entry)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String str(com.google.gson.JsonObject o, String key) {
        return o.has(key) ? o.get(key).getAsString() : "";
    }
}
