package com.mclauncher.core;


/**
 * 统一任务模型：下载、安装、导入、更新共用一套"总量 + 已完成 + 取消"语义。
 * 进度百分比由 Task 自己算，UI 不再各自拼阶段权重。
 */
public final class Task {

    private final String title;
    private volatile double total;
    /** 已完成量用 double 保存：总量可能很小（如 1），整数会把 0.42 抹成 0 */
    private volatile double done;
    private volatile boolean cancelled;
    private volatile String message;

    public Task(String title, double total) {
        this.title = title;
        this.total = Math.max(1, total);
        this.message = title;
    }

    public String title() {
        return title;
    }

    /** 完成一部分工作（units 为同一量纲，例如文件数或字节数） */
    public synchronized void advance(double units) {
        done = Math.min(total, done + Math.max(0, units));
    }

    public void setMessage(String text) {
        this.message = text;
    }

    public String message() {
        return message == null ? title : message;
    }

    /** 扩充总量（例如 Forge 依赖数量在解析 installer 后才确定） */
    public synchronized void addTotal(double extra) {
        if (extra > 0) {
            total += extra;
        }
    }

    /** 直接按 0..1 设置进度（用于已经算好百分比的旧流程） */
    public synchronized void setProgress(double fraction) {
        done = Math.max(0, Math.min(1, fraction)) * total;
    }

    /** 0..1 */
    public double progress() {
        return Math.min(1.0, done / total);
    }

    public int percent() {
        return (int) Math.round(progress() * 100);
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public void cancel() {
        cancelled = true;
    }

    /** 长循环里调用：已取消则抛异常，让调用方在最近检查点退出 */
    public void checkCancelled() throws java.io.InterruptedIOException {
        if (cancelled) {
            throw new java.io.InterruptedIOException("任务已取消：" + title);
        }
    }
}
