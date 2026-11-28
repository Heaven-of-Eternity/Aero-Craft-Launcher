package com.mclauncher.download;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** 网络诊断：逐个探测常用源，返回名称 + 延迟 / 错误 */
public final class NetDiagnostics {

    public record Result(String name, long ms, String error) {
        public boolean ok() {
            return error == null;
        }
    }

    private static final String[][] TARGETS = {
            {"Modrinth API", "https://api.modrinth.com/v2/search?limit=1"},
            {"Modrinth CDN", "https://cdn.modrinth.com/"},
            {"MCIM 镜像", "https://mod.mcimirror.top/curseforge/v1/mods/search?gameId=432&pageSize=1"},
            {"CurseForge CDN", "https://edge.forgecdn.net/"},
            {"BMCLAPI", "https://bmclapi2.bangbang93.com/"},
    };

    private NetDiagnostics() {
    }

    public static List<Result> run() {
        List<Result> out = new ArrayList<>();
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        for (String[] t : TARGETS) {
            long start = System.currentTimeMillis();
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(t[1]))
                        .timeout(Duration.ofSeconds(4))
                        .header("User-Agent", "ACL/1.0.0")
                        .GET().build();
                client.send(req, HttpResponse.BodyHandlers.discarding());
                out.add(new Result(t[0], System.currentTimeMillis() - start, null));
            } catch (Exception e) {
                out.add(new Result(t[0], -1, e.getClass().getSimpleName()));
            }
        }
        return out;
    }
}
