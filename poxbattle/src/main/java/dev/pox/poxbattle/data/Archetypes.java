package dev.pox.poxbattle.data;

import java.util.*;

/**
 * Trainers after the season's ranked usage: for each team style that shows in the data (rain, sun, sand, snow, Trick
 * Room, Sticky Web, hyper offense, stall, and the six most used) an anchor Pokemon is found among the most used ones
 * by its ability or a move, and the team is the anchor with its most common teammates, each with its most used set.
 * Built from the loaded ranked pages, so it follows the season; styles nobody plays do not appear.
 */
public final class Archetypes {
	private Archetypes() {}
	private static final int TOP = 60;

	public record Arch(String id, String name, String style, List<TeamSet> team) {}

	private record Def(String id, String name, List<String> abilities, List<String> moves, double share) {}

	private static final List<Def> DEFS = List.of(
		new Def("rain", "Rain", List.of("drizzle"), List.of(), 40),
		new Def("sun", "Sun", List.of("drought"), List.of(), 40),
		new Def("sand", "Sand", List.of("sandstream"), List.of(), 40),
		new Def("snow", "Snow", List.of("snowwarning"), List.of(), 40),
		new Def("trickroom", "Trick Room", List.of(), List.of("trickroom"), 40),
		new Def("webs", "Sticky Web", List.of(), List.of("stickyweb"), 40),
		new Def("offense", "Offense", List.of(), List.of("swordsdance", "dragondance", "nastyplot", "quiverdance", "shellsmash"), 60),
		new Def("stall", "Bulky", List.of(), List.of("recover", "softboiled", "wish", "slackoff", "roost", "strengthsap", "moonlight", "shoreup"), 60));

	private static List<Arch> current = List.of();
	private static String builtFor = "";
	/** What the last refresh found per style (for the log and the test bench). */
	public static volatile String lastReport = "";

	public static synchronized List<Arch> current() { return current; }

	public static Arch byId(String id) {
		for (Arch a : current()) if (a.id().equals(id)) return a;
		return null;
	}

	/**
	 * Builds the list once enough of the most used Pokemon have their usage loaded (asks for the pages first).
	 * @return true when the list changed
	 */
	public static synchronized boolean refresh(Data d, Rules rules) {
		if (!d.loaded() || d.ranked.index.isEmpty()) return false;
		String key = d.ranked.season + "|" + d.ranked.index.size() + "|" + rules.name;
		if (key.equals(builtFor)) return false;
		d.ranked.prefetch(TOP);
		int have = 0, n = Math.min(TOP, d.ranked.index.size());
		for (int i = 0; i < n; i++) if (d.ranked.peek(d.ranked.index.get(i).name()) != null) have++;
		if (have < n * 3 / 4) return false;   // still loading
		List<Arch> out = new ArrayList<>();
		StringBuilder report = new StringBuilder();
		Set<String> anchors = new HashSet<>();
		for (Def def : DEFS) {
			Ranked.Usage anchor = null;
			String anchorName = "";
			for (int i = 0; i < n && anchor == null; i++) {
				String nm = d.ranked.index.get(i).name();
				Ranked.Usage u = d.ranked.peek(nm);
				if (u == null || anchors.contains(nm) || !allowed(nm, rules, d)) continue;
				double share = 0;
				for (Ranked.Share a : u.abilities) if (def.abilities().contains(Data.toId(a.name()))) share += a.pct();
				for (Ranked.Share m : u.moves) if (def.moves().contains(Data.toId(m.name()))) share = Math.max(share, m.pct());
				if (def.id().equals("stall") && !bulky(u)) continue;
				if (def.id().equals("offense") && bulky(u)) continue;
				if (share >= def.share()) { anchor = u; anchorName = nm; }
			}
			report.append(def.id()).append(": ").append(anchor == null ? "no anchor" : anchorName);
			if (anchor == null) { report.append("; "); continue; }
			List<TeamSet> team = around(anchor, anchorName, def, rules, d);
			report.append(" team ").append(team.size()).append("; ");
			if (team.size() < 6) continue;
			anchors.add(anchorName);
			out.add(new Arch("meta-" + def.id(), def.name() + " · " + season(d), "Ranked style around " + d.pretty(anchorName), team));
		}
		// the six most used
		List<TeamSet> top = new ArrayList<>();
		Set<String> bases = new HashSet<>();
		for (int i = 0; i < n && top.size() < 6; i++) add(top, bases, d.ranked.index.get(i).name(), rules, d);
		if (top.size() == 6) out.add(new Arch("meta-top6", "Top six · " + season(d), "The six most used ranked Pokemon", top));
		current = List.copyOf(out);
		lastReport = report.toString();
		builtFor = key;
		return true;
	}

	private static String season(Data d) { return d.ranked.season.isEmpty() ? "ranked" : d.ranked.season.replace('-', ' '); }

	private static boolean allowed(String name, Rules rules, Data d) {
		Data.Species sp = d.speciesById.get(Data.toId(name));
		return sp != null && rules.speciesProblem(sp, d) == null;
	}

	/** Invests mostly in HP and a defence (most used spread). */
	private static boolean bulky(Ranked.Usage u) {
		if (u.spreads.isEmpty()) return false;
		int[] e = u.spreads.get(0).evs();
		return e[0] >= 200 && (e[2] >= 150 || e[4] >= 150);
	}

	private static boolean add(List<TeamSet> team, Set<String> bases, String name, Rules rules, Data d) {
		Data.Species sp = d.speciesById.get(Data.toId(name));
		if (sp == null || !allowed(name, rules, d) || d.ranked.peek(name) == null) return false;
		String base = Data.toId(d.baseOf(sp.name()));
		if (bases.contains(base)) return false;
		TeamSet s = TeamGen.set(sp.name(), 0, rules, d);
		if (s == null || s.moves.isEmpty()) return false;
		bases.add(base);
		team.add(s);
		return true;
	}

	/** The anchor, then its most common teammates (and theirs when it has too few), stall preferring bulky ones. */
	private static List<TeamSet> around(Ranked.Usage anchor, String anchorName, Def def, Rules rules, Data d) {
		List<TeamSet> team = new ArrayList<>();
		Set<String> bases = new HashSet<>();
		add(team, bases, anchorName, rules, d);
		List<String> queue = new ArrayList<>();
		for (Ranked.Share m : anchor.teammates) queue.add(m.name());
		if (def.id().equals("stall")) queue.sort(Comparator.comparing(nm -> { Ranked.Usage u = d.ranked.peek(nm); return u != null && bulky(u) ? 0 : 1; }));
		if (def.id().equals("offense")) queue.sort(Comparator.comparing(nm -> { Ranked.Usage u = d.ranked.peek(nm); return u != null && !bulky(u) ? 0 : 1; }));
		for (int i = 0; i < queue.size() && team.size() < 6; i++) {
			String nm = queue.get(i);
			if (add(team, bases, nm, rules, d) && queue.size() < 40) {
				Ranked.Usage u = d.ranked.peek(nm);
				if (u != null) for (Ranked.Share m : u.teammates) if (!queue.contains(m.name())) queue.add(m.name());
			}
		}
		return team;
	}
}
