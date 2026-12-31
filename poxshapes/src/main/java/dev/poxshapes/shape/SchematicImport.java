package dev.poxshapes.shape;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.ToIntFunction;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

/**
 * Reads schematics from other mods into a {@link Blueprint}: Litematica ({@code .litematic}),
 * Sponge / WorldEdit ({@code .schem}, v1-v3) and vanilla structure files ({@code .nbt}).
 * Pure Java (own NBT reader), so it can be tested without Minecraft.
 */
public final class SchematicImport {
    private SchematicImport() {}

    public static final String[] EXTENSIONS = {".litematic", ".schem", ".nbt"};

    public static boolean supported(Path p) {
        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
        for (String e : EXTENSIONS) if (n.endsWith(e)) return true;
        return false;
    }

    /** Schematic files in a folder and its sub folders (relative paths, sorted). */
    public static List<String> list(Path dir) {
        List<String> out = new ArrayList<>();
        if (dir == null || !Files.isDirectory(dir)) return out;
        try (Stream<Path> s = Files.walk(dir, 6)) {
            s.filter(Files::isRegularFile).filter(SchematicImport::supported)
                    .forEach(p -> out.add(dir.relativize(p).toString().replace('\\', '/')));
        } catch (IOException ignored) {}
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    /** Blueprint name from a file name: "folder/My House.litematic" becomes "My House". */
    public static String nameOf(String file) {
        String n = file.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1);
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    // ------------------------------------------------------------------ import
    /**
     * @param color map colour for a block state text (may return 0)
     * @param keepFluids include water / lava
     */
    public static Blueprint read(Path file, String name, ToIntFunction<String> color, boolean keepFluids) throws IOException {
        Map<String, Object> root = readNbt(file);
        String fn = file.getFileName().toString().toLowerCase(Locale.ROOT);
        Blueprint.Builder b = new Blueprint.Builder();
        Map<String, Integer> colorCache = new HashMap<>();
        replaced.clear();
        unknown.clear();
        Map<String, String> fixCache = new HashMap<>();
        Sink sink = (x, y, z, state0) -> {
            if (skip(state0, keepFluids)) return;
            // blocks of newer game versions become the closest block of this version
            String state = fixCache.computeIfAbsent(state0, st -> {
                try {
                    String f = dev.poxshapes.render.BlockStates.compat(st);
                    String id0 = st.indexOf('[') < 0 ? st : st.substring(0, st.indexOf('['));
                    if (!f.equals(st)) replaced.add(id0);
                    else if (!dev.poxshapes.render.BlockStates.known(st)) unknown.add(id0);
                    return f;
                } catch (Throwable e) { return st; }
            });
            int c = colorCache.computeIfAbsent(state, s -> { try { return color.applyAsInt(s); } catch (Exception e) { return 0; } });
            b.add(x, y, z, state, c);
        };
        int[] box;
        EXTRA.set(b);
        Object ver = root.containsKey("MinecraftDataVersion") ? root.get("MinecraftDataVersion") : root.containsKey("DataVersion") ? root.get("DataVersion")
                : root.get("Schematic") instanceof Map<?, ?> sm ? sm.get("DataVersion") : null;
        VERSION.set(num(ver));
        try {
            if (fn.endsWith(".litematic")) box = litematic(root, sink);
            else if (fn.endsWith(".schem") || root.containsKey("BlockData") || root.containsKey("Schematic")) box = sponge(root, sink);
            else box = structure(root, sink);
        } finally { EXTRA.remove(); VERSION.remove(); }
        if (b.count() == 0) throw new IOException("No blocks found in " + file.getFileName());
        // origin: bottom centre of the schematic's box (like a captured area)
        return b.build(name, Math.floorDiv(box[0] + box[3], 2), Math.floorDiv(box[2] + box[5], 2));
    }

    /** Block ids of the last import that were replaced (newer game version) or are unknown here. */
    public static final java.util.Set<String> replaced = new java.util.TreeSet<>(), unknown = new java.util.TreeSet<>();

    interface Sink { void block(int x, int y, int z, String state); }

    static boolean skip(String state, boolean keepFluids) {
        String id = state.indexOf('[') < 0 ? state : state.substring(0, state.indexOf('['));
        if (!id.contains(":")) id = "minecraft:" + id;
        switch (id) {
            case "minecraft:air", "minecraft:cave_air", "minecraft:void_air", "minecraft:structure_void", "minecraft:barrier" -> { return true; }
            case "minecraft:water", "minecraft:lava", "minecraft:bubble_column" -> { return !keepFluids; }
            default -> { return false; }
        }
    }

    // ------------------------------------------------------------------ Litematica
    @SuppressWarnings("unchecked")
    static int[] litematic(Map<String, Object> root, Sink sink) throws IOException {
        Map<String, Object> regions = (Map<String, Object>) root.get("Regions");
        if (regions == null) throw new IOException("Not a Litematica file");
        int[] box = emptyBox();
        for (Object ro : regions.values()) {
            Map<String, Object> r = (Map<String, Object>) ro;
            int[] pos = vec((Map<String, Object>) r.get("Position"));
            int[] size = vec((Map<String, Object>) r.get("Size"));
            List<Object> pal = (List<Object>) r.get("BlockStatePalette");
            long[] data = (long[]) r.get("BlockStates");
            if (pal == null || data == null) continue;
            String[] states = new String[pal.size()];
            for (int i = 0; i < states.length; i++) states[i] = stateText((Map<String, Object>) pal.get(i));
            int sx = Math.abs(size[0]), sy = Math.abs(size[1]), sz = Math.abs(size[2]);
            // a negative size means the region grows towards minus from its position
            int ox = pos[0] + (size[0] < 0 ? size[0] + 1 : 0);
            int oy = pos[1] + (size[1] < 0 ? size[1] + 1 : 0);
            int oz = pos[2] + (size[2] < 0 ? size[2] + 1 : 0);
            int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(Math.max(1, states.length - 1)));
            long mask = (1L << bits) - 1;
            long vol = (long) sx * sy * sz;
            for (long i = 0; i < vol; i++) {
                long start = i * bits;
                int a = (int) (start >> 6), e = (int) (((i + 1) * bits - 1) >> 6), off = (int) (start & 63);
                if (e >= data.length) break;
                int v = a == e ? (int) ((data[a] >>> off) & mask) : (int) (((data[a] >>> off) | (data[e] << (64 - off))) & mask);
                if (v <= 0 || v >= states.length) continue;    // 0 is air in Litematica palettes
                int x = (int) (i % sx), z = (int) ((i / sx) % sz), y = (int) (i / ((long) sx * sz));
                int wx = ox + x, wy = oy + y, wz = oz + z;
                sink.block(wx, wy, wz, states[v]);
                grow(box, wx, wy, wz);
            }
            if (r.get("Entities") instanceof List<?> ents) for (Object eo : ents) {
                if (!(eo instanceof Map<?, ?> em)) continue;
                double[] ep = dvec(em.get("Pos"));
                if (ep != null) extra(String.valueOf(em.get("id")), ox + ep[0], oy + ep[1], oz + ep[2], (Map<String, Object>) em);
            }
            if (r.get("TileEntities") instanceof List<?> tes) for (Object to : tes) {
                if (!(to instanceof Map<?, ?> tm)) continue;
                tile((Map<String, Object>) tm, ox + num(tm.get("x")), oy + num(tm.get("y")), oz + num(tm.get("z")));
            }
        }
        return box;
    }

    // ------------------------------------------------------------------ extras (entities, sign texts)
    private static final ThreadLocal<Blueprint.Builder> EXTRA = new ThreadLocal<>();

    @SuppressWarnings("unchecked")
    static void extra(String id, double x, double y, double z, Map<String, Object> nbt) {
        Blueprint.Builder extraSink = EXTRA.get();
        if (extraSink == null || id == null || id.equals("null")) return;
        if (!id.contains(":")) id = "minecraft:" + id;
        if (id.equals("minecraft:item") || id.equals("minecraft:experience_orb")) return;
        String text = "";
        if (nbt != null) {
            if (nbt.get("Item") instanceof Map<?, ?> it && it.get("id") != null) text = shortId(String.valueOf(it.get("id")));
            else if (nbt.get("variant") != null) text = shortId(String.valueOf(nbt.get("variant")));
            else if (nbt.get("Motive") != null) text = shortId(String.valueOf(nbt.get("Motive")));
            else if (nbt.get("CustomName") instanceof String cn) text = plain(cn);
        }
        String data = "";
        if (nbt != null) {
            boolean painting = id.equals("minecraft:painting");
            if (painting) {
                int side = num(nbt.containsKey("facing") ? nbt.get("facing") : nbt.get("Facing")) & 3;
                // the middle of a painting of even size lies on an edge: back to the block it hangs in
                double[][] left = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};      // south, west, north, east: to the left of the way it looks
                x -= 0.25 * left[side][0]; z -= 0.25 * left[side][1]; y -= 0.25;
            }
            if (painting || id.endsWith("item_frame")) { x = Math.floor(x) + 0.5; y = Math.floor(y) + 0.5; z = Math.floor(z) + 0.5; }
            data = data(nbt);
        }
        extraSink.addExtra(id, x, y, z, text, data);
    }

    /** The version of the game that wrote the file (older things are brought up to date when they are shown). */
    private static final ThreadLocal<Integer> VERSION = ThreadLocal.withInitial(() -> 0);

    private static String data(Map<String, Object> nbt) {
        Map<String, Object> m = new LinkedHashMap<>(nbt);
        for (String k : new String[]{"UUID", "UUIDMost", "UUIDLeast", "Pos", "pos", "Motion", "TileX", "TileY", "TileZ", "block_pos", "x", "y", "z", "Passengers"}) m.remove(k);
        if (VERSION.get() > 0) m.put("DataVersion", VERSION.get());
        return Snbt.of(m);
    }

    /** What a block carries: the text of a sign, the pattern of a banner, whose head it is, the sherds of a pot. */
    static void tile(Map<String, Object> te, int x, int y, int z) {
        Blueprint.Builder extraSink = EXTRA.get();
        if (extraSink == null) return;
        String t = signText(te), id = String.valueOf(te.get("id")).toLowerCase(Locale.ROOT);
        if (t != null) extraSink.addExtra("sign", x + 0.5, y, z + 0.5, t, data(te));
        else if (id.endsWith("banner") && (te.get("patterns") instanceof List<?> l && !l.isEmpty() || te.get("Patterns") instanceof List<?> o && !o.isEmpty())
                || id.endsWith("skull") && (te.containsKey("profile") || te.containsKey("SkullOwner")) || id.endsWith("decorated_pot") && te.containsKey("sherds"))
            extraSink.addExtra("block", x + 0.5, y, z + 0.5, id.endsWith("banner") ? "Banner pattern" : id.endsWith("skull") ? "Player head" : "Decorated pot", data(te));
    }

    static String shortId(String id) { return (id.startsWith("minecraft:") ? id.substring(10) : id).replace('_', ' '); }

    /** Text of a sign block entity (1.20+ front_text / older Text1..4), or null. */
    @SuppressWarnings("unchecked")
    static String signText(Map<String, Object> te) {
        List<String> lines = new ArrayList<>();
        if (te.get("front_text") instanceof Map<?, ?> ft && ft.get("messages") instanceof List<?> ms)
            for (Object m : ms) lines.add(plain(String.valueOf(m)));
        for (int i = 1; i <= 4; i++) if (te.get("Text" + i) instanceof String t) lines.add(plain(t));
        StringBuilder b = new StringBuilder();
        for (String l : lines) { if (l.isBlank()) continue; if (b.length() > 0) b.append(" / "); b.append(l.trim()); }
        return b.length() == 0 ? null : b.toString();
    }

    /** Plain text of a JSON text component ("{\"text\":\"Hi\"}", "\"Hi\"" or just Hi). */
    static String plain(String json) {
        if (json == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"text\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        StringBuilder b = new StringBuilder();
        while (m.find()) b.append(m.group(1));
        if (b.length() > 0) return b.toString();
        String t = json.trim();
        if (t.length() >= 2 && t.startsWith("\"") && t.endsWith("\"")) t = t.substring(1, t.length() - 1);
        if (t.startsWith("{") || t.equals("\"\"")) return "";
        return t;
    }

    static double[] dvec(Object o) {
        if (o instanceof List<?> l && l.size() >= 3 && l.get(0) instanceof Number a && l.get(1) instanceof Number b2 && l.get(2) instanceof Number c)
            return new double[]{a.doubleValue(), b2.doubleValue(), c.doubleValue()};
        if (o instanceof int[] a && a.length >= 3) return new double[]{a[0], a[1], a[2]};
        return null;
    }

    // ------------------------------------------------------------------ Sponge / WorldEdit .schem
    @SuppressWarnings("unchecked")
    static int[] sponge(Map<String, Object> root, Sink sink) throws IOException {
        Map<String, Object> s = root.containsKey("Schematic") ? (Map<String, Object>) root.get("Schematic") : root;
        int w = num(s.get("Width")), h = num(s.get("Height")), l = num(s.get("Length"));
        Map<String, Object> palette;
        byte[] data;
        if (s.get("Blocks") instanceof Map<?, ?> blocks) {          // version 3
            palette = (Map<String, Object>) blocks.get("Palette");
            data = (byte[]) blocks.get("Data");
        } else {                                                    // version 1 / 2
            palette = (Map<String, Object>) s.get("Palette");
            data = (byte[]) s.get("BlockData");
        }
        if (palette == null || data == null) throw new IOException("Unsupported .schem file (old MCEdit format?)");
        String[] states = new String[palette.size() + 1];
        for (Map.Entry<String, Object> e : palette.entrySet()) {
            int id = num(e.getValue());
            if (id >= states.length) states = Arrays.copyOf(states, id + 1);
            states[id] = e.getKey();
        }
        int[] box = emptyBox();
        int i = 0, p = 0;
        while (p < data.length && i < w * h * l) {
            int v = 0, shift = 0, b;
            do { b = data[p++]; v |= (b & 0x7F) << shift; shift += 7; } while ((b & 0x80) != 0 && p < data.length);
            if (v >= 0 && v < states.length && states[v] != null) {
                int x = i % w, z = (i / w) % l, y = i / (w * l);
                sink.block(x, y, z, states[v]);
                grow(box, x, y, z);
            }
            i++;
        }
        Object bes = s.get("Blocks") instanceof Map<?, ?> blocks2 ? blocks2.get("BlockEntities") : s.get("BlockEntities");
        if (bes instanceof List<?> bel) for (Object o : bel) {
            if (!(o instanceof Map<?, ?> m)) continue;
            int[] bp = m.get("Pos") instanceof int[] a ? a : null;
            if (bp == null || bp.length < 3) continue;
            Map<String, Object> bd = m.get("Data") instanceof Map<?, ?> dm ? (Map<String, Object>) dm : (Map<String, Object>) m;
            if (!bd.containsKey("id") && m.get("Id") != null) { bd = new LinkedHashMap<>(bd); bd.put("id", m.get("Id")); }
            tile(bd, bp[0], bp[1], bp[2]);
        }
        if (s.get("Entities") instanceof List<?> el) for (Object o : el) {
            if (!(o instanceof Map<?, ?> m)) continue;
            double[] ep = dvec(m.get("Pos"));
            Map<String, Object> ed = m.get("Data") instanceof Map<?, ?> dm ? (Map<String, Object>) dm : (Map<String, Object>) m;
            if (ep != null) extra(String.valueOf(m.get("Id")), ep[0], ep[1], ep[2], ed);
        }
        return box;
    }

    // ------------------------------------------------------------------ vanilla structure .nbt
    @SuppressWarnings("unchecked")
    static int[] structure(Map<String, Object> root, Sink sink) throws IOException {
        List<Object> pal = (List<Object>) root.get("palette");
        if (pal == null && root.get("palettes") instanceof List<?> ps && !ps.isEmpty()) pal = (List<Object>) ps.get(0);
        List<Object> blocks = (List<Object>) root.get("blocks");
        if (pal == null || blocks == null) throw new IOException("Not a structure / schematic file");
        String[] states = new String[pal.size()];
        for (int i = 0; i < states.length; i++) states[i] = stateText((Map<String, Object>) pal.get(i));
        int[] box = emptyBox();
        for (Object o : blocks) {
            Map<String, Object> b = (Map<String, Object>) o;
            int st = num(b.get("state"));
            List<Object> pos = (List<Object>) b.get("pos");
            if (st < 0 || st >= states.length || pos == null || pos.size() < 3) continue;
            int x = num(pos.get(0)), y = num(pos.get(1)), z = num(pos.get(2));
            sink.block(x, y, z, states[st]);
            grow(box, x, y, z);
            if (b.get("nbt") instanceof Map<?, ?> nb) {
                tile((Map<String, Object>) nb, x, y, z);
            }
        }
        if (root.get("entities") instanceof List<?> el) for (Object o : el) {
            if (!(o instanceof Map<?, ?> m)) continue;
            double[] p = dvec(m.get("pos"));
            Map<String, Object> nb = m.get("nbt") instanceof Map<?, ?> n2 ? (Map<String, Object>) n2 : null;
            if (p != null && nb != null) extra(String.valueOf(nb.get("id")), p[0], p[1], p[2], nb);
        }
        return box;
    }

    // ------------------------------------------------------------------ helpers
    @SuppressWarnings("unchecked")
    static String stateText(Map<String, Object> c) {
        String name = String.valueOf(c.get("Name"));
        if (!name.contains(":")) name = "minecraft:" + name;
        Object props = c.get("Properties");
        if (!(props instanceof Map<?, ?> m) || m.isEmpty()) return name;
        StringBuilder sb = new StringBuilder(name).append('[');
        boolean first = true;
        for (Map.Entry<String, Object> e : new TreeMap<>((Map<String, Object>) m).entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.append(']').toString();
    }

    static int[] vec(Map<String, Object> m) {
        if (m == null) return new int[3];
        return new int[]{num(m.get("x")), num(m.get("y")), num(m.get("z"))};
    }

    static int num(Object o) { return o instanceof Number n ? n.intValue() : 0; }

    static int[] emptyBox() { return new int[]{Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE}; }

    static void grow(int[] b, int x, int y, int z) {
        if (x < b[0]) b[0] = x; if (y < b[1]) b[1] = y; if (z < b[2]) b[2] = z;
        if (x > b[3]) b[3] = x; if (y > b[4]) b[4] = y; if (z > b[5]) b[5] = z;
    }

    // ------------------------------------------------------------------ NBT
    /** Reads a (usually gzip compressed) NBT file: compounds become maps, lists lists, arrays Java arrays. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> readNbt(Path file) throws IOException {
        byte[] raw = Files.readAllBytes(file);
        InputStream in = new ByteArrayInputStream(raw);
        if (raw.length > 2 && (raw[0] & 0xFF) == 0x1F && (raw[1] & 0xFF) == 0x8B) in = new GZIPInputStream(in, 65536);
        try (DataInputStream d = new DataInputStream(new BufferedInputStream(in, 65536))) {
            int type = d.readByte();
            if (type != 10) throw new IOException("Not an NBT file");
            d.readUTF();
            return (Map<String, Object>) tag(d, 10, 0);
        }
    }

    private static Object tag(DataInputStream d, int type, int depth) throws IOException {
        if (depth > 512) throw new IOException("NBT too deep");
        switch (type) {
            case 1: return d.readByte();
            case 2: return d.readShort();
            case 3: return d.readInt();
            case 4: return d.readLong();
            case 5: return d.readFloat();
            case 6: return d.readDouble();
            case 7: { byte[] a = new byte[len(d)]; d.readFully(a); return a; }
            case 8: return d.readUTF();
            case 9: {
                int t = d.readByte(), n = len(d);
                List<Object> l = new ArrayList<>(Math.min(n, 1 << 16));
                for (int i = 0; i < n; i++) l.add(tag(d, t, depth + 1));
                return l;
            }
            case 10: {
                Map<String, Object> m = new LinkedHashMap<>();
                while (true) {
                    int t = d.readByte();
                    if (t == 0) return m;
                    String k = d.readUTF();
                    m.put(k, tag(d, t, depth + 1));
                }
            }
            case 11: { int n = len(d); int[] a = new int[n]; for (int i = 0; i < n; i++) a[i] = d.readInt(); return a; }
            case 12: { int n = len(d); long[] a = new long[n]; for (int i = 0; i < n; i++) a[i] = d.readLong(); return a; }
            default: throw new IOException("Bad NBT tag " + type);
        }
    }

    private static int len(DataInputStream d) throws IOException {
        int n = d.readInt();
        if (n < 0 || n > 200_000_000) throw new IOException("Bad NBT length");
        return n;
    }
}
