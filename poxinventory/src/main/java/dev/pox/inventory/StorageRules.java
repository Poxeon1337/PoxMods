package dev.pox.inventory;

import dev.pox.inventory.ui.Gfx;
import dev.pox.inventory.ui.Icon;
import dev.pox.inventory.ui.Theme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;

import java.util.List;

/**
 * Storage rules: a container with rules (e.g. "*_ore, raw_*, @create") automatically receives every
 * matching item from the inventory when it is opened. Also draws the "changes since last visit"
 * panel next to a container.
 */
public final class StorageRules {
	private StorageRules() {}

	private static Screen doneFor;

	public static void afterRender(HandledScreen<?> s) {
		if (!Slots.isStorage(s.getScreenHandler()) || doneFor == s) return;
		if (!StorageMemory.contentsKnown(s)) return;
		doneFor = s;
		StorageMemory.Entry e = StorageMemory.target(s);
		if (!Config.autoStore || e == null || e.rules == null || e.rules.isBlank()) return;
		Patterns p = new Patterns(e.rules);
		if (p.isEmpty()) return;
		Transfers.deposit(s, p);
	}


	/** Panel left of the container: what changed since the last visit. */
	public static void drawChanges(HandledScreen<?> s, DrawContext g) {
		if (!Config.chestHistory) return;
		List<StorageMemory.Change> changes = StorageMemory.openDiff(s);
		if (changes.isEmpty()) return;
		int rows = Math.min(8, changes.size());
		int w = 118, h = 18 + rows * 12 + (changes.size() > rows ? 10 : 0) + 4;
		int x = Slots.left(s) - w - 4, y = Slots.top(s);
		if (x < 2) return; // no room
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 350);
		Gfx.box(g, x, y, w, h, 0xE617191D, Theme.PANEL_BORDER);
		Gfx.icon(g, Icon.CLOCK, x + 4, y + 4, 9, Theme.TEXT_DIM, Theme.ACCENT);
		long prev = StorageMemory.previousVisit(s);
		Gfx.text(g, "Since " + SearchScreen.age(prev), x + 16, y + 5, Theme.TEXT_DIM);
		for (int i = 0; i < rows; i++) {
			StorageMemory.Change c = changes.get(i);
			int ry = y + 18 + i * 12;
			g.getMatrices().push();
			g.getMatrices().translate(x + 4, ry, 0);
			g.getMatrices().scale(0.625f, 0.625f, 1f);
			g.drawItem(SearchScreen.stack(c.id()), 0, 0);
			g.getMatrices().pop();
			String n = (c.delta() > 0 ? "+" : "") + c.delta();
			int nw = Gfx.width(n);
			Gfx.text(g, n, x + w - 5 - nw, ry + 1, c.delta() > 0 ? Theme.GOOD : Theme.DANGER);
			Gfx.text(g, Gfx.trim(c.name(), w - 22 - nw - 8), x + 17, ry + 1, Theme.TEXT);
		}
		if (changes.size() > rows) Gfx.text(g, "+" + (changes.size() - rows) + " more", x + 17, y + 18 + rows * 12, Theme.TEXT_MUTED);
		g.getMatrices().pop();
	}
}
