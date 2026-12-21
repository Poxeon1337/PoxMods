package dev.pox.poxmon.gts;

import dev.pox.poxmon.Config;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Own pictures behind PoxMon's GTS (owner 2026-12-15): PNG or GIF files in config/poxmon/backgrounds, picked in the settings.
 * GIFs (owner 2026-12-16) play with their own frame times; they are read on a side thread, frames kept as native images
 * (shrunk so all frames together stay under about 200 MB) and copied into one texture when the frame changes.
 * The picture covers the screen (cut, never stretched); every panel keeps its dark backing on top of it.
 */
public final class Backgrounds {
	private Backgrounds() {}

	private static final Identifier ID = Identifier.of("poxmon", "gts_background");
	private static String loaded;
	private static int texW, texH;
	private static boolean bad;
	// GIF: frames, their end times in ms, the texture the current frame is copied into
	private static List<NativeImage> frames;
	private static int[] ends;
	private static int shown = -1;
	private static NativeImageBackedTexture tex;
	private static volatile Gif pending;
	private static long started;

	record Gif(String name, List<NativeImage> frames, int[] ends) {}

	static boolean picture(String n) {
		String l = n.toLowerCase(Locale.ROOT);
		return l.endsWith(".png") || l.endsWith(".gif");
	}

	public static Path dir() {
		Path d = FabricLoader.getInstance().getConfigDir().resolve("poxmon").resolve("backgrounds");
		try {
			Files.createDirectories(d);
		} catch (Exception ignored) {
		}
		return d;
	}

	/** The PNG files in the folder, sorted by name. */
	public static List<String> list() {
		List<String> out = new ArrayList<>();
		try (var s = Files.list(dir())) {
			s.filter(p -> picture(p.getFileName().toString())).forEach(p -> out.add(p.getFileName().toString()));
		} catch (Exception ignored) {
		}
		out.sort(String.CASE_INSENSITIVE_ORDER);
		return out;
	}

	/** Next picture in the folder (after the last one: none). */
	public static void next() {
		List<String> l = list();
		Config c = Config.get();
		int i = l.indexOf(c.gtsBackground);
		c.gtsBackground = i + 1 < l.size() ? l.get(i + 1) : "";
		c.save();
	}

	public static String label() {
		String n = Config.get().gtsBackground;
		if (n == null || n.isEmpty()) return "None";
		return picture(n) ? n.substring(0, n.length() - 4) + (n.toLowerCase(Locale.ROOT).endsWith(".gif") ? " (GIF)" : "") : n;
	}

	public static String benchInfo() {
		return "loaded " + loaded + " frames " + (frames == null ? 0 : frames.size()) + " shown " + shown + " size " + texW + "x" + texH
			+ (ends == null ? "" : " loop " + ends[ends.length - 1] + " ms");
	}

	public static void openFolder() {
		net.minecraft.util.Util.getOperatingSystem().open(dir().toFile());
	}

	private static void dropGif() {
		if (frames != null) for (NativeImage f : frames) f.close();
		frames = null;
		ends = null;
		shown = -1;
	}

	private static boolean load(String name) {
		Gif g = pending;
		if (g != null && g.name().equals(loaded)) {
			pending = null;
			dropGif();
			frames = g.frames();
			ends = g.ends();
			NativeImage first = frames.get(0);
			texW = first.getWidth();
			texH = first.getHeight();
			NativeImage img = new NativeImage(texW, texH, false);
			img.copyFrom(first);
			tex = new NativeImageBackedTexture(img);
			MinecraftClient.getInstance().getTextureManager().registerTexture(ID, tex);
			shown = 0;
			started = net.minecraft.util.Util.getMeasuringTimeMs();
			bad = false;
		}
		if (name.equals(loaded)) return !bad && texW > 0;
		loaded = name;
		bad = true;
		texW = texH = 0;
		dropGif();
		Path p = dir().resolve(name);
		if (!Files.isRegularFile(p)) return false;
		if (name.toLowerCase(Locale.ROOT).endsWith(".gif")) {
			bad = false; // drawn once the side thread is done
			Thread t = new Thread(() -> {
				try {
					Gif gif = GifReader.read(name, p);
					if (name.equals(loaded)) pending = gif;
					else for (NativeImage f : gif.frames()) f.close();
				} catch (Throwable e) {
					bad = true;
					dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: background {} could not be read: {}", name, e.toString());
				}
			}, "PoxMon GIF");
			t.setDaemon(true);
			t.start();
			return false;
		}
		try (InputStream in = Files.newInputStream(p)) {
			NativeImage img = NativeImage.read(in);
			texW = img.getWidth();
			texH = img.getHeight();
			MinecraftClient.getInstance().getTextureManager().registerTexture(ID, new NativeImageBackedTexture(img));
			bad = false;
		} catch (Exception e) {
			dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: background {} could not be read: {}", name, e.toString());
		}
		return !bad;
	}

	/** Draws the chosen picture over the whole screen; false when there is none. */
	public static boolean draw(DrawContext g, int w, int h) {
		return drawWith(g, w, h, Math.max(0, Math.min(100, Config.get().gtsBackgroundOpacity)) / 100f);
	}

	/** The same with an own opacity (1.22.0: the window style's picture fill, drawn clipped to a panel). */
	public static boolean drawWith(DrawContext g, int w, int h, float a) {
		String name = Config.get().gtsBackground;
		if (name == null || name.isEmpty() || !load(name)) return false;
		if (frames != null && frames.size() > 1) {
			int total = ends[ends.length - 1];
			long t = (net.minecraft.util.Util.getMeasuringTimeMs() - started) % Math.max(1, total);
			int f = 0;
			while (f < ends.length - 1 && t >= ends[f]) f++;
			if (f != shown) {
				shown = f;
				tex.getImage().copyFrom(frames.get(f));
				tex.upload();
			}
		}
		// cover: the part of the picture with the screen's shape, centred
		float sa = w / (float) h, ta = texW / (float) texH;
		int rw = texW, rh = texH, u = 0, v = 0;
		if (ta > sa) {
			rw = Math.round(texH * sa);
			u = (texW - rw) / 2;
		} else {
			rh = Math.round(texW / sa);
			v = (texH - rh) / 2;
		}
		if (a <= 0.001f) return true;
		com.mojang.blaze3d.systems.RenderSystem.enableBlend();
		g.setShaderColor(1f, 1f, 1f, a);
		g.drawTexture(ID, 0, 0, w, h, u, v, rw, rh, texW, texH);
		g.setShaderColor(1f, 1f, 1f, 1f);
		return true;
	}
}
