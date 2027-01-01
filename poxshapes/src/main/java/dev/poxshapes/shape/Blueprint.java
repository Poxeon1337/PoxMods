package dev.poxshapes.shape;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * A captured build: block positions (relative to the bottom centre) and which block goes where.
 * Pure Java so it can be tested; stored as one small binary file per blueprint.
 */
public final class Blueprint {
    public final String name;
    public final String[] palette;      // block ids like "minecraft:stone_bricks"
    public final int[] colors;          // display colour per palette entry (0xRRGGBB)
    public final int[] xyz;             // x, y, z triplets
    public final short[] pal;           // palette index per block
    public final int sizeX, sizeY, sizeZ;
    /** Things that are not blocks: item frames, armor stands, paintings, and texts of signs (same coordinates as blocks). */
    public final List<Extra> extras = new ArrayList<>();

    /**
     * One entity or block text. {@code kind} e.g. "minecraft:item_frame", "sign", "block" (what a banner, head or pot carries);
     * {@code text} what to show; {@code data} everything about it as text (SNBT), "" when only the name is known.
     * Frames and paintings stand in the middle of the block they take up.
     */
    public record Extra(String kind, double x, double y, double z, String text, String data) {
        public Extra(String kind, double x, double y, double z, String text) { this(kind, x, y, z, text, ""); }
        /** Belongs to a block (a sign's text, a banner's pattern), not an entity. */
        public boolean ofBlock() { return kind.equals("sign") || kind.equals("block"); }
        public Extra at(double nx, double ny, double nz) { return new Extra(kind, nx, ny, nz, text, data); }
    }

    public Blueprint(String name, String[] palette, int[] colors, int[] xyz, short[] pal, int sx, int sy, int sz) {
        this.name = name; this.palette = palette; this.colors = colors; this.xyz = xyz; this.pal = pal;
        this.sizeX = sx; this.sizeY = sy; this.sizeZ = sz;
    }

    /** Short readable name of an extra, e.g. "Item frame: Diamond". */
    public static String describe(Extra e) {
        String k = e.kind().startsWith("minecraft:") ? e.kind().substring(10) : e.kind();
        String n = Character.toUpperCase(k.charAt(0)) + k.substring(1).replace('_', ' ');
        return e.text() == null || e.text().isEmpty() ? n : n + ": " + e.text();
    }

    private transient int[] bounds;

    /** Block bounds {minX, minY, minZ, maxX, maxY, maxZ} relative to the origin. */
    public int[] bounds() {
        if (bounds != null) return bounds;
        int[] b = {0, 0, 0, 0, 0, 0};
        for (int i = 0; i < pal.length; i++) {
            int x = xyz[3 * i], y = xyz[3 * i + 1], z = xyz[3 * i + 2];
            if (i == 0) { b[0] = b[3] = x; b[1] = b[4] = y; b[2] = b[5] = z; continue; }
            b[0] = Math.min(b[0], x); b[1] = Math.min(b[1], y); b[2] = Math.min(b[2], z);
            b[3] = Math.max(b[3], x); b[4] = Math.max(b[4], y); b[5] = Math.max(b[5], z);
        }
        return bounds = b;
    }

    /** An extra's position after turning / mirroring the shape like its blocks (see Voxels#transformed). */
    public double[] place(Extra e, int turn, boolean mirrorX, boolean mirrorZ) {
        int[] b = bounds();
        double px = Math.abs(b[0] + b[3]) <= 1 ? (b[0] + b[3]) / 2.0 : 0, pz = Math.abs(b[2] + b[5]) <= 1 ? (b[2] + b[5]) / 2.0 : 0;
        double x = e.x() - 0.5 - px, z = e.z() - 0.5 - pz;
        for (int t = 0; t < (turn & 3); t++) { double nx = -z; z = x; x = nx; }
        if (mirrorX) x = -x;
        if (mirrorZ) z = -z;
        return new double[]{x + px + 0.5, e.y(), z + pz + 0.5};
    }

    /** A copy under another name (blocks and extras). */
    public Blueprint renamed(String newName) {
        Blueprint b = new Blueprint(newName, palette, colors, xyz, pal, sizeX, sizeY, sizeZ);
        b.extras.addAll(extras);
        return b;
    }

    public int size() { return pal.length; }

    // ------------------------------------------------------------------ registry of loaded blueprints
    private static final Map<String, Blueprint> ALL = new ConcurrentHashMap<>();
    private static final Map<String, Integer> VERSION = new ConcurrentHashMap<>();
    public static Path dir;

    // ------------------------------------------------------------------ turned by 45 degrees
    /** A name that ends like this is the blueprint before it, turned by 45 degrees: made when it is asked for, no file. */
    public static final String SLANT = "@45";
    /** Turns a blueprint by 45 degrees (needs the game's blocks, so it is set by the mod). */
    public interface Slanter { Blueprint turn(Blueprint b, String name); }
    public static Slanter slanter;
    private static final Map<String, Object[]> SLANTED = new ConcurrentHashMap<>();

    public static boolean slanted(String name) { return name != null && name.endsWith(SLANT); }

    /** The blueprint a shape is made from, without the 45 degrees. */
    public static String base(String name) { return slanted(name) ? name.substring(0, name.length() - SLANT.length()) : name; }

    /** The same blueprint 45 degrees further, or back. */
    public static String slant(String name, boolean on) { return on ? base(name) + SLANT : base(name); }

    private static Blueprint slantedOf(String name) {
        String from = base(name);
        Blueprint b = get(from);
        if (b == null || slanter == null) return null;
        String key = name.toLowerCase(Locale.ROOT);
        Object[] have = SLANTED.get(key);
        if (have != null && have[0] == b) return (Blueprint) have[1];
        synchronized (SLANTED) {
            have = SLANTED.get(key);
            if (have != null && have[0] == b) return (Blueprint) have[1];
            Blueprint t = slanter.turn(b, name);
            if (SLANTED.size() > 40) SLANTED.clear();
            SLANTED.put(key, new Object[]{b, t});
            return t;
        }
    }

    public static Blueprint get(String name) {
        if (name == null || name.isEmpty()) return null;
        if (slanted(name)) return slantedOf(name);
        Blueprint b = ALL.get(name.toLowerCase(Locale.ROOT));
        if (b == null && dir != null) {
            try {
                Path f = locate(name);
                Stamp st = f == null ? null : stamp(f);               // before reading: a change meanwhile is noticed then
                b = f == null ? null : read(f);
                if (b != null) {
                    ALL.put(name.toLowerCase(Locale.ROOT), b);
                    if (st != null) STAMPS.put(name.toLowerCase(Locale.ROOT), st);
                }
            } catch (Exception ignored) {}
        }
        return b;
    }

    /** A name nobody has yet: this one, or with a number behind it. */
    public static String free(String name) {
        Set<String> have = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        have.addAll(names());
        String n = name;
        for (int i = 2; have.contains(n); i++) n = name + " " + i;
        return n;
    }

    public static int version(String name) { return VERSION.getOrDefault(base(name).toLowerCase(Locale.ROOT), 0); }

    public static List<String> names() {
        TreeSet<String> set = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        set.addAll(scan());
        for (Blueprint b : ALL.values()) set.add(b.name);
        return new ArrayList<>(set);
    }

    /** Changes the blueprint in memory only (a line that is being pulled); {@link #save} writes it. */
    public static void put(Blueprint b) {
        ALL.put(b.name.toLowerCase(Locale.ROOT), b);
        VERSION.merge(b.name.toLowerCase(Locale.ROOT), 1, Integer::sum);
    }

    public static void save(Blueprint b) throws IOException {
        ALL.put(b.name.toLowerCase(Locale.ROOT), b);
        VERSION.merge(b.name.toLowerCase(Locale.ROOT), 1, Integer::sum);
        if (dir == null) return;
        Files.createDirectories(dir);
        Path f = place(b.name);
        // keep the old version in the history (last 15 versions per blueprint)
        try {
            if (Files.exists(f) && !b.name.startsWith("~")) {     // no history for the live edits (saved very often)
                Path hd = historyDir(b.name);
                Files.createDirectories(hd);
                Files.copy(f, hd.resolve(System.currentTimeMillis() + ".pxbp"), StandardCopyOption.REPLACE_EXISTING);
                List<Path> old = history(b.name);
                for (int i = 15; i < old.size(); i++) dev.poxshapes.core.PoxFiles.delete(old.get(i));
            }
        } catch (IOException ignored) {}
        write(b, f);
        if (!f.equals(file(b.name))) FILES.put(b.name.toLowerCase(Locale.ROOT), f);
        Stamp st = stamp(f);
        if (st != null) STAMPS.put(b.name.toLowerCase(Locale.ROOT), st);
    }

    // ------------------------------------------------------------------ files somebody else changes while the game runs
    /** A file as it was when it was last read or written here. */
    private record Stamp(Path file, long time, long size) {}
    private static final Map<String, Stamp> STAMPS = new ConcurrentHashMap<>();
    /** Seen changed the last time: taken when it is still the same the next time, so a file is never read half written. */
    private static final Map<String, Stamp> SEEN = new ConcurrentHashMap<>();

    /** New content of a file, and what was known of it before. */
    public record Changed(String key, Object before, Object after, Blueprint now) {}

    private static Stamp stamp(Path f) {
        try {
            var a = Files.readAttributes(f, java.nio.file.attribute.BasicFileAttributes.class);
            return new Stamp(f, a.lastModifiedTime().toMillis(), a.size());
        } catch (IOException e) { return null; }
    }

    /** Loaded blueprints whose files somebody else has written since (off the game's thread; `take` puts them in). Not the live edits: those are the game's own. */
    public static List<Changed> changedFiles() {
        List<Changed> l = new ArrayList<>();
        for (Map.Entry<String, Stamp> e : STAMPS.entrySet()) {
            String key = e.getKey();
            Stamp was = e.getValue(), is = key.startsWith("~") ? null : stamp(was.file);
            if (is == null || is.equals(was)) { SEEN.remove(key); continue; }
            if (!is.equals(SEEN.put(key, is))) continue;
            try {
                Blueprint b = read(is.file);
                if (b != null && b.name.equalsIgnoreCase(key)) { l.add(new Changed(key, was, is, b)); SEEN.remove(key); }
            } catch (Exception ignored) { /* not a whole file yet: again the next time */ }
        }
        return l;
    }

    /** Puts a changed file in (game thread). @return false when it was saved here meanwhile, or holds the same blocks as before */
    public static boolean take(Changed c) {
        if (!c.before.equals(STAMPS.get(c.key))) return false;
        STAMPS.put(c.key, (Stamp) c.after);
        Blueprint old = ALL.get(c.key);
        if (old != null && old.same(c.now)) return false;
        put(c.now);
        return true;
    }

    private boolean same(Blueprint o) {
        return sizeX == o.sizeX && sizeY == o.sizeY && sizeZ == o.sizeZ && Arrays.equals(palette, o.palette) && Arrays.equals(pal, o.pal)
                && Arrays.equals(xyz, o.xyz) && extras.equals(o.extras);
    }

    static Path historyDir(String name) { return dir.resolve(".history").resolve(fileName(name)); }

    /** Name for files that belong to a blueprint (its own file without the ending), different for every blueprint. */
    public static String fileName(String name) {
        String safe = safe(name);
        if (dir == null) return safe;
        String n = place(name).getFileName().toString().toLowerCase(Locale.ROOT);
        if (n.endsWith(".pxbp")) n = n.substring(0, n.length() - 5);
        return n.startsWith(safe + "-") ? n : safe;      // renamed by hand: as before
    }

    /** Earlier versions of a blueprint, newest first (file names are save times in ms). */
    public static List<Path> history(String name) {
        List<Path> l = new ArrayList<>();
        if (dir == null) return l;
        Path hd = historyDir(name);
        if (!Files.isDirectory(hd)) return l;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(hd, "*.pxbp")) { for (Path p : ds) l.add(p); } catch (IOException ignored) {}
        l.sort((a, c) -> c.getFileName().toString().compareTo(a.getFileName().toString()));
        return l;
    }

    /** Puts an older version back (the current one goes into the history). */
    public static boolean restore(String name, Path version) {
        try {
            Blueprint old = read(version);
            if (old == null) return false;
            save(old.renamed(name));
            return true;
        } catch (IOException e) { return false; }
    }

    /** Blueprint scaled by 2 (each block becomes 2x2x2) or by 1/2 (every 2x2x2 cell keeps its most common block). */
    public Blueprint scaled(String newName, boolean up) {
        Builder b = new Builder();
        if (up) {
            for (int i = 0; i < pal.length; i++) {
                int x = xyz[3 * i], y = xyz[3 * i + 1], z = xyz[3 * i + 2];
                for (int dx = 0; dx < 2; dx++) for (int dy = 0; dy < 2; dy++) for (int dz = 0; dz < 2; dz++)
                    b.add(2 * x + dx, 2 * y + dy, 2 * z + dz, palette[pal[i]], colors[pal[i]]);
            }
        } else {
            Map<Long, int[]> cells = new HashMap<>();
            for (int i = 0; i < pal.length; i++) {
                int x = Math.floorDiv(xyz[3 * i], 2), y = Math.floorDiv(xyz[3 * i + 1], 2), z = Math.floorDiv(xyz[3 * i + 2], 2);
                long k = BlueprintModel.pack(x, y, z);
                int[] cnt = cells.computeIfAbsent(k, q -> new int[palette.length]);
                cnt[pal[i]]++;
            }
            for (Map.Entry<Long, int[]> e : cells.entrySet()) {
                int[] cnt = e.getValue();
                int best = 0, sum = 0;
                for (int q = 0; q < cnt.length; q++) { sum += cnt[q]; if (cnt[q] > cnt[best]) best = q; }
                if (sum < 3) continue;          // mostly empty cell
                long k = e.getKey();
                b.add(BlueprintModel.x(k), BlueprintModel.y(k), BlueprintModel.z(k), palette[best], colors[best]);
            }
        }
        int[] bd = new int[]{0};
        Blueprint r = b.build(newName, 0, 0);
        // keep the origin at the bottom centre like the original (build() put the lowest block at y 0)
        for (Extra e : extras) r.extras.add(new Extra(e.kind(), up ? e.x() * 2 : e.x() / 2, up ? e.y() * 2 : e.y() / 2, up ? e.z() * 2 : e.z() / 2, e.text(), e.data()));
        return r;
    }

    public static void delete(String name) {
        ALL.remove(name.toLowerCase(Locale.ROOT));
        STAMPS.remove(name.toLowerCase(Locale.ROOT));
        VERSION.merge(name.toLowerCase(Locale.ROOT), 1, Integer::sum);
        if (dir != null) try { Path f = locate(name); if (f != null) dev.poxshapes.core.PoxFiles.delete(f); FILES.remove(name.toLowerCase(Locale.ROOT)); } catch (IOException ignored) {}
    }

    /** Files whose file name does not follow from the blueprint's name (renamed by hand, made elsewhere): lower-case name -> file. */
    private static final Map<String, Path> FILES = new ConcurrentHashMap<>();
    private static volatile long scanned;

    /** Reads the names of all blueprint files and remembers which file each one is in. */
    private static List<String> scan() {
        List<String> l = new ArrayList<>();
        scanned = System.currentTimeMillis();
        if (dir == null || !Files.isDirectory(dir)) return l;
        Map<String, Path> odd = new HashMap<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.pxbp")) {
            for (Path p : ds) {
                String n = nameIn(p);
                if (n == null) continue;
                l.add(n);
                if (!p.getFileName().toString().equalsIgnoreCase(file(n).getFileName().toString())) odd.put(n.toLowerCase(Locale.ROOT), p);
            }
        } catch (IOException ignored) {}
        FILES.keySet().retainAll(odd.keySet());
        FILES.putAll(odd);
        return l;
    }

    private record Head(long time, long size, String name) {}
    private static final Map<Path, Head> HEADS = new ConcurrentHashMap<>();

    /** The name inside a blueprint file, null when there is none to read. Remembered until the file changes. */
    private static String nameIn(Path p) {
        try {
            var a = Files.readAttributes(p, java.nio.file.attribute.BasicFileAttributes.class);
            Head h = HEADS.get(p);
            if (h == null || h.time != a.lastModifiedTime().toMillis() || h.size != a.size()) {
                String n;
                try (DataInputStream in = new DataInputStream(new InflaterInputStream(new BufferedInputStream(Files.newInputStream(p))))) {
                    n = in.readInt() == MAGIC && in.readInt() > 0 ? in.readUTF() : null;
                } catch (Exception e) { n = null; }
                HEADS.put(p, h = new Head(a.lastModifiedTime().toMillis(), a.size(), n));
            }
            return h.name;
        } catch (IOException e) {
            HEADS.remove(p);
            return null;
        }
    }

    /**
     * The file a blueprint is in, or null. Usually the one that follows from its name; different names can ask for the same
     * file ("T\u00fcr" and "T\u00f6r", every name in letters that are not a-z), so what counts is the name inside the file.
     */
    private static Path locate(String name) {
        Path f = file(name);
        String in = nameIn(f);
        if (in != null && in.equalsIgnoreCase(name)) return f;
        String key = name.toLowerCase(Locale.ROOT);
        Path p = FILES.get(key);
        // a missing blueprint may be asked for every frame: look through the folder every few seconds at most
        if ((p == null || !Files.exists(p)) && System.currentTimeMillis() - scanned > 3000) { scan(); p = FILES.get(key); }
        if (p != null && Files.exists(p)) return p;
        return in != null && !safe(in).equals(safe(name)) ? f : null;       // another file renamed by hand to this name
    }

    /** The file to save a blueprint in: its own, else one that no other blueprint has. */
    private static Path place(String name) {
        Path f = locate(name);
        if (f != null) return f;
        f = file(name);
        if (!Files.exists(f)) return f;
        scan();                      // it may have come into the folder a moment ago
        Path p = locate(name);
        if (p != null) return p;
        for (int i = 2; Files.exists(f); i++) f = dir.resolve(safe(name) + "-" + i + ".pxbp");
        return f;
    }

    private static String safe(String name) { return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "_"); }

    static Path file(String name) { return dir.resolve(safe(name) + ".pxbp"); }

    // ------------------------------------------------------------------ file format
    private static final int MAGIC = 0x50584250; // "PXBP"
    private static final int DATA = 0x44415441;  // "DATA": what the extras carry

    public static void write(Blueprint b, Path f) throws IOException {
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp))))) {
            // offsets are 2 bytes each; a few builds reach further (live blocks on both ends of a big server): 4 bytes, version 3
            boolean far = false;
            for (int v : b.xyz) if (v != (short) v) { far = true; break; }
            out.writeInt(MAGIC);
            out.writeInt(far ? 3 : 2);
            out.writeUTF(b.name);
            out.writeInt(b.sizeX); out.writeInt(b.sizeY); out.writeInt(b.sizeZ);
            out.writeInt(b.palette.length);
            for (int i = 0; i < b.palette.length; i++) { out.writeUTF(b.palette[i]); out.writeInt(b.colors[i]); }
            out.writeInt(b.pal.length);
            for (int i = 0; i < b.pal.length; i++) {
                if (far) { out.writeInt(b.xyz[3 * i]); out.writeInt(b.xyz[3 * i + 1]); out.writeInt(b.xyz[3 * i + 2]); }
                else { out.writeShort(b.xyz[3 * i]); out.writeShort(b.xyz[3 * i + 1]); out.writeShort(b.xyz[3 * i + 2]); }
                out.writeShort(b.pal[i]);
            }
            out.writeInt(b.extras.size());
            for (Extra e : b.extras) {
                out.writeUTF(e.kind()); out.writeDouble(e.x()); out.writeDouble(e.y()); out.writeDouble(e.z());
                out.writeUTF(e.text() == null ? "" : e.text());
            }
            // behind the end of the older format: older versions stop reading before it
            boolean any = false;
            for (Extra e : b.extras) if (!e.data().isEmpty()) { any = true; break; }
            if (any) {
                out.writeInt(DATA);
                for (Extra e : b.extras) { byte[] t = e.data().getBytes(StandardCharsets.UTF_8); out.writeInt(t.length); out.write(t); }
            }
        }
        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
    }

    public static Blueprint read(Path f) throws IOException {
        if (!Files.exists(f)) return null;
        try (DataInputStream in = new DataInputStream(new InflaterInputStream(new BufferedInputStream(Files.newInputStream(f))))) {
            if (in.readInt() != MAGIC) return null;
            int ver = in.readInt();
            String name = in.readUTF();
            int sx = in.readInt(), sy = in.readInt(), sz = in.readInt();
            int np = in.readInt();
            String[] palette = new String[np];
            int[] colors = new int[np];
            for (int i = 0; i < np; i++) { palette[i] = in.readUTF(); colors[i] = in.readInt(); }
            int n = in.readInt();
            int[] xyz = new int[3 * n];
            short[] pal = new short[n];
            for (int i = 0; i < n; i++) {
                if (ver >= 3) { xyz[3 * i] = in.readInt(); xyz[3 * i + 1] = in.readInt(); xyz[3 * i + 2] = in.readInt(); }
                else { xyz[3 * i] = in.readShort(); xyz[3 * i + 1] = in.readShort(); xyz[3 * i + 2] = in.readShort(); }
                pal[i] = in.readShort();
            }
            Blueprint b = new Blueprint(name, palette, colors, xyz, pal, sx, sy, sz);
            if (ver >= 2) {
                int ne = in.readInt();
                for (int i = 0; i < ne && i < 100_000; i++)
                    b.extras.add(new Extra(in.readUTF(), in.readDouble(), in.readDouble(), in.readDouble(), in.readUTF()));
                if (ne > 0) try {
                    if (in.readInt() == DATA) for (int i = 0; i < b.extras.size(); i++) {
                        int len = in.readInt();
                        if (len < 0 || len > 4_000_000) break;
                        byte[] t = in.readNBytes(len);
                        Extra e = b.extras.get(i);
                        if (len > 0) b.extras.set(i, new Extra(e.kind(), e.x(), e.y(), e.z(), e.text(), new String(t, StandardCharsets.UTF_8)));
                    }
                } catch (EOFException old) { /* written without data */ }
            }
            return b;
        }
    }

    /** Builder used while capturing: collects blocks with absolute coordinates, then centres them. */
    public static final class Builder {
        final Map<String, Integer> index = new LinkedHashMap<>();
        final List<Integer> colorList = new ArrayList<>();
        int[] xyz = new int[3 * 4096];
        short[] pal = new short[4096];
        int n;
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

        final List<Extra> extras = new ArrayList<>();

        public int count() { return n; }
        public int minY() { return n == 0 ? 0 : minY; }

        /** An entity or a block text at absolute coordinates. */
        public void addExtra(String kind, double x, double y, double z, String text) {
            addExtra(kind, x, y, z, text, "");
        }

        public void addExtra(String kind, double x, double y, double z, String text, String data) {
            if (extras.size() < 100_000) extras.add(new Extra(kind, x, y, z, text == null ? "" : text, data == null ? "" : data));
        }

        public void add(int x, int y, int z, String id, int color) {
            Integer p = index.get(id);
            if (p == null) {
                if (index.size() >= 32000) return;
                p = index.size();
                index.put(id, p);
                colorList.add(color);
            }
            if (3 * n + 3 > xyz.length) xyz = Arrays.copyOf(xyz, xyz.length * 2);
            if (n >= pal.length) pal = Arrays.copyOf(pal, pal.length * 2);
            xyz[3 * n] = x; xyz[3 * n + 1] = y; xyz[3 * n + 2] = z;
            pal[n] = (short) (int) p;
            n++;
            minX = Math.min(minX, x); minY = Math.min(minY, y); minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x); maxY = Math.max(maxY, y); maxZ = Math.max(maxZ, z);
        }

        /** @param cx, cz the world block that becomes the origin (bottom centre); y origin = lowest block */
        public Blueprint build(String name, int cx, int cz) {
            int[] out = new int[3 * n];
            for (int i = 0; i < n; i++) {
                out[3 * i] = xyz[3 * i] - cx;
                out[3 * i + 1] = xyz[3 * i + 1] - minY;
                out[3 * i + 2] = xyz[3 * i + 2] - cz;
            }
            String[] palette = index.keySet().toArray(new String[0]);
            int[] colors = colorList.stream().mapToInt(Integer::intValue).toArray();
            Blueprint bp = new Blueprint(name, palette, colors, out, Arrays.copyOf(pal, n),
                    n == 0 ? 0 : maxX - minX + 1, n == 0 ? 0 : maxY - minY + 1, n == 0 ? 0 : maxZ - minZ + 1);
            for (Extra e : extras) bp.extras.add(new Extra(e.kind(), e.x() - cx, e.y() - minY, e.z() - cz, e.text(), e.data()));
            return bp;
        }
    }
}
