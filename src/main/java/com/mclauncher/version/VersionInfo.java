package com.mclauncher.version;

import java.util.ArrayList;
import java.util.List;

/**
 * 版本元数据：解析官方 version json 中的核心字段，供参数生成与下载使用。
 * 支持 inheritsFrom 继承链（见 VersionChain）。
 */
public class VersionInfo {

    private final String id;
    private final String type;
    private String mainClass = "net.minecraft.client.main.Main";
    private String assetIndex = "1.21";
    private String assetsVersion = "1.21";
    private String javaVersion = "21";
    /** 客户端 jar 下载地址（远程版本才有） */
    private String clientUrl = "";
    /** 版本 json 地址（远程版本才有） */
    private String manifestUrl = "";
    /** 继承的父版本 id（inheritsFrom；为空表示独立版本） */
    private String inheritsFrom = "";
    /** 合并继承链后、经规则过滤的库列表（classpath 与下载共用） */
    private final List<VersionChain.LibraryInfo> libraries = new ArrayList<>();

    public VersionInfo(String id, String type) {
        this.id = id;
        this.type = type;
    }

    public String getId() { return id; }
    public String getType() { return type; }
    public String getMainClass() { return mainClass; }
    public void setMainClass(String mainClass) { this.mainClass = mainClass; }
    public String getAssetIndex() { return assetIndex; }
    public void setAssetIndex(String assetIndex) { this.assetIndex = assetIndex; }
    public String getAssetsVersion() { return assetsVersion; }
    public void setAssetsVersion(String assetsVersion) { this.assetsVersion = assetsVersion; }
    public String getJavaVersion() { return javaVersion; }
    public void setJavaVersion(String javaVersion) { this.javaVersion = javaVersion; }
    public String getClientUrl() { return clientUrl; }
    public void setClientUrl(String clientUrl) { this.clientUrl = clientUrl; }
    public String getManifestUrl() { return manifestUrl; }
    public void setManifestUrl(String manifestUrl) { this.manifestUrl = manifestUrl; }
    public String getInheritsFrom() { return inheritsFrom; }
    public void setInheritsFrom(String inheritsFrom) { this.inheritsFrom = inheritsFrom; }

    public List<VersionChain.LibraryInfo> getLibraries() { return libraries; }

    public void addLibraries(List<VersionChain.LibraryInfo> libs) {
        libraries.addAll(libs);
    }
}
