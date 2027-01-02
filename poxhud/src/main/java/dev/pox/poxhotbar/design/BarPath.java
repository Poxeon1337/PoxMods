package dev.pox.poxhotbar.design;

import dev.pox.poxhotbar.Tint;
import dev.pox.poxhotbar.ui.Col;
import net.minecraft.client.gui.DrawContext;

/**
 * 2.17.0 (owner 2027-01-02: "curves for the bars"): the line a bar follows - straight, bent (an arc through both
 * ends), part of a ring or an own curve (cubic Bezier with two handles) - and the bar drawn along it as one smooth
 * band of quads: outline, track, glow, fill, shine, pieces, dots, own pictures. Fill from the start, the end, the
 * middle out or both ends in. Local GUI px (the bar's own move / turn is a matrix around it).
 */
final class BarPath {
	final float[] px, py, nx, ny, s;
	final int n;
	final float len;
	final boolean closed;
	/** ring: its centre (text "on it" goes there) */
	float cx = Float.NaN, cy = Float.NaN;
	/** own curve: start, handles, end (for the designer's handles) */
	float[] ctrl;

	BarPath(float[] xs, float[] ys, boolean closed) {
		this.n = xs.length;
		this.px = xs;
		this.py = ys;
		this.closed = closed;
		nx = new float[n];
		ny = new float[n];
		s = new float[n];
		for (int i = 1; i < n; i++) s[i] = s[i - 1] + (float) Math.hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]);
		len = Math.max(0.001f, s[n - 1]);
		for (int i = 0; i < n; i++) {
			int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 1);
			if (closed && (i == 0 || i == n - 1)) {
				a = n - 2;
				b = 1;
			}
			float tx = xs[b] - xs[a], ty = ys[b] - ys[a];
			float l = (float) Math.hypot(tx, ty);
			if (l < 1e-5f) {
				tx = 1;
				ty = 0;
				l = 1;
			}
			nx[i] = ty / l;
			ny[i] = -tx / l;
		}
	}

	/** The path of a bar placed from x0 to x1 on the line cy (the bar's length setting already applied). */
	static BarPath of(Design.Bar bar, float x0, float x1, float cy) {
		String p = bar.path == null ? "line" : bar.path;
		float mid = (x0 + x1) / 2f, half = (x1 - x0) / 2f;
		switch (p) {
			case "bend" -> {
				float sag = Math.max(-100, Math.min(100, bar.bend)) / 100f * half;
				if (Math.abs(sag) < 0.05f) return line(x0, x1, cy);
				// circle through both ends and the middle lifted by sag (up = - y)
				float r = (half * half + sag * sag) / (2 * Math.abs(sag));
				float ccy = sag > 0 ? cy - sag + r : cy - sag - r;
				double a0 = Math.atan2(cy - ccy, x0 - mid), a1 = Math.atan2(cy - ccy, x1 - mid);
				// from the left end to the right end over the lifted middle
				if (sag > 0 && a1 < a0) a1 += 2 * Math.PI;
				if (sag < 0 && a1 > a0) a1 -= 2 * Math.PI;
				int k = Math.max(16, Math.min(160, (int) Math.ceil(Math.abs(a1 - a0) * r / 1.2f)));
				float[] xs = new float[k + 1], ys = new float[k + 1];
				for (int i = 0; i <= k; i++) {
					double a = a0 + (a1 - a0) * i / k;
					xs[i] = mid + (float) (Math.cos(a) * r);
					ys[i] = ccy + (float) (Math.sin(a) * r);
				}
				return new BarPath(xs, ys, false);
			}
			case "ring" -> {
				float r = Math.max(2, Math.min(120, bar.ringRadius));
				float arc = Math.max(20, Math.min(360, bar.ringArc));
				boolean closed = arc >= 359.5f;
				double a0 = Math.toRadians(-90 - arc / 2f), a1 = Math.toRadians(-90 + arc / 2f);
				int k = Math.max(16, Math.min(240, (int) Math.ceil(Math.toRadians(arc) * r / 1.2f)));
				float[] xs = new float[k + 1], ys = new float[k + 1];
				for (int i = 0; i <= k; i++) {
					double a = a0 + (a1 - a0) * i / k;
					xs[i] = mid + (float) (Math.cos(a) * r);
					ys[i] = cy + (float) (Math.sin(a) * r);
				}
				if (closed) {
					xs[k] = xs[0];
					ys[k] = ys[0];
				}
				BarPath bp = new BarPath(xs, ys, closed);
				bp.cx = mid;
				bp.cy = cy;
				return bp;
			}
			case "curve" -> {
				float[] c = bar.curve == null || bar.curve.length < 4 ? new float[] {24, -10, -24, -10} : bar.curve;
				float ax = x0, ay = cy, bx = x0 + c[0], by = cy + c[1], qx = x1 + c[2], qy = cy + c[3], ex = x1, ey = cy;
				int k = 96;
				float[] xs = new float[k + 1], ys = new float[k + 1];
				for (int i = 0; i <= k; i++) {
					float t = i / (float) k, u = 1 - t;
					xs[i] = u * u * u * ax + 3 * u * u * t * bx + 3 * u * t * t * qx + t * t * t * ex;
					ys[i] = u * u * u * ay + 3 * u * u * t * by + 3 * u * t * t * qy + t * t * t * ey;
				}
				BarPath bp = new BarPath(xs, ys, false);
				bp.ctrl = new float[] {ax, ay, bx, by, qx, qy, ex, ey};
				return bp;
			}
			default -> {
				return line(x0, x1, cy);
			}
		}
	}

	static BarPath line(float x0, float x1, float cy) {
		return new BarPath(new float[] {x0, x1}, new float[] {cy, cy}, false);
	}

	/** {x, y, nx, ny, tx, ty} at length t along the path. */
	float[] at(float t) {
		if (t <= 0) return point(0, 0);
		if (t >= len) return point(n - 2, 1);
		int lo = 0, hi = n - 1;
		while (hi - lo > 1) {
			int m = (lo + hi) >>> 1;
			if (s[m] <= t) lo = m;
			else hi = m;
		}
		float seg = s[hi] - s[lo];
		return point(lo, seg <= 0 ? 0 : (t - s[lo]) / seg);
	}

	private float[] point(int i, float f) {
		int j = Math.min(n - 1, i + 1);
		float x = px[i] + (px[j] - px[i]) * f, y = py[i] + (py[j] - py[i]) * f;
		float ux = nx[i] + (nx[j] - nx[i]) * f, uy = ny[i] + (ny[j] - ny[i]) * f;
		float l = (float) Math.hypot(ux, uy);
		if (l < 1e-5f) {
			ux = 0;
			uy = -1;
			l = 1;
		}
		ux /= l;
		uy /= l;
		return new float[] {x, y, ux, uy, -uy, ux};
	}

	// ------------------------------------------------------------------ drawing

	/** Filled spans along the path for the fill setting and the level. */
	float[][] spans(Design.Bar bar, float level, boolean fromRight) {
		String f = bar.fill == null || "style".equals(bar.fill) ? (fromRight ? "end" : "start") : bar.fill;
		float l = len * Math.max(0, Math.min(1, level));
		if (l <= 0.001f) return new float[0][];
		return switch (f) {
			case "end" -> new float[][] {{len - l, len}};
			case "centre" -> new float[][] {{len / 2f - l / 2f, len / 2f + l / 2f}};
			case "ends" -> l >= len - 0.01f ? new float[][] {{0, len}} : new float[][] {{0, l / 2f}, {len - l / 2f, len}};
			default -> new float[][] {{0, l}};
		};
	}

	/** Thickness factor of the form (wave, spark) at t. */
	float form(Design.Bar bar, String shape, float t, float h, float phase) {
		float period = Math.max(5f, h * 3.5f);
		return switch (shape) {
			case "wave" -> 0.35f + 0.65f * Math.abs((float) Math.sin((t / period) * Math.PI + phase));
			case "spark" -> {
				float k = ((t / period + phase * 0.25f) % 1f + 1f) % 1f;
				yield 0.28f + 0.72f * (float) Math.pow(Math.max(0, 1 - Math.abs(k - 0.5f) * 2), 3);
			}
			default -> 1f;
		};
	}

	/** Thickness factor of the ends of a piece from a to b at t (round, point, flat). */
	static float cap(Design.Bar bar, float t, float a, float b, float h) {
		float d = Math.min(t - a, b - t);
		if (d < 0) return 0;
		String caps = bar.caps == null ? "round" : bar.caps;
		if ("point".equals(caps)) {
			float ramp = Math.max(1.5f, h * 1.2f);
			return Math.max(0.15f, Math.min(1f, d / ramp));
		}
		if ("round".equals(caps)) {
			float rr = Math.min(h / 2f, bar.radius);
			if (rr > 0 && d < rr) return (float) Math.sqrt(Math.max(0.05f, 1 - Math.pow((rr - d) / rr, 2)));
		}
		return 1f;
	}

	interface Fn {
		float at(float t);
	}

	interface ColFn {
		int at(float t);
	}

	/** Growing buffer of colour quads. */
	static final class Quads {
		float[] xy = new float[8 * 256];
		int[] col = new int[4 * 256];
		int n;

		void add(float ax, float ay, float bx, float by, float cx, float cy, float dx, float dy, int ca, int cb, int cc, int cd) {
			if (n * 8 + 8 > xy.length) {
				xy = java.util.Arrays.copyOf(xy, xy.length * 2);
				col = java.util.Arrays.copyOf(col, col.length * 2);
			}
			int o = n * 8;
			xy[o] = ax; xy[o + 1] = ay; xy[o + 2] = bx; xy[o + 3] = by;
			xy[o + 4] = cx; xy[o + 5] = cy; xy[o + 6] = dx; xy[o + 7] = dy;
			int c = n * 4;
			col[c] = ca; col[c + 1] = cb; col[c + 2] = cc; col[c + 3] = cd;
			n++;
		}

		void draw(DrawContext g) {
			Tint.colorQuads(g, xy, col, n);
			n = 0;
		}
	}

	float step() {
		return Math.max(0.35f, Math.min(1f, len / 320f));
	}

	/** Band between a and b from the offset bottom(t) to top(t) (along the normal, + = top side). */
	void band(Quads q, float a, float b, Fn top, Fn bottom, ColFn c) {
		if (b - a <= 0.01f) return;
		float st = step();
		float t0 = a;
		float[] p0 = at(t0);
		float tp0 = top.at(t0), bt0 = bottom.at(t0);
		int c0 = c.at(t0);
		while (t0 < b - 1e-4f) {
			float t1 = Math.min(b, t0 + st);
			float[] p1 = at(t1);
			float tp1 = top.at(t1), bt1 = bottom.at(t1);
			int c1 = c.at(t1);
			if (tp0 > bt0 || tp1 > bt1) {
				q.add(p0[0] + p0[2] * tp0, p0[1] + p0[3] * tp0, p0[0] + p0[2] * bt0, p0[1] + p0[3] * bt0,
					p1[0] + p1[2] * bt1, p1[1] + p1[3] * bt1, p1[0] + p1[2] * tp1, p1[1] + p1[3] * tp1, c0, c0, c1, c1);
			}
			t0 = t1;
			p0 = p1;
			tp0 = tp1;
			bt0 = bt1;
			c0 = c1;
		}
	}

	/** Pieces of the bar: [a, b] pairs (one piece = the whole length). */
	float[][] pieces(Design.Bar bar) {
		int segs = Math.max(0, Math.min(40, bar.segments));
		if (segs <= 1) return new float[][] {{0, len}};
		float gap = Math.max(0.5f, Math.min(1.5f, len / segs * 0.15f));
		float sw = (len - gap * (segs - 1)) / segs;
		float[][] out = new float[segs][];
		for (int i = 0; i < segs; i++) out[i] = new float[] {i * (sw + gap), i * (sw + gap) + sw};
		return out;
	}

	/** The bar along the path: all its settings except pictures, icons and text. */
	void draw(DrawContext g, Design.Bar bar, float h, float level, boolean fromRight) {
		String shape = bar.shape == null ? "bar" : bar.shape;
		float t = CustomDraw.time(), speed = Math.max(1, Math.min(10, bar.animSpeed)) / 5f;
		String anim = bar.anim == null ? "none" : bar.anim;
		float phase = "shimmer".equals(anim) || "flow".equals(anim) ? t * speed * 3f : 0;
		float pulse = "pulse".equals(anim) ? 0.5f + 0.5f * (float) Math.sin(t * speed * 4) : 0;
		int base = bar.byLevel ? CustomDraw.levelColour(bar, level) : bar.color;
		int end = bar.byLevel ? base : bar.color2 != 0 ? bar.color2 : base;
		float[][] spans = spans(bar, level, fromRight);
		if ("dots".equals(shape)) {
			dots(g, bar, h, spans, base, end, pulse);
			return;
		}
		Quads q = new Quads();
		float[][] pieces = pieces(bar);
		boolean capsOn = !closed;
		float hh = h / 2f;
		Fn prof = x -> hh * form(bar, shape, x, h, phase) * (capsOn ? cap(bar, x, 0, len, h) : 1f);
		// outline
		if (Col.a(bar.outline) > 0) {
			for (float[] pc : pieces) band(q, pc[0], pc[1], x -> piece(bar, prof, x, pc, h) + 1, x -> -piece(bar, prof, x, pc, h) - 1, x -> bar.outline);
			q.draw(g);
		}
		// track
		if (Col.a(bar.track) > 0) {
			for (float[] pc : pieces) band(q, pc[0], pc[1], x -> piece(bar, prof, x, pc, h), x -> -piece(bar, prof, x, pc, h), x -> bar.track);
			q.draw(g);
		}
		if (spans.length == 0) return;
		float bw = Math.max(4, len * 0.14f);
		float flowAt = "flow".equals(anim) ? ((t * speed * 40f) % (len + bw)) - bw : -1e9f;
		ColFn fillCol = x -> {
			int c = CustomDraw.pulse(CustomDraw.grad(bar, base, end, x / len), pulse);
			float in = x - flowAt;
			if (in >= 0 && in <= bw) c = Col.lerp(c, 0xFFFFFFFF | (c & 0xFF000000), 0.35f * (float) Math.sin(in / bw * Math.PI));
			return c;
		};
		// glow
		if (bar.glow && bar.glowSize > 0) {
			float gs = bar.glowSize;
			for (float[] sp : spans)
				for (float[] pc : pieces) {
					float a = Math.max(sp[0], pc[0]), b = Math.min(sp[1], pc[1]);
					if (b <= a) continue;
					band(q, a, b, x -> fillW(bar, prof, x, pc, a, b, h) + gs, x -> -fillW(bar, prof, x, pc, a, b, h) - gs, x -> CustomDraw.glowCol(bar, fillCol.at(x)));
				}
			q.draw(g);
		}
		// fill
		for (float[] sp : spans)
			for (float[] pc : pieces) {
				float a = Math.max(sp[0], pc[0]), b = Math.min(sp[1], pc[1]);
				if (b <= a) continue;
				band(q, a, b, x -> fillW(bar, prof, x, pc, a, b, h), x -> -fillW(bar, prof, x, pc, a, b, h), fillCol);
			}
		q.draw(g);
		// shine on the top side
		int sa = Math.max(0, Math.min(100, bar.shineStrength)) * 255 / 100;
		if (bar.shine && h >= 2 && sa > 0) {
			int sc = Col.withAlpha(0xFFFFFF, sa);
			for (float[] sp : spans)
				for (float[] pc : pieces) {
					float a = Math.max(sp[0], pc[0]), b = Math.min(sp[1], pc[1]);
					if (b <= a) continue;
					band(q, a, b, x -> fillW(bar, prof, x, pc, a, b, h), x -> {
						float w = fillW(bar, prof, x, pc, a, b, h);
						return w - Math.max(0.25f, w / 2f);
					}, x -> sc);
				}
			q.draw(g);
		}
	}

	/** Half thickness of a piece at x (its own round / pointed ends). */
	private float piece(Design.Bar bar, Fn prof, float x, float[] pc, float h) {
		float w = prof.at(x);
		if (pc[0] > 0.001f || pc[1] < len - 0.001f) w = Math.min(w, h / 2f * cap(bar, x, pc[0], pc[1], h));
		return w;
	}

	/** Half thickness of the fill at x: the piece and, with round ends, the fill's own ends. */
	private float fillW(Design.Bar bar, Fn prof, float x, float[] pc, float a, float b, float h) {
		float w = piece(bar, prof, x, pc, h);
		if ("round".equals(bar.caps == null ? "round" : bar.caps) && (a > 0.001f || b < len - 0.001f)) w = Math.min(w, h / 2f * cap(bar, x, a, b, h));
		return w;
	}

	private void dots(DrawContext g, Design.Bar bar, float h, float[][] spans, int base, int end, float pulse) {
		int k = Math.max(2, Math.round(len / Math.max(2f, h * 1.6f)));
		float st = len / k, dw = Math.min(h, st * 0.8f);
		for (int i = 0; i < k; i++) {
			float x = (closed ? i : i + 0.5f) * st;
			float[] p = at(x);
			boolean on = false;
			for (float[] sp : spans) if (x >= sp[0] - 0.01f && x <= sp[1] + 0.01f) on = true;
			int c = on ? CustomDraw.pulse(CustomDraw.grad(bar, base, end, x / len), pulse) : bar.track;
			if (on && bar.glow) {
				float gs = bar.glowSize;
				CustomDraw.round(g, p[0] - dw / 2f - gs, p[1] - dw / 2f - gs, dw + 2 * gs, dw + 2 * gs, dw / 2f + gs, CustomDraw.glowCol(bar, c), CustomDraw.glowCol(bar, c));
			}
			if (Col.a(c) > 0) CustomDraw.round(g, p[0] - dw / 2f, p[1] - dw / 2f, dw, dw, dw / 2f, c, c);
		}
	}

	/** Own fill / track pictures along the path (the picture's width runs along the bar). */
	void pictures(DrawContext g, Design.Bar bar, Art.Pic fillPic, Art.Pic trackPic, float ph, float level, boolean fromRight) {
		float hh = ph / 2f;
		if (trackPic != null) texBand(g, trackPic, bar.tintImage ? bar.track | 0xFF000000 : 0xFFFFFFFF, 0, len, hh, x -> x / len);
		else if (Col.a(bar.track) > 0) {
			Quads q = new Quads();
			band(q, 0, len, x -> hh, x -> -hh, x -> bar.track);
			q.draw(g);
		}
		float[][] spans = spans(bar, level, fromRight);
		int tint = bar.tintImage ? bar.color : 0xFFFFFFFF;
		for (float[] sp : spans) {
			float a = sp[0], b = sp[1];
			if (fillPic == null) {
				Quads q = new Quads();
				band(q, a, b, x -> hh, x -> -hh, x -> CustomDraw.grad(bar, bar.color, bar.color2 != 0 ? bar.color2 : bar.color, x / len));
				q.draw(g);
				continue;
			}
			switch (bar.imageFit == null ? "reveal" : bar.imageFit) {
				case "squeeze" -> texBand(g, fillPic, tint, a, b, hh, x -> (x - a) / Math.max(0.01f, b - a));
				case "tile" -> {
					float tl = Math.max(1, ph * fillPic.w / (float) Math.max(1, fillPic.h));
					for (float x = a; x < b - 0.01f; x += tl) {
						float x0 = x, x1 = Math.min(b, x + tl);
						texBand(g, fillPic, tint, x0, x1, hh, v -> (v - x0) / tl);
					}
				}
				default -> texBand(g, fillPic, tint, a, b, hh, x -> x / len);
			}
		}
	}

	/** Picture band from a to b: u by uAt (0..1 of the picture), v across (top to bottom). */
	private void texBand(DrawContext g, Art.Pic p, int argb, float a, float b, float hh, Fn uAt) {
		if (b - a <= 0.01f) return;
		float st = step();
		int count = (int) Math.ceil((b - a) / st);
		float[] d = new float[count * 16];
		int n = 0;
		float t0 = a;
		float[] p0 = at(t0);
		while (t0 < b - 1e-4f && n < count) {
			float t1 = Math.min(b, t0 + st);
			float[] p1 = at(t1);
			float u0 = p.u() + p.w * Math.max(0, Math.min(1, uAt.at(t0))), u1 = p.u() + p.w * Math.max(0, Math.min(1, uAt.at(t1)));
			float v0 = p.v(), v1 = p.v() + p.h;
			int o = n * 16;
			d[o] = p0[0] + p0[2] * hh; d[o + 1] = p0[1] + p0[3] * hh; d[o + 2] = u0; d[o + 3] = v0;
			d[o + 4] = p0[0] - p0[2] * hh; d[o + 5] = p0[1] - p0[3] * hh; d[o + 6] = u0; d[o + 7] = v1;
			d[o + 8] = p1[0] - p1[2] * hh; d[o + 9] = p1[1] - p1[3] * hh; d[o + 10] = u1; d[o + 11] = v1;
			d[o + 12] = p1[0] + p1[2] * hh; d[o + 13] = p1[1] + p1[3] * hh; d[o + 14] = u1; d[o + 15] = v0;
			n++;
			t0 = t1;
			p0 = p1;
		}
		Tint.texQuads(g, p.tex, argb, d, n);
	}
}
