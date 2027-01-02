package dev.pox.inventory;

import dev.pox.inventory.ui.Col;
import dev.pox.inventory.ui.Gfx;
import dev.pox.inventory.ui.Icon;
import dev.pox.inventory.ui.KScreen;
import dev.pox.inventory.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.option.GameOptions;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;

/**
 * Everything PoxInventory adds to inventory screens: the two buttons (lock mode, storage search),
 * the lock icons on locked slots and the input guards that keep locked items in place.
 */
public final class InventoryUi {
	private InventoryUi() {}

	private static final int BTN = 18, GAP = 2;

	/** Lock mode: clicks on player slots lock / unlock them instead of moving items. */
	private static boolean lockMode;
	/** Assign mode: clicks on slots assign the item in it to that slot (stock target). */
	private static boolean assignMode;
	private static Screen lockModeScreen;

	private static int hoverButton = -1;
	private static long hoverSince;

	// double click tracking (gathering items with a double click would pull them out of locked slots)
	private static Slot lastClickSlot;
	private static long lastClickTime;
	private static ItemStack lastClickStack = ItemStack.EMPTY;
	private static boolean cancelRelease;

	// ------------------------------------------------------------------ buttons

	private static final int B_LOCK = 0, B_STORAGE = 1, B_RECENT = 2, B_DEPOSIT = 3, B_RESTOCK = 4, B_LABEL = 5, B_ASSIGN = 6, B_COMPRESS = 7;

	private static boolean showButtons(HandledScreen<?> s) {
		return Config.inventoryButtons && !(s instanceof CreativeInventoryScreen);
	}

	/** Buttons shown on this screen (ids above). */
	private static int[] buttons(HandledScreen<?> s) {
		boolean storage = Slots.isStorage(s.getScreenHandler());
		java.util.List<Integer> l = new java.util.ArrayList<>(java.util.List.of(B_LOCK, B_ASSIGN, B_STORAGE, B_RECENT));
		if (storage && Config.transferButtons) {
			l.add(B_DEPOSIT);
			l.add(B_RESTOCK);
		}
		if (storage && StorageMemory.target(s) != null) l.add(B_LABEL);
		if (Config.compress && s.getScreenHandler() instanceof net.minecraft.screen.CraftingScreenHandler) l.add(B_COMPRESS);
		return l.stream().mapToInt(Integer::intValue).toArray();
	}

	/** Top-left corner of the i-th button; the container buttons get a small extra gap. */
	private static int[] buttonPos(HandledScreen<?> s, int i, int n) {
		// edges from the slots, not from the screen's declared size: screens of other mods or resource packs often
		// draw their panel narrower or wider than that, so the buttons follow what is really drawn
		int x = Slots.left(s), y = Slots.top(s), w = Slots.bgWidth(s);
		int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
		for (net.minecraft.screen.slot.Slot sl : s.getScreenHandler().slots) {
			if (!sl.isEnabled()) continue;
			minX = Math.min(minX, sl.x);
			maxX = Math.max(maxX, sl.x + 16);
		}
		if (minX <= maxX) {
			int l = x + Math.max(0, minX - 8), r = x + Math.min(w, maxX + 8);
			if (r - l >= 3 * (BTN + GAP)) {
				x = l;
				w = r - l;
			}
		}
		int pos = Config.buttonPosition;
		if ((pos == 0 || pos == 1) && y - BTN - GAP < 2) pos = pos == 0 ? 2 : 3; // no space above: use the side
		int extra = i >= 3 ? 6 : 0, extraAll = n > 3 ? 6 : 0;
		return switch (pos) {
			case 1 -> new int[] {x + w - n * (BTN + GAP) + GAP - extraAll + i * (BTN + GAP) + extra, y - BTN - GAP};
			case 2 -> new int[] {x - BTN - GAP, y + 4 + i * (BTN + GAP) + extra};
			case 3 -> new int[] {x + w + GAP, y + 4 + i * (BTN + GAP) + extra};
			default -> new int[] {x + i * (BTN + GAP) + extra, y - BTN - GAP};
		};
	}


	/** @return the button id under the mouse or -1 */
	private static int buttonAt(HandledScreen<?> s, double mx, double my) {
		if (!showButtons(s)) return -1;
		int[] ids = buttons(s);
		for (int i = 0; i < ids.length; i++) {
			int[] p = buttonPos(s, i, ids.length);
			if (mx >= p[0] && my >= p[1] && mx < p[0] + BTN && my < p[1] + BTN) return ids[i];
		}
		return -1;
	}

	private static Icon icon(int id) {
		return switch (id) {
			case B_LOCK -> Icon.LOCK;
			case B_ASSIGN -> Icon.PIN;
			case B_STORAGE -> Icon.SEARCH;
			case B_RECENT -> Icon.CLOCK;
			case B_DEPOSIT -> Icon.UPLOAD;
			case B_RESTOCK -> Icon.DOWNLOAD;
			case B_COMPRESS -> Icon.MERGE;
			default -> Icon.TAG;
		};
	}

	private static String tooltip(HandledScreen<?> s, int id) {
		return switch (id) {
			case B_ASSIGN -> (assignMode ? "Assign mode: ON" : "Assign slots") + "\nClick a slot to keep its item there,\nclick again to remove it.\nMouse wheel: target amount (Shift: 8)\nRestock fills these slots from chests.";
			case B_LOCK -> (lockMode ? "Lock mode: ON" : "Lock slots") + "\nClick slots to lock or unlock them.\nAlt + click works at any time.\nLocked: " + LockManager.count();
			case B_STORAGE -> "Storage\nAll items in chests you have opened.\nIn the world: [" + PoxInventoryClient.keyName(PoxInventoryClient.searchKey) + "]";
			case B_RECENT -> "Recent items\nItems you received or lost, farm tracker.\nIn the world: [" + PoxInventoryClient.keyName(PoxInventoryClient.recentKey) + "]";
			case B_DEPOSIT -> "Store matching\nPuts your items into this container\nif it already holds the same item.\nHotbar and locked slots stay.";
			case B_RESTOCK -> "Restock\nFills up your stacks from this container\nwith items you already carry.";
			case B_COMPRESS -> "Compress\nCrafts nuggets, ingots, redstone, wheat ...\ninto their blocks (3x3). Locked slots stay.";
			default -> {
				StorageMemory.Entry e = StorageMemory.target(s);
				String cur = e == null || e.label == null || e.label.isEmpty() ? "none" : e.label;
				yield "Container settings\nName, colour and auto-store rules.\nCurrent: " + cur + (e != null && e.rules != null && !e.rules.isBlank() ? "\nRules: " + e.rules : "");
			}
		};
	}

	private static void pressButton(HandledScreen<?> s, int id) {
		KScreen.clickSound();
		MinecraftClient mc = MinecraftClient.getInstance();
		switch (id) {
			case B_LOCK -> {
				if (!Config.lockEnabled) {
					message("Slot locking is turned off in the settings.");
					return;
				}
				lockMode = !lockMode;
				assignMode = false;
				lockModeScreen = s;
			}
			case B_ASSIGN -> {
				assignMode = !assignMode;
				lockMode = false;
				lockModeScreen = s;
			}
			case B_STORAGE, B_RECENT -> {
				lockMode = false;
				assignMode = false;
				mc.setScreen(new SearchScreen(null, id == B_STORAGE ? SearchScreen.TAB_STORAGE : SearchScreen.TAB_RECENT));
			}
			case B_DEPOSIT -> Transfers.deposit(s);
			case B_RESTOCK -> Transfers.restock(s);
			case B_COMPRESS -> Extras.compress(s);
			default -> {
				StorageMemory.Entry e = StorageMemory.target(s);
				if (e != null) mc.setScreen(new LabelScreen(e));
			}
		}
	}

	// ------------------------------------------------------------------ rendering

	public static void afterRender(Screen screen, DrawContext g, int mx, int my) {
		if (!(screen instanceof HandledScreen<?> s)) return;
		Sorter.pump();
		Transfers.pump();
		Transfers.shiftDrag(s, mx, my);
		if (lockModeScreen != screen) {
			lockMode = false;
			assignMode = false;
		}
		Extras.afterRender(s, g, mx, my);
		StorageRules.afterRender(s);
		StorageRules.drawChanges(s, g);
		SlotFinder.draw(s, g);
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 300);
		SlotPlan.draw(s, g, assignMode, mx, my);
		drawLocks(s, g, mx, my);
		g.getMatrices().pop();

		if (Sorter.running()) drawSortProgress(s, g);
		if (!showButtons(s)) return;
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 350);
		int hover = buttonAt(s, mx, my);
		int[] ids = buttons(s);
		for (int i = 0; i < ids.length; i++) {
			int id = ids[i];
			int[] p = buttonPos(s, i, ids.length);
			boolean on = (id == B_LOCK && lockMode) || (id == B_ASSIGN && assignMode) || ((id == B_DEPOSIT || id == B_RESTOCK) && Transfers.running());
			boolean hv = hover == id;
			int fill = on ? (hv ? 0xFF4C8EF7 : Theme.ACCENT) : (hv ? Theme.ROW_HOVER : Theme.PANEL);
			int border = on ? (hv ? Theme.ACCENT_LIGHT : Theme.ACCENT) : (hv ? 0xFF3C414A : Theme.PANEL_BORDER);
			Gfx.box(g, p[0], p[1], BTN, BTN, fill, border);
			int main = on || hv ? Theme.WHITE : Theme.TEXT;
			int acc = on ? Theme.WHITE : Theme.ACCENT;
			if (id == B_LABEL) {
				StorageMemory.Entry e = StorageMemory.target(s);
				if (e != null && e.color != 0) acc = e.color;
			}
			Gfx.icon(g, icon(id), p[0] + 3, p[1] + 3, 12, main, acc, on ? 0xCCFFFFFF : Theme.TEXT_MUTED);
		}
		if (hover != hoverButton) {
			hoverButton = hover;
			hoverSince = System.currentTimeMillis();
			if (hover >= 0) KScreen.hoverSound();
		}
		if (hover >= 0 && Config.tooltips && System.currentTimeMillis() - hoverSince > 450) {
			g.getMatrices().translate(0, 0, 100);
			Gfx.tooltip(g, tooltip(s, hover), mx, my, s.width, s.height);
		}
		g.getMatrices().pop();
	}

	/** Thin progress bar with "Sorting ..." under the inventory while a middle-click sort runs. */
	private static void drawSortProgress(HandledScreen<?> s, DrawContext g) {
		int x = Slots.left(s), y = Slots.top(s) + Slots.bgHeight(s) + 2, w = Slots.bgWidth(s);
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 350);
		String t = "Sorting by " + Config.SORT_ORDERS[Config.sortOrder] + "  " + Math.round(Sorter.progress() * 100) + "%";
		Gfx.box(g, x, y, w, 14, 0xE617191D, Theme.PANEL_BORDER);
		Gfx.fill(g, x + 1, y + 12, Math.round((w - 2) * Sorter.progress()), 1, Theme.ACCENT);
		Gfx.textCentered(g, t, x + w / 2, y + 3, Theme.TEXT);
		g.getMatrices().pop();
	}

	private static final java.util.Map<Integer, long[]> flashes = new java.util.HashMap<>(); // player index -> {time, locked}

	/** Sound, pop-up and a short flash on the slot when it is locked or unlocked. */
	static void lockFeedback(Slot slot, int idx, boolean locked) {
		flashes.put(idx, new long[] {System.currentTimeMillis(), locked ? 1 : 0});
		if (locked) {
			Pickups.sound("block.iron_trapdoor.close", 1.6f, 0.5f);
			Pickups.sound("block.chain.place", 1.4f, 0.4f);
		} else {
			Pickups.sound("block.iron_trapdoor.open", 1.8f, 0.45f);
		}
		if (Config.lockPopups) {
			ItemStack st = slot != null && slot.hasStack() ? slot.getStack() : null;
			String what = st != null ? st.getName().getString() : slotName(idx);
			Pickups.info(locked ? Icon.LOCK : Icon.CLOSE, st, (locked ? "Locked: " : "Unlocked: ") + what,
				locked ? Config.lockColor() : Theme.TEXT_MUTED);
		}
	}

	static String slotName(int idx) {
		if (idx >= 0 && idx <= 8) return "hotbar slot " + (idx + 1);
		if (idx >= 36 && idx <= 39) return new String[] {"boots", "leggings", "chestplate", "helmet"}[idx - 36] + " slot";
		if (idx == 40) return "offhand slot";
		return "inventory slot";
	}

	private static void drawFlash(DrawContext g, int x, int y, int idx, int color) {
		long[] f = flashes.get(idx);
		if (f == null) return;
		long age = System.currentTimeMillis() - f[0];
		if (age > 450) {
			flashes.remove(idx);
			return;
		}
		float t = age / 450f;
		int grow = Math.round(t * 5);
		int a = Math.round((1 - t) * 255);
		int c = f[1] == 1 ? color : Theme.WHITE;
		Gfx.rectOutline(g, x - 1 - grow, y - 1 - grow, 18 + grow * 2, 18 + grow * 2, (c & 0x00FFFFFF) | (a << 24));
		Gfx.fill(g, x, y, 16, 16, (c & 0x00FFFFFF) | ((a / 3) << 24));
	}

	/** Hover hint inside the item tooltip of a locked slot. */
	public static void tooltip(ItemStack stack, java.util.List<Text> lines) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!Config.lockEnabled || !Config.lockTooltip || !(mc.currentScreen instanceof HandledScreen<?> s)) return;
		Slot h = Slots.hovered(s);
		if (h == null || h.getStack() != stack) return;
		int idx = Slots.playerIndex(h);
		if (!LockManager.isLocked(idx)) return;
		lines.add(Text.literal("\u25A0 Locked slot").withColor(Config.lockColor() & 0xFFFFFF));
		lines.add(Text.literal("Alt + click to unlock").withColor(0x6B717B));
	}

	/** Lock markers on the hotbar (vanilla layout or PoxHotbar's layout, also while an inventory is open). */
	public static void renderHotbarLocks(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.options.hudHidden || !LockManager.anyLocked() || !hotbarOverlay()) return;
		int sw = mc.getWindow().getScaledWidth(), sh = mc.getWindow().getScaledHeight();
		int color = Config.lockColor();
		float[] pox = PoxHotbarCompat.layout();
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 3000); // the HUD layers below are drawn up to z ~2000
		if (pox != null) { // PoxHotbar: same transform it uses (scaled around the bottom centre)
			float scale = pox[0];
			g.getMatrices().translate(sw / 2f, sh, 0);
			g.getMatrices().scale(scale, scale, 1f);
			g.getMatrices().translate(-sw / 2f, -sh, 0);
		}
		for (int i = 0; i < 9; i++) {
			int x, y;
			if (pox != null) {
				x = sw / 2 + PoxHotbarCompat.slotX(i) + 2;
				y = sh + (int) pox[2] + 2;
			} else {
				x = sw / 2 - 90 + i * 20 + 2;
				y = sh - 16 - 3;
			}
			if (LockManager.isLocked(i)) drawLock(g, x, y, color);
			drawFlash(g, x, y, i, color);
		}
		g.getMatrices().pop();
	}

	private static boolean hotbarOverlay() {
		return Config.lockHud != 2; // markers use the vanilla hotbar positions (also used by PoxHotbar's classic style)
	}

	private static void drawLocks(HandledScreen<?> s, DrawContext g, int mx, int my) {
		if (!Config.lockEnabled) return;
		int ox = Slots.left(s), oy = Slots.top(s);
		int color = Config.lockColor();
		Slot hovered = lockMode ? Slots.at(s, mx, my) : null;
		for (Slot slot : s.getScreenHandler().slots) {
			if (!slot.isEnabled()) continue;
			int idx = Slots.playerIndex(slot);
			if (idx < 0) continue;
			int x = ox + slot.x, y = oy + slot.y;
			boolean locked = LockManager.isLocked(idx);
			if (lockMode) {
				Gfx.rectOutline(g, x - 1, y - 1, 18, 18, slot == hovered ? Theme.ACCENT_LIGHT : 0x553B82F6);
			}
			if (locked) drawLock(g, x, y, color);
			drawFlash(g, x, y, idx, color);
		}
	}

	/** Draws the lock marker of the chosen style onto a 16x16 slot at x, y. */
	public static void drawLock(DrawContext g, int x, int y, int color) {
		if (Config.lockTint) Gfx.fill(g, x, y, 16, 16, (color & 0x00FFFFFF) | 0x33000000);
		switch (Config.lockStyle) {
			case 1 -> Gfx.icon(g, Icon.LOCK, x + 2, y + 2, 12, (color & 0x00FFFFFF) | 0xAA000000, (color & 0x00FFFFFF) | 0x55000000, 0x33000000);
			case 2 -> {
				Gfx.rectOutline(g, x - 1, y - 1, 18, 18, color);
				Gfx.rectOutline(g, x, y, 16, 16, (color & 0x00FFFFFF) | 0x66000000);
			}
			case 3 -> corner(g, Icon.SHIELD, x, y, color);
			case 4 -> corner(g, Icon.PIN, x, y, color);
			case 5 -> Gfx.box(g, x + 10, y, 6, 6, color, 0xFF0E0F12);
			case 6 -> ring(g, x, y, color);
			case 7 -> {
				ring(g, x, y, color);
				ribbon(g, x, y, Config.LOCK_COLOR_VALUES[3]);
			}
			case 8 -> ribbon(g, x, y, color);
			case 9 -> {
				int a = 4;
				for (int[] c : new int[][] {{x - 1, y - 1, 1, 1}, {x + 16, y - 1, -1, 1}, {x - 1, y + 16, 1, -1}, {x + 16, y + 16, -1, -1}}) {
					int cx = c[2] > 0 ? c[0] : c[0] - a + 1, cy = c[3] > 0 ? c[1] : c[1] - a + 1;
					Gfx.fill(g, cx, c[3] > 0 ? c[1] : c[1], a, 1, color);
					Gfx.fill(g, c[0], cy, 1, a, color);
				}
			}
			case 10 -> {
				int rgb = color & 0x00FFFFFF;
				Gfx.rectOutline(g, x - 1, y - 1, 18, 18, rgb | 0xDD000000);
				Gfx.rectOutline(g, x, y, 16, 16, rgb | 0x88000000);
				Gfx.rectOutline(g, x + 1, y + 1, 14, 14, rgb | 0x44000000);
				Gfx.rectOutline(g, x + 2, y + 2, 12, 12, rgb | 0x1C000000);
			}
			case 11 -> {
				ring(g, x, y, color);
				corner(g, Icon.LOCK, x, y, color);
			}
			default -> corner(g, Icon.LOCK, x, y, color);
		}
	}

	/** Round glowing ring around the item (like a rarity ring). */
	private static void ring(DrawContext g, int x, int y, int color) {
		Gfx.icon(g, Icon.RING, x - 2, y - 2, 20, color, color, (color & 0x00FFFFFF) | 0x50000000);
	}

	/** Small bookmark ribbon in the top-left corner. */
	private static void ribbon(DrawContext g, int x, int y, int color) {
		Gfx.icon(g, Icon.RIBBON, x - 2, y - 2, 9, 0xFF0E0F12, color, Col.shade(color, 0.6f));
	}

	private static void corner(DrawContext g, Icon icon, int x, int y, int color) {
		Gfx.icon(g, icon, x + 8, y - 1, 9, Theme.WHITE, color, 0xFF0E0F12);
	}

	// ------------------------------------------------------------------ mouse input

	/** @return false to cancel the click. */
	/** Mouse wheel over an assigned slot in assign mode changes its target. */
	public static boolean allowScroll(Screen screen, double mx, double my, double h, double v) {
		if (!assignMode || !(screen instanceof HandledScreen<?> s)) return true;
		int idx = Slots.playerIndex(Slots.at(s, mx, my));
		if (idx >= 0 && SlotPlan.scroll(idx, v, Screen.hasShiftDown())) return false;
		return true;
	}

	public static boolean allowClick(Screen screen, double mx, double my, int button) {
		cancelRelease = false;
		if (!(screen instanceof HandledScreen<?> s)) return true;
		MinecraftClient mc = MinecraftClient.getInstance();

		int b = buttonAt(s, mx, my);
		if (b >= 0) {
			if (button == 0) pressButton(s, b);
			return cancel();
		}

		Slot slot = Slots.at(s, mx, my);
		int idx = Slots.playerIndex(slot);
		ScreenHandler h = s.getScreenHandler();

		if (Sorter.running() || Transfers.running()) return cancel(); // do not mix manual clicks into running clicks

		if (assignMode && idx >= 0 && (button == 0 || button == 1)) {
			SlotPlan.toggle(slot, idx);
			return cancel();
		}
		if (assignMode && button == 0 && slot == null && !Slots.insideBackground(s, mx, my)) assignMode = false;
		Extras.onClick(s, mx, my, button);

		if (Config.lockEnabled && idx >= 0 && (button == 0 || button == 1)
			&& (lockMode || (Screen.hasAltDown() && h.getCursorStack().isEmpty()))) {
			lockFeedback(slot, idx, LockManager.toggle(idx));
			return cancel();
		}
		if (lockMode && button == 0 && slot == null && !Slots.insideBackground(s, mx, my)) {
			lockMode = false; // click outside ends lock mode
		}

		if (idx >= 0 && LockManager.isLocked(idx) && button != 2) {
			message("This slot is locked (Alt + click to unlock).");
			return cancel();
		}

		if (button == 2 && Sorter.onMiddleClick(s, mx, my)) return cancel();

		// double click: vanilla gathers all matching items, also from locked slots
		long now = System.currentTimeMillis();
		boolean dbl = slot != null && slot == lastClickSlot && button == 0 && now - lastClickTime < 250;
		ItemStack prev = lastClickStack;
		lastClickSlot = slot;
		lastClickTime = now;
		lastClickStack = slot != null && slot.hasStack() ? slot.getStack().copy() : ItemStack.EMPTY;
		if (dbl && LockManager.anyLocked()) {
			if (lockedSlotHolds(h, h.getCursorStack()) || lockedSlotHolds(h, prev) || (slot.hasStack() && lockedSlotHolds(h, slot.getStack()))) {
				lastClickSlot = null;
				return cancel();
			}
		}
		return true;
	}

	public static boolean allowRelease(Screen screen, double mx, double my, int button) {
		if (cancelRelease) {
			cancelRelease = false;
			return false;
		}
		return true;
	}

	private static boolean cancel() {
		cancelRelease = true;
		return false;
	}

	private static boolean lockedSlotHolds(ScreenHandler h, ItemStack st) {
		if (st == null || st.isEmpty()) return false;
		for (Slot s : h.slots) {
			int i = Slots.playerIndex(s);
			if (i >= 0 && LockManager.isLocked(i) && s.hasStack() && ItemStack.areItemsAndComponentsEqual(s.getStack(), st)) return true;
		}
		return false;
	}

	// ------------------------------------------------------------------ keyboard input

	/** @return false to cancel the key press. */
	public static boolean allowKey(Screen screen, int key, int scan, int mods) {
		if (!(screen instanceof HandledScreen<?> s)) return true;
		MinecraftClient mc = MinecraftClient.getInstance();
		GameOptions o = mc.options;
		Slot hovered = Slots.hovered(s);
		int idx = Slots.playerIndex(hovered);

		if (PoxInventoryClient.lockKey.matchesKey(key, scan) && idx >= 0 && Config.lockEnabled) {
			lockFeedback(hovered, idx, LockManager.toggle(idx));
			return false;
		}
		if (Config.itemNotes && PoxInventoryClient.noteKey.matchesKey(key, scan) && hovered != null && hovered.hasStack()
			&& s.getScreenHandler().getCursorStack().isEmpty()) {
			mc.setScreen(new NoteScreen(s, hovered.getStack()));
			return false;
		}
		if (key == 256 && (lockMode || assignMode)) { // Esc leaves lock / assign mode first
			lockMode = false;
			assignMode = false;
			return false;
		}
		if (!LockManager.anyLocked() || hovered == null) return true;

		boolean hoveredLocked = LockManager.isLocked(idx);
		if (o.dropKey.matchesKey(key, scan) && hoveredLocked) {
			message("This slot is locked.");
			return false;
		}
		if (o.swapHandsKey.matchesKey(key, scan) && (hoveredLocked || LockManager.isLocked(40))) {
			message("This slot is locked.");
			return false;
		}
		for (int i = 0; i < 9; i++) {
			if (o.hotbarKeys[i].matchesKey(key, scan) && (hoveredLocked || LockManager.isLocked(i))) {
				message("This slot is locked.");
				return false;
			}
		}
		return true;
	}

	// ------------------------------------------------------------------ in the world (no screen open)

	private static long lastMessage;

	/** Swallows Q / F presses for locked hotbar slots before vanilla handles them (start of tick). */
	public static void startTick(MinecraftClient mc) {
		if (mc.player == null || mc.currentScreen != null || !LockManager.anyLocked()) return;
		int sel = mc.player.getInventory().selectedSlot;
		boolean blocked = false;
		if (LockManager.isLocked(sel)) {
			while (mc.options.dropKey.wasPressed()) blocked = true;
		}
		if (LockManager.isLocked(sel) || LockManager.isLocked(40)) {
			while (mc.options.swapHandsKey.wasPressed()) blocked = true;
		}
		if (blocked) message("This slot is locked.");
	}

	static void message(String s) {
		MinecraftClient mc = MinecraftClient.getInstance();
		long now = System.currentTimeMillis();
		if (mc.player == null || now - lastMessage < 600) return;
		lastMessage = now;
		mc.player.sendMessage(Text.literal(s), true);
	}

	public static void onScreenClosed(Screen screen) {
		if (screen == lockModeScreen) {
			lockMode = false;
			assignMode = false;
			lockModeScreen = null;
		}
	}
}
