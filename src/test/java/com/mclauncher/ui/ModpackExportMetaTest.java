package com.mclauncher.ui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;

/** 导出元信息：标准清单保持标准，完整信息写入 acl-pack.json */
class ModpackExportMetaTest {

    private Path makeInstance(Path gameDir) throws Exception {
        Path inst = gameDir.resolve("versions").resolve("testpack");
        Files.createDirectories(inst.resolve("mods"));
        Files.writeString(inst.resolve("mods").resolve("a.jar"), "x");
        Files.writeString(inst.resolve("acl-modpack.txt"),
                "name=testpack\nminecraft=1.21.11\nloader=fabric\n");
        return inst;
    }

    /** 通过反射调用私有 export */
    private void export(Path inst, Path out, String type) throws Exception {
        Method m = Class.forName("com.mclauncher.ui.ModpackExportWizard")
                .getDeclaredMethod("export", Path.class, Path.class, String.class,
                        String.class, String.class, String.class, String.class,
                        Map.class, Map.class,
                        java.util.function.Consumer.class,
                        java.util.function.Consumer.class);
        m.setAccessible(true);
        Map<String, Boolean> selection = new LinkedHashMap<>();
        selection.put("mods/a.jar", true);
        Map<String, String> extras = new LinkedHashMap<>();
        extras.put("url", "https://example.com/pack");
        extras.put("minMemory", "4096");
        extras.put("javaVersions", "21");
        extras.put("launchArgs", "--width 1280");
        extras.put("jvmArgs", "-XX:+UseG1GC");
        CountDownLatch done = new CountDownLatch(1);
        m.invoke(null, inst, out, type, "TestPack", "1.0", "me", "desc", selection, extras,
                (java.util.function.Consumer<Path>) p -> done.countDown(),
                (java.util.function.Consumer<Exception>) e -> {
                    e.printStackTrace();
                    done.countDown();
                });
        assertTrue(done.await(60, TimeUnit.SECONDS), "导出应在超时前完成");
        assertTrue(Files.isRegularFile(out), "应生成 zip");
    }

    private String entry(ZipFile zf, String name) throws Exception {
        var e = zf.getEntry(name);
        assertNotNull(e, "缺少 " + name);
        try (var in = zf.getInputStream(e)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void curseForgeKeepsStandardManifestAndFullAclMeta(@TempDir Path game) throws Exception {
        Path inst = makeInstance(game);
        Path out = game.resolve("cf.zip");
        export(inst, out, "curseforge");
        try (ZipFile zf = new ZipFile(out.toFile())) {
            String manifest = entry(zf, "manifest.json");
            assertFalse(manifest.contains("minMemory"), "CF manifest 不应有非标准字段");
            String acl = entry(zf, "acl-pack.json");
            assertTrue(acl.contains("\"minMemory\":4096"), acl);
            assertTrue(acl.contains("\"javaVersions\":\"21\""), acl);
            assertTrue(acl.contains("https://example.com/pack"), acl);
            assertTrue(entry(zf, "mcbbs.packmeta").contains("minMemory"), "HMCL 清单应保留内存");
        }
    }

    @Test
    void multiMcUsesMemoryFromMetadata(@TempDir Path game) throws Exception {
        Path inst = makeInstance(game);
        Path out = game.resolve("mmc.zip");
        export(inst, out, "multimc");
        try (ZipFile zf = new ZipFile(out.toFile())) {
            String cfg = entry(zf, "instance.cfg");
            assertTrue(cfg.contains("OverrideMemory=true"), cfg);
            assertTrue(cfg.contains("MaxMemAlloc=4096"), cfg);
            assertTrue(cfg.contains("OverrideJavaArgs=true"), cfg);
        }
    }
}
