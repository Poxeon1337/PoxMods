package dev.pox.poxjournal;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.Entity;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The journal's own Pokédex (Cobblemon): every species the player has met (first time, place, land, how many) and
 * caught (first time). Also the species list of the game for the numbers, and drawing a species' model the way
 * Cobblemon's own screens do (read by reflection; a missing part leaves the ink frame empty).
 */
public final class Dex {
	private Dex() {}

	/** What the journal knows of one species. */
	public static final class Info {
		/** Shown name ("Snorunt"). */
		public String name = "";
		/** National Pokédex number (0 = not known). */
		public int no;
		/** First met (ms, 0 = never), where and in which land. */
		public long seen;
		public String dim;
		public int x, y, z;
		public String biome = "";
		/** Distinct ones met (counted by their uuid while the game runs). */
		public int count;
		/** First in the party (ms, 0 = never). */
		public long caught;
		/** A shiny one was met. */
		public boolean shiny;
		/** The player's note on this page. */
		public String note = "";
		/** Cobblemon's id of the species ("cobblemon:snorunt"), for its model. */
		public String res = "";
	}

	/** Letters and digits only ("Mr. Mime" -> "mrmime"). */
	public static String id(String name) {
		return name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
	}

	private static final java.util.Set<java.util.UUID> counted = new java.util.HashSet<>();

	/** A Pokémon entity close by: met (wild or someone's). */
	public static void met(Entity e, String dim) {
		if (!Store.loaded()) return;
		Object mon = Cobble.call(e, "getPokemon");
		Object sp = Cobble.call(mon, "getSpecies");
		String name = String.valueOf(Cobble.call(sp, "getName"));
		if (sp == null || name.isEmpty() || "null".equals(name)) return;
		String id = id(name);
		Store.Data d = Store.data();
		Info i = d.dex.computeIfAbsent(id, k -> new Info());
		boolean changed = false;
		if (i.res == null || i.res.isEmpty()) {
			String r = pox.core.api.PoxEntities.speciesOf(e);
			if (r != null) {
				i.res = r;
				changed = true;
			}
		}
		if (i.name.isEmpty()) {
			i.name = name;
			Object no = Cobble.call(sp, "getNationalPokedexNumber");
			if (no instanceof Integer n) i.no = n;
			changed = true;
		}
		if (i.seen == 0) {
			i.seen = System.currentTimeMillis();
			i.dim = dim;
			i.x = e.getBlockX();
			i.y = e.getBlockY();
			i.z = e.getBlockZ();
			try {
				var key = e.getWorld().getBiome(e.getBlockPos()).getKey();
				if (key.isPresent()) i.biome = Names.biome(key.get().getValue().toString());
			} catch (Throwable ignored) {
			}
			changed = true;
		}
		if (counted.size() < 20000 && counted.add(e.getUuid())) {
			i.count++;
			changed = true;
		}
		if (!i.shiny && Boolean.TRUE.equals(Cobble.call(mon, "getShiny"))) {
			i.shiny = true;
			changed = true;
		}
		if (changed) Store.changed();
	}

	/** A species is in the party (caught, traded or given); species: Cobblemon's id ("cobblemon:snorunt"). */
	public static void caught(String species, String shown) {
		if (!Store.loaded() || species == null || species.isEmpty()) return;
		String path = species.contains(":") ? species.substring(species.indexOf(':') + 1) : species;
		String id = id(path);
		Info i = Store.data().dex.get(id);
		if (i != null && i.caught > 0 && !i.name.isEmpty()) return;
		if (i == null) {
			i = new Info();
			Store.data().dex.put(id, i);
		}
		if (i.res == null || i.res.isEmpty()) i.res = species.contains(":") ? species : "cobblemon:" + species;
		if (i.name.isEmpty() || i.no == 0) {
			Object sp = species(id);
			String n = sp == null ? "" : String.valueOf(Cobble.call(sp, "getName"));
			// the party may show a nickname: the species' own name first
			if (i.name.isEmpty()) i.name = !n.isEmpty() && !"null".equals(n) ? n : Names.pretty(path);
			Object no = Cobble.call(sp, "getNationalPokedexNumber");
			if (no instanceof Integer k) i.no = k;
		}
		if (i.caught == 0) {
			i.caught = System.currentTimeMillis();
			if (i.seen == 0) i.seen = i.caught;
		}
		Store.changed();
	}

	/** Every known species of this world, numbered first, then by name. */
	public static List<Map.Entry<String, Info>> sorted() {
		List<Map.Entry<String, Info>> l = new ArrayList<>();
		if (Store.loaded()) l.addAll(Store.data().dex.entrySet());
		l.sort(Comparator.<Map.Entry<String, Info>>comparingInt(e -> e.getValue().no > 0 ? e.getValue().no : 100000)
			.thenComparing(e -> e.getValue().name));
		return l;
	}

	public static int caughtCount() {
		int n = 0;
		if (Store.loaded()) for (Info i : Store.data().dex.values()) if (i.caught > 0) n++;
		return n;
	}

	// ------------------------------------------------------------------ Cobblemon's species list

	private static Map<String, Object> byId;
	private static int total = -1;

	private static Collection<?> raw() {
		if (!Cobble.LOADED) return List.of();
		try {
			Class<?> c = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
			Method m = c.getMethod("getSpecies");
			Object r = m.invoke(null);
			return r instanceof Collection<?> col ? col : List.of();
		} catch (Throwable t) {
			return List.of();
		}
	}

	/** The species object, or null. */
	public static Object species(String id) {
		if (byId == null || byId.isEmpty()) {
			Map<String, Object> m = new HashMap<>();
			int n = 0;
			for (Object sp : raw()) {
				m.put(id(String.valueOf(Cobble.call(sp, "getName"))), sp);
				Object no = Cobble.call(sp, "getNationalPokedexNumber");
				if (no instanceof Integer k && k > 0) n++;
			}
			byId = m;
			total = n;
		}
		return byId.get(id);
	}

	/** How many species the game has (with a number), 0 when not known. */
	public static int total() {
		species("");
		return Math.max(0, total);
	}

	// ------------------------------------------------------------------ the model

	/** Draws the species' model into the square (PoxCore's preview, turning slowly); false when it cannot. */
	public static boolean drawModel(DrawContext g, Info i, int x, int y, int size) {
		if (!Cobble.LOADED || i == null || i.res == null || i.res.isEmpty()) return false;
		try {
			return pox.core.api.PoxEntities.drawPreview(g, pox.core.api.PoxEntities.POKEMON, i.res, x, y, size, true);
		} catch (Throwable t) {
			return false;
		}
	}

	/** Test bench: forget what was counted this run. */
	public static void benchReset() {
		counted.clear();
		MinecraftClient.getInstance();
	}
}
