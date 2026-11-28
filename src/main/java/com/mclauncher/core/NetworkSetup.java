package com.mclauncher.core;

import com.mclauncher.config.LauncherConfig;
import com.mclauncher.download.DownloadManager;

/** 把设置里的下载源 / 代理应用到运行环境（可被单测直接调用）。 */
public final class NetworkSetup {

    private NetworkSetup() {
    }

    /** @return 实际生效的代理描述，便于日志与验证 */
    public static String apply(LauncherConfig config) {
        String mode = config.getProxyMode();
        String host = config.getProxyHost();
        int port = config.getProxyPort();
        String applied = mode;

        clear();
        if (("http".equals(mode) || "socks".equals(mode))
                && host != null && !host.isBlank() && port > 0) {
            if ("socks".equals(mode)) {
                System.setProperty("socksProxyHost", host);
                System.setProperty("socksProxyPort", String.valueOf(port));
            } else {
                System.setProperty("http.proxyHost", host);
                System.setProperty("http.proxyPort", String.valueOf(port));
                System.setProperty("https.proxyHost", host);
                System.setProperty("https.proxyPort", String.valueOf(port));
            }
            if (config.isProxyAuth()) {
                System.setProperty("http.proxyUser", config.getProxyUser());
                System.setProperty("http.proxyPassword", config.getProxyPass());
            }
            applied = mode + "://" + host + ":" + port;
        }

        DownloadManager.Mirror mirror = switch (config.getMirror()) {
            case "mojang" -> DownloadManager.Mirror.MOJANG;
            default -> DownloadManager.Mirror.BMCLAPI;
        };
        DownloadManager.setDefaultMirror(mirror);
        DownloadManager.setVersionListSource(config.getVersionListSource());
        com.mclauncher.download.ApiMirror.setEnabled(config.isUseApiMirror());
        DownloadManager.configureThreads(config.getDownloadThreads());
        // 把速度单位同步给下载速度显示
        config.setSpeedUnit(config.getSpeedUnit());
        return applied;
    }

    private static void clear() {
        System.clearProperty("http.proxyHost");
        System.clearProperty("http.proxyPort");
        System.clearProperty("https.proxyHost");
        System.clearProperty("https.proxyPort");
        System.clearProperty("socksProxyHost");
        System.clearProperty("socksProxyPort");
        System.clearProperty("http.proxyUser");
        System.clearProperty("http.proxyPassword");
    }
}
