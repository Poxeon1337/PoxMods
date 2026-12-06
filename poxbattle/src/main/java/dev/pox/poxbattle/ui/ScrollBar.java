package dev.pox.poxbattle.ui;

import net.minecraft.client.gui.DrawContext;

/**
 * The scroll bar of a self-drawn list: a thin bar at the right edge that gets wider under the mouse and can be
 * grabbed and dragged; a click beside the bar jumps there. The owner keeps the scroll value and passes its own
 * bounds (x, y, w, h = the visible part) and the height of the whole content.
 */
public final class ScrollBar {
	/** Width of the strip at the right edge that reacts to the mouse. */
	public static final int ZONE = 6;
	private boolean dragging;
	private double grab;

	public boolean dragging() { return dragging; }

	private static int barH(int h, int contentH) { return Math.max(12, (int) ((long) h * h / Math.max(1, contentH))); }

	private static boolean inZone(double mx, double my, int x, int y, int w, int h) {
		return mx >= x + w - ZONE && mx < x + w && my >= y && my < y + h;
	}

	public void draw(DrawContext g, int mx, int my, int x, int y, int w, int h, int contentH, double scroll) {
		if (contentH <= h) { dragging = false; return; }
		int bh = barH(h, contentH), by = y + (int) ((h - bh) * scroll / (contentH - h));
		boolean hot = dragging || inZone(mx, my, x, y, w, h);
		if (hot) Gfx.fill(g, x + w - 4, y, 4, h, Theme.PANEL);
		Gfx.fill(g, x + w - (hot ? 4 : 2), by, hot ? 4 : 2, bh, dragging ? Theme.ACCENT : hot ? Theme.TEXT_MUTED : Theme.PANEL_BORDER);
	}

	/** A left click: true when it hit the bar's strip (the owner then uses {@link #scroll} for the new value). */
	public boolean click(double mx, double my, int x, int y, int w, int h, int contentH, double scroll) {
		if (contentH <= h || !inZone(mx, my, x, y, w, h)) return false;
		int bh = barH(h, contentH);
		double by = y + (h - bh) * scroll / (contentH - h);
		grab = my >= by && my < by + bh ? my - by : bh / 2.0;   // on the bar: keep the grip; beside it: bar jumps to the mouse
		dragging = true;
		return true;
	}

	/** The scroll value for the mouse position while dragging. */
	public double scroll(double my, int y, int h, int contentH) {
		int bh = barH(h, contentH);
		double t = (my - y - grab) / Math.max(1, h - bh);
		return Math.max(0, Math.min(1, t)) * Math.max(0, contentH - h);
	}

	public void release() { dragging = false; }
}
