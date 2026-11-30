package dev.pox.poxmon.cobble;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Fixed game tables: natures, the type chart and type colours. Stat index: 0 HP, 1 Atk, 2 Def, 3 SpA, 4 SpD, 5 Spe. */
public final class Dex {
	private Dex() {}

	public static final String[] STATS = {"HP", "Atk", "Def", "SpA", "SpD", "Spe"};

	/** Nature name -> {raised, lowered} stat index (-1 for neutral natures). */
	private static final Map<String, int[]> NATURES = new HashMap<>();
	public static final String[] NATURE_NAMES = {"Hardy", "Lonely", "Brave", "Adamant", "Naughty", "Bold", "Docile", "Relaxed",
		"Impish", "Lax", "Timid", "Hasty", "Serious", "Jolly", "Naive", "Modest", "Mild", "Quiet", "Bashful", "Rash", "Calm",
		"Gentle", "Sassy", "Careful", "Quirky"};

	static {
		// rows: raised Atk, Def, Spe, SpA, SpD (main-series order); columns: lowered Atk, Def, Spe, SpA, SpD
		int[] order = {1, 2, 5, 3, 4};
		for (int i = 0; i < 25; i++) {
			int up = order[i / 5], down = order[i % 5];
			NATURES.put(NATURE_NAMES[i].toLowerCase(Locale.ROOT), up == down ? new int[] {-1, -1} : new int[] {up, down});
		}
	}

	/** {raised, lowered} for a nature name ("quiet", "cobblemon:quiet", "Quiet"); {-1,-1} if neutral or unknown. */
	public static int[] nature(String name) {
		if (name == null) return new int[] {-1, -1};
		String n = name.toLowerCase(Locale.ROOT);
		int c = n.indexOf(':');
		if (c >= 0) n = n.substring(c + 1);
		int[] r = NATURES.get(n);
		return r == null ? new int[] {-1, -1} : r;
	}

	public static String natureLabel(String name) {
		if (name == null || name.isEmpty()) return "";
		String n = name;
		int c = n.indexOf(':');
		if (c >= 0) n = n.substring(c + 1);
		return Character.toUpperCase(n.charAt(0)) + n.substring(1).toLowerCase(Locale.ROOT);
	}

	public static final String[] TYPES = {"normal", "fire", "water", "electric", "grass", "ice", "fighting", "poison", "ground",
		"flying", "psychic", "bug", "rock", "ghost", "dragon", "dark", "steel", "fairy"};
	public static final int[] TYPE_COLORS = {0xFFA8A77A, 0xFFEE8130, 0xFF6390F0, 0xFFF7D02C, 0xFF7AC74C, 0xFF96D9D6, 0xFFC22E28,
		0xFFA33EA1, 0xFFE2BF65, 0xFFA98FF3, 0xFFF95587, 0xFFA6B91A, 0xFFB6A136, 0xFF735797, 0xFF6F35FC, 0xFF705746, 0xFFB7B7CE,
		0xFFD685AD};

	/** Attack type -> defending type multipliers (x2 = 2, x0.5 = 1, x0 = 0; missing = x1). Gen 6+ chart. */
	private static final String[][] CHART = {
		/* normal   */ {"rock:h", "ghost:0", "steel:h"},
		/* fire     */ {"fire:h", "water:h", "grass:2", "ice:2", "bug:2", "rock:h", "dragon:h", "steel:2"},
		/* water    */ {"fire:2", "water:h", "grass:h", "ground:2", "rock:2", "dragon:h"},
		/* electric */ {"water:2", "electric:h", "grass:h", "ground:0", "flying:2", "dragon:h"},
		/* grass    */ {"fire:h", "water:2", "grass:h", "poison:h", "ground:2", "flying:h", "bug:h", "rock:2", "dragon:h", "steel:h"},
		/* ice      */ {"fire:h", "water:h", "grass:2", "ice:h", "ground:2", "flying:2", "dragon:2", "steel:h"},
		/* fighting */ {"normal:2", "ice:2", "poison:h", "flying:h", "psychic:h", "bug:h", "rock:2", "ghost:0", "dark:2", "steel:2", "fairy:h"},
		/* poison   */ {"grass:2", "poison:h", "ground:h", "rock:h", "ghost:h", "steel:0", "fairy:2"},
		/* ground   */ {"fire:2", "electric:2", "grass:h", "poison:2", "flying:0", "bug:h", "rock:2", "steel:2"},
		/* flying   */ {"electric:h", "grass:2", "fighting:2", "bug:2", "rock:h", "steel:h"},
		/* psychic  */ {"fighting:2", "poison:2", "psychic:h", "dark:0", "steel:h"},
		/* bug      */ {"fire:h", "grass:2", "fighting:h", "poison:h", "flying:h", "psychic:2", "ghost:h", "dark:2", "steel:h", "fairy:h"},
		/* rock     */ {"fire:2", "ice:2", "fighting:h", "ground:h", "flying:2", "bug:2", "steel:h"},
		/* ghost    */ {"normal:0", "psychic:2", "ghost:2", "dark:h"},
		/* dragon   */ {"dragon:2", "steel:h", "fairy:0"},
		/* dark     */ {"fighting:h", "psychic:2", "ghost:2", "dark:h", "fairy:h"},
		/* steel    */ {"fire:h", "water:h", "electric:h", "ice:2", "rock:2", "steel:h", "fairy:2"},
		/* fairy    */ {"fire:h", "fighting:2", "poison:h", "dragon:2", "dark:2", "steel:h"}};
	private static final float[][] EFF = new float[18][18];

	static {
		for (float[] row : EFF) java.util.Arrays.fill(row, 1f);
		for (int a = 0; a < 18; a++)
			for (String e : CHART[a]) {
				String[] p = e.split(":");
				EFF[a][typeIndex(p[0])] = switch (p[1]) {
					case "2" -> 2f;
					case "h" -> 0.5f;
					default -> 0f;
				};
			}
	}

	public static int typeIndex(String t) {
		if (t == null) return -1;
		String n = t.toLowerCase(Locale.ROOT);
		int c = n.indexOf(':');
		if (c >= 0) n = n.substring(c + 1);
		for (int i = 0; i < TYPES.length; i++) if (TYPES[i].equals(n)) return i;
		return -1;
	}

	public static String typeLabel(String t) {
		int i = typeIndex(t);
		if (i < 0) return t == null ? "" : t;
		return Character.toUpperCase(TYPES[i].charAt(0)) + TYPES[i].substring(1);
	}

	public static int typeColor(String t) {
		int i = typeIndex(t);
		return i < 0 ? 0xFF6B717B : TYPE_COLORS[i];
	}

	/** Multiplier of an attack type against one or two defending types. Unknown types count as x1. */
	public static float effectiveness(String attack, String... defend) {
		int a = typeIndex(attack);
		if (a < 0) return 1f;
		float m = 1f;
		for (String d : defend) {
			int i = typeIndex(d);
			if (i >= 0) m *= EFF[a][i];
		}
		return m;
	}

	public static String mult(float m) {
		if (m == 0f) return "x0";
		if (m == 0.25f) return "x1/4";
		if (m == 0.5f) return "x1/2";
		if (m == (int) m) return "x" + (int) m;
		return "x" + m;
	}
}
