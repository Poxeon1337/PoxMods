package dev.pox.poxhotbar;

import dev.pox.poxhotbar.ui.DynTex;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.DrawContext;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * User image for the centre symbol: config/poxhotbar/symbol.png (PNG with transparent background).
 * The empty part is drawn darkened, the filled part (health) in the image's own colours.
 */
public final class CustomSymbol {
	private CustomSymbol() {}

	private static DynTex tex;
	private static boolean tried;
	private static String status = "";

	public static Path folder() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxhud");
	}

	public static Path file() {
		return folder().resolve("symbol.png");
	}

	public static void reload() {
		if (tex != null) tex.close();
		tex = null;
		tried = false;
		load();
	}

	private static boolean load() {
		if (tex != null) return true;
		if (tried) return false;
		tried = true;
		try {
			Files.createDirectories(folder());
		} catch (Exception ignored) {
		}
		Path f = file();
		if (!Files.exists(f)) {
			status = "symbol.png not found";
			return false;
		}
		try (InputStream in = Files.newInputStream(f)) {
			tex = HudArt.upload(in, "custom");
			status = "Loaded " + tex.width() + " x " + tex.height();
			return true;
		} catch (Exception e) {
			status = "Could not read symbol.png";
			tex = null;
			return false;
		}
	}

	public static boolean available() {
		return load();
	}

	public static String status() {
		load();
		return status;
	}

	/** Position of the picture inside the emblem cell, keeping its aspect ratio. {x, y, w, h} */
	private static float[] fit(float cx, float cy) {
		float bw = 46, bh = 42;
		float s = Math.min(bw / tex.width(), bh / tex.height());
		float w = tex.width() * s, h = tex.height() * s;
		return new float[] {cx + 4 + (bw - w) / 2, cy + 5 + (bh - h) / 2, w, h};
	}

	/** Whole picture with a tint (used darkened for the empty part and as glow). */
	public static void draw(DrawContext g, float cellX, float cellY, int argb) {
		if (!load()) return;
		float[] r = fit(cellX, cellY);
		HudArt.Atlas a = atlas();
		a.draw(g, argb, r[0], r[1], r[2], r[3], 0, 0, tex.width(), tex.height());
	}

	/** Filled part in the original colours. */
	public static void liquid(DrawContext g, float cellX, float cellY, float level, float time, float amp, int argb) {
		if (!load() || level <= 0) return;
		float[] r = fit(cellX, cellY);
		HudArt.Atlas a = atlas();
		int tw = tex.width(), th = tex.height();
		if (level >= 0.999f) amp = 0;
		int n = 24;
		float sw = r[2] / n;
		float base = r[1] + r[3] * (1f - Math.min(1f, level));
		for (int i = 0; i < n; i++) {
			float sx = i * sw;
			float wave = amp == 0 ? 0 : amp * (float) (Math.sin(time * 2.4 + sx * 0.32) * 0.7 + Math.sin(time * 1.3 - sx * 0.19) * 0.3);
			float sy = Math.max(r[1], base + wave);
			if (sy >= r[1] + r[3]) continue;
			int u0 = Math.round(sx / r[2] * tw), u1 = Math.round((sx + sw) / r[2] * tw);
			int v0 = Math.max(0, Math.min(th - 1, Math.round((sy - r[1]) / r[3] * th)));
			if (u1 <= u0) continue;
			a.draw(g, argb, r[0] + u0 * r[2] / tw, r[1] + v0 * r[3] / th, (u1 - u0) * r[2] / tw, r[3] - v0 * r[3] / th, u0, v0, u1 - u0, th - v0);
		}
	}

	private static HudArt.Atlas wrapper;

	private static HudArt.Atlas atlas() {
		if (wrapper == null || wrapper.tex != tex) {
			wrapper = new HudArt.Atlas("", "custom");
			wrapper.tex = tex;
		}
		return wrapper;
	}
}
