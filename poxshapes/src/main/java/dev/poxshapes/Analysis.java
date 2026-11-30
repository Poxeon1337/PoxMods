package dev.poxshapes;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;

import java.util.*;

/** Counts the blocks of a marked area (A - B) by type, spread over several ticks so the game does not freeze. */
public final class Analysis {
    private Analysis() {}

    public static boolean running;
    public static int[] box;
    public static long done, total;
    /** Block id -> count of the last finished (or running) analysis. */
    public static final LinkedHashMap<String, Integer> result = new LinkedHashMap<>();
    public static final Map<String, Block> blocks = new HashMap<>();
    public static int air;
    private static final BlockPos.Mutable POS = new BlockPos.Mutable();

    public static boolean start() {
        int[] a = ShapeManager.markA, b = ShapeManager.markB;
        if (a == null || b == null) { Stats.toast("Mark two corners first (A and B)"); return false; }
        box = new int[]{Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2]), Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2])};
        total = (long) (box[3] - box[0] + 1) * (box[4] - box[1] + 1) * (box[5] - box[2] + 1);
        if (total > 64_000_000L) { Stats.toast("Area too big (max 64 million blocks)"); return false; }
        done = 0;
        air = 0;
        result.clear();
        blocks.clear();
        running = true;
        return true;
    }

    public static int progress() { return total == 0 ? 100 : (int) (done * 100 / total); }

    static void tick(MinecraftClient mc) {
        if (!running || mc.world == null) return;
        int sx = box[3] - box[0] + 1, sz = box[5] - box[2] + 1;
        long budget = 250_000;
        Map<String, Integer> tmp = new HashMap<>();
        while (budget-- > 0 && done < total) {
            long i = done++;
            int x = box[0] + (int) (i % sx), z = box[2] + (int) ((i / sx) % sz), y = box[1] + (int) (i / ((long) sx * sz));
            BlockState st = mc.world.getBlockState(POS.set(x, y, z));
            if (st.isAir()) { air++; continue; }
            Block b = st.getBlock();
            String id = Registries.BLOCK.getId(b).toString();
            blocks.putIfAbsent(id, b);
            tmp.merge(id, 1, Integer::sum);
        }
        for (Map.Entry<String, Integer> e : tmp.entrySet()) result.merge(e.getKey(), e.getValue(), Integer::sum);
        if (done >= total) {
            running = false;
            // most first
            List<Map.Entry<String, Integer>> l = new ArrayList<>(result.entrySet());
            l.sort((p, q) -> Integer.compare(q.getValue(), p.getValue()));
            result.clear();
            for (Map.Entry<String, Integer> e : l) result.put(e.getKey(), e.getValue());
            Stats.toast("Area counted: " + result.size() + " block types");
        }
    }

    public static String text() {
        StringBuilder b = new StringBuilder("Blocks in the area");
        if (box != null) b.append(" ").append(box[0]).append(' ').append(box[1]).append(' ').append(box[2]).append(" - ")
                .append(box[3]).append(' ').append(box[4]).append(' ').append(box[5]);
        b.append('\n');
        int sum = 0;
        for (Map.Entry<String, Integer> e : result.entrySet()) {
            Block bl = blocks.get(e.getKey());
            String n = bl == null ? e.getKey() : bl.getName().getString();
            b.append(String.format(Locale.US, "%,9d  %-28s %s%n", e.getValue(), n, Materials.stacks(e.getValue())));
            sum += e.getValue();
        }
        b.append(String.format(Locale.US, "Total: %,d blocks, %,d air%n", sum, air));
        return b.toString();
    }
}
