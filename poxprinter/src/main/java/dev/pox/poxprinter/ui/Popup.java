package dev.pox.poxprinter.ui;

import net.minecraft.client.gui.DrawContext;

/** Window that is shown above the screen. Subclasses add their components in {@link #build(int, int)}. */
public class Popup extends Container {
	public KScreen screen;
	public String title;
	public Icon titleIcon;
	public int titleColor = Theme.TEXT;
	public int borderColor = Theme.PANEL_BORDER;
	public boolean modal = true;
	public boolean closeOnOutside = false;
	public Runnable onClosed;
	public Runnable onEnter;

	public Popup(String title) {
		this.title = title;
	}

	public void layout(int sw, int sh) {
		clear();
		build(sw, sh);
	}

	/** Set bounds and add children here. */
	protected void build(int sw, int sh) {}

	/** Centers a w*h window on the screen. */
	protected void center(int sw, int sh, int w, int h) {
		w = Math.min(w, sw - 8);
		h = Math.min(h, sh - 8);
		bounds((sw - w) / 2, (sh - h) / 2, w, h);
	}

	/** Y position below the title bar. */
	protected int contentY() {
		return y + (title == null ? 6 : 22);
	}

	public void close() {
		if (screen != null) screen.closePopup(this);
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		if (modal && screen != null) Gfx.fill(g, 0, 0, screen.width, screen.height, dev.pox.poxprinter.core.PoxBackdrop.popupScrim());
		// PoxUI (2026-11): a plate over the screen, red edge for questions about destructive actions
		Gfx.box(g, x + 2, y + 3, w, h, borderColor == Theme.DANGER ? 0xFF5C1A1A : Fx.PLATE_EDGE, borderColor == Theme.DANGER ? 0xFF5C1A1A : Fx.PLATE_EDGE);
		Gfx.box(g, x, y, w, h, Theme.PANEL, borderColor);
		if (title != null) {
			int tx = x + 8;
			if (titleIcon != null) {
				Gfx.icon(g, titleIcon, tx, y + 4, 11, titleColor, titleColor == Theme.CONFLICT ? Theme.BG : Theme.ACCENT);
				tx += 15;
			}
			Gfx.text(g, title, tx, y + 7, titleColor);
			Gfx.fill(g, x + 1, y + 18, w - 2, 1, Theme.PANEL_BORDER);
		}
		super.render(g, mx, my, delta);
	}

	@Override
	public boolean click(double mx, double my, int button) {
		return true; // clicks on empty popup space are swallowed
	}
}
