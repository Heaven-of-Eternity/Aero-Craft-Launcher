package com.mclauncher.ui;

import com.mclauncher.world.NbtReader;
import com.mclauncher.world.WorldInfo;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** 世界详情：左侧分段导航（世界信息 / 备份 / 数据包 + 底部操作），右侧内容。 */
public final class WorldDetailView {

    private WorldDetailView() {
    }

    public static Node build(Path saveDir, Runnable onBack) {
        StackPane content = new StackPane();
        HBox.setHgrow(content, Priority.ALWAYS);

        VBox nav = new VBox(2);
        nav.setMinWidth(168);
        nav.setPrefWidth(168);
        nav.setMaxWidth(168);
        nav.setPadding(new Insets(0, 0, 0, 0));
        nav.getStyleClass().add("inst-side-nav");

        Button[] items = new Button[3];
        String[] topNames = {"世界信息", "备份管理", "数据包管理"};
        String[] topIcons = {
                "M 10 4 A 6 6 0 1 1 9.99 4 Z M 10 8.5 L 10 11.5 M 10 13.5 L 10 13.6",
                "M 3 6.5 L 10 3 L 17 6.5 L 10 10 Z M 3 6.5 V 13.5 L 10 17 L 17 13.5 V 6.5",
                "M 3 6 L 10 2.5 L 17 6 V 14 L 10 17.5 L 3 14 Z M 3 6 L 10 9.5 L 17 6"};
        for (int i = 0; i < topNames.length; i++) {
            final int index = i;
            Button item = new Button(topNames[i]);
            item.getStyleClass().add("inst-nav-item");
            javafx.scene.shape.SVGPath icon = new javafx.scene.shape.SVGPath();
            icon.setContent(topIcons[i]);
            icon.getStyleClass().add("inst-nav-icon");
            item.setGraphic(icon);
            item.setMaxWidth(Double.MAX_VALUE);
            item.setOnAction(e -> {
                for (Button b : items) {
                    b.getStyleClass().remove("selected");
                }
                item.getStyleClass().add("selected");
                content.getChildren().setAll(switch (index) {
                    case 1 -> backupsSection(saveDir);
                    case 2 -> datapacksSection(saveDir);
                    default -> infoSection(saveDir);
                });
            });
            items[i] = item;
            nav.getChildren().add(item);
        }
        items[0].getStyleClass().add("selected");

        javafx.scene.layout.Region spacer = new javafx.scene.layout.Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        nav.getChildren().add(spacer);
        VBox bottom = new VBox(2);
        bottom.setPadding(new Insets(0, 0, 4, 0));
        Button manageBtn = bottomItem("管理", "M 3 4 H 16 M 3 9 H 16 M 3 14 H 12",
                () -> { });
        manageBtn.setOnAction(e -> showManageMenu(saveDir, manageBtn));
        bottom.getChildren().addAll(
                bottomItem("启动游戏", "M 4 3 L 16 10 L 4 17 Z", () -> {
                    if (enterWorld != null) {
                        enterWorld.run();
                    } else {
                        tip("请从「启动」页选择该实例后启动游戏");
                    }
                }),
                bottomItem("世界地图", "M 10 3 A 7 7 0 1 1 9.99 3 Z M 10 6 L 10 10 L 13 12",
                        () -> openSeedMap(saveDir)),
                bottomItem("浏览", "M 3 5.5 L 8 4 L 9.5 5.6 L 16.4 5.6 L 16.4 15 L 3 15 Z",
                        () -> openFolder(saveDir)),
                manageBtn);
        nav.getChildren().add(bottom);

        Button back = new Button("返回");
        back.getStyleClass().add("detail-action");
        javafx.scene.shape.SVGPath arrow = new javafx.scene.shape.SVGPath();
        arrow.setContent("M 12 4 L 6 10 L 12 16");
        arrow.getStyleClass().add("detail-action-glyph");
        back.setGraphic(arrow);
        back.setGraphicTextGap(6);
        back.setOnAction(e -> onBack.run());
        Label title = new Label(saveDir.getFileName().toString());
        title.getStyleClass().add("world-title");
        HBox head = new HBox(10, back, title);
        head.setAlignment(Pos.CENTER_LEFT);
        javafx.scene.layout.Region headLine = new javafx.scene.layout.Region();
        headLine.getStyleClass().add("world-nav-divider");
        headLine.setMaxWidth(Double.MAX_VALUE);
        javafx.scene.layout.Region navLine = new javafx.scene.layout.Region();
        navLine.getStyleClass().add("world-nav-divider");
        navLine.setMaxWidth(Double.MAX_VALUE);
        navLine.setMaxHeight(1);
        navLine.setMinHeight(1);
        navLine.setPrefHeight(1);

        content.getChildren().add(infoSection(saveDir));

        HBox shell = new HBox(20, nav, content);
        shell.setAlignment(Pos.TOP_LEFT);
        VBox page = new VBox(14, head, shell);
        page.setPadding(new Insets(4, 4, 4, 0));
        VBox.setVgrow(shell, Priority.ALWAYS);
        return page;
    }

    private static Button bottomItem(String text, String svg, Runnable action) {
        Button item = new Button(text);
        item.getStyleClass().add("inst-nav-item");
        item.setMaxWidth(Double.MAX_VALUE);
        javafx.scene.shape.SVGPath icon = new javafx.scene.shape.SVGPath();
        icon.setContent(svg);
        icon.getStyleClass().add("inst-nav-icon");
        item.setGraphic(icon);
        item.setOnAction(e -> action.run());
        return item;
    }

    private static Node infoSection(Path saveDir) {
        WorldInfo info = WorldInfo.read(saveDir);

        TextField nameField = new TextField(info.name());
        nameField.getStyleClass().add("dialog-field");
        ComboBox<String> diffBox = new ComboBox<>();
        diffBox.getItems().addAll("和平", "简单", "普通", "困难");
        diffBox.setValue(info.difficulty());
        ToggleSwitch cheatsBox = new ToggleSwitch(info.cheats());
        ToggleSwitch structBox = new ToggleSwitch(info.generateStructures());
        ToggleSwitch lockBox = new ToggleSwitch(info.locked());

        Button save = new Button("保存修改");
        save.getStyleClass().add("btn-primary");
        save.setOnAction(e -> {
            int diff = switch (String.valueOf(diffBox.getValue())) {
                case "和平" -> 0;
                case "简单" -> 1;
                case "困难" -> 3;
                default -> 2;
            };
            boolean ok = WorldInfo.write(saveDir, nameField.getText().trim(), diff,
                    cheatsBox.isSelected(), structBox.isSelected(), lockBox.isSelected());
            ConfirmDialog.info(save, ok ? "已保存" : "保存失败",
                    ok ? "已写入 level.dat（备份为 level.dat.bak）"
                            : "无法写入 level.dat，请确认世界未被游戏占用");
        });
        HBox footer = new HBox(8, save);
        footer.setAlignment(Pos.CENTER_RIGHT);

        VBox editCard = new VBox(8, sectionTitle("编辑"),
                new VBox(
                        controlRow("世界名称", nameField),
                        controlRow("难度", diffBox),
                        controlRow("允许命令", cheatsBox),
                        controlRow("生成建筑", structBox),
                        controlRow("锁定难度", lockBox)),
                footer);
        editCard.getStyleClass().addAll("panel-card", "rail-card");

        VBox box = new VBox(12, editCard,
                detailCard("世界信息", new String[][]{
                        {"游戏版本", info.version()},
                        {"种子", info.seed()},
                        {"世界出生点", String.format("(%.0f, %.0f, %.0f)",
                                info.spawnX(), info.spawnY(), info.spawnZ())},
                        {"上一次游戏时间", info.lastPlayed()},
                        {"游戏时长", info.playTime()}}),
                detailCard("玩家信息", playerRows(saveDir)));
        return scroll(box);
    }

    private static Node backupsSection(Path saveDir) {
        VBox box = new VBox(12, sectionTitle("备份管理"));
        Path backups = saveDir.resolveSibling(saveDir.getFileName() + "-backups");
        java.util.List<Path> files = new java.util.ArrayList<>();
        if (Files.isDirectory(backups)) {
            try (var stream = Files.list(backups)) {
                stream.filter(Files::isRegularFile).forEach(files::add);
            } catch (Exception ignored) {
            }
        }
        if (files.isEmpty()) {
            Label empty = new Label("暂无备份。备份会把世界打包成 zip 放在 "
                    + backups.getFileName() + " 目录。");
            empty.getStyleClass().add("hint");
            empty.setWrapText(true);
            Button create = new Button("立即备份");
            create.getStyleClass().add("btn-primary");
            create.setOnAction(e -> {
                boolean ok = backupWorld(saveDir, backups);
                ConfirmDialog.info(create, ok ? "已备份" : "备份失败",
                        ok ? "已写入 " + backups : "无法创建备份");
            });
            HBox row = new HBox(create);
            box.getChildren().addAll(empty, row);
        } else {
            for (Path f : files) {
                Label name = new Label(f.getFileName().toString());
                name.getStyleClass().add("inst-file-name");
                Label size = new Label(sizeOf(f));
                size.getStyleClass().add("hint");
                javafx.scene.layout.Region sp = new javafx.scene.layout.Region();
                HBox.setHgrow(sp, Priority.ALWAYS);
                HBox row = new HBox(12, name, sp, size);
                row.getStyleClass().add("inst-file-row");
                row.setPadding(new Insets(10, 14, 10, 14));
                box.getChildren().add(row);
            }
        }
        return scroll(box);
    }

    private static boolean backupWorld(Path saveDir, Path backups) {
        try {
            Files.createDirectories(backups);
            String stamp = java.time.format.DateTimeFormatter
                    .ofPattern("yyyyMMdd-HHmmss")
                    .format(java.time.LocalDateTime.now());
            Path out = backups.resolve(saveDir.getFileName() + "-" + stamp + ".zip");
            try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(out))) {
                Path base = saveDir.getParent();
                try (var stream = Files.walk(saveDir)) {
                    for (Path f : stream.filter(Files::isRegularFile).toList()) {
                        zip.putNextEntry(new java.util.zip.ZipEntry(
                                base.relativize(f).toString().replace(java.io.File.separatorChar, '/')));
                        Files.copy(f, zip);
                        zip.closeEntry();
                    }
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static Node datapacksSection(Path saveDir) {
        VBox box = new VBox(12, sectionTitle("数据包管理"));
        Path dir = saveDir.resolve("datapacks");
        java.util.List<Path> items = new java.util.ArrayList<>();
        if (Files.isDirectory(dir)) {
            try (var stream = Files.list(dir)) {
                stream.forEach(items::add);
            } catch (Exception ignored) {
            }
        }
        if (items.isEmpty()) {
            Label empty = new Label("这个存档没有数据包。");
            empty.getStyleClass().add("hint");
            box.getChildren().add(empty);
        } else {
            for (Path p : items) {
                Label name = new Label(p.getFileName().toString());
                name.getStyleClass().add("inst-file-name");
                javafx.scene.layout.Region sp = new javafx.scene.layout.Region();
                HBox.setHgrow(sp, Priority.ALWAYS);
                Label kind = new Label(Files.isDirectory(p) ? "目录" : "zip");
                kind.getStyleClass().add("hint");
                HBox row = new HBox(12, name, sp, kind);
                row.getStyleClass().add("inst-file-row");
                row.setPadding(new Insets(10, 14, 10, 14));
                box.getChildren().add(row);
            }
        }
        Button open = new Button("打开文件夹");
        open.getStyleClass().add("detail-action");
        open.setOnAction(e -> openFolder(dir));
        box.getChildren().add(new HBox(open));
        return scroll(box);
    }

    private static Label sectionTitle(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("rail-title");
        return label;
    }

    private static ScrollPane scroll(Node content) {
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("panel-card");
        SmoothScroll.install(scroll);
        return scroll;
    }

    private static HBox controlRow(String key, javafx.scene.Node control) {
        Label k = new Label(key);
        k.getStyleClass().add("world-detail-key");
        k.setMinWidth(150);
        HBox.setHgrow(control, Priority.ALWAYS);
        if (control instanceof javafx.scene.layout.Region region) {
            region.setMaxWidth(Double.MAX_VALUE);
        }
        HBox line = new HBox(12, k, control);
        line.setAlignment(Pos.CENTER_LEFT);
        line.setPadding(new Insets(8, 12, 8, 12));
        line.getStyleClass().add("world-detail-row");
        return line;
    }

    private static VBox detailCard(String title, String[][] rows) {
        VBox body = new VBox();
        for (String[] kv : rows) {
            Label k = new Label(kv[0]);
            k.getStyleClass().add("world-detail-key");
            k.setMinWidth(150);
            Label v = new Label(kv[1]);
            v.getStyleClass().add("world-detail-value");
            HBox.setHgrow(v, Priority.ALWAYS);
            v.setMaxWidth(Double.MAX_VALUE);
            v.setAlignment(Pos.CENTER_RIGHT);
            HBox line = new HBox(12, k, v);
            line.setPadding(new Insets(10, 12, 10, 12));
            line.getStyleClass().add("world-detail-row");
            body.getChildren().add(line);
        }
        VBox card = new VBox(8, sectionTitle(title), body);
        card.getStyleClass().addAll("panel-card", "rail-card");
        return card;
    }

    private static String[][] playerRows(Path saveDir) {
        Map<String, Object> player = WorldInfo.readPlayer(saveDir);
        if (player == null) {
            return new String[][]{{"状态", "该世界没有玩家数据（多人服务器存档）"}};
        }
        String pos = "—";
        Object p = player.get("Pos");
        if (p instanceof List<?> list && list.size() == 3) {
            pos = String.format("(%.2f, %.2f, %.2f)",
                    ((Number) list.get(0)).doubleValue(),
                    ((Number) list.get(1)).doubleValue(),
                    ((Number) list.get(2)).doubleValue());
        }
        int gm = (int) NbtReader.num(player, "playerGameType", 0);
        String mode = switch (gm) {
            case 0 -> "生存";
            case 1 -> "创造";
            case 2 -> "冒险";
            case 3 -> "旁观";
            default -> "生存";
        };
        float health = (float) NbtReader.dbl(player, "Health", 20);
        int food = (int) NbtReader.num(player, "foodLevel", 20);
        float sat = (float) NbtReader.dbl(player, "foodSaturationLevel", 5);
        int xp = (int) NbtReader.num(player, "XpLevel", 0);
        return new String[][]{
                {"位置", pos},
                {"游戏模式", mode},
                {"生命值", String.valueOf((int) health)},
                {"饥饿值", String.valueOf(food)},
                {"饱和度", String.valueOf((int) sat)},
                {"经验等级", String.valueOf(xp)}};
    }

    private static String sizeOf(Path file) {
        try {
            long bytes = Files.size(file);
            if (bytes > 1024L * 1024) {
                return String.format("%.1f MB", bytes / 1048576.0);
            }
            return String.format("%.0f KB", bytes / 1024.0);
        } catch (Exception e) {
            return "—";
        }
    }

    private static void openFolder(Path dir) {
        try {
            Path target = Files.isDirectory(dir) ? dir
                    : (dir.getParent() == null ? dir : dir.getParent());
            java.awt.Desktop.getDesktop().open(target.toFile());
        } catch (Exception ignored) {
        }
    }

    /** 菜单项 + 线条图标（与其它菜单同一套 18×18 网格） */
    private static javafx.scene.control.MenuItem managed(String text, String svg) {
        javafx.scene.control.MenuItem mi = new javafx.scene.control.MenuItem(text);
        String lucide = LucideIcons.forLabel(text);
        if (lucide != null) {
            mi.setGraphic(LucideIcons.node(lucide, 15));
        } else {
            javafx.scene.shape.SVGPath glyph = new javafx.scene.shape.SVGPath();
            glyph.setContent(svg);
            glyph.getStyleClass().add("menu-glyph");
            mi.setGraphic(glyph);
        }
        return mi;
    }

    /** 世界级操作入口（由 InstanceDetailPage 注入） */
    public static volatile Runnable enterWorld;
    /** 删除世界后的回调（回到列表并刷新） */
    public static volatile Runnable afterDelete;

    private static void openSeedMap(Path saveDir) {
        WorldInfo info = WorldInfo.read(saveDir);
        String seed = info.seed() == null || info.seed().isBlank()
                || "—".equals(info.seed()) ? "0" : info.seed();
        String version = info.version() == null ? "" : info.version();
        String[] parts = version.split("[.]");
        String platform = parts.length >= 2 ? "java_" + parts[0] + "_" + parts[1] : "java_1_21";
        try {
            java.awt.Desktop.getDesktop().browse(java.net.URI.create(
                    "https://www.chunkbase.com/apps/seed-map#seed=" + seed
                            + "&platform=" + platform + "&dimension=overworld"));
        } catch (Exception ex) {
            tip("无法打开浏览器：" + ex.getMessage());
        }
    }

    private static void showManageMenu(Path saveDir, javafx.scene.Node owner) {
        javafx.scene.control.ContextMenu menu = new javafx.scene.control.ContextMenu();
        javafx.scene.control.MenuItem export = managed("导出此世界",
                "M 10 3 V 13 M 6 9.5 L 10 13 L 14 9.5 M 4 16 H 16");
        export.setOnAction(e -> exportWorld(saveDir, owner));
        javafx.scene.control.MenuItem copy = managed("复制此世界",
                "M 7 7 H 15 V 16 H 7 Z M 5 13 H 4 V 4 H 12 V 5");
        copy.setOnAction(e -> copyWorld(saveDir));
        javafx.scene.control.MenuItem reveal = managed("打开世界文件夹",
                "M 3 6 H 8 L 9.5 8 H 17 V 16 H 3 Z");
        reveal.setOnAction(e -> openFolder(saveDir));
        javafx.scene.control.MenuItem delete = managed("删除此世界",
                "M 8 5 V 4 H 12 V 5 M 4 6 H 16 M 6 6 L 6.8 16 H 13.2 L 14 6");
        delete.setOnAction(e -> ConfirmDialog.show(owner, "删除世界 " + saveDir.getFileName(),
                "世界文件夹会移到回收站（可恢复）。", "删除", true, () -> {
                    boolean ok = com.mclauncher.version.LocalTrash.moveToTrash(
                            Path.of(System.getProperty("user.dir")), saveDir) != null;
                    if (ok && afterDelete != null) {
                        afterDelete.run();
                    }
                }));
        MenuFx.attach(menu);
        menu.getItems().addAll(export, copy, reveal,
                new javafx.scene.control.SeparatorMenuItem(), delete);
        if (owner != null && owner.getScene() != null) {
            menu.show(owner, javafx.geometry.Side.BOTTOM, 0, 4);
        }
    }

    private static void exportWorld(Path saveDir, javafx.scene.Node owner) {
        javafx.stage.FileChooser chooser = new javafx.stage.FileChooser();
        chooser.setTitle("导出世界");
        chooser.setInitialFileName(saveDir.getFileName() + ".zip");
        chooser.getExtensionFilters().add(
                new javafx.stage.FileChooser.ExtensionFilter("ZIP", "*.zip"));
        var file = chooser.showSaveDialog(owner == null || owner.getScene() == null
                ? null : owner.getScene().getWindow());
        if (file == null) {
            return;
        }
        try (var zip = new java.util.zip.ZipOutputStream(new java.io.BufferedOutputStream(
                java.nio.file.Files.newOutputStream(file.toPath())))) {
            try (var walk = java.nio.file.Files.walk(saveDir)) {
                for (Path p : walk.toList()) {
                    if (java.nio.file.Files.isDirectory(p)) {
                        continue;
                    }
                    String rel = saveDir.relativize(p).toString().replace((char) 92, '/');
                    zip.putNextEntry(new java.util.zip.ZipEntry(rel));
                    java.nio.file.Files.copy(p, zip);
                    zip.closeEntry();
                }
            }
        } catch (Exception ex) {
            tip("导出失败：" + ex.getMessage());
        }
    }

    private static void copyWorld(Path saveDir) {
        try {
            Path target = saveDir.resolveSibling(saveDir.getFileName() + " - 副本");
            int n = 2;
            while (java.nio.file.Files.exists(target)) {
                target = saveDir.resolveSibling(saveDir.getFileName() + " - 副本" + n++);
            }
            try (var walk = java.nio.file.Files.walk(saveDir)) {
                for (Path p : walk.toList()) {
                    Path dest = target.resolve(saveDir.relativize(p).toString());
                    if (java.nio.file.Files.isDirectory(p)) {
                        java.nio.file.Files.createDirectories(dest);
                    } else {
                        java.nio.file.Files.createDirectories(dest.getParent());
                        java.nio.file.Files.copy(p, dest,
                                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
            tip("已复制为 " + target.getFileName());
        } catch (Exception ex) {
            tip("复制失败：" + ex.getMessage());
        }
    }

    private static void tip(String message) {
        ConfirmDialog.info(null, "提示", message);
    }
}
