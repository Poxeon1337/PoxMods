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
		p.plateTop = w.plateTop;
		p.plateBottom = w.plateBottom;
		p.rimLight = w.rimLight;
		p.rimDark = w.rimDark;
		p.label = w.label;
		if (!w.pattern) {
			p.tile = null;
			p.tileW = p.tileH = 0;
		}
		if (w.ownSlots && d.slots != null) socket(p, d.slots);
	}

	/** Socket picture from the design's slot shape: 28 GUI px cell around the 20 px slot, 4 px per GUI px. */
	static void socket(SkinProcessor.Params p, Design.Slots s) {
		int k = Art.K, cell = 28, n = cell * k;
		float side = 20f * Math.max(50, Math.min(150, s.size)) / 100f, half = side / 2f, c = n / 2f;
		String shape = s.shape == null || s.shape.equals("image") ? "rounded" : s.shape;
		float bw = Math.max(0.5f, s.borderWidth);
		String align = s.borderAlign == null ? "inside" : s.borderAlign;
		float in = "outside".equals(align) ? 0 : "centre".equals(align) ? bw / 2f : bw, out = bw - in;
		int[] px = new int[n * n];
		for (int y = 0; y < n; y++)
			for (int x = 0; x < n; x++) {
				float gx = (x + 0.5f - c) / k, gy = (y + 0.5f - c) / k;
				float d = Art.sdf(shape, gx, gy, half, s.corner);
				float fill = clamp(0.5f - d * k);
				float rim = clamp(0.5f - (d - out) * k) * clamp(0.5f + (d + in) * k);
				float gd = d - out;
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
