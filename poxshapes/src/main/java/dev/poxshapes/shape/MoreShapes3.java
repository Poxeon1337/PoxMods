package dev.poxshapes.shape;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static dev.poxshapes.shape.MoreShapes.*;
import static dev.poxshapes.shape.ParamSpec.*;

/**
 * Roof for any floor plan (gable, hip, Dutch gable, mansard, gambrel, shed, saltbox, barrel, dome, spire, flat) and
 * more buildings: torii gate, pavilion, Ferris wheel, arena, greenhouse, hedge maze, dam, volcano, skyscraper, chimney.
 */
final class MoreShapes3 {
    private MoreShapes3() {}

    static final String ROOF = "Roofs & buildings", DECO = "Decoration & machines", NATURE = "Nature", CASTLE = "Castle";

    /** Floor plan of the roof being built (set by the worker like the text of the Text shape). */
    static final ThreadLocal<String> FOOT = ThreadLocal.withInitial(() -> "");

    static final String[] ROOF_STYLES = {"Gable", "Hip", "Dutch gable", "Mansard", "Gambrel", "Shed", "Saltbox", "Barrel", "Dome",
            "Spire", "Flat with rim"};

    /** Roof materials: name, stairs, slab, full block. */
    static final String[][] ROOF_MATS = {
            {"Spruce", "spruce_stairs", "spruce_slab", "spruce_planks"},
            {"Dark oak", "dark_oak_stairs", "dark_oak_slab", "dark_oak_planks"},
            {"Oak", "oak_stairs", "oak_slab", "oak_planks"},
            {"Birch", "birch_stairs", "birch_slab", "birch_planks"},
            {"Jungle", "jungle_stairs", "jungle_slab", "jungle_planks"},
            {"Acacia", "acacia_stairs", "acacia_slab", "acacia_planks"},
            {"Cherry", "cherry_stairs", "cherry_slab", "cherry_planks"},
            {"Mangrove", "mangrove_stairs", "mangrove_slab", "mangrove_planks"},
            {"Stone bricks", "stone_brick_stairs", "stone_brick_slab", "stone_bricks"},
            {"Deepslate tiles", "deepslate_tile_stairs", "deepslate_tile_slab", "deepslate_tiles"},
            {"Bricks", "brick_stairs", "brick_slab", "bricks"},
            {"Cobblestone", "cobblestone_stairs", "cobblestone_slab", "cobblestone"},
            {"Mud bricks", "mud_brick_stairs", "mud_brick_slab", "mud_bricks"},
            {"Blackstone bricks", "polished_blackstone_brick_stairs", "polished_blackstone_brick_slab", "polished_blackstone_bricks"},
            {"Nether bricks", "nether_brick_stairs", "nether_brick_slab", "nether_bricks"},
            {"Red nether bricks", "red_nether_brick_stairs", "red_nether_brick_slab", "red_nether_bricks"},
            {"Cut copper", "cut_copper_stairs", "cut_copper_slab", "cut_copper"},
            {"Quartz", "quartz_stairs", "quartz_slab", "quartz_block"},
            {"Prismarine", "prismarine_stairs", "prismarine_slab", "prismarine"},
            {"Dark prismarine", "dark_prismarine_stairs", "dark_prismarine_slab", "dark_prismarine"},
            {"Purpur", "purpur_stairs", "purpur_slab", "purpur_block"},
            {"Sandstone", "sandstone_stairs", "sandstone_slab", "sandstone"},
            {"Red sandstone", "red_sandstone_stairs", "red_sandstone_slab", "red_sandstone"},
            {"End stone bricks", "end_stone_brick_stairs", "end_stone_brick_slab", "end_stone_bricks"}};

    static String[] matNames() {
        String[] n = new String[ROOF_MATS.length];
        for (int i = 0; i < n.length; i++) n[i] = ROOF_MATS[i][0];
        return n;
    }

    /** Palette of the roof: tags 1-4 stairs north / east / south / west, 5 bottom slab, 6 full block. Null = any block. */
    static String[] roofPalette(ShapeType.P p) {
        if (p.i("blocks") == 0) return null;
        String[] m = ROOF_MATS[Math.max(0, Math.min(ROOF_MATS.length - 1, p.i("mat")))];
        String st = "minecraft:" + m[1];
        return new String[]{st + "[facing=north,half=bottom]", st + "[facing=east,half=bottom]", st + "[facing=south,half=bottom]",
                st + "[facing=west,half=bottom]", "minecraft:" + m[2] + "[type=bottom]", "minecraft:" + m[3]};
    }

    static void register() {
        ShapeType roof = new ShapeType("footroof", "Roof for a floor plan", "Roof that fits any floor plan - take it from the blocks you look at, from another "
                        + "shape, or use a rectangle. Gable, hip, mansard, barrel, dome, spire ...", p -> {
                    B b = new B(p, p.i("blocks") != 0);
                    try { roof(b, p); }
                    catch (ShapeType.TooBig e) { if ("cancelled".equals(e.getMessage())) return; throw e; }
                    b.flush(ShapeType.out(p));
                },
                choice("style", "Roof style", 0, "Gable: two slopes. Hip: slopes on all sides. Dutch gable: hip below, gable on top. "
                        + "Mansard / gambrel: steep then flat. Shed: one slope. Saltbox: long and short slope. Barrel / dome: round. "
                        + "Spire: pointed. Flat: with a rim", ROOF_STYLES),
                integer("w", "Width", 9, 3, 256, "Width (east-west) of the rectangle when no floor plan is taken"),
                integer("d", "Depth", 13, 3, 256, "Depth (north-south) of the rectangle when no floor plan is taken"),
                num("pitch", "Pitch", 1, 0.5, 4, 0.5, "Blocks up per block in: 1 = 45° (stairs), 0.5 = flat (slabs), 2 = steep"),
                integer("over", "Overhang", 1, 0, 4, "Blocks the roof reaches out over the walls"),
                choice("ridge", "Ridge", 0, "Direction of the ridge for gable-like roofs (auto: along the longer side)", "Auto", "East-west", "North-south"),
                integer("thick", "Thickness", 1, 1, 4, "Blocks of the roof skin"),
                bool("ends", "Close the ends", true, "Walls under the roof edges (the triangles of a gable roof)"),
                bool("fill", "Solid", false, "Fills the roof down to its bottom (a roof you can't walk under)"),
                integer("rim", "Rim height", 1, 0, 4, "Flat roof: height of the wall around it"),
                choice("blocks", "Blocks", 0, "Any block: shape colour, every block counts. Stairs: stairs on the slopes (best with pitch 1). "
                        + "Slabs: slabs and blocks (best with pitch 0.5)", "Any block", "Stairs", "Slabs"),
                choice("mat", "Roof material", 0, "Stairs, slabs and blocks of this material", matNames()));
        roof.category = ROOF;
        ShapeType.register(roof);
        roof.palette = MoreShapes3::roofPalette;
        ShapeType.sections(roof, "Size", "w,d,thick", "Roof", "style,pitch,over,ridge,ends,fill,rim", "Blocks", "blocks,mat");

        add("torii", "Torii gate", "Japanese gate: two posts, a curved top beam and a tie beam", ROOF,
                new String[]{"minecraft:red_concrete", "minecraft:black_concrete", "minecraft:red_terracotta", "minecraft:stone"}, (b, p) -> {
            int w = p.i("w"), h = p.i("h"), half = w / 2 + 1;
            for (int s : new int[]{-half, half}) {
                for (int y = 0; y < h; y++) b.put(s, y, 0, 1);
                b.put(s, 0, 1, 4); b.put(s, 0, -1, 4); b.put(s + 1, 0, 0, 4); b.put(s - 1, 0, 0, 4);
            }
            int over = Math.max(2, w / 4);
            // tie beam (nuki) through the posts
            for (int x = -half - 1; x <= half + 1; x++) b.put(x, h - 3, 0, 3);
            // top beam (kasagi) curving up at the ends
            for (int x = -half - over; x <= half + over; x++) {
                double t = Math.abs(x) / (double) (half + over);
                int lift = t > 0.82 ? 1 : 0;
                b.put(x, h - 1 + lift, 0, 1);
                b.put(x, h + lift, 0, 2);
            }
            b.put(0, h - 2, 0, 3);
        }, REAL, integer("w", "Opening", 6, 2, 64, "Width between the posts"), integer("h", "Height", 9, 5, 64, "Height of the posts"));

        add("gazebo", "Pavilion", "Open garden pavilion: floor, posts, railing and a pointed roof", ROOF,
                new String[]{"minecraft:oak_planks", "minecraft:stripped_oak_log", "minecraft:oak_fence", "minecraft:dark_oak_planks"}, (b, p) -> {
            int n = p.i("sides"), h = p.i("h"), rh = p.i("rh");
            double r = p.get("r");
            for (int x = (int) -r - 1; x <= r + 1; x++) for (int z = (int) -r - 1; z <= r + 1; z++)
                if (inPoly(x, z, n, r + 0.5)) b.put(x, 0, z, 1);
            for (int k = 0; k < n; k++) {
                double a = 2 * Math.PI * k / n;
                int px = (int) Math.round(Math.cos(a) * (r - 0.5)), pz = (int) Math.round(Math.sin(a) * (r - 0.5));
                for (int y = 1; y <= h; y++) b.put(px, y, pz, 2);
                if (p.b("rail") && k != 0) {
                    double a2 = 2 * Math.PI * (k + 1) / n;
                    int qx = (int) Math.round(Math.cos(a2) * (r - 0.5)), qz = (int) Math.round(Math.sin(a2) * (r - 0.5));
                    b.line(px, 1, pz, qx, 1, qz, 0, 3);
                }
            }
            // pointed roof: polygon rings getting smaller
            for (int y = 0; y <= rh; y++) {
                double rr = (r + 1) * (1 - y / (double) (rh + 1));
                for (int x = (int) -r - 2; x <= r + 2; x++) for (int z = (int) -r - 2; z <= r + 2; z++)
                    if (inPoly(x, z, n, rr + 0.5) && !inPoly(x, z, n, rr - 0.6)) b.put(x, h + 1 + y, z, 4);
            }
            b.put(0, h + rh + 2, 0, 2);
        }, REAL, num("r", "Radius", 4, 2, 32, 0.5, "Radius of the floor"), integer("sides", "Sides", 8, 4, 12, "Corners of the pavilion"),
                integer("h", "Post height", 4, 2, 16, "Height of the posts"), integer("rh", "Roof height", 4, 1, 32, "Height of the roof"),
                bool("rail", "Railing", true, "Fence between the posts (one side open)"));

        add("ferriswheel", "Ferris wheel", "Big wheel with spokes, cabins and an A-frame stand", DECO,
                new String[]{"minecraft:white_concrete", "minecraft:light_gray_concrete", "minecraft:red_concrete", "minecraft:gray_concrete", "minecraft:iron_bars"}, (b, p) -> {
            double R = p.get("r");
            int n = p.i("cabins"), hub = (int) Math.ceil(R) + 3;
            for (int zz : new int[]{-1, 1}) {
                int z = zz * Math.max(1, p.i("d") / 2);
                for (int k = 0; k < 720; k++) {
                    double a = Math.PI * k / 360;
                    b.put((int) Math.round(Math.cos(a) * R), hub + (int) Math.round(Math.sin(a) * R), z, 1);
                }
                for (int k = 0; k < n; k++) {
                    double a = 2 * Math.PI * k / n;
                    b.line(0, hub, z, Math.cos(a) * R, hub + Math.sin(a) * R, z, 0, 2);
                }
                // A-frame legs
                b.line(0, hub, z * 2, -R * 0.55, 0, z * 2, 0, 4);
                b.line(0, hub, z * 2, R * 0.55, 0, z * 2, 0, 4);
            }
            int dz = Math.max(1, p.i("d") / 2);
            for (int z = -dz * 2; z <= dz * 2; z++) b.put(0, hub, z, 4);
            // cabins hanging below each spoke end
            for (int k = 0; k < n; k++) {
                double a = 2 * Math.PI * k / n;
                int cx = (int) Math.round(Math.cos(a) * R), cy = hub + (int) Math.round(Math.sin(a) * R);
                b.put(cx, cy - 1, 0, 5);
                for (int x = cx - 1; x <= cx + 1; x++) for (int z = -1; z <= 1; z++) { b.put(x, cy - 2, z, 3); b.put(x, cy - 4, z, 3); }
                for (int x = cx - 1; x <= cx + 1; x += 2) for (int z = -1; z <= 1; z += 2) b.put(x, cy - 3, z, 3);
            }
        }, REAL, num("r", "Radius", 14, 5, 80, 0.5, "Radius of the wheel"), integer("cabins", "Cabins", 12, 4, 48, "Spokes with a cabin"),
                integer("d", "Depth", 4, 2, 16, "Distance between the two rings"));

        add("arena", "Arena", "Oval arena like the Colosseum: arched outer wall in storeys and rows of seats inside", CASTLE,
                new String[]{"minecraft:smooth_sandstone", "minecraft:cut_sandstone", "minecraft:sandstone_slab[type=bottom]", "minecraft:sand"}, (b, p) -> {
            double a = p.get("a"), c = p.get("b");
            int st = p.i("storeys"), sh = p.i("sh"), rows = p.i("rows"), H = st * sh;
            int A = (int) Math.ceil(a) + 1, C = (int) Math.ceil(c) + 1;
            for (int x = -A; x <= A; x++) for (int z = -C; z <= C; z++) {
                double e = Math.sqrt(sq(x / a) + sq(z / c));
                if (e > 1.0) continue;
                double eIn = Math.sqrt(sq(x / (a - 1.2)) + sq(z / (c - 1.2)));
                boolean wall = eIn > 1.0;
                if (wall) {
                    double ang = Math.atan2(z / c, x / a);
                    int arcs = (int) Math.round(Math.PI * (a + c) / 3.0);
                    double u = (ang + Math.PI) / (2 * Math.PI) * arcs;
                    double fu = u - Math.floor(u);
                    for (int y = 0; y < H; y++) {
                        int ly = y % sh;
                        boolean opening = Math.abs(fu - 0.5) < 0.3 && ly >= 1 && ly <= sh - 2 && !(ly == sh - 2 && Math.abs(fu - 0.5) > 0.18);
                        if (!opening) b.put(x, y, z, ly == sh - 1 ? 2 : 1);
                    }
                    continue;
                }
                // seats: rows rising towards the wall, arena floor in the middle
                double t = (e - (1 - rows * 1.2 / Math.min(a, c))) / (rows * 1.2 / Math.min(a, c));
                if (t <= 0) { b.put(x, 0, z, 4); continue; }
                int row = Math.min(rows, (int) Math.ceil(t * rows));
                int top = row * Math.max(1, (H - 2) / Math.max(1, rows));
                for (int y = 0; y < top; y++) b.put(x, y, z, 1);
                b.put(x, top, z, 3);
            }
        }, REAL, num("a", "Half length", 30, 8, 200, 0.5, "Half the length of the oval"), num("b", "Half width", 22, 6, 200, 0.5, "Half the width"),
                integer("storeys", "Storeys", 3, 1, 8, "Storeys of arches in the outer wall"), integer("sh", "Storey height", 5, 4, 12, "Height of one storey"),
                integer("rows", "Seat rows", 8, 2, 40, "Rows of seats inside"));

        add("greenhouse", "Greenhouse", "Glass house with a frame and a round glass roof", ROOF,
                new String[]{"minecraft:glass", "minecraft:white_concrete", "minecraft:coarse_dirt", "minecraft:gravel"}, (b, p) -> {
            int w = p.i("w"), l = p.i("l"), h = p.i("h"), step = p.i("step");
            int x0 = -(w / 2), x1 = x0 + w - 1;
            double half = (w - 1) / 2.0, cxr = (x0 + x1) / 2.0;
            for (int z = 0; z < l; z++) for (int x = x0; x <= x1; x++) {
                boolean frameZ = z == 0 || z == l - 1 || z % step == 0;
                b.put(x, 0, z, x == (int) Math.floor(cxr) || x == (int) Math.ceil(cxr) ? 4 : 3);
                boolean side = x == x0 || x == x1;
                if (side || z == 0 || z == l - 1) for (int y = 1; y <= h; y++) {
                    boolean door = (z == 0 || z == l - 1) && Math.abs(x - cxr) < 1 && y <= 2;
                    if (door) continue;
                    b.put(x, y, z, (side && frameZ) || y == h ? 2 : 1);
                }
                // barrel roof
                double dx = x - cxr;
                int ry = (int) Math.round(Math.sqrt(Math.max(0, sq(half + 0.5) - dx * dx)) * 0.9);
                b.put(x, h + 1 + ry, z, frameZ ? 2 : 1);
                for (int y = h + 1; y < h + 1 + ry; y++) {
                    double dx2 = Math.abs(dx) + 1;
                    int ry2 = (int) Math.round(Math.sqrt(Math.max(0, sq(half + 0.5) - dx2 * dx2)) * 0.9);
                    if (y > h + ry2) b.put(x, y, z, frameZ ? 2 : 1);
                }
                if (z == 0 || z == l - 1) for (int y = h + 1; y < h + 1 + ry; y++) b.put(x, y, z, 1);
            }
        }, REAL, integer("w", "Width", 9, 5, 64, "Width"), integer("l", "Length", 15, 5, 128, "Length"), integer("h", "Wall height", 4, 2, 16, "Height of the walls"),
                integer("step", "Frame every", 4, 2, 16, "A frame every N blocks"));

        add("maze", "Hedge maze", "A maze with one way through, walls of leaves (another variant: Variant)", NATURE,
                new String[]{"minecraft:oak_leaves[persistent=true]", "minecraft:gravel", "minecraft:oak_log"}, (b, p) -> {
            int cw = p.i("cw"), cd = p.i("cd"), pw = p.i("pw"), h = p.i("h");
            boolean[][] open = maze(cw, cd, p.i("seed"));
            int gw = cw * 2 + 1, gd = cd * 2 + 1;
            for (int gx = 0; gx < gw; gx++) for (int gz = 0; gz < gd; gz++) {
                int sx = gx % 2 == 1 ? pw : 1, sz = gz % 2 == 1 ? pw : 1;
                int bx = (gx / 2) * (pw + 1) + (gx % 2), bz = (gz / 2) * (pw + 1) + (gz % 2);
                boolean wall = !open[gx][gz];
                for (int x = bx; x < bx + sx; x++) for (int z = bz; z < bz + sz; z++) {
                    if (wall) for (int y = 0; y < h; y++) b.put(x, y, z, (gx % 2 == 0 && gz % 2 == 0 && y == 0) ? 3 : 1);
                    else if (p.b("path")) b.put(x, -1, z, 2);
                }
            }
        }, REAL, integer("cw", "Cells wide", 8, 2, 64, "Cells east-west"), integer("cd", "Cells deep", 8, 2, 64, "Cells north-south"),
                integer("pw", "Path width", 2, 1, 5, "Width of the paths"), integer("h", "Hedge height", 3, 1, 8, "Height of the hedges"),
                bool("path", "Gravel paths", true, "Gravel on the paths (one block down)"), SEED);

        add("dam", "Dam", "Curved dam wall: wide at the bottom, a road on top and a spillway in the middle", DECO,
                new String[]{"minecraft:light_gray_concrete", "minecraft:gray_concrete", "minecraft:stone_bricks", "minecraft:iron_bars"}, (b, p) -> {
            double R = p.get("r"), span = Math.toRadians(p.get("span"));
            int H = p.i("h"), tb = p.i("tb"), tt = p.i("tt");
            int N = (int) Math.ceil(R * span * 2) + 4;
            for (int k = 0; k <= N; k++) {
                double a = -span / 2 + span * k / N;
                boolean spill = Math.abs(a) < span * 0.06;
                for (int y = 0; y <= H; y++) {
                    double t = y / (double) H;
                    double th = tb + (tt - tb) * t;
                    int top = spill ? H - 3 : H;
                    if (y > top) continue;
                    for (double r = R; r < R + th; r += 0.5) {
                        int x = (int) Math.round(Math.sin(a) * r), z = (int) Math.round(R - Math.cos(a) * r);
                        b.put(x, y, z, y == top ? 2 : (y % 6 == 5 && r > R + th - 1 ? 3 : 1));
                    }
                    if (y == top && !spill) {
                        int x = (int) Math.round(Math.sin(a) * (R - 0.5)), z = (int) Math.round(R - Math.cos(a) * (R - 0.5));
                        b.put(x, y + 1, z, 4);
                    }
                }
            }
        }, REAL, num("r", "Radius", 40, 10, 400, 1, "Radius of the curve (water side)"), num("span", "Angle", 80, 20, 170, 5, "How far the wall curves"),
                integer("h", "Height", 30, 6, 200, "Height of the wall"), integer("tb", "Base thickness", 9, 2, 40, "Thickness at the bottom"),
                integer("tt", "Top thickness", 3, 1, 20, "Thickness at the top (road)"));

        add("volcano", "Volcano", "Cone with a rough surface, a crater with lava and lava streams down the sides", NATURE,
                new String[]{"minecraft:basalt", "minecraft:blackstone", "minecraft:tuff", "minecraft:magma_block", "minecraft:lava"}, (b, p) -> {
            double R = p.get("r"), H = p.get("h"), cr = p.get("crater");
            long seed = p.i("seed");
            int RR = (int) Math.ceil(R) + 2;
            Random rnd = new Random(seed);
            int streams = 3 + rnd.nextInt(3);
            double[] sa = new double[streams];
            for (int i = 0; i < streams; i++) sa[i] = rnd.nextDouble() * Math.PI * 2;
            b.field(-RR, RR, -RR, RR, new Top() {
                public int at(int x, int z) {
                    double r = Math.hypot(x, z);
                    double n = noise(x * 0.15, z * 0.15, seed) * 0.12 + noise(x * 0.4, z * 0.4, seed + 5) * 0.05;
                    double rr = r / R + n;
                    if (rr > 1) return Integer.MIN_VALUE;
                    double h = H * (1 - Math.pow(rr, 0.85));
                    double cratR = cr / R;
                    if (rr < cratR) h = H - (H * 0.25) * (1 - rr / cratR) * 1.0 - 1;
                    return (int) Math.round(Math.min(H, h));
                }
                public int tag(int x, int y, int z, int top) {
                    double r = Math.hypot(x, z);
                    if (r < cr && y == top) return 5;
                    if (r < cr + 1.5 && y == top) return 4;
                    if (y == top) {
                        double a = Math.atan2(z, x);
                        for (double s : sa) {
                            double da = Math.abs(Math.atan2(Math.sin(a - s), Math.cos(a - s)));
                            if (da * r < 1.2 + r * 0.03 && r < R * 0.8) return 4;
                        }
                    }
                    double v = noise(x * 0.3, y * 0.3 + z * 0.3, seed + 9);
                    return v > 0.25 ? 2 : v < -0.3 ? 3 : 1;
                }
            }, p.b("solid"), 0, -1);
        }, REAL, num("r", "Radius", 30, 6, 300, 1, "Radius of the foot"), num("h", "Height", 24, 4, 300, 1, "Height"),
                num("crater", "Crater radius", 6, 1, 80, 0.5, "Radius of the crater"), bool("solid", "Solid", false, "Filled (off: only the surface)"), SEED);

        add("skyscraper", "Skyscraper", "Glass tower with a frame, floors, setbacks and a spire", ROOF,
                new String[]{"minecraft:light_blue_stained_glass", "minecraft:gray_concrete", "minecraft:smooth_stone", "minecraft:iron_block"}, (b, p) -> {
            int w = p.i("w"), d = p.i("d"), fl = p.i("floors"), fh = p.i("fh"), every = p.i("setback"), col = p.i("col");
            int y = 0;
            int hw = w, hd = d;
            for (int f = 0; f < fl; f++) {
                if (every > 0 && f > 0 && f % every == 0 && hw > 6 && hd > 6) { hw -= 2; hd -= 2; }
                int x0 = -(hw / 2), x1 = x0 + hw - 1, z0 = -(hd / 2), z1 = z0 + hd - 1;
                for (int ly = 0; ly < fh; ly++, y++) for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
                    boolean edgeX = x == x0 || x == x1, edgeZ = z == z0 || z == z1;
                    if (ly == 0) { if (edgeX || edgeZ || p.b("floors_in")) b.put(x, y, z, edgeX || edgeZ ? 2 : 3); continue; }
                    if (!(edgeX || edgeZ)) continue;
                    boolean column = (edgeX && edgeZ) || (edgeX ? Math.floorMod(z - z0, col) == 0 : Math.floorMod(x - x0, col) == 0);
                    b.put(x, y, z, column ? 2 : 1);
                }
            }
            int x0 = -(hw / 2), x1 = x0 + hw - 1, z0 = -(hd / 2), z1 = z0 + hd - 1;
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) b.put(x, y, z, 2);
            int sp = p.i("spire");
            int cx = (x0 + x1) / 2, cz = (z0 + z1) / 2;
            for (int k = 1; k <= sp; k++) b.put(cx, y + k, cz, 4);
        }, REAL, integer("w", "Width", 15, 7, 128, "Width at the bottom"), integer("d", "Depth", 15, 7, 128, "Depth at the bottom"),
                integer("floors", "Floors", 20, 1, 200, "Number of floors"), integer("fh", "Floor height", 4, 3, 8, "Height of one floor"),
                integer("setback", "Setback every", 8, 0, 64, "Every N floors the tower gets smaller (0 = straight)"),
                integer("col", "Column every", 3, 2, 8, "A frame column every N blocks"), integer("spire", "Spire", 8, 0, 64, "Height of the spire"),
                bool("floors_in", "Floor slabs", true, "Floors inside (off: only the outside)"));

        add("chimney", "Chimney", "Tall brick chimney: wider base, hollow, ring at the top", DECO,
                new String[]{"minecraft:bricks", "minecraft:stone_bricks", "minecraft:campfire"}, (b, p) -> {
            int h = p.i("h");
            double r = p.get("r");
            boolean round = p.b("round");
            for (int y = 0; y < h; y++) {
                double t = y / (double) h;
                double rr = r * (y < 3 ? 1.35 : 1.0 - 0.15 * t);
                int ring = (y == h - 1 || y == h - 2 || y < 2) ? 2 : 1;
                int R = (int) Math.ceil(rr) + 1;
                for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
                    double dd = round ? Math.hypot(x, z) : Math.max(Math.abs(x), Math.abs(z));
                    double lim = rr + (y >= h - 2 ? 1 : 0);
                    if (dd > lim + 0.3) continue;
                    if (dd < lim - 0.9 && y > 0) continue;   // hollow
                    b.put(x, y, z, ring);
                }
            }
            if (p.b("fire")) b.put(0, 1, 0, 3);
        }, REAL, integer("h", "Height", 18, 4, 256, "Height"), num("r", "Radius", 1.5, 1, 16, 0.5, "Half the width of the shaft"),
                bool("round", "Round", false, "Round instead of square"), bool("fire", "Campfire", true, "Campfire inside at the bottom (smoke)"));
    }

    static boolean inPoly(double x, double z, int n, double r) {
        // regular polygon with a corner pointing east
        double a = Math.atan2(z, x), sector = 2 * Math.PI / n;
        double rel = ((a % sector) + sector) % sector - sector / 2;
        double apothemDir = Math.hypot(x, z) * Math.cos(rel);
        return apothemDir <= r * Math.cos(Math.PI / n);
    }

    static double noise(double x, double z, long seed) {
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        double fx = x - x0, fz = z - z0;
        fx = fx * fx * (3 - 2 * fx); fz = fz * fz * (3 - 2 * fz);
        double v = 0;
        for (int dx = 0; dx <= 1; dx++) for (int dz = 0; dz <= 1; dz++)
            v += (dx == 1 ? fx : 1 - fx) * (dz == 1 ? fz : 1 - fz) * hash(x0 + dx, z0 + dz, seed);
        return v;
    }

    static double hash(int x, int z, long seed) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h = (h ^ (h >>> 31)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return ((h >>> 11) / (double) (1L << 53)) * 2 - 1;
    }

    /** Maze grid (2n+1 x 2m+1): true = open. Depth-first, one entrance west, one exit east. */
    static boolean[][] maze(int cw, int cd, long seed) {
        boolean[][] o = new boolean[cw * 2 + 1][cd * 2 + 1];
        boolean[][] seen = new boolean[cw][cd];
        Random r = new Random(seed * 31 + 7);
        ArrayDeque<int[]> st = new ArrayDeque<>();
        st.push(new int[]{0, 0});
        seen[0][0] = true;
        o[1][1] = true;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!st.isEmpty()) {
            int[] c = st.peek();
            List<int[]> next = new ArrayList<>();
            for (int[] d : dirs) {
                int nx = c[0] + d[0], nz = c[1] + d[1];
                if (nx >= 0 && nz >= 0 && nx < cw && nz < cd && !seen[nx][nz]) next.add(new int[]{nx, nz, d[0], d[1]});
            }
            if (next.isEmpty()) { st.pop(); continue; }
            Collections.shuffle(next, r);
            int[] n = next.get(0);
            seen[n[0]][n[1]] = true;
            o[c[0] * 2 + 1 + n[2]][c[1] * 2 + 1 + n[3]] = true;
            o[n[0] * 2 + 1][n[1] * 2 + 1] = true;
            st.push(new int[]{n[0], n[1]});
        }
        o[0][1] = true;                       // entrance
        o[cw * 2][cd * 2 - 1] = true;         // exit
        return o;
    }

    // ================================================================== roof for a floor plan
    static void roof(B b, ShapeType.P p) {
        Footprint f = Footprint.decode(FOOT.get());
        if (f == null || f.count() == 0) f = Footprint.rect(p.i("w"), p.i("d"));
        int o = p.i("over"), style = p.i("style"), ridge = p.i("ridge"), thick = p.i("thick"), mode = p.i("blocks");
        double pitch = p.get("pitch");
        // grid with the overhang around it, plus one empty cell on every side
        int W = f.w + 2 * o + 2, D = f.d + 2 * o + 2;
        int gx0 = f.x0 - o - 1, gz0 = f.z0 - o - 1;
        boolean[][] base = new boolean[W][D], in = new boolean[W][D];
        for (int i = 0; i < f.w; i++) for (int j = 0; j < f.d; j++) if (f.in[i][j]) base[i + o + 1][j + o + 1] = true;
        for (int i = 0; i < W; i++) for (int j = 0; j < D; j++) {
            if (!base[i][j]) continue;
            for (int a = -o; a <= o; a++) for (int c = -o; c <= o; c++) in[i + a][j + c] = true;
        }
        // distance to the outside: chessboard (hips) and along x / z (gables)
        int[][] d8 = new int[W][D];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int i = 0; i < W; i++) for (int j = 0; j < D; j++) { d8[i][j] = in[i][j] ? Integer.MAX_VALUE : -1; if (!in[i][j]) q.add(new int[]{i, j}); }
        int maxD8 = 0;
        while (!q.isEmpty()) {
            int[] c = q.poll();
            for (int a = -1; a <= 1; a++) for (int e = -1; e <= 1; e++) {
                int ni = c[0] + a, nj = c[1] + e;
                if (ni < 0 || nj < 0 || ni >= W || nj >= D || d8[ni][nj] != Integer.MAX_VALUE) continue;
                d8[ni][nj] = d8[c[0]][c[1]] + 1;
                maxD8 = Math.max(maxD8, d8[ni][nj]);
                q.add(new int[]{ni, nj});
            }
        }
        int[][] left = new int[W][D], right = new int[W][D], up = new int[W][D], down = new int[W][D];
        for (int j = 0; j < D; j++) {
            for (int i = 1; i < W; i++) left[i][j] = in[i - 1][j] ? left[i - 1][j] + 1 : 0;
            for (int i = W - 2; i >= 0; i--) right[i][j] = in[i + 1][j] ? right[i + 1][j] + 1 : 0;
        }
        for (int i = 0; i < W; i++) {
            for (int j = 1; j < D; j++) up[i][j] = in[i][j - 1] ? up[i][j - 1] + 1 : 0;
            for (int j = D - 2; j >= 0; j--) down[i][j] = in[i][j + 1] ? down[i][j + 1] + 1 : 0;
        }
        // centre (spire)
        double cx = 0, cz = 0;
        int cells = 0;
        for (int i = 0; i < W; i++) for (int j = 0; j < D; j++) if (in[i][j]) { cx += i; cz += j; cells++; }
        cx /= Math.max(1, cells); cz /= Math.max(1, cells);
        double maxR = 0;
        for (int i = 0; i < W; i++) for (int j = 0; j < D; j++) if (in[i][j]) maxR = Math.max(maxR, Math.hypot(i - cx, j - cz));
        double maxGable = 0;
        double[][] h = new double[W][D];
        for (int i = 0; i < W; i++) for (int j = 0; j < D; j++) {
            if (!in[i][j]) continue;
            // gable-like roofs: the roof of every rectangle through this cell (row run grown up / down, column run
            // grown left / right); the highest one wins, so an L or T plan gets crossing gables with valleys
            double v = Double.NEGATIVE_INFINITY;
            int[][] rects = {rectRow(in, i, j, left, right), rectCol(in, i, j, up, down)};
            for (int[] rc : rects) {
                int rw = rc[1] - rc[0] + 1, rd = rc[3] - rc[2] + 1;
                boolean ridgeX = ridge == 1 || (ridge == 0 && rw >= rd);
                int lo = ridgeX ? j - rc[2] : i - rc[0], hi = ridgeX ? rc[3] - j : rc[1] - i;
                double gd = Math.min(lo, hi), gHalf = ((ridgeX ? rd : rw) - 1) / 2.0;
                maxGable = Math.max(maxGable, gd);
                double hd = d8[i][j];
                double c = switch (style) {
                    case 1 -> hd;                                                         // hip
                    case 2 -> Math.min(gd, hd + Math.max(1, Math.round(gHalf / 2)));     // Dutch gable
                    case 3 -> twoSlope(hd, Math.max(1, Math.round(maxD8 * 0.4)));        // mansard
                    case 4 -> twoSlope(gd, Math.max(1, Math.round(gHalf * 0.5)));        // gambrel
                    case 5 -> lo * 0.5;                                                   // shed (one slope)
                    case 6 -> Math.min(lo, hi * 2.0);                                     // saltbox
                    case 7 -> {                                                           // barrel
                        double cc = gHalf - gd, rr = gHalf + 0.5;
                        yield Math.sqrt(Math.max(0, rr * rr - cc * cc)) - Math.sqrt(Math.max(0, rr * rr - gHalf * gHalf));
                    }
                    case 8 -> {                                                           // dome
                        double m = Math.max(1, maxD8), cc = m - hd, rr = m + 0.5;
                        yield Math.sqrt(Math.max(0, rr * rr - cc * cc)) - Math.sqrt(Math.max(0, rr * rr - m * m));
                    }
                    case 9 -> (maxR + 0.5 - Math.hypot(i - cx, j - cz)) * 2.5;             // spire
                    case 10 -> 0;                                                         // flat
                    default -> gd;                                                        // gable
                };
                v = Math.max(v, c);
            }
            h[i][j] = Math.max(0, v * pitch);
        }
        // tops of the columns (full blocks; slabs in half steps)
        boolean slabs = mode == 2;
        int[][] top = new int[W][D];
        boolean[][] half = new boolean[W][D];
        for (int i = 0; i < W; i++) for (int j = 0; j < D; j++) {
            if (!in[i][j]) { top[i][j] = Integer.MIN_VALUE; continue; }
            if (slabs) {
                int s2 = (int) Math.round(h[i][j] * 2) + 1;
                half[i][j] = s2 % 2 == 1;
                top[i][j] = half[i][j] ? (s2 - 1) / 2 : s2 / 2 - 1;
            } else top[i][j] = (int) Math.floor(h[i][j] + 1e-6);
        }
        // the wall line of the floor plan sits at y = 0: the overhang hangs lower
        int shift = Integer.MAX_VALUE;
        for (int i = 0; i < W; i++) for (int j = 0; j < D; j++) {
            if (!base[i][j]) continue;
            boolean edge = !base[i + 1][j] || !base[i - 1][j] || !base[i][j + 1] || !base[i][j - 1];
            if (edge) shift = Math.min(shift, top[i][j]);
        }
        if (shift == Integer.MAX_VALUE) shift = 0;
        boolean ends = p.b("ends"), fill = p.b("fill");
        int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};   // north, east, south, west (tags 1-4)
        for (int i = 0; i < W; i++) for (int j = 0; j < D; j++) {
            if (!in[i][j]) continue;
            int t = top[i][j];
            int lo = t - thick + 1;
            for (int[] dd : dirs) {
                int ni = i + dd[0], nj = j + dd[1];
                if (!in[ni][nj]) continue;
                lo = Math.min(lo, Math.max(top[ni][nj] + 1, t - 64));
            }
            lo = Math.min(lo, t);
            boolean edge = base[i][j] && (!base[i + 1][j] || !base[i - 1][j] || !base[i][j + 1] || !base[i][j - 1]);
            if ((ends && edge) || fill) lo = Math.min(lo, shift);
            int x = i + gx0, z = j + gz0;
            for (int y = lo; y <= t; y++) {
                int tag = 6;
                if (y == t) {
                    if (slabs && half[i][j]) tag = 5;
                    else if (mode == 1) {
                        // stairs face the higher neighbour (they go up towards the ridge)
                        int best = -1, bh = t;
                        for (int k = 0; k < 4; k++) {
                            int ni = i + dirs[k][0], nj = j + dirs[k][1];
                            if (in[ni][nj] && top[ni][nj] > bh) { bh = top[ni][nj]; best = k; }
                        }
                        if (best >= 0) tag = best + 1;
                    }
                }
                b.put(x, y - shift, z, tag);
            }
            if (style == 10 && p.i("rim") > 0 && base[i][j] && d8[i][j] == o)
                for (int y = 1; y <= p.i("rim"); y++) b.put(x, t + y - shift, z, 6);
        }
    }

    /** Biggest rectangle through (i, j) made of its row run, grown up and down as far as the whole run goes. */
    static int[] rectRow(boolean[][] in, int i, int j, int[][] left, int[][] right) {
        int x0 = i - left[i][j], x1 = i + right[i][j], z0 = j, z1 = j;
        while (z0 - 1 >= 0 && full(in, x0, x1, z0 - 1, true)) z0--;
        while (z1 + 1 < in[0].length && full(in, x0, x1, z1 + 1, true)) z1++;
        return new int[]{x0, x1, z0, z1};
    }

    /** Same with the column run, grown to the sides. */
    static int[] rectCol(boolean[][] in, int i, int j, int[][] up, int[][] down) {
        int z0 = j - up[i][j], z1 = j + down[i][j], x0 = i, x1 = i;
        while (x0 - 1 >= 0 && full(in, z0, z1, x0 - 1, false)) x0--;
        while (x1 + 1 < in.length && full(in, z0, z1, x1 + 1, false)) x1++;
        return new int[]{x0, x1, z0, z1};
    }

    private static boolean full(boolean[][] in, int a0, int a1, int at, boolean row) {
        for (int a = a0; a <= a1; a++) if (row ? !in[a][at] : !in[at][a]) return false;
        return true;
    }

    /** Mansard / gambrel profile: steep up to {@code m}, then flat. */
    static double twoSlope(double d, double m) {
        return d <= m ? d * 2 : m * 2 + (d - m) * 0.5;
    }
}
