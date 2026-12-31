package dev.poxshapes;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.poxshapes.shape.Blueprint;
import dev.poxshapes.shape.Shape;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Undo / redo for all shape edits. Every change is snapshotted after a short pause (so a slider drag is one step),
 * which covers every way of editing without hooking each control. The blocks of the live editor lie in a blueprint of
 * their own and are part of each step.
 */
public final class History {
    private History() {}

    private static final int MAX = 60;

    /** The shapes as text, and the live blocks at that moment (blueprints are never changed, only replaced). */
    private record State(String shapes, Map<String, Blueprint> live) {
        @Override public boolean equals(Object o) {
            if (!(o instanceof State s) || !shapes.equals(s.shapes) || live.size() != s.live.size()) return false;
            for (Map.Entry<String, Blueprint> e : live.entrySet()) if (s.live.get(e.getKey()) != e.getValue()) return false;
            return true;
        }
        @Override public int hashCode() { return shapes.hashCode(); }
    }

    private static final Deque<State> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private static State committed;
    private static long pendingSince;

    private static State snapshot() {
        JsonObject o = Storage.shapesToJson(ShapeManager.shapes, ShapeManager.selected);
        // building goes on in between: what was placed is no step, and is not taken back
        o.remove("selected");
        for (var e : o.getAsJsonArray("shapes")) for (String k : new String[]{"buildMs", "placedMine", "days"}) e.getAsJsonObject().remove(k);
        Map<String, Blueprint> live = new LinkedHashMap<>();
        for (Shape s : ShapeManager.shapes) if (LiveEdit.isLive(s)) {
            Blueprint b = Blueprint.get(s.blueprint);
            if (b != null) live.put(s.blueprint, b);
        }
        return new State(o.toString(), live);
    }

    public static void reset() {
        undo.clear();
        redo.clear();
        committed = snapshot();
        pendingSince = 0;
    }

    static void touch() { pendingSince = System.currentTimeMillis(); }

    static void tick() {
        if (pendingSince <= 0) return;
        long since = System.currentTimeMillis() - pendingSince;
        if (since > 450 && (since > 10_000 || !busy())) commit();
    }

    /** A shape is still being made (e.g. turned: the blocks taken out of it follow then). */
    private static boolean busy() {
        for (Shape s : ShapeManager.shapes) if (s.rt.generating && !s.removed.isEmpty()) return true;
        return false;
    }

    private static void commit() {
        pendingSince = 0;
        State now = snapshot();
        if (committed == null) { committed = now; return; }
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

    private static void apply(State state) {
        for (Map.Entry<String, Blueprint> e : state.live.entrySet()) {
            if (Blueprint.get(e.getKey()) == e.getValue()) continue;
            try {
                Blueprint.save(e.getValue());
            } catch (Exception x) {
                PoxShapes.LOG.warn("PoxShapes: could not save the live blocks: {}", x.toString());
            }
            ShapeManager.blueprintChanged(e.getKey());
        }
        List<Shape> list = new ArrayList<>();
        Storage.shapesFromJson(JsonParser.parseString(state.shapes).getAsJsonObject(), list);
        Shape chosen = ShapeManager.selected();
        // keep generated data of shapes that did not change, so undo is instant
        List<Shape> old = new ArrayList<>(ShapeManager.shapes);
        List<Shape> result = new ArrayList<>();
        int sel = -1, back = -1;
        for (Shape n : list) {
            Shape reuse = null, same = null;
            for (Shape o : old) {
                if (same == null && o.type == n.type && o.name.equals(n.name) && o.dim.equals(n.dim)) same = o;
                if (o.x == n.x && o.y == n.y && o.z == n.z && o.dim.equals(n.dim) && o.geometryKey().equals(n.geometryKey())
                        && o.values.equals(n.values) && o.name.equals(n.name) && o.group.equals(n.group)
                        && o.note.equals(n.note) && o.route.equals(n.route) && o.removedAt == n.removedAt && o.removed.equals(n.removed)) { reuse = o; break; }
            }
            if (reuse != null) {
                old.remove(reuse);
                reuse.visible = n.visible; reuse.color = n.color; reuse.alpha = n.alpha; reuse.locked = n.locked;
                ShapeManager.markMeshesDirty(reuse);
                result.add(reuse);
                if (reuse == chosen) sel = result.size() - 1;
            } else {
                if (same != null) {
                    n.buildMs = same.buildMs; n.placedMine = same.placedMine; n.lastPlaceMs = same.lastPlaceMs;
                    n.days.putAll(same.days);
                    if (same == chosen) sel = result.size();
                } else back = result.size();         // was deleted, or is new again
                result.add(n);
            }
        }
        for (Shape o : old) { o.rt.gen++; o.rt.closeMeshes(); }
        int before = ShapeManager.selected;
        ShapeManager.shapes.clear();
        ShapeManager.shapes.addAll(result);
        ShapeManager.selected = result.isEmpty() ? -1 : Math.max(0, Math.min(result.size() - 1, back >= 0 ? back : sel >= 0 ? sel : before));
        for (Shape s : result) if (s.rt.sections.isEmpty() && !s.rt.generating) ShapeManager.rebuild(s);
        dev.poxshapes.ui.LiveEditorScreen.forgetUndo();      // its steps hold on to the shapes from before
        ShapeManager.markDirtyNoHistory();
    }
}
