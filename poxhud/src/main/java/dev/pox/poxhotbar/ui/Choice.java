package dev.pox.poxhotbar.ui;

import net.minecraft.client.gui.DrawContext;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/** Settings row with a value picker on the right: "<  Value  >". Click cycles forward, right click / left arrow back. */
public class Choice extends Comp {
	public final String label;
	public final String[] values;
	private final IntSupplier get;
	private final IntConsumer set;

	public Choice(String label, String[] values, IntSupplier get, IntConsumer set) {
		this.label = label;
		this.values = values;
		this.get = get;
		this.set = set;
	}

	public Choice desc(String d) {
		this.tooltip = d;
		return this;
	}

	private int bw() {
		int m = 0;
		for (String v : values) m = Math.max(m, Gfx.width(v));
		return m + 28;
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		boolean hover = over(mx, my);
		if (hover) Gfx.fill(g, x, y, w, h, Theme.ROW_HOVER);
		Gfx.text(g, Gfx.trim(label, w - bw() - 10), x + 4, y + (h - 8) / 2, hover ? Theme.WHITE : Theme.TEXT);
		int bw = bw(), bx = x + w - bw - 2, by = y + (h - 14) / 2;
		Gfx.box(g, bx, by, bw, 14, Theme.PANEL_LIGHT, hover ? Theme.ACCENT : Theme.PANEL_BORDER);
		int i = Math.floorMod(get.getAsInt(), values.length);
		Gfx.text(g, "<", bx + 4, by + 3, Theme.TEXT_MUTED);
		Gfx.textRight(g, ">", bx + bw - 4, by + 3, Theme.TEXT_MUTED);
		Gfx.textCentered(g, values[i], bx + bw / 2, by + 3, Theme.ACCENT_LIGHT);
	}

	@Override
	public boolean click(double mx, double my, int button) {
		int bw = bw(), bx = x + w - bw - 2;
		boolean back = button == 1 || (button == 0 && mx < bx + bw / 3.0 && mx >= bx);
		if (button != 0 && button != 1) return false;
		set.accept(Math.floorMod(get.getAsInt() + (back ? -1 : 1), values.length));
		return true;
	}

	@Override
	public boolean interactive() {
		return true;
	}
}
