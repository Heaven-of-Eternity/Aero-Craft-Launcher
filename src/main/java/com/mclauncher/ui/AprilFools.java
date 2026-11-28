package com.mclauncher.ui;

import com.mclauncher.config.LauncherConfig;

/** 愚人节彩蛋开关：4 月 1 日自动生效，设置里可关闭，也可用 -Dacl.aprilfools=true 强制开启测试。 */
public final class AprilFools {

    private AprilFools() {
    }

    public static boolean active(LauncherConfig config) {
        if (config != null && config.isDisableAprilFools()) {
            return false;
        }
        if (Boolean.getBoolean("acl.aprilfools")) {
            return true;
        }
        java.time.LocalDate today = java.time.LocalDate.now();
        return today.getMonthValue() == 4 && today.getDayOfMonth() == 1;
    }
}
