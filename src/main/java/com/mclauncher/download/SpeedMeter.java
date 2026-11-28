package com.mclauncher.download;

import java.util.concurrent.atomic.AtomicLong;

/** 全局下载速度计：累计字节 + 滚动窗口计算瞬时速度。 */
public final class SpeedMeter {

    private static final AtomicLong TOTAL = new AtomicLong();
    private static final AtomicLong WINDOW_START_BYTES = new AtomicLong();
    private static volatile long windowStartAt = System.currentTimeMillis();
    private static volatile double lastBps = 0;

    private SpeedMeter() {
    }

    public static void addBytes(long n) {
        if (n > 0) {
            TOTAL.addAndGet(n);
        }
    }

    /** 当前瞬时速度（字节/秒），每 500ms 采样一次窗口 */
    public static double bytesPerSecond() {
        long now = System.currentTimeMillis();
        long elapsed = now - windowStartAt;
        if (elapsed >= 500) {
            long total = TOTAL.get();
            long delta = total - WINDOW_START_BYTES.getAndSet(total);
            lastBps = delta * 1000.0 / elapsed;
            windowStartAt = now;
        }
        return lastBps;
    }

    /** 重置（新的下载批次开始时调用，避免上一批速度残留） */
    public static void reset() {
        WINDOW_START_BYTES.set(TOTAL.get());
        windowStartAt = System.currentTimeMillis();
        lastBps = 0;
    }

    /** 按设置的单位格式化速度 */
    public static String format(double bps) {
        return format(bps, com.mclauncher.config.LauncherConfig.speedUnitStatic());
    }

    public static String format(double bps, String unit) {
        if (bps <= 0) {
            return "—";   // 没有数据传输时不要假装 0 KB/s
        }
        if ("mbps".equals(unit)) {
            return String.format("%.1f Mbps", bps * 8 / 1_000_000.0);
        }
        if ("mib".equals(unit)) {
            if (bps >= 1024 * 1024) {
                return String.format("%.1f MiB/s", bps / (1024 * 1024));
            }
            return String.format("%.0f KiB/s", bps / 1024);
        }
        if (bps >= 1024 * 1024) {
            return String.format("%.1f MB/s", bps / (1024 * 1024));
        }
        return String.format("%.0f KB/s", bps / 1024);
    }
}
