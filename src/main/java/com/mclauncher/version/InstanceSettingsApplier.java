package com.mclauncher.version;

import com.mclauncher.config.LauncherConfig;

/**
 * 把实例级设置临时应用到全局配置上，启动结束后还原。
 * 只在构建命令期间生效，不会写回 acl-config.json。
 */
public final class InstanceSettingsApplier {

    private InstanceSettingsApplier() {
    }

    public static Snapshot apply(LauncherConfig config, InstanceSettings s) {
        Snapshot old = new Snapshot(config.getJavaPath(), config.getMaxMemory(),
                config.getMinMemory(), config.getWindowWidth(), config.getWindowHeight(),
                config.getExtraJvmArgs(), config.getPreLaunchCommand());
        if (s == null) {
            return old;
        }
        if (!s.javaPath.isBlank()) {
            config.setJavaPath(s.javaPath);
        }
        if (s.maxMemory > 0) {
            config.setMaxMemory(s.maxMemory);
        }
        if (s.minMemory > 0) {
            config.setMinMemory(s.minMemory);
        }
        if (s.windowWidth > 0) {
            config.setWindowWidth(s.windowWidth);
        }
        if (s.windowHeight > 0) {
            config.setWindowHeight(s.windowHeight);
        }
        if (!s.extraJvmArgs.isBlank()) {
            String merged = config.getExtraJvmArgs().isBlank()
                    ? s.extraJvmArgs
                    : config.getExtraJvmArgs() + " " + s.extraJvmArgs;
            config.setExtraJvmArgs(merged);
        }
        if (!s.preLaunchCommand.isBlank()) {
            String merged = config.getPreLaunchCommand() == null
                    || config.getPreLaunchCommand().isBlank()
                    ? s.preLaunchCommand
                    : config.getPreLaunchCommand() + " && " + s.preLaunchCommand;
            config.setPreLaunchCommand(merged);
        }
        return old;
    }

    public record Snapshot(String javaPath, int maxMemory, int minMemory,
                           int windowWidth, int windowHeight,
                           String extraJvmArgs, String preLaunch) {

        public void restore(LauncherConfig config) {
            config.setJavaPath(javaPath);
            config.setMaxMemory(maxMemory);
            config.setMinMemory(minMemory);
            config.setWindowWidth(windowWidth);
            config.setWindowHeight(windowHeight);
            config.setExtraJvmArgs(extraJvmArgs);
            config.setPreLaunchCommand(preLaunch);
        }
    }
}
