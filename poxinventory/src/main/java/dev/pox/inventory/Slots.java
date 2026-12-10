package dev.pox.inventory;

import net.minecraft.client.MinecraftClient;

import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.Slot;

/** Helpers around handled screens and their slots (fields opened by the access widener). */
public final class Slots {
	private Slots() {}

	public static int left(HandledScreen<?> s) { return s.x; }
	public static int top(HandledScreen<?> s) { return s.y; }
	public static int bgWidth(HandledScreen<?> s) { return s.backgroundWidth; }
	public static int bgHeight(HandledScreen<?> s) { return s.backgroundHeight; }

	public static Slot hovered(HandledScreen<?> s) {
		return s.focusedSlot;
	}

	/** Slot under the mouse, computed like vanilla (16x16 + 1px border). */
	public static Slot at(HandledScreen<?> s, double mx, double my) {
		ScreenHandler h = s.getScreenHandler();
		for (Slot slot : h.slots) {
			if (!slot.isEnabled()) continue;
			int sx = s.x + slot.x, sy = s.y + slot.y;
			if (mx >= sx - 1 && mx < sx + 17 && my >= sy - 1 && my < sy + 17) return slot;
		}
		return null;
	}

	/** True if the mouse is inside the screen's background rectangle. */
	public static boolean insideBackground(HandledScreen<?> s, double mx, double my) {
		return mx >= s.x && my >= s.y && mx < s.x + s.backgroundWidth && my < s.y + s.backgroundHeight;
	}

	/** Slot whose centre is closest to the mouse. */
	public static Slot nearest(HandledScreen<?> s, double mx, double my) {
		Slot best = null;
		double bd = Double.MAX_VALUE;
		for (Slot slot : s.getScreenHandler().slots) {
			if (!slot.isEnabled()) continue;
			double dx = s.x + slot.x + 8 - mx, dy = s.y + slot.y + 8 - my;
			double d = dx * dx + dy * dy;
			if (d < bd) {
				bd = d;
				best = slot;
			}
		}
		return best;
	}

	/** Index in the player inventory (0-8 hotbar, 9-35 main, 36-39 armour, 40 offhand) or -1. */
	public static int playerIndex(Slot slot) {
		if (slot == null || !(slot.inventory instanceof PlayerInventory)) return -1;
		return slot.getIndex();
	}

	/** Chests, barrels, ender chests, shulker boxes and other 9-wide storage menus. */
	/** Chests, barrels, shulker boxes of the game itself. */
	public static boolean isVanillaStorage(ScreenHandler h) {
		return h instanceof GenericContainerScreenHandler || h instanceof ShulkerBoxScreenHandler;
	}

	/**
	 * Storage of the game or of other mods (bigger chests like ruby / sapphire / opal chests, backpacks ...): a screen
	 * with at least 9 plain container slots in front of the player's 36, and no crafting, smelting, trading ... screen.
	 */
	public static boolean isStorage(ScreenHandler h) {
		if (h == null) return false;
		if (isVanillaStorage(h)) return true;
		if (h instanceof net.minecraft.screen.PlayerScreenHandler || h instanceof net.minecraft.screen.AbstractRecipeScreenHandler<?, ?>
			|| h instanceof net.minecraft.screen.MerchantScreenHandler || h instanceof net.minecraft.screen.ForgingScreenHandler
			|| h instanceof net.minecraft.screen.BrewingStandScreenHandler || h instanceof net.minecraft.screen.EnchantmentScreenHandler
			|| h instanceof net.minecraft.screen.BeaconScreenHandler || h instanceof net.minecraft.screen.HorseScreenHandler
			|| h instanceof net.minecraft.screen.CrafterScreenHandler || h instanceof net.minecraft.screen.LecternScreenHandler)
			return false;
		int n = h.slots.size();
		if (n < 36 + 9) return false;
		for (int i = 0; i < n - 36; i++) {
			Slot sl = h.slots.get(i);
			if (sl.inventory instanceof PlayerInventory || sl instanceof net.minecraft.screen.slot.CraftingResultSlot
				|| sl instanceof net.minecraft.screen.slot.FurnaceOutputSlot || sl instanceof net.minecraft.screen.slot.TradeOutputSlot)
				return false;
		}
		return true;
	}

	/**
	 * A slot of the player (inventory, hotbar). In screens of other mods all slots may share one wrapper inventory:
	 * there the last 36 slots are the player's (every container screen puts them last).
	 */
	public static boolean isPlayerSlot(Slot slot) {
		if (slot == null) return false;
		if (slot.inventory instanceof PlayerInventory) return true;
		MinecraftClient mc = MinecraftClient.getInstance();
		ScreenHandler h = mc.player == null ? null : mc.player.currentScreenHandler;
		if (h == null || isVanillaStorage(h) || !isStorage(h)) return false;
		return slot.id >= h.slots.size() - 36;
	}
}
