package com.mclauncher.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * LWJGL natives 解压：官方启动器会把 libraries 里的 *-natives-windows.jar 解到
 * versions/&lt;id&gt;/natives，再由 -Djava.library.path 指向该目录。
 * 版本 JSON 的 classifier 条目此前被跳过（未进 classpath），若不解压，
 * 游戏进程会在加载 lwjgl.dll 时直接退出且不写任何日志。
 */
public final class NativesExtractor {

    private NativesExtractor() {
    }

    /** 幂等：每次启动前覆盖解压，保证 dll 与库版本一致。 */
    public static int extract(Path gameDir, String versionId) throws IOException {
        Path libsRoot = gameDir.resolve("libraries");
        Path nativesDir = gameDir.resolve("versions").resolve(versionId).resolve("natives");
        if (!Files.isDirectory(libsRoot)) {
            return 0;
        }
        Files.createDirectories(nativesDir);

        List<Path> jars = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(libsRoot)) {
            walk.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith("-natives-windows.jar"))
                    .forEach(jars::add);
        }

        int count = 0;
        for (Path jar : jars) {
            count += unzipDlls(jar, nativesDir);
        }
        return count;
    }

    private static int unzipDlls(Path jar, Path target) {
        int n = 0;
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                if (e.isDirectory()) {
                    continue;
                }
                String name = e.getName();
                if (!name.toLowerCase().endsWith(".dll")) {
                    continue;
                }
                Path out = target.resolve(Path.of(name).getFileName().toString());
                try (InputStream in = zip.getInputStream(e)) {
                    Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
                    n++;
                }
            }
        } catch (IOException ignored) {
            // 单个 jar 损坏不影响其他原生库
        }
        return n;
    }
}
