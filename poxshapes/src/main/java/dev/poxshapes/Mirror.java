package dev.poxshapes;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the mirror helper copies a block to: mirror planes (east-west, north-south, both) or radial symmetry
 * (2 - 12 copies turned around the centre). Used by the live editor, by hand-placed blocks and by the drawing.
 */
public final class Mirror {
    private Mirror() {}

    /** One copy: position, quarter turns of the block state, mirrored X / Z. */
    public record Image(int x, int z, int turn, boolean flipX, boolean flipZ) {}

    public static boolean radial() { return Settings.mirrorAxis == 3; }

    /** All copies of the block at x / z (not the block itself; copies on the same spot are left out). */
    public static List<Image> images(int x, int z) {
        List<Image> l = new ArrayList<>();
        double cx = Settings.mirrorX, cz = Settings.mirrorZ;
        int mode = Settings.mirrorAxis;
        if (mode == 3) {
            int n = Math.max(2, Math.min(12, Settings.mirrorRadial));
            double rx = x + 0.5 - cx, rz = z + 0.5 - cz;
            for (int k = 1; k < n; k++) {
                double a = 2 * Math.PI * k / n, c = Math.cos(a), s = Math.sin(a);
                // turning clockwise seen from above (x east, z south)
                double nx = rx * c - rz * s, nz = rx * s + rz * c;
                int bx = (int) Math.floor(cx + nx), bz = (int) Math.floor(cz + nz);
                if (bx == x && bz == z) continue;
                int turn = Math.floorMod((int) Math.round(k * 4.0 / n), 4);
                add(l, new Image(bx, bz, turn, false, false));
            }
            return l;
        }
        int mx = (int) Math.floor(2 * cx - x - 0.5 + 1e-6), mz = (int) Math.floor(2 * cz - z - 0.5 + 1e-6);
        if ((mode == 0 || mode == 2) && mx != x) add(l, new Image(mx, z, 0, true, false));
        if ((mode == 1 || mode == 2) && mz != z) add(l, new Image(x, mz, 0, false, true));
        if (mode == 2 && mx != x && mz != z) add(l, new Image(mx, mz, 0, true, true));
        return l;
    }

    private static void add(List<Image> l, Image im) {
        for (Image o : l) if (o.x() == im.x() && o.z() == im.z()) return;
        l.add(im);
    }
}
