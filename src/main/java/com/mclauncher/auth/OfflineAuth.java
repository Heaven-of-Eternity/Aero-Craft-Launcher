package com.mclauncher.auth;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * 离线认证：按经典算法生成确定性离线 UUID 与占位 accessToken。
 * userType 使用 "legacy" 与正版登录（"mojang"）区分。
 */
public class OfflineAuth {

    public AuthResult login(String username) {
        String uuid = UUID.nameUUIDFromBytes(
                ("OfflinePlayer:" + username).getBytes(StandardCharsets.UTF_8)).toString();
        return new AuthResult(username, uuid, "0", "legacy");
    }
}
