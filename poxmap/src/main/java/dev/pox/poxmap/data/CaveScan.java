package dev.pox.poxmap.data;

import dev.pox.poxmap.Config;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

/**
 * Cave layer: while you are underground, straight lines go out from your eyes in all directions (not the camera's
 * view direction, so turning around costs nothing). The first wall each line hits is recorded - only blocks with a free
 * line to where you stand, never anything behind a wall. Lines pass through air, water, glass-like blocks and plants.
 * A recorded block that is air now (mined away) is removed again.
 */
public final class CaveScan {
	private CaveScan() {}

	private static final int RAYS = 384, PER_TICK = 48;
	private static final double[][] DIRS = new double[RAYS][];
	static {
		// evenly spread directions (Fibonacci sphere)
		double ga = Math.PI * (3 - Math.sqrt(5));
		for (int i = 0; i < RAYS; i++) {
			double y = 1 - (i + 0.5) * 2.0 / RAYS, r = Math.sqrt(1 - y * y), t = ga * i;
			DIRS[i] = new double[] {Math.cos(t) * r, y, Math.sin(t) * r};
		}
	}

	private static int next;
	private static BlockPos lastFull;
	private static long lastFullTime;
	/** Measured cost: rays cast and nanoseconds spent; true while underground. */
	public static long raysDone, nanosSpent;
	public static boolean underground;

	public static void reset() {
		next = 0;
		lastFull = null;
	}

	/** True when the player is below the ground (or in a dimension with a ceiling). */
	public static boolean isUnderground(MinecraftClient mc) {
		ClientWorld w = mc.world;
		if (w == null || mc.player == null) return false;
		if (w.getDimension().hasCeiling()) return true;
		BlockPos p = BlockPos.ofFloored(mc.player.getEyePos());
		int top = w.getTopY(Heightmap.Type.MOTION_BLOCKING, p.getX(), p.getZ());
		if (p.getY() >= top - 2) return false;
		// 1.9.6: under glass is not under ground (owner: a forest under a glass dome in the End): only a roof of
		// something you cannot see through counts
		BlockPos.Mutable q = new BlockPos.Mutable();
		for (int y = p.getY() + 1; y < top; y++) {
			q.set(p.getX(), y, p.getZ());
			var st = w.getBlockState(q);
			if (st.isAir() || glassLike(st)) continue;
			if (Capture.visible(st)) return true;
		}
		return false;
	}

	/** Glass, panes and the like: a roof of these is no roof. */
	static boolean glassLike(net.minecraft.block.BlockState st) {
		return st.isIn(net.minecraft.registry.tag.BlockTags.IMPERMEABLE) || st.getBlock() instanceof net.minecraft.block.PaneBlock
			|| st.getBlock() instanceof net.minecraft.block.TransparentBlock;
	}

	public static void tick(MinecraftClient mc, MapStore store) {
		underground = Config.get().caves && isUnderground(mc);
		if (!underground) return;
		ClientWorld w = mc.world;
		Vec3d eye = mc.player.getEyePos();
		BlockPos here = BlockPos.ofFloored(eye);
		long now = System.currentTimeMillis();
		// a full round of lines takes RAYS / PER_TICK ticks; a new round starts after moving or every 3 s
		if (next == 0) {
			if (here.equals(lastFull) && now - lastFullTime < 3000) return;
			lastFull = here;
			lastFullTime = now;
		}
		long start = System.nanoTime();
		int range = Config.get().caveRange;
		boolean ceiling = w.getDimension().hasCeiling();
		MinecraftClient client = mc;
		for (int k = 0; k < PER_TICK && next < RAYS; k++, next++) cast(client, w, store, eye, DIRS[next], range, ceiling);
		if (next >= RAYS) next = 0;
		nanosSpent += System.nanoTime() - start;
	}

	/** Blocks a line of sight passes through. */
	static boolean seeThrough(BlockState st) {
		if (st.isAir()) return true;
		if (st.getFluidState().isIn(FluidTags.WATER) && !st.blocksMovement()) return true;
		if (!st.blocksMovement() && st.getFluidState().isEmpty()) return true;   // plants, torches, rails ...
		return !st.isOpaque();   // glass, leaves, fences, ...: you look through them
	}

	private static void cast(MinecraftClient mc, ClientWorld w, MapStore store, Vec3d eye, double[] d, int range, boolean ceiling) {
		raysDone++;
		// voxel walk (Amanatides & Woo)
		int x = (int) Math.floor(eye.x), y = (int) Math.floor(eye.y), z = (int) Math.floor(eye.z);
		int sx = d[0] > 0 ? 1 : -1, sy = d[1] > 0 ? 1 : -1, sz = d[2] > 0 ? 1 : -1;
		double tdx = Math.abs(1 / d[0]), tdy = Math.abs(1 / d[1]), tdz = Math.abs(1 / d[2]);
		double tx = (d[0] > 0 ? (x + 1 - eye.x) : (eye.x - x)) * tdx;
		double ty = (d[1] > 0 ? (y + 1 - eye.y) : (eye.y - y)) * tdy;
		double tz = (d[2] > 0 ? (z + 1 - eye.z) : (eye.z - z)) * tdz;
		BlockPos.Mutable pos = new BlockPos.Mutable();
		int minY = w.getBottomY(), maxY = w.getTopY();
		for (int step = 0; step < range * 3; step++) {
			if (tx < ty && tx < tz) { if (tx > range) return; x += sx; tx += tdx; }
			else if (ty < tz) { if (ty > range) return; y += sy; ty += tdy; }
			else { if (tz > range) return; z += sz; tz += tdz; }
			if (y < minY || y >= maxY) return;
			if (w.getChunkManager().getWorldChunk(x >> 4, z >> 4) == null) return;
			pos.set(x, y, z);
			BlockState st = w.getBlockState(pos);
			if (seeThrough(st)) {
				if (st.isAir()) forget(store, x, y, z);
				continue;
			}
			// the first wall: only recorded below the surface (the surface layer shows the rest)
			if (!ceiling && y >= w.getTopY(Heightmap.Type.MOTION_BLOCKING, x, z) - 1) return;
			Region r = store.regionForWrite(x >> 9, z >> 9);
			if (r == null) return;
			int col = Capture.color(mc, w, st, pos);
			short blk = Capture.blockId(store, st.getBlock());
			boolean changed;
			synchronized (r) {
				MapChunk c = r.getOrCreate((x >> 4) & 31, (z >> 4) & 31);
				int p = MapChunk.pack(x & 15, y, z & 15);
				changed = c.putCave(p, col, blk, c.caveIndex(p));
			}
			if (changed) store.changed(x >> 4, z >> 4);
			return;
		}
	}

	private static void forget(MapStore store, int x, int y, int z) {
		Region r = store.region(x >> 9, z >> 9);
		if (r == null) return;
		boolean changed;
		synchronized (r) {
			MapChunk c = r.get((x >> 4) & 31, (z >> 4) & 31);
			if (c == null || c.caveCount == 0) return;
			changed = c.removeCave(c.caveIndex(MapChunk.pack(x & 15, y, z & 15)));
		}
		if (changed) store.changed(x >> 4, z >> 4);
	}
}
