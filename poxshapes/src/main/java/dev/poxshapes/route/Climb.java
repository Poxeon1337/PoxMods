package dev.poxshapes.route;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Finds a way up (or down) steep ground: from one point to the next with an easy slope, winding where the straight line
 * would be too steep. Like a road builder does it: long legs along the slope, few bends, no more digging than needed.
 *
 * A search over a coarse grid whose places also know from which direction the way comes, so sharp corners are impossible
 * and every bend costs something. No game calls.
 */
final class Climb {
    /** What the search has to know about the ground. */
    interface Ground {
        /** Height of the ground (on water: of the water), {@link RouteMaker#NONE} when it is not known. */
        int height(int x, int z, int hint);
        /** Water or a trunk: a place to go round, but not at any price. */
        double trouble(int x, int z, int ground);
    }

    /** 32 directions: steps on the grid without a common divisor, sorted by angle. */
    private static final int[][] DIRS;
    private static final double[] ANGLE, LEN;

    static {
        List<int[]> l = new ArrayList<>();
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) if ((x != 0 || z != 0) && gcd(Math.abs(x), Math.abs(z)) == 1) l.add(new int[]{x, z});
        l.sort((a, b) -> Double.compare(Math.atan2(a[1], a[0]), Math.atan2(b[1], b[0])));
        DIRS = l.toArray(new int[0][]);
        ANGLE = new double[DIRS.length];
        LEN = new double[DIRS.length];
        for (int i = 0; i < DIRS.length; i++) { ANGLE[i] = Math.atan2(DIRS[i][1], DIRS[i][0]); LEN[i] = Math.hypot(DIRS[i][0], DIRS[i][1]); }
    }

    private static int gcd(int a, int b) { return b == 0 ? a : gcd(b, a % b); }

    private static double turn(double a, double b) {
        double d = Math.abs(a - b) % (2 * Math.PI);
        return d > Math.PI ? 2 * Math.PI - d : d;
    }

    private final Ground g;
    private final double ax, az, bx, bz, ay, by, grade, width;
    private final boolean over;
    /** Blocks between two places of the grid. */
    private int step;
    private int nx, nz, ia, ja;
    private float[] high, extra;
    private boolean[] dip;

    private Climb(Ground g, double[] a, double[] b, double grade, double width, boolean over) {
        this.g = g;
        ax = a[0]; ay = a[1]; az = a[2];
        bx = b[0]; by = b[1]; bz = b[2];
        this.grade = grade; this.width = width; this.over = over;
    }

    /**
     * @param a     start {x, height, z}
     * @param b     goal
     * @param grade blocks up per block along the way
     * @param width of the finished way with its edges
     * @param over  narrow gaps may be crossed by a bridge
     * @param from  direction the way comes from (radians) or NaN
     * @return the line {x, z} about every half block, or null when there is none
     */
    static List<double[]> plan(Ground g, double[] a, double[] b, double grade, double width, boolean over, double from) {
        Climb c = new Climb(g, a, b, grade, width, over);
        if (!c.area()) return null;
        List<double[]> best = null;
        double least = 1e18;
        for (int round = 0; round < 5; round++) {
            List<double[]> l = c.search(from);
            if (l == null) break;
            l = c.soft(l);
            double bad = c.crowded(l);
            if (bad < least) { least = bad; best = l; }
            if (bad == 0) break;
        }
        return best;
    }

    // ================================================================== the grid
    private boolean area() {
        double dist = Math.hypot(bx - ax, bz - az), need = Math.abs(by - ay) / grade;
        double margin = Math.max(26, Math.min(120, 22 + Math.max(0, need - dist) * 0.4 + dist * 0.12));
        step = width <= 5 ? 3 : width <= 8 ? 4 : 5;
        while ((Math.abs(bx - ax) + 2 * margin) / step * ((Math.abs(bz - az) + 2 * margin) / step) > 26_000) step++;
        ia = (int) Math.ceil((ax - Math.min(ax, bx) + margin) / step);
        ja = (int) Math.ceil((az - Math.min(az, bz) + margin) / step);
        nx = ia + (int) Math.ceil((Math.max(ax, bx) + margin - ax) / step) + 1;
        nz = ja + (int) Math.ceil((Math.max(az, bz) + margin - az) / step) + 1;
        high = new float[nx * nz];
        extra = new float[nx * nz];
        dip = new boolean[nx * nz];
        Arrays.fill(high, Float.NaN);
        // heights from the start outwards: every place looks for its ground near the height of its neighbour
        int[] queue = new int[nx * nz];
        int head = 0, tail = 0, start = ja * nx + ia;
        high[start] = (float) ay;
        queue[tail++] = start;
        while (head < tail) {
            int c = queue[head++], i = c % nx, j = c / nx;
            for (int d = 0; d < 4; d++) {
                int ni = i + (d == 0 ? 1 : d == 1 ? -1 : 0), nj = j + (d == 2 ? 1 : d == 3 ? -1 : 0);
                if (ni < 0 || nj < 0 || ni >= nx || nj >= nz) continue;
                int q = nj * nx + ni;
                if (!Float.isNaN(high[q])) continue;
                int x = wx(ni), z = wz(nj), hint = Math.round(high[c]);
                int y = g.height(x, z, hint);
                if (y == RouteMaker.NONE) { high[q] = Float.NEGATIVE_INFINITY; continue; }
                float s = y;
                int n = 1;
                for (int k = 0; k < 4; k++) {
                    int o = g.height(x + (k == 0 ? 1 : k == 1 ? -1 : 0), z + (k == 2 ? 1 : k == 3 ? -1 : 0), y);
                    if (o != RouteMaker.NONE && Math.abs(o - y) <= 6) { s += o; n++; }
                }
                high[q] = s / n;
                extra[q] = (float) (g.trouble(x, z, y) + aside(x, z));
                queue[tail++] = q;
            }
        }
        for (int i = 0; i < high.length; i++) if (high[i] == Float.NEGATIVE_INFINITY) high[i] = Float.NaN;
        if (over) fillDips();
        int ib = (int) Math.round((bx - ax) / step) + ia, jb = (int) Math.round((bz - az) / step) + ja;
        return !Float.isNaN(high[jb * nx + ib]);
    }

    /** Far beside the straight line: the way stays near it and rather makes one more bend. */
    private double aside(double x, double z) {
        double dx = bx - ax, dz = bz - az, l = Math.max(1, dx * dx + dz * dz), t = Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / l));
        double d = Math.hypot(x - ax - t * dx, z - az - t * dz), free = 14 + Math.sqrt(l) * 0.28;
        return d <= free ? 0 : Math.pow((d - free) / free, 2) * step * 3;
    }

    private int wx(int i) { return (int) Math.round(ax + (i - ia) * step); }
    private int wz(int j) { return (int) Math.round(az + (j - ja) * step); }

    /** Narrow gaps count as filled: a bridge goes over them. */
    private void fillDips() {
        int r = Math.max(1, (int) Math.round(9.0 / step));
        float[] up = window(high, r, true), shut = window(up, r, false);
        for (int i = 0; i < high.length; i++)
            if (!Float.isNaN(high[i]) && !Float.isNaN(shut[i]) && shut[i] - high[i] >= 4) { high[i] = shut[i]; dip[i] = true; }
    }

    private float[] window(float[] a, int r, boolean max) {
        float[] t = new float[a.length], o = new float[a.length];
        for (int j = 0; j < nz; j++) for (int i = 0; i < nx; i++) t[j * nx + i] = best(a, j * nx, i, 1, nx, r, max);
        for (int j = 0; j < nz; j++) for (int i = 0; i < nx; i++) o[j * nx + i] = best(t, i, j, nx, nz, r, max);
        return o;
    }

    private static float best(float[] a, int base, int at, int stride, int n, int r, boolean max) {
        float v = Float.NaN;
        for (int k = Math.max(0, at - r); k <= Math.min(n - 1, at + r); k++) {
            float q = a[base + k * stride];
            if (Float.isNaN(v) || max && q > v || !max && q < v) v = q;
        }
        return v;
    }

    /** Height between the places of the grid. */
    private double at(double i, double j) {
        int i0 = Math.max(0, Math.min(nx - 2, (int) Math.floor(i))), j0 = Math.max(0, Math.min(nz - 2, (int) Math.floor(j)));
        double u = i - i0, v = j - j0;
        int c = j0 * nx + i0;
        return (high[c] * (1 - u) + high[c + 1] * u) * (1 - v) + (high[c + nx] * (1 - u) + high[c + nx + 1] * u) * v;
    }

    // ================================================================== the search
    /** What a piece of the way costs, in blocks of easy way. */
    private double cost(double i0, double j0, double h0, double i1, double j1, double h1, double len) {
        double rise = Math.abs(h1 - h0), can = grade * len, use = rise / can;
        double c = len * (1 + 0.3 * Math.min(1, use) * Math.min(1, use));
        if (rise > can) c += (rise - can) * 16;
        // hills and dips on the way have to be cut or filled
        int n = len > step * 1.6 ? 3 : 1;
        double off = 0;
        for (int k = 1; k <= n; k++) {
            double t = k / (n + 1.0), y = at(i0 + (i1 - i0) * t, j0 + (j1 - j0) * t);
            if (Double.isNaN(y)) return 1e9;
            off = Math.max(off, Math.abs(y - (h0 + (h1 - h0) * t)) - 0.5);
        }
        c += Math.max(0, off) * 3;
        // across a steep slope one side is dug in, the other one built up
        double dx = (i1 - i0) * step / len, dz = (j1 - j0) * step / len, w = Math.max(1, width / step), mi = (i0 + i1) / 2, mj = (j0 + j1) / 2;
        double l = at(mi - dz * w, mj + dx * w), r = at(mi + dz * w, mj - dx * w);
        if (!Double.isNaN(l) && !Double.isNaN(r)) {
            double across = Math.abs(l - r) / (2 * w * step) - 0.6;
            if (across > 0) c += len * 0.35 * across * across;
        }
        return c;
    }

    private List<double[]> search(double from) {
        int dirs = DIRS.length, n = nx * nz * dirs;
        float[] g = new float[n];
        Arrays.fill(g, Float.POSITIVE_INFINITY);
        int[] prev = new int[n];
        boolean[] done = new boolean[n];
        Heap open = new Heap();
        double bend = 9 + width * 0.8, gi = (bx - ax) / step + ia, gj = (bz - az) / step + ja;
        double goal = Double.POSITIVE_INFINITY;
        int last = -1, seen = 0;
        int s0 = ja * nx + ia;
        for (int d = 0; d < dirs; d++) {
            int i = ia + DIRS[d][0], j = ja + DIRS[d][1];
            if (i < 0 || j < 0 || i >= nx || j >= nz) continue;
            int q = j * nx + i;
            if (Float.isNaN(high[q])) continue;
            double len = LEN[d] * step, c = cost(ia, ja, ay, i, j, high[q], len) + place(q, len);
            if (!Double.isNaN(from)) { double t = turn(from, ANGLE[d]); c += bend * t * t * 0.6; }
            int st = q * dirs + d;
            if (c < g[st]) { g[st] = (float) c; prev[st] = -1; open.add(st, c + rest(i, j, high[q], gi, gj)); }
        }
        while (open.size > 0) {
            double f = open.key[0];
            int st = open.poll();
            if (f >= goal) break;
            if (done[st]) continue;
            done[st] = true;
            if (++seen > 900_000) break;
            int d = st % dirs, c = st / dirs, i = c % nx, j = c / nx;
            double near = Math.hypot(gi - i, gj - j);
            if (near < 3.6) {
                double t = near < 1e-6 ? 0 : turn(ANGLE[d], Math.atan2(gj - j, gi - i));
                if (t < 1.1) {
                    double v = g[st] + (near < 1e-6 ? 0 : cost(i, j, high[c], gi, gj, by, near * step)) + bend * t * t;
                    if (v < goal) { goal = v; last = st; }
                }
            }
            for (int k = -5; k <= 5; k++) {
                int nd = Math.floorMod(d + k, dirs);
                double t = turn(ANGLE[d], ANGLE[nd]);
                if (t > 0.8) continue;
                int ni = i + DIRS[nd][0], nj = j + DIRS[nd][1];
                if (ni < 0 || nj < 0 || ni >= nx || nj >= nz) continue;
                int q = nj * nx + ni, ns = q * dirs + nd;
                if (done[ns] || Float.isNaN(high[q])) continue;
                double len = LEN[nd] * step;
                double v = g[st] + bend * t * t + place(q, len);
                if (v >= g[ns]) continue;
                v += cost(i, j, high[c], ni, nj, high[q], len);
                if (v >= g[ns]) continue;
                g[ns] = (float) v;
                prev[ns] = st;
                open.add(ns, v + rest(ni, nj, high[q], gi, gj));
            }
        }
        if (last < 0 || goal > 1e8) return null;
        List<double[]> l = new ArrayList<>();
        l.add(new double[]{bx, bz});
        for (int st = last; st >= 0; st = prev[st]) {
            int c = st / dirs;
            double x = ax + (c % nx - ia) * step, z = az + (c / nx - ja) * step;
            if (l.size() == 1 && Math.hypot(x - bx, z - bz) < step * 0.7) continue;
            l.add(new double[]{x, z});
        }
        l.add(new double[]{ax, az});
        java.util.Collections.reverse(l);
        return l;
    }

    private double place(int q, double len) { return extra[q] + (dip[q] ? len * 1.6 : 0); }

    private double rest(double i, double j, double y, double gi, double gj) {
        return Math.max(Math.hypot(gi - i, gj - j) * step, Math.abs(by - y) / grade) * 1.02;
    }

    // ================================================================== a soft line
    private List<double[]> soft(List<double[]> l) {
        List<double[]> o = resample(l, 0.5);
        double r = step * 0.75;
        for (int k = 0; k < 3; k++) o = blur(o, (int) Math.round(r / 0.5));
        o = apart(o);
        return resample(o, 0.5);
    }

    static List<double[]> resample(List<double[]> l, double every) {
        List<double[]> o = new ArrayList<>();
        double[] p = l.get(0);
        o.add(p.clone());
        double carry = 0;
        for (int i = 1; i < l.size(); i++) {
            double[] q = l.get(i);
            double d = Math.hypot(q[0] - p[0], q[1] - p[1]);
            double pos = every - carry;
            for (; pos <= d; pos += every) o.add(new double[]{p[0] + (q[0] - p[0]) * pos / d, p[1] + (q[1] - p[1]) * pos / d});
            carry = d - (pos - every);
            p = q;
        }
        double[] e = l.get(l.size() - 1), z = o.get(o.size() - 1);
        if (Math.hypot(e[0] - z[0], e[1] - z[1]) < every / 2 && o.size() > 1) o.set(o.size() - 1, e.clone()); else o.add(e.clone());
        return o;
    }

    private static List<double[]> blur(List<double[]> l, int w) {
        int n = l.size();
        List<double[]> o = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int q = Math.min(w, Math.min(i, n - 1 - i));
            double x = 0, z = 0;
            for (int k = i - q; k <= i + q; k++) { x += l.get(k)[0]; z += l.get(k)[1]; }
            o.add(new double[]{x / (2 * q + 1), z / (2 * q + 1)});
        }
        return o;
    }

    /** Legs above each other keep their distance: too close ones push each other away. */
    private List<double[]> apart(List<double[]> l) {
        double want = width + 1.5;
        int arc = (int) Math.round(want * 2.2 / 0.5);
        for (int round = 0; round < 24; round++) {
            int n = l.size();
            double[][] push = new double[n][2];
            boolean any = false;
            for (int i = 0; i < n; i += 2) for (int k = i + arc; k < n; k += 2) {
                double dx = l.get(i)[0] - l.get(k)[0], dz = l.get(i)[1] - l.get(k)[1], d = Math.hypot(dx, dz);
                if (d >= want) { k += Math.max(0, (int) ((d - want) / 0.5) / 2 * 2 - 2); continue; }
                double m = d < 0.01 ? 0 : (want - d) * 0.3 / d;
                add(push, i, dx * m, dz * m);
                add(push, k, -dx * m, -dz * m);
                any = true;
            }
            if (!any) break;
            for (int i = 0; i < n; i++) {
                double f = Math.min(1, Math.min(i, n - 1 - i) / 12.0);
                l.get(i)[0] += push[i][0] * f;
                l.get(i)[1] += push[i][1] * f;
            }
            l = resample(blur(l, 3), 0.5);
        }
        return l;
    }

    private static void add(double[][] push, int i, double x, double z) {
        for (int k = Math.max(0, i - 6); k <= Math.min(push.length - 1, i + 6); k++) {
            double f = 1 - Math.abs(k - i) / 7.0;
            if (Math.abs(x) * f > Math.abs(push[k][0])) push[k][0] = x * f;
            if (Math.abs(z) * f > Math.abs(push[k][1])) push[k][1] = z * f;
        }
    }

    /** How much of the line runs on top of another part of it; those places cost more in the next search. */
    private double crowded(List<double[]> l) {
        double want = width + 0.5, bad = 0;
        int arc = (int) Math.round((width + 1.5) * 2.2 / 0.5);
        for (int i = 0; i < l.size(); i += 2) for (int k = i + arc; k < l.size(); k += 2) {
            double d = Math.hypot(l.get(i)[0] - l.get(k)[0], l.get(i)[1] - l.get(k)[1]);
            if (d >= want) continue;
            bad += want - d;
            for (int p : new int[]{i, k}) {
                int q = (int) Math.round((l.get(p)[0] - ax) / step) + ia, r = (int) Math.round((l.get(p)[1] - az) / step) + ja;
                if (q >= 0 && r >= 0 && q < nx && r < nz && extra[r * nx + q] < 60) extra[r * nx + q] += 6;
            }
        }
        return bad;
    }

    /** Smallest key first. */
    private static final class Heap {
        double[] key = new double[1 << 14];
        int[] val = new int[1 << 14];
        int size;

        void add(int v, double k) {
            if (size == key.length) { key = Arrays.copyOf(key, size * 2); val = Arrays.copyOf(val, size * 2); }
            int i = size++;
            while (i > 0) {
                int p = (i - 1) >> 1;
                if (key[p] <= k) break;
                key[i] = key[p]; val[i] = val[p];
                i = p;
            }
            key[i] = k; val[i] = v;
        }

        int poll() {
            int r = val[0], v = val[--size];
            double k = key[size];
            int i = 0;
            while (true) {
                int c = 2 * i + 1;
                if (c >= size) break;
                if (c + 1 < size && key[c + 1] < key[c]) c++;
                if (key[c] >= k) break;
                key[i] = key[c]; val[i] = val[c];
                i = c;
            }
            key[i] = k; val[i] = v;
            return r;
        }
    }
}
