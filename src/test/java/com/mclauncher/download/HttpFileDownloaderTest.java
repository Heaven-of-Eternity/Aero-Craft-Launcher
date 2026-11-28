package com.mclauncher.download;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class HttpFileDownloaderTest {

    private HttpServer server;
    private byte[] payload;
    private final AtomicBoolean rangeRequested = new AtomicBoolean();

    private String startServer(boolean supportsRange) throws Exception {
        payload = new byte[1024 * 1024];
        for (int i = 0; i < payload.length; i++) {
            payload[i] = (byte) (i * 31);
        }
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/file.bin", exchange -> {
            String range = exchange.getRequestHeaders().getFirst("Range");
            rangeRequested.set(range != null);
            if ("HEAD".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().add("Content-Length",
                        String.valueOf(payload.length));
                if (supportsRange) {
                    exchange.getResponseHeaders().add("Accept-Ranges", "bytes");
                }
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
                return;
            }
            if (supportsRange && range != null && range.startsWith("bytes=")) {
                String spec = range.substring("bytes=".length());
                int dash = spec.indexOf('-');
                int start = Integer.parseInt(spec.substring(0, dash));
                int end = Integer.parseInt(spec.substring(dash + 1));
                end = Math.min(end, payload.length - 1);
                int len = end - start + 1;
                exchange.getResponseHeaders().add("Content-Range",
                        "bytes " + start + "-" + end + "/" + payload.length);
                exchange.sendResponseHeaders(206, len);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(payload, start, len);
                }
                return;
            }
            exchange.sendResponseHeaders(200, payload.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(payload);
            }
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/file.bin";
    }

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private void downloadAndAssert(String url) throws Exception {
        Path target = Files.createTempFile("acl-dl", ".bin");
        Files.deleteIfExists(target);
        try {
            new HttpFileDownloader(url, target, 4, 0, "ACL-test").run(
                    new HttpFileDownloader.Listener() {
                        @Override
                        public void onProgress(long received, long total, double speed) {
                        }

                        @Override
                        public void onMessage(String message) {
                        }
                    });
            assertTrue(Files.isRegularFile(target), "文件应下载完成");
            assertArrayEquals(payload, Files.readAllBytes(target), "内容应一致");
        } finally {
            Files.deleteIfExists(target);
        }
    }

    @Test
    void downloadsWithRangeSupport() throws Exception {
        String url = startServer(true);
        downloadAndAssert(url);
        assertTrue(rangeRequested.get(), "应使用 Range 分段");
    }

    @Test
    void fallsBackWhenServerIgnoresRange() throws Exception {
        String url = startServer(false);
        downloadAndAssert(url);
    }
}
