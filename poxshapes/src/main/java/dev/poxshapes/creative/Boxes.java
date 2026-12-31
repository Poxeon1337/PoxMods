package dev.poxshapes.creative;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.util.ArrayList;
import java.util.List;

/** Joins single places with the same block into boxes, so that a big build needs few commands. Pure, no game calls. */
public final class Boxes {
    private Boxes() {}

    public record Box<T>(int x0, int y0, int z0, int x1, int y1, int z1, T what) {
        public int volume() { return (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1); }
    }

    /** Boxes from the bottom up; every place is in exactly one of them. {@code max}: most blocks one box may have. */
    public static <T> List<Box<T>> join(Long2ObjectOpenHashMap<T> cells, int max) {
        List<Box<T>> out = new ArrayList<>();
        for (long k : Changes.upwards(cells.keySet().toLongArray())) {
            T w = cells.get(k);
            if (w == null) continue;
            int x0 = Changes.x(k), y0 = Changes.y(k), z0 = Changes.z(k), x1 = x0, y1 = y0, z1 = z0;
            while (x1 + 1 - x0 < max && w.equals(cells.get(Changes.key(x1 + 1, y0, z0)))) x1++;
            while ((x1 - x0 + 1) * (z1 + 2 - z0) <= max && same(cells, w, x0, x1, y0, y0, z1 + 1, z1 + 1)) z1++;
            while ((long) (x1 - x0 + 1) * (z1 - z0 + 1) * (y1 + 2 - y0) <= max && same(cells, w, x0, x1, y1 + 1, y1 + 1, z0, z1)) y1++;
            for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) cells.remove(Changes.key(x, y, z));
            out.add(new Box<>(x0, y0, z0, x1, y1, z1, w));
        }
        return out;
    }

    private static <T> boolean same(Long2ObjectOpenHashMap<T> c, T w, int x0, int x1, int y0, int y1, int z0, int z1) {
        for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) if (!w.equals(c.get(Changes.key(x, y, z)))) return false;
        return true;
    }
}
