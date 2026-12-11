package com.mclauncher.config;

/**
 * 账号模型：离线账号与正版（微软）账号统一表示。
 * 微软账号额外保存 refreshToken 以支持静默刷新（5.2）。
 */
public class Account {

    /** 本地唯一 id（随机 UUID） */
    private String id;
    /** 玩家名 */
    private String name;
    /** 账号类型：offline / microsoft */
    private String type;
    /** 离线 UUID（离线账号生成；正版登录后替换为服务器 UUID） */
    private String uuid;
    /** accessToken（离线模式为占位值） */
    private String accessToken;
    /** 微软 OAuth refreshToken（仅 microsoft 类型使用，用于静默刷新） */
    private String refreshToken;
    /** 令牌解密失败：仅内存标记，不写盘 */
    private transient boolean needsRelogin;
    /** 用户自定义小字（导航栏账号区第二行）；null/空时按类型取默认值 */
    private String subtitle;
    /** 自定义头像图片绝对路径（离线账号）；null/空表示使用默认占位 */
    private String avatarPath;
    /** 皮肤站 API 根地址（仅 authlib 类型使用） */
    private String authServer;

    public Account() {
    }

    public Account(String id, String name, String type, String uuid, String accessToken) {
        this(id, name, type, uuid, accessToken, "");
    }

    public Account(String id, String name, String type, String uuid,
                   String accessToken, String refreshToken) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.uuid = uuid;
        this.accessToken = accessToken;
        this.refreshToken = refreshToken == null ? "" : refreshToken;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public String getUuid() { return uuid; }
    public void setUuid(String uuid) { this.uuid = uuid; }

    public String getAccessToken() { return accessToken; }
    public void setAccessToken(String accessToken) { this.accessToken = accessToken; }

    public boolean isNeedsRelogin() { return needsRelogin; }

    public void setNeedsRelogin(boolean needsRelogin) { this.needsRelogin = needsRelogin; }

    public String getRefreshToken() { return refreshToken == null ? "" : refreshToken; }
    public void setRefreshToken(String refreshToken) { this.refreshToken = refreshToken; }

    /** 小字；未自定义时按类型取默认：正版 → "正版账号"，离线 → "离线" */
    public String getSubtitle() {
        if (subtitle != null && !subtitle.isBlank()) {
            return subtitle;
        }
        return "microsoft".equals(type) ? "微软账户" : "离线账户";
    }
    public void setSubtitle(String subtitle) { this.subtitle = subtitle; }

    public String getAvatarPath() { return avatarPath == null ? "" : avatarPath; }

    public String getAuthServer() { return authServer == null ? "" : authServer; }
    public void setAuthServer(String authServer) { this.authServer = authServer; }
    public void setAvatarPath(String avatarPath) { this.avatarPath = avatarPath; }

    /** 用户可读的类型标签 */
    public String typeLabel() {
        return "microsoft".equals(type) ? "正版（微软）" : "离线";
    }
}
