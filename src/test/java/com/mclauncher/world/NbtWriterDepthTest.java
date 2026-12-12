package com.mclauncher.world;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 写入端也要有深度上限，避免构造出读不回来的 NBT。 */
class NbtWriterDepthTest {

    @Test
    void tooDeepMapIsRejected(@TempDir Path dir) {
        Map<String, Object> root = new HashMap<>();
        Map<String, Object> current = root;
        for (int i = 0; i < 600; i++) {
            Map<String, Object> child = new HashMap<>();
            current.put("c", child);
            current = child;
        }
        IOException e = assertThrows(IOException.class,
                () -> NbtWriter.writeGzip(dir.resolve("level.dat"), root));
        assertTrue(e.getMessage().contains("嵌套过深"), e.getMessage());
    }
}
