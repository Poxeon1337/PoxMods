package dev.pox.poxbattle.ui;

import net.minecraft.client.gui.DrawContext;

/** Plain panel with an optional CAPS section title. */
public class Panel extends Comp {
	public String title;
	public String rightText;
	public int rightColor = Theme.TEXT_MUTED;
	/** 0, or a colour for the title strip (the title then stands on it in white). */
	public int headColor;

	public Panel(String title) {
		this.title = title;
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		Gfx.box(g, x, y, w, h, Theme.PANEL, Theme.PANEL_BORDER);
		if (title != null && headColor != 0) {
			Gfx.fill(g, x + 1, y + 1, w - 2, 17, headColor);
			Gfx.text(g, title.toUpperCase(), x + 8, y + 6, Theme.ON_COLOR);
			if (rightText != null) Gfx.textRight(g, rightText, x + w - 8, y + 6, Theme.ON_COLOR);
		} else if (title != null) {
			Gfx.text(g, title.toUpperCase(), x + 8, y + 7, Theme.TEXT_MUTED);
			if (rightText != null) Gfx.textRight(g, rightText, x + w - 8, y + 7, rightColor);
			Gfx.fill(g, x + 8, y + 17, w - 16, 1, Theme.PANEL_BORDER);
		}
	}

	/** Text label component. */
	public static class Text extends Comp {
		public String text;
		public int color;

		public Text(String text, int color) {
			this.text = text;
			this.color = color;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.text(g, Gfx.trim(text, w), x, y + (h - 8) / 2, color);
		}
	}
}
