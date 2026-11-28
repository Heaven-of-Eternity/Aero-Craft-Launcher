package com.mclauncher.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 从其它启动器导入账号：
 * <ul>
 *   <li>HMCL：launcher 目录下的 accounts.json（type = offline / microsoft / authlib）</li>
 *   <li>MultiMC / Prism：accounts.json（type = Ms / Offline，字段在 profile / ygg 下）</li>
 * </ul>
 */
public final class AccountImporter {

    public record Imported(String kind, String name, String uuid, String accessToken,
                           String refreshToken, String server) {
    }

    private AccountImporter() {
    }

    /** 解析文件；无法识别时返回空列表 */
    public static List<Imported> parse(Path file) throws Exception {
        String text = Files.readString(file);
        JsonObject root = JsonParser.parseString(text).getAsJsonObject();
        List<Imported> out = new ArrayList<>();
        JsonArray accounts = null;
        if (root.has("accounts") && root.get("accounts").isJsonArray()) {
            accounts = root.getAsJsonArray("accounts");
        }
        if (accounts == null) {
            return out;
        }
        for (JsonElement el : accounts) {
            if (!el.isJsonObject()) {
                continue;
            }
            Imported item = parseOne(el.getAsJsonObject());
            if (item != null && item.name() != null && !item.name().isBlank()) {
                out.add(item);
            }
        }
        return out;
    }

    private static Imported parseOne(JsonObject o) {
        String type = str(o, "type");
        // ---- HMCL 结构 ----
        if (type != null) {
            String name = str(o, "username");
            String uuid = str(o, "uuid");
            String token = str(o, "accessToken");
            String refresh = str(o, "refreshToken");
            String server = str(o, "serverBaseURL");
            return switch (type.toLowerCase()) {
                case "offline", "offlineaccount" -> new Imported("offline", name, uuid, "", "", null);
                case "microsoft", "msa" -> new Imported("microsoft", name, uuid, token, refresh, null);
                case "authlib", "authlibinjector" -> new Imported("authlib", name, uuid, token,
                        refresh, server);
                default -> null;
            };
        }
        // ---- MultiMC / Prism 结构 ----
        if (o.has("profile") && o.get("profile").isJsonObject()) {
            JsonObject profile = o.getAsJsonObject("profile");
            String name = str(profile, "name");
            String uuid = str(profile, "id");
            String token = "";
            if (o.has("ygg") && o.get("ygg").isJsonObject()) {
                token = str(o.getAsJsonObject("ygg"), "token");
            }
            boolean ms = "Ms".equalsIgnoreCase(str(o, "type"));
            return new Imported(ms ? "microsoft" : "offline", name, uuid, token, "", null);
        }
        return null;
    }

    private static String str(JsonObject o, String key) {
        try {
            return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 把解析结果写入账号列表，返回新增数量（重名跳过） */
    public static int apply(AccountManager manager, List<Imported> items) {
        int added = 0;
        for (Imported it : items) {
            boolean exists = manager.getAccounts().stream()
                    .anyMatch(a -> a.getName().equalsIgnoreCase(it.name()));
            if (exists) {
                continue;
            }
            switch (it.kind()) {
                case "microsoft" -> manager.addMicrosoft(it.name(),
                        it.uuid() == null ? "" : it.uuid(),
                        it.accessToken() == null ? "" : it.accessToken(),
                        it.refreshToken() == null ? "" : it.refreshToken());
                case "authlib" -> manager.addAuthlib(it.name(),
                        it.uuid() == null ? "" : it.uuid(),
                        it.accessToken() == null ? "" : it.accessToken(),
                        it.server() == null ? "" : it.server());
                default -> manager.addOffline(it.name());
            }
            added++;
        }
        return added;
    }
}
