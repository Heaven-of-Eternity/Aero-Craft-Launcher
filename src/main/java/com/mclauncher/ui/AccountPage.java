package com.mclauncher.ui;

import com.mclauncher.auth.AuthResult;
import com.mclauncher.auth.MicrosoftAuthenticator;
import com.mclauncher.config.Account;
import com.mclauncher.auth.SkinHeadUtil;
import com.mclauncher.config.AccountManager;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.stage.FileChooser;

import java.io.File;

/**
 * 账号页：多账号（离线 + 微软正版）增删切换 + 持久化 + 微软 Device Code 登录。
 */
public class AccountPage extends VBox {

    private final AccountManager accountManager;
    private final LogConsole log;

    private final ListView<Account> accountList = new ListView<>();
    private final TextField nameField = new TextField();
    private final Runnable onAccountChanged;
    /** 备注（导航栏小字）与自定义头像入口 */
    private final TextField subtitleField = new TextField();
    private final Button subtitleBtn = new Button("保存备注");
    private final Button avatarBtn = new Button("选择头像");

    public AccountPage(AccountManager accountManager, LogConsole log, Runnable onAccountChanged) {
        this.accountManager = accountManager;
        this.log = log;
        this.onAccountChanged = onAccountChanged;
        getStyleClass().add("page");
        buildUi();
    }

    private void buildUi() {
        Text title = new Text("账号");
        title.getStyleClass().add("page-title");

        accountList.setCellFactory(c -> new ListCell<>() {
            @Override
            protected void updateItem(Account item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                boolean current = accountManager.getCurrent() != null
                        && item.getId().equals(accountManager.getCurrent().getId());

                // 每次 updateItem 都重新绑定：ListCell 会被复用，闭包必须指向当前 item
                final Account account = item;
                setOnMouseClicked(e -> {
                    if (insideButton(e.getTarget())) {
                        return;
                    }
                    switchTo(account);
                });

                HBox cachedRow = rowCache.get(item.getId());
                if (cachedRow != null) {
                    javafx.scene.shape.Circle dot = radioDots.get(item.getId());
                    if (dot != null) {
                        dot.setVisible(current);
                    }
                    setText(null);
                    setGraphic(cachedRow);
                    return;
                }

                // 单选圆点：当前账号中间填充
                javafx.scene.shape.Circle outer = new javafx.scene.shape.Circle(8);
                outer.getStyleClass().add("acct-radio-outer");
                javafx.scene.shape.Circle inner = new javafx.scene.shape.Circle(4);
                inner.getStyleClass().add("acct-radio-inner");
                inner.setVisible(current);
                StackPane radio = new StackPane(outer, inner);
                radio.getStyleClass().add("acct-radio");
                radioDots.put(item.getId(), inner);

                // 皮肤头像：32×32（整数倍放大，不模糊）
                ImageView head = new ImageView();
                head.setFitWidth(32);
                head.setFitHeight(32);
                head.setSmooth(false);
                head.getStyleClass().add("acct-head");
                Image cached = avatarCache.get(item.getId());
                if (cached != null) {
                    head.setImage(cached);
                } else {
                    loadHead(item, head);
                }

                Label name = new Label(item.getName());
                name.getStyleClass().add("acct-name");
                Label tag = new Label(item.typeLabel());
                tag.getStyleClass().add("acct-tag");
                VBox info = new VBox(1, name, tag);
                info.setAlignment(Pos.CENTER_LEFT);
                info.setMinWidth(0);

                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);

                Button refreshBtn = iconBtn("M 13 4 A 6 6 0 1 0 15 10 M 13 4 L 9 4 M 13 4 L 13 8",
                        "刷新皮肤", () -> {
                            avatarCache.remove(item.getId());
                            headRequested.remove(item.getId());
                            loadHead(item, head);
                        });
                Button skinBtn = iconBtn(
                        "M 9 3 L 9 9 M 6 6 L 9 9 L 12 6 M 3.5 11 L 3.5 14.5 L 14.5 14.5 L 14.5 11",
                        "编辑 / 上传皮肤", () -> editSkin(item));
                Button deleteBtn = iconBtn(
                        "M 5 6 L 5 14 L 13 14 L 13 6 M 3.5 6 L 14.5 6 M 7 6 L 7 3.5 L 11 3.5 L 11 6",
                        "删除账户", () -> {
                            javafx.stage.Window owner = getScene() == null
                                    ? null : getScene().getWindow();
                            if (!ConfirmDialog.ask(owner, "删除账号",
                                    "「" + item.getName() + "」将从启动器中移除，"
                                            + "该操作不可撤销，游戏存档不受影响。",
                                    "删除账号", true)) {
                                return;
                            }
                            accountManager.remove(item.getId());
                            refresh();
                            onAccountChanged.run();
                        });

                Button copyBtn = copyUuidBtn(item);
                HBox row = new HBox(10, radio, head, info, spacer, copyBtn, refreshBtn,
                        skinBtn, deleteBtn);
                row.setAlignment(Pos.CENTER_LEFT);
                row.setPadding(new Insets(6, 4, 6, 4));
                row.getStyleClass().add("acct-row");
                setText(null);
                setGraphic(row);
                rowCache.put(item.getId(), row);
            }
        });
        // 账号列表区白卡
        accountList.getStyleClass().add("panel-card");
        StackPane accountWrapper = UiUtils.wrapWithShadow(accountList, 16);
        VBox.setVgrow(accountWrapper, Priority.ALWAYS);

        // 列表右上角圆形「+」按钮：打开添加账号弹窗
        Button addFab = new Button();
        addFab.getStyleClass().add("acct-fab");
        javafx.scene.shape.SVGPath plus = new javafx.scene.shape.SVGPath();
        plus.setContent("M 12 5 L 12 19 M 5 12 L 19 12");
        plus.getStyleClass().add("acct-fab-glyph");
        addFab.setGraphic(plus);
        addFab.setTooltip(new javafx.scene.control.Tooltip("添加账号"));
        addFab.setOnAction(e -> AccountAddDialog.show(
                getScene() == null ? null : getScene().getWindow(),
                name -> {
                    accountManager.addOffline(name);
                    refresh();
                    onAccountChanged.run();
                },
                () -> microsoftLogin(null),
                () -> SkinSiteDialog.show(getScene() == null ? null : getScene().getWindow(),
                        session -> {
                            accountManager.addAuthlib(session.name(), session.uuid(),
                                    session.accessToken(), session.server());
                            refresh();
                            onAccountChanged.run();
                        }),
                this::importFromFile));
        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);
        HBox header = new HBox(10, title, headerSpacer, addFab);
        header.setAlignment(Pos.CENTER_LEFT);

        VBox leftPane = new VBox(accountWrapper);
        VBox.setVgrow(accountWrapper, Priority.ALWAYS);
        HBox.setHgrow(leftPane, Priority.ALWAYS);

        VBox rightPane = buildPreviewPane();
        HBox split = new HBox(18, leftPane, rightPane);
        split.setAlignment(Pos.TOP_LEFT);
        HBox.setHgrow(leftPane, Priority.ALWAYS);
        VBox.setVgrow(split, Priority.ALWAYS);

        getChildren().addAll(header, split);
        setSpacing(12);
        setPadding(new Insets(24));

        refresh();
        setSpacing(12);
        setPadding(new Insets(24));

        accountList.getSelectionModel().selectedItemProperty().addListener(
                (o, old, sel) -> refreshPreview(sel));
        refresh();
    }

    /** 账号行逐张弹出入场（页面显示/列表重建时） */
    public void animateRows() {
        javafx.application.Platform.runLater(() -> javafx.application.Platform.runLater(() -> {
            java.util.List<javafx.scene.Node> rows = new java.util.ArrayList<>(
                    accountList.lookupAll(".acct-row"));
            if (!rows.isEmpty()) {
                CardAnimator.playStaggered(rows);
            }
        }));
    }

    /** 刷新列表与当前账号显示（供外部切换页后调用） */
    public void refresh() {
        Account current = accountManager.getCurrent();
        java.util.List<Account> latest = accountManager.getAccounts();
        boolean same = latest.size() == accountList.getItems().size();
        if (same) {
            for (int i = 0; i < latest.size(); i++) {
                if (!latest.get(i).getId().equals(accountList.getItems().get(i).getId())) {
                    same = false;
                    break;
                }
            }
        }
        if (!same) {
            radioDots.clear();
            rowCache.clear();
            accountList.getItems().setAll(latest);
        }
        refreshPreview(accountList.getSelectionModel().getSelectedItem());
        prefetchSkins();
        if (current != null) {
            for (int i = 0; i < accountList.getItems().size(); i++) {
                if (accountList.getItems().get(i).getId().equals(current.getId())) {
                    accountList.getSelectionModel().select(i);
                    break;
                }
            }
        }
        // 同步备注输入框与头像按钮可用状态（仅离线账号可选自定义头像）
        Account selected = accountList.getSelectionModel().getSelectedItem();
        avatarBtn.setDisable(selected == null || !"offline".equals(selected.getType()));
        if (selected != null) {
            if (!selected.getId().equals(subtitleOwnerId)) {
                // 切换了选中账号：回填该账号的自定义小字（未自定义时留空）
                subtitleOwnerId = selected.getId();
                String subtitle = selected.getSubtitle();
                boolean isDefault = "离线".equals(subtitle) || "正版账号".equals(subtitle);
                subtitleField.setText(isDefault ? "" : subtitle);
            }
        } else {
            subtitleOwnerId = "";
            subtitleField.clear();
        }
    }





    private final SkinPreview2D skinPreview = new SkinPreview2D(236);
    private final DotsLoader capeLoading = new DotsLoader();
    private javafx.scene.control.Label previewName = new javafx.scene.control.Label("未选择");
    private javafx.scene.control.Label previewMeta = new javafx.scene.control.Label("");
    private javafx.scene.control.Label previewHint = new javafx.scene.control.Label();

    /** 右侧：3D 皮肤预览 + 更换皮肤 / 披风 / 重置视角 */
    /** 从 HMCL / MultiMC / Prism 的 accounts.json 导入账号 */
    private void importFromFile() {
        javafx.stage.FileChooser chooser = new javafx.stage.FileChooser();
        chooser.setTitle("选择 accounts.json");
        chooser.getExtensionFilters().add(
                new javafx.stage.FileChooser.ExtensionFilter("accounts.json", "*.json"));
        java.io.File file = chooser.showOpenDialog(
                getScene() == null ? null : getScene().getWindow());
        if (file == null) {
            return;
        }
        try {
            var items = com.mclauncher.config.AccountImporter.parse(file.toPath());
            int added = com.mclauncher.config.AccountImporter.apply(accountManager, items);
            refresh();
            onAccountChanged.run();
            com.mclauncher.AuditLog.write("account", "imported " + added
                    + " from " + file.getName());
            ConfirmDialog.info(this, "导入账号",
                    "已导入 " + added + " 个账号（共解析 " + items.size() + " 个）");
        } catch (Exception ex) {
            ConfirmDialog.info(this, "导入失败", String.valueOf(ex.getMessage()));
        }
    }

    private VBox buildPreviewPane() {
        previewName.getStyleClass().add("acct-preview-name");
        previewMeta.getStyleClass().add("acct-preview-meta");
        previewHint.getStyleClass().add("hint");
        previewHint.setWrapText(true);
        previewHint.setMaxWidth(260);

        javafx.scene.layout.StackPane stage = new javafx.scene.layout.StackPane(skinPreview);
        stage.getStyleClass().add("preview-stage");
        stage.setPrefSize(236, 246);
        stage.setMinSize(236, 246);
        stage.setMaxSize(236, 246);

        // 图标取自 Lucide（MorphIcons 的图标源之一）：24 格线稿，按 0.75 缩放到 18px
        Button changeSkin = iconBtn(
                "M20.38 3.46 16 2a4 4 0 0 1-8 0L3.62 3.46a2 2 0 0 0-1.34 2.23l.58 3.47"
                        + "a1 1 0 0 0 .99.84H6v10c0 1.1.9 2 2 2h8a2 2 0 0 0 2-2V10h2.15"
                        + "a1 1 0 0 0 .99-.84l.58-3.47a2 2 0 0 0-1.34-2.23z",
                0.75, "更换皮肤", this::changeSkinForSelected);
        Button changeCape = iconBtn(
                "M8 3h8l3 18-7-3.5L5 21z M9.5 3c0 2 1 3 2.5 3s2.5-1 2.5-3",
                0.75, "更换披风", this::changeCapeForSelected);

        HBox primaryRow = new HBox(10, changeSkin, changeCape);
        primaryRow.getStyleClass().add("acct-preview-actions");
        primaryRow.setAlignment(Pos.CENTER);
        HBox secondaryRow = new HBox();
        secondaryRow.setAlignment(Pos.CENTER);

        VBox pane = new VBox(10, stage, previewName, previewMeta, primaryRow, capeLoading,
                previewHint);
        pane.setAlignment(Pos.TOP_CENTER);
        pane.setPrefWidth(268);
        pane.setMinWidth(268);
        pane.setMaxWidth(268);
        pane.setMaxHeight(Region.USE_PREF_SIZE);
        pane.getStyleClass().add("acct-preview");

        return pane;
    }

    /** 视角切换按钮 */
    private javafx.scene.control.ToggleButton viewButton(String text,
                                                        SkinPreview2D.View view,
                                                        javafx.scene.control.ToggleGroup group,
                                                        boolean selected) {
        javafx.scene.control.ToggleButton button = new javafx.scene.control.ToggleButton(text);
        button.getStyleClass().add("view-toggle");
        button.setToggleGroup(group);
        button.setUserData(view);
        button.setSelected(selected);
        button.setFocusTraversable(false);
        return button;
    }

    /** 后台预热所有账号的皮肤，切换时直接命中缓存 */
    private void prefetchSkins() {
        for (Account account : accountList.getItems()) {
            Thread worker = new Thread(() ->
                    SkinHeadUtil.loadSkin(account, img -> { }), "skin-prefetch");
            worker.setDaemon(true);
            worker.start();
        }
    }

    /** 选中账号后刷新右侧预览 */
    private void refreshPreview(Account account) {
        if (account == null) {
            previewName.setText("未选择账号");
            previewMeta.setText("");
            return;
        }
        previewName.setText(account.getName());
        previewMeta.setText(account.isNeedsRelogin()
                ? account.getSubtitle() + " · 令牌损坏，请重新登录"
                : account.getSubtitle());
        SkinHeadUtil.loadSkin(account, skin -> {
            if (skin != null) {
                skinPreview.setSkin(skin);
            }
        });
    }

    /** 更换皮肤：离线选本地 64×64 皮肤，正版跳官方皮肤页 */
    /** 从其它启动器导入账号（HMCL / MultiMC 的 accounts.json） */

    private void changeSkinForSelected() {
        Account selected = accountList.getSelectionModel().getSelectedItem();
        if (selected == null) {
            previewHint.setText("先在左侧选择一个账号");
            return;
        }
        if ("offline".equals(selected.getType())) {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("选择皮肤（64×64 PNG）");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("皮肤图片", "*.png"));
            File file = chooser.showOpenDialog(getScene() == null ? null : getScene().getWindow());
            if (file != null) {
                accountManager.setAvatar(selected.getId(), file.getAbsolutePath());
                avatarCache.remove(selected.getId());
                headRequested.remove(selected.getId());
                SkinHeadUtil.invalidateSkin(selected.getId());
                refreshPreview(selected);
                refresh();
                onAccountChanged.run();
            }
            return;
        }
        // 正版账号：本地选 PNG → 直接调用官方皮肤接口上传（与 PCL 一致的做法）
        FileChooser chooser = new FileChooser();
        chooser.setTitle("选择皮肤（64×64 PNG）");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("皮肤图片", "*.png"));
        File file = chooser.showOpenDialog(getScene() == null ? null : getScene().getWindow());
        if (file == null) {
            return;
        }
        previewHint.setText("正在上传皮肤…");
        Thread worker = new Thread(() -> {
            try {
                String token = selected.getAccessToken();
                // 401 多半是 accessToken 过期：先用 refreshToken 静默刷新再上传
                String rt = selected.getRefreshToken();
                if (rt != null && !rt.isBlank()) {
                    try {
                        var fresh = new com.mclauncher.auth.MicrosoftAuthenticator()
                                .refresh(rt, new com.mclauncher.auth.MicrosoftAuthenticator
                                        .DeviceCodeCallback() {
                                    @Override
                                    public void onDeviceCode(
                                            com.mclauncher.auth.MicrosoftAuthenticator
                                                    .DeviceCodeInfo info) {
                                    }

                                    @Override
                                    public void onStatus(String message) {
                                    }
                                });
                        token = fresh.accessToken();
                        accountManager.updateTokens(selected.getId(), fresh.accessToken(),
                                rt);
                    } catch (Exception ignored) {
                        // 刷新失败就沿用旧 token，交给上传结果报错
                    }
                }
                try {
                    com.mclauncher.auth.SkinUploader.upload(token, file.toPath(), "classic");
                } catch (java.io.IOException first) {
                    // 401 且还有 refreshToken：可能刚刷新仍被判过期，强制再刷新一次后重试
                    String firstMsg = String.valueOf(first.getMessage());
                    if (firstMsg.contains("401") && rt != null && !rt.isBlank()) {
                        var fresh2 = new com.mclauncher.auth.MicrosoftAuthenticator()
                                .refresh(rt, new com.mclauncher.auth.MicrosoftAuthenticator
                                        .DeviceCodeCallback() {
                                    @Override
                                    public void onDeviceCode(
                                            com.mclauncher.auth.MicrosoftAuthenticator
                                                    .DeviceCodeInfo info) {
                                    }

                                    @Override
                                    public void onStatus(String message) {
                                    }
                                });
                        token = fresh2.accessToken();
                        accountManager.updateTokens(selected.getId(), token, rt);
                        com.mclauncher.auth.SkinUploader.upload(token, file.toPath(), "classic");
                    } else {
                        throw first;
                    }
                }
                javafx.application.Platform.runLater(() -> {
                    // 预览立即反映新皮肤：把本地 PNG 作为该账号的显示皮肤（同时也是离线头像来源）
                    accountManager.setAvatar(selected.getId(), file.getAbsolutePath());
                    SkinHeadUtil.invalidateSkin(selected.getId());
                    SkinHeadUtil.clearHeads(selected.getId());
                    headRequested.remove(selected.getId());
                    avatarCache.remove(selected.getId());
                    previewHint.setText("");
                    refresh();
                    refreshPreview(selected);
                    // 侧栏头像也走同一份缓存，通知主界面重绘
                    onAccountChanged.run();
                });
            } catch (Exception ex) {
                String msg = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                boolean noRefreshToken = selected.getRefreshToken() == null
                        || selected.getRefreshToken().isBlank();
                boolean unauthorized = msg.contains("401");
                javafx.application.Platform.runLater(() -> {
                    if (unauthorized && noRefreshToken) {
                        previewHint.setText("登录状态已过期：该账号没有保存刷新令牌，"
                                + "请在左侧重新登录一次正版账号后再上传皮肤");
                    } else if (unauthorized) {
                        previewHint.setText("登录状态已过期，请重新登录正版账号后再试");
                    } else {
                        previewHint.setText("上传失败：" + msg);
                    }
                });
            }
        }, "skin-upload");
        worker.setDaemon(true);
        worker.start();
    }


    /** 更换披风：读取账号已有披风，选中后调用官方接口应用（与 PCL 相同） */
    private void changeCapeForSelected() {
        Account selected = accountList.getSelectionModel().getSelectedItem();
        if (selected == null) {
            Toast.show(this, "先在左侧选择一个账号");
            return;
        }
        if (!"microsoft".equals(selected.getType())) {
            Toast.show(this, "只有微软正版账号支持更换披风");
            return;
        }
        capeLoading.start();
        Thread worker = new Thread(() -> {
            try {
                String token = ensureFreshMicrosoftToken(selected);
                var capes = com.mclauncher.auth.CapeService.list(token);
                javafx.application.Platform.runLater(() -> {
                    capeLoading.stop();
                    if (capes.isEmpty()) {
                        Toast.show(this, "这个账号没有可用披风（需通过活动或迁移获得）");
                        return;
                    }
                    var result = CapeDialog.choose(
                            getScene() == null ? null : getScene().getWindow(), capes,
                            () -> {
                                try {
                                    return com.mclauncher.auth.CapeService.list(
                                            ensureFreshMicrosoftToken(selected));
                                } catch (Exception e) {
                                    throw new RuntimeException(e);
                                }
                            });
                    if (!result.confirmed()) {
                        return;
                    }
                    Thread apply = new Thread(() -> {
                        try {
                            com.mclauncher.auth.CapeService.apply(token, result.capeId());
                            com.mclauncher.AuditLog.write("account", "cape -> "
                                    + (result.capeId().isBlank() ? "none" : result.capeId()));
                            javafx.application.Platform.runLater(() -> Toast.show(
                                    this, result.capeId().isBlank() ? "已取消披风" : "披风已更新"));
                        } catch (Exception ex) {
                            String msg = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                            javafx.application.Platform.runLater(() ->
                                    Toast.show(this, "披风更新失败：" + msg));
                        }
                    }, "cape-apply");
                    apply.setDaemon(true);
                    apply.start();
                });
            } catch (Exception ex) {
                String msg = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                javafx.application.Platform.runLater(() -> {
                    capeLoading.stop();
                    Toast.show(this, "读取披风失败：" + msg);
                });
            }
        }, "cape-list");
        worker.setDaemon(true);
        worker.start();
    }

    /** 微软令牌过期时先用 refreshToken 静默刷新，失败则沿用旧令牌 */
    private String ensureFreshMicrosoftToken(Account account) {
        String token = account.getAccessToken();
        String refresh = account.getRefreshToken();
        if (refresh == null || refresh.isBlank()) {
            return token;
        }
        try {
            var fresh = new com.mclauncher.auth.MicrosoftAuthenticator().refresh(refresh,
                    new com.mclauncher.auth.MicrosoftAuthenticator.DeviceCodeCallback() {
                        @Override
                        public void onDeviceCode(com.mclauncher.auth.MicrosoftAuthenticator
                                                         .DeviceCodeInfo info) {
                        }

                        @Override
                        public void onStatus(String message) {
                        }
                    });
            accountManager.updateTokens(account.getId(), fresh.accessToken(), refresh);
            return fresh.accessToken();
        } catch (Exception ignored) {
            return token;
        }
    }

    private void openUrl(String url) {
        try {
            java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
        } catch (Exception ex) {
            previewHint.setText("无法打开浏览器：" + ex.getMessage());
        }
    }

    /** 切换当前账号：不重建列表，只更新圆点与选中行，避免闪烁 */
    private void switchTo(Account account) {
        if (account == null) {
            return;
        }
        accountManager.switchTo(account.getId());
        String currentId = accountManager.getCurrent() == null ? "" : accountManager.getCurrent().getId();
        radioDots.forEach((id, dot) -> dot.setVisible(id.equals(currentId)));
        for (int i = 0; i < accountList.getItems().size(); i++) {
            if (accountList.getItems().get(i).getId().equals(currentId)) {
                accountList.getSelectionModel().select(i);
                break;
            }
        }
        onAccountChanged.run();
    }

    /** 判断点击目标是否落在按钮内部（行点击要避开行内操作） */
    private static boolean insideButton(Object target) {
        if (!(target instanceof javafx.scene.Node node)) {
            return false;
        }
        javafx.scene.Node cursor = node;
        while (cursor != null) {
            if (cursor instanceof Button) {
                return true;
            }
            cursor = cursor.getParent();
        }
        return false;
    }

    /** 账号头像缓存，避免滚动时反复请求 */
    private final java.util.Map<String, Image> avatarCache = new java.util.HashMap<>();
    /** 账号 id → 行内单选圆点，切换账号时原地更新，避免整表重建闪烁 */
    private final java.util.Map<String, javafx.scene.shape.Circle> radioDots = new java.util.HashMap<>();
    /** 已发起过头像请求的账号（含失败），避免选中变化时重复请求造成闪烁 */
    private final java.util.Set<String> headRequested = new java.util.HashSet<>();
    /** 账号 id → 已构建好的行节点，切换选中时复用，不再重建（消除抖动） */
    private final java.util.Map<String, HBox> rowCache = new java.util.HashMap<>();

    /** 异步加载账号皮肤头并写入缓存 */
    private void loadHead(Account account, ImageView view) {
        if (!headRequested.add(account.getId())) {
            return;   // 已请求过：命中缓存直接显示，失败也不再重试（可用行内刷新按钮重试）
        }
        // 与侧栏共用皮肤缓存（含磁盘缓存）：命中时同步渲染，无需联网
        SkinHeadUtil.loadHeadCached(account, 32, img -> {
            if (img != null) {
                avatarCache.put(account.getId(), img);
                view.setImage(img);
            }
        });
    }

    /** 编辑 / 上传皮肤：离线账号选本地图片，正版跳转官方皮肤页 */
    private void editSkin(Account account) {
        if ("offline".equals(account.getType())) {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("选择皮肤 / 头像图片");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                    "图片文件", "*.png", "*.jpg", "*.jpeg", "*.gif", "*.bmp", "*.webp"));
            File file = chooser.showOpenDialog(getScene() == null ? null : getScene().getWindow());
            if (file != null) {
                accountManager.setAvatar(account.getId(), file.getAbsolutePath());
                avatarCache.remove(account.getId());
                refresh();
                onAccountChanged.run();
            }
            return;
        }
        try {
            java.awt.Desktop.getDesktop().browse(java.net.URI.create(
                    "https://www.minecraft.net/zh-hans/msa/skin"));
        } catch (Exception ex) {
            log.appendLine("无法打开皮肤页：" + ex.getMessage());
        }
    }

    /** 复制 UUID：图标为两个叠放的长方体；复制成功后短暂变成对勾 */
    private Button copyUuidBtn(Account account) {
        Button button = new Button();
        button.getStyleClass().add("acct-icon-btn");

        javafx.scene.layout.Pane copy = copyGlyph("#8A8275");
        javafx.scene.layout.Pane check = checkGlyph(ThemeManager.accentHex());
        check.setVisible(false);
        check.setOpacity(0);
        javafx.scene.layout.StackPane holder = new javafx.scene.layout.StackPane(copy, check);
        holder.setPrefSize(17, 17);
        holder.setMinSize(17, 17);
        holder.setMaxSize(17, 17);
        holder.setMouseTransparent(true);
        button.setGraphic(holder);

        javafx.scene.control.Tooltip tip = new javafx.scene.control.Tooltip("复制 UUID");
        button.setTooltip(tip);

        button.setOnAction(e -> {
            if (account.getUuid() == null || account.getUuid().isBlank()) {
                tip.setText("该账号没有 UUID");
                return;
            }
            javafx.scene.input.ClipboardContent content = new javafx.scene.input.ClipboardContent();
            content.putString(account.getUuid());
            javafx.scene.input.Clipboard.getSystemClipboard().setContent(content);
            tip.setText("已复制：" + account.getUuid());

            // 规范 3：图标切换用交叉淡化 + 缩放模糊，不做硬切
            Motion.crossFadeIcons(copy, check);
            // Q 弹：0.86 → 1.12 → 1，播放 260ms
            javafx.animation.Timeline pop = new javafx.animation.Timeline(
                    new javafx.animation.KeyFrame(javafx.util.Duration.millis(90),
                            new javafx.animation.KeyValue(holder.scaleXProperty(), 1.12,
                                    Motion.EASE_OUT),
                            new javafx.animation.KeyValue(holder.scaleYProperty(), 1.12,
                                    Motion.EASE_OUT)),
                    new javafx.animation.KeyFrame(javafx.util.Duration.millis(260),
                            new javafx.animation.KeyValue(holder.scaleXProperty(), 1),
                            new javafx.animation.KeyValue(holder.scaleYProperty(), 1,
                                    Motion.EASE_OUT)));
            holder.setScaleX(0.86);
            holder.setScaleY(0.86);
            pop.play();
            javafx.animation.PauseTransition reset =
                    new javafx.animation.PauseTransition(javafx.util.Duration.millis(2500));
            reset.setOnFinished(ev -> {
                Motion.crossFadeIcons(check, copy);
                tip.setText("复制 UUID");
            });
            reset.play();
        });
        return button;
    }

    /** 两个叠放的长方体 */
    private javafx.scene.layout.Pane copyGlyph(String color) {
        javafx.scene.layout.Pane pane = new javafx.scene.layout.Pane();
        pane.setPrefSize(17, 17);
        pane.setMinSize(17, 17);
        pane.setMaxSize(17, 17);
        pane.setMouseTransparent(true);

        javafx.scene.shape.Rectangle back = new javafx.scene.shape.Rectangle(3, 3, 8, 10);
        back.setArcWidth(2.4);
        back.setArcHeight(2.4);
        back.setFill(javafx.scene.paint.Color.TRANSPARENT);
        back.setStroke(javafx.scene.paint.Color.web(color));
        back.setStrokeWidth(1.3);

        javafx.scene.shape.Rectangle front = new javafx.scene.shape.Rectangle(6, 5, 8, 10);
        front.setArcWidth(2.4);
        front.setArcHeight(2.4);
        front.setFill(javafx.scene.paint.Color.web("#FBF8F2"));
        front.setStroke(javafx.scene.paint.Color.web(color));
        front.setStrokeWidth(1.3);

        pane.getChildren().addAll(back, front);
        return pane;
    }

    /** 对勾反馈 */
    private javafx.scene.layout.Pane checkGlyph(String color) {
        javafx.scene.layout.Pane pane = new javafx.scene.layout.Pane();
        pane.setPrefSize(17, 17);
        pane.setMinSize(17, 17);
        pane.setMaxSize(17, 17);
        pane.setMouseTransparent(true);
        javafx.scene.shape.SVGPath check = new javafx.scene.shape.SVGPath();
        check.setContent("M 3 9 L 7 13 L 14 4");
        check.setFill(javafx.scene.paint.Color.TRANSPARENT);
        check.setStroke(javafx.scene.paint.Color.web(color));
        check.setStrokeWidth(1.8);
        check.setStrokeLineCap(javafx.scene.shape.StrokeLineCap.ROUND);
        check.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);
        pane.getChildren().add(check);
        return pane;
    }

    /** 行内小图标按钮 */
    private Button iconBtn(String svg, String tooltip, Runnable action) {
        return iconBtn(svg, 1.0, tooltip, action);
    }

    private Button iconBtn(String svg, double scale, String tooltip, Runnable action) {
        Button button = new Button();
        button.getStyleClass().add("acct-icon-btn");
        javafx.scene.shape.SVGPath path = new javafx.scene.shape.SVGPath();
        path.setContent(svg);
        if (scale != 1.0) {
            path.setScaleX(scale);
            path.setScaleY(scale);
        }
        path.getStyleClass().add("acct-icon-glyph");
        button.setGraphic(path);
        button.setTooltip(new javafx.scene.control.Tooltip(tooltip));
        button.setOnAction(e -> action.run());
        return button;
    }

    /** 记录上次备注输入框关联的账号 id，避免刷新时覆盖用户正在编辑的内容 */
    private String subtitleOwnerId = "";

    /** 保存备注（导航栏小字）到列表选中账号 */
    private void saveSubtitle() {
        Account selected = accountList.getSelectionModel().getSelectedItem();
        if (selected == null) {
            log.appendLine("请先选择一个账号");
            return;
        }
        String text = subtitleField.getText().trim();
        accountManager.setSubtitle(selected.getId(), text);
        subtitleOwnerId = selected.getId();
        log.appendLine("已保存备注：" + (text.isEmpty() ? "（恢复默认小字）" : text));
        refresh();
        onAccountChanged.run();
    }

    /** 为列表选中离线账号选择自定义头像 */
    private void chooseAvatar() {
        Account selected = accountList.getSelectionModel().getSelectedItem();
        if (selected == null) {
            log.appendLine("请先选择一个账号");
            return;
        }
        if (!"offline".equals(selected.getType())) {
            log.appendLine("仅离线账号支持自定义头像");
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("选择头像图片（离线账号）");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                "图片文件", "*.png", "*.jpg", "*.jpeg", "*.gif", "*.bmp", "*.webp"));
        File file = chooser.showOpenDialog(getScene().getWindow());
        if (file != null) {
            accountManager.setAvatar(selected.getId(), file.getAbsolutePath());
            log.appendLine("已设置头像：" + file.getAbsolutePath());
            refresh();
            onAccountChanged.run();
        }
    }

    private void addOffline() {
        String name = nameField.getText().trim();
        if (name.isEmpty() || name.isBlank()) {
            log.appendLine("请输入玩家名");
            return;
        }
        Account added = accountManager.addOffline(name);
        log.appendLine("已新增离线账号：" + added.getName());
        nameField.clear();
        refresh();
        onAccountChanged.run();
    }

    private void switchAccount() {
        Account selected = accountList.getSelectionModel().getSelectedItem();
        if (selected == null) {
            log.appendLine("请先选择一个账号");
            return;
        }
        accountManager.switchTo(selected.getId());
        log.appendLine("已切换账号：" + selected.getName());
        refresh();
        onAccountChanged.run();
    }

    private void removeAccount() {
        Account selected = accountList.getSelectionModel().getSelectedItem();
        if (selected == null) {
            log.appendLine("请先选择一个账号");
            return;
        }
        accountManager.remove(selected.getId());
        log.appendLine("已删除账号：" + selected.getName());
        refresh();
        onAccountChanged.run();
    }

    /** 微软登录入口：优先浏览器登录（Authorization Code + PKCE），也可选设备码 */
    private void microsoftLogin(Button msBtn) {
        // 直接弹出微软官方登录窗口（PCL/HMCL 的交互）
        startMicrosoftLogin(msBtn, true);
    }


    private void startMicrosoftLogin(Button msBtn, boolean browser) {
        if (msBtn != null) {
            msBtn.setDisable(true);
        }
        log.appendLine(browser ? "正在启动浏览器登录…" : "开始微软设备码登录，请稍候...");
        MicrosoftCodeDialog[] dialogRef = new MicrosoftCodeDialog[1];
        Thread worker = new Thread(() -> {
            MicrosoftAuthenticator auth = new MicrosoftAuthenticator();
            MicrosoftAuthenticator.DeviceCodeCallback callback = new MicrosoftAuthenticator.DeviceCodeCallback() {
                @Override
                public void onDeviceCode(MicrosoftAuthenticator.DeviceCodeInfo info) {
                    Platform.runLater(() -> {
                        log.appendLine("请在浏览器打开 " + info.verificationUri()
                                + " 并输入代码 " + info.userCode()
                                + "（" + (info.expiresIn() / 60) + " 分钟内有效）");
                        try {
                            MicrosoftAuthenticator.openSystemBrowser(info.verificationUri());
                        } catch (Exception ignored) {
                        }
                        dialogRef[0] = new MicrosoftCodeDialog(
                                getScene() == null ? null : getScene().getWindow());
                        dialogRef[0].show(info.userCode(), (int) (info.expiresIn() / 60),
                                info.verificationUri());
                    });
                }

                @Override
                public void onStatus(String message) {
                    Platform.runLater(() -> log.appendLine("[微软] " + message));
                }
            };
            try {
                AuthResult result;
                if (auth.supportsBrowserLogin()) {
                    // 自备 client_id（已注册 localhost 回调）：系统浏览器 + 本地端口全自动
                    result = auth.loginWithBrowser(callback);
                } else {
                    // 内置 client_id 不支持 localhost 回调：走设备码（浏览器输入 8 位代码）
                    result = auth.loginWithDeviceCode(callback);
                }
                String refreshToken = auth.lastRefreshToken();
                Platform.runLater(() -> {
                    if (dialogRef[0] != null) {
                        dialogRef[0].close();
                    }
                    Account added = accountManager.addMicrosoft(
                            result.username(), result.uuid(), result.accessToken(), refreshToken);
                    log.appendLine("微软登录成功：" + added.getName()
                            + "（UUID " + added.getUuid() + "）");
                    refresh();
                    onAccountChanged.run();
                });
            } catch (Exception ex) {
                String msg = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                Platform.runLater(() -> {
                    log.appendLine("微软登录失败：" + msg);
                    javafx.scene.control.Alert alert = new javafx.scene.control.Alert(
                            javafx.scene.control.Alert.AlertType.ERROR,
                            "微软登录失败：" + msg);
                    alert.setHeaderText(null);
                    alert.initOwner(getScene() == null ? null : getScene().getWindow());
                    alert.showAndWait();
                });
            } finally {
                Platform.runLater(() -> {
                    if (msBtn != null) {
                        msBtn.setDisable(false);
                    }
                });
            }
        });
        worker.setDaemon(true);
        worker.start();
    }
}
