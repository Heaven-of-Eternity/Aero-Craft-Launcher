package com.mclauncher.auth;

/**
 * 认证结果：启动游戏所需的身份信息。
 */
public record AuthResult(String username, String uuid, String accessToken, String userType) {
}
