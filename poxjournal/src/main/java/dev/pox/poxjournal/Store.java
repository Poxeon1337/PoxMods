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
import java.util.HashMap;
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
		/** A short note tied to the ribbon. */
		public String bookmarkNote = "";
		/** What was measured per real day ("2026-12-03" -> ...). */
		public Map<String, Day> dayInfo = new TreeMap<>();
		/** The world whose Minecraft days are counted: its spawn point ("dim x y z"), "" = not chosen yet. */
		public String mainWorld = "";
		/** Last known time of day of the main world (ticks, counts on by itself in other worlds). -1 = unknown. */
		public long mcTicks = -1;
		/** Days torn out of the book (their stubs stay). */
		public Set<String> torn = new HashSet<>();
		/** Sketches per page ("day:2026-12-03#0:L" -> strokes). */
		public Map<String, List<Stroke>> drawings = new HashMap<>();
		/** Names of the weekly chapters ("2026-W49" -> name). */
		public Map<String, String> chapters = new HashMap<>();
		/** The look for this world only ("" = the one from the settings). */
		public String theme = "";
		/** Does the world keep the inventory on death? null = not seen yet (learned after the first death). */
		public Boolean keepInventory;
		/** Legendary / mythical Pokémon and bosses already met (entity uuids). */
		public Set<String> seenRare = new HashSet<>();
		/** The book was last open at this double page (key + "#n"). */
		public String lastPage = "";
		/** Creatures met ("mob:creeper", "mon:kyogre") -> when first (ms). */
		public Map<String, Long> met = new HashMap<>();
		/** Pokédex: species id -> what the journal knows of it. */
		public Map<String, Dex.Info> dex = new HashMap<>();
		/** Expeditions, oldest first. */
		public List<Expeditions.Expedition> expeditions = new ArrayList<>();
		/** Map pieces glued into the atlas, oldest first. */
		public List<Atlas.Piece> atlas = new ArrayList<>();
		/** The Herald: printed issues ("2026-W49" -> issue). */
		public Map<String, dev.pox.poxjournal.herald.Herald.Issue> herald = new HashMap<>();
		/** Stories already printed (newest last; the Herald takes others first). */
		public List<String> heraldUsed = new ArrayList<>();
		/** The newest issue already read ("" = none): a newer one arrives with a toss onto the book. */
		public String heraldRead = "";
	}

	/** One real day's measurements. */
	public static final class Day {
		/** Blocks moved on foot, flying (elytra / creative), riding, swimming. */
		public double walk, fly, ride, swim;
		public int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
		/** It rained where the player was (the pages get water stains). */
		public boolean rain;
		/** The player's name for the day ("" = none). */
		public String name = "";
		/** Where the player went: dimension -> x, z, x, z ... (a point every 12 blocks). */
		public Map<String, List<Integer>> route = new HashMap<>();
		/** Flowers picked for the first time (item ids): pressed into the page. */
		public List<String> flowers = new ArrayList<>();
		/** Minecraft day numbers of the main world seen on this day, -1 = none. */
		public long mcFrom = -1, mcTo = -1;
		/** Pokémon battles (with Cobblemon): all, wild, against trainers, against players, won. */
		public int battles, battlesWild, battlesTrainer, battlesPlayer, battlesWon;
		/** Mobs the player killed (without Cobblemon the tally of the day). */
		public int kills;
		/** Folded up: only the head and a count. */
		public boolean folded;
		/** Creatures met on this day ("mob:creeper", "mon:kyogre"). */
		public Set<String> met = new HashSet<>();
	}

	/** A line drawn on a page: tool ("pencil", "ink", "blue", "red"), width and points (page units, x y x y ...). */
	public static final class Stroke {
		public String tool = "pencil";
		public float width = 1f;
		public List<Float> pts = new ArrayList<>();
	}

	/** Today's measurements (made when missing). */
	public static Day today() {
		return day(LocalDate.now());
	}

	public static Day day(LocalDate d) {
		if (data == null) return new Day();
		return data.dayInfo.computeIfAbsent(d.toString(), k -> new Day());
	}

	/** Measurements of a day, null when nothing was measured. */
	public static Day dayOrNull(LocalDate d) {
		return data == null ? null : data.dayInfo.get(d.toString());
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
		if (other) {
			if (dirtySince != 0 && System.currentTimeMillis() - dirtySince > 5000) save();
			return;
		}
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

	// ------------------------------------------------------------------ other books (the shelf)

	/** A journal file: its key, the world's name, how many entries, the last day written. */
	public record Book(String key, String name, int entries, String last) {}

	private static List<Book> booksCache;
	private static long booksAt;

	/** Every journal on this computer (one per world / server), newest first. */
	public static List<Book> books() {
		if (booksCache != null && System.currentTimeMillis() - booksAt < 5000) return booksCache;
		List<Book> out = new ArrayList<>();
		try (var list = Files.list(folder())) {
			for (Path f : (Iterable<Path>) list::iterator) {
				String fn = f.getFileName().toString();
				if (!fn.endsWith(".json") || fn.endsWith(".broken.json")) continue;
				String k = fn.substring(0, fn.length() - 5);
				Data d = k.equals(key) && data != null ? data : null;
				if (d == null) {
					try {
						d = GSON.fromJson(Files.readString(f), Data.class);
					} catch (Exception e) {
						continue;
					}
				}
				if (d == null || d.entries == null) continue;
				String last = "";
				for (Entry e : d.entries) if (e.day().toString().compareTo(last) > 0) last = e.day().toString();
				out.add(new Book(k, d.name == null || d.name.isEmpty() ? k : d.name, d.entries.size(), last));
			}
		} catch (Exception ignored) {
		}
		out.sort((a, b) -> b.last().compareTo(a.last()));
		booksCache = out;
		booksAt = System.currentTimeMillis();
		return out;
	}

	/** While another book is read from the shelf: the world's own one waits here, nothing is written down. */
	private static Data homeData;
	private static String homeKey;
	private static boolean other;

	public static boolean readingOther() {
		return other;
	}

	/** Opens another world's journal for reading (and writing notes) until {@link #closeOther()}. */
	public static void openOther(String k) {
		if (other) closeOther();
		if (k.equals(key)) return;
		if (data != null && dirtySince != 0) save();
		homeData = data;
		homeKey = key;
		other = true;
		key = k;
		data = load(k);
		revision++;
	}

	public static void closeOther() {
		if (!other) return;
		if (dirtySince != 0) save();
		other = false;
		data = homeData;
		key = homeKey;
		homeData = null;
		homeKey = null;
		revision++;
	}

	public static void unload() {
		if (other) closeOther();
		if (data != null && dirtySince != 0) save();
		data = null;
		key = null;
		revision++;
	}

	// ------------------------------------------------------------------ copies (one a day, the last 14 kept)

	public static final int BACKUPS = 14;

	static Path backupFolder(String k) {
		return folder().resolve("backups").resolve(k);
	}

	/** Once a day, before the journal is read: a copy of the file as it was. */
	private static void backup(String k) {
		Path f = folder().resolve(k + ".json");
		if (!Files.exists(f)) return;
		try {
			Path dir = backupFolder(k);
			Files.createDirectories(dir);
			Path t = dir.resolve(LocalDate.now() + ".json");
			if (!Files.exists(t)) Files.copy(f, t);
			prune(dir);
		} catch (Exception e) {
			PoxJournal.LOG.warn("PoxJournal: could not keep a copy of " + f, e);
		}
	}

	private static void prune(Path dir) throws java.io.IOException {
		List<Path> all = new ArrayList<>();
		try (var l = Files.list(dir)) {
			l.filter(p -> p.getFileName().toString().endsWith(".json")).forEach(all::add);
		}
		all.sort((a, b) -> b.getFileName().toString().compareTo(a.getFileName().toString()));
		for (int i = BACKUPS; i < all.size(); i++) dev.pox.poxjournal.core.PoxFiles.delete(all.get(i));
	}

	/** The copies of this journal, newest first (file names without ".json", e.g. "2026-12-09"). */
	public static List<String> backups() {
		List<String> out = new ArrayList<>();
		if (key == null) return out;
		try (var l = Files.list(backupFolder(key))) {
			l.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json")).forEach(n -> out.add(n.substring(0, n.length() - 5)));
		} catch (Exception ignored) {
		}
		out.sort(java.util.Comparator.reverseOrder());
		return out;
	}

	/** How many entries a copy holds (-1 when it cannot be read). */
	public static int backupEntries(String name) {
		try {
			Data d = GSON.fromJson(Files.readString(backupFolder(key).resolve(name + ".json")), Data.class);
			return d == null || d.entries == null ? -1 : d.entries.size();
		} catch (Exception e) {
			return -1;
		}
	}

	/** Brings a copy back; the journal as it is now is kept as a copy first ("<today>-before"). */
	public static boolean restore(String name) {
		if (data == null || key == null) return false;
		try {
			Path src = backupFolder(key).resolve(name + ".json");
			Data d = GSON.fromJson(Files.readString(src), Data.class);
			if (d == null) return false;
			save();
			Path dir = backupFolder(key);
			Files.createDirectories(dir);
			Path cur = folder().resolve(key + ".json");
			if (Files.exists(cur)) Files.copy(cur, dir.resolve(LocalDate.now() + "-before.json"), StandardCopyOption.REPLACE_EXISTING);
			data = fix(d);
			revision++;
			save();
			return true;
		} catch (Exception e) {
			PoxJournal.LOG.warn("PoxJournal: could not bring back the copy " + name, e);
			return false;
		}
	}

	private static Data load(String k) {
		backup(k);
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
		if (d.bookmarkNote == null) d.bookmarkNote = "";
		if (d.dayInfo == null) d.dayInfo = new TreeMap<>();
		else d.dayInfo = new TreeMap<>(d.dayInfo);
		for (Day x : d.dayInfo.values()) {
			if (x.name == null) x.name = "";
			if (x.route == null) x.route = new HashMap<>();
			if (x.flowers == null) x.flowers = new ArrayList<>();
			if (x.met == null) x.met = new HashSet<>();
		}
		if (d.met == null) d.met = new HashMap<>();
		if (d.dex == null) d.dex = new HashMap<>();
		if (d.expeditions == null) d.expeditions = new ArrayList<>();
		for (Expeditions.Expedition x : d.expeditions) x.fix();
		if (d.atlas == null) d.atlas = new ArrayList<>();
		for (Atlas.Piece x : d.atlas) x.fix();
		if (d.herald == null) d.herald = new HashMap<>();
		for (dev.pox.poxjournal.herald.Herald.Issue i : d.herald.values()) {
			if (i.sayings == null) i.sayings = new ArrayList<>();
			if (i.stories == null) i.stories = new ArrayList<>();
			if (i.numbers == null) i.numbers = new java.util.LinkedHashMap<>();
			if (i.lead == null) i.lead = new dev.pox.poxjournal.herald.Herald.Article();
		}
		if (d.heraldUsed == null) d.heraldUsed = new ArrayList<>();
		if (d.heraldRead == null) d.heraldRead = "";
		if (d.mainWorld == null) d.mainWorld = "";
		if (d.torn == null) d.torn = new HashSet<>();
		if (d.drawings == null) d.drawings = new HashMap<>();
		if (d.chapters == null) d.chapters = new HashMap<>();
		if (d.theme == null) d.theme = "";
		if (d.seenRare == null) d.seenRare = new HashSet<>();
		if (d.lastPage == null) d.lastPage = "";
		for (Entry e : d.entries) {
			if (e.stickers == null) e.stickers = new ArrayList<>();
			if (e.lost == null) e.lost = new ArrayList<>();
			if (e.ink == null) e.ink = "";
			if (e.tags == null) e.tags = new ArrayList<>();
			if (e.title == null) e.title = "";
			if (e.detail == null) e.detail = "";
			if (e.note == null) e.note = "";
			if (e.source == null) e.source = "";
			d.nextId = Math.max(d.nextId, e.id + 1);
		}
		Mons.joinOld(d);
		Builds.tidy(d);
		// deaths written before the journal cleaned them: no server icons, badges or own name in front
		String me = null;
		try {
			me = net.minecraft.client.MinecraftClient.getInstance().getSession().getUsername();
		} catch (Throwable ignored) {
		}
		for (Entry e : d.entries) if (e.kind() == Kind.DEATH && !e.manual) e.title = Names.deathTitle(e.title, me);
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
