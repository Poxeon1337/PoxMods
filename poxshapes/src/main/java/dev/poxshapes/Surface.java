package dev.poxshapes;

import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;

import java.util.*;
import java.util.function.BiPredicate;

/**
 * Area tools like Building Gadgets: from the clicked face, the brush covers a square of the given size, or only the
 * connected surface (blocks in the same layer that have the clicked face free, optionally only of the same block).
 * Used by the live editor brush and by the "Surface guide" key in the normal game.
 */
public final class Surface {
    private Surface() {}

    /** Largest brush / surface size (side length) and most cells one click may cover. */
    public static final int MAX_SIZE = 64, MAX_CELLS = 16384;
    public static final int SQUARE = 0, SURFACE_SAME = 1, SURFACE_ANY = 2, MATCHING = 3;
    public static final String[] MODES = {"Square", "Surface (same block)", "Surface (any block)", "All same blocks (not connected)"};

    /** A spot counts as solid when there is a real block or a guide cube (the editor passes its guide test). */
    public interface World {
        String typeAt(int x, int y, int z);       // block id there, or null for air / nothing
        boolean free(int x, int y, int z);        // nothing there (no real block, no guide)
    }

    /** The real world (guide cubes are not counted). */
    public static World real() {
        MinecraftClient mc = MinecraftClient.getInstance();
        BlockPos.Mutable p = new BlockPos.Mutable();
        return new World() {
            public String typeAt(int x, int y, int z) {
                if (Space.world() == null) return null;
                BlockState st = Space.world().getBlockState(p.set(x, y, z));
                return st == null || st.isAir() || st.isReplaceable() ? null : net.minecraft.registry.Registries.BLOCK.getId(st.getBlock()).toString();
            }
            public boolean free(int x, int y, int z) {
                if (Space.world() == null) return false;
                BlockState st = Space.world().getBlockState(p.set(x, y, z));
                return st == null || st.isAir() || st.isReplaceable();
            }
        };
    }

    /**
     * Cells for one click on the face of block (x, y, z) with normal (nx, ny, nz).
     * {@code place}: the cells in front of the face (to build), else the clicked layer itself (to remove).
     * {@code size}: side length of the square (1 = one block).
     */
    public static List<int[]> cells(World w, int x, int y, int z, int nx, int ny, int nz, int size, int mode, boolean place) {
        int axis = nx != 0 ? 0 : ny != 0 ? 1 : 2;
        int lo = -(size - 1) / 2, hi = size / 2;
        List<int[]> out = new ArrayList<>();
        if (mode == SQUARE) {
            int[] base = place ? new int[]{x + nx, y + ny, z + nz} : new int[]{x, y, z};
            for (int a = lo; a <= hi; a++) for (int b = lo; b <= hi; b++) out.add(offset(base, axis, a, b));
            return out;
        }
        String type = w.typeAt(x, y, z);
        if (type == null) return out;
        if (mode == MATCHING) {    // every block of the same type in the area with the face free, connected or not
            for (int a = lo; a <= hi; a++) for (int b = lo; b <= hi; b++) {
                int[] c = offset(new int[]{x, y, z}, axis, a, b);
                if (!type.equals(w.typeAt(c[0], c[1], c[2])) || !w.free(c[0] + nx, c[1] + ny, c[2] + nz)) continue;
                out.add(place ? new int[]{c[0] + nx, c[1] + ny, c[2] + nz} : c);
            }
            return out;
        }
        // flood fill in the clicked layer: solid, (same block,) face side free
        ArrayDeque<int[]> q = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        q.add(new int[]{0, 0});
        seen.add(0L);
        int[] start = {x, y, z};
        while (!q.isEmpty() && out.size() < MAX_CELLS) {
            int[] ab = q.poll();
            int[] c = offset(start, axis, ab[0], ab[1]);
            String t = w.typeAt(c[0], c[1], c[2]);
            if (t == null || ((mode == SURFACE_SAME || mode == MATCHING) && !t.equals(type))) continue;
            if (!w.free(c[0] + nx, c[1] + ny, c[2] + nz)) continue;
            out.add(place ? new int[]{c[0] + nx, c[1] + ny, c[2] + nz} : c);
            // 8 neighbours: the surface also goes on over corners (diagonal blocks), like Building Gadgets
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
                int a = ab[0] + d[0], b = ab[1] + d[1];
                if (a < lo || a > hi || b < lo || b > hi) continue;
                if (seen.add(((long) a << 32) ^ (b & 0xFFFFFFFFL))) q.add(new int[]{a, b});
            }
        }
        return out;
    }

    private static int[] offset(int[] base, int axis, int a, int b) {
        return axis == 0 ? new int[]{base[0], base[1] + a, base[2] + b}
                : axis == 1 ? new int[]{base[0] + a, base[1], base[2] + b}
                : new int[]{base[0] + a, base[1] + b, base[2]};
    }

    // ------------------------------------------------------------------ normal game: "Surface guide" key
    /**
     * Looks at a block face and adds guide blocks (live edits) for the whole surface area, in the block you hold
     * (or the clicked block). Fill them by hand.
     */
    public static void guideAtCrosshair(MinecraftClient mc) {
        if (!(mc.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult bh) || bh.getType().ordinal() != 1 || mc.world == null) {
            Stats.toast("Look at a block face first");
            return;
        }
        BlockPos p = bh.getBlockPos();
        int[] n = dev.poxshapes.PlaceHint.OFF[bh.getSide().ordinal()];
        List<int[]> cells = cells(real(), p.getX(), p.getY(), p.getZ(), n[0], n[1], n[2], Settings.surfaceSize, Settings.surfaceMode, true);
        if (cells.isEmpty()) { Stats.toast("No free surface here"); return; }
        String state = null;
        if (mc.player != null && mc.player.getMainHandStack().getItem() instanceof net.minecraft.item.BlockItem bi)
            state = dev.poxshapes.render.BlockStates.toText(bi.getBlock().getDefaultState());
        if (state == null) state = dev.poxshapes.render.BlockStates.toText(mc.world.getBlockState(p));
        final String st = state;
        lastUndo = LiveEdit.batch(u -> { for (int[] c : cells) u.add(LiveEdit.add(c[0], c[1], c[2], st)); });
        Stats.toast(cells.size() + " guide blocks added  (Ctrl + same key: undo)");
        Sounds.click();
    }

    /** Undo of the last surface guide. */
    public static Runnable lastUndo;

    public static void undoLast() {
        if (lastUndo == null) { Stats.toast("Nothing to undo"); return; }
        lastUndo.run();
        lastUndo = null;
        Stats.toast("Surface guide undone");
    }
}
