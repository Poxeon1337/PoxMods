package dev.pox.poxmon.breed;

import dev.pox.poxmon.PoxMon;
import net.fabricmc.loader.api.FabricLoader;

import java.lang.reflect.Method;
import java.util.Map;

/**
 * Link to PoxBattle's ranked usage (owner 2026-11-29): which nature / spread / ability the Delta ranked players use.
 * Through PoxBattle's small door {@code dev.pox.poxbattle.api.PoxBattleSets}, by reflection, so PoxMon runs without
 * PoxBattle and PoxBattle stays on its own.
 */
public final class RankedSets {
	private RankedSets() {}

	private static final String API = "dev.pox.poxbattle.api.PoxBattleSets";
	private static Class<?> api;
	private static boolean looked;

	public static boolean installed() {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded("poxbattle")) {
				try {
					api = Class.forName(API);
				} catch (Throwable t) {
					PoxMon.LOG.info("PoxMon: PoxBattle is too old for ranked sets (needs 0.1.44+)");
				}
			}
		}
		return api != null;
	}

	private static Object call(String name, Object... args) {
		if (!installed()) return null;
		try {
			for (Method m : api.getMethods()) if (m.getName().equals(name) && m.getParameterCount() == args.length) return m.invoke(null, args);
		} catch (Throwable t) {
			PoxMon.LOG.warn("PoxMon: PoxBattle {} failed: {}", name, t.toString());
		}
		return null;
	}

	/** Starts loading; true once the ranked list was read. */
	public static boolean start() {
		return Boolean.TRUE.equals(call("start"));
	}

	public static boolean available() {
		return Boolean.TRUE.equals(call("available"));
	}

	public static double usage(String species) {
		Object o = call("usage", species);
		return o instanceof Number n ? n.doubleValue() : 0;
	}

	public static String source() {
		Object o = call("source");
		return o == null ? "" : o.toString();
	}

	@SuppressWarnings("unchecked")
	public static Map<String, Object> set(String species) {
		Object o = call("set", species);
		return o instanceof Map<?, ?> m ? (Map<String, Object>) m : null;
	}
}
