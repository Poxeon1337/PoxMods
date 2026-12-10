package dev.pox.poxjournal.book;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * A screenshot printed like an old newspaper photo: grey turned into black dots of different size on a slanted grid
 * (the paper shows between them). Made on a worker thread, kept while the game runs.
 */
public final class Halftone {
	private Halftone() {}

	private static final Map<String, Identifier> READY = new HashMap<>();
	private static final Map<String, Float> ASPECT = new HashMap<>();
	private static final Set<String> LOADING = new HashSet<>();
	private static int seq;

	/** Width / height of the printed picture (1.6 until it is loaded). */
	public static float aspect(String file) {
		return ASPECT.getOrDefault(file, 1.6f);
	}

	public static Identifier get(String file) {
		if (file == null || file.contains("/") || file.contains("\\") || file.contains("..")) return null;
		Identifier id = READY.get(file);
		if (id != null || LOADING.contains(file)) return id;
		LOADING.add(file);
		MinecraftClient mc = MinecraftClient.getInstance();
		File f = new File(new File(mc.runDirectory, "screenshots"), file);
		Util.getIoWorkerExecutor().execute(() -> {
			NativeImage out = null;
			float asp = 1.6f;
			try (InputStream in = Files.newInputStream(f.toPath()); NativeImage img = NativeImage.read(in)) {
				out = make(img);
				asp = img.getWidth() / (float) Math.max(1, img.getHeight());
			} catch (Exception e) {
				// gone: the paper prints without it
			}
			NativeImage done = out;
			float a = asp;
			mc.execute(() -> {
				if (done == null) return;
				Identifier tid = Identifier.of("poxjournal", "halftone/" + (++seq));
				NativeImageBackedTexture t = new NativeImageBackedTexture(done);
				mc.getTextureManager().registerTexture(tid, t);
				t.setFilter(true, false);
				READY.put(file, tid);
				ASPECT.put(file, a);
			});
		});
		return null;
	}

	/** The dots: 3 px cells turned 45 degrees, ink where the dot of that darkness covers the pixel. */
	public static NativeImage make(NativeImage img) {
		int w = 360, h = Math.max(1, img.getHeight() * w / Math.max(1, img.getWidth()));
		NativeImage small = new NativeImage(w, h, false);
		img.resizeSubRectTo(0, 0, img.getWidth(), img.getHeight(), small);
		NativeImage out = new NativeImage(w, h, true);
		float cell = 3.2f;
		double c = Math.cos(Math.PI / 4), s = Math.sin(Math.PI / 4);
		// a little more contrast: old presses lost the middle greys
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int p = small.getColor(x, y); // ABGR
				int r = p & 255, g = (p >> 8) & 255, b = (p >> 16) & 255;
				float lum = (0.3f * r + 0.59f * g + 0.11f * b) / 255f;
				lum = Math.max(0, Math.min(1, (lum - 0.5f) * 1.35f + 0.52f));
				float dark = 1 - lum;
				double u = (x * c + y * s) / cell, v = (-x * s + y * c) / cell;
				double fu = u - Math.floor(u) - 0.5, fv = v - Math.floor(v) - 0.5;
				double d = Math.sqrt(fu * fu + fv * fv);
				// radius for this darkness (area grows with darkness), soft edge of a third of a pixel
				double rad = Math.sqrt(dark / Math.PI) * 1.05;
				double edge = 0.34 / cell;
				double a = Math.max(0, Math.min(1, (rad - d) / edge + 0.5));
				int al = (int) Math.round(a * 235);
				out.setColor(x, y, (al << 24) | 0x1A1A1C);
			}
		}
		small.close();
		return out;
	}
}
