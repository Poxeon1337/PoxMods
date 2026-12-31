package dev.poxshapes;

import com.google.gson.JsonParser;
import dev.poxshapes.shape.Shape;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Undo / redo for all shape edits. Every change is snapshotted after a short pause (so a slider drag is one step),
 * which covers every way of editing without hooking each control.
 */
public final class History {
    private History() {}

    private static final int MAX = 60;
    private static final Deque<String> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private static String committed;
    private static long pendingSince;

    static String snapshot() {
        return Storage.shapesToJson(ShapeManager.shapes, ShapeManager.selected).toString();
    }

    public static void reset() {
        undo.clear();
        redo.clear();
        committed = snapshot();
        pendingSince = 0;
    }

    static void touch() { pendingSince = System.currentTimeMillis(); }

    static void tick() {
        if (pendingSince > 0 && System.currentTimeMillis() - pendingSince > 450) commit();
    }

    private static void commit() {
        pendingSince = 0;
        if (committed == null) { committed = snapshot(); return; }
        String now = snapshot();
        if (now.equals(committed)) return;
        undo.push(committed);
        while (undo.size() > MAX) undo.removeLast();
        redo.clear();
        committed = now;
    }

    public static boolean canUndo() { return !undo.isEmpty() || (pendingSince > 0 && !snapshot().equals(committed)); }
    public static boolean canRedo() { return !redo.isEmpty(); }

    public static void undo() {
        if (pendingSince > 0) commit();
        if (undo.isEmpty()) { Stats.toast("Nothing to undo"); return; }
        redo.push(committed);
        committed = undo.pop();
        apply(committed);
        Stats.toast("Undo");
    }

    public static void redo() {
        if (pendingSince > 0) commit();
        if (redo.isEmpty()) { Stats.toast("Nothing to redo"); return; }
        undo.push(committed);
        committed = redo.pop();
        apply(committed);
        Stats.toast("Redo");
    }

    private static void apply(String state) {
        List<Shape> list = new ArrayList<>();
        int sel = Storage.shapesFromJson(JsonParser.parseString(state).getAsJsonObject(), list);
        // keep generated data of shapes that did not change, so undo is instant
        List<Shape> old = new ArrayList<>(ShapeManager.shapes);
        List<Shape> result = new ArrayList<>();
        for (Shape n : list) {
            Shape reuse = null;
            for (Shape o : old) {
                if (o.x == n.x && o.y == n.y && o.z == n.z && o.dim.equals(n.dim) && o.geometryKey().equals(n.geometryKey())
                        && o.values.equals(n.values) && o.name.equals(n.name) && o.group.equals(n.group)
                        && o.note.equals(n.note) && o.route.equals(n.route)) { reuse = o; break; }
            }
            if (reuse != null) {
                old.remove(reuse);
                reuse.visible = n.visible; reuse.color = n.color; reuse.alpha = n.alpha; reuse.locked = n.locked;
                ShapeManager.markMeshesDirty(reuse);
                result.add(reuse);
            } else result.add(n);
        }
        for (Shape o : old) { o.rt.gen++; o.rt.closeMeshes(); }
        ShapeManager.shapes.clear();
        ShapeManager.shapes.addAll(result);
        ShapeManager.selected = result.isEmpty() ? -1 : Math.max(0, Math.min(result.size() - 1, sel));
        for (Shape s : result) if (s.rt.sections.isEmpty() && !s.rt.generating) ShapeManager.rebuild(s);
        ShapeManager.markDirtyNoHistory();
    }
}
