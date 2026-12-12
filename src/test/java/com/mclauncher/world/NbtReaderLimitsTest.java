package com.mclauncher.world;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 畸形 NBT 必须抛 IOException，而不是 StackOverflowError / OOM。 */
class NbtReaderLimitsTest {

    @Test
    void deeplyNestedCompoundIsRejected(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("level.dat");
        try (DataOutputStream out = gzip(file)) {
            out.writeByte(10);                    // root compound
            writeString(out, "");
            for (int i = 0; i < 5000; i++) {      // 5000 层嵌套
                out.writeByte(10);
                writeString(out, "");
            }
            for (int i = 0; i <= 5000; i++) {
                out.writeByte(0);                 // 逐层结束
            }
        }
        IOException e = assertThrows(IOException.class, () -> NbtReader.readGzip(file));
        assertTrue(e.getMessage().contains("嵌套过深"), e.getMessage());
    }

    @Test
    void hugeIntArrayLengthIsRejected(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("level.dat");
        try (DataOutputStream out = gzip(file)) {
            out.writeByte(10);
            writeString(out, "");
            out.writeByte(11);                    // int array
            writeString(out, "x");
            out.writeInt(Integer.MAX_VALUE);
            out.writeByte(0);
        }
        assertThrows(IOException.class, () -> NbtReader.readGzip(file));
    }

    @Test
    void negativeByteArrayLengthIsRejected(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("level.dat");
        try (DataOutputStream out = gzip(file)) {
            out.writeByte(10);
            writeString(out, "");
            out.writeByte(7);                     // byte array
            writeString(out, "x");
            out.writeInt(-1);
            out.writeByte(0);
        }
        assertThrows(IOException.class, () -> NbtReader.readGzip(file));
    }

    private static DataOutputStream gzip(Path file) throws IOException {
        return new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(file)));
    }

    private static void writeString(DataOutputStream out, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        out.writeShort(bytes.length);
        out.write(bytes);
    }
}
