package dev.poxshapes.shape;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPOutputStream;

/**
 * Writes a blueprint as a Litematica ({@code .litematic}) or Sponge / WorldEdit ({@code .schem}, v3) file, so
 * friends without PoxShapes can use it. Pure Java with its own NBT writer.
 */
public final class SchematicExport {
    private SchematicExport() {}

    /** Data version of Minecraft 1.21.1. */
    static final int DATA_VERSION = 3955;

    /** Ordered NBT compound. */
    static final class C extends LinkedHashMap<String, Object> {
        C put2(String k, Object v) { put(k, v); return this; }
    }

    record Typed(int type, Object list) {}

    public static void writeLitematic(Blueprint b, Path file, String author) throws IOException {
        int[] bd = b.bounds();
        int sx = bd[3] - bd[0] + 1, sy = bd[4] - bd[1] + 1, sz = bd[5] - bd[2] + 1;
        // palette: 0 = air, then the blueprint's states
        List<String> pal = new ArrayList<>();
        pal.add("minecraft:air");
        Map<String, Integer> idx = new HashMap<>();
        idx.put("minecraft:air", 0);
        int[] map = new int[b.palette.length];
        for (int i = 0; i < b.palette.length; i++) map[i] = idx.computeIfAbsent(b.palette[i], k -> { pal.add(k); return pal.size() - 1; });
        int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(Math.max(1, pal.size() - 1)));
        long vol = (long) sx * sy * sz;
        long[] data = new long[(int) ((vol * bits + 63) / 64)];
        int count = 0;
        for (int i = 0; i < b.size(); i++) {
            int x = b.xyz[3 * i] - bd[0], y = b.xyz[3 * i + 1] - bd[1], z = b.xyz[3 * i + 2] - bd[2];
            long index = (long) y * sx * sz + (long) z * sx + x;
            long v = map[b.pal[i]];
            if (v != 0) count++;
            long start = index * bits;
            int a = (int) (start >> 6), off = (int) (start & 63), e = (int) ((start + bits - 1) >> 6);
            data[a] |= v << off;
            if (e != a) data[e] |= v >>> (64 - off);
        }
        List<Object> palNbt = new ArrayList<>();
        for (String st : pal) palNbt.add(stateNbt(st));
        C size = new C().put2("x", sx).put2("y", sy).put2("z", sz);
        List<Object> ents = new ArrayList<>();
        List<Object> tes = new ArrayList<>();
        for (Blueprint.Extra e : b.extras) {
            C with = data(e);
            if (e.ofBlock()) {
                if (with != null) tes.add(with.put2("x", (int) Math.floor(e.x()) - bd[0]).put2("y", (int) Math.floor(e.y()) - bd[1]).put2("z", (int) Math.floor(e.z()) - bd[2]));
            } else ents.add((with == null ? new C() : with).put2("id", e.kind())
                    .put2("Pos", new Typed(6, List.of(e.x() - bd[0], e.y() - bd[1], e.z() - bd[2]))));
        }
        C region = new C()
                .put2("Position", new C().put2("x", 0).put2("y", 0).put2("z", 0))
                .put2("Size", size)
                .put2("BlockStatePalette", new Typed(10, palNbt))
                .put2("BlockStates", data)
                .put2("TileEntities", new Typed(10, tes))
                .put2("Entities", new Typed(10, ents))
                .put2("PendingBlockTicks", new Typed(10, List.of()))
                .put2("PendingFluidTicks", new Typed(10, List.of()));
        long now = System.currentTimeMillis();
        C meta = new C().put2("Name", b.name).put2("Author", author == null ? "PoxShapes" : author)
                .put2("Description", "Made with PoxShapes").put2("RegionCount", 1).put2("TotalBlocks", count)
                .put2("TotalVolume", (int) Math.min(Integer.MAX_VALUE, vol))
                .put2("EnclosingSize", new C().put2("x", sx).put2("y", sy).put2("z", sz))
                .put2("TimeCreated", now).put2("TimeModified", now);
        C root = new C().put2("MinecraftDataVersion", DATA_VERSION).put2("Version", 6).put2("SubVersion", 1)
                .put2("Metadata", meta).put2("Regions", new C().put2(b.name, region));
        write(file, root);
    }

    public static void writeSponge(Blueprint b, Path file) throws IOException {
        int[] bd = b.bounds();
        int w = bd[3] - bd[0] + 1, h = bd[4] - bd[1] + 1, l = bd[5] - bd[2] + 1;
        C palette = new C();
        palette.put("minecraft:air", 0);
        int[] map = new int[b.palette.length];
        for (int i = 0; i < b.palette.length; i++) {
            Object have = palette.get(b.palette[i]);
            if (have == null) { have = palette.size(); palette.put(b.palette[i], have); }
            map[i] = (Integer) have;
        }
        int[] cells = new int[w * h * l];
        for (int i = 0; i < b.size(); i++) {
            int x = b.xyz[3 * i] - bd[0], y = b.xyz[3 * i + 1] - bd[1], z = b.xyz[3 * i + 2] - bd[2];
            cells[x + z * w + y * w * l] = map[b.pal[i]];
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int v : cells) {
            while ((v & ~0x7F) != 0) { bytes.write((v & 0x7F) | 0x80); v >>>= 7; }
            bytes.write(v);
        }
        List<Object> tes = new ArrayList<>(), ents = new ArrayList<>();
        for (Blueprint.Extra e : b.extras) {
            C data = data(e);
            if (data == null) continue;
            Object id = data.remove("id");
            if (e.ofBlock()) {
                if (id != null) tes.add(new C().put2("Id", id).put2("Pos", new int[]{(int) Math.floor(e.x()) - bd[0], (int) Math.floor(e.y()) - bd[1], (int) Math.floor(e.z()) - bd[2]}).put2("Data", data));
            } else ents.add(new C().put2("Id", e.kind()).put2("Pos", new Typed(6, List.of(e.x() - bd[0], e.y() - bd[1], e.z() - bd[2]))).put2("Data", data));
        }
        C blocks = new C().put2("Palette", palette).put2("Data", bytes.toByteArray()).put2("BlockEntities", new Typed(10, tes));
        C schem = new C().put2("Version", 3).put2("DataVersion", DATA_VERSION)
                .put2("Width", (short) w).put2("Height", (short) h).put2("Length", (short) l)
                .put2("Offset", new int[]{bd[0], bd[1], bd[2]})
                .put2("Blocks", blocks);
        if (!ents.isEmpty()) schem.put2("Entities", new Typed(10, ents));
        write(file, new C().put2("Schematic", schem));
    }

    /** What an extra carries, as maps and lists; null when only its name is known. */
    private static C data(Blueprint.Extra e) {
        net.minecraft.nbt.NbtCompound n = dev.poxshapes.Details.read(e);
        return n == null ? null : (C) tree(n);
    }

    private static Object tree(net.minecraft.nbt.NbtElement n) {
        if (n instanceof net.minecraft.nbt.NbtCompound c) {
            C o = new C();
            for (String k : c.getKeys()) o.put(k, tree(c.get(k)));
            return o;
        }
        if (n instanceof net.minecraft.nbt.NbtByteArray a) return a.getByteArray();
        if (n instanceof net.minecraft.nbt.NbtIntArray a) return a.getIntArray();
        if (n instanceof net.minecraft.nbt.NbtLongArray a) return a.getLongArray();
        if (n instanceof net.minecraft.nbt.NbtList l) {
            List<Object> o = new ArrayList<>();
            for (net.minecraft.nbt.NbtElement e : l) o.add(tree(e));
            return new Typed(l.getHeldType(), o);
        }
        if (n instanceof net.minecraft.nbt.AbstractNbtNumber v) return switch (n.getType()) {
            case 1 -> v.byteValue();
            case 2 -> v.shortValue();
            case 4 -> v.longValue();
            case 5 -> v.floatValue();
            case 6 -> v.doubleValue();
            default -> v.intValue();
        };
        return n.asString();
    }

    /** "minecraft:oak_stairs[facing=east,half=bottom]" as a palette compound. */
    static C stateNbt(String st) {
        int br = st.indexOf('[');
        C c = new C().put2("Name", br < 0 ? st : st.substring(0, br));
        if (br >= 0 && st.endsWith("]")) {
            C props = new C();
            for (String kv : st.substring(br + 1, st.length() - 1).split(",")) {
                int eq = kv.indexOf('=');
                if (eq > 0) props.put(kv.substring(0, eq), kv.substring(eq + 1));
            }
            if (!props.isEmpty()) c.put("Properties", props);
        }
        return c;
    }

    // ------------------------------------------------------------------ NBT writer
    static void write(Path file, C root) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(file))))) {
            out.writeByte(10);
            out.writeUTF("");
            payload(out, root);
        }
    }

    static int type(Object v) {
        if (v instanceof Byte) return 1;
        if (v instanceof Short) return 2;
        if (v instanceof Integer) return 3;
        if (v instanceof Long) return 4;
        if (v instanceof Float) return 5;
        if (v instanceof Double) return 6;
        if (v instanceof byte[]) return 7;
        if (v instanceof String) return 8;
        if (v instanceof Typed) return 9;
        if (v instanceof Map) return 10;
        if (v instanceof int[]) return 11;
        if (v instanceof long[]) return 12;
        throw new IllegalArgumentException("No NBT type for " + v);
    }

    @SuppressWarnings("unchecked")
    static void payload(DataOutputStream out, Object v) throws IOException {
        switch (type(v)) {
            case 1 -> out.writeByte((Byte) v);
            case 2 -> out.writeShort((Short) v);
            case 3 -> out.writeInt((Integer) v);
            case 4 -> out.writeLong((Long) v);
            case 5 -> out.writeFloat((Float) v);
            case 6 -> out.writeDouble((Double) v);
            case 7 -> { byte[] a = (byte[]) v; out.writeInt(a.length); out.write(a); }
            case 8 -> out.writeUTF((String) v);
            case 9 -> {
                Typed t = (Typed) v;
                List<Object> l = (List<Object>) t.list();
                out.writeByte(l.isEmpty() ? 0 : t.type());
                out.writeInt(l.size());
                for (Object o : l) payload(out, o);
            }
            case 10 -> {
                for (Map.Entry<String, Object> e : ((Map<String, Object>) v).entrySet()) {
                    out.writeByte(type(e.getValue()));
                    out.writeUTF(e.getKey());
                    payload(out, e.getValue());
                }
                out.writeByte(0);
            }
            case 11 -> { int[] a = (int[]) v; out.writeInt(a.length); for (int x : a) out.writeInt(x); }
            default -> { long[] a = (long[]) v; out.writeInt(a.length); for (long x : a) out.writeLong(x); }
        }
    }
}
