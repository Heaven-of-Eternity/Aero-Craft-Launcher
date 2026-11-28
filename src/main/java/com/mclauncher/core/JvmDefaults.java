package com.mclauncher.core;

import java.util.List;

/**
 * JVM 参数默认集（借鉴 PCL 的按版本分档内存参数策略）。
 * <p>
 * 统一附带 Log4Shell 防护参数；按 Java 主版本提供差异化的
 * 新生代 / 元空间参数：Java 8 与 17+ 使用不同的 -Xmn 档位，
 * 低版本避免使用高版本专属 GC 参数。
 */
public final class JvmDefaults {

    /** Log4Shell 防护：禁用 Log4j2 消息 Lookup，所有 Java 版本默认附加 */
    public static final String LOG4J_SHIELD = "-Dlog4j2.formatMsgNoLookups=true";

    private JvmDefaults() {
    }

    /**
     * 按 Java 主版本返回默认附加参数集（不含 LOG4J_SHIELD，由调用方统一注入）。
     *
     * @param majorVersion Java 主版本号（8 / 11 / 17 / 21 ...）
     */
    public static List<String> byJavaVersion(int majorVersion) {
        if (majorVersion >= 17) {
            // 17+：G1 下不使用 -Xmn（与 G1 冲突），只限制元空间并禁用显式 GC
            return List.of(
                    "-XX:MaxMetaspaceSize=512M",
                    "-XX:+DisableExplicitGC");
        }
        if (majorVersion >= 9) {
            return List.of(
                    "-XX:MaxMetaspaceSize=768M");
        }
        // Java 8：经典的 -Xmn 新生代档位（PCL 默认策略）
        return List.of(
                "-Xmn256M",
                "-XX:MaxMetaspaceSize=512M");
    }
}
