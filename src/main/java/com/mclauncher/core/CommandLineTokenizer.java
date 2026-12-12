package com.mclauncher.core;

import java.util.ArrayList;
import java.util.List;

/**
 * 命令行拆词：支持双引号、单引号与反斜杠转义。
 * 用于用户自定义 JVM 参数 / 包装命令 —— 直接按空白切会把带空格的路径拆坏。
 */
public final class CommandLineTokenizer {

    private CommandLineTokenizer() {
    }

    public static List<String> split(String raw) {
        List<String> tokens = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return tokens;
        }
        StringBuilder current = new StringBuilder();
        boolean inSingle = false;
        boolean inDouble = false;
        boolean escaped = false;
        boolean tokenStarted = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (escaped) {
                current.append(c);
                escaped = false;
                tokenStarted = true;
                continue;
            }
            if (c == '\\' && !inSingle) {
                // Windows 路径里的反斜杠是普通字符，只有转义引号/空白时才生效
                boolean escapeNext = i + 1 < raw.length()
                        && (raw.charAt(i + 1) == '"' || raw.charAt(i + 1) == '\''
                        || raw.charAt(i + 1) == '\\' || Character.isWhitespace(raw.charAt(i + 1)));
                if (escapeNext) {
                    escaped = true;
                    continue;
                }
                current.append(c);
                tokenStarted = true;
                continue;
            }
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
                tokenStarted = true;
                continue;
            }
            if (c == '"' && !inSingle) {
                inDouble = !inDouble;
                tokenStarted = true;
                continue;
            }
            if (Character.isWhitespace(c) && !inSingle && !inDouble) {
                if (tokenStarted) {
                    tokens.add(current.toString());
                    current.setLength(0);
                    tokenStarted = false;
                }
                continue;
            }
            current.append(c);
            tokenStarted = true;
        }
        if (escaped) {
            current.append('\\');
        }
        if (tokenStarted) {
            tokens.add(current.toString());
        }
        return tokens;
    }
}
