package dev.poxshapes.shape;

/**
 * Small isometric picture of a shape (pure Java, ARGB pixels): every block a little cube seen from the south-east,
 * top / south / east faces shaded. Big shapes are drawn with fewer, bigger cubes. Used for the shape picker.
 */
public final class Thumb {
    private Thumb() {}

    /**
     * @param colors per palette tag (index tag - 1) the block colour, or null
     * @param base   colour for blocks without a tag
     */
    public static int[] render(Voxels v, int[] colors, int base, int size) {
        int[] px = new int[size * size];
        if (v == null || v.size == 0) return px;
        if (v.sizeY() <= 2 && Math.max(v.sizeX(), v.sizeZ()) > 4) return flat(v, colors, base, size);
        // down-sample big shapes: one cube for every s x s x s blocks
        int ext = Math.max(v.sizeX(), Math.max(v.sizeY(), v.sizeZ()));
        int s = Math.max(1, (int) Math.ceil(ext / 48.0));
        java.util.HashMap<Long, Integer> cells = new java.util.HashMap<>();
        for (int i = 0; i < v.size; i++) {
            int x = Math.floorDiv(v.x(i) - v.minX, s), y = Math.floorDiv(v.y(i) - v.minY, s), z = Math.floorDiv(v.z(i) - v.minZ, s);
            long k = ((long) x << 42) | ((long) y << 21) | z;
            int t = v.tag(i);
            int c = t > 0 && colors != null && t - 1 < colors.length && colors[t - 1] != 0 ? colors[t - 1] : base;
            cells.putIfAbsent(k, c);
        }
        int X = Math.floorDiv(v.sizeX() - 1, s) + 1, Y = Math.floorDiv(v.sizeY() - 1, s) + 1, Z = Math.floorDiv(v.sizeZ() - 1, s) + 1;
        // projected size of the box in cube units: width (X + Z), height (X + Z) / 2 + Y
        double wUnits = X + Z, hUnits = (X + Z) / 2.0 + Y;
        double cube = Math.min((size - 4) / wUnits, (size - 4) / hUnits);
        cube = Math.max(0.6, cube);
        double ox = size / 2.0 - (X - Z) * cube / 2.0, oy = (size - hUnits * cube) / 2.0 + Y * cube;
        // painter's order: far (small x + y + z) first
        long[] keys = new long[cells.size()];
        int n = 0;
        for (long k : cells.keySet()) keys[n++] = k;
        java.util.Arrays.sort(keys, 0, n);
        Long[] order = new Long[n];
        for (int i = 0; i < n; i++) order[i] = keys[i];
        java.util.Arrays.sort(order, (a, b) -> Integer.compare(sum(a), sum(b)));
        for (Long k : order) {
            int x = (int) (k >>> 42), y = (int) ((k >>> 21) & 0x1FFFFF), z = (int) (k & 0x1FFFFF);
            // hidden from this view: top, south and east neighbours there
            if (cells.containsKey(key(x, y + 1, z)) && cells.containsKey(key(x + 1, y, z)) && cells.containsKey(key(x, y, z + 1))) continue;
            int c = cells.get(k);
            double sx = ox + (x - z) * cube / 2.0, sy = oy + (x + z) * cube / 4.0 - y * cube;
            cubeAt(px, size, sx, sy, cube, c);
        }
        return px;
    }

    /** Flat shapes seen from above: a small map, so circles, stars and text are easy to tell apart. */
    private static int[] flat(Voxels v, int[] colors, int base, int size) {
        int[] px = new int[size * size];
        int X = v.sizeX(), Z = v.sizeZ();
        double cell = Math.min((size - 6) / (double) X, (size - 6) / (double) Z);
        double ox = (size - X * cell) / 2.0, oz = (size - Z * cell) / 2.0;
        int[][] top = new int[X][Z];
        int[][] col = new int[X][Z];
        for (int[] r : top) java.util.Arrays.fill(r, Integer.MIN_VALUE);
        for (int i = 0; i < v.size; i++) {
            int x = v.x(i) - v.minX, z = v.z(i) - v.minZ;
            if (v.y(i) <= top[x][z]) continue;
            top[x][z] = v.y(i);
            int t = v.tag(i);
            col[x][z] = t > 0 && colors != null && t - 1 < colors.length && colors[t - 1] != 0 ? colors[t - 1] : base;
        }
        for (int x = 0; x < X; x++) for (int z = 0; z < Z; z++) {
            if (top[x][z] == Integer.MIN_VALUE) continue;
            int c = col[x][z];
            int x0 = (int) Math.floor(ox + x * cell), x1 = (int) Math.floor(ox + (x + 1) * cell);
            int z0 = (int) Math.floor(oz + z * cell), z1 = (int) Math.floor(oz + (z + 1) * cell);
            if (x1 == x0) x1++;
            if (z1 == z0) z1++;
            for (int a = x0; a < x1 && a < size; a++) for (int b = z0; b < z1 && b < size; b++) {
                boolean edge = cell >= 4 && (a == x1 - 1 || b == z1 - 1);
                px[b * size + a] = 0xFF000000 | (edge ? shade(c, 0.75) : (top[x][z] > v.minY ? shade(c, 1.12) : c));
            }
        }
        return px;
    }

    private static long key(int x, int y, int z) { return ((long) x << 42) | ((long) y << 21) | z; }

    private static int sum(long k) { return (int) (k >>> 42) + (int) ((k >>> 21) & 0x1FFFFF) + (int) (k & 0x1FFFFF); }

    /** One iso cube whose top-front corner (the top face's south-east... the top face centre) is at (sx, sy). */
    private static void cubeAt(int[] px, int size, double sx, double sy, double c, int rgb) {
        int top = shade(rgb, 1.15), left = shade(rgb, 0.82), right = shade(rgb, 0.62);
        double hw = c / 2.0, q = c / 4.0;
        // top rhombus: (sx, sy - q) north, (sx + hw, sy) east, (sx, sy + q) south, (sx - hw, sy) west
        int x0 = (int) Math.floor(sx - hw), x1 = (int) Math.ceil(sx + hw);
        int y0 = (int) Math.floor(sy - q), y1 = (int) Math.ceil(sy + q + c);
        for (int py = Math.max(0, y0); py <= Math.min(size - 1, y1); py++) {
            for (int pxx = Math.max(0, x0); pxx <= Math.min(size - 1, x1); pxx++) {
                double fx = pxx + 0.5 - sx, fy = py + 0.5 - sy;
                if (Math.abs(fx) > hw) continue;
                int col;
                double edgeTop = q * (1 - Math.abs(fx) / hw);     // half height of the rhombus at this x
                if (fy >= -edgeTop && fy <= edgeTop) col = top;
                else if (fy > edgeTop && fy <= edgeTop + c) col = fx < 0 ? left : right;
                else continue;
                // light outline for small cubes looks noisy: only for bigger ones
                if (c >= 5 && (Math.abs(fy - edgeTop) < 0.6 || Math.abs(Math.abs(fx) - hw) < 0.6)) col = shade(col, 0.85);
                px[py * size + pxx] = 0xFF000000 | col;
            }
        }
    }

    static int shade(int rgb, double f) {
        int r = Math.min(255, (int) (((rgb >> 16) & 255) * f)), g = Math.min(255, (int) (((rgb >> 8) & 255) * f)), b = Math.min(255, (int) ((rgb & 255) * f));
        return (r << 16) | (g << 8) | b;
    }
}
