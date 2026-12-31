package dev.poxshapes;

import dev.poxshapes.shape.Section;
import dev.poxshapes.shape.Shape;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.client.MinecraftClient;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;

/**
 * Step-by-step build guide: the selected shape is cut into small steps (about {@link Settings#guideSize} blocks, bottom
 * to top, the nearest part of a layer first). Only the blocks of the current step are shown (the next step faded);
 * when a step is done the guide moves on by itself.
 */
public final class BuildGuide {
    private BuildGuide() {}

    public static Shape shape;
    /** Steps: world positions (packed) per step, and the step of every position. */
    private static List<long[]> steps = new ArrayList<>();
    private static Long2IntOpenHashMap stepOf = none();
    public static int current;
    private static String builtFor;
    /** The steps of a big shape are cut on another thread; the ones before stay until these are ready. */
    private static CompletableFuture<Steps> cutting;
    private static final int AT_ONCE = 30_000;
    private static int ticks;
    /** Last step that was finished (for the "done" banner) and when. */
    public static long doneAt;
    public static int doneStep = -1;

    public static boolean active() { return shape != null; }

    public static boolean on(Object rt) { return shape != null && shape.rt == rt; }

    public static int count() { return steps.size(); }

    static long pk(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (y & 0xFFF) << 26) | (z & 0x3FFFFFF);
    }

    static int ux(long k) { return (int) (k >> 38); }
    static int uy(long k) { int y = (int) ((k >> 26) & 0xFFF); return (y << 20) >> 20; }
    static int uz(long k) { int z = (int) (k & 0x3FFFFFF); return (z << 6) >> 6; }

    public static void start(Shape s) {
        if (s == null) { Stats.toast("Select a shape first"); return; }
        if (s.rt.total == 0 && !s.rt.generating) { Stats.toast(s.name + " has no blocks"); return; }
        if (s.demolish || s.mods.cut) { Stats.toast("The build guide is for building, not for clearing"); return; }
        shape = s;
        builtFor = null;
        current = 0;
        steps = new ArrayList<>();
        stepOf = none();
        cutting = null;
        Sounds.toggle(true);
        if (!s.rt.generating) rebuildSteps();
        if (steps.isEmpty()) { refresh(); Stats.toast("Build guide: one moment..."); }      // tick() goes on when the blocks and steps are there
        else begin();
    }

    /** Starts with the first step that still has missing blocks. */
    private static void begin() {
        while (current < steps.size() - 1 && left(current) == 0) current++;
        refresh();
        Stats.toast("Build guide: step " + (current + 1) + " of " + steps.size());
    }

    public static void stop() {
        Shape s = shape;
        shape = null;
        steps = new ArrayList<>();
        stepOf = none();
        cutting = null;
        if (s != null) ShapeManager.markMeshesDirty(s);
        Sounds.toggle(false);
        Stats.toast("Build guide off");
    }

    public static void step(int d) {
        if (shape == null) { start(ShapeManager.selected()); return; }
        if (steps.isEmpty()) return;      // still being worked out
        int n = Math.max(0, Math.min(steps.size() - 1, current + d));
        if (n == current) { Stats.toast(d > 0 ? "That was the last step" : "This is the first step"); return; }
        current = n;
        refresh();
        Sounds.step(d > 0);
        Stats.toast("Step " + (current + 1) + " of " + steps.size());
    }

    private static void refresh() {
        if (shape != null) ShapeManager.markMeshesDirty(shape);
    }

    /** Key for the meshes: changes when the shown step changes. */
    public static String key() { return shape == null ? "-" : shape.name + "#" + current + "/" + steps.size(); }

    /**
     * How a block of the guided shape is drawn: 1 normal (current step), 2 faded (next step, or a missing block of an
     * earlier step), 0 hidden.
     */
    public static int cls(int x, int y, int z) {
        int st = stepOf.get(pk(x, y, z));
        if (st < 0) return 0;
        if (st == current) return 1;
        if (st == current + 1 || st < current) return 2;
        return 0;
    }

    /** Missing blocks of a step. */
    public static int left(int step) {
        if (shape == null || step < 0 || step >= steps.size()) return 0;
        int n = 0;
        for (long k : steps.get(step)) {
            int x = ux(k), y = uy(k), z = uz(k);
            Section sec = shape.rt.at(x, y, z);
            if (sec != null && !sec.isPlaced(Section.index(x & 15, y & 15, z & 15))) n++;
        }
        return n;
    }

    public static int size(int step) { return step < 0 || step >= steps.size() ? 0 : steps.get(step).length; }

    /** Lowest layer of a step. */
    public static int layerOf(int step) {
        if (step < 0 || step >= steps.size() || steps.get(step).length == 0) return 0;
        int lo = Integer.MAX_VALUE;
        for (long k : steps.get(step)) lo = Math.min(lo, uy(k));
        return lo;
    }

    public static void tick(MinecraftClient mc) {
        if (shape == null) return;
        if (!ShapeManager.shapes.contains(shape)) { stop(); return; }
        if (shape.rt.generating) return;
        boolean first = steps.isEmpty();
        if (cutting != null && cutting.isDone()) {
            Steps s = cutting.getNow(null);
            cutting = null;
            take(s);
            if (first) begin(); else refresh();
        } else if (cutting == null && (builtFor == null || !java.util.Objects.equals(shape.rt.voxKey, builtFor))) {
            rebuildSteps();
            if (cutting == null) { if (first) begin(); else refresh(); }
        }
        if (++ticks % 5 != 0 || steps.isEmpty()) return;
        if (left(current) == 0) {
            doneStep = current;
            doneAt = System.currentTimeMillis();
            if (current >= steps.size() - 1) {
                if (left(current) == 0 && allDone()) {
                    Sounds.shapeDone();
                    Stats.toast(shape.name + ": all " + steps.size() + " steps done!");
                    Shape s = shape;
                    stop();
                    Celebrate.shapeDone(s.name);
                }
                return;
            }
            current++;
            while (current < steps.size() - 1 && left(current) == 0) current++;
            refresh();
            Sounds.layerDone();
            Celebrate.stepDone(doneStep + 1, steps.size());
        }
    }

    private static boolean allDone() {
        for (int i = 0; i < steps.size(); i++) if (left(i) > 0) return false;
        return true;
    }

    // ------------------------------------------------------------------ cutting the shape into steps
    private static Long2IntOpenHashMap none() {
        Long2IntOpenHashMap m = new Long2IntOpenHashMap();
        m.defaultReturnValue(-1);
        return m;
    }

    /** The finished steps and the step of every position. */
    private record Steps(List<long[]> list, Long2IntOpenHashMap of) {}

    private static void take(Steps s) {
        steps = s.list;
        stepOf = s.of;
        if (current >= steps.size()) current = Math.max(0, steps.size() - 1);
    }

    /** Small shapes at once, big ones on another thread ({@link #cutting}). */
    private static void rebuildSteps() {
        Shape s = shape;
        builtFor = s.rt.voxKey;
        int size = Math.max(8, Math.min(512, Settings.guideSize));
        // blocks per layer
        TreeMap<Integer, LongArrayList> layers = new TreeMap<>();
        for (Section sec : s.rt.sections.values()) {
            int bx = sec.sx << 4, by = sec.sy << 4, bz = sec.sz << 4;
            for (int wi = 0; wi < 64; wi++) {
                long bits = sec.member[wi];
                while (bits != 0) {
                    int b = Long.numberOfTrailingZeros(bits);
                    bits &= bits - 1;
                    int i = (wi << 6) | b;
                    if (sec.isRem(i)) continue;
                    int y = by + (i >> 8);
                    layers.computeIfAbsent(y, k -> new LongArrayList()).add(pk(bx + (i & 15), y, bz + ((i >> 4) & 15)));
                }
            }
        }
        int x = s.x, z = s.z;
        if (s.rt.total <= AT_ONCE) take(cut(layers, size, x, z));
        else cutting = CompletableFuture.supplyAsync(() -> cut(layers, size, x, z));
    }

    private static Steps cut(TreeMap<Integer, LongArrayList> layers, int size, int lastX, int lastZ) {
        Steps out = new Steps(new ArrayList<>(), none());
        LongArrayList pending = new LongArrayList();   // a small step that is still filling up (small layers are joined)
        for (LongArrayList layer : layers.values()) {
            Rest rest = new Rest(layer);
            while (rest.left > 0) {
                // start next to where the last step ended: no running around
                rest.grow(rest.nearest(lastX, lastZ), size - pending.size(), pending);
                long lk = pending.getLong(pending.size() - 1);
                lastX = ux(lk); lastZ = uz(lk);
                if (pending.size() >= size * 0.75) flush(pending, out);
            }
            // a big layer ends its step; a small one may join the next layer
            if (pending.size() >= size / 2) flush(pending, out);
        }
        if (!pending.isEmpty()) flush(pending, out);
        return out;
    }

    /** The blocks of one layer that belong to no step yet, sorted into fields of 16 x 16 so the nearest is found quickly. */
    private static final class Rest {
        final LongArrayList all;
        final boolean[] gone;
        int left;
        final Long2IntOpenHashMap at;
        final Long2ObjectOpenHashMap<IntArrayList> fields = new Long2ObjectOpenHashMap<>();

        Rest(LongArrayList layer) {
            all = layer;
            left = layer.size();
            gone = new boolean[left];
            at = new Long2IntOpenHashMap(left);
            at.defaultReturnValue(-1);
            for (int i = 0; i < left; i++) {
                int x = ux(layer.getLong(i)), z = uz(layer.getLong(i));
                at.put(xz(x, z), i);
                fields.computeIfAbsent(xz(x >> 4, z >> 4), k -> new IntArrayList()).add(i);
            }
        }

        static long xz(int x, int z) { return ((long) x << 32) | (z & 0xFFFFFFFFL); }

        private long best;
        private int found;

        int nearest(int x, int z) {
            best = Long.MAX_VALUE;
            found = -1;
            int fx = x >> 4, fz = z >> 4;
            for (int r = 0; r < 3; r++) {
                for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++)
                    if (Math.max(Math.abs(dx), Math.abs(dz)) == r) look(xz(fx + dx, fz + dz), x, z);
                if (best <= (long) (r * 16) * (r * 16)) return found;      // everything further out is further away
            }
            for (long k : fields.keySet().toLongArray()) {
                long x0 = (k >> 32) << 4, z0 = (long) (int) k << 4;
                long dx = Math.max(0, Math.max(x0 - x, x - x0 - 15)), dz = Math.max(0, Math.max(z0 - z, z - z0 - 15));
                if (dx * dx + dz * dz < best) look(k, x, z);
            }
            return found;
        }

        private void look(long field, int x, int z) {
            IntArrayList l = fields.get(field);
            if (l == null) return;
            for (int j = l.size() - 1; j >= 0; j--) {
                int i = l.getInt(j);
                if (gone[i]) { l.set(j, l.getInt(l.size() - 1)); l.removeInt(l.size() - 1); continue; }
                long dx = ux(all.getLong(i)) - x, dz = uz(all.getLong(i)) - z, d = dx * dx + dz * dz;
                if (d < best) { best = d; found = i; }
            }
            if (l.isEmpty()) fields.remove(field);
        }

        /** Adds a connected group (8 neighbours in the layer) from the seed, up to {@code max} blocks, nearest first. */
        void grow(int seed, int max, LongArrayList out) {
            IntArrayList q = new IntArrayList();
            q.add(seed);
            gone[seed] = true;
            int head = 0;
            for (int n = 0; head < q.size() && n < max; n++) {
                long k = all.getLong(q.getInt(head++));
                out.add(k);
                left--;
                int x = ux(k), z = uz(k);
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                    int i = at.get(xz(x + dx, z + dz));
                    if (i < 0 || gone[i]) continue;
                    gone[i] = true;
                    q.add(i);
                }
            }
            // blocks taken from the queue but not used go back
            for (; head < q.size(); head++) {
                gone[q.getInt(head)] = false;      // still in its field: those are only tidied up by nearest()
            }
        }
    }

    private static void flush(LongArrayList pending, Steps out) {
        if (pending.isEmpty()) return;
        long[] a = pending.toLongArray();
        for (long k : a) out.of.put(k, out.list.size());
        out.list.add(a);
        pending.clear();
    }
}
