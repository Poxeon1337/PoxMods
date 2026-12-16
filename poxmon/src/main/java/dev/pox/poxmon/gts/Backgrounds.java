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
 * Own pictures behind PoxMon's GTS (owner 2026-12-15): PNG files in config/poxmon/backgrounds, picked in the settings.
 * The picture covers the screen (cut, never stretched); every panel keeps its dark backing on top of it.
 */
public final class Backgrounds {
	private Backgrounds() {}

	private static final Identifier ID = Identifier.of("poxmon", "gts_background");
	private static String loaded;
	private static int texW, texH;
	private static boolean bad;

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
			s.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")).forEach(p -> out.add(p.getFileName().toString()));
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
		return n.toLowerCase(Locale.ROOT).endsWith(".png") ? n.substring(0, n.length() - 4) : n;
	}

	public static void openFolder() {
		net.minecraft.util.Util.getOperatingSystem().open(dir().toFile());
	}

	private static boolean load(String name) {
		if (name.equals(loaded)) return !bad;
		loaded = name;
		bad = true;
		Path p = dir().resolve(name);
		if (!Files.isRegularFile(p)) return false;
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
		String name = Config.get().gtsBackground;
		if (name == null || name.isEmpty() || !load(name)) return false;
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
		float a = Math.max(0, Math.min(100, Config.get().gtsBackgroundOpacity)) / 100f;
		if (a <= 0.001f) return true;
		com.mojang.blaze3d.systems.RenderSystem.enableBlend();
		g.setShaderColor(1f, 1f, 1f, a);
		g.drawTexture(ID, 0, 0, w, h, u, v, rw, rh, texW, texH);
		g.setShaderColor(1f, 1f, 1f, 1f);
		return true;
	}
}
