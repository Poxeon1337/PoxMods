package dev.poxshapes.shape;

import java.util.Arrays;

/** Growable list of block offsets (x, y, z triplets) relative to the shape origin. */
public final class Voxels {
    public int[] data = new int[3 * 1024];
    public int size;
    public int minX, minY, minZ, maxX, maxY, maxZ;
    public String error;
    /** Optional per-block tag (blueprint palette index + 1), parallel to the coordinates. */
    public short[] tags;

    public void addTagged(int x, int y, int z, int tag) {
        if (tags == null) tags = new short[Math.max(1024, data.length / 3)];
        if (size >= tags.length) tags = Arrays.copyOf(tags, Math.max(tags.length * 2, size + 1));
        tags[size] = (short) tag;
        add(x, y, z);
    }

    public int tag(int i) { return tags == null || i >= tags.length ? 0 : tags[i]; }

    public void add(int x, int y, int z) {
        if (3 * size + 3 > data.length) data = Arrays.copyOf(data, data.length * 2);
        int i = 3 * size;
        data[i] = x; data[i + 1] = y; data[i + 2] = z;
        if (size == 0) { minX = maxX = x; minY = maxY = y; minZ = maxZ = z; }
        else {
            if (x < minX) minX = x; if (x > maxX) maxX = x;
            if (y < minY) minY = y; if (y > maxY) maxY = y;
            if (z < minZ) minZ = z; if (z > maxZ) maxZ = z;
        }
        size++;
    }

    /**
     * Returns the blocks turned by {@code turn} quarter turns clockwise (seen from above) and mirrored, around the
     * origin. For shapes centred between blocks (even mode) the pivot is that half-block centre, so they stay in place.
     */
    public Voxels transformed(int turn, boolean mirrorX, boolean mirrorZ) {
        turn &= 3;
        if (turn == 0 && !mirrorX && !mirrorZ) return this;
        Voxels o = new Voxels();
        o.error = error;
        if (size == 0) return o;
        // pivot: the origin, or the half-block centre when the shape sits symmetric around -0.5
        double px = pivotX(), pz = pivotZ();
        int[] p = new int[2];
        for (int i = 0; i < size; i++) {
            place(x(i), z(i), px, pz, turn, mirrorX, mirrorZ, p);
            if (tags != null) o.addTagged(p[0], y(i), p[1], tag(i)); else o.add(p[0], y(i), p[1]);
        }
        return o;
    }

    /** What the shape turns around: its origin, or the half-block centre when it sits symmetric around it. */
    public double pivotX() { return size > 0 && Math.abs(minX + maxX) <= 1 ? (minX + maxX) / 2.0 : 0; }
    public double pivotZ() { return size > 0 && Math.abs(minZ + maxZ) <= 1 ? (minZ + maxZ) / 2.0 : 0; }

    /** A box {x0, y0, z0, x1, y1, z1} turned and mirrored like the blocks of a shape ({@link Shape#facing}); {@code back}: the other way round. */
    public static int[] turned(int[] b, double px, double pz, int facing, boolean back) {
        int[] p = new int[2], q = new int[2];
        if (!back) {
            place(b[0], b[2], px, pz, facing & 3, (facing & 4) != 0, (facing & 8) != 0, p);
            place(b[3], b[5], px, pz, facing & 3, (facing & 4) != 0, (facing & 8) != 0, q);
        } else {
            unplace(b[0], b[2], px, pz, facing, p);
            unplace(b[3], b[5], px, pz, facing, q);
        }
        return new int[]{Math.min(p[0], q[0]), b[1], Math.min(p[1], q[1]), Math.max(p[0], q[0]), b[4], Math.max(p[1], q[1])};
    }

    private static void unplace(int x0, int z0, double px, double pz, int facing, int[] out) {
        double x = x0 - px, z = z0 - pz;
        if ((facing & 8) != 0) z = -z;
        if ((facing & 4) != 0) x = -x;
        for (int t = 0; t < (facing & 3); t++) { double ox = z; z = -x; x = ox; }
        out[0] = (int) Math.floor(x + px + 0.5);
        out[1] = (int) Math.floor(z + pz + 0.5);
    }

    /** Only the blocks inside a box (both ends included). */
    public Voxels within(int[] b) {
        Voxels o = new Voxels();
        o.error = error;
        for (int i = 0; i < size; i++) {
            int x = x(i), y = y(i), z = z(i);
            if (x < b[0] || x > b[3] || y < b[1] || y > b[4] || z < b[2] || z > b[5]) continue;
            if (tags != null) o.addTagged(x, y, z, tag(i)); else o.add(x, y, z);
        }
        return o;
    }

    private static void place(int x0, int z0, double px, double pz, int turn, boolean mirrorX, boolean mirrorZ, int[] out) {
        double x = x0 - px, z = z0 - pz;
        for (int t = 0; t < turn; t++) { double nx = -z; z = x; x = nx; } // north -> east -> south -> west
        if (mirrorX) x = -x;
        if (mirrorZ) z = -z;
        out[0] = (int) Math.floor(x + px + 0.5);
        out[1] = (int) Math.floor(z + pz + 0.5);
    }

    /**
     * Single spots of this shape (before it is turned), noted while it stood one way ({@link Shape#facing}), for another way.
     * Spots the shape does not have any more stay as they are.
     */
    public java.util.Set<Long> moved(java.util.Set<Long> spots, int from, int to, int n, int dx, int dy, int dz) {
        double px = Math.abs(minX + maxX) <= 1 ? (minX + maxX) / 2.0 : 0;
        double pz = Math.abs(minZ + maxZ) <= 1 ? (minZ + maxZ) / 2.0 : 0;
        java.util.Set<Long> out = new java.util.HashSet<>(), left = new java.util.HashSet<>(spots);
        int[] p = new int[2];
        for (int k = 0; k < Math.max(1, n); k++) for (int i = 0; i < size && !left.isEmpty(); i++) {
            place(x(i), z(i), px, pz, from & 3, (from & 4) != 0, (from & 8) != 0, p);
            if (!left.remove(BlueprintModel.pack(p[0] + k * dx, y(i) + k * dy, p[1] + k * dz))) continue;
            place(x(i), z(i), px, pz, to & 3, (to & 4) != 0, (to & 8) != 0, p);
            out.add(BlueprintModel.pack(p[0] + k * dx, y(i) + k * dy, p[1] + k * dz));
        }
        out.addAll(left);
        return out;
    }

    /** The blocks repeated {@code n} times, each copy moved by (dx, dy, dz). */
    public Voxels repeated(int n, int dx, int dy, int dz) {
        if (n <= 1 || (dx == 0 && dy == 0 && dz == 0)) return this;
        Voxels o = new Voxels();
        o.error = error;
        java.util.HashSet<Long> seen = new java.util.HashSet<>();
        for (int k = 0; k < n; k++) for (int i = 0; i < size; i++) {
            int x = x(i) + k * dx, y = y(i) + k * dy, z = z(i) + k * dz;
            if (!seen.add(((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF))) continue;
            if (o.size >= 6_000_000) { o.error = "Too many blocks"; return o; }
            if (tags != null) o.addTagged(x, y, z, tag(i)); else o.add(x, y, z);
        }
        return o;
    }

    public int x(int i) { return data[3 * i]; }
    public int y(int i) { return data[3 * i + 1]; }
    public int z(int i) { return data[3 * i + 2]; }

    public int sizeX() { return size == 0 ? 0 : maxX - minX + 1; }
    public int sizeY() { return size == 0 ? 0 : maxY - minY + 1; }
    public int sizeZ() { return size == 0 ? 0 : maxZ - minZ + 1; }
}
