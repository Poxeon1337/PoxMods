package dev.pox.poxbattle.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.pox.poxbattle.PoxBattle;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.render.Plushes;
import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.CRC32;

/**
 * Tells when the loaded resources (the server's pack) brought new or changed looks: every Pokemon look (the normal
 * one and each skin) and every plush gets a fingerprint of its model id and the bytes of its textures. The
 * fingerprints seen so far are kept in config/poxbattle/textures.json; a look that was never seen is "new", one whose
 * fingerprint differs is "changed". Both go into a dated list (when each was found); it is a history,
 * kept without a time limit, and "unseen" are the ones found since the player last opened it.
 * The first check only remembers what is there (nothing is reported), and looks that are missing for a while (no
 * server pack loaded) are not forgotten.
 */
public final class Textures {
	private Textures() {}
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	/** Only when more than this share of all looks is new at once is it a first look at a pack (remembered silently). */
	private static final double FIRST_LOOK_SHARE = 0.5;
	/** Test bench: check outside a server too (the bench plays offline with the pack as a normal resource pack). */
	public static boolean anywhere;

	public static final class Store {
		/** key -> the fingerprints seen for it, comma-separated (newest last). Keys: "mon|Species|skin aspect" ("" = normal look), "plush|base|variant|color". */
		public Map<String, String> seen = new HashMap<>();
		/** key -> "new" or "changed", in the order found. */
		public LinkedHashMap<String, String> fresh = new LinkedHashMap<>();
		/** False while the player has not been told about the fresh looks yet. */
		public boolean told = true;
		/** key -> when it was found (ms). */
		public Map<String, Long> when = new HashMap<>();
		/** When the player last opened the list. */
		public long opened;
	}

	/** The list keeps everything (owner 2027-01-02: no time limit); KEEP_MAX only guards the file size. */
	public static final int KEEP_MAX = 100000;
	/** Fingerprints remembered per look (its states without and with the server's pack, and earlier versions). */
	private static final int KEEP_PRINTS = 6;

	/** One look of the list, with the time it was found. */
	public record Entry(String key, boolean plush, boolean changed, String species, String skin, String variant, String color, long when) {}

	private static Store store;
	private static volatile int generation = 1, checked = 0;
	private static volatile boolean running;

	private static Path file() { return PoxBattle.dir().resolve("textures.json"); }

	private static synchronized Store get() {
		if (store != null) return store;
		try {
			if (Files.exists(file())) store = GSON.fromJson(Files.readString(file()), Store.class);
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: textures.json unreadable ({})", e.toString());
		}
		if (store == null) store = new Store();
		if (store.seen == null) store.seen = new HashMap<>();
		if (store.fresh == null) store.fresh = new LinkedHashMap<>();
		if (store.when == null) store.when = new HashMap<>();
		// lists from before the dates: the day the file was last written (that was the check that found them)
		long fileTime = System.currentTimeMillis();
		try { if (Files.exists(file())) fileTime = Files.getLastModifiedTime(file()).toMillis(); } catch (Exception ignored) {}
		for (String k : store.fresh.keySet()) store.when.putIfAbsent(k, fileTime);
		return store;
	}

	private static synchronized void save() {
		try {
			Files.createDirectories(PoxBattle.dir());
			Files.writeString(file(), GSON.toJson(get()));
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: could not save textures.json ({})", e.toString());
		}
	}

	/** The resources were loaded again (game start, a server's pack): check again at the next chance. */
	public static void resourcesReloaded() {
		generation++;
		Plushes.reset();
	}

	/** Number of looks in the list (new or changed, all kept). */
	public static synchronized int freshCount() { return get().fresh.size(); }

	public static synchronized long lastOpened() { return get().opened; }

	/** How many were found since the player last opened the list. */
	public static synchronized int unseenCount() {
		Store s = get();
		int n = 0;
		for (String k : s.fresh.keySet()) if (s.when.getOrDefault(k, 0L) > s.opened) n++;
		return n;
	}

	/** The player opened the list: what is in it now counts as seen (it stays in the list). */
	public static synchronized void opened() {
		Store s = get();
		if (unseenCount() == 0 && s.told) return;
		s.opened = System.currentTimeMillis();
		s.told = true;
		save();
	}

	/** Drops only the oldest beyond {@link #KEEP_MAX} (nothing expires by age). */
	private static void prune(Store s) {
		if (s.fresh.size() > KEEP_MAX) {
			List<String> keys = new ArrayList<>(s.fresh.keySet());
			keys.sort(Comparator.comparingLong(k -> s.when.getOrDefault(k, 0L)));
			for (int i = 0; i < keys.size() - KEEP_MAX; i++) s.fresh.remove(keys.get(i));
		}
		s.when.keySet().retainAll(s.fresh.keySet());
	}

	/** True once after a check found something the player has not been told about. */
	public static synchronized boolean takeNews() {
		Store s = get();
		if (s.told || s.fresh.isEmpty()) return false;
		s.told = true;
		save();
		return true;
	}

	/** Short text of what is fresh: "12 new skins, 3 changed, 2 new plushies". */
	public static synchronized String summary() {
		int ns = 0, cs = 0, np = 0, cp = 0;
		long since = get().opened;
		for (Entry e : fresh()) {
			if (e.when() <= since) continue;   // only what the player has not looked at yet
			if (e.plush()) { if (e.changed()) cp++; else np++; }
			else if (e.changed()) cs++; else ns++;
		}
		List<String> parts = new ArrayList<>();
		if (ns > 0) parts.add(ns + (ns == 1 ? " new skin" : " new skins"));
		if (cs > 0) parts.add(cs + (cs == 1 ? " changed skin" : " changed skins"));
		if (np > 0) parts.add(np + (np == 1 ? " new plush" : " new plushies"));
		if (cp > 0) parts.add(cp + (cp == 1 ? " changed plush" : " changed plushies"));
		return String.join(", ", parts);
	}

	public static synchronized List<Entry> fresh() {
		List<Entry> out = new ArrayList<>();
		for (Map.Entry<String, String> e : get().fresh.entrySet()) {
			String[] k = e.getKey().split("\\|", -1);
			boolean changed = e.getValue().equals("changed");
			long w = get().when.getOrDefault(e.getKey(), 0L);
			if (k[0].equals("mon") && k.length >= 3) {
				// entries of a Pokemon that is no longer listed, or of a look its form no longer has, are left out
				if (Data.get().isBondHolder(k[1])) continue;
				if (!k[2].isEmpty() && Data.get().isBondForm(k[1]) && !Models.skins(k[1]).contains(k[2])) continue;
				out.add(new Entry(e.getKey(), false, changed, k[1], k[2], "", "", w));
			}
			else if (k[0].equals("plush") && k.length >= 4) out.add(new Entry(e.getKey(), true, changed, k[1], "", k[2], k[3], w));
		}
		return out;
	}

	/** Empties the list (test bench; the game keeps it as a history). */
	public static synchronized void markAllSeen() {
		get().fresh.clear();
		get().when.clear();
		get().told = true;
		save();
	}

	public static synchronized void markSeen(String key) {
		if (get().fresh.remove(key) != null) save();
	}

	/**
	 * Checks the loaded resources once per resource reload (call from the client thread when the Pokemon data is
	 * loaded). The looks are collected here; their textures are read on a background thread. onDone runs on the
	 * client thread when something new was found.
	 */
	public static void check(Runnable onDone) {
		if (running || checked == generation || !Data.get().loaded()) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		// Only on a server, with its pack loaded: in a single player world or the menus the looks are the game's
		// own files (other or missing textures), which reported hundreds of looks as new and pushed the history out.
		if (!anywhere && (mc.getNetworkHandler() == null || mc.isInSingleplayer())) return;
		int gen = generation;
		running = true;
		// what each look is made of (model id, texture ids)
		Map<String, Set<String>> looks = new LinkedHashMap<>();
		try {
			for (Data.Species sp : Data.get().species)
				for (Map.Entry<String, Set<String>> e : Models.lookFiles(sp.name()).entrySet())
					looks.put("mon|" + sp.name() + "|" + e.getKey(), e.getValue());
			for (Plushes.Plush p : Plushes.all()) {
				List<String> colors = new ArrayList<>(p.colors());
				if (!colors.contains("")) colors.add(0, "");
				for (String c : colors)
					looks.put("plush|" + p.base() + "|" + p.variant() + "|" + c, new TreeSet<>(List.of("model:" + p.model(), p.texture(c).toString())));
			}
		} catch (Throwable t) {
			PoxBattle.LOG.warn("PoxBattle: looks not readable ({})", t.toString());
			running = false;
			checked = gen;
			return;
		}
		ResourceManager rm = mc.getResourceManager();
		Thread th = new Thread(() -> {
			try {
				Map<String, String> crc = new HashMap<>();
				Map<String, String> now = new LinkedHashMap<>();
				for (Map.Entry<String, Set<String>> e : looks.entrySet()) {
					StringBuilder b = new StringBuilder();
					boolean any = false;
					for (String f : e.getValue()) {
						if (f.startsWith("model:")) { b.append(f).append(';'); continue; }
						String c = crc.computeIfAbsent(f, id -> crcOf(rm, id));
						if (!c.isEmpty()) any = true;
						b.append(f).append('=').append(c).append(';');
					}
					if (any) now.put(e.getKey(), Integer.toHexString(b.toString().hashCode()));   // looks without a texture file are not there
				}
				if (gen != generation) return;   // loaded again meanwhile: the next check counts
				boolean news = apply(now);
				checked = gen;
				if (news && onDone != null) mc.execute(onDone);
			} catch (Throwable t) {
				PoxBattle.LOG.warn("PoxBattle: texture check failed ({})", t.toString());
				checked = gen;
			} finally {
				running = false;
			}
		}, "PoxBattle textures");
		th.setDaemon(true);
		th.setPriority(Thread.MIN_PRIORITY);
		th.start();
	}

	private static String crcOf(ResourceManager rm, String id) {
		try {
			Optional<Resource> r = rm.getResource(Identifier.of(id));
			if (r.isEmpty()) return "";
			CRC32 c = new CRC32();
			try (InputStream in = r.get().getInputStream()) {
				byte[] buf = new byte[8192];
				for (int n; (n = in.read(buf)) > 0; ) c.update(buf, 0, n);
			}
			return Long.toHexString(c.getValue());
		} catch (Throwable t) {
			return "";
		}
	}

	/** Compares with what was seen; true when new or changed looks were found. */
	private static synchronized boolean apply(Map<String, String> now) {
		Store s = get();
		boolean first = s.seen.isEmpty();
		List<String> neu = new ArrayList<>(), changed = new ArrayList<>();
		for (Map.Entry<String, String> e : now.entrySet()) {
			String old = s.seen.get(e.getKey()), fp = e.getValue();
			if (old == null) { neu.add(e.getKey()); s.seen.put(e.getKey(), fp); continue; }
			// A look can have more than one right fingerprint: before joining the server the game shows its own
			// files and forms, on the server the pack's. Each one is remembered; only a fingerprint that was never
			// seen for this look is a change (so the same textures are not reported again every session).
			List<String> known = new ArrayList<>(Arrays.asList(old.split(",")));
			if (known.contains(fp)) continue;
			changed.add(e.getKey());
			known.add(fp);
			while (known.size() > KEEP_PRINTS) known.remove(0);
			s.seen.put(e.getKey(), String.join(",", known));
		}
		if (neu.isEmpty() && changed.isEmpty()) return false;
		boolean report = !first && neu.size() <= now.size() * FIRST_LOOK_SHARE;
		if (report) {
			long t = System.currentTimeMillis();
			for (String k : neu) { s.fresh.put(k, "new"); s.when.put(k, t); }
			for (String k : changed) { if (!"new".equals(s.fresh.get(k))) s.fresh.put(k, "changed"); s.when.put(k, t); }
			s.told = false;
			prune(s);
		}
		save();
		PoxBattle.LOG.info("PoxBattle: textures checked, {} new, {} changed{}", neu.size(), changed.size(), report ? "" : " (remembered silently)");
		return report;
	}

	/** Test bench: forgets some seen looks and changes others, so the next check reports them. */
	public static synchronized String benchForget() {
		Store s = get();
		List<String> keys = new ArrayList<>(s.seen.keySet());
		Collections.sort(keys);
		int n = 0, c = 0;
		for (String k : keys) {
			boolean skin = k.startsWith("mon|") && !k.endsWith("|");
			if (skin && k.contains("|halloween") && n < 9) { s.seen.remove(k); n++; }
			else if (skin && k.contains("|molten") && c < 4) { s.seen.put(k, "x"); c++; }
			else if (k.startsWith("plush|Gengar") || k.startsWith("plush|gengar")) { s.seen.remove(k); }
		}
		s.fresh.clear();
		checked = 0;
		return "seen " + keys.size() + ", forgot " + n + ", changed " + c;
	}

	public static boolean benchIdle() { return !running && checked == generation; }
}
