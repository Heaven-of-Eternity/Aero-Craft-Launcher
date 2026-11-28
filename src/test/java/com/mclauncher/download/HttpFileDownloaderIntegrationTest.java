package com.mclauncher.download;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** 真实 CDN 下载一条小文件，验证 UA + Range 分段链路可用（CI 里默认跳过） */
@EnabledIfEnvironmentVariable(named = "ACL_NET_TESTS", matches = "1")
class HttpFileDownloaderIntegrationTest {

    @Test
    void downloadsRealFileFromModrinthCdn() throws Exception {
        System.setProperty("java.net.preferIPv4Stack", "true");
        long begun = System.currentTimeMillis();
        String url = "https://cdn.modrinth.com/data/P7dR8mSH/versions/lPHkrIVF/fabric-api-0.167.0%2B26.3.jar";
        Path tmp = Files.createTempFile("acl-dl-test", ".jar");
        Files.deleteIfExists(tmp);
        try {
            HttpFileDownloader downloader = new HttpFileDownloader(
                    url, tmp, 8, 0, "ACL/1.0.0");
            downloader.run(new HttpFileDownloader.Listener() {
                @Override
                public void onProgress(long received, long total, double speed) {
                }
            });
            long cost = System.currentTimeMillis() - begun;
            System.out.println("[dl-test] bytes=" + Files.size(tmp) + " costMs=" + cost);
            assertTrue(Files.isRegularFile(tmp), "文件应存在");
            assertTrue(Files.size(tmp) > 1_000_000, "文件大小应接近 1.8MB");
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
