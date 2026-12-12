package com.mclauncher.version;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * 版本完整性校验：对客户端 jar 与版本 json 记录 SHA-256，
 * 启动前比对；文件缺失或哈希不符时给出明确提示。
 */
/**
 * 本地文件变更检测：安装时记录 jar/json 的 SHA-256，启动时比对。
 * 只能发现文件缺失、截断或磁盘损坏——基准清单与文件同目录，挡不住有意篡改。
 */
public final class IntegrityCheck {

    private static final String FILE = ".acl-checksums";

    private IntegrityCheck() {
    }

    /** 记录（或覆盖）校验清单；安装完成后调用 */
    public static void record(Path versionDir, String versionId) {
        try {
            List<String> lines = new ArrayList<>();
            for (Path path : tracked(versionDir, versionId)) {
                if (Files.isRegularFile(path)) {
                    lines.add(sha256(path) + "  " + path.getFileName());
                }
            }
            Files.write(versionDir.resolve(FILE), lines);
        } catch (Exception ignored) {
        }
    }

    /**
     * 校验；清单不存在时直接通过（未安装过的新版本）。
     * @return 第一个问题描述；全部通过返回 null
     */
    public static String verify(Path versionDir, String versionId) {
        Path manifest = versionDir.resolve(FILE);
        if (!Files.isRegularFile(manifest)) {
            return null;
        }
        try {
            for (String line : Files.readAllLines(manifest)) {
                if (line.isBlank()) {
                    continue;
                }
                String[] parts = line.trim().split("\s+");
                if (parts.length < 2) {
                    continue;
                }
                Path file = versionDir.resolve(parts[1]);
                if (!Files.isRegularFile(file)) {
                    return "缺少文件：" + parts[1];
                }
                if (!sha256(file).equalsIgnoreCase(parts[0])) {
                    return "文件已损坏：" + parts[1];
                }
            }
            return null;
        } catch (Exception e) {
            return "校验失败：" + e.getMessage();
        }
    }

    private static List<Path> tracked(Path versionDir, String versionId) {
        return List.of(
                versionDir.resolve(versionId + ".jar"),
                versionDir.resolve(versionId + ".json"));
    }

    private static String sha256(Path path) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (var in = Files.newInputStream(path)) {
            byte[] buf = new byte[1 << 16];
            int read;
            while ((read = in.read(buf)) > 0) {
                md.update(buf, 0, read);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
