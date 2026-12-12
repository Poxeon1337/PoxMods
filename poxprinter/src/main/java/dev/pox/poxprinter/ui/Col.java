package dev.pox.poxprinter.ui;

/** Colour helpers. All colours inside PoxUI are 0xAARRGGBB ints. */
public final class Col {
	private Col() {}

	public static int a(int c) { return c >>> 24; }
	public static int r(int c) { return (c >> 16) & 0xFF; }
	public static int g(int c) { return (c >> 8) & 0xFF; }
	public static int b(int c) { return c & 0xFF; }

	public static int argb(int a, int r, int g, int b) {
		return (clamp(a) << 24) | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
	}

	public static int clamp(int v) { return v < 0 ? 0 : (v > 255 ? 255 : v); }

	public static int withAlpha(int c, int a) { return (c & 0x00FFFFFF) | (clamp(a) << 24); }

	/** Converts between ARGB and the ABGR layout used by NativeImage in 1.21.1 (the swap is symmetric). */
	public static int swapRB(int c) {
		return (c & 0xFF00FF00) | ((c >> 16) & 0xFF) | ((c & 0xFF) << 16);
	}

	/** Normal "source over" alpha compositing. */
	public static int over(int dst, int src) {
		int sa = a(src);
		if (sa == 255) return src;
		if (sa == 0) return dst;
		int da = a(dst);
		if (da == 0) return src;
		float s = sa / 255f, d = da / 255f;
		float oa = s + d * (1 - s);
		int r = Math.round((r(src) * s + r(dst) * d * (1 - s)) / oa);
		int g = Math.round((g(src) * s + g(dst) * d * (1 - s)) / oa);
		int b = Math.round((b(src) * s + b(dst) * d * (1 - s)) / oa);
		return argb(Math.round(oa * 255), r, g, b);
	}

	public static int scaleAlpha(int c, float f) {
		return withAlpha(c, Math.round(a(c) * f));
	}

	public static int lerp(int c1, int c2, float t) {
		return argb(
			Math.round(a(c1) + (a(c2) - a(c1)) * t),
			Math.round(r(c1) + (r(c2) - r(c1)) * t),
			Math.round(g(c1) + (g(c2) - g(c1)) * t),
			Math.round(b(c1) + (b(c2) - b(c1)) * t));
	}

	/** Multiplies the RGB part of c with the RGB tint. */
	public static int tint(int c, int tint) {
		if ((tint & 0xFFFFFF) == 0xFFFFFF) return c;
		return argb(a(c), r(c) * r(tint) / 255, g(c) * g(tint) / 255, b(c) * b(tint) / 255);
	}

	public static int shade(int c, float f) {
		return argb(a(c), Math.round(r(c) * f), Math.round(g(c) * f), Math.round(b(c) * f));
	}

	/** Moves the colour towards white (amount > 0) or black (amount < 0). */
	public static int lighten(int c, float amount) {
		if (amount >= 0) {
			return argb(a(c), Math.round(r(c) + (255 - r(c)) * amount), Math.round(g(c) + (255 - g(c)) * amount), Math.round(b(c) + (255 - b(c)) * amount));
		}
		float f = 1 + amount;
		return argb(a(c), Math.round(r(c) * f), Math.round(g(c) * f), Math.round(b(c) * f));
	}

	/** Max channel difference, including alpha. */
	public static int distance(int c1, int c2) {
		if (a(c1) == 0 && a(c2) == 0) return 0;
		int d = Math.abs(a(c1) - a(c2));
		d = Math.max(d, Math.abs(r(c1) - r(c2)));
		d = Math.max(d, Math.abs(g(c1) - g(c2)));
		return Math.max(d, Math.abs(b(c1) - b(c2)));
	}

	/** @return {h 0..1, s 0..1, v 0..1} */
	public static float[] toHsv(int c) {
		float r = r(c) / 255f, g = g(c) / 255f, b = b(c) / 255f;
		float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
		float d = max - min, h = 0;
		if (d > 0) {
			if (max == r) h = ((g - b) / d) % 6f;
			else if (max == g) h = (b - r) / d + 2f;
			else h = (r - g) / d + 4f;
			h /= 6f;
			if (h < 0) h += 1f;
		}
		float s = max == 0 ? 0 : d / max;
		return new float[] {h, s, max};
	}

	/** @return opaque ARGB colour. */
	public static int fromHsv(float h, float s, float v) {
		h = ((h % 1f) + 1f) % 1f;
		s = Math.max(0, Math.min(1, s));
		v = Math.max(0, Math.min(1, v));
		float c = v * s, x = c * (1 - Math.abs((h * 6f) % 2f - 1)), m = v - c;
		float r, g, b;
		int sector = (int) (h * 6f);
		switch (sector) {
			case 0 -> { r = c; g = x; b = 0; }
			case 1 -> { r = x; g = c; b = 0; }
			case 2 -> { r = 0; g = c; b = x; }
			case 3 -> { r = 0; g = x; b = c; }
			case 4 -> { r = x; g = 0; b = c; }
			default -> { r = c; g = 0; b = x; }
		}
		return argb(255, Math.round((r + m) * 255), Math.round((g + m) * 255), Math.round((b + m) * 255));
	}

	public static String toHex(int c) {
		if (a(c) == 255) return String.format("%06X", c & 0xFFFFFF);
		return String.format("%08X", c);
	}

	/** Parses RRGGBB, AARRGGBB, RGB (with or without #). Returns null if invalid. */
	public static Integer parseHex(String s) {
		if (s == null) return null;
		s = s.trim();
		if (s.startsWith("#")) s = s.substring(1);
		try {
			if (s.length() == 3) {
				int v = Integer.parseInt(s, 16);
				int r = (v >> 8) & 0xF, g = (v >> 4) & 0xF, b = v & 0xF;
				return argb(255, r * 17, g * 17, b * 17);
			}
			if (s.length() == 6) return 0xFF000000 | Integer.parseInt(s, 16);
			if (s.length() == 8) return (int) Long.parseLong(s, 16);
		} catch (NumberFormatException ignored) {
		}
		return null;
	}

	public static int gray(int c) {
		int l = Math.round(r(c) * 0.299f + g(c) * 0.587f + b(c) * 0.114f);
		return argb(a(c), l, l, l);
	}
}
