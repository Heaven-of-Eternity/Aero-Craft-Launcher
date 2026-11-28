package com.mclauncher.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * 进程管理：启动 Java 子进程，持续读取输出并逐行回调。
 * 输出流采用合并模式（stdout + stderr），避免死锁。
 * 1.5：onExitCode 在进程真正退出后回调退出码（供崩溃判定）。
 */
public class ProcessManager {

    private Process process;
    private volatile boolean running = false;

    /**
     * 启动进程（异步）。
     *
     * @param command        完整启动命令
     * @param outputConsumer 输出行回调（可能在后台线程触发，调用方需自行切 UI 线程）
     * @param onExit         进程退出回调（兼容旧调用）
     */
    public void launch(List<String> command, Consumer<String> outputConsumer, Runnable onExit) {
        launchWithExitCode(command, outputConsumer, code -> {
            if (onExit != null) {
                onExit.run();
            }
        });
    }

    /** 游戏运行目录 */
    public void setWorkDir(java.nio.file.Path dir) {
        this.workDir = dir;
    }

    private java.nio.file.Path workDir;

    /**
     * 启动进程（异步），进程退出后回调退出码（非 0 视为崩溃候选）。
     *
     * @param onExitCode 退出码回调（int：退出码；启动失败或中断为 -1）
     */
    public void launchWithExitCode(List<String> command, Consumer<String> outputConsumer,
                                   Consumer<Integer> onExitCode) {
        List<String> cmd = new java.util.ArrayList<>(command);
        // JVM 原生崩溃（jvm.dll）默认不一定留下日志；显式指定 ErrorFile 方便定位
        if (workDir != null && !cmd.isEmpty()) {
            String errorFile = "-XX:ErrorFile="
                    + workDir.resolve("hs_err_pid%p.log").toAbsolutePath();
            if (!cmd.contains(errorFile)) {
                cmd.add(1, errorFile);
            }
        }
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        // 游戏工作目录固定到 .minecraft：否则会继承启动器的 bin 目录，
        // 把 logs/latest.log 写进安装包，导致后续构建无法覆盖文件
        if (workDir != null && java.nio.file.Files.isDirectory(workDir)) {
            pb.directory(workDir.toFile());
        }
        try {
            process = pb.start();
            running = true;
            CompletableFuture.supplyAsync(() -> {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        outputConsumer.accept(line);
                    }
                } catch (IOException e) {
                    outputConsumer.accept("[进程输出读取失败] " + e.getMessage());
                }
                int code = -1;
                try {
                    code = process.waitFor();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    code = -1;
                } finally {
                    running = false;
                    if (onExitCode != null) {
                        onExitCode.accept(code);
                    }
                }
                return code;
            });
        } catch (IOException e) {
            outputConsumer.accept("[启动失败] " + e.getMessage());
            if (onExitCode != null) {
                onExitCode.accept(-1);
            }
        }
    }

    public boolean isRunning() {
        return running;
    }

    /** 请求停止游戏进程 */
    public void stop() {
        if (process != null && process.isAlive()) {
            process.destroy();
        }
    }
}
