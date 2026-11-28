package com.mclauncher.ui;

import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.TranslateTransition;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

/**
 * 全局浮层：抽屉挂在场景根 StackPane 上，能覆盖整个窗口（含左侧导航），
 * 宽度默认取窗口的 1/4，可被抽屉自身拖拽改写。
 */
public final class GlobalOverlay {

    private static StackPane host;
    private static Region scrim;
    private static Region current;
    private static javafx.scene.Node pendingFab;
    private static javafx.beans.value.ChangeListener<Number> widthListener;

    private GlobalOverlay() {
    }

    /** 在场景根 StackPane 上安装一层遮罩（只装一次） */
    public static void install(StackPane root) {
        if (root == null || host == root) {
            return;
        }
        host = root;
        scrim = new Region();
        scrim.getStyleClass().add("global-scrim");
        scrim.setVisible(false);
        scrim.setManaged(false);
        scrim.setPickOnBounds(true);
        if (!root.getChildren().contains(scrim)) {
            root.getChildren().add(scrim);
        }
        if (pendingFab != null && !root.getChildren().contains(pendingFab)) {
            root.getChildren().add(pendingFab);
            StackPane.setAlignment(pendingFab, Pos.BOTTOM_RIGHT);
            StackPane.setMargin(pendingFab, new javafx.geometry.Insets(0, 28, 64, 0));
            pendingFab.toFront();
        }
    }


    /** 把常驻悬浮球挂到全局层：永远位于页面之上、遮罩之下 */
    public static void installFab(javafx.scene.Node fab) {
        pendingFab = fab;
        if (host == null) {
            return;
        }
        if (!host.getChildren().contains(fab)) {
            host.getChildren().add(fab);
        }
        StackPane.setAlignment(fab, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(fab, new javafx.geometry.Insets(0, 28, 64, 0));
        fab.toFront();
    }

    public static boolean isShowing(Region node) {
        return node != null && node == current && node.isVisible();
    }

    /** 展示一个右侧抽屉节点；宽度绑定为窗口宽的 1/4 */
    public static void show(Region node, Runnable onDismiss) {
        if (host == null || node == null) {
            return;
        }
        hide();
        current = node;
        node.prefWidthProperty().unbind();
        node.setMinWidth(0);
        applyQuarterWidth();
        if (widthListener != null) {
            host.widthProperty().removeListener(widthListener);
        }
        widthListener = (o, ov, nv) -> applyQuarterWidth();
        host.widthProperty().addListener(widthListener);
        StackPane.setAlignment(node, Pos.CENTER_RIGHT);
        if (!host.getChildren().contains(node)) {
            host.getChildren().add(node);
        }
        node.toFront();
        scrim.setVisible(true);
        scrim.setManaged(true);
        scrim.toFront();
        node.toFront();
        scrim.setOnMouseClicked(e -> {
            hide();
            if (onDismiss != null) {
                onDismiss.run();
            }
        });

        // 抽屉从屏幕外滑入：起始位移 = 自身宽度
        double offscreen = node.getWidth() > 0 ? node.getWidth()
                : Math.max(160, host.getWidth() * 0.25);
        node.setTranslateX(offscreen);
        node.setOpacity(1);
        // 320ms + 自定义缓出曲线：起步快、尾段极慢地贴住，观感更“滑”
        TranslateTransition slide = new TranslateTransition(Duration.millis(320), node);
        slide.setToX(0);
        slide.setInterpolator(javafx.animation.Interpolator.SPLINE(0.16, 0.84, 0.24, 1.0));

        scrim.setOpacity(0);
        FadeTransition scrimFade = new FadeTransition(Duration.millis(240), scrim);
        scrimFade.setToValue(1);
        scrimFade.setInterpolator(javafx.animation.Interpolator.SPLINE(0.4, 0.0, 0.2, 1.0));

        new ParallelTransition(slide, scrimFade).play();
    }

    /** 抽屉宽度 = 窗口宽度的 1/4（同时钉住 max，避免内容把抽屉撑宽） */
    private static void applyQuarterWidth() {
        if (current == null || host == null) {
            return;
        }
        double w = Math.max(160, host.getWidth() * 0.25);
        current.setPrefWidth(w);
        current.setMaxWidth(w);
    }

    /** 收起当前抽屉 */
    public static void hide() {
        if (host == null || current == null) {
            return;
        }
        Region node = (Region) current;
        current = null;
        if (widthListener != null) {
            host.widthProperty().removeListener(widthListener);
            widthListener = null;
        }
        node.prefWidthProperty().unbind();
        double offscreen = node.getWidth() > 0 ? node.getWidth()
                : Math.max(160, host.getWidth() * 0.25);
        TranslateTransition slide = new TranslateTransition(Duration.millis(260), node);
        slide.setToX(offscreen);
        slide.setInterpolator(javafx.animation.Interpolator.SPLINE(0.4, 0.0, 0.6, 1.0));

        FadeTransition scrimFade = new FadeTransition(Duration.millis(220), scrim);
        scrimFade.setToValue(0);

        ParallelTransition out = new ParallelTransition(slide, scrimFade);
        out.setOnFinished(e -> {
            host.getChildren().remove(node);
            node.setTranslateX(0);
            scrim.setVisible(false);
            scrim.setManaged(false);
        });
        out.play();
    }
}
