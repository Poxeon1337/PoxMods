package dev.pox.poxjournal.core;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.util.WorldSavePath;

import java.nio.file.Path;
import java.util.Locale;

/**
 * Which world / server the player is in, named the same way for every Pox mod, so files
 * kept per world line up: "world_&lt;save folder&gt;", "server_&lt;address&gt;", "realms_&lt;name&gt;".
 *
 * Call on the client thread. API rule: methods are only ever added.
 */
public final class PoxWorld {
	private PoxWorld() {}

	/** File name part for the current world / server (lower case, safe for files), null when not in a world. */
	public static String key() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return null;
		// 3.16.1: the same for as long as the client world and the server entry stay (mods ask every tick)
		// (weak: a world that was left must not stay in memory)
		if (keyCached != null && mc.world == keyWorld.get() && mc.getCurrentServerEntry() == keyServer.get()) return keyCached;
		String k = compute(mc);
		if (!"unknown".equals(k)) {
			keyWorld = new java.lang.ref.WeakReference<>(mc.world);
			keyServer = new java.lang.ref.WeakReference<>(mc.getCurrentServerEntry());
			keyCached = k;
		}
		return k;
	}

	private static java.lang.ref.WeakReference<Object> keyWorld = new java.lang.ref.WeakReference<>(null), keyServer = keyWorld;
	private static String keyCached;

	private static String compute(MinecraftClient mc) {
		try {
			if (mc.isIntegratedServerRunning() && mc.getServer() != null) {
				Path root = mc.getServer().getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize();
				return "world_" + clean(root.getFileName() == null ? "world" : root.getFileName().toString());
			}
			ServerInfo s = mc.getCurrentServerEntry();
			if (s != null) {
				if (s.isRealm()) return "realms_" + clean(s.name);
				return "server_" + clean(s.address);
			}
		} catch (Throwable t) {
			// fall through
		}
		return "unknown";
	}

	/** Name to show: the world's name, the server address or the realm's name; "" when unknown. */
	public static String name() {
		MinecraftClient mc = MinecraftClient.getInstance();
		try {
			if (mc.isIntegratedServerRunning() && mc.getServer() != null) return mc.getServer().getSaveProperties().getLevelName();
			ServerInfo s = mc.getCurrentServerEntry();
			if (s != null) return s.isRealm() ? s.name : s.address;
		} catch (Throwable ignored) {
		}
		return "";
	}

	/** Dimension id of the player's world ("minecraft:overworld"), null when not in a world. */
	public static String dimension() {
		MinecraftClient mc = MinecraftClient.getInstance();
		return mc.world == null ? null : mc.world.getRegistryKey().getValue().toString();
	}

	static String clean(String s) {
		String c = s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]+", "_");
		if (c.length() > 80) c = c.substring(0, 80);
		return c.isEmpty() ? "unnamed" : c;
	}

	// ------------------------------------------------------------------ the world's seed (API 37)

	private static volatile String seedFor;
	private static volatile Long seed;
	private static final java.util.List<Runnable> SEED_LISTENERS = new java.util.concurrent.CopyOnWriteArrayList<>();

	/**
	 * A mod that knows the full seed of the world the player is in gives it to other mods (null takes it back). It
	 * counts for the current world (see {@link #key()}) until another world is joined. Since the shared 3.22.0 (API 37).
	 */
	public static void offerSeed(Long worldSeed) {
		seedFor = worldSeed == null ? null : key();
		seed = worldSeed;
		for (Runnable r : SEED_LISTENERS) {
			try {
				r.run();
			} catch (Throwable ignored) {
			}
		}
	}

	/** The seed some mod gave for the world the player is in now, or null. Since API 37. */
	public static Long offeredSeed() {
		Long s = seed;
		String k = seedFor;
		return s != null && k != null && k.equals(key()) ? s : null;
	}

	/** Called whenever a seed is given or taken back. Since API 37. */
	public static void onSeed(Runnable r) {
		SEED_LISTENERS.add(r);
	}
}
