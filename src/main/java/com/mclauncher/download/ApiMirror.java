package com.mclauncher.download;

/**
 * MCIM（mcmod-info-mirror）API 镜像开关。
 * 开启后把 Modrinth / CurseForge 的接口与文件 CDN 域名改写到 mod.mcimirror.top，
 * 结构与官方一致，失败时应由调用方回退官方源。
 */
public final class ApiMirror {

    public static final String MODRINTH_API = "https://mod.mcimirror.top/modrinth";
    public static final String CURSEFORGE_API = "https://mod.mcimirror.top/curseforge";
    public static final String CDN = "https://mod.mcimirror.top";

    private static volatile boolean enabled = true;

    private ApiMirror() {
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    /** 把官方地址改写为镜像地址；未开启或非官方域名时原样返回 */
    public static String rewrite(String url) {
        if (!enabled || url == null || url.isBlank()) {
            return url;
        }
        if (url.startsWith("https://api.modrinth.com")) {
            return MODRINTH_API + url.substring("https://api.modrinth.com".length());
        }
        if (url.startsWith("https://cdn.modrinth.com")) {
            return CDN + url.substring("https://cdn.modrinth.com".length());
        }
        if (url.startsWith("https://api.curseforge.com")) {
            return CURSEFORGE_API + url.substring("https://api.curseforge.com".length());
        }
        if (url.startsWith("https://edge.forgecdn.net")
                || url.startsWith("https://mediafilez.forgecdn.net")) {
            int idx = url.indexOf("/files/");
            return idx > 0 ? CDN + url.substring(idx) : url;
        }
        return url;
    }
}
