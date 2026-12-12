package com.mclauncher.config;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 多账号管理：新增 / 切换 / 删除离线账号，正版登录保留占位入口。
 * 账号列表与当前选中项随配置持久化到 launcher-config.json。
 */
public class AccountManager {

    private final LauncherConfig config;
    private final ConfigManager configManager;

    public AccountManager(LauncherConfig config, ConfigManager configManager) {
        this.config = config;
        this.configManager = configManager;
    }

    public List<Account> getAccounts() {
        return config.getAccounts();
    }

    /** 当前账号；无选中或选中失效时回退到第一个账号 */
    public Account getCurrent() {
        // 多开测试用：-Dacl.account=<玩家名> 指定本实例使用的账号（仅内存，不写配置）
        String forced = System.getProperty("acl.account");
        if (forced != null && !forced.isBlank()) {
            for (Account account : config.getAccounts()) {
                if (forced.equalsIgnoreCase(account.getName())) {
                    return account;
                }
            }
        }
        return find(config.getCurrentAccountId())
                .orElseGet(() -> config.getAccounts().isEmpty()
                        ? ensureDefaultAccount()
                        : config.getAccounts().get(0));
    }

    /** 新增离线账号（同名允许，UUID 按玩家名确定性生成） */
    public Account addOffline(String name) {
        Account account = new Account(
                UUID.randomUUID().toString(),
                name,
                "offline",
                UUID.nameUUIDFromBytes(("OfflinePlayer:" + name)
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString(),
                "0");
        config.getAccounts().add(account);
        if (config.getCurrentAccountId().isEmpty()) {
            config.setCurrentAccountId(account.getId());
        }
        configManager.save(config);
        return account;
    }

    /** 新增微软（正版）账号；refreshToken 持久化以支持静默刷新（5.2） */
    public Account addMicrosoft(String name, String uuid, String accessToken,
                                String refreshToken) {
        // 同一 UUID 视为同一账号：重新登录时更新令牌，不再追加重复项
        for (Account existing : config.getAccounts()) {
            if ("microsoft".equals(existing.getType())
                    && existing.getUuid() != null && existing.getUuid().equalsIgnoreCase(uuid)) {
                existing.setName(name);
                existing.setAccessToken(accessToken);
                existing.setRefreshToken(refreshToken);
                existing.setNeedsRelogin(false);
                configManager.save(config);
                return existing;
            }
        }
        Account account = new Account(
                UUID.randomUUID().toString(),
                name,
                "microsoft",
                uuid,
                accessToken,
                refreshToken);
        config.getAccounts().add(account);
        if (config.getCurrentAccountId().isEmpty()) {
            config.setCurrentAccountId(account.getId());
        }
        configManager.save(config);
        return account;
    }

    /** 新增皮肤站（authlib-injector / Yggdrasil）账号 */
    public Account addAuthlib(String name, String uuid, String accessToken, String server) {
        Account account = new Account(
                UUID.randomUUID().toString(),
                name,
                "authlib",
                uuid,
                accessToken,
                "");
        account.setAuthServer(server);
        config.getAccounts().add(account);
        if (config.getCurrentAccountId().isEmpty()) {
            config.setCurrentAccountId(account.getId());
        }
        configManager.save(config);
        return account;
    }

    /** 切换当前账号 */
    /** 更新账号令牌（皮肤上传前的静默刷新会滚动更换 token） */
    public void updateTokens(String accountId, String accessToken, String refreshToken) {
        for (Account a : getAccounts()) {
            if (a.getId().equals(accountId)) {
                a.setAccessToken(accessToken);
                a.setNeedsRelogin(false);
                if (refreshToken != null && !refreshToken.isBlank()) {
                    a.setRefreshToken(refreshToken);
                }
            }
        }
        configManager.save(config);
    }

    public void switchTo(String accountId) {
        find(accountId).ifPresent(a -> {
            config.setCurrentAccountId(accountId);
            configManager.save(config);
        });
    }

    /** 删除账号；若删除的是当前账号，则自动切换到第一个剩余账号 */
    public void remove(String accountId) {
        config.getAccounts().removeIf(a -> a.getId().equals(accountId));
        if (config.getCurrentAccountId().equals(accountId)) {
            config.setCurrentAccountId(config.getAccounts().isEmpty()
                    ? "" : config.getAccounts().get(0).getId());
        }
        configManager.save(config);
    }

    /** 设置账号自定义小字（空串视为清除自定义，回退到类型默认值） */
    public void setSubtitle(String accountId, String subtitle) {
        find(accountId).ifPresent(a -> {
            a.setSubtitle(subtitle == null || subtitle.isBlank() ? null : subtitle.trim());
            configManager.save(config);
        });
    }

    /** 设置账号自定义头像路径（空串视为清除自定义头像） */
    public void setAvatar(String accountId, String avatarPath) {
        find(accountId).ifPresent(a -> {
            a.setAvatarPath(avatarPath == null || avatarPath.isBlank() ? null : avatarPath);
            configManager.save(config);
        });
    }

    private Optional<Account> find(String id) {
        return config.getAccounts().stream()
                .filter(a -> a.getId().equals(id))
                .findFirst();
    }

    /** 无任何账号时自动创建默认离线账号 */
    private Account ensureDefaultAccount() {
        return addOffline("Steve");
    }
}
