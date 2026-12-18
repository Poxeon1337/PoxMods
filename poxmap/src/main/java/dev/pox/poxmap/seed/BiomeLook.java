package dev.pox.poxmap.seed;

import net.minecraft.world.biome.Biome;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** How a biome looks on the map: its name and a colour (plain look), and its ink pattern (scroll). */
public final class BiomeLook {
	private BiomeLook() {}

	/** Ink patterns of the scroll. */
	public enum Pattern { NONE, WAVES, GRASS, TREE, DARK_TREE, PINE, DOTS, PEAKS, TUFT, BLOSSOM, FLAT_TREE, SNOW, MESA, MUSHROOM, ICE }

	private static final Map<String, Integer> COLORS = new HashMap<>();

	static {
		// colours of the vanilla biomes (like the usual seed maps): calm, told apart easily
		put(0x2E4E9C, "ocean", "cold_ocean", "lukewarm_ocean", "warm_ocean");
		put(0x24407F, "deep_ocean", "deep_cold_ocean", "deep_lukewarm_ocean", "deep_frozen_ocean");
		put(0x8FA8D8, "frozen_ocean", "frozen_river");
		put(0x3F6FD0, "river");
		put(0x8DB360, "plains", "sunflower_plains");
		put(0x6FA046, "meadow");
		put(0x056621, "forest");
		put(0x2D8C3A, "flower_forest");
		put(0x307444, "birch_forest", "old_growth_birch_forest");
		put(0x40511A, "dark_forest");
		put(0x6EB1A8, "cherry_grove");
		put(0x0B6659, "taiga");
		put(0x596651, "old_growth_pine_taiga", "old_growth_spruce_taiga");
		put(0x31554A, "snowy_taiga");
		put(0xFAF0C0, "beach");
		put(0xDDE7EE, "snowy_beach");
		put(0x7D8590, "stony_shore");
		put(0xFA9418, "desert");
		put(0xBDB25F, "savanna", "savanna_plateau", "windswept_savanna");
		put(0xD94515, "badlands", "eroded_badlands", "wooded_badlands");
		put(0x537B09, "jungle", "bamboo_jungle");
		put(0x628B17, "sparse_jungle");
		put(0x07F9B2, "swamp");
		put(0x2C4205, "mangrove_swamp");
		put(0xF2F7FA, "snowy_plains", "ice_spikes");
		put(0xD8E2EA, "snowy_slopes", "grove");
		put(0xC8D0D8, "frozen_peaks", "jagged_peaks");
		put(0x9AA0A6, "stony_peaks");
		put(0x7E8A78, "windswept_hills", "windswept_gravelly_hills", "windswept_forest");
		put(0xFF00FF, "mushroom_fields");
		put(0x4A6A2E, "lush_caves");
		put(0x6E5A4A, "dripstone_caves");
		put(0x1E2A30, "deep_dark");
		put(0x6E2A1E, "nether_wastes");
		put(0x7A1A1A, "crimson_forest");
		put(0x1A6A6A, "warped_forest");
		put(0x4E3A2E, "soul_sand_valley");
		put(0x3A3A40, "basalt_deltas");
		put(0x8C7AA0, "the_end", "end_highlands", "end_midlands");
		put(0x4A3F55, "small_end_islands", "end_barrens");
		put(0x9AA4A8, "the_void");
	}

	private static void put(int c, String... ids) {
		for (String id : ids) COLORS.put(id, c);
	}

	private static String path(String id) {
		return id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
	}

	/** Colour for the plain look (vanilla table; a mod's biome by its own grass, foliage or water colour). */
	static int color(String id, Biome b) {
		Integer c = COLORS.get(path(id));
		if (c != null && id.startsWith("minecraft:")) return c;
		String p = path(id);
		try {
			if (p.contains("ocean") || p.contains("river") || p.contains("lake") || p.contains("sea")) return b.getWaterColor() & 0xFFFFFF;
			var g = b.getEffects().getGrassColor();
			if (g.isPresent()) return g.get() & 0xFFFFFF;
			var f = b.getEffects().getFoliageColor();
			if (f.isPresent()) return f.get() & 0xFFFFFF;
			return b.getGrassColorAt(0, 0) & 0xFFFFFF;
		} catch (Throwable t) {
			return c != null ? c : 0x808080;
		}
	}

	/** The name to show: the game's name of the biome (also a mod's), else made from its id. */
	public static String name(String id) {
		try {
			String key = "biome." + id.replace(':', '.');
			String n = net.minecraft.client.resource.language.I18n.translate(key);
			if (n != null && !n.equals(key)) return n;
		} catch (Throwable ignored) {
		}
		String p = path(id).replace('_', ' ');
		return p.isEmpty() ? id : Character.toUpperCase(p.charAt(0)) + p.substring(1);
	}

	/** Ink pattern of the scroll, by what the biome is. */
	public static Pattern pattern(String id) {
		String p = path(id).toLowerCase(Locale.ROOT);
		if (p.contains("ocean") || p.contains("river") || p.contains("sea") || p.contains("lake")) return p.contains("frozen") ? Pattern.ICE : Pattern.WAVES;
		if (p.contains("cherry") || p.contains("flower") || p.contains("blossom")) return Pattern.BLOSSOM;
		if (p.contains("mushroom")) return Pattern.MUSHROOM;
		if (p.contains("badlands") || p.contains("mesa") || p.contains("canyon")) return Pattern.MESA;
		if (p.contains("desert") || p.contains("beach") || p.contains("dune") || p.contains("sand")) return Pattern.DOTS;
		if (p.contains("peak") || p.contains("slope") || p.contains("mountain") || p.contains("windswept") || p.contains("stony")
			|| p.contains("hill") || p.contains("cliff")) return Pattern.PEAKS;
		if (p.contains("ice") || p.contains("snowy_plains") || p.contains("tundra") || p.contains("frozen")) return Pattern.SNOW;
		if (p.contains("swamp") || p.contains("marsh") || p.contains("bog") || p.contains("mangrove")) return Pattern.TUFT;
		if (p.contains("dark_forest") || p.contains("jungle") || p.contains("rainforest")) return Pattern.DARK_TREE;
		if (p.contains("taiga") || p.contains("pine") || p.contains("spruce") || p.contains("grove") || p.contains("conifer") || p.contains("boreal")) return Pattern.PINE;
		if (p.contains("savanna") || p.contains("shrub") || p.contains("outback")) return Pattern.FLAT_TREE;
		if (p.contains("forest") || p.contains("wood") || p.contains("birch") || p.contains("grove")) return Pattern.TREE;
		if (p.contains("plain") || p.contains("meadow") || p.contains("field") || p.contains("prairie") || p.contains("steppe")) return Pattern.GRASS;
		if (p.contains("void") || p.contains("end") || p.contains("nether") || p.contains("basalt") || p.contains("soul")) return Pattern.NONE;
		return Pattern.GRASS;
	}
}
