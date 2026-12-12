package dev.pox.poxprinter.ui;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;

import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Loads icons.png (R = main mask, G = accent mask, B = dim mask) and builds a coloured copy
 * for every colour combination that is used. Drawn with smooth filtering so the 48px
 * pictures stay sharp at every GUI scale.
 */
public final class IconAtlas {
	private IconAtlas() {}

	private static int[] masks;
	private static int aw, ah;
	private static boolean failed;
	private static final Map<String, DynTex> cache = new LinkedHashMap<>(16, 0.75f, true);

	private static boolean load() {
		if (masks != null) return true;
		if (failed) return false;
		try (InputStream in = IconAtlas.class.getResourceAsStream(UiSettings.ICON_ATLAS)) {
			if (in == null) throw new IllegalStateException("icons.png missing");
			NativeImage img = NativeImage.read(NativeImage.Format.RGBA, in);
			try {
				aw = img.getWidth();
				ah = img.getHeight();
				masks = new int[aw * ah];
				for (int y = 0; y < ah; y++)
					for (int x = 0; x < aw; x++) masks[y * aw + x] = Col.swapRB(img.getColor(x, y));
			} finally {
				img.close();
			}
			return true;
		} catch (Exception e) {
			failed = true;
			return false;
		}
	}

	private static DynTex colored(int main, int accent, int dim) {
		String key = Integer.toHexString(main) + "/" + Integer.toHexString(accent) + "/" + Integer.toHexString(dim);
		DynTex t = cache.get(key);
		if (t != null) return t;
		int[] out = new int[masks.length];
		for (int i = 0; i < masks.length; i++) {
			int c = masks[i];
			int m = (c >> 16) & 0xFF, a = (c >> 8) & 0xFF, d = c & 0xFF;
			int sum = m + a + d;
			if (sum == 0) continue;
			// weighted colour of the three layers, alpha from coverage and the colour's own alpha
			float r = (Col.r(main) * m + Col.r(accent) * a + Col.r(dim) * d) / (float) sum;
			float g = (Col.g(main) * m + Col.g(accent) * a + Col.g(dim) * d) / (float) sum;
			float b = (Col.b(main) * m + Col.b(accent) * a + Col.b(dim) * d) / (float) sum;
			float al = (Col.a(main) * m + Col.a(accent) * a + Col.a(dim) * d) / (float) sum / 255f;
			int alpha = Math.round(Math.min(255, sum) * al);
			out[i] = Col.argb(alpha, Math.round(r), Math.round(g), Math.round(b));
		}
		t = new DynTex("icons");
		t.linear = true;
		t.upload(out, aw, ah);
		cache.put(key, t);
		if (cache.size() > 32) {
			String eldest = cache.keySet().iterator().next();
			DynTex old = cache.remove(eldest);
			if (old != null) old.close();
		}
		return t;
	}

	/** @return false if the atlas could not be loaded (caller may draw a fallback). */
	public static boolean draw(DrawContext g, Icon icon, float x, float y, float size, int main, int accent, int dim) {
		if (!load()) return false;
		DynTex t = colored(main, accent, dim);
		t.drawRegion(g, x, y, size, size, icon.u(), icon.v(), Icon.CELL, Icon.CELL);
		return true;
	}
}
