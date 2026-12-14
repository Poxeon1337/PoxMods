package dev.pox.poxprinter;

import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** config/poxprinter.properties. The printer itself always starts off. */
public final class Config {
	private Config() {}

	/** Blocks per second. */
	public static int speed = 8;
	/** How far from the eyes blocks are printed (never more than the game allows). */
	public static double reach = 4.5;
	/** Turn the view for blocks that face a direction (stairs, furnaces ...). */
	public static boolean turn = true;
	/** Sneak while clicking chests, crafting tables, doors ... so they do not open. */
	public static boolean sneak = true;
	/** Blocks that have nothing to be clicked on the right way (a log in the air ...) are placed in the air. */
	public static boolean airPlace = true;
	/** Small panel on the HUD while the printer is on. */
	public static boolean hud = true;
	/** Sound when the printer is switched on or off. */
	public static boolean toggleSound = true;
	public static boolean tooltips = true, sounds = true, hoverSounds = true;

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxprinter.properties");
	}

	public static void load() {
		Properties p = new Properties();
		if (Files.isRegularFile(file())) {
			try (Reader r = Files.newBufferedReader(file())) {
				p.load(r);
			} catch (Exception ignored) {
				// defaults
			}
		}
		speed = Math.max(1, Math.min(20, num(p, "speed", 8)));
		reach = Math.max(2, Math.min(6, dbl(p, "reach", 4.5)));
		turn = bool(p, "turn", true);
		sneak = bool(p, "sneak", true);
		airPlace = bool(p, "airPlace", true);
		hud = bool(p, "hud", true);
		toggleSound = bool(p, "toggleSound", true);
		tooltips = bool(p, "tooltips", true);
		sounds = bool(p, "sounds", true);
		hoverSounds = bool(p, "hoverSounds", true);
		apply();
	}

	public static void save() {
		apply();
		Properties p = new Properties();
		p.setProperty("speed", String.valueOf(speed));
		p.setProperty("reach", String.valueOf(reach));
		p.setProperty("turn", String.valueOf(turn));
		p.setProperty("sneak", String.valueOf(sneak));
		p.setProperty("airPlace", String.valueOf(airPlace));
		p.setProperty("hud", String.valueOf(hud));
		p.setProperty("toggleSound", String.valueOf(toggleSound));
		p.setProperty("tooltips", String.valueOf(tooltips));
		p.setProperty("sounds", String.valueOf(sounds));
		p.setProperty("hoverSounds", String.valueOf(hoverSounds));
		try {
			Files.createDirectories(file().getParent());
			try (Writer w = Files.newBufferedWriter(file())) {
				p.store(w, "PoxPrinter");
			}
		} catch (Exception e) {
			PoxPrinterClient.LOG.warn("Could not save poxprinter.properties: " + e);
		}
	}

	private static void apply() {
		dev.pox.poxprinter.ui.UiSettings.tooltips = tooltips;
		dev.pox.poxprinter.ui.UiSettings.sounds = sounds;
		dev.pox.poxprinter.ui.UiSettings.hoverSounds = hoverSounds;
	}

	private static boolean bool(Properties p, String k, boolean d) {
		String v = p.getProperty(k);
		return v == null ? d : Boolean.parseBoolean(v.trim());
	}

	private static int num(Properties p, String k, int d) {
		try { return Integer.parseInt(p.getProperty(k, "").trim()); } catch (Exception e) { return d; }
	}

	private static double dbl(Properties p, String k, double d) {
		try { return Double.parseDouble(p.getProperty(k, "").trim()); } catch (Exception e) { return d; }
	}
}
