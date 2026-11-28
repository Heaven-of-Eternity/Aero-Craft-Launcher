package com.mclauncher.version;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class IntegrityCheckTest {

    @Test
    void verifyPassesThenDetectsCorruption(@TempDir Path dir) throws Exception {
        Path jar = dir.resolve("inst.jar");
        Path json = dir.resolve("inst.json");
        Files.writeString(jar, "jar-bytes");
        Files.writeString(json, "{\"id\":\"inst\"}");
        IntegrityCheck.record(dir, "inst");
        assertNull(IntegrityCheck.verify(dir, "inst"), "刚记录时应通过");

        Files.writeString(jar, "tampered");
        String problem = IntegrityCheck.verify(dir, "inst");
        assertNotNull(problem);
        assertTrue(problem.contains("损坏") || problem.contains("缺少"), problem);
    }

    @Test
    void missingFileIsReported(@TempDir Path dir) throws Exception {
        Path jar = dir.resolve("inst.jar");
        Files.writeString(jar, "x");
        Files.writeString(dir.resolve("inst.json"), "{}");
        IntegrityCheck.record(dir, "inst");
        Files.delete(jar);
        String problem = IntegrityCheck.verify(dir, "inst");
        assertNotNull(problem);
        assertTrue(problem.contains("缺少"));
    }

    @Test
    void noManifestMeansPass(@TempDir Path dir) {
        assertNull(IntegrityCheck.verify(dir, "inst"));
    }
}
