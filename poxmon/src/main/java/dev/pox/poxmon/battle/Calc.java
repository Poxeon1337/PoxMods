package dev.pox.poxmon.battle;

import dev.pox.poxmon.cobble.Dex;

/** Battle numbers: stats, damage (main-series formula) and Cobblemon's catch formula. Pure maths, no game state. */
public final class Calc {
	private Calc() {}

	/** Stat value. stat 0 = HP. natureMult 0.9 / 1.0 / 1.1. */
	public static int stat(int stat, int base, int iv, int ev, int level, double natureMult) {
		int core = (2 * base + iv + ev / 4) * level / 100;
		if (stat == 0) return base == 1 ? 1 : core + level + 10;
		return (int) Math.floor((core + 5) * natureMult);
	}

	public static double stage(int s) {
		s = Math.max(-6, Math.min(6, s));
		return s >= 0 ? (2 + s) / 2.0 : 2.0 / (2 - s);
	}

	/** Lowest / highest value an unknown Pokemon can have: IV 0-31, EV 0 (wild) or 0-252, nature -10 % .. +10 %. */
	public static int[] statRange(int stat, int base, int level, boolean wild) {
		int lo = stat(stat, base, 0, 0, level, stat == 0 ? 1 : 0.9);
		int hi = stat(stat, base, 31, wild ? 0 : 252, level, stat == 0 ? 1 : 1.1);
		return new int[] {lo, hi};
	}

	/** Damage of one hit before the random roll (x 0.85 .. 1 is applied by the caller). */
	public static double damage(int level, double power, double atk, double def, double modifier) {
		double base = Math.floor(Math.floor(Math.floor(2 * level / 5.0 + 2) * power * atk / def) / 50) + 2;
		return base * modifier;
	}

	/** Damage range {min, max} in HP. */
	public static int[] damageRange(int level, double power, double atk, double defLo, double defHi, double modifier) {
		int max = (int) Math.floor(damage(level, power, atk, defLo, modifier));
		int min = (int) Math.floor(damage(level, power, atk, defHi, modifier) * 0.85);
		return new int[] {Math.max(min, power > 0 ? 1 : 0), Math.max(max, power > 0 ? 1 : 0)};
	}

	/** STAB x type x burn. */
	public static double modifier(String moveType, Iterable<String> attackerTypes, String[] defenderTypes, boolean physical, boolean burned) {
		double m = Dex.effectiveness(moveType, defenderTypes);
		for (String t : attackerTypes) if (Dex.typeIndex(t) == Dex.typeIndex(moveType)) {
			m *= 1.5;
			break;
		}
		if (physical && burned) m *= 0.5;
		return m;
	}

	/**
	 * Hits of a multi-hit move (owner 2026-12-17: Water Shuriken ...): {min, max, average x 10, power step}. Null for
	 * a one-hit move. 2-5 hits: 35 / 35 / 15 / 15 % = 3.1 on average; Skill Link always the most, Loaded Dice 4-5 (and
	 * Population Bomb 4-10). Triple Kick / Triple Axel: 3 hits with 1x, 2x, 3x power (step = 1).
	 */
	public static int[] hits(String moveId, String abilityId, String item) {
		String id = moveId == null ? "" : moveId.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
		boolean skill = abilityId != null && abilityId.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "").equals("skilllink");
		boolean dice = item != null && item.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "").endsWith("loadeddice");
		switch (id) {
			case "armthrust", "barrage", "bonerush", "bulletseed", "cometpunch", "doubleslap", "furyattack", "furyswipes", "iciclespear",
				"pinmissile", "rockblast", "scaleshot", "spikecannon", "tailslap", "watershuriken" -> {
				if (skill) return new int[] {5, 5, 50, 0};
				if (dice) return new int[] {4, 5, 45, 0};
				return new int[] {2, 5, 31, 0};
			}
			case "bonemerang", "doublehit", "doubleironbash", "doublekick", "dragondarts", "dualchop", "dualwingbeat", "geargrind",
				"tachyoncutter", "twinbeam", "twineedle" -> {
				return new int[] {2, 2, 20, 0};
			}
			case "surgingstrikes", "tripledive" -> {
				return new int[] {3, 3, 30, 0};
			}
			case "triplekick", "tripleaxel" -> {
				return new int[] {3, 3, 30, 1};
			}
			case "populationbomb" -> {
				if (skill) return new int[] {10, 10, 100, 0};
				if (dice) return new int[] {4, 10, 70, 0};
				return new int[] {1, 10, 59, 0}; // each hit checks 90 % accuracy: about 5.9 on average
			}
			default -> {
				return null;
			}
		}
	}

	/** "OHKO", "2HKO" ... for a damage range in % against the target's remaining HP in %. */
	public static String ko(double minPct, double maxPct, double hpPct) {
		if (maxPct <= 0) return "-";
		if (minPct >= hpPct) return "OHKO";
		if (maxPct >= hpPct) return "OHKO possible";
		int n = (int) Math.ceil(hpPct / Math.max(0.01, maxPct));
		int m = (int) Math.ceil(hpPct / Math.max(0.01, minPct));
		return n == m ? n + "HKO" : n + "-" + m + "HKO";
	}

	/**
	 * Cobblemon's catch chance (CobblemonCaptureCalculator): ((3 max - 2 hp) x catch rate x ball x status x low level
	 * bonus) / (3 max), lowered when the target is above the thrower's level; four shake checks must pass.
	 */
	public static double catchChance(double hpFraction, int catchRate, double ball, double status, int level, int throwerLevel) {
		if (ball >= 255) return 1;
		double lowLevel = level < 13 ? Math.max((36 - 2 * level) / 10.0, 1) : 1;
		double rate = (3 - 2 * Math.max(0.01, Math.min(1, hpFraction))) * catchRate * ball * status * lowLevel / 3.0;
		if (throwerLevel > 0 && throwerLevel < level) rate *= Math.max(0.1, Math.min(1, 1 - (level - throwerLevel) / 50.0));
		if (rate >= 255) return 1;
		if (rate <= 0) return 0;
		double shake = 65536 / Math.pow(255 / rate, 0.1875);
		return Math.min(1, Math.pow(shake / 65536, 4));
	}

	/** Status bonus: sleep / freeze 2.5, paralysis / burn / poison 1.5. */
	public static double statusBonus(String status) {
		if (status == null) return 1;
		String s = status.toLowerCase(java.util.Locale.ROOT);
		if (s.contains("sleep") || s.contains("frozen") || s.contains("freeze")) return 2.5;
		if (s.contains("paraly") || s.contains("burn") || s.contains("poison")) return 1.5;
		return 1;
	}
}
