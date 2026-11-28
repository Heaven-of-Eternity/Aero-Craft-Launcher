package com.mclauncher.ui;

import javafx.animation.AnimationTimer;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.ScrollEvent;

/**
 * 平滑滚动：滚轮事件不直接改 vvalue，而是改"目标值"，
 * 由 AnimationTimer 每帧向目标逼近（指数阻尼），形成惯性 + 收尾减速。
 */
public final class SmoothScroll {

    /** 每帧逼近比例：越大越跟手，越小越"飘" */
    private static final double DAMPING = 0.3;
    /** 速度保留率：松手后每帧衰减，形成惯性滑行 */
    private static final double INERTIA = 0.86;
    /** 速度低于该值即停止滑行 */
    private static final double MIN_VELOCITY = 0.0004;
    /** 每格滚轮滚动的屏幕比例系数 */
    private static final double WHEEL_FACTOR = 2.2;

    private SmoothScroll() {
    }

    public static void install(ScrollPane pane) {
        if (pane == null || Boolean.TRUE.equals(pane.getProperties().get("acl.smooth"))) {
            return;
        }
        pane.getProperties().put("acl.smooth", Boolean.TRUE);

        // 物理模型：位置 + 速度。滚轮只加"速度"，之后每帧积分并按阻尼衰减，
        // 不再像过去那样"追目标值"，因此起步不会一下跳很远，收尾也不会顿。
        double[] position = {pane.getVvalue()};
        double[] velocity = {0};
        AnimationTimer[] timer = new AnimationTimer[1];

        pane.addEventFilter(ScrollEvent.SCROLL, e -> {
            if (e.getDeltaY() == 0 || pane.getContent() == null) {
                return;
            }
            double contentH = pane.getContent().getBoundsInLocal().getHeight();
            double viewH = pane.getViewportBounds().getHeight();
            double range = contentH - viewH;
            if (range <= 1) {
                return;
            }
            // 一格滚轮 ≈ 46px，按内容行程换算成 vvalue 增量；限制极端值，长列表也不至于飞掉
            double step = Math.max(0.04, Math.min(0.45, 170.0 / range));
            double dir = e.getDeltaY() > 0 ? -1 : 1;
            // 初始速度取 step 的 (1-decay) 倍：整段滑行总位移 ≈ 一格 46px，
            // 分摊到约 0.6 秒里，所以起步轻、收尾软
            velocity[0] = velocity[0] * 0.3 + dir * step * 0.25;

            if (timer[0] == null) {
                timer[0] = new AnimationTimer() {
                    @Override
                    public void handle(long now) {
                        position[0] = Math.max(0, Math.min(1, position[0] + velocity[0]));
                        if (position[0] <= 0 || position[0] >= 1) {
                            velocity[0] = 0;   // 触底即停，避免边缘抖动
                        }
                        pane.setVvalue(position[0]);
                        velocity[0] *= 0.78;   // 惯性衰减：滑行更短、更快停住（手感更跟手）
                        if (Math.abs(velocity[0]) < 0.0006) {
                            velocity[0] = 0;
                            stop();
                        }
                    }
                };
            }
            timer[0].start();
            e.consume();
        });
    }
}
