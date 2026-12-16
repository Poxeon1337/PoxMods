package dev.pox.poxhotbar.design;

import dev.pox.poxhotbar.Tint;
import dev.pox.poxhotbar.ui.Col;
import dev.pox.poxhotbar.ui.DynTex;
import net.minecraft.client.gui.DrawContext;

/**
 * The custom parts of an own design in the hotbar: slot shapes, selected slot, heart and bars. Positions come from
 * the style that draws the hotbar (PoxHud), so every style keeps its layout.
 */
public final class CustomDraw {
	private CustomDraw() {}

	public static final Design.Slots DEFAULT_SLOTS = new Design.Slots();
	public static final Design.Sel DEFAULT_SEL = new Design.Sel();

	// ------------------------------------------------------------------ slots

	/** One socket centred in the 20 px slot at (x, y). */
	public static void slot(DrawContext g, Design.Slots s, float x, float y, int slot) {
		float side = slot * Math.max(50, Math.min(150, s.size)) / 100f;
		DynTex t = shape(s, side);
		if (t == null) return;
		int n = t.height();
		float gs = n / (float) Art.K;
		float px = x + slot / 2f - gs / 2f, py = y + slot / 2f - gs / 2f;
		if (s.glow) Tint.draw(g, t, Col.withAlpha(s.border, Col.a(s.border) / 3), px, py, gs, gs, 2 * n, 0, n, n);
		if (Col.a(s.fill) > 0) Tint.draw(g, t, s.fill, px, py, gs, gs, 0, 0, n, n);
		if (s.borderWidth > 0 && Col.a(s.border) > 0) Tint.draw(g, t, s.border, px, py, gs, gs, n, 0, n, n);
	}

	/** The selected slot over its socket. */
	public static void selected(DrawContext g, Design.Slots s, Design.Sel sel, float x, float y, int slot, float glow) {
		if (sel == null) sel = DEFAULT_SEL;
		float side = slot * Math.max(50, Math.min(150, s.size)) / 100f + 2;
		DynTex t = shape(s, side, Math.max(1.5f, s.borderWidth + 0.5f));
		if (t == null) return;
		int n = t.height();
		float gs = n / (float) Art.K;
		float px = x + slot / 2f - gs / 2f, py = y + slot / 2f - gs / 2f;
		int c = sel.color;
		switch (sel.style == null ? "ring" : sel.style) {
			case "glow" -> {
				Tint.draw(g, t, Col.withAlpha(c, Math.round(200 * glow)), px, py, gs, gs, 2 * n, 0, n, n);
				Tint.draw(g, t, Col.withAlpha(c, 140), px, py, gs, gs, n, 0, n, n);
			}
			case "fill" -> {
				Tint.draw(g, t, Col.withAlpha(c, 90), px, py, gs, gs, 0, 0, n, n);
				Tint.draw(g, t, c, px, py, gs, gs, n, 0, n, n);
			}
			default -> {
				Tint.draw(g, t, Col.withAlpha(c, Math.round(110 * glow)), px, py, gs, gs, 2 * n, 0, n, n);
				Tint.draw(g, t, c, px, py, gs, gs, n, 0, n, n);
			}
		}
	}

	private static DynTex shape(Design.Slots s, float side) {
		return shape(s, side, s.borderWidth);
	}

	private static DynTex shape(Design.Slots s, float side, float border) {
		String sh = s.shape == null ? "rounded" : s.shape;
		if (sh.equals("image")) sh = "rounded";
		return Art.slot(sh, Math.round(side * 2) / 2f, s.corner, Math.max(0.5f, border));
	}

	/** Own slot picture (shape "image"): drawn into the slot instead of the shape. True when drawn. */
	public static boolean slotImage(DrawContext g, Design d, Design.Slots s, float x, float y, int slot) {
		if (!"image".equals(s.shape) || s.image == null || s.image.isEmpty()) return false;
		Art.Pic t = Art.pic(d.folder().resolve(s.image), true);
		if (t == null || !t.tex.ready()) return false;
		float side = slot * Math.max(50, Math.min(150, s.size)) / 100f + 4;
		Tint.draw(g, t.tex, 0xFFFFFFFF, x + slot / 2f - side / 2f, y + slot / 2f - side / 2f, side, side, t.u(), t.v(), t.w, t.h);
		return true;
	}

	// ------------------------------------------------------------------ heart

	/** State of the heart: 0 full, 1 low, 2 poison, 3 wither, 4 frozen, 5 absorption. */
	public static int[] STATE_COLOURS = {0, 0, 0xFF8BC34A, 0xFF3A3A3A, 0xFF7FD3F0, 0xFFF2C230};

	/**
	 * Draws the heart centred at (cx, cy), filled to level 0..1. Returns the GUI size drawn (for the number).
	 */
	public static float heart(DrawContext g, Design d, Design.Heart h, float cx, float cy, float level, int state, boolean low, float pulse) {
		float size = Art.HEART * Math.max(50, Math.min(200, h.size)) / 100f;
		level = Math.max(0, Math.min(1, level));
		// ring
		if (h.ring) {
			DynTex r = Art.slot("circle", Math.round(size * 1.15f), 0, 1f);
			int n = r.height();
			float gs = n / (float) Art.K;
			int rc = low ? Col.lerp(h.fill, 0xFFFF5050, 0.5f + 0.5f * pulse) : h.fill;
			Tint.draw(g, r, Col.withAlpha(rc, 130), cx - gs / 2f, cy - gs / 2f, gs, gs, n, 0, n, n);
			if (low) Tint.draw(g, r, Col.withAlpha(0xFFFF5050, Math.round(120 * pulse)), cx - gs / 2f, cy - gs / 2f, gs, gs, 2 * n, 0, n, n);
		}
		String shape = h.shape == null ? "drawing" : h.shape;
		switch (shape) {
			case "drawing" -> {
				DynTex t = Art.pixelHeart(d);
				float px = cx - size / 2f, py = cy - size / 2f;
				int u = state * Art.PIX;
				Tint.draw(g, t, 0xB0303030, px, py, size, size, u, 0, Art.PIX, Art.PIX);
				crop(g, t, 0xFFFFFFFF, px, py, size, size, u, 0, Art.PIX, Art.PIX, level);
			}
			case "image" -> {
				Art.Pic t = h.image == null || h.image.isEmpty() ? null : Art.pic(d.folder().resolve(h.image), true);
				if (t == null || !t.tex.ready()) {
					drawShape(g, "heart", h, cx, cy, size, level, state, low, pulse);
				} else {
					float px = cx - size / 2f, py = cy - size / 2f;
					Tint.draw(g, t.tex, 0xB0303030, px, py, size, size, t.u(), t.v(), t.w, t.h);
					crop(g, t.tex, stateTint(0xFFFFFFFF, state), px, py, size, size, t.u(), t.v(), t.w, t.h, level);
				}
			}
			default -> drawShape(g, shape, h, cx, cy, size, level, state, low, pulse);
		}
		return size;
	}

	private static int stateTint(int base, int state) {
		return state >= 2 && state < STATE_COLOURS.length ? Col.lerp(base, STATE_COLOURS[state], 0.7f) : base;
	}

	private static void drawShape(DrawContext g, String shape, Design.Heart h, float cx, float cy, float size, float level, int state, boolean low, float pulse) {
		DynTex t = Art.heartShape(shape);
		int n = t.height();
		float gs = n / (float) Art.K * size / Art.HEART;
		float px = cx - gs / 2f, py = cy - gs / 2f;
		int fill = state >= 2 ? STATE_COLOURS[state] : h.fill;
		if (state == 1 || low) fill = Col.lerp(fill, 0xFFFF6E8A, 0.3f + 0.4f * pulse);
		if (low) Tint.draw(g, t, Col.withAlpha(0xFFFF4060, Math.round(160 * pulse)), px, py, gs, gs, 2 * n, 0, n, n);
		Tint.draw(g, t, Col.withAlpha(darker(fill, 0.3f), 220), px, py, gs, gs, 0, 0, n, n);
		crop(g, t, fill, px, py, gs, gs, 0, 0, n, n, level);
		Tint.draw(g, t, lighter(fill), px, py, gs, gs, n, 0, n, n);
	}

	/** The part of a texture region from the bottom up to level. */
	private static void crop(DrawContext g, DynTex t, int argb, float x, float y, float w, float h, int u, int v, int rw, int rh, float level) {
		if (level <= 0.001f) return;
		int cut = Math.round(rh * (1 - level));
		if (level >= 0.999f) cut = 0;
		if (cut >= rh) return;
		Tint.draw(g, t, argb, x, y + h * cut / rh, w, h * (rh - cut) / rh, u, v + cut, rw, rh - cut);
	}

	/** The number on the heart for a mode (0: 20, 1: 10.0, 2: 100%, 3: none). */
	public static String number(int mode, float hp, float max) {
		return switch (mode) {
			case 1 -> String.format(java.util.Locale.ROOT, "%.1f", Math.ceil(hp) / 2f);
			case 2 -> Math.round(100 * hp / Math.max(1, max)) + "%";
			case 3 -> "";
			default -> String.valueOf((int) Math.ceil(hp));
		};
	}

	// ------------------------------------------------------------------ bars

	/** Flat bar with track from x0 to x1 (GUI px), level 0..1. */
	public static void bar(DrawContext g, Design.Bar bar, float x0, float x1, float y, float h, float level, boolean fromRight) {
		int ix0 = Math.round(x0), ix1 = Math.round(x1), iy = Math.round(y), ih = Math.max(1, Math.round(h));
		if (Col.a(bar.track) > 0) g.fill(ix0, iy, ix1, iy + ih, bar.track);
		level = Math.max(0, Math.min(1, level));
		int fw = Math.round((ix1 - ix0) * level);
		if (fw <= 0) return;
		if (fromRight) g.fill(ix1 - fw, iy, ix1, iy + ih, bar.color);
		else g.fill(ix0, iy, ix0 + fw, iy + ih, bar.color);
		g.fill(fromRight ? ix1 - fw : ix0, iy, fromRight ? ix1 : ix0 + fw, iy + 1, Col.withAlpha(0xFFFFFFFF, 60));
	}

	// ------------------------------------------------------------------ colours

	public static int lighter(int c) {
		return Col.lerp(c, 0xFFFFFFFF, 0.35f) | (c & 0xFF000000);
	}

	public static int darker(int c, float f) {
		int r = Math.round(((c >> 16) & 255) * f), gg = Math.round(((c >> 8) & 255) * f), b = Math.round((c & 255) * f);
		return (c & 0xFF000000) | (r << 16) | (gg << 8) | b;
	}
}
