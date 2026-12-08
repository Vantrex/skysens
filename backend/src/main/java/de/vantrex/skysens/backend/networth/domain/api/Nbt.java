package de.vantrex.skysens.backend.networth.domain.api;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Reads the Hypixel API's item data: base64 of gzipped binary NBT (Java edition, big endian), as SkyHelper's
 * {@code decodeNbtData} does with prismarine-nbt's {@code simplify}. Compounds become {@link LinkedHashMap} in NBT
 * order, lists and arrays {@link List}, byte/short/int/long {@link Long}, float/double {@link Double}, strings
 * {@link String} (the same types the mod's SNBT reader gives the engine).
 */
public final class Nbt {

    /** Decoded size limit of one blob; a profile's biggest (an ender chest page, a backpack) is far below. */
    static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final int MAX_DEPTH = 64;

    private Nbt() {
    }

    /**
     * The root compound of a base64, gzipped NBT blob.
     *
     * @throws IllegalArgumentException if it isn't one
     */
    public static Map<String, Object> decode(String base64) {
        byte[] gzipped;
        try {
            gzipped = Base64.getMimeDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("not base64", e);
        }
        return decode(gzipped);
    }

    /**
     * The root compound of gzipped NBT bytes.
     *
     * @throws IllegalArgumentException if they aren't
     */
    public static Map<String, Object> decode(byte[] gzipped) {
        try (DataInputStream in = new DataInputStream(new LimitedInputStream(
                new GZIPInputStream(new ByteArrayInputStream(gzipped)), MAX_BYTES))) {
            int type = in.readUnsignedByte();
            if (type != 10) {
                throw new IllegalArgumentException("root is not a compound");
            }
            in.readUTF(); // root name, usually empty
            return compound(in, 0);
        } catch (IOException e) {
            throw new IllegalArgumentException("not gzipped NBT: " + e.getClass().getSimpleName(), e);
        }
    }

    /** The {@code i} list of item data (the items of an inventory); empty for a blob without one. */
    public static List<Map<String, Object>> items(String base64) {
        return items(decode(base64));
    }

    /** The {@code i} list of gzipped NBT bytes (a cake bag's content). */
    public static List<Map<String, Object>> items(byte[] gzipped) {
        return items(decode(gzipped));
    }

    private static List<Map<String, Object>> items(Map<String, Object> root) {
        Object list = root.get("i");
        List<Map<String, Object>> items = new ArrayList<>();
        if (list instanceof List<?> entries) {
            for (Object entry : entries) {
                if (entry instanceof Map<?, ?> map) {
                    items.add(cast(map));
                }
            }
        }
        return items;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> cast(Map<?, ?> map) {
        return (Map<String, Object>) map;
    }

    private static Map<String, Object> compound(DataInputStream in, int depth) throws IOException {
        check(depth);
        Map<String, Object> out = new LinkedHashMap<>();
        while (true) {
            int type = in.readUnsignedByte();
            if (type == 0) {
                return out;
            }
            String name = in.readUTF();
            out.put(name, payload(in, type, depth + 1));
        }
    }

    private static Object payload(DataInputStream in, int type, int depth) throws IOException {
        check(depth);
        return switch (type) {
            case 1 -> (long) in.readByte();
            case 2 -> (long) in.readShort();
            case 3 -> (long) in.readInt();
            case 4 -> in.readLong();
            case 5 -> (double) in.readFloat();
            case 6 -> in.readDouble();
            case 7 -> {
                int length = length(in);
                List<Object> bytes = new ArrayList<>(length);
                for (int i = 0; i < length; i++) {
                    bytes.add((long) in.readByte());
                }
                yield bytes;
            }
            case 8 -> in.readUTF(); // NBT strings are modified UTF-8, as readUTF expects
            case 9 -> {
                int elementType = in.readUnsignedByte();
                int length = length(in);
                List<Object> list = new ArrayList<>(Math.min(length, 1024));
                for (int i = 0; i < length; i++) {
                    list.add(payload(in, elementType, depth + 1));
                }
                yield list;
            }
            case 10 -> compound(in, depth);
            case 11 -> {
                int length = length(in);
                List<Object> ints = new ArrayList<>(Math.min(length, 1024));
                for (int i = 0; i < length; i++) {
                    ints.add((long) in.readInt());
                }
                yield ints;
            }
            case 12 -> {
                int length = length(in);
                List<Object> longs = new ArrayList<>(Math.min(length, 1024));
                for (int i = 0; i < length; i++) {
                    longs.add(in.readLong());
                }
                yield longs;
            }
            default -> throw new IOException("unknown tag type " + type);
        };
    }

    private static int length(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length < 0 || length > MAX_BYTES) {
            throw new IOException("bad length " + length);
        }
        return length;
    }

    private static void check(int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            throw new IOException("nested too deep");
        }
    }

    /** Stops a gzip bomb: fails once more than {@code limit} bytes were read. */
    private static final class LimitedInputStream extends InputStream {
        private final InputStream in;
        private long left;

        LimitedInputStream(InputStream in, long limit) {
            this.in = in;
            this.left = limit;
        }

        @Override
        public int read() throws IOException {
            if (left <= 0) {
                throw new EOFException("too large");
            }
            int b = in.read();
            if (b >= 0) {
                left--;
            }
            return b;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (left <= 0) {
                throw new EOFException("too large");
            }
            int n = in.read(buffer, offset, (int) Math.min(length, left));
            if (n > 0) {
                left -= n;
            }
            return n;
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }
}
