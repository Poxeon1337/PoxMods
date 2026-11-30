package dev.poxshapes;

import dev.poxshapes.shape.Section;
import dev.poxshapes.shape.Shape;
import net.minecraft.client.MinecraftClient;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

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
    private static final HashMap<Long, Integer> stepOf = new HashMap<>();
    public static int current;
    private static String builtFor;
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
        if (s.demolish || s.mods.cut) { Stats.toast("The build guide is for building, not for clearing"); return; }
        shape = s;
        builtFor = null;
        current = 0;
        rebuildSteps();
        // start with the first step that still has missing blocks
        while (current < steps.size() - 1 && left(current) == 0) current++;
        refresh();
        Sounds.toggle(true);
        Stats.toast("Build guide: step " + (current + 1) + " of " + steps.size());
    }

    public static void stop() {
        Shape s = shape;
        shape = null;
        steps = new ArrayList<>();
        stepOf.clear();
        if (s != null) ShapeManager.markMeshesDirty(s);
        Sounds.toggle(false);
        Stats.toast("Build guide off");
    }

    public static void step(int d) {
        if (shape == null) { start(ShapeManager.selected()); return; }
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
        Integer st = stepOf.get(pk(x, y, z));
        if (st == null) return 0;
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
        if (!java.util.Objects.equals(shape.rt.voxKey, builtFor)) { rebuildSteps(); refresh(); }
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
    private static void rebuildSteps() {
        Shape s = shape;
        builtFor = s.rt.voxKey;
        stepOf.clear();
        steps = new ArrayList<>();
        int size = Math.max(8, Math.min(512, Settings.guideSize));
        // blocks per layer
        TreeMap<Integer, List<long[]>> layers = new TreeMap<>();
        for (Section sec : s.rt.sections.values()) {
            int bx = sec.sx << 4, by = sec.sy << 4, bz = sec.sz << 4;
            for (int wi = 0; wi < 64; wi++) {
                long bits = sec.member[wi];
                while (bits != 0) {
                    int b = Long.numberOfTrailingZeros(bits);
                    bits &= bits - 1;
                    int i = (wi << 6) | b;
                    if (sec.isRem(i)) continue;
                    int x = bx + (i & 15), y = by + (i >> 8), z = bz + ((i >> 4) & 15);
                    layers.computeIfAbsent(y, k -> new ArrayList<>()).add(new long[]{x, y, z});
                }
            }
        }
        List<Long> pending = new ArrayList<>();   // a small step that is still filling up (small layers are joined)
        double[] last = {s.x, s.z};
        for (Map.Entry<Integer, List<long[]>> e : layers.entrySet()) {
            List<long[]> layer = e.getValue();
            HashMap<Long, long[]> rest = new HashMap<>();
            for (long[] p : layer) rest.put(pk((int) p[0], (int) p[1], (int) p[2]), p);
            while (!rest.isEmpty()) {
                // start next to where the last step ended: no running around
                long[] seed = null;
                double best = Double.MAX_VALUE;
                for (long[] p : rest.values()) {
                    double d = (p[0] - last[0]) * (p[0] - last[0]) + (p[2] - last[1]) * (p[2] - last[1]);
                    if (d < best) { best = d; seed = p; }
                }
                int want = size - pending.size();
                List<Long> got = grow(rest, seed, want);
                pending.addAll(got);
                long lk = got.get(got.size() - 1);
                last[0] = ux(lk); last[1] = uz(lk);
                if (pending.size() >= size * 0.75) flush(pending);
            }
            // a big layer ends its step; a small one may join the next layer
            if (pending.size() >= size / 2) flush(pending);
        }
        if (!pending.isEmpty()) flush(pending);
        if (current >= steps.size()) current = Math.max(0, steps.size() - 1);
    }

    /** Grows a connected group (8 neighbours in the layer) from the seed, up to {@code max} blocks, nearest first. */
    private static List<Long> grow(HashMap<Long, long[]> rest, long[] seed, int max) {
        List<Long> out = new ArrayList<>();
        ArrayDeque<long[]> q = new ArrayDeque<>();
        q.add(seed);
        rest.remove(pk((int) seed[0], (int) seed[1], (int) seed[2]));
        while (!q.isEmpty() && out.size() < max) {
            long[] p = q.poll();
            out.add(pk((int) p[0], (int) p[1], (int) p[2]));
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                long k = pk((int) p[0] + dx, (int) p[1], (int) p[2] + dz);
                long[] n = rest.remove(k);
                if (n != null) q.add(n);
            }
        }
        // blocks taken from the queue but not used go back
        for (long[] p : q) rest.put(pk((int) p[0], (int) p[1], (int) p[2]), p);
        return out;
    }

    private static void flush(List<Long> pending) {
        if (pending.isEmpty()) return;
        long[] a = new long[pending.size()];
        for (int i = 0; i < a.length; i++) { a[i] = pending.get(i); stepOf.put(a[i], steps.size()); }
        steps.add(a);
        pending.clear();
    }
}
