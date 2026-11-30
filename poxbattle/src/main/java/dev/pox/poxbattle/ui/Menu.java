package dev.pox.poxbattle.ui;

import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Drop-down menu. Closes when clicking outside. */
public class Menu extends Popup {
	public record Item(String label, String shortcut, Runnable action, BooleanSupplier enabled, boolean separator, boolean danger) {}

	private final List<Item> items = new ArrayList<>();
	private final int anchorX, anchorY;

	public Menu(int anchorX, int anchorY) {
		super(null);
		this.anchorX = anchorX;
		this.anchorY = anchorY;
		this.modal = false;
		this.closeOnOutside = true;
	}

	public Menu item(String label, String shortcut, Runnable action) {
		items.add(new Item(label, shortcut, action, null, false, false));
		return this;
	}

	public Menu item(String label, String shortcut, Runnable action, BooleanSupplier enabled) {
		items.add(new Item(label, shortcut, action, enabled, false, false));
		return this;
	}

	public Menu danger(String label, Runnable action) {
		items.add(new Item(label, null, action, null, false, true));
		return this;
	}

	public Menu separator() {
		items.add(new Item(null, null, null, null, true, false));
		return this;
	}

	@Override
	protected void build(int sw, int sh) {
		int w = 60, hh = 4;
		for (Item it : items) {
			if (it.separator) {
				hh += 5;
				continue;
			}
			w = Math.max(w, Gfx.width(it.label) + (it.shortcut != null ? Gfx.width(it.shortcut) + 24 : 16));
			hh += 14;
		}
		int mx = Math.max(2, Math.min(anchorX, sw - w - 2));
		int my = anchorY;
		if (my + hh > sh - 2) my = Math.max(2, sh - hh - 2);
		bounds(mx, my, w, hh);
		int cy = my + 2;
		for (Item it : items) {
			if (it.separator) {
				cy += 5;
				continue;
			}
			add(new Row(this, it).bounds(mx + 1, cy, w - 2, 14));
			cy += 14;
		}
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		Gfx.box(g, x, y, w, h, Theme.PANEL, Theme.PANEL_BORDER);
		int cy = y + 2;
		for (Item it : items) {
			if (it.separator) {
				Gfx.fill(g, x + 4, cy + 2, w - 8, 1, Theme.PANEL_BORDER);
				cy += 5;
			} else {
				cy += 14;
			}
		}
		for (Comp c : children) c.render(g, mx, my, delta);
	}

	private static final class Row extends Comp {
		private final Menu menu;
		private final Item item;

		Row(Menu menu, Item item) {
			this.menu = menu;
			this.item = item;
		}

		boolean on() {
			return item.enabled == null || item.enabled.getAsBoolean();
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean en = on();
			boolean hover = en && over(mx, my);
			if (hover) Gfx.fill(g, x, y, w, h, item.danger ? Theme.DANGER_FILL : Theme.ROW_HOVER);
			int col = !en ? Theme.TEXT_MUTED : (item.danger ? (hover ? Theme.ON_COLOR : Theme.DANGER) : (hover ? Theme.WHITE : Theme.TEXT));
			Gfx.text(g, item.label, x + 6, y + 3, col);
			if (item.shortcut != null) Gfx.textRight(g, item.shortcut, x + w - 6, y + 3, Theme.TEXT_MUTED);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (!on()) return true;
			menu.close();
			if (item.action != null) item.action.run();
			return true;
		}

		@Override
		public boolean interactive() {
			return on();
		}
	}
}
