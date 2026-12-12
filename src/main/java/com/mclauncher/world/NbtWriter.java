package com.mclauncher.world;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/** 极简 NBT 写回：与 NbtReader 读取的类型一一对应，保证 level.dat 往返不失真。 */
public final class NbtWriter {

    private NbtWriter() {
    }

    public static void writeGzip(Path file, Map<String, Object> root) throws IOException {
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try (OutputStream raw = Files.newOutputStream(tmp);
             DataOutputStream out = new DataOutputStream(new GZIPOutputStream(raw))) {
            out.writeByte(10);
            writeString(out, "");
            for (Map.Entry<String, Object> e : root.entrySet()) {
                writeTag(out, e.getKey(), e.getValue(), 0);
            }
            out.writeByte(0);
        }
        Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static final int MAX_DEPTH = 512;

    private static void writeTag(DataOutputStream out, String name, Object value, int depth)
            throws IOException {
        if (depth > MAX_DEPTH) {
            throw new IOException("NBT 嵌套过深（>" + MAX_DEPTH + "），拒绝写入");
        }
        int type = typeOf(value);
        out.writeByte(type);
        writeString(out, name);
        writePayload(out, value, depth);
    }

    private static void writePayload(DataOutputStream out, Object value, int depth)
            throws IOException {
        if (depth > MAX_DEPTH) {
            throw new IOException("NBT 嵌套过深（>" + MAX_DEPTH + "），拒绝写入");
        }
        if (value instanceof Byte b) {
            out.writeByte(b);
        } else if (value instanceof Short s) {
            out.writeShort(s);
        } else if (value instanceof Integer i) {
            out.writeInt(i);
        } else if (value instanceof Long l) {
            out.writeLong(l);
        } else if (value instanceof Float f) {
            out.writeFloat(f);
        } else if (value instanceof Double d) {
            out.writeDouble(d);
        } else if (value instanceof byte[] bytes) {
            out.writeInt(bytes.length);
            out.write(bytes);
        } else if (value instanceof String s) {
            writeString(out, s);
        } else if (value instanceof int[] ints) {
            out.writeInt(ints.length);
            for (int v : ints) {
                out.writeInt(v);
            }
        } else if (value instanceof long[] longs) {
            out.writeInt(longs.length);
            for (long v : longs) {
                out.writeLong(v);
            }
        } else if (value instanceof List<?> list) {
            int elementType = list.isEmpty() ? 0 : typeOf(list.get(0));
            out.writeByte(elementType);
            out.writeInt(list.size());
            for (Object element : list) {
                writePayload(out, element, depth + 1);
            }
        } else if (value instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> e : map.entrySet()) {
                writeTag(out, String.valueOf(e.getKey()), e.getValue(), depth + 1);
            }
            out.writeByte(0);
        }
    }

    private static int typeOf(Object value) {
        if (value instanceof Byte) {
            return 1;
        }
        if (value instanceof Short) {
            return 2;
        }
        if (value instanceof Integer) {
            return 3;
        }
        if (value instanceof Long) {
            return 4;
        }
        if (value instanceof Float) {
            return 5;
        }
        if (value instanceof Double) {
            return 6;
        }
        if (value instanceof byte[]) {
            return 7;
        }
        if (value instanceof String) {
            return 8;
        }
        if (value instanceof List) {
            return 9;
        }
        if (value instanceof Map) {
            return 10;
        }
        if (value instanceof int[]) {
            return 11;
        }
        if (value instanceof long[]) {
            return 12;
        }
        return 8;
    }

    private static void writeString(DataOutputStream out, String s) throws IOException {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        out.writeShort(bytes.length);
        out.write(bytes);
    }
}
