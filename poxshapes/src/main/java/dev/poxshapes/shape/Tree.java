package dev.poxshapes.shape;

import java.util.*;
import java.util.function.BooleanSupplier;

/**
 * Natural looking tree for the "Tree" shape, in the style of hand-built decorative trees: a trunk that flares
 * into roots at the bottom and bends a little, several branches, and leaf clusters made of overlapping, bumpy
 * blobs with flatter undersides. Blocks are tagged (log / wood / leaves) so the shape shows real blocks.
 * Trunks from 6 blocks wide are built as stout trees (uneven bark, buttress roots that follow the trunk width and not
 * the height, thinner limbs the more there are, crown starts higher), so a wide tree also looks right when it is low.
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
    /** Sparse block volume in 16 x 16 x 16 sections (fast and small even for giant trees with millions of leaves). */
    private static final class Cells {
        final HashMap<Long, byte[]> secs = new HashMap<>();
        private long lastKey = Long.MIN_VALUE;
        private byte[] last;
        static long sk(int x, int y, int z) { return ((long) ((x >> 4) & 0x1FFFFF) << 42) | ((long) ((y >> 4) & 0x1FFFFF) << 21) | ((z >> 4) & 0x1FFFFF); }
        static int idx(int x, int y, int z) { return ((y & 15) << 8) | ((z & 15) << 4) | (x & 15); }
        private byte[] sec(int x, int y, int z, boolean create) {
            long k = sk(x, y, z);
            if (k == lastKey) return last;
            byte[] a = secs.get(k);
            if (a == null) {
                if (!create) return null;
                secs.put(k, a = new byte[4096]);
            }
            lastKey = k; last = a;
            return a;
        }
        int get(int x, int y, int z) { byte[] a = sec(x, y, z, false); return a == null ? 0 : a[idx(x, y, z)]; }
        void set(int x, int y, int z, int v) { sec(x, y, z, true)[idx(x, y, z)] = (byte) v; }
        interface Each { void at(int x, int y, int z, int v); }
        /** Every set cell (sections in any order). Cells may be changed while walking, new sections not. */
        void each(Each e) {
            for (Map.Entry<Long, byte[]> en : new ArrayList<>(secs.entrySet())) {
                long k = en.getKey();
                int bx = (int) ((k >>> 42) << 43 >> 43) << 4, by = (int) (((k >>> 21) & 0x1FFFFF) << 43 >> 43) << 4, bz = (int) ((k & 0x1FFFFF) << 43 >> 43) << 4;
                byte[] a = en.getValue();
                for (int i = 0; i < 4096; i++) if (a[i] != 0) e.at(bx + (i & 15), by + (i >> 8), bz + ((i >> 4) & 15), a[i]);
            }
        }
    }

    private static final class Grid {
        final Cells c = new Cells();
        int count;
        /** Most blocks while building: with a leaf shell the crown is hollowed afterwards, so more may be built first. */
        int limit = ShapeType.MAX_BLOCKS;
        void wood(int x, int y, int z, int tag) {
            int cur = c.get(x, y, z);
            if (cur == 0) { c.set(x, y, z, tag); count++; }
            else if (cur >= LEAVES) c.set(x, y, z, tag);                   // wood beats leaves
        }
        void leaf(int x, int y, int z, int tag) { if (c.get(x, y, z) == 0) { c.set(x, y, z, tag); count++; } }
        boolean has(int x, int y, int z) { return c.get(x, y, z) != 0; }
        void remove(int x, int y, int z) { if (c.get(x, y, z) != 0) { c.set(x, y, z, 0); count--; } }
        boolean full() { return count > limit; }
    }

    static void build(ShapeType.P p, Voxels out, BooleanSupplier cancelled) {
        int h = Math.max(3, p.i("h"));
        double cr = Math.max(2, p.get("cr"));
        int style = p.i("style");
        double tw = Math.max(1, p.i("tw"));
        int nBranches = Math.max(0, p.i("branches"));
        int twigs = Math.max(0, Math.min(4, p.i("twigs")));
        int shell = Math.max(0, p.i("shell"));
        double lean = p.get("lean");
        int nRoots = p.i("roots");
        double flare = p.get("flare");
        double fluff = p.get("fluff") / 100.0;
        boolean hang = p.b("hang");
        long seed = p.i("seed") * 7919L + 17;
        double mix = p.get("mix") / 100.0;
        Random rnd = new Random(seed);
        Grid g = new Grid();
        if (shell > 0) g.limit = ShapeType.MAX_BLOCKS * 6;

        // ---- trunk: bezier curves ("stems"): one, or a short trunk that splits into 2 / 3 forks
        int split = p.i("split");
        double la = rnd.nextDouble() * Math.PI * 2;
        double baseR = tw / 2.0;
        List<double[]> stems = new ArrayList<>();     // {x0,y0,z0, cx,cy,cz, x1,y1,z1, r0, r1}
        if (split == 0) {
            double tx = Math.cos(la) * lean, tz = Math.sin(la) * lean;
            double mx = -tx * 0.35 + (rnd.nextDouble() - 0.5) * lean, mz = -tz * 0.35 + (rnd.nextDouble() - 0.5) * lean;
            stems.add(new double[]{0, 0, 0, mx, h * 0.5, mz, tx, h, tz, baseR, baseR * (baseR > 2.5 ? 0.82 : 0.75)});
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
        // trunks wider than 5 blocks are built as stout old trees: bark that is not a plain cylinder, thick roots that
        // grip the ground, limbs that leave the trunk in an arc (smaller trees stay block for block as they were)
        boolean thick = baseR > 2.5;
        for (int si = 0; si < stems.size(); si++) {
            double[] st = stems.get(si);
            double len = Math.hypot(st[6] - st[0], Math.hypot(st[7] - st[1], st[8] - st[2]));
            int steps = (int) Math.ceil(len * 4) + 4;
            for (int q = 0; q <= steps; q++) {
                double t = (double) q / steps;
                double[] pt = at(st, t);
                double r = st[9] + (st[10] - st[9]) * t;
                if (si == 0) r += flare * Math.pow(Math.max(0, 1 - pt[1] / h * 2.2), 2);
                if (thick && stems.size() == 1 && t > 0.7) r *= 1 - (t - 0.7) / 0.3 * 0.15;   // narrows where the limbs leave
                if (si == 0 && thick) bark(g, pt[0], pt[1], pt[2], r, baseR, seed);
                else if (si == 0) disc(g, pt[0], pt[1], pt[2], r, LOG);
                else ball(g, pt[0], pt[1], pt[2], r, LOG);
            }
        }
        // tops of the stems that carry leaves (the forks, or the single trunk)
        List<double[]> tops = new ArrayList<>();
        for (int si = stems.size() == 1 ? 0 : 1; si < stems.size(); si++) tops.add(stems.get(si));
        double[] top = at(stems.get(stems.size() - 1), 1);

        double big = Math.max(0, baseR - 2.5);
        if (thick) {
            // ---- roots of a thick trunk: they leave the trunk above the ground as buttresses, get thinner, bend a
            // little to the side and sink into the ground; the big ones fork. Their length follows the trunk width.
            for (int i = 0; i < nRoots; i++) {
                double a = Math.PI * 2 * i / Math.max(1, nRoots) + (rnd.nextDouble() - 0.5) * (nRoots > 1 ? 3.2 / nRoots : 6);
                double r0 = Math.max(1.0, Math.min(6, baseR * 0.42)) * (0.75 + rnd.nextDouble() * 0.5);
                double reach = baseR + flare * 0.5 + r0 * 2.5 * (0.7 + rnd.nextDouble() * 0.7);
                double y0 = Math.min(h * 0.45, r0 * 1.6 + baseR * 0.25) * (0.7 + rnd.nextDouble() * 0.6);
                double bend = (rnd.nextDouble() - 0.5) * 1.0;
                root(g, a, baseR * 0.5, reach, y0, r0, bend);
                if (r0 >= 2.0) {
                    // fork: a thinner arm leaves the root halfway out
                    double ft = 0.4 + rnd.nextDouble() * 0.2, side = rnd.nextBoolean() ? 1 : -1;
                    double fd = baseR * 0.5 + (reach - baseR * 0.5) * ft, fa = a + bend * Math.pow(ft, 1.5);
                    double fy = y0 * Math.pow(1 - ft, 1.7), fr = r0 * (1 - 0.72 * ft) * 0.75;
                    double flen = (reach - fd) * (0.8 + rnd.nextDouble() * 0.5);
                    double ox = Math.cos(fa) * fd, oz = Math.sin(fa) * fd, fdir = fa + side * (0.55 + rnd.nextDouble() * 0.4);
                    int n = (int) Math.ceil(flen * 3) + 2;
                    for (int q = 0; q <= n; q++) {
                        double t = (double) q / n;
                        ballWood(g, ox + Math.cos(fdir) * flen * t, fy * Math.pow(1 - t, 1.5) - 0.2 - t * fr * 0.4,
                                oz + Math.sin(fdir) * flen * t, Math.max(0.5, fr * (1 - 0.7 * t)));
                    }
                }
            }
        } else
        // ---- roots: short arms on the ground that sink in
        for (int i = 0; i < nRoots; i++) {
            double a = Math.PI * 2 * i / Math.max(1, nRoots) + rnd.nextDouble() * 0.8;
            double len = baseR + flare + 1.5 + rnd.nextDouble() * 2.5 + big * 2.2;
            double ry = 1 + rnd.nextDouble() * Math.min(2 + big * 0.9, h * 0.2);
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
            double reach = cr * crX * (0.7 + rnd.nextDouble() * 0.45) + (thick ? baseR * 0.7 : 0);
            double rise = cr * crY * (0.55 + rnd.nextDouble() * 0.6) * (style == 3 ? 0.45 : 1);
            double ex = sx + Math.cos(a) * reach, ez = sz + Math.sin(a) * reach, ey = sy + rise;
            // branch: curves up at the end
            int n = (int) Math.ceil(reach * 3) + 2;
            // thick trunks: the more limbs, the thinner each one
            double limb = thick ? baseR * Math.max(0.3, Math.min(0.55, 1.15 / Math.sqrt(Math.max(1, nBranches)))) : baseR * 0.55;
            for (int s = 0; s <= n; s++) {
                double t = (double) s / n;
                double bx = sx + (ex - sx) * t, bz = sz + (ez - sz) * t, by = sy + (ey - sy) * (t * t * 0.6 + t * 0.4);
                ballWood(g, bx, by, bz, Math.max(0.45, limb * (1 - t * (thick ? 0.7 : 0.6))));
            }
            clusters.add(new double[]{ex, ey + cr * 0.15, ez, cr * (0.75 + rnd.nextDouble() * 0.35)});
            // side branches: leave the branch to one side and carry a smaller cluster
            for (int j = 0; j < twigs; j++) {
                double tt = 0.35 + rnd.nextDouble() * 0.5;
                double tx0 = sx + (ex - sx) * tt, tz0 = sz + (ez - sz) * tt, ty0 = sy + (ey - sy) * (tt * tt * 0.6 + tt * 0.4);
                double ta = a + (j % 2 == 0 ? 1 : -1) * (0.6 + rnd.nextDouble() * 0.8);
                double tr = reach * (0.4 + rnd.nextDouble() * 0.25), tri = rise * (0.25 + rnd.nextDouble() * 0.4);
                double tx1 = tx0 + Math.cos(ta) * tr, tz1 = tz0 + Math.sin(ta) * tr, ty1 = ty0 + tri;
                int tn = (int) Math.ceil(tr * 3) + 2;
                for (int s = 0; s <= tn; s++) {
                    double t = (double) s / tn;
                    ballWood(g, tx0 + (tx1 - tx0) * t, ty0 + (ty1 - ty0) * (t * t * 0.6 + t * 0.4), tz0 + (tz1 - tz0) * t,
                            Math.max(0.45, (thick ? limb * 0.55 : baseR * 0.32) * (1 - t * 0.6)));
                }
                clusters.add(new double[]{tx1, ty1 + cr * 0.1, tz1, cr * (0.5 + rnd.nextDouble() * 0.25)});
            }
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
        int minLeafY = style == 3 ? Math.max(2, (int) (h * 0.4)) : Math.max(2, (int) Math.round(h * (thick ? 0.7 : 0.55)));
        for (double[] c : clusters) {
            if (cancelled.getAsBoolean()) return;
            // every cluster = a few overlapping blobs
            int blobs = 3 + rnd.nextInt(3);
            for (int b = 0; b < blobs; b++) {
                double br = c[3] * (b == 0 ? 1 : 0.55 + rnd.nextDouble() * 0.3);
                double ox = b == 0 ? 0 : (rnd.nextDouble() - 0.5) * c[3] * 1.2;
                double oz = b == 0 ? 0 : (rnd.nextDouble() - 0.5) * c[3] * 1.2;
                double oy = b == 0 ? 0 : (rnd.nextDouble() - 0.35) * c[3] * 0.7;
                if (!blob(g, c[0] + ox, c[1] + oy, c[2] + oz, br * crX, br * crY * 0.8, br * crX, fluff, seed + b * 31L, mix, style == 3, minLeafY, cancelled))
                    return;
                if (g.full()) { out.error = shell > 0 ? "Too many blocks - make the crown smaller" : "Too many blocks - make the crown smaller or set a leaf shell"; return; }
            }
        }
        if (shell > 0) hollow(g, shell, cancelled);
        if (cancelled.getAsBoolean()) return;

        // ---- hanging leaves (or weeping style): strands below the clusters
        if (hang || style == 3) {
            List<long[]> under = new ArrayList<>();
            g.c.each((x, y, z, v) -> { if (v >= LEAVES && !g.has(x, y - 1, z)) under.add(new long[]{x, y, z}); });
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
        if (!(hang || style == 3)) {
            List<int[]> lonely = new ArrayList<>();
            g.c.each((x, y, z, v) -> {
                if (v < LEAVES) return;
                int n = 0;
                if (g.has(x + 1, y, z)) n++; if (g.has(x - 1, y, z)) n++; if (g.has(x, y + 1, z)) n++;
                if (g.has(x, y - 1, z)) n++; if (g.has(x, y, z + 1)) n++; if (g.has(x, y, z - 1)) n++;
                if (n < 2) lonely.add(new int[]{x, y, z});
            });
            for (int[] q : lonely) g.remove(q[0], q[1], q[2]);
        }

        if (g.count > ShapeType.MAX_BLOCKS) { out.error = "Too many blocks - make the tree smaller or the leaf shell thinner"; return; }
        g.c.each((x, y, z, v) -> out.addTagged(x, y, z, v));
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

    /** One root of a thick trunk: a tube from inside the trunk that comes down, thins out and sinks into the ground. */
    private static void root(Grid g, double a, double from, double reach, double y0, double r0, double bend) {
        int n = (int) Math.ceil((reach - from) * 3) + 2;
        for (int q = 0; q <= n; q++) {
            double t = (double) q / n;
            double d = from + (reach - from) * t, ang = a + bend * Math.pow(t, 1.5);
            double r = Math.max(0.5, r0 * (1 - 0.72 * t));
            double y = y0 * Math.pow(1 - t, 1.7) - 0.2 - t * r0 * 0.35;
            ballWood(g, Math.cos(ang) * d, y, Math.sin(ang) * d, r);
        }
    }

    /** Disc of a thick trunk: the outline is uneven (grooves that run up the trunk), so it is not a plain cylinder. */
    private static void bark(Grid g, double cx, double cy, double cz, double r, double baseR, long seed) {
        int y = (int) Math.floor(cy);
        double amp = Math.min(1.6, baseR * 0.16);
        int R = (int) Math.ceil(r + amp) + 1;
        for (int x = (int) Math.floor(cx) - R; x <= (int) Math.floor(cx) + R; x++)
            for (int z = (int) Math.floor(cz) - R; z <= (int) Math.floor(cz) + R; z++) {
                double dx = x + 0.5 - cx, dz = z + 0.5 - cz, d2 = dx * dx + dz * dz;
                if (d2 > (r + amp) * (r + amp)) continue;
                double rr = r;
                if (d2 > (r - amp) * (r - amp)) {
                    // grooves follow the angle around the trunk and change slowly with the height
                    double ang = Math.atan2(dz, dx);
                    rr += amp * noise(Math.cos(ang) * 2.2 + 40, y * 0.09, Math.sin(ang) * 2.2 + 40, seed + 3);
                }
                if (d2 <= rr * rr + 0.15) g.wood(x, y, z, LOG);
            }
        g.wood((int) Math.floor(cx), y, (int) Math.floor(cz), LOG);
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
    private static boolean blob(Grid g, double cx, double cy, double cz, double rx, double ry, double rz, double fluff, long seed, double mix,
                                boolean weeping, int minY, BooleanSupplier cancelled) {
        // big blobs get bigger bumps (up to radius 8 nothing changes)
        double rMax = Math.max(rx, Math.max(ry, rz)), f = rMax <= 8 ? 1 : 8 / rMax;
        int RX = (int) Math.ceil(rx * (1 + fluff)) + 1, RY = (int) Math.ceil(ry * (1 + fluff)) + 1, RZ = (int) Math.ceil(rz * (1 + fluff)) + 1;
        int bx = (int) Math.floor(cx), by = (int) Math.floor(cy), bz = (int) Math.floor(cz);
        for (int x = bx - RX; x <= bx + RX; x++) {
            if (((x - bx) & 7) == 0 && (cancelled.getAsBoolean() || g.full())) return !cancelled.getAsBoolean();
            for (int y = Math.max(minY, by - RY); y <= by + RY; y++) for (int z = bz - RZ; z <= bz + RZ; z++) {
                double dx = (x + 0.5 - cx) / rx, dy = (y + 0.5 - cy) / ry, dz = (z + 0.5 - cz) / rz;
                if (dy < 0) dy *= weeping ? 1.0 : 1.45;          // flatter underside, like real crowns
                double d2 = dx * dx + dy * dy + dz * dz;
                if (d2 > (1 + fluff) * (1 + fluff)) continue;     // outside even the biggest bump
                if (g.has(x, y, z)) continue;                     // already a block (clusters overlap a lot)
                // well inside (below the deepest dent) no noise is needed for the outline
                if (d2 > (1 - fluff) * (1 - fluff)) {
                    double n = noise(x * 0.42 * f, y * 0.42 * f, z * 0.42 * f, seed) * 0.7 + noise(x * 0.9 * f, y * 0.9 * f, z * 0.9 * f, seed + 99) * 0.3;
                    if (Math.sqrt(d2) > 1 + fluff * n) continue;
                }
                int tag = mix > 0 && (noise(x * 0.6, y * 0.6, z * 0.6, seed + 7) * 0.5 + 0.5) < mix ? LEAVES2 : LEAVES;
                g.leaf(x, y, z, tag);
            }
        }
        return true;
    }

    /** Keeps only the outer {@code n} blocks of leaves (depth counted from the open side); wood stays. */
    private static void hollow(Grid g, int n, BooleanSupplier cancelled) {
        int[][] d6 = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        Cells keep = new Cells();
        List<int[]> cur = new ArrayList<>();
        g.c.each((x, y, z, v) -> {
            if (v < LEAVES) return;
            for (int[] d : d6) if (!g.has(x + d[0], y + d[1], z + d[2])) { keep.set(x, y, z, 1); cur.add(new int[]{x, y, z}); break; }
        });
        List<int[]> front = cur;
        for (int depth = 1; depth < n && !front.isEmpty(); depth++) {
            if (cancelled.getAsBoolean()) return;
            List<int[]> next = new ArrayList<>();
            for (int[] c : front) for (int[] d : d6) {
                int x = c[0] + d[0], y = c[1] + d[1], z = c[2] + d[2];
                if (g.c.get(x, y, z) < LEAVES || keep.get(x, y, z) != 0) continue;
                keep.set(x, y, z, 1);
                next.add(new int[]{x, y, z});
            }
            front = next;
        }
        g.c.each((x, y, z, v) -> { if (v >= LEAVES && keep.get(x, y, z) == 0) g.remove(x, y, z); });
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
