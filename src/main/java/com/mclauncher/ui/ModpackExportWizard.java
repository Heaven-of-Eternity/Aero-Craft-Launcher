package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.BufferedOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** 导出整合包向导：类型 → 基本信息 → 勾选文件 → 保存 */
public final class ModpackExportWizard {

    private static final String[] TYPES = {"CurseForge / HMCL（推荐）",
            "Modrinth (.mrpack)", "MultiMC", "服务器自动更新整合包"};
    private static final String[] TYPE_KEYS = {"curseforge", "modrinth", "multimc", "server"};
    private static final String[] TYPE_DESC = {
            "同时写入 manifest.json 与 mcbbs.packmeta，HMCL / PCL / CurseForge 均可识别",
            "Modrinth 官方格式，需启动器支持 .mrpack",
            "MultiMC / Prism 实例包",
            "允许服务器管理员远程更新游戏客户端"};

    private ModpackExportWizard() {
    }

    public static void open(Window owner, Path instanceDir, String instanceId) {
        if (!Files.isDirectory(instanceDir)) {
            ConfirmDialog.info(null, "导出失败", "实例目录不存在：" + instanceDir);
            return;
        }
        Stage stage = new Stage();
        stage.initOwner(owner);
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.setTitle("导出整合包 · " + instanceId);

        StackPane body = new StackPane();
        body.getStyleClass().add("mpw-body");
        body.setPadding(new Insets(20, 22, 18, 22));
        body.setAlignment(Pos.TOP_LEFT);
        VBox root = new VBox(header(stage, instanceId), body);
        root.getStyleClass().add("mpw-root");
        VBox.setVgrow(body, Priority.ALWAYS);

        String[] type = {TYPE_KEYS[0]};
        Map<String, Boolean> selection = new LinkedHashMap<>();
        TextField nameField = new TextField(instanceId);
        TextField versionField = new TextField("1.0");
        TextField authorField = new TextField(System.getProperty("user.name", ""));
        TextArea descArea = new TextArea();
        descArea.setPromptText("描述这个整合包，支持 Markdown。");
        TextField urlField = new TextField();
        urlField.setPromptText("https://（可选）");
        TextField memField = new TextField();
        memField.setPromptText("最低内存 MB，例如 2048");
        TextField javaField = new TextField();
        javaField.setPromptText("支持的 Java 主版本，例如 17,21");
        TextField launchField = new TextField();
        launchField.setPromptText("额外游戏参数（可选）");
        TextField jvmField = new TextField();
        jvmField.setPromptText("额外 JVM 参数（可选）");

        // 上次导出填写的内容（不含勾选，勾选每次按实例重新扫描）
        try {
            java.nio.file.Path preset = presetFile();
            if (java.nio.file.Files.isRegularFile(preset)) {
                var o = com.google.gson.JsonParser.parseString(
                        java.nio.file.Files.readString(preset)).getAsJsonObject();
                if (o.has("name")) {
                    nameField.setText(o.get("name").getAsString());
                }
                if (o.has("version")) {
                    versionField.setText(o.get("version").getAsString());
                }
                if (o.has("author")) {
                    authorField.setText(o.get("author").getAsString());
                }
                if (o.has("description")) {
                    descArea.setText(o.get("description").getAsString());
                }
                if (o.has("url")) {
                    urlField.setText(o.get("url").getAsString());
                }
                if (o.has("minMemory")) {
                    memField.setText(o.get("minMemory").getAsString());
                }
                if (o.has("javaVersions")) {
                    javaField.setText(o.get("javaVersions").getAsString());
                }
                if (o.has("launchArgs")) {
                    launchField.setText(o.get("launchArgs").getAsString());
                }
                if (o.has("jvmArgs")) {
                    jvmField.setText(o.get("jvmArgs").getAsString());
                }
            }
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }

        Runnable[] step = new Runnable[1];
        step[0] = () -> body.getChildren().setAll(typeStep(type, t -> {
            scan(instanceDir, selection);
            Runnable toTypes = step[0];
            Runnable files = () -> {
                Label loading = new Label("正在读取实例文件…");
                loading.getStyleClass().add("mpw-step");
                body.getChildren().setAll(loading);
                Thread scanThread = new Thread(() -> {
                    scan(instanceDir, selection);
                    javafx.application.Platform.runLater(() ->
                            body.getChildren().setAll(filesStep(instanceDir, selection,
                                    () -> body.getChildren().setAll(metaStep(nameField, versionField,
                                            authorField, descArea, urlField, memField,
                                            javaField, launchField, jvmField, null, toTypes)),
                                    () -> chooseAndExport(stage, instanceDir, type[0], nameField,
                                            versionField, authorField, descArea, urlField,
                                            memField, javaField, launchField, jvmField,
                                            selection))));
                }, "modpack-scan");
                scanThread.setDaemon(true);
                scanThread.start();
            };
            Runnable meta = () -> body.getChildren().setAll(metaStep(nameField, versionField,
                    authorField, descArea, urlField, memField, javaField, launchField,
                    jvmField, files, toTypes));
            body.getChildren().setAll(metaStep(nameField, versionField, authorField, descArea, urlField, memField,
                    javaField, launchField, jvmField, meta, toTypes));

        }));

        stage.initStyle(javafx.stage.StageStyle.TRANSPARENT);
        ThemeManager.applyTo(root);
        double screenH = javafx.stage.Screen.getPrimary().getVisualBounds().getHeight();
        Scene scene = new Scene(root, 620, Math.min(560, screenH * 0.82));
        scene.setFill(javafx.scene.paint.Color.TRANSPARENT);
        var css = ModpackExportWizard.class.getResource("/styles/theme.css");
        if (css != null) {
            scene.getStylesheets().add(css.toExternalForm());
        }
        // 注入当前主题调色板（否则 -mc-* 变量解析不到，界面会退回默认色）
        try {
            var cfg = new com.mclauncher.config.ConfigManager().load();
            String palette = com.mclauncher.ui.ThemeManager.palette(
                    javafx.scene.paint.Color.web(cfg.getAccentHex()));
            root.setStyle(palette);
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
        javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle();
        clip.setArcWidth(28);
        clip.setArcHeight(28);
        clip.widthProperty().bind(root.widthProperty());
        clip.heightProperty().bind(root.heightProperty());
        root.setClip(clip);
        stage.setScene(scene);
        PopupFx.show(stage, root);
        step[0].run();
    }

    /** 自绘标题栏：与主窗口同一套气质，避免系统白条 */
    private static javafx.scene.layout.HBox header(Stage stage, String instanceId) {
        Label title = new Label("导出整合包");
        title.getStyleClass().add("mpw-header-title");
        Label sub = new Label(instanceId);
        sub.getStyleClass().add("mpw-header-sub");
        VBox texts = new VBox(1, title, sub);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button close = new Button();
        close.getStyleClass().add("mpw-close");
        javafx.scene.shape.SVGPath x = new javafx.scene.shape.SVGPath();
        x.setContent("M 5 5 L 15 15 M 15 5 L 5 15");
        x.getStyleClass().add("menu-glyph");
        close.setGraphic(x);
        close.setOnAction(e -> stage.close());
        HBox bar = new HBox(10, texts, spacer, close);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("mpw-header");
        return bar;
    }

    private static VBox typeStep(String[] type, java.util.function.Consumer<String> onPick) {
        VBox box = new VBox(10);
        Label hint = new Label("第 1 步 / 共 3 步");
        hint.getStyleClass().add("mpw-step");
        Label stepTitle = new Label("选择整合包类型");
        stepTitle.getStyleClass().add("mpw-title");
        box.getChildren().addAll(hint, stepTitle);
        for (int i = 0; i < TYPES.length; i++) {
            final String key = TYPE_KEYS[i];
            Button card = new Button();
            card.getStyleClass().add("mpw-type");
            Label title = new Label(TYPES[i]);
            title.getStyleClass().add("mpw-type-title");
            Label desc = new Label(TYPE_DESC[i]);
            desc.getStyleClass().add("mpw-type-desc");
            VBox texts = new VBox(2, title, desc);
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            javafx.scene.shape.SVGPath arrow = new javafx.scene.shape.SVGPath();
            arrow.setContent("M 4 9 L 14 9 M 10 5 L 14 9 L 10 13");
            arrow.getStyleClass().add("menu-glyph");
            HBox row = new HBox(10, texts, spacer, arrow);
            row.setAlignment(Pos.CENTER_LEFT);
            card.setGraphic(row);
            card.setMaxWidth(Double.MAX_VALUE);
            card.setOnAction(e -> {
                type[0] = key;
                onPick.accept(key);
            });
            box.getChildren().add(card);
        }
        return box;
    }

    private static javafx.scene.layout.BorderPane metaStep(TextField name, TextField version,
                                 TextField author, TextArea desc, TextField url,
                                 TextField mem, TextField javaVer, TextField launchArgs,
                                 TextField jvmArgs, Runnable onNext, Runnable onBack) {
        VBox box = new VBox(12);
        Label title = new Label("基本信息");
        title.getStyleClass().add("mpw-title");
        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        for (TextField f : new TextField[]{name, version, author, url, mem, javaVer,
                launchArgs, jvmArgs}) {
            f.setMaxWidth(Double.MAX_VALUE);
            GridPane.setHgrow(f, Priority.ALWAYS);
        }
        grid.addRow(0, new Label("整合包名称"), name);
        grid.addRow(1, new Label("版本"), version);
        grid.addRow(2, new Label("作者"), author);
        grid.addRow(3, new Label("官网链接"), url);
        grid.addRow(4, new Label("最低内存"), mem);
        grid.addRow(5, new Label("Java 版本"), javaVer);
        grid.addRow(6, new Label("游戏参数"), launchArgs);
        grid.addRow(7, new Label("JVM 参数"), jvmArgs);
        Label descTitle = new Label("说明");
        descTitle.getStyleClass().add("mpw-subtitle");
        desc.setPrefHeight(120);
        desc.setWrapText(true);
        Button next = new Button("下一步 >");
        next.getStyleClass().add("btn-primary");
        next.setOnAction(e -> onNext.run());
        Button back = new Button("上一步");
        back.getStyleClass().add("btn-secondary");
        back.setOnAction(e -> onBack.run());
        javafx.scene.layout.Region gap = new javafx.scene.layout.Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox footer = new HBox(8, back, gap, next);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setPadding(new Insets(12, 0, 0, 0));

        desc.setPrefHeight(90);
        javafx.scene.layout.VBox form = new javafx.scene.layout.VBox(12,
                title, grid, descTitle, desc);
        javafx.scene.control.ScrollPane scroll =
                new javafx.scene.control.ScrollPane(form);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(javafx.scene.control.ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("inst-scroll");
        javafx.scene.layout.BorderPane pane = new javafx.scene.layout.BorderPane();
        pane.setCenter(scroll);
        pane.setBottom(footer);
        return pane;
    }

    private static VBox filesStep(Path instanceDir, Map<String, Boolean> selection,
                                  Runnable onBack, Runnable onNext) {
        VBox box = new VBox(10);
        Label title = new Label("选择要导出的文件");
        title.getStyleClass().add("mpw-title");
        Label sub = new Label("按文件夹展开勾选；灰色项默认不含在包里");
        sub.getStyleClass().add("mpw-subtitle");

        // 按顶层目录分组
        Map<String, java.util.List<String>> groups = new LinkedHashMap<>();
        java.util.List<String> topFiles = new ArrayList<>();
        for (String rel : selection.keySet()) {
            int slash = rel.indexOf('/');
            if (slash < 0) {
                topFiles.add(rel);
            } else {
                groups.computeIfAbsent(rel.substring(0, slash), k -> new ArrayList<>())
                        .add(rel);
            }
        }

        VBox list = new VBox(0);
        Label totalLabel = new Label();
        totalLabel.getStyleClass().add("mpw-total");
        Runnable refreshTotal = () -> {
            long total = 0;
            int count = 0;
            for (var e : selection.entrySet()) {
                if (Boolean.TRUE.equals(e.getValue())) {
                    count++;
                    try {
                        total += Files.size(instanceDir.resolve(e.getKey()));
                    } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
                    }
                }
            }
            totalLabel.setText("已选 " + count + " 个文件 · " + formatSize(total));
        };

        for (var entry : groups.entrySet()) {
            String dir = entry.getKey();
            java.util.List<String> files = entry.getValue();
            long dirSize = 0;
            for (String rel : files) {
                try {
                    dirSize += Files.size(instanceDir.resolve(rel));
                } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
                }
            }
            VBox filesBox = new VBox(0);
            filesBox.setVisible(false);
            filesBox.setManaged(false);

            CheckBox dirCheck = new CheckBox();
            dirCheck.getStyleClass().add("mpw-check");
            boolean allSelected = files.stream()
                    .allMatch(r -> Boolean.TRUE.equals(selection.get(r)));
            dirCheck.setSelected(allSelected);

            Label dirName = new Label(categoryLabel(dir));
            dirName.getStyleClass().add("mpw-item-name");
            Label dirMeta = new Label(files.size() + " 个文件");
            dirMeta.getStyleClass().add("mpw-item-meta");
            VBox dirText = new VBox(2, dirName, dirMeta);
            Label dirSizeLabel = new Label(formatSize(dirSize));
            dirSizeLabel.getStyleClass().add("mpw-item-size");
            Label arrow = new Label("▸");
            arrow.getStyleClass().add("mpw-item-arrow");
            Region gap = new Region();
            HBox.setHgrow(gap, Priority.ALWAYS);
            HBox dirRow = new HBox(10, dirCheck, dirText, gap, dirSizeLabel, arrow);
            dirRow.setAlignment(Pos.CENTER_LEFT);
            dirRow.getStyleClass().add("mpw-item-row");

            dirCheck.selectedProperty().addListener((o, a, b) -> {
                for (String rel : files) {
                    selection.put(rel, b);
                }
                for (javafx.scene.Node n : filesBox.getChildren()) {
                    if (n instanceof HBox row && !row.getChildren().isEmpty()
                            && row.getChildren().get(0) instanceof CheckBox cb) {
                        cb.setSelected(b);
                    }
                }
                refreshTotal.run();
            });
            dirRow.setOnMouseClicked(e -> {
                if (e.getTarget() == arrow || e.getTarget() == dirRow) {
                    boolean show = !filesBox.isVisible();
                    filesBox.setVisible(show);
                    filesBox.setManaged(show);
                    arrow.setText(show ? "▾" : "▸");
                }
            });

            for (String rel : files) {
                String name = rel.substring(rel.indexOf('/') + 1);
                CheckBox cb = new CheckBox();
                cb.getStyleClass().add("mpw-check");
                cb.setSelected(Boolean.TRUE.equals(selection.get(rel)));
                cb.selectedProperty().addListener((o, a, b) -> {
                    selection.put(rel, b);
                    refreshTotal.run();
                });
                Label nameLabel = new Label(name);
                nameLabel.getStyleClass().add("mpw-file-name");
                long size = 0;
                try {
                    size = Files.size(instanceDir.resolve(rel));
                } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
                }
                Label sizeLabel = new Label(formatSize(size));
                sizeLabel.getStyleClass().add("mpw-item-size");
                Region g = new Region();
                HBox.setHgrow(g, Priority.ALWAYS);
                HBox fileRow = new HBox(8, cb, nameLabel, g, sizeLabel);
                fileRow.setAlignment(Pos.CENTER_LEFT);
                fileRow.getStyleClass().add("mpw-file-subrow");
                filesBox.getChildren().add(fileRow);
            }

            VBox group = new VBox(0, dirRow, filesBox);
            group.getStyleClass().add("mpw-item-group");
            list.getChildren().add(group);
        }

        for (String rel : topFiles) {
            CheckBox cb = new CheckBox();
            cb.getStyleClass().add("mpw-check");
            cb.setSelected(Boolean.TRUE.equals(selection.get(rel)));
            cb.selectedProperty().addListener((o, a, b) -> {
                selection.put(rel, b);
                refreshTotal.run();
            });
            Label nameLabel = new Label(rel);
            nameLabel.getStyleClass().add("mpw-item-name");
            Label hint = new Label("单个文件");
            hint.getStyleClass().add("mpw-item-meta");
            VBox texts = new VBox(2, nameLabel, hint);
            long size = 0;
            try {
                size = Files.size(instanceDir.resolve(rel));
            } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
            }
            Label sizeLabel = new Label(formatSize(size));
            sizeLabel.getStyleClass().add("mpw-item-size");
            Region gap = new Region();
            HBox.setHgrow(gap, Priority.ALWAYS);
            HBox row = new HBox(10, cb, texts, gap, sizeLabel);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("mpw-item-row");
            list.getChildren().add(row);
        }

        refreshTotal.run();

        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("mpw-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        Button selectAll = new Button("全选");
        selectAll.getStyleClass().add("history-clear");
        selectAll.setOnAction(e -> {
            for (String rel : new ArrayList<>(selection.keySet())) {
                selection.put(rel, true);
            }
            // 重建界面以同步勾选状态
            javafx.scene.layout.BorderPane parent =
                    (javafx.scene.layout.BorderPane) box.getParent();
            box.getChildren().setAll(filesStep(instanceDir, selection, onBack, onNext)
                    .getChildren());
        });
        Button clearAll = new Button("全不选");
        clearAll.getStyleClass().add("history-clear");
        clearAll.setOnAction(e -> {
            for (String rel : new ArrayList<>(selection.keySet())) {
                selection.put(rel, false);
            }
            box.getChildren().setAll(filesStep(instanceDir, selection, onBack, onNext)
                    .getChildren());
        });

        Button next = new Button("下一步");
        next.getStyleClass().add("btn-primary");
        next.setOnAction(e -> onNext.run());
        Button back = new Button("上一步");
        back.getStyleClass().add("btn-secondary");
        back.setOnAction(e -> onBack.run());
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox footer = new HBox(8, back, selectAll, clearAll, gap, totalLabel, next);
        footer.setAlignment(Pos.CENTER_LEFT);
        box.getChildren().addAll(title, sub, scroll, footer);
        return box;
    }


    /** 不应进入整合包的文件 */
    private static boolean excluded(Path instanceDir, Path file) {
        String rel = instanceDir.relativize(file).toString().replace((char) 92, '/');
        String name = file.getFileName().toString();
        String id = instanceDir.getFileName().toString();
        if (name.equals(".DS_Store") || name.equals("desktop.ini")
                || name.equals("Thumbs.db") || name.startsWith("._")) {
            return true;
        }
        if (name.equals("session.lock") || name.equals("level.dat_old")) {
            return true;
        }
        if (rel.equals(id + ".json") || rel.equals(id + ".jar")) {
            return true;
        }
        if (name.equals(".acl-instance.lock")) {
            return true;
        }
        if (rel.startsWith("libraries/") || rel.startsWith("natives")
                || rel.contains("-natives/")) {
            return true;
        }
        return false;
    }

    private static void scan(Path instanceDir, Map<String, Boolean> selection) {
        selection.clear();
        try (var walk = Files.walk(instanceDir)) {
            for (Path p : walk.toList()) {
                if (!Files.isRegularFile(p) || excluded(instanceDir, p)) {
                    continue;
                }
                String rel = instanceDir.relativize(p).toString().replace((char) 92, '/');
                selection.put(rel, true);
            }
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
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
                    } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
                    }
                }
            }
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
        return total;
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        return String.format("%.1f MB", bytes / 1048576.0);
    }

    private static String categoryLabel(String key) {
        return switch (key) {
            case "mods" -> "模组";
            case "config" -> "配置";
            case "defaultconfigs" -> "默认配置";
            case "saves" -> "存档";
            case "resourcepacks" -> "资源包";
            case "shaderpacks" -> "光影";
            case "scripts" -> "脚本";
            case "options.txt" -> "游戏设置";
            default -> key;
        };
    }


    private static void chooseAndExport(Stage stage, Path instanceDir, String type,
                                        TextField name, TextField version, TextField author,
                                        TextArea desc, TextField url, TextField mem,
                                        TextField javaVer, TextField launchArgs,
                                        TextField jvmArgs, Map<String, Boolean> selection) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("保存整合包");
        chooser.setInitialFileName(instanceDir.getFileName()
                + ("modrinth".equals(type) ? ".mrpack" : ".zip"));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                "整合包", "*.zip", "*.mrpack"));
        var file = chooser.showSaveDialog(stage);
        if (file == null) {
            return;
        }
        Path target = file.toPath();
        Label status = new Label("正在打包，请稍候…");
        status.getStyleClass().add("mpw-step");
        javafx.scene.control.ProgressIndicator bar =
                new javafx.scene.control.ProgressIndicator();
        bar.setPrefSize(28, 28);
        HBox progressRow = new HBox(10, bar, status);
        progressRow.setAlignment(Pos.CENTER_LEFT);
        javafx.stage.Stage progress = new javafx.stage.Stage();
        progress.initOwner(stage);
        progress.initModality(Modality.WINDOW_MODAL);
        progress.initStyle(javafx.stage.StageStyle.TRANSPARENT);
        VBox card = new VBox(12, progressRow);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(18, 22, 18, 22));
        StackPane proot = new StackPane(card);
        proot.getStyleClass().add("ms-code-root");
        proot.setPadding(new Insets(16));
        ThemeManager.applyTo(proot);
        Scene pscene = new Scene(proot);
        pscene.setFill(javafx.scene.paint.Color.TRANSPARENT);
        var pcss = ModpackExportWizard.class.getResource("/styles/theme.css");
        if (pcss != null) {
            pscene.getStylesheets().add(pcss.toExternalForm());
        }
        progress.setScene(pscene);
        progress.show();

        savePreset(name, version, author, desc, url, mem, javaVer, launchArgs, jvmArgs);
        Map<String, String> extras = new LinkedHashMap<>();
        extras.put("url", url.getText().trim());
        extras.put("minMemory", mem.getText().trim());
        extras.put("javaVersions", javaVer.getText().trim());
        extras.put("launchArgs", launchArgs.getText().trim());
        extras.put("jvmArgs", jvmArgs.getText().trim());
        export(instanceDir, target, type, name.getText().trim(),
                version.getText().trim(), author.getText().trim(), desc.getText(),
                selection, extras, ok -> javafx.application.Platform.runLater(() -> {
                    progress.close();
                    stage.close();
                    long size = 0;
                    try {
                        size = Files.size(target);
                    } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
                    }
                    ConfirmDialog.info(null, "已导出",
                            "整合包已保存到 " + target + "\n大小：" + formatSize(size));
                }), err -> javafx.application.Platform.runLater(() -> {
                    progress.close();
                    ConfirmDialog.info(null, "导出失败", String.valueOf(err.getMessage()));
                }));
    }


    private static void export(Path instanceDir, Path target, String type, String name,
                               String version, String author, String description,
                               Map<String, Boolean> selection, Map<String, String> extras,
                               java.util.function.Consumer<Path> onDone,
                               java.util.function.Consumer<Exception> onError) {
        Thread t = new Thread(() -> {
            boolean completed = false;
            try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(
                    Files.newOutputStream(target)))) {
                String root = "multimc".equals(type) ? ".minecraft/" : "overrides/";
                try (var walk = Files.walk(instanceDir)) {
                    for (Path p : walk.toList()) {
                        if (!Files.isRegularFile(p) || excluded(instanceDir, p)) {
                            continue;
                        }
                        String rel = instanceDir.relativize(p).toString()
                                .replace((char) 92, '/');
                        if (!Boolean.TRUE.equals(selection.get(rel))) {
                            continue;   // 未勾选或不在清单里的文件都不打包
                        }
                        zip.putNextEntry(new ZipEntry(root + rel));
                        Files.copy(p, zip);
                        zip.closeEntry();
                    }
                }
                writeManifest(zip, instanceDir, type, name, version, author, description,
                        selection, extras);
                zip.finish();
                completed = true;   // 回调必须等 zip 流关闭后再触发，否则读到的 zip 不完整
            } catch (Exception ex) {
                completed = false;   // close() 失败时不能同时报成功
                try {
                    Files.deleteIfExists(target);
                } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
                }
                if (onError != null) {
                    onError.accept(ex);
                }
            }
            if (completed && onDone != null) {
                onDone.accept(target);
            }
        }, "modpack-export");
        t.setDaemon(true);
        t.start();
    }


    private static void writeManifest(ZipOutputStream zip, Path instanceDir, String type,
                                      String name,
                                      String version, String author, String description,
                                      java.util.Map<String, Boolean> selection,
                                      Map<String, String> extras)
            throws Exception {
        String id = instanceDir.getFileName().toString();
        ModpackSpecs.Meta meta = ModpackSpecs.detect(instanceDir, id);
        String fileName;
        String json;
        switch (type) {
            case "multimc" -> {
                fileName = "mmc-pack.json";
                json = ModpackSpecs.mmcPack(meta);
            }
            case "modrinth" -> {
                fileName = "modrinth.index.json";
                json = ModpackSpecs.modrinthIndex(instanceDir, name, version, meta, selection);
            }
            case "curseforge" -> {
                fileName = "manifest.json";
                StringBuilder loaders = new StringBuilder();
                String loaderId = switch (meta.loader()) {
                    case "fabric" -> "fabric-" + meta.loaderVersion();
                    case "quilt" -> "quilt-" + meta.loaderVersion();
                    case "forge" -> "forge-" + meta.loaderVersion();
                    case "neoforge" -> "neoforge-" + meta.loaderVersion();
                    default -> "";
                };
                if (!loaderId.isEmpty()) {
                    loaders.append("{\"id\":\"").append(esc(loaderId))
                            .append("\",\"primary\":true}");
                }
                json = "{\"manifestType\":\"minecraftModpack\",\"manifestVersion\":1"
                        + ",\"name\":\"" + esc(name) + "\",\"version\":\"" + esc(version)
                        + "\",\"author\":\"" + esc(author) + "\",\"description\":\""
                        + esc(description) + "\""
                        + (isBlank(extras.get("url")) ? "" : ",\"url\":\""
                                + esc(extras.get("url")) + "\"")
                        + ",\"files\":[],\"overrides\":\"overrides\""
                        + ",\"minecraft\":{\"version\":\"" + esc(meta.mcVersion())
                        + "\",\"modLoaders\":[" + loaders + "]}}";
            }
            default -> {
                fileName = "server".equals(type) ? "server.json" : "mcbbs.packmeta";
                json = "{\"name\":\"" + esc(name) + "\",\"version\":\"" + esc(version)
                        + "\",\"author\":\"" + esc(author) + "\",\"description\":\""
                        + esc(description) + "\",\"gameVersion\":\"" + esc(meta.mcVersion())
                        + "\",\"forceUpdate\":false,\"formatVersion\":1"
                        + ",\"loader\":\"" + esc(meta.loader()) + "\",\"loaderVersion\":\""
                        + esc(meta.loaderVersion()) + "\""
                        + (isBlank(extras.get("url")) ? "" : ",\"url\":\""
                                + esc(extras.get("url")) + "\"")
                        + "}";
            }
        }
        zip.putNextEntry(new ZipEntry(fileName));
        zip.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        zip.closeEntry();
        // 启动器无关的完整元信息：其它启动器不认识时可直接忽略
        String aclMeta = "{\"format\":1,\"name\":\"" + esc(name) + "\",\"version\":\""
                + esc(version) + "\",\"author\":\"" + esc(author) + "\",\"description\":\""
                + esc(description) + "\",\"minecraft\":\"" + esc(meta.mcVersion())
                + "\",\"loader\":\"" + esc(meta.loader()) + "\",\"loaderVersion\":\""
                + esc(meta.loaderVersion()) + "\""
                + (isBlank(extras.get("url")) ? "" : ",\"url\":\""
                        + esc(extras.get("url")) + "\"")
                + (isBlank(extras.get("minMemory")) ? "" : ",\"minMemory\":"
                        + parseIntOrZero(extras.get("minMemory")))
                + (isBlank(extras.get("javaVersions")) ? "" : ",\"javaVersions\":\""
                        + esc(extras.get("javaVersions")) + "\"")
                + (isBlank(extras.get("launchArgs")) ? "" : ",\"launchArguments\":\""
                        + esc(extras.get("launchArgs")) + "\"")
                + (isBlank(extras.get("jvmArgs")) ? "" : ",\"javaArguments\":\""
                        + esc(extras.get("jvmArgs")) + "\"")
                + ",\"createdAt\":\"" + java.time.LocalDateTime.now() + "\"}";
        zip.putNextEntry(new ZipEntry("acl-pack.json"));
        zip.write(aclMeta.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        zip.closeEntry();
        if ("curseforge".equals(type)) {
            // 再写一份 MCBBS 清单，老版本 HMCL 只认 mcbbs.packmeta
            String packmeta = "{\"name\":\"" + esc(name) + "\",\"version\":\""
                    + esc(version) + "\",\"author\":\"" + esc(author)
                    + "\",\"description\":\"" + esc(description)
                    + "\",\"gameVersion\":\"" + esc(meta.mcVersion())
                    + "\",\"forceUpdate\":false,\"formatVersion\":1"
                    + ",\"loader\":\"" + esc(meta.loader()) + "\",\"loaderVersion\":\""
                    + esc(meta.loaderVersion()) + "\""
                    + (isBlank(extras.get("url")) ? "" : ",\"url\":\""
                            + esc(extras.get("url")) + "\"")
                    + (isBlank(extras.get("minMemory")) ? "" : ",\"minMemory\":"
                            + parseIntOrZero(extras.get("minMemory")))
                    + (isBlank(extras.get("javaVersions")) ? "" : ",\"javaVersions\":\""
                            + esc(extras.get("javaVersions")) + "\"")
                    + (isBlank(extras.get("launchArgs")) ? "" : ",\"launchArguments\":\""
                            + esc(extras.get("launchArgs")) + "\"")
                    + (isBlank(extras.get("jvmArgs")) ? "" : ",\"javaArguments\":\""
                            + esc(extras.get("jvmArgs")) + "\"")
                    + "}";
            zip.putNextEntry(new ZipEntry("mcbbs.packmeta"));
            zip.write(packmeta.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        if ("multimc".equals(type)) {
            StringBuilder cfgBuilder = new StringBuilder(
                    "InstanceType=OneSix\nname=" + esc(name) + "\n");
            if (!isBlank(extras.get("minMemory"))) {
                int mem = parseIntOrZero(extras.get("minMemory"));
                if (mem > 0) {
                    cfgBuilder.append("OverrideMemory=true\n")
                            .append("MinMemAlloc=").append(Math.min(1024, mem)).append('\n')
                            .append("MaxMemAlloc=").append(mem).append('\n');
                }
            }
            if (!isBlank(extras.get("jvmArgs"))) {
                cfgBuilder.append("OverrideJavaArgs=true\n")
                        .append("JvmArgs=").append(extras.get("jvmArgs")).append('\n');
            }
            String cfg = cfgBuilder.toString();
            zip.putNextEntry(new ZipEntry("instance.cfg"));
            zip.write(cfg.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    private static java.nio.file.Path presetFile() {
        return com.mclauncher.AppHome.home().resolve("export-preset.json");
    }

    private static void savePreset(TextField name, TextField version, TextField author,
                                   TextArea desc, TextField url, TextField mem,
                                   TextField javaVer, TextField launchArgs,
                                   TextField jvmArgs) {
        try {
            var o = new com.google.gson.JsonObject();
            o.addProperty("name", name.getText());
            o.addProperty("version", version.getText());
            o.addProperty("author", author.getText());
            o.addProperty("description", desc.getText());
            o.addProperty("url", url.getText());
            o.addProperty("minMemory", mem.getText());
            o.addProperty("javaVersions", javaVer.getText());
            o.addProperty("launchArgs", launchArgs.getText());
            o.addProperty("jvmArgs", jvmArgs.getText());
            java.nio.file.Path f = presetFile();
            java.nio.file.Files.createDirectories(f.getParent());
            java.nio.file.Files.writeString(f, o.toString());
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static int parseIntOrZero(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
