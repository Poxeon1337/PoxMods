package dev.pox.poxmon.pc;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.cobble.Cobble;
import dev.pox.poxmon.cobble.Dex;
import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.SpeciesData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * PC search (owner's pick 2026-11-29) and clean-up hints. The search matches name, species, nature, ability, moves,
 * held item, types and skins over party and every box; the clean-up marks a Pokemon as a weaker copy when another of
 * the same species is at least as good in everything that matters (IVs, hidden ability) and it has nothing special
 * itself (shiny, skin, unusual size). Only hints: nothing is moved or released.
 */
public final class PcSearch {
	private PcSearch() {}

	public static String query = "";
	public static boolean focused;

	private static List<Mon> all = new ArrayList<>();
	private static long readAt;
	private static final Map<UUID, Mon> better = new HashMap<>();

	/** Party + PC, read again at most once a second. */
	static List<Mon> all() {
		long now = System.currentTimeMillis();
		if (now - readAt > 1000) {
			readAt = now;
			all = Cobble.all();
			cleanup();
		}
		return all;
	}

	public static boolean active() {
		return !query.trim().isEmpty();
	}

	/** Every word of the query must be found somewhere in the Pokemon's data. */
	public static boolean matches(Mon m) {
		String q = query.toLowerCase(Locale.ROOT).trim();
		if (q.isEmpty()) return true;
		StringBuilder hay = new StringBuilder();
		hay.append(m.name).append(' ').append(m.speciesName).append(' ').append(m.effectiveNature()).append(' ').append(m.nature).append(' ')
			.append(m.ability).append(' ').append(m.heldItem).append(' ').append(m.tera).append(' ');
		for (String t : m.types) hay.append(Dex.typeLabel(t)).append(' ');
		for (Mon.MoveInfo mv : m.moves) hay.append(mv.name()).append(' ');
		for (String s : m.skins()) hay.append(s).append(' ');
		hay.append(m.form().name()).append(' ');
		if (m.hiddenAbility) hay.append("hidden ");
		if (m.shiny) hay.append("shiny ");
		if (dev.pox.poxmon.Config.get().pcMarks) hay.append(Marks.searchText(m.uuid)).append(' ');
		for (Teams.Team t : Teams.containing(m.uuid)) hay.append("team ").append(t.name).append(' ');
		String h = hay.toString().toLowerCase(Locale.ROOT);
		for (String w : q.split("\\s+")) if (!h.contains(w)) return false;
		return true;
	}

	/** Hits per box (0-based box -> count), party as -1. */
	public static Map<Integer, Integer> hits() {
		Map<Integer, Integer> m = new TreeMap<>();
		if (!active()) return m;
		for (Mon x : all()) if (matches(x)) m.merge(x.box, 1, Integer::sum);
		return m;
	}

	// ------------------------------------------------------------------ clean-up

	private static void cleanup() {
		better.clear();
		if (!Config.get().cleanupHints) return;
		Map<String, List<Mon>> bySpecies = new HashMap<>();
		for (Mon m : all) bySpecies.computeIfAbsent(m.speciesId, k -> new ArrayList<>()).add(m);
		for (List<Mon> group : bySpecies.values()) {
			if (group.size() < 2) continue;
			for (Mon m : group) {
				if (special(m) || m.box < 0) continue;
				for (Mon o : group) {
					if (o == m) continue;
					boolean atLeast = o.ivTotal() >= m.ivTotal() && (o.hiddenAbility || !m.hiddenAbility) && o.perfectCount() >= m.perfectCount();
					boolean strictly = o.ivTotal() > m.ivTotal() || (o.hiddenAbility && !m.hiddenAbility);
					if (atLeast && strictly) {
						Mon prev = better.get(m.uuid);
						if (prev == null || o.ivTotal() > prev.ivTotal()) better.put(m.uuid, o);
					}
				}
			}
		}
	}

	/** Never a clean-up candidate: shiny, skin, unusual size, Ditto. */
	static boolean special(Mon m) {
		if (m.shiny || !m.skins().isEmpty() || m.scale >= 1.2f || m.scale <= 0.8f) return true;
		SpeciesData.Info i = m.info();
		return i != null && i.ditto();
	}

	/** The better copy that makes this one a clean-up candidate, or null. */
	public static Mon betterCopy(Mon m) {
		all();
		return m.uuid == null ? null : better.get(m.uuid);
	}

	public static int cleanupCount() {
		all();
		return better.size();
	}

	// ------------------------------------------------------------------ typing (the PC screen is Cobblemon's, so keys come in raw)

	public static boolean key(int key, int scancode) {
		if (!focused) return false;
		switch (key) {
			case org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER -> {
				focused = false;
				return true;
			}
			case org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE -> {
				if (!query.isEmpty()) query = query.substring(0, query.length() - 1);
				return true;
			}
			case org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE -> {
				if (query.length() < 30) query += " ";
				return true;
			}
			default -> {
				String name = org.lwjgl.glfw.GLFW.glfwGetKeyName(key, scancode);
				if (name != null && name.length() == 1 && query.length() < 30) query += name;
				return true; // the field has the keys while focused (no PC shortcuts while typing)
			}
		}
	}
}
