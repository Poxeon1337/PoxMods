package dev.poxshapes;

import dev.poxshapes.shape.*;

import java.util.*;

/**
 * Edits made in the live editor. Single blocks you add and "keep empty" marks live in a hidden blueprint
 * ("~live-...") shown by one shape per world and dimension. Guide blocks taken out of other shapes are stored
 * in that shape's {@link Shape#removed} set. Both kinds of "keep empty" spots show red when a block is there.
 */
public final class LiveEdit {
    private LiveEdit() {}

    public static final String PREFIX = "~live-";
    public static final String AIR = "minecraft:air";
    /** How far the live blocks of a world can lie apart (what {@link BlueprintModel#pack} holds). */
    private static final int REACH = 1_000_000;

    private static BlueprintModel model;
    private static String modelName;
    private static int modelVersion = -1;

    /** The live shape of the current world / dimension, or null. */
    public static Shape liveShape() {
        String dim = ShapeManager.currentDim();
        for (Shape s : ShapeManager.shapes)
            if (s.type.id.equals("blueprint") && s.blueprint.startsWith(PREFIX) && s.dim.equals(dim)) return s;
        return null;
    }

    public static boolean isLive(Shape s) { return s != null && s.type.id.equals("blueprint") && s.blueprint.startsWith(PREFIX); }

    private static Shape ensureLive(int x, int y, int z) {
        Shape s = liveShape();
        if (s != null) return s;
        String key = (ShapeManager.worldKey == null ? "world" : ShapeManager.worldKey) + "-" + ShapeManager.currentDim();
        String name = PREFIX + key.replaceAll("[^A-Za-z0-9._-]", "_") + "-" + Long.toString(System.currentTimeMillis() % 1_000_000L, 36);
        s = new Shape(ShapeType.byId("blueprint"), "Live edits");
        s.blueprint = name;
        s.color = 0x9CA3AF;
        s.alpha = 0.55f;
        s.dim = ShapeManager.currentDim();
        s.x = x; s.y = y; s.z = z;
        try { Blueprint.save(new BlueprintModel(name).toBlueprint(name)); } catch (Exception ignored) {}
        ShapeManager.shapes.add(s);
        ShapeManager.rebuild(s);
        ShapeManager.markDirty();
        return s;
    }

    private static BlueprintModel model(Shape live) {
        if (model == null || !live.blueprint.equals(modelName) || modelVersion != Blueprint.version(live.blueprint)) {
            Blueprint b = Blueprint.get(live.blueprint);
            model = b == null ? new BlueprintModel(live.blueprint) : BlueprintModel.of(b);
            modelName = live.blueprint;
            modelVersion = Blueprint.version(live.blueprint);      // else the next edit of the same batch would start from the file again
        }
        return model;
    }

    // ------------------------------------------------------------------ batches
    private static int batch;
    private static Shape batchLive;
    private static BlueprintModel batchModel;
    /** Shapes that lost or got back blocks during the batch: built again once at its end, not for every block. */
    private static final Set<Shape> batchShapes = new LinkedHashSet<>();

    private static void changed(Shape s) {
        if (batch > 0) batchShapes.add(s); else ShapeManager.changed(s, true);
    }

    /** Many edits in a row (fill, brush, painting): the live blueprint is saved once at {@link #end()}. */
    public static void begin() { batch++; }

    public static void end() {
        if (batch <= 0 || --batch > 0) return;
        if (batchLive != null) {
            Shape l = batchLive;
            BlueprintModel m = batchModel;
            batchLive = null;
            batchModel = null;
            saveLive(l, m);
        }
        List<Shape> l = new ArrayList<>(batchShapes);
        batchShapes.clear();
        for (Shape s : l) if (ShapeManager.shapes.contains(s)) ShapeManager.changed(s, true);
    }

    /** In the middle of a batch (a held button): shows what is done so far. */
    public static void show() {
        if (batch <= 0) return;
        int b = batch;
        batch = 1;
        end();
        batch = b;
    }

    /** Runs the edits as one batch and returns one undo action for all of them. */
    public static Runnable batch(java.util.function.Consumer<List<Runnable>> edits) {
        List<Runnable> undo = new ArrayList<>();
        begin();
        try { edits.accept(undo); } finally { end(); }
        return () -> {
            begin();
            try { for (int i = undo.size() - 1; i >= 0; i--) undo.get(i).run(); } finally { end(); }
        };
    }

    private static void saveLive(Shape live, BlueprintModel m) {
        if (batch > 0) { batchLive = live; batchModel = m; return; }
        try {
            Blueprint.save(m.toBlueprint(live.blueprint));
            modelVersion = Blueprint.version(live.blueprint);
            ShapeManager.blueprintChanged(live.blueprint);
            ShapeManager.markDirty();        // a step to undo in the menu
        } catch (Exception e) {
            Stats.toast("Could not save the live edits");
        }
    }

    /** Palette index of a state in the live blueprint ({@code -1} = none). */
    public static int liveAt(int x, int y, int z) {
        Shape live = liveShape();
        if (live == null) return -1;
        BlueprintModel m = model(live);
        return m.get(x - live.x, y - live.y, z - live.z);
    }

    /** The state the live edits want at a place ({@link #AIR} = keep empty), null when they say nothing about it. */
    public static String stateAt(int x, int y, int z) {
        Shape live = liveShape();
        if (live == null) return null;
        BlueprintModel m = model(live);
        int i = m.get(x - live.x, y - live.y, z - live.z);
        return i < 0 ? null : m.palette.get(i);
    }

    // ------------------------------------------------------------------ edits (each returns an undo action)
    /** Puts a guide block of the given state at a world position. */
    public static Runnable add(int x, int y, int z, String state) {
        Shape live = ensureLive(x, y, z);
        BlueprintModel m = model(live);
        int rx = x - live.x, ry = y - live.y, rz = z - live.z;
        if (Math.abs((long) rx) > REACH || Math.abs((long) rz) > REACH) { Stats.toast("Too far away from your other live blocks"); return () -> {}; }
        int before = m.get(rx, ry, rz);
        String beforeState = before >= 0 ? m.palette.get(before) : null;
        // the spot may have been taken out of a shape: put that back
        List<Shape> restored = unremove(x, y, z);
        m.set(rx, ry, rz, m.paletteIndex(state, ShapeManager.colorOf(state)));
        saveLive(live, m);
        return () -> {
            Shape l = liveShape();
            if (l == null) return;
            BlueprintModel mm = model(l);
            if (beforeState == null) mm.set(x - l.x, y - l.y, z - l.z, -1);
            else mm.set(x - l.x, y - l.y, z - l.z, mm.paletteIndex(beforeState, 0));
            saveLive(l, mm);
            for (Shape s : restored) remove(s, x, y, z);
        };
    }

    /**
     * Takes a spot out of the guides: removes a live block, or takes the block out of every shape that has it there.
     * If nothing was there (e.g. a real block you don't want), the spot is marked "keep empty".
     */
    public static Runnable erase(int x, int y, int z) {
        List<Runnable> undo = new ArrayList<>();
        Shape live = liveShape();
        boolean done = false;
        if (live != null) {
            BlueprintModel m = model(live);
            int rx = x - live.x, ry = y - live.y, rz = z - live.z;
            int before = m.get(rx, ry, rz);
            if (before >= 0) {
                String st = m.palette.get(before);
                m.set(rx, ry, rz, -1);
                saveLive(live, m);
                undo.add(() -> add(x, y, z, st));
                done = true;
            }
        }
        for (Shape s : new ArrayList<>(ShapeManager.shapes)) {
            if (isLive(s) || !ShapeManager.inThisDim(s) || s.locked) continue;
            Section sec = s.rt.at(x, y, z);
            if (sec == null || !sec.has(Section.index(x & 15, y & 15, z & 15))) continue;
            remove(s, x, y, z);
            undo.add(() -> unremoveFrom(s, x, y, z));
            done = true;
        }
        if (!done) {
            Runnable u = add(x, y, z, AIR);    // nothing to take away: just keep it empty
            undo.add(u);
        }
        return () -> { for (int i = undo.size() - 1; i >= 0; i--) undo.get(i).run(); };
    }

    private static void remove(Shape s, int x, int y, int z) {
        if (s.removed.isEmpty()) s.removedAt = s.facing();
        s.removed.add(BlueprintModel.pack(x - s.x, y - s.y, z - s.z));
        changed(s);
    }

    private static void unremoveFrom(Shape s, int x, int y, int z) {
        if (s.removed.remove(BlueprintModel.pack(x - s.x, y - s.y, z - s.z))) changed(s);
    }

    private static List<Shape> unremove(int x, int y, int z) {
        List<Shape> l = new ArrayList<>();
        for (Shape s : ShapeManager.shapes) {
            if (ShapeManager.inThisDim(s) && s.removed.remove(BlueprintModel.pack(x - s.x, y - s.y, z - s.z))) { changed(s); l.add(s); }
        }
        return l;
    }

    /** Clears everything made in the live editor of this world (live blocks and removed spots). */
    public static void clearAll() {
        Shape live = liveShape();
        if (live != null) {
            ShapeManager.shapes.remove(live);
            live.rt.closeMeshes();
            Blueprint.delete(live.blueprint);
        }
        for (Shape s : ShapeManager.shapes) if (!s.removed.isEmpty() && ShapeManager.inThisDim(s)) { s.removed.clear(); ShapeManager.changed(s, true); }
        ShapeManager.markDirty();
        model = null;
    }

    /** Count of live blocks and keep-empty spots, for the panel. */
    public static int[] counts() {
        int add = 0, empty = 0;
        Shape live = liveShape();
        if (live != null) {
            BlueprintModel m = model(live);
            int[] c = m.counts();
            for (int i = 0; i < c.length; i++) if (m.palette.get(i).equals(AIR)) empty += c[i]; else add += c[i];
        }
        for (Shape s : ShapeManager.shapes) if (ShapeManager.inThisDim(s)) empty += s.removed.size();
        return new int[]{add, empty};
    }

}
