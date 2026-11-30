package dev.pox.poxbattle.data;

import dev.pox.poxbattle.Config;

import java.util.*;

/**
 * The Delta tier sheet (Google sheet the owner linked): first row = tier names (BANNED, S TIER, A TIER, ...),
 * every column below = the Pokemon of that tier. Read as CSV; "Banned" is used by the Ranked rules,
 * the tiers by the team generator and as a hint in the team builder.
 */
public final class Tiers {
	private final Map<String, String> tierOf = new HashMap<>();
	private volatile boolean loaded;

	public boolean loaded() { return loaded; }

	/** Where the tiers came from: "Delta client wiki" or "tier sheet". */
	public volatile String source = "";
	private final Map<String, String> nameOf = new HashMap<>();   // id -> the name as the source writes it

	/** A wiki page that the installed Delta client carries (assets/delta/wiki/...), or null without that mod. */
	static String deltaWiki(String file) {
		try {
			for (var mod : net.fabricmc.loader.api.FabricLoader.getInstance().getAllMods()) {
				var path = mod.findPath("assets/delta/wiki/" + file);
				if (path.isPresent()) return java.nio.file.Files.readString(path.get(), java.nio.charset.StandardCharsets.UTF_8);
			}
		} catch (Throwable ignored) {}
		return null;
	}

	/** The "Viability Rankings" page of the Delta client's wiki: the same list the game shows. */
	private boolean readWiki(String json) {
		try {
			Map<String, String> map = new LinkedHashMap<>(), names = new HashMap<>();
			var root = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
			for (var sec : root.getAsJsonArray("sections")) {
				if (!sec.getAsJsonObject().has("tiers")) continue;
				for (var t : sec.getAsJsonObject().getAsJsonArray("tiers")) {
					String tier = normalize(t.getAsJsonObject().get("name").getAsString());
					for (var p : t.getAsJsonObject().getAsJsonArray("pokemon")) {
						String name = p.getAsJsonObject().get("name").getAsString();
						if (map.putIfAbsent(Data.toId(name), tier) == null) names.put(Data.toId(name), name);
					}
				}
			}
			if (map.size() < 50) return false;
			synchronized (tierOf) { tierOf.clear(); tierOf.putAll(map); nameOf.clear(); nameOf.putAll(names); }
			return true;
		} catch (Throwable t) {
			return false;
		}
	}

	private static final Map<String, String> ALIAS = Map.of("ultranecrozma", "necrozmaultra", "zygarde50", "zygarde", "floetteaz", "floetteeternal",
		"rotomfreeze", "rotomfrost", "meowsticmega", "meowsticmmega");

	/**
	 * Once the Pokemon are known: names the game data writes differently ("Giratina-Altered" = Giratina,
	 * "Hoopa-Delta-Confined" = Hoopa-Delta) are filed under the Pokemon they mean.
	 */
	public void resolve(Set<String> speciesIds) {
		synchronized (tierOf) {
			for (String id : new ArrayList<>(tierOf.keySet())) {
				if (speciesIds.contains(id)) continue;
				String name = nameOf.getOrDefault(id, id), found = ALIAS.get(id);
				if (found == null || !speciesIds.contains(found)) {
					found = null;
					String[] parts = name.split("[- ]");
					for (int n = parts.length - 1; n >= 1 && found == null; n--) {
						String shorter = Data.toId(String.join("", Arrays.copyOf(parts, n)));
						if (speciesIds.contains(shorter)) found = shorter;
					}
				}
				if (found != null && !tierOf.containsKey(found)) { tierOf.put(found, tierOf.remove(id)); nameOf.put(found, name); }
			}
		}
	}

	/** The name as the tier source writes it (for entries the game data does not know). */
	public String nameOf(String id) { synchronized (tierOf) { return nameOf.getOrDefault(id, id); } }

	public void load(double maxAgeHours) {
		// the installed Delta client carries the wiki's tier list: that is the list the game itself shows
		String wiki = deltaWiki("viability.json");
		if (wiki != null && readWiki(wiki)) { source = "Delta client wiki"; loaded = true; return; }
		String csv = maxAgeHours <= 0 ? Net.get(Config.get().tierSheet, "delta/tiers.csv", 0) : Net.cached(Config.get().tierSheet, "delta/tiers.csv", maxAgeHours, null);
		if (csv == null) return;
		List<List<String>> rows = csv(csv);
		if (rows.isEmpty()) return;
		List<String> head = rows.get(0);
		Map<String, String> map = new HashMap<>();
		for (int r = 1; r < rows.size(); r++) {
			List<String> row = rows.get(r);
			for (int c = 0; c < row.size() && c < head.size(); c++) {
				String name = row.get(c).trim(), tier = head.get(c).trim();
				if (name.isEmpty() || tier.isEmpty()) continue;
				map.putIfAbsent(Data.toId(name), normalize(tier));
			}
		}
		synchronized (tierOf) { tierOf.clear(); tierOf.putAll(map); nameOf.clear(); }
		source = "tier sheet";
		loaded = true;
	}

	private static String normalize(String t) {
		String u = t.toUpperCase(Locale.ROOT).replace("TIER", "").replace("MINUS", "-").trim();
		return u.equals("BANNED") ? "Banned" : u.replace(" ", "");
	}

	/** The tiers in the sheet's order of strength, "Banned" first. */
	public static final String[] ORDER = {"Banned", "S", "A", "A-", "B", "B-", "C", "D"};

	/** Every Pokemon id of the sheet by tier (tiers the sheet has beyond {@link #ORDER} come last). */
	public Map<String, List<String>> byTier() {
		Map<String, List<String>> out = new LinkedHashMap<>();
		for (String t : ORDER) out.put(t, new ArrayList<>());
		synchronized (tierOf) { tierOf.forEach((id, t) -> out.computeIfAbsent(t, k -> new ArrayList<>()).add(id)); }
		out.values().forEach(Collections::sort);
		out.values().removeIf(List::isEmpty);
		return out;
	}

	/** "Banned", "S", "A", "A-", "B", "B-", "C", "D" or "" when unknown. */
	public String tier(String speciesName) {
		synchronized (tierOf) { return tierOf.getOrDefault(Data.toId(speciesName), ""); }
	}

	public boolean banned(Data.Species sp) {
		return "Banned".equals(tier(sp.name()));
	}

	/** Strength for sorting / team building: S = 6 ... D = 1, unknown 0, banned 7. */
	public int rank(String speciesName) {
		return switch (tier(speciesName)) {
			case "Banned" -> 7; case "S" -> 6; case "A" -> 5; case "A-" -> 4; case "B" -> 3; case "B-" -> 2;
			case "C" -> 1; case "D" -> 1; default -> 0;
		};
	}

	static List<List<String>> csv(String text) {
		List<List<String>> rows = new ArrayList<>();
		List<String> row = new ArrayList<>();
		StringBuilder cell = new StringBuilder();
		boolean q = false;
		for (int i = 0; i < text.length(); i++) {
			char ch = text.charAt(i);
			if (q) {
				if (ch == '"') { if (i + 1 < text.length() && text.charAt(i + 1) == '"') { cell.append('"'); i++; } else q = false; }
				else cell.append(ch);
			} else if (ch == '"') q = true;
			else if (ch == ',') { row.add(cell.toString()); cell.setLength(0); }
			else if (ch == '\n') { row.add(cell.toString()); cell.setLength(0); rows.add(row); row = new ArrayList<>(); }
			else if (ch != '\r') cell.append(ch);
		}
		if (cell.length() > 0 || !row.isEmpty()) { row.add(cell.toString()); rows.add(row); }
		return rows;
	}
}
