package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 项目详情页的公共 UI 构件：Modrinth 与 CurseForge 详情页共用，
 * 保证两页的标签、前置卡片、版本分组、文件行、动画完全一致。
 */
final class DetailUi {

    private DetailUi() {
    }

    /** 分类/加载器标签 */
    static Label chip(String text, String extraClass) {
        Label l = new Label(text);
        l.getStyleClass().add("mod-tag");
        if (extraClass != null && !extraClass.isBlank()) {
            l.getStyleClass().add(extraClass);
        }
        return l;
    }

    /** 外链按钮（直接给 URL） */
    static Button linkButton(String text, String url) {
        return linkButton(text, () -> {
            try {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
            } catch (Exception ignored) {
            }
        });
    }

    /** 外链按钮：右上箭头 + 文本 */
    static Button linkButton(String text, Runnable action) {
        Button b = new Button(text);
        b.getStyleClass().add("mod-link");
        SVGPath arrow = new SVGPath();
        arrow.setContent("M 3 11 L 11 3 M 5 3 L 11 3 L 11 9");
        arrow.getStyleClass().add("mod-link-icon");
        b.setGraphic(arrow);
        if (action != null) {
            b.setOnAction(e -> action.run());
        }
        return b;
    }

    /** 前置卡片：图标 + 标题 + 简介（+ 已安装徽标 + 箭头） */
    static HBox depCard(String title, String summary, String iconUrl, boolean installed,
                        Runnable onClick) {
        StackPane icon = new StackPane();
        icon.getStyleClass().add("dep-card-icon");
        icon.setMinSize(40, 40);
        icon.setPrefSize(40, 40);
        icon.setMaxSize(40, 40);
        Label initial = new Label(title == null || title.isEmpty()
                ? "?" : title.substring(0, 1));
        initial.getStyleClass().add("dep-card-initial");
        icon.getChildren().add(initial);
        if (iconUrl != null && !iconUrl.isBlank()) {
            new Thread(() -> {
                javafx.scene.image.Image img = IconLoader.load(iconUrl);
                if (img == null) {
                    return;
                }
                javafx.application.Platform.runLater(() -> {
                    javafx.scene.image.ImageView v =
                            new javafx.scene.image.ImageView(img);
                    v.setFitWidth(40);
                    v.setFitHeight(40);
                    Rectangle clip = new Rectangle(40, 40);
                    clip.setArcWidth(12);
                    clip.setArcHeight(12);
                    v.setClip(clip);
                    icon.getChildren().setAll(v);
                });
            }, "dep-card-icon").start();
        }

        Label titleLabel = new Label(title == null ? "" : title);
        titleLabel.getStyleClass().add("dep-card-title");
        Node titleNode = titleLabel;
        if (installed) {
            Label badge = new Label("已安装");
            badge.getStyleClass().add("dep-card-installed");
            HBox titleRow = new HBox(6, titleLabel, badge);
            titleRow.setAlignment(Pos.CENTER_LEFT);
            titleNode = titleRow;
        }
        Label desc = new Label(summary == null ? "" : summary);
        desc.getStyleClass().add("dep-card-desc");
        desc.setWrapText(true);
        desc.setMaxHeight(34);
        VBox text = new VBox(3, titleNode, desc);
        HBox.setHgrow(text, Priority.ALWAYS);

        Label arrow = new Label("›");
        arrow.getStyleClass().add("dep-card-arrow");

        HBox card = new HBox(12, icon, text, arrow);
        card.setAlignment(Pos.CENTER_LEFT);
        card.getStyleClass().add("dep-card");
        if (installed) {
            card.getStyleClass().add("dep-installed");
        }
        card.setOnMouseClicked(e -> {
            if (onClick != null) {
                onClick.run();
            }
        });
        return card;
    }

    /** 文件行（版本行）：标题 + 类型徽标 + 副标题 + 箭头 */
    static HBox fileRow(String title, String typeText, boolean release,
                        String metaText, Runnable onSelect, Consumer<HBox> rowRef) {
        Label name = new Label(title);
        name.getStyleClass().add("version-row-name");
        Label type = new Label(typeText);
        type.getStyleClass().addAll("ver-type",
                release ? "ver-type-release" : "ver-type-test");
        HBox titleLine = new HBox(8, name, type);
        titleLine.setAlignment(Pos.CENTER_LEFT);

        Label meta = new Label(metaText);
        meta.getStyleClass().add("hint");
        VBox info = new VBox(3, titleLine, meta);

        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);
        Label arrow = new Label("›");
        arrow.getStyleClass().add("ver-row-arrow");

        HBox row = new HBox(12, info, sp, arrow);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(12, 16, 12, 16));
        row.getStyleClass().add("version-row");
        row.setOnMouseClicked(e -> {
            if (onSelect != null) {
                onSelect.run();
            }
        });
        if (rowRef != null) {
            rowRef.accept(row);
        }
        return row;
    }

    /** 可折叠的加载器子分组 */
    static Node loaderGroup(String loader, List<Node> fileRows) {
        Label arrow = new Label("▸");
        arrow.getStyleClass().add("ver-loader-arrow");
        Label name = new Label(loader);
        name.getStyleClass().add("ver-loader-name");
        Label count = new Label(fileRows.size() + " 个");
        count.getStyleClass().add("hint");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox header = new HBox(8, arrow, name, spacer, count);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(9, 18, 9, 12));
        header.getStyleClass().add("ver-loader-header");

        VBox rows = new VBox(8);
        rows.getStyleClass().add("ver-loader-content");
        rows.setVisible(false);
        rows.setManaged(false);
        rows.getChildren().addAll(fileRows);

        header.setOnMouseClicked(e -> {
            boolean show = !rows.isVisible();
            rows.setVisible(show);
            rows.setManaged(show);
            arrow.setText(show ? "▾" : "▸");
            if (show) {
                Animator.slideUp(rows, 8, 240, Animator.Easing.EASE_IN_OUT);
            } else {
                Animator.collapse(rows, 4, 120, Animator.Easing.EASE_OUT, null);
            }
        });
        VBox group = new VBox(0, header, rows);
        group.getStyleClass().add("ver-loader-group");
        return group;
    }

    /** 按 MC 版本的可折叠分组 */
    static Node versionGroup(String mc, List<Node> loaderGroups, Runnable onExpand) {
        Label arrow = new Label("▸");
        arrow.getStyleClass().add("ver-group-arrow");
        Label title = new Label("Minecraft " + mc);
        title.getStyleClass().add("ver-group-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(8, arrow, title, spacer);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(13, 16, 13, 14));
        header.setMinHeight(50);
        header.getStyleClass().add("ver-group-header");

        VBox content = new VBox(6);
        content.getStyleClass().add("ver-group-content");
        content.setVisible(false);
        content.setManaged(false);
        content.getChildren().addAll(loaderGroups);

        header.setOnMouseClicked(e -> {
            boolean show = !content.isVisible();
            content.setVisible(show);
            content.setManaged(show);
            arrow.setText(show ? "▾" : "▸");
            if (show) {
                Animator.slideUp(content, 8, 260, Animator.Easing.EASE_IN_OUT);
                if (onExpand != null) {
                    onExpand.run();
                }
            } else {
                Animator.collapse(content, 4, 130, Animator.Easing.EASE_OUT, null);
            }
        });
        VBox box = new VBox(0, header, content);
        box.getStyleClass().add("ver-group");
        return box;
    }

    /** 播放列表入场动画 */
    static void animateList(Region container, List<Node> cards) {
        container.setOpacity(1);
        CardAnimator.playStaggered(cards);
    }

    /** 简单包装：把节点列表转为 ArrayList（便于动画 API） */
    static List<Node> nodes(Node... nodes) {
        return new ArrayList<>(List.of(nodes));
    }

    /** Shared back button row for both detail pages. */
    static Node backButton(Runnable onBack) {
        Button back = new Button();
        back.getStyleClass().add("back-icon");
        SVGPath arrow = new SVGPath();
        arrow.setContent("M 10 2 L 4 8 L 10 14");
        arrow.getStyleClass().add("back-icon-glyph");
        back.setGraphic(arrow);
        back.setOnAction(e -> {
            if (onBack != null) {
                onBack.run();
            }
        });
        HBox row = new HBox(back);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    /** Shared 52px project icon with initial fallback. */
    static StackPane icon(String title) {
        StackPane icon = new StackPane();
        icon.getStyleClass().add("mod-detail-icon");
        Label initial = new Label(title == null || title.isEmpty()
                ? "?" : title.substring(0, 1).toUpperCase());
        initial.getStyleClass().add("mod-detail-initial");
        icon.getChildren().add(initial);
        icon.setMinSize(52, 52);
        icon.setPrefSize(52, 52);
        icon.setMaxSize(52, 52);
        return icon;
    }

}
