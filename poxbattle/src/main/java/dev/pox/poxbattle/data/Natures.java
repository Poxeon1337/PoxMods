package dev.pox.poxbattle.data;

import java.util.*;

/** The 25 natures: which stat goes up (+10 %) and which down (-10 %). Index as in TeamSet.STATS (1..5). */
public final class Natures {
	public static final List<String> NAMES = List.of(
		"Hardy", "Lonely", "Brave", "Adamant", "Naughty",
		"Bold", "Docile", "Relaxed", "Impish", "Lax",
		"Timid", "Hasty", "Serious", "Jolly", "Naive",
		"Modest", "Mild", "Quiet", "Bashful", "Rash",
		"Calm", "Gentle", "Sassy", "Careful", "Quirky");
	private static final int[] ORDER = {1, 2, 5, 3, 4}; // atk, def, spe, spa, spd (game order of natures)

	private Natures() {}

	/** {plus, minus} as indexes into TeamSet.STATS, -1/-1 for neutral natures. */
	public static int[] of(String name) {
		int i = NAMES.indexOf(name == null ? "" : capital(name.trim()));
		if (i < 0) return new int[]{-1, -1};
		int plus = ORDER[i / 5], minus = ORDER[i % 5];
		return plus == minus ? new int[]{-1, -1} : new int[]{plus, minus};
	}

	/** The nature for a plus / minus pair (indexes into TeamSet.STATS); -1 or the same stat twice = neutral (Serious). */
	public static String byPair(int plus, int minus) {
		if (plus < 1 || minus < 1 || plus == minus) return "Serious";
		int pi = -1, mi = -1;
		for (int i = 0; i < 5; i++) { if (ORDER[i] == plus) pi = i; if (ORDER[i] == minus) mi = i; }
		return pi < 0 || mi < 0 ? "Serious" : NAMES.get(pi * 5 + mi);
	}

	/** "+Atk -SpA" (or "neutral"). */
	public static String effect(String name) {
		int[] pm = of(name);
		if (pm[0] < 0) return "neutral";
		return "+" + TeamSet.STAT_NAMES[pm[0]] + " -" + TeamSet.STAT_NAMES[pm[1]];
	}

	private static String capital(String s) {
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase(Locale.ROOT);
	}
}
