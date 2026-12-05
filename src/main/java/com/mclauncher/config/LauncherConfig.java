package com.mclauncher.config;

import java.util.ArrayList;
import java.util.List;

/**
 * 启动器配置模型：与 acl-config.json 一一对应（文件名引用 AppInfo.ID）。
 * 覆盖 UI 展示、启动参数、下载与账号管理的全部持久化状态。
 */
public class LauncherConfig {

    /** 游戏根目录（相对或绝对路径） */
    private String gameDir = ".minecraft";
    /** Java 可执行文件路径，为空则自动检测 */
    private String javaPath = "";
    /** 最大内存（MB） */
    private int maxMemory = 4096;
    /** 初始内存（MB） */
    private int minMemory = 1024;
    /** 自动分配内存：按系统内存推荐值，忽略手动滑块 */
    private boolean autoMemory = true;
    /** 游戏默认语言（写入 options.txt 的 lang） */
    private String gameLanguage = "zh_cn";

    // ---- 外观 ----
    /** 主题模式：system / light / dark */
    /** 主题色跟随壁纸 */
    private boolean accentFollowWallpaper = false;
    /** 主题主色（#RRGGBB） */
    private String accentHex = "#E8A548";
    /** 色彩模式：fidelity / soft */
    private String colorMode = "fidelity";
    /** 下载限速（KB/s，0 = 不限速） */
    private int downloadLimitKbps = 0;
    /** 网络线路：auto / ipv4 / ipv6（重启后生效） */
    private String networkMode = "ipv6";
    /** 文件下载优先源：official / mirror */
    private String downloadSource = "official";
    /** 背景图片路径（空 = 内置渐变） */
    private String backgroundImage = "";
    /** 动态壁纸视频绝对路径；空表示不用 */
    private String backgroundVideo = "";
    /** 动态壁纸不透明度（0-100），与静态背景图分开控制 */
    private int videoOpacity = 60;
    /** 背景图不透明度（0-100） */
    private int backgroundOpacity = 100;
    /** 窗口不透明度 30-100 */
    private int windowOpacity = 100;
    /** 标题栏透明 */
    private boolean titleBarTransparent = false;
    /** 窗口透明 */
    private boolean windowTransparent = true;
    /** 缓存网络图片 */
    private boolean cacheNetworkImages = true;
    /** 备用背景：builtin / color */
    private String fallbackBackground = "builtin";
    /** 背景加载方式：wait / async */
    private String backgroundLoadMode = "wait";
    /** 启动器字体（空 = 默认） */
    private String launcherFont = "";
    /** 日志字体（空 = 等宽默认） */
    private String logFont = "";
    /** 抗锯齿：auto / on / off */
    private String fontAntiAliasing = "on";

    // ---- 更新 ----
    /** Minecraft 头像 API 基址（minecraft-headshot-api 部署地址；空 = 只用本地渲染） */
    private String avatarApiBase = "https://api.rms.net.cn";
    /** 樱花内网穿透访问密钥 */
    private String sakuraToken = "";
    /** update.json 地址（GitHub Pages / 任意静态托管；空 = 关闭自动更新检查） */
    private String updateUrl = "https://raw.githubusercontent.com/Heaven-of-Eternity/Aero-Craft-Launcher/main/update.json";
    /** 用户选择「忽略此版本」的更新版本号；同版本不再提示 */
    private String ignoredUpdateVersion = "";
    /** 启动器更新通道：stable / preview */
    private String updateChannel = "stable";
    /** 微软登录用的 Azure 公开客户端 ID（空 = 使用内置 client_id，只支持设备码） */
    private String microsoftClientId = "";
    /** 启动时自动检查更新 */
    private boolean checkUpdateOnStart = true;
    /** 额外 JVM 参数（默认给出 G1GC 优化参数） */
    private String jvmArgs = "-XX:+UseG1GC -XX:-UseAdaptiveSizePolicy -XX:-OmitStackTraceInFastThrow "
            + "-Dfml.ignoreInvalidMinecraftCertificates=true -Dfml.ignoreInvalidMinecraftSession=true";
    /** 游戏窗口宽度（写入 options.txt） */
    private int windowWidth = 854;
    /** 游戏窗口高度（写入 options.txt） */
    private int windowHeight = 480;
    /** 游戏窗口全屏（写入 options.txt） */
    private boolean fullscreen = false;
    /** 认证方式：offline / mojang（兼容旧配置） */
    private String authType = "offline";
    /** 最近使用的版本 id */
    private String lastVersion = "";
    /** 下载镜像源：mojang / bmclapi */
    private String mirror = "mojang";
    /** 下载线程数 */
    private int downloadThreads = 48;
    /** 下载速度显示单位：auto / mib / mbps */
    private String speedUnit = "auto";
    /** 版本列表来源：auto / mojang / bmclapi */
    private String versionListSource = "auto";
    /** 附加内容（模组/整合包）默认来源：modrinth / curseforge */
    private String defaultResourceSource = "modrinth";
    /** 使用 MCIM 镜像加速 Modrinth / CurseForge 接口 */
    private boolean useApiMirror = true;
    /** 代理模式：system / none / http / socks */
    private String proxyMode = "system";
    private String proxyHost = "";
    private int proxyPort = 0;
    private boolean proxyAuth = false;
    private String proxyUser = "";
    private String proxyPass = "";
    /** 多账号列表 */
    private List<Account> accounts = new ArrayList<>();
    /** 当前使用账号 id */
    private String currentAccountId = "";
    /** CurseForge API Key（选填，用于 CurseForge 下载源，未配置时下载页显示需配置提示） */
    private String curseForgeApiKey = "";
    /** 版本隔离：开启后每个版本用 versions/<id> 作为游戏目录（mods/存档/配置各自独立） */
    private boolean versionIsolation = false;
    /** 减少动效开关：关闭后卡片/翻页/下载等动效时长归零，直接落到终态（默认开启动效） */
    private boolean reduceMotion = false;
    /** 启动游戏后自动打开日志窗口 */
    private boolean openLogWindow = false;
    /** 不自动显示更新弹窗 */
    private boolean suppressUpdatePopup = false;
    /** 启动器语言：system / zh_cn / en_us */
    private String launcherLanguage = "system";
    /** 不启用愚人节功能 */
    private boolean disableAprilFools = false;

    // ---- HMCL 风格设置项（默认值与 HMCL 对齐） ----
    /** 启动游戏后隐藏启动器 */
    private boolean hideAfterLaunch = true;
    /** 更新镜像前缀（可选），用于 GitHub 下载失败时回退 */
    private String updateMirror = "";
    /** 启动前自动备份（超过 12 小时才备份） */
    private boolean allowMultiInstance = false;

    private boolean autoBackup = false;
    /** 游戏退出后自动备份 */
    private boolean autoBackupOnExit = false;
    /** 自动备份内容：all / config / saves */
    private String autoBackupScope = "all";

    private int backupIntervalHours = 12;

    private String backupDir = "";
    /** 允许启动器附加 Java Agent / 修改游戏 */
    private boolean allowGamePatches = false;
    /** 自动切换游戏语言 */
    private boolean autoSwitchGameLanguage = false;
    /** 输出调试日志 */
    private boolean outputDebugLog = false;
    /** 启动器日志最低等级：INFO / DEBUG / TRACE / WARN / ERROR */
    private String logLevel = "INFO";
    /** 启动游戏时自动为 Java 使用高性能显卡 */
    private boolean highPerformanceGpu = true;
    /** 跳过游戏完整性检查 */
    private boolean skipGameIntegrityCheck = false;
    /** 添加默认 JVM 参数 */
    private boolean addDefaultJvmArgs = true;
    /** 添加 JVM 优化参数 */
    private boolean addOptimizedJvmArgs = true;
    /** 跳过 JVM 兼容性检查 */
    private boolean skipJvmCompatibilityCheck = false;
    /** 额外 JVM 参数 */
    private String extraJvmArgs = "";
    /** 版本隔离策略：isolate / global / auto */
    private String isolationPolicy = "auto";
    /** 预设名 */
    private String presetName = "预设 1";
    /** 9 个预设的名称，用 | 分隔 */
    private String presetNames =
            "预设 1|预设 2|预设 3|预设 4|预设 5|预设 6|预设 7|预设 8|预设 9";
    /** 游戏 Java（空=自动） */
    private String gameJavaPath = "";
    /** 内存策略：auto / manual */
    private String memoryMode = "auto";
    /** 窗口类型：windowed / fullscreen / maximized */
    private String windowType = "windowed";
    /** 快速游玩目标（世界名或服务器地址） */
    private String quickPlayTarget = "";
    /** 自定义游戏运行路径（空=默认） */
    private String customRunPath = "";
    /** 额外游戏参数 */
    private String extraGameArgs = "";
    /** 环境变量（K=V;K=V） */
    private String envVars = "";
    /** 进程优先级：low / normal / high */
    private String processPriority = "normal";
    /** 启动前命令 */
    private String preLaunchCommand = "";
    /** 包装命令（如 optirun） */
    private String wrapperCommand = "";
    /** 游戏结束后命令 */
    private String postExitCommand = "";
    /** 图形 API：default / opengl / vulkan */
    private String graphicsApi = "default";
    /** OpenGL 渲染器 */
    private String openGlRenderer = "default";
    /** Vulkan 渲染器 */
    private String vulkanRenderer = "default";
    /** 自定义本地库目录 */
    private boolean useCustomLibDir = false;
    private String customLibDir = "";
    /** 不尝试替换本地库 */
    private boolean noLibraryReplace = false;
    /** 使用系统 GLFW / OpenAL（Linux/FreeBSD 语义，Windows 保留开关） */
    private boolean useSystemGlfw = false;
    private boolean useSystemOpenal = false;


    public String getGameDir() { return gameDir; }
    public void setGameDir(String gameDir) { this.gameDir = gameDir; }

    public String getJavaPath() { return javaPath; }
    public void setJavaPath(String javaPath) { this.javaPath = javaPath; }

    public int getMaxMemory() { return maxMemory; }
    public void setMaxMemory(int maxMemory) { this.maxMemory = maxMemory; }

    public String getAccentHex() {
        return accentHex == null || !accentHex.matches("#[0-9a-fA-F]{6}")
                ? "#E8A548" : accentHex;
    }

    public void setAccentHex(String v) { this.accentHex = v; }
    public boolean isAccentFollowWallpaper() { return accentFollowWallpaper; }
    public void setAccentFollowWallpaper(boolean v) { this.accentFollowWallpaper = v; }
    public String getColorMode() { return colorMode; }
    public String getDownloadSource() { return downloadSource; }
    public void setDownloadSource(String v) { this.downloadSource = v; }
    public String getNetworkMode() { return networkMode; }
    public void setNetworkMode(String v) { this.networkMode = v; }
    public int getDownloadLimitKbps() { return downloadLimitKbps; }
    public void setDownloadLimitKbps(int v) { this.downloadLimitKbps = v; }
    public void setColorMode(String v) { this.colorMode = v; }
    public int getBackgroundOpacity() { return backgroundOpacity; }
    public void setBackgroundOpacity(int v) { this.backgroundOpacity = v; }
    public int getVideoOpacity() { return videoOpacity; }
    public void setVideoOpacity(int v) { this.videoOpacity = v; }
    public String getBackgroundVideo() { return backgroundVideo; }
    public void setBackgroundVideo(String v) { this.backgroundVideo = v; }
    public String getBackgroundImage() { return backgroundImage; }
    public void setBackgroundImage(String v) { this.backgroundImage = v; }
    public int getWindowOpacity() { return windowOpacity; }
    public void setWindowOpacity(int v) { this.windowOpacity = v; }
    public boolean isTitleBarTransparent() { return titleBarTransparent; }
    public void setTitleBarTransparent(boolean v) { this.titleBarTransparent = v; }
    public boolean isWindowTransparent() { return windowTransparent; }
    public void setWindowTransparent(boolean v) { this.windowTransparent = v; }
    public boolean isCacheNetworkImages() { return cacheNetworkImages; }
    public void setCacheNetworkImages(boolean v) { this.cacheNetworkImages = v; }
    public String getFallbackBackground() { return fallbackBackground; }
    public void setFallbackBackground(String v) { this.fallbackBackground = v; }
    public String getBackgroundLoadMode() { return backgroundLoadMode; }
    public void setBackgroundLoadMode(String v) { this.backgroundLoadMode = v; }
    public String getLauncherFont() { return launcherFont; }
    public void setLauncherFont(String v) { this.launcherFont = v; }
    public String getLogFont() { return logFont; }
    public void setLogFont(String v) { this.logFont = v; }
    public String getMicrosoftClientId() { return microsoftClientId; }
    public void setMicrosoftClientId(String v) { this.microsoftClientId = v; }
    public String getAvatarApiBase() { return avatarApiBase; }
    public void setAvatarApiBase(String v) { this.avatarApiBase = v == null ? "" : v; }
    public String getSakuraToken() { return sakuraToken; }
    public void setSakuraToken(String v) { this.sakuraToken = v == null ? "" : v; }
    public String getUpdateUrl() { return updateUrl; }
    public void setUpdateUrl(String v) { this.updateUrl = v; }
    public boolean isCheckUpdateOnStart() { return checkUpdateOnStart; }
    public void setCheckUpdateOnStart(boolean v) { this.checkUpdateOnStart = v; }
    public String getFontAntiAliasing() { return fontAntiAliasing; }
    public void setFontAntiAliasing(String v) { this.fontAntiAliasing = v; }
    public String getGameLanguage() { return gameLanguage; }
    public void setGameLanguage(String gameLanguage) { this.gameLanguage = gameLanguage; }
    public boolean isAutoMemory() { return autoMemory; }
    public void setAutoMemory(boolean autoMemory) { this.autoMemory = autoMemory; }
    public int getMinMemory() { return minMemory; }
    public void setMinMemory(int minMemory) { this.minMemory = minMemory; }

    public String getJvmArgs() { return jvmArgs; }
    public void setJvmArgs(String jvmArgs) { this.jvmArgs = jvmArgs; }

    public int getWindowWidth() { return windowWidth; }
    public void setWindowWidth(int windowWidth) { this.windowWidth = windowWidth; }

    public int getWindowHeight() { return windowHeight; }
    public void setWindowHeight(int windowHeight) { this.windowHeight = windowHeight; }

    public boolean isFullscreen() { return fullscreen; }
    public void setFullscreen(boolean fullscreen) { this.fullscreen = fullscreen; }

    public String getAuthType() { return authType; }
    public void setAuthType(String authType) { this.authType = authType; }

    public String getLastVersion() { return lastVersion; }
    public void setLastVersion(String lastVersion) { this.lastVersion = lastVersion; }

    public String getMirror() { return mirror; }
    public void setMirror(String mirror) { this.mirror = mirror; }

    /** 供下载器/UI 静态读取当前单位（无全局配置实例时回退 auto） */
    private static volatile String speedUnitStatic = "auto";

    public static String speedUnitStatic() {
        return speedUnitStatic;
    }

    public String getSpeedUnit() { return speedUnit; }

    public void setSpeedUnit(String v) {
        this.speedUnit = v;
        speedUnitStatic = v == null ? "auto" : v;
    }
    public int getDownloadThreads() { return downloadThreads; }
    public void setDownloadThreads(int downloadThreads) { this.downloadThreads = downloadThreads; }

    public List<Account> getAccounts() { return accounts; }
    public void setAccounts(List<Account> accounts) { this.accounts = accounts; }

    public String getCurrentAccountId() { return currentAccountId; }
    public void setCurrentAccountId(String currentAccountId) { this.currentAccountId = currentAccountId; }

    /**
     * 是否按实例隔离：默认 auto 视为隔离（--gameDir 指向 versions/<id>），
     * 只有明确选择「不隔离」（global）时才会共用根目录。
     */
    public boolean isVersionIsolation() {
        return versionIsolation || !"global".equalsIgnoreCase(getIsolationPolicy());
    }
    public void setVersionIsolation(boolean versionIsolation) { this.versionIsolation = versionIsolation; }

    public String getCurseForgeApiKey() { return curseForgeApiKey; }
    public void setCurseForgeApiKey(String curseForgeApiKey) { this.curseForgeApiKey = curseForgeApiKey; }

    public boolean isReduceMotion() { return reduceMotion; }
    public void setReduceMotion(boolean reduceMotion) { this.reduceMotion = reduceMotion; }

    /** CurseForge API Key 是否已配置（非空即视为已配置） */
    public boolean isCurseForgeKeyConfigured() {
        return curseForgeApiKey != null && !curseForgeApiKey.isBlank();
    }

    public boolean isUseApiMirror() { return useApiMirror; }
    public void setUseApiMirror(boolean v) { this.useApiMirror = v; }
    public String getVersionListSource() {
        return versionListSource == null ? "auto" : versionListSource;
    }

    public void setVersionListSource(String v) { this.versionListSource = v; }
    public String getDefaultResourceSource() {
        return defaultResourceSource == null ? "modrinth" : defaultResourceSource;
    }

    public void setDefaultResourceSource(String v) { this.defaultResourceSource = v; }
    public String getProxyMode() { return proxyMode == null ? "system" : proxyMode; }
    public void setProxyMode(String v) { this.proxyMode = v; }
    public String getProxyHost() { return proxyHost == null ? "" : proxyHost; }
    public void setProxyHost(String v) { this.proxyHost = v; }
    public int getProxyPort() { return proxyPort; }
    public void setProxyPort(int v) { this.proxyPort = v; }
    public boolean isProxyAuth() { return proxyAuth; }
    public void setProxyAuth(boolean v) { this.proxyAuth = v; }
    public String getProxyUser() { return proxyUser == null ? "" : proxyUser; }
    public void setProxyUser(String v) { this.proxyUser = v; }
    public String getProxyPass() { return proxyPass == null ? "" : proxyPass; }
    public void setProxyPass(String v) { this.proxyPass = v; }
    public String getIgnoredUpdateVersion() {
        return ignoredUpdateVersion == null ? "" : ignoredUpdateVersion;
    }

    public void setIgnoredUpdateVersion(String v) { this.ignoredUpdateVersion = v; }
    public String getUpdateChannel() {
        return updateChannel == null ? "stable" : updateChannel;
    }

    public void setUpdateChannel(String v) { this.updateChannel = v; }
    public boolean isSuppressUpdatePopup() { return suppressUpdatePopup; }
    public void setSuppressUpdatePopup(boolean v) { this.suppressUpdatePopup = v; }
    public String getLauncherLanguage() {
        return launcherLanguage == null ? "system" : launcherLanguage;
    }
    public void setLauncherLanguage(String v) { this.launcherLanguage = v; }
    public boolean isDisableAprilFools() { return disableAprilFools; }
    public void setDisableAprilFools(boolean v) { this.disableAprilFools = v; }
    public boolean isOpenLogWindow() { return openLogWindow; }
    public void setOpenLogWindow(boolean v) { this.openLogWindow = v; }
    public boolean isHideAfterLaunch() { return hideAfterLaunch; }

    public String getUpdateMirror() { return updateMirror; }

    public void setUpdateMirror(String v) { this.updateMirror = v; }

    public boolean isAllowMultiInstance() { return allowMultiInstance; }

    public void setAllowMultiInstance(boolean v) { this.allowMultiInstance = v; }

    public boolean isAutoBackup() { return autoBackup; }

    public void setAutoBackup(boolean v) { this.autoBackup = v; }

    public boolean isAutoBackupOnExit() { return autoBackupOnExit; }

    public String getAutoBackupScope() { return autoBackupScope == null ? "all" : autoBackupScope; }

    public void setAutoBackupScope(String v) { this.autoBackupScope = v; }

    public int getBackupIntervalHours() { return backupIntervalHours; }

    public void setBackupIntervalHours(int v) { this.backupIntervalHours = Math.max(0, v); }

    public String getBackupDir() { return backupDir == null ? "" : backupDir; }

    public void setBackupDir(String v) { this.backupDir = v == null ? "" : v; }

    public void setAutoBackupOnExit(boolean v) { this.autoBackupOnExit = v; }
    public void setHideAfterLaunch(boolean v) { this.hideAfterLaunch = v; }
    public boolean isAllowGamePatches() { return allowGamePatches; }
    public void setAllowGamePatches(boolean v) { this.allowGamePatches = v; }
    public boolean isAutoSwitchGameLanguage() { return autoSwitchGameLanguage; }
    public void setAutoSwitchGameLanguage(boolean v) { this.autoSwitchGameLanguage = v; }
    public boolean isOutputDebugLog() { return outputDebugLog; }
    public void setOutputDebugLog(boolean v) { this.outputDebugLog = v; }
    public String getLogLevel() { return logLevel == null || logLevel.isBlank() ? "INFO" : logLevel; }
    public void setLogLevel(String v) { this.logLevel = v == null || v.isBlank() ? "INFO" : v; }
    public boolean isHighPerformanceGpu() { return highPerformanceGpu; }
    public void setHighPerformanceGpu(boolean v) { this.highPerformanceGpu = v; }
    public boolean isSkipGameIntegrityCheck() { return skipGameIntegrityCheck; }
    public void setSkipGameIntegrityCheck(boolean v) { this.skipGameIntegrityCheck = v; }
    public boolean isAddDefaultJvmArgs() { return addDefaultJvmArgs; }
    public void setAddDefaultJvmArgs(boolean v) { this.addDefaultJvmArgs = v; }
    public boolean isAddOptimizedJvmArgs() { return addOptimizedJvmArgs; }
    public void setAddOptimizedJvmArgs(boolean v) { this.addOptimizedJvmArgs = v; }
    public boolean isSkipJvmCompatibilityCheck() { return skipJvmCompatibilityCheck; }
    public void setSkipJvmCompatibilityCheck(boolean v) { this.skipJvmCompatibilityCheck = v; }
    public String getExtraJvmArgs() { return extraJvmArgs == null ? "" : extraJvmArgs; }
    public void setExtraJvmArgs(String v) { this.extraJvmArgs = v; }
    public String getIsolationPolicy() { return isolationPolicy == null ? "auto" : isolationPolicy; }
    public void setIsolationPolicy(String v) { this.isolationPolicy = v; }
    public java.util.List<String> presetNameList() {
        String raw = presetNames == null || presetNames.isBlank()
                ? "预设 1|预设 2|预设 3|预设 4|预设 5|预设 6|预设 7|预设 8|预设 9"
                : presetNames;
        java.util.List<String> list = new java.util.ArrayList<>();
        for (String part : raw.split("\\|")) {
            list.add(part.isBlank() ? "预设" : part.trim());
        }
        while (list.size() < 9) {
            list.add("预设 " + (list.size() + 1));
        }
        return list.subList(0, 9);
    }

    public void setPresetNameList(java.util.List<String> names) {
        this.presetNames = String.join("|", names);
    }

    public String getPresetName() { return presetName == null ? "预设 1" : presetName; }
    public void setPresetName(String v) { this.presetName = v; }
    public String getGameJavaPath() { return gameJavaPath == null ? "" : gameJavaPath; }
    public void setGameJavaPath(String v) { this.gameJavaPath = v; }
    public String getMemoryMode() { return memoryMode == null ? "auto" : memoryMode; }
    public void setMemoryMode(String v) { this.memoryMode = v; }
    public String getWindowType() { return windowType == null ? "windowed" : windowType; }
    public void setWindowType(String v) { this.windowType = v; }
    public String getQuickPlayTarget() { return quickPlayTarget == null ? "" : quickPlayTarget; }
    public void setQuickPlayTarget(String v) { this.quickPlayTarget = v; }
    public String getCustomRunPath() { return customRunPath == null ? "" : customRunPath; }
    public void setCustomRunPath(String v) { this.customRunPath = v; }
    public String getExtraGameArgs() { return extraGameArgs == null ? "" : extraGameArgs; }
    public void setExtraGameArgs(String v) { this.extraGameArgs = v; }
    public String getEnvVars() { return envVars == null ? "" : envVars; }
    public void setEnvVars(String v) { this.envVars = v; }
    public String getProcessPriority() { return processPriority == null ? "normal" : processPriority; }
    public void setProcessPriority(String v) { this.processPriority = v; }
    public String getPreLaunchCommand() { return preLaunchCommand == null ? "" : preLaunchCommand; }
    public void setPreLaunchCommand(String v) { this.preLaunchCommand = v; }
    public String getWrapperCommand() { return wrapperCommand == null ? "" : wrapperCommand; }
    public void setWrapperCommand(String v) { this.wrapperCommand = v; }
    public String getPostExitCommand() { return postExitCommand == null ? "" : postExitCommand; }
    public void setPostExitCommand(String v) { this.postExitCommand = v; }
    public String getGraphicsApi() { return graphicsApi == null ? "default" : graphicsApi; }
    public void setGraphicsApi(String v) { this.graphicsApi = v; }
    public String getOpenGlRenderer() { return openGlRenderer == null ? "default" : openGlRenderer; }
    public void setOpenGlRenderer(String v) { this.openGlRenderer = v; }
    public String getVulkanRenderer() { return vulkanRenderer == null ? "default" : vulkanRenderer; }
    public void setVulkanRenderer(String v) { this.vulkanRenderer = v; }
    public boolean isUseCustomLibDir() { return useCustomLibDir; }
    public void setUseCustomLibDir(boolean v) { this.useCustomLibDir = v; }
    public String getCustomLibDir() { return customLibDir == null ? "" : customLibDir; }
    public void setCustomLibDir(String v) { this.customLibDir = v; }
    public boolean isNoLibraryReplace() { return noLibraryReplace; }
    public void setNoLibraryReplace(boolean v) { this.noLibraryReplace = v; }
    public boolean isUseSystemGlfw() { return useSystemGlfw; }
    public void setUseSystemGlfw(boolean v) { this.useSystemGlfw = v; }
    public boolean isUseSystemOpenal() { return useSystemOpenal; }
    public void setUseSystemOpenal(boolean v) { this.useSystemOpenal = v; }
}
