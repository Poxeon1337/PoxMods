package dev.pox.poxhub;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

/** PoxHub's few settings, in config/poxhub.properties. Saved at once. */
public final class Config {
	private Config() {}

	public static boolean pauseButton = true;
	public static boolean titleButton = true;
	public static boolean checkOnStart = true;
	public static boolean tooltips = true;
	public static boolean sounds = true;
	public static boolean hoverSounds = true;
	/** Background behind PoxHub's screens: CLEAR, DIM, BLUR, BLUR_DIM or SOLID. */
	public static String background = "BLUR_DIM";

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxhub.properties");
	}

	public static void load() {
		Properties p = new Properties();
		try (Reader r = Files.newBufferedReader(file())) {
			p.load(r);
		} catch (Exception ignored) {
			return;
		}
		pauseButton = get(p, "pauseButton", pauseButton);
		titleButton = get(p, "titleButton", titleButton);
		checkOnStart = get(p, "checkOnStart", checkOnStart);
		tooltips = get(p, "tooltips", tooltips);
		sounds = get(p, "sounds", sounds);
		hoverSounds = get(p, "hoverSounds", hoverSounds);
		background = p.getProperty("background", background);
	}

	public static void save() {
		Properties p = new Properties();
		p.setProperty("pauseButton", "" + pauseButton);
		p.setProperty("titleButton", "" + titleButton);
		p.setProperty("checkOnStart", "" + checkOnStart);
		p.setProperty("tooltips", "" + tooltips);
		p.setProperty("sounds", "" + sounds);
		p.setProperty("hoverSounds", "" + hoverSounds);
		p.setProperty("background", background);
		try (Writer w = Files.newBufferedWriter(file())) {
			p.store(w, "PoxHub");
		} catch (Exception e) {
			PoxHub.LOG.warn("PoxHub: settings not saved: " + e);
		}
		PoxHub.applyUi();
	}

	private static boolean get(Properties p, String k, boolean def) {
		String v = p.getProperty(k);
		return v == null ? def : Boolean.parseBoolean(v);
	}
}
