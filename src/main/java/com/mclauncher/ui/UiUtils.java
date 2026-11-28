package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.layout.StackPane;

/**
 * UI 通用工具。
 *
 * <p>全局取消卡片阴影：不再提供任何 setEffect 阴影，wrapWithShadow 仅保留
 * 透明包装层（无垫层），卡片视觉由 theme.css 白底圆角承担。</p>
 */
public final class UiUtils {

    private UiUtils() {
    }

    /** 全局取消卡片阴影：不再设置任何 effect（保留方法供旧调用方兼容）。 */
    public static void applyCardShadow(Node node) {
        // 全局取消卡片阴影：不设置 effect
    }

    /** 全局取消卡片阴影：hover 也不再加深（保留方法供旧调用方兼容）。 */
    public static void applyCardShadowHover(Node node) {
        // 全局取消卡片阴影：不设置 effect
    }

    /**
     * 透明包装层（兼容旧调用点）：直接以透明 StackPane 包住内容，不再垫阴影层。
     *
     * @param content 原卡片节点
     * @param radius  保留参数（阴影取消后仅作圆角参考，无实际作用）
     */
    public static StackPane wrapWithShadow(Node content, double radius) {
        StackPane wrapper = new StackPane();
        wrapper.setPadding(Insets.EMPTY);
        wrapper.getChildren().add(content);
        return wrapper;
    }

    /** 圆形箭头刷新按钮：白卡右上角的纯图标操作 */
    public static javafx.scene.control.Button refreshIconButton(Runnable action) {
        javafx.scene.control.Button button = new javafx.scene.control.Button();
        button.getStyleClass().add("icon-btn");
        javafx.scene.shape.SVGPath glyph = new javafx.scene.shape.SVGPath();
        glyph.setContent("M 11 3 A 7 7 0 1 0 15 9 M 11 3 L 7 3 M 11 3 L 11 7");
        glyph.getStyleClass().add("icon-btn-glyph");
        button.setGraphic(glyph);
        button.setTooltip(new javafx.scene.control.Tooltip("刷新"));
        button.setOnAction(e -> action.run());
        return button;
    }
}
