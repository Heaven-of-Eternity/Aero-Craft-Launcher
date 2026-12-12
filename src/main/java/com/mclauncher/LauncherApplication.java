package com.mclauncher;

import com.mclauncher.ui.Animator;
import com.mclauncher.config.ConfigManager;
import com.mclauncher.ui.MainView;
import com.mclauncher.ui.ThemeManager;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

/**
 * 程序入口：JavaFX Application。
 */
public class LauncherApplication extends Application {

    /** JavaFX HostServices：打开浏览器优先走它，比 AWT Desktop 更可靠 */
    public static volatile javafx.application.HostServices hostServices;

    @Override
    public void start(Stage stage) {
        try {
            if (Boolean.getBoolean("acl.selftest.startFail")) {
                throw new RuntimeException("selftest start failure");
            }
            startImpl(stage);
        } catch (Throwable error) {
            java.nio.file.Path crash = CrashReporter.write(error);
            com.mclauncher.AuditLog.write("crash", "startup failed: " + error);
            if (error instanceof Error) {
                // OOM/StackOverflow 等：不再分配 UI，留档后直接退出
                System.err.println("启动失败（Error）：" + error);
                System.err.println("崩溃记录：" + crash);
                javafx.application.Platform.exit();
                return;
            }
            showStartupFailure(stage, error, crash);
        }
    }

    /** 启动失败时的最小可用面板：错误摘要 + 导出诊断包，不让用户只看到白屏 */
    private void showStartupFailure(Stage original, Throwable error, java.nio.file.Path crashFile) {
        try {
            buildFailureScene(original, error, crashFile);
        } catch (Throwable uiFailure) {
            System.err.println("启动失败面板也无法显示：" + uiFailure);
            System.err.println("崩溃记录：" + crashFile);
            javafx.application.Platform.exit();
        }
    }

    private void buildFailureScene(Stage original, Throwable error, java.nio.file.Path crashFile) {
        // 原窗口可能是 TRANSPARENT 无边框样式，失败面板另开一个正常窗口
        javafx.stage.Stage stage = new javafx.stage.Stage();
        com.mclauncher.ui.WindowIcons.apply(stage);
        applyTaskbarIcon();
        stage.setTitle(AppInfo.title() + "（启动失败）");
        javafx.scene.control.Label title = new javafx.scene.control.Label("启动器启动失败");
        title.setStyle("-fx-font-size: 18px; -fx-font-weight: bold;");
        javafx.scene.control.Label detail = new javafx.scene.control.Label(
                String.valueOf(error) + "\n\n已保存崩溃记录：" + crashFile);
        detail.setWrapText(true);
        detail.setMaxWidth(560);
        javafx.scene.control.Button export = new javafx.scene.control.Button("导出诊断包");
        export.setOnAction(e -> {
            javafx.stage.FileChooser chooser = new javafx.stage.FileChooser();
            chooser.setTitle("导出诊断包");
            chooser.setInitialFileName("ACL-diagnostics-"
                    + java.time.LocalDateTime.now().format(
                    java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".zip");
            java.io.File file = chooser.showSaveDialog(stage);
            if (file != null) {
                try {
                    java.nio.file.Path gameDir = null;
                    try {
                        gameDir = java.nio.file.Path.of(
                                new com.mclauncher.config.ConfigManager().load().getGameDir());
                    } catch (Exception ignored) {
                        // 读不到配置只是少一层实例日志，失败面板本身不能因此崩掉
                    }
                    com.mclauncher.AuditLog.exportBundle(file.toPath(), gameDir);
                    detail.setText("诊断包已导出：" + file);
                } catch (Exception ex) {
                    detail.setText("导出失败：" + ex.getMessage());
                }
            }
        });
        javafx.scene.control.Button quit = new javafx.scene.control.Button("退出");
        quit.setOnAction(e -> javafx.application.Platform.exit());
        javafx.scene.layout.HBox actions = new javafx.scene.layout.HBox(10, export, quit);
        javafx.scene.layout.VBox root = new javafx.scene.layout.VBox(14, title, detail, actions);
        root.setPadding(new javafx.geometry.Insets(24));
        root.setAlignment(javafx.geometry.Pos.TOP_LEFT);
        javafx.scene.Scene scene = new javafx.scene.Scene(root, 640, 320);
        stage.setScene(scene);
        stage.show();
        com.mclauncher.ui.TaskbarButton.ensure(stage);
        if (original != null && original.isShowing()) {
            original.hide();
        }
    }

    /** AWT 任务栏图标：部分 Windows 组合下任务栏只认这里，不认 stage.getIcons() */
    private static void applyTaskbarIcon() {
        try {
            if (!java.awt.Taskbar.isTaskbarSupported()) {
                return;
            }
            // Windows 不支持 ICON_IMAGE，直接跳过，避免每次启动写一条失败日志
            if (!java.awt.Taskbar.getTaskbar().isSupported(
                    java.awt.Taskbar.Feature.ICON_IMAGE)) {
                return;
            }
            var url = LauncherApplication.class.getResource("/images/icon.png");
            if (url == null) {
                return;
            }
            java.awt.Image image = javax.imageio.ImageIO.read(url);
            if (image != null) {
                java.awt.Taskbar.getTaskbar().setIconImage(image);
            }
        } catch (Throwable taskbarFailed) {
            com.mclauncher.AuditLog.write("ui", "taskbar icon failed: " + taskbarFailed);
        }
    }

    private void startImpl(Stage stage) {
        CrashReporter.install();
        hostServices = getHostServices();
        // 单实例锁：第二个启动器直接退出，避免同时写配置
        if (getParameters().getRaw().contains("--multi")) {
            System.setProperty("acl.multi", "true");
        }
        boolean multi = true;
        try {
            multi = new com.mclauncher.config.ConfigManager().load().isAllowMultiInstance();
        } catch (Exception ignored) {
        }
        if (multi) {
            System.setProperty("acl.multi", "true");
        }
        if (!SingleInstance.acquire()) {
            String pid = SingleInstance.runningPid();
            javafx.scene.control.Alert alert = new javafx.scene.control.Alert(
                    javafx.scene.control.Alert.AlertType.WARNING);
            alert.setTitle(AppInfo.title());
            alert.setHeaderText("启动器已在运行");
            alert.setContentText("已有一个实例正在运行"
                    + (pid.isBlank() ? "" : "（PID " + pid + "）")
                    + "，请勿重复启动，否则可能覆盖配置。\n\n如果确认已关闭，"
                    + "请删除 ACL-data\\launcher.lock 后重试，"
                    + "或使用 --multi 参数强制多开。");
            alert.showAndWait();
            javafx.application.Platform.exit();
            return;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(SingleInstance::release, "lock-release"));
        // 旧名称数据目录安全迁移（仅首次执行；无旧目录/已迁移则空跑，失败回退旧目录不丢数据）
        DataMigrator.migrateIfNeeded();
        MainView mainView = new MainView();
        // 外层 StackPane：让弹窗遮罩能真正铺满整个窗口（BorderPane 只认自己的五个区域）
        javafx.scene.layout.StackPane sceneRoot = new javafx.scene.layout.StackPane(mainView.getRoot());
        // 全局浮层（抽屉/遮罩）挂在场景根上，可覆盖左侧导航
        com.mclauncher.ui.GlobalOverlay.install(sceneRoot);
        // 配置保存失败必须让用户看见（打包后跑 javaw，stderr 不可见）
        com.mclauncher.config.ConfigManager.setFailureReporter(
                message -> com.mclauncher.ui.Toast.show(sceneRoot, message));
        Scene scene = new Scene(sceneRoot, 1020, 680);
        // 透明 Scene：Stage 透明后窗口底色由根节点渐变背景负责，四角交给 Clip 裁出圆弧
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                LauncherApplication.class.getResource("/styles/theme.css").toExternalForm());
        // 挂载主题根节点：ThemeManager.setAccent(...) 即可动态更换整站主色
        ThemeManager.attach(mainView.getRoot());

        // 窗口透明无边框：消除系统直角标题栏，配合根节点圆角背景 + Clip 呈现统一大圆弧
        stage.initStyle(StageStyle.TRANSPARENT);
        stage.setTitle(AppInfo.title());
        // 应用图标：主用 256，另附 64/32 供任务栏与标题栏缩放
        com.mclauncher.ui.WindowIcons.apply(stage);
        applyTaskbarIcon();
        stage.setMinWidth(900);
        stage.setMinHeight(600);

        // 根节点圆角裁剪：arc 32 对应 CSS 的 16px 半径（窗口四角圆弧）
        Rectangle clip = new Rectangle();
        clip.setArcWidth(40);
        clip.setArcHeight(40);
        clip.widthProperty().bind(sceneRoot.widthProperty());
        clip.heightProperty().bind(sceneRoot.heightProperty());
        sceneRoot.setClip(clip);

        // 防御：任何外部工具/旧会话把窗口设成 TOPMOST 时，启动即复位
        stage.setAlwaysOnTop(false);
        stage.setScene(scene);
        stage.show();
        com.mclauncher.ui.TaskbarButton.ensure(stage);
        // 关闭窗口必须真正退出：托盘/AWT/下载线程会拖住进程，导致锁不释放、旧进程一直占着
        stage.setOnCloseRequest(e -> {
            // 看门狗：无论清理逻辑是否卡住，1.5 秒后强制结束进程
            Thread killer = new Thread(() -> {
                try {
                    Thread.sleep(1500);
                } catch (InterruptedException ignored) {
                }
                Runtime.getRuntime().halt(0);
            }, "acl-exit-watchdog");
            killer.setDaemon(true);
            killer.start();
            try {
                com.mclauncher.ui.Notifier.shutdown();
            } catch (Exception ignored) {
            }
            try {
                com.mclauncher.SingleInstance.release();
            } catch (Exception ignored) {
            }
            javafx.application.Platform.exit();
            Runtime.getRuntime().halt(0);
        });
        // 兜底：窗口无论以何种方式隐藏/关闭，都强制结束进程（避免任务管理器残留）
        stage.setOnHidden(e -> {
            com.mclauncher.AuditLog.write("ui", "main window hidden -> halt");
            Runtime.getRuntime().halt(0);
        });

        // 外部启动脚本：-Dacl.quickplay.instance / -Dacl.quickplay.world
        String autoInstance = System.getProperty("acl.autolaunch.instance");
        if (autoInstance != null && !autoInstance.isBlank()) {
            javafx.application.Platform.runLater(() -> mainView.launchInstance(autoInstance));
        }
        String qpInstance = System.getProperty("acl.quickplay.instance");
        String qpWorld = System.getProperty("acl.quickplay.world");
        if (qpInstance != null && !qpInstance.isBlank()) {
            javafx.application.Platform.runLater(() ->
                    mainView.launchInstanceWithQuickPlay(qpInstance, qpWorld));
        }
        String wiz = System.getProperty("acl.selftest.exportwizard");
        if (wiz != null && !wiz.isBlank()) {
            javafx.application.Platform.runLater(() -> {
                var cfg = new com.mclauncher.config.ConfigManager().load();
                var dir = java.nio.file.Path.of(cfg.getGameDir())
                        .resolve("versions").resolve(wiz);
                com.mclauncher.ui.ModpackExportWizard.open(stage, dir, wiz);
            });
        }
        warmAvatars();
        // 外观设置：窗口不透明度 / 字体等（必须在 show 之后，否则被窗口初始化覆盖）
        ThemeManager.attachStage(stage);
        var startupConfig = new ConfigManager().load();
        com.mclauncher.AuditLog.setLevel(startupConfig.getLogLevel());
        com.mclauncher.AuditLog.cleanupOld();
        com.mclauncher.AuditLog.scrubExisting();
        if (startupConfig.isHighPerformanceGpu()) {
            String jp = startupConfig.getJavaPath();
            if (jp == null || jp.isBlank()) {
                var best = com.mclauncher.core.JavaDetector.recommend();
                jp = best == null ? "" : best.path();
            }
            com.mclauncher.core.GpuPreference.apply(jp, true);
        }
        // 网络线路：在第一次 DNS 解析前设置（Fastly 的 IPv4 节点在部分地区被限速）
        String networkMode = startupConfig.getNetworkMode();
        if ("ipv4".equals(networkMode)) {
            System.setProperty("java.net.preferIPv6Addresses", "false");
            System.setProperty("java.net.preferIPv4Stack", "true");
        } else if (!"auto".equals(networkMode)) {
            System.setProperty("java.net.preferIPv6Addresses", "true");
            System.setProperty("java.net.preferIPv4Stack", "false");
        }
        ThemeManager.applyAppearance(startupConfig);
        com.mclauncher.download.DownloadCenter.setDownloadLimitKbps(
                startupConfig.getDownloadLimitKbps());
        com.mclauncher.download.DownloadCenter.setPreferOfficial(
                !"mirror".equals(startupConfig.getDownloadSource()));
        com.mclauncher.download.DownloadCenter.setDownloadThreads(
                startupConfig.getDownloadThreads());
        com.mclauncher.update.Updater.setMirrorBase(startupConfig.getUpdateMirror());
        // 场景根节点在 show 之后才稳定，再补一次确保 theme-dark 类落到真正的根上
        javafx.application.Platform.runLater(() -> ThemeManager.applyAppearance(startupConfig));
        javafx.application.Platform.runLater(() ->
                javafx.application.Platform.runLater(() -> ThemeManager.applyAppearance(startupConfig)));
        // 微软登录 client_id：设置里填了就用用户的，没填走内置（仅设备码）
        com.mclauncher.auth.MicrosoftAuthenticator.setConfiguredClientId(
                startupConfig.getMicrosoftClientId());
        com.mclauncher.auth.SkinHeadUtil.setAvatarApiBase(startupConfig.getAvatarApiBase());
        // 自动更新：仅在配置了 update.json 地址时启用（GitHub Pages + Releases）
        var updateCfg = new ConfigManager().load();
        if (updateCfg.isCheckUpdateOnStart()
                && updateCfg.getUpdateUrl() != null && !updateCfg.getUpdateUrl().isBlank()) {
            Thread updater = new Thread(() -> {
                try {
                    var info = com.mclauncher.update.Updater.check(updateCfg.getUpdateUrl(), updateCfg.getUpdateChannel());
                    if (info != null && !info.version().equals(updateCfg.getIgnoredUpdateVersion())) {
                        Platform.runLater(() -> showUpdateToast(sceneRoot, info, updateCfg));
                    }
                } catch (Exception ex) {
                    com.mclauncher.AuditLog.write("update", "check failed: " + ex.getMessage());
                    Platform.runLater(() -> com.mclauncher.ui.Toast.show(sceneRoot,
                            "更新检查失败：" + ex.getMessage()));
                }
            }, "update-checker");
            updater.setDaemon(true);
            updater.start();
        }
        // 截图模式：-Dacl.shoot=<目录> 时自动逐页截图后退出
        String shootDir = System.getProperty("acl.shoot");
        if (shootDir != null && !shootDir.isBlank()) {
            javafx.animation.PauseTransition delay =
                    new javafx.animation.PauseTransition(javafx.util.Duration.seconds(3));
            delay.setOnFinished(e -> {
                try {
                    mainView.shootAllPages(java.nio.file.Path.of(shootDir));
                } catch (Exception ex) {
                    javafx.application.Platform.exit();
                }
            });
            delay.play();
        }

        // 后台性能：失焦/最小化时全局暂停动画（Timeline/AnimationTimer/循环加载动画），恢复时续播
        stage.focusedProperty().addListener((obs, was, is) -> {
            if (is) {
                Animator.resumeAll();
            } else {
                Animator.pauseAll();
            }
        });
        stage.iconifiedProperty().addListener((obs, was, is) -> {
            if (is) {
                Animator.pauseAll();
            } else {
                Animator.resumeAll();
            }
        });
    }

    public static void main(String[] args) {
        var cli = com.mclauncher.CliArgs.parse(args);
        if (cli.showVersion) {
            System.out.println("ACL " + com.mclauncher.AppInfo.VERSION);
            return;
        }
        if (cli.showHelp) {
            System.out.println("ACL " + com.mclauncher.AppInfo.VERSION);
            System.out.println("用法: java -jar ACL.jar [--launch <实例id>] [--version] [--help]");
            return;
        }
        if (cli.launchId != null && !cli.launchId.isBlank()) {
            com.mclauncher.ui.MainView.setPendingLaunch(cli.launchId);
        }
        // 便携模式：数据目录跟随启动器所在位置（HMCL 同款行为）
        com.mclauncher.AppHome.init();
        // 更新落地后的自举切换：必须在加载界面/其它类之前
        if (com.mclauncher.Bootstrap.switchToPendingJar()) {
            System.exit(0);
            return;
        }
        try {
            String gd = new com.mclauncher.config.ConfigManager().load().getGameDir();
            com.mclauncher.AppHome.snapshotVersions(gd);
            com.mclauncher.VersionWatcher.start(gd);
        } catch (Exception ignored) {
        }
        // 上次下载好的更新在这里落地（必须在加载任何界面/类之前完成）
        com.mclauncher.update.Updater.applyPending();
        applyFontAntiAliasing();
        launch(args);
    }

    /**
     * 「抗锯齿」设置：JavaFX 的字体平滑只能在工具包初始化前用系统属性控制。
     * 开启 = 次像素（LCD）抗锯齿，关闭 = 灰度抗锯齿；自动则跟随系统。
     */
    private static void applyFontAntiAliasing() {
        try {
            String mode = new ConfigManager().load().getFontAntiAliasing();
            // 默认（含 auto/未配置）开启次像素抗锯齿；只有显式「关闭」才关掉
            if ("off".equals(mode)) {
                System.setProperty("prism.lcdtext", "false");
            } else {
                System.setProperty("prism.lcdtext", "true");
            }
            try {
                java.nio.file.Files.writeString(
                        com.mclauncher.CachePaths.root().resolve("font-aa.log"),
                        "config=" + mode + " lcdtext="
                                + System.getProperty("prism.lcdtext", "unset"));
            } catch (Exception ignored) {
            }
        } catch (Exception ignored) {
        }

    }

    /** 启动后台预热关于页头像，打开关于页时直接读缓存 */
    private static void warmAvatars() {
        String[] users = {"baiqingxia", "bangbang93", "zkitefly", "burningtnt",
                "z0z0r4", "HMCL-dev", "Hex-Dragon"};
        Thread t = new Thread(() -> {
            for (String user : users) {
                String url = com.mclauncher.ui.GameOptionsPage.githubAvatar(user);
                java.nio.file.Path target = com.mclauncher.ui.GameOptionsPage.avatarCacheFile(url);
                if (java.nio.file.Files.isRegularFile(target)) {
                    continue;
                }
                try (java.io.InputStream in = java.net.URI.create(url).toURL()
                        .openConnection().getInputStream()) {
                    java.nio.file.Files.createDirectories(target.getParent());
                    java.nio.file.Files.copy(in, target,
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception ignored) {
                }
            }
        }, "avatar-warmup");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** 右上角浮出更新通知：立即更新 / 忽略此版本（忽略后同版本不再提示） */
    private static void showUpdateToast(javafx.scene.layout.StackPane sceneRoot,
                                        com.mclauncher.update.Updater.UpdateInfo info,
                                        com.mclauncher.config.LauncherConfig cfg) {
        com.mclauncher.ui.UpdateToast.show(sceneRoot, info.version(), info.notes(),
                () -> startUpdateDownload(sceneRoot, info),
                () -> {
                    cfg.setIgnoredUpdateVersion(info.version());
                    new ConfigManager().save(cfg);
                });
    }

    /** 立即更新：切到下载界面展示进度，完成后自动替换并重启 */
    private static void startUpdateDownload(javafx.scene.layout.StackPane sceneRoot,
                                            com.mclauncher.update.Updater.UpdateInfo info) {
        javafx.scene.layout.VBox card = new javafx.scene.layout.VBox(14);
        card.setId("aclUpdateProgress");
        card.getStyleClass().add("update-progress-card");
        card.setPadding(new javafx.geometry.Insets(22, 26, 20, 26));
        card.setMaxWidth(420);
        card.setMaxHeight(javafx.scene.layout.Region.USE_PREF_SIZE);

        javafx.scene.control.Label kicker = new javafx.scene.control.Label("正在下载更新");
        kicker.getStyleClass().add("update-progress-kicker");
        javafx.scene.control.Label version = new javafx.scene.control.Label(info.version());
        version.getStyleClass().add("update-progress-version");
        javafx.scene.control.Label percent = new javafx.scene.control.Label("0%");
        percent.getStyleClass().add("update-progress-percent");
        percent.setMinWidth(46);
        percent.setPrefWidth(46);
        percent.setAlignment(javafx.geometry.Pos.CENTER_RIGHT);

        javafx.scene.layout.Region bar = new javafx.scene.layout.Region();
        bar.getStyleClass().add("update-progress-bar");
        bar.setPrefWidth(1);
        bar.setPrefHeight(4);
        bar.setMaxWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        javafx.scene.layout.StackPane track = new javafx.scene.layout.StackPane(bar);
        track.getStyleClass().add("update-progress-track");
        track.setPrefHeight(6);
        track.setMinWidth(200);
        track.setMaxWidth(340);
        javafx.scene.layout.StackPane.setAlignment(bar, javafx.geometry.Pos.CENTER_LEFT);
        javafx.scene.layout.HBox.setHgrow(track, javafx.scene.layout.Priority.ALWAYS);

        javafx.scene.control.Label hint = new javafx.scene.control.Label("下载完成后会自动重启启动器");
        hint.getStyleClass().add("update-progress-hint");

        javafx.scene.layout.HBox head = new javafx.scene.layout.HBox(8, kicker, version);
        head.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        javafx.scene.layout.HBox meta = new javafx.scene.layout.HBox(10, track, percent);
        meta.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        card.getChildren().addAll(head, meta, hint);

        javafx.scene.layout.StackPane overlay = new javafx.scene.layout.StackPane(card);
        overlay.getStyleClass().add("update-progress-overlay");
        sceneRoot.getChildren().add(overlay);

        Thread worker = new Thread(() -> {
            try {
                java.nio.file.Path jar = com.mclauncher.update.Updater.download(info, value -> {
                    double v = value == null ? 0 : Math.max(0, Math.min(1, value));
                    javafx.application.Platform.runLater(() -> {
                        bar.setPrefWidth(Math.max(1, 340 * v));
                        percent.setText(Math.round(v * 100) + "%");
                        if (v >= 0.999) {
                            hint.setText("下载完成，正在重启…");
                        }
                    });
                });
                javafx.application.Platform.runLater(() -> {
                    try {
                        com.mclauncher.update.Updater.markPending(jar, info);
                        com.mclauncher.update.Updater.applyPending();
                        com.mclauncher.Restart.preferJar(
                                com.mclauncher.update.Updater.getLastApplied());
                        hint.setText("更新就绪，正在重启…");
                        Thread restart = new Thread(() -> {
                            try {
                                Thread.sleep(7000);
                            } catch (InterruptedException ignored) {
                            }
                            javafx.application.Platform.runLater(
                                    com.mclauncher.Restart::restart);
                        }, "update-restart");
                        restart.setDaemon(true);
                        restart.start();
                    } catch (Exception ex) {
                        hint.setText("更新失败：" + ex.getMessage());
                    }
                });
            } catch (Exception ex) {
                javafx.application.Platform.runLater(() -> hint.setText("下载失败：" + ex.getMessage()));
            }
        }, "update-downloader");
        worker.setDaemon(true);
        worker.start();
    }

    /** 发现新版本：询问是否更新，确认后下载并生成替换脚本 */
    private static void promptUpdate(javafx.stage.Stage stage,
                                     com.mclauncher.update.Updater.UpdateInfo info) {
        // 应用内样式弹窗：版本对比 + 更新说明，不再是系统 Alert
        boolean accepted = com.mclauncher.ui.UpdateDialog.ask(stage,
                com.mclauncher.AppInfo.VERSION, info.version(), info.notes(), info.force());
        if (!accepted) {
            return;
        }
        Thread worker = new Thread(() -> {
            try {
                java.nio.file.Path jar = com.mclauncher.update.Updater.download(info, x -> { });
                javafx.application.Platform.runLater(() -> {
                    try {
                        com.mclauncher.update.Updater.markPending(jar, info);
                        com.mclauncher.update.Updater.applyPending();
                        com.mclauncher.Restart.preferJar(
                                com.mclauncher.update.Updater.getLastApplied());
                        com.mclauncher.ui.Toast.show(
                                stage.getScene() == null ? null : stage.getScene().getRoot(),
                                "更新已就绪，正在重启…");
                        Thread restart = new Thread(() -> {
                            try {
                                Thread.sleep(7000);
                            } catch (InterruptedException ignored) {
                            }
                            javafx.application.Platform.runLater(
                                    com.mclauncher.Restart::restart);
                        }, "update-restart");
                        restart.setDaemon(true);
                        restart.start();
                    } catch (Exception ex) {
                        new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.ERROR,
                                "更新失败：" + ex.getMessage()).showAndWait();
                    }
                });
            } catch (Exception ex) {
                javafx.application.Platform.runLater(() ->
                        new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.ERROR,
                                "下载更新失败：" + ex.getMessage()).showAndWait());
            }
        }, "update-downloader");
        worker.setDaemon(true);
        worker.start();
    }
}
