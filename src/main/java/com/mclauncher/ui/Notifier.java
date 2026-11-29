package com.mclauncher.ui;

import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;

import javax.imageio.ImageIO;

/** 系统托盘通知：下载完成时在任务栏气泡提醒（无需窗口在前台） */
public final class Notifier {

    private static TrayIcon trayIcon;
    private static boolean failed;

    private Notifier() {
    }

    /** 退出前移除托盘图标，否则 AWT 线程会让 javaw 进程一直存活 */
    public static synchronized void shutdown() {
        if (trayIcon != null) {
            try {
                SystemTray.getSystemTray().remove(trayIcon);
            } catch (Exception ignored) {
            }
            trayIcon = null;
        }
    }

    public static synchronized void notify(String title, String message) {
        if (failed || !SystemTray.isSupported()) {
            return;
        }
        try {
            if (trayIcon == null) {
                BufferedImage image = ImageIO.read(
                        Notifier.class.getResourceAsStream("/images/icon-64.png"));
                if (image == null) {
                    return;
                }
                trayIcon = new TrayIcon(image, "ACL 启动器");
                trayIcon.setImageAutoSize(true);
                SystemTray.getSystemTray().add(trayIcon);
            }
            trayIcon.displayMessage(title, message, TrayIcon.MessageType.INFO);
        } catch (Exception e) {
            failed = true;   // 无托盘环境时只失败一次，不打扰下载流程
        }
    }
}
