package dev.pox.poxmon.cobble;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The form of a Pokemon (1.25.1, owner 2026-12-21: "Delta, Omega, Ultra and Gamma are forms of Pokemon, not skins").
 * Which form a species is in comes from Cobblemon's own form data (the species picks the form that matches its
 * aspects, as Cobblemon does for its models); the aspects of that form are form aspects, never skins. Servers whose
 * forms the client does not know still mark them with a form word as an aspect: delta, omega, ultra, gamma (also as
 * part of a longer one, e.g. "mega-delta"); Cobblemon's own form switches end in "-form" / "-forme" ("altered-forme").
 */
public final class Forms {
	private Forms() {}

	/** Form words of servers' forms, also when the client has no form data for them (owner's list). */
	static final Set<String> WORDS = Set.of("delta", "omega", "ultra", "gamma");

	/** A form: its shown name ("" for the plain form) and the aspects that belong to it (lower case). */
	public record Form(String name, Set<String> aspects) {
		public static final Form NONE = new Form("", Set.of());

		public boolean plain() {
			return name.isEmpty();
		}

		/** "Delta", or "Normal" for the plain form. */
		public String shown() {
			return name.isEmpty() ? "Normal" : name;
		}
	}

	private static final Map<String, Form> CACHE = new HashMap<>();
	private static Method byId;

	/** Forgets what was worked out (a new server can bring other forms). */
	public static synchronized void clear() {
		CACHE.clear();
	}

	/** The form of species {@code speciesId} ("cobblemon:gible") with these aspects. */
	public static synchronized Form of(String speciesId, Collection<String> aspects) {
		TreeSet<String> lower = new TreeSet<>();
		if (aspects != null) for (String a : aspects) lower.add(a.toLowerCase(Locale.ROOT));
		String key = speciesId + "|" + String.join(",", lower);
		Form f = CACHE.get(key);
		if (f != null) return f;
		if (CACHE.size() > 5000) CACHE.clear();
		f = work(speciesId, lower);
		CACHE.put(key, f);
		return f;
	}

	private static Form work(String speciesId, TreeSet<String> lower) {
		Set<String> formAspects = new LinkedHashSet<>();
		String name = "";
		// Cobblemon's form data: the form the species picks for these aspects
		Object species = species(speciesId);
		if (species != null) {
			Object form = R.call(species, "getForm", new java.util.HashSet<>(lower));
			Object standard = R.call(species, "getStandardForm");
			if (form != null) {
				if (R.call(form, "getAspects") instanceof Collection<?> fa)
					for (Object a : fa) formAspects.add(String.valueOf(a).toLowerCase(Locale.ROOT));
				String n = R.str(R.call(form, "getName"));
				boolean plain = form == standard && (n.isEmpty() || n.equalsIgnoreCase("normal") || formAspects.isEmpty());
				if (!plain && !n.isEmpty()) name = n;
			}
		}
		// form words of the server (Delta, Omega, Ultra, Gamma), also inside longer aspects like "mega-delta"
		StringBuilder words = new StringBuilder();
		for (String a : lower) {
			boolean word = false;
			for (String part : a.split("[-_ ]")) if (WORDS.contains(part)) word = true;
			if (!word) continue;
			formAspects.add(a);
			for (String part : a.split("[-_ ]")) {
				if (part.isEmpty()) continue;
				String cap = Character.toUpperCase(part.charAt(0)) + part.substring(1);
				if (!name.toLowerCase(Locale.ROOT).contains(part) && words.indexOf(cap) < 0) words.append(words.length() == 0 ? "" : " ").append(cap);
			}
		}
		if (words.length() > 0) name = name.isEmpty() ? words.toString() : name + " " + words;
		// Cobblemon's own form switches name their aspect "...-form" / "...-forme" ("altered-forme", "solo-form")
		for (String a : lower) {
			if (formAspects.contains(a) || !(a.endsWith("-form") || a.endsWith("-forme"))) continue;
			formAspects.add(a);
			String base = a.substring(0, a.lastIndexOf('-'));
			StringBuilder shown = new StringBuilder();
			for (String part : base.split("[-_ ]"))
				if (!part.isEmpty()) shown.append(shown.length() == 0 ? "" : " ").append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
			if (name.isEmpty()) name = shown.toString();
		}
		if (name.isEmpty() && formAspects.isEmpty()) return Form.NONE;
		return new Form(name, Set.copyOf(formAspects));
	}

	private static Object species(String speciesId) {
		try {
			if (byId == null) {
				Class<?> c = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
				byId = c.getMethod("getByIdentifier", net.minecraft.util.Identifier.class);
			}
			net.minecraft.util.Identifier id = net.minecraft.util.Identifier.tryParse(speciesId.contains(":") ? speciesId : "cobblemon:" + speciesId);
			return id == null ? null : byId.invoke(null, id);
		} catch (Throwable t) {
			return null;
		}
	}
}
