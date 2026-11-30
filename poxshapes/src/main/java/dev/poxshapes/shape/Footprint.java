package dev.poxshapes.shape;

import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Set;

/**
 * A floor plan: cells on the x / z grid relative to the shape origin. Stored as text
 * {@code "x0,z0,w,d:<base64 bits>"} in {@link Shape#foot}.
 */
public final class Footprint {
    public final int x0, z0, w, d;
    public final boolean[][] in;

    public Footprint(int x0, int z0, int w, int d) {
        this.x0 = x0; this.z0 = z0; this.w = w; this.d = d;
        in = new boolean[w][d];
    }

    public boolean at(int x, int z) {
        int i = x - x0, j = z - z0;
        return i >= 0 && j >= 0 && i < w && j < d && in[i][j];
    }

    public int count() {
        int n = 0;
        for (boolean[] r : in) for (boolean b : r) if (b) n++;
        return n;
    }

    /** Rectangle w x d centred on the origin (like the other roofs). */
    public static Footprint rect(int w, int d) {
        Footprint f = new Footprint(-(w / 2), -(d / 2), w, d);
        for (boolean[] r : f.in) java.util.Arrays.fill(r, true);
        return f;
    }

    /** Cells packed as (x << 32) | (z & 0xFFFFFFFF), relative to the origin; holes inside the outline are filled. */
    public static Footprint of(Set<Long> cells) {
        if (cells.isEmpty()) return null;
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (long c : cells) {
            int x = (int) (c >> 32), z = (int) c;
            minX = Math.min(minX, x); maxX = Math.max(maxX, x); minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
        }
        Footprint f = new Footprint(minX, minZ, maxX - minX + 1, maxZ - minZ + 1);
        for (long c : cells) f.in[(int) (c >> 32) - minX][(int) c - minZ] = true;
        f.fillHoles();
        return f;
    }

    /** Cells that cannot be reached from outside the box (the inside of a ring of walls) become part of the plan. */
    public void fillHoles() {
        boolean[][] out = new boolean[w + 2][d + 2];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[]{0, 0});
        out[0][0] = true;
        while (!q.isEmpty()) {
            int[] p = q.poll();
            int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] o : dirs) {
                int nx = p[0] + o[0], nz = p[1] + o[1];
                if (nx < 0 || nz < 0 || nx >= w + 2 || nz >= d + 2 || out[nx][nz]) continue;
                if (nx >= 1 && nz >= 1 && nx <= w && nz <= d && in[nx - 1][nz - 1]) continue;
                out[nx][nz] = true;
                q.add(new int[]{nx, nz});
            }
        }
        for (int i = 0; i < w; i++) for (int j = 0; j < d; j++) if (!out[i + 1][j + 1]) in[i][j] = true;
    }

    public String encode() {
        byte[] b = new byte[(w * d + 7) / 8];
        for (int i = 0; i < w; i++) for (int j = 0; j < d; j++) if (in[i][j]) { int k = i * d + j; b[k >> 3] |= (byte) (1 << (k & 7)); }
        return x0 + "," + z0 + "," + w + "," + d + ":" + Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    public static Footprint decode(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            int c = s.indexOf(':');
            String[] h = s.substring(0, c).split(",");
            Footprint f = new Footprint(Integer.parseInt(h[0]), Integer.parseInt(h[1]), Integer.parseInt(h[2]), Integer.parseInt(h[3]));
            if (f.w <= 0 || f.d <= 0 || f.w > 1024 || f.d > 1024) return null;
            byte[] b = Base64.getUrlDecoder().decode(s.substring(c + 1));
            for (int i = 0; i < f.w; i++) for (int j = 0; j < f.d; j++) {
                int k = i * f.d + j;
                if ((k >> 3) < b.length && (b[k >> 3] & (1 << (k & 7))) != 0) f.in[i][j] = true;
            }
            return f;
        } catch (Exception e) {
            return null;
        }
    }
}
