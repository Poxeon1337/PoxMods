package dev.poxshapes.shape;

import java.util.*;

/**
 * An editable copy of a {@link Blueprint}: blocks in a hash map, a selection, undo / redo and the maths for the
 * 3D view (projection and picking). Pure Java, so all of it can be tested without Minecraft.
 */
public final class BlueprintModel {
    public static final int MAX_BLOCKS = 600_000;

    public String name;
    public final ArrayList<String> palette = new ArrayList<>();
    public final ArrayList<Integer> colors = new ArrayList<>();
    final HashMap<Long, Short> blocks = new HashMap<>();
    public final HashSet<Long> sel = new HashSet<>();

    /** Bumped on every change of the blocks / the selection (renderers compare it). */
    public int version, selVersion;
    /** Chunks (16^3, key = pack(cx, cy, cz)) whose mesh must be rebuilt. */
    public final HashSet<Long> dirtyChunks = new HashSet<>();
    public boolean modified;

    private int minX, minY, minZ, maxX, maxY, maxZ;
    private boolean boundsDirty = true;
    private int[] counts;

    public BlueprintModel(String name) { this.name = name; }

    public static BlueprintModel of(Blueprint b) {
        BlueprintModel m = new BlueprintModel(b.name);
        m.palette.addAll(Arrays.asList(b.palette));
        for (int c : b.colors) m.colors.add(c);
        int n = Math.min(b.size(), MAX_BLOCKS);
        for (int i = 0; i < n; i++) m.blocks.put(pack(b.xyz[3 * i], b.xyz[3 * i + 1], b.xyz[3 * i + 2]), b.pal[i]);
        m.extras.addAll(b.extras);
        m.allDirty();
        return m;
    }

    /** Entities / sign texts of the blueprint, kept unchanged while editing. */
    public final List<Blueprint.Extra> extras = new ArrayList<>();

    /** Writes the model back as a blueprint (unused block types are dropped). */
    public Blueprint toBlueprint(String newName) {
        int np = palette.size();
        int[] remap = new int[np];
        Arrays.fill(remap, -1);
        ArrayList<String> pal = new ArrayList<>();
        ArrayList<Integer> col = new ArrayList<>();
        int n = blocks.size();
        int[] xyz = new int[3 * n];
        short[] ps = new short[n];
        // sorted, so the file is stable and layers come out bottom-up
        Long[] keys = blocks.keySet().toArray(new Long[0]);
        Arrays.sort(keys, Comparator.comparingInt(BlueprintModel::y).thenComparingInt(BlueprintModel::z).thenComparingInt(BlueprintModel::x));
        int i = 0;
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (Long k : keys) {
            int p = blocks.get(k);
            if (remap[p] < 0) { remap[p] = pal.size(); pal.add(palette.get(p)); col.add(colors.get(p)); }
            int x = x(k), y = y(k), z = z(k);
            xyz[3 * i] = x; xyz[3 * i + 1] = y; xyz[3 * i + 2] = z;
            ps[i] = (short) remap[p];
            x0 = Math.min(x0, x); y0 = Math.min(y0, y); z0 = Math.min(z0, z);
            x1 = Math.max(x1, x); y1 = Math.max(y1, y); z1 = Math.max(z1, z);
            i++;
        }
        int[] cols = new int[col.size()];
        for (int j = 0; j < cols.length; j++) cols[j] = col.get(j);
        Blueprint bp = new Blueprint(newName, pal.toArray(new String[0]), cols, xyz, ps,
                n == 0 ? 0 : x1 - x0 + 1, n == 0 ? 0 : y1 - y0 + 1, n == 0 ? 0 : z1 - z0 + 1);
        bp.extras.addAll(extras);
        return bp;
    }

    // ------------------------------------------------------------------ keys
    public static long pack(int x, int y, int z) {
        return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF);
    }
    public static int x(long k) { return (int) ((k >>> 42) << 43 >> 43); }
    public static int y(long k) { return (int) (((k >>> 21) & 0x1FFFFF) << 43 >> 43); }
    public static int z(long k) { return (int) ((k & 0x1FFFFF) << 43 >> 43); }

    // ------------------------------------------------------------------ queries
    public int size() { return blocks.size(); }
    public boolean isEmpty() { return blocks.isEmpty(); }
    public int get(int x, int y, int z) { Short v = blocks.get(pack(x, y, z)); return v == null ? -1 : v; }
    public int get(long k) { Short v = blocks.get(k); return v == null ? -1 : v; }
    public boolean has(int x, int y, int z) { return blocks.containsKey(pack(x, y, z)); }
    public Set<Long> keys() { return blocks.keySet(); }
    public boolean selected(int x, int y, int z) { return sel.contains(pack(x, y, z)); }

    public int minX() { bounds(); return minX; }
    public int minY() { bounds(); return minY; }
    public int minZ() { bounds(); return minZ; }
    public int maxX() { bounds(); return maxX; }
    public int maxY() { bounds(); return maxY; }
    public int maxZ() { bounds(); return maxZ; }
    public int sizeX() { return isEmpty() ? 0 : maxX() - minX() + 1; }
    public int sizeY() { return isEmpty() ? 0 : maxY() - minY() + 1; }
    public int sizeZ() { return isEmpty() ? 0 : maxZ() - minZ() + 1; }

    private void bounds() {
        if (!boundsDirty) return;
        boundsDirty = false;
        if (blocks.isEmpty()) { minX = minY = minZ = 0; maxX = maxY = maxZ = 0; return; }
        minX = minY = minZ = Integer.MAX_VALUE; maxX = maxY = maxZ = Integer.MIN_VALUE;
        for (long k : blocks.keySet()) {
            int x = x(k), y = y(k), z = z(k);
            if (x < minX) minX = x; if (x > maxX) maxX = x;
            if (y < minY) minY = y; if (y > maxY) maxY = y;
            if (z < minZ) minZ = z; if (z > maxZ) maxZ = z;
        }
    }

    /** Blocks per palette entry. */
    public int[] counts() {
        if (counts == null || counts.length != palette.size()) counts = null;
        if (counts == null) {
            counts = new int[palette.size()];
            for (short p : blocks.values()) if (p >= 0 && p < counts.length) counts[p]++;
        }
        return counts;
    }

    /** Palette indices that are used, most blocks first. */
    public int[] usedTypes() {
        int[] c = counts();
        ArrayList<Integer> l = new ArrayList<>();
        for (int i = 0; i < c.length; i++) if (c[i] > 0) l.add(i);
        l.sort((a, b) -> c[b] != c[a] ? Integer.compare(c[b], c[a]) : palette.get(a).compareTo(palette.get(b)));
        int[] out = new int[l.size()];
        for (int i = 0; i < out.length; i++) out[i] = l.get(i);
        return out;
    }

    /** Index of a block type, added to the palette when new. */
    public int paletteIndex(String state, int color) {
        int i = palette.indexOf(state);
        if (i >= 0) return i;
        if (palette.size() >= 32000) return -1;
        palette.add(state);
        colors.add(color);
        counts = null;
        return palette.size() - 1;
    }

    // ------------------------------------------------------------------ editing with undo
    private static final class Change {
        final String label;
        final long[] keys; final short[] before, after;
        final HashSet<Long> selBefore, selAfter;
        Change(String label, long[] keys, short[] before, short[] after, HashSet<Long> sb, HashSet<Long> sa) {
            this.label = label; this.keys = keys; this.before = before; this.after = after; this.selBefore = sb; this.selAfter = sa;
        }
    }

    private final ArrayDeque<Change> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private LinkedHashMap<Long, short[]> pending;
    private HashSet<Long> pendingSel;
    private static final int MAX_UNDO = 60;

    public void begin() {
        if (pending == null) { pending = new LinkedHashMap<>(); pendingSel = new HashSet<>(sel); }
    }

    /** Sets one block; {@code p < 0} removes it. Call between {@link #begin()} and {@link #commit(String)}. */
    public void set(int x, int y, int z, int p) { set(pack(x, y, z), p); }

    public void set(long k, int p) {
        boolean own = pending == null;
        if (own) begin();
        Short cur = blocks.get(k);
        int before = cur == null ? -1 : cur;
        if (before == p) { if (own) commit("Edit"); return; }
        if (p >= 0 && cur == null && blocks.size() >= MAX_BLOCKS) { if (own) commit("Edit"); return; }
        short[] rec = pending.get(k);
        if (rec == null) pending.put(k, new short[]{(short) before, (short) p});
        else rec[1] = (short) p;
        raw(k, p);
        if (own) commit("Edit");
    }

    private void raw(long k, int p) {
        if (p < 0) blocks.remove(k); else blocks.put(k, (short) p);
        counts = null;
        boundsDirty = true;
        version++;
        modified = true;
        markChunk(x(k), y(k), z(k));
    }

    /** Finishes an edit; returns false if nothing changed. */
    public boolean commit(String label) {
        if (pending == null) return false;
        LinkedHashMap<Long, short[]> p = pending;
        HashSet<Long> sb = pendingSel;
        pending = null; pendingSel = null;
        p.values().removeIf(r -> r[0] == r[1]);
        boolean selChanged = !sb.equals(sel);
        if (p.isEmpty() && !selChanged) return false;
        long[] keys = new long[p.size()];
        short[] b = new short[p.size()], a = new short[p.size()];
        int i = 0;
        for (Map.Entry<Long, short[]> e : p.entrySet()) { keys[i] = e.getKey(); b[i] = e.getValue()[0]; a[i] = e.getValue()[1]; i++; }
        if (keys.length == 0) return true; // selection only: not an undo step
        undo.push(new Change(label, keys, b, a, sb, new HashSet<>(sel)));
        while (undo.size() > MAX_UNDO) undo.removeLast();
        redo.clear();
        return true;
    }

    public boolean canUndo() { return !undo.isEmpty(); }
    public boolean canRedo() { return !redo.isEmpty(); }
    public String undoLabel() { return undo.isEmpty() ? "" : undo.peek().label; }
    public String redoLabel() { return redo.isEmpty() ? "" : redo.peek().label; }

    public boolean undo() {
        if (pending != null) commit("Edit");
        Change c = undo.poll();
        if (c == null) return false;
        for (int i = c.keys.length - 1; i >= 0; i--) raw(c.keys[i], c.before[i]);
        setSel(c.selBefore);
        redo.push(c);
        return true;
    }

    public boolean redo() {
        if (pending != null) commit("Edit");
        Change c = redo.poll();
        if (c == null) return false;
        for (int i = 0; i < c.keys.length; i++) raw(c.keys[i], c.after[i]);
        setSel(c.selAfter);
        undo.push(c);
        return true;
    }

    // ------------------------------------------------------------------ selection
    private void setSel(Collection<Long> s) {
        sel.clear();
        for (long k : s) if (blocks.containsKey(k)) sel.add(k);
        selVersion++;
    }

    public void select(long k, boolean add) {
        if (!add) sel.clear();
        if (blocks.containsKey(k)) sel.add(k);
        selVersion++;
    }

    public void toggle(long k) {
        if (!sel.remove(k) && blocks.containsKey(k)) sel.add(k);
        selVersion++;
    }

    public void selectNone() { if (!sel.isEmpty()) { sel.clear(); selVersion++; } }
    public void selectAll() { sel.clear(); sel.addAll(blocks.keySet()); selVersion++; }

    public void selectType(int p, boolean add) {
        if (!add) sel.clear();
        for (Map.Entry<Long, Short> e : blocks.entrySet()) if (e.getValue() == p) sel.add(e.getKey());
        selVersion++;
    }

    public void selectLayer(int y, boolean add) {
        if (!add) sel.clear();
        for (long k : blocks.keySet()) if (y(k) == y) sel.add(k);
        selVersion++;
    }

    public void invertSelection() {
        HashSet<Long> n = new HashSet<>();
        for (long k : blocks.keySet()) if (!sel.contains(k)) n.add(k);
        sel.clear(); sel.addAll(n);
        selVersion++;
    }

    /** All blocks inside the box spanned by two corners (inclusive). */
    public void selectBox(int x0, int y0, int z0, int x1, int y1, int z1, boolean add) {
        if (!add) sel.clear();
        int ax = Math.min(x0, x1), bx = Math.max(x0, x1), ay = Math.min(y0, y1), by = Math.max(y0, y1), az = Math.min(z0, z1), bz = Math.max(z0, z1);
        long vol = (long) (bx - ax + 1) * (by - ay + 1) * (bz - az + 1);
        if (vol < blocks.size()) {
            for (int y = ay; y <= by; y++) for (int z = az; z <= bz; z++) for (int x = ax; x <= bx; x++) {
                long k = pack(x, y, z);
                if (blocks.containsKey(k)) sel.add(k);
            }
        } else {
            for (long k : blocks.keySet()) {
                int x = x(k), y = y(k), z = z(k);
                if (x >= ax && x <= bx && y >= ay && y <= by && z >= az && z <= bz) sel.add(k);
            }
        }
        selVersion++;
    }

    /** The selection, or every block when nothing is selected. */
    private ArrayList<Long> targets() {
        return new ArrayList<>(sel.isEmpty() ? blocks.keySet() : sel);
    }

    // ------------------------------------------------------------------ operations
    public int deleteSelection() {
        if (sel.isEmpty()) return 0;
        begin();
        ArrayList<Long> t = new ArrayList<>(sel);
        for (long k : t) set(k, -1);
        sel.clear(); selVersion++;
        commit(t.size() == 1 ? "Delete block" : "Delete " + t.size() + " blocks");
        return t.size();
    }

    /** Moves the selection (or everything when nothing is selected). Blocks at the target are replaced. */
    public int move(int dx, int dy, int dz) {
        if (dx == 0 && dy == 0 && dz == 0) return 0;
        ArrayList<Long> t = targets();
        if (t.isEmpty()) return 0;
        boolean all = sel.isEmpty();
        begin();
        HashMap<Long, Short> vals = new HashMap<>();
        for (long k : t) vals.put(k, blocks.get(k));
        for (long k : t) set(k, -1);
        HashSet<Long> ns = new HashSet<>();
        for (Map.Entry<Long, Short> e : vals.entrySet()) {
            long k = e.getKey();
            long n = pack(x(k) + dx, y(k) + dy, z(k) + dz);
            set(n, e.getValue());
            ns.add(n);
        }
        if (!all) { sel.clear(); sel.addAll(ns); selVersion++; }
        commit(all ? "Move all" : "Move selection");
        return t.size();
    }

    /** Copies the selection by an offset; the copy becomes the selection. */
    public int duplicate(int dx, int dy, int dz) {
        if (sel.isEmpty() || (dx == 0 && dy == 0 && dz == 0)) return 0;
        begin();
        ArrayList<Long> t = new ArrayList<>(sel);
        HashSet<Long> ns = new HashSet<>();
        for (long k : t) {
            long n = pack(x(k) + dx, y(k) + dy, z(k) + dz);
            set(n, blocks.get(k));
            ns.add(n);
        }
        sel.clear(); sel.addAll(ns); selVersion++;
        commit("Duplicate");
        return t.size();
    }

    /** Gives every selected block a new type. */
    public int paintSelection(int p) {
        if (sel.isEmpty() || p < 0) return 0;
        begin();
        for (long k : new ArrayList<>(sel)) set(k, p);
        commit("Replace " + sel.size() + " blocks");
        return sel.size();
    }

    /** Replaces one block type with another everywhere (or in the selection). */
    public int replaceType(int from, int to) {
        if (from == to || to < 0) return 0;
        begin();
        int n = 0;
        for (long k : targets()) if (blocks.get(k) == from) { set(k, to); n++; }
        commit("Replace type");
        return n;
    }

    /** Fills the box between two corners with one type ({@code p < 0} clears it). */
    public int fillBox(int x0, int y0, int z0, int x1, int y1, int z1, int p) {
        int ax = Math.min(x0, x1), bx = Math.max(x0, x1), ay = Math.min(y0, y1), by = Math.max(y0, y1), az = Math.min(z0, z1), bz = Math.max(z0, z1);
        long vol = (long) (bx - ax + 1) * (by - ay + 1) * (bz - az + 1);
        if (vol > 200_000) return -1;
        begin();
        int n = 0;
        for (int y = ay; y <= by; y++) for (int z = az; z <= bz; z++) for (int x = ax; x <= bx; x++) {
            if (get(x, y, z) != p) { set(x, y, z, p); n++; }
        }
        commit(p < 0 ? "Clear box" : "Fill box");
        return n;
    }

    /** Turns the selection (or everything) 90° clockwise around its centre column, seen from above. */
    public int rotateSelection(java.util.function.IntUnaryOperator turnType) {
        ArrayList<Long> t = targets();
        if (t.isEmpty()) return 0;
        boolean all = sel.isEmpty();
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (long k : t) { x0 = Math.min(x0, x(k)); x1 = Math.max(x1, x(k)); z0 = Math.min(z0, z(k)); z1 = Math.max(z1, z(k)); }
        // pivot: for everything the origin column, otherwise the selection's corner so it stays in place
        begin();
        HashMap<Long, Short> vals = new HashMap<>();
        for (long k : t) vals.put(k, blocks.get(k));
        for (long k : t) set(k, -1);
        HashSet<Long> ns = new HashSet<>();
        for (Map.Entry<Long, Short> e : vals.entrySet()) {
            long k = e.getKey();
            int x = x(k), z = z(k), nx, nz;
            if (all) { nx = -z; nz = x; }                         // clockwise around the origin (x -> -z ...)
            else { int rx = x - x0, rz = z - z0; nx = x0 + (z1 - z0) - rz; nz = z0 + rx; }
            long n = pack(nx, y(k), nz);
            set(n, turnType == null ? e.getValue() : turnType.applyAsInt(e.getValue()));
            ns.add(n);
        }
        if (!all) { sel.clear(); sel.addAll(ns); selVersion++; }
        commit("Turn 90°");
        return t.size();
    }

    // ------------------------------------------------------------------ brush helpers (editor)
    /** Sets many cells in one undo step ({@code p < 0} removes). Returns how many changed. */
    public int setMany(Collection<Long> cells, int p, String label) {
        begin();
        int n = 0;
        for (long k : cells) { if (get(k) != p) { set(k, p); n++; } }
        commit(label);
        return n;
    }

    /** Gives existing blocks among {@code cells} a new type. */
    public int paintMany(Collection<Long> cells, int p, String label) {
        begin();
        int n = 0;
        for (long k : cells) { int c = get(k); if (c >= 0 && c != p) { set(k, p); n++; } }
        commit(label);
        return n;
    }

    /** Cells of a box between two corners. */
    public static List<Long> box(int x0, int y0, int z0, int x1, int y1, int z1, int limit) {
        List<Long> l = new ArrayList<>();
        int ax = Math.min(x0, x1), bx = Math.max(x0, x1), ay = Math.min(y0, y1), by = Math.max(y0, y1), az = Math.min(z0, z1), bz = Math.max(z0, z1);
        for (int y = ay; y <= by; y++) for (int z = az; z <= bz; z++) for (int x = ax; x <= bx; x++) {
            if (l.size() >= limit) return l;
            l.add(pack(x, y, z));
        }
        return l;
    }

    /** Cells on a straight 3D line (every step moves one block on the longest axis). */
    public static List<Long> line(int x0, int y0, int z0, int x1, int y1, int z1) {
        List<Long> l = new ArrayList<>();
        int n = Math.max(Math.abs(x1 - x0), Math.max(Math.abs(y1 - y0), Math.abs(z1 - z0)));
        LinkedHashSet<Long> set = new LinkedHashSet<>();
        for (int i = 0; i <= n; i++) {
            double t = n == 0 ? 0 : (double) i / n;
            set.add(pack((int) Math.round(x0 + (x1 - x0) * t), (int) Math.round(y0 + (y1 - y0) * t), (int) Math.round(z0 + (z1 - z0) * t)));
        }
        l.addAll(set);
        return l;
    }

    /**
     * Face brush (like MagicaVoxel): all blocks connected to the hit block whose same side is open,
     * i.e. the flat surface you clicked on.
     */
    public List<Long> faceRegion(Hit h, int cutY, boolean onlyLayer, int limit) {
        List<Long> out = new ArrayList<>();
        if (h == null || h.ground || (h.nx | h.ny | h.nz) == 0) return out;
        int[] u = h.nx != 0 ? new int[]{0, 1, 0} : new int[]{1, 0, 0};
        int[] v = h.nz != 0 ? new int[]{0, 1, 0} : new int[]{0, 0, 1};
        if (h.ny != 0) { u = new int[]{1, 0, 0}; v = new int[]{0, 0, 1}; }
        ArrayDeque<int[]> q = new ArrayDeque<>();
        HashSet<Long> seen = new HashSet<>();
        q.add(new int[]{h.x, h.y, h.z});
        seen.add(pack(h.x, h.y, h.z));
        while (!q.isEmpty() && out.size() < limit) {
            int[] c = q.poll();
            if (!visible(c[0], c[1], c[2], cutY, onlyLayer) || visible(c[0] + h.nx, c[1] + h.ny, c[2] + h.nz, cutY, onlyLayer)) continue;
            out.add(pack(c[0], c[1], c[2]));
            int[][] dirs = {u, v, {-u[0], -u[1], -u[2]}, {-v[0], -v[1], -v[2]}};
            for (int[] d : dirs) {
                int[] n = {c[0] + d[0], c[1] + d[1], c[2] + d[2]};
                if (seen.add(pack(n[0], n[1], n[2]))) q.add(n);
            }
        }
        return out;
    }

    /** Point where a ray crosses the plane {@code axis = value} (0 x, 1 y, 2 z), or null. */
    public static double[] planeHit(double[] ray, int axis, double value) {
        double d = ray[3 + axis];
        if (Math.abs(d) < 1e-9) return null;
        double t = (value - ray[axis]) / d;
        if (t < 0) return null;
        return new double[]{ray[0] + ray[3] * t, ray[1] + ray[4] * t, ray[2] + ray[5] * t};
    }

    // ------------------------------------------------------------------ clipboard
    /** The selection as {relative key -> palette index}, relative to its lowest corner. */
    public LinkedHashMap<Long, Short> copySelection() {
        LinkedHashMap<Long, Short> m = new LinkedHashMap<>();
        if (sel.isEmpty()) return m;
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
        for (long k : sel) { x0 = Math.min(x0, x(k)); y0 = Math.min(y0, y(k)); z0 = Math.min(z0, z(k)); }
        for (long k : sel) { Short v = blocks.get(k); if (v != null) m.put(pack(x(k) - x0, y(k) - y0, z(k) - z0), v); }
        return m;
    }

    /** Pastes a clipboard with its corner at (x, y, z); the pasted blocks become the selection. */
    public int paste(Map<Long, Short> clip, int x, int y, int z) {
        if (clip.isEmpty()) return 0;
        begin();
        HashSet<Long> ns = new HashSet<>();
        for (Map.Entry<Long, Short> e : clip.entrySet()) {
            long k = e.getKey();
            long n = pack(x + x(k), y + y(k), z + z(k));
            set(n, e.getValue());
            ns.add(n);
        }
        sel.clear(); sel.addAll(ns); selVersion++;
        commit("Paste");
        return clip.size();
    }

    /** Turns a clipboard 90 degrees clockwise (seen from above), keeping it at its corner. */
    public static LinkedHashMap<Long, Short> turnClip(Map<Long, Short> clip, java.util.function.IntUnaryOperator turnType) {
        int maxZ = 0;
        for (long k : clip.keySet()) maxZ = Math.max(maxZ, z(k));
        LinkedHashMap<Long, Short> m = new LinkedHashMap<>();
        for (Map.Entry<Long, Short> e : clip.entrySet()) {
            long k = e.getKey();
            int nx = maxZ - z(k), nz = x(k);
            m.put(pack(nx, y(k), nz), (short) (turnType == null ? e.getValue() : turnType.applyAsInt(e.getValue())));
        }
        return m;
    }

    /** Mirrors the selection (or everything) along X ({@code axis 0}) or Z ({@code axis 2}) in place. */
    public int flipSelection(int axis, java.util.function.IntUnaryOperator flipType) {
        ArrayList<Long> t = targets();
        if (t.isEmpty()) return 0;
        boolean all = sel.isEmpty();
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (long k : t) { int c = axis == 0 ? x(k) : z(k); lo = Math.min(lo, c); hi = Math.max(hi, c); }
        begin();
        HashMap<Long, Short> vals = new HashMap<>();
        for (long k : t) vals.put(k, blocks.get(k));
        for (long k : t) set(k, -1);
        HashSet<Long> ns = new HashSet<>();
        for (Map.Entry<Long, Short> e : vals.entrySet()) {
            long k = e.getKey();
            int nx = x(k), nz = z(k);
            if (axis == 0) nx = lo + hi - nx; else nz = lo + hi - nz;
            long n = pack(nx, y(k), nz);
            set(n, flipType == null ? e.getValue() : flipType.applyAsInt(e.getValue()));
            ns.add(n);
        }
        if (!all) { sel.clear(); sel.addAll(ns); selVersion++; }
        commit(axis == 0 ? "Flip X" : "Flip Z");
        return t.size();
    }

    /** Selects every block whose centre lies inside a screen rectangle (marquee). */
    public void selectScreenRect(View v, double x0, double y0, double x1, double y1, int cutY, boolean onlyLayer, boolean add) {
        if (!add) sel.clear();
        double ax = Math.min(x0, x1), bx = Math.max(x0, x1), ay = Math.min(y0, y1), by = Math.max(y0, y1);
        for (long k : blocks.keySet()) {
            int x = x(k), y = y(k), z = z(k);
            if (onlyLayer ? y != cutY : y > cutY) continue;
            double[] g = v.project(x + 0.5, y + 0.5, z + 0.5);
            if (g[0] >= ax && g[0] <= bx && g[1] >= ay && g[1] <= by) sel.add(k);
        }
        selVersion++;
    }

    // ------------------------------------------------------------------ chunks for the renderer
    public static long chunkKey(int cx, int cy, int cz) { return pack(cx, cy, cz); }

    private void markChunk(int x, int y, int z) {
        int cx = x >> 4, cy = y >> 4, cz = z >> 4;
        dirtyChunks.add(chunkKey(cx, cy, cz));
        // neighbours see this block for face culling
        if ((x & 15) == 0) dirtyChunks.add(chunkKey(cx - 1, cy, cz));
        if ((x & 15) == 15) dirtyChunks.add(chunkKey(cx + 1, cy, cz));
        if ((y & 15) == 0) dirtyChunks.add(chunkKey(cx, cy - 1, cz));
        if ((y & 15) == 15) dirtyChunks.add(chunkKey(cx, cy + 1, cz));
        if ((z & 15) == 0) dirtyChunks.add(chunkKey(cx, cy, cz - 1));
        if ((z & 15) == 15) dirtyChunks.add(chunkKey(cx, cy, cz + 1));
    }

    public void allDirty() {
        for (long k : blocks.keySet()) dirtyChunks.add(chunkKey(x(k) >> 4, y(k) >> 4, z(k) >> 4));
        version++;
    }

    /** Blocks grouped by chunk (for building all meshes at once). */
    public HashMap<Long, ArrayList<Long>> byChunk(Set<Long> chunks) {
        HashMap<Long, ArrayList<Long>> m = new HashMap<>();
        for (Map.Entry<Long, Short> e : blocks.entrySet()) {
            long k = e.getKey();
            long c = chunkKey(x(k) >> 4, y(k) >> 4, z(k) >> 4);
            if (chunks == null || chunks.contains(c)) m.computeIfAbsent(c, q -> new ArrayList<>()).add(k);
        }
        return m;
    }

    // ------------------------------------------------------------------ 3D view maths
    /**
     * Orthographic orbit camera. Model point p maps to the screen as
     * {@code g = T(cx + panX, cy + panY) * S(s, -s, s) * Rx(pitch) * Ry(yaw) * (p - centre)}.
     * The GUI frame (y down, z towards the viewer) is left-handed, so the y flip alone keeps the world unmirrored.
     * The renderer builds the same matrix with JOML, so picking matches the picture exactly.
     */
    public static final class View {
        public double yaw = Math.toRadians(35), pitch = Math.toRadians(30);
        public double scale = 12;          // pixels per block
        public double panX, panY;          // pixels
        public double ox, oy, oz;          // orbit centre (model space)
        public double sx, sy;              // screen centre of the viewport

        /** Fits the camera so the box fits into a w x h viewport. */
        public void fit(double x0, double y0, double z0, double x1, double y1, double z1, double w, double h) {
            ox = (x0 + x1) / 2; oy = (y0 + y1) / 2; oz = (z0 + z1) / 2;
            double r = Math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0)) / 2 + 0.5;
            scale = clampScale(Math.min(w, h) * 0.46 / Math.max(1, r), r);
            panX = panY = 0;
        }

        public static double clampScale(double s, double radius) {
            double max = 4000 / Math.max(1, radius);   // GUI depth range is about +-10000
            return Math.max(0.4, Math.min(Math.min(120, max), s));
        }

        /** Model to screen: {gx, gy, depth}; larger depth = nearer to the viewer. */
        public double[] project(double x, double y, double z) {
            double px = x - ox, py = y - oy, pz = z - oz;
            double cy = Math.cos(yaw), syw = Math.sin(yaw);
            double rx = cy * px + syw * pz, ry = py, rz = -syw * px + cy * pz;           // Ry(yaw)
            double a = pitch, ca = Math.cos(a), sa = Math.sin(a);
            double qx = rx, qy = ca * ry - sa * rz, qz = sa * ry + ca * rz;              // Rx(pitch)
            return new double[]{sx + panX + scale * qx, sy + panY - scale * qy, scale * qz};
        }

        /** Screen point (and depth) back to model space. */
        public double[] unproject(double gx, double gy, double depth) {
            double qx = (gx - sx - panX) / scale, qy = -(gy - sy - panY) / scale, qz = depth / scale;
            double a = pitch, ca = Math.cos(a), sa = Math.sin(a);
            double rx = qx, ry = ca * qy + sa * qz, rz = -sa * qy + ca * qz;            // Rx^T
            double cy = Math.cos(yaw), syw = Math.sin(yaw);
            double px = cy * rx - syw * rz, pz = syw * rx + cy * rz;                     // Ry^T
            return new double[]{px + ox, ry + oy, pz + oz};
        }

        /** Ray from the viewer through a screen point: {ox, oy, oz, dx, dy, dz} with unit direction. */
        public double[] ray(double gx, double gy) {
            double[] a = unproject(gx, gy, 1), b = unproject(gx, gy, 0);
            double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
            double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
            dx /= l; dy /= l; dz /= l;
            double far = 100000;
            return new double[]{b[0] - dx * far, b[1] - dy * far, b[2] - dz * far, dx, dy, dz};
        }

        /** Unit vector of the screen's "right" and "into the screen" directions projected onto the ground. */
        public int[] groundRight() {
            double[] a = unproject(0, 0, 0), b = unproject(1, 0, 0);
            return axis(b[0] - a[0], b[2] - a[2]);
        }
        public int[] groundForward() {
            double[] r = ray(sx, sy);
            return axis(r[3], r[5]);
        }
        private static int[] axis(double dx, double dz) {
            if (Math.abs(dx) >= Math.abs(dz)) return new int[]{dx >= 0 ? 1 : -1, 0};
            return new int[]{0, dz >= 0 ? 1 : -1};
        }
    }

    /** Result of a pick: the hit cell and the face normal; {@code ground} = hit the floor grid, not a block. */
    public static final class Hit {
        public final int x, y, z, nx, ny, nz;
        public final boolean ground;
        Hit(int x, int y, int z, int nx, int ny, int nz, boolean ground) { this.x = x; this.y = y; this.z = z; this.nx = nx; this.ny = ny; this.nz = nz; this.ground = ground; }
        public long key() { return pack(x, y, z); }
        public int ax() { return x + nx; }
        public int ay() { return y + ny; }
        public int az() { return z + nz; }
    }

    /**
     * First visible block along a ray (voxel walk). Blocks above {@code cutY} (or not on it when {@code onlyLayer})
     * are invisible. When nothing is hit, the ray is intersected with the floor at {@code floorY}.
     */
    public Hit pick(double[] ray, int cutY, boolean onlyLayer, int floorY) {
        double ox = ray[0], oy = ray[1], oz = ray[2], dx = ray[3], dy = ray[4], dz = ray[5];
        if (!blocks.isEmpty()) {
            // clip the ray to the bounding box (+1) so the walk is short
            double[] t = clip(ox, oy, oz, dx, dy, dz, minX() - 1, minY() - 1, minZ() - 1, maxX() + 2, maxY() + 2, maxZ() + 2);
            if (t != null) {
                double t0 = Math.max(0, t[0]) + 1e-7;
                double px = ox + dx * t0, py = oy + dy * t0, pz = oz + dz * t0;
                int x = (int) Math.floor(px), y = (int) Math.floor(py), z = (int) Math.floor(pz);
                int stx = dx > 0 ? 1 : -1, sty = dy > 0 ? 1 : -1, stz = dz > 0 ? 1 : -1;
                double tdx = dx == 0 ? Double.POSITIVE_INFINITY : Math.abs(1 / dx);
                double tdy = dy == 0 ? Double.POSITIVE_INFINITY : Math.abs(1 / dy);
                double tdz = dz == 0 ? Double.POSITIVE_INFINITY : Math.abs(1 / dz);
                double tmx = dx == 0 ? Double.POSITIVE_INFINITY : ((dx > 0 ? x + 1 - px : px - x) * tdx);
                double tmy = dy == 0 ? Double.POSITIVE_INFINITY : ((dy > 0 ? y + 1 - py : py - y) * tdy);
                double tmz = dz == 0 ? Double.POSITIVE_INFINITY : ((dz > 0 ? z + 1 - pz : pz - z) * tdz);
                int nx = 0, ny = 0, nz = 0;
                int steps = (sizeX() + sizeY() + sizeZ()) * 2 + 16;
                for (int i = 0; i < steps; i++) {
                    if (visible(x, y, z, cutY, onlyLayer)) return new Hit(x, y, z, nx, ny, nz, false);
                    if (tmx < tmy && tmx < tmz) { x += stx; tmx += tdx; nx = -stx; ny = 0; nz = 0; }
                    else if (tmy < tmz) { y += sty; tmy += tdy; nx = 0; ny = -sty; nz = 0; }
                    else { z += stz; tmz += tdz; nx = 0; ny = 0; nz = -stz; }
                }
            }
        }
        // floor: the plane y = floorY (top of the cells at floorY - 1)
        if (dy < -1e-9) {
            double t = (floorY - oy) / dy;
            if (t > 0) {
                int x = (int) Math.floor(ox + dx * t), z = (int) Math.floor(oz + dz * t);
                return new Hit(x, floorY - 1, z, 0, 1, 0, true);
            }
        }
        return null;
    }

    public boolean visible(int x, int y, int z, int cutY, boolean onlyLayer) {
        if (onlyLayer ? y != cutY : y > cutY) return false;
        return blocks.containsKey(pack(x, y, z));
    }

    /** Ray / box intersection: {tNear, tFar} or null. */
    static double[] clip(double ox, double oy, double oz, double dx, double dy, double dz,
                         double x0, double y0, double z0, double x1, double y1, double z1) {
        double tn = Double.NEGATIVE_INFINITY, tf = Double.POSITIVE_INFINITY;
        double[] o = {ox, oy, oz}, d = {dx, dy, dz}, lo = {x0, y0, z0}, hi = {x1, y1, z1};
        for (int a = 0; a < 3; a++) {
            if (Math.abs(d[a]) < 1e-12) { if (o[a] < lo[a] || o[a] > hi[a]) return null; continue; }
            double t1 = (lo[a] - o[a]) / d[a], t2 = (hi[a] - o[a]) / d[a];
            if (t1 > t2) { double q = t1; t1 = t2; t2 = q; }
            tn = Math.max(tn, t1); tf = Math.min(tf, t2);
            if (tn > tf) return null;
        }
        return tf < 0 ? null : new double[]{tn, tf};
    }
}
