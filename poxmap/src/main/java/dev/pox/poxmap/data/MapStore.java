package dev.pox.poxmap.data;

import dev.pox.poxmap.Config;
import dev.pox.poxmap.PoxMap;

import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The map that is open now (one server root, world and dimension): its regions in RAM, loaded and saved on a
 * background thread so the game never waits for the disk.
 */
public final class MapStore {
	private static volatile MapStore current;

	public final String root, worldId, dim;
	public final Path dir;
	public final Palette palette = new Palette();
	private final Map<Long, Region> regions = new ConcurrentHashMap<>();
	private final Map<Long, Boolean> loading = new ConcurrentHashMap<>();
	/** Regions that have a file (known before loading them). */
	private final Map<Long, Integer> fileChunks = new ConcurrentHashMap<>();
	private final ExecutorService io;
	private volatile boolean closed;
	private long lastSave = System.currentTimeMillis(), lastMemCheck;
	/** Grows when any region changes or arrives from disk (the renderer looks for new work then). */
	public volatile int changes;

	private MapStore(String root, String worldId, String dim, Path dir) {
		this.root = root;
		this.worldId = worldId;
		this.dim = dim;
		this.dir = dir;
		this.io = Executors.newSingleThreadExecutor(r -> {
			Thread t = new Thread(r, "PoxMap disk");
			t.setDaemon(true);
			t.setPriority(Thread.MIN_PRIORITY + 1);
			return t;
		});
		palette.load(dir.resolve("palette.txt"));
		try (DirectoryStream<Path> ds = Files.exists(dir) ? Files.newDirectoryStream(dir, "r.*.pxm") : null) {
			if (ds != null) for (Path p : ds) {
				int[] rc = regionOf(p.getFileName().toString());
				if (rc != null) fileChunks.put(key(rc[0], rc[1]), -1);
			}
		} catch (Exception e) {
			PoxMap.LOG.warn("[PoxMap] map folder could not be listed: " + e);
		}
		readStats();
	}

	public static MapStore current() {
		return current;
	}

	/** Opens a map (closing the one before, which is saved in the background). */
	public static synchronized MapStore open(String root, String worldId, String dim) {
		MapStore c = current;
		if (c != null && c.root.equals(root) && c.worldId.equals(worldId) && c.dim.equals(dim)) return c;
		if (c != null) c.close();
		Path dir = WorldKey.base().resolve(root).resolve(dim).resolve(worldId);
		current = new MapStore(root, worldId, dim, dir);
		PoxMap.LOG.info("[PoxMap] map " + dir);
		return current;
	}

	public static synchronized void closeCurrent() {
		if (current != null) current.close();
		current = null;
	}

	static long key(int rx, int rz) {
		return ((long) rx << 32) ^ (rz & 0xFFFFFFFFL);
	}

	private static int[] regionOf(String name) {
		try {
			String[] p = name.split("\\.");
			if (p.length != 4) return null;
			return new int[] {Integer.parseInt(p[1]), Integer.parseInt(p[2])};
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private Path file(int rx, int rz) {
		return dir.resolve("r." + rx + "." + rz + ".pxm");
	}

	/** True when this region has data (in RAM or on disk). */
	public boolean hasRegion(int rx, int rz) {
		long k = key(rx, rz);
		return regions.containsKey(k) || fileChunks.containsKey(k);
	}

	/** Region if it is in RAM; otherwise its loading is started (if it has a file) and null is returned. */
	public Region region(int rx, int rz) {
		long k = key(rx, rz);
		Region r = regions.get(k);
		if (r != null) {
			r.lastUse = System.nanoTime();
			return r;
		}
		if (fileChunks.containsKey(k) && !closed && loading.putIfAbsent(k, Boolean.TRUE) == null) {
			io.execute(() -> {
				try {
					Region loaded = Region.read(file(rx, rz), rx, rz);
					regions.putIfAbsent(k, loaded);
				} catch (Exception e) {
					PoxMap.LOG.warn("[PoxMap] region " + rx + "," + rz + " could not be read, it starts empty: " + e);
					regions.putIfAbsent(k, new Region(rx, rz));
				} finally {
					loading.remove(k);
					changes++;
				}
			});
		}
		return null;
	}

	/** Region to write into: in RAM, a new one (no file yet), or null while its file is still loading. */
	public Region regionForWrite(int rx, int rz) {
		Region r = region(rx, rz);
		if (r != null) return r;
		long k = key(rx, rz);
		if (fileChunks.containsKey(k)) return null;
		Region n = new Region(rx, rz);
		Region old = regions.putIfAbsent(k, n);
		return old != null ? old : n;
	}

	/** Chunk to write into, or null while its region is loading. Call {@link #changed} after writing. */
	public MapChunk chunkForWrite(int cx, int cz) {
		Region r = regionForWrite(cx >> 5, cz >> 5);
		return r == null ? null : r.getOrCreate(cx & 31, cz & 31);
	}

	public void changed(int cx, int cz) {
		Region r = regions.get(key(cx >> 5, cz >> 5));
		if (r != null) r.version++;
		changes++;
	}

	/** Chunk for reading (null = not known or not loaded yet). */
	public MapChunk chunk(int cx, int cz) {
		Region r = region(cx >> 5, cz >> 5);
		return r == null ? null : r.get(cx & 31, cz & 31);
	}

	public List<Region> loadedRegions() {
		return new ArrayList<>(regions.values());
	}

	/** Explored chunks (all regions, the ones on disk from the last count). */
	public int chunkTotal() {
		int n = 0;
		for (Map.Entry<Long, Integer> e : fileChunks.entrySet()) {
			Region r = regions.get(e.getKey());
			n += r != null ? r.chunkCount() : Math.max(0, e.getValue());
		}
		for (Map.Entry<Long, Region> e : regions.entrySet()) if (!fileChunks.containsKey(e.getKey())) n += e.getValue().chunkCount();
		return n;
	}

	/** Region coordinates of everything that is known. */
	public List<long[]> allRegions() {
		List<long[]> out = new ArrayList<>();
		java.util.Set<Long> seen = new java.util.HashSet<>();
		for (Long k : fileChunks.keySet()) if (seen.add(k)) out.add(new long[] {k >> 32, (int) (long) k});
		for (Long k : regions.keySet()) if (seen.add(k)) out.add(new long[] {k >> 32, (int) (long) k});
		return out;
	}

	// ------------------------------------------------------------------ saving, memory

	/** Called every tick: saves changed regions every 20 s and frees RAM above the limit. */
	public void tick() {
		long now = System.currentTimeMillis();
		if (now - lastSave > 20_000) {
			lastSave = now;
			saveDirty();
		}
		if (now - lastMemCheck < 2000) return;
		lastMemCheck = now;
		long limit = Config.get().memoryMb * 1024L * 1024L;
		long used = 0;
		List<Region> list = loadedRegions();
		for (Region r : list) used += r.bytes();
		if (used <= limit || list.size() <= 4) return;
		list.sort((a, b) -> Long.compare(a.lastUse, b.lastUse));
		for (Region r : list) {
			if (used <= limit * 0.8 || regions.size() <= 4) break;
			if (System.nanoTime() - r.lastUse < 5_000_000_000L) continue;   // used in the last 5 s
			long k = key(r.rx, r.rz);
			if (r.dirty()) save(r);
			regions.remove(k);
			used -= r.bytes();
		}
	}

	private void save(Region r) {
		MapChunk[] copy = r.snapshot();
		long k = key(r.rx, r.rz);
		Path f = file(r.rx, r.rz);
		fileChunks.put(k, Region.count(copy));
		io.execute(() -> {
			try {
				Region.writeFile(f, Region.pack(copy));
			} catch (Exception e) {
				PoxMap.LOG.warn("[PoxMap] region " + r.rx + "," + r.rz + " could not be saved: " + e);
			}
		});
	}

	public void saveDirty() {
		for (Region r : loadedRegions()) if (r.dirty()) save(r);
		Path pal = dir.resolve("palette.txt");
		io.execute(() -> palette.saveIfDirty(pal));
		io.execute(this::writeStats);
	}

	private void close() {
		if (closed) return;
		saveDirty();
		closed = true;
		io.shutdown();
	}

	/** Waits for the disk thread (game closing). */
	public static void shutdown() {
		MapStore c = current;
		if (c == null) return;
		c.close();
		try {
			c.io.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS);
		} catch (InterruptedException ignored) {
		}
	}

	private void readStats() {
		try {
			Path f = dir.resolve("stats.txt");
			if (!Files.exists(f)) return;
			for (String l : Files.readAllLines(f, StandardCharsets.UTF_8)) {
				String[] p = l.trim().split(" ");
				if (p.length != 3) continue;
				long k = key(Integer.parseInt(p[0]), Integer.parseInt(p[1]));
				if (fileChunks.containsKey(k)) fileChunks.put(k, Integer.parseInt(p[2]));
			}
		} catch (Exception ignored) {
		}
	}

	private void writeStats() {
		try {
			StringBuilder sb = new StringBuilder();
			for (Map.Entry<Long, Integer> e : fileChunks.entrySet())
				sb.append(e.getKey() >> 32).append(' ').append((int) (long) e.getKey()).append(' ').append(e.getValue()).append('\n');
			Files.createDirectories(dir);
			Files.writeString(dir.resolve("stats.txt"), sb.toString());
		} catch (Exception ignored) {
		}
	}

	/** Used RAM in MB (for the settings / status). */
	public double ramMb() {
		long b = 0;
		for (Region r : loadedRegions()) b += r.bytes();
		return b / (1024.0 * 1024.0);
	}
}
