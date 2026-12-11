package com.mclauncher.config;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 账号令牌的本地加密：AES-GCM，密钥由「计算机名 + 用户名 + 固定盐」派生。
 *
 * <p>目的：配置被单独拷走时令牌不可直接读取。注意这不是强安全边界——
 * 同机同用户的程序仍可推导出密钥；要更强需接入 Windows DPAPI/凭据管理器。</p>
 */
public final class TokenCipher {

    private static final String PREFIX = "enc:v1:";
    private static final byte[] SALT = "ACL-token-v1".getBytes(StandardCharsets.UTF_8);

    private TokenCipher() {
    }

    public static boolean isEncrypted(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    public static String encrypt(String plain) {
        if (plain == null || plain.isBlank() || isEncrypted(plain)) {
            return plain;
        }
        try {
            byte[] iv = new byte[12];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            byte[] encoded = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + encoded.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(encoded, 0, out, iv.length, encoded.length);
            return PREFIX + Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            // 绝不回退明文：写盘前失败必须让调用方中止保存
            throw new IllegalStateException("令牌加密失败，已中止保存", e);
        }
    }

    /** 解密；没有前缀（旧明文）原样返回 */
    public static String decrypt(String value) {
        if (!isEncrypted(value)) {
            return value;
        }
        try {
            byte[] all = Base64.getDecoder().decode(value.substring(PREFIX.length()));
            byte[] iv = java.util.Arrays.copyOfRange(all, 0, 12);
            byte[] body = java.util.Arrays.copyOfRange(all, 12, all.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(body), StandardCharsets.UTF_8);
        } catch (Exception e) {
            // 返回 null：调用方保留原密文，不能把账号令牌清空
            return null;
        }
    }

    private static SecretKeySpec key() throws Exception {
        String material = System.getenv().getOrDefault("COMPUTERNAME", "pc") + "|"
                + System.getenv().getOrDefault("USERNAME", "user");
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(material.getBytes(StandardCharsets.UTF_8));
        byte[] key = digest.digest(SALT);
        return new SecretKeySpec(key, "AES");
    }
}
