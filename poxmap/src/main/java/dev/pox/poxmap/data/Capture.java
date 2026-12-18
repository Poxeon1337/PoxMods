package dev.pox.poxmap.data;

import dev.pox.poxmap.PoxMap;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.MapColor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Records the surface of loaded chunks: per column only the top block (and how deep water is above the ground).
 * Nothing below the surface is read for the map, so it never shows hidden blocks. Dimensions with a ceiling (Nether)
 * get no surface (it would be the bedrock roof); there the cave layer shows what you saw.
 */
public final class Capture {
	private Capture() {}

	private static final ArrayDeque<Long> queue = new ArrayDeque<>();
	/** Full detail: section parts (chunk key, section index, quarter) still to read for the cave layer. */
	private static final ArrayDeque<long[]> sections = new ArrayDeque<>();
	private static final Set<Long> queued = new HashSet<>();
	/** 1.9.8: section parts already waiting (no second copy of the same job). */
	private static final Set<SecKey> sectionsQueued = new HashSet<>();
	/** 1.9.8: block fingerprint of each section part when it was last read (unchanged parts are not read again). */
	private static final Map<SecKey, Integer> lastPrint = new HashMap<>();

	private record SecKey(long chunk, int section, int part) {}
	private static final Map<Block, Short> ids = new IdentityHashMap<>();
	private static MapStore idsFor;
	private static int tickCount;
	/** Measured cost (for the bench / status): chunks done and nanoseconds spent. */
	public static long chunksDone, nanosSpent;

	public static void reset() {
		queue.clear();
		sections.clear();
		queued.clear();
		sectionsQueued.clear();
		lastPrint.clear();
		ids.clear();
		idsFor = null;
		stateIds.clear();
		stateIdsFor = null;
		Shell.reset();
		dev.pox.poxmap.seed.Seeds.reset();
	}

	public static void enqueue(int cx, int cz) {
		long k = ChunkPos.toLong(cx, cz);
		if (queued.add(k)) queue.add(k);
	}

	private static void addSection(long k, int si, int part) {
		if (sectionsQueued.add(new SecKey(k, si, part))) sections.add(new long[] {k, si, part});
	}

	/** All chunks the client has around the player (after the map changed, e.g. world found by spawn point). */
	public static void enqueueLoaded(ClientWorld w, BlockPos center, int radius) {
		int pcx = center.getX() >> 4, pcz = center.getZ() >> 4;
		for (int dz = -radius; dz <= radius; dz++)
			for (int dx = -radius; dx <= radius; dx++)
				if (w.getChunkManager().getWorldChunk(pcx + dx, pcz + dz) != null) enqueue(pcx + dx, pcz + dz);
	}

	public static int pending() {
		return queue.size() + sections.size() + Shell.pending();
	}

	/** Works through the queue for at most {@code budgetNs}; re-reads the chunks around the player now and then. */
	public static void tick(MinecraftClient mc, MapStore store, long budgetNs) {
		ClientWorld w = mc.world;
		if (w == null || mc.player == null) return;
		if (++tickCount % 40 == 0) {
			int pcx = mc.player.getBlockX() >> 4, pcz = mc.player.getBlockZ() >> 4;
			for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) enqueue(pcx + dx, pcz + dz);
		}
		boolean ceiling = w.getDimension().hasCeiling();
		boolean full = dev.pox.poxmap.Config.get().fullDetail();
		if (ceiling && !full) {
			queue.clear();
			queued.clear();
			return;
		}
		long start = System.nanoTime();
		int tries = queue.size();
		while (!queue.isEmpty() && tries-- > 0 && System.nanoTime() - start < budgetNs) {
			long k = queue.poll();
			int cx = ChunkPos.getPackedX(k), cz = ChunkPos.getPackedZ(k);
			WorldChunk chunk = w.getChunkManager().getWorldChunk(cx, cz);
			if (chunk == null) { queued.remove(k); continue; }
			Region r = store.regionForWrite(cx >> 5, cz >> 5);
			if (r == null) { queue.add(k); continue; }   // region still loading: later
			queued.remove(k);
			try {
				if (!ceiling && surface(w, chunk, store, r, cx, cz)) store.changed(cx, cz);
				// 1.12.0: the building details of the chunk (unchanged sections are skipped by their fingerprint)
				if (dev.pox.poxmap.Config.get().recordDetail && (!ceiling || full)) Shell.enqueueChunk(chunk, r.get(cx & 31, cz & 31));
				// 1.13.0: the real biome against the one worked out from the seed
				if (!ceiling && dev.pox.poxmap.Config.get().seedCheck) {
					MapChunk md = r.get(cx & 31, cz & 31);
					short hh = md == null ? MapChunk.NONE : md.height[8 * 16 + 8];
					if (hh != MapChunk.NONE) {
						int bx = (cx << 4) + 8, bz = (cz << 4) + 8;
						String real = w.getBiome(new net.minecraft.util.math.BlockPos(bx, hh, bz)).getKey().map(rk -> rk.getValue().toString()).orElse("?");
						dev.pox.poxmap.seed.Seeds.observe(w.getRegistryKey().getValue().toString(), bx, hh, bz, real);
					}
				}
				// 1.9.8: a part waits only once; unchanged parts are skipped by their fingerprint (see unchanged)
				if (full) for (int si = 0; si < chunk.getSectionArray().length; si++)
					if (!chunk.getSectionArray()[si].isEmpty()) for (int part = 0; part < 4; part++) addSection(k, si, part);
				chunksDone++;
			} catch (Exception e) {
				PoxMap.LOG.debug("[PoxMap] chunk " + cx + "," + cz + " skipped: " + e);
			}
		}
		// full detail: the cave layer from every open block face, one 16 x 16 x 16 section at a time
		long fullBudget = Math.max(budgetNs / 4, budgetNs - (System.nanoTime() - start));
		long fstart = System.nanoTime();
		while (full && !sections.isEmpty() && System.nanoTime() - fstart < fullBudget) {
			long[] job = sections.poll();
			sectionsQueued.remove(new SecKey(job[0], (int) job[1], (int) job[2]));
			int cx = ChunkPos.getPackedX(job[0]), cz = ChunkPos.getPackedZ(job[0]);
			WorldChunk chunk = w.getChunkManager().getWorldChunk(cx, cz);
			if (chunk == null) continue;
			Region r = store.regionForWrite(cx >> 5, cz >> 5);
			if (r == null) { addSection(job[0], (int) job[1], (int) job[2]); break; }
			SecKey key = new SecKey(job[0], (int) job[1], (int) job[2]);
			if (unchanged(chunk, key)) continue;
			try {
				if (fullSection(mc, w, chunk, store, r, cx, cz, (int) job[1], (int) job[2], ceiling, key)) store.changed(cx, cz);
			} catch (Exception e) {
				PoxMap.LOG.debug("[PoxMap] section skipped: " + e);
			}
		}
		if (dev.pox.poxmap.Config.get().recordDetail) {
			long left = budgetNs - (System.nanoTime() - start);
			Shell.tick(mc, w, store, Math.max(budgetNs / 5, left), full);
		}
		if (!full) {
			sections.clear();
			sectionsQueued.clear();
			lastPrint.clear();
		}
		nanosSpent += System.nanoTime() - start;
	}

	/**
	 * 1.9.8: true when the blocks of this section part are the same as when it was last read (the regular re-read
	 * round the player, or a chunk the client loads again): nothing to do. The fingerprint is cheap next to the read
	 * itself (no neighbour lookups). Forgotten for all parts when too many are remembered.
	 */
	private static boolean unchanged(WorldChunk chunk, SecKey key) {
		Integer old = lastPrint.get(key);
		if (old == null) return false;   // never read: the read itself remembers the fingerprint (no extra pass)
		ChunkSection sec = chunk.getSectionArray()[key.section()];
		int h = 1;
		for (int ly = 0; ly < 4; ly++) for (int lz = 0; lz < 16; lz++) for (int lx = 0; lx < 16; lx++)
			h = h * 31 + System.identityHashCode(sec.getBlockState(lx, key.part() * 4 + ly, lz));
		if (old == h) return true;
		lastPrint.remove(key);
		return false;
	}

	private static void remember(SecKey key, int print) {
		if (lastPrint.size() > 400_000) lastPrint.clear();
		lastPrint.put(key, print);
	}

	static short blockId(MapStore store, Block b) {
		if (idsFor != store) { ids.clear(); idsFor = store; }
		Short s = ids.get(b);
		if (s == null) {
			s = store.palette.id(Registries.BLOCK.getId(b).toString());
			ids.put(b, s);
		}
		return s;
	}

	/** Colour of a block as seen from above: biome tint for grass, leaves and water, else its map colour. */
	static int color(MinecraftClient mc, ClientWorld w, BlockState st, BlockPos pos) {
		int tint = -1;
		try {
			tint = mc.getBlockColors().getColor(st, w, pos, 0);
		} catch (Exception ignored) {
		}
		if (tint != -1) return tint & 0xFFFFFF;
		MapColor mc2 = st.getMapColor(w, pos);
		int c = mc2 == null ? 0 : mc2.color;
		return c == 0 ? 0x7F7F7F : c;
	}

	/** True for blocks the surface stands on (solid or liquid); grass, flowers, torches ... are looked through. */
	static boolean ground(BlockState st) {
		return !st.isAir() && (st.blocksMovement() || !st.getFluidState().isEmpty());
	}

	private static final Map<BlockState, Boolean> visibleCache = new IdentityHashMap<>();

	/**
	 * 1.4.0: every block you see on the map, also without collision (End portal and gateway, carpets, rails, pressure
	 * plates, slabs ...). Left out: plants and snow you walk through (replaceable) and small things (torches, buttons,
	 * flowers, levers: less than 40 % of the block's floor covered), there the ground below shows.
	 */
	public static boolean visible(BlockState st) {
		if (st.isAir()) return false;
		if (special(st)) return false;
		if (st.blocksMovement() || !st.getFluidState().isEmpty()) return true;
		Boolean v = visibleCache.get(st);
		if (v == null) {
			boolean ok = false;
			try {
				if (!st.isReplaceable()) {
					var shape = st.getOutlineShape(net.minecraft.world.EmptyBlockView.INSTANCE, BlockPos.ORIGIN);
					if (!shape.isEmpty()) {
						var box = shape.getBoundingBox();
						ok = (box.maxX - box.minX) * (box.maxZ - box.minZ) >= 0.4;
					}
				}
			} catch (Exception ignored) {
			}
			v = ok;
			visibleCache.put(st, v);
		}
		return v;
	}

	private static final Map<BlockState, Boolean> specialCache = new IdentityHashMap<>();

	/**
	 * 1.5.0: blocks Minecraft draws with a block entity renderer instead of a block model (chests, shulker boxes, beds,
	 * signs, banners, skulls, decorated pots ...). They are recorded on their own with their full state and drawn on the
	 * map with Minecraft's own renderer (render.Entities); the surface below them is the block they stand on.
	 */
	public static boolean special(BlockState st) {
		Boolean v = specialCache.get(st);
		if (v == null) {
			boolean ok = false;
			try {
				if (st.hasBlockEntity() && st.getRenderType() != net.minecraft.block.BlockRenderType.MODEL) {
					String id = Registries.BLOCK.getId(st.getBlock()).toString();
					ok = !id.equals("minecraft:end_portal") && !id.equals("minecraft:end_gateway") && !id.equals("minecraft:moving_piston");
				}
			} catch (Exception ignored) {
			}
			v = ok;
			specialCache.put(st, v);
		}
		return v;
	}

	private static final Map<BlockState, Short> stateIds = new IdentityHashMap<>();
	private static MapStore stateIdsFor;

	/** Palette id of a full block state ("minecraft:chest[facing=north,type=left,waterlogged=false]"). */
	static short stateId(MapStore store, BlockState st) {
		if (stateIdsFor != store) { stateIds.clear(); stateIdsFor = store; }
		Short s = stateIds.get(st);
		if (s == null) {
			s = store.palette.id(net.minecraft.command.argument.BlockArgumentParser.stringifyBlockState(st));
			stateIds.put(st, s);
		}
		return s;
	}

	private static BlockState at(ChunkSection[] secs, int bottomSec, int lx, int y, int lz) {
		int si = (y >> 4) - bottomSec;
		if (si < 0 || si >= secs.length) return null;
		ChunkSection s = secs[si];
		if (s == null || s.isEmpty()) return null;
		return s.getBlockState(lx, y & 15, lz);
	}

	/** How far below the top a second layer is looked for (clean mode; full detail: the whole column). */
	private static final int LAYER_DEPTH = 64;
	/** Sky light a gap needs to count as open to the outside. */
	static final int GAP_LIGHT = 1;

	private static boolean surface(ClientWorld w, WorldChunk chunk, MapStore store, Region region, int cx, int cz) {
		MinecraftClient mc = MinecraftClient.getInstance();
		ChunkSection[] secs = chunk.getSectionArray();
		int bottomSec = chunk.getBottomSectionCoord();
		int top = chunk.getHighestNonEmptySection();
		if (top < 0) {
			// nothing left in the whole chunk: forget what was there (1.4.3)
			boolean cleared = false;
			synchronized (region) {
				MapChunk old = region.get(cx & 31, cz & 31);
				if (old != null) {
					for (int i = 0; i < 256; i++) cleared |= old.clear(i);
					if (cleared) old.version++;
				}
			}
			return cleared;
		}
		int topY = ((bottomSec + top) << 4) + 15, minY = chunk.getBottomY();
		// the End: no sky light, no ceiling - a big gap there is open space
		boolean endLike = !w.getDimension().hasSkyLight() && !w.getDimension().hasCeiling();
		BlockPos.Mutable pos = new BlockPos.Mutable();
		boolean changed = false;
		synchronized (region) {
			MapChunk mcData = region.getOrCreate(cx & 31, cz & 31);
			it.unimi.dsi.fastutil.ints.IntArrayList entPos = new it.unimi.dsi.fastutil.ints.IntArrayList();
			it.unimi.dsi.fastutil.shorts.ShortArrayList entSt = new it.unimi.dsi.fastutil.shorts.ShortArrayList();
			java.util.Map<Integer, java.util.BitSet> reach = new java.util.HashMap<>();
			for (int lz = 0; lz < 16; lz++) for (int lx = 0; lx < 16; lx++) {
				int i = (lz << 4) | lx;
				int wx = (cx << 4) + lx, wz = (cz << 4) + lz;
				int waterTop = Integer.MIN_VALUE, gy = Integer.MIN_VALUE;
				BlockState waterSt = null, groundSt = null;
				for (int y = topY; y >= minY; y--) {
					int si = (y >> 4) - bottomSec;
					if (si < 0 || si >= secs.length) continue;
					ChunkSection s = secs[si];
					if (s == null || s.isEmpty()) { y = ((y >> 4) << 4); continue; }
					BlockState st = s.getBlockState(lx, y & 15, lz);
					if (special(st)) { addEnt(store, entPos, entSt, lx, y, lz, st); continue; }
					if (!visible(st)) continue;
					if (st.getFluidState().isIn(FluidTags.WATER) && !st.blocksMovement()) {
						if (waterTop == Integer.MIN_VALUE) { waterTop = y; waterSt = st; }
						if (waterTop - y > 32) break;   // deep water: the ground is not shown
						continue;
					}
					gy = y;
					groundSt = st;
					break;
				}
				if (waterTop == Integer.MIN_VALUE && groundSt == null) {
					// the column is empty now (blocks taken away over the void): the old surface goes (1.4.3)
					changed |= mcData.clear(i);
					continue;
				}
				int topSurface = waterTop != Integer.MIN_VALUE ? waterTop : gy;
				// lowest block of the column: above the world's floor = the column floats over the void
				int lowest = Integer.MIN_VALUE;
				for (int y = minY; y <= topSurface; y++) {
					int si = (y >> 4) - bottomSec;
					if (si < 0 || si >= secs.length) continue;
					ChunkSection s = secs[si];
					if (s == null || s.isEmpty()) { y = ((y >> 4) << 4) + 15; continue; }
					if (visible(s.getBlockState(lx, y & 15, lz))) { lowest = y; break; }
				}
				boolean floats = lowest > minY + 4;
				// walk down from the top: the top body ends at the first open gap; below it lies the second layer.
				// A gap counts when it is open to the outside (daylight reaches into it; in the End 12+ blocks of
				// space). Closed spaces cannot be seen from above anyway; with full detail they come in through the
				// cave layer (cut view).
				short under = MapChunk.NONE, h2 = MapChunk.NONE, bot2 = MapChunk.NONE, blk2 = 0;
				int col2 = 0;
				BlockState st2 = null;
				int stop = endLike ? Math.max(minY, lowest) : Math.max(Math.max(minY, lowest), topSurface - LAYER_DEPTH);
				int last = topSurface, gap = 0;
				boolean ended = false;
				int gapEnts = 0;   // block entities in the current gap (entPos / entSt tail)
				for (int y = topSurface - 1; y >= stop; y--) {
					BlockState st = at(secs, bottomSec, lx, y, lz);
					boolean solid = st != null && visible(st);
					if (!solid) {
						if (st != null && special(st) && entPos.size() < 4096) { addEnt(store, entPos, entSt, lx, y, lz, st); gapEnts++; }
						gap++;
						continue;
					}
					if (gap > 0 && waterTop == Integer.MIN_VALUE && gapCounts(w, cx, cz, wx, y + 1, wz, gap, endLike, pos, reach)) {
						under = (short) last;
						h2 = (short) y;
						st2 = st;
						ended = true;
						break;
					}
					// a closed gap: the block entities in it are not seen
					for (; gapEnts > 0; gapEnts--) { entPos.removeInt(entPos.size() - 1); entSt.removeShort(entSt.size() - 1); }
					last = y;
					gap = 0;
				}
				if (!ended) for (; gapEnts > 0; gapEnts--) { entPos.removeInt(entPos.size() - 1); entSt.removeShort(entSt.size() - 1); }
				if (!ended) {
					if (floats) under = (short) last;   // floating, no second layer: the body ends at its lowest block
				} else {
					// the second layer's own underside (when it floats too)
					int last2 = h2, gap2 = 0;
					for (int y = h2 - 1; y >= Math.max(minY, lowest); y--) {
						BlockState st = at(secs, bottomSec, lx, y, lz);
						if (st != null && visible(st)) { last2 = y; gap2 = 0; }
						else if (++gap2 >= 12) break;
					}
					bot2 = floats || last2 > minY + 4 ? (short) last2 : MapChunk.NONE;
					pos.set(wx, h2, wz);
					blk2 = blockId(store, st2.getBlock());
					col2 = color(mc, w, st2, pos);
				}
				short underBlk = 0;
				int underCol = 0;
				if (under != MapChunk.NONE) {
					// the underside is seen from below: its block and colour draw the lower walls
					BlockState us = at(secs, bottomSec, lx, under, lz);
					if (us != null) {
						pos.set(wx, under, wz);
						underBlk = blockId(store, us.getBlock());
						underCol = color(mc, w, us, pos);
					}
				}
				// the first other block under the top block (1.6.0): walls show the top block only that far
				// and the next other block under that run (1.6.1: glass on a rim of end stone bricks on blackstone)
				short midBlk = 0, baseBlk = 0;
				int midCol = 0, baseCol = 0;
				byte midDepth = 0, baseDepth = 0;
				if (waterTop == Integer.MIN_VALUE && groundSt != null) {
					net.minecraft.block.Block run = groundSt.getBlock();
					for (int y = gy - 1; y >= Math.max(minY, gy - 48); y--) {
						BlockState st = at(secs, bottomSec, lx, y, lz);
						if (st == null || !visible(st)) break;
						if (st.getBlock() == run) continue;
						pos.set(wx, y, wz);
						if (midDepth == 0) {
							midBlk = blockId(store, st.getBlock());
							midCol = color(mc, w, st, pos);
							midDepth = (byte) Math.min(127, gy - y);
							run = st.getBlock();
							if (gy - y > 24) break;
						} else {
							baseBlk = blockId(store, st.getBlock());
							baseCol = color(mc, w, st, pos);
							baseDepth = (byte) Math.min(127, gy - y);
							break;
						}
					}
				}
				short h;
				int col;
				short blk;
				byte depth;
				if (waterTop != Integer.MIN_VALUE) {
					pos.set(wx, waterTop, wz);
					int water = color(mc, w, waterSt, pos);
					int d = groundSt == null ? 32 : waterTop - gy;
					int floor = water;
					if (groundSt != null) { pos.set(wx, gy, wz); floor = color(mc, w, groundSt, pos); }
					float f = Math.min(1f, 0.45f + d * 0.06f);
					col = mix(floor, water, f);
					h = (short) waterTop;
					blk = blockId(store, waterSt.getBlock());
					depth = (byte) Math.min(127, Math.max(1, d));
				} else {
					pos.set(wx, gy, wz);
					col = color(mc, w, groundSt, pos);
					h = (short) gy;
					blk = blockId(store, groundSt.getBlock());
					depth = 0;
				}
				if (mcData.height[i] != h || mcData.color[i] != col || mcData.block[i] != blk || mcData.water[i] != depth
					|| mcData.bottom[i] != under || mcData.underBlock[i] != underBlk || mcData.underColor[i] != underCol
					|| mcData.height2[i] != h2 || mcData.block2[i] != blk2 || mcData.color2[i] != col2 || mcData.bottom2[i] != bot2
					|| mcData.midDepth[i] != midDepth || mcData.midBlock[i] != midBlk || mcData.midColor[i] != midCol
					|| mcData.baseDepth[i] != baseDepth || mcData.baseBlock[i] != baseBlk || mcData.baseColor[i] != baseCol) {
					mcData.baseDepth[i] = baseDepth;
					mcData.baseBlock[i] = baseBlk;
					mcData.baseColor[i] = baseCol;
					mcData.midDepth[i] = midDepth;
					mcData.midBlock[i] = midBlk;
					mcData.midColor[i] = midCol;
					mcData.bottom[i] = under;
					mcData.underBlock[i] = underBlk;
					mcData.underColor[i] = underCol;
					mcData.height[i] = h;
					mcData.color[i] = col;
					mcData.block[i] = blk;
					mcData.water[i] = depth;
					mcData.height2[i] = h2;
					mcData.block2[i] = blk2;
					mcData.color2[i] = col2;
					mcData.bottom2[i] = bot2;
					changed = true;
				}
			}
			changed |= mcData.setEntities(entPos.toIntArray(), entSt.toShortArray());
			if (changed) mcData.version++;
		}
		return changed;
	}

	private static void addEnt(MapStore store, it.unimi.dsi.fastutil.ints.IntArrayList pos, it.unimi.dsi.fastutil.shorts.ShortArrayList st,
			int lx, int y, int lz, BlockState state) {
		if (pos.size() >= 4096) return;
		pos.add(MapChunk.pack(lx, y, lz));
		st.add(stateId(store, state));
	}

	/**
	 * Full detail (asked for by an add-on): every block below the surface with an open side (air, water, see-through
	 * block next to it) goes into the cave layer - all caves and buildings of the loaded chunks, not only seen ones.
	 * The old cave entries of that part are replaced. One call does a quarter of a section (4 block layers), so a tick
	 * never waits long.
	 */
	private static boolean fullSection(MinecraftClient mc, ClientWorld w, WorldChunk chunk, MapStore store, Region region, int cx, int cz,
			int si, int part, boolean ceiling, SecKey key) {
		ChunkSection[] secs = chunk.getSectionArray();
		int bottomSec = chunk.getBottomSectionCoord();
		ChunkSection sec = secs[si];
		int y0 = ((bottomSec + si) << 4) + part * 4;
		BlockPos.Mutable pos = new BlockPos.Mutable();
		java.util.List<int[]> found = new java.util.ArrayList<>();
		MapChunk data;
		synchronized (region) { data = region.getOrCreate(cx & 31, cz & 31); }
		int print = 1;   // 1.9.8: fingerprint of the part, same order as unchanged()
		for (int ly = 0; ly < 4; ly++) for (int lz = 0; lz < 16; lz++) for (int lx = 0; lx < 16; lx++) {
			BlockState st = sec.getBlockState(lx, part * 4 + ly, lz);
			print = print * 31 + System.identityHashCode(st);
			if (!visible(st) || CaveScan.seeThrough(st)) continue;
			int y = y0 + ly, i = (lz << 4) | lx;
			if (!ceiling && data.height[i] != MapChunk.NONE && y >= data.height[i]) continue;   // the surface shows that
			if (open(w, secs, bottomSec, cx, cz, lx, y, lz, pos)) found.add(new int[] {lx, y, lz});
		}
		remember(key, print);
		boolean changed = false;
		synchronized (region) {
			for (int k = data.caveCount - 1; k >= 0; k--) {
				int py = MapChunk.py(data.cavePos[k]);
				if (py >= y0 && py < y0 + 4) changed |= data.removeCave(k);
			}
			for (int[] f : found) {
				BlockState st = sec.getBlockState(f[0], f[1] & 15, f[2]);
				pos.set((cx << 4) + f[0], f[1], (cz << 4) + f[2]);
				int p = MapChunk.pack(f[0], f[1], f[2]);
				changed |= data.putCave(p, color(mc, w, st, pos), blockId(store, st.getBlock()), -1);
			}
		}
		return changed;
	}

	private static final int[][] SIX = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

	/** A side of this block touches air, water or a see-through block. */
	private static boolean open(ClientWorld w, ChunkSection[] secs, int bottomSec, int cx, int cz, int lx, int y, int lz, BlockPos.Mutable pos) {
		for (int[] d : SIX) {
			int nx = lx + d[0], ny = y + d[1], nz = lz + d[2];
			BlockState n;
			if (nx < 0 || nx > 15 || nz < 0 || nz > 15) {
				int ncx = ((cx << 4) + nx) >> 4, ncz = ((cz << 4) + nz) >> 4;
				if (w.getChunkManager().getWorldChunk(ncx, ncz) == null) continue;   // not loaded: unknown, counts as closed
				pos.set((cx << 4) + nx, ny, (cz << 4) + nz);
				n = w.getBlockState(pos);
			} else {
				n = at(secs, bottomSec, nx, ny, nz);
				if (n == null) return true;   // empty section: air
			}
			if (CaveScan.seeThrough(n)) return true;
		}
		return false;
	}

	/** Is the gap above (x, y, z) (its lowest air block) open space you can look into? */
	private static boolean gapCounts(ClientWorld w, int cx, int cz, int x, int y, int z, int gap, boolean endLike, BlockPos.Mutable pos,
			Map<Integer, java.util.BitSet> reach) {
		if (gap < 2) return false;
		if (endLike) {
			if (gap >= 12) return true;
			// 1.5.0: no daylight in the End - a room counts when it is joined to an opening (a pit, an open side)
			java.util.BitSet r = reach.computeIfAbsent(y, yy -> reach(w, cx, cz, yy, pos));
			return r.get((z - ((cz << 4) - REACH)) * GRID + (x - ((cx << 4) - REACH)));
		}
		pos.set(x, y, z);
		// 1.5.0: any daylight (before: 8+): a room beside a pit or a cave mouth is seen up to ~14 blocks in; a closed
		// room stays dark and is not recorded
		return w.getLightLevel(net.minecraft.world.LightType.SKY, pos) >= GAP_LIGHT;
	}

	/** How far (blocks) a room may reach from its opening (the End). */
	private static final int REACH = 24, GRID = 16 + 2 * REACH;

	/**
	 * Cells around the chunk at height {@code y} (2 blocks of air) that are joined to an opening within {@link #REACH}
	 * blocks - an opening is a spot with nothing above (pit, open side, void).
	 */
	private static java.util.BitSet reach(ClientWorld w, int cx, int cz, int y, BlockPos.Mutable pos) {
		int ox = (cx << 4) - REACH, oz = (cz << 4) - REACH, n = GRID * GRID;
		java.util.BitSet out = new java.util.BitSet(n);
		byte[] state = new byte[n];   // 0 unknown, 1 passable, 2 blocked
		int[] dist = new int[n];
		int[] queue = new int[n];
		int head = 0, tail = 0;
		for (int i = 0; i < n; i++) {
			int x = ox + i % GRID, z = oz + i / GRID;
			if (w.getChunkManager().getWorldChunk(x >> 4, z >> 4) == null) { state[i] = 2; continue; }
			pos.set(x, y, z);
			// block entities (chests, beds ...) stand in the room: they do not close it
			boolean free = !visible(w.getBlockState(pos));
			pos.set(x, y + 1, z);
			free = free && !visible(w.getBlockState(pos));
			state[i] = (byte) (free ? 1 : 2);
			if (free && w.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING, x, z) <= y) {
				out.set(i);
				queue[tail++] = i;
			}
		}
		while (head < tail) {
			int i = queue[head++];
			if (dist[i] >= REACH) continue;
			int gx = i % GRID, gz = i / GRID;
			for (int d = 0; d < 4; d++) {
				int nx = gx + (d == 0 ? 1 : d == 1 ? -1 : 0), nz = gz + (d == 2 ? 1 : d == 3 ? -1 : 0);
				if (nx < 0 || nz < 0 || nx >= GRID || nz >= GRID) continue;
				int j = nz * GRID + nx;
				if (state[j] != 1 || out.get(j)) continue;
				out.set(j);
				dist[j] = dist[i] + 1;
				queue[tail++] = j;
			}
		}
		return out;
	}

	static int mix(int a, int b, float t) {
		int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
		int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
		int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
		return (r << 16) | (g << 8) | bl;
	}
}
