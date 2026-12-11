package dev.pox.poxmap.data;

import dev.pox.poxmap.PoxMap;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.shorts.ShortArrayList;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.EmptyBlockView;
import net.minecraft.world.LightType;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 1.12.0 building details: records the outer shell of what is built and grown - every block with a side you could see,
 * with its full state (stairs with their facing, fences with their joins, glass, lanterns ...), so the map can draw it
 * with the real block models (render.DetailMesher). One 16 x 16 x 16 section per job, so a tick never waits long.
 * <p>
 * What counts as seen: a side that touches air, glass or another block you can look through, and that air is lit by
 * the sky (a window lets the daylight in, so a room behind it counts; a closed room or a cave stays dark). The End has
 * no daylight: there the air has to be joined to the open space around (looked for in a box around the section).
 * With full detail from an add-on, every open side counts.
 */
public final class Shell {
	private Shell() {}

	private record Job(long chunk, int section, boolean force) {}
	private record SecKey(long chunk, int section) {}

	private static final ArrayDeque<Job> jobs = new ArrayDeque<>();
	private static final Set<SecKey> queued = new HashSet<>();
	private static final Map<SecKey, Integer> lastPrint = new HashMap<>();
	/** Chunks whose details are not complete yet: sections still to read the first time. */
	private static final Map<Long, Integer> left = new HashMap<>();
	/** Measured cost (settings / bench). */
	public static long nanosSpent, sectionsDone, sectionsSkipped;

	public static void reset() {
		jobs.clear();
		queued.clear();
		lastPrint.clear();
		left.clear();
	}

	public static int pending() {
		return jobs.size();
	}

	private static boolean add(long k, int si, boolean force) {
		if (!queued.add(new SecKey(k, si))) return false;
		jobs.add(new Job(k, si, force));
		return true;
	}

	/** All heights of a chunk whose surface was just read (unchanged sections are skipped by their fingerprint). */
	static void enqueueChunk(WorldChunk chunk, MapChunk data) {
		long k = chunk.getPos().toLong();
		int n = chunk.getSectionArray().length, added = 0;
		for (int si = 0; si < n; si++) if (add(k, si, false)) added++;
		if (data != null && !data.detailDone && added > 0) left.merge(k, added, Integer::sum);
	}

	/** Works through the jobs for at most {@code budgetNs}. */
	static void tick(MinecraftClient mc, ClientWorld w, MapStore store, long budgetNs, boolean full) {
		long start = System.nanoTime();
		boolean endLike = !w.getDimension().hasSkyLight();
		while (!jobs.isEmpty() && System.nanoTime() - start < budgetNs) {
			Job job = jobs.poll();
			SecKey key = new SecKey(job.chunk(), job.section());
			queued.remove(key);
			int cx = ChunkPos.getPackedX(job.chunk()), cz = ChunkPos.getPackedZ(job.chunk());
			WorldChunk chunk = w.getChunkManager().getWorldChunk(cx, cz);
			if (chunk == null) { left.remove(job.chunk()); continue; }
			Region r = store.regionForWrite(cx >> 5, cz >> 5);
			if (r == null) { add(job.chunk(), job.section(), job.force()); break; }   // region still loading
			try {
				if (section(w, chunk, store, r, cx, cz, job.section(), job.force(), full, endLike, key)) store.changed(cx, cz);
			} catch (Exception e) {
				PoxMap.LOG.debug("[PoxMap] detail section skipped: " + e);
			}
			Integer l = left.get(job.chunk());
			if (l != null) {
				if (l <= 1) {
					left.remove(job.chunk());
					synchronized (r) {
						MapChunk data = r.getOrCreate(cx & 31, cz & 31);
						if (!data.detailDone) {
							if (data.detail == null) data.detail = MapChunk.Detail.EMPTY;
							data.detailDone = true;
							data.version++;
							r.version++;
						}
					}
					store.changed(cx, cz);
				} else left.put(job.chunk(), l - 1);
			}
		}
		nanosSpent += System.nanoTime() - start;
	}

	// ------------------------------------------------------------------ one section

	/** The 3 x 3 chunks around a section's chunk (null = not loaded). */
	private static final class Near {
		final WorldChunk[] ch = new WorldChunk[9];
		final int cx, cz, bottomSec, minY, maxY;
		int loadedMask;

		Near(ClientWorld w, WorldChunk middle, int cx, int cz) {
			this.cx = cx;
			this.cz = cz;
			for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
				WorldChunk c = dx == 0 && dz == 0 ? middle : w.getChunkManager().getWorldChunk(cx + dx, cz + dz);
				ch[(dz + 1) * 3 + dx + 1] = c;
				if (c != null) loadedMask |= 1 << ((dz + 1) * 3 + dx + 1);
			}
			bottomSec = middle.getBottomSectionCoord();
			minY = middle.getBottomY();
			maxY = minY + middle.getHeight();
		}

		/** State at a world position; null = its chunk is not loaded (unknown, counts as closed). */
		BlockState get(int x, int y, int z) {
			int dx = (x >> 4) - cx, dz = (z >> 4) - cz;
			if (dx < -1 || dx > 1 || dz < -1 || dz > 1) return null;
			WorldChunk c = ch[(dz + 1) * 3 + dx + 1];
			if (c == null) return null;
			if (y < minY || y >= maxY) return Blocks.AIR.getDefaultState();
			ChunkSection[] secs = c.getSectionArray();
			int si = (y >> 4) - bottomSec;
			if (si < 0 || si >= secs.length) return Blocks.AIR.getDefaultState();
			ChunkSection s = secs[si];
			if (s == null || s.isEmpty()) return Blocks.AIR.getDefaultState();
			return s.getBlockState(x & 15, y & 15, z & 15);
		}
	}

	private static final Map<BlockState, Boolean> passCache = new IdentityHashMap<>();

	/** You can look through it: air, glass, leaves, water, stairs, fences, plants ... (not a full opaque cube). */
	public static boolean passable(BlockState st) {
		if (st == null) return false;
		if (st.isAir()) return true;
		Boolean v = passCache.get(st);
		if (v == null) {
			boolean ok;
			try {
				ok = !st.isOpaqueFullCube(EmptyBlockView.INSTANCE, BlockPos.ORIGIN);
			} catch (Exception e) {
				ok = false;
			}
			v = ok;
			passCache.put(st, v);
		}
		return v;
	}

	/** Worth drawing: not air, not an invisible block (barrier, light) unless it holds water. */
	private static boolean drawn(BlockState st) {
		if (st.isAir()) return false;
		return st.getRenderType() != BlockRenderType.INVISIBLE || !st.getFluidState().isEmpty();
	}

	private static final Direction[] DIRS = Direction.values();

	private static boolean section(ClientWorld w, WorldChunk chunk, MapStore store, Region region, int cx, int cz, int si, boolean force,
			boolean full, boolean endLike, SecKey key) {
		ChunkSection[] secs = chunk.getSectionArray();
		ChunkSection sec = secs[si];
		Near near = new Near(w, chunk, cx, cz);
		int y0 = ((near.bottomSec + si) << 4);
		boolean empty = sec == null || sec.isEmpty();
		boolean sky = !full && !endLike;
		// fingerprint: the blocks, which neighbour chunks are loaded and (daylight worlds) the daylight in it
		int print = empty ? 7 : 1;
		if (!empty) for (int ly = 0; ly < 16; ly++) for (int lz = 0; lz < 16; lz++) for (int lx = 0; lx < 16; lx++)
			print = print * 31 + System.identityHashCode(sec.getBlockState(lx, ly, lz));
		print = print * 31 + near.loadedMask;
		print = print * 31 + (full ? 1 : 0);
		if (sky) print = print * 31 + skyHash(w, cx, near.bottomSec + si, cz);
		Integer old = lastPrint.get(key);
		if (!force && old != null && old == print) { sectionsSkipped++; return false; }
		if (lastPrint.size() > 400_000) lastPrint.clear();
		lastPrint.put(key, print);
		sectionsDone++;

		IntArrayList pos = new IntArrayList();
		ShortArrayList st = new ShortArrayList();
		ByteArrayList face = new ByteArrayList();
		IntArrayList epos = new IntArrayList();
		ShortArrayList est = new ShortArrayList();
		if (!empty && !(sky && dark(w, cx, near.bottomSec + si, cz))) {
			java.util.BitSet outside = endLike && !full ? flood(near, cx, cz, y0) : null;
			BlockPos.Mutable mp = new BlockPos.Mutable();
			it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<Object> light = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
			int bx = cx << 4, bz = cz << 4;
			for (int ly = 0; ly < 16; ly++) for (int lz = 0; lz < 16; lz++) for (int lx = 0; lx < 16; lx++) {
				BlockState s = sec.getBlockState(lx, ly, lz);
				if (!drawn(s)) continue;
				int x = bx + lx, y = y0 + ly, z = bz + lz;
				int mask = 0;
				for (Direction d : DIRS) {
					int nx = x + d.getOffsetX(), ny = y + d.getOffsetY(), nz = z + d.getOffsetZ();
					BlockState n = near.get(nx, ny, nz);
					if (!passable(n)) continue;
					if (n.getFluidState().isEmpty() == false && n.getBlock() == s.getBlock()) continue;   // water next to water
					boolean seen;
					if (full) seen = true;
					else if (outside != null) seen = inBox(outside, nx, ny, nz, bx, bz, y0);
					else seen = sky(w, light, mp, nx, ny, nz) >= (n.getFluidState().isEmpty() ? 1 : 9);
					if (seen) mask |= 1 << d.getId();
				}
				if (mask == 0) continue;
				int p = MapChunk.pack(lx, y, lz);
				short id = Capture.stateId(store, s);
				pos.add(p);
				st.add(id);
				face.add((byte) mask);
				if (Capture.special(s)) { epos.add(p); est.add(id); }
				if (pos.size() >= 4096) break;
			}
		}
		int[] np = pos.toIntArray();
		short[] ns = st.toShortArray();
		byte[] nf = face.toByteArray();
		int[] nep = epos.toIntArray();
		synchronized (region) {
			MapChunk data = region.getOrCreate(cx & 31, cz & 31);
			MapChunk.Detail d = data.detail == null ? MapChunk.Detail.EMPTY : data.detail;
			if (d.same(y0, y0 + 16, np, ns, nf, nep)) {
				if (data.detail == null) data.detail = d;
				return false;
			}
			data.detail = d.replace(y0, y0 + 16, np, ns, nf, nep, est.toShortArray());
			data.version++;
		}
		// the sides of the neighbouring sections that touch this one may have opened or closed
		if (old != null && old != print) {
			long k = ChunkPos.toLong(cx, cz);
			if (si > 0) add(k, si - 1, true);
			if (si + 1 < secs.length) add(k, si + 1, true);
			add(ChunkPos.toLong(cx + 1, cz), si, true);
			add(ChunkPos.toLong(cx - 1, cz), si, true);
			add(ChunkPos.toLong(cx, cz + 1), si, true);
			add(ChunkPos.toLong(cx, cz - 1), si, true);
		}
		return true;
	}

	private static final Object NO_ARRAY = new Object();

	/** Daylight at a block, read from the section's light array (kept for the job); the slow way when there is none. */
	private static int sky(ClientWorld w, it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<Object> cache, BlockPos.Mutable mp, int x, int y, int z) {
		long k = ChunkSectionPos.asLong(x >> 4, y >> 4, z >> 4);
		Object o = cache.get(k);
		if (o == null) {
			ChunkNibbleArray a = null;
			try {
				a = w.getLightingProvider().get(LightType.SKY).getLightSection(ChunkSectionPos.from(x >> 4, y >> 4, z >> 4));
			} catch (Exception ignored) {
			}
			o = a == null || a.isUninitialized() ? NO_ARRAY : a;
			cache.put(k, o);
		}
		if (o instanceof ChunkNibbleArray a) return a.get(x & 15, y & 15, z & 15);
		mp.set(x, y, z);
		return w.getLightLevel(LightType.SKY, mp);
	}

	/** Hash of the daylight stored for a section (0 = none stored). */
	private static int skyHash(ClientWorld w, int cx, int sy, int cz) {
		try {
			ChunkNibbleArray a = w.getLightingProvider().get(LightType.SKY).getLightSection(ChunkSectionPos.from(cx, sy, cz));
			if (a == null || a.isUninitialized()) return 0;
			return java.util.Arrays.hashCode(a.asByteArray());
		} catch (Exception e) {
			return 0;
		}
	}

	/** No daylight at all in this section nor the ones above and below (deep underground): nothing seen there. */
	private static boolean dark(ClientWorld w, int cx, int sy, int cz) {
		for (int d = -1; d <= 1; d++) if (!darkOne(w, cx, sy + d, cz)) return false;
		return true;
	}

	private static boolean darkOne(ClientWorld w, int cx, int sy, int cz) {
		try {
			ChunkNibbleArray a = w.getLightingProvider().get(LightType.SKY).getLightSection(ChunkSectionPos.from(cx, sy, cz));
			if (a == null || a.isUninitialized()) return false;
			for (byte b : a.asByteArray()) if (b != 0) return false;
			return true;
		} catch (Exception e) {
			return false;
		}
	}

	// ------------------------------------------------------------------ the End: air joined to the open space

	/** How far around the section the open space is looked for. */
	private static final int M = 8, S = 16 + 2 * M;

	private static boolean inBox(java.util.BitSet outside, int x, int y, int z, int bx, int bz, int y0) {
		int ix = x - (bx - M), iy = y - (y0 - M), iz = z - (bz - M);
		if (ix < 0 || iy < 0 || iz < 0 || ix >= S || iy >= S || iz >= S) return true;
		return outside.get((iy * S + iz) * S + ix);
	}

	/**
	 * Air in a box around the section that is joined to the box's sides (the open space around; rooms bigger than the
	 * box count as open). Everything else is a closed room: not seen.
	 */
	private static java.util.BitSet flood(Near near, int cx, int cz, int y0) {
		int bx = (cx << 4) - M, bz = (cz << 4) - M, by = y0 - M, n = S * S * S;
		java.util.BitSet pass = new java.util.BitSet(n), out = new java.util.BitSet(n);
		int[] queue = new int[n];
		int head = 0, tail = 0;
		for (int iy = 0; iy < S; iy++) for (int iz = 0; iz < S; iz++) for (int ix = 0; ix < S; ix++) {
			int i = (iy * S + iz) * S + ix;
			if (!passable(near.get(bx + ix, by + iy, bz + iz))) continue;
			pass.set(i);
			if (ix == 0 || iy == 0 || iz == 0 || ix == S - 1 || iy == S - 1 || iz == S - 1) {
				out.set(i);
				queue[tail++] = i;
			}
		}
		while (head < tail) {
			int i = queue[head++];
			int ix = i % S, iz = (i / S) % S, iy = i / (S * S);
			for (int d = 0; d < 6; d++) {
				int jx = ix + (d == 0 ? 1 : d == 1 ? -1 : 0), jy = iy + (d == 2 ? 1 : d == 3 ? -1 : 0), jz = iz + (d == 4 ? 1 : d == 5 ? -1 : 0);
				if (jx < 0 || jy < 0 || jz < 0 || jx >= S || jy >= S || jz >= S) continue;
				int j = (jy * S + jz) * S + jx;
				if (!pass.get(j) || out.get(j)) continue;
				out.set(j);
				queue[tail++] = j;
			}
		}
		return out;
	}
}
