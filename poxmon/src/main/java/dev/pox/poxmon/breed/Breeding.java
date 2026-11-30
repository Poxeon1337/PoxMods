package dev.pox.poxmon.breed;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.cobble.Dex;
import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.SpeciesData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Breeding with the usual main-series rules (owner: the server's daycare uses them): two parents of opposite gender
 * sharing an egg group, or anything that can breed together with Ditto. The egg is the first species of the
 * mother's line (the non-Ditto parent when Ditto is involved). Destiny Knot passes 5 IVs (3 without), each from a
 * random parent; Everstone passes the holder's nature; the hidden ability comes from the mother (or the non-Ditto
 * parent) with 60 %. Neutered Pokemon never breed.
 */
public final class Breeding {
	private Breeding() {}

	/** Why two Pokemon cannot breed, or null when they can. */
	public static String whyNot(Mon a, Mon b) {
		if (a == b || (a.uuid != null && a.uuid.equals(b.uuid))) return "same Pokemon";
		if (a.neutered() || b.neutered()) return "neutered";
		SpeciesData.Info ia = a.info(), ib = b.info();
		if (ia == null || ib == null) return "unknown species";
		if (ia.undiscovered() || ib.undiscovered()) return "cannot breed (Undiscovered)";
		boolean da = ia.ditto(), db = ib.ditto();
		if (da && db) return "two Ditto";
		if (da || db) return null;
		if (a.gender == 'N' || b.gender == 'N') return "genderless: only with Ditto";
		if (a.gender != '?' && a.gender == b.gender) return "same gender"; // '?' = gender not readable
		for (String g : ia.eggGroups()) if (ib.eggGroups().contains(g)) return null;
		return "no shared egg group";
	}

	/** The parent whose species the egg gets and who passes the hidden ability / ball. */
	public static Mon mother(Mon a, Mon b) {
		SpeciesData.Info ia = a.info();
		if (ia != null && ia.ditto()) return b;
		SpeciesData.Info ib = b.info();
		if (ib != null && ib.ditto()) return a;
		return a.gender == 'F' || b.gender == 'M' ? a : b;
	}

	/** Species of the egg ("eevee"). */
	public static String eggSpecies(Mon a, Mon b) {
		return SpeciesData.baseOf(mother(a, b).speciesId);
	}

	/** Result of one pair for the target. */
	public static final class Pair {
		public Mon a, b, mother;
		public double chance;           // chance per egg to meet the whole target
		public double ivChance, natureChance, abilityChance;
		public String knotOn = "", everstoneOn = "";
		public final List<String> warnings = new ArrayList<>();
		public int expectedPerfect;     // perfect IVs an egg gets on average among the wanted ones

		public long eggs() {
			return chance <= 0 ? -1 : Math.max(1, Math.round(1 / chance));
		}
	}

	/** True when the Pokemon could take part in breeding the current target (as mother line or partner). */
	public static boolean fitsTarget(Mon m) {
		Config.Target t = Config.get().target;
		if (t.species.isEmpty() || m == null) return false;
		if (Config.get().leaveOutNeutered && m.neutered()) return false;
		String line = SpeciesData.baseOf(t.species);
		if (SpeciesData.baseOf(m.speciesId).equals(line)) return true;
		SpeciesData.Info mi = m.info(), ti = SpeciesData.get(t.species);
		if (mi == null || ti == null || mi.undiscovered()) return false;
		if (mi.ditto()) return true;
		for (String g : mi.eggGroups()) if (ti.eggGroups().contains(g)) return true;
		return false;
	}

	/** Scores a pair against the target; null if they cannot breed or the egg is the wrong species. */
	public static Pair score(Mon a, Mon b, Config.Target t) {
		if (whyNot(a, b) != null) return null;
		Pair p = new Pair();
		p.a = a;
		p.b = b;
		p.mother = mother(a, b);
		Mon everstone = null;
		if (!t.species.isEmpty() && !eggSpecies(a, b).equals(SpeciesData.baseOf(t.species))) return null;

		// nature: Everstone on a parent with the target nature
		if (t.nature.isEmpty()) {
			p.natureChance = 1;
		} else if (a.effectiveNature().equalsIgnoreCase(t.nature) || b.effectiveNature().equalsIgnoreCase(t.nature)) {
			p.natureChance = 1;
			everstone = a.effectiveNature().equalsIgnoreCase(t.nature) ? a : b;
			p.everstoneOn = shortName(everstone);
		} else {
			p.natureChance = 1 / 25.0;
			p.warnings.add("Nature only by luck (1 in 25): no parent is " + t.nature);
		}

		// hidden ability
		if (!t.hiddenAbility) {
			p.abilityChance = 1;
		} else if (p.mother.hiddenAbility) {
			p.abilityChance = 0.6;
		} else {
			p.abilityChance = 0;
			p.warnings.add("Hidden ability not possible: " + p.mother.name + " does not have it");
		}

		// IVs: Destiny Knot on the parent without the Everstone
		Mon knot = everstone == a ? b : a;
		p.knotOn = shortName(knot);
		p.ivChance = ivChance(a.ivs, b.ivs, t.perfect, 5);
		double exp = 0;
		for (int i = 0; i < 6; i++) if (t.perfect[i]) exp += (5 / 6.0) * ((a.ivs[i] == 31 ? 0.5 : 0) + (b.ivs[i] == 31 ? 0.5 : 0)) + (1 / 6.0) / 32;
		p.expectedPerfect = (int) Math.round(exp);
		p.chance = p.natureChance * p.abilityChance * p.ivChance;
		return p;
	}

	/**
	 * Chance that an egg has 31 in every wanted stat. inherited: 5 with Destiny Knot, else 3. Each inherited stat
	 * comes from a random parent; the stats that are not inherited are random (1 in 32 for 31).
	 */
	public static double ivChance(int[] a, int[] b, boolean[] want, int inherited) {
		double total = 0;
		int combos = 0;
		for (int mask = 0; mask < 64; mask++) {
			if (Integer.bitCount(mask) != inherited) continue;
			combos++;
			double p = 1;
			for (int i = 0; i < 6; i++) {
				if (!want[i]) continue;
				if ((mask & (1 << i)) != 0) p *= ((a[i] == 31 ? 1 : 0) + (b[i] == 31 ? 1 : 0)) / 2.0;
				else p /= 32.0;
			}
			total += p;
		}
		return combos == 0 ? 0 : total / combos;
	}

	/** All pairs from the given Pokemon, best first (at most {@code limit}). */
	public static List<Pair> best(List<Mon> mons, Config.Target t, int limit) {
		List<Mon> pool = new ArrayList<>();
		for (Mon m : mons) if (!(Config.get().leaveOutNeutered && m.neutered()) && m.info() != null) pool.add(m);
		String line = t.species.isEmpty() ? "" : SpeciesData.baseOf(t.species);
		boolean[] inLine = new boolean[pool.size()];
		for (int i = 0; i < pool.size(); i++) inLine[i] = line.isEmpty() || SpeciesData.baseOf(pool.get(i).speciesId).equals(line);
		List<Pair> out = new ArrayList<>();
		for (int i = 0; i < pool.size(); i++) {
			Mon a = pool.get(i);
			for (int j = i + 1; j < pool.size(); j++) {
				if (!inLine[i] && !inLine[j]) continue;
				Pair p = score(a, pool.get(j), t);
				if (p != null) out.add(p);
			}
		}
		out.sort(Comparator.<Pair>comparingDouble(p -> -p.chance).thenComparingInt(p -> -(p.a.perfectCount() + p.b.perfectCount())));
		return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
	}

	/** "Eevee F (Box 2 / 5)" in short: name, gender, place. */
	static String shortName(Mon m) {
		return m.name + m.genderMark() + (m.box < 0 ? "" : " " + (m.box + 1) + "/" + (m.slot + 1));
	}

	public static String chanceText(double c) {
		if (c <= 0) return "not possible";
		long n = Math.max(1, Math.round(1 / c));
		return n == 1 ? "every egg" : "1 in " + n + " eggs";
	}

	public static String parentLine(Mon m) {
		return m.effectiveNature() + " - " + m.perfectCount() + "x31 - " + m.ability + (m.hiddenAbility ? " (H)" : "");
	}

	static String statsWanted(boolean[] want) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < 6; i++) if (want[i]) sb.append(sb.length() == 0 ? "" : "/").append(Dex.STATS[i]);
		return sb.length() == 0 ? "any IVs" : sb + " 31";
	}
}
