package dev.pox.poxhotbar;

/**
 * Own colours per designed style: hue turn, saturation and brightness on the style's pictures (hotbar atlas, window
 * skin colours and sockets, party tiles). Greys stay grey, so metal and glass keep their look. The health symbol keeps
 * its colour unless the player switches it on. Pixels are ARGB.
 */
public final class Recolor {
	private Recolor() {}

	/** Turns one colour; c = {hue -180..180, saturation 0..2, brightness 0.5..1.5, health 0/1}. */
	public static int apply(int argb, double[] c) {
		return matrix(c).apply(argb);
	}

	public static void apply(int[] px, double[] c) {
		if (px == null) return;
		Mat m = matrix(c);
		for (int i = 0; i < px.length; i++) px[i] = m.apply(px[i]);
	}

	/** Hue turn, saturation and brightness as one 3x3 colour matrix. */
	public static Mat matrix(double[] c) {
		double t = Math.toRadians(c[0]), cos = Math.cos(t), sin = Math.sin(t);
		double[] h = {
			.213 + cos * .787 - sin * .213, .715 - cos * .715 - sin * .715, .072 - cos * .072 + sin * .928,
			.213 - cos * .213 + sin * .143, .715 + cos * .285 + sin * .140, .072 - cos * .072 - sin * .283,
			.213 - cos * .213 - sin * .787, .715 - cos * .715 + sin * .715, .072 + cos * .928 + sin * .072};
		double s = c[1], lr = .2126 * (1 - s), lg = .7152 * (1 - s), lb = .0722 * (1 - s);
		double[] sat = {lr + s, lg, lb, lr, lg + s, lb, lr, lg, lb + s};
		double[] m = new double[9];
		for (int r = 0; r < 3; r++)
			for (int k = 0; k < 3; k++)
				m[r * 3 + k] = c[2] * (sat[r * 3] * h[k] + sat[r * 3 + 1] * h[3 + k] + sat[r * 3 + 2] * h[6 + k]);
		return new Mat(m);
	}

	public record Mat(double[] m) {
		public int apply(int argb) {
			int a = argb >>> 24;
			if (a == 0) return argb;
			double r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255;
			return a << 24 | clamp(m[0] * r + m[1] * g + m[2] * b) << 16 | clamp(m[3] * r + m[4] * g + m[5] * b) << 8
				| clamp(m[6] * r + m[7] * g + m[8] * b);
		}
	}

	private static int clamp(double v) {
		return v <= 0 ? 0 : v >= 255 ? 255 : (int) Math.round(v);
	}

	/** Colours of a style changed: every picture made from the styles is made again on next use. */
	public static void changed() {
		ArtStyle.invalidateAll();
		dev.pox.poxhotbar.skin.ScreenSkins.invalidateAll();
		dev.pox.poxhotbar.party.PartyHud.invalidate();
	}
}
