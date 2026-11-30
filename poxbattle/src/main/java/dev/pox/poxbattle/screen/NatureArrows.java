package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;

import java.util.function.IntSupplier;

/**
 * The two nature arrows of one stat: up (green, +10 %) and down (red, -10 %). The chosen ones are bright, the others
 * grey. Clicking calls onPlus / onMinus.
 */
public class NatureArrows extends Comp {
	final int stat;
	final IntSupplier plus, minus;
	final java.util.function.IntConsumer onPlus, onMinus;
	static final int GREEN = 0xFF34D399, RED = 0xFFEF4444;

	public NatureArrows(int stat, IntSupplier plus, IntSupplier minus, java.util.function.IntConsumer onPlus, java.util.function.IntConsumer onMinus) {
		this.stat = stat; this.plus = plus; this.minus = minus; this.onPlus = onPlus; this.onMinus = onMinus;
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		// up arrow above the down arrow
		int half = h / 2;
		boolean p = plus.getAsInt() == stat, m = minus.getAsInt() == stat;
		boolean hp = over(mx, my) && my < y + half, hm = over(mx, my) && my >= y + half;
		int pc = p ? GREEN : hp ? 0xFF6EE7B7 : Theme.TEXT_MUTED;
		int mc = m ? RED : hm ? 0xFFFCA5A5 : Theme.TEXT_MUTED;
		if (p) Gfx.box(g, x, y, w, half, 0xFF16362B, GREEN);
		if (m) Gfx.box(g, x, y + half, w, h - half, 0xFF3A1A1A, RED);
		triangle(g, x + w / 2, y + half / 2, true, pc);
		triangle(g, x + w / 2, y + half + (h - half) / 2, false, mc);
	}

	/** A small arrow (7 px wide, 4 px high) centred at (cx, cy). */
	private static void triangle(DrawContext g, int cx, int cy, boolean up, int color) {
		for (int i = 0; i < 3; i++) {
			int row = up ? cy - 1 + i : cy + 1 - i;
			Gfx.fill(g, cx - i, row, 2 * i + 1, 1, color);
		}
	}

	@Override
	public boolean click(double mx, double my, int button) {
		if (button != 0) return false;
		if (my < y + h / 2) onPlus.accept(stat); else onMinus.accept(stat);
		return true;
	}

	@Override
	public boolean interactive() { return true; }

	@Override
	public String tooltipAt(double mx, double my) {
		return my < y + h / 2 ? "Nature: raise this stat (+10 %)" : "Nature: lower this stat (-10 %)";
	}
}
