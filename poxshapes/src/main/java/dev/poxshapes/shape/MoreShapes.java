package dev.poxshapes.shape;

import java.util.*;
import java.util.function.BooleanSupplier;

import static dev.poxshapes.shape.ParamSpec.*;
import static dev.poxshapes.shape.ShapeType.radius;

/**
 * More shape types: roofs, castle parts, machines and decoration, nature (with real block palettes) and geometry.
 * Pure Java like {@link ShapeType}; registered from its static initialiser.
 */
final class MoreShapes {
    private MoreShapes() {}

    // ================================================================== builder
    /** Collects blocks (with an optional palette tag) and writes them to the shape output at the end. */
    static final class B {
        final HashMap<Long, Integer> m = new HashMap<>();
        final BooleanSupplier cancel;
        final boolean real;
        /** For flat (2D) pictures: 0 upright facing Z, 1 upright facing X, 2 lying flat. */
        int face;
        int ops;

        B(ShapeType.P p, boolean real) { this.cancel = ShapeType.cancelledOf(p); this.real = real; }

        static long k(int x, int y, int z) { return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF); }
        static int kx(long k) { return (int) ((k >>> 42) << 43 >> 43); }
        static int ky(long k) { return (int) (((k >>> 21) & 0x1FFFFF) << 43 >> 43); }
        static int kz(long k) { return (int) ((k & 0x1FFFFF) << 43 >> 43); }

        void check() {
            if (m.size() >= ShapeType.MAX_BLOCKS) throw new ShapeType.TooBig("Too many blocks (max " + ShapeType.MAX_BLOCKS + ")");
            if ((++ops & 0xFFFF) == 0 && cancel.getAsBoolean()) throw new ShapeType.TooBig("cancelled");
        }

        /** Adds a block unless one is there already. */
        void put(int x, int y, int z, int tag) { check(); m.putIfAbsent(k(x, y, z), tag); }
        /** Adds or overwrites. */
        void set(int x, int y, int z, int tag) { check(); m.put(k(x, y, z), tag); }
        void del(int x, int y, int z) { m.remove(k(x, y, z)); }
        boolean has(int x, int y, int z) { return m.containsKey(k(x, y, z)); }

        /** Point of a flat picture (u right, v up, w depth) in world space. */
        void put2(int u, int v, int w, int tag) {
            switch (face) {
                case 1 -> put(w, v, -u, tag);
                case 2 -> put(u, w, -v, tag);
                default -> put(u, v, w, tag);
            }
        }

        void ball(double cx, double cy, double cz, double r, int tag) {
            if (r <= 0.5) { put((int) Math.round(cx), (int) Math.round(cy), (int) Math.round(cz), tag); return; }
            int R = (int) Math.ceil(r);
            int bx = (int) Math.round(cx), by = (int) Math.round(cy), bz = (int) Math.round(cz);
            double lim = r * r + 0.25;
            for (int x = bx - R; x <= bx + R; x++) for (int y = by - R; y <= by + R; y++) for (int z = bz - R; z <= bz + R; z++) {
                double dx = x - cx, dy = y - cy, dz = z - cz;
                if (dx * dx + dy * dy + dz * dz <= lim) put(x, y, z, tag);
            }
        }

        /** Line of blocks (thickness = radius r, 0 = single blocks). */
        void line(double x0, double y0, double z0, double x1, double y1, double z1, double r, int tag) {
            double len = Math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0));
            int n = Math.max(1, (int) Math.ceil(len * 2));
            for (int i = 0; i <= n; i++) {
                double t = (double) i / n;
                ball(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, z0 + (z1 - z0) * t, r, tag);
            }
        }

        /** Line in the picture plane. */
        void line2(double u0, double v0, double u1, double v1, int depth, int tag) {
            double len = Math.hypot(u1 - u0, v1 - v0);
            int n = Math.max(1, (int) Math.ceil(len * 2));
            for (int i = 0; i <= n; i++) {
                double t = (double) i / n;
                int u = (int) Math.round(u0 + (u1 - u0) * t), v = (int) Math.round(v0 + (v1 - v0) * t);
                for (int w = 0; w < depth; w++) put2(u, v, w, tag);
            }
        }

        /** Circle outline in the picture plane. */
        void circle2(double cu, double cv, double r, int depth, int tag) {
            int n = Math.max(16, (int) Math.ceil(r * 8));
            double pu = cu + r, pv = cv;
            for (int i = 1; i <= n; i++) {
                double a = Math.PI * 2 * i / n;
                double u = cu + Math.cos(a) * r, v = cv + Math.sin(a) * r;
                line2(pu, pv, u, v, depth, tag);
                pu = u; pv = v;
            }
        }

        void box(int x0, int y0, int z0, int x1, int y1, int z1, int tag) {
            for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++)
                for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
                    for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) put(x, y, z, tag);
        }

        /** Filled horizontal disc. */
        void disc(double cx, int y, double cz, double r, int tag) {
            int R = (int) Math.ceil(r) + 1;
            for (int x = (int) Math.floor(cx) - R; x <= (int) Math.ceil(cx) + R; x++)
                for (int z = (int) Math.floor(cz) - R; z <= (int) Math.ceil(cz) + R; z++)
                    if (sq(x - cx) + sq(z - cz) <= (r + 0.5) * (r + 0.5) - 0.25) put(x, y, z, tag);
        }

        /** Horizontal ring (outline of a disc, no gaps). */
        void ring(double cx, int y, double cz, double r, int tag) {
            double lim = (r + 0.5) * (r + 0.5) - 0.25;
            int R = (int) Math.ceil(r) + 1;
            for (int x = (int) Math.floor(cx) - R; x <= (int) Math.ceil(cx) + R; x++)
                for (int z = (int) Math.floor(cz) - R; z <= (int) Math.ceil(cz) + R; z++) {
                    if (sq(x - cx) + sq(z - cz) > lim) continue;
                    if (sq(x + 1 - cx) + sq(z - cz) > lim || sq(x - 1 - cx) + sq(z - cz) > lim
                            || sq(x - cx) + sq(z + 1 - cz) > lim || sq(x - cx) + sq(z - 1 - cz) > lim) put(x, y, z, tag);
                }
        }

        /** Triangle surface (sampled), thickness r. */
        void tri(double[] a, double[] b, double[] c, double r, int tag) {
            double l = Math.max(dist(a, b), Math.max(dist(b, c), dist(a, c)));
            int n = Math.max(1, (int) Math.ceil(l * 2));
            for (int i = 0; i <= n; i++) for (int j = 0; j <= n - i; j++) {
                double u = (double) i / n, v = (double) j / n, w = 1 - u - v;
                ball(a[0] * w + b[0] * u + c[0] * v, a[1] * w + b[1] * u + c[1] * v, a[2] * w + b[2] * u + c[2] * v, r, tag);
            }
        }

        /** Solid from an inside test over a box; with {@code shell} only blocks with an outside face neighbour. */
        void solid(int x0, int x1, int y0, int y1, int z0, int z1, Inside in, boolean shell, int tag) {
            for (int y = y0; y <= y1; y++) {
                if (cancel.getAsBoolean()) return;
                for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
                    if (!in.at(x, y, z)) continue;
                    if (shell && in.at(x + 1, y, z) && in.at(x - 1, y, z) && in.at(x, y + 1, z) && in.at(x, y - 1, z)
                            && in.at(x, y, z + 1) && in.at(x, y, z - 1)) continue;
                    put(x, y, z, tag < 0 ? in.tag(x, y, z) : tag);
                }
            }
        }

        /**
         * Height field: one column per (x, z) with its top block at {@code top(x, z)} (Integer.MIN_VALUE = nothing).
         * Surface mode fills down to the lowest neighbour so slopes have no holes.
         */
        void field(int x0, int x1, int z0, int z1, Top top, boolean filled, int base, int tag) {
            int w = x1 - x0 + 1, d = z1 - z0 + 1;
            int[][] t = new int[w][d];
            for (int x = 0; x < w; x++) for (int z = 0; z < d; z++) t[x][z] = top.at(x + x0, z + z0);
            int[][] o = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            boolean noBase = base == Integer.MIN_VALUE;
            for (int x = 0; x < w; x++) for (int z = 0; z < d; z++) {
                int h = t[x][z];
                if (h == Integer.MIN_VALUE) continue;
                int lo = h;
                if (filled && !noBase) lo = Math.min(base, h);
                else for (int[] q : o) {
                    int nx = x + q[0], nz = z + q[1];
                    boolean miss = nx < 0 || nz < 0 || nx >= w || nz >= d || t[nx][nz] == Integer.MIN_VALUE;
                    int nh = miss ? (noBase ? h : base - 1) : t[nx][nz];
                    lo = Math.min(lo, nh + 1);
                }
                if (!noBase) lo = Math.max(lo, Math.min(base, h));
                for (int y = lo; y <= h; y++) put(x + x0, y, z + z0, tag < 0 ? top.tag(x + x0, y, z + z0, h) : tag);
            }
        }

        void flush(Voxels out) {
            for (Map.Entry<Long, Integer> e : m.entrySet()) {
                long k = e.getKey();
                int tag = e.getValue();
                if (real && tag > 0) out.addTagged(kx(k), ky(k), kz(k), tag);
                else out.add(kx(k), ky(k), kz(k));
            }
        }
    }

    interface Inside {
        boolean at(int x, int y, int z);
        default int tag(int x, int y, int z) { return 0; }
    }

    interface Top {
        int at(int x, int z);
        default int tag(int x, int y, int z, int top) { return 0; }
    }

    interface Build { void run(B b, ShapeType.P p); }

    static double sq(double v) { return v * v; }
    static double dist(double[] a, double[] b) { return Math.sqrt(sq(a[0] - b[0]) + sq(a[1] - b[1]) + sq(a[2] - b[2])); }

    // ================================================================== registration helpers
    static final ParamSpec REAL = bool("real", "Real blocks", true, "Show the actual blocks (textured). Off: one colour like other shapes");
    static final ParamSpec FACE = choice("face", "Facing", 0, "Standing up facing north / south, facing east / west, or lying flat",
            "Upright (Z)", "Upright (X)", "Flat");
    static final ParamSpec DEPTH = integer("depth", "Depth", 1, 1, 16, "Thickness of the picture");
    static final ParamSpec SEED = integer("seed", "Variant", 1, 1, 9999, "Another random variant");

    static ShapeType add(String id, String name, String desc, String cat, String[] pal, Build build, ParamSpec... ps) {
        boolean hasReal = Arrays.asList(ps).contains(REAL);
        ShapeType t = new ShapeType(id, name, desc, p -> {
            B b = new B(p, hasReal ? p.b("real") : pal != null);
            b.face = p.i("face");
            try { build.run(b, p); }
            catch (ShapeType.TooBig e) { if ("cancelled".equals(e.getMessage())) return; throw e; }
            b.flush(ShapeType.out(p));
        }, ps);
        t.category = cat;
        if (pal != null) t.palette = q -> pal;
        ShapeType.register(t);
        return t;
    }

    // ================================================================== shapes
    static void register() {
        final String ROOF = "Roofs & buildings", CASTLE = "Castle", DECO = "Decoration & machines", NATURE = "Nature", GEO = "Geometry";

        // ---------------------------------------------------------- roofs
        add("mansard", "Mansard roof", "Steep lower slope with a flatter top (French style)", ROOF, null, (b, p) -> {
            int sx = p.i("sx"), sz = p.i("sz"), h1 = p.i("h1");
            double in = Math.max(0.5, p.get("inset")), sl = p.get("slope");
            b.field(0, sx - 1, 0, sz - 1, (x, z) -> {
                double d = Math.min(Math.min(x + 0.5, sx - x - 0.5), Math.min(z + 0.5, sz - z - 0.5));
                double H = d <= in ? d * h1 / in : h1 + (d - in) * sl;
                return Math.max(0, (int) Math.floor(H - 0.5 + 1e-9));
            }, p.b("filled"), 0, 0);
        }, integer("sx", "Size X", 16, 3, 512, "Length"), integer("sz", "Size Z", 12, 3, 512, "Width"),
                integer("h1", "Lower height", 5, 1, 64, "Height of the steep lower part"),
                num("inset", "Lower depth", 2, 0.5, 32, 0.5, "How far the steep part reaches in"),
                num("slope", "Top slope", 0.5, 0, 4, 0.25, "Slope of the upper part (0 = flat top)"),
                bool("filled", "Filled", false, "Solid instead of only the roof skin"));

        add("gambrel", "Barn roof", "Gambrel roof: two slopes on each side, like a barn", ROOF, null, (b, p) -> {
            int len = p.i("len"), w = p.i("w"), h1 = p.i("h1");
            double in = Math.max(0.5, p.get("inset")), sl = p.get("slope");
            boolean ends = p.b("ends"), filled = p.b("filled");
            Top top = (x, z) -> {
                double d = Math.min(z + 0.5, w - z - 0.5);
                double H = d <= in ? d * h1 / in : h1 + (d - in) * sl;
                return Math.max(0, (int) Math.floor(H - 0.5 + 1e-9));
            };
            b.field(0, len - 1, 0, w - 1, top, filled, 0, 0);
            if (ends) for (int z = 0; z < w; z++) for (int x : new int[]{0, len - 1})
                for (int y = 0; y <= top.at(x, z); y++) b.put(x, y, z, 0);
        }, integer("len", "Length", 20, 1, 1024, "Along X (ridge direction)"), integer("w", "Width", 13, 3, 256, "Across the ridge"),
                integer("h1", "Lower height", 5, 1, 64, "Height of the steep lower slopes"),
                num("inset", "Lower width", 2.5, 0.5, 64, 0.5, "How far the steep slopes reach in"),
                num("slope", "Upper slope", 0.5, 0.25, 4, 0.25, "Slope of the upper part"),
                bool("ends", "Gable walls", true, "Close the ends"), bool("filled", "Filled", false, "Solid instead of only the roof skin"));

        add("coneroof", "Cone roof", "Round tower roof with flared eaves (curves out at the bottom)", ROOF, null, (b, p) -> {
            double r = p.get("r") + 0.5, h = p.get("h"), fl = Math.max(1, p.get("flare"));
            int R = (int) Math.ceil(r);
            b.field(-R, R, -R, R, (x, z) -> {
                double d = Math.hypot(x, z);
                if (d > r) return Integer.MIN_VALUE;
                double t = 1 - d / r;
                return (int) Math.round(h * Math.pow(t, fl));
            }, p.b("filled"), 0, 0);
            if (p.b("spire")) b.line(0, h, 0, 0, h + Math.max(2, h / 4), 0, 0, 0);
        }, radius("r", "Radius", 6, 128), num("h", "Height", 12, 1, 256, 1, "Height of the tip"),
                num("flare", "Flare", 1.6, 1, 4, 0.1, "1 = straight cone, higher = steep top and flat, flared eaves"),
                bool("spire", "Spire", true, "A thin pole on the tip"), bool("filled", "Filled", false, "Solid"));

        add("dormer", "Dormer", "Small gabled window that sticks out of a roof", ROOF, null, (b, p) -> {
            int w = p.i("w"), d = p.i("d"), wh = p.i("wh");
            double sl = p.get("slope");
            boolean win = p.b("win");
            for (int y = 0; y < wh; y++) {
                for (int x = 0; x < w; x++) {
                    boolean hole = win && w >= 3 && wh >= 3 && x > 0 && x < w - 1 && y > 0 && y < wh - 1;
                    if (!hole) b.put(x, y, 0, 0);
                }
                for (int z = 0; z < d; z++) { b.put(0, y, z, 0); b.put(w - 1, y, z, 0); }
            }
            // gable roof along Z with the front triangle closed
            for (int z = -1; z < d; z++) for (int x = -1; x <= w; x++) {
                double dx = Math.min(x + 1.5, w + 0.5 - x);
                int top = (int) Math.floor(dx * sl - 0.5 + 1e-9);
                int prev = (int) Math.floor((dx - 1) * sl - 0.5 + 1e-9);
                for (int y = Math.max(0, prev + 1); y <= top; y++) b.put(x, wh + y, z, 0);
                if (z == 0 && x >= 0 && x < w) for (int y = 0; y < top; y++) b.put(x, wh + y, 0, 0);
            }
        }, integer("w", "Width", 5, 3, 32, "Width of the front"), integer("d", "Depth", 4, 1, 32, "How far it reaches back"),
                integer("wh", "Wall height", 4, 2, 32, "Height of the front wall"), num("slope", "Roof slope", 1, 0.5, 3, 0.25, "Height per block"),
                bool("win", "Window", true, "Leave the window open"));

        add("pagoda", "Pagoda", "Tiered tower with wide roofs and turned-up corners", ROOF, null, (b, p) -> {
            int tiers = p.i("tiers"), size = p.i("size") | 1, shrink = p.i("shrink"), th = p.i("th"), over = p.i("over");
            int y0 = 0;
            for (int i = 0; i < tiers; i++) {
                int s = size - 2 * shrink * i;
                if (s < 3) break;
                int hs = s / 2;
                for (int y = y0; y < y0 + th; y++) for (int x = -hs; x <= hs; x++) for (int z = -hs; z <= hs; z++)
                    if (Math.abs(x) == hs || Math.abs(z) == hs) b.put(x, y, z, 0);
                int ro = hs + over;
                int ry = y0 + th;
                for (int x = -ro; x <= ro; x++) for (int z = -ro; z <= ro; z++) {
                    double dd = ro - Math.max(Math.abs(x), Math.abs(z));      // distance from the eave
                    int y = ry + (int) Math.floor(dd * 0.5);
                    boolean corner = Math.abs(x) >= ro - 1 && Math.abs(z) >= ro - 1;
                    b.put(x, y + (corner ? 1 : 0), z, 0);
                    if (corner) b.put(x, y, z, 0);
                }
                y0 = ry + Math.max(1, (int) Math.floor(over * 0.5)) + 1;
            }
            b.line(0, y0, 0, 0, y0 + 3, 0, 0, 0);
        }, integer("tiers", "Tiers", 4, 1, 12, "Number of storeys"), integer("size", "Base size", 11, 3, 101, "Width of the lowest storey (odd)"),
                integer("shrink", "Shrink", 1, 0, 8, "Narrower per storey (each side)"), integer("th", "Storey height", 4, 2, 24, "Wall height of a storey"),
                integer("over", "Roof overhang", 3, 1, 12, "How far the roofs stick out"));

        // ---------------------------------------------------------- castle
        add("bartizan", "Corner turret", "Small round turret on corbels (Erker), for wall corners", CASTLE, null, (b, p) -> {
            double r = p.get("r");
            int h = p.i("h"), c = p.i("corbel"), rh = p.i("roof");
            for (int y = 0; y < c; y++) b.disc(0, y, 0, Math.max(0, r * (y + 1) / c - 0.5), 0);
            b.disc(0, c, 0, r, 0);
            for (int y = c + 1; y <= c + h; y++) b.ring(0, y, 0, r, 0);
            int top = c + h + 1;
            if (rh > 0) {
                for (int y = 0; y < rh; y++) {
                    double rr = (r + 1) * (1 - (double) y / rh);
                    if (rr < 0.5) b.put(0, top + y, 0, 0); else b.ring(0, top + y, 0, rr, 0);
                }
                b.put(0, top + rh, 0, 0);
            } else {
                // battlements: every other block of the ring
                double lim = (r + 0.5) * (r + 0.5) - 0.25;
                int R = (int) Math.ceil(r) + 1;
                for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
                    if (x * x + z * z > lim || !b.has(x, c + h, z)) continue;
                    double a = Math.atan2(z, x);
                    if (((int) Math.floor((a + Math.PI) * r / 2)) % 2 == 0) b.put(x, top, z, 0);
                }
            }
        }, radius("r", "Radius", 3, 32), integer("h", "Wall height", 6, 1, 64, "Height of the turret wall"),
                integer("corbel", "Corbel height", 4, 1, 32, "Height of the support below (gets wider upwards)"),
                integer("roof", "Roof height", 6, 0, 64, "0 = battlements instead of a roof"));

        add("gatehouse", "Gatehouse", "Two towers with a gate in between, battlements on top", CASTLE, null, (b, p) -> {
            int w = p.i("w") | 1, ts = p.i("ts"), h = p.i("h"), gh = p.i("gh"), gw = p.i("gw") | 1;
            int hw = w / 2, depth = ts;
            // towers
            for (int side : new int[]{-1, 1}) {
                int xa = side < 0 ? -hw - ts : hw + 1, xb = xa + ts - 1;
                for (int y = 0; y < h + 3; y++) for (int x = xa; x <= xb; x++) for (int z = 0; z < depth; z++) {
                    boolean wall = x == xa || x == xb || z == 0 || z == depth - 1;
                    if (y < h + 2 && wall) b.put(x, y, z, 0);
                    if (y == h + 2 && wall && ((x - xa) + z) % 2 == 0) b.put(x, y, z, 0);
                }
            }
            // middle: front and back wall with the gate, walkway on top
            double ar = gw / 2.0 + 0.5;
            int spring = gh - (int) Math.ceil(ar);
            for (int x = -hw; x <= hw; x++) {
                for (int y = 0; y < h; y++) for (int z : new int[]{0, depth - 1}) {
                    boolean gate = Math.abs(x) <= gw / 2 && (y < spring || sq(x) + sq(y - spring) < ar * ar);
                    if (!gate) b.put(x, y, z, 0);
                }
                for (int z = 0; z < depth; z++) b.put(x, h - 1, z, 0);
                for (int z : new int[]{0, depth - 1}) if ((x & 1) == 0) b.put(x, h, z, 0);
            }
        }, integer("w", "Gate span", 7, 3, 63, "Width between the towers (odd)"), integer("ts", "Tower size", 5, 3, 21, "Width and depth of a tower"),
                integer("h", "Height", 12, 4, 64, "Height of the middle wall"), integer("gh", "Gate height", 6, 2, 48, "Height of the gate"),
                integer("gw", "Gate width", 3, 1, 31, "Width of the gate (odd)"));

        add("buttress", "Flying buttress", "Pier with a sloping arch that leans against a wall (cathedrals)", CASTLE, null, (b, p) -> {
            int D = p.i("dist"), pw = p.i("pw"), ph = p.i("ph"), wh = p.i("wh"), t = p.i("t"), bw = p.i("bw");
            double dep = p.get("arch");
            for (int y = 0; y < ph; y++) for (int x = 0; x < pw; x++) for (int z = 0; z < bw; z++) b.put(x, y, z, 0);
            if (p.b("pinnacle")) for (int k = 0; k < 4; k++) b.put(pw / 2, ph + k, bw / 2, 0);
            for (int i = 0; i <= D; i++) {
                double u = (double) i / Math.max(1, D);
                int x = pw + i - 1;
                double top = ph + (wh - ph) * u;
                double btm = top - t - dep * (1 - Math.sin(Math.PI * u));
                for (int y = (int) Math.floor(btm); y <= (int) Math.round(top); y++) for (int z = 0; z < bw; z++) b.put(x, y, z, 0);
            }
        }, integer("dist", "Reach", 8, 2, 64, "Distance from the pier to the wall"), integer("pw", "Pier width", 3, 1, 16, "Width of the pier"),
                integer("ph", "Pier height", 10, 2, 128, "Height of the pier"), integer("wh", "Wall height", 16, 2, 192, "Where the arch meets the wall"),
                integer("t", "Arch thickness", 1, 1, 8, "Thickness in the middle"), num("arch", "Arch depth", 3, 0, 32, 0.5, "How much the underside curves"),
                integer("bw", "Width", 1, 1, 8, "Width along the wall"), bool("pinnacle", "Pinnacle", true, "Small spire on the pier"));

        add("tracery", "Gothic window", "Pointed window with a middle bar, two small arches and a round window (tracery)", CASTLE, null, (b, p) -> {
            int a = Math.max(2, p.i("w") / 2), h = p.i("h"), dep = p.i("depth");
            double s3 = Math.sqrt(3);
            double ys = h - 1 - a * s3;
            if (ys < 1) ys = 1;
            final double fys = ys;
            b.line2(-a, 0, a, 0, dep, 0);
            b.line2(-a, 0, -a, ys, dep, 0);
            b.line2(a, 0, a, ys, dep, 0);
            arc2(b, a, ys, 2 * a, Math.PI - Math.PI / 3, Math.PI, dep);          // left side: centre on the right
            arc2(b, -a, ys, 2 * a, 0, Math.PI / 3, dep);                          // right side
            if (p.b("mullion")) {
                double a2 = a / 2.0;
                b.line2(0, 0, 0, ys, dep, 0);
                arc2(b, 0, fys, a, Math.PI - Math.PI / 3, Math.PI, dep);            // left small arch (span -a..0)
                arc2(b, -a, fys, a, 0, Math.PI / 3, dep);
                arc2(b, a, fys, a, Math.PI - Math.PI / 3, Math.PI, dep);            // right small arch (span 0..a)
                arc2(b, 0, fys, a, 0, Math.PI / 3, dep);
                double lo = ys + a2 * s3, hi = ys + a * s3;
                double cr = (hi - lo) / 2 * 0.75;
                if (cr >= 1) b.circle2(0, (lo + hi) / 2, cr, dep, 0);
            }
        }, integer("w", "Width", 9, 4, 101, "Width of the window"), integer("h", "Height", 16, 4, 256, "Height up to the tip"),
                bool("mullion", "Tracery", true, "Middle bar, two small arches and a round window"), DEPTH, FACE);

        add("rosewindow", "Rose window", "Round church window with petals and spokes", CASTLE, null, (b, p) -> {
            double r = p.get("r");
            int n = p.i("petals"), dep = p.i("depth");
            double cv = r;
            b.circle2(0, cv, r, dep, 0);
            b.circle2(0, cv, r * 0.33, dep, 0);
            for (int k = 0; k < n; k++) {
                double a = Math.PI * 2 * k / n + Math.PI / 2;
                b.circle2(Math.cos(a) * r * 0.64, cv + Math.sin(a) * r * 0.64, r * Math.min(0.27, Math.PI * 0.62 / n), dep, 0);
                double a2 = a + Math.PI / n;
                b.line2(Math.cos(a2) * r * 0.33, cv + Math.sin(a2) * r * 0.33, Math.cos(a2) * r, cv + Math.sin(a2) * r, dep, 0);
            }
        }, radius("r", "Radius", 10, 128), integer("petals", "Petals", 8, 3, 24, "Number of round petals"), DEPTH, FACE);

        add("minaret", "Minaret", "Slim tower with balconies and a pointed or onion top", CASTLE, null, (b, p) -> {
            double r = p.get("r");
            int h = p.i("h"), n = p.i("balc");
            for (int y = 0; y < h; y++) b.ring(0, y, 0, r, 0);
            for (int i = 1; i <= n; i++) {
                int y = h * i / (n + 1);
                b.disc(0, y, 0, r + 2, 0);
                b.ring(0, y + 1, 0, r + 2, 0);
            }
            b.disc(0, h, 0, r + 1, 0);
            int top = h + 1;
            if (p.i("top") == 0) {
                int ch = (int) Math.ceil(r * 3) + 2;
                for (int y = 0; y < ch; y++) {
                    double rr = (r + 0.5) * (1 - (double) y / ch);
                    if (rr < 0.6) b.put(0, top + y, 0, 0); else b.ring(0, top + y, 0, rr, 0);
                }
                b.line(0, top + ch, 0, 0, top + ch + 2, 0, 0, 0);
            } else {
                int oh = (int) Math.ceil(r * 3.2) + 3;
                for (int y = 0; y < oh; y++) {
                    double t = (double) y / oh;
                    double rr = (r + 0.5) * (1 + 0.45 * Math.sin(Math.PI * Math.min(1, t * 1.6))) * Math.pow(1 - t, 0.75);
                    if (rr < 0.6) b.put(0, top + y, 0, 0); else b.ring(0, top + y, 0, rr, 0);
                }
                b.line(0, top + oh, 0, 0, top + oh + 2, 0, 0, 0);
            }
        }, radius("r", "Radius", 3, 32), integer("h", "Height", 34, 6, 384, "Height of the shaft"),
                integer("balc", "Balconies", 2, 0, 8, "Number of balconies"), choice("top", "Top", 1, "Shape of the top", "Cone", "Onion"));

        add("lighthouse", "Lighthouse", "Tapered tower with stripes, gallery and lantern room", CASTLE,
                new String[]{"minecraft:white_concrete", "minecraft:red_concrete", "minecraft:glass", "minecraft:polished_deepslate"}, (b, p) -> {
            double rb = p.get("rb"), rt = p.get("rt");
            int h = p.i("h"), st = p.i("stripe");
            for (int y = 0; y < h; y++) {
                double rr = rb + (rt - rb) * y / Math.max(1, h - 1);
                int tag = st > 0 && (y / st) % 2 == 1 ? 2 : 1;
                b.ring(0, y, 0, rr, tag);
            }
            b.disc(0, h, 0, rt + 2, 4);
            b.ring(0, h + 1, 0, rt + 2, 4);
            double lr = Math.max(1, rt - 1);
            for (int y = h + 1; y <= h + 3; y++) b.ring(0, y, 0, lr, 3);
            int ch = (int) Math.ceil(lr) + 2;
            for (int y = 0; y < ch; y++) {
                double rr = (lr + 0.5) * (1 - (double) y / ch);
                if (rr < 0.6) b.put(0, h + 4 + y, 0, 2); else b.disc(0, h + 4 + y, 0, rr, 2);
            }
        }, num("rb", "Bottom radius", 5, 1, 64, 0.5, "Radius at the bottom"), num("rt", "Top radius", 3, 1, 64, 0.5, "Radius under the gallery"),
                integer("h", "Height", 26, 4, 256, "Height of the tower"), integer("stripe", "Stripe height", 4, 0, 32, "Red and white bands (0 = none)"), REAL);

        // ---------------------------------------------------------- machines & decoration
        add("windmill", "Windmill sails", "Rotor with lattice sails (for a windmill front)", DECO, null, (b, p) -> {
            int n = p.i("blades"), dep = 1;
            double L = p.get("len"), w = p.get("w"), r0 = p.get("r0"), rot = Math.toRadians(p.get("angle"));
            double cv = L + 1;
            boolean lattice = p.b("lattice");
            for (int k = 0; k < n; k++) {
                double a = rot + Math.PI * 2 * k / n;
                double dx = Math.cos(a), dy = Math.sin(a), px = -dy, py = dx;
                b.line2(0, cv, dx * L, cv + dy * L, dep, 0);                                         // spar
                double ax = dx * r0, ay = cv + dy * r0;
                b.line2(ax + px * w, ay + py * w, dx * L + px * w, cv + dy * L + py * w, dep, 0);   // outer edge
                b.line2(ax, ay, ax + px * w, ay + py * w, dep, 0);
                b.line2(dx * L, cv + dy * L, dx * L + px * w, cv + dy * L + py * w, dep, 0);
                if (lattice) for (double s = r0 + 3; s < L; s += 3)
                    b.line2(dx * s, cv + dy * s, dx * s + px * w, cv + dy * s + py * w, dep, 0);
                else for (double s = r0; s <= L; s += 0.5) for (double q = 0; q <= w; q += 0.5)
                    b.put2((int) Math.round(dx * s + px * q), (int) Math.round(cv + dy * s + py * q), 0, 0);
            }
            for (int wv = -1; wv <= 1; wv++) b.put2(0, (int) cv, wv, 0);
        }, integer("blades", "Sails", 4, 2, 12, "Number of sails"), num("len", "Length", 12, 3, 128, 1, "Length of a sail"),
                num("w", "Sail width", 3, 1, 16, 1, "Width of a sail"), num("r0", "Inner gap", 2, 0, 16, 1, "Free space at the hub"),
                num("angle", "Rotation", 45, 0, 359.5, 5, "Turn the rotor"), bool("lattice", "Lattice", true, "Open frame (off: filled sails)"), FACE);

        add("waterwheel", "Water wheel", "Wheel with rims, spokes and paddles (mills)", DECO, null, (b, p) -> {
            double r = p.get("r");
            int d = p.i("d"), sp = p.i("spokes"), pad = p.i("paddles");
            double cv = r + 1;
            for (int w : new int[]{0, d - 1}) {
                b.face = p.i("face");
                circleAt(b, 0, cv, r, w);
                for (int k = 0; k < sp; k++) {
                    double a = Math.PI * 2 * k / sp;
                    lineAt(b, 0, cv, Math.cos(a) * r, cv + Math.sin(a) * r, w);
                }
            }
            for (int k = 0; k < pad; k++) {
                double a = Math.PI * 2 * k / pad + 0.2;
                for (int w = 0; w < d; w++) lineAt(b, Math.cos(a) * (r - 2), cv + Math.sin(a) * (r - 2), Math.cos(a) * (r + 1), cv + Math.sin(a) * (r + 1), w);
            }
            for (int w = -1; w <= d; w++) b.put2(0, (int) Math.round(cv), w, 0);
        }, radius("r", "Radius", 7, 64), integer("d", "Width", 4, 1, 32, "Width of the wheel"),
                integer("spokes", "Spokes", 8, 3, 32, "Spokes on each side"), integer("paddles", "Paddles", 16, 4, 64, "Number of paddles"), FACE);

        add("fountain", "Fountain", "Round fountain with stacked basins", DECO,
                new String[]{"minecraft:stone_bricks", "minecraft:water[level=0]", "minecraft:chiseled_stone_bricks"}, (b, p) -> {
            double R = p.get("r");
            int tiers = p.i("tiers");
            b.disc(0, 0, 0, R, 1);
            b.ring(0, 1, 0, R, 1);
            b.ring(0, 2, 0, R, 3);
            b.disc(0, 1, 0, R - 1, 2);
            int y = 2, topY = 2;
            double ri = R;
            for (int i = 1; i <= tiers; i++) {
                y += 3;
                ri = Math.max(1.5, ri * 0.55);
                b.disc(0, y, 0, ri, 1);
                b.ring(0, y + 1, 0, ri, 1);
                if (ri >= 2) b.disc(0, y + 1, 0, ri - 1, 2);
                topY = y + 1;
            }
            for (int yy = 1; yy <= topY + 1; yy++) b.set(0, yy, 0, 3);
            b.set(0, topY + 2, 0, 2);
        }, radius("r", "Radius", 6, 64), integer("tiers", "Basins", 2, 0, 6, "Basins stacked above the pool"), REAL);

        add("clock", "Clock face", "Round clock with hour marks and hands", DECO, null, (b, p) -> {
            double r = p.get("r");
            int dep = p.i("depth");
            double cv = r;
            b.circle2(0, cv, r, dep, 0);
            for (int k = 0; k < 12; k++) {
                double a = Math.PI * 2 * k / 12;
                double in = k % 3 == 0 ? r - 3 : r - 2;
                b.line2(Math.sin(a) * in, cv + Math.cos(a) * in, Math.sin(a) * (r - 1), cv + Math.cos(a) * (r - 1), dep, 0);
            }
            double hh = (p.get("hour") % 12 + p.get("min") / 60.0) / 12 * Math.PI * 2, mm = p.get("min") / 60 * Math.PI * 2;
            b.line2(0, cv, Math.sin(hh) * r * 0.5, cv + Math.cos(hh) * r * 0.5, dep, 0);
            b.line2(0, cv, Math.sin(mm) * r * 0.8, cv + Math.cos(mm) * r * 0.8, dep, 0);
        }, radius("r", "Radius", 8, 128), integer("hour", "Hour", 3, 0, 23, "Time shown by the hands"),
                integer("min", "Minute", 0, 0, 59, "Time shown by the hands"), DEPTH, FACE);

        add("compass", "Compass rose", "Eight-pointed star with a ring, for plazas and maps", DECO, null, (b, p) -> {
            double r = p.get("r");
            boolean fill = p.b("filled");
            double[] px = new double[16], pz = new double[16];
            for (int k = 0; k < 16; k++) {
                double a = Math.PI * 2 * k / 16 - Math.PI / 2;
                double rr = k % 2 == 1 ? r * 0.17 : k % 4 == 0 ? r : r * 0.55;
                px[k] = Math.cos(a) * rr; pz[k] = Math.sin(a) * rr;
            }
            int R = (int) Math.ceil(r) + 1;
            if (fill) {
                for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++)
                    if (ShapeType.pointInPolygon(x, z, px, pz)) b.put(x, 0, z, 0);
            } else {
                for (int k = 0; k < 16; k++) b.line(px[k], 0, pz[k], px[(k + 1) % 16], 0, pz[(k + 1) % 16], 0, 0);
                for (int k = 0; k < 16; k += 2) b.line(0, 0, 0, px[k], 0, pz[k], 0, 0);
            }
            if (p.b("ringOn")) b.ring(0, 0, 0, r * 0.7, 0);
        }, radius("r", "Radius", 10, 256), bool("filled", "Filled", false, "Solid points instead of outlines"),
                bool("ringOn", "Ring", true, "Circle through the points"));

        add("bell", "Bell", "Church bell shape (hollow, open at the bottom)", DECO, null, (b, p) -> {
            double r = p.get("r");
            int h = p.i("h");
            Inside in = (x, y, z) -> {
                if (y < 0 || y >= h) return false;
                double t = (double) y / Math.max(1, h - 1);
                double rr = r * (0.52 + 0.48 * Math.pow(1 - t, 2.2));
                if (t < 0.12) rr += r * 0.12 * (1 - t / 0.12);
                if (t > 0.82) rr *= Math.sqrt(Math.max(0.05, (1 - t) / 0.18));
                return x * x + z * z <= (rr + 0.5) * (rr + 0.5);
            };
            int R = (int) Math.ceil(r * 1.2) + 1;
            b.solid(-R, R, 0, h - 1, -R, R, in, true, 0);
            double r0 = r * 1.12;
            for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) if (x * x + z * z < (r0 - 1) * (r0 - 1)) b.del(x, 0, z);
            b.line(-1, h, 0, -1, h + 1, 0, 0, 0);
            b.line(1, h, 0, 1, h + 1, 0, 0, 0);
            b.put(0, h + 2, 0, 0);
        }, radius("r", "Radius", 5, 64), integer("h", "Height", 9, 3, 128, "Height of the bell"));

        add("anchor", "Anchor", "Ship's anchor with ring, stock and curved arms", DECO, null, (b, p) -> {
            double s = p.get("s");
            int dep = p.i("depth");
            double ra = s * 0.38, cy = ra + 1;
            b.line2(0, 1, 0, s - 3, dep, 0);
            b.circle2(0, s - 1, 1.6, dep, 0);
            b.line2(-s * 0.3, s - 4, s * 0.3, s - 4, dep, 0);
            int n = (int) Math.ceil(ra * 8);
            double a0 = Math.PI * 1.05, a1 = Math.PI * 1.95, pu = 0, pv = 0;
            for (int i = 0; i <= n; i++) {
                double a = a0 + (a1 - a0) * i / n;
                double u = Math.cos(a) * ra, v = cy + Math.sin(a) * ra;
                if (i > 0) b.line2(pu, pv, u, v, dep, 0);
                pu = u; pv = v;
            }
            for (int side : new int[]{-1, 1}) {
                double a = side < 0 ? a0 : a1;
                double u = Math.cos(a) * ra, v = cy + Math.sin(a) * ra;
                b.line2(u, v, u + side * 1.5, v + 2.5, dep, 0);
                b.line2(u, v, u - side * 1.0, v + 2.0, dep, 0);
            }
        }, num("s", "Size", 14, 6, 128, 1, "Height of the anchor"), DEPTH, FACE);

        add("ship", "Ship hull", "Boat hull with pointed bow, optional deck and mast", "Ships & aircraft", null, (b, p) -> {
            int L = p.i("len"), D = p.i("depthH");
            double W = p.get("beam");
            Inside in = (x, y, z) -> {
                if (x < 0 || x >= L || y < 0 || y > D) return false;
                double u = (double) x / Math.max(1, L - 1);
                double fl = u < 0.65 ? 1 - Math.pow((0.65 - u) / 0.65, 4) * 0.35 : Math.sqrt(Math.max(0, 1 - sq((u - 0.65) / 0.35)));
                double fd = Math.sqrt((y + 1.0) / (D + 1.0));
                double hw = W / 2 * fl * fd;
                return Math.abs(z) <= hw + 0.3;
            };
            Inside shell = new Inside() {
                public boolean at(int x, int y, int z) { return in.at(x, y, z); }
            };
            for (int y = 0; y <= D; y++) for (int x = 0; x < L; x++) for (int z = (int) -W; z <= W; z++) {
                if (!in.at(x, y, z)) continue;
                boolean edge = !in.at(x + 1, y, z) || !in.at(x - 1, y, z) || !in.at(x, y - 1, z) || !in.at(x, y, z + 1) || !in.at(x, y, z - 1);
                if (edge) b.put(x, y, z, 0);
                else if (p.b("deck") && y == D - 1) b.put(x, y, z, 0);
            }
            if (p.b("mast")) {
                int mx = (int) Math.round(L * 0.45), mh = (int) Math.round(L * 0.7);
                b.line(mx, 0, 0, mx, D + mh, 0, 0, 0);
                b.line(mx, D + mh * 0.85, -W * 0.8, mx, D + mh * 0.85, W * 0.8, 0, 0);
            }
        }, integer("len", "Length", 24, 6, 256, "Length (bow points east)"), num("beam", "Width", 8, 2, 64, 1, "Widest point"),
                integer("depthH", "Hull height", 5, 2, 48, "Height of the hull"), bool("deck", "Deck", true, "Floor under the railing"),
                bool("mast", "Mast", true, "Mast with a yard"));

        add("airship", "Airship", "Balloon envelope with fins and a gondola below", "Ships & aircraft", null, (b, p) -> {
            int L = p.i("len");
            double r = p.get("r");
            int gy = p.b("gondola") ? 5 : 0;
            double cy = gy + r + 1;
            for (int x = 0; x < L; x++) {
                double u = (x + 0.5) / L;
                double rr = r * Math.pow(Math.sin(Math.PI * u), 0.55);
                for (int y = (int) Math.floor(cy - rr - 1); y <= cy + rr + 1; y++) for (int z = (int) -Math.ceil(rr) - 1; z <= rr + 1; z++) {
                    double d = Math.hypot(y - cy, z);
                    if (d <= rr + 0.5 && d > rr - 0.6) b.put(x, y, z, 0);
                }
            }
            if (p.b("fins")) {
                int fl = Math.max(2, L / 6);
                for (int x = 0; x < fl; x++) {
                    double u = (x + 0.5) / L;
                    double rr = r * Math.pow(Math.sin(Math.PI * u), 0.55);
                    double e = (fl - x) * r * 0.9 / fl + 1;
                    for (double q = rr; q <= rr + e; q += 0.5) {
                        b.put(x, (int) Math.round(cy + q), 0, 0); b.put(x, (int) Math.round(cy - q), 0, 0);
                        b.put(x, (int) Math.round(cy), (int) Math.round(q), 0); b.put(x, (int) Math.round(cy), (int) -Math.round(q), 0);
                    }
                }
            }
            if (gy > 0) {
                int g0 = L / 3, g1 = 2 * L / 3;
                for (int x = g0; x <= g1; x++) for (int y = 0; y < 3; y++) for (int z = -1; z <= 1; z++)
                    if (y == 0 || Math.abs(z) == 1 || x == g0 || x == g1) b.put(x, y, z, 0);
                double bottom = cy - r;
                for (int[] c : new int[][]{{g0, -1}, {g0, 1}, {g1, -1}, {g1, 1}}) b.line(c[0], 3, c[1], c[0], bottom, c[1] * 0.5, 0, 0);
            }
        }, integer("len", "Length", 30, 8, 256, "Length of the balloon"), radius("r", "Radius", 6, 64),
                bool("gondola", "Gondola", true, "Cabin hanging below"), bool("fins", "Fins", true, "Tail fins"));

        add("rocket", "Rocket", "Rocket with a pointed nose, fins and a nozzle", "Rockets & space", null, (b, p) -> {
            double r = p.get("r");
            int h = p.i("h"), nf = p.i("fins");
            int y0 = 3;
            for (int y = 0; y < 3; y++) b.ring(0, y, 0, Math.max(0.6, r * 0.6 - y * 0.3 + 0.6), 0);
            for (int y = y0; y < y0 + h; y++) b.ring(0, y, 0, r, 0);
            int nh = (int) Math.ceil(r * 2.6);
            for (int y = 0; y < nh; y++) {
                double t = (double) y / nh;
                double rr = r * Math.pow(Math.cos(t * Math.PI / 2), 0.8);
                if (rr < 0.6) b.put(0, y0 + h + y, 0, 0); else b.ring(0, y0 + h + y, 0, rr, 0);
            }
            b.put(0, y0 + h + nh, 0, 0);
            int fh = Math.max(3, h / 3);
            for (int k = 0; k < nf; k++) {
                double a = Math.PI * 2 * k / nf;
                for (int y = 0; y < y0 + fh; y++) {
                    double out = (y0 + fh - y) * (r + 1) / (y0 + fh);
                    b.line(Math.cos(a) * r, y, Math.sin(a) * r, Math.cos(a) * (r + out), y, Math.sin(a) * (r + out), 0, 0);
                }
            }
        }, radius("r", "Radius", 3, 32), integer("h", "Body height", 18, 4, 256, "Height of the body"), integer("fins", "Fins", 4, 2, 8, "Number of fins"));

        // ---------------------------------------------------------- nature
        add("boulder", "Boulder", "Natural rock with a bumpy surface", NATURE,
                new String[]{"minecraft:stone", "minecraft:andesite", "minecraft:cobblestone", "minecraft:mossy_cobblestone"}, (b, p) -> {
            double r = p.get("r"), sq = p.get("squash"), rough = p.get("rough") / 100.0;
            long seed = p.i("seed") * 131L;
            double cy = r * sq * 0.55;
            Inside in = new Inside() {
                public boolean at(int x, int y, int z) {
                    if (y < 0) return false;
                    double dx = x / r, dy = (y - cy) / (r * sq), dz = z / r;
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    double n = Tree.noise(x * 0.35, y * 0.35, z * 0.35, seed) * 0.7 + Tree.noise(x * 0.8, y * 0.8, z * 0.8, seed + 9) * 0.3;
                    return d <= 1 + rough * n;
                }
                public int tag(int x, int y, int z) {
                    if (!at(x, y + 1, z) && Tree.noise(x * 0.5, y * 0.5, z * 0.5, seed + 3) > 0.15) return 4;
                    double n = Tree.noise(x * 0.45, y * 0.45, z * 0.45, seed + 17);
                    return n < -0.25 ? 2 : n > 0.35 ? 3 : 1;
                }
            };
            int R = (int) Math.ceil(r * (1 + rough)) + 1;
            b.solid(-R, R, 0, (int) Math.ceil(cy + r * sq * (1 + rough)) + 1, -R, R, in, p.b("hollow"), -1);
        }, radius("r", "Size", 5, 64), num("squash", "Height %", 0.7, 0.3, 1.5, 0.1, "Height compared to the width"),
                num("rough", "Roughness %", 35, 0, 80, 5, "How bumpy the rock is"), SEED, bool("hollow", "Surface only", true, "Only the outside"), REAL);

        add("cliff", "Cliff", "Steep rock face with a grassy top (terraforming)", NATURE,
                new String[]{"minecraft:stone", "minecraft:andesite", "minecraft:grass_block[snowy=false]", "minecraft:tuff"}, (b, p) -> {
            int len = p.i("len"), dep = p.i("dep");
            double h = p.get("h"), rough = p.get("rough") / 100.0;
            long seed = p.i("seed") * 977L;
            Top top = new Top() {
                public int at(int x, int z) {
                    double e = dep * 0.45 + Tree.noise(x * 0.18, 0, 0, seed) * dep * 0.25 * (0.5 + rough);
                    double n = Tree.noise(x * 0.3, z * 0.3, 1, seed + 5) * rough;
                    double H;
                    if (z >= e) H = h * (0.88 + 0.12 * Tree.noise(x * 0.1, z * 0.1, 2, seed + 8)) + n * 2;
                    else H = h * Math.max(0, 1 - (e - z) / (1.2 + rough * 3)) * (1 + n * 0.3);
                    int t = (int) Math.round(H) - 1;
                    return t < 0 ? Integer.MIN_VALUE : t;
                }
                public int tag(int x, int y, int z, int top) {
                    if (y == top && at(x, z - 1) >= top - 1 && at(x + 1, z) >= top - 1) return 3;
                    double n = Tree.noise(x * 0.4, y * 0.4, z * 0.4, seed + 21);
                    return n < -0.3 ? 2 : n > 0.4 ? 4 : 1;
                }
            };
            b.field(0, len - 1, 0, dep - 1, top, !p.b("hollow"), 0, -1);
        }, integer("len", "Length", 24, 4, 512, "Along X"), integer("dep", "Depth", 10, 3, 256, "Along Z (the top is at the back)"),
                num("h", "Height", 14, 2, 256, 1, "Height of the cliff"), num("rough", "Roughness %", 40, 0, 100, 5, "Uneven edge and face"),
                SEED, bool("hollow", "Surface only", true, "Only the outside"), REAL);

        add("crater", "Crater", "Round hollow in the ground with a raised rim", NATURE, null, (b, p) -> {
            double r = p.get("r"), dp = p.get("dp"), rim = p.get("rim");
            int R = (int) Math.ceil(r * 1.8) + 1;
            b.field(-R, R, -R, R, (x, z) -> {
                double d = Math.hypot(x, z) / r;
                double H = (d < 1 ? -dp * (1 - d * d) : 0) + rim * Math.exp(-sq((d - 1) / 0.28));
                if (d > 1.8) return Integer.MIN_VALUE;
                return (int) Math.round(H);
            }, false, Integer.MIN_VALUE, 0);
        }, radius("r", "Radius", 10, 256), num("dp", "Depth", 5, 1, 128, 1, "Depth of the hollow"), num("rim", "Rim height", 2, 0, 32, 0.5, "Raised edge"));

        add("pond", "Pond", "Natural pond: uneven shore, water and a basin to dig", NATURE,
                new String[]{"minecraft:clay", "minecraft:water[level=0]"}, (b, p) -> {
            double r = p.get("r"), dp = p.get("dp"), irr = p.get("irr") / 100.0;
            long seed = p.i("seed") * 313L;
            int R = (int) Math.ceil(r * (1 + irr)) + 2;
            int[][] depth = new int[2 * R + 1][2 * R + 1];
            for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
                double a = Math.atan2(z, x);
                double ro = r * (1 + irr * Tree.noise(Math.cos(a) * 1.5, Math.sin(a) * 1.5, 0, seed));
                double d = Math.hypot(x, z) / ro;
                depth[x + R][z + R] = d < 1 ? Math.max(1, (int) Math.ceil(dp * (1 - d * d))) : 0;
            }
            for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
                int dd = depth[x + R][z + R];
                if (dd == 0) continue;
                for (int y = -dd; y <= -1; y++) b.put(x, y, z, 2);
                b.put(x, -dd - 1, z, 1);
                for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int nx = x + o[0], nz = z + o[1];
                    int nd = nx < -R || nz < -R || nx > R || nz > R ? 0 : depth[nx + R][nz + R];
                    for (int y = -dd; y < -nd; y++) b.put(nx, y, nz, 1);
                }
            }
        }, radius("r", "Radius", 7, 128), num("dp", "Depth", 3, 1, 32, 1, "Deepest point"),
                num("irr", "Uneven shore %", 35, 0, 80, 5, "How wavy the shore is"), SEED, REAL);

        add("island", "Floating island", "Island with a grassy top and a rocky point below", NATURE,
                new String[]{"minecraft:grass_block[snowy=false]", "minecraft:dirt", "minecraft:stone"}, (b, p) -> {
            double r = p.get("r"), dp = p.get("dp");
            long seed = p.i("seed") * 571L;
            int R = (int) Math.ceil(r * 1.4) + 1, base = (int) Math.ceil(dp * 1.3) + 1;
            for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
                double a = Math.atan2(z, x);
                double ro = r * (1 + 0.3 * Tree.noise(Math.cos(a) * 1.6, Math.sin(a) * 1.6, 0, seed));
                double d = Math.hypot(x, z) / ro;
                if (d > 1) continue;
                double btm = dp * Math.pow(1 - d, 0.8) * (0.75 + 0.5 * (Tree.noise(x * 0.3, z * 0.3, 3, seed + 1) * 0.5 + 0.5));
                int lo = base - Math.max(1, (int) Math.round(btm));
                for (int y = lo; y <= base; y++) b.put(x, y, z, y == base ? 1 : y >= base - 2 ? 2 : 3);
            }
        }, radius("r", "Radius", 9, 128), num("dp", "Depth", 10, 2, 128, 1, "How far the rock reaches down"), SEED, REAL);

        add("level", "Level ground", "Flatten an area: red = dig away above the height, cubes below = holes to fill", NATURE, null, (b, p) -> {
            int sx = p.i("sx"), sz = p.i("sz"), below = p.i("below"), above = p.i("above");
            int x0 = -(sx / 2), z0 = -(sz / 2);
            for (int x = x0; x < x0 + sx; x++) for (int z = z0; z < z0 + sz; z++)
                for (int y = -below + 1; y <= above; y++) b.put(x, y, z, 0);
        }, integer("sx", "Size X", 16, 1, 256, "Width of the area"), integer("sz", "Size Z", 16, 1, 256, "Depth of the area"),
                integer("below", "Fill depth", 1, 1, 32, "Layers at and below the origin height that must be solid"),
                integer("above", "Clear height", 12, 0, 128, "Layers above the origin height that must be empty"));

        add("mushroom", "Giant mushroom", "Huge red or brown mushroom", NATURE,
                new String[]{"minecraft:mushroom_stem", "minecraft:red_mushroom_block", "minecraft:brown_mushroom_block"}, (b, p) -> {
            int h = p.i("h");
            double r = p.get("r"), rs = p.get("rs");
            for (int y = 0; y < h; y++) b.disc(0, y, 0, rs, 1);
            if (p.i("kind") == 0) {
                double ry = r * 0.75;
                Inside in = (x, y, z) -> {
                    int yy = y - (h - 1);
                    if (yy < -2) return false;
                    double d = Math.sqrt(x * x + z * z + sq(Math.max(0, yy) * r / ry));
                    return d <= r + 0.5;
                };
                int R = (int) Math.ceil(r) + 1;
                for (int y = h - 3; y <= h + (int) Math.ceil(ry) + 1; y++) for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
                    if (!in.at(x, y, z)) continue;
                    boolean shell = !in.at(x + 1, y, z) || !in.at(x - 1, y, z) || !in.at(x, y + 1, z) || !in.at(x, y, z + 1) || !in.at(x, y, z - 1);
                    if (shell) b.put(x, y, z, 2);
                }
            } else {
                b.disc(0, h, 0, r, 3);
                b.ring(0, h - 1, 0, r, 3);
            }
        }, choice("kind", "Kind", 0, "Red: round cap. Brown: flat cap", "Red", "Brown"), integer("h", "Stem height", 8, 2, 96, "Height of the stem"),
                radius("r", "Cap radius", 5, 48), num("rs", "Stem radius", 1, 0, 8, 0.5, "Thickness of the stem"), REAL);

        // trees: conifer, palm, willow, cherry, bush
        ShapeType conifer = add("conifer", "Conifer", "Spruce / fir tree: tall trunk with layered branches", NATURE, null, (b, p) -> {
            int h = p.i("h");
            double r = p.get("r");
            long seed = p.i("seed") * 733L;
            for (int y = 0; y < h; y++) b.set(0, y, 0, 1);
            int y0 = Math.max(1, (int) Math.round(h * p.get("bare") / 100.0));
            int top = h + 1;
            for (int y = y0; y <= top; y++) {
                double t = (double) (y - y0) / Math.max(1, top - y0);
                double rr = r * (1 - t);
                int ph = (y - y0) % 3;
                rr *= ph == 0 ? 1 : ph == 1 ? 0.78 : 0.55;
                if (rr < 0.6) { b.put(0, y, 0, 3); continue; }
                int R = (int) Math.ceil(rr) + 1;
                for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
                    double d = Math.hypot(x, z);
                    double edge = rr + 0.5 + Tree.noise(x * 0.7, y * 0.7, z * 0.7, seed) * 0.8;
                    if (d <= edge) b.put(x, y, z, 3);
                }
            }
            b.put(0, top + 1, 0, 3);
        }, integer("h", "Height", 16, 4, 128, "Height of the trunk"), num("r", "Width", 5, 1.5, 32, 0.5, "Radius of the lowest branches"),
                num("bare", "Bare trunk %", 20, 0, 70, 5, "Trunk without branches at the bottom"), SEED,
                choice("wood", "Wood", 2, "Log and leaves", "Oak", "Birch", "Spruce", "Jungle", "Acacia", "Dark oak", "Mangrove", "Cherry"), REAL);
        conifer.palette = Tree::palette;

        ShapeType palm = add("palm", "Palm tree", "Curved trunk with drooping fronds", NATURE, null, (b, p) -> {
            int h = p.i("h"), nf = p.i("fronds");
            double lean = p.get("lean"), fl = p.get("flen");
            Random rnd = new Random(p.i("seed") * 991L);
            double la = rnd.nextDouble() * Math.PI * 2;
            double tx = Math.cos(la) * lean, tz = Math.sin(la) * lean;
            double[] top = {0, 0, 0};
            int n = h * 3;
            for (int i = 0; i <= n; i++) {
                double t = (double) i / n;
                double x = tx * t * t, z = tz * t * t, y = h * t;
                b.set((int) Math.round(x), (int) Math.round(y), (int) Math.round(z), 1);
                top = new double[]{x, y, z};
            }
            int cx = (int) Math.round(top[0]), cy = (int) Math.round(top[1]), cz = (int) Math.round(top[2]);
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) b.put(cx + x, cy + 1, cz + z, 3);
            b.put(cx, cy + 2, cz, 3);
            for (int k = 0; k < nf; k++) {
                double a = Math.PI * 2 * k / nf + rnd.nextDouble() * 0.4;
                double len = fl * (0.8 + rnd.nextDouble() * 0.4);
                int steps = (int) Math.ceil(len * 3);
                for (int i = 0; i <= steps; i++) {
                    double s = (double) i / steps;
                    double x = cx + Math.cos(a) * s * len, z = cz + Math.sin(a) * s * len, y = cy + 1 + 2.2 * s - 4.2 * s * s;
                    b.put((int) Math.round(x), (int) Math.round(y), (int) Math.round(z), 3);
                }
            }
        }, integer("h", "Height", 12, 4, 64, "Height of the trunk"), num("lean", "Lean", 4, 0, 24, 0.5, "How far the trunk curves"),
                integer("fronds", "Fronds", 7, 3, 16, "Number of leaves"), num("flen", "Frond length", 5, 2, 24, 0.5, "Length of a frond"), SEED,
                choice("wood", "Wood", 3, "Log and leaves", "Oak", "Birch", "Spruce", "Jungle", "Acacia", "Dark oak", "Mangrove", "Cherry"), REAL);
        palm.palette = Tree::palette;

        treePreset("willow", "Willow", "Weeping tree with long hanging leaves", NATURE,
                Map.of("style", 3.0, "hang", 1.0, "split", 1.0, "branches", 6.0, "fluff", 40.0), 0,
                integer("h", "Trunk height", 9, 3, 64, "Height up to the crown"), num("cr", "Crown size", 6, 2, 24, 0.5, "Size of the crown"));
        treePreset("cherrytree", "Cherry tree", "Wide pink-blossom tree with a split trunk", NATURE,
                Map.of("style", 1.0, "split", 1.0, "branches", 5.0, "mix", 30.0, "fluff", 50.0), 7,
                integer("h", "Trunk height", 7, 3, 64, "Height up to the crown"), num("cr", "Crown size", 5, 2, 24, 0.5, "Size of the crown"));

        ShapeType bush = add("bush", "Bush", "Small round shrub", NATURE, null, (b, p) -> {
            double r = p.get("r"), hh = p.get("h");
            long seed = p.i("seed") * 211L;
            Random rnd = new Random(seed);
            b.set(0, 0, 0, 1);
            int blobs = 2 + (int) Math.round(r);
            for (int k = 0; k < blobs; k++) {
                double ox = k == 0 ? 0 : (rnd.nextDouble() - 0.5) * r, oz = k == 0 ? 0 : (rnd.nextDouble() - 0.5) * r;
                double br = r * (k == 0 ? 1 : 0.6 + rnd.nextDouble() * 0.3);
                int R = (int) Math.ceil(br) + 1;
                for (int x = -R; x <= R; x++) for (int y = 0; y <= (int) Math.ceil(hh) + 1; y++) for (int z = -R; z <= R; z++) {
                    double dx = (x - ox) / br, dz = (z - oz) / br, dy = (y + 0.3) / Math.max(1, hh);
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d <= 1 + 0.35 * Tree.noise(x * 0.6, y * 0.6, z * 0.6, seed + k)) {
                        int tag = Tree.noise(x * 0.5, y * 0.5, z * 0.5, seed + 77) > 0.3 ? 4 : 3;
                        b.put((int) Math.round(x + 0.0), y, z, tag);
                    }
                }
            }
        }, num("r", "Radius", 2.5, 1, 12, 0.5, "Width of the bush"), num("h", "Height", 2, 1, 12, 0.5, "Height of the bush"), SEED,
                choice("wood", "Wood", 0, "Log and leaves", "Oak", "Birch", "Spruce", "Jungle", "Acacia", "Dark oak", "Mangrove", "Cherry"), REAL);
        bush.palette = Tree::palette;

        // ---------------------------------------------------------- geometry
        add("geodesic", "Geodesic dome", "Dome or ball made of triangle struts", GEO, null, (b, p) -> {
            double r = p.get("r"), t = p.get("t");
            int f = p.i("freq");
            boolean half = p.b("half");
            List<double[][]> faces = icosaFaces();
            HashSet<String> done = new HashSet<>();
            for (double[][] fc : faces) {
                for (int i = 0; i < f; i++) for (int j = 0; j < f - i; j++) {
                    double[] a = sub(fc, f, i, j), bb = sub(fc, f, i + 1, j), c = sub(fc, f, i, j + 1);
                    strut(b, a, bb, r, t, half, done);
                    strut(b, bb, c, r, t, half, done);
                    strut(b, c, a, r, t, half, done);
                }
            }
        }, radius("r", "Radius", 12, 128), integer("freq", "Detail", 2, 1, 6, "More, smaller triangles"),
                num("t", "Strut thickness", 0, 0, 3, 0.5, "0 = single block lines"), bool("half", "Dome", true, "Only the top half"));

        add("platonic", "Platonic solid", "Tetrahedron, cube, octahedron, dodecahedron or icosahedron", GEO, null, (b, p) -> {
            double r = p.get("r");
            int kind = p.i("kind"), mode = p.i("mode");
            double[][] v = solidVerts(kind), nrm = solidNormals(kind);
            double maxLen = 0;
            for (double[] q : v) maxLen = Math.max(maxLen, Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2]));
            for (double[] q : v) { q[0] *= r / maxLen; q[1] *= r / maxLen; q[2] *= r / maxLen; }
            int R = (int) Math.ceil(r) + 1;
            if (mode == 0) {
                double emin = Double.MAX_VALUE;
                for (int i = 0; i < v.length; i++) for (int j = i + 1; j < v.length; j++) emin = Math.min(emin, dist(v[i], v[j]));
                for (int i = 0; i < v.length; i++) for (int j = i + 1; j < v.length; j++)
                    if (dist(v[i], v[j]) < emin * 1.01) b.line(v[i][0], v[i][1] + R, v[i][2], v[j][0], v[j][1] + R, v[j][2], p.get("t"), 0);
            } else {
                double[] d = new double[nrm.length];
                for (int k = 0; k < nrm.length; k++) {
                    double l = Math.sqrt(nrm[k][0] * nrm[k][0] + nrm[k][1] * nrm[k][1] + nrm[k][2] * nrm[k][2]);
                    nrm[k] = new double[]{nrm[k][0] / l, nrm[k][1] / l, nrm[k][2] / l};
                    double m = -1e9;
                    for (double[] q : v) m = Math.max(m, q[0] * nrm[k][0] + q[1] * nrm[k][1] + q[2] * nrm[k][2]);
                    d[k] = m;
                }
                final int RR = R;
                Inside in = (x, y, z) -> {
                    double yy = y - RR;
                    for (int k = 0; k < nrm.length; k++) if (x * nrm[k][0] + yy * nrm[k][1] + z * nrm[k][2] > d[k] + 0.35) return false;
                    return true;
                };
                b.solid(-R, R, 0, 2 * R, -R, R, in, mode == 1, 0);
            }
        }, choice("kind", "Kind", 4, "Which solid", "Tetrahedron", "Cube", "Octahedron", "Dodecahedron", "Icosahedron"),
                radius("r", "Size", 10, 128), choice("mode", "Style", 0, "Only the edges, the hollow surface or solid", "Edges", "Hollow", "Solid"),
                num("t", "Edge thickness", 0, 0, 3, 0.5, "Edges only: 0 = single block lines"));

        add("mobius", "Möbius strip", "Twisted band with only one side", GEO, null, (b, p) -> {
            double R = p.get("r"), w = p.get("w"), t = p.get("t");
            int nu = (int) Math.ceil(R * 2 * Math.PI * 3);
            for (int i = 0; i <= nu; i++) {
                double u = Math.PI * 2 * i / nu;
                for (double v = -w / 2; v <= w / 2 + 1e-9; v += 0.4) {
                    double x = (R + v * Math.cos(u / 2)) * Math.cos(u), z = (R + v * Math.cos(u / 2)) * Math.sin(u), y = v * Math.sin(u / 2) + w / 2;
                    b.ball(x, y, z, t, 0);
                }
            }
        }, radius("r", "Radius", 12, 128), num("w", "Band width", 6, 1, 64, 1, "Width of the band"), num("t", "Thickness", 0, 0, 3, 0.5, "0 = one block thick"));

        add("dna", "Double helix", "Two spirals joined by rungs (DNA)", GEO, null, (b, p) -> {
            double r = p.get("r"), pitch = p.get("pitch"), tube = p.get("tube");
            int h = p.i("h"), rung = p.i("rung");
            int n = h * 6;
            double[] pa = null, pb = null;
            for (int i = 0; i <= n; i++) {
                double y = (double) h * i / n, a = Math.PI * 2 * y / pitch;
                double[] qa = {Math.cos(a) * r, y, Math.sin(a) * r}, qb = {-Math.cos(a) * r, y, -Math.sin(a) * r};
                if (pa != null) { b.line(pa[0], pa[1], pa[2], qa[0], qa[1], qa[2], tube, 0); b.line(pb[0], pb[1], pb[2], qb[0], qb[1], qb[2], tube, 0); }
                pa = qa; pb = qb;
            }
            if (rung > 0) for (int y = 0; y <= h; y += rung) {
                double a = Math.PI * 2 * y / pitch;
                b.line(Math.cos(a) * r, y, Math.sin(a) * r, -Math.cos(a) * r, y, -Math.sin(a) * r, 0, 0);
            }
        }, radius("r", "Radius", 5, 64), integer("h", "Height", 30, 4, 512, "Height of the helix"),
                num("pitch", "Turn height", 16, 4, 128, 1, "Height of one full turn"), integer("rung", "Rung spacing", 3, 0, 32, "0 = no rungs"),
                num("tube", "Strand thickness", 0.5, 0, 4, 0.5, "Thickness of the spirals"));

        add("honeycomb", "Honeycomb", "Grid of hexagons (floors, walls, gardens)", GEO, null, (b, p) -> {
            int cols = p.i("cols"), rows = p.i("rows"), h = p.i("h");
            double s = p.get("s"), s3 = Math.sqrt(3);
            for (int c = 0; c < cols; c++) for (int r = 0; r < rows; r++) {
                double cx = c * 1.5 * s, cz = (r + (c % 2) * 0.5) * s3 * s;
                for (int k = 0; k < 6; k++) {
                    double a0 = Math.PI / 3 * k, a1 = Math.PI / 3 * (k + 1);
                    for (int y = 0; y < h; y++)
                        b.line(cx + Math.cos(a0) * s, y, cz + Math.sin(a0) * s, cx + Math.cos(a1) * s, y, cz + Math.sin(a1) * s, 0, 0);
                }
            }
        }, integer("cols", "Columns", 5, 1, 64, "Hexagons along X"), integer("rows", "Rows", 4, 1, 64, "Hexagons along Z"),
                num("s", "Cell size", 4, 2, 32, 0.5, "Radius of one hexagon"), integer("h", "Wall height", 1, 1, 64, "Height of the walls"));

        add("menger", "Menger sponge", "Cube with holes in holes (fractal)", GEO, null, (b, p) -> {
            int lv = p.i("level"), sc = p.i("scale");
            int n = 1;
            for (int i = 0; i < lv; i++) n *= 3;
            final int N = n;
            Inside in = (x, y, z) -> {
                if (x < 0 || y < 0 || z < 0 || x >= N * sc || y >= N * sc || z >= N * sc) return false;
                int a = x / sc, c = y / sc, e = z / sc;
                while (a > 0 || c > 0 || e > 0) {
                    int m = (a % 3 == 1 ? 1 : 0) + (c % 3 == 1 ? 1 : 0) + (e % 3 == 1 ? 1 : 0);
                    if (m >= 2) return false;
                    a /= 3; c /= 3; e /= 3;
                }
                return true;
            };
            b.solid(0, N * sc - 1, 0, N * sc - 1, 0, N * sc - 1, in, p.b("hollow"), 0);
        }, integer("level", "Level", 2, 1, 4, "How many times holes are cut"), integer("scale", "Block size", 1, 1, 4, "Blocks per smallest cube"),
                bool("hollow", "Surface only", true, "Only the visible blocks"));

        add("sierpinski", "Sierpinski pyramid", "Pyramid made of smaller pyramids (fractal)", GEO, null, (b, p) -> {
            int lv = p.i("level"), base = p.i("base") & ~1;
            if (base < 2) base = 2;
            sierp(b, lv, 0, 0, 0, base << lv);
        }, integer("level", "Level", 3, 0, 6, "Steps of the fractal"), integer("base", "Smallest size", 4, 2, 16, "Width of the smallest pyramids (even)"));

        add("spiderweb", "Spider web", "Web with spokes and a spiral (Halloween, ruins)", GEO, null, (b, p) -> {
            double r = p.get("r");
            int sp = p.i("spokes"), rings = p.i("rings");
            Random rnd = new Random(p.i("seed"));
            double[] len = new double[sp], ang = new double[sp];
            for (int k = 0; k < sp; k++) { ang[k] = Math.PI * 2 * k / sp + (rnd.nextDouble() - 0.5) * 0.25; len[k] = r * (0.8 + rnd.nextDouble() * 0.2); }
            double cv = r;
            for (int k = 0; k < sp; k++) b.line2(0, cv, Math.cos(ang[k]) * len[k], cv + Math.sin(ang[k]) * len[k], 1, 0);
            for (int i = 1; i <= rings; i++) {
                double f = (double) i / (rings + 0.5);
                for (int k = 0; k < sp; k++) {
                    int k2 = (k + 1) % sp;
                    double r1 = len[k] * f, r2 = len[k2] * f;
                    double mu = (Math.cos(ang[k]) * r1 + Math.cos(ang[k2]) * r2) / 2 * 0.9, mv = (Math.sin(ang[k]) * r1 + Math.sin(ang[k2]) * r2) / 2 * 0.9;
                    b.line2(Math.cos(ang[k]) * r1, cv + Math.sin(ang[k]) * r1, mu, cv + mv, 1, 0);
                    b.line2(mu, cv + mv, Math.cos(ang[k2]) * r2, cv + Math.sin(ang[k2]) * r2, 1, 0);
                }
            }
        }, radius("r", "Radius", 12, 128), integer("spokes", "Spokes", 9, 3, 32, "Number of spokes"),
                integer("rings", "Rings", 6, 1, 32, "Number of spiral rings"), SEED, FACE);

        add("torusknot", "Celtic knot", "Torus knot: a tube winding p times around and q times through (Celtic art)", GEO, null, (b, p) -> {
            int pp = p.i("p"), qq = p.i("q");
            double R = p.get("r"), rr = R * p.get("inner") / 100.0, tube = p.get("tube");
            int n = (int) Math.ceil(R * 40 * Math.max(pp, qq));
            double[] prev = null;
            for (int i = 0; i <= n; i++) {
                double t = Math.PI * 2 * i / n;
                double x = (R + rr * Math.cos(qq * t)) * Math.cos(pp * t), z = (R + rr * Math.cos(qq * t)) * Math.sin(pp * t), y = rr * Math.sin(qq * t) + rr + tube;
                double[] q = {x, y, z};
                if (prev != null) b.line(prev[0], prev[1], prev[2], q[0], q[1], q[2], tube, 0);
                prev = q;
            }
        }, integer("p", "Windings", 2, 1, 9, "How often it goes around"), integer("q", "Loops", 5, 2, 15, "How often it goes through the middle"),
                radius("r", "Radius", 12, 128), num("inner", "Loop size %", 40, 10, 90, 5, "Size of the loops"),
                num("tube", "Thickness", 1, 0, 6, 0.5, "Radius of the tube"));
    }

    // ================================================================== helpers for the shapes above
    static void arc2(B b, double cu, double cv, double r, double a0, double a1, int depth) {
        int n = Math.max(8, (int) Math.ceil(r * Math.abs(a1 - a0) * 3));
        double pu = cu + Math.cos(a0) * r, pv = cv + Math.sin(a0) * r;
        for (int i = 1; i <= n; i++) {
            double a = a0 + (a1 - a0) * i / n;
            double u = cu + Math.cos(a) * r, v = cv + Math.sin(a) * r;
            b.line2(pu, pv, u, v, depth, 0);
            pu = u; pv = v;
        }
    }

    static void circleAt(B b, double cu, double cv, double r, int w) {
        int n = Math.max(16, (int) Math.ceil(r * 8));
        for (int i = 0; i <= n; i++) {
            double a = Math.PI * 2 * i / n;
            b.put2((int) Math.round(cu + Math.cos(a) * r), (int) Math.round(cv + Math.sin(a) * r), w, 0);
        }
    }

    static void lineAt(B b, double u0, double v0, double u1, double v1, int w) {
        int n = Math.max(1, (int) Math.ceil(Math.hypot(u1 - u0, v1 - v0) * 2));
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n;
            b.put2((int) Math.round(u0 + (u1 - u0) * t), (int) Math.round(v0 + (v1 - v0) * t), w, 0);
        }
    }

    /** Tree shape with some settings fixed (style, hanging leaves ...). */
    static void treePreset(String id, String name, String desc, String cat, Map<String, Double> fixed, int wood, ParamSpec... ps) {
        List<ParamSpec> l = new ArrayList<>(List.of(ps));
        l.add(integer("branches", "Branches", fixed.getOrDefault("branches", 4.0).intValue(), 0, 12, "Branches that carry leaf clusters"));
        l.add(num("lean", "Lean", 1.5, 0, 16, 0.5, "How much the trunk bends"));
        l.add(integer("roots", "Roots", 4, 0, 8, "Roots spreading on the ground"));
        l.add(integer("tw", "Trunk width", 2, 1, 5, "Thickness of the trunk"));
        l.add(SEED);
        l.add(choice("wood", "Wood", wood, "Log and leaves", "Oak", "Birch", "Spruce", "Jungle", "Acacia", "Dark oak", "Mangrove", "Cherry"));
        l.add(REAL);
        java.util.function.Function<ShapeType.P, ShapeType.P> wrap = q -> new ShapeType.P() {
            public double get(String k) {
                if (k.equals("branches") || k.equals("lean") || k.equals("roots") || k.equals("tw") || k.equals("seed") || k.equals("wood")
                        || k.equals("h") || k.equals("cr")) return q.get(k);
                if (fixed.containsKey(k)) return fixed.get(k);
                return switch (k) {
                    case "splitat" -> 45;
                    case "flare" -> 1.5;
                    case "fluff" -> 45;
                    case "mix" -> 25;
                    default -> q.get(k);
                };
            }
        };
        ShapeType t = new ShapeType(id, name, desc, p -> {
            Voxels out = ShapeType.out(p);
            Voxels tmp = new Voxels();
            Tree.build(wrap.apply(p), tmp, ShapeType.cancelledOf(p));
            boolean real = p.b("real");
            for (int i = 0; i < tmp.size; i++) {
                if (real) out.addTagged(tmp.x(i), tmp.y(i), tmp.z(i), tmp.tag(i)); else out.add(tmp.x(i), tmp.y(i), tmp.z(i));
            }
            if (tmp.error != null) out.error = tmp.error;
        }, l.toArray(new ParamSpec[0]));
        t.category = cat;
        t.palette = q -> Tree.palette(wrap.apply(q));
        ShapeType.register(t);
    }

    static void sierp(B b, int lv, int x0, int y0, int z0, int size) {
        if (lv == 0 || size < 4) {
            for (int s = size, y = y0; s > 0; s -= 2, y++) {
                int off = (size - s) / 2;
                for (int x = 0; x < s; x++) for (int z = 0; z < s; z++) b.put(x0 + off + x, y, z0 + off + z, 0);
            }
            return;
        }
        int h = size / 2;
        sierp(b, lv - 1, x0, y0, z0, h);
        sierp(b, lv - 1, x0 + h, y0, z0, h);
        sierp(b, lv - 1, x0, y0, z0 + h, h);
        sierp(b, lv - 1, x0 + h, y0, z0 + h, h);
        sierp(b, lv - 1, x0 + h / 2, y0 + (h + 1) / 2, z0 + h / 2, h);
    }

    static final double PHI = (1 + Math.sqrt(5)) / 2;

    static double[][] solidVerts(int kind) {
        List<double[]> l = new ArrayList<>();
        switch (kind) {
            case 0 -> { l.add(new double[]{1, 1, 1}); l.add(new double[]{1, -1, -1}); l.add(new double[]{-1, 1, -1}); l.add(new double[]{-1, -1, 1}); }
            case 1 -> { for (int a : new int[]{-1, 1}) for (int c : new int[]{-1, 1}) for (int e : new int[]{-1, 1}) l.add(new double[]{a, c, e}); }
            case 2 -> { for (int s : new int[]{-1, 1}) { l.add(new double[]{s, 0, 0}); l.add(new double[]{0, s, 0}); l.add(new double[]{0, 0, s}); } }
            case 3 -> {
                for (int a : new int[]{-1, 1}) for (int c : new int[]{-1, 1}) for (int e : new int[]{-1, 1}) l.add(new double[]{a, c, e});
                for (int a : new int[]{-1, 1}) for (int c : new int[]{-1, 1}) {
                    l.add(new double[]{0, a / PHI, c * PHI}); l.add(new double[]{a / PHI, c * PHI, 0}); l.add(new double[]{a * PHI, 0, c / PHI});
                }
            }
            default -> {
                for (int a : new int[]{-1, 1}) for (int c : new int[]{-1, 1}) {
                    l.add(new double[]{0, a, c * PHI}); l.add(new double[]{a, c * PHI, 0}); l.add(new double[]{a * PHI, 0, c});
                }
            }
        }
        return l.toArray(new double[0][]);
    }

    /** Face normals: the vertices of the dual solid. */
    static double[][] solidNormals(int kind) {
        double[][] d = switch (kind) {
            case 0 -> solidVerts(0);
            case 1 -> solidVerts(2);
            case 2 -> solidVerts(1);
            case 3 -> solidVerts(4);
            default -> solidVerts(3);
        };
        if (kind == 0) for (double[] q : d) { q[0] = -q[0]; q[1] = -q[1]; q[2] = -q[2]; }
        return d;
    }

    /** Icosahedron with a vertex at the top: list of triangles (unit sphere). */
    static List<double[][]> icosaFaces() {
        double[] top = {0, 1, 0}, btm = {0, -1, 0};
        double y = 1 / Math.sqrt(5), rr = 2 / Math.sqrt(5);
        double[][] up = new double[5][], lo = new double[5][];
        for (int k = 0; k < 5; k++) {
            double a = Math.PI * 2 * k / 5, a2 = a + Math.PI / 5;
            up[k] = new double[]{Math.cos(a) * rr, y, Math.sin(a) * rr};
            lo[k] = new double[]{Math.cos(a2) * rr, -y, Math.sin(a2) * rr};
        }
        List<double[][]> f = new ArrayList<>();
        for (int k = 0; k < 5; k++) {
            int n = (k + 1) % 5;
            f.add(new double[][]{top, up[k], up[n]});
            f.add(new double[][]{up[k], lo[k], up[n]});
            f.add(new double[][]{up[n], lo[k], lo[n]});
            f.add(new double[][]{btm, lo[n], lo[k]});
        }
        return f;
    }

    /** Point (i, j) of a face split into f x f small triangles, on the unit sphere. */
    static double[] sub(double[][] fc, int f, int i, int j) {
        double u = (double) i / f, v = (double) j / f, w = 1 - u - v;
        double x = fc[0][0] * w + fc[1][0] * u + fc[2][0] * v, y = fc[0][1] * w + fc[1][1] * u + fc[2][1] * v, z = fc[0][2] * w + fc[1][2] * u + fc[2][2] * v;
        double l = Math.sqrt(x * x + y * y + z * z);
        return new double[]{x / l, y / l, z / l};
    }

    static void strut(B b, double[] a, double[] c, double r, double t, boolean half, HashSet<String> done) {
        if (half && (a[1] < -0.02 || c[1] < -0.02)) return;
        String k1 = Math.round(a[0] * 1e4) + "," + Math.round(a[1] * 1e4) + "," + Math.round(a[2] * 1e4);
        String k2 = Math.round(c[0] * 1e4) + "," + Math.round(c[1] * 1e4) + "," + Math.round(c[2] * 1e4);
        String key = k1.compareTo(k2) < 0 ? k1 + "|" + k2 : k2 + "|" + k1;
        if (!done.add(key)) return;
        double oy = half ? 0 : r;
        b.line(a[0] * r, a[1] * r + oy, a[2] * r, c[0] * r, c[1] * r + oy, c[2] * r, t, 0);
    }
}
