package dev.poxshapes.shape;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** One placed shape: type, origin, parameters and look. Runtime data lives in {@link #rt}. */
public final class Shape implements ShapeType.P {
    public String name;
    public ShapeType type;
    public String dim = "minecraft:overworld";
    public int x, y, z;
    public boolean visible = true;
    public int color = 0x3B82F6;
    public float alpha = 0.45f;
    /** Quarter turns clockwise (seen from above) and mirroring, applied to the generated blocks. */
    public int turn;
    public boolean mirrorX, mirrorZ;
    /** Locked shapes can't be edited, moved or deleted by accident. */
    public boolean locked;
    /** Repeat the shape: number of copies and the step between them (blocks). */
    public int rep = 1, repX = 8, repY = 0, repZ = 0;
    /** Demolition: the guide shows blocks that have to be removed (done = empty). */
    public boolean demolish;
    /** Only its own places are judged: what stands beside them belongs to the building and is never marked red. */
    public boolean alone;
    /** Paths, walls, rivers ...: the line this blueprint was made from (see dev.poxshapes.route.Route), empty for all others. */
    public String route = "";
    /** Optional group name, e.g. "Castle". */
    public String group = "";
    /** Text for the Text shape. */
    public String text = "HELLO";
    /** Optional note, shown in the HUD (e.g. "deepslate tiles"). */
    public String note = "";
    /** Blueprint name for the Blueprint shape. */
    public String blueprint = "";
    /** The block of a shape in one colour (only in a window of another mod, see dev.poxshapes.Space), empty for none. */
    public String block = "";
    /** Floor plan of the "Roof for a floor plan" shape: cells "x,z;x,z;..." relative to the origin (empty = rectangle). */
    public String foot = "";
    /** Cut-out, foundation, weathering, facade details, block mixes. */
    public final ShapeMods mods = new ShapeMods();
    /** Every value ever set; keeps values when switching between types that share a key. */
    public final Map<String, Double> values = new LinkedHashMap<>();
    /**
     * Guide blocks taken out of this shape (offsets from the origin, packed with {@link BlueprintModel#pack}).
     * These positions must stay empty: a block there shows as wrong.
     */
    public final java.util.Set<Long> removed = new java.util.HashSet<>();
    /** Which way the shape stood ({@link #facing}) when {@link #removed} was noted; turning the shape turns them along. */
    public int removedAt;

    /** Quarter turns and mirroring as one number. */
    public int facing() { return (turn & 3) | (mirrorX ? 4 : 0) | (mirrorZ ? 8 : 0); }

    /** Only this part is built for now (null = everything), noted the way the shape was made; see {@code dev.poxshapes.Part}. */
    public int[] part;

    /** Material swaps for this placed shape: block id -> block id (e.g. birch_planks -> cherry_planks). */
    public final Map<String, String> swaps = new LinkedHashMap<>();

    /** Building progress: time spent building it, blocks placed by you, and placed blocks per day (epoch day). */
    public long buildMs;
    public int placedMine;
    public final java.util.TreeMap<Integer, Integer> days = new java.util.TreeMap<>();
    public transient long lastPlaceMs;

    public final transient ShapeRuntime rt = new ShapeRuntime();

    public Shape(ShapeType type, String name) {
        this.type = type;
        this.name = name;
    }

    @Override
    public double get(String key) {
        ParamSpec s = type.param(key);
        if (s == null) return 0;
        Double v = values.get(key);
        return v == null ? s.def : s.clamp(v);
    }

    public void set(String key, double v) {
        ParamSpec s = type.param(key);
        values.put(key, s == null ? v : s.clamp(v));
    }

    public void resetParams() {
        for (ParamSpec s : type.params) values.remove(s.key);
    }

    /** Snapshot of the current parameters, safe to hand to a worker thread. */
    public ShapeType.P snapshot() {
        Map<String, Double> m = new HashMap<>();
        for (ParamSpec s : type.params) m.put(s.key, get(s.key));
        return k -> { Double d = m.get(k); return d == null ? 0 : d; };
    }

    /** Key identifying the generated geometry (independent of the origin). */
    public String geometryKey() {
        StringBuilder b = new StringBuilder(type.id);
        for (ParamSpec s : type.params) b.append('|').append(s.key).append('=').append(get(s.key));
        if (type.id.equals("text")) b.append("|txt=").append(text);
        if (type.id.equals("footroof") && !foot.isEmpty()) b.append("|foot=").append(foot.hashCode()).append('/').append(foot.length());
        b.append(mods.key());
        if (type.id.equals("blueprint")) b.append("|bp=").append(blueprint).append('@').append(Blueprint.version(blueprint));
        if (!swaps.isEmpty()) b.append("|sw=").append(swaps);
        if (part != null) b.append("|part=").append(java.util.Arrays.toString(part));
        if (demolish) b.append("|dem");
        if (alone) b.append("|alone");
        if (rep > 1) b.append("|rep=").append(rep).append(',').append(repX).append(',').append(repY).append(',').append(repZ);
        b.append("|t=").append(turn & 3).append(mirrorX ? "|mx" : "").append(mirrorZ ? "|mz" : "");
        return b.toString();
    }

    public Shape copy() {
        Shape c = new Shape(type, name);
        c.dim = dim; c.x = x; c.y = y; c.z = z;
        c.visible = visible; c.color = color; c.alpha = alpha;
        c.values.putAll(values);
        c.turn = turn; c.mirrorX = mirrorX; c.mirrorZ = mirrorZ;
        c.group = group;
        c.text = text;
        c.note = note;
        c.blueprint = blueprint;
        c.foot = foot;
        c.block = block;
        c.mods.copyFrom(mods);
        c.removed.addAll(removed);
        c.removedAt = removedAt;
        c.part = part == null ? null : part.clone();
        c.swaps.putAll(swaps);
        c.demolish = demolish;
        c.alone = alone;
        c.route = route;
        c.rep = rep; c.repX = repX; c.repY = repY; c.repZ = repZ;
        c.buildMs = buildMs; c.placedMine = placedMine; c.days.putAll(days);
        return c;
    }
}
