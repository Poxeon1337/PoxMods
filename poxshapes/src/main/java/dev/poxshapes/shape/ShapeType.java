package dev.poxshapes.shape;

import java.util.*;
import java.util.function.BooleanSupplier;

import static dev.poxshapes.shape.ParamSpec.*;

/**
 * All shape types and their voxel generators. Pure Java (no Minecraft classes) so it can be tested standalone.
 * Coordinates: the generator works in "local" space where local Y is the shape's main axis
 * (the extrusion / height direction). The axis can be pointed along world Y, X or Z.
 */
public final class ShapeType {

    /** Read access to a shape's parameters. Unknown keys must return 0. */
    public interface P {
        double get(String key);
        default int i(String key) { return (int) Math.round(get(key)); }
        default boolean b(String key) { return get(key) >= 0.5; }
    }

    interface Gen { void build(P p); }

    public final String id, name, description;
    /** Category shown as a header in the type picker. */
    public String category = "Other";
    public final List<ParamSpec> params;
    private final Gen gen;
    /**
     * Built-in block palette (block state texts) for shapes that tag their blocks like a blueprint,
     * e.g. the tree (log, wood, leaves). Tag = index + 1. Null for single-colour shapes.
     */
    public java.util.function.Function<P, String[]> palette;
    /** True when any block counts for the palette (it only gives the shape, e.g. slab top / bottom). Null = never. */
    public java.util.function.Predicate<P> anyBlock;

    ShapeType(String id, String name, String description, Gen gen, ParamSpec... params) {
        this.id = id; this.name = name; this.description = description; this.gen = gen;
        List<ParamSpec> l = new ArrayList<>(List.of(params));
        boolean hasThick = false;
        for (ParamSpec ps : params) if (ps.key.equals("thick")) hasThick = true;
        if (hasThick) { l.add(WALL); l.add(SHELLS); l.add(GAP); }
        if (ROUNDED.contains(id)) l.add(ROUND);
        this.params = List.copyOf(l);
    }

    public ParamSpec param(String key) {
        for (ParamSpec s : params) if (s.key.equals(key)) return s;
        return null;
    }

    public static final List<ShapeType> ALL = new ArrayList<>();
    private static final Map<String, ShapeType> BY_ID = new HashMap<>();

    public static ShapeType byId(String id) {
        ShapeType t = BY_ID.get(id);
        return t != null ? t : ALL.get(0);
    }

    public static int indexOf(ShapeType t) { return ALL.indexOf(t); }

    /** The type with this id, or null (no fallback). */
    public static ShapeType byIdOrNull(String id) {
        for (ShapeType t : ALL) if (t.id.equals(id)) return t;
        return null;
    }

    private static void reg(ShapeType t) { ALL.add(t); BY_ID.put(t.id, t); }
    static void register(ShapeType t) { reg(t); }

    // ------------------------------------------------------------------ common parameters
    static final int MAX_BLOCKS = 6_000_000;
    static final double MAX_R3 = 256, MAX_R2 = 512;

    static ParamSpec hollow(boolean def) { return bool("hollow", "Hollow", def, "Only the outer wall"); }
    static final ParamSpec THICK = integer("thick", "Wall thickness", 1, 1, 32, "Wall thickness in blocks (when hollow)");
    static final ParamSpec WALL = choice("wall", "Wall style", 0,
            "Thin: blocks may touch only at edges. Solid: no diagonal gaps, more blocks", "Thin", "Solid");
    static final ParamSpec SHELLS = integer("shells", "Shells", 1, 1, 5,
            "Hollow only: several walls inside each other, e.g. a double-walled tower");
    static final ParamSpec GAP = integer("gap", "Gap between shells", 2, 1, 32, "Empty blocks between the shells");
    static final ParamSpec ROUND = choice("round", "Radius rounding", 0,
            "Smooth adds half a block to the radius (rounder look). Exact uses the radius as typed", "Smooth (+0.5)", "Exact");
    static final Set<String> ROUNDED = Set.of("circle", "ellipse", "arc", "polygon", "star", "sphere", "ellipsoid",
            "cylinder", "cone", "pyramid", "torus", "arch", "ribdome", "castletower");
    static final ParamSpec EVEN = bool("even", "Even mode", false, "Centre between blocks: even width");
    static final ParamSpec AXIS2D = choice("axis", "Facing", 0, "Lying flat or standing upright", "Flat (Y)", "Upright (X)", "Upright (Z)");
    static final ParamSpec AXIS3D = choice("axis", "Axis", 0, "Direction of the shape's height", "Y (up)", "X", "Z");
    static final ParamSpec ROT = num("rot", "Rotation", 0, 0, 359.5, 5, "Degrees around the shape axis");
    static final ParamSpec HALF = choice("half", "Half / dome", 0, "Keep only one half", "Off", "Top", "Bottom", "North", "South", "East", "West");
    static final ParamSpec FLIP = bool("flip", "Upside down", false, "Point the other way");
    static final ParamSpec HEIGHT2D = integer("h", "Height", 1, 1, 512, "Extrude into a wall / tube");

    static ParamSpec radius(String key, String label, double def, double max) {
        return num(key, label, def, 0, max, 1, "Radius in blocks");
    }

    // ------------------------------------------------------------------ spiral staircase with slabs
    /** Names, slab ids and full block ids of the slab materials of the spiral staircase. */
    static final String[][] SPIRAL_MATS = {
            {"Stone", "Smooth stone", "Cobblestone", "Stone bricks", "Deepslate bricks", "Polished andesite", "Sandstone",
                    "Bricks", "Quartz", "Blackstone bricks", "Oak", "Spruce", "Birch", "Dark oak", "Cherry"},
            {"stone_slab", "smooth_stone_slab", "cobblestone_slab", "stone_brick_slab", "deepslate_brick_slab",
                    "polished_andesite_slab", "sandstone_slab", "brick_slab", "quartz_slab", "polished_blackstone_brick_slab",
                    "oak_slab", "spruce_slab", "birch_slab", "dark_oak_slab", "cherry_slab"},
            {"stone", "smooth_stone", "cobblestone", "stone_bricks", "deepslate_bricks", "polished_andesite", "sandstone",
                    "bricks", "quartz_block", "polished_blackstone_bricks", "oak_planks", "spruce_planks", "birch_planks",
                    "dark_oak_planks", "cherry_planks"}};

    /** Names and block ids for the wall and pole of the spiral staircase (0 = the full block of the step material). */
    static final String[][] WALL_MATS = {
            {"Same as steps", "Stone", "Stone bricks", "Cobblestone", "Mossy stone bricks", "Deepslate bricks", "Deepslate tiles",
                    "Polished andesite", "Bricks", "Sandstone", "Quartz", "Blackstone bricks", "Oak log", "Spruce log",
                    "Dark oak log", "Oak planks", "Spruce planks", "Dark oak planks", "Glass", "White concrete"},
            {"", "stone", "stone_bricks", "cobblestone", "mossy_stone_bricks", "deepslate_bricks", "deepslate_tiles",
                    "polished_andesite", "bricks", "sandstone", "quartz_block", "polished_blackstone_bricks", "oak_log",
                    "spruce_log", "dark_oak_log", "oak_planks", "spruce_planks", "dark_oak_planks", "glass", "white_concrete"}};

    /**
     * Palette of the spiral staircase in slab mode (tag 1 bottom slab, 2 top slab, 3 full step block, 4 wall / pole);
     * null without slabs.
     */
    static String[] spiralPalette(P p) {
        if (!p.b("slabs")) return null;
        int m = Math.max(0, Math.min(SPIRAL_MATS[1].length - 1, p.i("smat")));
        int w = Math.max(0, Math.min(WALL_MATS[1].length - 1, p.i("wmat")));
        String slab = "minecraft:" + SPIRAL_MATS[1][m], full = "minecraft:" + SPIRAL_MATS[2][m];
        return w == 0 ? new String[]{slab + "[type=bottom]", slab + "[type=top]", full}
                : new String[]{slab + "[type=bottom]", slab + "[type=top]", full, "minecraft:" + WALL_MATS[1][w]};
    }

    /** Gives properties of a type their sections: name, "key,key", name, "key,key", ... */
    static void sections(ShapeType t, String... nameKeys) {
        for (int i = 0; i + 1 < nameKeys.length; i += 2)
            for (String k : nameKeys[i + 1].split(",")) {
                ParamSpec p = t.param(k.trim());
                if (p != null) { p.in(nameKeys[i]); p.sectionOrder = i; }
            }
    }

    private static void put(Voxels out, boolean tagged, int x, int y, int z, int tag) {
        if (tagged) out.addTagged(x, y, z, tag); else out.add(x, y, z);
    }

    // ------------------------------------------------------------------ registry
    static {
        reg(new ShapeType("circle", "Circle", "Flat circle or round wall",
                p -> {
                    double r = eff(p.get("r"), p);
                    Frame f = frame2d(p);
                    int R = (int) Math.ceil(r) + 1;
                    int h = p.i("h");
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    f.local = new Local() {
                        public boolean inside(double x, double y, double z) { return y > -0.5 && y < h - 0.5 && x * x + z * z <= r * r; }
                        public boolean erode(double x, double y, double z) { return x * x + z * z <= r * r; }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                radius("r", "Radius", 10, MAX_R2), HEIGHT2D, hollow(true), THICK, EVEN, AXIS2D, HALF));

        reg(new ShapeType("ellipse", "Ellipse", "Flat ellipse or oval wall",
                p -> {
                    double rx = eff(p.get("rx"), p), rz = eff(p.get("rz"), p);
                    Frame f = frame2d(p);
                    int R = (int) Math.ceil(Math.max(rx, rz)) + 1;
                    int h = p.i("h");
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    f.local = new Local() {
                        public boolean inside(double x, double y, double z) { return y > -0.5 && y < h - 0.5 && ell(x, z, rx, rz); }
                        public boolean erode(double x, double y, double z) { return ell(x, z, rx, rz); }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                radius("rx", "Radius X", 15, MAX_R2), radius("rz", "Radius Z", 9, MAX_R2), HEIGHT2D, hollow(true), THICK, EVEN, AXIS2D, ROT, HALF));

        reg(new ShapeType("arc", "Arc", "Part of a circle / ellipse",
                p -> {
                    double rx = eff(p.get("rx"), p), rz = eff(p.get("rz"), p);
                    double a0 = p.get("start"), a1 = p.get("end");
                    boolean pie = p.b("pie");
                    Frame f = frame2d(p);
                    f.hollowOverride = pie ? 0 : 1;
                    int R = (int) Math.ceil(Math.max(rx, rz)) + 1;
                    int h = p.i("h");
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    f.local = new Local() {
                        public boolean inside(double x, double y, double z) { return y > -0.5 && y < h - 0.5 && ell(x, z, rx, rz); }
                        public boolean erode(double x, double y, double z) { return ell(x, z, rx, rz); }
                        public boolean keep(double x, double y, double z) { return angleIn(Math.toDegrees(Math.atan2(z, x)), a0, a1); }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                radius("rx", "Radius X", 12, MAX_R2), radius("rz", "Radius Z", 12, MAX_R2),
                num("start", "Start angle", 0, 0, 359.5, 15, "0 = east, 90 = south"),
                num("end", "End angle", 180, 0, 359.5, 15, "Arc goes clockwise from start to end"),
                bool("pie", "Filled (pie)", false, "Fill the slice instead of the curve"),
                THICK, HEIGHT2D, EVEN, AXIS2D, ROT));

        reg(new ShapeType("polygon", "Polygon", "Regular polygon: triangle, hexagon, octagon ...",
                p -> {
                    int n = p.i("sides");
                    double r = eff(p.get("r"), p);
                    Frame f = frame2d(p);
                    int R = (int) Math.ceil(r) + 1;
                    int h = p.i("h");
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    double ap = r * Math.cos(Math.PI / n);
                    double[] cs = new double[n], sn = new double[n];
                    for (int k = 0; k < n; k++) {
                        double phi = 2 * Math.PI * k / n + Math.PI / n - Math.PI / 2;
                        cs[k] = Math.cos(phi); sn[k] = Math.sin(phi);
                    }
                    Local poly = (x, y, z) -> {
                        for (int k = 0; k < n; k++) if (x * cs[k] + z * sn[k] > ap + 1e-9) return false;
                        return true;
                    };
                    f.local = new Local() {
                        public boolean inside(double x, double y, double z) { return y > -0.5 && y < h - 0.5 && poly.inside(x, 0, z); }
                        public boolean erode(double x, double y, double z) { return poly.inside(x, 0, z); }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                integer("sides", "Sides", 6, 3, 64, "Number of corners"), radius("r", "Radius", 12, MAX_R2), HEIGHT2D,
                hollow(true), THICK, EVEN, AXIS2D, ROT));

        reg(new ShapeType("star", "Star", "Star with any number of points",
                p -> {
                    int n = p.i("points");
                    double ro = eff(p.get("ro"), p), ri = eff(p.get("ri"), p);
                    Frame f = frame2d(p);
                    int R = (int) Math.ceil(Math.max(ro, ri)) + 1;
                    int h = p.i("h");
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    double[] px = new double[2 * n], pz = new double[2 * n];
                    for (int k = 0; k < 2 * n; k++) {
                        double a = Math.PI * k / n - Math.PI / 2;
                        double rr = (k % 2 == 0) ? ro : ri;
                        px[k] = rr * Math.cos(a); pz[k] = rr * Math.sin(a);
                    }
                    Local poly = (x, y, z) -> pointInPolygon(x, z, px, pz);
                    f.local = new Local() {
                        public boolean inside(double x, double y, double z) { return y > -0.5 && y < h - 0.5 && poly.inside(x, 0, z); }
                        public boolean erode(double x, double y, double z) { return poly.inside(x, 0, z); }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                integer("points", "Points", 5, 3, 32, "Number of star points"),
                radius("ro", "Outer radius", 16, MAX_R2), radius("ri", "Inner radius", 7, MAX_R2), HEIGHT2D,
                hollow(true), THICK, EVEN, AXIS2D, ROT));

        reg(new ShapeType("sphere", "Sphere", "Ball, dome or bowl",
                p -> {
                    double r = eff(p.get("r"), p);
                    Frame f = frame3d(p, 0, false, true);
                    int R = (int) Math.ceil(r) + 1;
                    f.bounds(-R, R, -R, R, -R, R);
                    f.local = (x, y, z) -> x * x + y * y + z * z <= r * r;
                    f.run(p, out(p), cancelledOf(p));
                },
                radius("r", "Radius", 12, MAX_R3), hollow(true), THICK, EVEN, HALF));

        reg(new ShapeType("ellipsoid", "Ellipsoid", "Stretched sphere, egg or dome",
                p -> {
                    double rx = eff(p.get("rx"), p), ry = eff(p.get("ry"), p), rz = eff(p.get("rz"), p);
                    Frame f = frame3d(p, 0, false, true);
                    int R = (int) Math.ceil(Math.max(rx, rz)) + 1, RY = (int) Math.ceil(ry) + 1;
                    f.bounds(-R, R, -RY, RY, -R, R);
                    f.local = (x, y, z) -> (x * x) / (rx * rx) + (y * y) / (ry * ry) + (z * z) / (rz * rz) <= 1.0;
                    f.run(p, out(p), cancelledOf(p));
                },
                radius("rx", "Radius X", 20, MAX_R3), radius("ry", "Radius Y", 12, MAX_R3), radius("rz", "Radius Z", 20, MAX_R3),
                hollow(true), THICK, EVEN, ROT, HALF));

        reg(new ShapeType("cylinder", "Cylinder", "Round or oval tower / pillar",
                p -> {
                    double rx = eff(p.get("rx"), p), rz = eff(p.get("rz"), p);
                    int h = p.i("h");
                    boolean caps = p.b("caps");
                    Frame f = frame3d(p, p.i("axis"), false, false);
                    int R = (int) Math.ceil(Math.max(rx, rz)) + 1;
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    f.local = new Local() {
                        public boolean inside(double x, double y, double z) { return y > -0.5 && y < h - 0.5 && ell(x, z, rx, rz); }
                        public boolean erode(double x, double y, double z) { return caps ? inside(x, y, z) : ell(x, z, rx, rz); }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                radius("rx", "Radius X", 8, MAX_R2), radius("rz", "Radius Z", 8, MAX_R2), integer("h", "Height", 16, 1, 512, "Height in blocks"),
                hollow(true), THICK, bool("caps", "Floor & roof", false, "Close the ends when hollow"), EVEN, AXIS3D, FLIP, ROT));

        reg(new ShapeType("cone", "Cone", "Cone, spire or truncated cone",
                p -> {
                    double rb = p.get("r"), rt = p.get("top");
                    int h = p.i("h");
                    double add = half(p);
                    boolean caps = p.b("caps");
                    Frame f = frame3d(p, p.i("axis"), p.b("flip"), false);
                    int R = (int) Math.ceil(Math.max(rb, rt) + add) + 1;
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    f.local = new Local() {
                        double rad(double y) {
                            double t = h <= 1 ? 0 : Math.max(0, Math.min(1, y / (h - 1)));
                            return rb + (rt - rb) * t + add;
                        }
                        public boolean inside(double x, double y, double z) {
                            if (y <= -0.5 || y >= h - 0.5) return false;
                            double r = rad(y);
                            return x * x + z * z <= r * r;
                        }
                        public boolean erode(double x, double y, double z) {
                            if (caps) return inside(x, y, z);
                            double r = rad(y);
                            return x * x + z * z <= r * r;
                        }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                radius("r", "Base radius", 10, MAX_R2), num("top", "Top radius", 0, 0, MAX_R2, 1, "0 = pointed, larger = cut off"),
                integer("h", "Height", 20, 1, 512, "Height in blocks"),
                hollow(true), THICK, bool("caps", "Closed base", false, "Close the base when hollow"), EVEN, AXIS3D, FLIP));

        reg(new ShapeType("pyramid", "Pyramid", "Square or rectangular pyramid / roof",
                p -> {
                    double bx = p.get("rx"), bz = p.get("rz");
                    int h = p.i("h");
                    double add = half(p);
                    boolean caps = p.b("caps");
                    Frame f = frame3d(p, p.i("axis"), p.b("flip"), false);
                    int R = (int) Math.ceil(Math.max(bx, bz) + add) + 1;
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    f.local = new Local() {
                        double s(double y) { return h <= 1 ? 1 : 1 - Math.max(0, Math.min(1, y / (h - 1))); }
                        boolean in(double x, double y, double z) {
                            double s = s(y);
                            return Math.abs(x) <= bx * s + add + 1e-9 && Math.abs(z) <= bz * s + add + 1e-9;
                        }
                        public boolean inside(double x, double y, double z) { return y > -0.5 && y < h - 0.5 && in(x, y, z); }
                        public boolean erode(double x, double y, double z) { return caps ? inside(x, y, z) : (y < h - 0.5 && in(x, Math.max(y, 0), z)); }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                num("rx", "Half width X", 10, 0, MAX_R2, 1, "Distance from centre to edge"), num("rz", "Half width Z", 10, 0, MAX_R2, 1, "Distance from centre to edge"),
                integer("h", "Height", 11, 1, 512, "Height in blocks"),
                hollow(true), THICK, bool("caps", "Closed base", false, "Close the base when hollow"), EVEN, AXIS3D, FLIP, ROT));

        reg(new ShapeType("torus", "Torus", "Ring / donut",
                p -> {
                    double big = p.get("R");
                    double small = eff(p.get("r"), p);
                    Frame f = frame3d(p, p.i("axis"), false, true);
                    int R = (int) Math.ceil(big + small) + 1, RY = (int) Math.ceil(small) + 1;
                    f.bounds(-R, R, -RY, RY, -R, R);
                    f.local = (x, y, z) -> {
                        double d = Math.sqrt(x * x + z * z) - big;
                        return d * d + y * y <= small * small;
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                num("R", "Ring radius", 16, 0, MAX_R3, 1, "Centre of ring to centre of tube"), radius("r", "Tube radius", 4, MAX_R3),
                hollow(false), THICK, EVEN, AXIS3D, HALF));

        reg(new ShapeType("cuboid", "Cuboid", "Box, room, wall or floor",
                p -> {
                    int sx = p.i("sx"), sy = p.i("sy"), sz = p.i("sz");
                    boolean centered = p.b("center"), walls = p.b("walls");
                    int x0 = centered ? -(sx / 2) : 0, y0 = centered ? -(sy / 2) : 0, z0 = centered ? -(sz / 2) : 0;
                    Frame f = new Frame(0, false, p.get("rot"), false, false, false, 0);
                    f.half = p.i("half");
                    f.bounds(Math.min(x0, 0) - 1, x0 + sx, y0, y0 + sy - 1, Math.min(z0, 0) - 1, z0 + sz);
                    f.local = new Local() {
                        boolean xz(double x, double z) { return x > x0 - 0.5 - 1e-9 && x < x0 + sx - 0.5 + 1e-9 && z > z0 - 0.5 - 1e-9 && z < z0 + sz - 0.5 + 1e-9; }
                        public boolean inside(double x, double y, double z) { return y > y0 - 0.5 && y < y0 + sy - 0.5 && xz(x, z); }
                        public boolean erode(double x, double y, double z) { return walls ? xz(x, z) : inside(x, y, z); }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                integer("sx", "Size X", 9, 1, 1024, "Width in blocks"), integer("sy", "Size Y", 5, 1, 512, "Height in blocks"),
                integer("sz", "Size Z", 9, 1, 1024, "Depth in blocks"),
                hollow(true), THICK, bool("walls", "Walls only", false, "No floor and roof when hollow"),
                bool("center", "Centered", true, "Origin in the middle instead of the corner"), ROT, HALF));

        reg(new ShapeType("arch", "Arch", "Bridge, gate or window arch",
                p -> {
                    double span = eff(p.get("w"), p), rise = p.get("rise") + 0.5;
                    int d = p.i("d");
                    boolean filled = p.b("filled");
                    int axis = p.i("facing") == 0 ? 2 : 1; // span along X -> extrude along Z
                    Frame f = new Frame(axis, false, 0, true, false, false, p.b("even") ? 0.5 : 0);
                    f.hollowOverride = filled ? 0 : 1;
                    int R = (int) Math.ceil(span) + 1, RZ = (int) Math.ceil(rise) + 1;
                    f.bounds(-R, R, 0, d - 1, 0, RZ);
                    f.local = new Local() {
                        public boolean inside(double x, double y, double z) { return y > -0.5 && y < d - 0.5 && z > -0.5 && ell(x, z, span, rise); }
                        public boolean erode(double x, double y, double z) { return ell(x, z, span, rise); }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                radius("w", "Half span", 6, MAX_R2), num("rise", "Rise", 5, 0, MAX_R2, 1, "Height of the arch"),
                integer("d", "Depth", 1, 1, 512, "Thickness of the arch body"),
                THICK, bool("filled", "Filled", false, "Fill the arch (half disc)"),
                choice("facing", "Span along", 0, "Direction the arch spans", "X", "Z"), EVEN));

        reg(new ShapeType("spiralstairs", "Spiral staircase", "Steps winding around a centre pole",
                p -> {
                    double r = eff(p.get("r"), p), ri = p.get("ri");   // outer radius like the Circle shape
                    int h = p.i("h"), steps = p.i("steps"), rise = p.i("rise");
                    int dir = p.b("ccw") ? -1 : 1;
                    double start = Math.toRadians(p.get("rot"));
                    int pole = p.i("pole");
                    boolean wallOn = p.b("outer"), thick = p.b("solid");
                    // slab mode: every step is half a block higher than the one before (bottom slab, top slab, ...)
                    boolean slabs = p.b("slabs");
                    int wallTag = p.i("wmat") == 0 ? 3 : 4;   // wall / pole: the step block or an own block
                    Voxels out = out(p);
                    int R = (int) Math.ceil(r) + 2;
                    double sector = 2 * Math.PI / steps;
                    // even mode: centre between blocks, the same way as the Circle shape (centre at -0.5)
                    double cs = p.b("even") ? -0.5 : 0;
                    // the pole is a real Circle (same radius rules, hollow, wall thickness, even mode)
                    ShapeType circle = byId("circle");
                    boolean evenPole = p.b("evenpole");
                    P disc = k -> switch (k) {
                        case "r" -> ri; case "h" -> 1; case "hollow" -> 0; case "thick" -> 1;
                        case "even" -> evenPole ? 1 : 0; case "axis", "half", "rot" -> 0;
                        default -> p.get(k);
                    };
                    java.util.Set<Long> inPole = new java.util.HashSet<>();
                    Voxels dv = generate(circle, disc, cancelledOf(p));
                    for (int i = 0; i < dv.size; i++) inPole.add(((long) dv.x(i) << 32) ^ (dv.z(i) & 0xFFFFFFFFL));
                    if (pole != 0) {
                        P poleP = k -> switch (k) {
                            case "r" -> ri; case "h" -> h; case "hollow" -> pole == 2 ? 1 : 0; case "thick" -> Math.max(1, p.get("pthick"));
                            case "even" -> evenPole ? 1 : 0; case "axis", "half", "rot" -> 0;
                            default -> p.get(k);
                        };
                        Voxels pv = generate(circle, poleP, cancelledOf(p));
                        for (int i = 0; i < pv.size; i++) put(out, slabs, pv.x(i), pv.y(i), pv.z(i), wallTag);
                    }
                    for (int y = 0; y < h; y++) {
                        if (cancelledOf(p).getAsBoolean()) return;
                        for (int x = -R - 1; x <= R; x++) for (int z = -R - 1; z <= R; z++) {
                            if (inPole.contains(((long) x << 32) ^ (z & 0xFFFFFFFFL))) continue;   // pole / its shaft
                            double d = Math.hypot(x - cs, z - cs);
                            int put = 0;   // palette tag in slab mode: 1 bottom slab, 2 top slab, 3 full step, 4 wall / pole
                            if (wallOn && d > r && d <= r + 1) put = slabs ? wallTag : 3;
                            else if (d <= r) {
                                double a = Math.atan2(z - cs, x - cs) * dir - start;
                                a = ((a % (2 * Math.PI)) + 2 * Math.PI) % (2 * Math.PI);
                                int k = (int) Math.floor(a / sector);          // step sector of this block
                                if (slabs) {
                                    // step s lies in sector s % steps at layer s / 2: even steps are bottom slabs,
                                    // odd steps top slabs (or full blocks with solid steps, so nothing floats)
                                    if (Math.floorMod(2 * y, steps) == k) put = 1;
                                    else if (Math.floorMod(2 * y + 1, steps) == k) put = thick ? 3 : 2;
                                } else {
                                    int stepY = Math.floorMod(y / rise, steps);    // which sector is the step on this layer
                                    if (k == stepY && y % rise == rise - 1) put = 3;  // tread
                                    if (thick && k == stepY) put = 3;               // solid step (full rise)
                                }
                            }
                            if (put > 0) put(out, slabs, x, y, z, put);
                        }
                    }
                },
                integer("r", "Radius", 4, 1, 64, "Outer radius of the steps"),
                integer("ri", "Pole radius", 0, 0, 64, "Radius of the centre pole - the same as a Circle shape (0 = one block, even mode: 1 = 2x2)"),
                integer("h", "Height", 24, 1, 512, "Total height"),
                integer("steps", "Steps per turn", 12, 4, 64, "More steps = gentler stairs"),
                integer("rise", "Step height", 1, 1, 4, "Blocks between two steps (with slabs always half a block)"),
                bool("solid", "Solid steps", false, "Fill each step down to the one below. With slabs: every second step is a full block instead of a top slab (nothing floats, easier to place)"),
                choice("pole", "Centre pole", 1, "Column in the middle: none, solid, or hollow (a shaft you can use for light or a ladder)",
                        "None", "Solid", "Hollow"),
                bool("outer", "Outer wall", false, "Round wall around the stairs"),
                num("rot", "Start angle", 0, 0, 359.5, 15, "Where the first step is (0 = east)"),
                bool("ccw", "Counter-clockwise", false, "Turning direction going up"),
                bool("even", "Even mode (steps)", false, "Steps centred between blocks: even width (e.g. 10 instead of 9 or 11)"),
                bool("evenpole", "Even mode (pole)", false, "Pole centred between blocks like a Circle in even mode (normally the same as the steps)"),
                integer("pthick", "Pole wall thickness", 1, 1, 32, "Wall thickness of a hollow pole (like the Circle shape)"),
                bool("slabs", "Slab steps", false, "Build the steps from slabs: each step is half a block higher than the one before "
                        + "(bottom slab, top slab, ...). A turn climbs half as high, so use 8 or more steps per turn for headroom"),
                choice("smode", "Slab blocks", 0, "Any block: drawn in the shape colour like every other shape (slabs as half "
                        + "blocks), every block counts, nothing is marked wrong - only top / bottom is checked. "
                        + "Exact blocks: textured with the materials below, other blocks are marked wrong",
                        "Any block", "Exact blocks"),
                choice("smat", "Step material", 0, "Exact blocks: slabs of the steps and the full block of solid steps. "
                        + "Other blocks: Materials & swaps", SPIRAL_MATS[0]),
                choice("wmat", "Wall & pole block", 0, "Exact blocks: block of the outer wall and the centre pole",
                        WALL_MATS[0])));
        byId("spiralstairs").palette = ShapeType::spiralPalette;
        sections(byId("spiralstairs"), "Size", "r,h", "Steps", "steps,rise,solid,rot,ccw,even", "Centre pole", "pole,ri,evenpole,pthick",
                "Outer wall", "outer", "Slabs & blocks", "slabs,smode,smat,wmat");
        byId("spiralstairs").anyBlock = q -> q.i("smode") == 0;

        reg(new ShapeType("stairs", "Staircase", "Straight stairs going up towards east",
                p -> {
                    int w = p.i("w"), n = p.i("n"), run = p.i("run");
                    boolean filled = p.b("filled"), rail = p.b("rail");
                    Voxels out = out(p);
                    int z0 = -(w / 2);
                    for (int i = 0; i < n; i++) {
                        for (int r = 0; r < run; r++) {
                            int x = i * run + r;
                            for (int z = z0; z < z0 + w; z++) {
                                if (filled) for (int y = 0; y <= i; y++) out.add(x, y, z);
                                else out.add(x, i, z);
                            }
                            if (rail) { out.add(x, i + 1, z0 - 1); out.add(x, i + 1, z0 + w); }
                        }
                    }
                },
                integer("n", "Steps", 10, 1, 256, "Number of steps (= height)"),
                integer("w", "Width", 3, 1, 64, "Width of the stairs"),
                integer("run", "Step depth", 1, 1, 8, "Blocks per step: 2 = gentler"),
                bool("filled", "Filled below", false, "Solid stairs instead of a floating ramp"),
                bool("rail", "Railing", false, "Blocks on both sides one higher")));

        reg(new ShapeType("heart", "Heart", "Heart outline or filled heart",
                p -> {
                    double sz = Math.max(1, p.get("size"));
                    Frame f = frame2d(p);
                    int R = (int) Math.ceil(sz * 1.5) + 2;
                    int h = p.i("h");
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    Local heart = (x, y, z) -> {
                        double X = x / sz, Y = -z / sz + 0.15;   // north is the top of the heart
                        double q = X * X + Y * Y - 1;
                        return q * q * q - X * X * Y * Y * Y <= 0;
                    };
                    f.local = new Local() {
                        public boolean inside(double x, double y, double z) { return y > -0.5 && y < h - 0.5 && heart.inside(x, 0, z); }
                        public boolean erode(double x, double y, double z) { return heart.inside(x, 0, z); }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                num("size", "Size", 8, 1, 256, 1, "About half the width"), HEIGHT2D, hollow(true), THICK, EVEN, AXIS2D, ROT));

        reg(new ShapeType("ribdome", "Ribbed dome", "Dome made of ribs (like a cathedral)",
                p -> {
                    double r = eff(p.get("r"), p);
                    int ribs = p.i("ribs");
                    double rw = p.get("ribw") / 2.0 + 0.5;
                    boolean ring = p.b("ring"), cap = p.b("cap");
                    double off = Math.toRadians(p.get("rot"));
                    Frame f = new Frame(0, false, 0, true, true, true, p.b("even") ? 0.5 : 0);
                    f.hollowOverride = 1;
                    int R = (int) Math.ceil(r) + 1;
                    f.bounds(-R, R, 0, R, -R, R);
                    f.local = new Local() {
                        public boolean inside(double x, double y, double z) { return y > -0.5 && x * x + y * y + z * z <= r * r; }
                        public boolean erode(double x, double y, double z) { return x * x + y * y + z * z <= r * r; }
                        public boolean keep(double x, double y, double z) {
                            if (ring && y < 0.5) return true;
                            double rho = Math.sqrt(x * x + z * z);
                            if (cap && rho <= 1.5) return true;
                            if (rho < 0.01) return true;
                            double a = Math.atan2(z, x) - off;
                            double sector = 2 * Math.PI / ribs;
                            double m = ((a % sector) + sector) % sector;
                            double da = Math.min(m, sector - m);
                            return da * rho <= rw;
                        }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                radius("r", "Radius", 16, MAX_R3), integer("ribs", "Ribs", 8, 2, 64, "Number of ribs"),
                num("ribw", "Rib width", 1, 1, 9, 1, "Width of each rib in blocks"),
                bool("ring", "Base ring", true, "Closed ring at the bottom"),
                bool("cap", "Top cap", true, "Small closed top where the ribs meet"),
                num("rot", "Rotation", 0, 0, 359.5, 5, "Turns the ribs"), THICK, EVEN));

        reg(new ShapeType("flatspiral", "Flat spiral", "Snail spiral lying flat (paths, gardens)",
                p -> {
                    double r0 = p.get("r0"), r1 = p.get("r1"), turns = p.get("turns"), tube = p.get("tube");
                    int h = p.i("h");
                    int dir = p.b("ccw") ? -1 : 1;
                    double start = Math.toRadians(p.get("rot"));
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    double len = Math.abs(turns) * Math.PI * (r0 + r1) + 4;
                    int n = (int) Math.ceil(len * 4) + 2;
                    for (int s = 0; s <= n; s++) {
                        if ((s & 1023) == 0 && cancelledOf(p).getAsBoolean()) return;
                        double t = (double) s / n;
                        double a = start + dir * t * turns * 2 * Math.PI, rr = r0 + (r1 - r0) * t;
                        for (int y = 0; y < h; y++) ball(rr * Math.cos(a), y, rr * Math.sin(a), tube, 0, false, seen, out);
                    }
                },
                num("r0", "Start radius", 1, 0, MAX_R2, 1, "Radius in the middle"),
                num("r1", "End radius", 16, 0, MAX_R2, 1, "Radius at the outer end"),
                num("turns", "Turns", 3, 0.5, 64, 0.5, "Number of rounds"),
                num("tube", "Thickness", 0, 0, 8, 0.5, "Radius of the line (0 = one block)"),
                HEIGHT2D, num("rot", "Start angle", 0, 0, 359.5, 15, "Where the spiral starts"),
                bool("ccw", "Counter-clockwise", false, "Direction of the spiral")));

        reg(new ShapeType("wave", "Wave wall", "Wall that snakes left and right (sine wave)",
                p -> {
                    int len = p.i("len"), h = p.i("h");
                    double amp = p.get("amp"), wl = Math.max(2, p.get("wl")), tube = p.get("tube");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    int n = len * 4;
                    for (int s = 0; s <= n; s++) {
                        if ((s & 1023) == 0 && cancelledOf(p).getAsBoolean()) return;
                        double x = s / 4.0, z = amp * Math.sin(2 * Math.PI * x / wl);
                        for (int y = 0; y < h; y++) ball(x, y, z, tube, 0, false, seen, out);
                    }
                },
                integer("len", "Length", 32, 1, 1024, "Length along X"),
                num("amp", "Amplitude", 3, 0, 128, 0.5, "How far the wave swings out"),
                num("wl", "Wavelength", 16, 2, 512, 1, "Length of one full wave"),
                integer("h", "Height", 4, 1, 512, "Height of the wall"),
                num("tube", "Thickness", 0, 0, 8, 0.5, "0 = one block thick")));

        reg(new ShapeType("bridge", "Arch bridge", "Bridge on one big arch, with deck and railings",
                p -> {
                    int w = p.i("w"), d = p.i("d");
                    double rise = p.get("rise"), span = w + 0.5;
                    boolean rail = p.b("rail"), posts = p.b("posts");
                    int th = Math.max(1, p.i("archt"));
                    Voxels out = out(p);
                    int deckY = (int) Math.ceil(rise) + 1;
                    int z0 = -(d / 2);
                    for (int x = -w; x <= w; x++) {
                        // arch curve under the deck (thick ring of a half ellipse)
                        for (int y = 0; y < deckY; y++) {
                            double e = (x * x) / (span * span) + (y * y) / ((rise + 0.5) * (rise + 0.5));
                            double ei = (x * x) / Math.max(0.25, (span - th) * (span - th)) + (y * y) / Math.max(0.25, (rise + 0.5 - th) * (rise + 0.5 - th));
                            if (e <= 1 && ei > 1) for (int z = z0; z < z0 + d; z++) out.add(x, y, z);
                        }
                        for (int z = z0; z < z0 + d; z++) out.add(x, deckY, z);
                        if (rail) {
                            boolean post = posts && Math.floorMod(x + w, 4) == 0;
                            out.add(x, deckY + 1, z0); out.add(x, deckY + 1, z0 + d - 1);
                            if (post) { out.add(x, deckY + 2, z0); out.add(x, deckY + 2, z0 + d - 1); }
                        }
                    }
                },
                integer("w", "Half span", 10, 1, 256, "Half the length of the bridge"),
                num("rise", "Arch height", 5, 1, 128, 1, "How high the arch is"),
                integer("d", "Width", 5, 1, 32, "Width of the deck"),
                integer("archt", "Arch thickness", 1, 1, 8, "Thickness of the arch"),
                bool("rail", "Railings", true, "Walls on both sides of the deck"),
                bool("posts", "Posts", true, "Higher posts every 4 blocks")));

        reg(new ShapeType("beambridge", "Beam bridge", "Flat bridge on pillars",
                p -> {
                    int w = p.i("w"), d = p.i("d"), sp = Math.max(2, p.i("sp")), pd = p.i("pd"), ps = p.i("ps");
                    boolean rail = p.b("rail");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    int z0 = -(d / 2);
                    for (int x = -w; x <= w; x++) {
                        for (int z = z0; z < z0 + d; z++) put(out, seen, x, 0, z);
                        if (rail) { put(out, seen, x, 1, z0); put(out, seen, x, 1, z0 + d - 1); }
                    }
                    List<Integer> px = new ArrayList<>();
                    for (int x = -w; x <= w; x += sp) px.add(x);
                    if (px.get(px.size() - 1) != w) px.add(w);
                    for (int cx : px) for (int dx = 0; dx < ps; dx++) {
                        int x = Math.max(-w, Math.min(w, cx - ps / 2 + dx));
                        for (int y = -1; y >= -pd; y--) for (int z = z0; z < z0 + d; z++) put(out, seen, x, y, z);
                    }
                },
                integer("w", "Half length", 16, 1, 512, "Half the length of the bridge"),
                integer("d", "Width", 5, 1, 32, "Width of the deck"),
                integer("sp", "Pillar spacing", 8, 2, 128, "Distance between pillars"),
                integer("pd", "Pillar depth", 8, 0, 256, "How far the pillars go down"),
                integer("ps", "Pillar thickness", 1, 1, 5, "Thickness of the pillars along the bridge"),
                bool("rail", "Railings", true, "Walls on both sides of the deck")));

        reg(new ShapeType("suspension", "Suspension bridge", "Two towers with hanging cables",
                p -> {
                    int w = p.i("w"), d = p.i("d"), th = p.i("th"), hs = Math.max(1, p.i("hs"));
                    double sag = p.get("sag");
                    boolean back = p.b("back");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    int z0 = -(d / 2), zl = z0 - 1, zr = z0 + d;
                    int bs = back ? Math.max(2, w / 3) : 0;
                    for (int x = -w - bs; x <= w + bs; x++) for (int z = z0; z < z0 + d; z++) put(out, seen, x, 0, z);
                    for (int sx : new int[]{-w, w}) {
                        for (int y = 0; y <= th; y++) { put(out, seen, sx, y, zl); put(out, seen, sx, y, zr); }
                        for (int z = zl; z <= zr; z++) put(out, seen, sx, th, z);           // top crossbar
                        for (int z = zl; z <= zr; z++) put(out, seen, sx, th - 4 > 1 ? th - 4 : th, z);
                    }
                    for (int zc : new int[]{zl, zr}) {
                        int prev = Integer.MIN_VALUE;
                        for (int x = -w; x <= w; x++) {
                            double t = (double) x / w;
                            int cy = (int) Math.round(sag + (th - sag) * t * t);
                            // keep the cable connected when it gets steep
                            if (prev != Integer.MIN_VALUE) for (int y = Math.min(prev, cy) + 1; y < Math.max(prev, cy); y++) put(out, seen, x - (cy < prev ? 1 : 0), y, zc);
                            put(out, seen, x, cy, zc);
                            prev = cy;
                            if (Math.floorMod(x + w, hs) == 0 && Math.abs(x) != w) for (int y = 1; y < cy; y++) put(out, seen, x, y, zc);
                        }
                        if (back) {
                            seg(out, seen, -w, th, zc, -w - bs, 1, zc);
                            seg(out, seen, w, th, zc, w + bs, 1, zc);
                        }
                    }
                },
                integer("w", "Half span", 24, 4, 512, "Distance from the middle to a tower"),
                integer("d", "Width", 5, 1, 32, "Width of the deck"),
                integer("th", "Tower height", 16, 4, 256, "Height of the towers above the deck"),
                num("sag", "Cable low point", 2, 1, 64, 1, "Height of the cables in the middle"),
                integer("hs", "Hanger spacing", 2, 1, 16, "Distance between the vertical hangers"),
                bool("back", "Back stays", true, "Cables from the towers down to the banks")));

        reg(new ShapeType("viaduct", "Viaduct", "Row of arches like a Roman aqueduct",
                p -> {
                    int n = p.i("n"), a = p.i("a"), pw = p.i("pw"), H = p.i("h"), d = p.i("d");
                    double rise = Math.min(p.get("rise"), H - 1);
                    boolean rail = p.b("rail");
                    Voxels out = out(p);
                    int span = 2 * a + 1, L = n * span + (n + 1) * pw;
                    int x0 = -(L / 2);
                    int z0 = -(d / 2);
                    int spring = (int) Math.floor(H - 1 - rise);
                    for (int x = x0; x < x0 + L; x++) {
                        int lx = x - x0;
                        int cell = lx % (span + pw);
                        boolean inOpening = cell >= pw && lx < L - pw;
                        double dx = inOpening ? (cell - pw) - a : 0;
                        for (int y = 0; y <= H; y++) {
                            boolean open = false;
                            if (inOpening && y < H) {
                                if (y <= spring) open = true;
                                else {
                                    double k = 1 - (dx * dx) / ((a + 0.5) * (a + 0.5));
                                    open = k > 0 && (y - spring) < Math.sqrt(k) * (rise + 0.5);
                                }
                            }
                            if (!open) for (int z = z0; z < z0 + d; z++) out.add(x, y, z);
                        }
                        if (rail) { out.add(x, H + 1, z0); out.add(x, H + 1, z0 + d - 1); }
                    }
                },
                integer("n", "Arches", 5, 1, 64, "Number of arches"),
                integer("a", "Arch half width", 3, 1, 32, "Half the opening of each arch"),
                num("rise", "Arch height", 3, 1, 128, 1, "Height of the round part of each arch"),
                integer("pw", "Pier width", 2, 1, 16, "Width of the pillars between the arches"),
                integer("h", "Height", 10, 2, 256, "Height up to the deck"),
                integer("d", "Width", 3, 1, 32, "Thickness / deck width"),
                bool("rail", "Railings", false, "Low walls on the deck")));

        reg(new ShapeType("ropebridge", "Rope bridge", "Sagging bridge with rope railings",
                p -> {
                    int w = p.i("w"), d = p.i("d");
                    double sag = p.get("sag");
                    boolean posts = p.b("posts");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    int z0 = -(d / 2), zl = z0 - 1, zr = z0 + d;
                    for (int x = -w; x <= w; x++) {
                        double t = (double) x / w;
                        int y = (int) Math.round(-sag * (1 - t * t));
                        for (int z = z0; z < z0 + d; z++) put(out, seen, x, y, z);
                        put(out, seen, x, y + 2, zl); put(out, seen, x, y + 2, zr);      // hand ropes
                        if (Math.floorMod(x + w, 3) == 0) { put(out, seen, x, y + 1, zl); put(out, seen, x, y + 1, zr); }
                    }
                    if (posts) for (int sx : new int[]{-w - 1, w + 1}) for (int y = 0; y <= 3; y++) { put(out, seen, sx, y, zl); put(out, seen, sx, y, zr); }
                },
                integer("w", "Half length", 12, 2, 256, "Half the length of the bridge"),
                integer("d", "Width", 2, 1, 8, "Width of the walkway"),
                num("sag", "Sag", 3, 0, 64, 1, "How far the middle hangs down"),
                bool("posts", "End posts", true, "Posts at both ends")));

        reg(new ShapeType("covered", "Covered bridge", "Bridge with walls and a gable roof",
                p -> {
                    int w = p.i("w"), d = p.i("d"), wh = p.i("wh");
                    boolean windows = p.b("win");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    int z0 = -(d / 2), zl = z0 - 1, zr = z0 + d;
                    for (int x = -w; x <= w; x++) {
                        for (int z = zl; z <= zr; z++) put(out, seen, x, 0, z);
                        for (int y = 1; y <= wh; y++) {
                            boolean hole = windows && y == 2 && wh >= 3 && Math.floorMod(x + w, 4) == 2;
                            if (!hole) { put(out, seen, x, y, zl); put(out, seen, x, y, zr); }
                        }
                        // gable roof: two slopes meeting in the middle
                        for (int k = 0; ; k++) {
                            int a = zl - 1 + k, b = zr + 1 - k, y = wh + 1 + k;
                            if (a > b) break;
                            put(out, seen, x, y, a); put(out, seen, x, y, b);
                            if (a == b || a + 1 == b) break;
                        }
                    }
                },
                integer("w", "Half length", 10, 1, 256, "Half the length of the bridge"),
                integer("d", "Inner width", 3, 1, 16, "Width inside the walls"),
                integer("wh", "Wall height", 3, 1, 16, "Height of the side walls"),
                bool("win", "Windows", true, "Openings in the walls every 4 blocks")));

        reg(new ShapeType("truss", "Truss bridge", "Steel-style bridge with triangle trusses",
                p -> {
                    int w = p.i("w"), d = p.i("d"), th = p.i("th");
                    int pn = Math.max(2, p.i("pl"));
                    boolean top = p.b("top");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    int z0 = -(d / 2), zl = z0 - 1, zr = z0 + d;
                    for (int x = -w; x <= w; x++) for (int z = zl; z <= zr; z++) put(out, seen, x, 0, z);
                    // panel nodes along the bridge
                    List<Integer> nodes = new ArrayList<>();
                    for (int x = -w; x <= w; x += pn) nodes.add(x);
                    if (nodes.get(nodes.size() - 1) != w) nodes.add(w);
                    int m = nodes.size() - 1;
                    for (int zc : new int[]{zl, zr}) {
                        if (m >= 2) seg(out, seen, nodes.get(1), th, zc, nodes.get(m - 1), th, zc);   // top chord
                        for (int k = 0; k < m; k++) {
                            int xa = nodes.get(k), xb = nodes.get(k + 1);
                            boolean endA = k == 0, endB = k == m - 1;
                            if (endA) seg(out, seen, xa, 0, zc, xb, th, zc);                 // end posts (slanted)
                            else if (endB) seg(out, seen, xa, th, zc, xb, 0, zc);
                            else {
                                if (k % 2 == 1) seg(out, seen, xa, th, zc, xb, 0, zc);       // Warren zigzag
                                else seg(out, seen, xa, 0, zc, xb, th, zc);
                                seg(out, seen, xb, 0, zc, xb, th, zc);                       // verticals
                            }
                        }
                    }
                    if (top && m >= 2) for (int k = 1; k < m; k++) for (int z = zl; z <= zr; z++) put(out, seen, nodes.get(k), th, z);
                },
                integer("w", "Half length", 16, 4, 512, "Half the length of the bridge"),
                integer("d", "Width", 4, 1, 32, "Width of the deck between the trusses"),
                integer("th", "Truss height", 5, 2, 32, "Height of the side trusses"),
                integer("pl", "Panel length", 5, 2, 32, "Distance between truss nodes"),
                bool("top", "Top bracing", true, "Beams across the top")));

        reg(new ShapeType("castletower", "Castle tower", "Round tower with battlements and an optional roof",
                p -> {
                    double r = eff(p.get("r"), p);
                    int h = p.i("h"), roof = p.i("roof"), mw = Math.max(1, p.i("mw"));
                    boolean even = p.b("even");
                    double sh = even ? 0.5 : 0;
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    int R = (int) Math.ceil(r) + 2;
                    for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
                        double fx = x + sh, fz = z + sh;
                        double d = Math.sqrt(fx * fx + fz * fz);
                        boolean wall = d <= r && d > r - 1.0;
                        if (!wall) {
                            // keep the ring closed at the diagonals
                            boolean in = d <= r;
                            if (in) for (int[] o : new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) {
                                double ox = fx + o[0], oz = fz + o[1];
                                if (Math.sqrt(ox * ox + oz * oz) > r) wall = true;
                            }
                        }
                        if (wall) {
                            for (int y = 0; y < h; y++) put(out, seen, x, y, z);
                            // battlements: merlons and gaps around the top
                            double ang = Math.atan2(fz, fx) + Math.PI;
                            int seg = (int) Math.floor(ang * r / mw);
                            if (seg % 2 == 0) put(out, seen, x, h, z);
                        } else if (d <= r && p.b("floor")) put(out, seen, x, h - 1, z);
                    }
                    if (roof > 0) {
                        double rr = r + 1;
                        for (int y = 0; y <= roof; y++) {
                            double rad = rr * (1 - (double) y / (roof + 1));
                            for (int x = -R - 1; x <= R + 1; x++) for (int z = -R - 1; z <= R + 1; z++) {
                                double fx = x + sh, fz = z + sh, d = Math.sqrt(fx * fx + fz * fz);
                                if (d <= rad && d > rad - 1.2) put(out, seen, x, h + 1 + y, z);
                            }
                        }
                    }
                },
                radius("r", "Radius", 6, 64), integer("h", "Height", 16, 2, 256, "Height up to the battlements"),
                integer("mw", "Merlon width", 1, 1, 4, "Width of the battlement teeth"),
                bool("floor", "Top floor", true, "Floor behind the battlements"),
                integer("roof", "Roof height", 0, 0, 64, "0 = flat top with battlements, else a pointed roof"), EVEN));

        reg(new ShapeType("battlewall", "Battlement wall", "Castle wall with a walkway and battlements",
                p -> {
                    int len = p.i("len"), h = p.i("h"), t = p.i("t"), mw = Math.max(1, p.i("mw"));
                    boolean both = p.b("both");
                    Voxels out = out(p);
                    for (int x = 0; x < len; x++) {
                        for (int y = 0; y < h; y++) for (int z = 0; z < t; z++) out.add(x, y, z);
                        boolean merlon = (x / mw) % 2 == 0;
                        if (merlon) {
                            out.add(x, h, 0);
                            if (both && t > 1) out.add(x, h, t - 1);
                        }
                    }
                },
                integer("len", "Length", 24, 1, 1024, "Length along X"), integer("h", "Height", 8, 1, 256, "Height of the wall"),
                integer("t", "Thickness", 3, 1, 16, "Thickness (= walkway width)"),
                integer("mw", "Merlon width", 1, 1, 4, "Width of the battlement teeth"),
                bool("both", "Both sides", false, "Battlements on the inner side too")));

        reg(new ShapeType("pointedarch", "Pointed arch", "Gothic arch for doors and windows",
                p -> {
                    int w = p.i("w"), hs = p.i("hs"), th = p.i("th"), d = p.i("d");
                    boolean filled = p.b("filled");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    // two circle arcs with radius = width, centred on the opposite side (classic equilateral arch)
                    double half = w / 2.0, R = w;
                    double topH = Math.sqrt(R * R - half * half);
                    int H = hs + (int) Math.ceil(topH) + 1;
                    for (int x = 0; x <= w; x++) for (int y = 0; y <= H; y++) {
                        double dx = x - half;
                        boolean inOuter, inInner;
                        if (y < hs) {
                            inOuter = Math.abs(dx) <= half;
                            inInner = Math.abs(dx) <= half - th;
                        } else {
                            double yy = y - hs;
                            double dl = Math.hypot(x - w, yy), dr = Math.hypot(x, yy); // centres at the far feet
                            inOuter = dl <= R + 0.5 && dr <= R + 0.5;
                            inInner = dl <= R + 0.5 - th && dr <= R + 0.5 - th;
                        }
                        if (inOuter && (filled || !inInner)) for (int z = 0; z < d; z++) put(out, seen, x - w / 2, y, z);
                    }
                },
                integer("w", "Width", 6, 2, 128, "Opening width"),
                integer("hs", "Side height", 4, 0, 128, "Straight part before the arch starts"),
                integer("th", "Frame thickness", 1, 1, 8, "Thickness of the frame"),
                integer("d", "Depth", 1, 1, 32, "Depth into the wall"),
                bool("filled", "Filled", false, "Solid arch instead of a frame")));

        reg(new ShapeType("coolingtower", "Cooling tower", "Curved tower that narrows in the middle (hyperboloid)",
                p -> {
                    double rb = p.get("rb"), rw = p.get("rw"), rt = p.get("rt");
                    int h = p.i("h");
                    double wy = p.get("wy") / 100.0 * (h - 1);
                    Frame f = new Frame(0, false, 0, true, false, true, p.b("even") ? 0.5 : 0);
                    int R = (int) Math.ceil(Math.max(rb, rt) + 1) + 1;
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    double add = half(p);
                    f.local = new Local() {
                        double rad(double y) {
                            double yy = Math.max(0, Math.min(h - 1, y));
                            // smooth curve through bottom, waist and top radius
                            double t = yy <= wy ? (wy - yy) / Math.max(1, wy) : (yy - wy) / Math.max(1, h - 1 - wy);
                            double end = yy <= wy ? rb : rt;
                            return Math.sqrt(rw * rw + (end * end - rw * rw) * t * t) + add;
                        }
                        public boolean inside(double x, double y, double z) { return y > -0.5 && y < h - 0.5 && x * x + z * z <= rad(y) * rad(y); }
                        public boolean erode(double x, double y, double z) { return x * x + z * z <= rad(y) * rad(y); }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                num("rb", "Bottom radius", 14, 1, MAX_R2, 1, "Radius at the bottom"),
                num("rw", "Waist radius", 9, 1, MAX_R2, 1, "Radius at the narrowest point"),
                num("rt", "Top radius", 11, 1, MAX_R2, 1, "Radius at the top"),
                integer("h", "Height", 40, 2, 512, "Height of the tower"),
                num("wy", "Waist height %", 70, 5, 95, 5, "Where the narrowest point is"),
                hollow(true), THICK, EVEN));

        reg(new ShapeType("oniondome", "Onion dome", "Bulb-shaped dome with a pointed tip",
                p -> {
                    double r = p.get("r");
                    int h = p.i("h");
                    double neck = p.get("neck");
                    Frame f = new Frame(0, false, 0, true, false, true, p.b("even") ? 0.5 : 0);
                    int R = (int) Math.ceil(r * 1.0) + 2;
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    double add = half(p);
                    f.local = new Local() {
                        double rad(double y) {
                            double t = Math.max(0, Math.min(1, y / Math.max(1, h - 1)));
                            double base = neck + (r - neck) * Math.sin(Math.min(1, t / 0.4) * Math.PI / 2); // widen
                            if (t <= 0.4) return base + add;
                            double u = (t - 0.4) / 0.6;                                                 // narrow to a tip
                            return r * Math.pow(Math.cos(u * Math.PI / 2), 1.6) + add * (1 - u);
                        }
                        public boolean inside(double x, double y, double z) { return y > -0.5 && y < h - 0.5 && x * x + z * z <= rad(y) * rad(y); }
                        public boolean erode(double x, double y, double z) { return x * x + z * z <= rad(y) * rad(y); }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                num("r", "Radius", 8, 2, 128, 1, "Widest radius of the bulb"),
                integer("h", "Height", 20, 4, 512, "Total height incl. tip"),
                num("neck", "Base radius", 5, 0, 128, 1, "Radius where the dome sits on the tower"),
                hollow(true), THICK, EVEN));

        reg(new ShapeType("ziggurat", "Ziggurat", "Stepped pyramid",
                p -> {
                    int bx = p.i("bx"), bz = p.i("bz"), steps = p.i("steps"), sh = p.i("sh"), inset = p.i("inset");
                    boolean hollow = p.b("hollow");
                    Voxels out = out(p);
                    int y = 0;
                    for (int s = 0; s < steps; s++) {
                        int hx = bx - s * inset, hz = bz - s * inset;
                        if (hx < 0 || hz < 0) break;
                        for (int k = 0; k < sh; k++, y++) {
                            for (int x = -hx; x <= hx; x++) for (int z = -hz; z <= hz; z++) {
                                boolean edge = Math.abs(x) == hx || Math.abs(z) == hz;
                                boolean topOfStep = k == sh - 1 && (Math.abs(x) > hx - inset || Math.abs(z) > hz - inset || s == steps - 1);
                                if (!hollow || edge || topOfStep) out.add(x, y, z);
                            }
                        }
                    }
                },
                integer("bx", "Half width X", 12, 1, 256, "Half width of the bottom step"),
                integer("bz", "Half width Z", 12, 1, 256, "Half depth of the bottom step"),
                integer("steps", "Steps", 5, 1, 64, "Number of levels"),
                integer("sh", "Step height", 3, 1, 32, "Height of each level"),
                integer("inset", "Step inset", 2, 1, 32, "How far each level steps in"),
                hollow(true)));

        reg(new ShapeType("text", "Text", "Letters and numbers in a pixel font",
                p -> {
                    String text = textOf(p);
                    int sc = Math.max(1, p.i("scale")), d = Math.max(1, p.i("d"));
                    boolean flat = p.i("lay") == 1;
                    Voxels out = out(p);
                    int cx = 0;
                    for (char ch : text.toCharArray()) {
                        String[] g = Font5x7.glyph(ch);
                        int gw = g[0].length();
                        for (int row = 0; row < 7; row++) for (int col = 0; col < gw; col++) {
                            if (g[row].charAt(col) != '#') continue;
                            for (int a = 0; a < sc; a++) for (int b = 0; b < sc; b++) for (int k = 0; k < d; k++) {
                                int x = cx + col * sc + a, v = (6 - row) * sc + b;
                                if (flat) out.add(x, k, -v); else out.add(x, v, k);
                            }
                        }
                        cx += (gw + 1) * sc;
                    }
                },
                integer("scale", "Scale", 1, 1, 16, "Size of each pixel in blocks"),
                integer("d", "Depth", 1, 1, 16, "Thickness of the letters"),
                choice("lay", "Placement", 0, "Standing (like a sign) or lying on the ground", "Standing", "Lying")));

        reg(new ShapeType("grid", "Grid", "Square grid of lines, e.g. for city planning or farms",
                p -> {
                    int sx = p.i("sx"), sz = p.i("sz"), cell = Math.max(2, p.i("cell")), lw = Math.max(1, p.i("lw"));
                    Voxels out = out(p);
                    for (int x = 0; x < sx; x++) for (int z = 0; z < sz; z++) {
                        boolean onX = (x % cell) < lw || x == sx - 1, onZ = (z % cell) < lw || z == sz - 1;
                        if (onX || onZ) out.add(x, 0, z);
                    }
                },
                integer("sx", "Size X", 49, 2, 1024, "Width in blocks"), integer("sz", "Size Z", 49, 2, 1024, "Depth in blocks"),
                integer("cell", "Cell size", 8, 2, 256, "Distance between the lines"),
                integer("lw", "Line width", 1, 1, 16, "Width of the lines")));

        reg(new ShapeType("blueprint", "Blueprint", "A build you captured: every cube is one block of it",
                p -> {
                    Blueprint b = Blueprint.get(ShapeType.BLUEPRINT.get());
                    Voxels out = out(p);
                    if (b == null) { out.error = "Blueprint not found"; return; }
                    for (int i = 0; i < b.size(); i++) {
                        if ((i & 0xFFFF) == 0 && cancelledOf(p).getAsBoolean()) return;
                        out.addTagged(b.xyz[3 * i], b.xyz[3 * i + 1], b.xyz[3 * i + 2], b.pal[i] + 1);
                    }
                }));

        reg(new ShapeType("helix", "Helix", "Spiral line / twisted pillar",
                p -> {
                    double r = p.get("r"), tube = p.get("tube");
                    int h = p.i("h");
                    double turns = p.get("turns"), start = Math.toRadians(p.get("rot"));
                    int dir = p.b("ccw") ? -1 : 1;
                    int axis = p.i("axis");
                    boolean flip = p.b("flip");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    double len = Math.abs(turns) * 2 * Math.PI * Math.max(r, 1) + h;
                    int steps = (int) Math.ceil(len * 4) + 2;
                    for (int s = 0; s <= steps; s++) {
                        if ((s & 1023) == 0 && cancelledOf(p).getAsBoolean()) return;
                        double t = (double) s / steps;
                        double a = start + dir * t * turns * 2 * Math.PI;
                        double x = r * Math.cos(a), z = r * Math.sin(a), y = t * (h - 1);
                        ball(x, y, z, tube, axis, flip, seen, out);
                    }
                },
                radius("r", "Radius", 6, MAX_R2), integer("h", "Height", 24, 1, 512, "Height in blocks"),
                num("turns", "Turns", 2, 0.5, 64, 0.5, "Full rotations"), num("tube", "Thickness", 0, 0, 16, 0.5, "Radius of the spiral line"),
                num("rot", "Start angle", 0, 0, 359.5, 15, "Where the spiral starts"),
                bool("ccw", "Counter-clockwise", false, "Direction of the spiral"), AXIS3D, FLIP));

        reg(new ShapeType("line", "Line", "Straight line between two points",
                p -> {
                    int dx = p.i("dx"), dy = p.i("dy"), dz = p.i("dz");
                    double tube = p.get("tube");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    int n = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
                    int steps = Math.max(1, n * 2);
                    for (int s = 0; s <= steps; s++) {
                        if ((s & 1023) == 0 && cancelledOf(p).getAsBoolean()) return;
                        double t = (double) s / steps;
                        ball(dx * t, dy * t, dz * t, tube, 0, false, seen, out);
                    }
                },
                integer("dx", "End X", 10, -1024, 1024, "End point relative to origin"),
                integer("dy", "End Y", 5, -512, 512, "End point relative to origin"),
                integer("dz", "End Z", 0, -1024, 1024, "End point relative to origin"),
                num("tube", "Thickness", 0, 0, 16, 0.5, "Radius of the line")));
    }

    // ------------------------------------------------------------------ more shapes (1.17)
    static {
        // ---------- flat
        reg(new ShapeType("roundrect", "Rounded rectangle", "Rectangle with round corners (plazas, rooms, pools)",
                p -> {
                    double hx = p.get("rx") + 0.5, hz = p.get("rz") + 0.5, cr = Math.min(p.get("cr"), Math.min(hx, hz));
                    int h = p.i("h");
                    Frame f = frame2d(p);
                    int R = (int) Math.ceil(Math.max(hx, hz)) + 1;
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    f.local = new Local() {
                        boolean in(double x, double z) {
                            double ax = Math.abs(x), az = Math.abs(z);
                            if (ax > hx || az > hz) return false;
                            double dx = ax - (hx - cr), dz = az - (hz - cr);
                            return dx <= 0 || dz <= 0 || dx * dx + dz * dz <= cr * cr;
                        }
                        public boolean inside(double x, double y, double z) { return y > -0.5 && y < h - 0.5 && in(x, z); }
                        public boolean erode(double x, double y, double z) { return in(x, z); }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                num("rx", "Half width X", 10, 1, MAX_R2, 1, "Centre to edge"), num("rz", "Half width Z", 6, 1, MAX_R2, 1, "Centre to edge"),
                num("cr", "Corner radius", 3, 0, 128, 1, "Roundness of the corners"), HEIGHT2D, hollow(true), THICK, EVEN, AXIS2D, ROT));

        reg(new ShapeType("squircle", "Squircle", "Between circle and square (superellipse)",
                p -> {
                    double r = eff(p.get("r"), p), n = Math.max(0.5, p.get("n"));
                    int h = p.i("h");
                    Frame f = frame2d(p);
                    int R = (int) Math.ceil(r) + 1;
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    f.local = new Local() {
                        boolean in(double x, double z) { return Math.pow(Math.abs(x) / r, n) + Math.pow(Math.abs(z) / r, n) <= 1 + 1e-9; }
                        public boolean inside(double x, double y, double z) { return y > -0.5 && y < h - 0.5 && in(x, z); }
                        public boolean erode(double x, double y, double z) { return in(x, z); }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                radius("r", "Radius", 12, MAX_R2), num("n", "Squareness", 4, 1, 12, 0.5, "2 = circle, higher = more square, 1 = diamond"),
                HEIGHT2D, hollow(true), THICK, EVEN, AXIS2D, ROT));

        reg(new ShapeType("crescent", "Crescent", "Moon shape: a circle with a bite taken out",
                p -> {
                    double r = eff(p.get("r"), p), cut = p.get("cut"), r2 = r * Math.max(0.2, p.get("cutr") / 100.0);
                    int h = p.i("h");
                    Frame f = frame2d(p);
                    int R = (int) Math.ceil(r) + 1;
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    f.local = new Local() {
                        boolean in(double x, double z) { double dx = x - cut; return x * x + z * z <= r * r && dx * dx + z * z > r2 * r2; }
                        public boolean inside(double x, double y, double z) { return y > -0.5 && y < h - 0.5 && in(x, z); }
                        public boolean erode(double x, double y, double z) { return in(x, z); }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                radius("r", "Radius", 12, MAX_R2), num("cut", "Bite offset", 6, 0, MAX_R2, 1, "How far the cut-out circle is moved"),
                num("cutr", "Bite size %", 90, 20, 120, 5, "Size of the cut-out circle"), HEIGHT2D, hollow(false), THICK, EVEN, AXIS2D, ROT));

        reg(new ShapeType("cross", "Cross", "Plus sign / cross, e.g. for paths or symbols",
                p -> {
                    double a = p.get("arm") + 0.5, w = p.get("w") / 2.0;
                    int h = p.i("h");
                    Frame f = frame2d(p);
                    int R = (int) Math.ceil(a) + 1;
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    f.local = new Local() {
                        boolean in(double x, double z) {
                            double ax = Math.abs(x), az = Math.abs(z);
                            return (ax <= a && az < w) || (az <= a && ax < w);
                        }
                        public boolean inside(double x, double y, double z) { return y > -0.5 && y < h - 0.5 && in(x, z); }
                        public boolean erode(double x, double y, double z) { return in(x, z); }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                num("arm", "Arm length", 10, 1, MAX_R2, 1, "Centre to the end of an arm"), integer("w", "Arm width", 3, 1, 64, "Width of the arms"),
                HEIGHT2D, hollow(false), THICK, EVEN, AXIS2D, ROT));

        reg(new ShapeType("wheel", "Wheel", "Ring with spokes and a hub (rose windows, wheels, plazas)",
                p -> {
                    double r = eff(p.get("r"), p), hub = p.get("hub"), sw = p.get("sw") / 2.0, rw = p.i("rw");
                    int spokes = Math.max(0, p.i("spokes")), h = p.i("h");
                    Frame f = frame2d(p);
                    int R = (int) Math.ceil(r) + 1;
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    f.local = new Local() {
                        boolean in(double x, double z) {
                            double d = Math.sqrt(x * x + z * z);
                            if (d > r) return false;
                            if (d > r - rw || d <= hub + 0.5) return true;
                            for (int s = 0; s < spokes; s++) {
                                double ang = Math.PI * 2 * s / spokes, cx = Math.cos(ang), cz = Math.sin(ang);
                                double along = x * cx + z * cz, side = -x * cz + z * cx;
                                if (along > 0 && Math.abs(side) < sw) return true;
                            }
                            return false;
                        }
                        public boolean inside(double x, double y, double z) { return y > -0.5 && y < h - 0.5 && in(x, z); }
                    };
                    f.hollowOverride = 0;
                    f.run(p, out(p), cancelledOf(p));
                },
                radius("r", "Radius", 12, MAX_R2), integer("rw", "Rim width", 1, 1, 16, "Thickness of the outer ring"),
                integer("spokes", "Spokes", 8, 0, 64, "Number of spokes"), num("sw", "Spoke width", 1, 1, 9, 1, "Width of the spokes"),
                num("hub", "Hub radius", 2, 0, 64, 1, "Size of the centre"), HEIGHT2D, EVEN, AXIS2D, ROT));

        // ---------- round
        reg(new ShapeType("capsule", "Capsule", "Pill shape: cylinder with round ends (tanks, airships)",
                p -> {
                    double r = eff(p.get("r"), p);
                    int len = p.i("len");
                    double hl = Math.max(0, (len - 1) / 2.0);
                    Frame f = frame3d(p, p.i("axis"), false, true);
                    int R = (int) Math.ceil(r) + 1, L = (int) Math.ceil(hl + r) + 1;
                    f.bounds(-R, R, -L, L, -R, R);
                    f.local = (x, y, z) -> {
                        double cy = Math.max(-hl, Math.min(hl, y)), dy = y - cy;
                        return x * x + dy * dy + z * z <= r * r;
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                radius("r", "Radius", 6, MAX_R3), integer("len", "Length", 20, 1, 1024, "Length of the straight part"),
                hollow(true), THICK, EVEN, choice("axis", "Axis", 1, "Direction of the length", "Y (up)", "X", "Z"), ROT));

        reg(new ShapeType("paraboloid", "Paraboloid", "Parabolic dome, dish or bowl",
                p -> {
                    double r = eff(p.get("r"), p);
                    int h = p.i("h");
                    boolean caps = p.b("caps");
                    Frame f = frame3d(p, 0, p.b("flip"), false);
                    int R = (int) Math.ceil(r) + 1;
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    f.local = new Local() {
                        public boolean inside(double x, double y, double z) {
                            if (y <= -0.5 || y >= h - 0.5) return false;
                            return (x * x + z * z) / (r * r) <= 1 - (y + 0.5) / h + 1.0 / h;
                        }
                        public boolean erode(double x, double y, double z) {
                            if (caps) return inside(x, y, z);
                            return y < h - 0.5 && (x * x + z * z) / (r * r) <= 1 - (Math.max(y, 0) + 0.5) / h + 1.0 / h;
                        }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                radius("r", "Radius", 12, MAX_R2), integer("h", "Height", 12, 1, 512, "Height of the dome"),
                hollow(true), THICK, bool("caps", "Closed base", false, "Close the base when hollow"), EVEN,
                bool("flip", "Bowl", false, "Opening upwards (dish / bowl)")));

        reg(new ShapeType("roundcube", "Rounded cube", "Cube with round edges (superellipsoid)",
                p -> {
                    double r = eff(p.get("r"), p), ry = eff(p.get("ry"), p), n = Math.max(1, p.get("n"));
                    Frame f = frame3d(p, 0, false, true);
                    int R = (int) Math.ceil(r) + 1, RY = (int) Math.ceil(ry) + 1;
                    f.bounds(-R, R, -RY, RY, -R, R);
                    f.local = (x, y, z) -> Math.pow(Math.abs(x) / r, n) + Math.pow(Math.abs(y) / ry, n) + Math.pow(Math.abs(z) / r, n) <= 1 + 1e-9;
                    f.run(p, out(p), cancelledOf(p));
                },
                radius("r", "Half width", 10, MAX_R3), radius("ry", "Half height", 10, MAX_R3),
                num("n", "Squareness", 4, 1, 12, 0.5, "2 = sphere, higher = more cube, 1 = octahedron"), hollow(true), THICK, EVEN, ROT, HALF));

        // ---------- towers & bodies
        reg(new ShapeType("barrel", "Barrel", "Cylinder that bulges in the middle (barrels, towers, vases)",
                p -> {
                    double r = eff(p.get("r"), p), bulge = p.get("bulge");
                    int h = p.i("h");
                    boolean caps = p.b("caps");
                    Frame f = frame3d(p, p.i("axis"), false, false);
                    int R = (int) Math.ceil(r + Math.max(0, bulge)) + 1;
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    f.local = new Local() {
                        double rad(double y) { return r + bulge * Math.sin(Math.PI * Math.max(0, Math.min(1, (y + 0.5) / h))); }
                        public boolean inside(double x, double y, double z) { double q = rad(y); return y > -0.5 && y < h - 0.5 && x * x + z * z <= q * q; }
                        public boolean erode(double x, double y, double z) {
                            if (caps) return inside(x, y, z);
                            double q = rad(Math.max(-0.4, Math.min(h - 0.6, y)));
                            return x * x + z * z <= q * q;
                        }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                radius("r", "End radius", 6, MAX_R2), num("bulge", "Bulge", 2, -32, 64, 0.5, "Extra radius in the middle (negative = waist)"),
                integer("h", "Height", 14, 1, 512, "Height in blocks"), hollow(true), THICK, bool("caps", "Floor & roof", false, "Close the ends when hollow"),
                EVEN, AXIS3D));

        reg(new ShapeType("twisted", "Twisted tower", "Square or polygon tower that twists as it rises",
                p -> {
                    double r = p.get("r") + 0.5, twist = Math.toRadians(p.get("twist"));
                    int h = p.i("h"), sides = Math.max(3, p.i("sides"));
                    double taper = p.get("taper") / 100.0;
                    boolean caps = p.b("caps");
                    Frame f = frame3d(p, 0, false, false);
                    int R = (int) Math.ceil(r) + 1;
                    f.bounds(-R, R, 0, h - 1, -R, R);
                    f.local = new Local() {
                        boolean in(double x, double y, double z) {
                            double t = h <= 1 ? 0 : Math.max(0, Math.min(1, y / (h - 1)));
                            double a = -twist * t, c = Math.cos(a), s = Math.sin(a);
                            double qx = x * c - z * s, qz = x * s + z * c;
                            double rr = r * (1 - taper * t);
                            // regular polygon with apothem rr
                            double ang = Math.atan2(qz, qx), seg = Math.PI * 2 / sides;
                            double k = Math.floor((ang + seg / 2) / seg) * seg;
                            return qx * Math.cos(k) + qz * Math.sin(k) <= rr;
                        }
                        public boolean inside(double x, double y, double z) { return y > -0.5 && y < h - 0.5 && in(x, y, z); }
                        public boolean erode(double x, double y, double z) { return caps ? inside(x, y, z) : in(x, Math.max(0, Math.min(h - 1, y)), z); }
                    };
                    f.run(p, out(p), cancelledOf(p));
                },
                num("r", "Size", 6, 1, MAX_R2, 1, "Centre to the middle of a side"), integer("sides", "Sides", 4, 3, 16, "4 = square tower"),
                integer("h", "Height", 30, 1, 512, "Height in blocks"), num("twist", "Twist", 90, -720, 720, 15, "Total turn in degrees from bottom to top"),
                num("taper", "Taper %", 0, 0, 95, 5, "Gets thinner towards the top"),
                hollow(true), THICK, bool("caps", "Floor & roof", false, "Close the ends when hollow"), ROT));

        reg(new ShapeType("obelisk", "Obelisk", "Tall tapering square pillar with a pyramid tip",
                p -> {
                    double b = p.get("w") / 2.0, t = p.get("top") / 2.0;
                    int h = p.i("h"), tip = p.i("tip");
                    Frame f = frame3d(p, 0, false, false);
                    int R = (int) Math.ceil(Math.max(b, t)) + 1;
                    f.bounds(-R, R, 0, h + tip - 1, -R, R);
                    f.local = (x, y, z) -> {
                        if (y <= -0.5 || y >= h + tip - 0.5) return false;
                        double half;
                        if (y < h - 0.5) half = b + (t - b) * (h <= 1 ? 0 : Math.max(0, y) / (h - 1));
                        else half = t * (1 - (y - (h - 0.5)) / Math.max(1, tip));
                        return Math.abs(x) < half + 1e-9 && Math.abs(z) < half + 1e-9;
                    };
                    f.hollowOverride = 0;
                    f.run(p, out(p), cancelledOf(p));
                },
                integer("w", "Base width", 5, 1, 64, "Width at the bottom"), integer("top", "Top width", 3, 1, 64, "Width under the tip"),
                integer("h", "Height", 24, 1, 512, "Height of the shaft"), integer("tip", "Tip height", 3, 0, 64, "Height of the pyramid tip"), ROT));

        // ---------- buildings & roofs
        reg(new ShapeType("gableroof", "Gable roof", "Saddle roof: two slopes meeting at a ridge",
                p -> {
                    int len = p.i("len"), w = p.i("w");
                    double slope = p.get("slope"), hw = w / 2.0;
                    boolean filled = p.b("filled"), ends = p.b("ends");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    int over = p.i("over");
                    int top = (int) Math.ceil(hw * slope) + 1;
                    for (int x = -over; x < len + over; x++) for (int z = 0; z < w; z++) {
                        double dz = Math.min(z + 0.5, w - (z + 0.5));      // distance to the eave
                        double yTop = dz * slope - 0.5;
                        int y1 = (int) Math.floor(yTop + 1e-9);
                        boolean end = x == 0 || x == len - 1;
                        for (int y = 0; y <= Math.min(y1, top); y++) {
                            boolean surface = y > (dz - 1) * slope - 0.5 - 1e-9;   // part of the sloped skin
                            if (filled || surface || (ends && end && x >= 0 && x < len)) put(out, seen, x, y, z);
                        }
                    }
                },
                integer("len", "Length", 16, 1, 1024, "Along X (ridge direction)"), integer("w", "Width", 9, 1, 256, "Across the ridge (Z)"),
                num("slope", "Slope", 1, 0.25, 4, 0.25, "Height per block: 1 = 45° (stairs), 0.5 = slabs"),
                integer("over", "Overhang", 0, 0, 8, "Roof sticks out at the gable ends"),
                bool("ends", "Gable walls", true, "Close the triangular ends"), bool("filled", "Filled", false, "Solid instead of only the roof skin")));

        reg(new ShapeType("hiproof", "Hip roof", "Roof sloping on all four sides (with a ridge when long)",
                p -> {
                    int lx = p.i("sx"), lz = p.i("sz");
                    double slope = p.get("slope");
                    boolean filled = p.b("filled");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    for (int x = 0; x < lx; x++) for (int z = 0; z < lz; z++) {
                        double d = Math.min(Math.min(x + 0.5, lx - (x + 0.5)), Math.min(z + 0.5, lz - (z + 0.5)));
                        int y1 = (int) Math.floor(d * slope - 0.5 + 1e-9);
                        for (int y = 0; y <= y1; y++) {
                            boolean surface = y > (d - 1) * slope - 0.5 - 1e-9;
                            if (filled || surface) put(out, seen, x, y, z);
                        }
                    }
                },
                integer("sx", "Size X", 16, 1, 1024, "Length"), integer("sz", "Size Z", 10, 1, 1024, "Width"),
                num("slope", "Slope", 1, 0.25, 4, 0.25, "Height per block: 1 = 45°"), bool("filled", "Filled", false, "Solid instead of only the roof skin")));

        reg(new ShapeType("house", "House shell", "Walls with door and windows plus a gable roof",
                p -> {
                    int sx = p.i("sx"), sz = p.i("sz"), wh = p.i("wh");
                    double slope = p.get("slope");
                    boolean win = p.b("win"), floor = p.b("floor");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    int dx = sx / 2;
                    for (int y = 0; y < wh; y++) for (int x = 0; x < sx; x++) for (int z = 0; z < sz; z++) {
                        boolean wall = x == 0 || x == sx - 1 || z == 0 || z == sz - 1;
                        if (!wall) { if (floor && y == 0) put(out, seen, x, y, z); continue; }
                        if (z == 0 && (x == dx || (sx % 2 == 0 && x == dx - 1)) && y >= 1 && y <= 2) continue;   // door
                        if (win && y == 2 && wh >= 4) {
                            boolean corner = (x == 0 || x == sx - 1) && (z == 0 || z == sz - 1);
                            int along = (x == 0 || x == sx - 1) ? z : x;
                            int lenSide = (x == 0 || x == sx - 1) ? sz : sx;
                            if (!corner && along % 3 == 0 && along > 1 && along < lenSide - 2 && !(z == 0 && Math.abs(x - dx) <= 1)) continue;
                        }
                        put(out, seen, x, y, z);
                    }
                    // gable roof over the walls, one block overhang
                    int w = sz + 2;
                    for (int x = -1; x <= sx; x++) for (int z = 0; z < w; z++) {
                        double d = Math.min(z + 0.5, w - (z + 0.5));
                        int y1 = (int) Math.floor(d * slope - 0.5 + 1e-9);
                        for (int y = 0; y <= y1; y++) {
                            boolean surface = y > (d - 1) * slope - 0.5 - 1e-9;
                            boolean gable = (x == 0 || x == sx - 1) && z > 0 && z < w - 1;
                            if (surface || gable) put(out, seen, x, wh + y, z - 1);
                        }
                    }
                },
                integer("sx", "Length", 11, 3, 128, "Along X (the door is on the north side)"), integer("sz", "Depth", 7, 3, 128, "Along Z"),
                integer("wh", "Wall height", 5, 2, 64, "Height of the walls"), num("slope", "Roof slope", 1, 0.25, 4, 0.25, "1 = 45°"),
                bool("win", "Windows", true, "Leave window holes"), bool("floor", "Floor", true, "Fill the floor")));

        reg(new ShapeType("tunnel", "Tunnel / vault", "Half-round tunnel or barrel vault",
                p -> {
                    double r = eff(p.get("r"), p);
                    int len = p.i("len"), wh = p.i("wh");
                    boolean floor = p.b("floor");
                    int axis = p.i("facing") == 0 ? 1 : 2;   // length along X or Z
                    Frame f = new Frame(axis, false, 0, true, false, false, p.b("even") ? 0.5 : 0);
                    int R = (int) Math.ceil(r) + 1;
                    // local: a = across, b = length, c = up
                    f.bounds(-R, R, 0, len - 1, 0, R + wh);
                    f.local = new Local() {
                        boolean sec(double a, double c) {
                            if (c < -0.5) return false;
                            if (c < wh - 0.5) return Math.abs(a) <= r;
                            double cc = c - (wh - 0.5);
                            return a * a + cc * cc <= r * r;
                        }
                        public boolean inside(double a, double b, double c) { return b > -0.5 && b < len - 0.5 && sec(a, c); }
                        // ends stay open; without a floor the walls just continue downwards
                        public boolean erode(double a, double b, double c) { return floor ? sec(a, c) : sec(a, Math.max(c, 0)); }
                    };
                    f.hollowOverride = 1;
                    f.run(p, out(p), cancelledOf(p));
                },
                radius("r", "Radius", 4, MAX_R2), integer("wh", "Wall height", 0, 0, 64, "Straight walls below the round part"),
                integer("len", "Length", 20, 1, 1024, "Length of the tunnel"), THICK, bool("floor", "Floor", false, "Close the bottom"),
                choice("facing", "Along", 0, "Direction of the tunnel", "X", "Z"), EVEN));

        // ---------- walls & lines
        reg(new ShapeType("pillars", "Pillar row", "Row of pillars or posts at a fixed spacing (fences, columns)",
                p -> {
                    int n = p.i("n"), sp = Math.max(1, p.i("sp")), h = p.i("h"), w = p.i("w");
                    boolean beam = p.b("beam");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    int last = (n - 1) * sp;
                    for (int i = 0; i < n; i++) {
                        int x0 = i * sp;
                        for (int y = 0; y < h; y++) for (int a = 0; a < w; a++) for (int b = 0; b < w; b++) put(out, seen, x0 + a, y, b);
                    }
                    if (beam) for (int x = 0; x <= last + w - 1; x++) for (int b = 0; b < w; b++) put(out, seen, x, h, b);
                },
                integer("n", "Count", 6, 1, 256, "Number of pillars"), integer("sp", "Spacing", 4, 1, 64, "Distance from pillar to pillar"),
                integer("h", "Height", 6, 1, 256, "Pillar height"), integer("w", "Thickness", 1, 1, 8, "Pillar width"),
                bool("beam", "Beam on top", false, "Connect the tops (colonnade)")));

        reg(new ShapeType("colonnade", "Pillar circle", "Ring of pillars (Stonehenge, round temples)",
                p -> {
                    double r = p.get("r");
                    int n = Math.max(1, p.i("n")), h = p.i("h");
                    double pr = p.get("pr");
                    boolean ring = p.b("ring");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    for (int i = 0; i < n; i++) {
                        double a = Math.PI * 2 * i / n;
                        double cx = r * Math.cos(a), cz = r * Math.sin(a);
                        int R = (int) Math.ceil(pr) + 1;
                        for (int x = (int) Math.floor(cx) - R; x <= (int) Math.ceil(cx) + R; x++)
                            for (int z = (int) Math.floor(cz) - R; z <= (int) Math.ceil(cz) + R; z++) {
                                double dx = x - cx, dz = z - cz;
                                if (dx * dx + dz * dz <= (pr + 0.5) * (pr + 0.5) || (pr == 0 && x == Math.round(cx) && z == Math.round(cz)))
                                    for (int y = 0; y < h; y++) put(out, seen, x, y, z);
                            }
                    }
                    if (ring) {
                        int R = (int) Math.ceil(r + pr) + 1;
                        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
                            double d = Math.sqrt(x * x + z * z);
                            if (Math.abs(d - r) <= pr + 0.5) put(out, seen, x, h, z);
                        }
                    }
                },
                radius("r", "Radius", 12, MAX_R2), integer("n", "Pillars", 12, 1, 256, "Number of pillars"),
                num("pr", "Pillar radius", 0, 0, 8, 0.5, "0 = one block"), integer("h", "Height", 6, 1, 256, "Pillar height"),
                bool("ring", "Ring on top", false, "Lintel ring on the pillars")));

        reg(new ShapeType("curve", "Curved path", "Smooth curve between two points (paths, rivers, walls)",
                p -> {
                    int ex = p.i("dx"), ez = p.i("dz"), ey = p.i("dy");
                    double bend = p.get("bend"), w = p.get("w") / 2.0;
                    int h = p.i("h");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    // control point: middle, pushed sideways
                    double len = Math.max(1, Math.hypot(ex, ez));
                    double cx = ex / 2.0 - ez / len * bend, cz = ez / 2.0 + ex / len * bend;
                    int steps = (int) Math.ceil((len + Math.abs(bend)) * 4) + 8;
                    for (int s = 0; s <= steps; s++) {
                        if ((s & 1023) == 0 && cancelledOf(p).getAsBoolean()) return;
                        double t = (double) s / steps, u = 1 - t;
                        double x = 2 * u * t * cx + t * t * ex, z = 2 * u * t * cz + t * t * ez, y = ey * t;
                        // direction for the width
                        double tx = 2 * u * cx + 2 * t * (ex - cx), tz = 2 * u * cz + 2 * t * (ez - cz), tl = Math.max(1e-6, Math.hypot(tx, tz));
                        double nx = -tz / tl, nz = tx / tl;
                        for (double o = -w + 0.5; o <= w - 0.5 + 1e-9 || o == -w + 0.5; o += 0.5) {
                            int bx = (int) Math.round(x + nx * o), bz = (int) Math.round(z + nz * o), by = (int) Math.round(y);
                            for (int k = 0; k < h; k++) put(out, seen, bx, by + k, bz);
                            if (w < 1) break;
                        }
                    }
                },
                integer("dx", "End X", 24, -1024, 1024, "End point relative to origin"), integer("dz", "End Z", 0, -1024, 1024, "End point relative to origin"),
                integer("dy", "End Y", 0, -256, 256, "Height difference (a slope)"), num("bend", "Bend", 8, -256, 256, 1, "How far the curve swings sideways"),
                integer("w", "Width", 3, 1, 64, "Path width"), integer("h", "Height", 1, 1, 64, "1 = path, more = wall")));

        reg(new ShapeType("zigzag", "Zigzag wall", "Wall that zigzags back and forth",
                p -> {
                    int len = p.i("len"), amp = p.i("amp"), per = Math.max(2, p.i("per")), h = p.i("h");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    int prevZ = 0;
                    for (int x = 0; x < len; x++) {
                        int ph = x % per;
                        double tri = ph < per / 2.0 ? ph / (per / 2.0) : 2 - ph / (per / 2.0);
                        int z = (int) Math.round(tri * amp);
                        for (int zz = Math.min(z, prevZ); zz <= Math.max(z, prevZ); zz++)
                            for (int y = 0; y < h; y++) put(out, seen, x, y, zz);
                        prevZ = z;
                    }
                },
                integer("len", "Length", 32, 1, 1024, "Along X"), integer("amp", "Depth", 4, 1, 128, "How far it goes out"),
                integer("per", "Zig length", 8, 2, 256, "Length of one zig + zag"), integer("h", "Height", 4, 1, 256, "Wall height")));

        reg(new ShapeType("knot", "Trefoil knot", "A knotted tube (sculptures, art builds)",
                p -> {
                    double s = p.get("r") / 3.0, tube = p.get("tube");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    int steps = (int) Math.ceil(s * 120) + 200;
                    for (int i = 0; i <= steps; i++) {
                        if ((i & 1023) == 0 && cancelledOf(p).getAsBoolean()) return;
                        double t = Math.PI * 2 * i / steps;
                        double x = s * (Math.sin(t) + 2 * Math.sin(2 * t)), z = s * (Math.cos(t) - 2 * Math.cos(2 * t)), y = s * -Math.sin(3 * t);
                        ball(x, y, z, tube, p.i("axis"), false, seen, out);
                    }
                },
                radius("r", "Size", 12, 128), num("tube", "Thickness", 1.5, 0, 16, 0.5, "Radius of the tube"), AXIS3D));

        // ---------- nature
        ShapeType treeT = new ShapeType("tree", "Tree", "Natural tree: flared trunk with roots, branches and fluffy leaf clusters",
                p -> Tree.build(p, out(p), cancelledOf(p)),
                integer("h", "Trunk height", 9, 3, 256, "Height of the trunk up to the crown"),
                num("cr", "Crown size", 5, 2, 64, 0.5, "Radius of the leaf clusters"),
                choice("style", "Crown", 0, "Shape of the crown", "Round", "Wide", "Tall", "Weeping"),
                integer("tw", "Trunk width", 2, 1, 32, "Thickness of the trunk in blocks. From 6 on the tree is built as a stout old tree: "
                        + "uneven bark, thick roots that grip the ground, limbs that carry the crown - also with a low trunk"),
                choice("split", "Trunk", 0, "One trunk, or a trunk that splits into forks", "Single", "Split in 2", "Split in 3"),
                num("splitat", "Split height %", 45, 20, 80, 5, "Where the trunk splits (share of the trunk height)"),
                integer("branches", "Branches", 4, 0, 32, "Branches that carry leaf clusters"),
                integer("twigs", "Side branches", 0, 0, 4, "Smaller branches on every branch, each with its own leaf cluster (fills the crown of big trees)"),
                num("lean", "Lean", 2, 0, 48, 0.5, "How much the trunk bends"),
                integer("roots", "Roots", 4, 0, 16, "Roots around the trunk. Thick trunks: they leave the trunk above the ground, get thinner and sink in"),
                num("flare", "Trunk flare", 1.5, 0, 16, 0.5, "Trunk gets wider at the bottom"),
                num("fluff", "Fluffiness %", 45, 0, 80, 5, "Bumpy, uneven leaf clusters"),
                bool("hang", "Hanging leaves", false, "Leaves hanging down from the crown"),
                integer("shell", "Leaf shell", 0, 0, 16, "Big crowns: only the outer N blocks of leaves are built, the inside stays empty "
                        + "(0 = solid crown). Saves a lot of leaves on giant trees"),
                integer("seed", "Variant", 1, 1, 9999, "Another tree with the same settings"),
                choice("wood", "Wood", 0, "Log and leaves used for the blocks",
                        "Oak", "Birch", "Spruce", "Jungle", "Acacia", "Dark oak", "Mangrove", "Cherry"),
                num("mix", "Leaf mix %", 25, 0, 100, 5, "Mix in a second leaf block (like azalea) for a natural look"));
        treeT.palette = Tree::palette;
        sections(treeT, "Size", "h,cr,tw", "Trunk", "split,splitat,lean,roots,flare", "Crown", "style,branches,twigs,fluff,hang,shell,seed",
                "Blocks", "wood,mix");
        reg(treeT);

        reg(new ShapeType("hill", "Hill", "Smooth hill or mountain (terraforming guide)",
                p -> {
                    double r = p.get("r"), h = p.get("h");
                    boolean shell = p.b("hollow");
                    double rough = p.get("rough") / 100.0;
                    java.util.Random rnd = new java.util.Random(p.i("seed"));
                    double[] ph = new double[6], fr = new double[6];
                    for (int i = 0; i < 6; i++) { ph[i] = rnd.nextDouble() * Math.PI * 2; fr[i] = 1 + rnd.nextInt(4); }
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    int R = (int) Math.ceil(r * 1.6) + 1;
                    int[][] top = new int[2 * R + 1][2 * R + 1];
                    for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
                        double d = Math.hypot(x, z) / r;
                        double ang = Math.atan2(z, x);
                        double n = 0;
                        for (int i = 0; i < 6; i++) n += Math.sin(ang * fr[i] + ph[i] + d * (i + 1)) / (i + 1);
                        double hh = h * Math.exp(-d * d * 1.6) * (1 + rough * n * 0.5);
                        top[x + R][z + R] = (int) Math.round(hh) - 1;
                    }
                    for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
                        int t = top[x + R][z + R];
                        if (t < 0) continue;
                        int lo = 0;
                        if (shell) {
                            // lowest neighbour top: fill down so the surface has no holes
                            lo = t;
                            for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                                int nx = x + o[0] + R, nz = z + o[1] + R;
                                int nt = nx < 0 || nz < 0 || nx > 2 * R || nz > 2 * R ? -1 : top[nx][nz];
                                lo = Math.min(lo, nt + 1);
                            }
                            lo = Math.max(0, lo);
                        }
                        for (int y = lo; y <= t; y++) put(out, seen, x, y, z);
                    }
                },
                radius("r", "Radius", 16, MAX_R2), num("h", "Height", 12, 1, 256, 1, "Height of the top"),
                num("rough", "Roughness %", 30, 0, 100, 5, "Uneven slopes"), integer("seed", "Variant", 1, 1, 999, "Different hills"),
                bool("hollow", "Surface only", true, "Only the top layer (less to look at)")));

        // ---------- stairs
        reg(new ShapeType("ramp", "Ramp", "Sloped wedge (ramps, slides, embankments)",
                p -> {
                    int len = p.i("len"), w = p.i("w"), h = p.i("h");
                    boolean filled = p.b("filled");
                    Voxels out = out(p);
                    HashSet<Long> seen = new HashSet<>();
                    for (int x = 0; x < len; x++) {
                        int top = len <= 1 ? h - 1 : (int) Math.round((double) x * (h - 1) / (len - 1));
                        for (int z = 0; z < w; z++) for (int y = filled ? 0 : Math.max(0, top - p.i("thick") + 1); y <= top; y++) put(out, seen, x, y, z);
                    }
                },
                integer("len", "Length", 12, 1, 1024, "Along X (goes up towards east)"), integer("w", "Width", 3, 1, 256, "Along Z"),
                integer("h", "Height", 6, 1, 512, "Height at the top"), bool("filled", "Filled", true, "Solid wedge instead of a thin slope"),
                integer("thick", "Slope thickness", 1, 1, 16, "When not filled")));
    }

    /** Text for the "Text" shape; set by the caller before generating (P only carries numbers). */
    /** Floor plan for the "Roof for a floor plan" shape (worker thread). */
    public static void setFoot(String foot) { MoreShapes3.FOOT.set(foot == null ? "" : foot); }

    public static final ThreadLocal<String> TEXT = ThreadLocal.withInitial(() -> "HELLO");
    /** Blueprint name for the "Blueprint" shape; set by the caller before generating. */
    public static final ThreadLocal<String> BLUEPRINT = ThreadLocal.withInitial(() -> "");

    static String textOf(P p) {
        String t = TEXT.get();
        return t == null || t.isEmpty() ? " " : t;
    }

    // ------------------------------------------------------------------ categories
    public static final List<String> CATEGORIES = List.of("Blueprints", "Flat shapes", "Round & domes", "Towers & bodies", "Roofs & buildings", "Castle",
            "Walls & lines", "Stairs", "Bridges", "Ships & aircraft", "Rockets & space", "Nature", "Decoration & machines", "Geometry", "Text & patterns");

    static {
        MoreShapes.register();
        MoreShapes2.register();
        MoreShapes3.register();
        Map<String, String> cat = new HashMap<>();
        for (String id : new String[]{"circle", "ellipse", "arc", "polygon", "star", "heart", "flatspiral"}) cat.put(id, "Flat shapes");
        for (String id : new String[]{"sphere", "ellipsoid", "ribdome", "oniondome", "torus"}) cat.put(id, "Round & domes");
        for (String id : new String[]{"cylinder", "cone", "pyramid", "ziggurat", "coolingtower", "cuboid"}) cat.put(id, "Towers & bodies");
        for (String id : new String[]{"castletower", "battlewall", "pointedarch"}) cat.put(id, "Castle");
        for (String id : new String[]{"text", "grid"}) cat.put(id, "Text & patterns");
        for (String id : new String[]{"roundrect", "squircle", "crescent", "cross", "wheel"}) cat.put(id, "Flat shapes");
        for (String id : new String[]{"capsule", "paraboloid", "roundcube"}) cat.put(id, "Round & domes");
        for (String id : new String[]{"barrel", "twisted", "obelisk"}) cat.put(id, "Towers & bodies");
        for (String id : new String[]{"gableroof", "hiproof", "house", "tunnel"}) cat.put(id, "Roofs & buildings");
        for (String id : new String[]{"pillars", "colonnade", "curve", "zigzag", "knot"}) cat.put(id, "Walls & lines");
        for (String id : new String[]{"tree", "hill"}) cat.put(id, "Nature");
        cat.put("ramp", "Stairs");
        cat.put("blueprint", "Blueprints");
        for (String id : new String[]{"wave", "arch", "helix", "line"}) cat.put(id, "Walls & lines");
        for (String id : new String[]{"spiralstairs", "stairs"}) cat.put(id, "Stairs");
        for (String id : new String[]{"bridge", "beambridge", "suspension", "viaduct", "ropebridge", "covered", "truss"}) cat.put(id, "Bridges");
        for (ShapeType t : ALL) t.category = cat.getOrDefault(t.id, t.category.equals("Other") ? "Walls & lines" : t.category);
        // stable sort: keeps the registration order inside each category
        List<ShapeType> sorted = new ArrayList<>(ALL);
        sorted.sort(Comparator.comparingInt(t -> CATEGORIES.indexOf(t.category)));
        ALL.clear();
        ALL.addAll(sorted);
    }

    static void put(Voxels out, HashSet<Long> seen, int x, int y, int z) {
        long key = ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF);
        if (seen.add(key)) {
            if (out.size >= MAX_BLOCKS) throw new TooBig("Too many blocks (max " + MAX_BLOCKS + ")");
            out.add(x, y, z);
        }
    }

    /** Straight block line between two points. */
    static void seg(Voxels out, HashSet<Long> seen, int x0, int y0, int z0, int x1, int y1, int z1) {
        int n = Math.max(Math.abs(x1 - x0), Math.max(Math.abs(y1 - y0), Math.abs(z1 - z0)));
        if (n == 0) { put(out, seen, x0, y0, z0); return; }
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n;
            put(out, seen, (int) Math.round(x0 + (x1 - x0) * t), (int) Math.round(y0 + (y1 - y0) * t), (int) Math.round(z0 + (z1 - z0) * t));
        }
    }

    // ------------------------------------------------------------------ generator core

    /** Hack to pass output + cancel flag through the P interface without extra plumbing. */
    static final class Ctx implements P {
        final P p; final Voxels out; final BooleanSupplier cancelled;
        Ctx(P p, Voxels out, BooleanSupplier c) { this.p = p; this.out = out; this.cancelled = c; }
        public double get(String key) { return p.get(key); }
    }
    static Voxels out(P p) { return ((Ctx) p).out; }
    static BooleanSupplier cancelledOf(P p) { return ((Ctx) p).cancelled; }

    static final class TooBig extends RuntimeException { TooBig(String m) { super(m, null, false, false); } }

    interface Local {
        boolean inside(double x, double y, double z);
        /** Used for the hollow test; may ignore cut planes so cuts don't create walls. */
        default boolean erode(double x, double y, double z) { return inside(x, y, z); }
        /** Final filter applied after the hollow test. */
        default boolean keep(double x, double y, double z) { return true; }
    }

    static double eff(double r, P p) { return r + half(p); }
    /** Half block added to radii: not in even mode and not with "Exact" rounding. */
    static double half(P p) { return p.b("even") || p.i("round") == 1 ? 0 : 0.5; }
    static boolean ell(double x, double z, double rx, double rz) {
        if (rx <= 0 || rz <= 0) return false;
        return (x * x) / (rx * rx) + (z * z) / (rz * rz) <= 1.0 + 1e-9;
    }
    static boolean angleIn(double a, double a0, double a1) {
        a = ((a % 360) + 360) % 360;
        a0 = ((a0 % 360) + 360) % 360; a1 = ((a1 % 360) + 360) % 360;
        if (a0 <= a1) return a >= a0 - 1e-6 && a <= a1 + 1e-6;
        return a >= a0 - 1e-6 || a <= a1 + 1e-6;
    }
    static boolean pointInPolygon(double x, double z, double[] px, double[] pz) {
        boolean in = false;
        for (int i = 0, j = px.length - 1; i < px.length; j = i++) {
            if ((pz[i] > z) != (pz[j] > z) && x < (px[j] - px[i]) * (z - pz[i]) / (pz[j] - pz[i]) + px[i]) in = !in;
        }
        return in;
    }

    static Frame frame2d(P p) {
        int a = p.i("axis");
        double rot = p.get("rot");
        Frame f = new Frame(a, false, rot, true, false, true, p.b("even") ? 0.5 : 0);
        f.half = p.i("half");
        return f;
    }

    static Frame frame3d(P p, int axis, boolean flip, boolean centerY) {
        Frame f = new Frame(axis, flip, p.get("rot"), true, centerY, true, p.b("even") ? 0.5 : 0);
        f.half = p.i("half");
        return f;
    }

    /** Adds all blocks within radius {@code tube} of a local point; local axis mapping like Frame. */
    static void ball(double lx, double ly, double lz, double tube, int axis, boolean flip, HashSet<Long> seen, Voxels out) {
        int r = (int) Math.ceil(tube);
        double lim = (tube + 0.5) * (tube + 0.5);
        int cx = (int) Math.round(lx), cy = (int) Math.round(ly), cz = (int) Math.round(lz);
        for (int a = -r; a <= r; a++) for (int b = -r; b <= r; b++) for (int c = -r; c <= r; c++) {
            int A = cx + a, B = cy + b, C = cz + c;
            if (tube > 0) {
                double ddx = A - lx, ddy = B - ly, ddz = C - lz;
                if (ddx * ddx + ddy * ddy + ddz * ddz > lim) continue;
            }
            if (flip) B = -B;
            int wx, wy, wz;
            switch (axis) {
                case 1: wx = B; wy = C; wz = A; break; // X axis
                case 2: wx = A; wy = C; wz = B; break; // Z axis
                default: wx = A; wy = B; wz = C;
            }
            long key = ((long) (wx & 0x1FFFFF) << 42) | ((long) (wy & 0x1FFFFF) << 21) | (wz & 0x1FFFFF);
            if (seen.add(key)) {
                if (out.size >= MAX_BLOCKS) throw new TooBig("Too many blocks (max " + MAX_BLOCKS + ")");
                out.add(wx, wy, wz);
            }
        }
    }

    /**
     * Maps world offsets to local coordinates and voxelizes an implicit shape.
     * Axis mapping (world -> local a,b,c with b = shape axis):
     *   Y: (x, y, z)   X: (z, x, y)   Z: (x, z, y)
     */
    static final class Frame {
        final int axis; final boolean flip; final double rot, cos, sin; final boolean ca, cb, cc; final double shift;
        int half;
        int hollowOverride = -1;
        Local local;
        int amin, amax, bmin, bmax, cmin, cmax;

        Frame(int axis, boolean flip, double rotDeg, boolean ca, boolean cb, boolean cc, double shift) {
            this.axis = axis; this.flip = flip; this.rot = rotDeg;
            this.cos = Math.cos(Math.toRadians(rotDeg)); this.sin = Math.sin(Math.toRadians(rotDeg));
            this.ca = ca; this.cb = cb; this.cc = cc; this.shift = shift;
        }

        void bounds(int a0, int a1, int b0, int b1, int c0, int c1) {
            amin = a0; amax = a1; bmin = b0; bmax = b1; cmin = c0; cmax = c1;
            if (rot % 360 != 0) {
                double m = 0;
                for (int a : new int[]{a0, a1}) for (int c : new int[]{c0, c1}) m = Math.max(m, Math.hypot(a, c));
                int r = (int) Math.ceil(m) + 1;
                amin = cmin = -r; amax = cmax = r;
            }
        }

        double lx, ly, lz;

        void toLocal(int i, int j, int k) {
            int a, b, c;
            switch (axis) {
                case 1: a = k; b = i; c = j; break;
                case 2: a = i; b = k; c = j; break;
                default: a = i; b = j; c = k;
            }
            if (flip) b = -b;
            double x = a + (ca ? shift : 0), y = b + (cb ? shift : 0), z = c + (cc ? shift : 0);
            if (rot != 0) {
                double x2 = x * cos - z * sin, z2 = x * sin + z * cos;
                x = x2; z = z2;
            }
            lx = x; ly = y; lz = z;
        }

        boolean in(int i, int j, int k) { toLocal(i, j, k); return local.inside(lx, ly, lz); }
        boolean er(int i, int j, int k) { toLocal(i, j, k); return local.erode(lx, ly, lz); }

        void run(P p, Voxels out, BooleanSupplier cancelled) {
            boolean hollow = hollowOverride >= 0 ? hollowOverride == 1 : p.b("hollow");
            int t = Math.max(1, p.i("thick"));
            boolean solid = p.i("wall") == 1;
            int shells = Math.max(1, p.i("shells")), gap = Math.max(1, p.i("gap"));
            int period = t + gap, maxDepth = shells * t + (shells - 1) * gap;
            // world ranges from local ranges
            int b0 = flip ? -bmax : bmin, b1 = flip ? -bmin : bmax;
            int i0, i1, j0, j1, k0, k1;
            switch (axis) {
                case 1: i0 = b0; i1 = b1; j0 = cmin; j1 = cmax; k0 = amin; k1 = amax; break;
                case 2: i0 = amin; i1 = amax; j0 = cmin; j1 = cmax; k0 = b0; k1 = b1; break;
                default: i0 = amin; i1 = amax; j0 = b0; j1 = b1; k0 = cmin; k1 = cmax;
            }
            double vol = (double) (i1 - i0 + 1) * (j1 - j0 + 1) * (k1 - k0 + 1);
            if (vol > 600_000_000.0) throw new TooBig("Shape is too large");
            // centre in world space, for the half filter
            double ca0 = ca ? -shift : 0, cb0 = cb ? -shift : 0, cc0 = cc ? -shift : 0;
            if (flip) cb0 = -cb0;
            double ci, cj, ck;
            switch (axis) {
                case 1: ci = cb0; cj = cc0; ck = ca0; break;
                case 2: ci = ca0; cj = cc0; ck = cb0; break;
                default: ci = ca0; cj = cb0; ck = cc0;
            }
            final double E = 1e-6;
            for (int j = j0; j <= j1; j++) {
                if (cancelled.getAsBoolean()) return;
                for (int i = i0; i <= i1; i++) {
                    for (int k = k0; k <= k1; k++) {
                        switch (half) {
                            case 1: if (j - cj < -E) continue; break;
                            case 2: if (j - cj > E) continue; break;
                            case 3: if (k - ck > E) continue; break;
                            case 4: if (k - ck < -E) continue; break;
                            case 5: if (i - ci < -E) continue; break;
                            case 6: if (i - ci > E) continue; break;
                            default: break;
                        }
                        toLocal(i, j, k);
                        if (!local.inside(lx, ly, lz)) continue;
                        if (!local.keep(lx, ly, lz)) continue;
                        if (hollow) {
                            // depth = distance to the outside; shells are bands of that depth
                            int depth = 0;
                            for (int d = 1; d <= maxDepth && depth == 0; d++) {
                                if (solid) {
                                    for (int a = -1; a <= 1 && depth == 0; a++)
                                        for (int b = -1; b <= 1 && depth == 0; b++)
                                            for (int e = -1; e <= 1 && depth == 0; e++)
                                                if ((a | b | e) != 0 && !er(i + a * d, j + b * d, k + e * d)) depth = d;
                                } else if (!er(i + d, j, k) || !er(i - d, j, k) || !er(i, j + d, k) || !er(i, j - d, k)
                                        || !er(i, j, k + d) || !er(i, j, k - d)) depth = d;
                            }
                            if (depth == 0) continue;
                            int band = (depth - 1) / period, off = (depth - 1) % period;
                            if (band >= shells || off >= t) continue;
                        }
                        if (out.size >= MAX_BLOCKS) throw new TooBig("Too many blocks (max " + MAX_BLOCKS + ")");
                        out.add(i, j, k);
                    }
                }
            }
        }
    }

    /** Entry point used by the mod: wraps the parameter source. */
    public static Voxels generate(ShapeType type, P params, BooleanSupplier cancelled) {
        Voxels v = new Voxels();
        try {
            type.gen.build(new Ctx(params, v, cancelled));
        } catch (TooBig e) {
            v.error = e.getMessage();
        }
        return v;
    }
}
