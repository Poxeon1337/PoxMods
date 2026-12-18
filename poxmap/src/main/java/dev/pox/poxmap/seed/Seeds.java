package dev.pox.poxmap.seed;

import dev.pox.poxmap.Config;
import dev.pox.poxmap.PoxMap;
import dev.pox.poxmap.data.MapStore;
import dev.pox.poxmap.data.WorldKey;
import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.structure.StructureSet;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.biome.Biome;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * 1.13.0: biomes and structures from the world's seed. Which seed (your own world: the real one; a server: typed in
 * by you or given by another mod), the background work that works the world out ({@link SeedWorld}), what is ready
 * (biome tiles, structure starts), the search and the check against the real world.
 * <p>
 * Without a seed nothing is shown or worked out.
 */
public final class Seeds {
	private Seeds() {}

	// ------------------------------------------------------------------ which seed

	/** Where the seed came from. */
	public enum Source { NONE, OWN_WORLD, TYPED, FROM_MOD }

	private static String fileFor;
	private static Long typed;
	private static volatile Long fromMod;

	/** The file of the map world the player is in (per server and world, not per dimension). */
	private static Path file() {
		MapStore s = MapStore.current();
		if (s == null) return null;
		return WorldKey.base().resolve(s.root).resolve("seed_" + s.worldId + ".txt");
	}

	private static void readTyped() {
		Path f = file();
		String k = f == null ? null : f.toString();
		if (k == null ? fileFor == null : k.equals(fileFor)) return;
		fileFor = k;
		typed = null;
		if (f == null || !Files.exists(f)) return;
		try {
			for (String l : Files.readAllLines(f, StandardCharsets.UTF_8)) {
				String[] p = l.trim().split("=", 2);
				if (p.length != 2) continue;
				switch (p[0]) {
					case "seed" -> typed = Long.parseLong(p[1].trim());
					default -> { }
				}
			}
		} catch (Exception e) {
			PoxMap.LOG.warn("[PoxMap] seed file could not be read: " + e);
		}
	}

	private static void writeFile() {
		Path f = file();
		if (f == null) return;
		try {
			if (typed == null) {
				Files.deleteIfExists(f);
				return;
			}
			Files.createDirectories(f.getParent());
			Files.writeString(f, "seed=" + typed + "\n", StandardCharsets.UTF_8);
		} catch (Exception e) {
			PoxMap.LOG.warn("[PoxMap] seed file could not be saved: " + e);
		}
	}

	/** Typed in by the player for this server / world (null takes it away). */
	public static void setTyped(Long seed) {
		readTyped();
		if (seed == null ? typed == null : seed.equals(typed)) return;
		typed = seed;
		writeFile();
	}

	public static Long typed() {
		readTyped();
		return typed;
	}

	/** Another mod knows the seed of the world the player is in now (null: not any more). */
	public static void offerFromMod(Long seed) {
		fromMod = seed;
	}

	/** What another mod gave through the shared code. */
	private static Long modSeed() {
		if (fromMod != null) return fromMod;
		try {
			return dev.pox.poxmap.core.PoxWorld.offeredSeed();
		} catch (Throwable t) {
			return null;
		}
	}

	public static Source source() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.getServer() != null && mc.world != null) return Source.OWN_WORLD;
		readTyped();
		if (typed != null) return Source.TYPED;
		if (Config.get().seedFromMods && modSeed() != null) return Source.FROM_MOD;
		return Source.NONE;
	}

	/** The seed in use, or null (then nothing of this is shown). */
	public static Long seed() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.getServer() != null && mc.world != null) {
			try {
				return mc.getServer().getOverworld().getSeed();
			} catch (Throwable ignored) {
			}
		}
		readTyped();
		if (typed != null) return typed;
		if (Config.get().seedFromMods) return modSeed();
		return null;
	}

	/** Does the seed fit the hash every server sends on join? (null = cannot tell) */
	public static Boolean fitsHash(long seed) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return null;
		try {
			for (java.lang.reflect.Field f : net.minecraft.world.biome.source.BiomeAccess.class.getDeclaredFields()) {
				if (f.getType() != long.class || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
				f.setAccessible(true);
				long h = f.getLong(mc.world.getBiomeAccess());
				if (h == 0) return null;
				return h == net.minecraft.world.biome.source.BiomeAccess.hashSeed(seed);
			}
		} catch (Throwable ignored) {
		}
		return null;
	}

	// ------------------------------------------------------------------ the worked-out world

	private static volatile SeedWorld world;
	private static volatile Long loading;
	private static volatile String state = "";
	private static volatile Long failedSeed;
	private static volatile long failedAt;
	/** Grows with every new result (the overlay redraws its caches then). */
	public static final AtomicInteger version = new AtomicInteger();

	/** Short state for the settings ("" when ready or off). */
	public static String state() {
		return state;
	}

	/** True when biomes and structures can be shown (seed known and the switch on). */
	public static boolean active() {
		return (Config.get().seedBiomes || Config.get().seedStructures) && seed() != null;
	}

	/** The worked-out world for the seed in use; starts working it out when needed (null until ready). */
	public static SeedWorld ready() {
		Long s = seed();
		if (s == null) return null;
		SeedWorld w = world;
		if (w != null && w.seed == s) return w;
		if (s.equals(loading)) return null;
		// a seed whose world could not be worked out (worldgen of mods it cannot read) is not tried again every frame
		// (owner's log 2026-12-18: the failure with its long trace every 2 s made the log 100 MB); again after 10 min
		if (s.equals(failedSeed) && System.currentTimeMillis() - failedAt < 600_000L) return null;
		loading = s;
		state = "Working out the world from the seed...";
		clearCaches();
		Thread t = new Thread(() -> {
			try {
				SeedWorld nw = SeedWorld.load(s);
				if (s.equals(loading)) {
					world = nw;
					state = "";
					version.incrementAndGet();
				}
			} catch (Throwable e) {
				if (!s.equals(failedSeed)) PoxMap.LOG.warn("[PoxMap] seed world failed: " + e);
				failedSeed = s;
				failedAt = System.currentTimeMillis();
				state = "Could not work out the world: " + e.getClass().getSimpleName();
			} finally {
				if (s.equals(loading)) loading = null;
			}
		}, "PoxMap seed load");
		t.setDaemon(true);
		t.start();
		return null;
	}

	private static void clearCaches() {
		tiles.clear();
		regions.clear();
		ringCache.clear();
		jobs.clear();
		queued.clear();
	}

	/** Another world or dimension: what came from other mods and the seed file are looked up again (the worked-out
	 * world stays while the seed is the same). */
	public static void reset() {
		fromMod = null;
		fileFor = null;
	}

	// ------------------------------------------------------------------ background work

	/** A piece of work; {@code key} keeps the same work from being asked for twice. */
	private record Job(String key, Runnable work) implements Runnable {
		@Override
		public void run() {
			try {
				work.run();
			} finally {
				if (key != null) queued.remove(key);
			}
		}
	}

	private static final LinkedBlockingDeque<Job> jobs = new LinkedBlockingDeque<>();
	private static final Set<String> queued = ConcurrentHashMap.newKeySet();
	private static boolean started;
	private static int failures;
	/** Jobs waiting (bench). */
	public static int waiting() {
		return jobs.size();
	}

	private static synchronized void startWorkers() {
		if (started) return;
		started = true;
		int n = Math.max(1, Math.min(3, Runtime.getRuntime().availableProcessors() / 3));
		for (int i = 0; i < n; i++) {
			Thread t = new Thread(() -> {
				while (true) {
					try {
						jobs.takeFirst().run();
					} catch (InterruptedException e) {
						return;
					} catch (Throwable e) {
						if (failures++ < 5) PoxMap.LOG.warn("[PoxMap] seed job failed", e);
					}
				}
			}, "PoxMap seed " + i);
			t.setDaemon(true);
			t.setPriority(Thread.MIN_PRIORITY + 1);
			t.start();
		}
	}

	/** Newest first (the part of the map being looked at now); the oldest requests fall off (asked again if needed). */
	private static void submit(String key, Runnable r) {
		if (!queued.add(key)) return;
		startWorkers();
		jobs.addFirst(new Job(key, r));
		while (jobs.size() > 800) {
			Job old = jobs.pollLast();
			if (old == null) break;
			if (old.key() != null) queued.remove(old.key());
			else { jobs.addLast(old); break; }
		}
	}

	private static void submitNow(Runnable r) {
		startWorkers();
		jobs.addFirst(new Job(null, r));
	}

	private static void submitLater(Runnable r) {
		startWorkers();
		jobs.addLast(new Job(null, r));
	}

	// ------------------------------------------------------------------ biome tiles

	/** Biomes of 256 x 256 blocks, one per 8 x 8 blocks. */
	public static final int TILE = 256, CELL = 8, CELLS = TILE / CELL;

	public static final class Tile {
		public final short[] ids = new short[CELLS * CELLS];
	}

	private static final Map<String, Map<Long, Tile>> tiles = new ConcurrentHashMap<>();
	private static final List<String> biomeNames = new ArrayList<>();
	private static final Map<String, Short> biomeIndex = new HashMap<>();
	private static final List<Integer> biomeColors = new ArrayList<>();

	private static synchronized short index(RegistryEntry<Biome> b) {
		String id = SeedWorld.id(b);
		Short i = biomeIndex.get(id);
		if (i != null) return i;
		short n = (short) biomeNames.size();
		biomeNames.add(id);
		biomeColors.add(BiomeLook.color(id, b.value()));
		biomeIndex.put(id, n);
		return n;
	}

	public static synchronized String biomeId(int index) {
		return index >= 0 && index < biomeNames.size() ? biomeNames.get(index) : "?";
	}

	public static synchronized int biomeColor(int index) {
		return index >= 0 && index < biomeColors.size() ? biomeColors.get(index) : 0x808080;
	}

	private static long tkey(int tx, int tz) {
		return ((long) tx << 32) ^ (tz & 0xFFFFFFFFL);
	}

	/** The tile if ready; otherwise it is asked for (null). */
	public static Tile tile(String dim, int tx, int tz) {
		SeedWorld w = ready();
		if (w == null) return null;
		Map<Long, Tile> m = tiles.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());
		Tile t = m.get(tkey(tx, tz));
		if (t != null) return t;
		SeedWorld.Dim d = w.dim(dim);
		if (d == null) return null;
		submit("t" + dim + tx + "," + tz, () -> {
			if (world != w || m.containsKey(tkey(tx, tz))) return;
			m.put(tkey(tx, tz), makeTile(w, d, tx, tz));
			if (m.size() > 6000) m.clear();
			version.incrementAndGet();
		});
		return null;
	}

	/** A tile worked out right here (bench: how long one takes). */
	public static Tile tileNow(String dim, int tx, int tz) {
		SeedWorld w = world;
		SeedWorld.Dim d = w == null ? null : w.dim(dim);
		return d == null ? null : makeTile(w, d, tx, tz);
	}

	/** Fast biome lookups for one frame (one dimension): the last tile is kept, missing tiles are asked for. */
	public static final class Lookup {
		private final SeedWorld w;
		private final SeedWorld.Dim d;
		private final String dim;
		private final Map<Long, Tile> m;
		private long lastKey = Long.MIN_VALUE;
		private Tile last;
		private int asked;

		Lookup(SeedWorld w, SeedWorld.Dim d, String dim, Map<Long, Tile> m) {
			this.w = w;
			this.d = d;
			this.dim = dim;
			this.m = m;
		}

		/** A whole tile, or null while it is worked out (then it is asked for). */
		public Tile tile(int tx, int tz) {
			long k = tkey(tx, tz);
			Tile t = m.get(k);
			if (t == null && asked++ < 64) {
				submit("t" + dim + tx + "," + tz, () -> {
					if (world != w || m.containsKey(k)) return;
					m.put(k, makeTile(w, d, tx, tz));
					if (m.size() > 6000) m.clear();
					version.incrementAndGet();
				});
			}
			return t;
		}

		/** Biome index at a block, -1 while its tile is not ready. */
		public int at(int x, int z) {
			int tx = Math.floorDiv(x, TILE), tz = Math.floorDiv(z, TILE);
			long k = tkey(tx, tz);
			Tile t;
			if (k == lastKey) t = last;
			else {
				t = m.get(k);
				lastKey = k;
				last = t;
				if (t == null && asked++ < 64) {
					submit("t" + dim + tx + "," + tz, () -> {
						if (world != w || m.containsKey(k)) return;
						m.put(k, makeTile(w, d, tx, tz));
						if (m.size() > 6000) m.clear();
						version.incrementAndGet();
					});
				}
			}
			if (t == null) return -1;
			return t.ids[(Math.floorMod(z, TILE) / CELL) * CELLS + Math.floorMod(x, TILE) / CELL];
		}
	}

	/** A lookup for this frame, or null when there is nothing to show yet. */
	public static Lookup lookup(String dim) {
		SeedWorld w = ready();
		if (w == null) return null;
		SeedWorld.Dim d = w.dim(dim);
		if (d == null) return null;
		return new Lookup(w, d, dim, tiles.computeIfAbsent(dim, k -> new ConcurrentHashMap<>()));
	}

	/** Biome index at a block from the ready tiles (-1 = not ready). */
	public static int biomeAt(String dim, int x, int z) {
		Tile t = tile(dim, Math.floorDiv(x, TILE), Math.floorDiv(z, TILE));
		if (t == null) return -1;
		int cx = Math.floorMod(x, TILE) / CELL, cz = Math.floorMod(z, TILE) / CELL;
		return t.ids[cz * CELLS + cx];
	}

	private static Tile makeTile(SeedWorld w, SeedWorld.Dim d, int tx, int tz) {
		Tile t = new Tile();
		for (int cz = 0; cz < CELLS; cz++) for (int cx = 0; cx < CELLS; cx++) {
			int x = tx * TILE + cx * CELL + CELL / 2, z = tz * TILE + cz * CELL + CELL / 2;
			t.ids[cz * CELLS + cx] = index(surfaceBiome(w, d, x, z));
		}
		return t;
	}

	/**
	 * The biome you see on the ground. Taken at sea level first (fast); where that gives a cave biome (under high
	 * land), again at the real ground height.
	 */
	static RegistryEntry<Biome> surfaceBiome(SeedWorld w, SeedWorld.Dim d, int x, int z) {
		if (!d.surfaceHeights) return w.biome(d, x, 64, z);
		RegistryEntry<Biome> b = w.biome(d, x, 63, z);
		if (cave(SeedWorld.id(b))) b = w.biome(d, x, w.ground(d, x, z), z);
		return b;
	}

	static boolean cave(String id) {
		return id.contains("cave") || id.contains("deep_dark") || id.contains("underground");
	}

	// ------------------------------------------------------------------ structures

	/** A structure start, ready to show. */
	public record Mark(SeedWorld.Found f, int kind, String name, String variant) {}

	private static final Map<String, Object> regions = new ConcurrentHashMap<>();
	private static final Map<String, List<Mark>> ringCache = new ConcurrentHashMap<>();
	private static final Object NONE = new Object();

	/** Sets that are not worth a mark (there are too many of them, or they are always under ground). */
	static boolean skipped(String setId) {
		return setId.contains("mineshaft") || setId.contains("buried_treasure") || setId.contains("nether_fossil");
	}

	/** Structure starts within the block area (those ready now; the rest is asked for). */
	public static List<Mark> structures(String dim, int x0, int z0, int x1, int z1) {
		List<Mark> out = new ArrayList<>();
		SeedWorld w = ready();
		if (w == null) return out;
		SeedWorld.Dim d = w.dim(dim);
		if (d == null) return out;
		int cx0 = x0 >> 4, cz0 = z0 >> 4, cx1 = x1 >> 4, cz1 = z1 >> 4;
		for (RegistryEntry<StructureSet> s : w.sets(d)) {
			String sid = SeedWorld.setId(s);
			if (skipped(sid)) continue;
			int sp = SeedWorld.spacing(s);
			if (sp <= 0) {
				for (Mark m : rings(w, d, s, sid)) {
					SeedWorld.Found f = m.f();
					if (f.x() >= x0 && f.x() <= x1 && f.z() >= z0 && f.z() <= z1) out.add(m);
				}
				continue;
			}
			int rx0 = Math.floorDiv(cx0, sp), rz0 = Math.floorDiv(cz0, sp), rx1 = Math.floorDiv(cx1, sp), rz1 = Math.floorDiv(cz1, sp);
			if ((long) (rx1 - rx0 + 1) * (rz1 - rz0 + 1) > 4000) continue;   // too far out to ask for all
			for (int rz = rz0; rz <= rz1; rz++) for (int rx = rx0; rx <= rx1; rx++) {
				Object o = region(w, d, s, sid, rx, rz);
				if (o instanceof Mark m) out.add(m);
			}
		}
		return out;
	}

	private static Object region(SeedWorld w, SeedWorld.Dim d, RegistryEntry<StructureSet> s, String sid, int rx, int rz) {
		String key = d.id + "|" + sid + "|" + rx + "|" + rz;
		Object o = regions.get(key);
		if (o != null) return o;
		submit("s" + key, () -> {
			if (world != w || regions.containsKey(key)) return;
			SeedWorld.Found f = w.inRegion(d, s, rx, rz);
			regions.put(key, f == null ? NONE : mark(f));
			if (regions.size() > 200_000) regions.clear();
			version.incrementAndGet();
		});
		return null;
	}

	private static List<Mark> rings(SeedWorld w, SeedWorld.Dim d, RegistryEntry<StructureSet> s, String sid) {
		String key = d.id + "|" + sid;
		List<Mark> l = ringCache.get(key);
		if (l != null) return l;
		submit("r" + key, () -> {
			if (world != w || ringCache.containsKey(key)) return;
			List<Mark> out = new ArrayList<>();
			for (ChunkPos p : w.rings(d, s)) {
				SeedWorld.Found f = w.at(d, s, p);
				if (f == null) f = new SeedWorld.Found(s.value().structures().get(0).structure().getKey().map(k -> k.getValue().toString()).orElse("?"),
					sid, p.getCenterX(), 0, p.getCenterZ(), "?");
				out.add(mark(f));
			}
			ringCache.put(key, out);
			version.incrementAndGet();
		});
		return List.of();
	}

	static Mark mark(SeedWorld.Found f) {
		String path = f.structure().contains(":") ? f.structure().substring(f.structure().indexOf(':') + 1) : f.structure();
		int kind = Kinds.kindOf(path);
		return new Mark(f, kind, Kinds.name(kind, path), Kinds.variant(path));
	}

	// ------------------------------------------------------------------ search

	/** One search result. */
	public record Hit(String name, String detail, int x, int y, int z, double dist, int kind, boolean seen) {}

	/**
	 * Nearest structures of the chosen kinds (names) around (x, z), up to {@code radius} blocks: works out what is
	 * missing on the background threads and calls {@code done} on the client thread.
	 */
	public static void findStructures(String dim, Set<String> names, int x, int z, int radius, int limit, Consumer<List<Hit>> done) {
		SeedWorld w = ready();
		if (w == null) return;
		SeedWorld.Dim d = w.dim(dim);
		if (d == null) return;
		MapStore store = MapStore.current();
		submitNow(() -> {
			List<Hit> top = nearest(w, d, store, names, x, z, radius, limit);
			MinecraftClient.getInstance().execute(() -> done.accept(top));
		});
	}

	/** {@link #findStructures} worked out right here (bench; slow on a first call). */
	public static List<Hit> findStructuresNow(String dim, Set<String> names, int x, int z, int radius, int limit) {
		SeedWorld w = world;
		SeedWorld.Dim d = w == null ? null : w.dim(dim);
		return d == null ? List.of() : nearest(w, d, MapStore.current(), names, x, z, radius, limit);
	}

	private record Cand(RegistryEntry<StructureSet> set, String sid, int rx, int rz, double minDist) {}

	/** Nearest first: regions are looked at in the order of their distance; it stops once nothing nearer can come. */
	private static List<Hit> nearest(SeedWorld w, SeedWorld.Dim d, MapStore store, Set<String> names, int x, int z, int radius, int limit) {
		List<Hit> hits = new ArrayList<>();
		List<Cand> cands = new ArrayList<>();
		for (RegistryEntry<StructureSet> s : w.sets(d)) {
			String sid = SeedWorld.setId(s);
			if (skipped(sid) || !anyNamed(s, names)) continue;
			int sp = SeedWorld.spacing(s);
			if (sp <= 0) {
				for (ChunkPos p : w.rings(d, s)) {
					SeedWorld.Found f = w.at(d, s, p);
					if (f != null) addHit(hits, mark(f), names, x, z, radius, store);
				}
				continue;
			}
			int r = (int) Math.ceil(radius / 16.0 / sp) + 1, rx0 = Math.floorDiv(x >> 4, sp), rz0 = Math.floorDiv(z >> 4, sp);
			int size = sp * 16;
			for (int rz = rz0 - r; rz <= rz0 + r; rz++) for (int rx = rx0 - r; rx <= rx0 + r; rx++) {
				double bx0 = rx * (double) size, bz0 = rz * (double) size;
				double dx = Math.max(0, Math.max(bx0 - x, x - (bx0 + size))), dz = Math.max(0, Math.max(bz0 - z, z - (bz0 + size)));
				double md = Math.hypot(dx, dz);
				if (md <= radius) cands.add(new Cand(s, sid, rx, rz, md));
			}
		}
		cands.sort(Comparator.comparingDouble(Cand::minDist));
		hits.sort(Comparator.comparingDouble(Hit::dist));
		for (Cand c : cands) {
			if (hits.size() >= limit && c.minDist() > hits.get(limit - 1).dist()) break;
			String key = d.id + "|" + c.sid() + "|" + c.rx() + "|" + c.rz();
			Object o = regions.get(key);
			if (o == null) {
				SeedWorld.Found f = w.inRegion(d, c.set(), c.rx(), c.rz());
				o = f == null ? NONE : mark(f);
				regions.put(key, o);
			}
			if (o instanceof Mark m && addHit(hits, m, names, x, z, radius, store)) hits.sort(Comparator.comparingDouble(Hit::dist));
		}
		version.incrementAndGet();
		return new ArrayList<>(hits.subList(0, Math.min(limit, hits.size())));
	}

	private static boolean addHit(List<Hit> hits, Mark m, Set<String> names, int x, int z, int radius, MapStore store) {
		if (!names.contains(m.name())) return false;
		double dist = Math.hypot(m.f().x() - x, m.f().z() - z);
		if (dist > radius) return false;
		boolean seen = store != null && store.chunk(m.f().x() >> 4, m.f().z() >> 4) != null;
		hits.add(new Hit(m.name(), m.variant(), m.f().x(), m.f().y(), m.f().z(), dist, m.kind(), seen));
		return true;
	}

	private static String path(RegistryEntry<StructureSet> s) {
		var l = s.value().structures();
		if (l.isEmpty()) return "?";
		String id = l.get(0).structure().getKey().map(k -> k.getValue().toString()).orElse("?");
		return id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
	}

	private static boolean anyNamed(RegistryEntry<StructureSet> s, Set<String> names) {
		for (StructureSet.WeightedEntry e : s.value().structures()) {
			String id = e.structure().getKey().map(k -> k.getValue().toString()).orElse("?");
			String p = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
			if (names.contains(Kinds.name(Kinds.kindOf(p), p))) return true;
		}
		return false;
	}

	/** The structure names this world can have (for the search list), most common first as the game lists them. */
	public static List<String> structureNames(String dim) {
		SeedWorld w = world;
		List<String> out = new ArrayList<>();
		if (w == null) return out;
		SeedWorld.Dim d = w.dim(dim);
		if (d == null) return out;
		for (RegistryEntry<StructureSet> s : w.sets(d)) {
			if (skipped(SeedWorld.setId(s))) continue;
			for (StructureSet.WeightedEntry e : s.value().structures()) {
				String id = e.structure().getKey().map(k -> k.getValue().toString()).orElse("?");
				String p = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
				String n = Kinds.name(Kinds.kindOf(p), p);
				if (!out.contains(n)) out.add(n);
			}
		}
		// the well-known kinds in their usual order (villages first), a mod's after them
		out.sort(Comparator.comparingInt((String n) -> Kinds.order(n)).thenComparing(n -> n));
		return out;
	}

	/** Nearest spots of a biome (name or id contains the text), searched outwards in rings up to {@code radius}. */
	public static void findBiome(String dim, String text, int x, int z, int radius, int limit, Consumer<List<Hit>> done) {
		SeedWorld w = ready();
		if (w == null || text == null || text.isBlank()) return;
		SeedWorld.Dim d = w.dim(dim);
		if (d == null) return;
		String q = text.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
		submitNow(() -> {
			List<Hit> hits = new ArrayList<>();
			Set<String> foundBiomes = new java.util.HashSet<>();
			int step = 32;
			// rings outwards; each biome once, the nearest spot of it
			outer:
			for (int r = 0; r <= radius; r += step) {
				int n = Math.max(1, (int) (2 * Math.PI * r / step));
				for (int i = 0; i < n; i++) {
					double a = 2 * Math.PI * i / n;
					int bx = x + (int) Math.round(Math.cos(a) * r), bz = z + (int) Math.round(Math.sin(a) * r);
					RegistryEntry<Biome> b = surfaceBiome(w, d, bx, bz);
					String id = SeedWorld.id(b);
					String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
					if (!path.contains(q) && !BiomeLook.name(id).toLowerCase(Locale.ROOT).replace(' ', '_').contains(q)) continue;
					if (!foundBiomes.add(id)) continue;
					hits.add(new Hit(BiomeLook.name(id), "biome", bx, 64, bz, r, -1, false));
					if (hits.size() >= limit) break outer;
				}
			}
			MinecraftClient.getInstance().execute(() -> done.accept(hits));
		});
	}

	// ------------------------------------------------------------------ the check against the real world

	/** Counts of the check, for one seed (worked out again each session: chunks come in quickly). */
	private static volatile int checked, matched;
	private static volatile long countsFor;
	private static final Set<Long> checkedChunks = ConcurrentHashMap.newKeySet();

	public static int checked() {
		return checked;
	}

	public static int matched() {
		return matched;
	}

	/** Percent of the checked spots where the biome fits (-1 = not enough checked yet). */
	public static int fitPercent() {
		Long s = seed();
		if (s == null || s != countsFor) return -1;
		return checked < 8 ? -1 : (int) Math.round(100.0 * matched / checked);
	}

	/**
	 * The real biome the server sent for a chunk (client thread, when the map reads a chunk): compared with the one
	 * worked out from the seed on a background thread.
	 */
	public static void observe(String dim, int x, int y, int z, String realBiome) {
		if (!Config.get().seedCheck) return;
		SeedWorld w = ready();
		if (w == null) return;
		SeedWorld.Dim d = w.dim(dim);
		if (d == null) return;
		if (countsFor != w.seed) {
			countsFor = w.seed;
			checked = matched = 0;
			checkedChunks.clear();
		}
		long ck = ((long) (x >> 4) << 32) ^ ((z >> 4) & 0xFFFFFFFFL);
		if (!checkedChunks.add(ck)) return;
		if (checkedChunks.size() > 200_000) checkedChunks.clear();
		submitLater(() -> {
			if (world != w) return;
			String pred = SeedWorld.id(w.biome(d, x, y, z));
			if (countsFor != w.seed) return;
			checked++;
			if (pred.equals(realBiome)) matched++;
		});
	}
}
