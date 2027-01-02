package dev.pox.poxbattle.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.pox.poxbattle.PoxBattle;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * The player's changes to the opponents (config/poxbattle/opponents.json): edited default trainers (name, theme, level, own
 * team), hidden ("deleted") default trainers, and trainers the player made. {@link Trainers#all()} merges this with the
 * default list.
 */
public final class Opponents {
	private Opponents() {}
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** One trainer as the player set it. Empty fields keep the default. */
	public static final class Def {
		public String id = "", name = "", style = "", level = "";   // level: Easy / Medium / Hard / Expert / Master
		/** Fixed team in Showdown text; empty = the default team (or a rolled ranked team). */
		public String team = "";
		public boolean rolled;      // a new ranked team for every battle start instead of the fixed team

		public Def copy() {
			Def d = new Def();
			d.id = id; d.name = name; d.style = style; d.level = level; d.team = team; d.rolled = rolled;
			return d;
		}
	}

	public static final class Store {
		public Map<String, Def> edited = new LinkedHashMap<>();
		public Set<String> hidden = new LinkedHashSet<>();
		public List<Def> custom = new ArrayList<>();
	}

	private static Store store;

	private static Path file() { return PoxBattle.dir().resolve("opponents.json"); }

	public static synchronized Store get() {
		if (store != null) return store;
		try {
			if (Files.exists(file())) store = GSON.fromJson(Files.readString(file()), Store.class);
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: opponents.json unreadable ({})", e.toString());
		}
		if (store == null) store = new Store();
		if (store.edited == null) store.edited = new LinkedHashMap<>();
		if (store.hidden == null) store.hidden = new LinkedHashSet<>();
		if (store.custom == null) store.custom = new ArrayList<>();
		return store;
	}

	public static synchronized void save() {
		try {
			Files.createDirectories(PoxBattle.dir());
			Files.writeString(file(), GSON.toJson(get()));
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: could not save the trainers ({})", e.toString());
		}
		Trainers.changed();
	}

	public static boolean isCustom(String id) {
		for (Def d : get().custom) if (d.id.equals(id)) return true;
		return false;
	}

	/** The player's settings for a trainer, or null when it was never changed. */
	public static Def def(String id) {
		for (Def d : get().custom) if (d.id.equals(id)) return d;
		return get().edited.get(id);
	}

	/** Saves the changes of a trainer (a default trainer or one of the player's). */
	public static void put(Def d) {
		Store s = get();
		boolean found = false;
		for (int i = 0; i < s.custom.size(); i++) if (s.custom.get(i).id.equals(d.id)) { s.custom.set(i, d); found = true; }
		if (!found) {
			boolean isDefault = Trainers.DEFAULTS.stream().anyMatch(t -> t.id.equals(d.id));
			if (isDefault) s.edited.put(d.id, d);
			else s.custom.add(d);
		}
		save();
	}

	/** Deletes a trainer: the player's own trainers are gone, default trainers are hidden (Settings brings them back). */
	public static void delete(String id) {
		Store s = get();
		if (!s.custom.removeIf(d -> d.id.equals(id))) s.hidden.add(id);
		save();
	}

	/** A new, unused id for a trainer the player makes. */
	public static String newId(String name) {
		String base = "own-" + Data.toId(name.isEmpty() ? "trainer" : name);
		Set<String> have = new HashSet<>();
		for (Trainers.Trainer t : Trainers.DEFAULTS) have.add(t.id);
		for (Def d : get().custom) have.add(d.id);
		if (!have.contains(base)) return base;
		for (int i = 2; ; i++) if (!have.contains(base + "-" + i)) return base + "-" + i;
	}

	/** Shows all hidden default trainers again and drops the changes made to them. */
	public static void restoreDefaults() {
		Store s = get();
		s.hidden.clear();
		s.edited.clear();
		save();
	}

	public static int hiddenCount() { return get().hidden.size(); }
}
