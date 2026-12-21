package dev.pox.poxmon.look;

import dev.pox.poxmon.ui.Gfx;
import net.minecraft.client.gui.DrawContext;

/**
 * Drawing with the window style ({@link WinStyle}): panels with fill, frame and corners, parts that touch drawn as one
 * shape (no frame and no rounded corners where they meet, the gap bridged), places in the chosen shape, text colours.
 */
public final class St {
	private St() {}

	/** Joined sides. */
	public static final int L = 1, T = 2, R = 4, B = 8;

	public static WinStyle s() {
		return WinStyle.get();
	}

	public static int text() {
		return s().text;
	}

	public static int dim() {
		return s().dim;
	}

	public static int muted() {
		return s().muted;
	}

	public static int accent() {
		return s().accent;
	}

	/** x of a title of width tw in a header of width w (title alignment). */
	public static int titleX(int x, int w, int tw) {
		return switch (s().titleAlign) {
			case 1 -> x + (w - tw) / 2;
			case 2 -> x + w - tw;
			default -> x;
		};
	}

	static int alpha(int rgb, int opacity) {
		return Math.round(Math.max(0, Math.min(100, opacity)) * 2.55f) << 24 | rgb & 0xFFFFFF;
	}

	static int lerp(int a, int b, float t) {
		int r = Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
		int gg = Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
		int bb = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
		return r << 16 | gg << 8 | bb;
	}

	/** How far row i (from the edge) is pulled in by a shaped corner of radius r. */
	static int inset(int shape, int r, int i) {
		if (r <= 0 || i >= r || shape == WinStyle.CORNER_SQUARE) return 0;
		if (shape == WinStyle.CORNER_CUT) return r - i;
		double d = r - i - 0.5;
		return (int) Math.round(r - Math.sqrt(Math.max(0, r * (double) r - d * d)));
	}

	/** A panel in the window style. */
	public static void panel(DrawContext g, int x, int y, int w, int h) {
		panel(g, x, y, w, h, 0, null, 0, 0);
	}

	/**
	 * A panel; {@code joined} sides lose their frame and corners, {@code ext} (left, top, right, bottom) widens it towards
	 * the neighbour so the gap between two joined parts is filled. sw / sh: screen size (for the picture fill).
	 */
	public static void panel(DrawContext g, int x, int y, int w, int h, int joined, int[] ext, int sw, int sh) {
		panel(g, x, y, w, h, joined, ext, sw, sh, Integer.MIN_VALUE, 0);
	}

	/**
	 * The same; a gradient runs from {@code gy0} to {@code gy1} (the whole joined shape, 1.23.1: parts that touch had a
	 * gradient each, so the shape showed bands), or over the panel itself when gy0 is MIN_VALUE.
	 */
	public static void panel(DrawContext g, int x, int y, int w, int h, int joined, int[] ext, int sw, int sh, int gy0, int gy1) {
		WinStyle st = s();
		if (ext != null) {
			x -= ext[0];
			y -= ext[1];
			w += ext[0] + ext[2];
			h += ext[1] + ext[3];
		}
		if (w <= 0 || h <= 0) return;
		int r = Math.min(st.radius, Math.min(w, h) / 2);
		boolean tl = (joined & (L | T)) == 0, tr = (joined & (R | T)) == 0, bl = (joined & (L | B)) == 0, br = (joined & (R | B)) == 0;
		// fill
		if (st.fill == WinStyle.FILL_PICTURE && sw > 0) {
			g.enableScissor(x, y, x + w, y + h);
			boolean any = dev.pox.poxmon.gts.Backgrounds.drawWith(g, sw, sh, st.opacity / 100f);
			g.disableScissor();
			if (!any) rows(g, st, x, y, w, h, r, tl, tr, bl, br, st.color1, st.color1, y, y + h);
		} else if (st.fill != WinStyle.FILL_NONE)
			rows(g, st, x, y, w, h, r, tl, tr, bl, br, st.color1, st.fill == WinStyle.FILL_GRADIENT ? st.color2 : st.color1,
				gy0 == Integer.MIN_VALUE ? y : gy0, gy0 == Integer.MIN_VALUE ? y + h : gy1);
		// frame
		if (st.frame == WinStyle.FRAME_NONE) return;
		int c = st.frameColor;
		switch (st.frame) {
			case WinStyle.FRAME_DOUBLE -> {
				frame(g, st, x, y, w, h, r, joined, c, 1, 0);
				frame(g, st, x, y, w, h, r, joined, c, 1, 2);
			}
			case WinStyle.FRAME_PIXEL -> {
				frame(g, st, x, y, w, h, r, joined, 0x90000000, 1, 0);
				frame(g, st, x, y, w, h, r, joined, c, 2, 1);
			}
			case WinStyle.FRAME_GLOW -> {
				frame(g, st, x, y, w, h, r, joined, c & 0xFFFFFF | 0x18000000, 1, -2);
				frame(g, st, x, y, w, h, r, joined, c & 0xFFFFFF | 0x40000000, 1, -1);
				frame(g, st, x, y, w, h, r, joined, c, st.frameWidth, 0);
			}
			default -> frame(g, st, x, y, w, h, r, joined, c, st.frameWidth, 0);
		}
	}

	private static void rows(DrawContext g, WinStyle st, int x, int y, int w, int h, int r, boolean tl, boolean tr, boolean bl, boolean br,
		int c1, int c2, int gy0, int gy1) {
		float span = Math.max(1, gy1 - gy0 - 1);
		for (int i = 0; i < h; i++) {
			int top = i, below = h - 1 - i;
			int li = Math.max(tl ? inset(st.corners, r, top) : 0, bl ? inset(st.corners, r, below) : 0);
			int ri = Math.max(tr ? inset(st.corners, r, top) : 0, br ? inset(st.corners, r, below) : 0);
			int col = alpha(c1 == c2 ? c1 : lerp(c1, c2, Math.max(0, Math.min(1, (y + i - gy0) / span))), st.opacity);
			// whole bands of equal rows in one fill
			int j = i + 1;
			while (j < h && c1 == c2) {
				int t2 = j, b2 = h - 1 - j;
				int l2 = Math.max(tl ? inset(st.corners, r, t2) : 0, bl ? inset(st.corners, r, b2) : 0);
				int r2 = Math.max(tr ? inset(st.corners, r, t2) : 0, br ? inset(st.corners, r, b2) : 0);
				if (l2 != li || r2 != ri) break;
				j++;
			}
			if (c1 != c2) j = i + 1;
			Gfx.fill(g, x + li, y + i, w - li - ri, j - i, col);
			i = j - 1;
		}
	}

	/** One frame line of thickness t, d px inside the edge (negative: outside). */
	private static void frame(DrawContext g, WinStyle st, int x, int y, int w, int h, int r, int joined, int c, int t, int d) {
		x += d;
		y += d;
		w -= 2 * d;
		h -= 2 * d;
		r = Math.max(0, r - d);
		if (w <= 2 || h <= 2) return;
		boolean tl = (joined & (L | T)) == 0, tr = (joined & (R | T)) == 0, bl = (joined & (L | B)) == 0, br = (joined & (R | B)) == 0;
		for (int k = 0; k < t; k++) {
			int xx = x + k, yy = y + k, ww = w - 2 * k, hh = h - 2 * k, rr = Math.max(0, r - k);
			// top and bottom lines between the corners
			int tli = tl ? inset(st.corners, rr, 0) : 0, tri = tr ? inset(st.corners, rr, 0) : 0;
			int bli = bl ? inset(st.corners, rr, 0) : 0, bri = br ? inset(st.corners, rr, 0) : 0;
			if ((joined & T) == 0) Gfx.fill(g, xx + tli, yy, ww - tli - tri, 1, c);
			if ((joined & B) == 0) Gfx.fill(g, xx + bli, yy + hh - 1, ww - bli - bri, 1, c);
			// sides, following the corners row by row (a joined side has no line and no shaped corner)
			int pl = tli, pr = tri;
			for (int i = 0; i < hh; i++) {
				int top = i, below = hh - 1 - i;
				int li = Math.max(tl ? inset(st.corners, rr, top) : 0, bl ? inset(st.corners, rr, below) : 0);
				int ri = Math.max(tr ? inset(st.corners, rr, top) : 0, br ? inset(st.corners, rr, below) : 0);
				if (li == 0 && ri == 0 && pl == 0 && pr == 0 && i > 0) { // straight part: one fill per side
					int end = i;
					while (end < hh && (bl ? inset(st.corners, rr, hh - 1 - end) : 0) == 0 && (br ? inset(st.corners, rr, hh - 1 - end) : 0) == 0) end++;
					if ((joined & L) == 0) Gfx.fill(g, xx, yy + i, 1, end - i, c);
					if ((joined & R) == 0) Gfx.fill(g, xx + ww - 1, yy + i, 1, end - i, c);
					i = end - 1;
					continue;
				}
				if ((joined & L) == 0) {
					if (li > pl) Gfx.fill(g, xx + pl + 1, yy + i, li - pl, 1, c);
					else if (li < pl) Gfx.fill(g, xx + li, yy + i, pl - li, 1, c);
					else Gfx.fill(g, xx + li, yy + i, 1, 1, c);
				}
				if ((joined & R) == 0) {
					if (ri > pr) Gfx.fill(g, xx + ww - 1 - ri, yy + i, ri - pr, 1, c);
					else if (ri < pr) Gfx.fill(g, xx + ww - pr, yy + i, pr - ri, 1, c);
					else Gfx.fill(g, xx + ww - 1 - ri, yy + i, 1, 1, c);
				}
				pl = li;
				pr = ri;
			}
		}
	}

	/** The background of a place (a grid cell) in the chosen shape. */
	public static void place(DrawContext g, int x, int y, int s, int color) {
		int shape = s().places;
		if (shape == WinStyle.PLACE_SQUARE) {
			Gfx.fill(g, x, y, s, s, color);
			return;
		}
		int r = shape == WinStyle.PLACE_CIRCLE ? s / 2 : Math.max(2, s / 6);
		for (int i = 0; i < s; i++) {
			int in = Math.max(inset(WinStyle.CORNER_ROUND, r, i), inset(WinStyle.CORNER_ROUND, r, s - 1 - i));
			int j = i + 1;
			while (j < s && Math.max(inset(WinStyle.CORNER_ROUND, r, j), inset(WinStyle.CORNER_ROUND, r, s - 1 - j)) == in) j++;
			Gfx.fill(g, x + in, y + i, s - 2 * in, j - i, color);
			i = j - 1;
		}
	}

	/** The outline of a place in the chosen shape. */
	public static void placeOutline(DrawContext g, int x, int y, int s, int color) {
		int shape = s().places;
		if (shape == WinStyle.PLACE_SQUARE) {
			Gfx.outline(g, x, y, s, s, color);
			return;
		}
		int r = shape == WinStyle.PLACE_CIRCLE ? s / 2 : Math.max(2, s / 6);
		int prev = inset(WinStyle.CORNER_ROUND, r, 0);
		Gfx.fill(g, x + prev, y, s - 2 * prev, 1, color);
		Gfx.fill(g, x + prev, y + s - 1, s - 2 * prev, 1, color);
		for (int i = 1; i < s - 1; i++) {
			int in = Math.max(inset(WinStyle.CORNER_ROUND, r, i), inset(WinStyle.CORNER_ROUND, r, s - 1 - i));
			int p = i <= s / 2 ? inset(WinStyle.CORNER_ROUND, r, i - 1) : inset(WinStyle.CORNER_ROUND, r, s - i);
			int a = Math.min(in, p), b = Math.max(in, p);
			Gfx.fill(g, x + a, y + i, Math.max(1, b - a), 1, color);
			Gfx.fill(g, x + s - a - Math.max(1, b - a), y + i, Math.max(1, b - a), 1, color);
		}
	}
}
