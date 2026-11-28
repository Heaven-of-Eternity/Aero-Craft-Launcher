package com.mclauncher.mod;

import javafx.collections.FXCollections;
import java.nio.file.Path;
import javafx.collections.ObservableList;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 分类购物车：模组 / 资源包 / 光影包各一份，互不混装。
 * 每个购物车对应不同的安装目录（mods / resourcepacks / shaderpacks）。
 */
public final class ModCart {

    public record Item(String projectId, String slug, String title, String iconUrl,
                       java.util.List<String> tags, String source) {

        /** 兼容旧调用：默认 Modrinth 来源 */
        public Item(String projectId, String slug, String title, String iconUrl,
                    java.util.List<String> tags) {
            this(projectId, slug, title, iconUrl, tags, "modrinth");
        }

        public String sourceOrModrinth() {
            return source == null || source.isBlank() ? "modrinth" : source;
        }
    }

    /** 购物车类型 -> 项目类型（Modrinth project_type） */
    public static final String MOD = "mod";
    public static final String RESOURCE = "resourcepack";
    public static final String SHADER = "shaderpack";

    private static final Map<String, ObservableList<Item>> CARTS = new ConcurrentHashMap<>();

    private static final Path FILE = Path.of(
            System.getProperty("acl.home", "."), "mod-cart.json");
    private static final com.google.gson.Gson GSON =
            new com.google.gson.GsonBuilder().setPrettyPrinting().create();
    private static volatile boolean loaded;

    private ModCart() {
    }

    /** 启动时把上次的购物车读回来 */
    public static synchronized void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        try {
            if (!java.nio.file.Files.isRegularFile(FILE)) {
                return;
            }
            java.lang.reflect.Type type =
                    new com.google.gson.reflect.TypeToken<Map<String, java.util.List<Item>>>() {
                    }.getType();
            Map<String, java.util.List<Item>> data =
                    GSON.fromJson(java.nio.file.Files.readString(FILE), type);
            if (data == null) {
                return;
            }
            data.forEach((k, v) -> {
                if (v != null) {
                    items(k).addAll(v);
                }
            });
        } catch (Exception e) {
            com.mclauncher.AuditLog.write("cart", "load failed: " + e);
        }
    }

    /** 持久化：任意增删后调用 */
    public static synchronized void save() {
        try {
            Map<String, java.util.List<Item>> data = new java.util.LinkedHashMap<>();
            CARTS.forEach((k, v) -> data.put(k, new java.util.ArrayList<>(v)));
            java.nio.file.Files.createDirectories(FILE.getParent());
            java.nio.file.Files.writeString(FILE, GSON.toJson(data));
        } catch (Exception e) {
            com.mclauncher.AuditLog.write("cart", "save failed: " + e);
        }
    }

    public static ObservableList<Item> items(String kind) {
        return CARTS.computeIfAbsent(normalize(kind), k -> FXCollections.observableArrayList());
    }

    public static boolean add(String kind, Item item) {
        if (item == null || item.projectId() == null) {
            return false;
        }
        ObservableList<Item> list = items(kind);
        if (list.stream().anyMatch(i -> i.projectId().equals(item.projectId()))) {
            return false;
        }
        list.add(item);
        save();
        return true;
    }

    public static void remove(String kind, Item item) {
        items(kind).remove(item);
        save();
    }

    public static int size(String kind) {
        return items(kind).size();
    }

    /** 安装目录：mods / resourcepacks / shaderpacks */
    public static String folderOf(String kind) {
        return switch (normalize(kind)) {
            case RESOURCE -> "resourcepacks";
            case SHADER -> "shaderpacks";
            default -> "mods";
        };
    }

    /** 中文名：模组 / 资源包 / 光影包 */
    public static String labelOf(String kind) {
        return switch (normalize(kind)) {
            case RESOURCE -> "资源包";
            case SHADER -> "光影包";
            default -> "模组";
        };
    }

    private static String normalize(String kind) {
        if (kind == null || kind.isBlank()) {
            return MOD;
        }
        String k = kind.toLowerCase(java.util.Locale.ROOT);
        if (k.contains("shader")) {
            return SHADER;
        }
        if (k.contains("resource")) {
            return RESOURCE;
        }
        return MOD;
    }
}
