package dev.poxshapes;

import dev.poxshapes.render.BlockStates;
import dev.poxshapes.shape.Blueprint;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

import java.util.*;

/**
 * Watches the blocks the player places and breaks (client side: after a click, the spot is checked for a few
 * ticks). Used by the mirror helper (the mirrored block appears as a guide block) and by the recording mode
 * (everything built while recording becomes a blueprint).
 */
public final class BuildWatch {
    private BuildWatch() {}

    // ------------------------------------------------------------------ detection
    private record Pending(int x, int y, int z, BlockState before, int ticks) {}
    private static final List<Pending> pending = new ArrayList<>();
    private static final BlockPos.Mutable POS = new BlockPos.Mutable();
    private static boolean useWasDown, attackWasDown;

    /** Runs at the start of the client tick (before Minecraft handles the clicks). */
    public static void tick(MinecraftClient mc) {
        if (mc.world == null || mc.player == null) { pending.clear(); return; }
        boolean active = Settings.mirrorOn || recording;
        if (active && mc.currentScreen == null) {
            boolean use = mc.options.useKey.isPressed(), attack = mc.options.attackKey.isPressed();
            if (use || mc.options.useKey.timesPressed > 0) watchCrosshair(mc, true);
            if (attack) watchCrosshair(mc, false);
            useWasDown = use; attackWasDown = attack;
        }
        // check the watched spots
        for (Iterator<Pending> it = pending.iterator(); it.hasNext(); ) {
            Pending p = it.next();
            BlockState now = mc.world.getBlockState(POS.set(p.x, p.y, p.z));
            if (now != p.before) {
                it.remove();
                boolean wasEmpty = p.before.isAir() || p.before.isReplaceable();
                boolean isEmpty = now.isAir() || now.isReplaceable();
                if (wasEmpty && !isEmpty) placed(p.x, p.y, p.z, now);
                else if (!wasEmpty && isEmpty) broken(p.x, p.y, p.z);
                else if (!isEmpty) placed(p.x, p.y, p.z, now);
            }
        }
        for (int i = pending.size() - 1; i >= 0; i--) {
            Pending p = pending.get(i);
            if (p.ticks <= 0) pending.remove(i); else pending.set(i, new Pending(p.x, p.y, p.z, p.before, p.ticks - 1));
        }
        if (recording && recCount != recPositions.size()) recCount = recPositions.size();
    }

    private static void watchCrosshair(MinecraftClient mc, boolean use) {
        HitResult hit = mc.crosshairTarget;
        if (!(hit instanceof BlockHitResult bh) || hit.getType().ordinal() != 1) return;   // 1 = BLOCK
        BlockPos p = bh.getBlockPos();
        watch(mc, p.getX(), p.getY(), p.getZ(), 30);
        if (use) {
            int[] o = OFF[bh.getSide().ordinal()];
            watch(mc, p.getX() + o[0], p.getY() + o[1], p.getZ() + o[2], 8);
        }
    }

    private static final int[][] OFF = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    private static void watch(MinecraftClient mc, int x, int y, int z, int ticks) {
        for (int i = 0; i < pending.size(); i++) {
            Pending p = pending.get(i);
            if (p.x == x && p.y == y && p.z == z) { pending.set(i, new Pending(x, y, z, p.before, Math.max(p.ticks, ticks))); return; }
        }
        if (pending.size() > 64) return;
        pending.add(new Pending(x, y, z, mc.world.getBlockState(POS.set(x, y, z)), ticks));
    }

    /** A block will be placed here by a mod (not by hand); public for add-ons. */
    public static void expect(int x, int y, int z) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if ((Settings.mirrorOn || recording) && mc.world != null) watch(mc, x, y, z, 10);
    }

    private static void placed(int x, int y, int z, BlockState st) {
        if (recording) record(x, y, z, st);
        if (Settings.mirrorOn) mirror(x, y, z, st);
    }

    private static void broken(int x, int y, int z) {
        if (recording) record(x, y, z, null);
    }

    // ------------------------------------------------------------------ mirror helper
    /** Mirrored block positions of a placed block become guide blocks (in the "Live edits" shape). */
    static void mirror(int x, int y, int z, BlockState st) {
        if (LiveEdit.liveAt(x, y, z) >= 0) return;          // placed into a mirrored guide block: nothing new
        MinecraftClient mc = MinecraftClient.getInstance();
        for (Mirror.Image im : Mirror.images(x, z)) {
            BlockState real = mc.world.getBlockState(POS.set(im.x(), y, im.z()));
            BlockState want = BlockStates.transform(st, im.turn(), im.flipX(), im.flipZ());
            if (real == want) continue;
            LiveEdit.add(im.x(), y, im.z(), BlockStates.toText(want));
        }
    }

    // ------------------------------------------------------------------ recording
    public static boolean recording;
    public static String recName = "";
    public static int recCount;
    /** Box around everything recorded so far (x0, y0, z0, x1, y1, z1), or null. */
    public static int[] recBox;
    /** Place and block, as it was put down. */
    private static final LinkedHashMap<Long, BlockState> recPositions = new LinkedHashMap<>();
    private static String recDim = "";

    public static void startRecording(String name) {
        recPositions.clear();
        recBox = null;
        recCount = 0;
        recName = name == null || name.isBlank() ? "Recorded build" : name.trim();
        recDim = ShapeManager.currentDim();
        recording = true;
        Stats.toast("Recording: build now");
    }

    public static void cancelRecording() {
        recording = false;
        recPositions.clear();
        recBox = null;
        recCount = 0;
        Stats.toast("Recording cancelled");
    }

    /** {@code st}: the block that is there now, null when it was broken. */
    static void record(int x, int y, int z, BlockState st) {
        if (!recDim.equals(ShapeManager.currentDim())) return;
        long k = ShapeManager.wk(x, y, z);
        if (st != null) recPositions.put(k, st); else recPositions.remove(k);
        recCount = recPositions.size();
        recBox = null;
        for (long q : recPositions.keySet()) {
            int qx = ShapeManager.wkx(q), qy = ShapeManager.wky(q), qz = ShapeManager.wkz(q);
            if (recBox == null) recBox = new int[]{qx, qy, qz, qx, qy, qz};
            else {
                recBox[0] = Math.min(recBox[0], qx); recBox[1] = Math.min(recBox[1], qy); recBox[2] = Math.min(recBox[2], qz);
                recBox[3] = Math.max(recBox[3], qx); recBox[4] = Math.max(recBox[4], qy); recBox[5] = Math.max(recBox[5], qz);
            }
        }
    }

    /** The world is left: what was recorded so far is saved. */
    static void leave() {
        pending.clear();
        if (recording) stopRecording();
    }

    /** Saves everything placed while recording as a blueprint: as it stands in the world now, far away as it was put down. */
    public static void stopRecording() {
        recording = false;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (recPositions.isEmpty()) { Stats.toast("Nothing recorded"); recBox = null; return; }
        boolean here = mc.world != null && ShapeManager.worldKey != null && recDim.equals(ShapeManager.currentDim());
        Blueprint.Builder b = new Blueprint.Builder();
        int n = 0;
        for (Map.Entry<Long, BlockState> e : recPositions.entrySet()) {
            long k = e.getKey();
            int x = ShapeManager.wkx(k), y = ShapeManager.wky(k), z = ShapeManager.wkz(k);
            BlockState st = here && mc.world.isChunkLoaded(x >> 4, z >> 4) ? mc.world.getBlockState(POS.set(x, y, z)) : e.getValue();
            if (st.isAir()) continue;
            int col = 0;
            try { col = st.getMapColor(null, null).color; } catch (Exception ignored) {}
            b.add(x, y, z, BlockStates.toText(st), col);
            n++;
        }
        if (n == 0) { Stats.toast("Nothing recorded"); recBox = null; return; }
        int[] bx = recBox;
        String name = recName;
        List<String> have = Blueprint.names();
        for (int i = 2; have.contains(name); i++) name = recName + " (" + i + ")";
        try {
            Blueprint bp = b.build(name, Math.floorDiv(bx[0] + bx[3], 2), Math.floorDiv(bx[2] + bx[5], 2));
            Blueprint.save(bp);
            Stats.toast("Saved blueprint \"" + name + "\" (" + n + " blocks)");
        } catch (Exception e) {
            Stats.toast("Could not save the recording");
        }
        recPositions.clear();
        recBox = null;
        recCount = 0;
    }
}
