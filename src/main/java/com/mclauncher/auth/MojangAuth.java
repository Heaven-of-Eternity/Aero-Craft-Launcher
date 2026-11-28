package com.mclauncher.auth;

import com.mclauncher.config.Account;

import java.io.IOException;

/**
 * 正版登录实现（5.2）：微软 Device Code OAuth 全流程。
 * 委托 {@link MicrosoftAuthenticator} 完成设备码登录与静默刷新，
 * 替换原占位实现。
 */
public class MojangAuth {

    private final MicrosoftAuthenticator authenticator = new MicrosoftAuthenticator();

    /**
     * 设备码登录入口（阻塞直到完成/失败）。回调负责展示验证码与进度，
     * 调用方需自行切换到 UI 线程。
     *
     * @return 登录成功后的认证结果
     */
    public AuthResult loginMicrosoft(MicrosoftAuthenticator.DeviceCodeCallback callback)
            throws IOException {
        return authenticator.loginWithDeviceCode(callback);
    }

    /**
     * 使用已保存账号登录：优先 refreshToken 静默刷新，失败回退已存 accessToken。
     */
    public AuthResult login(Account account) throws IOException {
        return authenticator.loginAccount(account, new MicrosoftAuthenticator.DeviceCodeCallback() {
            @Override
            public void onDeviceCode(MicrosoftAuthenticator.DeviceCodeInfo info) {
                // 无 UI 回调场景静默处理（日志由调用方按需输出）
            }

            @Override
            public void onStatus(String message) {
                // 静默
            }
        });
    }

    /** 兼容旧签名：无账号上下文的登录不再支持（占位已替换） */
    public AuthResult login(String username) {
        throw new UnsupportedOperationException(
                "微软登录需要账号上下文，请使用 login(Account) 或 loginMicrosoft(callback)");
    }
}
