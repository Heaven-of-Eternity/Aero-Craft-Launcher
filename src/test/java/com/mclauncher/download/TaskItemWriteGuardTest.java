package com.mclauncher.download;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 约束：TaskItem 的 JavaFX 属性只能通过 setXxx 入口写入，
 * 不能在别处直接 set 属性值（那会把属性变更事件发到 worker 线程）。
 */
class TaskItemWriteGuardTest {

    private static final List<String> FORBIDDEN = List.of(
            "progressProperty().set(",
            "stateProperty().set(",
            "subtitleProperty().set(",
            "titleProperty().set(",
            "iconUrlProperty().set(");

    @Test
    void noDirectTaskPropertyWritesOutsideTaskItem() throws IOException {
        Path root = Path.of("src/main/java/com/mclauncher");
        assumeTrue(Files.isDirectory(root), "source tree not available");
        StringBuilder offenders = new StringBuilder();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                for (String pattern : FORBIDDEN) {
                    int index = text.indexOf(pattern);
                    if (index >= 0) {
                        offenders.append(file.getFileName()).append(": ").append(pattern).append('\n');
                    }
                }
            }
        }
        assertTrue(offenders.isEmpty(), "直接写 TaskItem 属性：\n" + offenders);
    }
}
