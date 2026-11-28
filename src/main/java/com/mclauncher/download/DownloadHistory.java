package com.mclauncher.download;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** 下载历史：记录文件、落点、来源与时间（JSON 行，最多保留 200 条） */
public final class DownloadHistory {

    public record Entry(String time, String title, String url, String target, long size,
                        String icon) {
        public Entry(String time, String title, String url, String target, long size) {
            this(time, title, url, target, size, null);
        }
    }

    private static final Path FILE = com.mclauncher.AppHome.home()
            .resolve("download-history.jsonl");
    private static final int MAX = 200;

    private DownloadHistory() {
    }

    public static synchronized void add(String title, String url, Path target, long size) {
        try {
            Files.createDirectories(FILE.getParent());
            String icon = null;
            try {
                var meta = com.mclauncher.mod.ModMeta.read(target);
                if (meta != null && meta.icon() != null && meta.icon().length > 0) {
                    icon = java.util.Base64.getEncoder().encodeToString(meta.icon());
                }
            } catch (Exception ignored) {
            }
            String line = new com.google.gson.Gson().toJson(new Entry(
                    LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
                    title, url, target.toString(), size, icon));
            List<String> lines = new ArrayList<>();
            if (Files.isRegularFile(FILE)) {
                lines.addAll(Files.readAllLines(FILE));
            }
            lines.add(line);
            while (lines.size() > MAX) {
                lines.remove(0);
            }
            Files.write(FILE, lines);
        } catch (Exception ignored) {
        }
    }

    public static synchronized void remove(Entry entry) {
        try {
            if (!Files.isRegularFile(FILE)) {
                return;
            }
            var gson = new com.google.gson.Gson();
            List<String> keep = new ArrayList<>();
            boolean removed = false;
            for (String line : Files.readAllLines(FILE)) {
                try {
                    Entry e = gson.fromJson(line, Entry.class);
                    if (!removed && e != null && e.target().equals(entry.target())
                            && e.time().equals(entry.time())) {
                        removed = true;
                        continue;
                    }
                } catch (Exception ignored) {
                }
                keep.add(line);
            }
            Files.write(FILE, keep);
        } catch (Exception ignored) {
        }
    }

    public static synchronized void clear() {
        try {
            Files.deleteIfExists(FILE);
        } catch (Exception ignored) {
        }
    }

    public static synchronized List<Entry> recent(int limit) {
        List<Entry> out = new ArrayList<>();
        try {
            if (!Files.isRegularFile(FILE)) {
                return out;
            }
            var gson = new com.google.gson.Gson();
            List<String> lines = Files.readAllLines(FILE);
            for (int i = lines.size() - 1; i >= 0 && out.size() < limit; i--) {
                try {
                    out.add(gson.fromJson(lines.get(i), Entry.class));
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }
}
