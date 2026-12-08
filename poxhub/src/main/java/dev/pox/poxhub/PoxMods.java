package dev.pox.poxhub;

import com.mojang.blaze3d.systems.RenderSystem;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

/**
 * The Pox mods that are installed: every mod whose sources link points to the public Pox mods repository. Their main
 * screen and settings are found without a shared library: the mods' own "PublicHub" client class (all public Pox mods
 * carry one) or, as a fallback, their Mod Menu entry.
 */
public final class PoxMods {
	private PoxMods() {}

	public static final String REPO = "Poxeon1337/PoxMods";

	/** One installed Pox mod. */
	public static final class Mod {
		public final String id, name, description, version;
		public final Path jar;
		Function<Screen, Screen> open, settings;
		Identifier icon;
		public int iconW, iconH;
		boolean iconTried;

		Mod(String id, String name, String description, String version, Path jar) {
			this.id = id;
			this.name = name;
			this.description = description;
			this.version = version;
			this.jar = jar;
		}

		public boolean canOpen() {
			return open != null;
		}

		public boolean hasSettings() {
			return settings != null;
		}

		/** The mod's own settings screen (or its main screen when it has none). */
		public Screen settings(Screen parent) {
			try {
				return settings == null ? null : settings.apply(parent);
			} catch (Throwable t) {
				PoxHub.LOG.warn("PoxHub: settings of " + name + " failed: " + t);
				return null;
			}
		}

		public Screen open(Screen parent) {
			try {
				return open == null ? null : open.apply(parent);
			} catch (Throwable t) {
				PoxHub.LOG.warn("PoxHub: " + name + " did not open: " + t);
				return null;
			}
		}

		/** The mod's icon from its fabric.mod.json, loaded once. Null when it has none. */
		public Identifier icon() {
			if (iconTried) return icon;
			iconTried = true;
			try {
				ModContainer c = FabricLoader.getInstance().getModContainer(id).orElse(null);
				if (c == null) return null;
				String p = c.getMetadata().getIconPath(64).orElse(null);
				if (p == null) return null;
				Path file = c.findPath(p).orElse(null);
				if (file == null) return null;
				try (InputStream in = Files.newInputStream(file)) {
					NativeImage img = NativeImage.read(in);
					iconW = img.getWidth();
					iconH = img.getHeight();
					Identifier tid = Identifier.of("poxhub", "modicon/" + id.replaceAll("[^a-z0-9_.-]", "_"));
					RenderSystem.assertOnRenderThreadOrInit();
					MinecraftClient.getInstance().getTextureManager().registerTexture(tid, new NativeImageBackedTexture(img));
					icon = tid;
				}
			} catch (Throwable t) {
				PoxHub.LOG.warn("PoxHub: no icon for " + name + ": " + t);
			}
			return icon;
		}
	}

	private static List<Mod> mods;

	/** All installed Pox mods, sorted by name (PoxHub itself last). */
	public static synchronized List<Mod> all() {
		if (mods != null) return mods;
		List<Mod> list = new ArrayList<>();
		Map<String, Mod> byId = new HashMap<>();
		for (ModContainer c : FabricLoader.getInstance().getAllMods()) {
			ModMetadata m = c.getMetadata();
			String src = m.getContact().get("sources").orElse("") + " " + m.getContact().get("homepage").orElse("");
			if (!src.toLowerCase(Locale.ROOT).contains(REPO.toLowerCase(Locale.ROOT))) continue;
			Path jar = c.getOrigin().getKind() == net.fabricmc.loader.api.metadata.ModOrigin.Kind.PATH
				&& !c.getOrigin().getPaths().isEmpty() ? c.getOrigin().getPaths().get(0) : null;
			Mod mod = new Mod(m.getId(), m.getName(), m.getDescription(), plain(m.getVersion().getFriendlyString()), jar);
			list.add(mod);
			byId.put(mod.id, mod);
		}
		// the mods' own PublicHub: main screen and settings
		for (EntrypointContainer<ClientModInitializer> e : FabricLoader.getInstance().getEntrypointContainers("client", ClientModInitializer.class)) {
			Mod mod = byId.get(e.getProvider().getMetadata().getId());
			if (mod == null) continue;
			try {
				Object hub = e.getEntrypoint();
				if (!hub.getClass().getSimpleName().equals("PublicHub")) continue;
				Class<?> cl = hub.getClass();
				Field f = cl.getDeclaredField("ENTRIES");
				f.setAccessible(true);
				for (Object entry : (List<?>) f.get(null)) {
					Function<Screen, Screen> open = screenFn(entry, "screen");
					Function<Screen, Screen> set = screenFn(entry, "settingsScreen");
					if (mod.open == null && open != null) mod.open = open;
					if (mod.settings == null && set != null) mod.settings = set;
				}
				if (mod.settings == null && mod.open == null) {
					Method s = cl.getMethod("settings", Screen.class);
					mod.settings = parent -> {
						try {
							return (Screen) s.invoke(null, parent);
						} catch (Exception ex) {
							throw new RuntimeException(ex);
						}
					};
				}
			} catch (Throwable t) {
				PoxHub.LOG.warn("PoxHub: could not read the screens of " + mod.name + ": " + t);
			}
		}
		// fallback: the Mod Menu entry (only works while Mod Menu is installed)
		for (Mod mod : list) {
			if (mod.settings != null || mod.id.equals("poxhub")) continue;
			try {
				for (EntrypointContainer<Object> e : FabricLoader.getInstance().getEntrypointContainers("modmenu", Object.class)) {
					if (!e.getProvider().getMetadata().getId().equals(mod.id)) continue;
					Object api = e.getEntrypoint();
					Object factory = api.getClass().getMethod("getModConfigScreenFactory").invoke(api);
					if (factory == null) continue;
					Method create = factory.getClass().getMethod("create", Screen.class);
					create.setAccessible(true);
					mod.settings = parent -> {
						try {
							return (Screen) create.invoke(factory, parent);
						} catch (Exception ex) {
							throw new RuntimeException(ex);
						}
					};
				}
			} catch (Throwable ignored) {
				// Mod Menu not installed: the tile has no settings button
			}
		}
		Mod self = byId.get("poxhub");
		if (self != null) self.settings = SettingsScreen::new;
		list.sort((a, b) -> a.id.equals("poxhub") ? 1 : b.id.equals("poxhub") ? -1 : a.name.compareToIgnoreCase(b.name));
		mods = list;
		return mods;
	}

	@SuppressWarnings("unchecked")
	private static Function<Screen, Screen> screenFn(Object entry, String method) {
		try {
			Method m = entry.getClass().getMethod(method);
			m.setAccessible(true);
			return (Function<Screen, Screen>) m.invoke(entry);
		} catch (Throwable t) {
			return null;
		}
	}

	/** "1.2.2+1.21.1-fabric" -> "1.2.2". */
	public static String plain(String v) {
		int i = v.indexOf('+');
		return i < 0 ? v : v.substring(0, i);
	}

	/** Compares versions like 1.10.2 and 1.9.0 by their numbers. */
	public static int compare(String a, String b) {
		String[] x = plain(a).split("[.-]"), y = plain(b).split("[.-]");
		for (int i = 0; i < Math.max(x.length, y.length); i++) {
			int p = i < x.length ? num(x[i]) : 0, q = i < y.length ? num(y[i]) : 0;
			if (p != q) return Integer.compare(p, q);
		}
		return 0;
	}

	private static int num(String s) {
		try {
			return Integer.parseInt(s.replaceAll("\\D.*", ""));
		} catch (NumberFormatException e) {
			return 0;
		}
	}
}
