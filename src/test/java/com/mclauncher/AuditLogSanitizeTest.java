package com.mclauncher;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AuditLogSanitizeTest {

    @Test
    void masksAccessTokenArgument() {
        String line = "java -cp x net.minecraft.client.main.Main --username a "
                + "--accessToken eyJhbGciOiJSUzI1NiJ9.payload.sig --uuid 123";
        String out = AuditLog.sanitize(line);
        assertFalse(out.contains("eyJhbGciOiJSUzI1NiJ9"), out);
        assertTrue(out.contains("--accessToken ***"), out);
        assertTrue(out.contains("--uuid 123"), out);
    }

    @Test
    void masksJsonAndBearer() {
        String json = "{\"accessToken\":\"abc.def.ghi\"}";
        assertFalse(AuditLog.sanitize(json).contains("abc.def.ghi"));
        String bearer = "Authorization: Bearer abcdef123456";
        assertFalse(AuditLog.sanitize(bearer).contains("abcdef123456"));
    }

    @Test
    void keepsNormalText() {
        String line = "[update] pending applied -> ACL-1.0.8.jar";
        assertEquals(line, AuditLog.sanitize(line));
    }
}
