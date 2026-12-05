package dev.poxshapes;

/** The marked area (corner A to corner B) as a box whose walls can be grabbed and moved: pure maths, no game calls. */
public final class AreaBox {
    private AreaBox() {}

    /** Walls: 0 = west (-x), 1 = east (+x), 2 = bottom, 3 = top, 4 = north (-z), 5 = south (+z). */
    public static final String[] WALLS = {"West wall", "East wall", "Floor", "Ceiling", "North wall", "South wall"};

    /**
     * The wall a ray meets: the near one from outside, the one looked at from inside.
     * @param ray origin x, y, z and direction x, y, z (length 1)
     * @return {wall, x, y, z of the point on it} or null
     */
    public static double[] wallAt(int[] a, int[] b, double[] ray, double reach) {
        if (a == null || b == null) return null;
        double tIn = -1e18, tOut = 1e18;
        int fIn = -1, fOut = -1;
        for (int k = 0; k < 3; k++) {
            double lo = Math.min(a[k], b[k]), hi = Math.max(a[k], b[k]) + 1, o = ray[k], d = ray[3 + k];
            if (Math.abs(d) < 1e-9) {
                if (o < lo || o > hi) return null;
                continue;
            }
            double t0 = (lo - o) / d, t1 = (hi - o) / d;
            int f0 = k * 2, f1 = k * 2 + 1;
            if (t0 > t1) { double t = t0; t0 = t1; t1 = t; f0 = k * 2 + 1; f1 = k * 2; }
            if (t0 > tIn) { tIn = t0; fIn = f0; }
            if (t1 < tOut) { tOut = t1; fOut = f1; }
        }
        if (tIn > tOut || tOut < 0) return null;
        double t = tIn > 0 ? tIn : tOut;
        int f = tIn > 0 ? fIn : fOut;
        if (f < 0 || t > reach) return null;
        return new double[]{f, ray[0] + ray[3] * t, ray[1] + ray[4] * t, ray[2] + ray[5] * t};
    }

    /**
     * Where a grabbed wall goes: the place on the line through the grab point (along the wall's axis) that is
     * closest to the view ray. @return the wall's new coordinate on that axis, NaN if the ray runs along the axis
     */
    public static double pull(double[] grab, int axis, double[] ray) {
        double wx = grab[0] - ray[0], wy = grab[1] - ray[1], wz = grab[2] - ray[2];
        double b = ray[3 + axis];
        double d = axis == 0 ? wx : axis == 1 ? wy : wz;
        double e = wx * ray[3] + wy * ray[4] + wz * ray[5];
        double den = 1 - b * b;
        if (den < 1e-3) return Double.NaN;
        double s = (b * e - d) / den;
        s = Math.max(-256, Math.min(256, s));
        return grab[axis] + s;
    }

    /** Sorts the two corners: a becomes the low corner, b the high one. @return {low, high} (new arrays) */
    public static int[][] sorted(int[] a, int[] b) {
        return new int[][]{{Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2])},
                {Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2])}};
    }

    /** Puts a wall at a new place; a wall never passes the one opposite. @return true if it moved */
    public static boolean setWall(int[] low, int[] high, int wall, double coordinate) {
        int k = wall / 2;
        if ((wall & 1) == 1) {
            int v = Math.max(low[k], (int) Math.round(coordinate) - 1);
            if (v == high[k]) return false;
            high[k] = v;
        } else {
            int v = Math.min(high[k], (int) Math.round(coordinate));
            if (v == low[k]) return false;
            low[k] = v;
        }
        return true;
    }

    public static long volume(int[] a, int[] b) {
        return (long) (Math.abs(a[0] - b[0]) + 1) * (Math.abs(a[1] - b[1]) + 1) * (Math.abs(a[2] - b[2]) + 1);
    }
}
