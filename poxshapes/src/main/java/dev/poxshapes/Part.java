package dev.poxshapes;

import dev.poxshapes.shape.Shape;
import dev.poxshapes.shape.Voxels;

import java.util.Arrays;

/**
 * Building a shape piece by piece: only the chosen part is shown, counted (materials, layers, progress, guide) and
 * checked, the rest waits. Nothing is cut up: the blueprint stays whole and another part can be chosen at any time.
 *
 * {@link Shape#part} holds the part the way the shape was made (before it is turned), so turning takes it along. Here
 * everything is worked out the way the shape stands: {x0, y0, z0, x1, y1, z1} from its origin, both ends included.
 */
public final class Part {
    private Part() {}

    public static final int ALL = 0, LOWER = 1, UPPER = 2, NORTH = 3, SOUTH = 4, WEST = 5, EAST = 6, OWN = 7;
    public static final String[] NAMES = {"Everything", "Lower half", "Upper half", "North half", "South half", "West half", "East half", "Own range"};

    /** The whole shape, or null while it has not been made. */
    public static int[] full(Shape s) { return s == null ? null : s.rt.full; }

    /** The chosen part inside the whole shape, or null when everything is chosen. */
    public static int[] box(Shape s) {
        if (s == null || s.part == null || s.rt.full == null) return null;
        int[] b = Voxels.turned(s.part, s.rt.pivotX, s.rt.pivotZ, s.facing(), false), f = s.rt.full;
        int[] o = new int[6];
        for (int a = 0; a < 3; a++) { o[a] = Math.max(f[a], Math.min(f[a + 3], b[a])); o[a + 3] = Math.max(o[a], Math.min(f[a + 3], b[a + 3])); }
        return o;
    }

    public static boolean on(Shape s) { return s != null && s.part != null; }

    /** Is this place of the world in the chosen part? */
    public static boolean holds(Shape s, double x, double y, double z) {
        int[] b = box(s);
        return b == null || x - s.x >= b[0] && x - s.x < b[3] + 1 && y - s.y >= b[1] && y - s.y < b[4] + 1 && z - s.z >= b[2] && z - s.z < b[5] + 1;
    }

    /** Chooses a range (null or the whole shape: everything). */
    public static void set(Shape s, int[] b) {
        int[] f = full(s);
        if (f == null) return;
        int[] was = s.part;
        if (b == null) s.part = null;
        else {
            int[] c = b.clone();
            boolean whole = true;
            for (int a = 0; a < 3; a++) {
                int lo = Math.max(f[a], Math.min(f[a + 3], Math.min(c[a], c[a + 3]))), hi = Math.max(f[a], Math.min(f[a + 3], Math.max(c[a], c[a + 3])));
                c[a] = lo; c[a + 3] = hi;
                whole &= lo == f[a] && hi == f[a + 3];
            }
            s.part = whole ? null : Voxels.turned(c, s.rt.pivotX, s.rt.pivotZ, s.facing(), true);
        }
        if (Arrays.equals(was, s.part)) return;
        ShapeManager.changed(s, true);
        ShapeManager.markDirty();
    }

    /** One of the halves. With an odd number the lower (north, west) one has the middle layer, or the other one after turning ({@code other}). */
    private static int[] half(int[] f, int choice, boolean other) {
        int[] b = f.clone();
        int a = choice <= UPPER ? 1 : choice <= SOUTH ? 2 : 0, mid = f[a] + (f[a + 3] - f[a] - (other ? 1 : 0)) / 2;
        if (choice == LOWER || choice == NORTH || choice == WEST) b[a + 3] = mid; else b[a] = Math.min(f[a + 3], mid + 1);
        return b;
    }

    public static void choose(Shape s, int choice) {
        int[] f = full(s);
        if (f == null || choice == OWN) return;
        set(s, choice == ALL ? null : half(f, choice, false));
    }

    /** Which entry of {@link #NAMES} it is now. */
    public static int choice(Shape s) {
        int[] b = box(s);
        if (b == null) return ALL;
        for (int i = LOWER; i <= EAST; i++) if (Arrays.equals(b, half(full(s), i, false)) || Arrays.equals(b, half(full(s), i, true))) return i;
        return OWN;
    }

    /** "lower half", "layers 1-20 of 60", "part of it"; empty for everything. */
    public static String label(Shape s) {
        int c = choice(s);
        if (c == ALL) return "";
        if (c != OWN) return NAMES[c].toLowerCase(java.util.Locale.ROOT);
        int[] b = box(s), f = full(s);
        if (b[0] == f[0] && b[3] == f[3] && b[2] == f[2] && b[5] == f[5]) return "layers " + (b[1] - f[1] + 1) + "-" + (b[4] - f[1] + 1) + " of " + (f[4] - f[1] + 1);
        return "part of it";
    }

    /** Along which way it is cut: 0 = x, 1 = up, 2 = z; -1 when it is cut in more than one way (or not at all). */
    private static int axis(int[] b, int[] f) {
        int r = -1;
        for (int a = 0; a < 3; a++) if (b[a] != f[a] || b[a + 3] != f[a + 3]) { if (r >= 0) return -1; r = a; }
        return r;
    }

    public static boolean canStep(Shape s) { int[] b = box(s); return b != null && axis(b, full(s)) >= 0; }

    /** The piece after this one, just as thick (after the last one the first again). */
    public static void next(Shape s) {
        int[] b = box(s), f = full(s);
        int a = b == null ? -1 : axis(b, f);
        if (a < 0) return;
        int c = choice(s);
        if (c != OWN) { choose(s, c % 2 == 1 ? c + 1 : c - 1); toast(s); return; }      // a half: the other one
        int thick = b[a + 3] - b[a] + 1;
        int[] n = b.clone();
        if (b[a + 3] >= f[a + 3]) { n[a] = f[a]; n[a + 3] = Math.min(f[a + 3], f[a] + thick - 1); if (n[a + 3] >= b[a] && b[a] > f[a]) n[a + 3] = b[a] - 1; }
        else { n[a] = b[a + 3] + 1; n[a + 3] = Math.min(f[a + 3], b[a + 3] + thick); }
        set(s, n);
        toast(s);
    }

    private static void toast(Shape s) {
        String l = label(s);
        Stats.toast(s.name + ": " + (l.isEmpty() ? "everything" : l));
    }

    /** Up to the height the player stands at. */
    public static void toHere(Shape s, int y) {
        int[] f = full(s);
        if (f == null) return;
        int[] b = box(s);
        if (b == null) b = f.clone();
        b[4] = Math.max(f[1], Math.min(f[4], y - s.y));
        if (b[1] > b[4]) b[1] = f[1];
        set(s, b);
    }
}
