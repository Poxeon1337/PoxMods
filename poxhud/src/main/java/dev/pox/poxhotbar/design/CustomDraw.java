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
		return Art.slot(sh, Math.round(side * 2) / 2f, s.corner, Math.max(0.5f, border), s.borderAlign == null ? "inside" : s.borderAlign);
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
		float sw = size * Math.max(50, Math.min(200, h.width)) / 100f, sh = size * Math.max(50, Math.min(200, h.height)) / 100f;
		level = Math.max(0, Math.min(1, level));
		// ring
		if (h.ring) {
			DynTex r = Art.slot("circle", Math.round(Math.max(sw, sh) * 1.15f), 0, 1f);
			int n = r.height();
			float gs = n / (float) Art.K;
			int rc = low ? Col.lerp(h.fill, 0xFFFF5050, 0.5f + 0.5f * pulse) : h.fill;
			Tint.draw(g, r, Col.withAlpha(rc, 130), cx - gs / 2f, cy - gs / 2f, gs, gs, n, 0, n, n);
			if (low) Tint.draw(g, r, Col.withAlpha(0xFFFF5050, Math.round(120 * pulse)), cx - gs / 2f, cy - gs / 2f, gs, gs, 2 * n, 0, n, n);
		}
		String shape = h.shape == null ? "drawing" : h.shape;
		float px = cx - sw / 2f, py = cy - sh / 2f;
		switch (shape) {
			case "drawing" -> {
				DynTex t = Art.pixelHeart(d);
				int u = state * Art.PIX;
				Tint.draw(g, t, 0xB0303030, px, py, sw, sh, u, 0, Art.PIX, Art.PIX);
				crop(g, t, 0xFFFFFFFF, px, py, sw, sh, u, 0, Art.PIX, Art.PIX, level);
			}
			case "image" -> {
				Art.Pic t = h.image == null || h.image.isEmpty() ? null : Art.pic(d.folder().resolve(h.image), true);
				if (t == null || !t.tex.ready()) {
					drawShape(g, "heart", h, cx, cy, sw, sh, level, state, low, pulse);
				} else {
					Tint.draw(g, t.tex, 0xB0303030, px, py, sw, sh, t.u(), t.v(), t.w, t.h);
					crop(g, t.tex, stateTint(0xFFFFFFFF, state), px, py, sw, sh, t.u(), t.v(), t.w, t.h, level);
				}
			}
			default -> drawShape(g, shape, h, cx, cy, sw, sh, level, state, low, pulse);
		}
		return sh;
	}

	private static int stateTint(int base, int state) {
		return state >= 2 && state < STATE_COLOURS.length ? Col.lerp(base, STATE_COLOURS[state], 0.7f) : base;
	}

	private static void drawShape(DrawContext g, String shape, Design.Heart h, float cx, float cy, float sw, float sh, float level, int state, boolean low, float pulse) {
		DynTex t = Art.heartShape(shape);
		int n = t.height();
		float gw = n / (float) Art.K * sw / Art.HEART, gh = n / (float) Art.K * sh / Art.HEART;
		float px = cx - gw / 2f, py = cy - gh / 2f;
		int fill = state >= 2 ? STATE_COLOURS[state] : h.fill;
		if (state == 1 || low) fill = Col.lerp(fill, 0xFFFF6E8A, 0.3f + 0.4f * pulse);
		if (low) Tint.draw(g, t, Col.withAlpha(0xFFFF4060, Math.round(160 * pulse)), px, py, gw, gh, 2 * n, 0, n, n);
		Tint.draw(g, t, Col.withAlpha(darker(fill, 0.3f), 220), px, py, gw, gh, 0, 0, n, n);
		crop(g, t, fill, px, py, gw, gh, 0, 0, n, n, level);
		Tint.draw(g, t, lighter(fill), px, py, gw, gh, n, 0, n, n);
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

	/** Bar from x0 to x1 (GUI px) centred on y, level 0..1: rounded, gradient, pieces, outline, glow, shine. */
	public static void bar(DrawContext g, Design.Bar bar, float x0, float x1, float cy, float styleH, float level, boolean fromRight) {
		bar(g, null, bar, x0, x1, cy, styleH, level, fromRight);
	}

	/** Same with the design (for own bar pictures in its folder). */
	public static void bar(DrawContext g, Design d, Design.Bar bar, float x0, float x1, float cy, float styleH, float level, boolean fromRight) {
		float h = bar.height > 0 ? bar.height : styleH;
		Art.Pic fillPic = d == null || bar.image == null || bar.image.isEmpty() ? null : Art.pic(d.folder().resolve(bar.image), true);
		Art.Pic trackPic = d == null || bar.trackImage == null || bar.trackImage.isEmpty() ? null : Art.pic(d.folder().resolve(bar.trackImage), true);
		if (fillPic != null && !fillPic.tex.ready()) fillPic = null;
		if (trackPic != null && !trackPic.tex.ready()) trackPic = null;
		if (fillPic != null || trackPic != null) {
			// own pictures: picture height = the bar thickness (0 = the picture's own shape at the bar's length)
			float len = (x1 - x0) * Math.max(10, Math.min(100, bar.length)) / 100f;
			float mid = (x0 + x1) / 2f;
			float bx = mid - len / 2f;
			Art.Pic ref = fillPic != null ? fillPic : trackPic;
			float ph = bar.height > 0 ? bar.height : Math.max(styleH, len * ref.h / (float) Math.max(1, ref.w));
			float by = cy - ph / 2f;
			level = Math.max(0, Math.min(1, level));
			if (trackPic != null) Tint.draw(g, trackPic.tex, bar.tintImage ? bar.track | 0xFF000000 : 0xFFFFFFFF, bx, by, len, ph, trackPic.u(), trackPic.v(), trackPic.w, trackPic.h);
			else if (Col.a(bar.track) > 0) round(g, bx, by, len, ph, Math.min(bar.radius, ph / 2f), bar.track, bar.track);
			float fw = len * level;
			if (fw <= 0.2f) return;
			int tint = bar.tintImage ? bar.color : 0xFFFFFFFF;
			if (fillPic == null) {
				round(g, fromRight ? bx + len - fw : bx, by, fw, ph, Math.min(bar.radius, Math.min(fw, ph) / 2f), bar.color, bar.color2 != 0 ? bar.color2 : bar.color);
				return;
			}
			Art.Pic f = fillPic;
			switch (bar.imageFit == null ? "reveal" : bar.imageFit) {
				case "squeeze" -> Tint.draw(g, f.tex, tint, fromRight ? bx + len - fw : bx, by, fw, ph, f.u(), f.v(), f.w, f.h);
				case "tile" -> {
					float tw = Math.max(1, ph * f.w / (float) Math.max(1, f.h));
					float start = fromRight ? bx + len - fw : bx, end = start + fw;
					for (float tx = start; tx < end - 0.01f; tx += tw) {
						float pw = Math.min(tw, end - tx);
						int uw = Math.max(1, Math.round(f.w * pw / tw));
						Tint.draw(g, f.tex, tint, tx, by, pw, ph, f.u(), f.v(), uw, f.h);
					}
				}
				default -> {
					int uw = Math.max(1, Math.round(f.w * level));
					if (fromRight) Tint.draw(g, f.tex, tint, bx + len - fw, by, fw, ph, f.u() + f.w - uw, f.v(), uw, f.h);
					else Tint.draw(g, f.tex, tint, bx, by, fw, ph, f.u(), f.v(), uw, f.h);
				}
			}
			return;
		}
		float len = (x1 - x0) * Math.max(10, Math.min(100, bar.length)) / 100f;
		float mid = (x0 + x1) / 2f;
		x0 = mid - len / 2f;
		x1 = mid + len / 2f;
		float y = cy - h / 2f;
		level = Math.max(0, Math.min(1, level));
		int segs = Math.max(0, Math.min(40, bar.segments));
		float gap = segs > 1 ? Math.max(0.5f, Math.min(1.5f, len / segs * 0.15f)) : 0;
		float r = bar.radius;
		if (bar.glow && level > 0) {
			int gc = Col.withAlpha(bar.color, 70);
			float fw = len * level;
			round(g, fromRight ? x1 - fw - 1.5f : x0 - 1.5f, y - 1.5f, fw + 3, h + 3, r + 1.5f, gc, gc);
		}
		if (Col.a(bar.outline) > 0) round(g, x0 - 1, y - 1, len + 2, h + 2, r + 1, bar.outline, bar.outline);
		int c2 = bar.color2 != 0 ? bar.color2 : bar.color;
		if (segs <= 1) {
			if (Col.a(bar.track) > 0) round(g, x0, y, len, h, r, bar.track, bar.track);
			float fw = len * level;
			if (fw > 0.3f) {
				float fx = fromRight ? x1 - fw : x0;
				int a = fromRight ? Col.lerp(c2, bar.color, level) : bar.color, b2 = fromRight ? c2 : Col.lerp(bar.color, c2, level);
				round(g, fx, y, fw, h, Math.min(r, fw / 2f), a, b2);
				if (bar.shine && h >= 2) round(g, fx + Math.min(r, fw / 2f), y, Math.max(0, fw - 2 * Math.min(r, fw / 2f)), Math.max(0.5f, h / 4f), 0, 0x40FFFFFF, 0x40FFFFFF);
			}
			return;
		}
		float sw = (len - gap * (segs - 1)) / segs;
		float filled = level * segs;
		for (int i = 0; i < segs; i++) {
			int k = fromRight ? segs - 1 - i : i;
			float sx = x0 + k * (sw + gap);
			if (Col.a(bar.track) > 0) round(g, sx, y, sw, h, Math.min(r, sw / 2f), bar.track, bar.track);
			float part = Math.max(0, Math.min(1, filled - i));
			if (part <= 0) continue;
			float t = segs == 1 ? 0 : i / (float) (segs - 1);
			int c = Col.lerp(bar.color, c2, t);
			float pw = sw * part;
			round(g, fromRight ? sx + sw - pw : sx, y, pw, h, Math.min(r, pw / 2f), c, c);
		}
	}

	/** Rounded rectangle (3-slice from {@link Art#bar}), colour a on the left to b on the right. */
	public static void round(DrawContext g, float x, float y, float w, float h, float r, int a, int b) {
		if (w <= 0 || h <= 0) return;
		r = Math.max(0, Math.min(r, Math.min(w, h) / 2f));
		DynTex t = Art.bar(h, r);
		int tw = t.width(), th = t.height();
		int capPx = tw / 2;
		float cap = capPx / (float) Art.K;
		float capW = Math.min(cap, w / 2f);
		int capU = Math.round(capW * Art.K);
		Tint.draw(g, t, a, x, y, capW, h, 0, 0, capU, th);
		Tint.draw(g, t, b, x + w - capW, y, capW, h, tw - capU, 0, capU, th);
		float mw = w - 2 * capW;
		if (mw <= 0) return;
		if (a == b) {
			Tint.draw(g, t, a, x + capW, y, mw, h, capPx - 1, 0, 2, th);
			return;
		}
		int n = Math.max(1, Math.min(24, Math.round(mw / 3f)));
		for (int i = 0; i < n; i++) {
			float t0 = i / (float) n, t1 = (i + 1) / (float) n;
			int c = Col.lerp(a, b, (t0 + t1) / 2f);
			Tint.draw(g, t, c, x + capW + mw * t0, y, mw * (t1 - t0) + 0.05f, h, capPx - 1, 0, 2, th);
		}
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
