package dev.pox.poxhotbar.design;

import dev.pox.poxhotbar.skin.SkinProcessor;

/**
 * Own colours and slot sockets for the window designs (inventory, chests ...) and the Cobblemon party tiles, both made
 * from the same style data ({@code SkinProcessor.Params}).
 */
public final class WindowDesign {
	private WindowDesign() {}

	/** Changes a style's window data by the chosen design (nothing without a design or its Windows part). */
	public static void apply(SkinProcessor.Params p) {
		Design d = Design.chosen();
		if (p == null || d == null || d.windows == null) return;
		Design.Windows w = d.windows;
		float op = Math.max(0, Math.min(100, w.opacity)) / 100f;
		p.plateTop = scaleA(w.plateTop, op);
		p.plateBottom = scaleA(w.plateBottom, op);
		p.rimLight = w.rimLight;
		p.rimDark = w.rimDark;
		p.label = w.label;
		p.opacity = Math.max(0, Math.min(100, w.darkOpacity)) / 100f;
		p.rimOpacity = Math.max(0, Math.min(100, w.rimOpacity)) / 100f;
		p.well = w.well;
		if (!w.pattern) {
			p.tile = null;
			p.tileW = p.tileH = 0;
		}
		// own background (2.13.3): it replaces the plate, so the plate is left clear (the background is drawn behind)
		if (w.background != null && !"design".equals(w.background.type) && !"none".equals(w.background.type)) {
			p.plateTop = p.plateTop & 0x00FFFFFF;
			p.plateBottom = p.plateBottom & 0x00FFFFFF;
			p.tile = null;
			p.tileW = p.tileH = 0;
		}
		Design.Slots s = w.slots != null ? w.slots : w.ownSlots ? d.slots : null;
		if (s != null) socket(p, d, s);
	}

	/** The party tiles' data: the window data, with the party's own colours and solidity. */
	public static SkinProcessor.Params party(SkinProcessor.Params base) {
		Design d = Design.chosen();
		if (base == null || d == null || d.party == null) return base;
		Design.Party pa = d.party;
		SkinProcessor.Params p = base.copy();
		float op = Math.max(0, Math.min(100, pa.opacity)) / 100f;
		if (pa.ownColours) {
			p.plateTop = pa.plateTop;
			p.plateBottom = pa.plateBottom;
			p.rimLight = pa.rimLight;
			p.rimDark = pa.rimDark;
		}
		// 2.13.4 (owner 2026-12-18: red corners): a colour / gradient behind the tiles becomes the tile's own plate, in
		// its exact rounded shape (drawn behind, its square corners and frame line showed around the round tile and in
		// the portrait frame's corners); a picture replaces the plate like the window background does
		Design.Bg bg = pa.background;
		if (bg != null && ("colour".equals(bg.type) || "gradient".equals(bg.type))) {
			float bo = Math.max(0, Math.min(100, bg.opacity)) / 100f;
			p.plateTop = scaleA(bg.color, bo);
			p.plateBottom = scaleA("gradient".equals(bg.type) ? bg.color2 : bg.color, bo);
			p.tile = null;
			p.tileW = p.tileH = 0;
		} else if (bg != null && "image".equals(bg.type)) {
			p.plateTop = p.plateTop & 0x00FFFFFF;
			p.plateBottom = p.plateBottom & 0x00FFFFFF;
			p.tile = null;
			p.tileW = p.tileH = 0;
		}
		p.plateTop = scaleA(p.plateTop, op);
		p.plateBottom = scaleA(p.plateBottom, op);
		p.opacity = p.opacity * op;
		return p;
	}

	static int scaleA(int argb, float f) {
		int a = Math.round(((argb >>> 24) & 255) * Math.max(0, Math.min(1, f)));
		return (a << 24) | (argb & 0xFFFFFF);
	}

	/** Socket picture from the design's slot shape: 28 GUI px cell around the 20 px slot, 4 px per GUI px. */
	static void socket(SkinProcessor.Params p, Design d, Design.Slots s) {
		int k = Art.K, cell = 28, n = cell * k;
		if ("image".equals(s.shape) && s.image != null && !s.image.isEmpty()) {
			int[] pic = Art.pixels(d.folder().resolve(s.image));
			if (pic != null) {
				int pw = pic[0], ph = pic[1];
				float side = 20f * Math.max(50, Math.min(150, s.size)) / 100f + 4;
				int[] out = new int[n * n];
				float o = (cell - side) / 2f * k, sz = side * k;
				for (int y = 0; y < n; y++)
					for (int x = 0; x < n; x++) {
						float u = (x + 0.5f - o) / sz, v = (y + 0.5f - o) / sz;
						if (u < 0 || v < 0 || u >= 1 || v >= 1) continue;
						out[y * n + x] = pic[2 + Math.min(ph - 1, (int) (v * ph)) * pw + Math.min(pw - 1, (int) (u * pw))];
					}
				p.socket = out;
				p.socketW = n;
				p.socketH = n;
				p.socketCell = cell;
				return;
			}
		}
		float side = 20f * Math.max(50, Math.min(150, s.size)) / 100f, half = side / 2f, c = n / 2f;
		String shape = s.shape == null || s.shape.equals("image") ? "rounded" : s.shape;
		float bw = Math.max(0.5f, s.borderWidth);
		String align = s.borderAlign == null ? "inside" : s.borderAlign;
		float in = "outside".equals(align) ? 0 : "centre".equals(align) ? bw / 2f : bw, out = bw - in;
		int[] px = new int[n * n];
		for (int y = 0; y < n; y++)
			for (int x = 0; x < n; x++) {
				float gx = (x + 0.5f - c) / k, gy = (y + 0.5f - c) / k;
				float dd = Art.sdf(shape, gx, gy, half, s.corner);
				float fill = clamp(0.5f - dd * k);
				float rim = clamp(0.5f - (dd - out) * k) * clamp(0.5f + (dd + in) * k);
				float gd = dd - out;
				float glow = !s.glow || gd <= 0 ? 0 : (float) Math.pow(clamp(1f - gd / Art.GLOW), 2) * 0.35f;
				int col = 0;
				col = over(col, withA(s.border, glow));
				col = over(col, withA(s.fill, fill));
				col = over(col, withA(s.border, rim));
				px[y * n + x] = col;
			}
		p.socket = px;
		p.socketW = n;
		p.socketH = n;
		p.socketCell = cell;
	}

	private static float clamp(float v) {
		return v < 0 ? 0 : v > 1 ? 1 : v;
	}

	private static int withA(int argb, float f) {
		int a = Math.round(((argb >>> 24) & 255) * clamp(f));
		return (a << 24) | (argb & 0xFFFFFF);
	}

	/** source over destination, straight alpha */
	private static int over(int dst, int src) {
		int sa = src >>> 24;
		if (sa == 255) return src;
		if (sa == 0) return dst;
		int da = dst >>> 24;
		float s = sa / 255f, dd = da / 255f, oa = s + dd * (1 - s);
		if (oa <= 0) return 0;
		int r = Math.round((((src >> 16) & 255) * s + ((dst >> 16) & 255) * dd * (1 - s)) / oa);
		int g = Math.round((((src >> 8) & 255) * s + ((dst >> 8) & 255) * dd * (1 - s)) / oa);
		int b = Math.round(((src & 255) * s + (dst & 255) * dd * (1 - s)) / oa);
		return (Math.round(oa * 255) << 24) | (r << 16) | (g << 8) | b;
	}
}
