package dev.pox.poxbattle.data;

import dev.pox.poxbattle.PoxBattle;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * PoxBattle's own sets for Delta's own Pokemon that have neither Delta ranked usage nor a Smogon set (Smogon only
 * knows the normal Pokemon): one build per fully evolved Pokemon, made from its stats, abilities and learnset
 * (assets/poxbattle/sets/delta.txt, written with tools/poxbattle-sets). Used after ranked usage and Smogon.
 */
public final class OwnSets {
	private OwnSets() {}

	private static Map<String, TeamSet> byId;

	private static synchronized Map<String, TeamSet> all() {
		if (byId == null) {
			Map<String, TeamSet> m = new HashMap<>();
			try (var in = OwnSets.class.getResourceAsStream("/assets/poxbattle/sets/delta.txt")) {
				if (in != null) for (TeamSet s : TeamSet.parse(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)))
					if (!s.species.isEmpty() && !s.moves.isEmpty()) m.put(Data.toId(s.species), s);
			} catch (Exception e) {
				PoxBattle.LOG.warn("PoxBattle: own sets could not be read ({})", e.toString());
			}
			byId = m;
		}
		return byId;
	}

	/** The build for this exact Pokemon (a copy), or null. Moves, item or ability the loaded data does not know are checked by the caller. */
	public static TeamSet of(String species) {
		TeamSet s = all().get(Data.toId(species));
		return s == null ? null : s.copy();
	}

	public static int count() { return all().size(); }

	/** The build when everything in it exists in the loaded data and the rules allow it, else null. */
	public static TeamSet usable(Data.Species sp, Rules rules, Data d) {
		TeamSet s = of(sp.name());
		if (s == null) return null;
		for (String m : s.moves) if (!d.moveById.containsKey(Data.toId(m)) || !d.canLearn(sp.name(), m)) return null;
		if (!s.item.isEmpty() && !d.itemById.containsKey(Data.toId(s.item))) s.item = "";
		if (!rules.brokenBy(s, d).isEmpty()) return null;
		s.species = sp.name();
		return s;
	}

	public static List<String> names() { return all().values().stream().map(t -> t.species).sorted().toList(); }
}
