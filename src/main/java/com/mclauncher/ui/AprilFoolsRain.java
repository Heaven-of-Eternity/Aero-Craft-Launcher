package com.mclauncher.ui;

import javafx.animation.AnimationTimer;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.text.Font;

import java.util.ArrayList;
import java.util.List;

/** 愚人节：屏幕上缓慢飘落的图标雨（只做视觉彩蛋，不拦鼠标）。 */
public final class AprilFoolsRain extends Canvas {

    private static final String[] ICONS = {"🎉", "🐟", "🧨", "🪄", "🍰", "🎈"};
    private final List<Flake> flakes = new ArrayList<>();
    private final AnimationTimer timer;

    private static final class Flake {
        double x, y, vy, drift, phase, size;
        String icon;
    }

    public AprilFoolsRain() {
        setMouseTransparent(true);
        setOpacity(0.85);
        widthProperty().addListener((o, a, b) -> reset());
        heightProperty().addListener((o, a, b) -> reset());
        timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                render();
            }
        };
        timer.start();
        reset();
    }

    /** 停止动画（切走页面时可调用，避免持续耗电） */
    public void stop() {
        timer.stop();
    }

    private void reset() {
        flakes.clear();
        double w = Math.max(getWidth(), 900);
        for (int i = 0; i < 26; i++) {
            Flake f = new Flake();
            f.icon = ICONS[i % ICONS.length];
            f.x = Math.random() * w;
            f.y = Math.random() * 700;
            f.vy = 14 + Math.random() * 26;
            f.drift = 8 + Math.random() * 18;
            f.phase = Math.random() * Math.PI * 2;
            f.size = 12 + Math.random() * 12;
            flakes.add(f);
        }
    }

    private void render() {
        GraphicsContext g = getGraphicsContext2D();
        double w = getWidth();
        double h = getHeight();
        g.clearRect(0, 0, w, h);
        double t = System.nanoTime() / 1_000_000_000.0;
        for (Flake f : flakes) {
            f.y += f.vy * (1.0 / 60);
            if (f.y > h + 20) {
                f.y = -20;
                f.x = Math.random() * w;
            }
            double x = f.x + Math.sin(t * 0.6 + f.phase) * f.drift;
            g.setFont(Font.font(f.size));
            g.fillText(f.icon, x, f.y);
        }
    }
}
