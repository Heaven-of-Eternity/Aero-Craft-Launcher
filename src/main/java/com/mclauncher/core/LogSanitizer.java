package com.mclauncher.core;

import java.util.regex.Pattern;

/**
 * 5.4 登录信息脱敏补齐。
 * 过滤 launchLog 中可能泄露的敏感信息：accessToken、refreshToken、邮箱前缀等。
 * PCL 侧通过正则对客户端启动日志做脱敏，此处为 Java 移植。
 */
public final class LogSanitizer {

    private static final Pattern TOKEN = Pattern.compile(
            "(?i)(access[_-]?token|refresh[_-]?token|token|bearer)\\s*[=: ]\\s*[\"']?[A-Za-z0-9._~+/=-]{8,}");
    private static final Pattern EMAIL = Pattern.compile(
            "(?i)([A-Za-z0-9._%+-]{2,})@([A-Za-z0-9.-]+\\.[A-Za-z]{2,})");
    private static final Pattern SESSION = Pattern.compile(
            "(?i)(session[_-]?id|uuid)\\s*[=: ]\\s*[\"']?[0-9a-fA-F-]{8,}");

    private LogSanitizer() {
    }

    /** 对单行日志做脱敏，敏感字段替换为掩码。 */
    public static String sanitize(String line) {
        if (line == null || line.isEmpty()) {
            return line;
        }
        String out = line;
        out = TOKEN.matcher(out).replaceAll(m -> mask(m.group(1)) + "=******");
        out = SESSION.matcher(out).replaceAll(m -> mask(m.group(1)) + "=******");
        out = EMAIL.matcher(out).replaceAll(m -> mask(m.group(1)) + "@" + m.group(2));
        return out;
    }

    private static String mask(String key) {
        return key.toLowerCase(java.util.Locale.ROOT);
    }
}
