package com.mclauncher.server;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * 极简 NBT 读写（只覆盖 servers.dat 需要的类型，但解析时保留未知结构）。
 * 值类型：Byte/Short/Integer/Long/Float/Double/String、byte[]、int[]、long[]、
 * List&lt;Object&gt;、Map&lt;String,Object&gt;。
 */
public final class Nbt {

    private Nbt() {
    }

    public static Map<String, Object> read(InputStream raw) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(raw))) {
            int type = in.readUnsignedByte();
            if (type != 10) {
                throw new IOException("servers.dat 根标签不是 compound");
            }
            in.readUTF();   // 根名称
            return readCompound(in);
        }
    }

    public static Map<String, Object> readBytes(byte[] bytes) throws IOException {
        return read(new ByteArrayInputStream(bytes));
    }

    public static byte[] writeBytes(Map<String, Object> root) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            writeRoot(out, root);
        }
        return bytes.toByteArray();
    }

    public static void write(OutputStream raw, Map<String, Object> root) throws IOException {
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(raw))) {
            writeRoot(out, root);
        }
    }

    private static void writeRoot(DataOutputStream out, Map<String, Object> root) throws IOException {
        out.writeByte(10);
        out.writeUTF("");
        writeCompound(out, root);
    }

    private static Map<String, Object> readCompound(DataInputStream in) throws IOException {
        Map<String, Object> map = new LinkedHashMap<>();
        while (true) {
            int type = in.readUnsignedByte();
            if (type == 0) {
                return map;
            }
            String name = in.readUTF();
            map.put(name, readPayload(in, type));
        }
    }

    private static Object readPayload(DataInputStream in, int type) throws IOException {
        return switch (type) {
            case 1 -> in.readByte();
            case 2 -> in.readShort();
            case 3 -> in.readInt();
            case 4 -> in.readLong();
            case 5 -> in.readFloat();
            case 6 -> in.readDouble();
            case 7 -> {
                byte[] data = new byte[in.readInt()];
                in.readFully(data);
                yield data;
            }
            case 8 -> in.readUTF();
            case 9 -> {
                int elemType = in.readUnsignedByte();
                int size = in.readInt();
                List<Object> list = new ArrayList<>(Math.max(0, Math.min(size, 4096)));
                for (int i = 0; i < size; i++) {
                    list.add(readPayload(in, elemType));
                }
                yield list;
            }
            case 10 -> readCompound(in);
            case 11 -> {
                int[] data = new int[in.readInt()];
                for (int i = 0; i < data.length; i++) {
                    data[i] = in.readInt();
                }
                yield data;
            }
            case 12 -> {
                long[] data = new long[in.readInt()];
                for (int i = 0; i < data.length; i++) {
                    data[i] = in.readLong();
                }
                yield data;
            }
            default -> throw new IOException("未知 NBT 类型: " + type);
        };
    }

    private static void writeCompound(DataOutputStream out, Map<String, Object> map) throws IOException {
        for (Map.Entry<String, Object> e : map.entrySet()) {
            Object value = e.getValue();
            int type = typeOf(value);
            if (type == 0) {
                continue;
            }
            out.writeByte(type);
            out.writeUTF(e.getKey());
            writePayload(out, value, type);
        }
        out.writeByte(0);
    }

    private static void writePayload(DataOutputStream out, Object value, int type) throws IOException {
        switch (type) {
            case 1 -> out.writeByte((Byte) value);
            case 2 -> out.writeShort((Short) value);
            case 3 -> out.writeInt((Integer) value);
            case 4 -> out.writeLong((Long) value);
            case 5 -> out.writeFloat((Float) value);
            case 6 -> out.writeDouble((Double) value);
            case 7 -> {
                byte[] data = (byte[]) value;
                out.writeInt(data.length);
                out.write(data);
            }
            case 8 -> out.writeUTF((String) value);
            case 9 -> {
                List<?> list = (List<?>) value;
                int elemType = list.isEmpty() ? 0 : typeOf(list.get(0));
                out.writeByte(elemType);
                out.writeInt(list.size());
                for (Object item : list) {
                    writePayload(out, item, elemType);
                }
            }
            case 10 -> {
                @SuppressWarnings("unchecked")
                Map<String, Object> map = (Map<String, Object>) value;
                writeCompound(out, map);
            }
            case 11 -> {
                int[] data = (int[]) value;
                out.writeInt(data.length);
                for (int v : data) {
                    out.writeInt(v);
                }
            }
            case 12 -> {
                long[] data = (long[]) value;
                out.writeInt(data.length);
                for (long v : data) {
                    out.writeLong(v);
                }
            }
            default -> throw new IOException("无法写入 NBT 类型: " + type);
        }
    }

    private static int typeOf(Object value) {
        if (value instanceof Byte) return 1;
        if (value instanceof Short) return 2;
        if (value instanceof Integer) return 3;
        if (value instanceof Long) return 4;
        if (value instanceof Float) return 5;
        if (value instanceof Double) return 6;
        if (value instanceof byte[]) return 7;
        if (value instanceof String) return 8;
        if (value instanceof List) return 9;
        if (value instanceof Map) return 10;
        if (value instanceof int[]) return 11;
        if (value instanceof long[]) return 12;
        return 0;
    }

    /** 便于写入字符串：UTF-8 字节长度校验在 DataOutputStream 内完成 */
    static String utf8(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
