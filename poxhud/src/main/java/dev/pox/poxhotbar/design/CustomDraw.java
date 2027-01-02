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
				crop(g, t, 0xFFFFFFFF, px, py, sw, sh, u, 0, Art.PIX, Art.PIX, level, h.fillDir);
			}
			case "image" -> {
				Art.Pic t = h.image == null || h.image.isEmpty() ? null : Art.pic(d.folder().resolve(h.image), true);
				if (t == null || !t.tex.ready()) {
					drawShape(g, "heart", h, cx, cy, sw, sh, level, state, low, pulse);
				} else {
					Tint.draw(g, t.tex, 0xB0303030, px, py, sw, sh, t.u(), t.v(), t.w, t.h);
					crop(g, t.tex, stateTint(0xFFFFFFFF, state), px, py, sw, sh, t.u(), t.v(), t.w, t.h, level, h.fillDir);
				}
			}
			default -> drawShape(g, shape, h, cx, cy, sw, sh, level, state, low, pulse);
		}
		return sh;
	}

	/** 2.17.0: a flash of light over the heart (hurt: white, healed: green), strength k 0..1. */
	public static void heartFlash(DrawContext g, Design.Heart h, float cx, float cy, int argb, float k) {
		if (k <= 0) return;
		float size = Art.HEART * Math.max(50, Math.min(200, h.size)) / 100f;
		float sw = size * Math.max(50, Math.min(200, h.width)) / 100f, sh = size * Math.max(50, Math.min(200, h.height)) / 100f;
		String shape = h.shape == null ? "drawing" : h.shape;
		boolean vec = !"drawing".equals(shape) && !"image".equals(shape) && !"none".equals(shape) && !"design".equals(shape);
		DynTex t = Art.heartShape(vec ? shape : "heart");
		int n = t.height();
		float gw = n / (float) Art.K * sw / Art.HEART, gh = n / (float) Art.K * sh / Art.HEART;
		float px = cx - gw / 2f, py = cy - gh / 2f;
		Tint.draw(g, t, Col.withAlpha(argb, Math.round(220 * k)), px, py, gw, gh, 2 * n, 0, n, n);
		if (vec) Tint.draw(g, t, Col.withAlpha(argb, Math.round(150 * k)), px, py, gw, gh, 0, 0, n, n);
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
		crop(g, t, fill, px, py, gw, gh, 0, 0, n, n, level, h.fillDir);
		Tint.draw(g, t, lighter(fill), px, py, gw, gh, n, 0, n, n);
	}

	/**
	 * The filled part of a texture region: up (from the bottom), 2.17.0 also down, right (from the left), left, grow
	 * (from the middle, whole shape smaller) and fade (the whole shape, see-through by the level).
	 */
	private static void crop(DrawContext g, DynTex t, int argb, float x, float y, float w, float h, int u, int v, int rw, int rh, float level, String dir) {
		if (level <= 0.001f) return;
		if (level >= 0.999f) {
			Tint.draw(g, t, argb, x, y, w, h, u, v, rw, rh);
			return;
		}
		switch (dir == null ? "up" : dir) {
			case "down" -> {
				int k = Math.max(1, Math.round(rh * level));
				Tint.draw(g, t, argb, x, y, w, h * k / rh, u, v, rw, k);
			}
			case "right" -> cropX(g, t, argb, x, y, w, h, u, v, rw, rh, level, true);
			case "left" -> cropX(g, t, argb, x, y, w, h, u, v, rw, rh, level, false);
			case "grow" -> {
				float f = (float) Math.sqrt(level);
				Tint.draw(g, t, argb, x + w * (1 - f) / 2f, y + h * (1 - f) / 2f, w * f, h * f, u, v, rw, rh);
			}
			case "fade" -> Tint.draw(g, t, Col.withAlpha(argb, Math.round(Col.a(argb) * (0.15f + 0.85f * level))), x, y, w, h, u, v, rw, rh);
			default -> {
				int cut = Math.round(rh * (1 - level));
				if (cut >= rh) return;
				Tint.draw(g, t, argb, x, y + h * cut / rh, w, h * (rh - cut) / rh, u, v + cut, rw, rh - cut);
			}
		}
	}

	/**
	 * 2.17.0: rings around the heart - armour points (0..1) and absorption (0..1) - filling from the top, clockwise,
	 * on a faint track.
	 */
	public static void heartRings(DrawContext g, Design.Heart h, float cx, float cy, float size, float armour, float absorb) {
		float r = size * 0.62f + 2.5f;
		if (h.armourRing) ring(g, cx, cy, r, 1.6f, armour, h.armourColor);
		if (h.absorbRing && absorb > 0) ring(g, cx, cy, h.armourRing ? r + 2.4f : r, 1.6f, absorb, h.absorbColor);
	}

	/** An arc ring at (cx, cy): track all round, fill from the top clockwise. */
	static void ring(DrawContext g, float cx, float cy, float r, float th, float level, int c) {
		Design.Bar b = new Design.Bar();
		b.path = "ring";
		b.ringRadius = r;
		b.ringArc = 360;
		BarPath bp = BarPath.of(b, cx - 10, cx + 10, cy);
		BarPath.Quads q = new BarPath.Quads();
		float hh = th / 2f;
		int track = Col.withAlpha(0x000000, 110);
		bp.band(q, 0, bp.len, x -> hh, x -> -hh, x -> track);
		q.draw(g);
		// the closed ring starts at the bottom: from half its length is the top
		float l = bp.len * Math.max(0, Math.min(1, level));
		if (l <= 0.01f) return;
		float a = bp.len / 2f, e = a + l;
		if (e <= bp.len) bp.band(q, a, e, x -> hh, x -> -hh, x -> c);
		else {
			bp.band(q, a, bp.len, x -> hh, x -> -hh, x -> c);
			bp.band(q, 0, e - bp.len, x -> hh, x -> -hh, x -> c);
		}
		q.draw(g);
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
		bar(g, d, bar, x0, x1, cy, styleH, level, fromRight, null);
	}

	/**
	 * Same with the value for the bar's text ("17", "34 / 50"; null = percent). 2.13.0: shapes (wave, spark, dots),
	 * pointed ends, 3-colour gradients, colour by level, glow size / colour, shine strength, pulse / flow / shimmer,
	 * a fill that slides, text on the bar.
	 */
	public static void bar(DrawContext g, Design d, Design.Bar bar, float x0, float x1, float cy, float styleH, float level, boolean fromRight, String value) {
		level = Math.max(0, Math.min(1, level));
		if (bar.smooth) level = smooth(x0, x1, cy, level);
		float th = bar.height > 0 ? bar.height : styleH;
		float tlen = (x1 - x0) * Math.max(10, Math.min(100, bar.length)) / 100f, tmid = (x0 + x1) / 2f;
		// 2.17.0 (owner 2027-01-02): fill direction, free place and turn, curves, icons
		String fill = bar.fill == null ? "style" : bar.fill;
		if ("start".equals(fill)) fromRight = false;
		else if ("end".equals(fill)) fromRight = true;
		String shape = bar.shape == null ? "bar" : bar.shape;
		String path = bar.path == null ? "line" : bar.path;
		boolean simple = "line".equals(path) && !"centre".equals(fill) && !"ends".equals(fill) && !"icons".equals(shape);
		BarPath bp = simple ? null : BarPath.of(bar, tmid - tlen / 2f, tmid + tlen / 2f, cy);
		if (RECORD) record(g, bar, tmid - tlen / 2f, tmid + tlen / 2f, cy, th, bp);
		boolean moved = bar.x != 0 || bar.y != 0 || bar.angle != 0;
		var m = g.getMatrices();
		if (moved) {
			m.push();
			m.translate(bar.x, bar.y, 0);
			if (bar.angle != 0) {
				m.translate(tmid, cy, 0);
				m.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees(bar.angle));
				m.translate(-tmid, -cy, 0);
			}
		}
		try {
			if (simple) bar0(g, d, bar, x0, x1, cy, styleH, level, fromRight);
			else if ("icons".equals(shape)) icons(g, d, bar, bp, th, level, fromRight);
			else {
				Art.Pic fillPic = pic(d, bar.image), trackPic = pic(d, bar.trackImage);
				if (fillPic != null || trackPic != null) {
					Art.Pic ref = fillPic != null ? fillPic : trackPic;
					float ph = bar.height > 0 ? bar.height : Math.max(styleH, tlen * ref.h / (float) Math.max(1, ref.w));
					bp.pictures(g, bar, fillPic, trackPic, ph, level, fromRight);
				} else bp.draw(g, bar, th, level, fromRight);
			}
		} finally {
			if (moved) m.pop();
		}
		if (bar.text != null && !"none".equals(bar.text)) barText(g, bar, bp, tmid - tlen / 2f, tmid + tlen / 2f, cy, th, level, value);
	}

	private static Art.Pic pic(Design d, String file) {
		if (d == null || file == null || file.isEmpty()) return null;
		Art.Pic p = Art.pic(d.folder().resolve(file), true);
		return p != null && p.tex.ready() ? p : null;
	}

	// ------------------------------------------------------------------ bars: icons (2.17.0)

	/** Icon shapes of form "icons" (after the heart shapes come the slot shapes, then an own picture). */
	public static final String[] ICONS = {"heart", "shield", "gem", "star", "drop", "bolt", "orb", "moon", "circle", "square", "diamond", "hex", "image"};

	static boolean slotShape(String s) {
		return "circle".equals(s) || "square".equals(s) || "diamond".equals(s) || "hex".equals(s);
	}

	/** A row of icons along the bar's line, each filled by its part of the level (halves optional). */
	static void icons(DrawContext g, Design d, Design.Bar bar, BarPath bp, float h, float level, boolean fromRight) {
		int count = Math.max(1, Math.min(40, bar.icons));
		float size = bar.iconSize > 0 ? bar.iconSize : Math.max(5f, h * 2.6f);
		float st = bp.len / (bp.closed ? count : count);
		float[][] spans = bp.spans(bar, level, fromRight);
		int base = bar.byLevel ? levelColour(bar, level) : bar.color;
		int end = bar.byLevel ? base : bar.color2 != 0 ? bar.color2 : base;
		float t = time(), speed = Math.max(1, Math.min(10, bar.animSpeed)) / 5f;
		float pulse = "pulse".equals(bar.anim) ? 0.5f + 0.5f * (float) Math.sin(t * speed * 4) : 0;
		String shape = bar.icon == null ? "heart" : bar.icon;
		Art.Pic full = "image".equals(shape) ? pic(d, bar.iconImage) : null;
		Art.Pic empty = "image".equals(shape) ? pic(d, bar.iconEmpty) : null;
		if ("image".equals(shape) && full == null) shape = "heart";
		for (int i = 0; i < count; i++) {
			float a = i * st, b = a + st, mid = bp.closed ? a : a + st / 2f;
			float[] p = bp.at(mid);
			float cover = 0;
			boolean fromLeft = true;
			for (float[] sp : spans) {
				float o = Math.min(b, sp[1]) - Math.max(a, sp[0]);
				if (o > 0) {
					cover += o;
					if (sp[0] > a + 0.01f) fromLeft = false;
				}
			}
			float frac = Math.max(0, Math.min(1, cover / st));
			if (bar.halfIcons) frac = Math.round(frac * 2) / 2f;
			else if (frac > 0.97f) frac = 1;
			int c = pulse(grad(bar, base, end, mid / bp.len), pulse);
			// a small wave when it moves
			float bob = "shimmer".equals(bar.anim) ? (float) Math.sin(t * speed * 4 + i * 0.7f) * 0.6f : 0;
			float x = p[0] - size / 2f, y = p[1] - size / 2f + bob;
			if (full != null) {
				if (empty != null) Tint.draw(g, empty.tex, 0xFFFFFFFF, x, y, size, size, empty.u(), empty.v(), empty.w, empty.h);
				else Tint.draw(g, full.tex, 0x70303030, x, y, size, size, full.u(), full.v(), full.w, full.h);
				int tint = bar.tintImage ? c : 0xFFFFFFFF;
				cropX(g, full.tex, tint, x, y, size, size, full.u(), full.v(), full.w, full.h, frac, fromLeft);
				continue;
			}
			DynTex tex;
			float gs;
			int n;
			if (slotShape(shape)) {
				tex = Art.slot(shape, Math.round(size * 2) / 2f, 0, Math.max(0.5f, size / 10f));
				n = tex.height();
				gs = n / (float) Art.K;
			} else {
				tex = Art.heartShape(shape);
				n = tex.height();
				gs = n / (float) Art.K * size / Art.HEART;
			}
			float gx = p[0] - gs / 2f, gy = p[1] - gs / 2f + bob;
			if (bar.glow && frac > 0) Tint.draw(g, tex, glowCol(bar, c), gx, gy, gs, gs, 2 * n, 0, n, n);
			int track = Col.a(bar.track) > 0 ? bar.track : Col.withAlpha(darker(c, 0.3f), 200);
			Tint.draw(g, tex, track, gx, gy, gs, gs, 0, 0, n, n);
			cropX(g, tex, c, gx, gy, gs, gs, 0, 0, n, n, frac, fromLeft);
			int rim = Col.a(bar.outline) > 0 ? bar.outline : frac > 0 ? lighter(c) : Col.withAlpha(0xFFFFFF, 60);
			Tint.draw(g, tex, rim, gx, gy, gs, gs, n, 0, n, n);
		}
	}

	/** The part of a texture region from the left (or right) up to frac. */
	static void cropX(DrawContext g, DynTex t, int argb, float x, float y, float w, float h, int u, int v, int rw, int rh, float frac, boolean fromLeft) {
		if (frac <= 0.001f) return;
		if (frac >= 0.999f) {
			Tint.draw(g, t, argb, x, y, w, h, u, v, rw, rh);
			return;
		}
		int cw = Math.max(1, Math.round(rw * frac));
		float dw = w * cw / rw;
		if (fromLeft) Tint.draw(g, t, argb, x, y, dw, h, u, v, cw, rh);
		else Tint.draw(g, t, argb, x + w - dw, y, dw, h, u + rw - cw, v, cw, rh);
	}

	// ------------------------------------------------------------------ designer: where the bars were drawn

	/** The designer's preview records where each bar lands (for dragging it and its curve handles). */
	public static boolean RECORD;
	public static final java.util.IdentityHashMap<Design.Bar, BarGeom> GEOM = new java.util.IdentityHashMap<>();

	/** A bar's place: the matrix around it, its line (local, before its own move and turn), handles, thickness. */
	public static final class BarGeom {
		public org.joml.Matrix4f m;
		public float mid, cy, x0, x1, h;
		public float[] pts;
		/** own curve: start, handle 1, handle 2, end (x, y each) */
		public float[] ctrl;
	}

	static void record(DrawContext g, Design.Bar bar, float x0, float x1, float cy, float h, BarPath bp) {
		BarGeom q = new BarGeom();
		q.m = new org.joml.Matrix4f(g.getMatrices().peek().getPositionMatrix());
		q.mid = (x0 + x1) / 2f;
		q.cy = cy;
		q.x0 = x0;
		q.x1 = x1;
		q.h = h;
		if (bp == null) q.pts = new float[] {x0, cy, x1, cy};
		else {
			int k = Math.min(48, bp.n - 1);
			q.pts = new float[2 * (k + 1)];
			for (int i = 0; i <= k; i++) {
				float[] p = bp.at(bp.len * i / k);
				q.pts[2 * i] = p[0];
				q.pts[2 * i + 1] = p[1];
			}
			q.ctrl = bp.ctrl;
		}
		GEOM.put(bar, q);
	}

	/** A local point of a bar (before its move / turn) as it is drawn (after them), still under the bar's matrix. */
	public static float[] moved(Design.Bar bar, float mid, float cy, float x, float y) {
		if (bar.angle != 0) {
			double a = Math.toRadians(bar.angle);
			float dx = x - mid, dy = y - cy;
			x = mid + (float) (dx * Math.cos(a) - dy * Math.sin(a));
			y = cy + (float) (dx * Math.sin(a) + dy * Math.cos(a));
		}
		return new float[] {x + bar.x, y + bar.y};
	}

	private static void bar0(DrawContext g, Design d, Design.Bar bar, float x0, float x1, float cy, float styleH, float level, boolean fromRight) {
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
		String shape = bar.shape == null ? "bar" : bar.shape;
		boolean plain = "bar".equals(shape) && !"point".equals(bar.caps) && !bar.byLevel && bar.colorMid == 0
			&& (bar.anim == null || "none".equals(bar.anim)) && Math.abs(bar.glowSize - 1.5f) < 0.01f && bar.glowColor == 0
			&& bar.shineStrength == 25 && !"flat".equals(bar.caps);
		int segs = Math.max(0, Math.min(40, bar.segments));
		if (!plain && !(segs > 1 && "bar".equals(shape) && !"point".equals(bar.caps))) {
			fancy(g, bar, x0, len, cy, h, level, fromRight, shape);
			return;
		}
		// pieces: also with colour by level, middle colour and pulse
		int pBase = bar.byLevel ? levelColour(bar, level) : bar.color;
		int pEnd = bar.byLevel ? pBase : bar.color2 != 0 ? bar.color2 : pBase;
		float pPulse = "pulse".equals(bar.anim) ? 0.5f + 0.5f * (float) Math.sin(time() * Math.max(1, Math.min(10, bar.animSpeed)) / 5f * 4) : 0;
		float gap = segs > 1 ? Math.max(0.5f, Math.min(1.5f, len / segs * 0.15f)) : 0;
		float r = bar.radius;
		if (bar.glow && level > 0 && (plain || segs > 1)) {
			int gc = plain ? Col.withAlpha(bar.color, 70) : glowCol(bar, pBase);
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
			int c = plain ? Col.lerp(bar.color, c2, t) : pulse(grad(bar, pBase, pEnd, t), pPulse);
			float pw = sw * part;
			round(g, fromRight ? sx + sw - pw : sx, y, pw, h, Math.min(r, pw / 2f), c, c);
		}
	}

	// ------------------------------------------------------------------ bars: shapes, effects, animation, text (2.13.0)

	private static final java.util.Map<Long, float[]> SMOOTH = new java.util.HashMap<>();

	/** The shown level slides toward the real one (per bar place on screen). */
	static float smooth(float x0, float x1, float cy, float level) {
		long key = Math.round(x0) * 1_000_003L + Math.round(x1) * 7919L + Math.round(cy);
		long now = System.currentTimeMillis();
		float[] st = SMOOTH.get(key);
		if (st == null || now - (long) st[1] > 1000 || SMOOTH.size() > 256) {
			if (SMOOTH.size() > 256) SMOOTH.clear();
			SMOOTH.put(key, new float[] {level, now});
			return level;
		}
		float dt = Math.min(0.2f, (now - (long) st[1]) / 1000f);
		st[0] += (level - st[0]) * (1f - (float) Math.exp(-dt * 8));
		if (Math.abs(level - st[0]) < 0.002f) st[0] = level;
		st[1] = now;
		return st[0];
	}

	static float time() {
		return (System.currentTimeMillis() % 3_600_000L) / 1000f;
	}

	/** Colour along the bar (t 0..1) with an optional middle colour. */
	static int grad(Design.Bar bar, int a, int b, float t) {
		if (bar.colorMid != 0) return t < 0.5f ? Col.lerp(a, bar.colorMid, t * 2) : Col.lerp(bar.colorMid, b, (t - 0.5f) * 2);
		return Col.lerp(a, b, t);
	}

	/** Fill colour by level: full = Colour, half = middle, low = low colour. */
	static int levelColour(Design.Bar bar, float level) {
		return level >= 0.5f ? Col.lerp(bar.colorHalf, bar.color, (level - 0.5f) * 2) : Col.lerp(bar.colorLow, bar.colorHalf, level * 2);
	}

	/** Solid rectangle with float place and size. */
	static void rect(DrawContext g, float x, float y, float w, float h, int c) {
		c = PartFx.col(c);
		if (w <= 0 || h <= 0 || Col.a(c) == 0) return;
		var m = g.getMatrices();
		m.push();
		m.translate(x, y, 0);
		m.scale(w, h, 1);
		g.fill(0, 0, 1, 1, c);
		m.pop();
	}

	/** Thickness factor 0..1 at x (from the bar's start) for the shape and the ends. */
	static float profile(Design.Bar bar, String shape, float x, float len, float h, float phase) {
		float f = 1f;
		float period = Math.max(5f, h * 3.5f);
		switch (shape) {
			case "wave" -> f = 0.35f + 0.65f * Math.abs((float) Math.sin((x / period) * Math.PI + phase));
			case "spark" -> {
				float k = ((x / period + phase * 0.25f) % 1f + 1f) % 1f;
				f = 0.28f + 0.72f * (float) Math.pow(Math.max(0, 1 - Math.abs(k - 0.5f) * 2), 3);
			}
			default -> { }
		}
		if ("point".equals(bar.caps)) {
			float d = Math.min(x, len - x), ramp = Math.max(1.5f, h * 1.2f);
			f *= Math.max(0.15f, Math.min(1f, d / ramp));
		} else if ("round".equals(bar.caps) && !"bar".equals(shape)) {
			float d = Math.min(x, len - x), rr = Math.min(h / 2f, bar.radius);
			if (rr > 0 && d < rr) f *= (float) Math.sqrt(Math.max(0.05f, 1 - Math.pow((rr - d) / rr, 2)));
		}
		return f;
	}

	/** Bars with the 2.13.0 options, drawn in thin slices (shape, ends, gradient, glow, shine, animation). */
	static void fancy(DrawContext g, Design.Bar bar, float x0, float len, float cy, float h, float level, boolean fromRight, String shape) {
		float t = time(), speed = Math.max(1, Math.min(10, bar.animSpeed)) / 5f;
		String anim = bar.anim == null ? "none" : bar.anim;
		float phase = "shimmer".equals(anim) || "flow".equals(anim) ? t * speed * 3f : 0;
		float pulse = "pulse".equals(anim) ? 0.5f + 0.5f * (float) Math.sin(t * speed * 4) : 0;
		int base = bar.byLevel ? levelColour(bar, level) : bar.color;
		int end = bar.byLevel ? base : bar.color2 != 0 ? bar.color2 : base;
		float fw = len * level;
		float fx0 = fromRight ? len - fw : 0, fx1 = fromRight ? len : fw; // filled span (bar coordinates)
		if ("dots".equals(shape)) {
			int n = Math.max(2, Math.round(len / Math.max(2f, h * 1.6f)));
			float step = len / n, dw = Math.min(h, step * 0.8f);
			for (int i = 0; i < n; i++) {
				float cx = (i + 0.5f) * step;
				float k = fromRight ? (len - cx) / len : cx / len;
				boolean on = fromRight ? cx >= fx0 : cx <= fx1;
				int c = on ? pulse(grad(bar, base, end, k), pulse) : bar.track;
				if (on && bar.glow) round(g, x0 + cx - dw / 2f - bar.glowSize, cy - dw / 2f - bar.glowSize, dw + 2 * bar.glowSize, dw + 2 * bar.glowSize, dw / 2f + bar.glowSize, glowCol(bar, c), glowCol(bar, c));
				if (Col.a(c) > 0) round(g, x0 + cx - dw / 2f, cy - dw / 2f, dw, dw, dw / 2f, c, c);
			}
			return;
		}
		float step = Math.max(0.5f, Math.min(1f, len / 240f));
		boolean sliced = !"bar".equals(shape) || "point".equals(bar.caps);
		if (!sliced) {
			// plain bar shape, flat or round ends, with the new colours / effects
			float r = "flat".equals(bar.caps) ? 0 : bar.radius;
			if (Col.a(bar.outline) > 0) round(g, x0 - 1, cy - h / 2f - 1, len + 2, h + 2, r + 1, bar.outline, bar.outline);
			if (Col.a(bar.track) > 0) round(g, x0, cy - h / 2f, len, h, r, bar.track, bar.track);
			if (fw <= 0.3f) return;
			float fx = x0 + fx0;
			if (bar.glow) {
				float gs = Math.max(0, bar.glowSize);
				int gc = glowCol(bar, base);
				round(g, fx - gs, cy - h / 2f - gs, fw + 2 * gs, h + 2 * gs, r + gs, gc, gc);
			}
			int a = pulse(fromRight ? grad(bar, base, end, 1 - level) : base, pulse);
			int b = pulse(fromRight ? end : grad(bar, base, end, level), pulse);
			if (bar.colorMid != 0 && !bar.byLevel) {
				int n = 12;
				for (int i = 0; i < n; i++) {
					float s0 = i / (float) n, s1 = (i + 1) / (float) n;
					float k0 = fromRight ? 1 - level + level * s0 : level * s0, k1 = fromRight ? 1 - level + level * s1 : level * s1;
					float sx = fx + fw * s0, sw2 = fw * (s1 - s0);
					float rr = i == 0 || i == n - 1 ? Math.min(r, fw / 2f) : 0;
					round(g, sx, cy - h / 2f, sw2 + (i < n - 1 ? 0.05f : 0), h, i == 0 || i == n - 1 ? rr : 0, pulse(grad(bar, base, end, k0), pulse), pulse(grad(bar, base, end, k1), pulse));
				}
			} else round(g, fx, cy - h / 2f, fw, h, Math.min(r, fw / 2f), a, b);
			int sa = Math.max(0, Math.min(100, bar.shineStrength)) * 255 / 100;
			if (bar.shine && h >= 2 && sa > 0) {
				float rr = Math.min(r, fw / 2f);
				round(g, fx + rr, cy - h / 2f, Math.max(0, fw - 2 * rr), Math.max(0.5f, h / 4f), 0, Col.withAlpha(0xFFFFFF, sa), Col.withAlpha(0xFFFFFF, sa));
			}
			if ("flow".equals(anim)) {
				float bw = Math.max(4, len * 0.14f);
				float pos = ((t * speed * 40f) % (fw + bw)) - bw;
				float s0 = Math.max(0, pos), s1 = Math.min(fw, pos + bw);
				if (s1 > s0) round(g, fx + s0, cy - h / 2f, s1 - s0, h, Math.min(r, (s1 - s0) / 2f), 0x00FFFFFF | 0x55000000, 0x00FFFFFF | 0x55000000);
			}
			return;
		}
		// sliced: track, glow, fill, shine
		int slices = Math.max(1, (int) Math.ceil(len / step));
		float sw = len / slices;
		if (Col.a(bar.outline) > 0) for (int i = 0; i < slices; i++) {
			float x = (i + 0.5f) * sw, f = profile(bar, shape, x, len, h, phase);
			rect(g, x0 + i * sw, cy - h * f / 2f - 1, sw + 0.05f, h * f + 2, bar.outline);
		}
		if (Col.a(bar.track) > 0) for (int i = 0; i < slices; i++) {
			float x = (i + 0.5f) * sw, f = profile(bar, shape, x, len, h, phase);
			rect(g, x0 + i * sw, cy - h * f / 2f, sw + 0.05f, h * f, bar.track);
		}
		if (fw <= 0.3f) return;
		float gs = Math.max(0, bar.glowSize);
		float bw = Math.max(4, len * 0.14f), band = "flow".equals(anim) ? ((t * speed * 40f) % (fw + bw)) - bw : -1e9f;
		int sa = Math.max(0, Math.min(100, bar.shineStrength)) * 255 / 100;
		for (int i = 0; i < slices; i++) {
			float x = (i + 0.5f) * sw;
			if (x < fx0 || x > fx1) continue;
			float f = profile(bar, shape, x, len, h, phase);
			if (!"point".equals(bar.caps) && "bar".equals(shape)) f = Math.min(f, profile(bar, shape, x - fx0, fx1 - fx0, h, phase));
			float k = x / len;
			int c = pulse(grad(bar, base, end, k), pulse);
			float inBand = x - fx0 - band;
			if (inBand >= 0 && inBand <= bw) c = Col.lerp(c, 0xFFFFFFFF | (c & 0xFF000000), 0.35f * (float) Math.sin(inBand / bw * Math.PI));
			float hh = h * f;
			if (bar.glow && gs > 0) rect(g, x0 + i * sw, cy - hh / 2f - gs, sw + 0.05f, hh + 2 * gs, glowCol(bar, c));
			rect(g, x0 + i * sw, cy - hh / 2f, sw + 0.05f, hh, c);
			if (bar.shine && sa > 0 && hh >= 2) rect(g, x0 + i * sw, cy - hh / 2f, sw + 0.05f, Math.max(0.5f, hh / 4f), Col.withAlpha(0xFFFFFF, sa));
		}
	}

	static int glowCol(Design.Bar bar, int fill) {
		int c = bar.glowColor != 0 ? bar.glowColor : fill;
		return Col.withAlpha(c, Math.min(255, Col.a(bar.glowColor != 0 ? bar.glowColor : 0xFF000000) * 70 / 255));
	}

	static int pulse(int c, float p) {
		return p <= 0 ? c : (Col.lerp(c, 0xFFFFFFFF, 0.3f * p) & 0x00FFFFFF) | (c & 0xFF000000);
	}

	/**
	 * The bar's text: value (or percent), at the place chosen - along its line (2.17.0: also on bent, ring and own
	 * curves; a ring's "on it" is its middle) - and upright when the bar is turned.
	 */
	static void barText(DrawContext g, Design.Bar bar, BarPath bp, float x0, float x1, float cy, float h, float level, String value) {
		String s = "percent".equals(bar.text) || value == null ? Math.round(level * 100) + "%" : value;
		float sc = Math.max(30, Math.min(200, bar.textSize)) / 100f;
		float tw = HudText.width(s) * sc, tH = 8 * sc;
		float mid = (x0 + x1) / 2f, px, py;
		String pos = bar.textPos == null ? "centre" : bar.textPos;
		if (bp == null) {
			switch (pos) {
				case "left" -> { px = x0 - 2 - tw / 2f; py = cy; }
				case "right" -> { px = x1 + 2 + tw / 2f; py = cy; }
				case "above" -> { px = mid; py = cy - h / 2f - 1 - tH / 2f; }
				case "below" -> { px = mid; py = cy + h / 2f + 1 + tH / 2f; }
				default -> { px = mid; py = cy + 0.5f; }
			}
		} else {
			float[] c = bp.at(bp.len / 2f);
			float off = h / 2f + 1 + tH / 2f;
			switch (pos) {
				case "left" -> {
					float[] a = bp.at(0);
					px = a[0] - a[4] * (2 + tw / 2f);
					py = a[1] - a[5] * (2 + tH / 2f);
				}
				case "right" -> {
					float[] a = bp.at(bp.len);
					px = a[0] + a[4] * (2 + tw / 2f);
					py = a[1] + a[5] * (2 + tH / 2f);
				}
				case "above" -> { px = c[0] + c[2] * off; py = c[1] + c[3] * off; }
				case "below" -> { px = c[0] - c[2] * off; py = c[1] - c[3] * off; }
				default -> {
					if (!Float.isNaN(bp.cx)) { px = bp.cx; py = bp.cy + 0.5f; }
					else { px = c[0]; py = c[1] + 0.5f; }
				}
			}
		}
		float[] p = moved(bar, mid, cy, px, py);
		var m = g.getMatrices();
		m.push();
		m.translate(p[0] - tw / 2f, p[1] - tH / 2f, 0);
		m.scale(sc, sc, 1);
		HudText.drawPlain(g, s, 0, 0, bar.textColor, bar.textShadow);
		m.pop();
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
