package com.mclauncher.ui;

import javafx.animation.Animation;
import javafx.animation.AnimationTimer;
import javafx.scene.Node;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.DoublePredicate;
import java.util.function.DoubleUnaryOperator;

/**
 * 4.2 轻量动画引擎：AnimationTimer 驱动，内置 4 种缓动。
 * 提供淡入/位移动画与页面切换过渡支持，不依赖 Timeline，适合 JavaFX 轻量场景。
 * PCL 的 AnimationHelper 基于 VB 计时器实现，此处等价移植。
 *
 * 全局暂停：窗口失焦/最小化时调用 {@link #pauseAll()}，恢复时 {@link #resumeAll()}，
 * 避免后台空转吃 CPU。页面自行创建的循环 Timeline 可经 {@link #registerPausable(Animation)}
 * 纳入统一管理。
 */
public final class Animator {

    /** 缓动函数类型（3~4 个，含默认 linear 共 4 个）。 */
    public enum Easing {
        LINEAR(t -> t),
        EASE_OUT(t -> 1 - Math.pow(1 - t, 3)),
        EASE_IN_OUT(t -> t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2),
        EASE_OUT_BACK(t -> {
            double c1 = 1.70158;
            double c3 = c1 + 1;
            return 1 + c3 * Math.pow(t - 1, 3) + c1 * Math.pow(t - 1, 2);
        });

        private final DoubleUnaryOperator fn;

        Easing(DoubleUnaryOperator fn) {
            this.fn = fn;
        }

        public double apply(double t) {
            return fn.applyAsDouble(Math.max(0, Math.min(1, t)));
        }
    }

    /** 单个 AnimationTimer 动画运行体：支持暂停（记进度）与恢复（重建计时器续跑）。 */
    private static final class AnimatedRun {
        final long durationNanos;
        final Easing easing;
        final DoublePredicate onProgress;
        final Runnable onFinish;
        AnimationTimer timer;
        long startedNano;
        long elapsedNanos;

        AnimatedRun(long durationMillis, Easing easing, DoublePredicate onProgress, Runnable onFinish) {
            this.durationNanos = Math.max(1, durationMillis) * 1_000_000L;
            this.easing = easing;
            this.onProgress = onProgress;
            this.onFinish = onFinish;
        }

        void start() {
            if (timer != null) {
                return;
            }
            startedNano = System.nanoTime() - elapsedNanos;
            timer = new AnimationTimer() {
                @Override
                public void handle(long now) {
                    double t = (now - startedNano) / (double) durationNanos;
                    boolean keep = onProgress.test(easing.apply(t));
                    if (t >= 1.0 || !keep) {
                        stop();
                        timer = null;
                        ACTIVE.remove(AnimatedRun.this);
                        if (onFinish != null) {
                            onFinish.run();
                        }
                    }
                }
            };
            ACTIVE.add(this);
            timer.start();
        }

        void pause() {
            if (timer == null) {
                return;
            }
            elapsedNanos = Math.min(durationNanos, System.nanoTime() - startedNano);
            timer.stop();
            timer = null;
            // 保持留在 ACTIVE 中，恢复时 resumeAll 续跑
        }

        void resume() {
            start();
        }

        /** 直接跳到终态：停止计时器、移出 ACTIVE、执行完成回调。用于失焦/最小化时保证页面动画不留中间态残留。 */
        void finishNow() {
            if (timer != null) {
                timer.stop();
                timer = null;
            }
            ACTIVE.remove(this);
            if (onFinish != null) {
                onFinish.run();
            }
        }
    }

    private static final Set<AnimatedRun> ACTIVE = new HashSet<>();
    private static final Set<Animation> PAUSABLES = new HashSet<>();
    private static volatile boolean frozen = false;

    private Animator() {
    }

    /**
     * 在 durationMillis 内驱动 progress(0~1) 回调。
     *
     * @param onProgress 每帧回调（0~1 已应用缓动），返回 false 可提前终止
     * @param onFinish   结束后回调
     */
    public static void animate(long durationMillis, Easing easing,
                               DoublePredicate onProgress, Runnable onFinish) {
        AnimatedRun run = new AnimatedRun(durationMillis, easing, onProgress, onFinish);
        run.start();
        if (frozen) {
            // 窗口冻结期间新建的一次性动画同样直接到终态，不允许停在中间
            run.finishNow();
        }
    }

    private static final String ANIM_GEN = "acl.anim.generation";

    private static int bumpGeneration(Node node) {
        int next = currentGeneration(node) + 1;
        node.getProperties().put(ANIM_GEN, next);
        return next;
    }

    private static int currentGeneration(Node node) {
        Object v = node.getProperties().get(ANIM_GEN);
        return v instanceof Integer i ? i : 0;
    }

    /** 便捷：节点淡入（opacity 0→1）。 */
    public static void fadeIn(Node node, long durationMillis, Easing easing) {
        if (node == null) {
            return;
        }
        node.setOpacity(0);
        animate(durationMillis, easing, t -> {
            node.setOpacity(t);
            return true;
        }, null);
    }

    /** 便捷：节点从 offsetY 上移归位（translateY offset→0，配合 opacity）。 */
    public static void slideUp(Node node, double offsetY, long durationMillis, Easing easing) {
        if (node == null) {
            return;
        }
        bumpGeneration(node);   // 展开时作废尚未完成的收起动画
        node.setOpacity(0);
        node.setTranslateY(offsetY);
        animate(durationMillis, easing, t -> {
            node.setOpacity(t);
            node.setTranslateY(offsetY * (1 - t));
            return true;
        }, null);
    }

    /**
     * 折叠收起：淡出 + 轻微下坠，结束后再隐藏并复位。
     * 直接 setVisible(false) 会让收起变成"瞬间消失"，和展开的柔和感不匹配。
     */
    public static void collapse(Node node, double offsetY, long durationMillis, Easing easing,
                                Runnable onDone) {
        if (node == null) {
            return;
        }
        final double startY = node.getTranslateY();
        final int generation = bumpGeneration(node);
        animate(durationMillis, easing, t -> {
            node.setOpacity(1 - t);
            node.setTranslateY(startY + offsetY * t);
            return true;
        }, () -> {
            // 收起动画进行中被重新展开：本次收尾作废，避免把刚展开的内容又藏回去
            if (generation != currentGeneration(node)) {
                return;
            }
            node.setVisible(false);
            node.setManaged(false);
            node.setOpacity(1);
            node.setTranslateY(0);
            if (onDone != null) {
                onDone.run();
            }
        });
    }

    /**
     * 页面入场弹出动画（克制版）：淡入 + 自 15px 下方浮起 + 0.98→1.0 微缩放，200ms EASE_OUT。
     */
    public static void enterPop(Node node) {
        if (node == null) {
            return;
        }
        final double rise = 15.0;
        final double scale0 = 0.98;
        node.setOpacity(0);
        node.setTranslateY(rise);
        node.setScaleX(scale0);
        node.setScaleY(scale0);
        animate(200, Easing.EASE_OUT, t -> {
            node.setOpacity(t);
            node.setTranslateY(rise * (1 - t));
            node.setScaleX(scale0 + (1 - scale0) * t);
            node.setScaleY(scale0 + (1 - scale0) * t);
            return true;
        }, () -> {
            // 动画结束/中断强制归零全部位移与缩放，杜绝残留导致页面错位
            node.setTranslateX(0);
            node.setTranslateY(0);
            node.setScaleX(1);
            node.setScaleY(1);
            node.setOpacity(1);
        });
    }

    /**
     * 切换 contentPane 内容：立即替换节点（杜绝旧节点残留拦截点击/悬浮误触），
     * 新页面执行入场弹出动画。
     */
    public static void switchPage(javafx.scene.layout.StackPane pane, Node newNode) {
        if (pane == null || newNode == null) {
            return;
        }
        // 先置为"未入场"状态再挂载：否则第一帧可能先以全不透明度画出来，随后才开始动画
        if (!com.mclauncher.ui.CardAnimator.isReducedMotion()) {
            newNode.setOpacity(0);
            newNode.setTranslateY(9);
            newNode.setEffect(null);
        }
        pane.getChildren().clear();
        pane.getChildren().add(newNode);
        // 先强制完成一次 CSS + 布局，保证动画第一帧就已有内容
        // （否则新页面尚未布局、透明度又接近 0，会看到背景色空屏"白一下"）
        // 只做一次 applyCss（便宜）；不再同步 resize+layout，
        // 复杂页面（加载器选择/实例详情）在这里同步布局会阻塞一整帧以上，表现为"卡一下"
        if (newNode instanceof javafx.scene.Parent parent) {
            parent.applyCss();
        } else {
            newNode.applyCss();
        }
        // 页面切换：10px 上弹 + 淡入；起始透明度不从 0 起，避免首帧空白
        bumpGeneration(newNode);
        // 规范：可打断的过渡（新页面开始时旧动画被顶替），快起轻收
        long started = System.nanoTime();
        Motion.fadeInUp(newNode);
        // 性能探针：切换耗时可查 acl-cache/ui-timing.log
        if (Boolean.getBoolean("acl.ui.timing")) {
            try {
                java.nio.file.Files.writeString(
                        com.mclauncher.CachePaths.root().resolve("ui-timing.log"),
                        System.currentTimeMillis() + " switch=" + newNode.getClass().getSimpleName()
                                + " cost=" + ((System.nanoTime() - started) / 1_000_000) + "ms"
                                + System.lineSeparator(),
                        java.nio.file.StandardOpenOption.CREATE,
                        java.nio.file.StandardOpenOption.APPEND);
            } catch (Exception ignored) {
            }
        }
    }

    /** 兼容旧调用：同 switchPage。 */
    public static void crossFade(javafx.scene.layout.StackPane pane, Node newNode) {
        switchPage(pane, newNode);
    }

    /** 供 PageStack 使用的过渡回调。 */
    public static Consumer<Node> transition() {
        return node -> { /* 由 switchPage 显式处理 */ };
    }

    /** 注册一个可暂停的循环/长动画（Timeline 等），失焦暂停、恢复续播。 */
    public static void registerPausable(Animation animation) {
        if (animation != null) {
            PAUSABLES.add(animation);
            if (frozen) {
                animation.pause();
            }
        }
    }

    public static void unregisterPausable(Animation animation) {
        PAUSABLES.remove(animation);
    }

    /** 窗口失焦/最小化：一次性页面动画直接跳到终态（绝不允许卡在半透明/位移中间态），循环动画暂停，后台零空转。 */
    public static void pauseAll() {
        frozen = true;
        for (AnimatedRun run : new HashSet<>(ACTIVE)) {
            run.finishNow();
        }
        for (Animation a : PAUSABLES) {
            a.pause();
        }
    }

    /** 窗口恢复焦点/还原：仅恢复被暂停的循环/长动画（一次性动画已被 finishNow 终结）。 */
    public static void resumeAll() {
        frozen = false;
        for (Animation a : PAUSABLES) {
            a.play();
        }
    }
}
