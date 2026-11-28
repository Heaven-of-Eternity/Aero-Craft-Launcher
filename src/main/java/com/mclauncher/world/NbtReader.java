package com.mclauncher.world;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** 极简 NBT 读取器：只解析 level.dat / playerdata 需要的标量、字符串、列表与复合标签。 */
public final class NbtReader {

    private NbtReader() {
    }

    /** 读取 gzip 压缩的 NBT 根复合标签 */
    public static Map<String, Object> readGzip(Path file) throws IOException {
        try (InputStream raw = Files.newInputStream(file);
             DataInputStream in = new DataInputStream(new GZIPInputStream(raw))) {
            int type = in.readUnsignedByte();
            if (type != 10) {
                throw new IOException("根标签不是复合标签");
            }
            readString(in);
            @SuppressWarnings("unchecked")
            Map<String, Object> root = (Map<String, Object>) readPayload(in, type);
            return root;
        }
    }

    private static Object readPayload(DataInputStream in, int type) throws IOException {
        switch (type) {
            case 1 -> {
                return in.readByte();
            }
            case 2 -> {
                return in.readShort();
            }
            case 3 -> {
                return in.readInt();
            }
            case 4 -> {
                return in.readLong();
            }
            case 5 -> {
                return in.readFloat();
            }
            case 6 -> {
                return in.readDouble();
            }
            case 7 -> {
                byte[] bytes = new byte[in.readInt()];
                in.readFully(bytes);
                return bytes;
            }
            case 8 -> {
                return readString(in);
            }
            case 9 -> {
                int elementType = in.readUnsignedByte();
                int length = in.readInt();
                List<Object> list = new ArrayList<>(Math.max(0, Math.min(length, 4096)));
                for (int i = 0; i < length; i++) {
                    list.add(readPayload(in, elementType));
                }
                return list;
            }
            case 10 -> {
                Map<String, Object> map = new HashMap<>();
                while (true) {
                    int childType = in.readUnsignedByte();
                    if (childType == 0) {
                        return map;
                    }
                    String name = readString(in);
                    map.put(name, readPayload(in, childType));
                }
            }
            case 11 -> {
                int length = in.readInt();
                int[] values = new int[length];
                for (int i = 0; i < length; i++) {
                    values[i] = in.readInt();
                }
                return values;
            }
            case 12 -> {
                int length = in.readInt();
                long[] values = new long[length];
                for (int i = 0; i < length; i++) {
                    values[i] = in.readLong();
                }
                return values;
            }
            default -> throw new IOException("未知 NBT 类型 " + type);
        }
    }

    private static String readString(DataInputStream in) throws IOException {
        int length = in.readUnsignedShort();
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
    }

    /* ---------- 便捷取值 ---------- */

    public static String str(Map<String, Object> map, String key, String def) {
        Object v = map == null ? null : map.get(key);
        return v == null ? def : String.valueOf(v);
    }

    public static long num(Map<String, Object> map, String key, long def) {
        Object v = map == null ? null : map.get(key);
        return v instanceof Number n ? n.longValue() : def;
    }

    public static double dbl(Map<String, Object> map, String key, double def) {
        Object v = map == null ? null : map.get(key);
        return v instanceof Number n ? n.doubleValue() : def;
    }

    public static boolean bool(Map<String, Object> map, String key, boolean def) {
        Object v = map == null ? null : map.get(key);
        if (v instanceof Number n) {
            return n.byteValue() != 0;
        }
        return def;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> child(Map<String, Object> map, String key) {
        Object v = map == null ? null : map.get(key);
        return v instanceof Map ? (Map<String, Object>) v : null;
    }
}
