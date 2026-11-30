package dev.pox.poxjournal;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import dev.pox.poxjournal.core.PoxWorld;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The journal of the current world / server: config/poxjournal/worlds/&lt;key&gt;.json (key from the shared code
 * {@link PoxWorld}, the same as the to-do lists). Entries are kept until the player deletes them. Saved a few seconds
 * after a change and when leaving.
 */
public final class Store {
	private Store() {}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	/** What is in one world's file. */
	public static final class Data {
		public int version = 1;
		public String name = "";
		public long nextId = 1;
		public List<Entry> entries = new ArrayList<>();
		/** "2026-11-27" -> seconds played. */
		public Map<String, Integer> playtime = new TreeMap<>();
		public Set<String> seenItems = new HashSet<>();
		public Set<String> seenBiomes = new HashSet<>();
		public Set<String> seenDims = new HashSet<>();
		public Set<String> seenMons = new HashSet<>();
		public Set<String> seenAdvancements = new HashSet<>();
		/** False until the first look round in this world: what the player already has then is not "new". */
		public boolean seeded;
		public boolean monsSeeded;
		/** Tags the player made (also those no entry uses any more). */
		public List<String> tags = new ArrayList<>();
		/** The ribbon: key of the marked double page ("" = none, the ribbon then marks today). */
		public String bookmark = "";
	}

	private static Data data;
	private static String key;
	private static long dirtySince;
	private static int revision;

	public static Data data() {
		return data;
	}

	public static boolean loaded() {
		return data != null;
	}

	public static String key() {
		return key;
	}

	/** Changes with every edit (screens rebuild then). */
	public static int revision() {
		return revision;
	}

	static Path folder() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxjournal").resolve("worlds");
	}

	/** Every tick: loads the journal when the world changed, saves a while after changes. */
	public static void tick() {
		String k = PoxWorld.key();
		if (k == null) {
			if (data != null) unload();
			return;
		}
		if (!k.equals(key)) {
			if (data != null) unload();
			key = k;
			data = load(k);
			String n = PoxWorld.name();
			if (!n.isEmpty()) data.name = n;
			revision++;
		}
		if (dirtySince != 0 && System.currentTimeMillis() - dirtySince > 5000) save();
	}

	public static void unload() {
		if (data != null && dirtySince != 0) save();
		data = null;
		key = null;
		revision++;
	}

	private static Data load(String k) {
		Path f = folder().resolve(k + ".json");
		try {
			if (Files.exists(f)) {
				Data d = GSON.fromJson(Files.readString(f), Data.class);
				if (d != null) return fix(d);
			}
		} catch (Exception e) {
			PoxJournal.LOG.warn("PoxJournal: could not read " + f + " - starting a new journal, the old file is kept as .broken", e);
			try {
				Files.copy(f, f.resolveSibling(k + ".broken.json"), StandardCopyOption.REPLACE_EXISTING);
			} catch (Exception ignored) {
			}
		}
		return new Data();
	}

	private static Data fix(Data d) {
		if (d.entries == null) d.entries = new ArrayList<>();
		if (d.playtime == null) d.playtime = new TreeMap<>();
		else d.playtime = new TreeMap<>(d.playtime);
		if (d.seenItems == null) d.seenItems = new HashSet<>();
		if (d.seenBiomes == null) d.seenBiomes = new HashSet<>();
		if (d.seenDims == null) d.seenDims = new HashSet<>();
		if (d.seenMons == null) d.seenMons = new HashSet<>();
		if (d.seenAdvancements == null) d.seenAdvancements = new HashSet<>();
		if (d.tags == null) d.tags = new ArrayList<>();
		for (Entry e : d.entries) {
			if (e.tags == null) e.tags = new ArrayList<>();
			if (e.title == null) e.title = "";
			if (e.detail == null) e.detail = "";
			if (e.note == null) e.note = "";
			if (e.source == null) e.source = "";
			d.nextId = Math.max(d.nextId, e.id + 1);
		}
		return d;
	}

	public static void save() {
		dirtySince = 0;
		if (data == null || key == null) return;
		try {
			Files.createDirectories(folder());
			Path f = folder().resolve(key + ".json"), tmp = folder().resolve(key + ".json.tmp");
			Files.writeString(tmp, GSON.toJson(data));
			Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (Exception e) {
			PoxJournal.LOG.warn("PoxJournal: could not save the journal", e);
		}
	}

	public static void changed() {
		revision++;
		if (dirtySince == 0) dirtySince = System.currentTimeMillis();
	}

	// ------------------------------------------------------------------ entries

	/** Adds an entry (gets its id), newest last in the file. */
	public static Entry add(Entry e) {
		if (data == null) return null;
		e.id = data.nextId++;
		data.entries.add(e);
		changed();
		return e;
	}

	public static void remove(Entry e) {
		if (data == null) return;
		data.entries.remove(e);
		changed();
	}

	public static Entry byId(long id) {
		if (data == null) return null;
		for (Entry e : data.entries) if (e.id == id) return e;
		return null;
	}

	/** Every day with entries or play time, newest first. */
	public static List<LocalDate> days() {
		Set<LocalDate> set = new HashSet<>();
		if (data == null) return new ArrayList<>();
		for (Entry e : data.entries) set.add(e.day());
		for (String d : data.playtime.keySet()) {
			try {
				set.add(LocalDate.parse(d));
			} catch (Exception ignored) {
			}
		}
		List<LocalDate> out = new ArrayList<>(set);
		out.sort(Comparator.reverseOrder());
		return out;
	}

	/** Seconds played on a day. */
	public static int played(LocalDate d) {
		return data == null ? 0 : data.playtime.getOrDefault(d.toString(), 0);
	}

	/** Entries of one day, newest first, pinned ones on top. */
	public static List<Entry> of(LocalDate day) {
		List<Entry> out = new ArrayList<>();
		if (data == null) return out;
		for (Entry e : data.entries) if (e.day().equals(day)) out.add(e);
		out.sort(ORDER);
		return out;
	}

	public static final Comparator<Entry> ORDER = (a, b) -> a.pinned != b.pinned ? (a.pinned ? -1 : 1) : Long.compare(b.time, a.time);

	/** Every tag in use or made by the player, in the order they were made. */
	public static List<String> allTags() {
		Map<String, Boolean> m = new LinkedHashMap<>();
		if (data == null) return new ArrayList<>();
		for (String t : data.tags) m.put(t, true);
		for (Entry e : data.entries) for (String t : e.tags) m.put(t, true);
		return new ArrayList<>(m.keySet());
	}
}
