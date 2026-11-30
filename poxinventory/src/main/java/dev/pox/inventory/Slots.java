package dev.pox.inventory;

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
	public static boolean isStorage(ScreenHandler h) {
		return h instanceof GenericContainerScreenHandler || h instanceof ShulkerBoxScreenHandler;
	}
}
