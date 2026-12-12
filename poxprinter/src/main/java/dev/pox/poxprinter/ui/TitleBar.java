package dev.pox.poxprinter.ui;

import net.minecraft.client.gui.DrawContext;

/** Top bar of a full screen: accent line on top, mod icon, mod name and a dim subtitle. Height 24. */
public class TitleBar extends Comp {
	public final String title;
	public final Icon icon;
	public String subtitle;

	public TitleBar(Icon icon, String title, String subtitle) {
		this.icon = icon;
		this.title = title;
		this.subtitle = subtitle;
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		Gfx.fill(g, x, y, w, h, Theme.PANEL);
		Gfx.fill(g, x, y + h - 1, w, 1, Theme.PANEL_BORDER);
		Gfx.fill(g, x, y, w, 1, Theme.ACCENT);
		int tx = x + 8;
		if (icon != null) {
			Gfx.icon(g, icon, x + 7, y + (h - 13) / 2, 13, Theme.WHITE, Theme.ACCENT);
			tx = x + 24;
		}
		Gfx.text(g, title, tx, y + (h - 8) / 2, Theme.WHITE);
		if (subtitle != null) Gfx.text(g, subtitle, tx + Gfx.width(title) + 8, y + (h - 8) / 2, Theme.TEXT_DIM);
	}
}
