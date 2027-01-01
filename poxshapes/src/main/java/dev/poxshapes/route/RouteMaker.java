package dev.poxshapes.route;

import dev.poxshapes.Generators;
import dev.poxshapes.Palettes;
import dev.poxshapes.shape.Blueprint;
import dev.poxshapes.shape.BlueprintModel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Makes the blocks of a {@link Route}: a soft line through the points, the ground below it, then for every column its
 * distance from the line decides what it becomes. No game calls: the world is asked through {@link Env}.
 *
 * Places that have to be dug out are written down as air (PoxShapes marks a block that stands there red).
 */
public final class RouteMaker {
    /** What the generator wants to know about the world and the blocks. */
    public interface Env {
        /** The ground block at x, z nearest to {@code hint} (looked for up and down), NONE when it is not known. */
        int ground(int x, int z, int hint);
        /** Height of the highest water / lava block above the ground, NONE when it is dry. */
        int water(int x, int z, int ground);
        /** A trunk stands on the ground here. */
        boolean trunk(int x, int z, int ground);
        /** Something stands here that has to go (not air, not a small plant). */
        boolean blocked(int x, int y, int z);
        /** 0 = nothing grows here, 1 = earth, 2 = sand. */
        int soil(int x, int y, int z);
        int color(String state);
        /** The slab / stairs of a block ("slab", "stairs"), null when there are none. */
        String variant(String id, String kind);
        /** A whole block (fences and walls join it). */
        boolean full(String id);
        Blueprint build(String name);
        String turn(String state, int turn);
        /** Keeps what was worked out for the same ground, null = nothing is kept. */
        default Map<Object, Object> memo() { return null; }
    }

    public static final int NONE = Integer.MIN_VALUE;
    public static final String AIR = "minecraft:air";
    /** More columns than this would freeze the game for a moment. */
    private static final int MAX_CELLS = 6_000_000;

    public static final class Result {
        public final Blueprint.Builder blocks = new Blueprint.Builder();
        /** The line for drawing: x, y, z of points about half a block apart. */
        public final List<double[]> line = new ArrayList<>();
        public double length;
        public int placed, dug;
        /** Sample of each clicked point, and first / last sample, design and line of every bridge (a line has every second sample). */
        public int[] at;
        /** The drawn line and what splits off from it. */
        public final List<Line> lines = new ArrayList<>();
        public final List<int[]> bridges = new ArrayList<>();
        /** Blocks up per block at the steepest place of a way. */
        public double steep;
        /** What to tell the player (null: nothing). */
        public String note;

        /** The line with this number, null when it was not made (too short). */
        public Line line(int no) { for (Line l : lines) if (l.no == no) return l; return null; }
    }

    /** One line for drawing and choosing: its number (0 = the drawn one, 1 = the first branch ...), points half a block apart, the sample of each clicked point. */
    public static final class Line {
        public int no;
        public final List<double[]> points = new ArrayList<>();
        public int[] at;
        /** It ends on another line. */
        public boolean joined;

        /** A place on it (index in {@link #points}) as number of the point + share of the way to the next one. */
        public double where(int index) {
            int s = Math.min(index * 2, (points.size() - 1) * 2), k = 0;
            while (k < at.length - 1 && at[k + 1] <= s) k++;
            int a = at[k], b = k + 1 < at.length ? at[k + 1] : (points.size() - 1) * 2;
            return b <= a ? k : k + Math.min(0.999, Math.max(0, (s - a) / (double) (b - a)));
        }

        public int nearest(double x, double z) {
            int o = 0;
            double least = 1e18;
            for (int i = 0; i < points.size(); i++) { double d = Math.pow(points.get(i)[0] - x, 2) + Math.pow(points.get(i)[2] - z, 2); if (d < least) { least = d; o = i; } }
            return o;
        }
    }

    final Route r;
    final Env e;
    final RouteStyles.Kind kind;
    private final Result res = new Result();
    private final Map<Long, String> out = new LinkedHashMap<>();
    private final Map<String, Palettes.Pal> pals = new HashMap<>();

    // the line, one sample every quarter block
    static final double STEP = 0.25;
    int n;
    double[] lx, lz, ly, lw, tx, tz;
    int[] gy, wy;
    /** 1 where the way winds up a slope by itself. */
    private double[] bent;
    /** Height of the way at each sample. */
    double[] h;
    private boolean[] over;
    /** Sample of each clicked point. */
    private int[] at;

    /**
     * One line of the route: the drawn one or a way that splits off. All of them lie behind each other in the same
     * arrays, and every column belongs to the line whose edge it is nearest to: so they grow together where they meet.
     */
    private static final class Leg {
        /** Its number, first and last sample, and the samples that are built (the others lie inside the way it splits off from). */
        int no, a, b, from, to;
        /** The lines it starts and ends on (null = a free end), and the samples there. */
        Leg on, tail;
        int onAt, tailAt;
        /** Another line goes on from its first / last point: a round corner there instead of an end. */
        boolean goesA, goesB;
        /** Sample of each of its points. */
        int[] at;
        List<Route.P> points;
        double len() { return (b - a) * STEP; }
    }

    private final List<Leg> legs = new ArrayList<>();
    /** The maker of the whole route when this one only works out the course of a branch. */
    private RouteMaker root;

    // columns near the line
    private int bx0, bz0, bw, bl;
    private int[] near;

    private RouteMaker(Route r, Env e) {
        this.r = r;
        this.e = e;
        this.kind = r.kind();
    }

    /** @return the blocks, or null when there are too few points */
    public static Result make(Route r, Env e) {
        if (r.points.size() < 2) return null;
        RouteMaker m = new RouteMaker(r, e);
        m.run();
        return m.res;
    }

    // ================================================================== the line
    private Route.P point(int i) {
        int c = r.points.size();
        return r.points.get(r.closed ? Math.floorMod(i, c) : Math.max(0, Math.min(c - 1, i)));
    }

    boolean closed() { return r.closed && r.points.size() >= 3; }

    private void line() {
        int segs = closed() ? r.points.size() : r.points.size() - 1;
        List<List<double[]>> winding = new ArrayList<>();
        double from = away;
        for (int i = 0; i < segs; i++) {
            List<double[]> w = wind(i, from);
            winding.add(w);
            if (w != null && w.size() > 8) {
                double[] a = w.get(w.size() - 7), b = w.get(w.size() - 1);
                from = Math.atan2(b[1] - a[1], b[0] - a[0]);
            } else from = Math.atan2(point(i + 1).z - point(i).z, point(i + 1).x - point(i).x);
        }
        List<double[]> raw = new ArrayList<>();
        for (int i = 0; i < segs; i++) {
            List<double[]> w = winding.get(i);
            Route.P p1 = point(i), p2 = point(i + 1);
            if (Math.hypot(p2.x - p1.x, p2.z - p1.z) < 0.01) continue;
            int first = raw.size();
            if (w == null) {
                // next to a winding piece the curve goes on in its direction
                double[] a = i > 0 ? near(winding.get(i - 1), true) : closed() ? near(winding.get(segs - 1), true) : null;
                double[] b = i < segs - 1 ? near(winding.get(i + 1), false) : closed() ? near(winding.get(0), false) : null;
                raw.addAll(curve(i, a, b));
            } else for (int k = 0; k < w.size() - 1; k++) {
                double t = k / (double) (w.size() - 1), e2 = t * t * (3 - 2 * t);
                raw.add(new double[]{w.get(k)[0], w.get(k)[1], p1.y + (p2.y - p1.y) * t, p1.w + (p2.w - p1.w) * e2, -1, 1});
            }
            raw.get(first)[4] = i;
        }
        Route.P last = point(segs);
        raw.add(new double[]{last.x, last.z, last.y, last.w, closed() ? -1 : r.points.size() - 1, 0});
        r.ways.clear();
        r.ways.putAll(used);
        for (List<double[]> w : winding) if (w != null) { joints(raw); break; }
        resample(raw);
        wander();
        if (kind != RouteStyles.Kind.BRIDGE && kind != RouteStyles.Kind.TUNNEL && kind != RouteStyles.Kind.ROW && r.on("trees")) { if (r.old) trees(); else roundTrees(); }
    }

    private static double[] near(List<double[]> w, boolean end) { return w == null ? null : w.get(end ? Math.max(0, w.size() - 9) : Math.min(w.size() - 1, 8)); }

    /** The curve from point i to the next: x, z, height, width, number of the point (-1 between them), winding. */
    private List<double[]> curve(int i, double[] before, double[] after) {
        double curve = r.get("curve");
        Route.P p0 = point(i - 1), p1 = point(i), p2 = point(i + 1), p3 = point(i + 2);
        double x0 = before == null ? p0.x : before[0], z0 = before == null ? p0.z : before[1], x3 = after == null ? p3.x : after[0], z3 = after == null ? p3.z : after[1];
        List<double[]> raw = new ArrayList<>();
        double d1 = Math.max(1e-6, Math.hypot(p2.x - p1.x, p2.z - p1.z)), d0 = Math.hypot(p1.x - x0, p1.z - z0), d2 = Math.hypot(x3 - p2.x, z3 - p2.z);
        // tangents by distance, so points close together make no loops
        double m1x = (p2.x - x0) / (d0 + d1) * d1, m1z = (p2.z - z0) / (d0 + d1) * d1;
        double m2x = (x3 - p1.x) / (d1 + d2) * d1, m2z = (z3 - p1.z) / (d1 + d2) * d1;
        if (p1.sharp) { m1x = p2.x - p1.x; m1z = p2.z - p1.z; }
        if (p2.sharp) { m2x = p2.x - p1.x; m2z = p2.z - p1.z; }
        int steps = Math.max(2, (int) Math.ceil(d1 * 6));
        for (int s = 0; s < steps; s++) {
            double t = s / (double) steps, t2 = t * t, t3 = t2 * t;
            double a = 2 * t3 - 3 * t2 + 1, b = t3 - 2 * t2 + t, c = -2 * t3 + 3 * t2, d = t3 - t2;
            double sx = a * p1.x + b * m1x + c * p2.x + d * m2x, sz = a * p1.z + b * m1z + c * p2.z + d * m2z;
            double e2 = t * t * (3 - 2 * t);
            raw.add(new double[]{p1.x + (p2.x - p1.x) * t + (sx - p1.x - (p2.x - p1.x) * t) * curve, p1.z + (p2.z - p1.z) * t + (sz - p1.z - (p2.z - p1.z) * t) * curve,
                    p1.y + (p2.y - p1.y) * t, p1.w + (p2.w - p1.w) * e2, s == 0 ? i : -1, 0});
        }
        return raw;
    }

    /** Where a winding piece meets the next one there may be a corner: it becomes a small curve. */
    private void joints(List<double[]> raw) {
        for (int q = 0; q < raw.size(); q++) {
            int p = (int) raw.get(q)[4];
            if (p < 0 || p >= r.points.size() || r.points.get(p).sharp) continue;
            // the pieces before and after within a few blocks
            int a = q, b = q;
            double la = 0, lb = 0;
            while (a > 0 && la < 4) { la += Math.hypot(raw.get(a)[0] - raw.get(a - 1)[0], raw.get(a)[1] - raw.get(a - 1)[1]); a--; }
            while (b < raw.size() - 1 && lb < 4) { lb += Math.hypot(raw.get(b)[0] - raw.get(b + 1)[0], raw.get(b)[1] - raw.get(b + 1)[1]); b++; }
            if (la < 2 || lb < 2 || raw.get(a)[5] == 0 && raw.get(b)[5] == 0) continue;
            double[] A = raw.get(a), B = raw.get(b), M = raw.get(q);
            double turn = Math.abs(Math.atan2(B[1] - M[1], B[0] - M[0]) - Math.atan2(M[1] - A[1], M[0] - A[0]));
            if (turn > Math.PI) turn = 2 * Math.PI - turn;
            if (turn < 0.3) continue;
            for (int k = a + 1; k < b; k++) {
                double t = (k - a) / (double) (b - a), u = 1 - t;
                double x = u * u * A[0] + 2 * u * t * M[0] + t * t * B[0], z = u * u * A[1] + 2 * u * t * M[1] + t * t * B[1];
                raw.get(k)[0] = x; raw.get(k)[1] = z;
            }
        }
    }

    // ------------------------------------------------------------------ winding up a slope
    private boolean way0() { return kind == RouteStyles.Kind.PATH || kind == RouteStyles.Kind.ROAD || kind == RouteStyles.Kind.RAIL; }

    /** Blocks up per block along the way. */
    private double grade() { return 1.0 / Math.max(1, r.get("climb")); }

    /** The piece from point i to the next as a winding way {x, z}, or null when it can run as drawn. */
    private List<double[]> wind(int i, double from) {
        if (!way0()) return null;
        Route.P p = point(i), q = point(i + 1);
        if (p.go == Route.DRAWN || p.go == Route.BRIDGE || p.go == Route.AUTO && !r.on("uphill")) return null;
        double dist = Math.hypot(q.x - p.x, q.z - p.z);
        if (dist < 4 || dist > 700) return null;
        double g = grade();
        if (p.go != Route.WINDING && !steep(curve(i, null, null), p.y, q.y, g)) return null;
        double wide = r.get("width") * Math.max(p.w, q.w) + 2 * r.i("edge") + (kind == RouteStyles.Kind.RAIL && r.i("tracks") == 2 ? 4 : 0);
        String key = whole(p.x) + "," + whole(p.y) + "," + whole(p.z) + " " + whole(q.x) + "," + whole(q.y) + "," + whole(q.z) + " " + Math.round(1 / g) + " " + Math.round(wide * 10)
                + (r.on("over") ? "b" : "") + (Double.isNaN(from) ? "" : Math.round(from * 8));
        String was = r.ways.get(key);
        Map<Object, Object> memo = e.memo();
        if (was == null && memo != null) was = (String) memo.get(key);
        if (was == null) {
            boolean[] gaps = new boolean[1];
            List<double[]> l = Climb.plan(new Climb.Ground() {
                @Override public int height(int x, int z, int hint) { int y = e.ground(x, z, hint); if (y == NONE) gaps[0] = true; return y == NONE ? NONE : Math.max(y, e.water(x, z, y)); }
                @Override public double trouble(int x, int z, int y) {
                    int f = e.ground(x, z, y);
                    if (f == NONE) return 0;
                    double v = e.water(x, z, f) != NONE ? 8 : 0;
                    int k = wide > 5 ? 2 : 1;
                    for (int dx = -k; dx <= k; dx++) for (int dz = -k; dz <= k; dz++) if (e.trunk(x + dx, z + dz, f)) v += 3;
                    if (avoid != null && avoid.contains(column(x, z))) v += 60;       // not along a way that is there already
                    return v;
                }
            }, new double[]{p.x, p.y, p.z}, new double[]{q.x, q.y, q.z}, g * 0.9, wide, r.on("over"), from);      // some reserve: soft curves are shorter
            if (l == null) {
                if (gaps[0]) { res.note = "Too far away to find a way there: go closer"; return null; }      // not loaded: look again next time
                was = "none";
            } else {
                StringBuilder b = new StringBuilder();
                for (double[] v : Climb.resample(l, 1.5)) b.append(b.length() > 0 ? " " : "").append(Math.round(v[0] * 10)).append(',').append(Math.round(v[1] * 10));
                was = b.toString();
            }
            if (memo != null) memo.put(key, was);
        }
        used.put(key, was);
        if (was.equals("none")) return null;
        List<double[]> o = new ArrayList<>();
        for (String v : was.split(" ")) { int c = v.indexOf(','); o.add(new double[]{Integer.parseInt(v.substring(0, c)) / 10.0, Integer.parseInt(v.substring(c + 1)) / 10.0}); }
        o.set(0, new double[]{p.x, p.z});
        o.set(o.size() - 1, new double[]{q.x, q.z});
        return Climb.resample(o, 0.5);
    }

    private static long whole(double v) { return Math.round(v); }

    /** The ways this line has now: kept with it. */
    private final Map<String, String> used = new LinkedHashMap<>();

    /** Would the way be too steep (or be dug in and built up too much) along this line? */
    private boolean steep(List<double[]> l, double y0, double y1, double g) {
        List<double[]> s = Climb.resample(l, 0.5);
        int c = s.size();
        if (Math.abs(y1 - y0) > g * c * 0.5 + 1) return true;
        double[] b = new double[c];
        int hint = (int) Math.round(y0);
        for (int i = 0; i < c; i++) {
            int x = round(s.get(i)[0]), z = round(s.get(i)[1]), y = e.ground(x, z, hint);
            if (y == NONE) y = hint; else y = Math.max(y, e.water(x, z, y));
            b[i] = hint = y;
        }
        for (int w : r.on("over") ? new int[]{24, GAP * 2} : new int[]{0}) {
            double[] f = w > 0 ? shut(b, w) : b, h = ease(f, g * 0.5, true);
            boolean bad = false;
            for (int i = 0; i < c && !bad; i++) bad = Math.abs(h[i] - f[i]) > 3.2;
            if (!bad) return false;
        }
        return true;
    }

    /** Dips narrower than two times {@code w} samples count as filled (a bridge goes over them). */
    private static double[] shut(double[] b, int w) {
        double[] o = slide(slide(b, w, true), w, false);
        // a dip needs two sides: where the line begins or ends low nothing is bridged
        for (int i = 0; i < o.length && o[i] > b[i] + 1e-9; i++) o[i] = b[i];
        for (int i = o.length - 1; i >= 0 && o[i] > b[i] + 1e-9; i--) o[i] = b[i];
        return o;
    }

    private static double[] slide(double[] b, int w, boolean max) {
        int n = b.length;
        double[] o = new double[n];
        int[] q = new int[n];
        int head = 0, tail = 0, next = 0;
        for (int i = 0; i < n; i++) {
            while (next < n && next <= i + w) {
                while (tail > head && (max ? b[q[tail - 1]] <= b[next] : b[q[tail - 1]] >= b[next])) tail--;
                q[tail++] = next++;
            }
            while (q[head] < i - w) head++;
            o[i] = b[q[head]];
        }
        return o;
    }

    /** The heights nearest to {@code b} that never change by more than {@code m} per sample; {@code pin}: the ends stay. */
    private static double[] ease(double[] b, double m, boolean pin) {
        int n = b.length;
        if (pin && n > 1) m = Math.max(m, Math.abs(b[n - 1] - b[0]) / (n - 1) * 1.02);
        double[] a = b.clone(), c = b.clone();
        for (int i = 1; i < n; i++) { a[i] = Math.max(a[i], a[i - 1] - m); c[i] = Math.min(c[i], c[i - 1] + m); }
        for (int i = n - 2; i >= 0; i--) { a[i] = Math.max(a[i], a[i + 1] - m); c[i] = Math.min(c[i], c[i + 1] + m); }
        double[] h = new double[n];
        for (int i = 0; i < n; i++) {
            h[i] = (a[i] + c[i]) / 2;
            if (pin) {
                h[i] = Math.max(b[0] - m * i, Math.min(b[0] + m * i, h[i]));
                h[i] = Math.max(b[n - 1] - m * (n - 1 - i), Math.min(b[n - 1] + m * (n - 1 - i), h[i]));
            }
        }
        return h;
    }

    private void resample(List<double[]> raw) {
        List<double[]> o = new ArrayList<>();
        int pts = r.points.size();
        at = new int[pts];
        double[] prev = raw.get(0);
        o.add(prev.clone());
        double carry = 0;
        for (int i = 1; i < raw.size(); i++) {
            double[] q = raw.get(i);
            double d = Math.hypot(q[0] - prev[0], q[1] - prev[1]);
            double pos = STEP - carry;
            while (pos <= d + 1e-9 && d > 1e-9) {
                double t = pos / d;
                double[] m = new double[6];
                for (int k = 0; k < 6; k++) m[k] = k == 4 ? -1 : prev[k] + (q[k] - prev[k]) * t;
                o.add(m);
                pos += STEP;
            }
            carry = d - (pos - STEP);
            if (q[4] >= 0) at[(int) q[4]] = o.size() - 1;
            prev = q;
        }
        if (carry > STEP / 2) o.add(new double[]{prev[0], prev[1], prev[2], prev[3], -1, prev[5]});
        set(o);
        if (!closed()) at[pts - 1] = n - 1;
    }

    private void set(List<double[]> o) {
        n = o.size();
        lx = new double[n]; lz = new double[n]; ly = new double[n]; lw = new double[n]; bent = new double[n];
        for (int i = 0; i < n; i++) { double[] q = o.get(i); lx[i] = q[0]; lz[i] = q[1]; ly[i] = q[2]; lw[i] = q[3]; bent[i] = q[5]; }
        tangents();
    }

    private void tangents() {
        tx = new double[n]; tz = new double[n];
        for (int i = 0; i < n; i++) {
            int a = i - 3, b = i + 3;
            if (closed()) { a = Math.floorMod(a, n - 1); b = Math.floorMod(b, n - 1); } else { a = Math.max(0, a); b = Math.min(n - 1, b); }
            double dx = lx[b] - lx[a], dz = lz[b] - lz[a], l = Math.hypot(dx, dz);
            if (l < 1e-9) { tx[i] = i > 0 ? tx[i - 1] : 1; tz[i] = i > 0 ? tz[i - 1] : 0; continue; }
            tx[i] = dx / l; tz[i] = dz / l;
        }
    }

    double len() { return (n - 1) * STEP; }

    private double endFade(int i, double blocks) {
        if (closed()) return 1;
        return Math.min(1, Math.min(i, n - 1 - i) * STEP / blocks);
    }

    private void wander() {
        double a = r.get("wander");
        if (a <= 0 || kind == RouteStyles.Kind.BRIDGE || kind == RouteStyles.Kind.RAIL) return;
        double[] nx = lx.clone(), nz = lz.clone();
        double wave = 9 + a * 2.2;
        for (int i = 0; i < n; i++) {
            double s = i * STEP, f = endFade(i, 10);
            double o = Generators.noise(s / wave, 3.7, 0.5, r.seed) * 1.7 + Generators.noise(s / wave * 2.3, 9.1, 0.5, r.seed) * 0.45;
            if (closed()) { double c = Math.min(i, n - 1 - i) * STEP / 10; f = Math.min(1, c); }
            f *= 1 - bent[i];
            nx[i] += -tz[i] * o * a * f;
            nz[i] += tx[i] * o * a * f;
        }
        lx = nx; lz = nz;
        again();
    }

    /** After the line was bent: samples at even distances again. */
    private void again() {
        List<double[]> raw = new ArrayList<>();
        int[] old = at;
        for (int i = 0; i < n; i++) raw.add(new double[]{lx[i], lz[i], ly[i], lw[i], -1, bent[i]});
        for (int k = 0; k < old.length; k++) if (old[k] < raw.size()) raw.get(old[k])[4] = k;
        resample(raw);
    }

    /** Small bows round trunks that stand in the way. */
    private void trees() {
        double half = r.get("width") / 2 + (kind.name().equals("RIVER") ? 1 : 0.4);
        for (int round = 0; round < 2; round++) {
            chain();
            field(half + 3);
            double[] push = new double[n];
            boolean any = false;
            for (int c = 0; c < near.length; c++) {
                int i = near[c];
                if (i < 0) continue;
                int x = bx0 + c % bw, z = bz0 + c / bw;
                double d = lat(i, x, z);
                if (Math.abs(d) > half + 1.2) continue;
                int g = e.ground(x, z, gy[i]);
                if (g == NONE || !e.trunk(x, z, g)) continue;
                double want = half + 1.2 - Math.abs(d);
                double p = d >= 0 ? -want : want;
                // big trunks: the side with more room wins (the first push of a trunk decides)
                for (int k = Math.max(0, i - 48); k < Math.min(n, i + 49); k++) {
                    double f = Math.cos(Math.min(1, Math.abs(k - i) / 48.0) * Math.PI) * 0.5 + 0.5;
                    double v = p * f;
                    if (Math.abs(v) > Math.abs(push[k])) push[k] = v;
                }
                any = true;
            }
            if (!any) return;
            for (int i = 0; i < n; i++) {
                double f = endFade(i, 4);
                double p = Math.max(-half - 5, Math.min(half + 5, push[i])) * f;
                lx[i] += -tz[i] * p;
                lz[i] += tx[i] * p;
            }
            again();
        }
    }

    /** The line gives way to trunks: every trunk that is too close pushes the line away from itself, in a soft bow. */
    private void roundTrees() {
        double want = r.get("width") / 2 * maxW() + (kind == RouteStyles.Kind.RIVER ? 1.9 : 1.3) + (kind == RouteStyles.Kind.ROAD ? r.i("edge") : 0);
        chain();
        if (!field(want + 4)) return;
        List<int[]> trunks = new ArrayList<>();
        for (int c = 0; c < near.length; c++) {
            int i = near[c];
            if (i < 0) continue;
            int x = bx0 + c % bw, z = bz0 + c / bw, g = e.ground(x, z, gy[i]);
            if (g != NONE && Math.abs(g - gy[i]) < 12 && e.trunk(x, z, g)) trunks.add(new int[]{x, z});
        }
        if (trunks.isEmpty()) return;
        for (int round = 0; round < 14; round++) {
            double[] px = new double[n], pz = new double[n];
            boolean any = false;
            for (int[] t : trunks) for (int i = 0; i < n; i++) {
                double dx = lx[i] - t[0], dz = lz[i] - t[1];
                if (Math.abs(dx) >= want || Math.abs(dz) >= want) continue;
                double d = Math.hypot(dx, dz);
                if (d >= want - 0.05) continue;
                if (d < 0.3) { dx = -tz[i]; dz = tx[i]; d = 1; }
                double m = (want - d) * 0.5 / d * endFade(i, 4);
                px[i] += dx * m; pz[i] += dz * m;
                any = true;
            }
            if (!any) break;
            double wide = r.get("width");
            int w = (int) (Math.max(2, wide * 0.9) / STEP);
            double[] sx = lx.clone(), sz = lz.clone();
            for (int i = 0; i < n; i++) {
                double x = 0, z = 0, f = 0;
                for (int k = Math.max(0, i - w); k <= Math.min(n - 1, i + w); k++) { double q = 1 - Math.abs(k - i) / (w + 1.0); x += px[k] * q; z += pz[k] * q; f += q; }
                double l = Math.hypot(x, z) / f, m = l > 0.8 ? 0.8 / l : 1;
                sx[i] += x / f * m * endFade(i, 4) * 1.6;
                sz[i] += z / f * m * endFade(i, 4) * 1.6;
            }
            // no kinks: every round the bow gets a little softer
            int s = (int) (Math.max(0.75, wide * 0.25) / STEP);
            for (int i = 0; i < n; i++) {
                int q = Math.min(s, Math.min(i, n - 1 - i));
                double x = 0, z = 0;
                for (int k = i - q; k <= i + q; k++) { x += sx[k]; z += sz[k]; }
                lx[i] = x / (2 * q + 1); lz[i] = z / (2 * q + 1);
            }
            again();
        }
    }

    // ================================================================== the ground
    /** The ground under the line, followed from point to point (works in caves and under trees). */
    private void chain() {
        gy = new int[n]; wy = new int[n];
        int hint = (int) Math.round(ly[0]), px = Integer.MIN_VALUE, pz = 0, next = 0;
        int[] order = at.clone();
        for (int i = 0; i < n; i++) {
            while (next < order.length && order[next] <= i) { hint = (int) Math.round(r.points.get(next).y); px = Integer.MIN_VALUE; next++; }
            int x = round(lx[i]), z = round(lz[i]);
            if (x == px && z == pz) { gy[i] = gy[i - 1]; wy[i] = wy[i - 1]; continue; }
            px = x; pz = z;
            int g = e.ground(x, z, hint);
            gy[i] = g == NONE ? hint : g;
            wy[i] = g == NONE ? NONE : e.water(x, z, g);
            hint = Math.max(gy[i], wy[i] == NONE ? gy[i] : wy[i]);
        }
    }

    static int round(double v) { return (int) Math.floor(v + 0.5); }

    double lat(int i, double x, double z) { return (x - lx[i]) * -tz[i] + (z - lz[i]) * tx[i]; }
    double along(int i, double x, double z) { return (x - lx[i]) * tx[i] + (z - lz[i]) * tz[i]; }

    /** For every column up to {@code reach} from the line: the nearest sample. */
    private boolean field(double reach) {
        double x0 = 1e9, x1 = -1e9, z0 = 1e9, z1 = -1e9;
        for (int i = 0; i < n; i++) { x0 = Math.min(x0, lx[i]); x1 = Math.max(x1, lx[i]); z0 = Math.min(z0, lz[i]); z1 = Math.max(z1, lz[i]); }
        int R = (int) Math.ceil(reach) + 1;
        bx0 = (int) Math.floor(x0) - R; bz0 = (int) Math.floor(z0) - R;
        bw = (int) Math.ceil(x1) + R - bx0 + 1; bl = (int) Math.ceil(z1) + R - bz0 + 1;
        if ((long) bw * bl > MAX_CELLS) { near = new int[0]; bw = 1; bl = 0; res.note = "Too long for one piece - make two"; return false; }
        near = new int[bw * bl];
        java.util.Arrays.fill(near, -1);
        float[] best = new float[bw * bl];
        double r2 = reach * reach;
        if (legs.size() > 1) { fields(R, r2, best); return true; }
        next = null;
        for (int i = 0; i < n; i++) {
            if ((i & 1) == 1 && i != n - 1) continue;
            int cx = round(lx[i]), cz = round(lz[i]);
            for (int z = cz - R; z <= cz + R; z++) for (int x = cx - R; x <= cx + R; x++) {
                int c = (z - bz0) * bw + x - bx0;
                if (x < bx0 || z < bz0 || x >= bx0 + bw || z >= bz0 + bl) continue;
                double dx = x - lx[i], dz = z - lz[i], d = dx * dx + dz * dz;
                if (d > r2) continue;
                if (near[c] < 0 || d < best[c]) { near[c] = i; best[c] = (float) d; }
            }
        }
        return true;
    }

    /** How far it is to the edge of the second nearest line (only with branches). */
    private float[] next;

    /** The same with branches: the line whose edge is nearest gets the column. */
    private void fields(int R, double r2, float[] best) {
        double width = wide();
        int[] who = new int[near.length];
        next = new float[near.length];
        java.util.Arrays.fill(next, 1e9f);
        for (Leg g : legs) for (int i = g.from; i <= g.to; i++) {
            if ((i - g.from & 1) == 1 && i != g.to) continue;
            int cx = round(lx[i]), cz = round(lz[i]);
            double half = half(i, width);
            // a way that is there already keeps its width; only where they meet the new one opens its edge
            boolean mouth = g.on != null && (i - g.from) * STEP < 3 || g.tail != null && (g.to - i) * STEP < 3;
            for (int z = cz - R; z <= cz + R; z++) for (int x = cx - R; x <= cx + R; x++) {
                int c = (z - bz0) * bw + x - bx0;
                if (x < bx0 || z < bz0 || x >= bx0 + bw || z >= bz0 + bl) continue;
                double dx = x - lx[i], dz = z - lz[i], d = dx * dx + dz * dz;
                if (d > r2) continue;
                // where it splits off it begins with a straight edge
                if (g.on != null && i == g.from && along(i, x, z) < -0.6 || g.tail != null && i == g.to && along(i, x, z) > 0.6) continue;
                float v = (float) (Math.sqrt(d) - half);
                if (near[c] < 0) { near[c] = i; best[c] = v; who[c] = g.no; }
                else if (who[c] == g.no) { if (v < best[c]) { near[c] = i; best[c] = v; } }
                else if (v < best[c] && (mouth || best[c] >= 0)) { next[c] = best[c]; near[c] = i; best[c] = v; who[c] = g.no; }
                else if (v < next[c]) next[c] = v;
            }
        }
        // in the corners between two ways: how much is rounded off
        double k = Math.max(1.5, Math.min(4, 1 + width * 0.5));
        for (int c = 0; c < near.length; c++) {
            double h = near[c] < 0 ? 0 : Math.max(0, k - Math.abs(next[c] - best[c])) / k;
            next[c] = (float) (h * h * k / 4);
        }
    }

    private Leg legAt(int i) {
        for (Leg g : legs) if (i <= g.b) return g;
        return legs.get(legs.size() - 1);
    }

    /** The way along its line; the lines are far apart from each other, so nothing of one reaches into the next. */
    double pos(int i) { Leg g = legAt(i); return (i - g.a) * STEP + g.no * 1000.0; }

    /** One column near the line. */
    private final class Cell {
        int x, z, i;
        /** In a corner between two ways: so much wider. */
        double more;
        /** Distance to the right of the line (negative: left), its amount, the way along the line. */
        double d, ad, s;
        /** Beyond the first or last point. */
        boolean past;
        double dist;
    }

    private interface Visit { void cell(Cell c); }

    private void cells(double reach, Visit v) {
        if (!field(reach)) return;
        Cell c = new Cell();
        for (int q = 0; q < near.length; q++) {
            int i = near[q];
            if (i < 0) continue;
            c.x = bx0 + q % bw; c.z = bz0 + q / bw; c.i = i;
            double a = along(i, c.x, c.z);
            c.d = lat(i, c.x, c.z);
            c.dist = Math.hypot(c.x - lx[i], c.z - lz[i]);
            if (legs.size() > 1) {
                Leg g = legAt(i);
                c.past = !(g.no == 0 && closed()) && (i == g.a && a < -0.5 && g.on == null || i == g.b && a > 0.5 && g.tail == null);
                if (c.past && (i == g.a ? g.goesA : g.goesB)) { c.past = false; c.d = c.dist * (c.d < 0 ? -1 : 1); }
                c.more = next[q];
            } else c.past = !closed() && ((i == 0 && a < -0.5) || (i == n - 1 && a > 0.5));
            if (c.past) c.d = c.dist * (c.d < 0 ? -1 : 1);
            c.ad = Math.abs(c.d);
            c.s = pos(i) + a;
            v.cell(c);
        }
    }

    /** Half the width at a sample; thin lines stay closed on diagonals. */
    double half(int i, double width) {
        double w = width * lw[i] / 2;
        return Math.max(w, 0.5 * (Math.abs(tx[i]) + Math.abs(tz[i])) - 0.001);
    }

    /** Inside a strip: exactly {@code width} columns on a straight line, for even widths one more on the right. */
    static boolean in(double d, double half) { return d > -half + 1e-6 && d <= half + 1e-6; }

    // ------------------------------------------------------------------ height of the way
    private void heights(int mode, double window) {
        h = new double[n];
        for (int i = 0; i < n; i++) h[i] = Math.max(gy[i], wy[i] == NONE ? gy[i] : wy[i]);
        if (mode == 2) {
            for (int i = 0; i < n; i++) h[i] = ly[i];
            smooth(3);
        } else if (mode == 1) {
            smooth(window);
            smooth(window * 0.6);
            limit(1.0);
        }
    }

    private void smooth(double blocks) {
        int w = Math.max(1, (int) Math.round(blocks / STEP));
        double[] sum = new double[n + 1];
        for (int i = 0; i < n; i++) sum[i + 1] = sum[i] + h[i];
        double[] o = new double[n];
        for (int i = 0; i < n; i++) {
            if (closed()) {
                double s = 0; int c = 0;
                for (int k = -w; k <= w; k += Math.max(1, w / 24)) { s += h[Math.floorMod(i + k, n - 1)]; c++; }
                o[i] = s / c;
                continue;
            }
            int q = Math.min(w, Math.min(i, n - 1 - i));     // the ends stay where they are
            o[i] = (sum[i + q + 1] - sum[i - q]) / (2 * q + 1);
        }
        h = o;
    }

    private void limit(double perBlock) {
        double m = perBlock * STEP;
        double[] a = h.clone(), b = h.clone();
        for (int i = 1; i < n; i++) a[i] = Math.max(a[i], a[i - 1] - m);
        for (int i = n - 2; i >= 0; i--) a[i] = Math.max(a[i], a[i + 1] - m);
        for (int i = 1; i < n; i++) b[i] = Math.min(b[i], b[i - 1] + m);
        for (int i = n - 2; i >= 0; i--) b[i] = Math.min(b[i], b[i + 1] + m);
        for (int i = 0; i < n; i++) h[i] = (a[i] + b[i]) / 2;
    }

    /** Samples where the way lies level across (dug into the slope or built up) instead of on the ground of each column. */
    private boolean[] level;

    /** One bridge: its samples, its design. */
    static final class Span { int a, b, design; Bridges paint; }

    final List<Span> spans = new ArrayList<>();

    /** Heights of a way that goes over hills by itself: never steeper than wished, small gaps are bridged. */
    private void mountain(int mode) {
        double g = grade();
        boolean ov = r.on("over");
        double[] b = new double[n], f;
        for (int i = 0; i < n; i++) b[i] = base(i);
        over = new boolean[n];
        f = ov ? shut(b, (int) (12 / STEP)) : b.clone();
        if (ov) wideGaps(b, f, g);
        for (int i = 0; i < n; i++) if (ov && (wy[i] != NONE || f[i] - b[i] >= 4)) over[i] = true;
        for (int p = 0; p < r.points.size(); p++) {
            Route.P q = r.points.get(p);
            if (q.go == Route.BRIDGE && (closed() || p < r.points.size() - 1)) {
                int from = at[p], to = p < r.points.size() - 1 ? at[p + 1] : n - 1;
                for (int i = from; i <= to; i++) { f[i] = b[from] + (b[to] - b[from]) * (i - from) / Math.max(1, to - from); if (i > from + 4 && i < to - 4) over[i] = true; }
            }
        }
        for (int p = 0; p < r.points.size(); p++) {
            int up = r.points.get(p).up;
            if (up == 0) continue;
            double reach = Math.abs(up) / g + 3;
            for (int i = 0; i < n; i++) {
                double d = Math.abs(i - at[p]);
                if (closed()) d = Math.min(d, n - 1 - d);
                if (d * STEP < reach) f[i] += up * (1 - d * STEP / reach);
            }
        }
        h = f;
        if (mode == 1) { smooth(r.get("smooth")); smooth(r.get("smooth") * 0.6); } else smooth(1.5);
        double[] want = h;
        double most = mode == 1 ? 6 : 4;
        // a little steeper is better than a high bank; where even that is not enough the way keeps to the ground
        for (double m = g; ; m *= 1.12) {
            h = ease(want, m * STEP, !closed());
            double off = 0;
            for (int i = 0; i < n; i++) if (!over[i]) off = Math.max(off, Math.abs(h[i] - f[i]));
            if (off <= most) break;
            if (m > g * 1.5) {
                for (int i = 0; i < n; i++) if (!over[i]) h[i] = Math.max(f[i] - most, Math.min(f[i] + most, h[i]));
                smooth(2);
                h = ease(h, Math.max(g * 1.6, 0.4) * STEP, !closed());
                break;
            }
        }
        smooth(1);
        if (ov) {
            // above the water, and up to there with an easy slope
            double[] low = new double[n];
            for (int i = 0; i < n; i++) low[i] = wy[i] == NONE ? -1e9 : wy[i] + 1;
            slopes(low, Math.max(g, 0.34));
            for (int i = 0; i < n; i++) { h[i] = Math.max(h[i], low[i]); if (h[i] - b[i] >= 9) over[i] = true; }
        }
        decks(false);
    }

    /** Wider gaps get a bridge too when the way down and up again would be too steep. */
    private void wideGaps(double[] b, double[] f, double g) {
        double[] wide = shut(b, (int) (GAP / STEP)), down = ease(f, g * STEP, false);
        for (int i = 0; i < n; i++) {
            if (wide[i] - f[i] < 0.5) continue;
            int j = i;
            boolean steep = false, own = false;
            while (j < n && wide[j] - f[j] >= 0.5) { steep |= Math.abs(down[j] - f[j]) > 3; own |= bent[j] > 0.5; j++; }
            if (steep && !own) for (int k = i; k < j; k++) { f[k] = wide[k]; }
            i = j;
        }
    }

    /** Gaps up to two times this many blocks can be bridged. */
    private static final int GAP = 30;

    /** Which parts of the way are dug in or built up so that they lie level. */
    private void levels(int mode, double side) {
        level = new boolean[n];
        if (mode != 0) { java.util.Arrays.fill(level, true); return; }
        if (!uphill()) return;
        boolean[] raw = new boolean[n];
        for (int i = 0; i < n; i++) {
            int y = round(h[i]);
            boolean on = bent[i] > 0.5 || Math.abs(gy[i] - y) >= 2 || Math.abs(gy[i] - gy[Math.max(0, i - 5)]) >= 2 || Math.abs(gy[i] - gy[Math.min(n - 1, i + 5)]) >= 2;
            for (int d = -1; d <= 1 && !on; d += 2) {
                int gr = e.ground(round(lx[i] - tz[i] * d * side), round(lz[i] + tx[i] * d * side), gy[i]);
                on = gr != NONE && Math.abs(gr - y) >= 2;
            }
            raw[i] = on;
        }
        int more = (int) (2 / STEP), gap = (int) (7 / STEP), last = -1;
        for (int i = 0; i < n; i++) if (raw[i]) {
            for (int k = Math.max(0, last >= 0 && i - last < gap ? last : i - more); k <= Math.min(n - 1, i + more); k++) level[k] = true;
            last = i;
        }
    }

    /** The way finds its slope by itself (the whole line, or one piece of it). */
    private boolean uphill() {
        if (r.on("uphill")) return true;
        for (Route.P p : r.points) if (p.go != Route.AUTO && p.go != Route.DRAWN || p.up != 0) return true;
        return false;
    }

    /** Where the way needs a bridge (water, gaps, deep dips), and how high its deck is there. */
    private void bridges(int mode) {
        over = new boolean[n];
        if (!r.on("over")) return;
        for (int i = 0; i < n; i++) if (wy[i] != NONE) over[i] = true;
        int two = (int) (2 / STEP), far = (int) (56 / STEP);
        if (mode == 0) {
            for (int i = 0; i + two < n; i++) {
                if (over[i] || gy[i] - gy[i + two] < 4) continue;
                int j = i + two;
                while (j < n && j - i < far && gy[j] < gy[i] - 1) j++;
                if (j < n && j - i < far) { for (int k = i + 1; k < j; k++) over[k] = true; i = j; }
            }
        } else for (int i = 0; i < n; i++) if (h[i] - gy[i] >= 4) over[i] = true;
        decks(mode == 0);
    }

    /** Puts together what belongs to one bridge and sets the height of its deck. */
    private void decks(boolean ground) {
        int gap = (int) (4 / STEP), more = (int) (1 / STEP);
        for (int i = 0; i < n; i++) if (over[i]) {
            int j = i;
            while (j < n && !(!over[j] && nextOver(j, gap) < 0)) j++;
            Span s = new Span();
            int a = s.a = Math.max(0, i - more), b = s.b = Math.min(n - 1, j - 1 + more);
            double ya = ground ? base(a) : h[a], yb = ground ? base(b) : h[b], l = (b - a) * STEP;
            s.design = design(a, b);
            double rise = Bridges.rise(s.design, l);
            int hw = NONE;
            for (int k = a; k <= b; k++) if (wy[k] != NONE) hw = Math.max(hw, wy[k]);
            if (hw != NONE && !(r.old && s.design == Bridges.SIMPLE)) rise = Math.max(rise, Math.min(hw + 1 + Bridges.room(s.design, l) - (ya + yb) / 2, l * 0.13));
            double[] low = hw == NONE || r.old ? null : above(a, b, more);
            for (int k = a; k <= b; k++) {
                double t = b == a ? 0 : (k - a) / (double) (b - a);
                double y = ya + (yb - ya) * t + rise * 4 * t * (1 - t);
                if (hw != NONE && k > a + more && k < b - more) y = Math.max(y, low == null ? hw + 1 : low[k - a]);
                h[k] = y;
                over[k] = true;
            }
            spans.add(s);
            i = b;
        }
    }

    /** How high the deck has to be to stay above the water: every lake on the way at its own height, with slopes between them. */
    private double[] above(int a, int b, int more) {
        double[] l = new double[b - a + 1];
        for (int k = a; k <= b; k++) l[k - a] = wy[k] == NONE || k <= a + more || k >= b - more ? -1e9 : wy[k] + 1;
        slopes(l, 0.5);
        return l;
    }

    /** From every height down to both sides, so many blocks per block. */
    private static void slopes(double[] l, double g) {
        for (int k = 1; k < l.length; k++) l[k] = Math.max(l[k], l[k - 1] - STEP * g);
        for (int k = l.length - 2; k >= 0; k--) l[k] = Math.max(l[k], l[k + 1] - STEP * g);
    }

    /** The design of a bridge: its own (set at a place near it), else the one of the line. */
    private int design(int a, int b) {
        Route.Own best = null;
        double least = 20 * 20;
        for (Route.Own o : r.bridges) for (int k = a; k <= b; k += 4) {
            double d = Math.pow(lx[k] - o.x(), 2) + Math.pow(lz[k] - o.z(), 2);
            if (d < least) { least = d; best = o; }
        }
        int d = best != null ? best.design() : r.i("bridge");
        if (d != Bridges.AUTO) return d;
        int deep = 0;
        for (int k = a; k <= b; k += 2) deep = Math.max(deep, (int) (h[a] + (h[b] - h[a]) * (k - a) / Math.max(1, b - a)) - gy[k]);
        return Bridges.auto((b - a) * STEP, deep, Bridges.wooden(this));
    }

    private double base(int i) { return Math.max(gy[i], wy[i] == NONE ? gy[i] : wy[i]); }

    private int nextOver(int j, int gap) {
        for (int k = j; k < Math.min(n, j + gap); k++) if (over[k]) return k;
        return -1;
    }

    // ================================================================== blocks
    private static long key(int x, int y, int z) { return BlueprintModel.pack(x, y, z); }

    // packed keys only hold small numbers: everything is kept relative to the first point
    private int ax, ay, az;

    void put(int x, int y, int z, String state) {
        if (state == null || state.equals(AIR)) return;
        out.put(key(x - ax, y - ay, z - az), state);
    }

    void soft(int x, int y, int z, String state) {
        if (state == null || state.equals(AIR)) return;
        out.putIfAbsent(key(x - ax, y - ay, z - az), state);
    }

    String has(int x, int y, int z) { return out.get(key(x - ax, y - ay, z - az)); }

    void drop(int x, int y, int z) { out.remove(key(x - ax, y - ay, z - az)); }

    /** This place has to be free: written down only where something stands. */
    void dig(int x, int y, int z) {
        long k = key(x - ax, y - ay, z - az);
        if (out.containsKey(k)) return;
        if (e.blocked(x, y, z)) out.put(k, AIR);
    }

    double rnd(int x, int y, int z, int salt) { return (Generators.hash(x, y, z, r.seed * 7919L + salt) + 1) / 2; }

    /** The block of a role at a place, null when the role has none (or a gap). */
    private String pick(String role, int x, int y, int z, int y0, int y1) { return pick(role, r.mix(role), x, y, z, y0, y1); }

    /** The same with a mix that is no role of the line. */
    String pick(String role, String mix, int x, int y, int z, int y0, int y1) {
        Palettes.Pal p = pals.computeIfAbsent(role, k -> { Palettes.Pal q = Palettes.get(mix); return q == null ? new Palettes.Pal("") : q; });
        if (p.blocks.isEmpty()) return null;
        int i = Palettes.pick(p, x, y, z, new int[]{bx0, y0, bz0, bx0 + bw, Math.max(y1, y0 + 1), bz0 + bl}, r.seed + role.hashCode());
        String id = p.blocks.get(i);
        if (id.equals("minecraft:water") || id.equals("minecraft:lava")) return id + "[level=0]";
        if (id.endsWith("_leaves")) return id + "[persistent=true]";
        return id;
    }

    String pick(String role, int x, int y, int z) { return pick(role, x, y, z, y, y + 1); }

    static String id(String state) { int b = state.indexOf('['); return b < 0 ? state : state.substring(0, b); }

    static final String[] DIR = {"north", "south", "west", "east"};
    static final int[][] DO = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}};

    static int dir(double dx, double dz) { return Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? 3 : 2) : dz > 0 ? 1 : 0; }

    // ================================================================== run
    private void run() {
        ax = (int) Math.round(r.points.get(0).x); ay = (int) Math.round(r.points.get(0).y); az = (int) Math.round(r.points.get(0).z);
        Map<String, String> had = new HashMap<>(r.ways);
        line();
        chain();
        plan();
        Leg first = new Leg();
        first.b = first.to = n - 1;
        first.at = at;
        first.points = r.points;
        legs.add(first);
        if (!r.branches.isEmpty()) branches(had);
        switch (kind) {
            case PATH, ROAD, RAIL -> way();
            case WALL -> wall();
            case FENCE -> fence();
            case RIVER -> river();
            case BRIDGE -> bridge();
            case TUNNEL -> tunnel();
            case ROW -> row();
        }
        hold();
        join();
        int c = 0;
        for (Map.Entry<Long, String> q : out.entrySet()) {
            long k = q.getKey();
            String st = q.getValue();
            res.blocks.add(BlueprintModel.x(k) + ax, BlueprintModel.y(k) + ay, BlueprintModel.z(k) + az, st, colors.computeIfAbsent(st, e::color));
            if (st.equals(AIR)) res.dug++; else c++;
        }
        res.placed = c;
        for (Leg g : legs) {
            res.length += g.len();
            Line l = new Line();
            l.no = g.no;
            l.joined = g.tail != null;
            List<double[]> to = g.no == 0 ? res.line : l.points;
            for (int i = g.a; i <= g.b; i += 2) to.add(new double[]{lx[i], h != null ? h[i] : gy[i], lz[i]});
            if ((g.b - g.a) % 2 == 1) to.add(new double[]{lx[g.b], h != null ? h[g.b] : gy[g.b], lz[g.b]});
            if (g.no == 0) l.points.addAll(res.line);
            l.at = g.at.clone();
            for (int k = 0; k < l.at.length; k++) l.at[k] -= g.a;
            res.lines.add(l);
        }
        res.at = at;
        for (Span s : spans) { Leg g = legAt(s.a); res.bridges.add(new int[]{s.a - g.a, s.b - g.a, s.design, g.no}); }
        if (way0()) {
            double[] v = h;
            if (r.i("height") == 0 && !uphill()) { v = new double[n]; for (int i = 0; i < n; i++) v[i] = over[i] ? h[i] : gy[i]; }
            for (Leg g : legs) for (int i = g.a + 12; i <= g.b; i++) res.steep = Math.max(res.steep, Math.abs(v[i] - v[i - 12]) / 3);
        }
    }

    /** The course and the heights of this line, before anything is built. */
    private void plan() {
        switch (kind) {
            case PATH, ROAD, RAIL -> planWay();
            case WALL -> { wallTops(); over = new boolean[n]; }
            case FENCE, ROW -> { heights(0, 1); over = new boolean[n]; }
            case RIVER -> planRiver();
            case BRIDGE -> planBridge();
            case TUNNEL -> {
                over = new boolean[n];
                h = new double[n];
                for (int i = 0; i < n; i++) h[i] = ly[i];
                smooth(3);
                limit(1);
            }
        }
    }

    // ================================================================== ways that split off
    /** Width of what is built along the line. */
    private double wide() {
        return switch (kind) {
            case RAIL -> r.get("width") + (r.i("tracks") == 2 ? 4 : 0);
            case ROW -> 0.5;
            default -> r.get("width");
        };
    }

    /** Height of the finished way at a sample. */
    private double surface(int i) {
        return switch (kind) {
            case PATH, ROAD, RAIL -> over[i] || level[i] ? h[i] : base(i);
            case RIVER, BRIDGE, TUNNEL -> h[i];
            default -> gy[i];
        };
    }

    private static double cent(double v) { return Math.round(v * 100) / 100.0; }

    private static long column(int x, int z) { return ((long) x << 32) ^ (z & 0xFFFFFFFFL); }

    /** The sample of a place on a line: number of the point + share of the way to the next. */
    private int place(Leg g, double where) {
        boolean ring = g.no == 0 && closed();
        int pts = g.at.length;
        double q = Math.max(0, Math.min(ring ? pts : pts - 1, Math.round(where * 1000) / 1000.0));
        int k = Math.min(pts - 1, (int) q), s = g.at[k], t = k + 1 < pts ? g.at[k + 1] : ring ? g.b : s;
        return s + (int) Math.round((t - s) * (q - k));
    }

    /** The sample of a line nearest to a place; {@code j}: where the search starts, -1 = everywhere. */
    private int nearest(Leg g, int j, double x, double z) {
        int a = j < 0 ? g.a : Math.max(g.a, j - 16), b = j < 0 ? g.b : Math.min(g.b, j + 16), o = Math.max(a, j);
        double least = 1e18;
        for (int i = a; i <= b; i++) { double d = Math.pow(lx[i] - x, 2) + Math.pow(lz[i] - z, 2); if (d < least) { least = d; o = i; } }
        return o;
    }

    /** Close to the free end of a line: that end is meant. */
    private int end(Leg g, int j, double near) {
        if (g.no == 0 && closed()) return j;
        near = Math.min(near, g.len() / 4);
        if (g.on == null && (j - g.a) * STEP <= near) { g.goesA = true; return g.a; }
        if (g.tail == null && (g.b - j) * STEP <= near) { g.goesB = true; return g.b; }
        return j;
    }

    private void branches(Map<String, String> had) {
        double width = wide();
        for (int k = 0; k < r.branches.size(); k++) {
            Route.Branch b = r.branches.get(k);
            Leg on = null;
            for (Leg g : legs) if (g.no == b.on) on = g;
            if (on == null || b.points.size() < 2) continue;
            Leg g = new Leg();
            g.no = k + 1;
            g.on = on;
            g.onAt = place(on, b.at);
            g.onAt = end(on, g.onAt, half(g.onAt, width));
            Route.P first = b.points.get(0);
            first.x = cent(lx[g.onAt]); first.y = cent(surface(g.onAt)); first.z = cent(lz[g.onAt]);
            Route q = r.part();
            q.closed = false;
            q.ways.clear();
            q.ways.putAll(had);
            // two tracks: one of them splits off
            double thin = kind == RouteStyles.Kind.RAIL && r.i("tracks") == 2 ? r.get("width") / width : 1;
            for (Route.P p : b.points) { Route.P c = p.copy(); c.w *= thin; q.points.add(c); }
            Route.P last = q.points.get(q.points.size() - 1);
            if (q.points.size() == 2 && Math.hypot(last.x - first.x, last.z - first.z) < 1) continue;
            // does it end on another line?
            double away = 1e9;
            for (Leg o : legs) {
                int j = nearest(o, -1, last.x, last.z);
                double d = Math.hypot(lx[j] - last.x, lz[j] - last.z), half = half(j, width);
                if (d > half + 1.3 || d - half > away || Math.abs(surface(j) - last.y) > 5 || Math.hypot(lx[j] - first.x, lz[j] - first.z) < 2 * half + 3) continue;
                away = d - half;
                g.tail = o;
                g.tailAt = j;
            }
            if (g.tail != null) g.tailAt = end(g.tail, g.tailAt, 2 * half(g.tailAt, width) + 3);
            if (g.tail != null) { last.x = cent(lx[g.tailAt]); last.y = cent(surface(g.tailAt)); last.z = cent(lz[g.tailAt]); }
            RouteMaker m = new RouteMaker(q, e);
            m.root = this;
            if (m.way0()) m.avoid = beside(g, first, last, width * last.w / 2 + r.i("edge") + 4);
            // up a slope it leaves the way at a right angle, on the side it wants to go to
            Route.P to = q.points.get(1);
            double side = lat(g.onAt, to.x, to.z) < 0 ? -1 : 1;
            m.away = Math.atan2(tx[g.onAt] * side, -tz[g.onAt] * side);
            m.line();
            m.chain();
            if (!m.pins(g)) continue;
            m.plan();
            m.settle(g);
            used.putAll(m.used);
            if (m.res.note != null) res.note = m.res.note;
            append(m, g);
        }
        r.ways.clear();
        r.ways.putAll(used);
    }

    /** Direction in which a branch leaves the line (only looked at where it finds its way up a slope). */
    private double away = Double.NaN;
    /** Columns along the ways that are there already: a way up a slope keeps away from them. */
    private java.util.Set<Long> avoid;

    private java.util.Set<Long> beside(Leg g, Route.P first, Route.P last, double more) {
        java.util.Set<Long> s = new java.util.HashSet<>();
        double width = wide();
        for (Leg o : legs) for (int i = o.a; i <= o.b; i += 3) {
            double half = half(i, width) + more, free = half + 6;
            if (Math.hypot(lx[i] - first.x, lz[i] - first.z) < free || g.tail != null && Math.hypot(lx[i] - last.x, lz[i] - last.z) < free) continue;
            int R = (int) Math.ceil(half), cx = round(lx[i]), cz = round(lz[i]);
            for (int dx = -R; dx <= R; dx++) for (int dz = -R; dz <= R; dz++) if (dx * dx + dz * dz <= half * half) s.add(column(cx + dx, cz + dz));
        }
        return s;
    }

    /** Samples of this branch that lie inside a way it joins: the sample there (-1: outside). How many at the start and at the end, and how many of them are not built. */
    private int[] pin;
    private int in0, in1, hide0, hide1;

    /** @return false when nothing of the branch is left outside */
    private boolean pins(Leg g) {
        pin = new int[n];
        java.util.Arrays.fill(pin, -1);
        in0 = inside(0, 1, g.on, g.onAt);
        if (g.tail != null) in1 = inside(n - 1, -1, g.tail, g.tailAt);
        if (in0 + in1 >= n || hide0 + hide1 >= n - 1) return false;
        if (way0()) for (int i = 0; i < n; i++) if (pin[i] >= 0) { gy[i] = round(root.surface(pin[i])); wy[i] = NONE; }
        return true;
    }

    private int inside(int i, int d, Leg g, int j) {
        int c = 0;
        double width = root.wide();
        for (; i >= 0 && i < n && pin[i] < 0; i += d, c++) {
            j = root.nearest(g, j, lx[i], lz[i]);
            double o = Math.hypot(lx[i] - root.lx[j], lz[i] - root.lz[j]), half = root.half(j, width);
            if (o > half && c > 0) break;
            pin[i] = j;
            if (o <= half - 1) { if (d > 0) hide0 = c + 1; else hide1 = c + 1; }
        }
        return c;
    }

    /** The branch starts (and ends) as high as the way it joins. */
    private void settle(Leg g) {
        if (kind == RouteStyles.Kind.WALL) { for (int i = 0; i < n; i++) if (pin[i] >= 0) wallTop[i] = root.wallTop[pin[i]]; return; }
        if (!way0() && kind != RouteStyles.Kind.BRIDGE && kind != RouteStyles.Kind.TUNNEL) return;
        for (int end = 0; end < 2; end++) {
            int c = end == 0 ? in0 : in1, e0 = end == 0 ? in0 - 1 : n - in1, d = end == 0 ? 1 : -1;
            if (c == 0) continue;
            double off = root.surface(pin[e0]) - h[e0], run = Math.abs(off) / 0.3 + 1;
            for (int k = 1; k * STEP < run; k++) {
                int i = e0 + d * k;
                if (i < 0 || i >= n || pin[i] >= 0) break;
                h[i] += off * (1 - k * STEP / run);
            }
        }
        for (int i = 0; i < n; i++) if (pin[i] >= 0) h[i] = root.surface(pin[i]);
        if (!way0()) { for (Span s : spans) { s.a = hide0; s.b = n - 1 - hide1; } return; }
        for (int i = 0; i < n; i++) if (pin[i] >= 0) { over[i] = root.over[pin[i]]; level[i] |= root.level[pin[i]]; }
        // dug in or built up there: it stays level until it is back on the ground
        for (int end = 0; end < 2; end++) {
            int c = end == 0 ? in0 : in1, d = end == 0 ? 1 : -1;
            if (c == 0 || !root.level[pin[end == 0 ? in0 - 1 : n - in1]]) continue;
            for (int k = 0; k < 60; k++) {
                int i = (end == 0 ? in0 : n - 1 - in1) + d * k;
                if (i < 0 || i >= n || level[i] || k > 6 && Math.abs(h[i] - gy[i]) < 0.6) break;
                level[i] = true;
            }
        }
        // bridges begin outside the way; where it leaves another bridge its own deck begins there
        spans.removeIf(s -> s.b < in0 || s.a > n - 1 - in1);
        for (Span s : spans) { s.a = Math.max(s.a, in0); s.b = Math.min(s.b, n - 1 - in1); }
        for (int end = 0; end < 2; end++) {
            int c = end == 0 ? in0 : in1;
            if (c == 0) continue;
            int out = end == 0 ? in0 - 1 : n - in1, j = pin[out], a = end == 0 ? hide0 : n - in1, b = end == 0 ? in0 : n - 1 - hide1;
            if (!root.over[j]) continue;
            Span s = null;
            for (Span o : spans) if (end == 0 ? o.a <= in0 + 8 : o.b >= n - 1 - in1 - 8) s = o;
            if (s == null) {
                s = new Span();
                s.a = a; s.b = b;
                s.design = Bridges.SIMPLE;
                for (Span o : root.spans) if (j >= o.a && j <= o.b) s.design = o.design;
                spans.add(s);
            } else if (end == 0) s.a = a; else s.b = b;
            for (int i = s.a; i <= s.b; i++) over[i] = true;
        }
    }

    private static double[] both(double[] a, double[] b) { double[] c = java.util.Arrays.copyOf(a, a.length + b.length); System.arraycopy(b, 0, c, a.length, b.length); return c; }
    private static int[] both(int[] a, int[] b) { int[] c = java.util.Arrays.copyOf(a, a.length + b.length); System.arraycopy(b, 0, c, a.length, b.length); return c; }
    private static boolean[] both(boolean[] a, boolean[] b) { boolean[] c = java.util.Arrays.copyOf(a, a.length + b.length); System.arraycopy(b, 0, c, a.length, b.length); return c; }

    /** Puts a finished branch behind the lines that are there. */
    private void append(RouteMaker m, Leg g) {
        g.a = n;
        g.b = n + m.n - 1;
        g.from = g.a + m.hide0;
        g.to = g.b - m.hide1;
        g.at = m.at;
        for (int i = 0; i < g.at.length; i++) g.at[i] += n;
        g.points = m.r.points;
        for (Span s : m.spans) { s.a += n; s.b += n; spans.add(s); }
        lx = both(lx, m.lx); lz = both(lz, m.lz); ly = both(ly, m.ly); lw = both(lw, m.lw); tx = both(tx, m.tx); tz = both(tz, m.tz);
        gy = both(gy, m.gy); wy = both(wy, m.wy); bent = both(bent, m.bent); h = both(h, m.h); over = both(over, m.over);
        if (level != null) level = both(level, m.level);
        if (wallTop != null) wallTop = both(wallTop, m.wallTop);
        n += m.n;
        legs.add(g);
    }

    private final Map<String, Integer> colors = new HashMap<>();

    // ================================================================== paths, roads and the bed of a railway
    private void planWay() {
        int mode = r.i("height");
        if (kind == RouteStyles.Kind.RAIL && mode == 0) mode = 1;
        if (mode != 2 && uphill()) mountain(mode);
        else { heights(mode, r.get("smooth")); bridges(mode); }
        levels(mode, wide() / 2 + r.i("edge"));
        if (kind == RouteStyles.Kind.RAIL) limit(0.34);
    }

    private void way() {
        int mode = r.i("height");
        boolean rail = kind == RouteStyles.Kind.RAIL;
        if (rail && mode == 0) mode = 1;
        final int fm = mode;
        double width = wide();
        int edge = r.i("edge");
        double vary = kind == RouteStyles.Kind.PATH ? r.get("vary") : 0, rough = rail ? 0 : r.get("rough");
        int up = rail ? 0 : r.i("edgeUp"), clear = r.i("clear"), line = kind == RouteStyles.Kind.ROAD ? r.i("line") : 0, carry = r.i("carry");
        double edgeCover = rail ? 1 : r.get("edgeCover"), cover = rail ? 1 : r.get("cover");
        boolean ruts = !rail && r.on("ruts"), shoulder = mode > 0 && r.on("shoulder"), guard = r.on("guard") && (edge > 0 || width >= 3), late = carry != 2 || guard;
        double deco = r.get("deco");
        int decoW = r.i("decoW");
        double reach = width * 1.8 / 2 * maxW() + edge + Math.max(decoW, shoulder || late ? 6 : 0) + 3;
        Map<Long, Integer> tops = new HashMap<>();     // the way's own columns: height of the surface
        for (Span s : spans) if (s.design != Bridges.SIMPLE) s.paint = new Bridges(this, s, width, clear);
        List<double[]> beside = new ArrayList<>();
        cells(reach, c -> {
            boolean lv = level[c.i];
            double calm = lv && fm == 0 ? 0.3 : 1;      // no ragged edge where the way is dug into a slope
            double hw = half(c.i, width);
            if (vary > 0) hw *= 1 + calm * vary * 0.8 * Generators.noise(c.s / 9, 1.3, c.d > 0 ? 40 : 0, r.seed);
            if (rough > 0) hw += calm * rough * (0.9 * Generators.noise(c.x * 0.45, 5.5, c.z * 0.45, r.seed) + 0.8 * (rnd(c.x, 1, c.z, 3) - 0.6));
            hw = Math.max(hw, 0.5 * (Math.abs(tx[c.i]) + Math.abs(tz[c.i])) - 0.001) + c.more;
            int g = e.ground(c.x, c.z, gy[c.i]);
            if (over[c.i]) {
                Bridges br = bridgeAt(c.i);
                if (br == null) deck(c, half(c.i, width) + c.more, clear, tops); else if (!c.past) br.add(c.x, c.z, c.i, c.d, c.ad, c.s, half(c.i, width) + c.more);
                return;
            }
            if (g == NONE) g = gy[c.i];
            int y = lv ? round(h[c.i]) : g;
            if (!lv && Math.abs(g - gy[c.i]) > 4) return;       // a cliff beside the way
            boolean way = in(c.d, hw), rim = !way && edge > 0 && c.ad <= hw + edge && !(c.past && c.ad > hw + 1);
            if (way || rim) {
                boolean outer = c.ad > hw + edge - 1.001 && !c.past;
                int side = c.d < 0 ? -1 : 1;
                // below: filled up, with a wall or posts towards the valley where the slope is steep
                boolean steep = lv && late && y > g && carry != 2 && !soft(c.i, side, half(c.i, width) + edge);
                if (y > g + 1 || steep && outer && y > g) {
                    if (steep && carry == 1) {
                        boolean post = outer && Math.floorMod((int) Math.floor(c.s), 4) == 0;
                        for (int q = y - 1; q > g && q > y - 40; q--) if (post) put(c.x, q, c.z, pillar());
                        if (!post && Math.floorMod((int) Math.floor(c.s), 4) == 0 && y - 1 > g) put(c.x, y - 1, c.z, beam(c.i));
                    } else for (int q = y - 1; q > g && q > y - 40; q--)
                        put(c.x, q, c.z, steep && outer ? support(c.x, q, c.z, g, y) : or(pick("fill", c.x, q, c.z), "minecraft:dirt"));
                }
                int free = lv && g > y + clear && g - y <= 10 && late ? g : y + clear;      // no roof of earth above a way dug into the slope
                for (int q = y + 1; q <= free; q++) dig(c.x, q, c.z);
                if (guard && lv && outer && drop(c, side, y) >= 4) {
                    put(c.x, y + 1, c.z, pick("rail", c.x, y + 1, c.z));
                    put(c.x, y, c.z, steep && carry == 0 ? support(c.x, y, c.z, g, y) : or(rim ? pick("edge", c.x, y, c.z) : pick("main", c.x, y, c.z), "minecraft:dirt"));
                    if (way) tops.put(key(c.x - ax, 0, c.z - az), y);
                    return;
                }
                if (way) {
                    tops.put(key(c.x - ax, 0, c.z - az), y);
                    boolean shown = cover >= 1 || patch(c.x, c.z, cover);
                    String role = line > 0 && c.ad < 0.51 && !c.past && (line == 1 || Math.floorMod((int) Math.floor(c.s / 3), 2) == 0) ? "line" : "main";
                    if (ruts && hw >= 1.4) {
                        double lane = Math.abs(c.ad - hw * 0.58);
                        if (lane > 0.62) shown = rnd(c.x, 2, c.z, 5) < 0.22;
                    }
                    if (shown || y != g) put(c.x, y, c.z, pick(role, c.x, y, c.z));
                    return;
                }
                boolean shown = edgeCover >= 1 || patch(c.x + 500, c.z, edgeCover);
                if (y > g) put(c.x, y, c.z, up == 0 && shown ? pick("edge", c.x, y, c.z) : or(pick("fill", c.x, y, c.z), "minecraft:dirt"));
                if (shown) {
                    String ed = pick("edge", c.x, y, c.z);
                    if (up == 0) put(c.x, y, c.z, ed);
                    else if (ed != null) {
                        String slab = up == 1 ? e.variant(id(ed), "slab") : null;
                        put(c.x, y + 1, c.z, slab != null ? slab + "[type=bottom]" : ed);
                    }
                }
            } else {
                double t = c.ad - hw - edge;
                if ((shoulder || lv && fm == 0 && r.on("shoulder")) && !c.past && y > g && t <= 6 && t > 0 && (carry == 2 && fm > 0 || soft(c.i, c.d < 0 ? -1 : 1, half(c.i, width) + edge))) {
                    int top = y - (int) Math.ceil(t);
                    if (top > g) {
                        for (int q = g + 1; q < top; q++) soft(c.x, q, c.z, "minecraft:dirt");
                        soft(c.x, top, c.z, "minecraft:grass_block");
                        return;
                    }
                }
                if (t > 0 && t <= decoW && deco > 0) beside.add(new double[]{c.x, c.z, t, g});
            }
        });
        for (Span s : spans) if (s.paint != null) s.paint.build(tops);
        if (kind != RouteStyles.Kind.RAIL) steps(tops);
        for (double[] b : beside) {
            int x = (int) b[0], z = (int) b[1];
            if (rnd(x, 7, z, 11) < deco * (1.1 - 0.7 * b[2] / decoW)) plant(x, (int) b[3], z, "plants");
        }
        if (rail) rails();
        lamps(width / 2 + edge, tops);
    }

    private Bridges bridgeAt(int i) {
        for (Span s : spans) if (i >= s.a && i <= s.b) return s.paint;
        return null;
    }

    /** A column of the way (height does not matter). */
    static long flat(RouteMaker m, int x, int z) { return key(x - m.ax, 0, z - m.az); }

    /** 0 = not looked at, 1 = the slope of earth beside the way ends within a few blocks, 2 = it would never end. */
    private byte[][] banks;

    /** Can earth slope down from the way to the ground on this side? */
    private boolean soft(int i, int side, double half) {
        if (banks == null) banks = new byte[2][n];
        byte[] b = banks[side < 0 ? 0 : 1];
        if (b[i] == 0) {
            int y = round(h[i]);
            b[i] = 2;
            for (int k = 1; k <= 5; k++) {
                int x = round(lx[i] - tz[i] * side * (half + k)), z = round(lz[i] + tx[i] * side * (half + k)), g = e.ground(x, z, gy[i]);
                if (g != NONE && g >= y - k - 1) { b[i] = 1; break; }
            }
        }
        return b[i] == 1;
    }

    /** How far it goes down right beside the way. */
    private int drop(Cell c, int side, int y) {
        int deep = 0;
        for (int k = 1; k <= 3; k++) {
            int x = round(c.x - tz[c.i] * side * k), z = round(c.z + tx[c.i] * side * k), g = e.ground(x, z, y);
            if (g != NONE) deep = Math.max(deep, y - g - (k - 1));
        }
        return deep;
    }

    /** The wall that holds the way on a steep slope: the style's, else stone that goes with it. */
    private String support(int x, int y, int z, int y0, int y1) {
        if (r.mix("wall") != null) return pick("wall", x, y, z, y0, y1);
        if (wallMix == null) {
            wallMix = "";
            Palettes.Pal p = r.mix("rail") == null ? null : Palettes.get(r.mix("rail"));
            if (p != null) for (String b : p.blocks) if (b.endsWith("_wall") && e.variant(b, "full") != null) { wallMix = RouteStyles.mix(e.variant(b, "full")); break; }
            if (wallMix.isEmpty()) wallMix = RouteStyles.mix("cobblestone 6, stone 3, andesite 3, mossy_cobblestone 2");
        }
        return pick("=wall", wallMix, x, y, z, y0, y1);
    }

    private String wallMix;

    /** Upright post of the way's wood. */
    private String pillar() { return Bridges.log(this, "y"); }
    private String beam(int i) { return Bridges.log(this, Math.abs(tx[i]) > Math.abs(tz[i]) ? "z" : "x"); }

    private double maxW() { double m = 1; for (Route.P p : r.points) m = Math.max(m, p.w); for (Route.Branch b : r.branches) for (Route.P p : b.points) m = Math.max(m, p.w); return m; }

    static String or(String a, String b) { return a == null ? b : a; }

    /** Closed surface below 100 %: gaps in groups, so stones look laid and not strewn. */
    private boolean patch(int x, int z, double cover) {
        double v = 0.5 + 0.5 * Math.max(-1, Math.min(1, 1.5 * Generators.noise(x * 0.62, 8.8, z * 0.62, r.seed + 5)));
        v = v * 0.7 + rnd(x, 3, z, 17) * 0.3;
        // spread the middle values so that the share fits about
        double u = Math.max(0, Math.min(1, (v - 0.5) * 1.55 + 0.5));
        return u < cover;
    }

    /** Slabs or stairs where the way climbs one block. */
    private void steps(Map<Long, Integer> tops) {
        int how = r.i("steps");
        if (how == 0) return;
        for (Map.Entry<Long, Integer> t : tops.entrySet()) {
            int x = BlueprintModel.x(t.getKey()) + ax, z = BlueprintModel.z(t.getKey()) + az, y = t.getValue();
            if (has(x, y + 1, z) != null && !AIR.equals(has(x, y + 1, z))) continue;
            int up = -1, sides = 0;
            for (int d = 0; d < 4; d++) {
                Integer o = tops.get(key(x + DO[d][0] - ax, 0, z + DO[d][1] - az));
                if (o == null) continue;
                if (o == y + 1) { up = d; sides++; } else if (o > y + 1) { up = -2; break; }
            }
            if (up < 0 || sides > 2) continue;
            String top = has(x + DO[up][0], y + 1, z + DO[up][1]);
            if (top == null || top.equals(AIR)) top = has(x, y, z);
            if (top == null || top.equals(AIR)) top = pick("main", x, y, z);
            if (top == null) continue;
            String v = stepBlock(id(top), how == 1 ? "slab" : "stairs");
            if (v == null) continue;
            String st = how == 1 ? v + "[type=bottom]" : v + "[facing=" + DIR[up] + ",half=bottom]";
            out.put(key(x - ax, y + 1 - ay, z - az), st);
            // earth paths turn back into dirt below a block
            String below = has(x, y, z);
            if (below != null && id(below).equals("minecraft:dirt_path")) out.put(key(x - ax, y - ay, z - az), "minecraft:coarse_dirt");
        }
    }

    /** The slab / stairs of a surface block; loose blocks take those of the bridge deck. */
    private String stepBlock(String id, String kind) {
        String v = e.variant(id, kind);
        if (v != null) return v;
        for (String role : new String[]{"main", "deck"}) {
            Palettes.Pal p = Palettes.get(r.mix(role));
            if (p == null) continue;
            for (String b : p.blocks) { v = e.variant(b, kind); if (v != null) return v; }
        }
        return null;
    }

    /** A piece of the way that crosses water or a gap. */
    private void deck(Cell c, double hw, int clear, Map<Long, Integer> tops) {
        int y = round(h[c.i]);
        if (c.past) return;
        boolean inside = in(c.d, hw), side = !inside && c.ad <= hw + 1;
        if (!inside && !side) return;
        put(c.x, y, c.z, pick("deck", c.x, y, c.z));
        for (int q = y + 1; q <= y + Math.max(2, clear); q++) dig(c.x, q, c.z);
        if (inside) { tops.put(key(c.x - ax, 0, c.z - az), y); return; }
        put(c.x, y + 1, c.z, pick("rail", c.x, y, c.z));
        // posts down to the bed
        if (Math.floorMod((int) Math.floor(c.s), 5) == 0) {
            int g = e.ground(c.x, c.z, y);
            if (g != NONE && y - g <= 24) for (int q = y - 1; q > g; q--) soft(c.x, q, c.z, pick("rail", c.x, q, c.z));
        }
    }

    // ------------------------------------------------------------------ plants and lamps
    private static final java.util.Set<String> TALL = java.util.Set.of("tall_grass", "large_fern", "sunflower", "lilac", "rose_bush", "peony");
    private static final java.util.Set<String> EARTH = java.util.Set.of("short_grass", "fern", "dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip",
            "orange_tulip", "white_tulip", "pink_tulip", "oxeye_daisy", "cornflower", "lily_of_the_valley", "sweet_berry_bush", "azalea", "flowering_azalea", "pink_petals",
            "wither_rose", "crimson_roots", "warped_roots", "crimson_fungus", "warped_fungus", "nether_sprouts", "torchflower");

    /** Something small on the ground beside the line. */
    private void plant(int x, int g, int z, String role) {
        if (has(x, g + 1, z) != null || has(x, g, z) != null && AIR.equals(has(x, g, z)) || e.blocked(x, g + 1, z) || e.water(x, z, g) != NONE) return;
        String st = pick(role, x, g + 1, z);
        if (st == null) return;
        String id = id(st), s = id.substring(id.indexOf(':') + 1);
        String under = has(x, g, z);
        int soil = under == null ? e.soil(x, g, z) : id(under).matches("minecraft:(grass_block|dirt|coarse_dirt|podzol|rooted_dirt|moss_block|mud)") ? 1
                : id(under).matches("minecraft:(sand|red_sand)") ? 2 : 0;
        if (TALL.contains(s)) {
            if (soil != 1 || e.blocked(x, g + 2, z) || has(x, g + 2, z) != null) return;
            put(x, g + 1, z, id + "[half=lower]");
            put(x, g + 2, z, id + "[half=upper]");
            return;
        }
        if (EARTH.contains(s) && soil != 1) return;
        if (s.equals("dead_bush") && soil == 0) return;
        if (s.equals("cactus")) {
            if (soil != 2) return;
            for (int[] d : DO) if (e.blocked(x + d[0], g + 1, z + d[1]) || has(x + d[0], g + 1, z + d[1]) != null) return;
            put(x, g + 1, z, st);
            if (rnd(x, 4, z, 23) < 0.6) put(x, g + 2, z, st);
            return;
        }
        if (s.equals("sugar_cane")) return;       // only at the water (river)
        if (s.endsWith("_leaves")) {              // a small bush
            put(x, g + 1, z, st);
            for (int[] d : DO) if (rnd(x + d[0], 5, z + d[1], 29) < 0.4 && !e.blocked(x + d[0], g + 1, z + d[1]) && has(x + d[0], g + 1, z + d[1]) == null
                    && e.ground(x + d[0], z + d[1], g) == g) put(x + d[0], g + 1, z + d[1], st);
            return;
        }
        put(x, g + 1, z, st);
    }

    private void lamps(double side, Map<Long, Integer> tops) {
        int every = r.i("lights");
        if (every <= 0) return;
        String[] parts = RouteStyles.LAMPS[r.i("lamp")][1].split(",");
        // state texts have commas of their own: put them together again
        List<String> l = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String p : parts) {
            if (cur.length() > 0) cur.append(',');
            cur.append(p);
            String t = cur.toString();
            if (t.indexOf('[') >= 0 && t.indexOf(']') < 0) continue;
            l.add(t);
            cur.setLength(0);
        }
        boolean arm = l.get(0).startsWith("@");
        if (arm) l.set(0, l.get(0).substring(1));
        int where = r.i("lightSide"), k = 0;
        for (Leg g : legs) for (double s = g.on == null ? Math.min(3, g.len() / 2) : (g.from - g.a) * STEP + 4, end = g.len() - (g.tail == null ? 1 : (g.b - g.to) * STEP + 3); s <= end; s += every, k++) {
            int i = Math.min(g.b, g.a + (int) Math.round(s / STEP));
            for (int d = -1; d <= 1; d += 2) {
                if (where == 0 && (k % 2 == 0 ? -1 : 1) != d) continue;
                if (where == 2 && d > 0 || where == 3 && d < 0) continue;
                double hw = Math.max(half(i, r.get("width")), side) + 1;
                for (int tries = 0; tries < 4; tries++, hw += 0.7) {
                    int x = round(lx[i] - tz[i] * d * hw), z = round(lz[i] + tx[i] * d * hw);
                    if (tops.containsKey(key(x - ax, 0, z - az))) continue;
                    int y;
                    if (over[i] && bridgeAt(i) != null) break;      // these have lights of their own
                    if (over[i]) {
                        y = round(h[i]) + 1;
                        if (!r.old) { double in = half(i, r.get("width")) + 0.5; x = round(lx[i] - tz[i] * d * in); z = round(lz[i] + tx[i] * d * in); }     // on the railing
                    }
                    else if (level != null && level[i] && uphill()) {     // on the edge of the way, not somewhere on the slope
                        double in = r.i("edge") > 0 ? side - 0.4 : half(i, r.get("width")) + 0.6;
                        x = round(lx[i] - tz[i] * d * in); z = round(lz[i] + tx[i] * d * in);
                        String o = has(x, round(h[i]), z);
                        y = round(h[i]);
                        if (o == null || AIR.equals(o) || has(x, y + 1, z) != null && has(x, y + 1, z).contains("_slab")) break;
                        if (legs.size() > 1 && tops.containsKey(key(x - ax, 0, z - az))) break;
                        drop(x, y + 1, z);
                    }
                    else {
                        int q = e.ground(x, z, round(h[i]));
                        if (q == NONE || e.water(x, z, q) != NONE || Math.abs(q - round(h[i])) > 4) break;
                        y = q;
                        while (has(x, y + 1, z) != null && !AIR.equals(has(x, y + 1, z)) && e.full(id(has(x, y + 1, z))) && y < q + 24) y++;
                    }
                    if (legs.size() > 1 && tops.containsKey(key(x - ax, 0, z - az))) break;
                    lamp(l, arm, x, y, z, dir(tz[i] * d, -tx[i] * d), i);
                    break;
                }
            }
        }
    }

    private void lamp(List<String> l, boolean arm, int x, int y, int z, int to, int i) {
        for (int q = 1; q <= l.size(); q++) { String o = has(x, y + q, z); if (o != null && AIR.equals(o) || e.blocked(x, y + q, z)) { if (q == 1 && !e.blocked(x, y + q, z)) continue; return; } }
        int posts = arm ? l.size() - 1 : l.size();
        for (int q = 0; q < posts; q++) put(x, y + 1 + q, z, "minecraft:" + l.get(q));
        if (arm) {
            int nx = x + DO[to][0], nz = z + DO[to][1];
            put(nx, y + posts, nz, "minecraft:" + l.get(posts - 1));
            put(nx, y + posts - 1, nz, "minecraft:" + l.get(posts));
        }
    }

    // ------------------------------------------------------------------ rails
    /** The columns of a track, each touching the next with a side: {x, z, sample}. */
    private List<int[]> track(Leg g, double off) {
        List<int[]> l = new ArrayList<>();
        for (int i = g.a; i <= g.b; i++) {
            double px = lx[i] - tz[i] * off, pz = lz[i] + tx[i] * off;
            int x = round(px), z = round(pz);
            if (!l.isEmpty()) {
                int[] a = l.get(l.size() - 1);
                if (a[0] == x && a[1] == z) continue;
                int steps = 0;
                while ((a[0] != x || a[1] != z) && steps++ < 6) {
                    int dx = Integer.compare(x, a[0]), dz = Integer.compare(z, a[1]);
                    int nx = a[0], nz = a[1];
                    if (dx != 0 && dz != 0) {      // round the corner on the side the line is nearer to
                        double d1 = Math.abs(lat(i, a[0] + dx, a[1]) - off), d2 = Math.abs(lat(i, a[0], a[1] + dz) - off);
                        if (d1 <= d2) nx += dx; else nz += dz;
                    } else { nx += dx; nz += dz; }
                    a = new int[]{nx, nz, i};
                    l.add(a);
                }
            } else l.add(new int[]{x, z, i});
        }
        noStepBack(l);
        return l;
    }

    private static void noStepBack(List<int[]> l) {
        for (int i = 2; i < l.size(); i++) if (l.get(i)[0] == l.get(i - 2)[0] && l.get(i)[1] == l.get(i - 2)[1]) { l.remove(i); l.remove(i - 1); i = Math.max(1, i - 2); }
    }

    /** One track with its heights; the places where others split off. */
    private static final class Track {
        Leg leg;
        List<int[]> cells;
        int[] y;
        /** It starts / ends on a switch of another track: that rail is not its own. */
        boolean first, last;
        final Map<Integer, Integer> switches = new HashMap<>();     // cell -> direction of what splits off
        /** Where another track goes on from its first / last rail (-1: nowhere). */
        final int[] on = {-1, -1};
        int find(int x, int z) { for (int i = 0; i < cells.size(); i++) if (cells.get(i)[0] == x && cells.get(i)[1] == z) return i; return -1; }
    }

    private void rails() {
        List<Track> all = new ArrayList<>();
        int tracks = r.i("tracks");
        for (Leg g : legs) {
            if (g.no == 0) {
                for (int t = 0; t < tracks; t++) {
                    Track k = new Track();
                    k.leg = g;
                    k.cells = track(g, tracks == 1 ? 0 : t == 0 ? -2 : 2);
                    k.y = climb(k.cells, NONE, NONE);
                    all.add(k);
                }
                continue;
            }
            Track k = new Track();
            k.leg = g;
            k.cells = track(g, 0);
            int[] a = split(all, g.on, k.cells, g.onAt), b = null;
            if (g.tail != null) {
                java.util.Collections.reverse(k.cells);
                b = split(all, g.tail, k.cells, g.tailAt);
                java.util.Collections.reverse(k.cells);
            }
            if (k.cells.size() < 3) continue;
            k.first = a != null; k.last = b != null;
            k.y = climb(k.cells, a == null ? NONE : a[0], b == null ? NONE : b[0]);
            all.add(k);
        }
        for (Track k : all) rail(k);
        for (Track k : all) for (Map.Entry<Integer, Integer> s : k.switches.entrySet()) turnout(k, s.getKey(), s.getValue());
    }

    /**
     * Leads a track to a level rail (straight if there is one) of the one it splits off from: away from it at a right angle first, so
     * that no rails lie side by side. @return its height, or null when there is no place for a switch
     */
    private int[] split(List<Track> all, Leg on, List<int[]> t, int at) {
        // the first place well away from every rail of that line
        java.util.Set<Long> taken = new java.util.HashSet<>();
        for (Track o : all) for (int[] c : o.cells) taken.add(column(c[0], c[1]));
        int m = 0;
        for (; m < t.size() - 1; m++) {
            boolean free = true;
            for (int dx = -2; dx <= 2 && free; dx++) for (int dz = -2; dz <= 2 && free; dz++) if (Math.abs(dx) + Math.abs(dz) <= 2 && taken.contains(column(t.get(m)[0] + dx, t.get(m)[1] + dz))) free = false;
            if (free) break;
        }
        int[] goal = t.get(m);
        double least = 1e9;
        Track best = null;
        int where = -1, side = -1;
        for (Track o : all) if (o.leg == on && o.cells.size() > 4) for (int e = 0; e < 2; e++) {
            // end to end: it simply goes on
            int i = e == 0 ? 0 : o.cells.size() - 1;
            int[] c = o.cells.get(i), p = o.cells.get(e == 0 ? 1 : i - 1);
            if (o.on[e] >= 0 || (e == 0 ? o.first : o.last) || Math.abs(c[2] - at) * STEP > 2) continue;
            for (int d = 0; d < 4; d++) {
                if (taken.contains(column(c[0] + DO[d][0], c[1] + DO[d][1]))) continue;
                int out = d < 2 ? (goal[1] - c[1]) * DO[d][1] : (goal[0] - c[0]) * DO[d][0], along = d < 2 ? Math.abs(goal[0] - c[0]) : Math.abs(goal[1] - c[1]);
                if (out < 1) continue;
                double v = out + along * 1.6 - 100;
                if (v < least && open(c, d, goal, taken)) { least = v; best = o; where = i; side = d; }
            }
        }
        for (Track o : all) if (o.leg == on && least > 0) for (int i = 2; i < o.cells.size() - 2; i++) {
            int[] c = o.cells.get(i), p = o.cells.get(i - 1), q = o.cells.get(i + 1);
            if (Math.abs(c[2] - at) > 24 / STEP || o.switches.containsKey(i) || o.switches.containsKey(i - 1) || o.switches.containsKey(i + 1)) continue;
            if (o.y[i - 1] != o.y[i] || o.y[i + 1] != o.y[i]) continue;
            boolean bend = p[0] != q[0] && p[1] != q[1];
            for (int d = 0; d < 4; d++) {
                int ex = c[0] + DO[d][0], ez = c[1] + DO[d][1];
                if (taken.contains(column(ex, ez)) || taken.contains(column(ex + DO[d][0], ez + DO[d][1]))) continue;
                // straight out to the height of the goal, then along to it
                int out = d < 2 ? (goal[1] - c[1]) * DO[d][1] : (goal[0] - c[0]) * DO[d][0], along = d < 2 ? Math.abs(goal[0] - c[0]) : Math.abs(goal[1] - c[1]);
                if (out < 2) continue;
                boolean tight = taken.contains(column(ex + DO[d ^ 2][0], ez + DO[d ^ 2][1])) || taken.contains(column(ex + DO[d ^ 3][0], ez + DO[d ^ 3][1]));
                double v = out + along * 1.6 + Math.abs(c[2] - at) * STEP * 0.3 + (bend ? 6 : 0) + (tight ? 6 : 0);
                if (v < least && open(c, d, goal, taken)) { least = v; best = o; where = i; side = d; }
            }
        }
        if (best == null) { for (int i = 0; i < m; i++) t.remove(0); return null; }
        List<int[]> head = corner(best.cells.get(where), side, goal);
        for (int i = 0; i <= m; i++) t.remove(0);
        t.addAll(0, head);
        noStepBack(t);
        if (least < 0) best.on[where == 0 ? 0 : 1] = side; else best.switches.put(where, side);
        return new int[]{best.y[where]};
    }

    /** From a rail straight out to the height of the goal, then along to it. */
    private static List<int[]> corner(int[] c, int side, int[] goal) {
        List<int[]> l = new ArrayList<>();
        int x = c[0], z = c[1];
        l.add(new int[]{x, z, goal[2]});
        while (side < 2 ? z != goal[1] : x != goal[0]) { x += DO[side][0]; z += DO[side][1]; l.add(new int[]{x, z, goal[2]}); }
        while (x != goal[0] || z != goal[1]) { x += Integer.compare(goal[0], x); z += Integer.compare(goal[1], z); l.add(new int[]{x, z, goal[2]}); }
        return l;
    }

    /** No other rail lies on the way there. */
    private static boolean open(int[] c, int side, int[] goal, java.util.Set<Long> taken) {
        List<int[]> l = corner(c, side, goal);
        for (int i = 1; i < l.size(); i++) if (taken.contains(column(l.get(i)[0], l.get(i)[1]))) return false;
        return true;
    }

    /** The rail where a track splits off lies the way the game would lay it; a lever beside it lets the train go straight on. */
    private void turnout(Track k, int i, int side) {
        int[] c = k.cells.get(i), p = k.cells.get(i - 1), q = k.cells.get(i + 1);
        boolean[] to = new boolean[4];
        to[side] = to[dir(p[0] - c[0], p[1] - c[1])] = to[dir(q[0] - c[0], q[1] - c[1])] = true;
        String shape = to[1] && to[3] ? "south_east" : to[1] && to[2] ? "south_west" : to[0] && to[3] ? "north_east" : "north_west";
        int free = 0;
        while (free < 3 && to[free]) free++;
        int y = k.y[i], px = c[0] + DO[free][0], pz = c[1] + DO[free][1];
        String bed = has(c[0], y, c[1]);
        if (bed == null || bed.equals(AIR) || bed.equals("minecraft:redstone_block")) put(c[0], y, c[1], or(pick("main", c[0], y, c[1]), "minecraft:gravel"));
        put(c[0], y + 1, c[1], "minecraft:rail[shape=" + shape + "]");
        String o = has(px, y + 1, pz);
        if (o != null && !o.equals(AIR)) return;
        bed = has(px, y, pz);
        if (bed == null || bed.equals(AIR)) put(px, y, pz, or(pick("main", px, y, pz), "minecraft:gravel"));
        put(px, y + 1, pz, "minecraft:lever[face=floor,facing=" + DIR[free < 2 ? 3 : 0] + ",powered=false]");
    }

    /** Heights of the rails: a rail can only climb where the track runs straight. {@code from}, {@code to}: heights of the switches at the ends. */
    private int[] climb(List<int[]> t, int from, int to) {
        int c = t.size();
        int[] y = new int[c];
        if (c < 2) return y;
        y[0] = from != NONE ? from : round(h[t.get(0)[2]]);
        for (int i = 1; i < c; i++) {
            int want = round(h[t.get(i)[2]]);
            y[i] = y[i - 1];
            if (from != NONE && i <= 2) continue;
            if (to != NONE) { int left = c - 1 - i; want = left <= 2 ? to : Math.max(to - (left - 2), Math.min(to + left - 2, want)); }
            if (want == y[i]) continue;
            // a rail can only climb where it runs straight on both sides
            boolean st = straight(t, i - 1) && straight(t, i) && (i < 2 || y[i - 1] == y[i - 2] || Integer.compare(want, y[i]) == Integer.compare(y[i - 1], y[i - 2]));
            if (st) y[i] += Integer.compare(want, y[i]);
        }
        return y;
    }

    private void rail(Track k) {
        List<int[]> t = k.cells;
        int[] y = k.y;
        int c = t.size();
        if (c < 2) return;
        int power = r.i("power"), since = power / 2;
        boolean sleepers = r.on("sleepers");
        for (int i = 0; i < c; i++) {
            if (i == 0 && k.first || i == c - 1 && k.last) continue;
            int[] a = t.get(i), p = i > 0 ? t.get(i - 1) : null, q = i < c - 1 ? t.get(i + 1) : null;
            int dp = p == null ? -1 : dir(p[0] - a[0], p[1] - a[1]), dq = q == null ? -1 : dir(q[0] - a[0], q[1] - a[1]);
            if (dp < 0) dp = k.on[0] >= 0 && c > 1 ? k.on[0] : dq ^ 1;
            if (dq < 0) dq = k.on[1] >= 0 && c > 1 ? k.on[1] : dp ^ 1;
            String shape;
            boolean climb = false;
            if ((dp ^ 1) == dq) {
                if (q != null && y[i + 1] > y[i]) { shape = "ascending_" + DIR[dq]; climb = true; }
                else if (p != null && y[i - 1] > y[i]) { shape = "ascending_" + DIR[dp]; climb = true; }
                else shape = dp < 2 ? "north_south" : "east_west";
            } else {
                int ns = dp < 2 ? dp : dq, ew = dp < 2 ? dq : dp;
                shape = DIR[ns] + "_" + DIR[ew];
            }
            since++;
            boolean pow = power > 0 && (dp ^ 1) == dq && (since >= power || climb && since >= Math.min(power, 8));
            // the bed follows the rail exactly
            String bed = has(a[0], y[i], a[1]);
            for (int up = y[i] + 1; up <= y[i] + 2; up++) { String o = has(a[0], up, a[1]); if (o != null && !AIR.equals(o)) drop(a[0], up, a[1]); }
            if (pow) { put(a[0], y[i], a[1], "minecraft:redstone_block"); since = 0; }
            else if (bed == null || bed.equals(AIR)) put(a[0], y[i], a[1], or(pick("main", a[0], y[i], a[1]), "minecraft:gravel"));
            put(a[0], y[i] + 1, a[1], pow ? "minecraft:powered_rail[powered=true,shape=" + shape + "]" : "minecraft:rail[shape=" + shape + "]");
            for (int up = y[i] + 2; up <= y[i] + 3; up++) dig(a[0], up, a[1]);
            // sleepers lie across the track
            if (sleepers && (dp ^ 1) == dq && i % 2 == 0) {
                int[] side = dp < 2 ? new int[]{1, 0} : new int[]{0, 1};
                for (int s = -1; s <= 1; s++) {
                    if (s == 0 && pow) continue;
                    int x = a[0] + side[0] * s, z = a[1] + side[1] * s;
                    String o = has(x, y[i], z);
                    if (o != null && !o.equals(AIR) && !o.startsWith("minecraft:redstone")) put(x, y[i], z, pick("sleeper", x, y[i], z));
                }
            }
        }
    }

    private static boolean straight(List<int[]> t, int i) {
        if (i <= 0 || i >= t.size() - 1) return true;
        int[] a = t.get(i - 1), b = t.get(i + 1);
        return a[0] == b[0] || a[1] == b[1];
    }

    // ================================================================== walls
    private int[] wallTop;

    /** Height of a wall's top at each sample: level pieces with steps, not a ramp. */
    private void wallTops() {
        int mode = r.i("height");
        heights(mode == 0 ? 0 : mode, r.get("smooth"));
        if (mode == 0) smooth(3);
        int height = r.i("h"), hold = (int) (4 / STEP), last = -hold;
        wallTop = new int[n];
        int cur = root != null && pin[0] >= 0 ? root.wallTop[pin[0]] : round(h[0]) + height;
        for (int i = 0; i < n; i++) {
            int want = round(h[i]) + height;
            if (want != cur && (i - last >= hold || Math.abs(want - cur) >= 2)) { cur += Integer.compare(want, cur) * Math.max(1, Math.abs(want - cur) - 1); last = i; }
            wallTop[i] = cur;
        }
    }

    private void wall() {
        double width = r.get("width");
        int foot = r.i("foot"), sink = r.i("sink"), crest = r.i("crest"), butt = r.i("buttress"), lights = r.i("lights"), outer = r.i("out") == 0 ? -1 : 1;
        int gw = r.i("gateW");
        List<double[]> gates = gates();
        cells(width / 2 * maxW() + foot + 4, c -> {
            if (c.past) return;
            double hw = half(c.i, width);
            boolean body = in(c.d, hw);
            double beyond = c.ad - hw;
            boolean support = butt > 0 && !body && beyond <= 2 && Math.abs(Math.floorMod((long) Math.floor(c.s + butt / 2.0), butt)) < 2;
            if (!body && !(foot > 0 && beyond <= foot) && !support && !(near(gates, c.s, gw / 2.0 + 1.5) >= 0 && beyond <= 1)) return;
            int g = e.ground(c.x, c.z, gy[c.i]);
            if (g == NONE) g = gy[c.i];
            int top = wallTop[c.i], from = g + 1 - sink;
            // a gate: an arch through the wall between two stronger pillars
            int gi = near(gates, c.s, gw / 2.0 + 1.5);
            if (gi >= 0) {
                double q = Math.abs(c.s - gates.get(gi)[0]);
                int base = (int) gy[(int) gates.get(gi)[1]];
                int high = Math.min(top - 2, base + Math.max(3, gw + 1));
                boolean open = q <= gw / 2.0;
                if (q > gw / 2.0 - 1 && gw >= 3) high--;
                if (!body && beyond > 1) return;
                for (int y = from; y <= top + 1; y++) {
                    if (open && y > base && y <= high) { dig(c.x, y, c.z); continue; }
                    put(c.x, y, c.z, y <= g + 2 && !open ? pick("foot", c.x, y, c.z) : y > top ? pick("crest", c.x, y, c.z) : pick("body", c.x, y, c.z, g, top));
                }
                return;
            }
            if (!body) {
                int high = 0;
                if (foot > 0 && beyond <= foot) high = Math.max(1, (int) Math.round((foot - beyond + 1) * 1.3));
                if (support) high = Math.max(high, (int) ((top - g) * 0.8 - Math.max(0, beyond) * 2));
                for (int y = from; y <= Math.min(top - 1, g + high); y++) put(c.x, y, c.z, y <= g + 2 ? pick("foot", c.x, y, c.z) : pick("body", c.x, y, c.z, g, top));
                return;
            }
            boolean wide = width >= 3;
            for (int y = from; y <= top; y++) {
                String role = y <= g + (foot > 0 ? 2 : 0) ? "foot" : "body";
                if (y == top && crest > 0) role = wide && c.ad <= hw - 1 + 1e-6 && crest >= 2 ? "walk" : crest == 1 ? "crest" : "body";
                put(c.x, y, c.z, pick(role, c.x, y, c.z, g, top));
            }
            if (crest >= 2) {
                boolean teeth = Math.floorMod((int) Math.floor(c.s / 2), 2) == 0;
                if (wide) {
                    boolean rim = c.ad > hw - 1 + 1e-6, out = c.d * outer > 0;
                    if (rim && (out || crest == 3)) {
                        put(c.x, top + 1, c.z, pick("crest", c.x, top + 1, c.z));
                        if (teeth) put(c.x, top + 2, c.z, pick("crest", c.x, top + 2, c.z));
                        if (lights > 0 && teeth && out && Math.floorMod((int) Math.floor(c.s), lights) == 0) put(c.x, top + 3, c.z, pick("light", c.x, top + 3, c.z));
                    }
                } else if (teeth) {
                    put(c.x, top + 1, c.z, pick("crest", c.x, top + 1, c.z));
                    if (lights > 0 && c.ad < 0.6 && Math.floorMod((int) Math.floor(c.s), lights) == 0) put(c.x, top + 2, c.z, pick("light", c.x, top + 2, c.z));
                }
            } else if (lights > 0 && c.ad < 0.6 && Math.floorMod((int) Math.floor(c.s), lights) == lights / 2) put(c.x, top + 1, c.z, pick("light", c.x, top + 1, c.z));
        });
        // towers: on the points, and between them by distance
        List<Integer> spots = new ArrayList<>();
        double keep = r.get("towerR") * 2.5 + 2;
        for (Leg g : legs) {
            boolean ring = g.no == 0 && closed();
            if (r.on("towerAt")) for (int p = 0; p < g.points.size(); p++) {
                if (g.points.get(p).gate) continue;
                int i = g.at[p];
                boolean free = true;       // where it splits off one tower is enough
                if (g.no > 0) for (int o : spots) if (Math.hypot(lx[o] - lx[i], lz[o] - lz[i]) < keep) free = false;
                if (free) spots.add(i);
            }
            int every = r.i("towers");
            if (every > 0) for (double s = g.no == 0 && (ring || !r.on("towerAt")) ? 0 : every; s <= g.len() + 0.01; s += every) {
                int i = Math.min(g.b, g.a + (int) Math.round(s / STEP));
                boolean free = near(gates, pos(i), gw / 2.0 + r.get("towerR") + 1) < 0;
                for (int o : spots) {
                    boolean same = o >= g.a && o <= g.b;
                    if (same ? Math.abs(o - i) * STEP < keep || ring && (g.b - Math.abs(o - i)) * STEP < keep : Math.hypot(lx[o] - lx[i], lz[o] - lz[i]) < keep) { free = false; break; }
                }
                if (free) spots.add(i);
            }
        }
        for (int i : spots) tower(i, width);
    }

    /** The places where it opens: the way along the line, the sample. */
    private List<double[]> gates() {
        List<double[]> l = new ArrayList<>();
        for (Leg g : legs) for (int p = g.on == null ? 0 : 1; p < g.points.size(); p++) if (g.points.get(p).gate) l.add(new double[]{pos(g.at[p]), g.at[p]});
        return l;
    }

    private static int near(List<double[]> l, double s, double d) {
        for (int i = 0; i < l.size(); i++) if (Math.abs(l.get(i)[0] - s) <= d) return i;
        return -1;
    }

    private void tower(int i, double width) {
        int R = r.i("towerR"), up = r.i("towerUp"), cx = round(lx[i]), cz = round(lz[i]);
        R = Math.max(R, (int) Math.ceil(width / 2));
        boolean square = r.i("towerForm") == 1, roof = r.on("towerRoof");
        int wall = wallTop[i], top = wall + up, base = gy[i];
        double lim = square ? R + 0.01 : R + 0.35;
        Leg own = legAt(i);
        boolean ring = own.no == 0 && closed();
        // other walls that run into it
        List<double[]> ways = new ArrayList<>();
        if (legs.size() > 1) for (Leg g : legs) if (g != own) {
            int o = nearest(g, -1, cx, cz);
            if (Math.hypot(lx[o] - cx, lz[o] - cz) > R) continue;
            for (int d = -1; d <= 1; d += 2) for (int q = o; q >= g.a && q <= g.b; q += d) {
                double f = Math.hypot(lx[q] - cx, lz[q] - cz);
                if (f > R + 1) { ways.add(new double[]{(lx[q] - cx) / f, (lz[q] - cz) / f}); break; }
            }
        }
        // the door on the inner side
        int inner = r.i("out") == 0 ? 1 : -1;
        int dd = dir(-tz[i] * inner, tx[i] * inner);
        for (int dx = -R - 1; dx <= R + 1; dx++) for (int dz = -R - 1; dz <= R + 1; dz++) {
            double q = square ? Math.max(Math.abs(dx), Math.abs(dz)) : Math.hypot(dx, dz);
            int x = cx + dx, z = cz + dz;
            int g = e.ground(x, z, base);
            if (g == NONE) g = base;
            if (q > lim) {
                if (q <= lim + 1 && r.i("foot") > 0) for (int y = g + 1; y <= g + 2; y++) soft(x, y, z, pick("foot", x, y, z));
                if (q <= lim + 1 && !roof) { // the crown stands out by one block
                    for (int y = top - 1; y <= top; y++) put(x, y, z, pick("body", x, y, z, base, top));
                    put(x, top + 1, z, pick("crest", x, top + 1, z));
                    if (crown(dx, dz, square)) put(x, top + 2, z, pick("crest", x, top + 2, z));
                }
                continue;
            }
            boolean shell = false;
            for (int[] d : DO) { double p = square ? Math.max(Math.abs(dx + d[0]), Math.abs(dz + d[1])) : Math.hypot(dx + d[0], dz + d[1]); if (p > lim) shell = true; }
            double along = Math.abs(dx * tx[i] + dz * tz[i]), side = Math.abs(dx * -tz[i] + dz * tx[i]);
            for (int y = g + 1 - r.i("sink"); y <= top; y++) {
                boolean floor = y == wall || y == top;
                if (shell) {
                    boolean walk = width >= 3 && r.i("crest") >= 2 && y > wall && y <= wall + 2 && side <= width / 2 - 1 && along > side && (i > own.a && i < own.b || ring || (i == own.a) == (dx * tx[i] + dz * tz[i] > 0));
                    if (!ways.isEmpty() && width >= 3 && r.i("crest") >= 2 && y > wall && y <= wall + 2)
                        for (double[] q2 : ways) walk |= Math.abs(dx * q2[1] - dz * q2[0]) <= width / 2 - 1 && dx * q2[0] + dz * q2[1] > Math.abs(dx * q2[1] - dz * q2[0]);
                    boolean door = y > base && y <= base + 2 && dx * DO[dd][0] + dz * DO[dd][1] > 0 && (DO[dd][0] != 0 ? dz == 0 : dx == 0);
                    boolean slit = !door && !walk && y > wall + 2 && y < top - 1 && Math.floorMod(y - wall, 4) != 3 && (dx == 0 || dz == 0) && up >= 5;
                    if (walk || door || slit) { drop(x, y, z); dig(x, y, z); continue; }
                    put(x, y, z, y <= g + 2 ? pick("foot", x, y, z) : pick("body", x, y, z, base, top));
                } else if (floor) put(x, y, z, pick("walk", x, y, z));
                else if (y > g) { drop(x, y, z); dig(x, y, z); }
            }
        }
        if (roof) {
            for (int k = 0; k <= R + 2; k++) {
                double rr = R + 1.35 - k * (R + 1.35) / (R + 2.5);
                for (int step = 0; step < 2; step++) {
                    int y = top + 1 + k * 2 + step;
                    for (int dx = -R - 1; dx <= R + 1; dx++) for (int dz = -R - 1; dz <= R + 1; dz++) {
                        double q = square ? Math.max(Math.abs(dx), Math.abs(dz)) : Math.hypot(dx, dz);
                        if (q <= rr && (q > rr - 1.6 || k > R)) put(cx + dx, y, cz + dz, pick("roof", cx + dx, y, cz + dz));
                    }
                }
            }
        }
    }

    private static boolean crown(int dx, int dz, boolean square) {
        if (square) return Math.floorMod(dx + dz, 2) == 0 || Math.abs(dx) == Math.abs(dz);
        double a = Math.atan2(dz, dx) / (Math.PI * 2) * 12;
        return Math.floorMod((int) Math.floor(a + 0.5), 2) == 0;
    }

    // ================================================================== fences and hedges
    private void fence() {
        int width = r.i("width"), high = r.i("h"), post = r.i("post"), postUp = r.i("postUp"), gw = r.i("gateW");
        double uneven = r.get("uneven");
        List<double[]> gates = gates();
        if (width > 1) {
            cells(width / 2.0 * maxW() + 2, c -> {
                if (c.past || !in(c.d, half(c.i, width)) || near(gates, c.s, gw / 2.0) >= 0) return;
                int g = e.ground(c.x, c.z, gy[c.i]);
                if (g == NONE || Math.abs(g - gy[c.i]) > 5) g = gy[c.i];
                int hh = uneven(high, uneven, c.x, c.z);
                for (int y = g + 1; y <= g + hh; y++) put(c.x, y, c.z, pick("body", c.x, y, c.z, g, g + hh));
            });
            return;
        }
        // posts where others split off
        List<List<int[]>> all = new ArrayList<>();
        java.util.Set<Long> splits = new java.util.HashSet<>(), taken = new java.util.HashSet<>();
        for (Leg g : legs) {
            List<int[]> t = track(g, 0);
            all.add(t);
            if (g.on != null && !t.isEmpty()) splits.add(column(t.get(0)[0], t.get(0)[1]));
            if (g.tail != null && !t.isEmpty()) splits.add(column(t.get(t.size() - 1)[0], t.get(t.size() - 1)[1]));
        }
        for (List<int[]> t : all) for (int k = 0; k < t.size(); k++) {
            int[] a = t.get(k);
            if (!taken.add(column(a[0], a[1])) && legs.size() > 1) continue;
            double s = pos(a[2]);
            if (near(gates, s, gw / 2.0) >= 0) {
                // a gate of the same wood where there is one
                String b = pick("body", a[0], gy[a[2]] + 1, a[1]);
                String gate = b == null ? null : e.variant(id(b), "fence_gate");
                if (gate != null) put(a[0], gy[a[2]] + 1, a[1], gate + "[facing=" + DIR[dir(-tz[a[2]], tx[a[2]])] + "]");
                continue;
            }
            int g = gy[a[2]];
            // no gap where the ground steps up more than the fence is high
            int lowest = g, highest = g;
            for (int o = -1; o <= 1; o += 2) if (k + o >= 0 && k + o < t.size()) { lowest = Math.min(lowest, gy[t.get(k + o)[2]]); highest = Math.max(highest, gy[t.get(k + o)[2]]); }
            int hh = uneven(high, uneven, a[0], a[1]);
            int top = Math.max(g + hh, highest - g > 1 ? highest + 1 : g);
            boolean isPost = post > 0 && (k % post == 0 || k == t.size() - 1 || splits.contains(column(a[0], a[1]))) || near(gates, s, gw / 2.0 + 1.1) >= 0;
            if (isPost && r.mix("post") != null) {
                int pt = top + postUp;
                for (int y = g + 1; y <= pt; y++) put(a[0], y, a[1], pick("post", a[0], y, a[1]));
                put(a[0], pt + 1, a[1], pick("cap", a[0], pt + 1, a[1]));
                continue;
            }
            for (int y = g + 1; y <= top; y++) put(a[0], y, a[1], pick("body", a[0], y, a[1], g, top));
            String cap = r.mix("top") == null ? null : pick("top", a[0], top + 1, a[1]);
            if (cap != null) put(a[0], top + 1, a[1], cap.endsWith("_slab") ? cap + "[type=bottom]" : cap);
        }
    }

    private int uneven(int high, double u, int x, int z) {
        if (u <= 0) return high;
        double v = Generators.noise(x * 0.4, 2.2, z * 0.4, r.seed) * 1.4 + (rnd(x, 6, z, 31) - 0.5) * 1.2;
        return Math.max(1, high + (int) Math.round(v * u * Math.max(1, high * 0.4)));
    }

    // ================================================================== rivers
    private void planRiver() {
        double width = r.get("width");
        int level = r.i("level");
        boolean flow = r.on("flow");
        over = new boolean[n];
        h = new double[n];
        // the lowest ground across the river; existing water keeps its level
        for (int i = 0; i < n; i++) {
            int low = wy[i] != NONE ? wy[i] + level : gy[i];
            if (i % 4 == 0) for (double o : new double[]{-0.9, -0.45, 0.45, 0.9}) {
                double hw = half(i, width);
                int x = round(lx[i] - tz[i] * hw * o), z = round(lz[i] + tx[i] * hw * o);
                int g = e.ground(x, z, gy[i]);
                if (g != NONE && Math.abs(g - gy[i]) <= 6) low = Math.min(low, g);
            } else if (i > 0) low = Math.min(low, (int) h[i - 1]);
            h[i] = low;
        }
        if (root != null) { joinRiver(level, flow); return; }
        // from the higher end down to the lower one, in level pieces
        boolean down = h[0] >= h[n - 1];
        double cur = 1e9;
        if (!flow || closed()) { for (int i = 0; i < n; i++) cur = Math.min(cur, h[i]); java.util.Arrays.fill(h, cur); }
        else {
            // one low spot would drain all behind it: take the lowest of a stretch, but never climb again
            for (int q = 0; q < n; q++) { int i = down ? q : n - 1 - q; cur = Math.min(cur, h[i]); h[i] = cur; }
        }
        for (int i = 0; i < n; i++) h[i] -= level;
    }

    /** A branch meets the river at its level: from the higher end down, never below the lower one. */
    private void joinRiver(int level, boolean flow) {
        double a = root.h[pin[0]] + level, b = pin[n - 1] >= 0 ? root.h[pin[n - 1]] + level : h[n - 1], low = Math.min(a, b);
        if (!flow) java.util.Arrays.fill(h, a);
        else {
            boolean down = a >= b;
            double cur = 1e9;
            for (int q = 0; q < n; q++) {
                int i = down ? q : n - 1 - q;
                cur = Math.min(cur, pin[i] >= 0 ? root.h[pin[i]] + level : h[i]);
                h[i] = cur = Math.max(low, cur);
            }
        }
        for (int i = 0; i < n; i++) h[i] = pin[i] >= 0 ? root.h[pin[i]] : h[i] - level;
    }

    private void river() {
        double width = r.get("width"), vary = r.get("vary"), rough = r.get("rough"), stony = r.get("stony"), reeds = r.get("reeds"), deco = r.get("deco");
        int depth = r.i("depth"), banks = r.i("banks"), level = r.i("level"), decoW = r.i("decoW");
        boolean lined = r.on("lined");
        String water = r.mix("water");
        boolean dry = water != null && water.contains("minecraft:air"), wet = water != null && water.contains("minecraft:water");
        List<int[]> shore = new ArrayList<>();
        java.util.Set<Long> river = new java.util.HashSet<>();
        cells(width * (1 + vary * 0.8) / 2 * maxW() + 2 + banks + (deco > 0 ? decoW : 0) + 2, c -> {
            double hw = half(c.i, width);
            if (vary > 0) hw *= 1 + vary * 0.8 * Generators.noise(c.s / 11, 1.3, c.d > 0 ? 40 : 0, r.seed);
            if (rough > 0) hw += rough * (1.3 * Generators.noise(c.x * 0.3, 5.5, c.z * 0.3, r.seed) + 0.7 * (rnd(c.x, 1, c.z, 3) - 0.5));
            hw = Math.max(0.6, hw) + (lined ? 0 : c.more);
            if (c.past && lined) return;
            int W = (int) h[c.i];
            int g = e.ground(c.x, c.z, gy[c.i]);
            if (g == NONE) g = gy[c.i];
            if (Math.abs(g - gy[c.i]) > 24) return;
            if (c.ad <= hw) {
                river.add(key(c.x - ax, 0, c.z - az));
                double t = c.ad / hw;
                int dep = lined ? depth : Math.max(1, (int) Math.round(depth * Math.pow(1 - t * t, 0.55) + (rnd(c.x, 9, c.z, 13) - 0.5) * 0.6));
                dep = Math.min(dep, depth);
                boolean rock = !lined && stony > 0 && c.ad < hw - 0.5 && stone(c.x, c.z, stony * 0.5);
                for (int y = W; y > W - dep; y--) {
                    if (rock && y > W - dep) { put(c.x, y, c.z, pick("stones", c.x, y, c.z)); continue; }
                    if (dry) dig(c.x, y, c.z); else put(c.x, y, c.z, pick("water", c.x, y, c.z));
                }
                if (rock && rnd(c.x, 12, c.z, 41) < 0.4) put(c.x, W + 1, c.z, pick("stones", c.x, W + 1, c.z));
                put(c.x, W - dep, c.z, pick("bed", c.x, W - dep, c.z));
                for (int y = W + 1; y <= Math.max(g, W + 2); y++) dig(c.x, y, c.z);
                if (wet && !rock && reeds > 0) {
                    double q = rnd(c.x, 14, c.z, 43);
                    if (q < reeds * 0.45) {
                        String pl = pick("wet", c.x, W, c.z);
                        if (pl != null && pl.endsWith("lily_pad")) { if (!e.blocked(c.x, W + 1, c.z) || g > W) soft(c.x, W + 1, c.z, pl); }
                        else if (pl != null && pl.endsWith("seagrass") && dep >= 2) put(c.x, W - dep + 1, c.z, pl);
                    }
                }
                return;
            }
            double b = c.ad - hw;
            if (lined) {
                if (b > 1.01) { if (g > W + 1 && b <= 1.01) dig(c.x, W + 2, c.z); return; }
                for (int y = W - depth; y <= Math.max(W + (level > 0 ? level : 0), W); y++) put(c.x, y, c.z, pick("bank", c.x, y, c.z));
                for (int y = W + Math.max(level, 0) + 1; y <= g; y++) dig(c.x, y, c.z);
                return;
            }
            // the shore keeps the water in where the ground is lower
            if (b <= 1.6 && g < W) {
                for (int y = Math.max(g + 1, W - depth); y < W; y++) soft(c.x, y, c.z, "minecraft:dirt");
                put(c.x, W, c.z, pick("bank", c.x, W, c.z));
                shore.add(new int[]{c.x, W, c.z, (int) (b * 10)});
                return;
            }
            if (b <= Math.max(1, banks)) {
                double steep = banks == 0 ? 9 : Math.max(0.55, (double) Math.max(1, Math.min(g - W, 12)) / Math.max(1, banks));
                int target = W + (int) Math.floor(b * steep + 0.15);
                if (g > target && g - target < 30) {
                    for (int y = target + 1; y <= g; y++) dig(c.x, y, c.z);
                    put(c.x, target, c.z, pick("bank", c.x, target, c.z));
                    shore.add(new int[]{c.x, target, c.z, (int) (b * 10)});
                } else {
                    if (rnd(c.x, 15, c.z, 47) < 1.15 - b / Math.max(1, banks)) {
                        put(c.x, g, c.z, pick("bank", c.x, g, c.z));
                        if (stony > 0 && stone(c.x + 99, c.z, stony * 0.3)) put(c.x, g + 1, c.z, pick("stones", c.x, g + 1, c.z));
                    }
                    shore.add(new int[]{c.x, g, c.z, (int) (b * 10)});
                }
            } else if (deco > 0 && b <= banks + decoW) shore.add(new int[]{c.x, g, c.z, (int) (b * 10)});
        });
        if (!dry) dam(river);
        // below a small waterfall the water coming down would wash a lily pad away
        for (long k : new ArrayList<>(out.keySet())) if ("minecraft:lily_pad".equals(out.get(k)) && washed(k, r.old ? 1 : 2)) out.remove(k);
        for (int[] q : shore) {
            int x = q[0], g = q[1], z = q[2];
            if (has(x, g + 1, z) != null && e.full(id(has(x, g + 1, z)))) continue;
            boolean wetSide = false;
            if (wet) for (int[] d : DO) { String o = has(x + d[0], g, z + d[1]); if (o != null && o.startsWith("minecraft:water")) wetSide = true; }
            String mix = r.mix("plants");
            if (wetSide && reeds > 0 && mix != null && mix.contains("sugar_cane") && rnd(x, 16, z, 53) < reeds * 0.45 && !e.blocked(x, g + 1, z) && has(x, g + 1, z) == null) {
                String under = has(x, g, z);
                if (under != null && !id(under).matches("minecraft:(sand|red_sand|dirt|grass_block|coarse_dirt|podzol|moss_block|mud|rooted_dirt)")) put(x, g, z, "minecraft:sand");
                else if (under == null && e.soil(x, g, z) == 0) continue;
                int hi = 1 + (int) (rnd(x, 17, z, 59) * 2.99);
                for (int y = g + 1; y <= g + hi; y++) if (!e.blocked(x, y, z)) put(x, y, z, "minecraft:sugar_cane");
            } else if (deco > 0 && rnd(x, 18, z, 61) < deco * (1.05 - 0.05 * q[3] / 10.0) && (r.old || !washed(key(x - ax, g + 1 - ay, z - az), 1))) plant(x, g, z, "plants");
        }
    }

    /** Water beside this place, or a little higher: it would run in here. */
    private boolean washed(long k, int far) {
        for (int dx = -far; dx <= far; dx++) for (int dz = -far; dz <= far; dz++) for (int up = 0; up <= (r.old ? 0 : 5); up++) {
            if (Math.abs(dx) + Math.abs(dz) > far || dx == 0 && dz == 0) continue;
            String o = out.get(BlueprintModel.pack(BlueprintModel.x(k) + dx, BlueprintModel.y(k) + up, BlueprintModel.z(k) + dz));
            if (o != null && (o.startsWith("minecraft:water") || !r.old && (o.contains("seagrass") || o.contains("kelp")))) return true;
        }
        return false;
    }

    private boolean stone(int x, int z, double share) {
        return Generators.noise(x * 0.5, 12.5, z * 0.5, r.seed + 77) * 0.5 + 0.5 + (rnd(x, 19, z, 67) - 0.5) * 0.35 > 1.02 - share * 0.62;
    }

    // ================================================================== bridges
    private void planBridge() {
        over = new boolean[n];
        h = new double[n];
        for (int i = 0; i < n; i++) h[i] = ly[i];
        smooth(4);
        double rise = r.get("rise");
        if (r.i("bridge") != Bridges.SIMPLE) {
            java.util.Arrays.fill(over, true);
            Span s = new Span();
            s.b = n - 1;
            s.design = design(0, n - 1);
            if (!r.values.containsKey("rise")) rise = Bridges.rise(s.design, len());
            spans.add(s);
        }
        if (root != null) rise *= Math.min(1, len() / Math.max(1, root.legs.get(0).len()));
        for (int i = 0; i < n; i++) { double t = i / (double) (n - 1); h[i] += rise * 4 * t * (1 - t); }
    }

    private void bridge() {
        if (r.i("bridge") != Bridges.SIMPLE) { crossing(); return; }
        double width = r.get("width"), rise = r.get("rise");
        int piers = r.i("piers"), under = r.i("under"), rail = r.i("railing"), lights = r.i("lights"), where = r.i("lightSide");
        boolean channel = r.on("channel") && width >= 3, roof = r.on("covered");
        String deckMix = r.mix("deck");
        boolean slabs = deckMix != null && deckMix.contains("_slab*");
        cells(width / 2 * maxW() + 3, c -> {
            if (c.past) return;
            // pillars: even distances, the ends stand on the banks
            Leg leg = legAt(c.i);
            int spans = piers <= 0 ? 1 : Math.max(1, (int) Math.round(leg.len() / piers));
            double span = leg.len() / spans, cs = c.s - pos(leg.a);
            double hw = half(c.i, width);
            boolean in = in(c.d, hw), side = !in && c.ad <= hw + 1;
            if (!in && !side) return;
            double fy = h[c.i];
            int y = round(fy);
            int g = e.ground(c.x, c.z, Math.min(y, gy[c.i]));
            if (channel) {
                boolean rim = c.ad > hw - 1 + 1e-6 || side;
                put(c.x, y, c.z, pick("deck", c.x, y, c.z));
                if (side) { put(c.x, y + 1, c.z, pick("rail", c.x, y + 1, c.z)); put(c.x, y, c.z, pick("side", c.x, y, c.z)); }
                else { put(c.x, y + 1, c.z, "minecraft:water[level=0]"); }
                if (rim && !side) put(c.x, y, c.z, pick("side", c.x, y, c.z));
                for (int q = y + 2; q <= y + 3; q++) dig(c.x, q, c.z);
            } else {
                if (slabs) {   // half steps: lower half, upper half
                    double f = fy - Math.floor(fy + 0.25);
                    boolean top = f >= 0.25;
                    int yy = (int) Math.floor(fy + 0.25);
                    String d = pick("deck", c.x, yy, c.z);
                    put(c.x, yy, c.z, d == null ? null : d.endsWith("_slab") ? d + (top ? "[type=top]" : "[type=bottom]") : d);
                    y = yy;
                } else put(c.x, y, c.z, side ? or(pick("side", c.x, y, c.z), pick("deck", c.x, y, c.z)) : pick("deck", c.x, y, c.z));
                for (int q = y + 1; q <= y + 3; q++) dig(c.x, q, c.z);
                if (side && rail > 0) {
                    for (int q = 1; q <= rail; q++) put(c.x, y + q, c.z, pick("rail", c.x, y + q, c.z));
                    boolean lampHere = lights > 0 && !roof && Math.floorMod((int) Math.floor(c.s + lights / 2.0), lights) == 0
                            && (where == 1 || where == 2 && c.d < 0 || where == 3 && c.d > 0 || where == 0 && (Math.floorMod((int) Math.floor((c.s + lights / 2.0) / lights), 2) == 0) == c.d < 0);
                    if (lampHere) put(c.x, y + rail + 1, c.z, "minecraft:lantern");
                    // posts carry the roof
                    if (roof && Math.floorMod((int) Math.floor(c.s), 4) == 0) for (int q = rail + 1; q <= 4; q++) put(c.x, y + q, c.z, pick("rail", c.x, y + q, c.z));
                }
            }
            // a gabled roof along the bridge
            if (roof) {
                double w1 = hw + 1.5;
                int ry = y + 5 + (int) Math.floor(Math.max(0, w1 - c.ad) * 0.8);
                put(c.x, ry, c.z, pick("roof", c.x, ry, c.z));
                if (c.ad > 0.5) soft(c.x, ry - 1, c.z, side ? pick("roof", c.x, ry - 1, c.z) : null);
                if (lights > 0 && c.ad <= 0.5 && Math.floorMod((int) Math.floor(c.s + lights / 2.0), lights) == 0) put(c.x, ry - 1, c.z, "minecraft:lantern[hanging=true]");
            }
            if (g == NONE || g >= y) return;
            // below the deck: distance to the nearest pillar line
            double k = cs / span, u = k - Math.floor(k);
            double toPier = Math.min(u, 1 - u) * span;
            int nearest = (int) Math.round(k);
            boolean inner = nearest > 0 && nearest < spans;
            double pw = under == 1 ? Math.max(0.8, span * 0.09) : 0.55;
            boolean pier = piers > 0 && inner && toPier <= pw;
            boolean corner = c.ad >= hw - 0.6;
            if (under == 2) { for (int q = y - 1; q > g; q--) put(c.x, q, c.z, pick("side", c.x, q, c.z, g, y)); return; }
            if (under == 1) {
                // round arches from pillar to pillar
                double uu = Math.max(0, Math.min(1, (Math.min(u, 1 - u) * span - pw) / Math.max(0.5, span / 2 - pw)));
                double room = Math.max(1, Math.min(span / 2 - pw, y - 1 - g));
                int open = (int) Math.round((y - 1.4) - room * (1 - Math.sqrt(Math.max(0, 1 - (1 - uu) * (1 - uu)))));
                boolean solid = pier || toPier <= pw;
                for (int q = y - 1; q > g; q--) {
                    if (solid) put(c.x, q, c.z, pick("pier", c.x, q, c.z, g, y));
                    else if (q >= open) put(c.x, q, c.z, pick("side", c.x, q, c.z, g, y));
                    else break;
                }
                return;
            }
            // open: two rows of posts, a beam across under the deck
            if (pier) {
                if (corner && toPier <= 0.5 || width <= 2) for (int q = y - 1; q > g; q--) put(c.x, q, c.z, pick("pier", c.x, q, c.z, g, y));
                else if (toPier <= 0.5) put(c.x, y - 1, c.z, or(pick("side", c.x, y - 1, c.z), pick("pier", c.x, y - 1, c.z)));
            }
        });
        // rope bridges: strong posts at the ends
        if (rise < 0 && rail > 0) for (Leg g : legs) for (int end = 0; end < 2; end++) for (int d = -1; d <= 1; d += 2) {
            if ((end == 0 ? g.on : g.tail) != null) continue;
            int i = end == 0 ? g.a : g.b;
            double hw = half(i, width) + 0.6;
            int x = round(lx[i] - tz[i] * d * hw), z = round(lz[i] + tx[i] * d * hw), y = round(h[i]);
            for (int q = y; q <= y + 3; q++) put(x, q, z, pick("pier", x, q, z));
            put(x, y + 4, z, "minecraft:lantern");
        }
    }

    /** The whole line is one bridge in one of the designs. */
    private void crossing() {
        double width = r.get("width");
        for (Span s : spans) s.paint = new Bridges(this, s, width, 3);
        cells(width / 2 * maxW() + 5, c -> { Bridges b = c.past ? null : bridgeAt(c.i); if (b != null) b.add(c.x, c.z, c.i, c.d, c.ad, c.s, half(c.i, width) + c.more); });
        Map<Long, Integer> tops = new HashMap<>();
        for (Span s : spans) s.paint.build(tops);
        steps(tops);
    }

    // ================================================================== tunnels
    private void tunnel() {
        double width = r.get("width");
        int high = r.i("h"), form = r.i("form"), frames = r.i("frames"), lights = r.i("lights");
        boolean lining = r.on("lining"), gutter = r.on("gutter") && width >= 4;
        cells(width / 2 * maxW() + 3, c -> {
            if (c.past) return;
            double hw = half(c.i, width);
            int y = round(h[c.i]);
            if (c.ad > hw + 1.01) return;
            boolean ditch = gutter && c.ad <= Math.max(0.51, width / 6);
            for (int k = 0; k <= high + 1; k++) {
                boolean in = hollow(c.d, k, hw, high, form);
                boolean floor = k == 0 && in(c.d, hw);
                if (floor) {
                    if (ditch) { put(c.x, y, c.z, "minecraft:water[level=0]"); put(c.x, y - 1, c.z, pick("floor", c.x, y - 1, c.z)); }
                    else put(c.x, y, c.z, pick("floor", c.x, y, c.z));
                    continue;
                }
                if (in) {
                    // frames: posts at the walls, a beam under the ceiling
                    boolean frame = frames > 0 && Math.floorMod((int) Math.floor(c.s), frames) == 0;
                    boolean rim = !hollow(c.d, k + 1, hw, high, form) || !hollow(c.d + 1, k, hw, high, form) || !hollow(c.d - 1, k, hw, high, form);
                    if (frame && rim && !ditch) { put(c.x, y + k, c.z, pick("beam", c.x, y + k, c.z)); continue; }
                    if (lights > 0 && c.ad < 0.51 && Math.floorMod((int) Math.floor(c.s + lights / 2.0), lights) == 0 && !hollow(c.d, k + 1, hw, high, form)) {
                        put(c.x, y + k, c.z, "minecraft:lantern[hanging=true]");
                        continue;
                    }
                    dig(c.x, y + k, c.z);
                } else if (lining && k > 0 && (hollow(c.d, k - 1, hw, high, form) || k == 1 && in(c.d, hw) || hollow(c.d + 1, k, hw, high, form) || hollow(c.d - 1, k, hw, high, form) || hollow(c.d, k + 1, hw, high, form))) {
                    put(c.x, y + k, c.z, pick("lining", c.x, y + k, c.z, y, y + high));
                } else if (lining && k == 0 && c.ad > hw) put(c.x, y, c.z, pick("lining", c.x, y, c.z, y, y + high));
            }
        });
        // where the tunnel climbs, columns next to each other have other heights: the way through stays free
        List<Long> free = new ArrayList<>();
        for (Map.Entry<Long, String> q : out.entrySet()) if (id(q.getValue()).equals("minecraft:lantern")) free.add(q.getKey());
        for (long k : free) {
            String above = out.get(BlueprintModel.pack(BlueprintModel.x(k), BlueprintModel.y(k) + 1, BlueprintModel.z(k)));
            if (AIR.equals(above)) out.put(k, AIR);
        }
    }

    /** Is this place inside the tube? k = blocks above the floor. */
    private static boolean hollow(double d, int k, double hw, int high, int form) {
        if (k < 1 || k > high || !in(d, hw)) return false;
        if (form == 0) return true;
        if (form == 1) {       // straight sides, a round ceiling
            double a = Math.min(hw, high * 0.6);
            double y = k - (high - a);
            if (y <= 0) return true;
            double q = d / hw;
            return q * q + (y - 0.5) * (y - 0.5) / (a * a) <= 1.02;
        }
        double cy = (high + 1) / 2.0, ry = high / 2.0 + 0.35;
        double q = d / (hw + 0.15), v = (k - cy) / ry;
        return q * q + v * v <= 1.04 || k == 1 && Math.abs(d) <= hw * 0.75;
    }

    // ================================================================== a row of builds
    private void row() {
        Blueprint b = r.build.isEmpty() ? null : e.build(r.build);
        if (b == null) { res.note = "Choose a blueprint for the row"; return; }
        int every = Math.max(1, r.i("every")), side = r.i("side"), off = r.i("off"), lift = r.i("lift"), face = r.i("face"), k = 0;
        boolean turned = r.on("turned"), any = r.on("anyTurn");
        String[][] states = new String[4][];
        long total = 0;
        for (Leg g : legs) for (double s = g.on == null ? 0 : every; s <= g.len() + 0.01; s += every, k++) {
            int i = Math.min(g.b, g.a + (int) Math.round(s / STEP));
            if ((g.no == 0 && closed() || g.tail != null) && g.len() - s < every * 0.6) break;
            for (int d = -1; d <= 1; d += 2) {
                if (side == 0 && d > 0 || side == 1 && d > 0 || side == 2 && d < 0) continue;
                double o = side == 0 ? 0 : off * d;
                int x = round(lx[i] - tz[i] * o), z = round(lz[i] + tx[i] * o);
                int gr = e.ground(x, z, gy[i]);
                if (gr == NONE) gr = gy[i];
                // a blueprint's front looks south: turned so that it looks along the line, on the sides towards it
                int t = face;
                if (turned) t += side == 0 ? new int[]{2, 0, 1, 3}[dir(tx[i], tz[i])] : new int[]{2, 0, 1, 3}[dir(tz[i] * d, -tx[i] * d)];
                if (any) t += (int) (rnd(x, 21, z, 71) * 3.999);
                t &= 3;
                if (states[t] == null) {
                    states[t] = new String[b.palette.length];
                    for (int q = 0; q < states[t].length; q++) states[t][q] = t == 0 ? b.palette[q] : e.turn(b.palette[q], t);
                }
                total += b.size();
                if (total > 1_500_000) { res.note = "Too many blocks - make the distance bigger"; return; }
                for (int q = 0; q < b.size(); q++) {
                    int px = b.xyz[3 * q], py = b.xyz[3 * q + 1], pz = b.xyz[3 * q + 2];
                    for (int u = 0; u < t; u++) { int nx = -pz; pz = px; px = nx; }
                    put(x + px, gr + 1 + lift + py, z + pz, states[t][b.pal[q]]);
                }
            }
        }
    }

    // ================================================================== nothing falls, nothing runs out
    private static final java.util.Set<String> FALLS = java.util.Set.of("minecraft:gravel", "minecraft:sand", "minecraft:red_sand");

    /** Gravel and sand with nothing below would fall: solid blocks take their place there. */
    private void hold() {
        List<Long> loose = new ArrayList<>();
        for (Map.Entry<Long, String> q : out.entrySet()) if (FALLS.contains(id(q.getValue())) || q.getValue().endsWith("_concrete_powder")) loose.add(q.getKey());
        loose.sort((a, b) -> Integer.compare(BlueprintModel.y(a), BlueprintModel.y(b)));
        for (long k : loose) {
            int x = BlueprintModel.x(k) + ax, y = BlueprintModel.y(k) + ay, z = BlueprintModel.z(k) + az;
            String below = has(x, y - 1, z);
            boolean firm = below == null ? e.blocked(x, y - 1, z) : !below.equals(AIR) && !id(below).equals("minecraft:water") && e.full(id(below));
            if (firm) continue;
            String st = null;
            for (String role : new String[]{"main", "deck", "bank", "fill"}) {
                Palettes.Pal p = r.mix(role) == null ? null : Palettes.get(r.mix(role));
                if (p != null) for (String b : p.blocks) if (st == null && !FALLS.contains(b) && !b.endsWith("_powder") && !b.endsWith("dirt_path") && e.full(b)) st = b;
            }
            out.put(k, st == null ? "minecraft:cobblestone" : st);
        }
    }

    /** Water of the river next to an open place outside the river would run out there: the bank closes it. */
    private void dam(java.util.Set<Long> river) {
        List<int[]> open = new ArrayList<>();
        for (Map.Entry<Long, String> q : out.entrySet()) {
            String s = id(q.getValue());
            if (!s.equals("minecraft:water") && !s.equals("minecraft:lava") && !s.equals("minecraft:seagrass")) continue;
            int x = BlueprintModel.x(q.getKey()) + ax, y = BlueprintModel.y(q.getKey()) + ay, z = BlueprintModel.z(q.getKey()) + az;
            for (int[] d : DO) {
                int nx = x + d[0], nz = z + d[1];
                if (river.contains(key(nx - ax, 0, nz - az))) continue;
                String o = has(nx, y, nz);
                if (o == null ? !e.blocked(nx, y, nz) : o.equals(AIR) || !e.full(id(o))) open.add(new int[]{nx, y, nz});
            }
        }
        for (int[] o : open) {
            put(o[0], o[1], o[2], or(pick("bank", o[0], o[1], o[2]), "minecraft:dirt"));
            String above = has(o[0], o[1] + 1, o[2]);
            if (above != null && above.contains("half=upper")) drop(o[0], o[1] + 1, o[2]);
            for (int y = o[1] - 1; y > o[1] - 12 && has(o[0], y, o[2]) == null && !e.blocked(o[0], y, o[2]); y--) put(o[0], y, o[2], "minecraft:dirt");
        }
    }

    // ================================================================== joining fences, walls and panes
    /** Fences, walls, bars and panes get their arms, so the plan looks like the finished build. */
    private void join() {
        List<long[]> todo = new ArrayList<>();
        for (Map.Entry<Long, String> q : out.entrySet()) {
            String s = q.getValue();
            if (s.indexOf('[') >= 0) continue;
            int c = joinKind(s);
            if (c > 0) todo.add(new long[]{q.getKey(), c});
        }
        for (long[] t : todo) {
            long k = t[0];
            int c = (int) t[1];
            int x = BlueprintModel.x(k), y = BlueprintModel.y(k), z = BlueprintModel.z(k);
            String s = out.get(k), above = out.get(BlueprintModel.pack(x, y + 1, z));
            boolean[] a = new boolean[4];
            for (int d = 0; d < 4; d++) {
                String o = out.get(BlueprintModel.pack(x + DO[d][0], y, z + DO[d][1]));
                if (o == null || o.equals(AIR)) continue;
                int oc = joinKind(id(o));
                a[d] = oc == 0 ? (id(o).endsWith("_fence_gate") || e.full(id(o))) : c == 1 ? oc == 1 : c == 2 ? oc == 2 : oc >= 3;
            }
            StringBuilder b = new StringBuilder(s).append('[');
            if (c == 3) {
                boolean straight = a[0] && a[1] && !a[2] && !a[3] || a[2] && a[3] && !a[0] && !a[1];
                boolean covered = above != null && !above.equals(AIR);
                for (int d = 0; d < 4; d++) b.append(DIR[d]).append('=').append(!a[d] ? "none" : covered && e.full(id(above)) ? "tall" : "low").append(',');
                b.append("up=").append(!straight || covered && !e.full(id(above)));
            } else {
                for (int d = 0; d < 4; d++) b.append(d > 0 ? "," : "").append(DIR[d]).append('=').append(a[d]);
            }
            out.put(k, b.append(']').toString());
        }
    }

    /** 0 = none, 1 = wooden fence, 2 = nether brick fence, 3 = wall, 4 = pane or bars. */
    static int joinKind(String id) {
        if (id.equals("minecraft:nether_brick_fence")) return 2;
        if (id.endsWith("_fence")) return 1;
        if (id.endsWith("_wall")) return 3;
        if (id.endsWith("_pane") || id.equals("minecraft:iron_bars")) return 4;
        return 0;
    }
}
