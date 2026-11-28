package com.mclauncher.controller;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 加载器"购物车"选择状态控制器：以 Map&lt;String, String&gt;（loaderId -> 版本号）
 * 持久化用户在加载器版本列表页的选择，跨页面跳转（选择页 ↔ 版本页）不丢失。
 * 由 MainView 持有并注入 LoaderSelectPage / LoaderVersionPage，全局共享同一份购物车；
 * 选择变化时通过 onChange 回调通知页面刷新展示。
 */
public class LoaderSelectionController {

    /** 已选加载器集合：loaderId -> 版本号（有序，保证"开始下载"按卡片顺序处理） */
    private final Map<String, String> selections = new LinkedHashMap<>();
    private Runnable onChange;

    /** 注册选择变化回调（如刷新卡片"已选: 版本号"与"开始下载"按钮可见性） */
    public void setOnChange(Runnable onChange) {
        this.onChange = onChange;
    }

    /** 只读视图：当前全部已选加载器及版本 */
    public Map<String, String> selections() {
        return selections;
    }

    public boolean isEmpty() {
        return selections.isEmpty();
    }

    /** 记录/更新某个加载器选中的版本（累加式覆盖，同加载器重选时替换旧版本） */
    public void select(String loaderId, String version) {
        selections.put(loaderId, version);
        notifyChanged();
    }

    /** 移除某个加载器的已选记录（版本页点"✖ 取消"时调用），通知卡片页刷新恢复"不安装" */
    public void remove(String loaderId) {
        selections.remove(loaderId);
        notifyChanged();
    }

    /** 清空购物车（下载完成后调用） */
    public void clear() {
        selections.clear();
        notifyChanged();
    }

    private void notifyChanged() {
        if (onChange != null) {
            onChange.run();
        }
    }
}
