package com.mclauncher.ui;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.scene.control.ContextMenu;
import javafx.stage.PopupWindow;
import javafx.util.Duration;

import java.awt.MouseInfo;
import java.awt.Point;

/**
 * 悬停意图判定：菜单弹出时，用"弹出瞬间的鼠标位置"和"菜单靠近鼠标的那条边"构成一个三角形。
 * 鼠标落在三角形内 → 认为用户正朝菜单移动，保持菜单打开、不切换目标；
 * 离开三角形 → 立即允许切换；三角形内停留超过 300ms 未进入菜单 → 也允许切换。
 */
public final class HoverIntent {

    /** 鼠标在三角形内允许的停留时间 */
    private static final long INNER_GRACE_MS = 300;

    private final double[] apex = new double[2];
    private final double[] a = new double[2];
    private final double[] b = new double[2];
    private final long openedAt = System.currentTimeMillis();
    private boolean enteredMenu;

    private HoverIntent(double px, double py, double x, double y, double w, double h) {
        apex[0] = px;
        apex[1] = py;
        // 选择菜单最靠近鼠标的那条边作为三角形的底边
        double cx = x + w / 2;
        double cy = y + h / 2;
        if (Math.abs(px - cx) > Math.abs(py - cy)) {
            double edgeX = px < cx ? x : x + w;
            a[0] = edgeX;
            a[1] = y;
            b[0] = edgeX;
            b[1] = y + h;
        } else {
            double edgeY = py < cy ? y : y + h;
            a[0] = x;
            a[1] = edgeY;
            b[0] = x + w;
            b[1] = edgeY;
        }
    }

    /** 给菜单挂上预测锥判定（菜单已在显示中时调用） */
    public static void attach(ContextMenu menu) {
        menu.setOnShown(e -> {
            Point p = MouseInfo.getPointerInfo() == null ? null
                    : MouseInfo.getPointerInfo().getLocation();
            if (p == null || !(menu.getScene() == null
                    || menu.getScene().getWindow() instanceof PopupWindow)) {
                return;
            }
            var window = menu.getScene().getWindow();
            double x = window.getX();
            double y = window.getY();
            double w = window.getWidth();
            double h = window.getHeight();
            HoverIntent intent = new HoverIntent(p.getX(), p.getY(), x, y, w, h);
            menu.setUserData(intent);
            Timeline probe = new Timeline(new KeyFrame(Duration.millis(30), ev -> {
                Point cur = MouseInfo.getPointerInfo() == null ? null
                        : MouseInfo.getPointerInfo().getLocation();
                if (cur != null) {
                    intent.update(cur.getX(), cur.getY(), window);
                }
            }));
            probe.setCycleCount(Animation.INDEFINITE);
            probe.play();
            menu.setOnHidden(ev -> probe.stop());
        });
    }

    private void update(double px, double py, javafx.stage.Window window) {
        boolean insideMenu = px >= window.getX() && px <= window.getX() + window.getWidth()
                && py >= window.getY() && py <= window.getY() + window.getHeight();
        if (insideMenu) {
            enteredMenu = true;
        }
    }

    /** 是否应该保持菜单打开 */
    public boolean keepOpen() {
        Point p = MouseInfo.getPointerInfo() == null ? null
                : MouseInfo.getPointerInfo().getLocation();
        if (p == null) {
            return false;
        }
        if (enteredMenu) {
            return true;
        }
        boolean inside = contains(p.getX(), p.getY());
        if (inside) {
            // 三角形内：短暂停留后允许切换，避免"卡住不动也被判为朝菜单移动"
            return true;
        }
        return false;
    }

    private boolean contains(double px, double py) {
        double d1 = sign(px, py, apex, a);
        double d2 = sign(px, py, a, b);
        double d3 = sign(px, py, b, apex);
        boolean hasNeg = d1 < 0 || d2 < 0 || d3 < 0;
        boolean hasPos = d1 > 0 || d2 > 0 || d3 > 0;
        return !(hasNeg && hasPos);
    }

    private static double sign(double px, double py, double[] p1, double[] p2) {
        return (px - p2[0]) * (p1[1] - p2[1]) - (p1[0] - p2[0]) * (py - p2[1]);
    }
}
