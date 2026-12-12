package dev.pox.poxbattle.data;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Team building checklist (owner's list, 2026-11-30): what a team needs (hazards and their removal, speed tiers,
 * Knock Off user and absorber, immunities, walls, a wall breaker, a set-up sweeper), what is nice to have, and whether
 * the S rank and the most used Pokemon are answered. Every point names the Pokemon that fill it; the rule behind a
 * point is its tooltip, so that a point judged by numbers (wall, breaker) can be checked by the player.
 */
public final class Checklist {
	private Checklist() {}

	public static final String NEEDS = "Team needs", NICE = "Nice to have", META = "Meta", MORE = "More";

	/** One point: its group, name, whether it is filled, a short note for the right edge and the tooltip. */
	public record Item(String group, String name, boolean ok, String note, String tip) {}

	/** HP x Defense (or Sp. Def) at level 100 with the set's EVs, nature and item, from which a Pokemon counts as a wall. */
	static final int WALL100 = 115000;
	/** Attack or Sp. Atk at level 100 with item and ability, from which a Pokemon counts as a wall breaker. */
	static final int BREAKER100 = 400, CLEANER100 = 300;

	/** A level-100 limit of Attack, Sp. Atk ... at another level (the same Pokemon reaches both). */
	static int statAt(int at100, int lv) { return Math.round((at100 - 5) * lv / 100f) + 5; }

	/** The wall limit at another level: the HP and the Defense of a Pokemon that just reaches it at level 100 (400 x 287.5). */
	static int wallAt(int lv) {
		if (lv == 100) return WALL100;
		double hp = 290 * lv / 100.0 + lv + 10, def = 282.5 * lv / 100.0 + 5;
		return (int) Math.round(hp * def / 1000) * 1000;
	}

	private static final Set<String> HAZARDS = Set.of("stealthrock", "spikes", "toxicspikes", "stickyweb", "stoneaxe", "ceaselessedge");
	private static final Set<String> ROCKS = Set.of("stealthrock", "stoneaxe");
	private static final Set<String> REMOVAL = Set.of("rapidspin", "defog", "courtchange", "tidyup", "mortalspin");
	private static final Set<String> PIVOT = Set.of("uturn", "voltswitch", "flipturn", "partingshot", "teleport", "chillyreception", "shedtail", "batonpass");
	private static final Set<String> SWEEP = Set.of("swordsdance", "nastyplot", "dragondance", "calmmind", "quiverdance", "bulkup", "shellsmash", "coil",
		"shiftgear", "victorydance", "bellydrum", "agility", "rockpolish", "geomancy", "tailglow", "workup", "growth", "filletaway", "clangoroussoul",
		"noretreat", "takeheart", "poweruppunch", "tidyup");
	private static final Set<String> SCREENS = Set.of("brickbreak", "psychicfangs", "ragingbull", "defog", "courtchange");
	private static final Set<String> TERRAIN = Set.of("icespinner", "steelroller", "electricterrain", "grassyterrain", "mistyterrain", "psychicterrain");
	private static final Set<String> TERRAIN_AB = Set.of("electricsurge", "grassysurge", "mistysurge", "psychicsurge", "hadronengine", "seedsower");
	private static final Set<String> WEATHER = Set.of("raindance", "sunnyday", "sandstorm", "snowscape", "hail", "chillyreception");
	private static final Set<String> WEATHER_AB = Set.of("drizzle", "drought", "sandstream", "snowwarning", "cloudnine", "airlock", "orichalcumpulse", "desolateland", "primordialsea", "deltastream", "sandspit");
	private static final Set<String> CONTACT_AB = Set.of("roughskin", "ironbarbs", "static", "flamebody", "poisonpoint", "effectspore");
	private static final Set<String> STATUS_AB = Set.of("naturalcure", "magicguard", "guts", "poisonheal", "quickfeet", "marvelscale", "shedskin", "purifyingsalt",
		"goodasgold", "magicbounce", "comatose", "hydration", "toxicboost", "flareboost");
	private static final Set<String> STATUS_MOVES = Set.of("rest", "refresh", "healbell", "aromatherapy", "psychoshift", "junglehealing", "lunarblessing", "purify");

	/** What the checklist knows of one Pokemon of the team. */
	private static final class Mon {
		TeamSet set; Data.Species sp; Analysis.Mon res; String ability = "", item = "";
		int baseSpe, physBulk, specBulk, power, damaging;
		List<String> moves = new ArrayList<>();
		boolean scarf;
	}

	private static double vs(Mon m, Analysis.Result r, String type) {
		int i = r.types.indexOf(type);
		return i < 0 || m.res == null || m.res.vs == null || i >= m.res.vs.size() ? 1 : m.res.vs.get(i);
	}

	public static List<Item> of(List<TeamSet> team, Analysis.Result r, Data d) { return of(team, r, d, 100); }

	/** level: the level of the rules in use (Ranked: 100); all numbers and limits are for that level. */
	public static List<Item> of(List<TeamSet> team, Analysis.Result r, Data d, int level) {
		final int lv = level > 0 ? level : 100;
		final int WALL = wallAt(lv), BREAKER = statAt(BREAKER100, lv), CLEANER = statAt(CLEANER100, lv);
		List<Mon> mons = new ArrayList<>();
		int n = 0;
		for (TeamSet t : team) {
			if (t.species.isEmpty()) continue;
			Mon m = new Mon();
			m.set = t; m.sp = d.speciesById.get(Data.toId(t.species));
			m.res = n < r.mine.size() ? r.mine.get(n) : null;
			n++;
			if (m.sp == null) continue;
			m.ability = Data.toId(m.res != null && m.res.ability != null && !m.res.ability.isEmpty() ? m.res.ability : t.ability);
			m.item = Data.toId(t.item);
			m.scarf = m.item.equals("choicescarf");
			m.baseSpe = m.sp.stats().getOrDefault("spe", 0);
			int[] st = t.stats(m.sp, lv);
			double def = st[2], spd = st[4], atk = st[1], spa = st[3];
			if (m.item.equals("eviolite")) { def *= 1.5; spd *= 1.5; }
			if (m.item.equals("assaultvest")) spd *= 1.5;
			if (m.item.equals("choiceband")) atk *= 1.5;
			if (m.item.equals("choicespecs")) spa *= 1.5;
			if (m.item.equals("lifeorb")) { atk *= 1.3; spa *= 1.3; }
			if (m.ability.equals("hugepower") || m.ability.equals("purepower")) atk *= 2;
			if (m.ability.equals("gorillatactics")) atk *= 1.5;
			m.physBulk = (int) (st[0] * def); m.specBulk = (int) (st[0] * spd);
			int phys = 0, spec = 0;
			for (String mv : t.moves) {
				String id = Data.toId(mv);
				m.moves.add(id);
				Data.Move move = d.moveById.get(id);
				if (move == null) continue;
				if (move.cat().equals("Physical")) phys++; else if (move.cat().equals("Special")) spec++;
			}
			m.damaging = phys + spec;
			m.power = (int) Math.max(phys > 0 ? atk : 0, spec > 0 ? spa : 0);
			mons.add(m);
		}

		List<Item> out = new ArrayList<>();
		// --- what a team needs ---
		List<String> rocks = who(mons, m -> has(m, ROCKS), d, ROCKS), haz = who(mons, m -> has(m, HAZARDS), d, HAZARDS);
		out.add(new Item(NEEDS, rocks.isEmpty() && !haz.isEmpty() ? "Hazard setter (no Stealth Rock)" : "Hazard setter", !haz.isEmpty(), count(haz),
			tip("Stealth Rock if possible; Spikes, Toxic Spikes, Sticky Web also count.", haz)));
		add(out, NEEDS, "Hazard removal", "Rapid Spin, Defog, Court Change, Tidy Up, Mortal Spin.", who(mons, m -> has(m, REMOVAL), d, REMOVAL));
		add(out, NEEDS, "Speed 130+", "Base Speed of 130 or more, or a Choice Scarf on base 87 or more.",
			names(mons, m -> m.baseSpe >= 130 || (m.scarf && m.baseSpe >= 87), m -> m.baseSpe + (m.scarf ? " Scarf" : "")));
		add(out, NEEDS, "Speed 110+", "Base Speed from 110 to 129.", names(mons, m -> m.baseSpe >= 110 && m.baseSpe < 130, m -> String.valueOf(m.baseSpe)));
		add(out, NEEDS, "Speed 87+", "Base Speed from 87 to 109.", names(mons, m -> m.baseSpe >= 87 && m.baseSpe < 110, m -> String.valueOf(m.baseSpe)));
		add(out, NEEDS, "Knock Off user", "A Pokemon with Knock Off.", names(mons, m -> m.moves.contains("knockoff"), m -> ""));
		add(out, NEEDS, "Knock Off absorber", "Loses nothing to Knock Off: Mega Stone, Z-Crystal, an item bound to its form, no item, or Sticky Hold.",
			names(mons, m -> keepsItem(m, d), m -> m.item.isEmpty() ? "no item" : m.ability.equals("stickyhold") ? "Sticky Hold" : m.set.item));
		add(out, NEEDS, "Electric immunity", "Ground type, Volt Absorb, Lightning Rod, Motor Drive ...", names(mons, m -> vs(m, r, "Electric") == 0, m -> ""));
		add(out, NEEDS, "Ground immunity", "Flying type, Levitate, Air Balloon, Earth Eater ...", names(mons, m -> vs(m, r, "Ground") == 0, m -> ""));
		add(out, NEEDS, "Physical wall", "HP x Defense at level " + lv + " of " + String.format(Locale.ROOT, "%,d", WALL) + " or more with this set (Eviolite counts).",
			names(mons, m -> m.physBulk >= WALL, m -> k(m.physBulk)));
		add(out, NEEDS, "Special wall", "HP x Sp. Def at level " + lv + " of " + String.format(Locale.ROOT, "%,d", WALL) + " or more with this set (Assault Vest, Eviolite count).",
			names(mons, m -> m.specBulk >= WALL, m -> k(m.specBulk)));
		add(out, NEEDS, "Wall breaker", "Attack or Sp. Atk at level " + lv + " of " + BREAKER + " or more with item and ability (Choice Band / Specs, Life Orb, Huge Power).",
			names(mons, m -> m.power >= BREAKER, m -> String.valueOf(m.power)));
		add(out, NEEDS, "Set-up sweeper", "A boosting move (Swords Dance, Dragon Dance, Nasty Plot, Calm Mind ...) and at least two attacks.",
			who(mons, m -> has(m, SWEEP) && m.damaging >= 2, d, SWEEP));

		// --- nice to have ---
		for (String[] t : new String[][]{{"Ghost", "resist / immunity"}, {"Dragon", "resist / immunity"}, {"Fairy", "resist"}, {"Fire", "resist"}, {"Flying", "resist"}})
			add(out, NICE, t[0] + " " + t[1], "A Pokemon that takes less than normal damage from " + t[0] + " moves.",
				names(mons, m -> vs(m, r, t[0]) < 1, m -> vs(m, r, t[0]) == 0 ? "immune" : ""));
		add(out, NICE, "Poison type", "Absorbs Toxic Spikes and cannot be poisoned.", names(mons, m -> types(m).contains("Poison"), m -> ""));
		add(out, NICE, "Ghost type", "Blocks Rapid Spin and is immune to Normal and Fighting.", names(mons, m -> types(m).contains("Ghost"), m -> ""));
		add(out, NICE, "U-turn / Flip Turn punish", "Rocky Helmet, Rough Skin, Iron Barbs, Static, Flame Body, or a Water immunity.",
			names(mons, m -> m.item.equals("rockyhelmet") || CONTACT_AB.contains(m.ability) || vs(m, r, "Water") == 0,
				m -> m.item.equals("rockyhelmet") ? "Rocky Helmet" : vs(m, r, "Water") == 0 ? "Water immune" : ability(m, d)));
		add(out, NICE, "Bulky pivot", "A pivot move (U-turn, Volt Switch, Flip Turn, Parting Shot, Teleport ...) on a wall, or on a Pokemon with Regenerator.",
			who(mons, m -> has(m, PIVOT) && (m.physBulk >= WALL || m.specBulk >= WALL || m.ability.equals("regenerator")), d, PIVOT));
		add(out, NICE, "Other hazards", "Spikes, Toxic Spikes or Sticky Web besides Stealth Rock.", who(mons, m -> has(m, Set.of("spikes", "toxicspikes", "stickyweb", "ceaselessedge")), d, Set.of("spikes", "toxicspikes", "stickyweb", "ceaselessedge")));
		add(out, NICE, "Anti-screens tech", "Brick Break, Psychic Fangs, Raging Bull, Defog, Court Change, or Infiltrator.",
			names(mons, m -> has(m, SCREENS) || m.ability.equals("infiltrator"), m -> has(m, SCREENS) ? move(m, SCREENS, d) : "Infiltrator"));
		add(out, NICE, "Anti-terrain tech", "Ice Spinner, Steel Roller, or a terrain of your own.",
			names(mons, m -> has(m, TERRAIN) || TERRAIN_AB.contains(m.ability), m -> has(m, TERRAIN) ? move(m, TERRAIN, d) : ability(m, d)));
		add(out, NICE, "Anti-weather tech", "A weather of your own, Cloud Nine or Air Lock.",
			names(mons, m -> has(m, WEATHER) || WEATHER_AB.contains(m.ability), m -> has(m, WEATHER) ? move(m, WEATHER, d) : ability(m, d)));
		add(out, NICE, "Late game cleaner", "Fast and strong: base Speed 110 or more (or a Choice Scarf on 80 or more), Attack or Sp. Atk of " + CLEANER + " or more, three attacks.",
			names(mons, m -> (m.baseSpe >= 110 || (m.scarf && m.baseSpe >= 80)) && m.power >= CLEANER && m.damaging >= 3, m -> m.baseSpe + (m.scarf ? " Scarf" : "")));
		add(out, NICE, "Strong priority", "An attack that goes first with 70 power or more, or with the user's own type, or with Technician.",
			names(mons, m -> priority(m, d) != null, m -> priority(m, d)));
		add(out, NICE, "Status absorber", "Natural Cure, Magic Guard, Guts, Poison Heal, Purifying Salt ..., a Flame / Toxic Orb, Lum Berry, Rest or Heal Bell.",
			names(mons, m -> STATUS_AB.contains(m.ability) || Set.of("flameorb", "toxicorb", "lumberry").contains(m.item) || has(m, STATUS_MOVES),
				m -> STATUS_AB.contains(m.ability) ? ability(m, d) : has(m, STATUS_MOVES) ? move(m, STATUS_MOVES, d) : m.set.item));

		// --- the meta: are the S rank and the most used Pokemon answered? ---
		if (!r.threats.isEmpty()) {
			List<Analysis.Threat> s = r.threats.stream().filter(t -> "S".equals(d.tiers.tier(t.species))).toList();
			if (!s.isEmpty()) out.add(meta("S rank answered", "Every S rank Pokemon loses the one-on-one against at least one of yours (its most common set, full HP, no boosts).", s));
			List<Analysis.Threat> used = r.threats.stream().filter(t -> t.usage > 0).sorted(Comparator.comparingDouble((Analysis.Threat t) -> -t.usage)).limit(10).toList();
			if (!used.isEmpty()) out.add(meta("Most used answered", "Each of the 10 most used ranked Pokemon loses the one-on-one against at least one of yours.", used));
		}

		// --- more roles ---
		for (Analysis.Role role : Analysis.ROLES) {
			if (Set.of("Hazards", "Hazard removal", "Setup", "Priority").contains(role.name())) continue;
			List<String> who = Analysis.filling(role, team, d);
			out.add(new Item(MORE, role.name(), !who.isEmpty(), count(who), tip(role.hint(), who)));
		}
		return out;
	}

	private static Item meta(String name, String rule, List<Analysis.Threat> list) {
		List<String> open = new ArrayList<>();
		for (Analysis.Threat t : list) if (t.beats >= t.vs.size()) open.add(t.species);
		String tip = rule + "\n\n" + (open.isEmpty() ? "All " + list.size() + " answered" : "No answer for:\n" + String.join("\n", open));
		return new Item(META, name, open.isEmpty(), (list.size() - open.size()) + "/" + list.size(), tip);
	}

	private static void add(List<Item> out, String group, String name, String rule, List<String> who) {
		out.add(new Item(group, name, !who.isEmpty(), count(who), tip(rule, who)));
	}

	private static String count(List<String> who) { return who.size() > 1 ? "x" + who.size() : ""; }
	private static String tip(String rule, List<String> who) { return rule + "\n\n" + (who.isEmpty() ? "Nobody on the team" : String.join("\n", who)); }
	private static String k(int bulk) { return bulk / 1000 + "k"; }
	private static boolean has(Mon m, Set<String> moves) { for (String id : m.moves) if (moves.contains(id)) return true; return false; }
	private static List<String> types(Mon m) { return m.res != null && m.res.types != null ? m.res.types : m.sp.types(); }

	private static String move(Mon m, Set<String> moves, Data d) {
		for (String id : m.moves) if (moves.contains(id)) { Data.Move mv = d.moveById.get(id); return mv == null ? id : mv.name(); }
		return "";
	}

	private static String ability(Mon m, Data d) { Data.Named a = d.abilityById.get(m.ability); return a == null ? m.ability : a.name(); }

	/** "Species (move)" of everyone that fits. */
	private static List<String> who(List<Mon> mons, Predicate<Mon> fits, Data d, Set<String> moves) {
		return names(mons, fits, m -> move(m, moves, d));
	}

	private static List<String> names(List<Mon> mons, Predicate<Mon> fits, java.util.function.Function<Mon, String> note) {
		List<String> out = new ArrayList<>();
		for (Mon m : mons) if (fits.test(m)) { String s = note.apply(m); out.add(m.sp.name() + (s == null || s.isEmpty() ? "" : " (" + s + ")")); }
		return out;
	}

	private static boolean keepsItem(Mon m, Data d) {
		if (m.item.isEmpty() || m.ability.equals("stickyhold")) return true;
		Data.Named it = d.itemById.get(m.item);
		if (it == null) return false;
		return (it.mega() != null && !it.mega().isEmpty()) || (it.zMove() != null && !it.zMove().isEmpty()) || !it.userList().isEmpty();
	}

	/** The strong priority attack of a Pokemon, or null. */
	private static String priority(Mon m, Data d) {
		for (String id : m.moves) {
			Data.Move mv = d.moveById.get(id);
			if (mv == null || mv.pri() <= 0 || mv.cat().equals("Status")) continue;
			if (mv.basePower() >= 70 || types(m).contains(mv.type()) || m.ability.equals("technician")) return mv.name();
		}
		return null;
	}
}
