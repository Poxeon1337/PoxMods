package dev.poxshapes.route;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The kinds of routes, their options and the ready-made styles. Plain data. */
public final class RouteStyles {
    private RouteStyles() {}

    /** A role of blocks in a kind: "main", shown as "Surface". */
    public record Role(String key, String label) {}

    public enum Kind {
        PATH("Path", "Trails, garden paths, stepping stones", "main:Surface", "edge:Edge", "plants:Beside it", "deck:Bridge deck", "side:Bridge sides", "pier:Bridge pillars", "post:Bridge posts", "rail:Railing", "roof:Bridge roof", "light:Bridge lights", "wall:Support wall", "fill:Filling"),
        ROAD("Road", "Streets with kerbs and lines", "main:Surface", "edge:Kerb", "line:Middle line", "plants:Beside it", "deck:Bridge deck", "side:Bridge sides", "pier:Bridge pillars", "post:Bridge posts", "rail:Railing", "roof:Bridge roof", "light:Bridge lights", "wall:Support wall", "fill:Filling"),
        WALL("Wall", "City walls, castle walls, towers and gates", "body:Wall", "foot:Foot", "walk:Walkway", "crest:Battlements", "light:Lights", "roof:Tower roof"),
        FENCE("Fence", "Fences, hedges, palisades, garden walls, railings", "body:Fence", "post:Posts", "cap:On the posts", "top:On top"),
        RIVER("River", "Rivers, brooks, canals, moats", "water:Water", "bed:Bed", "bank:Banks", "plants:On the banks", "wet:In the water", "stones:Stones"),
        BRIDGE("Bridge", "From one side to the other", "deck:Deck", "side:Sides", "rail:Railing", "pier:Pillars", "post:Posts", "roof:Roof", "light:Lights"),
        RAIL("Railway", "Rails with ballast and sleepers", "main:Ballast", "sleeper:Sleepers", "plants:Beside it", "deck:Bridge deck", "side:Bridge sides", "pier:Bridge pillars", "post:Bridge posts", "rail:Railing", "roof:Bridge roof", "light:Bridge lights", "wall:Support wall", "fill:Filling"),
        TUNNEL("Tunnel", "Through the mountain, with walls and lights", "lining:Walls", "floor:Floor", "beam:Frames"),
        ROW("Row of builds", "A saved blueprint again and again along the line");

        public final String label, tip;
        public final List<Role> roles = new ArrayList<>();

        Kind(String label, String tip, String... roles) {
            this.label = label;
            this.tip = tip;
            for (String r : roles) { int c = r.indexOf(':'); this.roles.add(new Role(r.substring(0, c), r.substring(c + 1))); }
        }
    }

    public enum Type { INT, PCT, BOOL, ENUM }

    /** One option of a route. {@code group} = section in the panel ("" = always visible). */
    public record Opt(String key, String label, String group, Type type, double min, double max, double def, String tip, String[] options, Set<Kind> kinds) {
        public boolean fits(Kind k) { return kinds.contains(k); }
    }

    /** Options that say where the line runs: they stay when another style is chosen. */
    static final Set<String> COURSE = Set.of("curve", "wander", "height", "smooth", "trees", "uphill", "climb");

    /** What lines drawn in older versions have where nothing else was chosen: they must not change by themselves. */
    static final Map<String, Double> BEFORE = Map.of("uphill", 0.0, "carry", 2.0, "guard", 0.0, "bridge", 1.0);

    // ------------------------------------------------------------------ lamps
    /** Lamps beside a path: name and the blocks from bottom to top; "@" in front = the last one hangs from an arm. */
    public static final String[][] LAMPS = {
            {"Oak post with lantern", "oak_fence,oak_fence,lantern"},
            {"Spruce, hanging lantern", "@spruce_fence,spruce_fence,spruce_fence,spruce_fence,lantern[hanging=true]"},
            {"Dark oak, hanging lantern", "@dark_oak_fence,dark_oak_fence,dark_oak_fence,dark_oak_fence,lantern[hanging=true]"},
            {"Cherry, hanging lantern", "@cherry_fence,cherry_fence,cherry_fence,cherry_fence,lantern[hanging=true]"},
            {"Torch on a stone post", "cobblestone_wall,torch"},
            {"Stone lamp post", "stone_bricks,stone_brick_wall,stone_brick_wall,stone_brick_wall,lantern"},
            {"Lantern on the ground", "lantern"},
            {"Street lamp", "polished_andesite,iron_bars,iron_bars,iron_bars,sea_lantern,smooth_stone_slab[type=bottom]"},
            {"Soul lantern", "polished_blackstone_wall,polished_blackstone_wall,soul_lantern"},
            {"Dark oak, soul lantern", "@dark_oak_fence,dark_oak_fence,dark_oak_fence,dark_oak_fence,soul_lantern[hanging=true]"},
            {"Shroomlight pole", "crimson_fence,crimson_fence,shroomlight"},
            {"End rod", "end_stone_brick_wall,end_stone_brick_wall,end_rod[facing=up]"},
            {"Sea lantern pillar", "prismarine_wall,prismarine_wall,sea_lantern"},
            {"Sandstone lamp", "cut_sandstone,sandstone_wall,sandstone_wall,ochre_froglight"},
            {"Quartz lamp", "quartz_pillar,quartz_pillar,quartz_pillar,pearlescent_froglight,smooth_quartz_slab[type=bottom]"},
            {"Deepslate lamp", "deepslate_bricks,deepslate_brick_wall,deepslate_brick_wall,lantern"},
            {"Candles on a stone", "mossy_cobblestone,candle[candles=3,lit=true]"},
            {"Bamboo torch", "bamboo_fence,bamboo_fence,bamboo_fence,torch"},
            {"Light strip", "gray_concrete,light_gray_concrete,light_gray_concrete,verdant_froglight"},
    };

    static int lamp(String name) {
        for (int i = 0; i < LAMPS.length; i++) if (LAMPS[i][0].equals(name)) return i;
        throw new IllegalArgumentException(name);
    }

    // ------------------------------------------------------------------ options
    private static final Map<String, Opt> OPTS = new LinkedHashMap<>();

    private static void add(String kinds, String key, String label, String group, Type t, double min, double max, double def, String tip, String... options) {
        Set<Kind> ks = java.util.EnumSet.noneOf(Kind.class);
        for (String k : kinds.split(" ")) ks.add(Kind.valueOf(k));
        OPTS.put(key, new Opt(key, label, group, t, min, max, def, tip, options.length == 0 ? null : options, ks));
    }

    public static final String LINE = "Course", SLOPE = "On mountains", BRIDGES = "Bridges", EDGE = "Edges", BESIDE = "Beside it", SHAPE = "Form", TOWERS = "Towers and gates";

    static {
        String all = "PATH ROAD WALL FENCE RIVER BRIDGE RAIL TUNNEL ROW";
        // ---- always visible
        add("PATH ROAD WALL FENCE RIVER BRIDGE RAIL TUNNEL", "width", "Width", "", Type.INT, 1, 48, 3, "Width in blocks. One point can be wider or narrower: aim at it and turn the wheel with Shift");
        add("WALL FENCE TUNNEL", "h", "Height", "", Type.INT, 1, 48, 5, "Height in blocks");
        add("RIVER", "depth", "Depth", "", Type.INT, 1, 12, 3, "How deep the water is in the middle");
        add("RIVER", "level", "Below the ground", "", Type.INT, 0, 8, 0, "How far the water lies below the ground. 0 = level with it, the least digging");
        add("BRIDGE", "rise", "Rise", "", Type.INT, -8, 32, 2, "How much higher the middle is than the ends. Below 0 it hangs down like a rope bridge");
        add("BRIDGE", "piers", "Pillar every", "", Type.INT, 0, 48, 10, "Distance of the pillars, 0 = none");
        add("ROW", "every", "Every", "", Type.INT, 1, 96, 12, "Distance from one build to the next");
        add("ROW", "side", "Where", "", Type.ENUM, 0, 3, 0, "On the line or beside it", "On the line", "Left side", "Right side", "Both sides");
        add("ROW", "off", "Distance", "", Type.INT, 0, 32, 4, "How far beside the line");
        add("RAIL", "tracks", "Tracks", "", Type.INT, 1, 2, 1, "One or two tracks side by side");
        // ---- course
        add(all, "curve", "Curves", LINE, Type.PCT, 0, 1, 1, "100 % = soft curves through all points, 0 % = straight from point to point");
        add("PATH ROAD WALL FENCE RIVER TUNNEL ROW", "wander", "Wander", LINE, Type.INT, 0, 12, 0, "Lets the line swing from side to side by itself, up to this many blocks");
        add("PATH ROAD WALL FENCE RAIL", "height", "Slope", LINE, Type.ENUM, 0, 2, 0, "Ground: every block lies on the terrain. Evened: soft slopes, hills are cut and dips are filled. Straight: from point to point",
                "Ground", "Evened", "Straight");
        add("PATH ROAD WALL RAIL", "smooth", "Even out over", LINE, Type.INT, 1, 40, 8, "Bigger = longer, flatter slopes (slope \"Evened\")");
        add("PATH ROAD RAIL", "shoulder", "Soft banks", LINE, Type.BOOL, 0, 1, 1, "Where the way lies higher than the ground, earth slopes down on both sides");
        add("PATH ROAD RAIL", "uphill", "Curves uphill", LINE, Type.BOOL, 0, 1, 1, "Where the ground is too steep the way winds up in curves by itself, and it is dug into the slope so that it lies level. Off: straight on as drawn");
        add("PATH ROAD RAIL", "climb", "1 block up in", LINE, Type.INT, 1, 12, 3, "How steep the way may get: 3 = one block higher every 3 blocks. Bigger = easier to walk, but longer and with more curves");
        add("PATH ROAD", "steps", "Slopes", LINE, Type.ENUM, 0, 2, 1, "What goes on the edge where the way climbs one block", "Whole blocks", "With slabs", "With stairs");
        add("PATH ROAD WALL FENCE RIVER RAIL", "trees", "Go round trees", LINE, Type.BOOL, 0, 1, 1, "The line makes a small bow round trunks");
        add("PATH ROAD RAIL", "clear", "Keep free above", LINE, Type.INT, 0, 8, 3, "Blocks in the way this high above are marked red: dig them away");
        add("RIVER", "flow", "Flows downhill", LINE, Type.BOOL, 0, 1, 1, "The water steps down with the ground (small waterfalls). Off: one level all along");
        // ---- form
        add("PATH RIVER", "vary", "Width changes", SHAPE, Type.PCT, 0, 1, 0.2, "Wider here, narrower there");
        add("PATH ROAD RIVER", "rough", "Ragged edge", SHAPE, Type.PCT, 0, 1, 0.3, "0 % = clean edge");
        add("PATH ROAD", "cover", "Closed surface", SHAPE, Type.PCT, 0.1, 1, 1, "Below 100 % the ground shows through, like stepping stones");
        add("PATH ROAD", "ruts", "Wheel ruts", SHAPE, Type.BOOL, 0, 1, 0, "Two tracks of cart wheels with the ground between them");
        add("WALL", "foot", "Wider foot", SHAPE, Type.INT, 0, 4, 1, "The wall gets this much wider at the bottom");
        add("WALL", "sink", "Into the ground", SHAPE, Type.INT, 0, 6, 0, "Layers of the wall below the ground");
        add("WALL", "crest", "Top", SHAPE, Type.ENUM, 0, 3, 2, "What the top looks like. From 3 blocks width on there is a walkway behind the battlements", "Plain", "Trim", "Battlements", "Battlements on both sides");
        add("WALL", "out", "Outer side", SHAPE, Type.ENUM, 0, 1, 0, "Seen from the first point towards the last", "Left", "Right");
        add("WALL", "buttress", "Buttress every", SHAPE, Type.INT, 0, 32, 0, "Supports on both sides, 0 = none");
        add("FENCE", "post", "Post every", SHAPE, Type.INT, 0, 24, 4, "0 = no posts");
        add("FENCE", "postUp", "Posts higher by", SHAPE, Type.INT, 0, 4, 1, "How far the posts stand above the fence");
        add("FENCE", "uneven", "Uneven top", SHAPE, Type.PCT, 0, 1, 0, "Some spots higher, some lower");
        add("RIVER", "banks", "Banks", SHAPE, Type.INT, 0, 12, 3, "How wide the banks are on both sides");
        add("RIVER", "lined", "Built sides", SHAPE, Type.BOOL, 0, 1, 0, "Straight walls instead of natural banks: canals and moats");
        add("RIVER", "stony", "Stones", SHAPE, Type.PCT, 0, 1, 0.15, "Boulders in the water and on the banks");
        add("RIVER", "reeds", "Water plants", SHAPE, Type.PCT, 0, 1, 0.3, "Seagrass, lily pads, sugar cane");
        add("BRIDGE", "under", "Under the deck", SHAPE, Type.ENUM, 0, 2, 0, "What is under the deck", "Open", "Arches", "Solid");
        add("BRIDGE", "railing", "Railing", SHAPE, Type.INT, 0, 3, 1, "Height of the railing, 0 = none");
        add("BRIDGE", "channel", "Water on top", SHAPE, Type.BOOL, 0, 1, 0, "An aqueduct: water runs over the bridge");
        add("BRIDGE", "covered", "Roof", SHAPE, Type.BOOL, 0, 1, 0, "A gabled roof over the whole bridge");
        add("RAIL", "power", "Powered every", SHAPE, Type.INT, 0, 38, 24, "With a redstone block below. 0 = only normal rails");
        add("RAIL", "sleepers", "Sleepers", SHAPE, Type.BOOL, 0, 1, 1, "Wood across the ballast, every second block");
        add("TUNNEL", "form", "Form", SHAPE, Type.ENUM, 0, 2, 1, "Shape of the tube", "Square", "Arched", "Round");
        add("TUNNEL", "lining", "Walls", SHAPE, Type.BOOL, 0, 1, 1, "Puts blocks on the walls and the ceiling. Off: only digs the tunnel");
        add("TUNNEL", "frames", "Frame every", SHAPE, Type.INT, 0, 24, 6, "Supports like in a mine, 0 = none");
        add("TUNNEL", "gutter", "Water channel", SHAPE, Type.BOOL, 0, 1, 0, "Water in the middle of the floor, like a sewer");
        add("ROW", "turned", "Turn with the line", SHAPE, Type.BOOL, 0, 1, 1, "The builds follow the direction of the line (quarter turns)");
        add("ROW", "face", "Turn by", SHAPE, Type.INT, 0, 3, 0, "Turns every build by this many quarter turns");
        add("ROW", "anyTurn", "Random turn", SHAPE, Type.BOOL, 0, 1, 0, "Every build is turned another way (trees, rocks)");
        add("ROW", "lift", "Higher by", SHAPE, Type.INT, -16, 16, 0, "Raises or sinks the builds");
        // ---- on slopes
        add("PATH ROAD RAIL", "carry", "Valley side", SLOPE, Type.ENUM, 0, 2, 0, "What holds the way where it stands out of a steep slope", "Support wall", "Wooden posts", "Earth");
        add("PATH ROAD RAIL", "guard", "Railing at drops", SLOPE, Type.BOOL, 0, 1, 1, "A railing on the side where it goes down 4 blocks or more");
        // ---- bridges
        add("PATH ROAD RAIL", "over", "Bridges", BRIDGES, Type.BOOL, 0, 1, 1, "Builds a bridge over water and gaps by itself");
        add("PATH ROAD RAIL BRIDGE", "bridge", "Design", BRIDGES, Type.ENUM, 0, Bridges.NAMES.length - 1, 0, "What the bridges look like. One bridge of a path can be different: right click it, or a point near it", Bridges.NAMES);
        String[] sets = Bridges.sets();
        add("PATH ROAD RAIL BRIDGE", "bridgeOf", "Made of", BRIDGES, Type.ENUM, 0, sets.length - 1, 0, "Blocks that go together. Below you can choose every part yourself", sets);
        // ---- edges
        add("PATH ROAD RAIL", "edge", "Edge width", EDGE, Type.INT, 0, 4, 1, "A strip along both sides, 0 = none");
        add("PATH ROAD", "edgeUp", "Edge height", EDGE, Type.ENUM, 0, 2, 0, "Flat in the ground or raised", "Flat", "Slabs", "Blocks");
        add("PATH ROAD", "edgeCover", "Closed edge", EDGE, Type.PCT, 0, 1, 0.6, "Below 100 % the edge has gaps");
        add("ROAD", "line", "Middle line", EDGE, Type.ENUM, 0, 2, 0, "A line in the middle of the road", "None", "Closed", "Dashed");
        // ---- beside
        add("PATH ROAD RAIL RIVER", "deco", "Plants beside", BESIDE, Type.PCT, 0, 1, 0.25, "How many plants, bushes and stones grow beside it");
        add("PATH ROAD RAIL RIVER", "decoW", "How far", BESIDE, Type.INT, 1, 10, 3, "How far from the edge they grow");
        add("PATH ROAD RAIL WALL BRIDGE TUNNEL", "lights", "Light every", BESIDE, Type.INT, 0, 48, 12, "Distance of the lights, 0 = none");
        add("PATH ROAD RAIL BRIDGE", "lightSide", "Lights stand", BESIDE, Type.ENUM, 0, 3, 0, "On which side the lights are", "Left and right in turn", "On both sides", "Left", "Right");
        String[] lamps = new String[LAMPS.length];
        for (int i = 0; i < lamps.length; i++) lamps[i] = LAMPS[i][0];
        add("PATH ROAD RAIL", "lamp", "Lamp", BESIDE, Type.ENUM, 0, LAMPS.length - 1, 0, "What the lights look like", lamps);
        // ---- towers and gates
        add("WALL", "towers", "Tower every", TOWERS, Type.INT, 0, 160, 0, "0 = no towers by distance");
        add("WALL", "towerAt", "Tower per point", TOWERS, Type.BOOL, 0, 1, 1, "A tower on each clicked point (not where a gate is)");
        add("WALL", "towerR", "Tower size", TOWERS, Type.INT, 2, 12, 3, "From the middle to the wall");
        add("WALL", "towerUp", "Tower higher by", TOWERS, Type.INT, 0, 32, 5, "How far the towers stand above the wall");
        add("WALL", "towerForm", "Tower form", TOWERS, Type.ENUM, 0, 1, 0, "Floor plan of the towers", "Round", "Square");
        add("WALL", "towerRoof", "Tower roof", TOWERS, Type.BOOL, 0, 1, 0, "A pointed roof instead of open battlements");
        add("WALL FENCE", "gateW", "Gate width", TOWERS, Type.INT, 1, 11, 3, "Aim at a point and press H: the wall opens there");
    }

    public static List<Opt> opts(Kind k) {
        List<Opt> l = new ArrayList<>();
        for (Opt o : OPTS.values()) if (o.fits(k)) l.add(o);
        return l;
    }

    public static Opt opt(String key) { return OPTS.get(key); }

    public static String[] designs() { return Bridges.NAMES; }
    public static String designTip(int i) { return i < 0 || i >= Bridges.TIPS.length ? "" : Bridges.TIPS[i]; }

    /** In which group of options a role's blocks are chosen ("" = with all the others). */
    public static String groupOf(Kind k, String role) {
        if (k != Kind.PATH && k != Kind.ROAD && k != Kind.RAIL) return "";
        return role.equals("wall") ? SLOPE : Bridges.ROLES.contains(role) ? BRIDGES : "";
    }

    static Double kindDefault(Kind k, String key) {
        return switch (k) {
            case ROAD -> switch (key) { case "width" -> 5.0; case "height" -> 1.0; case "rough" -> 0.0; case "edgeCover" -> 1.0; case "deco" -> 0.1; case "lights" -> 14.0; case "lightSide" -> 1.0; case "climb" -> 4.0; default -> null; };
            case WALL -> switch (key) { case "height" -> 1.0; case "trees" -> 0.0; case "lights" -> 0.0; default -> null; };
            case FENCE -> switch (key) { case "width" -> 1.0; case "h" -> 1.0; default -> null; };
            case RIVER -> switch (key) { case "width" -> 7.0; case "rough" -> 0.4; case "vary" -> 0.35; default -> null; };
            case BRIDGE -> switch (key) { case "bridge" -> 1.0; case "lights" -> 0.0; case "lightSide" -> 1.0; default -> null; };
            case RAIL -> switch (key) { case "climb" -> 5.0; case "guard" -> 0.0; case "height" -> 1.0; case "smooth" -> 14.0; case "edge" -> 0.0; case "deco" -> 0.05; case "lights" -> 0.0; case "trees" -> 0.0; default -> null; };
            case TUNNEL -> switch (key) { case "h" -> 4.0; case "lights" -> 10.0; default -> null; };
            default -> null;
        };
    }

    // ------------------------------------------------------------------ styles
    public record Style(String id, String name, Kind kind, Map<String, Double> values, Map<String, String> blocks) {}

    private static final Map<String, Style> STYLES = new LinkedHashMap<>();

    /** "gravel 5, andesite 3" -> an inline mix ("~" in front: in patches, "^": from bottom to top). */
    static String mix(String s) {
        s = s.trim();
        int pattern = s.startsWith("~") ? 1 : s.startsWith("^") ? 2 : 0;
        if (pattern > 0) s = s.substring(1).trim();
        StringBuilder b = new StringBuilder("=").append(pattern).append(';');
        boolean first = true;
        for (String part : s.split(",")) {
            String[] q = part.trim().split(" ");
            if (!first) b.append(',');
            first = false;
            b.append(q[0].contains(":") ? q[0] : "minecraft:" + q[0]).append('*').append(q.length > 1 ? q[1] : "10");
        }
        return b.toString();
    }

    private static void style(Kind k, String id, String name, String values, String blocks) {
        Map<String, Double> v = new LinkedHashMap<>();
        for (String p : values.split(",")) {
            if (p.isBlank()) continue;
            int e = p.indexOf('=');
            String key = p.substring(0, e).trim(), val = p.substring(e + 1).trim();
            if (OPTS.get(key) == null) throw new IllegalArgumentException(id + ": " + key);
            v.put(key, key.equals("lamp") ? lamp(val.replace(';', ',')) : Double.parseDouble(val));   // lamp names have a comma: written with ";"
        }
        Map<String, String> b = new LinkedHashMap<>();
        for (String p : blocks.split("\\|")) {
            if (p.isBlank()) continue;
            int e = p.indexOf(':');
            b.put(p.substring(0, e).trim(), mix(p.substring(e + 1)));
        }
        STYLES.put(id, new Style(id, name, k, v, b));
    }

    static {
        String wild = "short_grass 12, tall_grass 3, fern 3, dandelion 2, poppy 2, oxeye_daisy 2, cornflower 1";
        // ---------------------------------------------------------------- paths
        Kind k = Kind.PATH;
        style(k, "country_lane", "Country lane", "width=3,lamp=Oak post with lantern",
                "main: ~dirt_path 7, coarse_dirt 2, gravel 2 | edge: coarse_dirt 5, dirt_path 2, rooted_dirt 2 | plants: " + wild + " | deck: oak_planks | rail: oak_fence | fill: dirt");
        style(k, "forest_trail", "Forest trail", "width=2,rough=0.55,vary=0.4,edgeCover=0.7,deco=0.45,decoW=4,lights=0,lamp=Spruce; hanging lantern",
                "main: ~podzol 5, coarse_dirt 4, rooted_dirt 3, dirt_path 2 | edge: podzol 4, moss_block 4, coarse_dirt 2 | plants: fern 10, large_fern 4, short_grass 5, moss_carpet 5, mossy_cobblestone 1, spruce_leaves 1, lily_of_the_valley 1 | deck: spruce_planks | rail: spruce_fence | fill: dirt");
        style(k, "gravel_walk", "Gravel walk", "width=3,rough=0.15,edgeCover=0.9,lamp=Torch on a stone post",
                "main: gravel 7, andesite 2, stone 1 | edge: cobblestone 6, andesite 3, mossy_cobblestone 1 | plants: " + wild + " | deck: stone_bricks | rail: cobblestone_wall | fill: gravel");
        style(k, "cobbled_way", "Cobbled way", "width=3,rough=0.35,edgeCover=0.5,lamp=Stone lamp post",
                "main: cobblestone 6, andesite 3, stone 2, mossy_cobblestone 2, gravel 1 | edge: mossy_cobblestone 4, coarse_dirt 3, moss_block 2 | plants: " + wild + " | deck: stone_bricks 4, cracked_stone_bricks 1 | rail: cobblestone_wall | fill: cobblestone");
        style(k, "stepping_stones", "Stepping stones", "width=3,cover=0.5,rough=0.4,edge=0,deco=0.4,lights=0,steps=0",
                "main: ~stone 4, andesite 3, smooth_stone 2, mossy_cobblestone 2 | plants: " + wild + " | deck: stone | rail: stone_brick_wall | fill: dirt");
        style(k, "garden_path", "Garden path", "bridge=10,width=3,rough=0,vary=0,edge=1,edgeUp=2,edgeCover=1,deco=0.5,decoW=2,lamp=Lantern on the ground",
                "main: bricks 6, mud_bricks 3, granite 1 | edge: oak_leaves 5, azalea_leaves 3, flowering_azalea_leaves 2 | plants: red_tulip 3, pink_tulip 3, white_tulip 3, allium 3, azure_bluet 3, lily_of_the_valley 2, peony 1, rose_bush 1 | deck: bricks | rail: brick_wall | fill: dirt");
        style(k, "mossy_ruin", "Overgrown ruin path", "bridge=4,width=4,rough=0.5,cover=0.85,edgeCover=0.5,deco=0.4,lights=16,lamp=Candles on a stone",
                "main: mossy_stone_bricks 5, stone_bricks 3, cracked_stone_bricks 2, moss_block 3, mossy_cobblestone 2 | edge: moss_block 5, mossy_cobblestone 3 | plants: moss_carpet 8, fern 5, short_grass 5, azalea 2, flowering_azalea 1, mossy_cobblestone 2 | deck: mossy_stone_bricks | rail: mossy_stone_brick_wall | fill: cobblestone");
        style(k, "desert_trail", "Desert trail", "width=3,rough=0.4,deco=0.12,lights=16,lamp=Sandstone lamp",
                "main: ~smooth_sandstone 5, sandstone 3, cut_sandstone 2, sand 3 | edge: sand 5, sandstone 3 | plants: dead_bush 10, sandstone_wall 1, cactus 1 | deck: cut_sandstone | rail: sandstone_wall | fill: sandstone");
        style(k, "red_sand_trail", "Red canyon trail", "width=3,rough=0.4,deco=0.12,lights=16,lamp=Torch on a stone post",
                "main: ~smooth_red_sandstone 4, red_sandstone 3, terracotta 3, orange_terracotta 2 | edge: red_sand 5, terracotta 3 | plants: dead_bush 10, red_sandstone_wall 1 | deck: cut_red_sandstone | rail: red_sandstone_wall | fill: red_sandstone");
        style(k, "snow_trail", "Snowy trail", "width=3,rough=0.4,deco=0.12,lights=12,lamp=Spruce; hanging lantern",
                "main: ~gravel 4, snow_block 3, coarse_dirt 3, stone 2 | edge: snow_block 6, packed_ice 1 | plants: spruce_leaves 3, cobblestone 2, fern 3 | deck: spruce_planks | rail: spruce_fence | fill: gravel");
        style(k, "cherry_walk", "Cherry walk", "bridge=10,width=3,rough=0.2,deco=0.6,decoW=4,edgeCover=0.8,lights=12,lamp=Cherry; hanging lantern",
                "main: ~diorite 3, calcite 3, polished_diorite 2, gravel 2 | edge: pink_terracotta 2, dirt_path 5, coarse_dirt 2 | plants: pink_petals 14, short_grass 4, cherry_leaves 1, pink_tulip 2 | deck: cherry_planks | rail: cherry_fence | fill: dirt");
        style(k, "boardwalk", "Boardwalk", "carry=1,bridge=13,width=3,rough=0,vary=0,edge=0,deco=0.2,lights=10,lamp=Oak post with lantern,height=1,shoulder=0",
                "main: spruce_planks 6, oak_planks 2, stripped_spruce_wood 2 | plants: " + wild + " | deck: spruce_planks | rail: spruce_fence | fill: spruce_wood");
        style(k, "bamboo_walk", "Jungle boards", "carry=1,bridge=6,width=2,rough=0.1,edgeCover=0.6,deco=0.5,decoW=4,lights=12,lamp=Bamboo torch",
                "main: bamboo_planks 5, bamboo_mosaic 3, jungle_planks 2 | edge: moss_block 4, podzol 3 | plants: fern 6, large_fern 3, jungle_leaves 2, melon 1, short_grass 6 | deck: bamboo_planks | rail: bamboo_fence | fill: dirt");
        style(k, "mud_track", "Swamp track", "carry=1,width=3,rough=0.6,deco=0.3,lights=14,lamp=Dark oak; hanging lantern",
                "main: ~mud 4, packed_mud 4, muddy_mangrove_roots 2, coarse_dirt 2 | edge: mud 4, moss_block 3 | plants: fern 5, blue_orchid 3, moss_carpet 4, mangrove_roots 1, short_grass 5 | deck: mangrove_planks | rail: mangrove_fence | fill: packed_mud");
        style(k, "gloomy_trail", "Gloomy trail", "bridge=6,width=2,rough=0.6,vary=0.4,deco=0.3,lights=14,lamp=Dark oak; soul lantern",
                "main: ~coarse_dirt 4, soul_soil 3, podzol 3, gray_terracotta 1, gravel 2 | edge: podzol 4, coarse_dirt 3, tuff 1 | plants: dead_bush 6, fern 4, cobweb 1, bone_block 1, wither_rose 1, dark_oak_leaves 2 | deck: dark_oak_planks | rail: dark_oak_fence | fill: coarse_dirt");
        style(k, "deepslate_path", "Deepslate path", "width=3,rough=0.2,deco=0.1,lights=12,lamp=Deepslate lamp",
                "main: cobbled_deepslate 4, polished_deepslate 3, deepslate_tiles 3, deepslate 2 | edge: tuff 4, cobbled_deepslate 3 | plants: moss_carpet 5, tuff_wall 1, short_grass 5 | deck: deepslate_bricks | rail: deepslate_brick_wall | fill: cobbled_deepslate");
        style(k, "copper_walk", "Copper walk", "width=3,rough=0,vary=0,edgeCover=1,deco=0.15,lights=12,lamp=Stone lamp post",
                "main: waxed_cut_copper 4, waxed_exposed_cut_copper 4, waxed_weathered_cut_copper 3, waxed_oxidized_cut_copper 2 | edge: polished_tuff 6, tuff_bricks 3 | plants: " + wild + " | deck: waxed_weathered_cut_copper | rail: tuff_brick_wall | fill: tuff");
        style(k, "nether_path", "Nether path", "bridge=11,width=4,rough=0.35,deco=0.15,lights=12,lamp=Soul lantern",
                "main: polished_blackstone 3, blackstone 4, polished_blackstone_bricks 3, basalt 1, magma_block 1 | edge: basalt 4, blackstone 3, gilded_blackstone 1 | plants: crimson_roots 6, crimson_fungus 2, blackstone_wall 2 | deck: polished_blackstone_bricks | rail: polished_blackstone_brick_wall | fill: blackstone");
        style(k, "crimson_way", "Crimson way", "bridge=8,width=3,rough=0.3,deco=0.3,lights=12,lamp=Shroomlight pole",
                "main: ~crimson_planks 4, nether_wart_block 2, crimson_nylium 3, netherrack 2 | edge: crimson_nylium 4, netherrack 2 | plants: crimson_roots 8, crimson_fungus 3, nether_wart_block 1 | deck: crimson_planks | rail: crimson_fence | fill: netherrack");
        style(k, "end_walk", "End walk", "width=3,rough=0.1,deco=0,lights=10,lamp=End rod",
                "main: end_stone_bricks 6, end_stone 3, purpur_block 1 | edge: purpur_block 4, purpur_pillar 2 | deck: end_stone_bricks | rail: end_stone_brick_wall | fill: end_stone");
        style(k, "reef_walk", "Reef walk", "width=3,rough=0.1,deco=0.05,lights=10,lamp=Sea lantern pillar",
                "main: prismarine_bricks 5, prismarine 4, dark_prismarine 2 | edge: dark_prismarine 5, prismarine 2 | plants: prismarine_wall 1 | deck: prismarine_bricks | rail: prismarine_wall | fill: prismarine");
        // ---------------------------------------------------------------- roads
        k = Kind.ROAD;
        style(k, "town_street", "Town street", "bridge=4,width=5,edgeUp=1,lamp=Stone lamp post",
                "main: stone_bricks 5, andesite 4, cobblestone 3, stone 2 | edge: smooth_stone | line: polished_andesite | plants: " + wild + " | deck: stone_bricks | rail: stone_brick_wall | fill: cobblestone");
        style(k, "cart_road", "Cart road", "width=5,rough=0.4,ruts=1,edge=1,edgeCover=0.4,height=0,deco=0.35,lights=20,lightSide=0,lamp=Oak post with lantern",
                "main: ~dirt_path 6, coarse_dirt 4, gravel 1 | edge: coarse_dirt | plants: " + wild + " | deck: oak_planks | rail: oak_fence | fill: dirt");
        style(k, "old_highway", "Old highway", "width=7,rough=0.15,cover=0.96,edge=1,edgeUp=0,lamp=Stone lamp post",
                "main: smooth_stone 3, stone_bricks 4, polished_andesite 3, cracked_stone_bricks 2, mossy_stone_bricks 1 | edge: polished_andesite 3, chiseled_stone_bricks 1 | line: chiseled_stone_bricks | plants: " + wild + " | deck: stone_bricks | rail: stone_brick_wall | fill: stone");
        style(k, "brick_street", "Brick street", "width=5,edgeUp=1,lamp=Street lamp",
                "main: bricks 7, granite 2, polished_granite 2 | edge: stone_bricks | line: polished_granite | plants: " + wild + " | deck: bricks | rail: brick_wall | fill: stone");
        style(k, "asphalt", "Asphalt road", "bridge=8,width=7,edgeUp=1,line=2,deco=0,lights=16,lamp=Street lamp",
                "main: gray_concrete 8, gray_concrete_powder 1, black_concrete 1 | edge: smooth_stone | line: white_concrete | plants: short_grass | deck: gray_concrete | rail: iron_bars | fill: stone");
        style(k, "sandstone_avenue", "Sandstone avenue", "width=7,edgeUp=1,line=1,lamp=Sandstone lamp",
                "main: smooth_sandstone 6, cut_sandstone 3, sandstone 1 | edge: sandstone | line: orange_terracotta | plants: dead_bush | deck: cut_sandstone | rail: sandstone_wall | fill: sandstone");
        style(k, "deepslate_street", "Deepslate street", "width=5,edgeUp=1,lamp=Deepslate lamp",
                "main: deepslate_tiles 5, deepslate_bricks 4, polished_deepslate 2, cracked_deepslate_tiles 1 | edge: polished_deepslate | line: chiseled_deepslate | plants: moss_carpet | deck: deepslate_bricks | rail: deepslate_tile_wall | fill: cobbled_deepslate");
        style(k, "blackstone_road", "Blackstone road", "bridge=11,width=7,edgeUp=2,line=1,lamp=Soul lantern,deco=0",
                "main: polished_blackstone_bricks 6, blackstone 2, cracked_polished_blackstone_bricks 2 | edge: polished_blackstone | line: gilded_blackstone 1, polished_basalt 4 | deck: polished_blackstone_bricks | rail: polished_blackstone_wall | fill: blackstone");
        style(k, "quartz_promenade", "White promenade", "bridge=12,width=7,edgeUp=1,line=1,lamp=Quartz lamp,deco=0.2",
                "main: smooth_quartz 4, calcite 4, polished_diorite 4 | edge: quartz_block | line: light_gray_concrete | plants: azure_bluet 4, white_tulip 4, oak_leaves 2, short_grass 6 | deck: smooth_quartz | rail: diorite_wall | fill: diorite");
        style(k, "neon_lane", "Neon lane", "bridge=12,width=7,edgeUp=2,line=2,lamp=Light strip,deco=0,lights=10",
                "main: light_gray_concrete 6, polished_andesite 2 | edge: gray_concrete | line: verdant_froglight | deck: light_gray_concrete | rail: cyan_stained_glass_pane | fill: gray_concrete");
        // ---------------------------------------------------------------- walls
        k = Kind.WALL;
        String stone = "~stone_bricks 8, cobblestone 3, andesite 2, cracked_stone_bricks 2, stone 2";
        style(k, "city_wall", "City wall", "width=4,h=8,crest=2,foot=1,towerR=4,buttress=0",
                "body: " + stone + " | foot: cobblestone 5, mossy_cobblestone 2, stone 2 | walk: spruce_planks | crest: stone_bricks | light: lantern | roof: spruce_planks 3, dark_oak_planks 1");
        style(k, "castle_wall", "Castle wall", "width=5,h=14,crest=3,foot=2,towerR=5,towerUp=8,buttress=12",
                "body: " + stone + " | foot: cobblestone 5, stone 3, cobbled_deepslate 2 | walk: polished_andesite | crest: stone_bricks 4, cracked_stone_bricks 1 | light: lantern | roof: deepslate_tiles");
        style(k, "town_wall", "Small town wall", "width=2,h=5,crest=2,foot=0,towerR=3,towerUp=3,towerRoof=1",
                "body: cobblestone 5, stone 3, andesite 3 | foot: cobblestone | walk: oak_planks | crest: cobblestone | light: lantern | roof: oak_planks 3, spruce_planks 2");
        style(k, "ruined_wall", "Overgrown ruin", "width=3,h=6,crest=0,foot=1,towerAt=0",
                "body: ~mossy_stone_bricks 6, stone_bricks 3, cracked_stone_bricks 4, mossy_cobblestone 5, cobblestone 2 | foot: mossy_cobblestone 5, cobblestone 2, moss_block 2 | walk: mossy_stone_bricks | crest: mossy_stone_bricks 4, cobblestone 2 | light: lantern | roof: mossy_cobblestone");
        style(k, "sandstone_wall", "Desert fortress", "width=4,h=9,crest=3,foot=2,towerForm=1,towerR=4",
                "body: ~sandstone 5, smooth_sandstone 5, cut_sandstone 3 | foot: sandstone 4, smooth_sandstone 2 | walk: cut_sandstone | crest: cut_sandstone 4, chiseled_sandstone 1 | light: lantern | roof: orange_terracotta");
        style(k, "red_wall", "Canyon fortress", "width=4,h=9,crest=3,foot=2,towerForm=1,towerR=4",
                "body: ~red_sandstone 5, smooth_red_sandstone 4, terracotta 3 | foot: terracotta 4, brown_terracotta 2 | walk: cut_red_sandstone | crest: cut_red_sandstone | light: lantern | roof: brown_terracotta");
        style(k, "great_wall", "Great wall", "width=6,h=9,crest=3,foot=2,towers=48,towerAt=0,towerForm=1,towerR=5,towerUp=4",
                "body: ^stone 6, stone_bricks 6, mud_bricks 5, bricks 1 | foot: stone 4, andesite 3 | walk: mud_bricks 3, stone_bricks 2 | crest: stone_bricks 3, mud_bricks 2 | light: lantern | roof: dark_oak_planks");
        style(k, "deepslate_wall", "Dark keep", "width=4,h=11,crest=3,foot=2,towerR=4,towerUp=8,towerRoof=1",
                "body: ~deepslate_bricks 6, deepslate_tiles 3, cobbled_deepslate 3, cracked_deepslate_bricks 1 | foot: cobbled_deepslate 4, deepslate 2, tuff 1 | walk: polished_deepslate | crest: deepslate_tiles | light: soul_lantern | roof: dark_prismarine");
        style(k, "blackstone_wall", "Blackstone rampart", "width=5,h=10,crest=3,foot=2,towerForm=1,towerR=4,buttress=10",
                "body: ~polished_blackstone_bricks 6, blackstone 4, cracked_polished_blackstone_bricks 2, basalt 1 | foot: blackstone 4, basalt 2 | walk: polished_blackstone | crest: polished_blackstone_bricks 5, gilded_blackstone 1 | light: soul_lantern | roof: nether_bricks");
        style(k, "nether_brick_wall", "Nether fortress", "width=5,h=10,crest=3,foot=1,towerForm=1,towerR=4",
                "body: ~nether_bricks 9, cracked_nether_bricks 2, red_nether_bricks 1 | foot: blackstone 3, nether_bricks 2 | walk: nether_bricks | crest: red_nether_bricks | light: lantern | roof: red_nether_bricks");
        style(k, "sea_wall", "Sea wall", "width=5,h=7,crest=1,foot=3,towerAt=0,buttress=8",
                "body: ~prismarine 4, prismarine_bricks 4, dark_prismarine 3, stone_bricks 2 | foot: dark_prismarine 3, stone 3, cobblestone 2 | walk: dark_prismarine | crest: prismarine_bricks | light: sea_lantern | roof: dark_prismarine");
        style(k, "white_wall", "White city", "width=4,h=10,crest=3,foot=1,towerR=4,towerRoof=1,towerUp=8",
                "body: ~calcite 5, quartz_bricks 4, polished_diorite 3, diorite 2 | foot: polished_andesite 4, stone_bricks 2 | walk: smooth_quartz | crest: quartz_bricks | light: lantern | roof: blue_terracotta 3, cyan_terracotta 1");
        style(k, "log_wall", "Log stockade", "width=2,h=6,crest=2,foot=0,towerForm=1,towerR=3,towerUp=3",
                "body: spruce_log 6, stripped_spruce_log 2 | foot: cobblestone | walk: spruce_planks | crest: spruce_log | light: lantern | roof: spruce_planks");
        // ---------------------------------------------------------------- fences and hedges
        k = Kind.FENCE;
        style(k, "oak_fence", "Oak fence", "", "body: oak_fence | post: oak_log | cap: lantern");
        style(k, "spruce_rail", "Pasture fence", "post=3,postUp=0", "body: spruce_fence | post: stripped_spruce_log | cap: air");
        style(k, "dark_fence", "Dark oak fence", "h=2,post=5", "body: dark_oak_fence | post: dark_oak_log | cap: lantern");
        style(k, "cherry_fence", "Cherry fence", "post=4", "body: cherry_fence | post: cherry_log | cap: pink_petals 1, lantern 1");
        style(k, "bamboo_fence", "Bamboo fence", "h=2,post=4", "body: bamboo_fence | post: bamboo_block | cap: air");
        style(k, "hedge", "Hedge", "width=1,h=2,post=0", "body: oak_leaves 6, azalea_leaves 3");
        style(k, "flower_hedge", "Flowering hedge", "width=2,h=2,post=0,uneven=0.4", "body: ~azalea_leaves 5, flowering_azalea_leaves 5, oak_leaves 2");
        style(k, "cherry_hedge", "Cherry hedge", "width=2,h=3,post=0,uneven=0.5", "body: cherry_leaves");
        style(k, "tall_hedge", "Maze hedge", "width=2,h=4,post=0", "body: spruce_leaves 3, oak_leaves 5, dark_oak_leaves 3");
        style(k, "palisade", "Palisade", "h=4,post=0,uneven=0.6", "body: spruce_log 5, stripped_spruce_log 2, dark_oak_log 1");
        style(k, "garden_wall", "Garden wall", "post=5", "body: cobblestone_wall 4, mossy_cobblestone_wall 1 | post: cobblestone | cap: lantern");
        style(k, "brick_wall", "Brick garden wall", "h=2,post=5", "body: bricks | post: stone_bricks | cap: stone_brick_wall | top: brick_slab");
        style(k, "stone_wall", "Stone wall with pillars", "h=2,post=6", "body: stone_brick_wall | post: chiseled_stone_bricks 1, stone_bricks 2 | cap: lantern");
        style(k, "iron_railing", "Iron railing", "h=2,post=5", "body: iron_bars | post: polished_andesite | cap: lantern");
        style(k, "nether_fence", "Nether brick fence", "h=2,post=5", "body: nether_brick_fence | post: nether_bricks | cap: soul_lantern");
        style(k, "glass_fence", "Glass barrier", "h=2,post=6,postUp=0", "body: light_blue_stained_glass_pane | post: light_gray_concrete | cap: air");
        // ---------------------------------------------------------------- rivers
        k = Kind.RIVER;
        String reeds = "short_grass 8, tall_grass 4, fern 3, blue_orchid 1, sugar_cane 5";
        style(k, "river", "Natural river", "width=9,depth=4", "water: water | bed: ~sand 4, gravel 4, clay 1, dirt 2 | bank: ~sand 3, coarse_dirt 2, gravel 2, grass_block 3 | plants: " + reeds + " | wet: seagrass 8, lily_pad 2 | stones: stone 3, andesite 2, mossy_cobblestone 2");
        style(k, "brook", "Brook", "width=3,depth=1,banks=1,vary=0.4,stony=0.2", "water: water | bed: gravel 5, stone 2, sand 2, clay 1 | bank: gravel 3, coarse_dirt 3, moss_block 2 | plants: " + reeds + " | wet: seagrass 3, lily_pad 1 | stones: mossy_cobblestone 3, cobblestone 2");
        style(k, "mountain_stream", "Mountain stream", "width=5,depth=2,banks=2,stony=0.55,reeds=0.05,level=1", "water: water | bed: stone 5, gravel 4, andesite 3 | bank: ~stone 4, andesite 3, gravel 4, tuff 1 | plants: fern 3, short_grass 5 | wet: seagrass | stones: stone 4, andesite 3, cobblestone 2, tuff 2");
        style(k, "swamp_creek", "Swamp creek", "width=7,depth=2,banks=3,vary=0.6,rough=0.7,reeds=0.7", "water: water | bed: mud 6, clay 2, dirt 2 | bank: ~mud 5, muddy_mangrove_roots 2, moss_block 3 | plants: blue_orchid 3, fern 5, sugar_cane 4, moss_carpet 4 | wet: lily_pad 7, seagrass 4 | stones: mangrove_roots 2, mossy_cobblestone 2");
        style(k, "tropic_river", "Tropical river", "width=11,depth=4,banks=4,reeds=0.4", "water: water | bed: sand 8, sandstone 2 | bank: sand | plants: sugar_cane 6, fern 3, jungle_leaves 1 | wet: seagrass 6, lily_pad 1 | stones: sandstone 3, prismarine 1");
        style(k, "canal", "Canal", "width=7,depth=3,lined=1,level=1,rough=0,vary=0,stony=0,reeds=0.05,deco=0", "water: water | bed: stone_bricks 4, mossy_stone_bricks 2, gravel 2 | bank: stone_bricks 5, polished_andesite 2, mossy_stone_bricks 1 | plants: short_grass | wet: lily_pad 1, seagrass 3 | stones: stone");
        style(k, "moat", "Castle moat", "width=9,depth=5,lined=1,level=2,rough=0.1,vary=0,stony=0.05,reeds=0.2,deco=0,flow=0", "water: water | bed: mud 3, gravel 3, clay 2 | bank: ~cobblestone 4, mossy_cobblestone 4, stone 3 | plants: short_grass | wet: lily_pad 4, seagrass 4 | stones: mossy_cobblestone");
        style(k, "frozen_river", "Frozen river", "width=9,depth=2,reeds=0,stony=0.1,deco=0.05", "water: ice 6, packed_ice 2 | bed: gravel 4, stone 2 | bank: ~snow_block 5, gravel 2, packed_ice 1 | plants: fern 2, spruce_leaves 1 | stones: blue_ice 2, stone 2");
        style(k, "lava_river", "Lava river", "width=7,depth=2,reeds=0,stony=0.25,deco=0.05", "water: lava | bed: magma_block 3, basalt 3, blackstone 3 | bank: ~blackstone 4, basalt 4, magma_block 1, netherrack 2 | plants: crimson_roots | stones: basalt 3, blackstone 3, obsidian 1");
        style(k, "dry_bed", "Dry riverbed", "width=9,depth=2,reeds=0,stony=0.5,deco=0.1", "water: air | bed: ~gravel 5, sand 3, coarse_dirt 3, stone 1 | bank: coarse_dirt 4, gravel 3, sand 2 | plants: dead_bush 5, short_grass 3 | stones: stone 3, andesite 3, cobblestone 2");
        // ---------------------------------------------------------------- bridges
        k = Kind.BRIDGE;
        style(k, "footbridge", "Wooden footbridge", "width=3,rise=2,piers=8,lights=8", "deck: spruce_planks 4, oak_planks 1 | side: stripped_spruce_wood | rail: spruce_fence | pier: spruce_log");
        style(k, "stone_arch", "Stone arch bridge", "width=5,rise=3,piers=14,under=1,railing=1", "deck: stone_bricks 4, andesite 2, cobblestone 2 | side: ~stone_bricks 5, cobblestone 3, mossy_stone_bricks 1 | rail: stone_brick_wall | pier: stone_bricks 3, cobblestone 2 | roof: spruce_planks");
        style(k, "rope_bridge", "Rope bridge", "width=2,rise=-3,piers=0,railing=1", "deck: spruce_slab 5, oak_slab 1 | rail: spruce_fence | pier: spruce_log");
        style(k, "viaduct", "Brick viaduct", "width=6,rise=0,piers=12,under=1,railing=1", "deck: gravel 3, stone_bricks 4 | side: ~bricks 7, granite 2 | rail: brick_wall | pier: bricks 5, stone_bricks 1");
        style(k, "aqueduct", "Aqueduct", "width=5,rise=0,piers=10,under=1,railing=1,channel=1", "deck: smooth_sandstone 3, sandstone 3 | side: ~sandstone 5, smooth_sandstone 4, cut_sandstone 2 | rail: cut_sandstone | pier: sandstone 3, smooth_sandstone 3");
        style(k, "moon_bridge", "Garden moon bridge", "width=3,rise=5,piers=0,railing=1", "deck: cherry_planks | side: mangrove_planks | rail: mangrove_fence | pier: mangrove_log");
        style(k, "covered_bridge", "Covered bridge", "width=5,rise=0,piers=12,railing=1,covered=1,lights=6", "deck: oak_planks 3, spruce_planks 1 | side: stripped_oak_wood | rail: oak_fence | pier: cobblestone | roof: spruce_planks");
        style(k, "trestle", "Trestle bridge", "width=4,rise=0,piers=5,railing=1", "deck: dark_oak_planks | side: stripped_dark_oak_wood | rail: dark_oak_fence | pier: dark_oak_log");
        style(k, "modern_bridge", "Modern bridge", "width=7,rise=1,piers=20,railing=1,lights=10", "deck: gray_concrete | side: white_concrete 4, light_gray_concrete 1 | rail: light_blue_stained_glass_pane | pier: light_gray_concrete");
        style(k, "dark_bridge", "Fortress bridge", "width=5,rise=0,piers=12,under=1,railing=1,lights=12", "deck: polished_blackstone_bricks 4, blackstone 1 | side: ~polished_blackstone_bricks 4, blackstone 3, basalt 1 | rail: polished_blackstone_brick_wall | pier: blackstone 3, polished_blackstone_bricks 3");
        // ---------------------------------------------------------------- railways
        k = Kind.RAIL;
        style(k, "gravel_track", "Gravel track", "width=3", "main: gravel 6, andesite 2, stone 1 | sleeper: spruce_planks | plants: short_grass 6, fern 1 | deck: oak_planks | rail: oak_fence | fill: gravel");
        style(k, "mine_track", "Mine track", "width=3,edge=0,deco=0,lights=0", "main: cobblestone 3, stone 3, gravel 3, coarse_dirt 2 | sleeper: oak_planks | deck: oak_planks | rail: oak_fence | fill: cobblestone");
        style(k, "stone_line", "Stone railway", "width=5,edge=0,lights=16,lamp=Stone lamp post", "main: stone_bricks 4, andesite 2, gravel 2 | sleeper: dark_oak_planks | deck: stone_bricks | rail: stone_brick_wall | fill: stone_bricks");
        style(k, "metro_line", "Metro line", "width=5,edge=0,deco=0,lights=12,lamp=Street lamp", "main: smooth_stone 5, light_gray_concrete 3 | sleeper: gray_concrete | deck: smooth_stone | rail: iron_bars | fill: stone");
        style(k, "nether_line", "Nether line", "width=5,edge=0,deco=0,lights=12,lamp=Soul lantern", "main: polished_blackstone_bricks 4, blackstone 3 | sleeper: crimson_planks | deck: polished_blackstone_bricks | rail: polished_blackstone_wall | fill: blackstone");
        // ---------------------------------------------------------------- tunnels
        k = Kind.TUNNEL;
        style(k, "mine_gallery", "Mine gallery", "width=3,h=3,form=0,lining=0,frames=5,lights=10", "floor: cobblestone 3, stone 3, gravel 3, coarse_dirt 1 | beam: stripped_spruce_log 3, spruce_planks 1");
        style(k, "stone_tunnel", "Stone brick tunnel", "width=5,h=5,frames=8", "lining: ~stone_bricks 6, cobblestone 2, cracked_stone_bricks 1, mossy_stone_bricks 1 | floor: polished_andesite 3, stone_bricks 2 | beam: chiseled_stone_bricks 1, stone_bricks 3");
        style(k, "rough_cave", "Natural cave", "width=6,h=5,form=2,lining=0,frames=0,wander=2,lights=0", "floor: ~stone 4, gravel 3, andesite 3, dripstone_block 1");
        style(k, "deep_passage", "Deepslate passage", "width=5,h=5,frames=7", "lining: ~deepslate_bricks 6, cobbled_deepslate 3, deepslate_tiles 3 | floor: polished_deepslate 3, deepslate_tiles 3 | beam: polished_deepslate");
        style(k, "metro_tube", "Metro tube", "width=7,h=6,form=2,frames=8,lights=6", "lining: white_concrete 4, light_gray_concrete 1 | floor: smooth_stone | beam: gray_concrete");
        style(k, "sewer", "Sewer", "width=6,h=5,form=1,frames=0,gutter=1,lights=14", "lining: ~bricks 5, mossy_stone_bricks 3, stone_bricks 2, mud_bricks 2 | floor: stone_bricks 3, mossy_cobblestone 3, cobblestone 2 | beam: stone_bricks");
        style(k, "nether_tunnel", "Nether tunnel", "width=5,h=5,frames=6,lights=8", "lining: ~polished_blackstone_bricks 5, blackstone 3, nether_bricks 2 | floor: polished_blackstone | beam: polished_basalt");
        // ---------------------------------------------------------------- rows
        style(Kind.ROW, "row", "Blueprint in a row", "", "");
    }

    // ------------------------------------------------------------------ blocks that belong together
    private static final String[][] CUT = {{"_planks", ""}, {"bricks", "brick"}, {"tiles", "tile"}, {"_block", ""}, {"_wood", ""}, {"_log", ""}, {"_hyphae", ""}, {"_stem", ""}};

    /**
     * Another form of a block: "slab", "stairs", "fence", "wall", "trapdoor", "fence_gate" (of a fence), "log", "stripped"
     * (of planks), "full" (the whole block of a wall, fence, slab or stairs). Null when there is none.
     */
    static String variant(String id, String kind, java.util.function.Predicate<String> known) {
        List<String> names = new ArrayList<>();
        switch (kind) {
            case "fence_gate" -> { if (id.endsWith("_fence")) names.add(id + "_gate"); }
            case "log", "stripped" -> {
                String w = id.replace("minecraft:stripped_", "minecraft:");
                for (String e : new String[]{"_planks", "_fence", "_slab", "_stairs", "_wood", "_log", "_hyphae", "_stem", "_mosaic", "_block"}) if (w.endsWith(e)) { w = w.substring(0, w.length() - e.length()); break; }
                String p = kind.equals("stripped") ? w.replace("minecraft:", "minecraft:stripped_") : w;
                names.add(p + "_log"); names.add(p + "_stem");
                if (w.equals("minecraft:bamboo")) names.add(p + "_block");
            }
            case "full" -> {
                for (String e : new String[]{"_wall", "_fence", "_slab", "_stairs"}) if (id.endsWith(e)) {
                    String b = id.substring(0, id.length() - e.length());
                    names.add(b); names.add(b + "s"); names.add(b + "_planks"); names.add(b + "_block");
                }
                names.add(id);
            }
            default -> {
                names.add(id + "_" + kind);
                for (String[] c : CUT) if (id.endsWith(c[0])) names.add(id.substring(0, id.length() - c[0].length()) + c[1] + "_" + kind);
                String s = id.replace("minecraft:stripped_", "minecraft:");
                if (!s.equals(id)) for (String[] c : CUT) if (s.endsWith(c[0])) names.add(s.substring(0, s.length() - c[0].length()) + c[1] + "_" + kind);
                if (id.endsWith("_mosaic")) names.add(id.replace("_mosaic", "") + "_" + kind);
            }
        }
        for (String n : names) if (known.test(n)) return n;
        return null;
    }

    public static Style get(String id) {
        Style s = STYLES.get(id);
        return s == null ? STYLES.get("country_lane") : s;
    }

    public static List<Style> of(Kind k) {
        List<Style> l = new ArrayList<>();
        for (Style s : STYLES.values()) if (s.kind() == k) l.add(s);
        return l;
    }

    public static List<Style> all() { return new ArrayList<>(STYLES.values()); }

    /** Groups of options in panel order for a kind. */
    public static List<String> groups(Kind k) {
        List<String> l = new ArrayList<>();
        for (String g : Arrays.asList(LINE, SLOPE, BRIDGES, SHAPE, EDGE, BESIDE, TOWERS)) for (Opt o : OPTS.values()) if (o.fits(k) && o.group().equals(g)) { l.add(g); break; }
        return l;
    }
}
