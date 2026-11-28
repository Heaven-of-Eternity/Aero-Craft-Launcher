package com.mclauncher.ui;

import com.mclauncher.config.LauncherConfig;
import com.mclauncher.mod.ModManager;
import com.mclauncher.version.VersionInfo;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * 版本详情子页（4.6 元信息 + 3.5 Mod 管理）。
 * 展示所选版本的 Java 版本 / 隔离状态 / 内存（仅展示不优化），
 * 并列出 mods 目录中的 Mod，支持 .disabled 启停（不删除文件）。
 */
public class VersionDetailPage extends VBox {

    private final VersionInfo version;
    private final LauncherConfig config;
    private final LogConsole log;
    private final Runnable onBack;

    private final VBox metaBox = new VBox(6);
    private final VBox modList = new VBox(6);
    private final Label modStatus = new Label();

    public VersionDetailPage(VersionInfo version, LauncherConfig config,
                             LogConsole log, Runnable onBack) {
        this.version = version;
        this.config = config;
        this.log = log;
        this.onBack = onBack;
        getStyleClass().add("page");
        buildUi();
        refresh();
    }

    private void buildUi() {
        HBox top = new HBox(12);
        top.setAlignment(Pos.CENTER_LEFT);
        Text title = new Text("版本详情");
        title.getStyleClass().add("page-title");
        Label versionLabel = new Label(version.getId());
        versionLabel.getStyleClass().add("card-id");
        Button backBtn = new CardButton("← 返回");
        backBtn.setOnAction(e -> onBack.run());
        top.getChildren().addAll(backBtn, title, versionLabel);

        Label metaTitle = new Label("元信息");
        metaTitle.getStyleClass().add("section-title");
        metaBox.getStyleClass().addAll("meta-box", "panel-card");
        StackPane metaWrapper = UiUtils.wrapWithShadow(metaBox, 12);

        Label modTitle = new Label("Mod 管理");
        modTitle.getStyleClass().add("section-title");
        modStatus.getStyleClass().add("hint");

        ScrollPane modScroll = new ScrollPane(modList);
        modScroll.setFitToWidth(true);
        // 修复：显式设置列表高度，避免 ScrollPane 在页面栈中未获得有效布局高度导致整片空白
        modScroll.setPrefHeight(240);
        modScroll.setMinHeight(200);
        // Mod 列表区白卡：panel-card 提供白底圆角阴影，viewport 透明透出卡片底色
        modScroll.getStyleClass().addAll("panel-card", "mod-panel");
        StackPane modWrapper = UiUtils.wrapWithShadow(modScroll, 16);
        VBox.setVgrow(modWrapper, Priority.ALWAYS);
        modList.setFillWidth(true);

        getChildren().addAll(top, metaTitle, metaWrapper, modTitle, modStatus, modWrapper);
        setSpacing(0);
        setPadding(new Insets(24));
    }

    /** 刷新元信息与 Mod 列表 */
    public void refresh() {
        // 4.6 元信息：Java 版本 / 隔离状态 / 内存（仅展示，不优化）
        metaBox.getChildren().clear();
        addMeta("版本 ID", version.getId());
        addMeta("类型", version.getType());
        addMeta("Java 版本", version.getJavaVersion() == null || version.getJavaVersion().isBlank()
                ? "未知" : version.getJavaVersion());
        addMeta("继承自", version.getInheritsFrom() == null || version.getInheritsFrom().isBlank()
                ? "独立版本" : version.getInheritsFrom());
        addMeta("隔离状态", version.getInheritsFrom() == null || version.getInheritsFrom().isBlank()
                ? "版本隔离（mods/config 独立）" : "继承版本（mods/config 可能共享）");
        // 内存仅展示不优化
        addMeta("当前内存", config.getMaxMemory() + " MB（最小 " + config.getMinMemory() + " MB）");

        // 3.5 Mod 管理
        Path gameDir = Paths.get(config.getGameDir()).toAbsolutePath();
        Path modsDir = gameDir.resolve("mods");
        modList.getChildren().clear();
        modStatus.setText("正在读取 Mod 列表…");
        // 扫描 jar 元数据是磁盘+解压操作，放到后台线程，界面先出来
        Thread scanner = new Thread(() -> {
            List<ModManager.ModInfo> mods = ModManager.listMods(modsDir);
            javafx.application.Platform.runLater(() -> renderMods(mods, modsDir));
        }, "mod-scanner");
        scanner.setDaemon(true);
        scanner.start();
    }

    /** 后台扫描完成后渲染；每 12 个让出一帧，避免一次塞几十行卡住界面 */
    private void renderMods(List<ModManager.ModInfo> mods, Path modsDir) {
        modList.getChildren().clear();
        if (mods.isEmpty()) {
            modStatus.setText("mods 目录（" + modsDir + "）下暂无 Mod，或目录不存在。");
            return;
        }
        modStatus.setText("共 " + mods.size() + " 个 Mod（启用 "
                + mods.stream().filter(ModManager.ModInfo::enabled).count()
                + " / 禁用 " + mods.stream().filter(m -> !m.enabled()).count() + "）。启停只改后缀，删除为物理移除文件。");
        addModRows(mods, 0);
    }

    private void addModRows(List<ModManager.ModInfo> mods, int from) {
        int to = Math.min(mods.size(), from + 12);
        for (int i = from; i < to; i++) {
            modList.getChildren().add(buildModRow(mods.get(i)));
        }
        if (to < mods.size()) {
            javafx.application.Platform.runLater(() -> addModRows(mods, to));
        }
    }

    private void addMeta(String key, String value) {
        HBox row = new HBox(8);
        row.setAlignment(Pos.CENTER_LEFT);
        Label k = new Label(key);
        k.getStyleClass().add("field-label");
        k.setPrefWidth(90);
        Label v = new Label(value);
        v.getStyleClass().add("card-type");
        row.getChildren().addAll(k, v);
        metaBox.getChildren().add(row);
    }

    private Node buildModRow(ModManager.ModInfo mod) {
        ShadowPane card = new ShadowPane(new VBox());
        HBox row = new HBox(10);
        row.setAlignment(Pos.CENTER_LEFT);

        VBox info = new VBox(2);
        Label name = new Label(mod.name() + (mod.enabled() ? "" : "（已禁用）"));
        name.getStyleClass().add("card-id");
        Label detail = new Label(mod.fileName() + "  ·  " + mod.loader()
                + (mod.version() == null || mod.version().isBlank() ? "" : "  ·  v" + mod.version()));
        detail.getStyleClass().add("card-type");
        info.getChildren().addAll(name, detail);
        HBox.setHgrow(info, Priority.ALWAYS);

        Button toggleBtn = mod.enabled()
                ? new CardButton("禁用")
                : CardButton.success("启用");
        toggleBtn.setOnAction(e -> toggleMod(mod, toggleBtn));
        Button deleteBtn = new CardButton("删除", CardButton.Kind.DANGER);
        deleteBtn.setOnAction(e -> deleteMod(mod));
        row.getChildren().addAll(info, toggleBtn, deleteBtn);

        ((VBox) card.getContent().getChildren().get(1)).getChildren().add(row);
        return card;
    }

    private void deleteMod(ModManager.ModInfo mod) {
        ConfirmDialog.show(this, "删除 Mod：" + mod.name(),
                "将物理删除文件 " + mod.file().getFileName()
                        + "（含 .jar / .disabled 后缀）。此操作不可恢复。",
                "删除", true, () -> {
            try {
                ModManager.delete(mod);
                log.appendLine("Mod 已删除：" + mod.fileName() + "（文件已物理移除）");
                refresh();
            } catch (Exception ex) {
                log.appendLine("Mod 删除失败：" + ex.getMessage());
            }
        });
    }

    private void toggleMod(ModManager.ModInfo mod, Button btn) {
        try {
            boolean enabled = ModManager.toggle(mod);
            log.appendLine("Mod 已" + (enabled ? "启用" : "禁用") + "：" + mod.fileName()
                    + "（文件未删除）");
            refresh();
        } catch (Exception ex) {
            log.appendLine("Mod 启停失败：" + ex.getMessage());
        }
    }
}
