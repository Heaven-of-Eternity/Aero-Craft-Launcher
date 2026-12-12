package com.mclauncher.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TokenCipherTest {

    @Test
    void roundTripPreservesChineseAndSymbols() {
        String plain = "令牌-测试_token.123/~+= @#$%^&*";
        String enc = TokenCipher.encrypt(plain);
        assertNotEquals(plain, enc);
        assertTrue(enc.startsWith("enc:v1:"), "应带版本前缀");
        assertEquals(plain, TokenCipher.decrypt(enc), "往返必须等价");
    }

    @Test
    void encryptIsIdempotent() {
        String once = TokenCipher.encrypt("abc");
        assertEquals(once, TokenCipher.encrypt(once), "已加密的值不应二次加密");
    }

    @Test
    void decryptBrokenCiphertextReturnsNull() {
        assertNull(TokenCipher.decrypt("enc:v1:AAAA"));
        assertNull(TokenCipher.decrypt("enc:v1:"));
    }

    @Test
    void decryptPlaintextReturnsAsIs() {
        assertEquals("hello", TokenCipher.decrypt("hello"), "明文原样返回");
        assertNull(TokenCipher.decrypt(null), "null 原样返回");
    }

    @Test
    void encryptBlankReturnsAsIs() {
        assertEquals("", TokenCipher.encrypt(""));
        assertNull(TokenCipher.encrypt(null));
    }
}
