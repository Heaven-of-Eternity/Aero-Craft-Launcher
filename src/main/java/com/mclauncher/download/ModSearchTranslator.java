package com.mclauncher.download;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 中英文搜索转换：Modrinth / CurseForge 只认英文关键词，
 * 这里用一张常见游戏词汇表把中文查询转成英文，再交给检索接口。
 * 纯本地词典，不联网、不引入额外依赖。
 */
public final class ModSearchTranslator {

    private static final Map<String, String> DICT = new LinkedHashMap<>();

    static {
        // 常用模组名（玩家更常用中文称呼）
        put("钠", "sodium");
        put("钠增强", "sodium extra");
        put("锂", "lithium");
        put("磷", "phosphor");
        put("镁", "magnesium");
        put("铷", "rubidium");
        put("铟", "indium");
        put("钾", "potassium");
        put("钡", "beryllium");
        put("氪", "krypton");
        put("苹果皮", "apple skin");
        put("机械动力", "create");
        put("应用能源", "applied energistics");
        put("通用机械", "mekanism");
        put("热力膨胀", "thermal expansion");
        put("工业时代", "industrial craft");
        put("植物魔法", "botania");
        put("血魔法", "blood magic");
        put("神秘时代", "thaumcraft");
        put("沉浸工程", "immersive engineering");
        put("匠魂", "tinkers construct");
        put("虚无世界", "divine rpg");
        put("高清修复", "optifine");
        put("旅行地图", "journeymap");
        put("世界地图", "xaero");
        put("区块加载", "chunk loader");
        put("快速渲染", "embeddium");
        put("光影前置", "iris");
        put("铁砧", "anvil");
        put("合成表", "jei");
        // 类型
        put("模组", "mod");
        put("插件", "plugin");
        put("整合包", "modpack");
        put("资源包", "resource pack");
        put("材质包", "resource pack");
        put("光影", "shader");
        put("着色器", "shader");
        put("数据包", "datapack");
        put("地图", "map");
        put("存档", "world");
        // 常见玩法
        put("优化", "optimization");
        put("性能", "performance");
        put("帧数", "fps");
        put("光影包", "shaderpack");
        put("小地图", "minimap");
        put("地图标记", "waypoints");
        put("辅助", "utility");
        put("工具", "utility");
        put("信息", "info");
        put("显示", "display");
        put("界面", "ui");
        put("菜单", "menu");
        put("合成", "crafting");
        put("配方", "recipe");
        put("背包", "inventory");
        put("物品", "items");
        put("方块", "blocks");
        put("生物", "mobs");
        put("怪物", "mobs");
        put("动物", "animals");
        put("村庄", "village");
        put("村民", "villager");
        put("建筑", "building");
        put("装饰", "decoration");
        put("家具", "furniture");
        put("科技", "tech");
        put("工业", "industrial");
        put("电力", "energy");
        put("能源", "energy");
        put("机械", "machines");
        put("自动化", "automation");
        put("魔法", "magic");
        put("法术", "spells");
        put("附魔", "enchanting");
        put("冒险", "adventure");
        put("地牢", "dungeon");
        put("探索", "exploration");
        put("生存", "survival");
        put("创造", "creative");
        put("食物", "food");
        put("农业", "farming");
        put("种植", "farming");
        put("钓鱼", "fishing");
        put("天气", "weather");
        put("季节", "seasons");
        put("音效", "sound");
        put("音乐", "music");
        put("中文", "chinese");
        put("汉化", "translation");
        put("翻译", "translation");
        put("语言", "language");
        put("字体", "font");
        put("皮肤", "skin");
        put("动作", "animation");
        put("动画", "animation");
        put("粒子", "particles");
        put("光照", "lighting");
        put("渲染", "rendering");
        put("内存", "memory");
        put("启动", "launch");
        put("兼容", "compatibility");
        put("前置", "library");
        put("库", "library");
        put("整合", "pack");
        put("生存模式", "survival");
        put("红石", "redstone");
        put("命令", "command");
        put("传送", "teleport");
        put("背包整理", "inventory sorting");
        put("便捷", "convenience");
        put("实用", "utility");
        put("高清", "hd");
        put("低配", "low end");
        put("光影效果", "shaders");
        put("存档备份", "backup");
        put("备份", "backup");
        put("服务器", "server");
        put("多人", "multiplayer");
        put("联机", "multiplayer");
        put("枪械", "guns");
        put("武器", "weapons");
        put("装备", "equipment");
        put("护甲", "armor");
        put("盔甲", "armor");
        put("生物群系", "biomes");
        put("地形", "terrain");
        put("生成", "generation");
        put("世界生成", "world generation");
        put("维度", "dimension");
        put("下界", "nether");
        put("末地", "end");
    }

    private static void put(String cn, String en) {
        DICT.put(cn, en);
    }

    private ModSearchTranslator() {
    }

    /**
     * 把中文查询译为英文；英文查询原样返回。
     * 长词优先替换，避免"资源包"被"资源"截断这类问题。
     */
    public static String translate(String query) {
        if (query == null) {
            return "";
        }
        String q = query.trim();
        if (q.isEmpty() || !containsChinese(q)) {
            return q;
        }
        StringBuilder out = new StringBuilder(q);
        // 按词长倒序，长词优先
        java.util.List<String> keys = new java.util.ArrayList<>(DICT.keySet());
        keys.sort((a, b) -> Integer.compare(b.length(), a.length()));
        for (String key : keys) {
            if (out.indexOf(key) >= 0) {
                out = new StringBuilder(out.toString().replace(key, " " + DICT.get(key) + " "));
            }
        }
        String result = out.toString().replaceAll("\\s+", " ").trim();
        // 剩余未收录的中文：去掉，避免服务端收到无效关键词
        result = result.replaceAll("[\\u4e00-\\u9fa5]+", " ").replaceAll("\\s+", " ").trim();
        return result;
    }

    private static boolean containsChinese(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x4E00 && c <= 0x9FA5) {
                return true;
            }
        }
        return false;
    }
}
