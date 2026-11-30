package dev.pox.poxmon.cobble;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pox.poxmon.PoxMon;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Species facts the server does not send to the client (egg groups, catch rate, which ability is hidden, egg
 * cycles). Read once from the species files inside the installed Cobblemon jar (data/cobblemon/species), so they
 * always match the Cobblemon version. Species a server adds through its own data packs are not in there: for those
 * the planner falls back to what the client knows and says "unknown".
 */
public final class SpeciesData {
	private SpeciesData() {}

	public record Info(String id, String name, List<String> eggGroups, int catchRate, List<String> abilities, String hidden,
					   float maleRatio, int[] base, String type1, String type2, String pre, List<String> labels) {
		public boolean genderless() {
			return maleRatio < 0;
		}

		public boolean undiscovered() {
			return eggGroups.contains("undiscovered");
		}

		public boolean ditto() {
			return eggGroups.contains("ditto");
		}

		/** Legendary, mythical, ultra beast or paradox (left out of the box analysis). */
		public boolean special() {
			for (String l : labels) if (l.equals("legendary") || l.equals("mythical") || l.equals("ultra_beast") || l.equals("paradox")) return true;
			return false;
		}
	}

	private static Map<String, Info> byId;

	/** Info for "cobblemon:eevee" / "eevee"; null when unknown. */
	public static Info get(String id) {
		if (id == null) return null;
		load();
		String k = id.toLowerCase(Locale.ROOT);
		int c = k.indexOf(':');
		if (c >= 0) k = k.substring(c + 1);
		return byId.get(k);
	}

	public static List<Info> all() {
		load();
		List<Info> l = new ArrayList<>(byId.values());
		l.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
		return l;
	}

	public static synchronized void load() {
		if (byId != null) return;
		byId = new HashMap<>();
		Optional<ModContainer> mod = FabricLoader.getInstance().getModContainer("cobblemon");
		if (mod.isEmpty()) return;
		Optional<Path> root = mod.get().findPath("data/cobblemon/species");
		if (root.isEmpty()) {
			PoxMon.LOG.warn("PoxMon: no species data in the Cobblemon jar; egg groups stay unknown");
			return;
		}
		try (Stream<Path> files = Files.walk(root.get())) {
			files.filter(p -> p.toString().endsWith(".json")).forEach(p -> {
				try {
					JsonObject o = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
					String file = p.getFileName().toString();
					String id = file.substring(0, file.length() - 5).toLowerCase(Locale.ROOT);
					byId.put(id, parse(id, o));
				} catch (Exception e) {
					// one broken file never stops the rest
				}
			});
		} catch (Exception e) {
			PoxMon.LOG.warn("PoxMon: could not read Cobblemon's species data: {}", e.toString());
		}
		PoxMon.LOG.info("PoxMon: species data for {} species", byId.size());
	}

	private static Info parse(String id, JsonObject o) {
		List<String> eggs = new ArrayList<>();
		if (o.has("eggGroups")) for (JsonElement e : o.getAsJsonArray("eggGroups")) eggs.add(e.getAsString().toLowerCase(Locale.ROOT));
		List<String> abilities = new ArrayList<>();
		String hidden = null;
		if (o.has("abilities")) for (JsonElement e : o.getAsJsonArray("abilities")) {
			String a = e.getAsString();
			if (a.startsWith("h:")) hidden = a.substring(2);
			else abilities.add(a);
		}
		int[] base = new int[6];
		if (o.has("baseStats")) {
			JsonObject b = o.getAsJsonObject("baseStats");
			String[] keys = {"hp", "attack", "defence", "special_attack", "special_defence", "speed"};
			for (int i = 0; i < 6; i++) if (b.has(keys[i])) base[i] = b.get(keys[i]).getAsInt();
		}
		float male = o.has("maleRatio") ? o.get("maleRatio").getAsFloat() : 0.5f;
		String name = o.has("name") ? o.get("name").getAsString() : id;
		String t1 = o.has("primaryType") ? o.get("primaryType").getAsString() : "";
		String t2 = o.has("secondaryType") ? o.get("secondaryType").getAsString() : "";
		int catchRate = o.has("catchRate") ? o.get("catchRate").getAsInt() : 45;
		String pre = o.has("preEvolution") ? o.get("preEvolution").getAsString().toLowerCase(Locale.ROOT) : "";
		int sp = pre.indexOf(' ');
		if (sp >= 0) pre = pre.substring(0, sp);
		List<String> labels = new ArrayList<>();
		if (o.has("labels")) for (JsonElement e : o.getAsJsonArray("labels")) labels.add(e.getAsString().toLowerCase(Locale.ROOT));
		return new Info(id, name, Collections.unmodifiableList(eggs), catchRate, abilities, hidden, male, base, t1, t2, pre, labels);
	}

	/** First member of the evolution line ("vaporeon" -> "eevee"); the species an egg hatches as. */
	public static String baseOf(String id) {
		Info i = get(id);
		if (i == null) return id == null ? "" : strip(id);
		for (int guard = 0; guard < 5 && i != null && !i.pre.isEmpty(); guard++) {
			Info p = get(i.pre);
			if (p == null) break;
			i = p;
		}
		return i.id;
	}

	private static Map<String, List<Info>> lines;

	/** Every species of an evolution line, by the line's first species ("eevee" -> Eevee, Vaporeon, ...). */
	public static List<Info> line(String baseId) {
		load();
		if (lines == null) {
			Map<String, List<Info>> m = new HashMap<>();
			for (Info i : byId.values()) m.computeIfAbsent(baseOf(i.id), k -> new ArrayList<>()).add(i);
			lines = m;
		}
		return lines.getOrDefault(strip(baseId), List.of());
	}

	public static String strip(String id) {
		String k = id.toLowerCase(Locale.ROOT);
		int c = k.indexOf(':');
		return c >= 0 ? k.substring(c + 1) : k;
	}

	/** True when the ability name (any case / spacing, "Run Away" or "runaway") is the hidden one of this species. */
	public static boolean isHidden(Info info, String ability) {
		if (info == null || info.hidden == null || ability == null) return false;
		return norm(info.hidden).equals(norm(ability));
	}

	public static String norm(String s) {
		return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
	}

	public static String eggLabel(String g) {
		return switch (g) {
			case "human_like" -> "Human-Like";
			case "water_1" -> "Water 1";
			case "water_2" -> "Water 2";
			case "water_3" -> "Water 3";
			default -> g.isEmpty() ? g : Character.toUpperCase(g.charAt(0)) + g.substring(1);
		};
	}

	static List<String> arr(JsonArray a) {
		List<String> l = new ArrayList<>();
		for (JsonElement e : a) l.add(e.getAsString());
		return l;
	}
}
