package com.mclauncher.ui;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

/**
 * 导航滑动选中块：一块背景在菜单项之间平滑移动，位置与尺寸都跟随目标项。
 * 快速连续切换时以当前动画位置为起点继续，文字本身不参与动画。
 */
public final class NavSlider {

    private static final Duration DURATION = Duration.millis(240);
    private static final Interpolator EASE = Interpolator.SPLINE(0.25, 0.1, 0.25, 1.0);

    private final Region pill = new Region();
    private final Pane nav;
    private final StackPane holder = new StackPane();
    private final Orientation orientation;
    private Timeline anim;
    private boolean placed;

    private NavSlider(Pane nav, Orientation orientation, String styleClass) {
        this.nav = nav;
        this.orientation = orientation;

        pill.getStyleClass().add(styleClass);
        pill.setMouseTransparent(true);
        pill.setManaged(false);
        // 尺寸变化立即生效：unmanaged 节点不会被父容器重新布局
        pill.prefWidthProperty().addListener((o, a, b) ->
                pill.resize(b.doubleValue(), pill.getPrefHeight()));
        pill.prefHeightProperty().addListener((o, a, b) ->
                pill.resize(pill.getPrefWidth(), b.doubleValue()));
        syncSize();

        holder.getChildren().addAll(pill, nav);
        nav.widthProperty().addListener((o, a, b) -> syncSize());
        nav.heightProperty().addListener((o, a, b) -> syncSize());
    }

    /** 竖向导航（侧边栏） */
    public static NavSlider vertical(Pane nav, String styleClass) {
        return new NavSlider(nav, Orientation.VERTICAL, styleClass);
    }

    /** 横向导航（顶部标签） */
    public static NavSlider horizontal(Pane nav, String styleClass) {
        return new NavSlider(nav, Orientation.HORIZONTAL, styleClass);
    }

    /** 放到布局里的节点（替代原来的 nav 节点） */
    public StackPane node() {
        return holder;
    }

    /** 容器尺寸变化时，把不参与动画的那一维铺满 */
    private void syncSize() {
        if (orientation == Orientation.VERTICAL) {
            pill.setPrefWidth(Math.max(0, nav.getWidth()));
            if (pill.getPrefHeight() <= 0) {
                pill.setPrefHeight(0);
            }
            pill.setLayoutX(0);
        } else {
            pill.setPrefHeight(Math.max(0, nav.getHeight()));
            if (pill.getPrefWidth() <= 0) {
                pill.setPrefWidth(0);
            }
            pill.setLayoutY(0);
        }
    }

    /** 动画移动到某个菜单项 */
    public void moveTo(Node item, boolean animated) {
        if (item == null) {
            return;
        }
        Platform.runLater(() -> {
            nav.applyCss();
            nav.layout();   // 强制同步布局，避免读到上一帧坐标
            doMove(item, animated);
        });
    }

    /** 无动画直接定位（首次显示用） */
    public void jumpTo(Node item) {
        moveTo(item, false);
    }

    private void doMove(Node item, boolean animated) {
        nav.applyCss();
        double w = item.getBoundsInParent().getWidth();
        double h = item.getBoundsInParent().getHeight();
        if (w <= 0 || h <= 0) {
            Platform.runLater(() -> doMove(item, animated));
            return;
        }
        double x = item.getBoundsInParent().getMinX();
        double y = item.getBoundsInParent().getMinY();

        if (!animated || !placed) {
            pill.setLayoutX(x);
            pill.setLayoutY(y);
            pill.setPrefWidth(w);
            pill.setPrefHeight(h);
            placed = true;
            return;
        }

        if (anim != null) {
            anim.stop();   // 从当前位置继续，而不是跳回起点
        }
        double startX = pill.getLayoutX();
        double startW = pill.getPrefWidth();
        if (orientation == Orientation.HORIZONTAL) {
            // 毛毛虫：前沿先走，宽度中途被拉长，再收尾到目标宽度
            double stretch = Math.max(startW, w) + 14;
            anim = new Timeline(
                    new KeyFrame(Duration.ZERO,
                            new KeyValue(pill.layoutXProperty(), startX),
                            new KeyValue(pill.prefWidthProperty(), startW)),
                    new KeyFrame(Duration.millis(150),
                            new KeyValue(pill.layoutXProperty(), startX + (x - startX) * 0.72, EASE),
                            new KeyValue(pill.prefWidthProperty(), stretch, EASE)),
                    new KeyFrame(Duration.millis(240),
                            new KeyValue(pill.layoutXProperty(), x, EASE),
                            new KeyValue(pill.prefWidthProperty(), w, EASE),
                            new KeyValue(pill.prefHeightProperty(), h, EASE)));
        } else {
            anim = new Timeline(new KeyFrame(DURATION,
                    new KeyValue(pill.layoutXProperty(), x, EASE),
                    new KeyValue(pill.layoutYProperty(), y, EASE),
                    new KeyValue(pill.prefWidthProperty(), w, EASE),
                    new KeyValue(pill.prefHeightProperty(), h, EASE)));
        }
        anim.play();
        placed = true;
    }
}
