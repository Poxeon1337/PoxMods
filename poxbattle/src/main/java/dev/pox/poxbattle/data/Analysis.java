package dev.pox.poxbattle.data;

import com.google.gson.Gson;
import dev.pox.poxbattle.engine.Engine;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Team analysis for the team builder: type matchups, speed order, roles and the threats among the most used ranked
 * Pokemon (duel numbers from the engine's own damage formula, PB.analyze).
 */
public final class Analysis {
	private Analysis() {}

	/** Result of PB.analyze. */
	public static final class Result {
		public List<String> types = List.of();
		public List<Mon> mine = List.of();
		public List<Threat> threats = List.of();
	}
	public static final class Mon { public String species, ability; public int speed; public boolean scarf; public List<String> types; public List<Double> vs; }
	public static final class Threat { public String species, item; public int speed; public List<String> types; public List<Duel> vs; public double usage; public int beats; }
	public static final class Duel { public Hit them, me; public int faster; }
	public static final class Hit { public String move = ""; public double min, max; }

	/** Hits one side needs to knock the other out from full HP (99 = no damaging move). */
	public static int hits(Hit h) {
		double avg = h == null ? 0 : (h.min + h.max) / 2;
		return avg <= 0 ? 99 : (int) Math.ceil(100 / avg);
	}

	/** True if this Pokemon of yours wins the one-on-one: it needs fewer hits, or as many and moves first. */
	public static boolean checks(Duel d) {
		int mine = hits(d.me), theirs = hits(d.them);
		return mine < theirs || (mine == theirs && d.faster > 0);
	}

	/** The n most used ranked Pokemon (allowed by the rules) with their most common set; null while not all are loaded. */
	public static List<TeamSet> topSets(int n, Rules rules, Data d, boolean partial) {
		List<TeamSet> out = new ArrayList<>();
		boolean missing = false;
		for (Ranked.Share s : d.ranked.index) {
			if (out.size() >= n) break;
			Data.Species sp = d.speciesById.get(Data.toId(s.name()));
			if (sp == null || (rules.tierBans && d.tiers.banned(sp))) continue;
			if (d.ranked.of(s.name()) == null) { missing = true; continue; }
			TeamSet t = TeamGen.set(s.name(), 0, rules, d);
			if (t != null && !t.moves.isEmpty()) out.add(t);
		}
		return missing && !partial ? null : out;
	}

	public static CompletableFuture<Result> run(List<TeamSet> team, List<TeamSet> threats, Rules rules) {
		List<TeamSet> mine = team.stream().filter(t -> !t.species.isEmpty()).toList();
		String threatText = threats.isEmpty() ? "" : TeamSet.forEngine(threats);
		return Engine.get().call("analyze", rules.name, TeamSet.forEngine(mine), threatText).thenApply(json -> {
			Result r = new Gson().fromJson(json, Result.class);
			Data d = Data.get();
			for (Threat t : r.threats) {
				t.usage = d.ranked.usageOf(t.species);
				for (Duel du : t.vs) if (!checks(du)) t.beats++;
			}
			r.threats = new ArrayList<>(r.threats);
			r.threats.sort(Comparator.comparingInt((Threat t) -> -t.beats).thenComparingDouble(t -> -t.usage));
			return r;
		});
	}

	// --- roles ---------------------------------------------------------------------------------------------------

	public record Role(String name, String hint, Set<String> moves) {}

	public static final List<Role> ROLES = List.of(
		new Role("Hazards", "Stealth Rock, Spikes, Toxic Spikes, Sticky Web ...",
			Set.of("stealthrock", "spikes", "toxicspikes", "stickyweb", "stoneaxe", "ceaselessedge")),
		new Role("Hazard removal", "Rapid Spin, Defog, Court Change, Tidy Up, Mortal Spin",
			Set.of("rapidspin", "defog", "courtchange", "tidyup", "mortalspin")),
		new Role("Pivot", "U-turn, Volt Switch, Flip Turn, Parting Shot, Teleport ...",
			Set.of("uturn", "voltswitch", "flipturn", "partingshot", "teleport", "chillyreception", "shedtail", "batonpass")),
		new Role("Priority", "Damaging moves that go first (Sucker Punch, Aqua Jet, Extreme Speed ...)", Set.of()),
		new Role("Recovery", "Recover, Roost, Slack Off, Wish, Strength Sap ...",
			Set.of("recover", "roost", "slackoff", "softboiled", "moonlight", "morningsun", "synthesis", "shoreup", "wish",
				"strengthsap", "milkdrink", "healorder", "junglehealing", "lifedew", "rest", "painsplit", "lunarblessing")),
		new Role("Setup", "Swords Dance, Nasty Plot, Dragon Dance, Calm Mind ...",
			Set.of("swordsdance", "nastyplot", "dragondance", "calmmind", "quiverdance", "bulkup", "shellsmash", "coil", "shiftgear",
				"victorydance", "bellydrum", "agility", "rockpolish", "curse", "geomancy", "tailglow", "workup", "growth",
				"filletaway", "clangoroussoul", "noretreat", "irondefense", "cosmicpower", "takeheart")),
		new Role("Status", "Will-O-Wisp, Toxic, Thunder Wave, Spore, Yawn ...",
			Set.of("willowisp", "toxic", "thunderwave", "spore", "sleeppowder", "glare", "nuzzle", "yawn", "hypnosis", "stunspore", "toxicthread", "darkvoid", "lovelykiss")),
		new Role("Disruption", "Taunt, Encore, Knock Off, Trick, Haze, Roar, Whirlwind, Dragon Tail",
			Set.of("taunt", "encore", "knockoff", "trick", "switcheroo", "haze", "clearsmog", "roar", "whirlwind", "dragontail", "circlethrow")));

	/** Pokemon of the team that fill a role (with the move that does it). */
	public static List<String> filling(Role role, List<TeamSet> team, Data d) {
		List<String> out = new ArrayList<>();
		for (TeamSet t : team) {
			if (t.species.isEmpty()) continue;
			for (String mv : t.moves) {
				String id = Data.toId(mv);
				Data.Move m = d.moveById.get(id);
				boolean fits = role.name().equals("Priority") ? m != null && m.pri() > 0 && !m.cat().equals("Status") : role.moves().contains(id);
				if (fits) { out.add(t.species + " (" + (m == null ? mv : m.name()) + ")"); break; }
			}
		}
		return out;
	}

	// --- speed benchmarks ----------------------------------------------------------------------------------------

	public record Bench(String species, int speed, boolean scarf, double usage) {}

	/** Speed of the most used ranked Pokemon with their most common set (and with Choice Scarf when they hold it). */
	public static List<Bench> speedBenchmarks(int n, Rules rules, Data d) {
		int lv = rules.level > 0 ? rules.level : 100;
		List<Bench> out = new ArrayList<>();
		List<TeamSet> sets = topSets(n, rules, d, true);
		if (sets != null) for (TeamSet t : sets) {
			Data.Species sp = d.speciesById.get(Data.toId(t.species));
			int spe = t.stats(sp, lv)[5];
			boolean scarf = Data.toId(t.item).equals("choicescarf");
			out.add(new Bench(t.species, scarf ? spe * 3 / 2 : spe, scarf, d.ranked.usageOf(t.species)));
		}
		out.sort(Comparator.comparingInt(Bench::speed).reversed());
		return out;
	}

	/** Fewest Speed EVs (steps of 4) for a set to be faster than target, or -1 if 252 is not enough. */
	public static int evsToOutspeed(TeamSet s, Data.Species sp, int lv, int target, boolean scarf) {
		int keep = s.evs[5];
		try {
			for (int ev = 0; ev <= 252; ev += 4) {
				s.evs[5] = ev;
				int spe = s.stats(sp, lv)[5];
				if (scarf) spe = spe * 3 / 2;
				if (spe > target) return ev;
			}
			return -1;
		} finally {
			s.evs[5] = keep;
		}
	}
}
