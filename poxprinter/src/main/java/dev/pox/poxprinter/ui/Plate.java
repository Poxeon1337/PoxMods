package dev.pox.poxprinter.ui;

import net.minecraft.client.gui.DrawContext;

/**
 * PoxUI section (2026-11): a raised plate with its name as a sunken label at the top left. Add it where the section
 * header was (same bounds, 14 high); it grows down over the components added after it in the same container, up to
 * the next plate, and lies 4 px wider on each side.
 */
public class Plate extends Comp {
	public String title;

	public Plate(String title) {
		this.title = title;
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		int bottom = y + h;
		if (holder != null) {
			boolean after = false;
			for (Comp c : holder.children) {
				if (c == this) {
					after = true;
					continue;
				}
				if (!after || !c.visible) continue;
				if (c.x + c.w <= x || c.x >= x + w) continue; // other column
				if (c.x < x - 6 || c.x + c.w > x + w + 6 || c.y < y) continue; // wider than the plate (bars, panels): not a row of it
				if (c instanceof Plate) break;
				bottom = Math.max(bottom, c.y + c.h);
			}
		}
		int px = x - 4, py = y - 2, pw = w + 8, ph = bottom - py + 4;
		Fx.raised(g, px, py, pw, ph, 2, 3, Fx.PLATE, Theme.PANEL_BORDER, Fx.PLATE_EDGE);
		if (title != null && !title.isEmpty()) Fx.plateTitle(g, title, x, y + 1);
	}
}
