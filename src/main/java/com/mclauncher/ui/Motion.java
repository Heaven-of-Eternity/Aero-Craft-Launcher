package com.mclauncher.ui;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.scene.Node;
import javafx.scene.effect.GaussianBlur;

import java.util.List;
import java.util.function.DoubleConsumer;

/**
 * 统一动效入口（遵守 docs/MOTION.md 的四条规范）。
 *
 * <ul>
 *   <li>可打断：同一节点同一 key 上的旧 Timeline 会先被 stop，再从当前值起新动画；</li>
 *   <li>入场快起轻收：使用 SPLINE(0.16,0.84,0.28,1)；</li>
 *   <li>退场不外飞：只移动 12px 并淡出 + 模糊；</li>
 *   <li>尊重「减少动效」：REDUCED 时直接写终态。</li>
 * </ul>
 */
public final class Motion {

    /** 快起轻收：前 30% 完成约 70% 位移。 */
    public static final Interpolator EASE_OUT = Interpolator.SPLINE(0.22, 0.72, 0.16, 1);

    public static final int ENTER_MS = 200;
    public static final int EXIT_MS = 210;
    public static final int ICON_MS = 190;
    private static final double SHIFT = 9;

    private Motion() {
    }

    private static boolean reduced() {
        return CardAnimator.isReducedMotion();
    }

    /** 通用可打断过渡：对 node 的某个 key 做 from → to，旧动画会先停止。 */
    public static void run(Node node, String key, int millis,
                           double from, double to, DoubleConsumer setter) {
        stop(node, key);
        if (node == null) {
            return;
        }
        if (reduced() || millis <= 0) {
            setter.accept(to);
            return;
        }
        setter.accept(from);
        // 用 DoubleProperty 监听驱动 setter，可打断且不依赖具体节点属性类型
        javafx.beans.property.DoubleProperty value =
                new javafx.beans.property.SimpleDoubleProperty(from);
        Timeline t = new Timeline(new KeyFrame(javafx.util.Duration.millis(millis),
                new KeyValue(value, to, EASE_OUT)));
        value.addListener((o, oldV, newV) -> setter.accept(newV.doubleValue()));
        t.setOnFinished(e -> {
            setter.accept(to);
            node.getProperties().remove(key);
        });
        node.getProperties().put(key, t);
        t.play();
    }

    private static void stop(Node node, String key) {
        if (node == null) {
            return;
        }
        Object old = node.getProperties().remove(key);
        if (old instanceof Timeline timeline) {
            timeline.stop();
        }
    }

    /**
     * 卡片列表入场（规范 4 + 用户要求）：从右向左滑入、由小放大、透明度渐显、高斯模糊收敛，
     * 末尾带一点惯性回弹（scale 略过 1 再落回 1）。可打断、逐张错峰。
     */
    public static void popInRows(List<? extends Node> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        int index = 0;
        for (Node row : rows) {
            int i = index++;
            if (reduced()) {
                row.setOpacity(1);
                row.setTranslateX(0);
                row.setScaleX(1);
                row.setScaleY(1);
                row.setEffect(null);
                continue;
            }
            javafx.animation.PauseTransition delay = new javafx.animation.PauseTransition(
                    javafx.util.Duration.millis(Math.min(i, 12) * 45));
            delay.setOnFinished(e -> playPopIn(row));
            delay.play();
        }
    }

    private static void playPopIn(Node node) {
        stop(node, "motion-pop");
        // 卡片入场不再挂高斯模糊：每张卡逐帧模糊会显著拉低帧率（列表里尤其明显）
        node.setEffect(null);
        node.setOpacity(0);
        node.setTranslateX(44);
        node.setScaleX(0.94);
        node.setScaleY(0.94);

        javafx.beans.property.DoubleProperty progress =
                new javafx.beans.property.SimpleDoubleProperty(0);
        progress.addListener((o, a, b) -> {
            double t = b.doubleValue();
            node.setOpacity(Math.min(1, t * 1.25));
            node.setTranslateX(44 * (1 - t));
            // 由小到大 + 末端惯性：中段轻微过冲，最后精确落回 1
            double scale = 0.94 + 0.06 * t + 0.014 * Math.sin(Math.PI * t);
            node.setScaleX(scale);
            node.setScaleY(scale);
        });
        javafx.animation.Timeline timeline = new javafx.animation.Timeline(
                new KeyFrame(javafx.util.Duration.millis(220),
                        new KeyValue(progress, 1, EASE_OUT)));
        timeline.setOnFinished(e -> {
            node.setOpacity(1);
            node.setTranslateX(0);
            node.setScaleX(1);
            node.setScaleY(1);
            node.setEffect(null);
            node.getProperties().remove("motion-pop");
        });
        node.getProperties().put("motion-pop", timeline);
        timeline.play();
    }

    /** 入场：12px 上移 + 淡入 + 模糊收敛。 */
    /** 页面入场：内容立即可见，只做极短的位置回落，避免"白屏半秒" */
    public static void pageEnter(Node node) {
        if (node == null) {
            return;
        }
        if (reduced()) {
            node.setOpacity(1);
            node.setTranslateY(0);
            node.setTranslateX(0);
            return;
        }
        int dir = 0;
        Object d = node.getProperties().get("nav-dir");
        if (d instanceof Integer i) {
            dir = i;
        }
        final int fdir = dir;
        node.setEffect(null);
        node.setOpacity(fdir == 0 ? 1 : 0.72);
        node.setTranslateY(6);
        node.setTranslateX(dir * 14);
        stop(node, "motion-page");
        javafx.beans.property.DoubleProperty progress =
                new javafx.beans.property.SimpleDoubleProperty(0);
        progress.addListener((o, a, b) -> {
            double p = b.doubleValue();
            node.setTranslateY(6 * (1 - p));
            node.setTranslateX(fdir * 14 * (1 - p));
        });
        Timeline timeline = new Timeline(new KeyFrame(
                javafx.util.Duration.millis(fdir == 0 ? 140 : 320),
                new KeyValue(progress, 1, EASE_OUT),
                new KeyValue(node.opacityProperty(), 1, EASE_OUT)));
        node.getProperties().put("motion-page", timeline);
        timeline.play();
    }

    public static void fadeInUp(Node node) {
        if (node == null) {
            return;
        }
        if (reduced()) {
            node.setOpacity(1);
            node.setTranslateY(0);
            node.setEffect(null);
            return;
        }
        // 整页不使用高斯模糊：对复杂页面（加载器选择/实例详情）逐帧模糊整屏非常耗 GPU
        node.setEffect(null);
        node.setOpacity(0);
        node.setTranslateY(SHIFT);

        stop(node, "motion-in");
        javafx.beans.property.DoubleProperty progress =
                new javafx.beans.property.SimpleDoubleProperty(0);
        progress.addListener((o, a, b) -> {
            double t = b.doubleValue();
            node.setOpacity(t);
            node.setTranslateY(SHIFT * (1 - t));
        });
        Timeline timeline = new Timeline(new KeyFrame(
                javafx.util.Duration.millis(ENTER_MS),
                new KeyValue(progress, 1, EASE_OUT)));
        timeline.setOnFinished(e -> {
            node.setOpacity(1);
            node.setTranslateY(0);
            node.setEffect(null);
            node.getProperties().remove("motion-in");
        });
        node.getProperties().put("motion-in", timeline);
        timeline.play();
    }

    /** 退场：短距离位移 + 淡出 + 模糊，绝不飞出屏幕。 */
    public static void fadeOutSoft(Node node, Runnable onDone) {
        if (node == null) {
            if (onDone != null) {
                onDone.run();
            }
            return;
        }
        if (reduced()) {
            node.setOpacity(0);
            if (onDone != null) {
                onDone.run();
            }
            return;
        }
        stop(node, "motion-out");
        GaussianBlur blur = new GaussianBlur(0);
        node.setEffect(blur);
        javafx.beans.property.DoubleProperty progress =
                new javafx.beans.property.SimpleDoubleProperty(0);
        progress.addListener((o, a, b) -> {
            double t = b.doubleValue();
            node.setOpacity(1 - t);
            node.setTranslateY(SHIFT * 0.6 * t);
            blur.setRadius(3 * t);
        });
        Timeline timeline = new Timeline(new KeyFrame(
                javafx.util.Duration.millis(EXIT_MS),
                new KeyValue(progress, 1, EASE_OUT)));
        timeline.setOnFinished(e -> {
            node.setEffect(null);
            node.setTranslateY(0);
            node.getProperties().remove("motion-out");
            if (onDone != null) {
                onDone.run();
            }
        });
        node.getProperties().put("motion-out", timeline);
        timeline.play();
    }

    /** 图标切换：交叉淡化 + 缩放模糊，禁止硬切。 */
    public static void crossFadeIcons(Node oldIcon, Node newIcon) {
        if (newIcon == null) {
            return;
        }
        if (reduced() || oldIcon == null) {
            if (oldIcon != null) {
                oldIcon.setOpacity(0);
                oldIcon.setVisible(false);
            }
            newIcon.setOpacity(1);
            newIcon.setVisible(true);
            newIcon.setScaleX(1);
            newIcon.setScaleY(1);
            return;
        }
        newIcon.setVisible(true);
        newIcon.setOpacity(0);
        newIcon.setScaleX(0.92);
        newIcon.setScaleY(0.92);
        GaussianBlur blur = new GaussianBlur(3);
        newIcon.setEffect(blur);

        javafx.beans.property.DoubleProperty progress =
                new javafx.beans.property.SimpleDoubleProperty(0);
        progress.addListener((o, a, b) -> {
            double t = b.doubleValue();
            newIcon.setOpacity(t);
            if (oldIcon != null) {
                oldIcon.setOpacity(1 - t);
                oldIcon.setScaleX(1 - 0.08 * t);
                oldIcon.setScaleY(1 - 0.08 * t);
            }
            newIcon.setScaleX(0.92 + 0.08 * t);
            newIcon.setScaleY(0.92 + 0.08 * t);
            blur.setRadius(3 * (1 - t));
        });
        Timeline timeline = new Timeline(new KeyFrame(
                javafx.util.Duration.millis(ICON_MS),
                new KeyValue(progress, 1, EASE_OUT)));
        timeline.setOnFinished(e -> {
            newIcon.setEffect(null);
            newIcon.setOpacity(1);
            newIcon.setScaleX(1);
            newIcon.setScaleY(1);
            if (oldIcon != null) {
                oldIcon.setOpacity(0);
                oldIcon.setVisible(false);
            }
        });
        timeline.play();
    }
}
