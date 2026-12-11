package dev.pox.poxjournal.core;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.text.Text;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The player's Pokémon party as the client knows it (Cobblemon), shared between Pox mods (since the shared 3.2.0, API
 * 29). Read by reflection only: without Cobblemon, or when Cobblemon changes, {@link #slots()} is null and
 * {@link #members()} is empty - never an error.
 *
 * Call on the client thread. API rule: methods are only ever added.
 */
public final class PoxParty {
	private PoxParty() {}

	public static final boolean LOADED = FabricLoader.getInstance().isModLoaded("cobblemon");

	/** One party member in short. species: "cobblemon:pikachu"; name: shown name (nickname if any). */
	public record Member(UUID uuid, String species, String name, int level, boolean shiny, int slot) {}

	private static final Map<String, Method> METHODS = new HashMap<>();
	private static boolean warned;

	/** True when Cobblemon is installed. */
	public static boolean available() {
		return LOADED;
	}

	/**
	 * The 6 party slots as Cobblemon's own Pokemon objects (null = empty slot), or null when there is no party /
	 * Cobblemon cannot be read. For mods that read more themselves.
	 */
	public static List<Object> slots() {
		if (!LOADED) return null;
		try {
			Object party = call(storage(), "getParty");
			List<?> slots = (List<?>) call(party, "getSlots");
			return new ArrayList<>(slots);
		} catch (Throwable t) {
			fail(t);
			return null;
		}
	}

	/** Selected party slot (0-5), -1 when unknown. */
	public static int selected() {
		if (!LOADED) return -1;
		try {
			return (int) call(storage(), "getSelectedSlot");
		} catch (Throwable t) {
			fail(t);
			return -1;
		}
	}

	/** The members of the party (empty slots left out). */
	public static List<Member> members() {
		List<Object> slots = slots();
		if (slots == null) return Collections.emptyList();
		List<Member> out = new ArrayList<>();
		for (int i = 0; i < slots.size(); i++) {
			Object p = slots.get(i);
			if (p == null) continue;
			try {
				out.add(member(p, i));
			} catch (Throwable t) {
				fail(t);
			}
		}
		return out;
	}

	/** Short info of one of Cobblemon's Pokemon objects. */
	public static Member member(Object p, int slot) throws Exception {
		UUID uuid = (UUID) call(p, "getUuid");
		String species = "";
		try {
			Object sp = call(p, "getSpecies");
			species = String.valueOf(call(sp, "getResourceIdentifier"));
		} catch (Throwable ignored) {
		}
		String name;
		try {
			name = ((Text) method(p.getClass(), "getDisplayName$default", 4).invoke(null, p, false, 1, null)).getString();
		} catch (Throwable t) {
			name = species.contains(":") ? species.substring(species.indexOf(':') + 1) : species;
		}
		int level = (int) call(p, "getLevel");
		boolean shiny = false;
		try {
			shiny = (boolean) call(p, "getShiny");
		} catch (Throwable ignored) {
		}
		return new Member(uuid, species, name, level, shiny, slot);
	}

	private static Object storage() throws Exception {
		Object client = Class.forName("com.cobblemon.mod.common.client.CobblemonClient").getField("INSTANCE").get(null);
		return call(client, "getStorage");
	}

	private static Object call(Object o, String name, Object... args) throws Exception {
		return method(o.getClass(), name, args.length).invoke(o, args);
	}

	private static Method method(Class<?> c, String name, int params) {
		String key = c.getName() + "#" + name + "/" + params;
		Method r = METHODS.get(key);
		if (r != null) return r;
		for (Class<?> k = c; k != null && r == null; k = k.getSuperclass())
			for (Method x : k.getDeclaredMethods()) if (x.getName().equals(name) && x.getParameterCount() == params) { r = x; break; }
		if (r == null) for (Class<?> i : c.getInterfaces()) for (Method x : i.getMethods())
			if (x.getName().equals(name) && x.getParameterCount() == params) r = x;
		if (r == null) throw new IllegalStateException("no " + key);
		r.setAccessible(true);
		METHODS.put(key, r);
		return r;
	}

	private static void fail(Throwable t) {
		if (warned) return;
		warned = true;
		org.slf4j.LoggerFactory.getLogger("poxjournal").warn("poxjournal: Cobblemon party cannot be read: " + t);
	}
}
