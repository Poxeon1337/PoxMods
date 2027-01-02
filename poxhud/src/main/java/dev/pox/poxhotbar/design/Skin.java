package dev.pox.poxhotbar.design;

import dev.pox.poxhotbar.Tint;
import dev.pox.poxhotbar.ui.Col;
import dev.pox.poxhotbar.ui.DynTex;
import net.minecraft.client.gui.DrawContext;

/**
 * Draws a {@link Design.Bg}: colour, gradient or a picture (stretch, tile, cover, 9-slice), opacity and tint, then the
 * frame (line / double) with cut, round or square corners. Used for the hotbar plate and for HUD panels.
 */
public final class Skin {
	private Skin() {}

	/** Texture px of a background picture per GUI px (pictures are drawn at half size: finer detail). */
	static final float IMG = 2f;

	/** PoxPanel background of the chosen own design (its own entry, else "all panels"); false: PoxUI look. */
	public static boolean panel(DrawContext g, String id, int x, int y, int w, int h, boolean tl, boolean tr, boolean br, boolean bl) {
		Design d = Design.chosen();
		if (d == null || d.panels == null || d.panels.isEmpty()) return false;
		Design.Bg bg = d.panels.get(id);
		if (bg == null) bg = d.panels.get("*");
		return bg != null && fill(g, bg, x, y, w, h, tl, tr, br, bl);
	}

	/** The background; returns false for type "design" (the caller draws its own). */
	public static boolean fill(DrawContext g, Design.Bg bg, int x, int y, int w, int h) {
		return fill(g, bg, x, y, w, h, true, true, true, true);
	}

	/** Same with the corners that stay square (joined panels: false = square corner). */
	public static boolean fill(DrawContext g, Design.Bg bg, int x, int y, int w, int h, boolean tl, boolean tr, boolean br, boolean bl) {
		if (bg == null || "design".equals(bg.type)) return false;
		if (w <= 0 || h <= 0) return true;
		int alpha = Math.round(255 * Math.max(0, Math.min(100, bg.opacity)) / 100f);
		String corners = bg.corners == null ? "cut" : bg.corners;
		int r = "round".equals(corners) ? Math.max(1, Math.min(Math.min(w, h) / 2, bg.radius)) : "cut".equals(corners) ? 1 : 0;
		round = "round".equals(corners);
		switch (bg.type) {
			case "colour" -> rows(g, x, y, w, h, r, tl, tr, br, bl, scaleA(bg.color, alpha), scaleA(bg.color, alpha));
			case "gradient" -> rows(g, x, y, w, h, r, tl, tr, br, bl, scaleA(bg.color, alpha), scaleA(bg.color2, alpha));
			case "image" -> image(g, bg, x, y, w, h, alpha, r, tl, tr, br, bl);
			default -> { }
		}
		frame(g, bg, x, y, w, h, r, tl, tr, br, bl);
		return true;
	}

	private static int scaleA(int argb, int alpha) {
		return Col.withAlpha(argb, Math.round(Col.a(argb) * alpha / 255f));
	}

	/** Row by row so the corners can be cut or rounded; top colour to bottom colour. */
	private static void rows(DrawContext g, int x, int y, int w, int h, int r, boolean tl, boolean tr, boolean br, boolean bl, int top, int bottom) {
		if (r == 0) {
			if (top == bottom) PartFx.fill(g, x, y, x + w, y + h, top);
			else g.fillGradient(x, y, x + w, y + h, PartFx.col(top), PartFx.col(bottom));
			return;
		}
		for (int k = 0; k < h; k++) {
			int inL = 0, inR = 0;
			int fromTop = k, fromBottom = h - 1 - k;
			if (fromTop < r) {
				if (tl) inL = inset(r, fromTop);
				if (tr) inR = inset(r, fromTop);
			} else if (fromBottom < r) {
				if (bl) inL = inset(r, fromBottom);
				if (br) inR = inset(r, fromBottom);
			}
			int c = h <= 1 || top == bottom ? top : Col.lerp(top, bottom, k / (float) (h - 1));
			PartFx.fill(g, x + inL, y + k, x + w - inR, y + k + 1, c);
		}
	}

	/** true while drawing "round" corners (cut = 1 px corner) */
	private static boolean round;

	/** Pixels left out at a corner in a row (0 = top row) for radius r. */
	static int inset(int r, int row) {
		if (r <= 0 || row >= r) return 0;
		if (!round || r == 1) return row == 0 ? 1 : 0;
		double dy = r - row - 0.5;
		return (int) Math.round(r - Math.sqrt(Math.max(0, r * (double) r - dy * dy)));
	}

	private static void image(DrawContext g, Design.Bg bg, int x, int y, int w, int h, int alpha, int r, boolean tl, boolean tr, boolean br, boolean bl) {
		if (bg.image == null || bg.image.isEmpty()) return;
		Art.Pic p = Art.pic(Design.backgrounds().resolve(bg.image), true);
		if (p == null || !p.tex.ready()) return;
		DynTex t = p.tex;
		int argb = Col.withAlpha(bg.tint, Math.round(Col.a(bg.tint) * alpha / 255f));
		int tw = p.w, th = p.h, u = p.u(), v = p.v();
		String fit = bg.fit == null ? "tile" : bg.fit;
		// 2.14.0: no scissor (screen coordinates: under the party tiles' moved and scaled matrix it cut the whole
		// picture away); the pieces are cut to the area and its corner shape instead
		java.util.List<float[]> quads = new java.util.ArrayList<>();
		switch (fit) {
			case "stretch" -> quads.add(new float[] {x, y, x + w, y + h, u, v, u + tw, v + th});
			case "cover" -> {
				float s = Math.max(w / (float) tw, h / (float) th);
				float cw = w / s, ch = h / s, cu = u + (tw - cw) / 2f, cv = v + (th - ch) / 2f;
				quads.add(new float[] {x, y, x + w, y + h, cu, cv, cu + cw, cv + ch});
			}
			case "slice" -> slice(quads, x, y, w, h, u, v, tw, th);
			default -> {
				float gw = tw / IMG, gh = th / IMG;
				for (float yy = y; yy < y + h; yy += gh)
					for (float xx = x; xx < x + w; xx += gw) quads.add(new float[] {xx, yy, xx + gw, yy + gh, u, v, u + tw, v + th});
			}
		}
		Tint.drawClipped(g, t, argb, quads, shape(x, y, w, h, r, tl, tr, br, bl));
	}

	/** The area as rows: the corner rows one by one (cut / round corners), the middle as one piece. */
	private static java.util.List<float[]> shape(int x, int y, int w, int h, int r, boolean tl, boolean tr, boolean br, boolean bl) {
		java.util.List<float[]> out = new java.util.ArrayList<>();
		int rr = Math.max(0, Math.min(r, h / 2));
		for (int k = 0; k < rr; k++) {
			int inL = tl ? inset(r, k) : 0, inR = tr ? inset(r, k) : 0;
			out.add(new float[] {x + inL, y + k, x + w - inR, y + k + 1});
		}
		if (h - 2 * rr > 0) out.add(new float[] {x, y + rr, x + w, y + h - rr});
		for (int k = rr - 1; k >= 0; k--) {
			int inL = bl ? inset(r, k) : 0, inR = br ? inset(r, k) : 0;
			out.add(new float[] {x + inL, y + h - 1 - k, x + w - inR, y + h - k});
		}
		return out;
	}

	/** 9-slice: the outer third of the picture keeps its size, the middle stretches. */
	private static void slice(java.util.List<float[]> quads, int x, int y, int w, int h, int u0, int v0, int tw, int th) {
		int cu = tw / 3, cv = th / 3;
		float cw = Math.min(cu / IMG, w / 2f), ch = Math.min(cv / IMG, h / 2f);
		int[] us = {0, cu, tw - cu, tw};
		int[] vs = {0, cv, th - cv, th};
		float[] xs = {x, x + cw, x + w - cw, x + w};
		float[] ys = {y, y + ch, y + h - ch, y + h};
		for (int j = 0; j < 3; j++)
			for (int i = 0; i < 3; i++) {
				if (xs[i + 1] - xs[i] <= 0 || ys[j + 1] - ys[j] <= 0) continue;
				quads.add(new float[] {xs[i], ys[j], xs[i + 1], ys[j + 1], u0 + us[i], v0 + vs[j], u0 + us[i + 1], v0 + vs[j + 1]});
			}
	}

	/** Frame: 1 px line (double: a second one 2 px inside) with the corner style. */
	private static void frame(DrawContext g, Design.Bg bg, int x, int y, int w, int h, int r, boolean tl, boolean tr, boolean br, boolean bl) {
		String f = bg.frame == null ? "line" : bg.frame;
		if (f.equals("none") || f.equals("design")) return;
		outline(g, x, y, w, h, r, tl, tr, br, bl, bg.frameColor);
		if (f.equals("double") && w > 6 && h > 6) outline(g, x + 2, y + 2, w - 4, h - 4, Math.max(0, r - 1), tl, tr, br, bl, Col.withAlpha(bg.frameColor, Col.a(bg.frameColor) * 2 / 3));
	}

	public static void outline(DrawContext g, int x, int y, int w, int h, int r, boolean tl, boolean tr, boolean br, boolean bl, int c) {
		int a = r;
		PartFx.fill(g, x + (tl ? a : 0), y, x + w - (tr ? a : 0), y + 1, c);
		PartFx.fill(g, x + (bl ? a : 0), y + h - 1, x + w - (br ? a : 0), y + h, c);
		PartFx.fill(g, x, y + (tl ? a : 0), x + 1, y + h - (bl ? a : 0), c);
		PartFx.fill(g, x + w - 1, y + (tr ? a : 0), x + w, y + h - (br ? a : 0), c);
		for (int k = 0; k < r; k++) {
			int in = inset(r, k), prev = k == 0 ? r : inset(r, k - 1);
			int from = in, to = Math.max(in + 1, prev);
			if (tl) PartFx.fill(g, x + from, y + k, x + to, y + k + 1, c);
			if (tr) PartFx.fill(g, x + w - to, y + k, x + w - from, y + k + 1, c);
			if (bl) PartFx.fill(g, x + from, y + h - 1 - k, x + to, y + h - k, c);
			if (br) PartFx.fill(g, x + w - to, y + h - 1 - k, x + w - from, y + h - k, c);
		}
	}

	private static void px(DrawContext g, int x, int y, int c) {
		PartFx.fill(g, x, y, x + 1, y + 1, c);
	}
}
