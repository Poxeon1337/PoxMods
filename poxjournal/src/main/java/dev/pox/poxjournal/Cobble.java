package dev.pox.poxjournal;

import net.fabricmc.loader.api.FabricLoader;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Reads a little of Cobblemon by reflection (only when it is installed; a missing part just stays off). */
public final class Cobble {
	private Cobble() {}

	public static final boolean LOADED = FabricLoader.getInstance().isModLoaded("cobblemon");
	private static final String ENTITY = "com.cobblemon.mod.common.entity.pokemon.PokemonEntity";
	private static final Map<String, Method> METHODS = new HashMap<>();
	private static Object client;

	/** The Pokémon pages are in the book (with Cobblemon; the test bench can ask for them without). */
	public static boolean dex() {
		return LOADED || Boolean.getBoolean("poxjournal.benchDex");
	}

	public static boolean isPokemon(Object o) {
		if (o == null || !LOADED) return false;
		for (Class<?> k = o.getClass(); k != null; k = k.getSuperclass()) if (k.getName().equals(ENTITY)) return true;
		return false;
	}

	public static Object call(Object o, String name) {
		if (o == null) return null;
		String key = o.getClass().getName() + "#" + name;
		try {
			Method m = METHODS.get(key);
			if (m == null) {
				if (METHODS.containsKey(key)) return null;
				m = find(o.getClass(), name);
				if (m != null) m.setAccessible(true);
				METHODS.put(key, m);
				if (m == null) return null;
			}
			return m.invoke(o);
		} catch (Throwable t) {
			return null;
		}
	}

	private static Method find(Class<?> c, String name) {
		for (Class<?> k = c; k != null; k = k.getSuperclass()) {
			for (Method m : k.getDeclaredMethods()) if (m.getName().equals(name) && m.getParameterCount() == 0) return m;
		}
		for (Method m : c.getMethods()) if (m.getName().equals(name) && m.getParameterCount() == 0) return m;
		return null;
	}

	private static Object client() {
		if (!LOADED) return null;
		if (client == null) {
			try {
				Field f = Class.forName("com.cobblemon.mod.common.client.CobblemonClient").getField("INSTANCE");
				client = f.get(null);
			} catch (Throwable t) {
				return null;
			}
		}
		return client;
	}

	/** The battle the player is in, null when none. */
	public static Object battle() {
		return call(client(), "getBattle");
	}

	/**
	 * How many active Pokémon still stand on the player's side and on the other side ({mine, theirs}), null when it
	 * cannot be read.
	 */
	public static int[] standing(Object battle, UUID me) {
		try {
			int mine = 0, theirs = 0;
			boolean any = false;
			for (String side : new String[] {"getSide1", "getSide2"}) {
				Object s = call(battle, side);
				Object actors = call(s, "getActors");
				if (!(actors instanceof List<?> list)) return null;
				boolean ours = false;
				for (Object a : list) if (me.equals(call(a, "getUuid"))) ours = true;
				for (Object a : list) {
					Object act = call(a, "getActivePokemon");
					if (!(act instanceof List<?> al)) continue;
					for (Object ap : al) {
						Object bp = call(ap, "getBattlePokemon");
						Object hp = call(bp, "getHpValue");
						if (!(hp instanceof Number n)) continue;
						any = true;
						if (n.floatValue() > 0) {
							if (ours) mine++;
							else theirs++;
						}
					}
				}
			}
			return any ? new int[] {mine, theirs} : null;
		} catch (Throwable t) {
			return null;
		}
	}
}
