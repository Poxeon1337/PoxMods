package dev.pox.poxhotbar.editor;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.Version;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Decides once at start whether PoxHud's "Move HUD" editor runs (its mixins are applied only then):
 * <ul>
 *   <li>off while the old PoxHotbar is still installed (PoxHud as a whole waits until the updater took it out),</li>
 *   <li>off while a PoxKeyAtlas older than 1.8.0 is installed: that one still has its own editor, and two editors
 *       would move every element twice. It stays in charge until it is updated.</li>
 *   <li>off when the player switched it off in the PoxHud settings ({@code editor=false} in poxhud.properties, read
 *       here directly; takes effect after a restart).</li>
 * </ul>
 * Must not touch other PoxHud classes: it runs while the mixins are prepared.
 */
public final class EditorGuard {
	private EditorGuard() {}

	public static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("PoxHud");

	/** PoxHud as a whole is active (the old PoxHotbar is not loaded next to it). */
	public static final boolean HUD = !FabricLoader.getInstance().isModLoaded("poxhotbar");

	/** PoxKeyAtlas older than 1.8.0 still owns the editor. */
	public static final boolean OLD_KEYATLAS_EDITOR = oldKeyAtlas();

	/** The player switched the editor off in the settings (read once at start). */
	public static final boolean SWITCHED_OFF = switchedOff();

	public static final boolean ON = HUD && !OLD_KEYATLAS_EDITOR && !SWITCHED_OFF;

	private static boolean switchedOff() {
		try {
			java.nio.file.Path f = FabricLoader.getInstance().getConfigDir().resolve("poxhud.properties");
			if (!java.nio.file.Files.isRegularFile(f)) return false;
			java.util.Properties p = new java.util.Properties();
			try (java.io.InputStream in = java.nio.file.Files.newInputStream(f)) {
				p.load(in);
			}
			return "false".equalsIgnoreCase(p.getProperty("editor", "true").trim());
		} catch (Throwable t) {
			return false;
		}
	}

	private static boolean oldKeyAtlas() {
		try {
			ModContainer c = FabricLoader.getInstance().getModContainer("poxkeyatlas").orElse(null);
			if (c == null || c.getMetadata().getVersion().compareTo(Version.parse("1.8.0")) >= 0) return false;
			// the version alone is not enough: other builds of PoxKeyAtlas count from 1.0.0 again and have no editor.
			// Only a PoxKeyAtlas that really carries its old editor keeps it.
			for (java.nio.file.Path root : c.getRootPaths())
				if (java.nio.file.Files.exists(root.resolve("dev/pox/poxkeyatlas/hud/HudEditorScreen.class"))) return true;
			return false;
		} catch (Throwable t) {
			return false;
		}
	}

	// ------------------------------------------------------------------ which mod a class comes from
	private static final Set<String> IGNORED_MODS = Set.of("minecraft", "java", "fabricloader", "mixinextras", "fabric-api", "fabric-api-base");
	private static final Map<String, String> CLASS_CACHE = new HashMap<>();

	/** Mod id of the jar a class comes from, null for Minecraft / unknown. */
	public static String modOfClass(Class<?> c) {
		String n = c.getName();
		int lambda = n.indexOf("$$Lambda");
		if (lambda > 0) {
			try {
				c = Class.forName(n.substring(0, lambda), false, c.getClassLoader());
			} catch (Throwable t) {
				return null;
			}
		}
		String className = c.getName();
		if (className.startsWith("net.minecraft.") || className.startsWith("com.mojang.")) return null;
		synchronized (CLASS_CACHE) {
			if (CLASS_CACHE.containsKey(className)) return CLASS_CACHE.get(className);
		}
		String path = className.replace('.', '/') + ".class";
		String found = null;
		for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
			String id = mod.getMetadata().getId();
			if (IGNORED_MODS.contains(id)) continue;
			try {
				if (mod.findPath(path).isPresent()) {
					found = id;
					break;
				}
			} catch (Throwable ignored) {
				// some containers cannot be searched
			}
		}
		synchronized (CLASS_CACHE) {
			CLASS_CACHE.put(className, found);
		}
		return found;
	}
}
