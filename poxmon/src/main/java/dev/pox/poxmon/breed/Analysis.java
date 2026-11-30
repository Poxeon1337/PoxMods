package dev.pox.poxmon.breed;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.cobble.Dex;
import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.SpeciesData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Box analysis (owner 2026-11-29): every evolution line in party + PC that can be bred (no legendary, mythical, ultra
 * beast, paradox, Undiscovered, Ditto), what a finished one needs (from the Delta ranked set through PoxBattle when
 * installed: nature, which IVs must be 31, hidden ability; else six 31s), and how far the boxes are: "done" when one
 * Pokemon of the line already has all of it, else the best pair and its chance per egg, else what is missing.
 */
public final class Analysis {
	private Analysis() {}

	/** In list order: what can be bred now first, finished lines last. */
	public enum State { PAIR, STEPS, LOADING, DONE }

	public static final class Line {
		public String base;           // first species of the line ("gible")
		public String ranked = "";    // member the goal comes from ("garchomp"), "" without ranked data
		public String title = "";
		public Config.Target goal = new Config.Target();
		public String nature = "", ability = "", spread = "", note = "";
		public double usage;
		public boolean fromRanked, loading;
		public final List<Mon> owned = new ArrayList<>();
		public State state = State.STEPS;
		public Mon done;              // the finished Pokemon
		public Breeding.Pair pair;    // best pair when not done
		public Mon closest;           // most finished Pokemon of the line
		public String missing = "";
	}

	/** Lines of all given Pokemon; ranked sets are read from PoxBattle when it is installed (may still be loading). */
	public static List<Line> run(List<Mon> mons) {
		boolean ranked = RankedSets.installed() && RankedSets.start() && RankedSets.available();
		Map<String, Line> lines = new LinkedHashMap<>();
		for (Mon m : mons) {
			SpeciesData.Info info = m.info();
			if (info == null) continue;
			String base = SpeciesData.baseOf(m.speciesId);
			Line l = lines.get(base);
			if (l == null) {
				if (!breedable(base)) continue;
				l = new Line();
				l.base = base;
				lines.put(base, l);
			}
			l.owned.add(m);
		}
		List<Line> out = new ArrayList<>();
		for (Line l : lines.values()) {
			goal(l, ranked);
			judge(l, mons);
			out.add(l);
		}
		out.sort(Comparator.<Line>comparingInt(l -> l.state.ordinal()).thenComparingDouble(l -> l.pair == null ? 0 : -l.pair.chance)
			.thenComparingDouble(l -> -l.usage).thenComparing(l -> l.title));
		return out;
	}

	/** Breedable: no member is legendary / mythical / ultra beast / paradox, and some member is not Undiscovered. */
	static boolean breedable(String base) {
		List<SpeciesData.Info> members = SpeciesData.line(base);
		if (members.isEmpty()) return false;
		boolean any = false;
		for (SpeciesData.Info i : members) {
			if (i.special() || i.ditto()) return false;
			if (!i.undiscovered()) any = true;
		}
		return any;
	}

	private static void goal(Line l, boolean ranked) {
		List<SpeciesData.Info> members = SpeciesData.line(l.base);
		SpeciesData.Info best = null;
		double bestUse = 0;
		if (ranked) for (SpeciesData.Info i : members) {
			double u = RankedSets.usage(i.name());
			if (u > bestUse) {
				bestUse = u;
				best = i;
			}
		}
		SpeciesData.Info first = SpeciesData.get(l.base);
		String lineName = first == null ? l.base : first.name();
		Config.Target t = l.goal;
		t.species = "cobblemon:" + l.base;
		t.perfect = new boolean[] {true, true, true, true, true, true};
		t.nature = "";
		t.hiddenAbility = false;
		if (best == null) {
			l.title = lineName + " line";
			l.note = ranked ? "not used in ranked: six 31s, any nature" : "six 31s, any nature";
			return;
		}
		l.ranked = best.id();
		l.usage = bestUse;
		l.title = best.name() + (best.id().equals(l.base) ? "" : " (" + lineName + ")");
		Map<String, Object> set = RankedSets.set(best.name());
		if (set == null) {
			l.loading = true;
			l.state = State.LOADING;
			l.note = "reading the ranked set...";
			return;
		}
		l.fromRanked = true;
		String nature = set.get("nature") instanceof String s ? s : "";
		int[] evs = set.get("evs") instanceof int[] e ? e : new int[6];
		l.nature = nature;
		t.nature = nature.isEmpty() ? "" : Dex.natureLabel(nature);
		int[] nat = Dex.nature(nature);
		// Atk is not needed when the nature lowers it and no Atk EVs are used (special attacker); Spe likewise
		// (slow sets want a low speed): those stats become "any"
		if (nat[1] == 1 && evs[1] == 0) t.perfect[1] = false;
		if (nat[1] == 5 && evs[5] == 0) t.perfect[5] = false;
		String ability = set.get("ability") instanceof String s ? s : "";
		l.ability = ability;
		t.hiddenAbility = !ability.isEmpty() && SpeciesData.isHidden(best, ability);
		StringBuilder sp = new StringBuilder();
		for (int i = 0; i < 6; i++) if (evs[i] > 0) sp.append(sp.length() == 0 ? "" : " / ").append(evs[i]).append(' ').append(Dex.STATS[i]);
		l.spread = sp.toString();
		l.note = "ranked " + String.format(Locale.ROOT, "%.1f", bestUse) + " %";
	}

	private static void judge(Line l, List<Mon> all) {
		if (l.loading) return;
		Config.Target t = l.goal;
		int bestScore = -1;
		for (Mon m : l.owned) {
			int sc = score(m, t);
			if (sc > bestScore) {
				bestScore = sc;
				l.closest = m;
			}
			if (finished(m, t)) {
				l.done = m;
				l.state = State.DONE;
				return;
			}
		}
		List<Breeding.Pair> pairs = Breeding.best(all, t, 1);
		if (!pairs.isEmpty() && pairs.get(0).chance > 0) {
			l.pair = pairs.get(0);
			l.state = State.PAIR;
		} else {
			l.state = State.STEPS;
		}
		l.missing = missing(l.closest, t);
	}

	/** Has everything the goal asks for (nature counts with a mint, it is the one that works in battle). */
	public static boolean finished(Mon m, Config.Target t) {
		if (!t.nature.isEmpty() && !m.effectiveNature().equalsIgnoreCase(t.nature)) return false;
		if (t.hiddenAbility && !m.hiddenAbility) return false;
		for (int i = 0; i < 6; i++) if (t.perfect[i] && m.ivs[i] != 31) return false;
		return true;
	}

	private static int score(Mon m, Config.Target t) {
		int s = 0;
		for (int i = 0; i < 6; i++) if (t.perfect[i] && m.ivs[i] == 31) s += 2;
		if (!t.nature.isEmpty() && m.effectiveNature().equalsIgnoreCase(t.nature)) s += 3;
		if (t.hiddenAbility && m.hiddenAbility) s += 3;
		return s;
	}

	static String missing(Mon m, Config.Target t) {
		if (m == null) return "";
		List<String> l = new ArrayList<>();
		StringBuilder iv = new StringBuilder();
		for (int i = 0; i < 6; i++) if (t.perfect[i] && m.ivs[i] != 31) iv.append(iv.length() == 0 ? "" : "/").append(Dex.STATS[i]);
		if (iv.length() > 0) l.add(iv + " not 31");
		if (!t.nature.isEmpty() && !m.effectiveNature().equalsIgnoreCase(t.nature)) l.add("nature " + t.nature + " (or a mint)");
		if (t.hiddenAbility && !m.hiddenAbility) l.add("hidden ability");
		return String.join(", ", l);
	}

	/** "31/31/31/x/31/31" for the wanted IVs. */
	public static String ivText(boolean[] want) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < 6; i++) b.append(i == 0 ? "" : "/").append(want[i] ? "31" : "x");
		return b.toString();
	}
}
