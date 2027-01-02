package dev.pox.poxprinter.core;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.IntPredicate;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.slot.SlotActionType;

/**
 * Inventory slots the player has locked, shared through {@link Share}. The mod with the locks registers them, every mod that
 * moves items by itself asks here first: it never takes something out of a locked slot and never puts something in.
 * Slots are player inventory indexes: 0-8 hotbar, 9-35 rows, 36-39 armour, 40 off hand.
 */
public final class PoxSlots {
	private PoxSlots() {}

	private static final List<IntPredicate> LOCKS = Share.get("poxmods:locked_slots/v1", CopyOnWriteArrayList::new);

	/** @param locked true for a slot the player has locked */
	public static void register(IntPredicate locked) {
		if (locked != null) LOCKS.add(locked);
	}

	public static boolean locked(int slot) {
		for (IntPredicate l : LOCKS) {
			try {
				if (l.test(slot)) return true;
			} catch (Throwable t) {
				// a broken lock list must not stop the others
			}
		}
		return false;
	}

	/** Any of the nine hotbar slots is locked. */
	public static boolean hotbarLocked() {
		for (int i = 0; i < 9; i++) if (locked(i)) return true;
		return false;
	}

	/**
	 * The hotbar slot for something out of the inventory: the game's own choice from the selected slot on (an empty one, then
	 * one without enchantments, then any), but never a locked one. @return -1 when all nine are locked
	 */
	public static int freeHotbar(PlayerInventory inv) {
		for (int round = 0; round < 3; round++) {
			for (int k = 0; k < 9; k++) {
				int i = (inv.selectedSlot + k) % 9;
				if (locked(i)) continue;
				if (round == 2 || (round == 0 ? inv.main.get(i).isEmpty() : !inv.main.get(i).hasEnchantments())) return i;
			}
		}
		return -1;
	}

	/**
	 * Swaps a stack of the rows (9-35) with exactly this hotbar slot and selects it. (The game's own pick leaves the slot to the
	 * server, which knows no locks.) Only without an open window. @return false when nothing was done
	 */
	public static boolean swapIn(MinecraftClient mc, int from, int hotbar) {
		ClientPlayerEntity p = mc.player;
		if (p == null || mc.interactionManager == null || from < 9 || from > 35 || hotbar < 0 || hotbar > 8) return false;
		if (p.currentScreenHandler != p.playerScreenHandler || !p.playerScreenHandler.getCursorStack().isEmpty()) return false;
		// the rows have the same numbers in the player's own window
		mc.interactionManager.clickSlot(p.playerScreenHandler.syncId, from, hotbar, SlotActionType.SWAP, p);
		p.getInventory().selectedSlot = hotbar;
		return true;
	}
}
