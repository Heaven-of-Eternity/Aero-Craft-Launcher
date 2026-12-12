package com.mclauncher.update;

import java.util.List;

/**
 * 更新清单的签名载荷：签名端（tools/SignManifest）与验证端共用同一实现，
 * 避免两份拼接逻辑慢慢分叉。
 *
 * <p>编码：每个字段写成 {@code 长度:内容\n}，长度为 Java {@link String#length()}
 * （UTF-16 code unit），不是字节数。含中文的 notes 也必须按这个口径计算。</p>
 */
public final class ManifestPayload {

    private ManifestPayload() {
    }

    public static String canonical(String version, String jar, String digest,
                                   boolean force, String notes, List<String> mirrors) {
        StringBuilder sb = new StringBuilder();
        for (String field : new String[]{version, jar, digest, String.valueOf(force),
                notes == null ? "" : notes,
                String.join(",", mirrors == null ? List.of() : mirrors)}) {
            sb.append(field.length()).append(':').append(field).append('\n');
        }
        return sb.toString();
    }
}
