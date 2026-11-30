package dev.pox.poxbattle.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.PoxBattle;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Smogon's sets for the normal Pokemon (Smogon analyses, as published by the pkmn project at data.pkmn.cc - the
 * same data Showdown's team builder suggests). Shape: species -> format -> set name -> set; moves, item, ability,
 * nature, EVs may be one value or a list of options (the first option is used, the others go to the tooltip).
 * Delta forms have none: Delta ranked usage covers those.
 */
public final class Smogon {
	/** One suggested set: format ("OU"), set name ("Swords Dance"), the set and its alternatives as text. */
	public record Entry(String format, String name, TeamSet set, String options) {}

	private volatile Map<String, List<Entry>> bySpecies = Map.of();
	public volatile boolean loaded, available;
	private CompletableFuture<Void> loading;

	/** Formats people know first: singles from the top tier down, then doubles. */
	private static final List<String> ORDER = List.of("ou", "ubers", "uu", "ru", "nu", "pu", "zu", "lc", "monotype",
		"nationaldex", "nationaldexou", "doublesou", "vgc");

	public synchronized void load() {
		if (loading != null) return;
		loading = CompletableFuture.runAsync(() -> {
			try {
				String text = Net.get(Config.get().smogonUrl, "smogon/sets.json", 24 * 7);
				if (text == null) { PoxBattle.LOG.warn("PoxBattle: Smogon sets not available"); return; }
				bySpecies = parse(text);
				available = !bySpecies.isEmpty();
				// Pokemon that are not in the newest games have no set there: their sets of the generation before
				// (8, then 7) are taken instead; moves and items that no longer exist are sorted out where a set is used
				Map<String, List<Entry>> all = new HashMap<>(bySpecies);
				for (int gen : OLDER) {
					String url = olderUrl(gen);
					String old = url == null ? null : Net.get(url, "smogon/sets-gen" + gen + ".json", 24 * 7);
					if (old == null) continue;
					for (Map.Entry<String, List<Entry>> e : parse(old).entrySet()) {
						if (all.containsKey(e.getKey())) continue;
						List<Entry> marked = new ArrayList<>();
						for (Entry x : e.getValue()) marked.add(new Entry("Gen " + gen + " " + x.format(), x.name(), x.set(), x.options()));
						all.put(e.getKey(), marked);
					}
					bySpecies = new HashMap<>(all);
				}
			} catch (Exception e) {
				PoxBattle.LOG.warn("PoxBattle: Smogon sets could not be read ({})", e.toString());
			} finally {
				loaded = true;
			}
		});
	}

	/** Generations asked after the newest one, for Pokemon it does not have. */
	public static final int[] OLDER = {8, 7};

	/** The address of an older generation's file (the configured address with its "gen9" swapped), or null. */
	public static String olderUrl(int gen) {
		String u = Config.get().smogonUrl;
		return u != null && u.contains("gen9") ? u.replace("gen9", "gen" + gen) : null;
	}

	public static Map<String, List<Entry>> parse(String text) {
		Map<String, List<Entry>> out = new HashMap<>();
		JsonObject root = JsonParser.parseString(text).getAsJsonObject();
		for (Map.Entry<String, JsonElement> sp : root.entrySet()) {
			if (!sp.getValue().isJsonObject()) continue;
			List<Entry> list = new ArrayList<>();
			for (Map.Entry<String, JsonElement> fm : sp.getValue().getAsJsonObject().entrySet()) {
				if (!fm.getValue().isJsonObject()) continue;
				for (Map.Entry<String, JsonElement> st : fm.getValue().getAsJsonObject().entrySet()) {
					if (!st.getValue().isJsonObject()) continue;
					try {
						Entry e = entry(sp.getKey(), fm.getKey(), st.getKey(), st.getValue().getAsJsonObject());
						if (e != null) list.add(e);
					} catch (Exception ignored) {}
				}
			}
			list.sort(Comparator.comparingInt((Entry e) -> rank(e.format())));
			if (!list.isEmpty()) out.put(Data.toId(sp.getKey()), list);
		}
		return out;
	}

	private static int rank(String format) {
		String f = format.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
		for (int i = 0; i < ORDER.size(); i++) if (f.equals(ORDER.get(i)) || f.startsWith(ORDER.get(i))) return i;
		return ORDER.size();
	}

	/** First option of a value that may be a string or a list of strings (or of lists). */
	private static String first(JsonElement e) {
		if (e == null || e.isJsonNull()) return "";
		if (e.isJsonPrimitive()) return e.getAsString();
		if (e.isJsonArray() && !e.getAsJsonArray().isEmpty()) return first(e.getAsJsonArray().get(0));
		return "";
	}

	private static String all(JsonElement e) {
		if (e == null || e.isJsonNull()) return "";
		if (e.isJsonPrimitive()) return e.getAsString();
		List<String> s = new ArrayList<>();
		if (e.isJsonArray()) for (JsonElement x : e.getAsJsonArray()) s.add(all(x));
		return String.join(" / ", s);
	}

	private static JsonObject firstObject(JsonElement e) {
		if (e == null || e.isJsonNull()) return null;
		if (e.isJsonObject()) return e.getAsJsonObject();
		if (e.isJsonArray() && !e.getAsJsonArray().isEmpty()) return firstObject(e.getAsJsonArray().get(0));
		return null;
	}

	private static Entry entry(String species, String format, String name, JsonObject o) {
		TeamSet t = new TeamSet();
		t.species = species;
		StringBuilder opts = new StringBuilder();
		JsonElement moves = o.get("moves");
		if (moves != null && moves.isJsonArray()) {
			int slot = 1;
			for (JsonElement m : moves.getAsJsonArray()) {
				String mv = first(m);
				if (!mv.isEmpty() && t.moves.size() < 4) t.moves.add(mv);
				if (m.isJsonArray() && m.getAsJsonArray().size() > 1) opts.append("Move ").append(slot).append(": ").append(all(m)).append('\n');
				slot++;
			}
		}
		if (t.moves.isEmpty()) return null;
		t.item = first(o.get("item"));
		t.ability = first(o.get("ability"));
		String nature = first(o.get("nature"));
		if (!nature.isEmpty()) t.nature = nature;
		for (String k : new String[]{"item", "ability", "nature"}) {
			JsonElement v = o.get(k);
			if (v != null && v.isJsonArray() && v.getAsJsonArray().size() > 1) opts.append(Character.toUpperCase(k.charAt(0))).append(k.substring(1)).append(": ").append(all(v)).append('\n');
		}
		JsonObject evs = firstObject(o.get("evs"));
		if (evs != null) for (int i = 0; i < 6; i++) if (evs.has(TeamSet.STATS[i])) t.evs[i] = evs.get(TeamSet.STATS[i]).getAsInt();
		JsonObject ivs = firstObject(o.get("ivs"));
		if (ivs != null) for (int i = 0; i < 6; i++) if (ivs.has(TeamSet.STATS[i])) t.ivs[i] = ivs.get(TeamSet.STATS[i]).getAsInt();
		String tera = first(o.has("teratypes") ? o.get("teratypes") : o.get("teraType"));
		if (!tera.isEmpty()) t.teraType = tera;
		return new Entry(pretty(format), name, t, opts.toString().trim());
	}

	/** "ou" -> "OU", "nationaldex" -> "National Dex", "vgc2024regg" -> "VGC 2024 Reg G". */
	static String pretty(String f) {
		String id = f.toLowerCase(Locale.ROOT);
		if (id.startsWith("nationaldex")) return "National Dex" + (id.length() > 11 ? " " + id.substring(11).toUpperCase(Locale.ROOT) : "");
		if (id.startsWith("vgc")) return "VGC " + id.substring(3).replaceAll("(\\d{4})", "$1 ").replace("reg", "Reg ").toUpperCase(Locale.ROOT).trim();
		if (id.startsWith("doubles")) return "Doubles " + id.substring(7).toUpperCase(Locale.ROOT);
		if (id.equals("monotype")) return "Monotype";
		if (id.equals("ubers")) return "Ubers";
		if (id.equals("anythinggoes") || id.equals("ag")) return "AG";
		return id.length() <= 5 ? id.toUpperCase(Locale.ROOT) : Character.toUpperCase(id.charAt(0)) + id.substring(1);
	}

	/** Sets for a species (exact form first, then its base Pokemon); empty while loading or for Delta forms. */
	public List<Entry> of(String species) {
		List<Entry> l = bySpecies.get(Data.toId(species));
		if (l == null) {
			Data.Species sp = Data.get().speciesById.get(Data.toId(species));
			if (sp != null && !TeamGen.isSpecialForm(sp)) l = bySpecies.get(Data.toId(Data.get().baseOf(species)));
		}
		return l == null ? List.of() : l;
	}
}
