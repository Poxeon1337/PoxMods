package dev.poxshapes;

import dev.poxshapes.render.BlockStates;
import net.minecraft.block.BlockState;

import java.util.*;

/**
 * How a block has to be placed so it ends up turned the right way (facing, axis, half ...): a short hint for the
 * HUD, the direction to look in, and which neighbour to click. Works on the state text,
 * so it needs no knowledge of the block classes.
 */
public final class PlaceHint {
    private PlaceHint() {}

    /** Directions in Minecraft order: down, up, north, south, west, east. */
    public static final String[] DIRS = {"down", "up", "north", "south", "west", "east"};
    public static final int[][] OFF = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    public static int dir(String name) { return name == null ? -1 : Arrays.asList(DIRS).indexOf(name); }
    public static int opposite(int d) { return d < 0 ? -1 : d ^ 1; }

    /** Properties that decide how a block is turned (others like "waterlogged" or "powered" don't matter). */
    private static final Set<String> TURN = Set.of("facing", "axis", "half", "type", "rotation", "hinge", "face", "attachment", "orientation");

    private static final Map<BlockState, Map<String, String>> PROPS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Properties of a state as text (cached: states are shared objects). */
    public static Map<String, String> props(BlockState st) {
        if (st == null) return Map.of();
        Map<String, String> c = PROPS.get(st);
        if (c != null) return c;
        c = parseProps(st);
        if (PROPS.size() < 20000) PROPS.put(st, c);
        return c;
    }

    private static Map<String, String> parseProps(BlockState st) {
        Map<String, String> m = new LinkedHashMap<>();
        String t = BlockStates.toText(st);
        int br = t.indexOf('[');
        if (br < 0 || !t.endsWith("]")) return m;
        for (String kv : t.substring(br + 1, t.length() - 1).split(",")) {
            int eq = kv.indexOf('=');
            if (eq > 0) m.put(kv.substring(0, eq), kv.substring(eq + 1));
        }
        return m;
    }

    public static String id(BlockState st) {
        String t = BlockStates.toText(st);
        int br = t.indexOf('[');
        String id = br < 0 ? t : t.substring(0, br);
        return id.startsWith("minecraft:") ? id.substring(10) : id;
    }

    /** True when the placed block is the right block but turned differently than the blueprint wants. */
    public static boolean differs(BlockState want, BlockState have) {
        if (want == null || have == null || want == have) return false;
        Map<String, String> w = props(want), h = props(have);
        for (Map.Entry<String, String> e : w.entrySet()) {
            String k = e.getKey();
            if (!TURN.contains(k)) continue;
            if (k.equals("type") && !Set.of("top", "bottom", "double").contains(e.getValue())) continue;  // chests: single / left / right
            String hv = h.get(k);
            if (hv != null && !hv.equals(e.getValue())) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ placing rules
    static boolean endsWithAny(String id, String... s) { for (String x : s) if (id.endsWith(x)) return true; return false; }

    /** Blocks whose "facing" points away from the block they hang on (wall torches, ladders ...). */
    static boolean wallAttached(String id) {
        return endsWithAny(id, "wall_torch", "wall_sign", "ladder", "wall_banner", "wall_head", "wall_skull", "wall_fan", "tripwire_hook", "cocoa");
    }

    /** Blocks whose "facing" is the side that was clicked (rods, amethyst, chains ...). */
    static boolean clickedSide(String id) {
        return endsWithAny(id, "end_rod", "lightning_rod", "amethyst_cluster", "amethyst_bud", "shulker_box");
    }

    /** Blocks that face the same way the player looks. */
    static boolean lookSame(String id) {
        return endsWithAny(id, "_stairs", "_door", "_fence_gate", "_bed", "observer");
    }

    /** What to do to place this state. */
    public static final class Plan {
        /** Direction the player has to look in (index into DIRS) or -1 when it doesn't matter. */
        public int look = -1;
        /** Neighbour directions (seen from the target) to click on, best first; empty = any. */
        public final List<Integer> neighbours = new ArrayList<>();
        /** Where on the clicked face: 0.25 lower half, 0.75 upper half, 0.5 middle. */
        public double hitY = 0.5;
        /** Hint text for the HUD (empty = nothing special). */
        public final List<String> text = new ArrayList<>();
    }

    public static Plan plan(BlockState want) {
        Plan p = new Plan();
        if (want == null) return p;
        String id = id(want);
        Map<String, String> m = props(want);
        String facing = m.get("facing"), axis = m.get("axis"), half = m.get("half"), type = m.get("type"), face = m.get("face");
        int f = dir(facing);
        if (axis != null) {
            switch (axis) {
                case "x" -> { p.neighbours.add(4); p.neighbours.add(5); p.text.add("Axis X: click the east / west side of a block"); }
                case "z" -> { p.neighbours.add(2); p.neighbours.add(3); p.text.add("Axis Z: click the north / south side of a block"); }
                default -> { p.neighbours.add(0); p.neighbours.add(1); p.text.add("Upright: click the top / bottom of a block"); }
            }
        }
        if (face != null && f >= 0) {
            // buttons, levers, grindstones
            switch (face) {
                case "floor" -> { p.neighbours.add(0); p.look = f; p.text.add("On the floor, look " + DIRS[f]); }
                case "ceiling" -> { p.neighbours.add(1); p.look = f; p.text.add("On the ceiling, look " + DIRS[f]); }
                default -> { p.neighbours.add(opposite(f)); p.text.add("On the " + DIRS[f] + " side of a block"); }
            }
        } else if (f >= 0) {
            if (wallAttached(id)) {
                p.neighbours.add(opposite(f));
                p.text.add("Put it on the " + DIRS[f] + " side of a block");
            } else if (clickedSide(id)) {
                p.neighbours.add(opposite(f));
                p.text.add("Click the " + DIRS[f] + " side of a block");
            } else if (id.equals("hopper")) {
                if (f == 0) p.text.add("Hopper down: click the top of a block");
                else { p.neighbours.add(f); p.text.add("Points " + DIRS[f] + ": click the block it should feed"); }
            } else if (id.endsWith("_trapdoor")) {
                p.neighbours.add(opposite(f));
                p.text.add("Click the " + DIRS[f] + " side of a block");
            } else if (lookSame(id)) {
                p.look = f;
                p.text.add("Look " + DIRS[f]);
            } else {
                p.look = opposite(f);      // furnaces, chests, pistons ...: the front faces you
                p.text.add("Front faces " + DIRS[f] + ": look " + DIRS[opposite(f)]);
            }
        }
        if ("top".equals(half) || "top".equals(type)) {
            p.hitY = 0.75;
            if (p.neighbours.isEmpty()) p.neighbours.add(1);
            p.text.add("Upper half: click the underside or the upper half of a side");
        } else if ("bottom".equals(half) || "bottom".equals(type)) {
            p.hitY = 0.25;
        } else if ("double".equals(type)) {
            p.text.add("Double slab: place two slabs");
        }
        String hinge = m.get("hinge");
        if (hinge != null && "lower".equals(half)) p.text.add("Hinge " + hinge);
        String rot = m.get("rotation");
        if (rot != null) {
            try {
                int r = Integer.parseInt(rot);
                // standing signs / banners / heads: rotation 0 = facing south (player looked north)
                String[] names = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};
                int lookIdx = ((r + 1) / 2) % 8;           // the sign faces the player: rotation 0 = player looked north
                p.text.add("Look " + names[lookIdx]);
                int[] d8 = {2, -1, 5, -1, 3, -1, 4, -1};
                if (d8[lookIdx] >= 0) p.look = d8[lookIdx];
            } catch (NumberFormatException ignored) {}
        }
        if (p.neighbours.isEmpty()) { p.neighbours.add(0); for (int d = 2; d < 6; d++) p.neighbours.add(d); p.neighbours.add(1); }
        return p;
    }

    /** Horizontal direction (index into DIRS) the player looks in, or up / down when looking steeply. */
    public static int lookDir(float yaw, float pitch, boolean vertical) {
        if (vertical && pitch > 45) return 0;
        if (vertical && pitch < -45) return 1;
        int q = Math.floorMod(Math.round(yaw / 90f), 4);   // 0 south, 1 west, 2 north, 3 east
        return new int[]{3, 4, 2, 5}[q];
    }

    /** Yaw / pitch that looks in a direction. */
    public static float[] rotationFor(int d) {
        return switch (d) {
            case 0 -> new float[]{Float.NaN, 90f};
            case 1 -> new float[]{Float.NaN, -90f};
            case 2 -> new float[]{180f, 0f};
            case 3 -> new float[]{0f, 0f};
            case 4 -> new float[]{90f, 0f};
            default -> new float[]{-90f, 0f};
        };
    }
}
