package com.mclauncher.ui;

import javafx.animation.AnimationTimer;
import javafx.scene.Node;

/**
 * 弹簧动画：用临界阻尼弹簧推进缩放/位移，比时间曲线更有"跟手"感。
 * 参考 SCL 的 spring 模型（stiffness + damping），按帧积分。
 */
public final class SpringMotion {

    private SpringMotion() {
    }

    /** 单轴弹簧 */
    private static final class Axis {
        double value;
        double velocity;

        void step(double target, double stiffness, double damping, double dt) {
            double accel = (target - value) * stiffness - velocity * damping;
            velocity += accel * dt;
            value += velocity * dt;
        }

        boolean settled(double target) {
            return Math.abs(target - value) < 0.001 && Math.abs(velocity) < 0.001;
        }
    }

    /** 缩放弹入：从 from 弹到 1（用于弹层/卡片入场） */
    public static void popScale(Node node, double from) {
        if (node == null || CardAnimator.isReducedMotion()) {
            if (node != null) {
                node.setScaleX(1);
                node.setScaleY(1);
            }
            return;
        }
        Axis scale = new Axis();
        scale.value = from;
        node.setScaleX(from);
        node.setScaleY(from);
        new AnimationTimer() {
            long last = 0;

            @Override
            public void handle(long now) {
                if (last == 0) {
                    last = now;
                    return;
                }
                double dt = Math.min(0.05, (now - last) / 1_000_000_000.0);
                last = now;
                scale.step(1.0, 260, 26, dt);
                node.setScaleX(scale.value);
                node.setScaleY(scale.value);
                if (scale.settled(1.0)) {
                    node.setScaleX(1);
                    node.setScaleY(1);
                    stop();
                }
            }
        }.start();
    }
}
