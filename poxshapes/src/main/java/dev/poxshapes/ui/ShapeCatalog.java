package dev.poxshapes.ui;

import dev.poxshapes.shape.ParamSpec;
import dev.poxshapes.shape.ShapeType;
import dev.poxshapes.shape.Voxels;

import java.util.*;

/** Shape types grouped by category for pickers, plus remembered parameter values for the editors' shape tool. */
final class ShapeCatalog {
    private ShapeCatalog() {}

    /** Names with category headers; {@link #map} gives the ShapeType for a row (null for headers). */
    static String[] names;
    static ShapeType[] map;

    static void build() {
        if (names != null) return;
        List<String> n = new ArrayList<>();
        List<ShapeType> m = new ArrayList<>();
        String cat = null;
        for (ShapeType t : ShapeType.ALL) {
            if (t.id.equals("blueprint")) continue;
            if (!t.category.equals(cat)) {
                cat = t.category;
                n.add(Widgets.Dropdown.HEADER + cat);
                m.add(null);
            }
            n.add(t.name);
            m.add(t);
        }
        names = n.toArray(new String[0]);
        map = m.toArray(new ShapeType[0]);
    }

    static int indexOf(ShapeType t) {
        build();
        for (int i = 0; i < map.length; i++) if (map[i] == t) return i;
        return 1;
    }

    // ------------------------------------------------------------------ parameters
    private static final Map<String, Map<String, Double>> VALUES = new HashMap<>();

    static double get(ShapeType t, String key) {
        ParamSpec s = t.param(key);
        if (s == null) return 0;
        Double v = VALUES.getOrDefault(t.id, Map.of()).get(key);
        return v == null ? s.def : s.clamp(v);
    }

    static void set(ShapeType t, String key, double v) {
        ParamSpec s = t.param(key);
        VALUES.computeIfAbsent(t.id, k -> new HashMap<>()).put(key, s == null ? v : s.clamp(v));
    }

    static void reset(ShapeType t) { VALUES.remove(t.id); }

    static ShapeType.P params(ShapeType t) {
        Map<String, Double> m = new HashMap<>();
        for (ParamSpec s : t.params) m.put(s.key, get(t, s.key));
        return k -> m.getOrDefault(k, 0.0);
    }

    static String key(ShapeType t, int turn, String text) {
        StringBuilder b = new StringBuilder(t.id).append('|').append(turn).append('|').append(text);
        for (ParamSpec s : t.params) b.append('|').append(get(t, s.key));
        return b.toString();
    }

    /** Generates the shape with the remembered parameters (turned by quarter turns). */
    static Voxels generate(ShapeType t, int turn, String text) {
        ShapeType.TEXT.set(text == null || text.isEmpty() ? "HELLO" : text);
        Voxels v = ShapeType.generate(t, params(t), () -> false);
        return v.transformed(turn & 3, false, false);
    }

    /** Also show the properties that are rarely needed ({@link ParamSpec#rare}). */
    static boolean more;

    /** The properties to show: the rare ones at the end, or not at all. */
    static List<ParamSpec> inOrder(ShapeType t) {
        List<ParamSpec> l = new ArrayList<>();
        for (ParamSpec s : t.params) if (!s.rare()) l.add(s);
        if (more) for (ParamSpec s : t.params) if (s.rare()) l.add(s);
        return l;
    }

    /** Adds parameter widgets for a type to a panel. */
    static void paramWidgets(Panel p, ShapeType t, Runnable changed) {
        for (ParamSpec s : inOrder(t)) {
            Widgets.W w;
            switch (s.kind) {
                case BOOL -> w = new Widgets.Toggle(s.label, () -> get(t, s.key) >= 0.5, v -> { set(t, s.key, v ? 1 : 0); changed.run(); });
                case ENUM -> w = new Widgets.Dropdown(s.label, () -> s.options, () -> (int) get(t, s.key), i -> { set(t, s.key, i); changed.run(); });
                default -> w = new Widgets.Num(s.label, () -> get(t, s.key), v -> { set(t, s.key, v); changed.run(); }, s.step, s.kind == ParamSpec.Kind.INT);
            }
            w.tip(s.hint);
            p.add(w, s.kind == ParamSpec.Kind.BOOL ? 16 : 18);
        }
    }
}
