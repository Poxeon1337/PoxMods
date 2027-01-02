package dev.poxshapes;

import dev.poxshapes.shape.Section;
import dev.poxshapes.shape.Shape;
import dev.poxshapes.shape.ShapeRuntime;
import net.minecraft.block.Block;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import dev.poxshapes.core.PoxSlots;

/**
 * Middle click on a missing blueprint block picks that block from the inventory, like on a real block:
 * hotbar slot is selected, a block elsewhere in the inventory is swapped in, creative mode gets it for free.
 * Works on any server (uses the normal pick-block packets).
 */
public final class PickBlock {
    private PickBlock() {}

    /** Runs at the start of the client tick, before Minecraft handles the key itself. */
    public static void tick(MinecraftClient mc) {
        if (mc.player == null || mc.world == null || mc.currentScreen != null || mc.options == null) return;
        if (mc.options.pickItemKey.timesPressed <= 0) return;
        Block want = target(mc);
        if (want == null) return;            // nothing of ours in front: vanilla pick block as usual
        mc.options.pickItemKey.wasPressed(); // take the press so vanilla does not pick the block behind
        pick(mc, want);
    }

    /** A missing guide block under the crosshair: shape, position and palette index (-1 = plain shape). */
    public record Target(Shape shape, int x, int y, int z, int pv) {
        public Block block() {
            return shape.rt.paletteBlocks != null && pv >= 0 && pv < shape.rt.paletteBlocks.length && shape.rt.paletteBlocks[pv] instanceof Block b ? b : null;
        }
        public net.minecraft.block.BlockState state() {
            return shape.rt.paletteStates != null && pv >= 0 && pv < shape.rt.paletteStates.length
                    && shape.rt.paletteStates[pv] instanceof net.minecraft.block.BlockState st ? st : null;
        }
    }

    /** The missing blueprint block the player looks at (nearer than the real block in the crosshair), or null. */
    static Block target(MinecraftClient mc) {
        Target t = aim(mc, true);
        return t == null ? null : t.block();
    }

    /** The missing guide block the player looks at; {@code blocksOnly}: only blueprint-like shapes with real blocks. */
    public static Target aim(MinecraftClient mc, boolean blocksOnly) {
        if (mc.player == null || mc.world == null) return null;
        ClientPlayerEntity p = mc.player;
        Vec3d eye = p.getEyePos(), dir = p.getRotationVector();
        double reach = Math.max(4.5, p.getBlockInteractionRange());
        HitResult hit = mc.crosshairTarget;
        // stop in front of the real block in the crosshair (never look into it)
        if (hit != null && hit.getType().ordinal() != 0) reach = Math.min(reach, hit.getPos().distanceTo(eye) - 0.001);  // 0 = MISS
        int[] layers = ShapeManager.layerRange();
        // voxel walk along the view ray
        int x = (int) Math.floor(eye.x), y = (int) Math.floor(eye.y), z = (int) Math.floor(eye.z);
        int sx = dir.x > 0 ? 1 : -1, sy = dir.y > 0 ? 1 : -1, sz = dir.z > 0 ? 1 : -1;
        double tdx = dir.x == 0 ? 1e30 : Math.abs(1 / dir.x), tdy = dir.y == 0 ? 1e30 : Math.abs(1 / dir.y), tdz = dir.z == 0 ? 1e30 : Math.abs(1 / dir.z);
        double tx = dir.x == 0 ? 1e30 : (dir.x > 0 ? x + 1 - eye.x : eye.x - x) * tdx;
        double ty = dir.y == 0 ? 1e30 : (dir.y > 0 ? y + 1 - eye.y : eye.y - y) * tdy;
        double tz = dir.z == 0 ? 1e30 : (dir.z > 0 ? z + 1 - eye.z : eye.z - z) * tdz;
        double t = 0;
        float half = Math.max(0.05f, Settings.cubeSize) / 2f;
        for (int i = 0; i < 64 && t <= reach; i++) {
            Target b = missingAt(mc, x, y, z, layers, blocksOnly);
            // only when the ray really touches the (maybe smaller) cube that is drawn there
            if (b != null && hitsBox(eye, dir, x + 0.5 - half, y + 0.5 - half, z + 0.5 - half, x + 0.5 + half, y + 0.5 + half, z + 0.5 + half, reach)) return b;
            if (tx < ty && tx < tz) { t = tx; x += sx; tx += tdx; }
            else if (ty < tz) { t = ty; y += sy; ty += tdy; }
            else { t = tz; z += sz; tz += tdz; }
        }
        return null;
    }

    /** Ray / box test: the box is hit in front of the player and before {@code reach}. */
    static boolean hitsBox(Vec3d o, Vec3d d, double x0, double y0, double z0, double x1, double y1, double z1, double reach) {
        double tn = 0, tf = reach;
        double[] os = {o.x, o.y, o.z}, ds = {d.x, d.y, d.z}, lo = {x0, y0, z0}, hi = {x1, y1, z1};
        for (int a = 0; a < 3; a++) {
            if (Math.abs(ds[a]) < 1e-12) { if (os[a] < lo[a] || os[a] > hi[a]) return false; continue; }
            double t1 = (lo[a] - os[a]) / ds[a], t2 = (hi[a] - os[a]) / ds[a];
            if (t1 > t2) { double q = t1; t1 = t2; t2 = q; }
            tn = Math.max(tn, t1); tf = Math.min(tf, t2);
            if (tn > tf) return false;
        }
        return true;
    }

    private static final net.minecraft.util.math.BlockPos.Mutable POS = new net.minecraft.util.math.BlockPos.Mutable();

    private static Target missingAt(MinecraftClient mc, int x, int y, int z, int[] layers, boolean blocksOnly) {
        // a real block stands there (e.g. a wrong one): that is picked the normal way
        net.minecraft.block.BlockState real = mc.world.getBlockState(POS.set(x, y, z));
        if (!real.isAir() && !ShapeManager.isDecoration(real)) return null;
        // the see-through ghost layers above / below can be picked too
        if (layers != null && (y < layers[0] - (Settings.ghostLayer ? 1 : 0) || y > layers[1] + (Settings.ghostAbove ? 1 : 0))) return null;
        for (Shape s : ShapeManager.shapes) {
            if (!ShapeManager.shown(s)) continue;
            ShapeRuntime rt = s.rt;
            if (blocksOnly && rt.paletteBlocks == null) continue;
            Section sec = rt.at(x, y, z);
            if (sec == null) continue;
            int i = Section.index(x & 15, y & 15, z & 15);
            if (!sec.has(i) || sec.isPlaced(i)) continue;
            if (layers != null && Settings.layerCatchUp && !ShapeManager.placeable(rt, x, y, z) && !ShapeManager.caughtUp(rt, x, y, z)) continue;
            int pv = sec.palAt(i) - 1;
            if (!blocksOnly) return new Target(s, x, y, z, pv);
            if (pv >= 0 && pv < rt.paletteBlocks.length && rt.paletteBlocks[pv] instanceof Block) return new Target(s, x, y, z, pv);
        }
        return null;
    }

    /** The block state a shown plan wants at a place, whatever stands there now (PoxShapesApi.plannedAt). */
    public static net.minecraft.block.BlockState plannedAt(int x, int y, int z) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return null;
        int[] layers = ShapeManager.layerRange();
        if (layers != null && (y < layers[0] || y > layers[1])) return null;
        for (Shape s : ShapeManager.shapes) {
            if (!ShapeManager.shown(s)) continue;
            ShapeRuntime rt = s.rt;
            if (rt.paletteBlocks == null) continue;
            Section sec = rt.at(x, y, z);
            if (sec == null) continue;
            int i = Section.index(x & 15, y & 15, z & 15);
            if (!sec.has(i)) continue;
            int pv = sec.palAt(i) - 1;
            if (pv < 0 || pv >= rt.paletteBlocks.length || !(rt.paletteBlocks[pv] instanceof Block)) continue;
            net.minecraft.block.BlockState st = new Target(s, x, y, z, pv).state();
            if (st != null) return st;
        }
        return null;
    }

    /** Missing plan blocks with a real block state near a point, lowest first, then nearest (PoxShapesApi). */
    public static java.util.List<dev.poxshapes.api.PoxShapesApi.Spot> missingNear(double px, double py, double pz, double radius, int max) {
        java.util.List<dev.poxshapes.api.PoxShapesApi.Spot> out = new java.util.ArrayList<>();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || ShapeManager.shapes.isEmpty() || max <= 0) return out;
        int[] layers = ShapeManager.layerRange();
        int r = (int) Math.ceil(radius), cx = (int) Math.floor(px), cy = (int) Math.floor(py), cz = (int) Math.floor(pz);
        double r2 = radius * radius;
        java.util.List<double[]> found = new java.util.ArrayList<>();
        java.util.List<net.minecraft.block.BlockState> states = new java.util.ArrayList<>();
        for (int y = cy - r; y <= cy + r; y++) {
            if (y < mc.world.getBottomY() || y >= mc.world.getTopY()) continue;
            for (int x = cx - r; x <= cx + r; x++) {
                for (int z = cz - r; z <= cz + r; z++) {
                    double dx = x + 0.5 - px, dy = y + 0.5 - py, dz = z + 0.5 - pz, d = dx * dx + dy * dy + dz * dz;
                    if (d > r2) continue;
                    Target t = missingAt(mc, x, y, z, layers, true);
                    if (t == null) continue;
                    net.minecraft.block.BlockState st = t.state();
                    if (st == null) continue;
                    found.add(new double[]{y, d, x, z, states.size()});
                    states.add(st);
                }
            }
        }
        found.sort((a, b) -> a[0] != b[0] ? Double.compare(a[0], b[0]) : Double.compare(a[1], b[1]));
        for (double[] f : found) {
            if (out.size() >= max) break;
            out.add(new dev.poxshapes.api.PoxShapesApi.Spot((int) f[2], (int) f[0], (int) f[3], states.get((int) f[4])));
        }
        return out;
    }

    /** Puts the block in the main hand. @return true if it is in the hand now (false: not there or moved this tick) */
    public static boolean select(MinecraftClient mc, Block block, boolean quiet) {
        ClientPlayerEntity p = mc.player;
        ItemStack stack = new ItemStack(block);
        if (stack.isEmpty()) return false;
        PlayerInventory inv = p.getInventory();
        ItemStack hand = p.getMainHandStack();
        if (hand != null && !hand.isEmpty() && hand.getItem() == stack.getItem()) return true;
        if (p.isCreative()) return creative(mc, inv, stack);
        int slot = inv.getSlotWithStack(stack);
        if (slot == -1) {
            if (!quiet) { Stats.toast("No " + block.getName().getString() + " in your inventory"); Sounds.danger(); }
            return false;
        }
        if (PlayerInventory.isValidHotbarIndex(slot)) { inv.selectedSlot = slot; return true; }
        fetch(mc, inv, slot);
        return false;
    }

    /** Out of the inventory into the hand, never into a slot the player has locked. */
    private static void fetch(MinecraftClient mc, PlayerInventory inv, int slot) {
        if (!PoxSlots.hotbarLocked()) { mc.interactionManager.pickFromInventory(slot); return; }
        int h = PoxSlots.freeHotbar(inv);
        if (h < 0) { Stats.toast("Every hotbar slot is locked"); Sounds.danger(); }
        else PoxSlots.swapIn(mc, slot, h);
    }

    private static boolean creative(MinecraftClient mc, PlayerInventory inv, ItemStack stack) {
        int have = inv.getSlotWithStack(stack);
        if (PlayerInventory.isValidHotbarIndex(have) || !PoxSlots.hotbarLocked()) inv.addPickBlock(stack);
        else {
            int h = PoxSlots.freeHotbar(inv);
            if (h < 0) { Stats.toast("Every hotbar slot is locked"); Sounds.danger(); return false; }
            inv.selectedSlot = h;
            inv.setStack(h, stack);
        }
        mc.interactionManager.clickCreativeStack(mc.player.getMainHandStack(), 36 + inv.selectedSlot);
        return true;
    }

    static void pick(MinecraftClient mc, Block block) {
        ClientPlayerEntity p = mc.player;
        ItemStack stack = new ItemStack(block);
        String name = block.getName().getString();
        if (stack.isEmpty()) { Stats.toast(name + " has no item"); return; }
        PlayerInventory inv = p.getInventory();
        if (p.isCreative()) {
            if (creative(mc, inv, stack)) Sounds.click();
            return;
        }
        int slot = inv.getSlotWithStack(stack);
        if (slot == -1) { Stats.toast("No " + name + " in your inventory"); Sounds.danger(); return; }
        if (PlayerInventory.isValidHotbarIndex(slot)) inv.selectedSlot = slot;
        else fetch(mc, inv, slot);
    }
}
