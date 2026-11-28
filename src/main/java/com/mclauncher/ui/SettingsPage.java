package com.mclauncher.ui;

import com.mclauncher.config.ConfigManager;
import com.mclauncher.config.LauncherConfig;
import com.mclauncher.core.JavaDetector;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.PasswordField;
import javafx.scene.control.Slider;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 设置页：Java 自动检测 / 内存滑块 / JVM 参数 / 窗口设置。
 */
public class SettingsPage extends VBox {

    private final LauncherConfig config;
    private final ConfigManager configManager;
    private final LogConsole log;

    private final ComboBox<JavaDetector.JavaInfo> javaBox = new ComboBox<>();
    /** 0~1：占物理内存的比例（对齐 HMCL 的滑块模型） */
    private final Slider memorySlider = new Slider(0, 1, 0.25);
    private final javafx.scene.control.CheckBox autoMemoryCheck =
            new javafx.scene.control.CheckBox("自动分配内存（按系统内存推荐）");
    private final Label memoryValue = new Label("4 GB");
    private final TextArea jvmArgsArea = new TextArea();
    private final TextField widthField = new TextField("854");
    private final TextField heightField = new TextField("480");
    private Button codecButtonRef;
    private final CheckBox fullscreenCheck = new CheckBox("全屏启动");
    /** 游戏语言：显示名（与 codes 一一对应） */
    private static final String[] LANG_NAMES = {
            "简体中文（zh_cn）", "繁體中文（zh_tw）", "English（en_us）",
            "日本語（ja_jp）", "한국어（ko_kr）", "Русский（ru_ru）"
    };
    private static final String[] LANG_CODES = {"zh_cn", "zh_tw", "en_us", "ja_jp", "ko_kr", "ru_ru"};
    private final ComboBox<String> languageBox = new ComboBox<>();
    private final Label saveStatus = new Label();
    private javafx.scene.control.ScrollPane settingsScroll;
    /** 设置分区容器：顶部标签切换时只替换这里的内容 */
    private final StackPane sectionHost = new StackPane();

    public SettingsPage(LauncherConfig config, ConfigManager configManager, LogConsole log) {
        this.config = config;
        this.configManager = configManager;
        this.log = log;
        getStyleClass().add("page");
        buildUi();
    }

    private void buildUi() {
        Text title = new Text("设置");
        title.getStyleClass().add("page-title");

        // Java 设置
        Label javaLabel = new Label("Java 路径");
        javaLabel.getStyleClass().add("field-label");
        javaBox.setMaxWidth(Double.MAX_VALUE);
        javaBox.setCellFactory(c -> new ListCell<>() {
            @Override
            protected void updateItem(JavaDetector.JavaInfo item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : item == null ? "（自动检测）" : item.toString());
            }
        });
        javaBox.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(JavaDetector.JavaInfo item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : item == null ? "（自动检测）" : item.toString());
            }
        });
        Button javaPicker = new Button("手动选择...");
        javaPicker.getStyleClass().add("btn-secondary");
        javaPicker.setOnAction(e -> pickJava());
        // 选中即生效：不再等「保存设置」，避免切换后启动仍用旧 Java
        javaBox.valueProperty().addListener((o, oldValue, newValue) -> {
            if (newValue == null) {
                return;
            }
            config.setJavaPath(newValue.path());
            configManager.save(config);
            log.appendLine("[设置] Java 切换为 " + newValue);
        });
        Button autoJava = new Button("自动下载...");
        autoJava.getStyleClass().add("btn-secondary");
        autoJava.setOnAction(e -> JavaSetup.prompt(
                getScene() == null ? null : getScene().getWindow(), config, configManager,
                path -> {
                    var info = JavaDetector.verify(path);
                    if (info != null) {
                        javaBox.getItems().add(info);
                        javaBox.setValue(info);
                    }
                    Toast.show(this, "Java 已下载并设为当前 Java");
                }));

        HBox javaRow = new HBox(8, javaLabel, javaBox, javaPicker, autoJava);
        javaRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(javaBox, Priority.ALWAYS);
        // Java 路径分组白卡
        javaRow.getStyleClass().add("panel-card");
        StackPane javaWrapper = UiUtils.wrapWithShadow(javaRow, 16);

        // 内存
        memorySlider.setShowTickLabels(true);
        memorySlider.setShowTickMarks(true);
        memorySlider.setMajorTickUnit(0.25);
        memorySlider.setMinorTickCount(0);
        memorySlider.setBlockIncrement(0.05);
        memorySlider.setLabelFormatter(new javafx.util.StringConverter<>() {
            @Override public String toString(Double v) {
                return Math.round((v == null ? 0 : v) * 100) + "%";
            }
            @Override public Double fromString(String s) { return 0.0; }
        });
        memorySlider.valueProperty().addListener((obs, o, n) ->
                memoryValue.setText(formatBytes(percentToMemoryMb(n.doubleValue()))));
        Label memLabel = new Label("最大内存");
        memLabel.getStyleClass().add("field-label");
        memLabel.setMinWidth(Region.USE_PREF_SIZE);
        memoryValue.setMinWidth(64);
        memoryValue.setAlignment(Pos.CENTER_RIGHT);
        HBox memRow = new HBox(12, memLabel, memorySlider, memoryValue);
        memRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(memorySlider, Priority.ALWAYS);
        memorySlider.setMaxWidth(Double.MAX_VALUE);

        // JVM 参数
        Label jvmLabel = new Label("JVM 参数（默认含 G1GC 优化）");
        jvmLabel.getStyleClass().add("field-label");
        jvmArgsArea.setPrefRowCount(4);
        jvmArgsArea.setPrefHeight(110);
        // JVM 参数分组白卡
        jvmArgsArea.getStyleClass().add("panel-card");
        StackPane jvmArgsWrapper = UiUtils.wrapWithShadow(jvmArgsArea, 16);
        VBox.setVgrow(jvmArgsWrapper, Priority.NEVER);

        // 窗口设置
        Label winLabel = new Label("窗口设置");
        winLabel.getStyleClass().add("section-title");
        Label wl = new Label("宽度");
        wl.getStyleClass().add("field-label");
        widthField.setPrefWidth(80);
        Label hl = new Label("高度");
        hl.getStyleClass().add("field-label");
        heightField.setPrefWidth(80);
        fullscreenCheck.setStyle("-fx-text-fill: #33415A; -fx-font-size: 13px;");
        HBox winRow = new HBox(8, wl, widthField, hl, heightField);
        winRow.setMinHeight(36);
        winRow.setAlignment(Pos.CENTER_LEFT);

        Label keepLabel = new Label("游戏语言");
        keepLabel.getStyleClass().add("field-label");
        keepLabel.setMinWidth(Region.USE_PREF_SIZE);
        languageBox.getItems().setAll(LANG_NAMES);
        languageBox.setPrefWidth(200);
        // 左：全屏启动；右：游戏语言（标签与下拉贴在一起）
        Region langSpacer = new Region();
        HBox.setHgrow(langSpacer, Priority.ALWAYS);
        HBox langRow = new HBox(16, fullscreenCheck, langSpacer, keepLabel, languageBox);
        langRow.setMinHeight(36);
        langRow.setAlignment(Pos.CENTER_LEFT);

        // 保存
        Button saveBtn = new Button("保存设置");
        saveBtn.getStyleClass().add("btn-primary");
        saveBtn.setOnAction(e -> save());
        saveStatus.getStyleClass().add("hint");
        HBox saveRow = new HBox(10, saveBtn, saveStatus);
        saveRow.setAlignment(Pos.CENTER_LEFT);

        // 内存分组：标题+两条滑块行并入同一白卡
        Label memTitle = new Label("内存（推荐 4-8 GB）");
        memTitle.getStyleClass().add("section-title");
        autoMemoryCheck.getStyleClass().add("field-label");
        autoMemoryCheck.setSelected(config.isAutoMemory());
        // 勾选自动分配：隐藏滑块并收掉它占的高度，卡片随内容收紧、不留空白
        autoMemoryCheck.selectedProperty().addListener((obs, o, on) -> {
            memorySlider.setVisible(!on);
            memorySlider.setManaged(!on);
            memoryValue.setText(on
                    ? formatBytes(recommendedMemoryMb())
                    : formatBytes(percentToMemoryMb(memorySlider.getValue())));
        });
        memorySlider.setVisible(!config.isAutoMemory());
        memorySlider.setManaged(!config.isAutoMemory());
        if (config.isAutoMemory()) {
            memoryValue.setText(formatBytes(recommendedMemoryMb()));
        }
        // 勾选框固定在白卡最右侧：用 BorderPane 的 right 区，滑块隐藏时也不会往左跑
        javafx.scene.layout.BorderPane memLine = new javafx.scene.layout.BorderPane();
        memLine.setCenter(memRow);
        memLine.setRight(autoMemoryCheck);
        javafx.scene.layout.BorderPane.setMargin(autoMemoryCheck,
                new javafx.geometry.Insets(0, 0, 0, 14));
        VBox memGroup = new VBox(8, memTitle, memLine);
        memGroup.getStyleClass().add("panel-card");
        StackPane memWrapper = UiUtils.wrapWithShadow(memGroup, 16);

        // JVM 参数分组：标题+输入区并入同一白卡
        VBox jvmGroup = new VBox(8, jvmLabel, jvmArgsWrapper);
        jvmGroup.getStyleClass().add("panel-card");
        StackPane jvmWrapper = UiUtils.wrapWithShadow(jvmGroup, 16);

        // 窗口设置分组：只放宽高
        VBox winGroup = new VBox(8, winLabel, winRow);
        winGroup.getStyleClass().add("panel-card");
        StackPane winWrapper = UiUtils.wrapWithShadow(winGroup, 16);

        // 启动与显示：全屏 + 游戏语言，单独一张白卡
        Label launchLabel = new Label("启动与显示");
        launchLabel.getStyleClass().add("section-title");
        VBox langGroup = new VBox(8, launchLabel, langRow);
        langGroup.getStyleClass().add("panel-card");
        StackPane langWrapper = UiUtils.wrapWithShadow(langGroup, 16);

        // 两张卡左右并排，各占一半宽度
        HBox.setHgrow(winWrapper, Priority.ALWAYS);
        HBox.setHgrow(langWrapper, Priority.ALWAYS);
        winWrapper.setMaxWidth(Double.MAX_VALUE);
        langWrapper.setMaxWidth(Double.MAX_VALUE);
        HBox windowCards = new HBox(12, winWrapper, langWrapper);
        windowCards.setAlignment(Pos.TOP_CENTER);

        // 实例相关设置并入「游戏设置」，不再单独开一页
        VBox instanceBlock = buildInstanceSection();
        VBox gameSection = new VBox(12, javaWrapper, memWrapper, jvmWrapper, windowCards,
                buildAccountSection(), buildUpdateSection(), instanceBlock, saveRow);
        VBox themeSection = buildThemeSection();

        HBox tabs = new HBox(8);
        this.tabsBar = tabs;
        tabs.getStyleClass().add("settings-tabs");
        NavSlider tabSlider = NavSlider.horizontal(tabs, "nav-slider-pill");
        String[] names = {"游戏设置", "主题设置"};
        VBox[] sections = {gameSection, themeSection};
        this.tabSwitchers = new Runnable[names.length];
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            Button tab = new Button(names[i]);
            tab.getStyleClass().add("settings-tab");
            tab.setOnAction(e -> {
                for (var node : tabs.getChildren()) {
                    node.getStyleClass().remove("active");
                }
                tab.getStyleClass().add("active");
                tabSlider.moveTo(tab, true);
                sectionHost.getChildren().setAll(sections[idx]);
                if (settingsScroll != null) {
                    settingsScroll.setVvalue(0);
                }
                Animator.slideUp(sectionHost, 10, 220, Animator.Easing.EASE_IN_OUT);
            });
            tabSwitchers[i] = () -> tab.fire();
            if (i == 0) {
                tab.getStyleClass().add("active");
                Platform.runLater(() -> tabSlider.jumpTo(tab));
            }
            tabs.getChildren().add(tab);
        }
        sectionHost.setAlignment(Pos.TOP_LEFT);
        sectionHost.getChildren().setAll(gameSection);

        // 设置项多于一屏：交给滚动容器，避免内容被窗口裁掉
        settingsScroll = new javafx.scene.control.ScrollPane(sectionHost);
        settingsScroll.setFitToWidth(true);
        settingsScroll.getStyleClass().add("settings-scroll");
        SmoothScroll.install(settingsScroll);
        settingsScroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        VBox.setVgrow(settingsScroll, Priority.ALWAYS);
        // 首屏停留在顶部：先把自己设为焦点，再延迟一次复位，覆盖输入框抢焦点导致的滚动
        setFocusTraversable(true);
        Platform.runLater(() -> {
            requestFocus();
            settingsScroll.setVvalue(0);
        });
        javafx.animation.PauseTransition settle =
                new javafx.animation.PauseTransition(javafx.util.Duration.millis(120));
        settle.setOnFinished(e -> settingsScroll.setVvalue(0));
        settle.play();

        getChildren().addAll(title, tabSlider.node(), settingsScroll);
        setSpacing(14);
        setPadding(new Insets(24));

        loadCurrent();
    }

    /** 从配置加载当前值 */

    /** 实例设置：两个独立卡片并排（游戏目录 / 版本隔离），等高、同一基线。 */
    private VBox buildInstanceSection() {
        Label sectionTitle = new Label("实例");
        sectionTitle.getStyleClass().add("section-title");

        // ---------- 卡片一：游戏目录 ----------
        Label dirLabel = new Label("游戏目录");
        dirLabel.getStyleClass().add("setting-label");

        Label path = new Label(config.getGameDir());
        path.getStyleClass().add("setting-path");
        path.setWrapText(true);
        path.setMaxWidth(Double.MAX_VALUE);

        Label dirResult = new Label();
        dirResult.getStyleClass().add("setting-hint");

        Button choose = new Button("更改位置");
        choose.getStyleClass().add("btn-secondary");
        choose.setOnAction(e -> {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle("选择游戏目录");
            Path current = Path.of(config.getGameDir());
            if (Files.isDirectory(current)) {
                chooser.setInitialDirectory(current.toFile());
            }
            var dir = chooser.showDialog(getScene() == null ? null : getScene().getWindow());
            if (dir == null) {
                return;
            }
            config.setGameDir(dir.getAbsolutePath());
            configManager.save(config);
            path.setText(dir.getAbsolutePath());
            dirResult.setText("已保存 · 重新打开生效");
        });

        Button open = new Button("打开");
        open.getStyleClass().add("btn-secondary");
        open.setOnAction(e -> {
            try {
                Path dir = Path.of(config.getGameDir());
                Files.createDirectories(dir);
                new ProcessBuilder("explorer.exe", dir.toAbsolutePath().toString()).start();
            } catch (Exception ignored) {
            }
        });

        Button reset = new Button("恢复默认");
        reset.getStyleClass().add("btn-secondary");
        reset.setOnAction(e -> {
            String def = Path.of(System.getenv().getOrDefault("APPDATA",
                    System.getProperty("user.home")), "ACL", "minecraft").toString();
            config.setGameDir(def);
            configManager.save(config);
            path.setText(def);
            dirResult.setText("已恢复默认 · 重新打开生效");
        });

        HBox dirButtons = new HBox(8, choose, open, reset);
        VBox dirCard = new VBox(8, dirLabel, path, dirResult, dirButtons);
        dirCard.setAlignment(Pos.TOP_LEFT);
        dirCard.getStyleClass().addAll("panel-card", "setting-card");

        // ---------- 卡片二：版本隔离 ----------
        Label isoLabel = new Label("版本隔离");
        isoLabel.getStyleClass().add("setting-label");

        Label isoPath = new Label(config.isVersionIsolation()
                ? config.getGameDir().replace("\\", "/") + "/versions/<实例名>"
                : config.getGameDir());
        isoPath.getStyleClass().add("setting-path");
        isoPath.setWrapText(true);
        isoPath.setMaxWidth(Double.MAX_VALUE);

        javafx.scene.control.CheckBox isoSwitch = new javafx.scene.control.CheckBox("启用版本隔离");
        isoSwitch.setSelected(config.isVersionIsolation());
        isoSwitch.setStyle("-fx-text-fill: #33415A; -fx-font-size: 13px;");
        isoSwitch.setOnAction(e -> {
            boolean on = isoSwitch.isSelected();
            config.setVersionIsolation(on);
            configManager.save(config);
            isoPath.setText(on
                    ? config.getGameDir().replace("\\", "/") + "/versions/<实例名>"
                    : config.getGameDir());
            log.appendLine("[设置] 版本隔离：" + (on ? "开启" : "关闭"));
        });

        // 复选框下沉到卡片底部，与左卡按钮同一水平线
        javafx.scene.layout.Region isoSpacer = new javafx.scene.layout.Region();
        VBox.setVgrow(isoSpacer, Priority.ALWAYS);
        VBox isoCard = new VBox(8, isoLabel, isoPath, isoSpacer, isoSwitch);
        isoCard.setAlignment(Pos.TOP_LEFT);
        isoCard.getStyleClass().addAll("panel-card", "setting-card");

        HBox row = new HBox(12, dirCard, isoCard);
        row.setAlignment(Pos.TOP_LEFT);
        HBox.setHgrow(dirCard, Priority.ALWAYS);
        HBox.setHgrow(isoCard, Priority.ALWAYS);
        dirCard.setMaxWidth(Double.MAX_VALUE);
        isoCard.setMaxWidth(Double.MAX_VALUE);
        dirCard.prefWidthProperty().bind(row.widthProperty().subtract(12).divide(2));
        isoCard.prefWidthProperty().bind(row.widthProperty().subtract(12).divide(2));

        VBox root = new VBox(12, sectionTitle, row);
        return root;
    }

    /** 主题设置：主色与动效开关，改完立即生效（写回配置）。 */


    /** 账号：微软登录用的 Azure client_id（不填只能设备码登录） */
    private VBox buildAccountSection() {
        TextField clientIdField = new TextField(
                config.getMicrosoftClientId() == null ? "" : config.getMicrosoftClientId());
        clientIdField.setPromptText("Azure 应用（公开客户端）的 client_id");
        clientIdField.setPrefWidth(320);
        clientIdField.focusedProperty().addListener((o, was, is) -> {
            if (!is) {
                String value = clientIdField.getText() == null ? "" : clientIdField.getText().trim();
                config.setMicrosoftClientId(value);
                saveLook();
                com.mclauncher.auth.MicrosoftAuthenticator.setConfiguredClientId(value);
            }
        });
        TextField avatarApiField = new TextField(
                config.getAvatarApiBase() == null ? "" : config.getAvatarApiBase());
        avatarApiField.setPromptText("https://api.rms.net.cn");
        avatarApiField.setPrefWidth(320);
        avatarApiField.focusedProperty().addListener((o, was, is) -> {
            if (!is) {
                config.setAvatarApiBase(avatarApiField.getText().trim());
                saveLook();
                com.mclauncher.auth.SkinHeadUtil.setAvatarApiBase(config.getAvatarApiBase());
            }
        });

        Label title = new Label("账号");
        title.getStyleClass().add("section-title");
        return card(title,
                row("微软 client_id",
                        "填写自己的 Azure 公开客户端后可浏览器登录；留空仅支持设备码登录",
                        clientIdField),
                row("头像 API", "minecraft-headshot-api 部署地址；留空则本地渲染皮肤头",
                        avatarApiField));
    }
    /** 更新：配置 update.json 地址 + 手动检查（GitHub Pages/Releases 方案） */
    private VBox buildUpdateSection() {
        TextField urlField = new TextField(config.getUpdateUrl() == null ? "" : config.getUpdateUrl());
        urlField.setPromptText("https://你的用户名.github.io/ACL/update.json");
        urlField.setPrefWidth(320);
        urlField.focusedProperty().addListener((o, was, is) -> {
            if (!is) {
                config.setUpdateUrl(urlField.getText() == null ? "" : urlField.getText().trim());
                saveLook();
            }
        });

        ToggleSwitch autoCheck = new ToggleSwitch(config.isCheckUpdateOnStart());
        
        autoCheck.setOnToggle(() -> {
            config.setCheckUpdateOnStart(autoCheck.isSelected());
            saveLook();
        });

        Label status = new Label("当前版本 " + com.mclauncher.AppInfo.VERSION);
        status.getStyleClass().add("hint");
        Button checkBtn = new Button("检查更新");
        checkBtn.getStyleClass().add("btn-secondary");
        checkBtn.setOnAction(e -> {
            String url = config.getUpdateUrl();
            if (url == null || url.isBlank()) {
                status.setText("请先填写 update.json 地址");
                return;
            }
            checkBtn.setDisable(true);
            status.setText("正在检查…");
            Thread t = new Thread(() -> {
                String text;
                com.mclauncher.update.Updater.UpdateInfo info = null;
                try {
                    info = com.mclauncher.update.Updater.check(url);
                    text = info == null ? "已是最新版本" : "发现新版本 " + info.version();
                } catch (Exception ex) {
                    text = "检查失败：" + (ex.getMessage() == null ? ex.toString() : ex.getMessage());
                }
                final String finalText = text;
                final com.mclauncher.update.Updater.UpdateInfo found = info;
                javafx.application.Platform.runLater(() -> {
                    status.setText(finalText);
                    checkBtn.setDisable(false);
                    if (found != null) {
                        try {
                            final java.nio.file.Path[] jarRef = new java.nio.file.Path[1];
                            javafx.application.Platform.runLater(() -> checkBtn.setDisable(true));
                            java.nio.file.Path jar = com.mclauncher.update.Updater.download(found,
                                    x -> javafx.application.Platform.runLater(() ->
                                            status.setText("正在下载 " + found.version() + " "
                                                    + Math.round(x * 100) + "%")));
                            jarRef[0] = jar;
                            com.mclauncher.update.Updater.markPending(jar, found);
                            status.setText("已下载 " + found.version()
                                    + "，重启启动器后生效（数据目录 update/pending.json）");
                            checkBtn.setDisable(false);
                        } catch (Exception ex) {
                            status.setText("更新失败：" + ex.getMessage());
                        }
                    }
                });
            }, "manual-update-check");
            t.setDaemon(true);
            t.start();
        });
        HBox checkBox = new HBox(10, checkBtn, status);
        checkBox.setAlignment(Pos.CENTER_RIGHT);

        Label title = new Label("更新");
        title.getStyleClass().add("section-title");
        VBox card = card(title,
                row("更新源", "update.json 的完整地址（GitHub Pages / 静态托管）", urlField),
                row("启动时检查更新", "发现新版本时弹窗提示", autoCheck),
                row("手动检查", "立即拉取一次更新信息", checkBox));
        return card;
    }
    private VBox buildThemeSection() {
        String[][] colors = {
                {"#E8A548", "琥珀"}, {"#C97B3C", "陶土"}, {"#B5503F", "砖红"},
                {"#8E9B58", "橄榄"}, {"#5E8C6A", "松绿"}, {"#4E7C8A", "雾青"},
                {"#5B6B8C", "靛青"}, {"#7A6398", "紫藤"}, {"#9C6B7A", "玫瑰"},
                {"#8A8078", "石墨"}
        };
        HBox swatches = new HBox(10);
        swatches.setAlignment(Pos.CENTER_LEFT);
        for (String[] pair : colors) {
            Button dot = new Button();
            dot.getStyleClass().add("theme-swatch");
            dot.setStyle("-fx-background-color: " + pair[0] + ";");
            dot.setTooltip(new javafx.scene.control.Tooltip(pair[1]));
            dot.setOnAction(e -> {
                ThemeManager.setAccent(javafx.scene.paint.Color.web(pair[0]));
                config.setAccentHex(pair[0]);
                config.setAccentFollowWallpaper(false);
                saveLook();
                log.appendLine("[设置] 主题色切换为 " + pair[1]);
            });
            swatches.getChildren().add(dot);
        }

        // 自由取色：调色盘入口
        Button customSwatch = new Button();
        customSwatch.getStyleClass().add("theme-swatch-custom");
        customSwatch.setTooltip(new javafx.scene.control.Tooltip("自定义颜色…"));
        // 小画盘图标：调色板轮廓 + 四个颜料点
        javafx.scene.shape.SVGPath palette = new javafx.scene.shape.SVGPath();
        palette.setContent("M 12 2.6 C 6.7 2.6 2.6 6.7 2.6 12 C 2.6 17.3 6.7 21.4 12 21.4 "
                + "C 13.3 21.4 14.3 20.4 14.3 19.1 C 14.3 18.5 14.1 18 13.7 17.5 "
                + "C 13.6 17.4 13.6 17.3 13.6 17.2 C 13.6 16.9 13.8 16.7 14.1 16.7 "
                + "L 16 16.7 C 19 16.7 21.4 14.3 21.4 11.3 C 21.4 6.5 17.2 2.6 12 2.6 Z");
        palette.getStyleClass().add("palette-icon");
        javafx.scene.Group dots = new javafx.scene.Group();
        double[][] spots = {{6.9, 11.6}, {9.6, 7.9}, {13.6, 7.9}, {16.6, 11.6}};
        for (double[] spot : spots) {
            javafx.scene.shape.Circle dot = new javafx.scene.shape.Circle(spot[0], spot[1], 1.35);
            dot.setFill(javafx.scene.paint.Color.WHITE);
            dots.getChildren().add(dot);
        }
        javafx.scene.Group graphic = new javafx.scene.Group(palette, dots);
        // 24×24 视口内容中心在 (12,12)：平移到原点后再缩放，保证按钮内视觉居中
        graphic.setTranslateX(-12);
        graphic.setTranslateY(-12);
        graphic.setScaleX(0.80);
        graphic.setScaleY(0.80);
        javafx.scene.layout.StackPane glyphBox = new javafx.scene.layout.StackPane(graphic);
        glyphBox.setPrefSize(28, 28);
        glyphBox.setMinSize(28, 28);
        glyphBox.setMaxSize(28, 28);
        customSwatch.setGraphic(glyphBox);
        customSwatch.setOnAction(e -> {
            javafx.scene.paint.Color current = javafx.scene.paint.Color.web(config.getAccentHex());
            ColorPickerDialog.show(getScene() == null ? null : getScene().getWindow(), current,
                    picked -> {
                        ThemeManager.setAccent(picked);
                        config.setAccentFollowWallpaper(false);
                        saveLook();
                        log.appendLine("[设置] 自定义主题色 " + picked);
                    });
        });
        swatches.getChildren().add(customSwatch);

        // 主题模式 / 主题色 / 色彩模式
        ComboBox<String> accentBox = new ComboBox<>();
        accentBox.getItems().setAll("跟随背景壁纸", "手动选择");
        accentBox.setPrefWidth(170);
        accentBox.getSelectionModel().select(config.isAccentFollowWallpaper() ? 0 : 1);
        swatches.setVisible(!config.isAccentFollowWallpaper());
        swatches.setManaged(!config.isAccentFollowWallpaper());
        accentBox.setOnAction(e -> {
            boolean custom = accentBox.getSelectionModel().getSelectedIndex() == 1;
            swatches.setVisible(custom);
            swatches.setManaged(custom);
            config.setAccentFollowWallpaper(!custom);
            saveLook();
        });

        ComboBox<String> colorModeBox = new ComboBox<>();
        colorModeBox.getItems().setAll("保真", "柔和");
        colorModeBox.setPrefWidth(170);
        colorModeBox.setOnAction(e -> {
            config.setColorMode(colorModeBox.getSelectionModel().getSelectedIndex() == 1
                    ? "soft" : "fidelity");
            saveLook();
        });

        Label themeTitle = new Label("主题");
        themeTitle.getStyleClass().add("section-title");
        VBox themeCard = card(themeTitle,
                row("主题色", "10 个预设色，整站主色统一跟随", accentBox),
                swatches,
                row("色彩模式", "保真更还原；柔和降饱和（窗口宽 >1600px 时自动关闭以保证帧率）", colorModeBox));

        // 外观：背景 / 不透明度 / 透明
        Label bgPath = new Label();
        bgPath.getStyleClass().add("hint");
        Button pickBg = new Button("选择");
        pickBg.getStyleClass().add("btn-secondary");
        Button clearBg = new Button("清除");
        clearBg.getStyleClass().add("btn-secondary");
        HBox bgActions = new HBox(8, bgPath, pickBg, clearBg);
        bgActions.setAlignment(Pos.CENTER_RIGHT);

        // 动态壁纸：选择本地视频循环播放
        Label videoPath = new Label();
        videoPath.getStyleClass().add("hint");
        Button pickVideo = new Button("选择");
        pickVideo.getStyleClass().add("btn-secondary");
        Button clearVideo = new Button("清除");
        clearVideo.getStyleClass().add("btn-secondary");
        javafx.scene.control.ProgressBar codecProgress =
                new javafx.scene.control.ProgressBar(0);
        codecProgress.getStyleClass().add("codec-progress");
        codecProgress.setPrefWidth(110);
        codecProgress.setPrefHeight(8);
        codecProgress.setVisible(false);
        codecProgress.setManaged(false);
        Button codecButton = new Button();
        codecButtonRef = codecButton;
        codecButton.getStyleClass().add("btn-secondary");
        Runnable refreshCodecButton = () -> {
            boolean installed = VideoCodecDownloader.isInstalled();
            codecButton.setText(installed ? "删除解码器" : "下载解码器");
            codecButton.setDisable(false);
        };
        refreshCodecButton.run();
        final boolean[] downloading = {false};
        codecButton.setOnAction(e -> {
            if (downloading[0]) {
                return;
            }
            if (VideoCodecDownloader.isInstalled()) {
                // 已安装：删除并回退到 JCodec
                try {
                    VideoWallpaper.remove();          // 先释放 jar 句柄
                    VideoCodecDownloader.uninstall();
                    ThemeManager.applyAppearance(config);
                    videoPath.setTooltip(new javafx.scene.control.Tooltip("内置解码"));
                } catch (Exception ex) {
                    videoPath.setTooltip(new javafx.scene.control.Tooltip(
                            "删除失败：" + ex.getMessage()));
                }
                refreshCodecButton.run();
                return;
            }
            downloading[0] = true;
            codecButton.setText("下载中…");
            codecProgress.setProgress(0);
            codecProgress.setVisible(true);
            codecProgress.setManaged(true);
            Thread t = new Thread(() -> {
                try {
                    VideoCodecDownloader.install(msg -> { }, 
                            progress -> javafx.application.Platform.runLater(() -> {
                                codecProgress.setProgress(progress);
                                codecButton.setText("下载中 " + Math.round(progress * 100) + "%");
                            }));
                    javafx.application.Platform.runLater(() -> {
                        downloading[0] = false;
                        codecProgress.setVisible(false);
                        codecProgress.setManaged(false);
                        codecButton.setDisable(false);
                        codecButton.setText("删除解码器");
                        try {
                            ThemeManager.applyAppearance(config);
                            videoPath.setTooltip(new javafx.scene.control.Tooltip("FFmpeg 解码"));
                        } catch (Exception ex) {
                            videoPath.setTooltip(new javafx.scene.control.Tooltip(
                                    "应用失败：" + ex.getMessage()));
                        }
                    });
                } catch (Exception ex) {
                    javafx.application.Platform.runLater(() -> {
                        downloading[0] = false;
                        codecProgress.setVisible(false);
                        codecProgress.setManaged(false);
                        codecButton.setDisable(false);
                        codecButton.setText("下载解码器");
                        videoPath.setTooltip(new javafx.scene.control.Tooltip(
                                "下载失败：" + ex.getMessage()));
                    });
                }
            }, "codec-download");
            t.setDaemon(true);
            t.start();
        });
        if (System.getProperty("acl.selftest.codec") != null) {
            javafx.application.Platform.runLater(() -> codecButton.fire());
        }
        HBox videoActions = new HBox(8, videoPath, codecProgress, codecButton, pickVideo,
                clearVideo);
        videoActions.setAlignment(Pos.CENTER_RIGHT);
        VideoWallpaper.setErrorListener(type ->
                videoPath.setText("无法播放（" + type + "），请换 H.264 编码的 MP4"));
        javafx.scene.control.Slider videoOpacity = new javafx.scene.control.Slider(0, 100,
                config.getVideoOpacity());
        videoOpacity.setPrefWidth(170);
        videoOpacity.setBlockIncrement(5);
        Label videoOpacityValue = new Label(config.getVideoOpacity() + "%");
        videoOpacityValue.getStyleClass().add("hint");
        videoOpacity.valueProperty().addListener((o, a, b) -> {
            int v = (int) Math.round(b.doubleValue());
            videoOpacityValue.setText(v + "%");
            config.setVideoOpacity(v);
            VideoWallpaper.setOpacity(v);
        });
        videoOpacity.valueChangingProperty().addListener((o, was, changing) -> {
            if (!changing) {
                saveLook();
            }
        });
        HBox videoOpacityBox = new HBox(10, videoOpacity, videoOpacityValue);
        videoOpacityBox.setAlignment(Pos.CENTER_RIGHT);

        pickVideo.setOnAction(e -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("选择动态壁纸视频");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                    "视频（H.264 MP4）", "*.mp4", "*.m4v"));
            var file = chooser.showOpenDialog(getScene().getWindow());
            if (file != null) {
                config.setBackgroundVideo(file.getAbsolutePath());
                videoPath.setText(file.getName());
                ThemeManager.applyAppearance(config);
                saveLook();
            }
        });
        clearVideo.setOnAction(e -> {
            config.setBackgroundVideo("");
            videoPath.setText("未设置");
            ThemeManager.applyAppearance(config);
            saveLook();
        });
        pickBg.setOnAction(e -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("选择背景图片");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                    "图片", "*.png", "*.jpg", "*.jpeg", "*.gif"));
            var file = chooser.showOpenDialog(getScene().getWindow());
            if (file != null) {
                config.setBackgroundImage(file.getAbsolutePath());
                ThemeManager.applyAppearance(config);
                bgPath.setText(file.getName());
                saveLook();
            }
        });
        clearBg.setOnAction(e -> {
            config.setBackgroundImage("");
            ThemeManager.applyAppearance(config);
            bgPath.setText("内置背景");
            saveLook();
        });

        Slider opacitySlider = new Slider(30, 100, 100);
        opacitySlider.setPrefWidth(180);
        Label opacityValue = new Label("100%");
        opacityValue.getStyleClass().add("hint");
        opacitySlider.valueProperty().addListener((obs, o, n) -> {
            opacityValue.setText(Math.round(n.doubleValue()) + "%");
            config.setWindowOpacity((int) Math.round(n.doubleValue()));
            // 拖动中只改窗口不透明度（便宜），松手再统一落盘
            if (ThemeManager.stage() != null) {
                ThemeManager.stage().setOpacity(Math.max(0.3,
                        Math.min(1.0, config.getWindowOpacity() / 100.0)));
            }
        });
        opacitySlider.valueChangingProperty().addListener((obs, was, changing) -> {
            if (!changing) {
                ThemeManager.applyAppearance(config);
                saveLook();
            }
        });
        HBox opacityBox = new HBox(8, opacitySlider, opacityValue);
        opacityBox.setAlignment(Pos.CENTER_RIGHT);

        ToggleSwitch titleBarTrans = new ToggleSwitch(config.isTitleBarTransparent());
        
        titleBarTrans.setOnToggle(() -> {
            config.setTitleBarTransparent(titleBarTrans.isSelected());
            saveLook();
        });
        ToggleSwitch windowTrans = new ToggleSwitch(config.isWindowTransparent());
        
        windowTrans.setOnToggle(() -> {
            config.setWindowTransparent(windowTrans.isSelected());
            saveLook();
        });

        javafx.scene.control.Slider bgOpacity = new javafx.scene.control.Slider(0, 100,
                config.getBackgroundOpacity());
        bgOpacity.setPrefWidth(170);
        bgOpacity.setBlockIncrement(5);
        Label bgOpacityValue = new Label(config.getBackgroundOpacity() + "%");
        bgOpacityValue.getStyleClass().add("hint");
        bgOpacity.valueProperty().addListener((o, a, b) -> {
            int v = (int) Math.round(b.doubleValue());
            bgOpacityValue.setText(v + "%");
            config.setBackgroundOpacity(v);
            ThemeManager.applyBackground(config);
        });
        bgOpacity.valueChangingProperty().addListener((o, was, changing) -> {
            if (!changing) {
                config.setBackgroundOpacity((int) Math.round(bgOpacity.getValue()));
                ThemeManager.applyBackground(config);
                saveLook();
            }
        });
        HBox bgOpacityBox = new HBox(10, bgOpacity, bgOpacityValue);
        bgOpacityBox.setAlignment(Pos.CENTER_RIGHT);

        Label lookTitle = new Label("外观");
        lookTitle.getStyleClass().add("section-title");
        VBox lookCard = card(lookTitle,
                row("背景图片", "选择本地图片作为启动器背景", bgActions),
                row("动态壁纸", "选择本地视频（H.264 MP4）循环播放", videoActions),
                row("视频不透明度", "只影响动态壁纸，静态背景图另有滑块", videoOpacityBox),
                row("背景不透明度", "只影响背景图，窗口与卡片不受影响", bgOpacityBox),
                row("不透明度", "调整整个启动器窗口的透明度", opacityBox),
                row("标题栏透明", "窗口标题区域透明（重启生效）", titleBarTrans),
                row("窗口透明", "窗口背景完全透明，仅保留内容", windowTrans));

        // 背景加载
        ToggleSwitch cacheNet = new ToggleSwitch(config.isCacheNetworkImages());
        
        cacheNet.setOnToggle(() -> {
            config.setCacheNetworkImages(cacheNet.isSelected());
            saveLook();
        });
        ComboBox<String> fallbackBox = new ComboBox<>();
        fallbackBox.getItems().setAll("内置背景", "纯色");
        fallbackBox.setPrefWidth(170);
        fallbackBox.setOnAction(e -> {
            config.setFallbackBackground(fallbackBox.getSelectionModel().getSelectedIndex() == 1
                    ? "color" : "builtin");
            saveLook();
        });
        ComboBox<String> loadModeBox = new ComboBox<>();
        loadModeBox.getItems().setAll("等待背景加载完成", "异步加载");
        loadModeBox.setPrefWidth(170);
        loadModeBox.setOnAction(e -> {
            config.setBackgroundLoadMode(loadModeBox.getSelectionModel().getSelectedIndex() == 1
                    ? "async" : "wait");
            saveLook();
        });
        Label loadTitle = new Label("背景加载");
        loadTitle.getStyleClass().add("section-title");
        VBox loadCard = card(loadTitle,
                row("缓存网络图片", "把在线图片缓存到本地，二次启动更快", cacheNet),
                row("备用背景", "图片加载失败时的兜底样式", fallbackBox),
                row("背景加载方式", "等待加载完成再显示，或先显示再替换", loadModeBox));

        // 动效与字体
        ToggleSwitch reduce = new ToggleSwitch(config.isReduceMotion());
        
        reduce.setOnToggle(() -> {
            config.setReduceMotion(reduce.isSelected());
            CardAnimator.setReducedMotion(reduce.isSelected());
            saveLook();
        });
        ComboBox<String> launcherFont = fontBox();
        launcherFont.setOnAction(e -> {
            String value = launcherFont.getValue();
            config.setLauncherFont(value == null || value.equals(FONT_DEFAULT) ? "" : value);
            ThemeManager.applyAppearance(config);
            saveLook();
        });
        ComboBox<String> logFont = fontBox();
        logFont.setOnAction(e -> {
            String value = logFont.getValue();
            config.setLogFont(value == null || value.equals(FONT_DEFAULT) ? "" : value);
            saveLook();
        });
        ComboBox<String> aaBox = new ComboBox<>();
        aaBox.getItems().setAll("自动", "开启", "关闭");
        aaBox.setPrefWidth(170);
        aaBox.getSelectionModel().select(switch (config.getFontAntiAliasing()) {
            case "on" -> 1;
            case "off" -> 2;
            default -> 0;
        });
        aaBox.setOnAction(e -> {
            config.setFontAntiAliasing(switch (aaBox.getSelectionModel().getSelectedIndex()) {
                case 1 -> "on";
                case 2 -> "off";
                default -> "auto";
            });
            saveLook();
        });
        Label fontTitle = new Label("动效与字体");
        fontTitle.getStyleClass().add("section-title");
        VBox fontCard = card(fontTitle,
                row("关闭动画", "关闭卡片入场与交互动画", reduce),
                row("启动器字体", "界面文字使用的字体", launcherFont),
                row("日志字体", "启动日志使用的字体", logFont),
                row("抗锯齿", "字体平滑方式（重启生效）", aaBox));

        // 载入当前值
        accentBox.getSelectionModel().select(config.isAccentFollowWallpaper() ? 0 : 1);
        boolean custom = !config.isAccentFollowWallpaper();
        swatches.setVisible(custom);
        swatches.setManaged(custom);
        colorModeBox.getSelectionModel().select("soft".equals(config.getColorMode()) ? 1 : 0);
        videoPath.setText(config.getBackgroundVideo() == null
                || config.getBackgroundVideo().isBlank() ? "未设置"
                : java.nio.file.Path.of(config.getBackgroundVideo()).getFileName().toString());
        bgPath.setText(config.getBackgroundImage() == null || config.getBackgroundImage().isBlank()
                ? "内置背景" : java.nio.file.Path.of(config.getBackgroundImage())
                        .getFileName().toString());
        opacitySlider.setValue(config.getWindowOpacity());
        opacityValue.setText(config.getWindowOpacity() + "%");
        fallbackBox.getSelectionModel().select(
                "color".equals(config.getFallbackBackground()) ? 1 : 0);
        loadModeBox.getSelectionModel().select(
                "async".equals(config.getBackgroundLoadMode()) ? 1 : 0);
        launcherFont.setValue(config.getLauncherFont() == null || config.getLauncherFont().isBlank()
                ? FONT_DEFAULT : config.getLauncherFont());
        logFont.setValue(config.getLogFont() == null || config.getLogFont().isBlank()
                ? FONT_DEFAULT : config.getLogFont());
        aaBox.getSelectionModel().select(switch (config.getFontAntiAliasing()) {
            case "on" -> 1;
            case "off" -> 2;
            default -> 0;
        });

        return new VBox(12, themeCard, lookCard, loadCard, fontCard);
    }

    private static final String FONT_DEFAULT = "默认（系统字体）";

    private ComboBox<String> fontBox() {
        ComboBox<String> box = new ComboBox<>();
        box.getItems().add(FONT_DEFAULT);
        box.getItems().addAll(javafx.scene.text.Font.getFamilies());
        box.setPrefWidth(190);
        return box;
    }

    /** 一行设置：左侧标题 + 说明，右侧控件 */
    private HBox row(String title, String desc, javafx.scene.Node control) {
        Label name = new Label(title);
        name.getStyleClass().add("setting-row-title");
        VBox text = new VBox(2, name);
        if (desc != null && !desc.isBlank()) {
            Label sub = new Label(desc);
            sub.getStyleClass().add("setting-row-desc");
            text.getChildren().add(sub);
        }
        text.setMinWidth(0);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox row = new HBox(12, text, spacer, control);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("setting-row");
        return row;
    }

    /** 把一组行包进白卡 */
    private VBox card(javafx.scene.Node... nodes) {
        VBox card = new VBox(10, nodes);
        card.getStyleClass().add("panel-card");
        return new VBox(12, UiUtils.wrapWithShadow(card, 16));
    }

    private void saveLook() {
        configManager.save(config);
        ThemeManager.applyAppearance(config);
    }

    /** 供截图/引导等场景程序化切页 */
    private Runnable[] tabSwitchers;
    private HBox tabsBar;
    private Label pageTitle;

    /** 只保留主题设置：隐藏标题与标签栏（供新的 HMCL 风格设置页嵌入） */
    public void showThemeOnly() {
        showTab(1);
        // 直接按子节点顺序隐藏：第 0 个是页面标题，第 1 个是标签栏滑块
        var kids = getChildren();
        for (int i = 0; i < Math.min(2, kids.size()); i++) {
            kids.get(i).setVisible(false);
            kids.get(i).setManaged(false);
        }
        setPadding(new Insets(0));
    }

    public void showTab(int index) {
        if (tabSwitchers != null && index >= 0 && index < tabSwitchers.length
                && tabSwitchers[index] != null) {
            tabSwitchers[index].run();
        }
    }

    private void loadCurrent() {
        List<JavaDetector.JavaInfo> javas = JavaDetector.detectAll();
        javaBox.getItems().addAll(javas);
        JavaDetector.JavaInfo current = null;
        if (config.getJavaPath() != null && !config.getJavaPath().isBlank()) {
            for (JavaDetector.JavaInfo j : javas) {
                if (j.path().equalsIgnoreCase(config.getJavaPath())) {
                    current = j;
                    break;
                }
            }
        }
        if (current == null) {
            current = JavaDetector.recommend();
        }
        javaBox.setValue(current);

        autoMemoryCheck.setSelected(config.isAutoMemory());
        // 配置里存的是 MiB，滑块用占物理内存的比例表示
        memorySlider.setValue(Math.max(0, Math.min(1,
                config.getMaxMemory() / (double) Math.max(1, totalMemoryMb()))));
        memoryValue.setText(formatBytes(config.isAutoMemory()
                ? recommendedMemoryMb() : config.getMaxMemory()));
        jvmArgsArea.setText(config.getJvmArgs());
        widthField.setText(String.valueOf(config.getWindowWidth()));
        heightField.setText(String.valueOf(config.getWindowHeight()));
        fullscreenCheck.setSelected(config.isFullscreen());
        int langIndex = 0;
        for (int i = 0; i < LANG_CODES.length; i++) {
            if (LANG_CODES[i].equals(config.getGameLanguage())) {
                langIndex = i;
                break;
            }
        }
        languageBox.getSelectionModel().select(langIndex);
    }

    private void pickJava() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("选择 java.exe");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Java 可执行文件", "java.exe", "javaw.exe"));
        File file = chooser.showOpenDialog(getScene() == null ? null : getScene().getWindow());
        if (file != null) {
            // 1.3 实跑校验：识别 64 位 / JDK / 主版本（带超时，结果缓存）
            JavaDetector.JavaInfo info = JavaDetector.verify(file.getAbsolutePath());
            if (info == null) {
                log.appendLine("所选文件不是有效的 java 可执行文件");
                return;
            }
            javaBox.getItems().add(0, info);
            javaBox.setValue(javaBox.getItems().get(0));
        }
    }

    /** 刻度文案统一成 G（0.5G / 4G / 16G） */
    /** 物理内存总量（MiB） */
    private static int totalMemoryMb() {
        try {
            var bean = java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            if (bean instanceof com.sun.management.OperatingSystemMXBean os) {
                return (int) Math.max(1, os.getTotalMemorySize() / 1024 / 1024);
            }
        } catch (Exception ignored) {
        }
        return 8192;
    }

    /** 滑块比例 → MiB */
    private static int percentToMemoryMb(double percent) {
        return (int) Math.max(0, Math.min(1, percent) * totalMemoryMb());
    }

    /** 自动分配推荐值：完全对齐 HMCL 的 GameSettings.SUGGESTED_MEMORY */
    private static int recommendedMemoryMb() {
        double total = totalMemoryMb();
        return total >= 32768
                ? 8192
                : Math.max((int) (Math.round(total / 4.0 / 128.0) * 128), 256);
    }

    /** MiB → 展示文案 */
    private static String formatBytes(int megabytes) {
        return String.format("%.1f GB", megabytes / 1024.0);
    }

    private static String gbLabel(double megabytes) {
        return Math.round(megabytes / 1024.0) + "G";
    }

    private void save() {
        JavaDetector.JavaInfo java = javaBox.getValue();
        config.setJavaPath(java == null ? "" : java.path());
        boolean auto = autoMemoryCheck.isSelected();
        config.setAutoMemory(auto);
        int selectedLang = languageBox.getSelectionModel().getSelectedIndex();
        config.setGameLanguage(LANG_CODES[Math.max(0, Math.min(LANG_CODES.length - 1, selectedLang))]);
        config.setMaxMemory(auto
                ? recommendedMemoryMb()
                : percentToMemoryMb(memorySlider.getValue()));
        // 自动模式下初始内存取最大值的一半，避免 -Xms 与 -Xmx 差距过大
        config.setMinMemory(auto
                ? Math.max(1024, config.getMaxMemory() / 2)
                : Math.min(1024, config.getMaxMemory()));
        config.setJvmArgs(jvmArgsArea.getText());
        try {
            config.setWindowWidth(Integer.parseInt(widthField.getText().trim()));
        } catch (NumberFormatException ignored) {
        }
        try {
            config.setWindowHeight(Integer.parseInt(heightField.getText().trim()));
        } catch (NumberFormatException ignored) {
        }
        config.setFullscreen(fullscreenCheck.isSelected());
        configManager.save(config);
        saveStatus.setText("已保存：" + (java == null ? "自动检测" : "Java " + java.majorVersion())
                + " / 内存 " + config.getMaxMemory() + " MB / 窗口 "
                + config.getWindowWidth() + "x" + config.getWindowHeight());
        log.appendLine("设置已保存");
    }
}
