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
		// shift-moves only in open windows; drops always (also when a window is just closing)
		if (action == SlotActionType.QUICK_MOVE
			&& !(net.minecraft.client.MinecraftClient.getInstance().currentScreen instanceof net.minecraft.client.gui.screen.ingame.HandledScreen<?>)) return false;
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

	/** Q on a locked hotbar slot (checked when the game really drops, so the timing of keys does not matter). */
	public static boolean blocksSelectedDrop() {
		if (!Config.lockEnabled || !LockManager.anyLocked()) return false;
		net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
		if (mc.player == null) return false;
		if (!LockManager.isLocked(mc.player.getInventory().selectedSlot)) return false;
		tell();
		return true;
	}

	/** Drop and hand-swap requests for a locked slot, whoever sends them. */
	public static boolean blocksPacket(net.minecraft.network.packet.Packet<?> packet) {
		if (!(packet instanceof net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket p)) return false;
		if (!Config.lockEnabled || !LockManager.anyLocked()) return false;
		net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
		if (mc.player == null) return false;
		int sel = mc.player.getInventory().selectedSlot;
		boolean locked = switch (p.getAction()) {
			case DROP_ITEM, DROP_ALL_ITEMS -> LockManager.isLocked(sel);
			case SWAP_ITEM_WITH_OFFHAND -> LockManager.isLocked(sel) || LockManager.isLocked(40);
			default -> false;
		};
		if (locked) tell();
		return locked;
	}

	private static void tell() {
		long now = System.currentTimeMillis();
		if (now - lastMessage > 1500) {
			lastMessage = now;
			InventoryUi.message("This slot is locked.");
		}
	}
}
