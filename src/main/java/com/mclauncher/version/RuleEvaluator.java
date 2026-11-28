package com.mclauncher.version;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/**
 * 版本 JSON 规则引擎（借鉴 PCL / Mojang 官方启动器的 rules 判定）。
 * <p>
 * 解析 version json 中 libraries 的 {@code rules} 数组，按
 * os.name / os.arch / os.version / features 进行 allow-disallow 判定。
 * 无规则时默认允许。
 */
public final class RuleEvaluator {

    /** 当前环境信息（Windows 11 x64） */
    public record OsInfo(String name, String arch, String version) {
        public static OsInfo current() {
            return new OsInfo(
                    System.getProperty("os.name"),
                    System.getProperty("os.arch"),
                    System.getProperty("os.version"));
        }

        public boolean nameMatches(String ruleName) {
            String n = name.toLowerCase(Locale.ROOT);
            return switch (ruleName.toLowerCase(Locale.ROOT)) {
                case "windows" -> n.contains("windows");
                case "osx", "mac", "macos" -> n.contains("mac") || n.contains("osx");
                case "linux" -> n.contains("linux");
                default -> n.equals(ruleName.toLowerCase(Locale.ROOT));
            };
        }

        public boolean archMatches(String ruleArch) {
            String a = arch.toLowerCase(Locale.ROOT);
            return switch (ruleArch.toLowerCase(Locale.ROOT)) {
                case "x64", "x86_64", "amd64" -> a.contains("64") && !a.contains("arm");
                case "x86", "i386", "i686" -> a.contains("86") && !a.contains("64");
                case "arm64", "aarch64" -> a.contains("aarch64") || a.contains("arm64");
                case "arm", "arm32" -> a.contains("arm") && !a.contains("64");
                default -> a.equals(ruleArch.toLowerCase(Locale.ROOT));
            };
        }

        public boolean versionMatches(String ruleVersion) {
            if (ruleVersion == null || ruleVersion.isBlank()) {
                return true;
            }
            return version.matches(ruleVersion);
        }
    }

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private RuleEvaluator() {
    }

    /**
     * 判定一组 rules 是否放行。
     *
     * @param rulesJson rules 数组的 JSON 文本；为空或非法时视为允许
     * @param os        当前环境信息
     * @return true=允许 / false=禁止
     */
    public static boolean evaluate(String rulesJson, OsInfo os) {
        if (rulesJson == null || rulesJson.isBlank()) {
            return true;
        }
        try {
            JsonNode rules = MAPPER.readTree(rulesJson);
            if (!rules.isArray()) {
                return true;
            }
            boolean allowed = true;
            for (JsonNode rule : rules) {
                if (!rule.has("action")) {
                    continue;
                }
                if (matches(rule, os)) {
                    allowed = "allow".equalsIgnoreCase(rule.get("action").asText());
                }
            }
            return allowed;
        } catch (Exception e) {
            // rules 解析失败时保守放行（与官方启动器行为一致）
            return true;
        }
    }

    /** 判断单条 rule 是否命中当前环境（os + features 子条件全部满足） */
    private static boolean matches(JsonNode rule, OsInfo os) {
        JsonNode osNode = rule.get("os");
        if (osNode != null && !osNode.isNull()) {
            if (osNode.has("name")
                    && !os.nameMatches(osNode.get("name").asText())) {
                return false;
            }
            if (osNode.has("arch")
                    && !os.archMatches(osNode.get("arch").asText())) {
                return false;
            }
            if (osNode.has("version")
                    && !os.versionMatches(osNode.get("version").asText())) {
                return false;
            }
        }
        JsonNode features = rule.get("features");
        if (features != null && !features.isNull()) {
            Iterator<Map.Entry<String, JsonNode>> it = features.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> f = it.next();
                // 特性值与官方 features 语义一致：仅当全部匹配才视为命中
                if (!matchesFeature(f.getKey(), f.getValue().asBoolean())) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean matchesFeature(String key, boolean required) {
        // 本启动器支持的特性面较窄，可扩展；当前无特殊 feature 需求时按布尔一致处理
        return switch (key) {
            // 未来可扩展：has_custom_resolution / is_demo_user / is_reduced_debug_info 等
            default -> true == required || required == true;
        };
    }
}
