package dev.poxshapes;

import dev.poxshapes.shape.Blueprint;
import dev.poxshapes.shape.Shape;
import dev.poxshapes.shape.ShapeRuntime;
import dev.poxshapes.shape.Voxels;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;

import java.util.*;

/**
 * Parts that snap together (corridors, walls, roads ...). Nothing has to be prepared: the end of a part is its outermost
 * layer on one of the four sides. Two ends fit when their blocks lie on one another - the same cross section goes on in
 * the next part. The best place is looked for up, down and sideways.
 */
public final class Snap {
    private Snap() {}

    /** Ends that fit less than this do not snap. */
    private static final double ENOUGH = 0.55;

    /** The outermost layer of a build on one side: {along the side, height} -> block. */
    private static final class End {
        final int[][] cells;
        final Object[] blocks;
        final Map<Long, Object> at = new HashMap<>();
        int u0 = Integer.MAX_VALUE, u1 = Integer.MIN_VALUE, v0 = Integer.MAX_VALUE, v1 = Integer.MIN_VALUE;

        End(List<int[]> c, List<Object> b) {
            cells = c.toArray(new int[0][]);
            blocks = b.toArray();
            for (int i = 0; i < cells.length; i++) {
                at.put(key(cells[i][0], cells[i][1]), blocks[i]);
                u0 = Math.min(u0, cells[i][0]); u1 = Math.max(u1, cells[i][0]);
                v0 = Math.min(v0, cells[i][1]); v1 = Math.max(v1, cells[i][1]);
            }
        }

        static long key(int u, int v) { return ((long) u << 32) | (v & 0xFFFFFFFFL); }
    }

    /** One build: its box and its four ends (0 east, 1 south, 2 west, 3 north). */
    public static final class Part {
        final int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        final End[] ends = new End[4];
        /** Where its origin is. */
        final int ox, oy, oz;

        private Part(Voxels v, Object[] pal, int ox, int oy, int oz) {
            this.ox = ox; this.oy = oy; this.oz = oz;
            for (int i = 0; i < v.size; i++) {
                int x = ox + v.x(i), y = oy + v.y(i), z = oz + v.z(i);
                box[0] = Math.min(box[0], x); box[1] = Math.min(box[1], y); box[2] = Math.min(box[2], z);
                box[3] = Math.max(box[3], x); box[4] = Math.max(box[4], y); box[5] = Math.max(box[5], z);
            }
            List<List<int[]>> c = new ArrayList<>();
            List<List<Object>> b = new ArrayList<>();
            for (int s = 0; s < 4; s++) { c.add(new ArrayList<>()); b.add(new ArrayList<>()); }
            for (int i = 0; i < v.size; i++) {
                int x = ox + v.x(i), y = oy + v.y(i), z = oz + v.z(i), t = v.tag(i) & 0xFFFF;
                Object k = pal != null && t > 0 && t <= pal.length ? pal[t - 1] : "";
                if (k == null) continue;
                if (x == box[3]) { c.get(0).add(new int[]{z, y}); b.get(0).add(k); }
                if (z == box[5]) { c.get(1).add(new int[]{x, y}); b.get(1).add(k); }
                if (x == box[0]) { c.get(2).add(new int[]{z, y}); b.get(2).add(k); }
                if (z == box[2]) { c.get(3).add(new int[]{x, y}); b.get(3).add(k); }
            }
            for (int s = 0; s < 4; s++) if (!c.get(s).isEmpty() && c.get(s).size() <= 4096) ends[s] = new End(c.get(s), b.get(s));
        }

        /** The flat box of an end, on the outside: {x0, y0, z0, x1, y1, z1} in blocks. */
        public double[] frame(int side) {
            End e = ends[side];
            if (e == null) return null;
            double p = side == 0 ? box[3] + 1 : side == 1 ? box[5] + 1 : side == 2 ? box[0] : box[2];
            return (side & 1) == 0 ? new double[]{p - 0.03, e.v0, e.u0, p + 0.03, e.v1 + 1, e.u1 + 1} : new double[]{e.u0, e.v0, p - 0.03, e.u1 + 1, e.v1 + 1, p + 0.03};
        }

        double distance(int side, double x, double y, double z) {
            double[] f = frame(side);
            if (f == null) return 1e9;
            double dx = Math.max(0, Math.max(f[0] - x, x - f[3])), dy = Math.max(0, Math.max(f[1] - y, y - f[4])), dz = Math.max(0, Math.max(f[2] - z, z - f[5]));
            return Math.sqrt(dx * dx + dy * dy * 0.5 + dz * dz);
        }
    }

    /** {@code dx, dy, dz}: how far the part has to be moved; {@code side}: the end of the other build it joins; {@code turn}: turned like this. */
    public record Fit(int dx, int dy, int dz, double score, int side, Part to, String name, int turn) {}

    private record Kept(Voxels v, int x, int y, int z, Part part) {}

    private static final Map<Shape, Kept> KEPT = new WeakHashMap<>();
    private static final Map<String, Part> BLUEPRINTS = new LinkedHashMap<>();

    /** A guide that stands in the world, as it was last while its blocks are worked out. */
    public static Part of(Shape s) {
        ShapeRuntime rt = s.rt;
        Kept k = KEPT.get(s);
        if (rt.vox == null || rt.vox.size == 0 || rt.generating) return k == null ? null : k.part;
        if (k == null || k.v != rt.vox || k.x != rt.ox || k.y != rt.oy || k.z != rt.oz) KEPT.put(s, k = new Kept(rt.vox, rt.ox, rt.oy, rt.oz, new Part(rt.vox, rt.paletteBlocks, rt.ox, rt.oy, rt.oz)));
        return k.part;
    }

    /** A blueprint with its origin at 0, 0, 0. */
    public static Part of(Blueprint b, int turn) {
        String key = b.name + "/" + Blueprint.version(b.name) + "/" + (turn & 3);
        Part p = BLUEPRINTS.get(key);
        if (p != null) return p;
        Voxels v = new Voxels();
        for (int i = 0; i < b.size(); i++) v.addTagged(b.xyz[3 * i], b.xyz[3 * i + 1], b.xyz[3 * i + 2], (b.pal[i] & 0xFFFF) + 1);
        Object[] pal = new Object[b.palette.length];
        for (int i = 0; i < pal.length; i++) {
            BlockState st = dev.poxshapes.render.BlockStates.parse(b.palette[i]);
            Block bl = st == null ? null : st.getBlock();
            pal[i] = st == null || st.isAir() ? null : bl;
        }
        if (BLUEPRINTS.size() > 60) BLUEPRINTS.clear();
        BLUEPRINTS.put(key, p = new Part(v.transformed(turn & 3, false, false), pal, 0, 0, 0));
        return p;
    }

    /** Side {@code s} of {@code to} against the other side of {@code p}: {across, up, score * 1000} or null. */
    private static int[] match(Part to, Part p, int s) {
        End a = to.ends[s], b = p.ends[(s + 2) & 3];
        if (a == null || b == null) return null;
        // what the parts have in common at an offset; only offsets where something lies on one another
        Map<Long, double[]> sum = new HashMap<>();
        if ((long) a.cells.length * b.cells.length > 2_000_000) return null;
        for (int i = 0; i < a.cells.length; i++) for (int j = 0; j < b.cells.length; j++) {
            double w = a.blocks[i].equals(b.blocks[j]) ? 1 : 0.55;
            sum.computeIfAbsent(End.key(a.cells[i][0] - b.cells[j][0], a.cells[i][1] - b.cells[j][1]), k -> new double[1])[0] += w;
        }
        double most = Math.max(a.cells.length, b.cells.length), best = 0;
        int[] r = null;
        for (var e : sum.entrySet()) {
            int du = (int) (e.getKey() >> 32), dv = (int) (long) e.getKey();
            // the same height counts a little: a road goes on where it was
            double q = e.getValue()[0] / most - Math.min(0.12, Math.abs(p.box[1] + dv - to.box[1]) * 0.02);
            if (q > best) { best = q; r = new int[]{du, dv, (int) (q * 1000)}; }
        }
        return best < ENOUGH ? null : r;
    }

    /** Where {@code p} (somewhere) would join the side {@code s} of {@code to}, or null. */
    public static Fit fit(Part to, Part p, int s, String name, int turn) {
        int[] m = match(to, p, s);
        if (m == null) return null;
        int dx, dz;
        if (s == 0) { dx = to.box[3] + 1 - p.box[0]; dz = m[0]; }
        else if (s == 2) { dx = to.box[0] - 1 - p.box[3]; dz = m[0]; }
        else if (s == 1) { dz = to.box[5] + 1 - p.box[2]; dx = m[0]; }
        else { dz = to.box[2] - 1 - p.box[5]; dx = m[0]; }
        return new Fit(dx, m[1], dz, m[2] / 1000.0, s, to, name, turn);
    }

    /** The end next to a point where a blueprint joins, turned if it only fits like that. {@code reach}: blocks around the point */
    public static Fit near(Blueprint b, int turn, double x, double y, double z, double reach) {
        Fit best = null;
        double score = 0;
        for (Shape s : ShapeManager.shapes) {
            if (!ShapeManager.shown(s) || LiveEdit.isLive(s) || !close(s, x, y, z, reach)) continue;
            Part t = of(s);
            if (t == null) continue;
            for (int side = 0; side < 4; side++) {
                double d = t.distance(side, x, y, z);
                if (d > reach || taken(t, side, s)) continue;
                for (int k = 0; k < 4; k++) {
                    Fit f = fit(t, of(b, turn + k), side, s.name, (turn + k) & 3);
                    if (f == null) continue;
                    // the end that is aimed at counts most, then how well it fits, then the turn that was chosen
                    double q = f.score - d / reach * 0.8 - (k == 0 ? 0 : 0.12);
                    if (best == null || q > score) { best = f; score = q; }
                }
            }
        }
        return best;
    }

    private static boolean close(Shape s, double x, double y, double z, double r) {
        ShapeRuntime t = s.rt;
        return t.total > 0 && x > t.minX - r && x < t.maxX + 1 + r && y > t.minY - r && y < t.maxY + 1 + r && z > t.minZ - r && z < t.maxZ + 1 + r;
    }

    /** Is there another part on this side already? */
    private static boolean taken(Part t, int side, Shape own) {
        double[] f = t.frame(side);
        double mx = (f[0] + f[3]) / 2, mz = (f[2] + f[5]) / 2;
        int x = (int) Math.floor(mx + (side == 0 ? 0.5 : side == 2 ? -0.5 : 0)), z = (int) Math.floor(mz + (side == 1 ? 0.5 : side == 3 ? -0.5 : 0));
        for (Shape s : ShapeManager.shapes) {
            if (s == own || !ShapeManager.shown(s) || LiveEdit.isLive(s) || s.rt.total == 0) continue;
            ShapeRuntime r = s.rt;
            if (x < r.minX || x > r.maxX || z < r.minZ || z > r.maxZ || f[1] > r.maxY || f[4] < r.minY) continue;
            Part o = of(s);
            End e = o == null ? null : o.ends[(side + 2) & 3];
            if (e == null) continue;
            boolean touches = side == 0 ? o.box[0] == t.box[3] + 1 : side == 2 ? o.box[3] == t.box[0] - 1 : side == 1 ? o.box[2] == t.box[5] + 1 : o.box[5] == t.box[2] - 1;
            if (touches) return true;
        }
        return false;
    }

    /** While a guide is pulled to x, y, z: the origin at which it joins another one (dx, dy, dz of the fit), or null when none is that close. */
    public static Fit pulled(Shape s, int x, int y, int z, int reach) {
        Part p = of(s);
        if (p == null) return null;
        // the part as it stands now; it is wanted at x, y, z
        int mx = x - p.ox, my = y - p.oy, mz = z - p.oz;
        Fit best = null;
        double far = 1e9;
        for (Shape o : ShapeManager.shapes) {
            if (o == s || !ShapeManager.shown(o) || LiveEdit.isLive(o) || o.rt.total == 0) continue;
            ShapeRuntime r = o.rt;
            if (p.box[0] + mx > r.maxX + 1 + reach || p.box[3] + mx < r.minX - 1 - reach || p.box[2] + mz > r.maxZ + 1 + reach || p.box[5] + mz < r.minZ - 1 - reach
                    || p.box[1] + my > r.maxY + reach || p.box[4] + my < r.minY - reach) continue;
            Part t = of(o);
            if (t == null) continue;
            for (int side = 0; side < 4; side++) {
                Fit f = fit(t, p, side, o.name, 0);
                if (f == null) continue;
                int dx = f.dx - mx, dy = f.dy - my, dz = f.dz - mz;
                double d = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
                if (d > reach || d >= far) continue;
                far = d;
                best = new Fit(p.ox + f.dx, p.oy + f.dy, p.oz + f.dz, f.score, side, t, o.name, 0);
            }
        }
        return best;
    }

    public static void forget() { KEPT.clear(); }
}
