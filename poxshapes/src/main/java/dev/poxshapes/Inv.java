package dev.poxshapes;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import dev.poxshapes.core.PoxSlots;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The player's inventory: item counts, and refilling the hand when a stack of blocks runs out. */
public final class Inv {
    private Inv() {}

    private static Map<String, Integer> cache = new HashMap<>();
    private static long cacheTick = -1;
    private static long ticks;

    /** Item id ("minecraft:stone") -> count in the inventory (main, hotbar, off hand). Refreshed every few ticks. */
    public static Map<String, Integer> counts() {
        if (cacheTick == ticks) return cache;
        Map<String, Integer> m = new HashMap<>();
        ClientPlayerEntity p = MinecraftClient.getInstance().player;
        if (p != null) {
            PlayerInventory inv = p.getInventory();
            add(m, inv.main);
            add(m, inv.offHand);
        }
        cache = m;
        cacheTick = ticks;
        return m;
    }

    private static void add(Map<String, Integer> m, List<ItemStack> l) {
        if (l == null) return;
        for (ItemStack st : l) {
            if (st == null || st.isEmpty()) continue;
            m.merge(Registries.ITEM.getId(st.getItem()).toString(), st.getCount(), Integer::sum);
        }
    }

    /** How many of a block's item the player has. */
    public static int count(net.minecraft.block.Block b) {
        if (b == null) return 0;
        Item it = b.asItem();
        if (it == null) return 0;
        return counts().getOrDefault(Registries.ITEM.getId(it).toString(), 0);
    }

    // ------------------------------------------------------------------ auto refill
    private static Item lastItem;
    private static int lastSlot = -1, lastCount;
    /** refill that waits until the use key is let go (slabs etc.), null = none */
    private static Item pendingItem;
    private static int pendingSlot = -1;

    /**
     * Blocks that merge with the same block when placed onto it (slab -> double slab, snow layers, candles ...).
     * Refilling them while the use key is still held would place the next one onto the last one.
     */
    private static boolean mergesWhenPlacedOnItself(Item it) {
        if (!(it instanceof BlockItem bi)) return false;
        net.minecraft.block.Block b = bi.getBlock();
        return b instanceof net.minecraft.block.SlabBlock || b instanceof net.minecraft.block.SnowBlock
            || b instanceof net.minecraft.block.CandleBlock || b instanceof net.minecraft.block.SeaPickleBlock
            || b instanceof net.minecraft.block.TurtleEggBlock || b instanceof net.minecraft.block.FlowerbedBlock;
    }

    /** After refilling a slab-like block: placements that would merge into the same block are blocked for a moment. */
    private static Item guardItem;
    private static long guardUntil;
    private static final long GUARD_MS = 1500;

    /**
     * Fast clicking (spam clicks) goes on while the refill reaches the server: the next click can land on the slab
     * that was just put down and make a double slab. Called from UseBlockCallback on the client: true = cancel.
     */
    public static boolean blockMerge(net.minecraft.entity.player.PlayerEntity p, net.minecraft.world.World w,
                                     net.minecraft.util.Hand hand, net.minecraft.util.hit.BlockHitResult hit) {
        if (!Settings.refillGuard || guardItem == null || !w.isClient) return false;
        if (System.currentTimeMillis() > guardUntil) { guardItem = null; return false; }
        ItemStack st = p.getStackInHand(hand);
        if (st.isEmpty() || st.getItem() != guardItem || !(guardItem instanceof BlockItem bi)) return false;
        net.minecraft.item.ItemPlacementContext ctx = new net.minecraft.item.ItemPlacementContext(p, hand, st, hit);
        // the position the block would go to already holds the same block: placing would merge (double slab ...)
        return w.getBlockState(ctx.getBlockPos()).getBlock() == bi.getBlock();
    }

    private static void refill(MinecraftClient mc, PlayerInventory inv, Item item) {
        if (mergesWhenPlacedOnItself(item)) {
            guardItem = item;
            guardUntil = System.currentTimeMillis() + GUARD_MS;
        }
        List<ItemStack> main = inv.main;
        for (int i = 9; i < main.size(); i++) {
            ItemStack st = main.get(i);
            if (st != null && !st.isEmpty() && st.getItem() == item && !PoxSlots.locked(i)) {
                // back into the slot that ran empty: with locked slots the game's own pick could choose another one
                if (!PoxSlots.hotbarLocked()) mc.interactionManager.pickFromInventory(i);
                else if (!PoxSlots.swapIn(mc, i, inv.selectedSlot)) return;
                Stats.toast("Refilled: " + st.getName().getString());
                break;
            }
        }
    }

    /** Hand stack at or below this count while placing: the full stack from the inventory is swapped in. */
    private static final int EARLY_AT = 4;
    private static long earlyWait;

    /**
     * Swaps a fuller stack of exactly the same block from the inventory (rows 2-4) into the selected hotbar slot
     * before the hand runs empty. The hand never is empty, so fast clicks never hit a gap (no double slab).
     */
    private static boolean refillEarly(MinecraftClient mc, ClientPlayerEntity p, ItemStack hand, int slot) {
        long now = System.currentTimeMillis();
        if (now < earlyWait) return false;
        List<ItemStack> main = p.getInventory().main;
        int best = -1, bestCount = hand.getCount() + EARLY_AT;
        for (int i = 9; i < main.size(); i++) {
            ItemStack st = main.get(i);
            if (st != null && st.getCount() > bestCount && ItemStack.areItemsAndComponentsEqual(st, hand) && !PoxSlots.locked(i)) {
                best = i;
                bestCount = st.getCount();
            }
        }
        if (best < 0) return topUp(mc, p, hand, slot, now);
        // inventory slots 9-35 have the same index in the player's own screen handler; SWAP with hotbar button = slot
        mc.interactionManager.clickSlot(p.playerScreenHandler.syncId, best, slot,
                net.minecraft.screen.slot.SlotActionType.SWAP, p);
        earlyWait = now + 400; // until the server has answered
        leftoverSlot = best;     // the few blocks that were in the hand are now there: gather them up next
        leftoverAt = now + 150;
        Stats.toast("Refilled: " + main.get(slot).getName().getString());
        return true;
    }

    /**
     * No fuller stack left (e.g. only the small rests of earlier refills): those rests are put onto the hand stack,
     * so the hand still does not run empty while blocks of this kind are left in the inventory.
     */
    private static boolean topUp(MinecraftClient mc, ClientPlayerEntity p, ItemStack hand, int slot, long now) {
        if (!p.playerScreenHandler.getCursorStack().isEmpty()) return false;
        List<ItemStack> main = p.getInventory().main;
        int from = -1;
        for (int i = 9; i < main.size(); i++) {
            ItemStack st = main.get(i);
            if (st != null && !st.isEmpty() && ItemStack.areItemsAndComponentsEqual(st, hand) && !PoxSlots.locked(i)
                    && (from < 0 || st.getCount() > main.get(from).getCount())) from = i;
        }
        if (from < 0) return false;
        int syncId = p.playerScreenHandler.syncId;
        net.minecraft.screen.slot.SlotActionType pick = net.minecraft.screen.slot.SlotActionType.PICKUP;
        mc.interactionManager.clickSlot(syncId, from, 0, pick, p);              // the rest onto the cursor
        mc.interactionManager.clickSlot(syncId, handlerId(slot), 0, pick, p);   // onto the hand stack
        if (!p.playerScreenHandler.getCursorStack().isEmpty())
            mc.interactionManager.clickSlot(syncId, from, 0, pick, p);          // what did not fit goes back
        earlyWait = now + 400;
        return true;
    }

    private static int leftoverSlot = -1;
    private static long leftoverAt;

    /** Screen handler slot id of a player inventory index (hotbar 0-8 -> 36-44, rows 9-35 stay). */
    private static int handlerId(int index) {
        return index < 9 ? 36 + index : index;
    }

    /**
     * After an early refill the old hand rest (1-4 blocks) lies alone in the inventory: it is put onto another
     * not full stack of the same block (the fullest one; else the hand), so the blocks stay together in one slot.
     */
    private static void gatherLeftover(MinecraftClient mc, ClientPlayerEntity p) {
        int from = leftoverSlot;
        leftoverSlot = -1;
        if (mc.currentScreen != null || !p.playerScreenHandler.getCursorStack().isEmpty()) return;
        List<ItemStack> main = p.getInventory().main;
        ItemStack rest = main.get(from);
        if (rest.isEmpty() || rest.getCount() >= rest.getMaxCount()) return;
        int target = -1, best = -1;
        for (int i = 0; i < 36; i++) {
            if (i == from || PoxSlots.locked(i) && i != p.getInventory().selectedSlot) continue;
            ItemStack st = main.get(i);
            if (st.isEmpty() || st.getCount() >= st.getMaxCount() || !ItemStack.areItemsAndComponentsEqual(st, rest)) continue;
            // the hand only if nothing else fits (it stays the stack you build with)
            int score = (i == p.getInventory().selectedSlot ? 0 : 1000) + st.getCount();
            if (score > best) { best = score; target = i; }
        }
        if (target < 0) return;
        int syncId = p.playerScreenHandler.syncId;
        net.minecraft.screen.slot.SlotActionType pick = net.minecraft.screen.slot.SlotActionType.PICKUP;
        mc.interactionManager.clickSlot(syncId, handlerId(from), 0, pick, p);   // rest onto the cursor
        mc.interactionManager.clickSlot(syncId, handlerId(target), 0, pick, p); // onto the other stack
        if (!p.playerScreenHandler.getCursorStack().isEmpty())
            mc.interactionManager.clickSlot(syncId, handlerId(from), 0, pick, p); // what did not fit goes back
    }

    /** May this block be refilled: always, or only when a guide near the player needs it (setting). */
    private static boolean mayRefill(ClientPlayerEntity p, Item item) {
        if (!Settings.autoRefill) return false;
        if (!Settings.refillGuides) return true;
        for (dev.poxshapes.shape.Shape s : ShapeManager.shapes) {
            var rt = s.rt;
            if (!ShapeManager.shown(s) || rt.total == 0) continue;
            double x = p.getX(), y = p.getY(), z = p.getZ(), r = 24;
            if (x < rt.minX - r || x > rt.maxX + r || y < rt.minY - r || y > rt.maxY + r || z < rt.minZ - r || z > rt.maxZ + r) continue;
            if (rt.paletteBlocks == null || rt.paletteAny) return true;       // built from whatever you like
            for (Object b : rt.paletteBlocks) if (b instanceof net.minecraft.block.Block q && dev.poxshapes.route.Tools.item(q) == item) return true;
        }
        return false;
    }

    static void tick(MinecraftClient mc) {
        ticks++;    // counts() is worked out at most once per tick
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.interactionManager == null) { lastItem = null; pendingItem = null; return; }
        PlayerInventory inv = p.getInventory();
        ItemStack hand = p.getMainHandStack();
        int slot = inv.selectedSlot;
        boolean handEmpty = hand == null || hand.isEmpty();
        if (leftoverSlot >= 0 && System.currentTimeMillis() >= leftoverAt) {
            if (!p.isCreative()) gatherLeftover(mc, p);
            else leftoverSlot = -1;
        }
        if (Settings.refillEarly && !handEmpty && !p.isCreative() && mc.currentScreen == null
                && slot == lastSlot && hand.getItem() == lastItem && hand.getCount() < lastCount
                && hand.getCount() <= EARLY_AT && hand.getItem() instanceof BlockItem && mayRefill(p, hand.getItem())) {
            refillEarly(mc, p, hand, slot);
        }
        if (pendingItem != null) {
            // waiting for the use key to be released; give up when the player switched slot or took something else
            if (!Settings.autoRefill || slot != pendingSlot || !handEmpty || p.isCreative()) pendingItem = null;
            else if (!mc.options.useKey.isPressed() && mc.currentScreen == null) {
                refill(mc, inv, pendingItem);
                pendingItem = null;
            }
        } else if (!p.isCreative() && mc.currentScreen == null && slot == lastSlot && lastItem != null
                && handEmpty && lastCount <= 2 && lastItem instanceof BlockItem && mayRefill(p, lastItem)) {
            // the stack in the hand was used up: bring the next one of the same block
            if (mergesWhenPlacedOnItself(lastItem) && mc.options.useKey.isPressed()) {
                pendingItem = lastItem;   // e.g. slabs: no double slab by accident, refill once the key is let go
                pendingSlot = slot;
            } else refill(mc, inv, lastItem);
        }
        lastSlot = slot;
        lastItem = handEmpty ? null : hand.getItem();
        lastCount = handEmpty ? 0 : hand.getCount();
    }
}
