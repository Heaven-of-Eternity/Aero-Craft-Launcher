package com.mclauncher.mod;

import com.mclauncher.download.ModrinthApi;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 自动补齐缺少的前置模组（参考 HMCL 的依赖补全思路）：
 * 用缺失的 modId 去 Modrinth 搜项目，挑与实例 MC 版本/加载器匹配的最新文件下载到 mods/，
 * 再递归补齐它们自己声明的 required 依赖（最多两轮，防止环）。
 */
public final class DependencyFixer {

    public record Result(int installed, int failed, List<String> installedNames,
                         List<String> failedNames) {
        public String summary() {
            if (installed == 0 && failed == 0) {
                return "没有可自动补齐的前置";
            }
            StringBuilder sb = new StringBuilder("已补齐 " + installed + " 个前置");
            if (failed > 0) {
                sb.append("，").append(failed).append(" 个未找到");
            }
            if (!installedNames.isEmpty()) {
                sb.append("：").append(String.join("、", installedNames));
            }
            if (!failedNames.isEmpty()) {
                sb.append("；未找到：").append(String.join("、", failedNames))
                        .append("（可能是内嵌在其它模组里的库，可忽略）");
            }
            return sb.toString();
        }
    }

    public interface Progress {
        void step(String message, double fraction);
    }

    private DependencyFixer() {
    }

    public static Result fix(Path modsDir, String mcVersion, String loader,
                             List<String> depIds, Progress progress) throws IOException {
        return fix(modsDir, mcVersion, loader, depIds, progress, null);
    }

    public static Result fix(Path modsDir, String mcVersion, String loader,
                             List<String> depIds, Progress progress,
                             java.util.function.Consumer<String> onIconUrl) throws IOException {
        Files.createDirectories(modsDir);
        Set<String> queue = new LinkedHashSet<>(depIds);
        List<String> installedNames = new ArrayList<>();
        List<String> failedNames = new ArrayList<>();
        int installed = 0;
        int failed = 0;
        int round = 0;
        while (!queue.isEmpty() && round < 2) {
            round++;
            List<String> current = new ArrayList<>(queue);
            queue.clear();
            int i = 0;
            for (String dep : current) {
                i++;
                progress.step("正在补齐 " + dep + "…",
                        Math.min(0.95, (round - 1) * 0.4 + 0.4 * i / Math.max(1, current.size())));
                try {
                    // 依次尝试：原 id → 去掉 -api/-core/-base/-v2 后缀 → 再去掉尾部数字 → 空格分隔
                    String stripped = dep.replaceAll(
                            "(?i)[-_](base|core|api|common|v\\d+)$", "");
                    String noDigits = stripped.replaceAll("\\d+$", "");
                    java.util.LinkedHashSet<String> queries = new java.util.LinkedHashSet<>();
                    queries.add(dep);
                    queries.add(stripped);
                    queries.add(noDigits);
                    queries.add(dep.replace('-', ' ').replace('_', ' '));
                    queries.add(noDigits.replace('-', ' ').replace('_', ' '));

                    ModrinthApi.Project project = null;
                    ModrinthApi.ModVersion chosen = null;
                    for (String q : queries) {
                        if (q == null || q.isBlank()) {
                            continue;
                        }
                        ModrinthApi.SearchResult sr =
                                ModrinthApi.search(q, "mod", mcVersion, "relevance", 1, 8);
                        if (sr.hits().isEmpty()) {
                            sr = ModrinthApi.search(q, "mod", null, "relevance", 1, 8);
                        }
                        for (ModrinthApi.Hit hit : sr.hits()) {
                            ModrinthApi.Project cand = ModrinthApi.project(hit.projectId());
                            if (cand == null) {
                                continue;
                            }
                            ModrinthApi.ModVersion v = pickVersion(cand.id(), mcVersion, loader);
                            if (v != null && v.fileUrl() != null) {
                                project = cand;
                                chosen = v;
                                break;
                            }
                        }
                        if (chosen != null) {
                            break;
                        }
                    }
                    if (project == null || chosen == null) {
                        failed++;
                        failedNames.add(project == null
                                ? dep
                                : dep + "（无适配 " + mcVersion + " 的版本）");
                        continue;
                    }
                    if (onIconUrl != null && project.iconUrl() != null
                            && !project.iconUrl().isBlank()) {
                        onIconUrl.accept(project.iconUrl());
                    }
                    String fileName = chosen.fileName() == null ? dep + ".jar" : chosen.fileName();
                    Path target = modsDir.resolve(fileName);
                    if (Files.exists(target) || Files.exists(
                            modsDir.resolve(fileName + ".disabled"))) {
                        installed++;
                        continue;
                    }
                    download(ModrinthApi.rewriteCdn(chosen.fileUrl()), target);
                    installed++;
                    installedNames.add(project.title());
                    // 记录它声明的 required 依赖，下一轮补
                    for (ModrinthApi.Dep d : chosen.dependencies()) {
                        if ("required".equals(d.type()) && d.projectId() != null
                                && !d.projectId().isBlank()) {
                            queue.add(d.projectId());
                        }
                    }
                } catch (Exception e) {
                    failed++;
                    failedNames.add(dep);
                }
            }
        }
        progress.step("完成", 1.0);
        return new Result(installed, failed, installedNames, failedNames);
    }

    /** 在项目版本里挑一个匹配 MC 版本与加载器的最新文件 */
    private static ModrinthApi.ModVersion pickVersion(String projectId, String mcVersion,
                                                      String loader) throws IOException {
        List<ModrinthApi.ModVersion> versions = ModrinthApi.versions(projectId);
        ModrinthApi.ModVersion best = null;
        for (ModrinthApi.ModVersion v : versions) {
            boolean mcOk = mcVersion == null || mcVersion.isBlank()
                    || v.gameVersions().contains(mcVersion);
            if (!mcOk || v.fileUrl() == null) {
                continue;
            }
            boolean loaderOk = loader == null || loader.isBlank()
                    || v.loaders().isEmpty()
                    || v.loaders().stream().anyMatch(l ->
                            l.toLowerCase(Locale.ROOT).contains(loader.toLowerCase(Locale.ROOT)));
            if (!loaderOk) {
                continue;
            }
            if (best == null || "release".equals(v.versionType())) {
                best = v;
                if ("release".equals(v.versionType())) {
                    break;
                }
            }
        }
        return best;
    }

    private static void download(String url, Path target) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setConnectTimeout(15_000);
        conn.setReadTimeout(60_000);
        conn.setRequestProperty("User-Agent", "ACL/1.0");
        conn.setInstanceFollowRedirects(true);
        try {
            if (conn.getResponseCode() / 100 != 2) {
                throw new IOException("HTTP " + conn.getResponseCode());
            }
            try (InputStream in = conn.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            conn.disconnect();
        }
    }
}
