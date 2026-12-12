package dev.pox.poxbattle.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.*;

/**
 * Rule presets. "Ranked" follows the Cobblemon Delta ranked rules the owner collected (moves, abilities, clauses,
 * the banned section of the tier sheet, Tera off, only signature Z-Moves, regional forms may share a team).
 * The battle engine enforces what happens in battle (sleep clause, endless battle); the team check here enforces
 * what a team may contain.
 */
public final class Rules {
	public final String name, description;
	public final int level;            // 0 = as set in the team
	public final boolean tera, mega, preview, delta;
	public final boolean speciesClause, ohkoClause, evasionClause, sleepClause, zSignatureOnly, tierBans;
	public final Set<String> bannedMoves, bannedAbilities;
	/** Extra team rules of the presets: only Delta / special forms, one shared type, no legendaries, random teams. */
	public final boolean deltaOnly, monotype, noLegends, random;

	private Rules(String name, String description, int level, boolean tera, boolean mega, boolean preview, boolean strict,
	              Set<String> moves, Set<String> abilities) {
		this.name = name; this.description = description; this.level = level;
		this.tera = tera; this.mega = mega; this.preview = preview; this.delta = true;
		this.speciesClause = strict; this.ohkoClause = strict; this.evasionClause = strict; this.sleepClause = strict;
		this.zSignatureOnly = strict; this.tierBans = strict;
		this.bannedMoves = moves; this.bannedAbilities = abilities;
		this.deltaOnly = false; this.monotype = false; this.noLegends = false; this.random = false;
	}

	/** A ranked variant with one extra team rule. */
	private Rules(Rules base, String name, String description, boolean deltaOnly, boolean monotype, boolean noLegends, boolean random) {
		this.name = name; this.description = description; this.level = base.level;
		this.tera = base.tera; this.mega = base.mega; this.preview = base.preview; this.delta = true;
		this.speciesClause = base.speciesClause; this.ohkoClause = base.ohkoClause; this.evasionClause = base.evasionClause;
		this.sleepClause = base.sleepClause; this.zSignatureOnly = base.zSignatureOnly; this.tierBans = base.tierBans;
		this.bannedMoves = base.bannedMoves; this.bannedAbilities = base.bannedAbilities;
		this.deltaOnly = deltaOnly; this.monotype = monotype; this.noLegends = noLegends; this.random = random;
	}

	private static Set<String> ids(String... names) {
		Set<String> s = new LinkedHashSet<>();
		for (String n : names) s.add(Data.toId(n));
		return s;
	}

	public static final Rules RANKED = new Rules("Ranked",
		"Delta ranked: Lv 100, Sleep / OHKO / Species / Evasion / Endless Battle clause, Tera off, Mega on, signature Z-Moves only",
		100, false, true, true, true,
		ids("Baton Pass", "Rage Fist", "Last Respects", "Shed Tail", "Dire Claw", "Blood Moon"),
		ids("Arena Trap", "Shadow Tag", "Moody", "Power Construct", "Good as Gold", "Sand Veil", "Snow Cloak"));
	public static final Rules FREE = new Rules("Free", "Anything goes: levels as built, Tera and Mega on, no bans",
		0, true, true, true, false, Set.of(), Set.of());
	public static final Rules FREE50 = new Rules("Free Lv 50", "Anything goes at level 50, Tera off, Mega on",
		50, false, true, true, false, Set.of(), Set.of());
	public static final Rules DELTA_ONLY = new Rules(RANKED, "Delta only", "Ranked rules, but every Pokemon must be a Delta or other special form (Ultra, ATOM, Omega ...)", true, false, false, false);
	public static final Rules MONOTYPE = new Rules(RANKED, "Monotype", "Ranked rules, and all your Pokemon share one type", false, true, false, false);
	public static final Rules NO_LEGENDS = new Rules(RANKED, "No legends", "Ranked rules without Legendary, Mythical and Ultra Beast Pokemon", false, false, true, false);
	public static final Rules RANDOM = new Rules(RANKED, "Random battle", "Ranked rules; both sides get a random team of Delta ranked sets for every battle", false, false, false, true);
	public static final List<Rules> PRESETS = List.of(RANKED, DELTA_ONLY, MONOTYPE, NO_LEGENDS, RANDOM, FREE, FREE50);

	public static Rules byName(String n) {
		for (Rules r : PRESETS) if (r.name.equals(n)) return r;
		return RANKED;
	}

	/** For the engine (PB.defineFormat): what matters during the battle. */
	public String toJson(Tiers tiers) {
		JsonObject o = new JsonObject();
		o.addProperty("name", name);
		if (level > 0) o.addProperty("level", level);
		JsonArray rs = new JsonArray();
		if (sleepClause) rs.add("Sleep Clause Mod");
		rs.add("Endless Battle Clause");
		o.add("ruleset", rs);
		o.add("banlist", new JsonArray());
		o.addProperty("tera", tera);
		o.addProperty("mega", mega);
		o.addProperty("preview", preview);
		return o.toString();
	}

	private static final Set<String> OHKO = ids("Fissure", "Guillotine", "Horn Drill", "Sheer Cold");
	private static final Set<String> EVASION = ids("Double Team", "Minimize");

	/** Problems of a team under these rules (empty = legal). Sets are Showdown-style parsed sets. */
	public List<String> check(List<TeamSet> team, Data d) {
		List<String> out = new ArrayList<>();
		if (team.isEmpty()) out.add("The team is empty");
		Map<String, String> bases = new HashMap<>();
		for (TeamSet s : team) {
			Data.Species sp = d.speciesById.get(Data.toId(s.species));
			String who = s.species.isEmpty() ? "?" : s.species;
			if (sp == null) { out.add(who + ": unknown Pokemon"); continue; }
			if (tierBans && d.tiers.banned(sp)) out.add(who + " is banned in " + name);
			if (speciesClause) {
				// one per Pokemon; a regional form (Alola, Galar, Hisui, Paldea, Delta) counts as its own Pokemon,
				// every other form (Therian, Delta-Summer vs Delta-Winter, Mega ...) as the same one
				String form = sp.forme() == null ? "" : sp.forme();
				String region = regional(form) && !form.isEmpty() ? form.split("-")[0].toLowerCase(Locale.ROOT) : "";
				String prev = bases.put(Data.toId(sp.base()) + "|" + region, who);
				if (prev != null) out.add(who + " and " + prev + ": the same Pokemon twice (forms count as one)");
			}
			if (bannedAbilities.contains(Data.toId(s.ability))) out.add(who + ": ability " + s.ability + " is banned");
			for (String m : s.moves) {
				String id = Data.toId(m);
				if (bannedMoves.contains(id)) out.add(who + ": " + m + " is banned");
				if (ohkoClause && OHKO.contains(id)) out.add(who + ": " + m + " (OHKO clause)");
				if (evasionClause && EVASION.contains(id)) out.add(who + ": " + m + " (evasion clause)");
			}
			if (zSignatureOnly && !s.item.isEmpty()) {
				Data.Named it = d.itemById.get(Data.toId(s.item));
				if (it != null && it.id().endsWith("iumz") && Z_GENERIC.contains(it.id())) out.add(who + ": " + s.item + " (only signature Z-Moves)");
			}
			if (!tera && !s.teraType.isEmpty()) { /* ignored in battle when Tera is off */ }
			if (deltaOnly && !TeamGen.isSpecialForm(sp)) out.add(who + " is no Delta / special form (" + name + ")");
			if (noLegends && sp.legendary()) out.add(who + " is legendary (" + name + ")");
		}
		if (monotype && !team.isEmpty()) {
			Set<String> shared = null;
			for (TeamSet s : team) {
				Data.Species sp = d.speciesById.get(Data.toId(s.species));
				if (sp == null) continue;
				if (shared == null) shared = new LinkedHashSet<>(sp.types());
				else shared.retainAll(sp.types());
			}
			if (shared != null && shared.isEmpty()) out.add("Monotype: your Pokemon share no type");
		}
		return new ArrayList<>(new LinkedHashSet<>(out));
	}

	/** Why a Pokemon may not be used under these rules ("banned", "no Delta form", "legendary"), or null. */
	public String speciesProblem(Data.Species sp, Data d) {
		if (sp == null) return null;
		if (tierBans && d.tiers.banned(sp)) return "banned";
		if (deltaOnly && !TeamGen.isSpecialForm(sp)) return "no Delta form";
		if (noLegends && sp.legendary()) return "legendary";
		return null;
	}

	/** Why a move may not be used ("banned", "OHKO", "evasion"), or null. */
	public String moveProblem(String id) {
		if (bannedMoves.contains(id)) return "banned";
		if (ohkoClause && OHKO.contains(id)) return "OHKO";
		if (evasionClause && EVASION.contains(id)) return "evasion";
		return null;
	}

	public String abilityProblem(String id) { return bannedAbilities.contains(id) ? "banned" : null; }

	/** Why an item may not be used (Mega Stones with Mega off, generic Z-Crystals), or null. */
	public String itemProblem(Data.Named it) {
		if (it == null) return null;
		if (!mega && it.mega() != null) return "Mega off";
		if (zSignatureOnly && it.id().endsWith("iumz") && Z_GENERIC.contains(it.id())) return "Z not allowed";
		return null;
	}

	/** What in one set breaks these rules (banned move / ability, OHKO, evasion), as short names; empty = fine. */
	public List<String> brokenBy(TeamSet s, Data d) {
		List<String> out = new ArrayList<>();
		if (bannedAbilities.contains(Data.toId(s.ability))) out.add(s.ability);
		for (String m : s.moves) {
			String id = Data.toId(m);
			if (bannedMoves.contains(id) || ohkoClause && OHKO.contains(id) || evasionClause && EVASION.contains(id)) out.add(m);
		}
		return out;
	}

	private static boolean regional(String forme) {
		String f = forme == null ? "" : forme.toLowerCase(Locale.ROOT);
		return f.isEmpty() || f.startsWith("alola") || f.startsWith("galar") || f.startsWith("hisui") || f.startsWith("paldea")
			|| f.startsWith("delta");
	}

	private static final Set<String> Z_GENERIC = ids("Buginium Z", "Darkinium Z", "Dragonium Z", "Electrium Z", "Fairium Z",
		"Fightinium Z", "Firium Z", "Flyinium Z", "Ghostium Z", "Grassium Z", "Groundium Z", "Icium Z", "Normalium Z",
		"Poisonium Z", "Psychium Z", "Rockium Z", "Steelium Z", "Waterium Z");
}
