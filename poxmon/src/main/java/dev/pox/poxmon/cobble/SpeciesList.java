package dev.pox.poxmon.cobble;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Cobblemon's own species list as the game has it right now (the server's species included, e.g. Delta's own
 * Pokemon), for pickers: id (showdown id, letters and digits only), shown name, Pokedex number, possible abilities.
 */
public final class SpeciesList {
	private SpeciesList() {}

	public record Entry(String id, String name, int dex, Object species) {}

	private static List<Entry> cache;
	private static int cacheSize = -1;
	private static Map<String, Entry> byId = new HashMap<>();

	private static Collection<?> raw() {
		try {
			Class<?> c = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
			Method m = c.getMethod("getSpecies");
			return (Collection<?>) m.invoke(null);
		} catch (Throwable t) {
			return List.of();
		}
	}

	public static String norm(String s) {
		return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
	}

	/** Every species, Pokedex order (own entries of the server without a number at the end). */
	public static synchronized List<Entry> all() {
		Collection<?> r = raw();
		if (cache != null && r.size() == cacheSize) return cache;
		List<Entry> out = new ArrayList<>();
		Map<String, Entry> map = new HashMap<>();
		for (Object sp : r) {
			String id = norm(String.valueOf(R.call(sp, "showdownId")));
			if (id.isEmpty()) id = norm(R.str(R.call(sp, "getName")));
			Object tn = R.call(sp, "getTranslatedName");
			String name = tn instanceof net.minecraft.text.Text t ? t.getString() : R.str(R.call(sp, "getName"));
			if (name.isEmpty() || name.startsWith("cobblemon.")) name = R.str(R.call(sp, "getName"));
			Entry e = new Entry(id, name, R.i(R.call(sp, "getNationalPokedexNumber"), 0), sp);
			out.add(e);
			map.put(id, e);
			map.putIfAbsent(norm(name), e);
		}
		out.sort(Comparator.<Entry>comparingInt(e -> e.dex() >= 1 ? e.dex() : 100000).thenComparing(Entry::name));
		cache = out;
		cacheSize = r.size();
		byId = map;
		return cache;
	}

	/** The species with this id or name (letters and digits compared), or null. */
	public static Entry get(String idOrName) {
		all();
		return byId.get(norm(idOrName));
	}

	/** The abilities this species can have (normal and hidden), as ids ("clearbody"). */
	public static List<String> abilities(Entry e) {
		List<String> out = new ArrayList<>();
		if (e == null) return out;
		Object pool = R.call(e.species(), "getAbilities");
		if (pool instanceof Iterable<?> it) for (Object pa : it) {
			Object tpl = R.call(pa, "getTemplate");
			String n = norm(R.str(R.call(tpl, "getName")));
			if (!n.isEmpty()) out.add(n);
		}
		return out;
	}

	/** True when Cobblemon knows an ability of this name ("Clear body" → clearbody). */
	public static boolean isAbility(String label) {
		try {
			Class<?> c = Class.forName("com.cobblemon.mod.common.api.abilities.Abilities");
			return c.getMethod("get", String.class).invoke(null, norm(label)) != null;
		} catch (Throwable t) {
			return false;
		}
	}
}
