package dev.pox.poxprinter;

import dev.pox.poxprinter.mixin.InteractionSlotInvoker;
import net.minecraft.block.Block;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import dev.pox.poxprinter.core.PoxSlots;

/**
 * The right block in the hand - on the server too. Packets with the inventory arrive late: for a moment the game can
 * show a block in a slot where the server already has another one. What the printer asked for last counts.
 * Slots the player has locked keep their items: nothing is taken out of them or put in. Blocks in a
 * locked hotbar slot are only placed, like by hand.
 */
public final class Hotbar {
	private Hotbar() {}

	/** A block asked from the inventory into this slot and not there yet (-1: none); the other slots go on printing. */
	private static int pickSlot = -1, pickTicks;
	private static Item pickItem;
	private static final int PICK_WAIT = 80;

	/** Creative: what was put into each slot last, and when (ms). */
	private static final ItemStack[] SET = new ItemStack[9];
	private static final long[] SET_AT = new long[9];

	/** When the printer used each slot last (ticks; 0: never): its own slots are the ones it refills. */
	private static final long[] USED = new long[9];
	private static long ticks;

	/** What the printer can go on with right now: these slots are not given away for another block. */
	static final java.util.Set<Item> BUSY = new java.util.HashSet<>();

	static void reset() {
		pickSlot = -1;
		pickItem = null;
		java.util.Arrays.fill(SET, null);
		java.util.Arrays.fill(USED, 0);
	}

	/** Name of the block that is on its way out of the inventory, or null. */
	static String picking() { return pickItem == null ? null : pickItem.getName().getString(); }

	public static void creativeSet(int slot, ItemStack stack) {
		if (slot < 0 || slot > 8) return;
		SET[slot] = stack.copy();
		SET_AT[slot] = System.currentTimeMillis();
	}

	static void tick(ClientPlayerEntity p) {
		ticks++;
		PlayerInventory inv = p.getInventory();
		if (p.isCreative()) {
			// an older echo of the server over what was put there since: the server has the newer one already
			long now = System.currentTimeMillis();
			for (int i = 0; i < 9; i++) {
				if (SET[i] == null) continue;
				if (now - SET_AT[i] > 3000) SET[i] = null;
				else if (!inv.getStack(i).isOf(SET[i].getItem())) inv.setStack(i, SET[i].copy());
			}
			pickSlot = -1;
			pickItem = null;
		} else if (pickItem != null && (inv.getStack(pickSlot).isOf(pickItem) || ++pickTicks > PICK_WAIT)) {
			pickItem = null;
			pickSlot = -1;
		}
	}

	/** 0 in the hand, 1 in the hotbar, 2 in the inventory (or to be taken in creative), 3 nowhere. */
	static int rank(ClientPlayerEntity p, Item item) {
		if (p.getMainHandStack().isOf(item) && usable(p, p.getInventory().selectedSlot)) return 0;
		if (slot(p, item) >= 0) return 1;
		if (pickItem == item || inHotbar(p, item)) return 2;
		return PoxSlots.freeHotbar(p.getInventory()) >= 0 && (p.isCreative() || inMain(p, item) >= 0) ? 2 : 3;
	}

	/** Why a block of rank 3 cannot be had. */
	static String missing(ClientPlayerEntity p, Block block) {
		String name = block.getName().getString();
		Item item = block.asItem();
		PlayerInventory inv = p.getInventory();
		boolean locked = false;
		for (int i = 9; i < inv.main.size(); i++) locked |= inv.getStack(i).isOf(item);
		if ((p.isCreative() || inMain(p, item) >= 0) && PoxSlots.freeHotbar(inv) < 0) return "Every hotbar slot is locked";
		return locked ? name + " only in locked slots" : "No " + name + " in the inventory";
	}

	/**
	 * Puts the block in the main hand. @return 1 in the hand, 0 asked for or not sure yet (wait), -1 not there
	 * @param pick take it out of the inventory / from creative if it has to be
	 */
	static int hold(MinecraftClient mc, Block block, boolean pick) {
		ClientPlayerEntity p = mc.player;
		ItemStack stack = new ItemStack(block);
		Item item = stack.getItem();
		if (stack.isEmpty()) return -1;
		PlayerInventory inv = p.getInventory();
		int h = p.getMainHandStack().isOf(item) && usable(p, inv.selectedSlot) ? inv.selectedSlot : slot(p, item);
		if (h >= 0) { inv.selectedSlot = h; USED[h] = ticks; return 1; }
		if (p.isCreative()) {
			if (!pick) return 0;
			h = PoxSlots.freeHotbar(inv);
			if (h < 0) return -1;
			inv.selectedSlot = h;
			inv.setStack(h, stack);                                         // (the game's own way also moves what was there, but only on this side)
			mc.interactionManager.clickCreativeStack(stack, 36 + h);
			USED[h] = ticks;
			return 1;
		}
		if (inHotbar(p, item)) return 0;                                    // the last ones of a stack, clicks still on their way
		int i = inMain(p, item);
		if (i < 0) return pickItem == item ? 0 : -1;
		if (!pick || pickItem != null) return 0;
		int v = victim(inv);
		if (v < 0) return -1;
		if (BUSY.contains(inv.getStack(v).getItem())) return 0;
		if (Clicks.openWith(v) > 0 && inv.getStack(v).isEmpty()) return 0;  // its last block may still come back
		if (PoxSlots.hotbarLocked()) {                                      // (the server's own choice could be a locked slot)
			if (!PoxSlots.swapIn(mc, i, v)) return 0;
		} else {
			// the server takes the first empty slot from the chosen one on, else the chosen one: choose it first
			inv.selectedSlot = v;
			((InteractionSlotInvoker) mc.interactionManager).poxprinter$syncSlot();
			mc.interactionManager.pickFromInventory(i);
		}
		USED[v] = ticks;
		pickSlot = v;
		pickItem = item;
		pickTicks = 0;
		return 0;
	}

	/** The slot the next block comes into: an empty one, else the one of the printer's own not used the longest; -1: all locked. */
	private static int victim(PlayerInventory inv) {
		for (int k = 0; k < 9; k++) { int i = (inv.selectedSlot + k) % 9; if (inv.getStack(i).isEmpty() && !PoxSlots.locked(i)) return i; }
		int own = -1, n = 0, other = -1;
		for (int i = 0; i < 9; i++) {
			if (PoxSlots.locked(i)) continue;
			if (USED[i] > 0) {
				n++;
				boolean busy = BUSY.contains(inv.getStack(i).getItem()), was = own >= 0 && BUSY.contains(inv.getStack(own).getItem());
				if (own < 0 || was && !busy || was == busy && USED[i] < USED[own]) own = i;
			}
			else if (other < 0 && plainBlock(inv.getStack(i))) other = i;
		}
		if (n < 4 && other >= 0) return plainBlock(inv.getStack(inv.selectedSlot)) && USED[inv.selectedSlot] == 0 && !PoxSlots.locked(inv.selectedSlot) ? inv.selectedSlot : other;
		if (own >= 0) return own;
		return PoxSlots.freeHotbar(inv);
	}

	private static boolean plainBlock(ItemStack s) {
		return s.getItem() instanceof BlockItem && !s.contains(net.minecraft.component.DataComponentTypes.FOOD) && !s.hasEnchantments();
	}

	/** Holds enough for one more click, also when the clicks on their way have taken theirs. */
	private static boolean usable(ClientPlayerEntity p, int slot) {
		if (slot == pickSlot) return false;
		if (p.isCreative()) return true;
		int n = Clicks.openWith(slot);
		return n == 0 || p.getInventory().getStack(slot).getCount() > n;
	}

	private static int slot(ClientPlayerEntity p, Item item) {
		int locked = -1;
		for (int i = 0; i < 9; i++) {
			if (!p.getInventory().getStack(i).isOf(item) || !usable(p, i)) continue;
			if (!PoxSlots.locked(i)) return i;
			if (locked < 0) locked = i;
		}
		return locked;
	}

	private static boolean inHotbar(ClientPlayerEntity p, Item item) {
		for (int i = 0; i < 9; i++) if (i != pickSlot && p.getInventory().getStack(i).isOf(item)) return true;
		return false;
	}

	private static int inMain(ClientPlayerEntity p, Item item) {
		PlayerInventory inv = p.getInventory();
		for (int i = 9; i < inv.main.size(); i++) if (inv.getStack(i).isOf(item) && !PoxSlots.locked(i)) return i;
		return -1;
	}
}
