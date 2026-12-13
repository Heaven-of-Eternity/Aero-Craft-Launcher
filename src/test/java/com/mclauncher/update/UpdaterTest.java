package com.mclauncher.update;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UpdaterTest {

    private static java.security.KeyPair signingKey;

    @org.junit.jupiter.api.BeforeAll
    static void makeKey() throws Exception {
        signingKey = java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }

    private static String sign(String canonical) {
        try {
            java.security.Signature sig = java.security.Signature.getInstance("Ed25519");
            sig.initSign(signingKey.getPrivate());
            sig.update(canonical.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.Base64.getEncoder().encodeToString(sig.sign());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private HttpServer server;
    private final List<String> requests = new ArrayList<>();
    private byte[] payload = new byte[]{1, 2, 3, 4, 5};
    private boolean corruptSha256;
    private boolean tamperAfterSigning;
    private boolean unsignedManifest;
    private String manifestVersion = "9.9.9";

    @BeforeEach
    void start() throws Exception {
        System.setProperty("acl.update.pubkey",
                java.util.Base64.getEncoder().encodeToString(
                        signingKey.getPublic().getEncoded()));
        System.setProperty("acl.selftest", "true");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/update.json", ex -> {
            requests.add(ex.getRequestURI().toString());
            String sha;
            String sha256;
            try {
                sha = shaOf(payload);
                sha256 = sha256Of(payload);
            } catch (Exception e) {
                sha = "";
                sha256 = "";
            }
            if (corruptSha256) {
                sha256 = ("00" + sha256);
            }
            String jarUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/acl.jar";
            String canonical = Updater.canonicalPayload(manifestVersion, jarUrl, sha256, false,
                    "测试", java.util.List.of());
            String sig = sign(canonical);
            String notes = tamperAfterSigning ? "被篡改" : "测试";
            String json = "{\"version\":\"" + manifestVersion + "\",\"jar\":\"" + jarUrl
                    + "\",\"jarsha1\":\"" + sha + "\",\"jarsha256\":\"" + sha256
                    + "\",\"force\":false,\"notes\":\"" + notes
                    + (unsignedManifest ? "" : "\",\"sig\":\"" + sig) + "\"}";
            byte[] body = json.getBytes();
            ex.sendResponseHeaders(200, body.length);
            try (OutputStream out = ex.getResponseBody()) {
                out.write(body);
            }
        });
        server.createContext("/acl.jar", ex -> {
            ex.sendResponseHeaders(200, payload.length);
            try (OutputStream out = ex.getResponseBody()) {
                out.write(payload);
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
        System.clearProperty("acl.update.pubkey");
        System.clearProperty("acl.selftest");
    }

    @Test
    void unsignedLegacyManifestIsAllowed() throws Exception {
        unsignedManifest = true;
        manifestVersion = "1.0.0";
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/update.json";
        assertNull(Updater.check(url));   // 低于 MIN_SIGNED_VERSION：允许，且不比当前新
    }

    @Test
    void unsignedNewManifestIsRejected() throws Exception {
        unsignedManifest = true;
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/update.json";
        assertThrows(IllegalStateException.class, () -> Updater.check(url));
    }

    @Test
    void rejectsManifestWithoutValidSignature() throws Exception {
        tamperAfterSigning = true;
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/update.json";
        assertThrows(IllegalStateException.class, () -> Updater.check(url));
    }

    private static String sha256Of(byte[] data) throws Exception {
        Path tmp = Files.createTempFile("sha256", ".bin");
        Files.write(tmp, data);
        String s = Updater.sha256(tmp);
        Files.deleteIfExists(tmp);
        return s;
    }

    private static String shaOf(byte[] data) throws Exception {
        Path tmp = Files.createTempFile("sha", ".bin");
        Files.write(tmp, data);
        String s = Updater.sha1(tmp);
        Files.deleteIfExists(tmp);
        return s;
    }

    @Test
    void manifestCandidatesFallBackToGhproxy() {
        var list = Updater.candidates("https://raw.githubusercontent.com/o/r/main/update.json", "");
        assertEquals(2, list.size());
        assertEquals("https://ghproxy.net/https://raw.githubusercontent.com/o/r/main/update.json",
                list.get(1));

        var already = Updater.candidates(
                "https://ghproxy.net/https://raw.githubusercontent.com/o/r/main/update.json", "");
        assertEquals(1, already.size(), "已经是代理地址时不应重复加代理");
    }

    @Test
    void detectsNewerVersion() {
        assertTrue(Updater.compare("1.2.0", "1.1.9") > 0);
        assertTrue(Updater.compare("1.0.10", "1.0.9") > 0);
        assertEquals(0, Updater.compare("1.0.0", "1.0.0"));
        assertTrue(Updater.compare("0.9", "1.0") < 0);
    }

    @Test
    void checkReturnsUpdateInfo() throws Exception {
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/update.json";
        Updater.UpdateInfo info = Updater.check(url);
        assertNotNull(info);
        assertEquals("9.9.9", info.version());
        assertFalse(info.force());
        assertEquals("测试", info.notes());
        assertTrue(requests.get(0).contains("version="));
    }

    @Test
    void downloadRejectsWrongSha256(@TempDir Path dir) throws Exception {
        corruptSha256 = true;
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/update.json";
        Updater.UpdateInfo info = Updater.check(url);
        assertThrows(IllegalStateException.class, () -> Updater.download(info, p -> { }));
    }

    @Test
    void downloadVerifiesSha1(@TempDir Path dir) throws Exception {
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/update.json";
        Updater.UpdateInfo info = Updater.check(url);
        List<Double> progress = new ArrayList<>();
        Path file = Updater.download(info, progress::add);
        try {
            assertTrue(Files.isRegularFile(file));
            assertArrayEquals(payload, Files.readAllBytes(file));
            assertEquals(1.0, progress.get(progress.size() - 1), 1e-9);
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    void downloadRejectsBadSha1() throws Exception {
        payload = new byte[]{9, 9, 9};   // 让声明的 sha1 与实际内容不一致
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/update.json";
        // 先按旧 payload 生成 json 里的 sha1
        byte[] served = new byte[]{1, 2, 3, 4, 5};
        payload = served;
        Updater.UpdateInfo info = Updater.check(url);
        // 篡改内容
        payload = new byte[]{7, 7, 7};
        assertThrows(IllegalStateException.class, () -> Updater.download(info, null));
    }
}
