package dev.pox.inventory.ui;

import net.minecraft.client.gui.DrawContext;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/** Settings row: label on the left, current option on the right. Left click: next, right click: previous. */
public class Choice extends Comp {
	public final String label;
	private final String[] options;
	private final IntSupplier get;
	private final IntConsumer set;

	public Choice(String label, String[] options, IntSupplier get, IntConsumer set) {
		this.label = label;
		this.options = options;
		this.get = get;
		this.set = set;
	}

	public Choice desc(String d) {
		this.tooltip = d;
		return this;
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		boolean hover = over(mx, my);
		if (hover) Gfx.fill(g, x, y, w, h, Theme.ROW_HOVER);
		int i = Math.max(0, Math.min(options.length - 1, get.getAsInt()));
		String val = options[i];
		int bw = Math.max(70, Gfx.width(val) + 22), bx = x + w - bw - 2, by = y + (h - 14) / 2;
		Gfx.text(g, Gfx.trim(label, w - bw - 10), x + 4, y + (h - 8) / 2, hover ? Theme.WHITE : Theme.TEXT);
		Gfx.box(g, bx, by, bw, 14, Theme.PANEL_LIGHT, hover ? 0xFF3C414A : Theme.PANEL_BORDER);
		Gfx.textCentered(g, val, bx + bw / 2, by + 3, Theme.TEXT);
		Gfx.icon(g, Icon.DOWN, bx + bw - 10, by + 4, 7, Theme.TEXT_MUTED, Theme.TEXT_MUTED);
	}

	@Override
	public boolean click(double mx, double my, int button) {
		if (button != 0 && button != 1) return false;
		int n = options.length;
		int i = get.getAsInt();
		set.accept(((button == 0 ? i + 1 : i - 1) % n + n) % n);
		return true;
	}

	@Override
	public boolean interactive() {
		return true;
	}
}
