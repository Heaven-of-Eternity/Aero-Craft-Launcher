package com.mclauncher.config;

/** 下载速度单位 */
public enum SpeedUnit {
    AUTO("自动（KB/s · MB/s）", "auto"),
    MIB("MiB/s", "mib"),
    MBPS("Mbps", "mbps");

    private final String label;
    private final String key;

    SpeedUnit(String label, String key) {
        this.label = label;
        this.key = key;
    }

    public String label() {
        return label;
    }

    public String key() {
        return key;
    }

    public static SpeedUnit from(String key) {
        for (SpeedUnit u : values()) {
            if (u.key.equals(key)) {
                return u;
            }
        }
        return AUTO;
    }
}
