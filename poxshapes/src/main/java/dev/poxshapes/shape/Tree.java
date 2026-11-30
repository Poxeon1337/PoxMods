package dev.poxshapes.shape;

import java.util.*;
import java.util.function.BooleanSupplier;

/**
 * Natural looking tree for the "Tree" shape, in the style of hand-built decorative trees: a trunk that flares
 * into roots at the bottom and bends a little, several branches, and leaf clusters made of overlapping, bumpy
 * blobs with flatter undersides. Blocks are tagged (log / wood / leaves) so the shape shows real blocks.
 */
final class Tree {
    private Tree() {}

    static final int LOG = 1, WOOD = 2, LEAVES = 3, LEAVES2 = 4;

    static final String[][] WOODS = {
            // log, wood (bark on all sides), leaves, second leaves
            {"oak_log", "oak_wood", "oak_leaves", "azalea_leaves"},
            {"birch_log", "birch_wood", "birch_leaves", "oak_leaves"},
            {"spruce_log", "spruce_wood", "spruce_leaves", "dark_oak_leaves"},
            {"jungle_log", "jungle_wood", "jungle_leaves", "azalea_leaves"},
            {"acacia_log", "acacia_wood", "acacia_leaves", "oak_leaves"},
            {"dark_oak_log", "dark_oak_wood", "dark_oak_leaves", "azalea_leaves"},
            {"mangrove_log", "mangrove_wood", "mangrove_leaves", "azalea_leaves"},
            {"cherry_log", "cherry_wood", "cherry_leaves", "flowering_azalea_leaves"},
    };

    static String[] palette(ShapeType.P p) {
        String[] w = WOODS[Math.max(0, Math.min(WOODS.length - 1, p.i("wood")))];
        return new String[]{
                "minecraft:" + w[0] + "[axis=y]",
                "minecraft:" + w[1] + "[axis=y]",
                "minecraft:" + w[2] + "[distance=7,persistent=true,waterlogged=false]",
                "minecraft:" + w[3] + "[distance=7,persistent=true,waterlogged=false]"};
    }

    // ------------------------------------------------------------------ building
    private static final class Grid {
        final HashMap<Long, Integer> m = new HashMap<>();
        static long k(int x, int y, int z) { return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF); }
        void wood(int x, int y, int z, int tag) {
            Integer cur = m.get(k(x, y, z));
            if (cur == null || cur >= LEAVES) m.put(k(x, y, z), tag);      // wood beats leaves
        }
        void leaf(int x, int y, int z, int tag) { m.putIfAbsent(k(x, y, z), tag); }
        boolean has(int x, int y, int z) { return m.containsKey(k(x, y, z)); }
    }

    static void build(ShapeType.P p, Voxels out, BooleanSupplier cancelled) {
        int h = Math.max(3, p.i("h"));
        double cr = Math.max(2, p.get("cr"));
        int style = p.i("style");
        double tw = Math.max(1, p.i("tw"));
        int nBranches = Math.max(0, p.i("branches"));
        double lean = p.get("lean");
        int nRoots = p.i("roots");
        double flare = p.get("flare");
        double fluff = p.get("fluff") / 100.0;
        boolean hang = p.b("hang");
        long seed = p.i("seed") * 7919L + 17;
        double mix = p.get("mix") / 100.0;
        Random rnd = new Random(seed);
        Grid g = new Grid();

        // ---- trunk: bezier curves ("stems"): one, or a short trunk that splits into 2 / 3 forks
        int split = p.i("split");
        double la = rnd.nextDouble() * Math.PI * 2;
        double baseR = tw / 2.0;
        List<double[]> stems = new ArrayList<>();     // {x0,y0,z0, cx,cy,cz, x1,y1,z1, r0, r1}
        if (split == 0) {
            double tx = Math.cos(la) * lean, tz = Math.sin(la) * lean;
            double mx = -tx * 0.35 + (rnd.nextDouble() - 0.5) * lean, mz = -tz * 0.35 + (rnd.nextDouble() - 0.5) * lean;
            stems.add(new double[]{0, 0, 0, mx, h * 0.5, mz, tx, h, tz, baseR, baseR * 0.75});
        } else {
            int forks = split + 1;
            double at = Math.max(0.2, Math.min(0.8, p.get("splitat") / 100.0));
            double sh = h * at;
            double sx = Math.cos(la) * lean * at, sz = Math.sin(la) * lean * at;
            stems.add(new double[]{0, 0, 0, sx * 0.3, sh * 0.5, sz * 0.3, sx, sh, sz, baseR, baseR * 0.9});
            double spread = Math.max(1.5, cr * 0.75 * (forks == 2 ? 1.0 : 0.9));
            double a0 = rnd.nextDouble() * Math.PI * 2;
            for (int f = 0; f < forks; f++) {
                double a = a0 + Math.PI * 2 * f / forks + (rnd.nextDouble() - 0.5) * 0.5;
                double len = h - sh;
                double topY = sh + len * (1.0 + rnd.nextDouble() * 0.3);
                double ex = sx + Math.cos(a) * spread, ez = sz + Math.sin(a) * spread;
                // leaves the split sideways first, then grows up
                double cxp = sx + Math.cos(a) * spread * 0.55, czp = sz + Math.sin(a) * spread * 0.55;
                double fr = baseR * (forks == 2 ? 0.75 : 0.62);
                stems.add(new double[]{sx, sh - 0.5, sz, cxp, sh + len * 0.3, czp, ex, topY, ez, Math.max(0.5, fr), Math.max(0.45, fr * 0.7)});
            }
        }
        for (int si = 0; si < stems.size(); si++) {
            double[] st = stems.get(si);
            double len = Math.hypot(st[6] - st[0], Math.hypot(st[7] - st[1], st[8] - st[2]));
            int steps = (int) Math.ceil(len * 4) + 4;
            for (int q = 0; q <= steps; q++) {
                double t = (double) q / steps;
                double[] pt = at(st, t);
                double r = st[9] + (st[10] - st[9]) * t;
                if (si == 0) r += flare * Math.pow(Math.max(0, 1 - pt[1] / h * 2.2), 2);
                if (si == 0) disc(g, pt[0], pt[1], pt[2], r, LOG);
                else ball(g, pt[0], pt[1], pt[2], r, LOG);
            }
        }
        // tops of the stems that carry leaves (the forks, or the single trunk)
        List<double[]> tops = new ArrayList<>();
        for (int si = stems.size() == 1 ? 0 : 1; si < stems.size(); si++) tops.add(stems.get(si));
        double[] top = at(stems.get(stems.size() - 1), 1);

        // ---- roots: short arms on the ground that sink in
        for (int i = 0; i < nRoots; i++) {
            double a = Math.PI * 2 * i / Math.max(1, nRoots) + rnd.nextDouble() * 0.8;
            double len = baseR + flare + 1.5 + rnd.nextDouble() * 2.5;
            double ry = 1 + rnd.nextDouble() * Math.min(2, h * 0.2);
            int n = (int) Math.ceil(len * 3);
            for (int s = 0; s <= n; s++) {
                double t = (double) s / n;
                double d = t * len;
                double y = ry * (1 - t) * (1 - t) - 0.3;
                double r = Math.max(0.45, (baseR * 0.6 + 0.4) * (1 - t * 0.7));
                ballWood(g, Math.cos(a) * d, y, Math.sin(a) * d, r);
            }
        }

        // ---- crown: clusters at branch ends and on top
        double crX = style == 1 ? 1.3 : style == 2 ? 0.75 : 1.0;    // horizontal spread
        double crY = style == 1 ? 0.8 : style == 2 ? 1.45 : 1.05;    // vertical spread
        List<double[]> clusters = new ArrayList<>();
        for (double[] st : tops) {
            double[] tp = at(st, 1);
            clusters.add(new double[]{tp[0], tp[1] + cr * 0.55 * crY, tp[2], cr * (tops.size() > 1 ? 0.95 : 1.05)});
        }
        for (int i = 0; i < nBranches; i++) {
            if (cancelled.getAsBoolean()) return;
            double a = Math.PI * 2 * i / nBranches + (rnd.nextDouble() - 0.5) * 1.1;
            // start point on a random leaf-carrying stem
            double[] st = tops.get(i % tops.size());
            double startT = (tops.size() > 1 ? 0.35 : 0.62) + rnd.nextDouble() * (tops.size() > 1 ? 0.55 : 0.33);
            double[] sp = at(st, startT);
            double sx = sp[0], sy = sp[1], sz = sp[2];
            if (tops.size() > 1) {
                // forks: branches point away from the centre so the crown does not grow into itself
                double ox = st[6] - st[0], oz = st[8] - st[2];
                a = Math.atan2(oz, ox) + (rnd.nextDouble() - 0.5) * 2.2;
            }
            double reach = cr * crX * (0.7 + rnd.nextDouble() * 0.45);
            double rise = cr * crY * (0.55 + rnd.nextDouble() * 0.6) * (style == 3 ? 0.45 : 1);
            double ex = sx + Math.cos(a) * reach, ez = sz + Math.sin(a) * reach, ey = sy + rise;
            // branch: curves up at the end
            int n = (int) Math.ceil(reach * 3) + 2;
            for (int s = 0; s <= n; s++) {
                double t = (double) s / n;
                double bx = sx + (ex - sx) * t, bz = sz + (ez - sz) * t, by = sy + (ey - sy) * (t * t * 0.6 + t * 0.4);
                ballWood(g, bx, by, bz, Math.max(0.45, baseR * 0.55 * (1 - t * 0.6)));
            }
            clusters.add(new double[]{ex, ey + cr * 0.15, ez, cr * (0.75 + rnd.nextDouble() * 0.35)});
            // a smaller side cluster halfway out
            if (rnd.nextDouble() < 0.6) {
                double t = 0.55;
                clusters.add(new double[]{sx + (ex - sx) * t + (rnd.nextDouble() - 0.5) * 2, sy + (ey - sy) * t + cr * 0.25,
                        sz + (ez - sz) * t + (rnd.nextDouble() - 0.5) * 2, cr * (0.55 + rnd.nextDouble() * 0.2)});
            }
        }
        if (nBranches == 0) {
            // no branches: a few extra clusters around the top so the crown is not a plain ball
            for (int i = 0; i < 4; i++) {
                double a = Math.PI * 2 * i / 4 + rnd.nextDouble();
                clusters.add(new double[]{top[0] + Math.cos(a) * cr * 0.6 * crX, top[1] + (rnd.nextDouble() - 0.3) * cr * 0.5,
                        top[2] + Math.sin(a) * cr * 0.6 * crX, cr * 0.75});
            }
        }

        // the crown never hangs down over the lower trunk (keeps the trunk visible, like real trees)
        int minLeafY = style == 3 ? Math.max(2, (int) (h * 0.4)) : Math.max(2, (int) Math.round(h * 0.55));
        for (double[] c : clusters) {
            if (cancelled.getAsBoolean()) return;
            // every cluster = a few overlapping blobs
            int blobs = 3 + rnd.nextInt(3);
            for (int b = 0; b < blobs; b++) {
                double br = c[3] * (b == 0 ? 1 : 0.55 + rnd.nextDouble() * 0.3);
                double ox = b == 0 ? 0 : (rnd.nextDouble() - 0.5) * c[3] * 1.2;
                double oz = b == 0 ? 0 : (rnd.nextDouble() - 0.5) * c[3] * 1.2;
                double oy = b == 0 ? 0 : (rnd.nextDouble() - 0.35) * c[3] * 0.7;
                blob(g, c[0] + ox, c[1] + oy, c[2] + oz, br * crX, br * crY * 0.8, br * crX, fluff, seed + b * 31L, mix, style == 3, minLeafY);
            }
        }

        // ---- hanging leaves (or weeping style): strands below the clusters
        if (hang || style == 3) {
            List<long[]> under = new ArrayList<>();
            for (Map.Entry<Long, Integer> e : g.m.entrySet()) {
                if (e.getValue() < LEAVES) continue;
                long k = e.getKey();
                int x = (int) ((k >>> 42) << 43 >> 43), y = (int) (((k >>> 21) & 0x1FFFFF) << 43 >> 43), z = (int) ((k & 0x1FFFFF) << 43 >> 43);
                if (!g.has(x, y - 1, z)) under.add(new long[]{x, y, z});
            }
            for (long[] q : under) {
                double chance = style == 3 ? 0.55 : 0.18;
                if (hash(q[0], q[1], q[2], seed) * 0.5 + 0.5 > chance) continue;
                int len = 1 + (int) ((hash(q[2], q[0], q[1], seed + 5) * 0.5 + 0.5) * (style == 3 ? cr * 1.3 : cr * 0.5));
                for (int d = 1; d <= len; d++) {
                    int y = (int) q[1] - d;
                    if (y <= 1) break;
                    g.leaf((int) q[0], y, (int) q[2], LEAVES);
                }
            }
        }

        // drop lonely leaves (floating single blocks look like mistakes)
        List<Long> lonely = new ArrayList<>();
        for (Map.Entry<Long, Integer> e : g.m.entrySet()) {
            if (e.getValue() < LEAVES) continue;
            long k = e.getKey();
            int x = (int) ((k >>> 42) << 43 >> 43), y = (int) (((k >>> 21) & 0x1FFFFF) << 43 >> 43), z = (int) ((k & 0x1FFFFF) << 43 >> 43);
            int n = 0;
            if (g.has(x + 1, y, z)) n++; if (g.has(x - 1, y, z)) n++; if (g.has(x, y + 1, z)) n++;
            if (g.has(x, y - 1, z)) n++; if (g.has(x, y, z + 1)) n++; if (g.has(x, y, z - 1)) n++;
            if (n < 2 && !(hang || style == 3)) lonely.add(k);
        }
        for (long k : lonely) g.m.remove(k);

        for (Map.Entry<Long, Integer> e : g.m.entrySet()) {
            long k = e.getKey();
            int x = (int) ((k >>> 42) << 43 >> 43), y = (int) (((k >>> 21) & 0x1FFFFF) << 43 >> 43), z = (int) ((k & 0x1FFFFF) << 43 >> 43);
            if (out.size >= ShapeType.MAX_BLOCKS) { out.error = "Too many blocks"; return; }
            out.addTagged(x, y, z, e.getValue());
        }
    }

    /** Point on a stem's bezier curve. */
    static double[] at(double[] s, double t) {
        double u = 1 - t;
        return new double[]{u * u * s[0] + 2 * u * t * s[3] + t * t * s[6], u * u * s[1] + 2 * u * t * s[4] + t * t * s[7], u * u * s[2] + 2 * u * t * s[5] + t * t * s[8]};
    }

    private static void ball(Grid g, double cx, double cy, double cz, double r, int tag) {
        int R = (int) Math.ceil(r) + 1;
        int bx = (int) Math.floor(cx), by = (int) Math.floor(cy), bz = (int) Math.floor(cz);
        for (int x = bx - R; x <= bx + R; x++) for (int y = by - R; y <= by + R; y++) for (int z = bz - R; z <= bz + R; z++) {
            double dx = x + 0.5 - cx, dy = y + 0.5 - cy, dz = z + 0.5 - cz;
            if (dx * dx + dy * dy + dz * dz <= r * r + 0.2 && y >= 0) g.wood(x, y, z, tag);
        }
        if (by >= 0) g.wood(bx, by, bz, tag);
    }

    /** Horizontal disc of trunk at one height. */
    private static void disc(Grid g, double cx, double cy, double cz, double r, int tag) {
        int y = (int) Math.floor(cy);
        double rr = Math.max(0.5, r);
        int R = (int) Math.ceil(rr) + 1;
        for (int x = (int) Math.floor(cx) - R; x <= (int) Math.floor(cx) + R; x++)
            for (int z = (int) Math.floor(cz) - R; z <= (int) Math.floor(cz) + R; z++) {
                double dx = x + 0.5 - cx, dz = z + 0.5 - cz;
                if (dx * dx + dz * dz <= rr * rr + 0.15) g.wood(x, y, z, tag);
            }
        // always at least the centre block, so thin trunks stay connected
        g.wood((int) Math.floor(cx), y, (int) Math.floor(cz), tag);
    }

    private static void ballWood(Grid g, double cx, double cy, double cz, double r) {
        int R = (int) Math.ceil(r) + 1;
        int bx = (int) Math.floor(cx), by = (int) Math.floor(cy), bz = (int) Math.floor(cz);
        for (int x = bx - R; x <= bx + R; x++) for (int y = by - R; y <= by + R; y++) for (int z = bz - R; z <= bz + R; z++) {
            double dx = x + 0.5 - cx, dy = y + 0.5 - cy, dz = z + 0.5 - cz;
            if (dx * dx + dy * dy + dz * dz <= r * r + 0.2 && y >= 0) g.wood(x, y, z, WOOD);
        }
        if (by >= 0) g.wood(bx, by, bz, WOOD);
    }

    /** Leaf blob: ellipsoid with a bumpy surface and a flatter underside. */
    private static void blob(Grid g, double cx, double cy, double cz, double rx, double ry, double rz, double fluff, long seed, double mix, boolean weeping, int minY) {
        int RX = (int) Math.ceil(rx * (1 + fluff)) + 1, RY = (int) Math.ceil(ry * (1 + fluff)) + 1, RZ = (int) Math.ceil(rz * (1 + fluff)) + 1;
        int bx = (int) Math.floor(cx), by = (int) Math.floor(cy), bz = (int) Math.floor(cz);
        for (int x = bx - RX; x <= bx + RX; x++) for (int y = by - RY; y <= by + RY; y++) for (int z = bz - RZ; z <= bz + RZ; z++) {
            double dx = (x + 0.5 - cx) / rx, dy = (y + 0.5 - cy) / ry, dz = (z + 0.5 - cz) / rz;
            if (dy < 0) dy *= weeping ? 1.0 : 1.45;          // flatter underside, like real crowns
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double n = noise(x * 0.42, y * 0.42, z * 0.42, seed) * 0.7 + noise(x * 0.9, y * 0.9, z * 0.9, seed + 99) * 0.3;
            if (d > 1 + fluff * n) continue;
            if (y < minY) continue;
            int tag = mix > 0 && (noise(x * 0.6, y * 0.6, z * 0.6, seed + 7) * 0.5 + 0.5) < mix ? LEAVES2 : LEAVES;
            g.leaf(x, y, z, tag);
        }
    }

    // ------------------------------------------------------------------ noise
    /** -1..1 */
    static double hash(long x, long y, long z, long seed) {
        long h = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L ^ seed * 0x27D4EB2F165667C5L;
        h ^= h >>> 33; h *= 0xFF51AFD7ED558CCDL; h ^= h >>> 33; h *= 0xC4CEB9FE1A85EC53L; h ^= h >>> 33;
        return ((h >>> 11) / (double) (1L << 53)) * 2 - 1;
    }

    /** Smooth value noise, -1..1. */
    static double noise(double x, double y, double z, long seed) {
        long x0 = (long) Math.floor(x), y0 = (long) Math.floor(y), z0 = (long) Math.floor(z);
        double fx = s(x - x0), fy = s(y - y0), fz = s(z - z0);
        double v = 0;
        for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) for (int k = 0; k < 2; k++) {
            double w = (i == 0 ? 1 - fx : fx) * (j == 0 ? 1 - fy : fy) * (k == 0 ? 1 - fz : fz);
            v += w * hash(x0 + i, y0 + j, z0 + k, seed);
        }
        return v;
    }

    private static double s(double t) { return t * t * (3 - 2 * t); }
}
