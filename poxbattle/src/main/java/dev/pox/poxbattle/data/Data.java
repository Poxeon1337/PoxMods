package dev.pox.poxbattle.data;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.PoxBattle;
import dev.pox.poxbattle.engine.Engine;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Everything the screens need from the Delta data: species, moves, abilities, items (as the engine knows them after
 * the Delta data is loaded), the tier sheet (banned list) and the ranked usage. Loaded once in the background.
 */
public final class Data {
	private static final Data INSTANCE = new Data();
	public static Data get() { return INSTANCE; }
	private static final Gson GSON = new Gson();
	static final String[] FILES = {"pokedex", "moves", "abilities", "items", "learnsets"};
	/** The Delta Showdown website's data files (often behind its source). */
	static final String SITE = "https://deltashowdown.net/data/";
	/** The data files built from Delta Showdown's source (tools/poxbattle-data): newer, and the Delta-only moves, abilities and items come with their battle code. */
	static final String BUILT = UsageFile.SHARED + "delta/";

	/** Where the Delta data files are looked for, in this order: the built files, then the website; or only the address set in config.json. */
	static List<String> dataUrls() {
		String u = Config.get().dataUrl;
		if (u == null || u.isBlank() || u.equals(SITE)) return List.of(BUILT, SITE);
		return List.of(u.endsWith("/") ? u : u + "/");
	}

	public record Species(String id, String name, List<String> types, Map<String, Integer> stats, Map<String, String> abilities,
	                      String forme, String base, double num, Object req, Object battleOnly, double weightkg, List<String> tags,
	                      String prevo, List<String> evos, String evo) {
		/** Legendary, Mythical, Sub-Legendary or Ultra Beast (Showdown's tags; Paradox Pokemon are not). */
		public boolean legendary() {
			if (tags == null) return false;
			for (String t : tags) if (t.contains("Legendary") || t.equals("Mythical") || t.equals("Ultra Beast")) return true;
			return false;
		}
		/** One of Showdown's tags ("Mythical", "Sub-Legendary" ...). */
		public boolean tagged(String... which) {
			if (tags == null) return false;
			for (String t : tags) for (String w : which) if (t.equals(w)) return true;
			return false;
		}
		/** "95.0 kg · 209.4 lbs" ("?" when the data has no weight). */
		public String weightText() {
			if (weightkg <= 0) return "?";
			return String.format(java.util.Locale.ROOT, "%.1f kg · %.1f lbs", weightkg, weightkg * 2.20462);
		}

		/** Base power of Low Kick / Grass Knot against this Pokemon (by weight). */
		public int lowKickPower() {
			double w = weightkg;
			return w >= 200 ? 120 : w >= 100 ? 100 : w >= 50 ? 80 : w >= 25 ? 60 : w >= 10 ? 40 : 20;
		}
	}
	public record Move(String id, String name, String type, String cat, double basePower, Object acc, double pp, double pri, String desc) {
		/** Base power as a whole number (Delta data has a few fractional numbers). */
		public int bp() { return (int) Math.round(basePower); }
	}
	/** Ability or item: short and full description; items also Mega Stone (mega / from) and Z-Crystal (zMove / zFrom / users). */
	public record Named(String id, String name, String desc, String mega, String from, String full, String zMove, String zFrom, Object users) {
		public String fullDesc() { return full == null || full.isEmpty() ? desc : full; }
		/** Pokemon a Z-Crystal belongs to ("users"), as a list. */
		public List<String> userList() {
			if (users instanceof List<?> l) { List<String> out = new ArrayList<>(); for (Object x : l) out.add(String.valueOf(x)); return out; }
			return users == null ? List.of() : List.of(String.valueOf(users));
		}
	}

	/** A name from the ranked pages ("Roughskin", "Ironvaliant", "tinkaton-gamma") as the data writes it. */
	public String pretty(String name) {
		String id = toId(name);
		Species s = speciesById.get(id);
		if (s != null) return s.name();
		Named a = abilityById.get(id);
		if (a != null) return a.name();
		Named i = itemById.get(id);
		if (i != null) return i.name();
		Move m = moveById.get(id);
		return m != null ? m.name() : name;
	}

	/** Mega Evolutions of exactly this Pokemon (form), as {stone name, mega species name}, from the Mega Stones' data. */
	public List<String[]> megasOf(String species) {
		List<String[]> out = new ArrayList<>();
		String id = toId(species);
		if (id.isEmpty()) return out;
		for (Named i : items) if (i.mega() != null && i.from() != null && toId(i.from()).equals(id) && speciesById.containsKey(toId(i.mega())))
			out.add(new String[]{i.name(), speciesById.get(toId(i.mega())).name()});
		out.sort(java.util.Comparator.comparing(a -> a[1]));
		return out;
	}

	/** The species a set shows as: its Mega / item form (Wellspring Mask, plates, Rusted Sword ...) for the held item, else itself. */
	public String lookSpecies(TeamSet set) {
		if (set == null || set.species.isEmpty() || set.item.isEmpty()) return set == null ? "" : set.species;
		Named it = itemById.get(toId(set.item));
		if (it != null && it.mega() != null && it.from() != null && toId(it.from()).equals(toId(set.species)) && speciesById.containsKey(toId(it.mega())))
			return speciesById.get(toId(it.mega())).name();
		Species f = itemForm(set.species, set.item, true);
		return f == null ? set.species : f.name();
	}

	/** Base Pokemon of a species ("Ogerpon-Wellspring" -> "Ogerpon"). */
	public String baseOf(String species) {
		Species sp = speciesById.get(toId(species));
		return sp == null || sp.base() == null || sp.base().isEmpty() ? species : sp.base();
	}

	/** True if the species is a form that only comes from an item or only exists in a battle (Mega, mask, plate ...). */
	public static boolean itemOrBattleForm(Species s) {
		return s.req() != null || s.battleOnly() != null;
	}

	public static boolean requires(Species f, String item) {
		Object r = f.req();
		String id = toId(item);
		if (r instanceof String str) return toId(str).equals(id);
		if (r instanceof List<?> l) for (Object o : l) if (toId(String.valueOf(o)).equals(id)) return true;
		return false;
	}

	/**
	 * The form a Pokemon takes with an item: a form of the same Pokemon that requires this item (Ogerpon + Wellspring
	 * Mask -> Ogerpon-Wellspring). withBattleOnly: also forms that only exist in a battle (Zacian-Crowned, Megas).
	 * A form of a form (Delta ...) only matches forms whose name starts with it. null = none.
	 */
	public Species itemForm(String species, String item, boolean withBattleOnly) {
		if (species == null || item == null || item.isEmpty()) return null;
		Species me = speciesById.get(toId(species));
		if (me == null) return null;
		String base = toId(baseOf(species));
		boolean isBase = toId(me.name()).equals(base);
		for (Species f : this.species) {
			if (f == me || f.req() == null || !requires(f, item)) continue;
			if (!toId(baseOf(f.name())).equals(base)) continue;
			if (!withBattleOnly && f.battleOnly() != null) continue;
			if (!isBase && !toId(f.name()).startsWith(toId(me.name()))) continue;
			return f;
		}
		return null;
	}

	/** Forms of a Pokemon that come from items, as {item, form name} (shown as a hint in the team builder). */
	public List<String[]> itemForms(String species) {
		List<String[]> out = new ArrayList<>();
		String base = toId(baseOf(species));
		for (Species f : this.species) {
			if (f.req() == null || !toId(baseOf(f.name())).equals(base)) continue;
			Object r = f.req();
			String item = r instanceof List<?> l && !l.isEmpty() ? String.valueOf(l.get(0)) : String.valueOf(r);
			out.add(new String[]{item, f.name()});
		}
		return out;
	}

	public final Smogon smogon = new Smogon();
	public volatile List<Species> species = List.of();
	public volatile List<Move> moves = List.of();
	public volatile List<Named> abilities = List.of();
	public volatile List<Named> items = List.of();
	public final Map<String, Species> speciesById = new HashMap<>();
	public final Map<String, Move> moveById = new HashMap<>();
	public final Map<String, Named> abilityById = new HashMap<>();
	public final Map<String, Named> itemById = new HashMap<>();
	/** Ids of moves / abilities / items whose Delta effect only exists on the Delta server and is not rebuilt yet. */
	public final Set<String> approximated = new HashSet<>();
	public final Tiers tiers = new Tiers();
	public final Ranked ranked = new Ranked();

	private volatile String status = "Not loaded";
	private volatile boolean loaded;
	private volatile String report = "";
	private CompletableFuture<Void> loading;

	private Data() {}

	public String status() { return loaded ? status : Engine.get().ready() ? status : Engine.get().status(); }
	public boolean loaded() { return loaded; }

	/** species id -> ids of the moves it can learn (its own line and form); empty until the data is loaded. */
	private volatile Map<String, Set<String>> learnable = Map.of();

	private void readLearnable(String text) {
		Map<String, Set<String>> m = new HashMap<>();
		if (text != null) for (String part : text.split("\\|")) {
			int c = part.indexOf(':');
			if (c > 0) m.put(part.substring(0, c), new HashSet<>(Arrays.asList(part.substring(c + 1).split(","))));
		}
		learnable = m;
	}

	/** After the game's own learnsets came in: the lists are read again. */
	public void refreshLearnable() {
		Engine.get().call("allLearnsets").thenAccept(this::readLearnable);
	}

	/**
	 * Can this Pokemon learn the move, by what the loaded data and the game say? true as well when nothing is known
	 * about the Pokemon (no learnset at all), so missing data never empties a set.
	 */
	/** Legendary Pokemon (box legends and the smaller ones; Mythical Pokemon, Ultra Beasts and Paradox Pokemon are not). A form counts as its Pokemon. */
	public boolean isLegendary(Species sp) { return tagged(sp, "Restricted Legendary", "Sub-Legendary"); }

	/** Mythical Pokemon (Mew, Celebi, Jirachi ...). A form counts as its Pokemon. */
	public boolean isMythical(Species sp) { return tagged(sp, "Mythical"); }

	private boolean tagged(Species sp, String... which) {
		if (sp == null) return false;
		if (sp.tagged(which)) return true;
		Species base = sp.base() == null || sp.base().isEmpty() ? null : speciesById.get(toId(sp.base()));
		return base != null && base != sp && base.tagged(which);
	}

	private volatile Set<String> bondHolders = Set.of(), bondForms = Set.of();

	/** "<name>-Bond" of the data: the normal Pokemon with its Bond ability, before it changes (not listed anywhere). */
	public boolean isBondHolder(String species) { return bondHolders.contains(toId(species)); }

	/** The form a Pokemon with a Bond ability turns into ("Crawdaunt-Crush", "Greninja-Ash"): the game calls it the Bond form. */
	public boolean isBondForm(String species) { return bondForms.contains(toId(species)); }

	/** The name to show: Bond forms as "<name>-Bond", as the game does (the data names them after their ability). */
	public String shownName(Species sp) {
		if (sp == null) return "";
		return isBondForm(sp.name()) && sp.base() != null && !sp.base().isEmpty() ? sp.base() + "-Bond" : sp.name();
	}

	/** The name to show for a Pokemon given by its name (the name itself when the data does not know it). */
	public String shownName(String species) {
		Species sp = speciesById.get(toId(species));
		return sp == null ? species : shownName(sp);
	}

	/** Items that do nothing in a battle: Poke Balls, fossils, items that only evolve a Pokemon, mail. */
	public static boolean noBattleUse(Named item) {
		String t = item.desc() == null ? "" : item.desc();
		if (t.startsWith("Evolves ") || t.startsWith("Can be revived into") || t.startsWith("Can revive into") || t.startsWith("No competitive use")
			|| t.startsWith("Cannot be given to or taken from")) return true;
		return item.name().endsWith(" Ball") && (t.contains("Ball") || t.contains("catch"));
	}

	public boolean canLearn(String species, String move) {
		Set<String> l = learnable.get(toId(species));
		return l == null || l.isEmpty() || l.contains(toId(move));
	}
	public String report() { return report; }

	public synchronized CompletableFuture<Void> ensureLoaded() {
		if (loading != null) return loading;
		long t0 = System.currentTimeMillis();
		// the files are read (or downloaded) and the ranked index loaded while the engine starts
		CompletableFuture<String> files = readFiles();
		CompletableFuture.runAsync(() -> ranked.loadIndex(24));
		smogon.load();
		loading = Engine.get().start().thenCombine(files, (v, src) -> src).thenCompose(this::load)
			.thenRun(() -> PoxBattle.LOG.info("PoxBattle: data loaded in {} ms", System.currentTimeMillis() - t0));
		loading.exceptionally(t -> { status = "Loading failed: " + t.getMessage(); PoxBattle.LOG.error("PoxBattle data", t); return null; });
		return loading;
	}

	/** Downloads again (ignores the age of the saved copy) - needs a game restart of the engine data, so it only refreshes files. */
	public CompletableFuture<Void> refreshFiles() {
		return CompletableFuture.runAsync(() -> {
			for (String f : FILES) for (String u : dataUrls()) if (Net.get(u + f + ".js", "delta/" + f + ".js", 0) != null) break;
			tiers.load(0);
			ranked.loadIndex(0);
			Net.get(Config.get().smogonUrl, "smogon/sets.json", 0);
			for (int gen : Smogon.OLDER) if (Smogon.olderUrl(gen) != null) Net.get(Smogon.olderUrl(gen), "smogon/sets-gen" + gen + ".json", 0);
		});
	}

	/** The Delta data files and the tier sheet: saved copies at once (old ones are refreshed in the background for the next start). */
	private CompletableFuture<String> readFiles() {
		status = "Loading Delta data...";
		return CompletableFuture.supplyAsync(() -> {
			JsonObject src = new JsonObject();
			int found = 0;
			for (String f : FILES) {
				String text = null;
				for (String u : dataUrls()) { text = Net.cached(u + f + ".js", "delta/" + f + ".js", 24, null); if (text != null) break; }
				if (text != null) { src.addProperty(f, text); found++; }
			}
			if (found == 0) status = Config.get().offline ? "Offline and no saved Delta data: only Cobblemon's Pokemon"
				: "Delta data not reachable: only Cobblemon's Pokemon";
			tiers.load(24);
			return src.toString();
		});
	}

	private CompletableFuture<Void> load(String src) {
		return Engine.get().onWorker(e -> {
			e.now("loadData", src);
			report = e.now("loadEffects", resource("effects.js"));
			ServerMoves.applySaved(e);   // the game's own learnsets from the last server visit, over the calculator's
			readLearnable(e.now("allLearnsets"));
			// Ranked rules as a format (bans come from the tier sheet and the rules the owner gave)
			for (Rules r : Rules.PRESETS) e.now("defineFormat", r.toJson(tiers));
			return new String[]{e.now("speciesList"), e.now("moveList"), e.now("abilityList"), e.now("itemList")};
		}).thenAccept(lists -> {
			List<Species> every = GSON.fromJson(lists[0], new TypeToken<List<Species>>() {}.getType());
			// "<name>-Bond" entries only carry the Bond ability of the normal Pokemon (see host.js): they stay known
			// (old teams, the engine) but are not listed; the form they turn into is the one shown as "Bond"
			Set<String> holders = new HashSet<>(), forms = new HashSet<>();
			for (Species s : every) {
				// Ash-Greninja and its "Greninja-Bond" stay as they are (the engine wants that entry for Battle Bond);
				// Delta's forms are the ones the game calls "Bond"
				if (s.forme() != null && s.forme().contains("Ash")) continue;
				if (s.battleOnly() instanceof String from && from.endsWith("-Bond")) {
					holders.add(toId(from));
					forms.add(s.id());
				} else if (s.battleOnly() != null && s.abilities() != null && s.abilities().size() == 1) {
					// newer Bond forms change from the Pokemon itself ("Lucario-Delta-Aura" from "Lucario-Delta"): a form
					// that exists only in battle and has nothing but its "... Bond" ability
					String a = s.abilities().values().iterator().next();
					if (a != null && a.endsWith(" Bond") && !a.equals("Battle Bond") && !a.equals("Parental Bond")) forms.add(s.id());
				}
			}
			bondHolders = holders;
			bondForms = forms;
			every.forEach(s -> speciesById.put(s.id(), s));
			every.removeIf(s -> holders.contains(s.id()));
			species = every;
			moves = GSON.fromJson(lists[1], new TypeToken<List<Move>>() {}.getType());
			abilities = GSON.fromJson(lists[2], new TypeToken<List<Named>>() {}.getType());
			items = GSON.fromJson(lists[3], new TypeToken<List<Named>>() {}.getType());
			species.forEach(s -> speciesById.put(s.id(), s));
			tiers.resolve(speciesById.keySet());
			moves.forEach(m -> moveById.put(m.id(), m));
			abilities.forEach(a -> abilityById.put(a.id(), a));
			items.forEach(i -> itemById.put(i.id(), i));
			markApproximated();
			loaded = true;
			if (status.startsWith("Loading")) status = "Delta data loaded";
		});
	}

	/** Delta entries whose effect needs code the client data does not have (and PoxBattle has not rebuilt yet). */
	private void markApproximated() {
		try {
			JsonObject r = JsonParser.parseString(report).getAsJsonObject();
			if (r.has("needsCode")) r.getAsJsonArray("needsCode").forEach(x -> approximated.add(x.getAsString()));
		} catch (Exception ignored) {}
	}

	public static String resource(String name) {
		try (InputStream in = Data.class.getResourceAsStream("/assets/poxbattle/js/" + name)) {
			return in == null ? "({})" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (Exception e) {
			return "({})";
		}
	}

	public static String toId(String s) {
		return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
	}
}
