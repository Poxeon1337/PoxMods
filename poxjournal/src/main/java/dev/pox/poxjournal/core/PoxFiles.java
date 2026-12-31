package dev.pox.poxjournal.core;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Deleting own files under config/ for good (API 42, owner 2026-12-31).
 * <p>
 * The Cobblemon Delta client keeps a copy of config/ outside the game folder and, at every start, puts back each file
 * that differs or is missing. A file a mod deletes (old chat days, old journal copies) was there again after the next
 * start. {@link #delete} therefore removes the file and its twin in that copy at once. Only for files the mod wrote
 * itself.
 */
public final class PoxFiles {
	private PoxFiles() {}

	/** Deletes the file (or empty folder) and its twin in a modpack's copy of config/. True when the file was there. */
	public static boolean delete(Path file) throws IOException {
		boolean was = Files.deleteIfExists(file);
		Path twin = twin(file);
		if (twin != null) {
			try {
				Files.deleteIfExists(twin);
			} catch (IOException ignored) {
				// a folder that still holds something, or no access: the copy stays as it is
			}
		}
		return was;
	}

	/** Where the modpack's copy keeps this file, null without such a modpack or for files outside config/. */
	public static Path twin(Path file) {
		if (!FabricLoader.getInstance().isModLoaded("deltaclient")) return null;
		Path root = copyRoot();
		return root == null ? null : twin(FabricLoader.getInstance().getConfigDir(), root, file);
	}

	static Path twin(Path configDir, Path copyRoot, Path file) {
		Path config = configDir.toAbsolutePath().normalize(), f = file.toAbsolutePath().normalize();
		if (!f.startsWith(config) || f.equals(config)) return null;
		return copyRoot.resolve("config").resolve(config.relativize(f).toString());
	}

	/** The copy's folder (the same places that client uses), null when there is none. */
	private static Path copyRoot() {
		String home = System.getProperty("user.home"), os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		Path base;
		if (os.contains("win")) base = env("LOCALAPPDATA", home, "AppData/Local");
		else if (os.contains("mac")) base = home == null ? null : Path.of(home, "Library/Application Support");
		else base = env("XDG_DATA_HOME", home, ".local/share");
		if (base == null) return null;
		Path root = base.resolve(".cobblemondelta").resolve("configs");
		return Files.isDirectory(root) ? root : null;
	}

	private static Path env(String name, String home, String below) {
		String v = System.getenv(name);
		if (v != null && !v.isBlank()) return Path.of(v);
		return home == null || home.isBlank() ? null : Path.of(home, below);
	}
}
