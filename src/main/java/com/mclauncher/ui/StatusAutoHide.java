package com.mclauncher.ui;

import javafx.application.Platform;
import javafx.scene.control.Label;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * 状态小字自动消失：
 * 崩溃相关（文本含"崩溃"）保留 10 秒，其余状态 5 秒后清空。
 * 同一个 Label 上新的状态会取消上一次的定时，避免旧定时清掉新文案。
 */
public final class StatusAutoHide {

    private static final ScheduledExecutorService SCHEDULER =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "status-autohide");
                t.setDaemon(true);
                return t;
            });

    private StatusAutoHide() {
    }

    public static void install(Label label) {
        if (label == null) {
            return;
        }
        final ScheduledFuture<?>[] pending = new ScheduledFuture<?>[1];
        label.textProperty().addListener((obs, oldText, newText) -> {
            if (pending[0] != null) {
                pending[0].cancel(false);
                pending[0] = null;
            }
            if (newText == null || newText.isBlank()) {
                return;
            }
            long seconds = newText.contains("崩溃") ? 10 : 5;
            pending[0] = SCHEDULER.schedule(() -> Platform.runLater(() -> {
                // 只有文本没被别人改过才清空
                if (newText.equals(label.getText())) {
                    label.setText("");
                }
            }), seconds, TimeUnit.SECONDS);
        });
    }
}
