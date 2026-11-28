package com.mclauncher.ui;

import com.mclauncher.version.InstanceSettings;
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
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

/** 仅本次启动生效的参数：不写盘，不改全局设置 */
public final class TempLaunchDialog {

    public record Options(int maxMemory, String javaPath, String extraJvmArgs,
                          boolean persist) {
        public boolean isEmpty() {
            return maxMemory <= 0 && (javaPath == null || javaPath.isBlank())
                    && (extraJvmArgs == null || extraJvmArgs.isBlank());
        }
    }

    private TempLaunchDialog() {
    }

    public static void show(javafx.stage.Window owner, java.nio.file.Path gameDir,
                            String instanceId,
                            java.util.function.Consumer<Options> onConfirm) {
        Label title = new Label("临时启动参数");
        title.getStyleClass().add("dialog-title");
        Label sub = new Label(instanceId);
        sub.getStyleClass().add("integrity-sub");
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        Button close = new Button("关闭");
        close.getStyleClass().add("history-clear");
        HBox head = new HBox(10, title, sub, gap, close);
        head.setAlignment(Pos.CENTER_LEFT);

        InstanceSettings existing = InstanceSettings.load(gameDir, instanceId);
        TextField mem = new TextField(existing.maxMemory > 0
                ? String.valueOf(existing.maxMemory) : "");
        mem.setPromptText("跟随全局，例如 4096");
        mem.getStyleClass().add("mt-input");

        TextField javaPath = new TextField(existing.javaPath == null ? "" : existing.javaPath);
        javaPath.setPromptText("跟随全局 Java");
        javaPath.getStyleClass().add("mt-input");
        Button browse = new Button("浏览");
        browse.getStyleClass().add("btn-secondary");
        browse.setOnAction(e -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("选择 java.exe");
            java.io.File f = chooser.showOpenDialog(owner);
            if (f != null) {
                javaPath.setText(f.getAbsolutePath());
            }
        });
        HBox javaRow = new HBox(8, javaPath, browse);
        HBox.setHgrow(javaPath, Priority.ALWAYS);

        TextField jvm = new TextField(existing.extraJvmArgs == null
                ? "" : existing.extraJvmArgs);
        jvm.setPromptText("例如 -XX:+UseZGC");
        jvm.getStyleClass().add("mt-input");

        javafx.scene.control.CheckBox persist =
                new javafx.scene.control.CheckBox("保存为实例配置（下次仍生效）");
        persist.getStyleClass().add("mpw-check");
        persist.setSelected(existing.hasOverrides());
        Label hint = new Label("不勾选则仅本次启动生效。");
        hint.getStyleClass().add("integrity-detail");

        Button confirm = new Button("本次使用");
        confirm.getStyleClass().add("btn-primary");
        Button reset = new Button("清除");
        reset.getStyleClass().add("btn-secondary");

        VBox form = new VBox(10,
                field("最大内存 (MB)", mem),
                field("Java 路径", javaRow),
                field("额外 JVM 参数", jvm),
                persist,
                hint);
        form.getStyleClass().add("integrity-panel");

        Region actionGap = new Region();
        HBox.setHgrow(actionGap, Priority.ALWAYS);
        HBox actions = new HBox(8, reset, actionGap, confirm);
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
        reset.setOnAction(e -> {
            mem.clear();
            javaPath.clear();
            jvm.clear();
        });
        confirm.setOnAction(e -> {
            int memory = parseInt(mem.getText());
            Options options = new Options(memory,
                    javaPath.getText() == null ? "" : javaPath.getText().trim(),
                    jvm.getText() == null ? "" : jvm.getText().trim(),
                    persist.isSelected());
            if (options.persist()) {
                try {
                    if (options.isEmpty()) {
                        InstanceSettings.delete(gameDir, instanceId);
                    } else {
                        InstanceSettings saved = toSettings(options);
                        saved.save(gameDir, instanceId);
                    }
                } catch (Exception ignored) {
                }
            }
            onConfirm.accept(options);
            stage.close();
        });

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(16));
        ThemeManager.applyTo(root);
        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                TempLaunchDialog.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.showAndWait();
    }

    private static VBox field(String label, javafx.scene.Node control) {
        Label l = new Label(label);
        l.getStyleClass().add("settings-field-label");
        VBox box = new VBox(6, l, control);
        return box;
    }

    private static int parseInt(String text) {
        try {
            return text == null || text.isBlank() ? 0 : Integer.parseInt(text.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    /** 转成 InstanceSettings，复用现有的临时覆盖机制 */
    public static InstanceSettings toSettings(Options options) {
        InstanceSettings s = new InstanceSettings();
        s.maxMemory = options.maxMemory();
        s.javaPath = options.javaPath() == null ? "" : options.javaPath();
        s.extraJvmArgs = options.extraJvmArgs() == null ? "" : options.extraJvmArgs();
        return s;
    }
}
