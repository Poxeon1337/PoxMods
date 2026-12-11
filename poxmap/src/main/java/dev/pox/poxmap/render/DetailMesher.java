package dev.pox.poxmap.render;

import dev.pox.poxmap.PoxMap;
import dev.pox.poxmap.data.MapChunk;
import dev.pox.poxmap.data.MapStore;
import dev.pox.poxmap.data.Region;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PaneBlock;
import net.minecraft.block.TransparentBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.command.argument.BlockArgumentParser;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockRenderView;
import net.minecraft.world.LightType;
import net.minecraft.world.biome.ColorResolver;
import net.minecraft.world.chunk.light.LightingProvider;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 1.12.0 building details: one cell of 32 x 32 blocks (2 x 2 chunks) drawn with the real block models, as Minecraft
 * draws its own chunks - stairs, fences, lanterns, glass that joins (also from a resource pack), water. The models are
 * asked for their quads through a small stand-in world ({@link View}) made from the recorded blocks, so sides between
 * two blocks are left out and joined textures join. Colour look (and the ink map): the same shapes in flat colours,
 * glass as light see-through panes with a thin frame, like the simple map.
 */
final class DetailMesher {
	private DetailMesher() {}

	/** Size of a cell in blocks. */
	static final int CELL = 32;

	private static final ConcurrentHashMap<String, BlockState> STATES = new ConcurrentHashMap<>();
	private static final BlockState NONE = Blocks.AIR.getDefaultState();

	static BlockState state(String s) {
		BlockState st = STATES.get(s);
		if (st != null) return st;
		try {
			st = BlockArgumentParser.block(Registries.BLOCK.getReadOnlyWrapper(), s, false).blockState();
		} catch (Exception e) {
			st = NONE;
		}
		STATES.put(s, st);
		return st;
	}

	/** Measured (bench / settings): blocks drawn, blocks that failed. */
	static volatile long blocksDrawn, blocksFailed;

	// ------------------------------------------------------------------ the stand-in world

	private static long col(int x, int z) {
		return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
	}

	/** The recorded blocks of the cell and the chunks around it, as a world the block models can look at. */
	static final class View implements BlockRenderView {
		final Long2ObjectOpenHashMap<BlockState> blocks = new Long2ObjectOpenHashMap<>();
		/** Air (or water) beside an open side: the open space. */
		final LongOpenHashSet open = new LongOpenHashSet();
		/** Highest recorded block and highest recorded water per column (below it, unknown places are solid). */
		final Long2IntOpenHashMap top = new Long2IntOpenHashMap(), waterTop = new Long2IntOpenHashMap();
		final java.util.Map<Long, MapChunk> chunks = new java.util.HashMap<>();
		final java.util.Map<Long, int[]> tints = new java.util.HashMap<>();
		final MapStore store;

		View(MapStore store) {
			this.store = store;
			top.defaultReturnValue(Integer.MIN_VALUE);
			waterTop.defaultReturnValue(Integer.MIN_VALUE);
		}

		MapChunk chunk(int cx, int cz) {
			return chunks.get(col(cx, cz));
		}

		@Override
		public BlockState getBlockState(BlockPos p) {
			long k = p.asLong();
			BlockState s = blocks.get(k);
			if (s != null) return s;
			int x = p.getX(), y = p.getY(), z = p.getZ();
			long c = col(x, z);
			if (open.contains(k)) return y <= waterTop.get(c) ? Blocks.WATER.getDefaultState() : Blocks.AIR.getDefaultState();
			MapChunk ch = chunk(x >> 4, z >> 4);
			if (ch == null) return Blocks.AIR.getDefaultState();
			if (ch.detailDone) return y < top.get(c) ? Blocks.STONE.getDefaultState() : Blocks.AIR.getDefaultState();
			// a chunk without details: its simple column
			int i = ((z & 15) << 4) | (x & 15);
			short h = ch.height[i];
			if (h == MapChunk.NONE || y > h) return Blocks.AIR.getDefaultState();
			if (ch.water[i] > 0 && y > h - ch.water[i]) return Blocks.WATER.getDefaultState();
			if (y == h) {
				BlockState t = state(store.palette.name(ch.block[i]));
				if (t != NONE && t.isOpaqueFullCube(net.minecraft.world.EmptyBlockView.INSTANCE, BlockPos.ORIGIN)) return t;
			}
			return Blocks.STONE.getDefaultState();
		}

		@Override
		public FluidState getFluidState(BlockPos p) {
			return getBlockState(p).getFluidState();
		}

		@Override
		public BlockEntity getBlockEntity(BlockPos p) {
			return null;
		}

		@Override
		public int getHeight() {
			return 4096;
		}

		@Override
		public int getBottomY() {
			return -2048;
		}

		@Override
		public float getBrightness(Direction d, boolean shaded) {
			if (!shaded) return 1f;
			return switch (d) {
				case DOWN -> 0.5f;
				case UP -> 1f;
				case NORTH, SOUTH -> 0.8f;
				default -> 0.6f;
			};
		}

		@Override
		public LightingProvider getLightingProvider() {
			return null;
		}

		@Override
		public int getLightLevel(LightType type, BlockPos pos) {
			return 15;
		}

		@Override
		public int getBaseLightLevel(BlockPos pos, int ambientDarkness) {
			return 15;
		}

		@Override
		public boolean isSkyVisible(BlockPos pos) {
			return true;
		}

		/** Grass and leaf colours of a chunk: the average of its recorded grass and leaf tops (the biome's tint). */
		@Override
		public int getColor(BlockPos pos, ColorResolver r) {
			if (r == BiomeColors.WATER_COLOR) return 0x3F76E4;
			int[] t = tints.computeIfAbsent(col(pos.getX() >> 4, pos.getZ() >> 4), k -> tintsOf(chunk(pos.getX() >> 4, pos.getZ() >> 4)));
			return r == BiomeColors.FOLIAGE_COLOR ? t[1] : t[0];
		}

		private int[] tintsOf(MapChunk ch) {
			long[] g = new long[4], f = new long[4];
			if (ch != null) for (int i = 0; i < 256; i++) {
				if (ch.height[i] == MapChunk.NONE) continue;
				String n = store.palette.name(ch.block[i]);
				long[] a = n.endsWith(":grass_block") ? g : n.endsWith("_leaves") && !n.contains("spruce") && !n.contains("birch")
					&& !n.contains("cherry") && !n.contains("azalea") ? f : null;
				if (a == null) continue;
				int c = ch.color[i];
				a[0] += (c >> 16) & 255; a[1] += (c >> 8) & 255; a[2] += c & 255; a[3]++;
			}
			return new int[] {avg(g, 0x91BD59), avg(f, 0x77AB2F)};
		}

		private static int avg(long[] a, int def) {
			if (a[3] == 0) return def;
			return (int) (a[0] / a[3]) << 16 | (int) (a[1] / a[3]) << 8 | (int) (a[2] / a[3]);
		}
	}

	// ------------------------------------------------------------------ collecting the quads

	/** Takes the vertices Minecraft's block renderer gives and puts them into a mesh, 4 per quad. */
	static final class Sink implements VertexConsumer {
		Mesher.Mesh m;
		/** Added to every position (fluids come relative to their 16 x 16 x 16 section). */
		float ox, oy, oz;
		/** Colour look: every quad gets this colour, shaded by the way it faces (-1: keep the vertex colours). */
		int flat = -1;
		/** Alpha for the colour look (translucent blocks). */
		int alpha = 255;
		private final float[] px = new float[4], py = new float[4], pz = new float[4], pu = new float[4], pv = new float[4];
		private final int[] pc = new int[4];
		private int n = -1;

		@Override
		public VertexConsumer vertex(float x, float y, float z) {
			if (n == 3) flush();
			n++;
			px[n] = x + ox; py[n] = y + oy; pz[n] = z + oz;
			pc[n] = 0xFFFFFFFF;
			pu[n] = 0; pv[n] = 0;
			return this;
		}

		@Override
		public VertexConsumer color(int r, int g, int b, int a) {
			if (n >= 0) pc[n] = (a & 255) << 24 | (r & 255) << 16 | (g & 255) << 8 | (b & 255);
			return this;
		}

		@Override
		public VertexConsumer texture(float u, float v) {
			if (n >= 0) { pu[n] = u; pv[n] = v; }
			return this;
		}

		@Override
		public VertexConsumer overlay(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer light(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer normal(float x, float y, float z) {
			return this;
		}

		void flush() {
			if (n == 3 && m != null) {
				int[] cols = pc;
				if (flat != -1) {
					// shade by the way the quad faces (like the simple map: tops full, sides darker)
					float ax = px[1] - px[0], ay = py[1] - py[0], az = pz[1] - pz[0];
					float bx = px[2] - px[0], by = py[2] - py[0], bz = pz[2] - pz[0];
					float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
					float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
					float f = 1f;
					if (len > 1e-6f) {
						nx /= len; ny /= len; nz /= len;
						f = Math.abs(ny) > 0.7f ? (ny > 0 ? 1f : 0.55f) : Math.abs(nz) > Math.abs(nx) ? 0.82f : 0.66f;
					}
					int c = (alpha << 24) | (Mesher.shade(flat, f) & 0xFFFFFF);
					for (int i = 0; i < 4; i++) pc[i] = c;
				}
				m.ensure(4);
				for (int i = 0; i < 4; i++) m.v(px[i], py[i], pz[i], cols[i], pu[i], pv[i]);
			}
			n = -1;
		}
	}

	// ------------------------------------------------------------------ building a cell

	private static final Direction[] DIRS = Direction.values();

	static boolean glassLike(BlockState st) {
		var b = st.getBlock();
		if (b instanceof TransparentBlock) return true;
		return b instanceof PaneBlock && Registries.BLOCK.getId(b).getPath().contains("glass");
	}

	/** True when any of the cell's chunks has complete details. */
	static boolean hasDetail(MapStore store, int gx, int gz) {
		for (int dz = 0; dz < 2; dz++) for (int dx = 0; dx < 2; dx++) {
			MapChunk ch = store.chunk(gx * 2 + dx, gz * 2 + dz);
			if (ch != null && ch.detailDone && ch.detail != null && ch.detail.size() > 0) return true;
		}
		return false;
	}

	/** Versions of the cell's chunks and the ring around them. */
	static int stamp(MapStore store, int gx, int gz) {
		int h = 19;
		for (int dz = -1; dz <= 2; dz++) for (int dx = -1; dx <= 2; dx++) {
			MapChunk ch = store.chunk(gx * 2 + dx, gz * 2 + dz);
			h = h * 31 + (ch == null ? 0 : ch.version * 2 + (ch.detailDone ? 1 : 0));
		}
		return h;
	}

	static Mesher.Mesh build(MapStore store, MapRenderer.Key key, boolean textured, boolean seeThrough) {
		Mesher.Mesh m = new Mesher.Mesh(key, textured);
		View v = new View(store);
		int cx0 = key.gx() * 2, cz0 = key.gz() * 2;
		// the cell's chunks and the ring around them (sides at the edge, joined glass)
		for (int dz = -1; dz <= 2; dz++) for (int dx = -1; dx <= 2; dx++) {
			int cx = cx0 + dx, cz = cz0 + dz;
			Region r = store.region(cx >> 5, cz >> 5);
			if (r == null) continue;
			MapChunk ch = r.get(cx & 31, cz & 31);
			if (ch == null) continue;
			v.chunks.put(col(cx, cz), ch);
			MapChunk.Detail d = ch.detail;
			if (!ch.detailDone || d == null) continue;
			for (int i = 0; i < d.pos.length; i++) {
				int x = (cx << 4) + MapChunk.px(d.pos[i]), y = MapChunk.py(d.pos[i]), z = (cz << 4) + MapChunk.pz(d.pos[i]);
				BlockState st = state(store.palette.name(d.st[i]));
				if (st == NONE) continue;
				v.blocks.put(BlockPos.asLong(x, y, z), st);
				long c = col(x, z);
				if (y > v.top.get(c)) v.top.put(c, y);
				if (!st.getFluidState().isEmpty() && y > v.waterTop.get(c)) v.waterTop.put(c, y);
				int f = d.face[i];
				for (Direction dir : DIRS) if ((f & (1 << dir.getId())) != 0)
					v.open.add(BlockPos.asLong(x + dir.getOffsetX(), y + dir.getOffsetY(), z + dir.getOffsetZ()));
			}
		}
		// open water above the recorded water tops counts as water too (the sea between the surface and the ground)
		MinecraftClient mc = MinecraftClient.getInstance();
		BlockRenderManager brm = mc.getBlockRenderManager();
		Random rnd = Random.create();
		MatrixStack ms = new MatrixStack();
		Sink sink = new Sink();
		BlockPos.Mutable bp = new BlockPos.Mutable();
		int bx = key.gx() * CELL, bz = key.gz() * CELL;
		RenderLayer translucent = RenderLayer.getTranslucent();
		for (int dz = 0; dz < 2; dz++) for (int dx = 0; dx < 2; dx++) {
			MapChunk ch = v.chunk(cx0 + dx, cz0 + dz);
			if (ch == null || !ch.detailDone || ch.detail == null) continue;
			m.sourceVersion = 0;
			MapChunk.Detail d = ch.detail;
			int ccx = cx0 + dx, ccz = cz0 + dz;
			for (int i = 0; i < d.pos.length; i++) {
				int x = (ccx << 4) + MapChunk.px(d.pos[i]), y = MapChunk.py(d.pos[i]), z = (ccz << 4) + MapChunk.pz(d.pos[i]);
				BlockState st = v.blocks.get(BlockPos.asLong(x, y, z));
				if (st == null) continue;
				bp.set(x, y, z);
				try {
					drawBlock(m, v, brm, rnd, ms, sink, bp, st, x - bx, z - bz, bx, bz, textured, seeThrough, translucent, mc);
					blocksDrawn++;
				} catch (Throwable t) {
					blocksFailed++;
					sink.n = -1;
					if (blocksFailed < 5) PoxMap.LOG.debug("[PoxMap] block not drawn: " + st + " " + t);
				}
			}
		}
		return m;
	}

	private static void drawBlock(Mesher.Mesh m, View v, BlockRenderManager brm, Random rnd, MatrixStack ms, Sink sink, BlockPos.Mutable bp,
			BlockState st, int lx, int lz, int bx, int bz, boolean textured, boolean seeThrough, RenderLayer translucent, MinecraftClient mc) {
		int flat = -1;
		if (!textured) {
			int tint = -1;
			try {
				tint = mc.getBlockColors().getColor(st, v, bp, 0);
			} catch (Exception ignored) {
			}
			if (tint != -1) flat = tint & 0xFFFFFF;
			else {
				var mcol = st.getMapColor(v, bp);
				flat = mcol == null || mcol.color == 0 ? 0x7F7F7F : mcol.color;
			}
		}
		BlockRenderType type = st.getRenderType();
		// the End portal and gateway are drawn by a renderer of their own: a dark top here
		if (st.isOf(Blocks.END_PORTAL) || st.isOf(Blocks.END_GATEWAY)) {
			Mesher.Mesh tm = m;
			tm.ensure(4);
			int c = 0xFF0A0A12;
			float y = bp.getY() + (st.isOf(Blocks.END_PORTAL) ? 0.75f : 1f);
			tm.v(lx, y, lz, c, 0, 0); tm.v(lx, y, lz + 1, c, 0, 0); tm.v(lx + 1, y, lz + 1, c, 0, 0); tm.v(lx + 1, y, lz, c, 0, 0);
			return;
		}
		// glass in the colour look: light see-through panes with a thin frame (as on the simple map)
		if (!textured && seeThrough && glassLike(st)) {
			if (st.getBlock() instanceof PaneBlock) {
				if (m.glass == null) m.glass = new Mesher.Mesh(m.key, false);
				sink.m = m.glass;
				sink.flat = Mesher.lighten(flat);
				sink.alpha = 0x40;
				sink.ox = sink.oy = sink.oz = 0;
				ms.push();
				ms.translate(lx, bp.getY(), lz);
				brm.renderBlock(st, bp, v, ms, sink, true, rnd);
				sink.flush();
				ms.pop();
				return;
			}
			glassCube(m, v, bp, st, lx, lz, flat);
			return;
		}
		if (type == BlockRenderType.MODEL) {
			boolean trans = RenderLayers.getBlockLayer(st) == translucent;
			Mesher.Mesh target = m;
			if (trans) {
				if (m.trans == null) m.trans = new Mesher.Mesh(m.key, textured);
				target = m.trans;
			}
			sink.m = target;
			sink.flat = flat;
			sink.alpha = trans ? 0xA0 : 255;
			sink.ox = sink.oy = sink.oz = 0;
			ms.push();
			ms.translate(lx, bp.getY(), lz);
			brm.renderBlock(st, bp, v, ms, sink, true, rnd);
			sink.flush();
			ms.pop();
		}
		FluidState fs = st.getFluidState();
		if (!fs.isEmpty()) {
			boolean trans = RenderLayers.getFluidLayer(fs) == translucent;
			Mesher.Mesh target = m;
			if (trans) {
				if (m.trans == null) m.trans = new Mesher.Mesh(m.key, textured);
				target = m.trans;
			}
			sink.m = target;
			sink.flat = textured ? -1 : (trans ? 0x3F76E4 : flat);
			sink.alpha = trans ? 0xB0 : 255;
			// fluids come relative to their section
			sink.ox = (bp.getX() & ~15) - bx;
			sink.oy = bp.getY() & ~15;
			sink.oz = (bp.getZ() & ~15) - bz;
			brm.renderFluid(bp.toImmutable(), v, sink, st, fs);
			sink.flush();
			sink.ox = sink.oy = sink.oz = 0;
		}
	}

	/** Corners of each side of a unit cube (Direction order: down, up, north, south, west, east). */
	private static final float[][][] SIDE = {
		{{0, 0, 0}, {1, 0, 0}, {1, 0, 1}, {0, 0, 1}},
		{{0, 1, 0}, {0, 1, 1}, {1, 1, 1}, {1, 1, 0}},
		{{0, 0, 0}, {0, 1, 0}, {1, 1, 0}, {1, 0, 0}},
		{{0, 0, 1}, {1, 0, 1}, {1, 1, 1}, {0, 1, 1}},
		{{0, 0, 0}, {0, 0, 1}, {0, 1, 1}, {0, 1, 0}},
		{{1, 0, 0}, {1, 1, 0}, {1, 1, 1}, {1, 0, 1}},
	};
	private static final float[] SIDE_F = {0.55f, 1f, 0.82f, 0.82f, 0.66f, 0.66f};

	/** A glass block in the colour look: its outer sides as faint panes, a 1 pixel frame where the glass ends. */
	private static void glassCube(Mesher.Mesh m, View v, BlockPos.Mutable bp, BlockState st, int lx, int lz, int flat) {
		if (m.glass == null) m.glass = new Mesher.Mesh(m.key, false);
		int x = bp.getX(), y = bp.getY(), z = bp.getZ();
		int rgb = Mesher.lighten(flat);
		int fc = 0xC0000000 | (Mesher.shade(flat, 0.35f) & 0xFFFFFF);
		BlockPos.Mutable q = new BlockPos.Mutable();
		for (Direction d : DIRS) {
			q.set(x + d.getOffsetX(), y + d.getOffsetY(), z + d.getOffsetZ());
			if (glassLike(v.getBlockState(q))) continue;
			float[][] c = SIDE[d.getId()];
			int col = (d == Direction.UP ? 0x30000000 : 0x2C000000) | (Mesher.shade(rgb, SIDE_F[d.getId()]) & 0xFFFFFF);
			m.glass.ensure(4);
			for (float[] p : c) m.glass.v(lx + p[0], y + p[1], lz + p[2], col, 0, 0);
			// frame lines on the edges where the pane does not go on
			for (int e = 0; e < 4; e++) {
				float[] a = c[e], b = c[(e + 1) & 3];
				// the side neighbour across this edge: the midpoint of the edge pushed out of the face
				float mx = (a[0] + b[0]) / 2 - 0.5f, my = (a[1] + b[1]) / 2 - 0.5f, mz = (a[2] + b[2]) / 2 - 0.5f;
				// remove the face's own axis
				if (d.getOffsetX() != 0) mx = 0;
				if (d.getOffsetY() != 0) my = 0;
				if (d.getOffsetZ() != 0) mz = 0;
				int ex = Math.round(mx * 2), ey = Math.round(my * 2), ez = Math.round(mz * 2);
				q.set(x + ex, y + ey, z + ez);
				boolean goesOn = glassLike(v.getBlockState(q));
				if (goesOn) {
					q.set(x + ex + d.getOffsetX(), y + ey + d.getOffsetY(), z + ez + d.getOffsetZ());
					goesOn = !glassLike(v.getBlockState(q));
				}
				if (goesOn) continue;
				if (m.glassFrame == null) { m.glassFrame = new Mesher.Mesh(m.key, false); m.glassFrame.lines = true; }
				m.glassFrame.ensure(2);
				m.glassFrame.v(lx + a[0], y + a[1], lz + a[2], fc, 0, 0);
				m.glassFrame.v(lx + b[0], y + b[1], lz + b[2], fc, 0, 0);
			}
		}
	}
}
