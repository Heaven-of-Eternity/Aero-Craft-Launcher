package com.mclauncher.auth;

import com.mclauncher.config.Account;

import java.io.IOException;

/**
 * 认证模块门面：根据账号类型选择离线或正版（微软）认证策略。
 * 正版登录已实装 Device Code OAuth 全流程（5.2）。
 */
public class AuthService {

    private final OfflineAuth offlineAuth = new OfflineAuth();
    private final MojangAuth mojangAuth = new MojangAuth();

    /** 按配置的认证方式执行认证（兼容旧 authType 配置） */
    public AuthResult authenticate(String type, String username) {
        try {
            return switch (type) {
                case "microsoft" -> mojangAuth.loginMicrosoft(new MicrosoftAuthenticator.DeviceCodeCallback() {
                    @Override
                    public void onDeviceCode(MicrosoftAuthenticator.DeviceCodeInfo info) {
                        // 旧配置无 UI 回调上下文，静默处理；新账号流程走 authenticate(Account)
                    }

                    @Override
                    public void onStatus(String message) {
                        // 静默
                    }
                });
                case "mojang" -> offlineAuth.login(username);
                default -> offlineAuth.login(username);
            };
        } catch (IOException e) {
            throw new RuntimeException("认证失败：" + e.getMessage(), e);
        }
    }

    /** 按账号模型执行认证；微软账号优先 refreshToken 静默刷新 */
    public AuthResult authenticate(Account account) {
        try {
            if ("authlib".equals(account.getType())) {
                // 皮肤站账号：先用 refreshToken 语义的 accessToken 续期，失败则沿用旧令牌
                String server = account.getAuthServer();
                String token = account.getAccessToken();
                try {
                    var session = LittleSkinService.refresh(server, token);
                    token = session.accessToken();
                    account.setAccessToken(token);
                    account.setUuid(session.uuid());
                    account.setName(session.name());
                } catch (Exception ignored) {
                    // 续期失败：令牌可能仍有效，交给游戏端判断
                }
                return new AuthResult(account.getName(), account.getUuid(), token, "mojang");
            }
            return "microsoft".equals(account.getType())
                    ? mojangAuth.login(account)
                    : offlineAuth.login(account.getName());
        } catch (IOException e) {
            throw new RuntimeException("认证失败：" + e.getMessage(), e);
        }
    }
}
