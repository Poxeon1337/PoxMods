package dev.pox.poxmap.seed;

/** Kinds of structures: the symbol on the map and the name in lists (a mod's structure gets a general symbol). */
public final class Kinds {
	private Kinds() {}

	public static final int VILLAGE = 0, DESERT_TEMPLE = 1, JUNGLE_TEMPLE = 2, WITCH_HUT = 3, IGLOO = 4, OUTPOST = 5, MANSION = 6,
		MONUMENT = 7, SHIPWRECK = 8, OCEAN_RUINS = 9, RUINED_PORTAL = 10, ANCIENT_CITY = 11, TRIAL_CHAMBERS = 12, STRONGHOLD = 13,
		FORTRESS = 14, BASTION = 15, END_CITY = 16, TRAIL_RUINS = 17, OTHER = 18;
	/** Symbols in the texture after the kinds. */
	public static final int RING = 19, TICK = 20;

	private static final String[] NAMES = {"Village", "Desert temple", "Jungle temple", "Witch hut", "Igloo", "Pillager outpost",
		"Woodland mansion", "Ocean monument", "Shipwreck", "Ocean ruins", "Ruined portal", "Ancient city", "Trial chambers", "Stronghold",
		"Nether fortress", "Bastion", "End city", "Trail ruins"};

	/** Place of a name in lists: the kinds in their order, anything else after them. */
	public static int order(String name) {
		for (int i = 0; i < NAMES.length; i++) if (NAMES[i].equals(name)) return i;
		return NAMES.length;
	}

	public static int kindOf(String path) {
		String p = path.toLowerCase(java.util.Locale.ROOT);
		if (p.startsWith("village") || p.contains("/village") || p.equals("village")) return VILLAGE;
		if (p.contains("desert_pyramid")) return DESERT_TEMPLE;
		if (p.contains("jungle_pyramid") || p.contains("jungle_temple")) return JUNGLE_TEMPLE;
		if (p.contains("swamp_hut") || p.contains("witch_hut")) return WITCH_HUT;
		if (p.contains("igloo")) return IGLOO;
		if (p.contains("pillager_outpost")) return OUTPOST;
		if (p.contains("mansion")) return MANSION;
		if (p.contains("monument")) return MONUMENT;
		if (p.contains("shipwreck")) return SHIPWRECK;
		if (p.contains("ocean_ruin")) return OCEAN_RUINS;
		if (p.contains("ruined_portal")) return RUINED_PORTAL;
		if (p.contains("ancient_city")) return ANCIENT_CITY;
		if (p.contains("trial_chambers")) return TRIAL_CHAMBERS;
		if (p.contains("stronghold")) return STRONGHOLD;
		if (p.contains("fortress")) return FORTRESS;
		if (p.contains("bastion")) return BASTION;
		if (p.contains("end_city")) return END_CITY;
		if (p.contains("trail_ruins")) return TRAIL_RUINS;
		if (p.contains("village")) return VILLAGE;
		return OTHER;
	}

	/** Name for lists: the kind's name; a mod's structure by its id ("fossil_site" -> "Fossil site"). */
	public static String name(int kind, String path) {
		if (kind >= 0 && kind < NAMES.length) return NAMES[kind];
		String p = path.contains("/") ? path.substring(path.lastIndexOf('/') + 1) : path;
		p = p.replace('_', ' ').trim();
		return p.isEmpty() ? "Structure" : Character.toUpperCase(p.charAt(0)) + p.substring(1);
	}

	/** The variant in brackets ("village_plains" -> "plains"), "" when there is none. */
	public static String variant(String path) {
		String p = path.contains("/") ? path.substring(path.lastIndexOf('/') + 1) : path;
		for (String pre : new String[] {"village_", "ruined_portal_", "shipwreck_", "ocean_ruin_", "bastion_remnant", "trial_chambers"}) {
			if (p.startsWith(pre) && p.length() > pre.length()) return p.substring(pre.length()).replace('_', ' ');
		}
		return "";
	}
}
