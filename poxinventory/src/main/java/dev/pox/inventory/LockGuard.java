package dev.pox.inventory;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;

/**
 * Locked slots against clicks that do not come through a normal mouse click on the slot: shift + drag of other mods
 * (Mouse Tweaks and the like send a shift-move for every slot the mouse passes), drop keys ... While an inventory
 * window is open, every shift-move and drop the game is about to send for a locked slot is left out. (Number-key
 * swaps are caught at the key; swaps other mods do outside windows, like a tool change, stay allowed.)
 */
public final class LockGuard {
	private LockGuard() {
	}

	private static long lastMessage;

	public static boolean blocks(int syncId, int slotId, int button, SlotActionType action, PlayerEntity player) {
		if (!Config.lockEnabled || player == null || !LockManager.anyLocked()) return false;
		if (action != SlotActionType.QUICK_MOVE && action != SlotActionType.THROW) return false;
		if (!(net.minecraft.client.MinecraftClient.getInstance().currentScreen instanceof net.minecraft.client.gui.screen.ingame.HandledScreen<?>)) return false;
		ScreenHandler h = player.currentScreenHandler;
		if (h == null || h.syncId != syncId || slotId < 0 || slotId >= h.slots.size()) return false;
		Slot slot = h.slots.get(slotId);
		int idx = Slots.playerIndex(slot);
		boolean locked = idx >= 0 && LockManager.isLocked(idx);
		if (!locked) return false;
		long now = System.currentTimeMillis();
		if (now - lastMessage > 1500) {
			lastMessage = now;
			InventoryUi.message("This slot is locked (Alt + click to unlock).");
		}
		return true;
	}
}
