package dev.pox.poxbattle.data;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * The opponents. Named trainers have a fixed difficulty (owner's list); their teams are built from the Delta ranked
 * usage with a fixed seed per trainer (same team every time until "New team"), with a built-in team as fallback
 * when the ranked data is not available.
 */
public final class Trainers {
	public enum Level {
		EASY("Easy", "easy"), MEDIUM("Medium", "medium"), HARD("Hard", "hard"), EXPERT("Expert", "expert"),
		/** Mind games: guesses the player's move or switch (the whole table of both choices) and answers that. */
		MASTER("Master", "master");
		public final String label, engine;
		Level(String label, String engine) { this.label = label; this.engine = engine; }
	}

	public enum Kind { TRAINER, RANDOM, DELTA, MINE }

	public static final class Trainer {
		public final String id, name, style;
		public final Level level;          // null = chosen by the player
		public final Kind kind;
		public final int seed;
		public final int topUsage;         // picks from the n most used Pokemon
		public Trainer(String id, String name, String style, Level level, Kind kind, int seed, int topUsage) {
			this.id = id; this.name = name; this.style = style; this.level = level; this.kind = kind; this.seed = seed; this.topUsage = topUsage;
		}
	}

	/** The opponents as shipped; {@link #all()} is the list with the player's changes ({@link Opponents}). */
	public static final List<Trainer> DEFAULTS = List.of(
		new Trainer("luisa", "Luisa", "Top meta", Level.MASTER, Kind.TRAINER, 101, 30),
		new Trainer("benjamin", "Benjamin", "Delta only", Level.MASTER, Kind.TRAINER, 202, 45),
		new Trainer("alexander", "Alexander", "Hyper offense", Level.HARD, Kind.TRAINER, 303, 50),
		new Trainer("max", "Max", "Balance", Level.HARD, Kind.TRAINER, 404, 60),
		new Trainer("marie", "Marie", "Thunderstorm rain", Level.MEDIUM, Kind.TRAINER, 505, 90),
		new Trainer("vicktoria", "Vicktoria", "Fairy court with screens", Level.MEDIUM, Kind.TRAINER, 606, 120),
		new Trainer("heike", "Heike", "Cozy picnic", Level.EASY, Kind.TRAINER, 707, 160),
		new Trainer("random", "Random ranked team", "Built from ranked usage", null, Kind.RANDOM, 0, 80),
		new Trainer("delta", "Random Delta forms", "Delta, Ultra, ATOM, Omega ...", null, Kind.DELTA, 0, 400),
		new Trainer("mine", "One of my teams", "Mirror match against a saved team", null, Kind.MINE, 0, 0));

	private static List<Trainer> all;

	/** Called by {@link Opponents} after a change. */
	static synchronized void changed() { all = null; SIGNATURE.clear(); }

	/** The opponents the player sees: default trainers (as edited, without hidden ones), then the player's own trainers. */
	public static synchronized List<Trainer> all() {
		if (all != null) return all;
		List<Trainer> out = new ArrayList<>();
		Opponents.Store st = Opponents.get();
		for (Trainer t : DEFAULTS) {
			if (st.hidden.contains(t.id)) continue;
			Opponents.Def d = st.edited.get(t.id);
			if (d == null) { out.add(t); continue; }
			Level lv = t.level == null ? null : level(d.level, t.level);
			out.add(new Trainer(t.id, d.name.isBlank() ? t.name : d.name.trim(), d.style.isBlank() ? t.style : d.style.trim(), lv, t.kind, t.seed, t.topUsage));
		}
		for (Opponents.Def d : st.custom)
			out.add(new Trainer(d.id, d.name.isBlank() ? "Trainer" : d.name.trim(), d.style.isBlank() ? "Own trainer" : d.style.trim(),
				level(d.level, Level.HARD), Kind.TRAINER, d.id.hashCode(), 60));
		// trainers after the season's ranked team styles (data/Archetypes), unless the player hid or changed them
		for (Archetypes.Arch a : Archetypes.current()) {
			if (st.hidden.contains(a.id()) || st.custom.stream().anyMatch(c -> c.id.equals(a.id()))) continue;
			out.add(new Trainer(a.id(), a.name(), a.style(), Level.HARD, Kind.TRAINER, a.id().hashCode(), 60));
		}
		all = List.copyOf(out);
		return all;
	}

	/** Reads the season's team styles again when the ranked data is there; true when the trainer list changed. */
	public static boolean refreshArchetypes(Data d, Rules rules) {
		if (!Archetypes.refresh(d, rules)) return false;
		changed();
		return true;
	}

	public static Level level(String label, Level fallback) {
		for (Level l : Level.values()) if (l.label.equalsIgnoreCase(label == null ? "" : label.trim())) return l;
		return fallback;
	}

	/** True for the opponents that have a name, a level and a team (not the random / mirror choices). */
	public static boolean editable(Trainer t) { return t.kind == Kind.TRAINER; }

	public static Trainer byId(String id) {
		for (Trainer t : all()) if (t.id.equals(id)) return t;
		for (Trainer t : DEFAULTS) if (t.id.equals(id)) return t;
		return all().isEmpty() ? DEFAULTS.get(0) : all().get(0);
	}

	private static final Map<String, List<TeamSet>> SIGNATURE = new java.util.concurrent.ConcurrentHashMap<>();

	/**
	 * A named trainer's own team (assets/poxbattle/teams/<id>.txt, built by hand from the Delta ranked sets and tried
	 * in simulated battles); empty for opponents without one. A copy, so a battle cannot change it.
	 */
	public static List<TeamSet> signature(String id) {
		List<TeamSet> t = SIGNATURE.computeIfAbsent(id, k -> {
			Opponents.Def d = Opponents.def(k);
			if (d != null && d.rolled) return List.of();
			if (d != null && !d.team.isBlank()) {
				try { return TeamSet.parse(d.team); } catch (Exception ignored) {}
			}
			Archetypes.Arch arch = Archetypes.byId(k);
			if (arch != null) return arch.team();
			try (InputStream in = Trainers.class.getResourceAsStream("/assets/poxbattle/teams/" + k + ".txt")) {
				if (in != null) return TeamSet.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
			} catch (Exception ignored) {}
			return List.of();
		});
		List<TeamSet> out = new ArrayList<>();
		for (TeamSet s : t) out.add(s.copy());
		return out;
	}

	/** Built-in teams (only used without ranked data), one per difficulty. */
	public static List<TeamSet> fallback(Level level) {
		String file = "/assets/poxbattle/teams/" + (level == null ? "medium" : level.engine) + ".txt";
		try (InputStream in = Trainers.class.getResourceAsStream(file)) {
			if (in != null) return TeamSet.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
		} catch (Exception ignored) {}
		return new ArrayList<>();
	}
}
