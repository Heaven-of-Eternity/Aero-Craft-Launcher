package com.mclauncher.ui;

import com.mclauncher.download.DownloadCenter;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mclauncher.AppInfo;
import com.mclauncher.config.LauncherConfig;
import com.mclauncher.controller.LoaderSelectionController;
import com.mclauncher.download.DownloadManager;
import com.mclauncher.version.VersionInfo;
import com.mclauncher.version.VersionManager;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.text.Text;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 加载器版本列表页：展示某加载器在当前 Minecraft 版本下的可用版本，
 * 点击「下载」安装（复用 DownloadManager.installVersion 纯净版流程）。
 * 真实远程清单拉取失败时显示「获取失败 / 重试」占位，不崩溃。
 */
public class LoaderVersionPage extends VBox {

    /** 版本列表最大展示数量（Fabric/Quilt 清单可达数百版本，限制渲染数量避免 UI 卡死） */
    private static final int MAX_DISPLAY = 60;

    /** 语义化倒序：字符串排序会把 0.9.3 排到 0.20.1 前面（导致默认装最老的 loader） */
    private static final Comparator<String> VERSION_DESC = (a, b) -> {
        String[] pa = a.split("[^0-9]+");
        String[] pb = b.split("[^0-9]+");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int x = i < pa.length && !pa[i].isBlank() ? parseIntSafe(pa[i]) : 0;
            int y = i < pb.length && !pb[i].isBlank() ? parseIntSafe(pb[i]) : 0;
            if (x != y) {
                return Integer.compare(y, x);
            }
        }
        return b.compareTo(a);
    };

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final LauncherConfig config;
    private final DownloadManager downloadManager;
    private final VersionManager versionManager;
    private final LogConsole log;
    private final VersionInfo mcVersion;
    private final LoaderSelectPage.LoaderOption loader;
    private final Runnable onBack;
    private final Runnable onInstalled;
    /** 加载器购物车控制器：点"确定"时写入当前选择，返回选择页后状态不丢失 */
    private final LoaderSelectionController selectionController;

    /** 当前选中待确定的版本（单选，可反选取消）；为 null 时操作栏隐藏 */
    private String selectedVersion;
    /** 右下角图标操作栏：✔ 确定（保存并返回）/ ✖ 取消（不保存直接返回），默认隐藏 */
    private final Button confirmOkBtn = new Button("确定", LucideIcons.node(LucideIcons.CHECK, 14));
    private final Button confirmCancelBtn = new Button("取消", LucideIcons.node(LucideIcons.X, 14));
    private final HBox confirmBar = new HBox(10, confirmOkBtn, confirmCancelBtn);

    private final VBox versionList = new VBox();
    private final ScrollPane versionScroll = new ScrollPane(versionList);
    private final Label statusLabel = new Label();
    private final Button retryBtn = new Button("重试");
    private final HBox placeholderRow = new HBox(10);
    private final LoadingPane loadingPane = new LoadingPane();

    public LoaderVersionPage(LauncherConfig config, DownloadManager downloadManager,
                             VersionManager versionManager, LogConsole log,
                             VersionInfo mcVersion, LoaderSelectPage.LoaderOption loader,
                             Runnable onBack, Runnable onInstalled,
                             LoaderSelectionController selectionController) {
        this.config = config;
        this.downloadManager = downloadManager;
        this.versionManager = versionManager;
        this.log = log;
        this.mcVersion = mcVersion;
        this.loader = loader;
        this.onBack = onBack;
        this.onInstalled = onInstalled;
        this.selectionController = selectionController;
        getStyleClass().add("page");
        buildUi();
        loadVersions();
    }

    private void buildUi() {
        HBox top = new HBox(12);
        top.setAlignment(Pos.CENTER_LEFT);
        CardButton backBtn = new CardButton("← 返回");
        backBtn.setOnAction(e -> onBack.run());
        Text title = new Text(loader.displayName() + " 版本");
        title.getStyleClass().add("page-title");
        Label mcLabel = new Label("Minecraft " + mcVersion.getId());
        mcLabel.getStyleClass().add("loader-mc-label");
        top.getChildren().addAll(backBtn, title, mcLabel);

        // 状态区：加载中 / 共 N 个版本 / 获取失败 + 重试
        statusLabel.getStyleClass().add("hint");
        retryBtn.getStyleClass().add("btn-secondary");
        retryBtn.setOnAction(e -> loadVersions());
        placeholderRow.setAlignment(Pos.CENTER_LEFT);
        placeholderRow.getChildren().addAll(loadingPane, statusLabel, retryBtn);
        retryBtn.setVisible(false);
        retryBtn.setManaged(false);
        statusLabel.setVisible(false);
        statusLabel.setManaged(false);

        versionList.setSpacing(0);
        versionList.setPadding(new Insets(6));
        versionScroll.setFitToWidth(true);
        versionScroll.getStyleClass().addAll("panel-card");
        StackPane listWrapper = UiUtils.wrapWithShadow(versionScroll, 16);
        VBox.setVgrow(listWrapper, Priority.ALWAYS);

        // 右下角图标操作栏：选中版本后显示；✔ 确定（保存并返回）/ ✖ 取消（不保存直接返回）
        confirmOkBtn.getStyleClass().addAll("op-btn", "op-btn-ok");
        confirmOkBtn.setGraphicTextGap(6);
        confirmCancelBtn.setGraphicTextGap(6);
        confirmOkBtn.setOnAction(e -> confirmSelection());
        confirmCancelBtn.getStyleClass().addAll("op-btn", "op-btn-cancel");
        confirmCancelBtn.setOnAction(e -> cancelSelection());
        confirmBar.setAlignment(Pos.CENTER_RIGHT);
        confirmBar.setVisible(false);
        confirmBar.setManaged(false);

        getChildren().addAll(top, placeholderRow, listWrapper, confirmBar);
        setSpacing(10);
        setPadding(new Insets(20));
    }

    /** 后台拉取加载器版本清单（失败自动重试 2 次） */
    private void loadVersions() {
        versionList.getChildren().clear();
        retryBtn.setVisible(false);
        retryBtn.setManaged(false);
        statusLabel.setVisible(false);
        statusLabel.setManaged(false);
        loadingPane.setVisible(true);
        loadingPane.setManaged(true);
        loadingPane.play();
        new Thread(this::doFetch, "loader-version-fetch").start();
    }

    private void doFetch() {
        try {
            List<String> versions = fetchWithRetry();
            Platform.runLater(() -> showResult(versions));
        } catch (Exception ex) {
            Platform.runLater(() -> showFailure(ex));
        }
    }

    /** 拉取成功：空数据显示占位文案，有数据渲染卡片列表（超限截取前 60 个） */
    private void showResult(List<String> versions) {
        hideLoading();
        if (versions.isEmpty()) {
            statusLabel.setText("该版本暂无可用的 " + loader.displayName() + " 加载器");
            return;
        }
        boolean truncated = versions.size() > MAX_DISPLAY;
        List<String> shown = truncated
                ? versions.subList(0, MAX_DISPLAY)
                : versions;
        statusLabel.setText("共 " + versions.size() + " 个可用版本");
        for (String v : shown) {
            addVersionCard(v, loader.displayName() + " " + v);
        }
        // 状态回显：从全局购物车读取本加载器已保存的版本，存在则高亮选中并滚动到该项
        restoreSelection(shown);
    }

    /**
     * 状态回显：再次进入已选过版本的加载器页面时，自动高亮之前选中的版本、
     * 恢复 selectedVersion 并显示右下角操作栏，同时滚动到该项可见。
     * 若已保存的版本不在当前列表（如版本被下架），跳过回显、隐藏操作栏并在日志提示。
     */
    private void restoreSelection(List<String> shown) {
        String saved = selectionController.selections().get(loader.id());
        if (saved == null) {
            return;
        }
        int index = shown.indexOf(saved);
        if (index < 0) {
            log.appendLine("已保存的 " + loader.displayName() + " 版本 " + saved
                    + " 不在当前版本列表中，跳过回显");
            return;
        }
        for (var child : versionList.getChildren()) {
            child.getStyleClass().remove("dl-card-selected");
        }
        javafx.scene.Node card = versionList.getChildren().get(index);
        card.getStyleClass().add("dl-card-selected");
        selectedVersion = saved;
        confirmBar.setVisible(true);
        confirmBar.setManaged(true);
        // 强制布局后滚动到该卡片可见（vvalue 0=顶部 / 1=底部，按内容高度与视口高度换算）
        versionList.applyCss();
        versionList.layout();
        double y = card.getBoundsInParent().getMinY();
        double contentH = versionScroll.getContent().getBoundsInLocal().getHeight();
        double viewportH = versionScroll.getViewportBounds().getHeight();
        double maxScroll = Math.max(1.0, contentH - viewportH);
        double target = Math.min(Math.max(y - 8, 0), maxScroll);
        versionScroll.setVvalue(target / maxScroll);
    }

    /** 拉取失败：明确展示具体原因并提供重试入口，禁止 UI 无限停留在加载中 */
    private void showFailure(Exception ex) {
        hideLoading();
        log.appendLine("获取 " + loader.displayName() + " 版本清单失败: " + ex.getMessage());
        statusLabel.setText("拉取失败：" + briefMessage(ex));
        retryBtn.setVisible(true);
        retryBtn.setManaged(true);
    }

    /** 截取简短可读的失败原因（如 HTTP 404 / URI 非法 / 连接超时），避免整段堆栈刷屏 */
    private String briefMessage(Exception ex) {
        String msg = ex.getMessage();
        if (msg == null || msg.isBlank()) {
            return ex.getClass().getSimpleName();
        }
        return msg.length() > 80 ? msg.substring(0, 80) + "…" : msg;
    }

    private void hideLoading() {
        loadingPane.stop();
        loadingPane.setVisible(false);
        loadingPane.setManaged(false);
        statusLabel.setVisible(true);
        statusLabel.setManaged(true);
    }

    /** 拉取失败自动重试 1 次（共 2 次尝试，间隔 500ms），仍失败才抛异常，避免 UI 长时间卡在加载中 */
    private List<String> fetchWithRetry() throws IOException {
        Exception last = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                return fetchLoaderVersions();
            } catch (Exception ex) {
                last = ex;
                if (attempt < 2) {
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new IOException("请求被中断", ie);
                    }
                }
            }
        }
        throw new IOException("重试后仍失败: " + last.getMessage(), last);
    }

    /** 按加载器选择真实远程清单 URL 并解析版本号 */
    private List<String> fetchLoaderVersions() throws IOException {
        String rawMc = mcVersion.getId();
        if ("Fabric".equals(loader.id())) {
            return fetchFabricVersions(rawMc);
        }
        if ("NeoForge".equals(loader.id())) {
            return fetchNeoForgeVersions(rawMc);
        }
        if ("Quilt".equals(loader.id())) {
            return fetchQuiltVersions(rawMc);
        }
        if ("LiteLoader".equals(loader.id())) {
            return fetchLiteLoaderVersions(rawMc);
        }
        // 统一 URL 编码，避免版本号含特殊字符导致请求路径非法
        String mc = URLEncoder.encode(rawMc, StandardCharsets.UTF_8);
        String url = switch (loader.id()) {
            case "Forge" -> "https://bmclapi2.bangbang93.com/forge/minecraft/" + mc;
            // query 参数整体编码，避免裸 [ ] 引号导致 URI.create 抛异常（此前的确定性 Bug）
            case "Fabric API" -> "https://api.modrinth.com/v2/project/fabric-api/version?game_versions="
                    + URLEncoder.encode("[\"" + rawMc + "\"]", StandardCharsets.UTF_8)
                    + "&loaders=" + URLEncoder.encode("[\"fabric\"]", StandardCharsets.UTF_8);
            default -> throw new IOException("不支持的加载器: " + loader.id());
        };
        JsonElement root = fetchRaw(url);
        List<String> out = new ArrayList<>();
        if (root != null && root.isJsonArray()) {
            for (JsonElement e : root.getAsJsonArray()) {
                String v = extractVersion(e);
                if (v != null && !v.isBlank()) {
                    out.add(v);
                }
            }
        } else if (root != null && root.isJsonObject()) {
            JsonObject o = root.getAsJsonObject();
            // LiteLoader: {"versions": {"1.21": [{"name": "..."}]}}
            if (o.has("versions") && o.get("versions").isJsonObject()) {
                JsonObject byMc = o.getAsJsonObject("versions");
                if (byMc.has(mc) && byMc.get(mc).isJsonArray()) {
                    for (JsonElement e : byMc.getAsJsonArray(mc)) {
                        String v = extractVersion(e);
                        if (v != null && !v.isBlank()) {
                            out.add(v);
                        }
                    }
                }
            } else {
                String v = extractVersion(o);
                if (v != null && !v.isBlank()) {
                    out.add(v);
                }
            }
        }
        return out.stream().distinct()
                .sorted(VERSION_DESC)
                .toList();
    }

    /** Fabric：BMCLAPI 镜像为主源（国内网络稳定），官方 meta 作回退，避免官方源波动导致一直加载 */
    private List<String> fetchFabricVersions(String mc) throws IOException {
        String mcEnc = URLEncoder.encode(mc, StandardCharsets.UTF_8);
        List<String> urls = List.of(
                "https://bmclapi2.bangbang93.com/fabric-meta/v2/versions/loader/" + mcEnc,
                "https://meta.fabricmc.net/v2/versions/loader/" + mcEnc
        );
        Exception last = null;
        for (String url : urls) {
            try {
                JsonElement root = fetchRaw(url);
                List<String> out = new ArrayList<>();
                if (root != null && root.isJsonArray()) {
                    for (JsonElement e : root.getAsJsonArray()) {
                        String v = extractVersion(e);
                        if (v != null && !v.isBlank()) {
                            out.add(v);
                        }
                    }
                }
                if (!out.isEmpty()) {
                    return out.stream().distinct()
                            .sorted(VERSION_DESC)
                            .toList();
                }
            } catch (IOException ex) {
                last = ex;
                log.appendLine("Fabric 源拉取失败，切换备用源: " + ex.getMessage());
            }
        }
        throw new IOException("Fabric 所有源均失败: " + (last == null ? "未知" : last.getMessage()), last);
    }

    /** Quilt：官方 meta 清单响应体积大且慢（实测约 25s），单独用长超时避免中途判失败 */
    private List<String> fetchQuiltVersions(String mc) throws IOException {
        String mcEnc = URLEncoder.encode(mc, StandardCharsets.UTF_8);
        JsonElement root = fetchRawWithTimeout(
                "https://meta.quiltmc.org/v3/versions/loader/" + mcEnc,
                Duration.ofSeconds(35));
        List<String> out = new ArrayList<>();
        if (root != null && root.isJsonArray()) {
            for (JsonElement e : root.getAsJsonArray()) {
                String v = extractVersion(e);
                if (v != null && !v.isBlank()) {
                    out.add(v);
                }
            }
        }
        return out.stream().distinct()
                .sorted(VERSION_DESC)
                .toList();
    }

    /** NeoForge：优先走 BMCLAPI /forge/{mc} 接口（无 CDN 302，稳定快速，直接返回版本数组）；
     *  失败或为空时回退 maven-metadata.xml（该接口经 302 跳 CDN 签名地址，偶发 20s+ 甚至 45s+ 抖动）。 */
    private List<String> fetchNeoForgeVersions(String mc) throws IOException {
        String mcEnc = URLEncoder.encode(mc, StandardCharsets.UTF_8);
        Exception last = null;
        String primary = "https://bmclapi2.bangbang93.com/forge/minecraft/" + mcEnc;
        try {
            JsonElement root = fetchRawWithTimeout(primary, Duration.ofSeconds(30));
            List<String> out = new ArrayList<>();
            if (root != null && root.isJsonArray()) {
                for (JsonElement e : root.getAsJsonArray()) {
                    String v = extractVersion(e);
                    if (v != null && !v.isBlank()) {
                        out.add(v);
                    }
                }
            }
            if (!out.isEmpty()) {
                return out.stream().distinct()
                        .sorted(naturalVersionOrder().reversed())
                        .toList();
            }
            last = new IOException("forge 接口返回空列表");
        } catch (IOException ex) {
            last = ex;
            log.appendLine("NeoForge /forge 接口拉取失败，回退 maven-metadata: " + ex.getMessage());
        }
        String url = "https://bmclapi2.bangbang93.com/maven/net/neoforged/neoforge/maven-metadata.xml";
        String xml = fetchRawTextWithTimeout(url, Duration.ofSeconds(30));
        List<String> all = new ArrayList<>();
        Matcher m = Pattern.compile("<version>([^<]+)</version>").matcher(xml);
        while (m.find()) {
            String v = m.group(1).trim();
            if (!v.isBlank()) {
                all.add(v);
            }
        }
        String prefix = mc + "-";
        List<String> matched = all.stream()
                .filter(v -> v.startsWith(prefix))
                .toList();
        List<String> result = matched.isEmpty() ? all : matched;
        return result.stream().distinct()
                .sorted(naturalVersionOrder().reversed())
                .toList();
    }

    /** 版本号自然降序比较器：按 . 分段比较数字段，避免 65.0.9 排在 65.0.10 之后 */
    private static Comparator<String> naturalVersionOrder() {
        return (a, b) -> {
            String[] pa = a.split("\\.");
            String[] pb = b.split("\\.");
            int n = Math.max(pa.length, pb.length);
            for (int i = 0; i < n; i++) {
                String sa = i < pa.length ? pa[i] : "0";
                String sb = i < pb.length ? pb[i] : "0";
                int cmp = compareVersionToken(sa, sb);
                if (cmp != 0) {
                    return cmp;
                }
            }
            return 0;
        };
    }

    /** 比较单个版本段：前导数字按数值比，剩余后缀（如 -beta）按字符串比 */
    private static int compareVersionToken(String a, String b) {
        Matcher ma = Pattern.compile("^(\\d+)").matcher(a);
        Matcher mb = Pattern.compile("^(\\d+)").matcher(b);
        if (ma.find() && mb.find()) {
            int cmp = Integer.compare(Integer.parseInt(ma.group(1)),
                    Integer.parseInt(mb.group(1)));
            if (cmp != 0) {
                return cmp;
            }
            String ra = a.substring(ma.group(1).length());
            String rb = b.substring(mb.group(1).length());
            if (!ra.equals(rb)) {
                return ra.compareTo(rb);
            }
        }
        return a.compareTo(b);
    }

    /** 兼容各清单元素结构：Fabric/Quilt 用 loader.version，Forge/NeoForge 用 version，Modrinth 用 version_number */
    private String extractVersion(JsonElement e) {
        if (e == null || !e.isJsonObject()) {
            return null;
        }
        JsonObject o = e.getAsJsonObject();
        if (o.has("loader") && o.get("loader").isJsonObject()) {
            JsonObject loaderObj = o.getAsJsonObject("loader");
            if (loaderObj.has("version") && loaderObj.get("version").isJsonPrimitive()) {
                return loaderObj.get("version").getAsString();
            }
        }
        for (String key : new String[]{"version", "version_number", "name", "build"}) {
            if (o.has(key) && o.get(key).isJsonPrimitive()) {
                return o.get(key).getAsString();
            }
        }
        return null;
    }

    private JsonElement fetchRaw(String url) throws IOException {
        return JsonParser.parseString(fetchRawText(url));
    }

    private JsonElement fetchRawWithTimeout(String url, Duration timeout) throws IOException {
        return JsonParser.parseString(fetchRawTextWithTimeout(url, timeout));
    }

    /** LiteLoader：1.13+ 官方已停止支持直接明确提示；主源失败时回退备用源（两者结构一致） */
    private List<String> fetchLiteLoaderVersions(String mc) throws IOException {
        if (isUnsupportedByLiteLoader(mc)) {
            throw new IOException("LiteLoader 官方最高支持 Minecraft 1.12.2，当前版本 " + mc + " 不受支持");
        }
        JsonElement root;
        try {
            root = fetchRaw("https://dl.liteloader.com/versions/versions.json");
        } catch (IOException primary) {
            log.appendLine("LiteLoader 主源拉取失败，回退备用源: " + primary.getMessage());
            root = fetchRaw("https://meta.liteloader.com/v2/versions.json");
        }
        List<String> out = new ArrayList<>();
        if (root != null && root.isJsonObject()) {
            JsonObject obj = root.getAsJsonObject();
            if (obj.has("versions") && obj.get("versions").isJsonObject()) {
                JsonObject byMc = obj.getAsJsonObject("versions");
                if (byMc.has(mc) && byMc.get(mc).isJsonArray()) {
                    for (JsonElement e : byMc.getAsJsonArray(mc)) {
                        String v = extractVersion(e);
                        if (v != null && !v.isBlank()) {
                            out.add(v);
                        }
                    }
                }
            }
        }
        return out.stream().distinct().sorted(VERSION_DESC).toList();
    }

    /** LiteLoader 官方支持止步于 1.12.2，1.13+ 及更高主版本一律判定不支持 */
    private boolean isUnsupportedByLiteLoader(String mc) {
        Matcher m = Pattern.compile("^(\\d+)\\.(\\d+)").matcher(mc);
        if (!m.find()) {
            return true;
        }
        int major = Integer.parseInt(m.group(1));
        int minor = Integer.parseInt(m.group(2));
        return major > 1 || (major == 1 && minor >= 13);
    }

    private String fetchRawText(String url) throws IOException {
        return fetchRawTextWithTimeout(url, Duration.ofSeconds(15));
    }

    /**
     * 拉取文本：按字节读取并手工处理 gzip（Java HttpClient 的 ofString() 不会自动解压，
     * 而 BMCLAPI 在收到 Accept-Encoding: gzip 时会返回压缩体导致 JSON 解析失败）。
     * 因此不主动请求 gzip；若服务器仍返回 gzip（Content-Encoding 头），则手动解压兜底。
     */
    private String fetchRawTextWithTimeout(String url, Duration timeout) throws IOException {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(timeout)
                .header("User-Agent", AppInfo.ID + "/" + AppInfo.VERSION)
                .GET()
                .build();
        try {
            HttpResponse<byte[]> resp = HTTP.send(req,
                    HttpResponse.BodyHandlers.ofByteArray());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                throw new IOException("HTTP " + resp.statusCode());
            }
            byte[] body = resp.body();
            String encoding = resp.headers().firstValue("Content-Encoding").orElse("");
            if (encoding.toLowerCase().contains("gzip")) {
                try (var gzipIn = new java.util.zip.GZIPInputStream(
                        new java.io.ByteArrayInputStream(body))) {
                    body = gzipIn.readAllBytes();
                }
            }
            return new String(body, StandardCharsets.UTF_8);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("请求被中断", e);
        }
    }

    /** 版本小卡片：仅展示版本信息，点击整行选中/反选（单选） */
    private void addVersionCard(String version, String desc) {
        HBox card = new HBox(10);
        card.getStyleClass().add("dl-card");
        VBox info = new VBox(3);
        Label name = new Label(version);
        name.getStyleClass().add("dl-name");
        Label type = new Label(desc);
        type.getStyleClass().add("dl-type");
        info.getChildren().addAll(name, type);
        HBox.setHgrow(info, Priority.ALWAYS);
        card.getChildren().add(info);
        // 点击整行：若已是选中行则反选取消，否则单选选中该版本
        card.setOnMouseClicked(e -> toggleVersion(version, card));

        // hover 颜色过渡：直接对卡片的背景色做插值（不用遮罩层，避免盖住文字）
        javafx.scene.paint.Color accent;
        try {
            accent = javafx.scene.paint.Color.web(config.getAccentHex());
        } catch (Exception ex) {
            accent = javafx.scene.paint.Color.web(ThemeManager.accentHex());
        }
        final int r = (int) Math.round(accent.getRed() * 255);
        final int g = (int) Math.round(accent.getGreen() * 255);
        final int b = (int) Math.round(accent.getBlue() * 255);
        javafx.beans.property.SimpleDoubleProperty tint = new javafx.beans.property.SimpleDoubleProperty(0);
        tint.addListener((obs, oldV, newV) -> card.setStyle(String.format(
                "-fx-background-color: rgba(%d,%d,%d,%.3f);", r, g, b, newV.doubleValue())));
        javafx.animation.Timeline hoverIn = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(180),
                        new javafx.animation.KeyValue(tint, 0.10,
                                javafx.animation.Interpolator.EASE_BOTH)));
        javafx.animation.Timeline hoverOut = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(180),
                        new javafx.animation.KeyValue(tint, 0.0,
                                javafx.animation.Interpolator.EASE_BOTH)));
        card.setOnMouseEntered(e -> {
            hoverOut.stop();
            hoverIn.playFromStart();
        });
        card.setOnMouseExited(e -> {
            hoverIn.stop();
            hoverOut.playFromStart();
        });
        versionList.getChildren().add(card);
    }

    /** 点击版本行：已选中则反选（清空临时选择、隐藏操作栏）；未选中则单选选中并显示操作栏 */
    private void toggleVersion(String version, HBox card) {
        if (version.equals(selectedVersion)) {
            selectedVersion = null;
            card.getStyleClass().remove("dl-card-selected");
            confirmBar.setVisible(false);
            confirmBar.setManaged(false);
            return;
        }
        for (var child : versionList.getChildren()) {
            child.getStyleClass().remove("dl-card-selected");
        }
        card.getStyleClass().add("dl-card-selected");
        selectedVersion = version;
        confirmBar.setVisible(true);
        confirmBar.setManaged(true);
    }

    /** 确定：把当前 loaderId + 选中版本写入购物车，并返回加载器选择页（状态由 Controller 持久化） */
    private void confirmSelection() {
        if (selectedVersion == null) {
            return;
        }
        selectionController.select(loader.id(), selectedVersion);
        log.appendLine("已选 " + loader.displayName() + " " + selectedVersion
                + "（购物车当前 " + selectionController.selections().size() + " 项）");
        onBack.run();
    }

    /** 取消：从全局购物车移除本加载器的已选记录（卡片页文字随之恢复"不安装"），清空临时状态并返回 */
    private void cancelSelection() {
        selectionController.remove(loader.id());
        log.appendLine("已取消 " + loader.displayName() + " 的选择（购物车当前 "
                + selectionController.selections().size() + " 项）");
        selectedVersion = null;
        for (var child : versionList.getChildren()) {
            child.getStyleClass().remove("dl-card-selected");
        }
        confirmBar.setVisible(false);
        confirmBar.setManaged(false);
        onBack.run();
    }

    /** 下载：复用 DownloadManager.installVersion（先下载纯净版），并登记到下载中心 */
    private void startDownload(String loaderVersionId) {
        String versionId = mcVersion.getId();
        log.appendLine("开始安装 " + versionId + " + " + loader.displayName()
                + " " + loaderVersionId + "（镜像: " + downloadManager.getMirror().label() + "）");
        statusLabel.setText("开始下载：" + versionId);

        DownloadCenter.TaskItem task = DownloadCenter.start(
                "Minecraft " + versionId + " + " + loader.displayName() + " " + loaderVersionId,
                "准备安装…",
                t -> downloadManager.installVersion(versionId,
                        Path.of(config.getGameDir()),
                        (msg, pct) -> {
                            t.setSubtitle(msg);
                            if (pct >= 0) {
                                t.setProgress(pct);
                            }
                        }));
        task.stateProperty().addListener((obs, old, now) -> {
            if (now == DownloadCenter.State.DONE) {
                try {
                    java.nio.file.Files.createDirectories(
                            java.nio.file.Path.of(config.getGameDir(), "versions", versionId));
                    java.nio.file.Files.writeString(java.nio.file.Path.of(config.getGameDir(), "versions", versionId,
                            ".acl-user-installed"), "1");
                } catch (Exception ignored) {
                }
                Platform.runLater(() -> {
                    log.appendLine("版本 " + versionId + " 安装完成；"
                            + loader.displayName() + " " + loaderVersionId
                            + " 加载器安装待实现（已下载纯净版）");
                    statusLabel.setText("安装完成：" + versionId
                            + "（加载器安装待实现，已下载纯净版）");
                    onInstalled.run();
                });
            } else if (now == DownloadCenter.State.FAILED) {
                Platform.runLater(() -> {
                    log.appendLine("安装失败: " + task.subtitleProperty().get());
                    statusLabel.setText("安装失败：" + versionId);
                });
            }
        });
    }

    /** 加载中指示：透明无框 + 双点呼吸动画 + 加载文字 */
    private static final class LoadingPane extends StackPane {
        private final Timeline anim;
        private final Circle dot1 = new Circle(4);
        private final Circle dot2 = new Circle(4);

        LoadingPane() {
            getStyleClass().add("loading-container");
            HBox row = new HBox(8);
            row.setAlignment(Pos.CENTER);
            dot1.getStyleClass().add("loading-dot");
            dot2.getStyleClass().add("loading-dot");
            Label text = new Label("加载中");
            text.getStyleClass().add("hint");
            row.getChildren().addAll(dot1, dot2, text);
            getChildren().add(row);
            anim = new Timeline(
                    new KeyFrame(javafx.util.Duration.ZERO,
                            new KeyValue(dot1.opacityProperty(), 0.25),
                            new KeyValue(dot2.opacityProperty(), 1.0)),
                    new KeyFrame(javafx.util.Duration.millis(320),
                            new KeyValue(dot1.opacityProperty(), 1.0),
                            new KeyValue(dot2.opacityProperty(), 0.25)),
                    new KeyFrame(javafx.util.Duration.millis(640),
                            new KeyValue(dot1.opacityProperty(), 0.25),
                            new KeyValue(dot2.opacityProperty(), 1.0)));
            anim.setCycleCount(Animation.INDEFINITE);
            // 纳入全局暂停：窗口失焦/最小化时自动 pause，避免循环动画后台空转吃 CPU/GPU
            Animator.registerPausable(anim);
        }

        void play() {
            anim.playFromStart();
        }

        void stop() {
            anim.stop();
            Animator.unregisterPausable(anim);
        }
    }
}
