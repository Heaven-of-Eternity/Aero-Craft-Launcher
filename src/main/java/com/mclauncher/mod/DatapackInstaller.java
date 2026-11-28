package com.mclauncher.mod;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 数据包安装：与 HMCL 的 DataPack#installPack 保持同一套规则。
 *
 * <ul>
 *   <li>单包 zip（根目录有 pack.mcmeta）→ 整个 zip 复制到 {@code saves/<世界>/datapacks/}；</li>
 *   <li>多包 zip（内部有 datapacks/ 目录）→ 解出其中内容到该目录，并按需写入 resources.zip；</li>
 *   <li>安装前按名字去掉同名旧包（含 .disabled），避免重复。</li>
 * </ul>
 */
public final class DatapackInstaller {

    private DatapackInstaller() {
    }

    /** @return 安装后的数据包目录 */
    public static Path install(Path zipFile, Path worldDir) throws IOException {
        Path datapacks = worldDir.resolve("datapacks");
        Files.createDirectories(datapacks);

        boolean singlePack;
        try (ZipFile zip = new ZipFile(zipFile.toFile())) {
            boolean hasMeta = zip.getEntry("pack.mcmeta") != null;
            boolean hasFolder = zip.getEntry("datapacks/") != null;
            if (!hasMeta && !hasFolder) {
                throw new IOException("这个 zip 既没有 pack.mcmeta 也没有 datapacks/，不是数据包");
            }
            singlePack = hasMeta && !hasFolder;

            String baseName = zipFile.getFileName().toString();
            if (baseName.toLowerCase().endsWith(".zip")) {
                baseName = baseName.substring(0, baseName.length() - 4);
            }
            removeExisting(datapacks, baseName);

            if (singlePack) {
                Path target = datapacks.resolve(zipFile.getFileName().toString());
                Files.copy(zipFile, target, StandardCopyOption.REPLACE_EXISTING);
                return datapacks;
            }

            // 多包：解出 datapacks/ 下的内容
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (entry.isDirectory() || !name.startsWith("datapacks/")) {
                    continue;
                }
                Path out = datapacks.resolve(name.substring("datapacks/".length()));
                Files.createDirectories(out.getParent());
                try (InputStream in = zip.getInputStream(entry)) {
                    Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            // 资源包部分：resources.zip 放进存档目录（HMCL 同规则）
            ZipEntry resources = zip.getEntry("resources.zip");
            if (resources != null) {
                try (InputStream in = zip.getInputStream(resources)) {
                    Files.copy(in, worldDir.resolve("resources.zip"),
                            StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        return datapacks;
    }

    /** 删掉同名旧包（含 .zip / .zip.disabled / 同名目录） */
    private static void removeExisting(Path datapacks, String baseName) throws IOException {
        if (!Files.isDirectory(datapacks)) {
            return;
        }
        try (var stream = Files.list(datapacks)) {
            for (Path p : stream.toList()) {
                String n = p.getFileName().toString();
                String stripped = n.endsWith(".disabled")
                        ? n.substring(0, n.length() - ".disabled".length()) : n;
                if (stripped.endsWith(".zip")) {
                    stripped = stripped.substring(0, stripped.length() - 4);
                }
                if (stripped.equalsIgnoreCase(baseName)) {
                    if (Files.isDirectory(p)) {
                        deleteDir(p);
                    } else {
                        Files.deleteIfExists(p);
                    }
                }
            }
        }
    }

    private static void deleteDir(Path dir) throws IOException {
        try (var stream = Files.walk(dir)) {
            for (Path p : stream.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }
}
