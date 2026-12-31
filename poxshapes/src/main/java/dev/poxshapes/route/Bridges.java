package dev.poxshapes.route;

import dev.poxshapes.Palettes;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The bridges of paths, roads and railways: a dozen designs, each made to measure (length, height, width, any curve), in
 * the blocks of the way, a ready-made set or the player's own. Drawn along the line, so they also bend with it.
 */
final class Bridges {
    static final int AUTO = 0, SIMPLE = 1, BEAMS = 2, TRESTLE = 3, ARCHES = 4, ARCH = 5, ROPE = 6, COVERED = 7, TRUSS = 8, SUSPENSION = 9, GARDEN = 10, CASTLE = 11,
            CABLES = 12, JETTY = 13;
    static final String[] NAMES = {"Automatic", "Simple", "Wooden beams", "High trestle", "Stone arches", "One big arch", "Rope bridge", "Covered bridge", "Truss bridge",
            "Suspension bridge", "Garden bridge", "Castle bridge", "Cables and pylons", "Jetty"};
    static final String[] TIPS = {"Fits the way, the length and the depth", "A deck with a railing", "Beams, braces and posts with lanterns", "Tall wooden supports with crosses, for deep gorges",
            "Arches from pillar to pillar with a stone parapet", "One arch from bank to bank", "Hangs down in the middle between strong posts", "A gabled roof on posts over the whole bridge",
            "Triangles of beams on both sides", "Two towers, cables and hangers, for long bridges", "A high curve with capped posts", "Battlements, thick pillars and bays",
            "Modern: slim pylons with straight cables", "Low over the water, posts and no railing"};

    /** Ready-made sets of blocks: name, deck, sides, pillars, railing, posts, roof. */
    private static final String[][] SETS = {
            wood("Oak", "oak"), wood("Spruce", "spruce"), wood("Birch", "birch"), wood("Dark oak", "dark_oak"), wood("Jungle", "jungle"), wood("Acacia", "acacia"),
            wood("Cherry", "cherry"), wood("Mangrove", "mangrove"),
            {"Bamboo", "bamboo_planks 4, bamboo_mosaic 2", "bamboo_block", "bamboo_block", "bamboo_fence", "stripped_bamboo_block", "bamboo_mosaic"},
            {"Crimson", "crimson_planks", "crimson_stem", "crimson_stem", "crimson_fence", "stripped_crimson_stem", "warped_planks"},
            {"Warped", "warped_planks", "warped_stem", "warped_stem", "warped_fence", "stripped_warped_stem", "crimson_planks"},
            {"Stone and spruce", "spruce_planks", "stone_bricks 6, cobblestone 2, andesite 1", "stone_bricks 4, cobblestone 3, mossy_stone_bricks 1", "spruce_fence", "stripped_spruce_log", "dark_oak_planks"},
            {"Cobblestone and oak", "oak_planks", "cobblestone 5, stone 2, mossy_cobblestone 1", "cobblestone 5, mossy_cobblestone 2", "oak_fence", "stripped_oak_log", "spruce_planks"},
            {"Deepslate and dark oak", "dark_oak_planks", "deepslate_bricks 5, cobbled_deepslate 2", "cobbled_deepslate 3, deepslate_bricks 3", "dark_oak_fence", "stripped_dark_oak_log", "deepslate_tiles"},
            stone("Stone bricks", "stone_bricks", "stone_bricks 6, andesite 1, cracked_stone_bricks 1", "stone_brick_wall", "deepslate_tiles"),
            stone("Mossy stone", "mossy_stone_bricks 3, stone_bricks 3", "mossy_stone_bricks 4, stone_bricks 3, mossy_cobblestone 2", "mossy_stone_brick_wall", "spruce_planks"),
            stone("Cobblestone", "cobblestone 4, andesite 2", "cobblestone 5, mossy_cobblestone 2, stone 1", "cobblestone_wall", "spruce_planks"),
            stone("Bricks", "bricks", "bricks 7, granite 1", "brick_wall", "stone_bricks"),
            stone("Sandstone", "smooth_sandstone", "sandstone 4, cut_sandstone 3, smooth_sandstone 2", "sandstone_wall", "cut_sandstone"),
            stone("Red sandstone", "smooth_red_sandstone", "red_sandstone 4, cut_red_sandstone 3", "red_sandstone_wall", "cut_red_sandstone"),
            stone("Deepslate", "deepslate_tiles", "deepslate_bricks 5, polished_deepslate 2, cobbled_deepslate 1", "deepslate_brick_wall", "deepslate_tiles"),
            stone("Blackstone", "polished_blackstone_bricks", "polished_blackstone_bricks 5, blackstone 3", "polished_blackstone_brick_wall", "nether_bricks"),
            stone("Nether bricks", "nether_bricks", "nether_bricks 6, red_nether_bricks 1", "nether_brick_wall", "red_nether_bricks"),
            stone("Tuff", "polished_tuff", "tuff_bricks 5, polished_tuff 2, tuff 1", "tuff_brick_wall", "waxed_weathered_cut_copper"),
            stone("Prismarine", "prismarine_bricks", "prismarine_bricks 5, dark_prismarine 2", "prismarine_wall", "dark_prismarine"),
            stone("End stone", "end_stone_bricks", "end_stone_bricks", "end_stone_brick_wall", "purpur_block"),
            {"White and glass", "smooth_quartz", "smooth_quartz", "white_concrete", "light_blue_stained_glass_pane", "quartz_block", "light_gray_concrete"},
            {"Concrete and steel", "gray_concrete", "light_gray_concrete", "light_gray_concrete", "iron_bars", "smooth_stone", "smooth_stone"},
            {"Copper", "waxed_cut_copper 2, waxed_exposed_cut_copper 3", "waxed_weathered_cut_copper 3, waxed_exposed_cut_copper 2", "polished_tuff", "tuff_brick_wall", "waxed_weathered_copper", "waxed_oxidized_cut_copper"},
    };

    private static String[] wood(String name, String w) {
        return new String[]{name, w + "_planks", w + "_log", w + "_log", w + "_fence", "stripped_" + w + "_log", w.equals("dark_oak") ? "spruce_planks" : "dark_oak_planks"};
    }

    private static String[] stone(String name, String deck, String body, String wall, String roof) {
        return new String[]{name, deck, body, body, wall, body, roof};
    }

    static String[] sets() {
        String[] l = new String[SETS.length + 1];
        l[0] = "Like the way";
        for (int i = 0; i < SETS.length; i++) l[i + 1] = SETS[i][0];
        return l;
    }

    // ================================================================== which one, how high
    /** The design that fits. */
    static int auto(double len, int deep, boolean wood) {
        if (!wood) return len < 18 ? ARCH : ARCHES;
        if (len < 9) return BEAMS;
        if (len >= 48 && deep >= 6) return SUSPENSION;
        if (deep >= 10) return TRESTLE;
        if (len >= 26 && deep >= 5) return TRUSS;
        return BEAMS;
    }

    /** How much higher the middle is than the ends. */
    static double rise(int design, double l) {
        return switch (design) {
            case SIMPLE -> l < 5 ? 0 : Math.min(3, l / 9);
            case BEAMS -> l < 6 ? 0 : Math.min(2, l / 12);
            case ARCHES -> l < 8 ? 0 : Math.min(3, l / 14);
            case ARCH, CASTLE -> l < 6 ? 0 : Math.min(3, l / 11);
            case GARDEN -> l < 4 ? 0 : Math.min(6, l / 7);
            case ROPE -> l < 7 ? 0 : -Math.min(6, l / 9);
            case SUSPENSION -> Math.min(3, l / 20);
            case CABLES -> Math.min(2, l / 24);
            default -> 0;
        };
    }

    /** Blocks of air wanted between the water and the deck, more than the one that is always there. */
    static double room(int design, double l) {
        return switch (design) {
            case ARCHES, ARCH, CASTLE, SUSPENSION, CABLES -> Math.min(4, l / 7);
            case BEAMS, TRUSS, COVERED, GARDEN -> l < 8 ? 0 : 1;
            default -> 0;
        };
    }

    // ================================================================== blocks
    private static String first(String mix) {
        Palettes.Pal p = mix == null ? null : Palettes.get(mix);
        return p == null || p.blocks.isEmpty() ? null : p.blocks.get(0);
    }

    /** Parts of a bridge: their blocks come from the player, a set or the way. */
    static final java.util.Set<String> ROLES = java.util.Set.of("deck", "side", "pier", "rail", "post", "roof", "light");

    /** The blocks of a part: the player's own, else those of the chosen set, else what goes with the way. */
    static String mixOf(Route r, java.util.function.BinaryOperator<String> variant, String role) {
        String own = r.blocks.get(role);
        if (own != null && !own.isEmpty()) return own;
        if (role.equals("light")) return RouteStyles.mix(r.style().id().matches("gloomy.*|nether.*|blackstone.*|dark_bridge") ? "soul_lantern" : "lantern");
        int set = r.i("bridgeOf");
        if (set > 0 && set <= SETS.length) {
            String[] s = SETS[set - 1];
            return RouteStyles.mix(switch (role) { case "deck" -> s[1]; case "side" -> s[2]; case "pier" -> s[3]; case "rail" -> s[4]; case "post" -> s[5]; default -> s[6]; });
        }
        Map<String, String> style = r.style().blocks();
        String st = style.get(role);
        if (st != null) return st;
        String deck = first(style.get("deck")), rail = first(style.get("rail"));
        if (deck == null) deck = "minecraft:oak_planks";
        String log = variant.apply(deck, "log");
        if (log != null) {
            String bare = variant.apply(deck, "stripped");
            return switch (role) {
                case "deck" -> RouteStyles.mix(deck);
                case "post" -> RouteStyles.mix(bare == null ? log : bare);
                case "side", "pier" -> RouteStyles.mix(log);
                case "rail" -> RouteStyles.mix("oak_fence");
                default -> RouteStyles.mix(deck.contains("dark_oak") ? "spruce_planks" : "dark_oak_planks");
            };
        }
        String full = rail == null ? null : variant.apply(rail, "full");
        String body = full != null && !full.equals(rail) ? RouteStyles.mix(full) : style.get("deck");
        return switch (role) {
            case "deck" -> RouteStyles.mix(deck);
            case "rail" -> RouteStyles.mix("stone_brick_wall");
            case "roof" -> RouteStyles.mix("deepslate_tiles");
            default -> body == null ? RouteStyles.mix(deck) : body;
        };
    }

    private static String mixOf(RouteMaker m, String role) { return mixOf(m.r, m.e::variant, role); }

    /** Is the deck of wood? */
    static boolean wooden(RouteMaker m) {
        String pier = first(mixOf(m, "pier"));
        return pier != null && isLog(pier);
    }

    private static boolean isLog(String id) { return id.endsWith("_log") || id.endsWith("_stem") || id.endsWith("_wood") || id.endsWith("_hyphae") || id.endsWith("bamboo_block"); }

    /** A log of the way's wood; ways without wood take spruce. */
    static String log(RouteMaker m, String axis) {
        String p = first(mixOf(m, "pier"));
        if (p == null || !isLog(p)) p = "minecraft:spruce_log";
        return p + "[axis=" + axis + "]";
    }

    private final RouteMaker m;
    private final RouteMaker.Span s;
    private final double width, len, s0;
    private final int clear, lights;
    private final boolean wood, flat;
    private int y0 = 0;

    private static final class Cell { int x, z, i; double d, ad, s, hw; }

    private final List<Cell> all = new ArrayList<>();
    /** The two rows of columns beside the deck, in the order of the way. */
    private final List<List<Cell>> rims = List.of(new ArrayList<>(), new ArrayList<>());

    Bridges(RouteMaker m, RouteMaker.Span s, double width, int clear) {
        this.m = m; this.s = s; this.width = width; this.clear = Math.max(3, clear);
        len = (s.b - s.a) * RouteMaker.STEP;
        s0 = s.a * RouteMaker.STEP;
        wood = wooden(m);
        lights = m.r.i("lights");
        flat = m.kind == RouteStyles.Kind.RAIL;
    }

    void add(int x, int z, int i, double d, double ad, double at, double hw) {
        Cell c = new Cell();
        c.x = x; c.z = z; c.i = i; c.d = d; c.ad = ad; c.s = at - s0; c.hw = hw;
        all.add(c);
    }

    private String pick(String role, int x, int y, int z) { return m.pick("bridge " + role, mixOf(m, role), x, y, z, y0, y0 + 1); }

    /** A block of a role; logs lie or stand as told (x, y, z). */
    private String block(String role, int x, int y, int z, String axis) {
        String b = pick(role, x, y, z);
        if (b == null) return null;
        return b.indexOf('[') < 0 && (isLog(b) || b.endsWith("_pillar") || b.endsWith("basalt")) ? b + "[axis=" + axis + "]" : b;
    }

    private void set(String role, int x, int y, int z, String axis) { m.put(x, y, z, block(role, x, y, z, axis)); }

    private String form(String role, String kind) {
        String f = first(mixOf(m, role));
        if (f == null) return null;
        String v = m.e.variant(f, kind);
        if (v == null && !role.equals("deck")) { String d = first(mixOf(m, "deck")); v = d == null ? null : m.e.variant(d, kind); }
        return v;
    }

    private void slab(String role, int x, int y, int z, boolean top) {
        String v = form(role, "slab");
        if (v != null) m.put(x, y, z, v + (top ? "[type=top]" : "[type=bottom]"));
    }

    private void stairs(String role, int x, int y, int z, int facing, boolean top) {
        String v = form(role, "stairs");
        if (v != null) m.put(x, y, z, v + "[facing=" + RouteMaker.DIR[facing] + ",half=" + (top ? "top" : "bottom") + "]");
    }

    /** Along the way: x or z. */
    private String along(int i) { return Math.abs(m.tx[i]) > Math.abs(m.tz[i]) ? "x" : "z"; }
    private String across(int i) { return Math.abs(m.tx[i]) > Math.abs(m.tz[i]) ? "z" : "x"; }
    /** Direction out of the way on a side (-1 left, 1 right). */
    private int out(int i, int side) { return RouteMaker.dir(-m.tz[i] * side, m.tx[i] * side); }
    private int ahead(int i) { return RouteMaker.dir(m.tx[i], m.tz[i]); }

    private int sample(double at) { return Math.max(s.a, Math.min(s.b, s.a + (int) Math.round(at / RouteMaker.STEP))); }
    private int deck(int i) { return RouteMaker.round(m.h[i]); }

    private int ground(int x, int z, int y) { int g = m.e.ground(x, z, Math.min(y, m.gy[s.a + (s.b - s.a) / 2] + 8)); return g == RouteMaker.NONE ? y - 1 : g; }

    /** The column beside the deck nearest to a place along the bridge. */
    private Cell rim(int side, double at) {
        Cell best = null;
        double least = 1e9;
        for (Cell c : rims.get(side < 0 ? 0 : 1)) { double d = Math.abs(c.s - at) + Math.abs(c.ad - c.hw - 0.5) * 0.3; if (d < least) { least = d; best = c; } }
        return least < 2.5 ? best : null;
    }

    /** Places that divide the bridge evenly, about {@code every} apart; the ends are the first and the last. */
    private double[] stations(double every) {
        int c = Math.max(1, (int) Math.round(len / every));
        double[] o = new double[c + 1];
        for (int i = 0; i <= c; i++) o[i] = len * i / c;
        return o;
    }

    private void down(String role, int x, int from, int z) {
        int g = ground(x, z, from);
        if (from - g > 60) return;
        for (int y = from; y > g; y--) m.soft(x, y, z, block(role, x, y, z, "y"));
    }

    private void lantern(int x, int y, int z) {
        String l = pick("light", x, y, z);
        if (l != null) m.put(x, y, z, l.equals("minecraft:chain") ? l + "[axis=y]" : l);
    }

    /** A light below a beam. */
    private void hanging(int x, int y, int z) {
        String l = pick("light", x, y, z);
        if (l != null) m.soft(x, y, z, l.equals("minecraft:lantern") || l.equals("minecraft:soul_lantern") ? l + "[hanging=true]" : l);
    }

    /** Is there a light at the k-th post? They follow "Light every". */
    private boolean lit(int k, double every) { return lights > 0 && k % Math.max(1, (int) Math.round(lights / Math.max(1, every))) == 0; }

    // ================================================================== the bridge
    void build(Map<Long, Integer> tops) {
        y0 = deck(s.a);
        int design = s.design;
        if (flat && (design == ROPE || design == GARDEN || design == JETTY)) design = wood ? BEAMS : ARCH;
        if (len < 5) { small(tops); return; }
        for (Cell c : all) if (c.ad > c.hw - 0.001 && !in(c) && c.ad <= c.hw + 1.001) rims.get(c.d < 0 ? 0 : 1).add(c);
        for (List<Cell> l : rims) l.sort((a, b) -> Double.compare(a.s, b.s));
        for (Cell c : all) if (in(c)) {
            int y = deck(c.i);
            if (design != ROPE) { m.put(c.x, y, c.z, block("deck", c.x, y, c.z, across(c.i))); tops.put(RouteMaker.flat(m, c.x, c.z), y); }
            for (int q = y + 1; q <= y + clear; q++) m.dig(c.x, q, c.z);
        } else if (c.ad <= c.hw + 1.001) for (int q = deck(c.i) + 1; q <= deck(c.i) + clear; q++) m.dig(c.x, q, c.z);
        switch (design) {
            case TRESTLE -> { beams(false); trestle(); }
            case ARCHES -> { arches(13, false); parapet(false); }
            case ARCH -> { if (wood) bow(); else arches(len + 1, false); parapet(false); }
            case ROPE -> rope(tops);
            case COVERED -> covered();
            case TRUSS -> truss();
            case SUSPENSION -> suspension();
            case GARDEN -> garden();
            case CASTLE -> { arches(15, true); parapet(true); }
            case CABLES -> cables();
            case JETTY -> jetty();
            default -> { beams(true); piles(7, false); }
        }
    }

    private boolean in(Cell c) { return RouteMaker.in(c.d, c.hw); }

    /** Over a ditch: a deck, two beams and a low railing. */
    private void small(Map<Long, Integer> tops) {
        for (Cell c : all) {
            int y = deck(c.i);
            if (in(c)) { m.put(c.x, y, c.z, block("deck", c.x, y, c.z, across(c.i))); tops.put(RouteMaker.flat(m, c.x, c.z), y); }
            else if (c.ad <= c.hw + 1.001) {
                m.put(c.x, y, c.z, block("side", c.x, y, c.z, along(c.i)));
                m.put(c.x, y + 1, c.z, pick("rail", c.x, y + 1, c.z));
            } else continue;
            for (int q = y + 1; q <= y + clear; q++) m.dig(c.x, q, c.z);
        }
    }

    // ------------------------------------------------------------------ wood
    /** Beams along both sides, a railing with posts, a lantern on some of them. */
    private void beams(boolean braces) {
        for (List<Cell> l : rims) for (Cell c : l) {
            int y = deck(c.i);
            m.put(c.x, y, c.z, block("side", c.x, y, c.z, along(c.i)));
            m.put(c.x, y + 1, c.z, pick("rail", c.x, y + 1, c.z));
        }
        posts(4, 1, true);
    }

    /** Posts in the railing, {@code high} blocks above the deck. */
    private void posts(double every, int high, boolean cap) {
        double[] st = stations(every);
        for (int k = 0; k < st.length; k++) for (int side = -1; side <= 1; side += 2) {
            Cell c = rim(side, st[k]);
            if (c == null) continue;
            int y = deck(c.i);
            for (int q = 1; q <= high; q++) set("post", c.x, y + q, c.z, "y");
            if (lit(k, every)) lantern(c.x, y + high + 1, c.z);
            else if (cap) slab("deck", c.x, y + high + 1, c.z, false);
        }
    }

    /** Pairs of posts down to the bed, a beam across under the deck, braces to both sides. */
    private void piles(double every, boolean thick) {
        double[] st = stations(every);
        for (int k = 0; k < st.length; k++) {
            if (k == 0 || k == st.length - 1) continue;
            int i = sample(st[k]), y = deck(i);
            for (int side = -1; side <= 1; side += 2) {
                Cell c = rim(side, st[k]);
                if (c == null) continue;
                int yc = deck(c.i);
                down("pier", c.x, yc - 1, c.z);
                for (int d = -1; d <= 1; d += 2) {
                    Cell n = rim(side, st[k] + d);
                    if (n != null && n != c) brace(n, deck(n.i) - 1, d > 0 ? ahead(c.i) ^ 1 : ahead(c.i));
                }
            }
            crossbeam(st[k], y - 1);
        }
    }

    private void brace(Cell n, int y, int facing) {
        if (m.has(n.x, y, n.z) != null) return;
        String v = form("side", "stairs");
        if (v == null) return;
        m.soft(n.x, y, n.z, v + "[facing=" + RouteMaker.DIR[facing] + ",half=top]");
    }

    /** From one side to the other under (or over) the deck. */
    private void crossbeam(double at, int y) {
        int i = sample(at);
        double reach = m.half(i, width) + 0.6;
        for (double o = -reach; o <= reach; o += 0.5) {
            int x = RouteMaker.round(m.lx[i] - m.tz[i] * o), z = RouteMaker.round(m.lz[i] + m.tx[i] * o);
            m.soft(x, y, z, block("side", x, y, z, across(i)));
        }
    }

    /** Tall supports: posts, beams across every few blocks and crosses between them. */
    private void trestle() {
        double[] st = stations(7);
        for (int k = 1; k < st.length - 1; k++) {
            int i = sample(st[k]), y = deck(i);
            double w = m.half(i, width) + 0.5;
            crossbeam(st[k], y - 1);
            int low = y;
            for (int side = -1; side <= 1; side += 2) {
                Cell c = rim(side, st[k]);
                if (c == null) continue;
                down("pier", c.x, deck(c.i) - 1, c.z);
                low = Math.min(low, ground(c.x, c.z, y));
                for (int d = -1; d <= 1; d += 2) { Cell n = rim(side, st[k] + d); if (n != null && n != c) brace(n, deck(n.i) - 1, d > 0 ? ahead(c.i) ^ 1 : ahead(c.i)); }
            }
            int step = Math.max(4, Math.min(7, (int) Math.round(w * 2)));
            for (int b = y - 1 - step; b > low + 1; b -= step) crossbeam(st[k], b);
            // crosses: one block a layer from side to side
            for (int b = y - 2; b > low; b--) {
                double t = Math.floorMod(y - 1 - b, step) / (double) step;
                if (t == 0) continue;
                for (int d = -1; d <= 1; d += 2) {
                    double o = (t * 2 - 1) * w * d;
                    int x = RouteMaker.round(m.lx[i] - m.tz[i] * o), z = RouteMaker.round(m.lz[i] + m.tx[i] * o);
                    if (b > ground(x, z, y)) m.soft(x, b, z, block("side", x, b, z, across(i)));
                }
            }
            // beams along the bridge hold the supports together
            if (k < st.length - 2) for (int side = -1; side <= 1; side += 2) for (double q = st[k]; q <= st[k + 1]; q += 0.5) {
                Cell c = rim(side, q);
                if (c == null) continue;
                for (int b = y - 1 - step; b > low + 1 && y - b < 40; b -= step * 2) if (b > ground(c.x, c.z, y)) m.soft(c.x, b, c.z, block("side", c.x, b, c.z, along(c.i)));
            }
        }
    }

    /** A wooden arch below both sides with posts up to the deck. */
    private void bow() {
        double deep = depth() - 1, rise = Math.max(2, Math.min(deep, len * 0.28));
        for (List<Cell> l : rims) {
            int last = Integer.MIN_VALUE;
            for (Cell c : l) {
                double t = Math.max(-1, Math.min(1, c.s / len * 2 - 1));
                int y = deck(c.i), a = (int) Math.round(deck(sample(len / 2)) - 1.5 - rise * t * t);
                if (a >= y) a = y - 1;
                int from = last == Integer.MIN_VALUE ? a : Math.min(a, last < a ? last + 1 : a), to = last == Integer.MIN_VALUE ? a : Math.max(a, last > a ? last - 1 : a);
                int g = ground(c.x, c.z, y);
                for (int q = from; q <= to; q++) if (q > g && q < y) m.put(c.x, q, c.z, block("side", c.x, q, c.z, Math.abs(t) > 0.6 ? "y" : along(c.i)));
                last = a;
                if (Math.floorMod((int) Math.floor(c.s), 3) == 0) for (int q = y - 1; q > Math.max(a, g); q--) m.soft(c.x, q, c.z, block("pier", c.x, q, c.z, "y"));
            }
        }
        double[] st = stations(6);
        for (int k = 1; k < st.length - 1; k++) crossbeam(st[k], deck(sample(st[k])) - 1);
    }

    /** From the deck in the middle down to the bed. */
    private int depth() {
        int i = sample(len / 2), y = deck(i), g = m.e.ground(RouteMaker.round(m.lx[i]), RouteMaker.round(m.lz[i]), m.gy[i]);
        return Math.max(2, g == RouteMaker.NONE ? 4 : y - g);
    }

    // ------------------------------------------------------------------ stone
    /** Round arches from pillar to pillar, closed above. {@code castle}: thicker, the deck stands out on brackets. */
    private void arches(double every, boolean castle) {
        double[] st = stations(Math.max(6, every));
        int spans = st.length - 1;
        double span = len / spans, pw = castle ? Math.max(1.4, span * 0.12) : Math.max(0.8, span * 0.075);
        String half = form("side", "slab");
        for (Cell c : all) {
            if (c.ad > c.hw + 2.6) continue;
            int y = deck(c.i), g = ground(c.x, c.z, y);
            double k = c.s / span, u = k - Math.floor(k), pier = Math.min(u, 1 - u) * span;
            int at = (int) Math.round(k);
            boolean inner = at > 0 && at < spans, body = c.ad <= c.hw + (castle ? 0.001 : 1.001) || castle && in(c);
            if (!body) {
                if (castle && c.ad <= c.hw + 1.001) {      // brackets below the parapet
                    m.put(c.x, y, c.z, pick("side", c.x, y, c.z));
                    if (!(inner && pier <= pw + 1.6)) stairs("side", c.x, y - 1, c.z, out(c.i, c.d < 0 ? -1 : 1) ^ 1, true);
                }
                // pillars stand out into the stream, with a sloping head (castle: up to the deck as a bay)
                double more = c.ad - c.hw - (castle ? 0 : 1);
                if (inner && spans > 1 && pier <= pw + 0.4 - (castle ? 0 : more * 0.6) && more <= (castle ? 2.001 : 1.001) && more > 0) {
                    int top = castle ? y : y - Math.max(3, (int) Math.round(Math.min(span / 2, y - g) * 0.45));
                    for (int q = top; q > g; q--) m.put(c.x, q, c.z, pick("pier", c.x, q, c.z));
                    if (!castle && top > g) stairs("side", c.x, top + 1, c.z, out(c.i, c.d < 0 ? -1 : 1) ^ 1, false);
                }
                continue;
            }
            if (c.ad > c.hw && !in(c)) m.put(c.x, y, c.z, pick("side", c.x, y, c.z));
            if (g >= y) continue;
            double uu = Math.max(0, Math.min(1, (pier - pw) / Math.max(0.5, span / 2 - pw)));
            double room = Math.max(1, Math.min(span / 2 - pw, y - 2 - g)), open = (y - 1) - room * (1 - Math.sqrt(Math.max(0, 1 - (1 - uu) * (1 - uu))));
            boolean solid = pier <= pw;
            for (int q = y - 1; q > g; q--) {
                if (solid) { m.put(c.x, q, c.z, pick("pier", c.x, q, c.z)); continue; }
                if (q >= open) m.put(c.x, q, c.z, pick("side", c.x, q, c.z));
                else { if (q + 0.5 >= open && half != null) m.put(c.x, q, c.z, half + "[type=top]"); break; }
            }
        }
    }

    /** The wall along both sides: low with pillars, or with battlements. */
    private void parapet(boolean castle) {
        for (int side = -1; side <= 1; side += 2) for (Cell c : all) {
            if ((c.d < 0 ? -1 : 1) != side || in(c)) continue;
            int y = deck(c.i);
            if (castle) {
                // the outermost block of the deck and of the bays on the pillars
                if (c.ad > c.hw + 3 || m.has(c.x, y, c.z) == null) continue;
                int o = out(c.i, side);
                boolean outer = c.ad > c.hw + 1.001 || !bay(c, side);
                if (c.ad <= c.hw + 1.001 && !outer) { m.put(c.x, y, c.z, block("deck", c.x, y, c.z, across(c.i))); continue; }
                m.put(c.x, y + 1, c.z, pick("side", c.x, y + 1, c.z));
                if (Math.floorMod((int) Math.floor(c.s), 3) != 0) m.put(c.x, y + 2, c.z, pick("side", c.x, y + 2, c.z));
                else if (o >= 0) slab("side", c.x, y + 2, c.z, false);
            } else if (c.ad <= c.hw + 1.001) {
                m.put(c.x, y, c.z, block("side", c.x, y, c.z, along(c.i)));
                m.put(c.x, y + 1, c.z, pick("rail", c.x, y + 1, c.z));
            }
        }
        double every = castle ? 9 : 5;
        double[] st = stations(every);
        for (int k = 0; k < st.length; k++) for (int side = -1; side <= 1; side += 2) {
            Cell c = rim(side, st[k]);
            if (c == null || castle && bay(c, side)) continue;
            int y = deck(c.i);
            set("post", c.x, y + 1, c.z, "y");
            if (castle) set("post", c.x, y + 2, c.z, "y");
            if (lit(k, every)) lantern(c.x, y + (castle ? 3 : 2), c.z); else slab("side", c.x, y + (castle ? 3 : 2), c.z, false);
        }
    }

    /** Beside this column a pillar carries a bay. */
    private boolean bay(Cell c, int side) {
        int x = RouteMaker.round(c.x - m.tz[c.i] * side), z = RouteMaker.round(c.z + m.tx[c.i] * side);
        return m.has(x, deck(c.i), z) != null;
    }

    // ------------------------------------------------------------------ rope
    private void rope(Map<Long, Integer> tops) {
        String half = form("deck", "slab");
        for (Cell c : all) {
            if (c.ad > c.hw + 1.001) continue;
            double fy = m.h[c.i];
            int y = (int) Math.floor(fy + 0.25);
            boolean top = fy - y >= 0.25, end = c.s < 1 || c.s > len - 1;
            if (in(c)) {
                if (half == null || end) { y = deck(c.i); m.put(c.x, y, c.z, pick("deck", c.x, y, c.z)); if (end) tops.put(RouteMaker.flat(m, c.x, c.z), y); }
                else m.put(c.x, y, c.z, half + (top ? "[type=top]" : "[type=bottom]"));
            } else {
                int r = y + (top ? 1 : 0);
                // the ropes go up to the tops of the posts at both ends
                double e = Math.min(c.s, len - c.s);
                int up = e < 1 ? 3 : e < 2.5 ? 2 : 1;
                for (int q = 0; q <= up; q++) if (q > 0 || Math.floorMod((int) Math.floor(c.s), 2) == 0 || up > 1) m.put(c.x, r + q, c.z, pick("rail", c.x, r + q, c.z));
                if (lights > 0 && e > 3 && Math.floorMod((int) Math.floor(c.s + lights / 2.0), Math.max(4, lights)) == 0) lantern(c.x, r + 2, c.z);
            }
        }
        for (int end = 0; end < 2; end++) for (int side = -1; side <= 1; side += 2) {
            Cell c = rim(side, end == 0 ? 0 : len);
            if (c == null) continue;
            int y = deck(c.i);
            down("pier", c.x, y, c.z);
            for (int q = y; q <= y + 3; q++) set("pier", c.x, q, c.z, "y");
            if (lights > 0) lantern(c.x, y + 4, c.z); else slab("deck", c.x, y + 4, c.z, false);
        }
    }

    // ------------------------------------------------------------------ covered
    private void covered() {
        for (List<Cell> l : rims) for (Cell c : l) {
            int y = deck(c.i);
            m.put(c.x, y, c.z, block("side", c.x, y, c.z, along(c.i)));
            m.put(c.x, y + 1, c.z, wood ? block("deck", c.x, y + 1, c.z, "y") : pick("rail", c.x, y + 1, c.z));
            if (wood) m.put(c.x, y + 2, c.z, pick("rail", c.x, y + 2, c.z));
            m.put(c.x, y + 4, c.z, block("side", c.x, y + 4, c.z, along(c.i)));
        }
        double[] st = stations(4);
        for (double at : st) for (int side = -1; side <= 1; side += 2) {
            Cell c = rim(side, at);
            if (c == null) continue;
            for (int q = 1; q <= 3; q++) set("post", c.x, deck(c.i) + q, c.z, "y");
        }
        // the roof: one step a block, up to the ridge in the middle
        String ro = form("roof", "stairs"), rs = form("roof", "slab");
        for (Cell c : all) {
            double out = c.hw + 2.001 - c.ad;
            if (out < 0) continue;
            int y = deck(c.i), k = (int) Math.floor(out + 1e-6), top = (int) Math.floor(c.hw + 2.001);
            int ry = y + 4 + k;
            boolean ridge = c.ad < 0.51 || k >= top;
            if (ridge) { ry = y + 4 + top; m.put(c.x, ry, c.z, rs != null && width % 2 != 0 ? pick("roof", c.x, ry, c.z) : pick("roof", c.x, ry, c.z)); }
            else if (ro != null) m.put(c.x, ry, c.z, ro + "[facing=" + RouteMaker.DIR[out(c.i, c.d < 0 ? 1 : -1)] + ",half=bottom]");
            else m.put(c.x, ry, c.z, pick("roof", c.x, ry, c.z));
            // closed gables at both ends
            if ((c.s < 0.9 || c.s > len - 0.9) && k > 0) for (int q = y + 5; q < ry; q++) m.soft(c.x, q, c.z, block("deck", c.x, q, c.z, "y"));
            if (ridge && lights > 0 && Math.floorMod((int) Math.floor(c.s + 3), Math.max(4, Math.min(8, lights))) == 0) hanging(c.x, ry - 1, c.z);
        }
        for (double at : st) crossbeam(at, deck(sample(at)) + 4);
        if (wood) piles(8, false); else arches(12, false);
    }

    // ------------------------------------------------------------------ truss
    private void truss() {
        int high = Math.max(4, Math.min(6, (int) Math.round(len / 7)));
        int bays = Math.max(2, (int) Math.round(len / (high + 1.5)));
        if (bays % 2 != 0) bays++;
        double bay = len / bays;
        for (List<Cell> l : rims) for (Cell c : l) {
            int y = deck(c.i), k = Math.max(0, Math.min(bays - 1, (int) Math.floor(c.s / bay)));
            m.put(c.x, y, c.z, block("side", c.x, y, c.z, along(c.i)));
            m.put(c.x, y + 1, c.z, pick("rail", c.x, y + 1, c.z));
            // one triangle after the other, a beam on their tops
            double u = Math.max(0, Math.min(1, c.s / bay - k));
            int q = (int) Math.round((k % 2 == 0 ? u : 1 - u) * high);
            if (q > 0) m.put(c.x, y + q, c.z, block("side", c.x, y + q, c.z, "y"));
            if (c.s >= bay - 0.6 && c.s <= len - bay + 0.6) m.put(c.x, y + high, c.z, block("side", c.x, y + high, c.z, along(c.i)));
        }
        for (int k = 1; k < bays; k += 2) {
            int i = sample(k * bay);
            crossbeam(k * bay, deck(i) + high);
            if (lights > 0 && high >= 5) hanging(RouteMaker.round(m.lx[i]), deck(i) + high - 1, RouteMaker.round(m.lz[i]));
        }
        // strong ends, pillars below only where it is long
        for (int end = 0; end < 2; end++) for (int side = -1; side <= 1; side += 2) {
            Cell c = rim(side, end == 0 ? 0 : len);
            if (c == null) continue;
            set("post", c.x, deck(c.i) + 1, c.z, "y"); set("post", c.x, deck(c.i) + 2, c.z, "y");
            if (lights > 0) lantern(c.x, deck(c.i) + 3, c.z); else slab("deck", c.x, deck(c.i) + 3, c.z, false);
        }
        double[] big = stations(Math.max(20, bay * 4));
        for (int k = 1; k < big.length - 1; k++) block(big[k], 1);
    }

    /** A solid pillar under the whole width, {@code r} blocks to both sides along the bridge. */
    private void block(double at, double r) {
        for (Cell c : all) if (Math.abs(c.s - at) <= r && c.ad <= c.hw + 1.001) {
            int y = deck(c.i) - 1;
            boolean head = false;
            int g = ground(c.x, c.z, y);
            for (int q = y; q > g; q--) m.soft(c.x, q, c.z, head ? null : block("pier", c.x, q, c.z, "y"));
        }
    }

    // ------------------------------------------------------------------ suspension
    private void suspension() {
        double inset = len >= 30 ? len * 0.2 : len >= 16 ? 3 : 0, mid = len / 2, reach = mid - inset;
        int high = (int) Math.max(5, Math.min(16, len * 0.17 + 3));
        String chain = "minecraft:chain[axis=y]";
        for (List<Cell> l : rims) {
            int last = Integer.MIN_VALUE;
            for (Cell c : l) {
                int y = deck(c.i);
                m.put(c.x, y, c.z, block("side", c.x, y, c.z, along(c.i)));
                m.put(c.x, y + 1, c.z, pick("rail", c.x, y + 1, c.z));
                double o = Math.abs(c.s - mid), f = o <= reach ? 2 + (high - 2) * Math.pow(o / Math.max(1, reach), 2) : high - (high - 1) * (o - reach) / Math.max(1, inset);
                int t = y + (int) Math.round(f);
                int from = last == Integer.MIN_VALUE ? t : Math.min(t, last), to = last == Integer.MIN_VALUE ? t : Math.max(t, last);      // neighbours overlap: the cable is one line
                for (int q = Math.max(y + 2, from); q <= to; q++) m.put(c.x, q, c.z, pick("rail", c.x, q, c.z));
                if (Math.floorMod((int) Math.floor(c.s - mid), 3) == 0) for (int q = y + 2; q < Math.min(from, t); q++) m.soft(c.x, q, c.z, chain);
                last = t;
            }
        }
        for (int e = 0; e < 2; e++) tower(e == 0 ? inset : len - inset, high);
        if (inset > 0) for (int side = -1; side <= 1; side += 2) for (int e = 0; e < 2; e++) {
            Cell c = rim(side, e == 0 ? 0 : len);
            if (c != null) { set("post", c.x, deck(c.i) + 1, c.z, "y"); if (lights > 0) lantern(c.x, deck(c.i) + 2, c.z); else slab("side", c.x, deck(c.i) + 2, c.z, false); }
        }
        double[] st = stations(8);
        for (int k = 1; k < st.length - 1; k++) crossbeam(st[k], deck(sample(st[k])) - 1);
    }

    /** Two legs beside the way from the bed to high above it, joined over the heads. */
    private void tower(double at, int high) {
        int i = sample(at), y = deck(i);
        for (Cell c : all) {
            if (Math.abs(c.s - at) > 1.01 || c.ad <= c.hw || in(c) || c.ad > c.hw + 2.01) continue;
            int g = ground(c.x, c.z, y);
            for (int q = y + high; q > g && y - q < 60; q--) m.put(c.x, q, c.z, block("pier", c.x, q, c.z, "y"));
            if (c.ad > c.hw + 1.001) stairs("side", c.x, y + high + 1, c.z, out(c.i, c.d < 0 ? 1 : -1), false);
            else m.put(c.x, y + high + 1, c.z, pick("side", c.x, y + high + 1, c.z));
        }
        double w = m.half(i, width);
        for (double t = -0.6; t <= 0.6; t += 0.4) for (double o = -w - 0.6; o <= w + 0.6; o += 0.5) {
            int j = sample(at + t), x = RouteMaker.round(m.lx[j] - m.tz[j] * o), z = RouteMaker.round(m.lz[j] + m.tx[j] * o);
            m.soft(x, y + high, z, block("side", x, y + high, z, across(j)));
            m.soft(x, y - 1, z, block("side", x, y - 1, z, across(j)));
            if (high >= 8) m.soft(x, y + 5, z, block("side", x, y + 5, z, across(j)));
        }
        if (lights > 0) hanging(RouteMaker.round(m.lx[i]), y + (high >= 8 ? 4 : high - 1), RouteMaker.round(m.lz[i]));
    }

    // ------------------------------------------------------------------ garden
    private void garden() {
        for (List<Cell> l : rims) for (Cell c : l) {
            int y = deck(c.i);
            m.put(c.x, y, c.z, block("side", c.x, y, c.z, along(c.i)));
            double t = c.s / len * 2 - 1;
            if (y - 1 > ground(c.x, c.z, y)) m.soft(c.x, y - 1, c.z, Math.abs(t) > 0.35 ? block("side", c.x, y - 1, c.z, along(c.i)) : null);
            m.put(c.x, y + 1, c.z, pick("rail", c.x, y + 1, c.z));
        }
        double[] st = stations(3);
        for (int k = 0; k < st.length; k++) for (int side = -1; side <= 1; side += 2) {
            Cell c = rim(side, st[k]);
            if (c == null) continue;
            int y = deck(c.i);
            boolean end = k == 0 || k == st.length - 1;
            set("post", c.x, y + 1, c.z, "y");
            if (end) { set("post", c.x, y + 2, c.z, "y"); if (lights > 0) lantern(c.x, y + 3, c.z); else slab("roof", c.x, y + 3, c.z, false); }
            else slab("roof", c.x, y + 2, c.z, false);
        }
        if (len > 14) piles(9, false);
    }

    // ------------------------------------------------------------------ cables
    private void cables() {
        int high = (int) Math.max(7, Math.min(26, len * 0.36));
        double[] at = len < 46 ? new double[]{len / 2} : new double[]{len * 0.27, len * 0.73};
        double reach = len < 46 ? len / 2 : len * 0.25;
        for (List<Cell> l : rims) for (Cell c : l) {
            int y = deck(c.i);
            m.put(c.x, y, c.z, block("side", c.x, y, c.z, along(c.i)));
            m.put(c.x, y + 1, c.z, pick("rail", c.x, y + 1, c.z));
        }
        for (double p : at) {
            int pi = sample(p), py = deck(pi);
            for (int side = -1; side <= 1; side += 2) for (int dir = -1; dir <= 1; dir += 2) for (double far = Math.min(6, reach - 1); far <= reach - 0.5; far += 6) {
                double end = p + dir * far;
                int ey = deck(sample(end)) + 1, ty = py + high - 1 - (int) Math.round((reach - far) * 0.5 * high / Math.max(1, reach)), last = Integer.MIN_VALUE;
                for (double q = 0.8; q <= far; q += 0.25) {
                    Cell c = rim(side, p + dir * q);
                    if (c == null) continue;
                    int y = (int) Math.round(ty + (ey - ty) * q / far);
                    if (y == last && m.has(c.x, y, c.z) != null) continue;
                    // flat cables in half steps, steep ones as stairs, very steep ones with whole blocks
                    double steep = Math.abs(ty - ey) / far, fine = ty + (ey - ty) * q / far;
                    if (y <= deck(c.i) + 1) break;
                    int to = last == Integer.MIN_VALUE ? y : Math.max(y, last - 1);
                    if (to > y) for (int z = y; z <= to; z++) m.soft(c.x, z, c.z, pick("side", c.x, z, c.z));
                    else {
                        String v = form("side", steep < 0.8 ? "slab" : "stairs");
                        m.soft(c.x, y, c.z, v == null ? pick("side", c.x, y, c.z) : v + (steep < 0.8 ? fine >= y ? "[type=top]" : "[type=bottom]"
                                : "[facing=" + RouteMaker.DIR[dir > 0 ? ahead(c.i) ^ 1 : ahead(c.i)] + ",half=bottom]"));
                    }
                    last = y;
                }
            }
            // the pylon: two slim legs, joined below the deck and near the top
            for (Cell c : all) {
                if (Math.abs(c.s - p) > 0.75 || c.ad <= c.hw || in(c) || c.ad > c.hw + 1.001) continue;
                int g = ground(c.x, c.z, py);
                for (int q = py + high; q > g && py - q < 60; q--) m.put(c.x, q, c.z, block("pier", c.x, q, c.z, "y"));
                slab("pier", c.x, py + high + 1, c.z, false);
            }
            crossbeam(p, py - 1);
            crossbeam(p, py + high - 1);
            if (high > 14) crossbeam(p, py + 6);
        }
        if (lights > 0) {
            double[] st = stations(Math.max(5, lights));
            for (double q : st) for (int side = -1; side <= 1; side += 2) { Cell c = rim(side, q); if (c != null) m.put(c.x, deck(c.i), c.z, m.r.blocks.containsKey("light") ? pick("light", c.x, deck(c.i), c.z) : "minecraft:sea_lantern"); }
        }
    }

    // ------------------------------------------------------------------ jetty
    private void jetty() {
        double[] st = stations(4);
        for (int k = 0; k < st.length; k++) {
            boolean lamp = lit(k, 4);
            for (int side = -1; side <= 1; side += 2) {
                Cell c = rim(side, st[k]);
                if (c == null) continue;
                int y = deck(c.i);
                down("pier", c.x, y, c.z);
                set("pier", c.x, y, c.z, "y");
                boolean tall = (k + (side > 0 ? 1 : 0)) % 2 == 0;
                set("pier", c.x, y + 1, c.z, "y");
                if (tall && lamp) lantern(c.x, y + 2, c.z);
            }
            crossbeam(st[k], deck(sample(st[k])) - 1);
        }
    }
}
