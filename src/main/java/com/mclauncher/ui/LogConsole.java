package com.mclauncher.ui;

import com.mclauncher.AppInfo;
import com.mclauncher.core.LogSanitizer;
import javafx.application.Platform;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.StackPane;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * 启动日志控制台（4.6 日志分级着色 + 5.4 登录信息脱敏）。
 * 外层为透明 StackPane：内部 ScrollPane 挂 .log-console/.panel-card 白卡，
 * 通过 UiUtils.wrapWithShadow 垫 Shape 伪阴影（Effect / 负 insets 均不可用）。
 * 保持原 API（appendLine / setPrefHeight / VBox.setVgrow 等）供页面直接使用。
 */
public class LogConsole extends StackPane {

    public enum Level {
        INFO, OK, ERR, WARN
    }

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final TextFlow flow = new TextFlow();
    private final ScrollPane scroll = new ScrollPane();

    public LogConsole() {
        scroll.getStyleClass().addAll("log-console", "panel-card");
        flow.getStyleClass().add("log-flow");
        scroll.setContent(flow);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        StackPane wrapper = UiUtils.wrapWithShadow(scroll, 16);
        getChildren().add(wrapper);
        appendLine(AppInfo.SHORT + " 就绪，选择版本后点击「启动游戏」。");
    }

    public void appendLine(String line) {
        appendLine(line, detect(line));
    }

    public void appendLine(String line, Level level) {
        String safe = LogSanitizer.sanitize(line);
        Platform.runLater(() -> {
            Text t = new Text(String.format("[%s] %s%n",
                    LocalTime.now().format(TIME), safe));
            t.getStyleClass().add("log-" + level.name().toLowerCase(Locale.ROOT));
            flow.getChildren().add(t);
            if (flow.getChildren().size() > 5000) {
                flow.getChildren().remove(0, 2500);
            }
            scroll.setVvalue(1.0);
        });
    }

    private Level detect(String line) {
        if (line.contains("启动失败") || line.contains("Exception") || line.contains("错误")
                || line.contains("Failed") || line.contains("Error")) {
            return Level.ERR;
        }
        if (line.contains("成功") || line.contains("完成") || line.contains("就绪")
                || line.contains("Done")) {
            return Level.OK;
        }
        if (line.contains("警告") || line.contains("WARN")) {
            return Level.WARN;
        }
        return Level.INFO;
    }
}
