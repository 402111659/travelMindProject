package com.travelmind.geo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A small reader for Mapbox Vector Tiles (the protobuf format OpenFreeMap serves). It only reads what we
 * need: point features of the named layers, with their id, properties and position inside the tile.
 */
public final class MvtReader {
    private MvtReader() {}

    /** A point feature. x and y are tile coordinates from 0 to extent, y pointing down. */
    public record Feature(String layer, long id, Map<String, Object> props, double x, double y, int extent) {}

    public static List<Feature> points(byte[] tile, Set<String> layers) {
        List<Feature> out = new ArrayList<>();
        Pb pb = new Pb(tile, 0, tile.length);
        while (pb.more()) {
            int key = (int) pb.varint();
            if (key >>> 3 == 3 && (key & 7) == 2) {
                int len = (int) pb.varint();
                readLayer(new Pb(tile, pb.pos, pb.pos + len), layers, out);
                pb.pos += len;
            } else {
                pb.skip(key & 7);
            }
        }
        return out;
    }

    private static void readLayer(Pb pb, Set<String> wanted, List<Feature> out) {
        String name = null;
        int extent = 4096;
        List<String> keys = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        List<int[]> features = new ArrayList<>(); // start, end of each feature message
        while (pb.more()) {
            int key = (int) pb.varint();
            int field = key >>> 3;
            if ((key & 7) == 2) {
                int len = (int) pb.varint();
                int start = pb.pos;
                switch (field) {
                    case 1 -> name = pb.string(len);
                    case 2 -> features.add(new int[] {start, start + len});
                    case 3 -> keys.add(pb.string(len));
                    case 4 -> values.add(readValue(new Pb(pb.buf, start, start + len)));
                    default -> { }
                }
                pb.pos = start + len;
            } else if (field == 5 && (key & 7) == 0) {
                extent = (int) pb.varint();
            } else {
                pb.skip(key & 7);
            }
        }
        if (name == null || !wanted.contains(name)) return;
        for (int[] f : features) {
            Feature feature = readFeature(new Pb(pb.buf, f[0], f[1]), name, keys, values, extent);
            if (feature != null) out.add(feature);
        }
    }

    private static Feature readFeature(Pb pb, String layer, List<String> keys, List<Object> values, int extent) {
        long id = 0;
        int type = 0;
        int[] tags = new int[0];
        int[] geom = new int[0];
        while (pb.more()) {
            int key = (int) pb.varint();
            int field = key >>> 3;
            if (field == 1 && (key & 7) == 0) id = pb.varint();
            else if (field == 3 && (key & 7) == 0) type = (int) pb.varint();
            else if ((field == 2 || field == 4) && (key & 7) == 2) {
                int len = (int) pb.varint();
                int[] packed = pb.packed(len);
                if (field == 2) tags = packed; else geom = packed;
            } else pb.skip(key & 7);
        }
        if (type != 1 || geom.length < 3) return null; // points only
        int cmd = geom[0] & 7;
        if (cmd != 1) return null;
        double x = zigzag(geom[1]);
        double y = zigzag(geom[2]);
        Map<String, Object> props = new HashMap<>();
        for (int i = 0; i + 1 < tags.length; i += 2) {
            if (tags[i] < keys.size() && tags[i + 1] < values.size()) props.put(keys.get(tags[i]), values.get(tags[i + 1]));
        }
        return new Feature(layer, id, props, x, y, extent);
    }

    private static Object readValue(Pb pb) {
        Object v = null;
        while (pb.more()) {
            int key = (int) pb.varint();
            int field = key >>> 3;
            switch (key & 7) {
                case 2 -> { int len = (int) pb.varint(); v = pb.string(len); }
                case 5 -> v = (double) Float.intBitsToFloat(pb.fixed32());
                case 1 -> v = Double.longBitsToDouble(pb.fixed64());
                case 0 -> {
                    long raw = pb.varint();
                    v = field == 6 ? (raw >>> 1) ^ -(raw & 1) : field == 7 ? (Object) (raw != 0) : (Object) raw;
                }
                default -> pb.skip(key & 7);
            }
        }
        return v;
    }

    private static int zigzag(int n) {
        return (n >>> 1) ^ -(n & 1);
    }

    /** Minimal protobuf cursor. */
    private static final class Pb {
        final byte[] buf;
        int pos;
        final int end;

        Pb(byte[] buf, int pos, int end) {
            this.buf = buf;
            this.pos = pos;
            this.end = end;
        }

        boolean more() {
            return pos < end;
        }

        long varint() {
            long result = 0;
            int shift = 0;
            while (true) {
                byte b = buf[pos++];
                result |= (long) (b & 0x7f) << shift;
                if ((b & 0x80) == 0) return result;
                shift += 7;
                if (shift > 63) throw new IllegalStateException("bad varint");
            }
        }

        int fixed32() {
            int v = (buf[pos] & 0xff) | (buf[pos + 1] & 0xff) << 8 | (buf[pos + 2] & 0xff) << 16 | (buf[pos + 3] & 0xff) << 24;
            pos += 4;
            return v;
        }

        long fixed64() {
            long lo = fixed32() & 0xffffffffL;
            long hi = fixed32() & 0xffffffffL;
            return lo | hi << 32;
        }

        String string(int len) {
            String s = new String(buf, pos, len, java.nio.charset.StandardCharsets.UTF_8);
            pos += len;
            return s;
        }

        int[] packed(int len) {
            int stop = pos + len;
            List<Integer> vals = new ArrayList<>();
            while (pos < stop) vals.add((int) varint());
            return vals.stream().mapToInt(Integer::intValue).toArray();
        }

        void skip(int wireType) {
            switch (wireType) {
                case 0 -> varint();
                case 1 -> pos += 8;
                case 2 -> pos += (int) varint();
                case 5 -> pos += 4;
                default -> throw new IllegalStateException("unsupported wire type " + wireType);
            }
        }
    }
}
