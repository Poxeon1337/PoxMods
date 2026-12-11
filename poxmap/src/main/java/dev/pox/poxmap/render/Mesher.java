package dev.pox.poxmap.render;

import dev.pox.poxmap.data.MapChunk;
import dev.pox.poxmap.data.MapStore;
import dev.pox.poxmap.data.Region;

import java.util.Arrays;

/**
 * Turns the map data of one group (a square of up to 512 x 512 blocks inside one region) into quads, on the
 * background thread. Coarser levels of detail take the highest column of every s x s cell, so hills stay hills.
 * Surface: a top per cell (equal neighbours in a row are merged in colour mode) and walls where the ground steps
 * down. Caves: a small cube per seen wall block below the cut height, faces between two seen blocks left out.
 */
final class Mesher {
	private Mesher() {}

	/** Quads of a group: 4 vertices each; positions relative to the group's corner. */
	static final class Mesh {
		final MapRenderer.Key key;
		float[] pos = new float[3 * 4 * 256];
		int[] col = new int[4 * 256];
		float[] uv;
		int verts;
		int sourceVersion;
		/** Line pairs (2 vertices each, drawn 1 pixel wide) instead of quads: the glass frames. */
		boolean lines;

		Mesh(MapRenderer.Key key, boolean textured) {
			this.key = key;
			if (textured) uv = new float[2 * 4 * 256];
		}

		void ensure(int more) {
			if (verts + more <= col.length) return;
			int n = Math.max(col.length * 2, verts + more);
			pos = Arrays.copyOf(pos, n * 3);
			col = Arrays.copyOf(col, n);
			if (uv != null) uv = Arrays.copyOf(uv, n * 2);
		}

		/** Chests (drawn from the chest texture atlas, not the block atlas): their quads go into a second mesh. */
		Mesh chest;
		/** See-through glass (colour look): drawn after the rest, with blending; its frame as 1 pixel lines. */
		Mesh glass, glassFrame;
		/** 1.12.0 building details: translucent blocks (stained glass, water, ice), drawn blended after the rest. */
		Mesh trans;

		Mesh to(short blk, MapRenderer.Uvs uvs) {
			if (uvs == null || !uvs.chestAtlas(blk)) return this;
			if (chest == null) chest = new Mesh(key, true);
			return chest;
		}

		void v(float x, float y, float z, int argb, float u, float vv) {
			int p = verts * 3;
			pos[p] = x; pos[p + 1] = y; pos[p + 2] = z;
			col[verts] = argb;
			if (uv != null) { uv[verts * 2] = u; uv[verts * 2 + 1] = vv; }
			verts++;
		}
	}

	static int groupSize(int lod) {
		return Math.min(512, 128 << lod);
	}

	static int shade(int rgb, float f) {
		int r = Math.min(255, Math.max(0, (int) (((rgb >> 16) & 255) * f)));
		int g = Math.min(255, Math.max(0, (int) (((rgb >> 8) & 255) * f)));
		int b = Math.min(255, Math.max(0, (int) ((rgb & 255) * f)));
		return 0xFF000000 | (r << 16) | (g << 8) | b;
	}

	// ------------------------------------------------------------------ surface

	/**
	 * Relief light from the north-west: higher than the neighbour = brighter. Only for gentle slopes (up to 2 blocks per
	 * block, 1.5.0): a sheer step (a pit, a wall, a house) is drawn by its walls - shading it lit a whole pit-sized band
	 * beside every pit and house (owner's "lighter rectangle").
	 */
	private static float reliefF(int hi, int nh, int s) {
		int d = hi - nh;
		if (Math.abs(d) > 2 * s) d = 0;
		return 1f + Math.max(-0.28f, Math.min(0.16f, d * 0.09f / Math.max(1, s * 0.6f)));
	}

	static Mesh surface(MapStore store, MapRenderer.Key k, MapRenderer.Uvs uvs, boolean relief) {
		int s = 1 << k.lod(), size = groupSize(k.lod()), n = size / s, w = n + 2;
		int ox = k.gx() * size, oz = k.gz() * size;
		short[] h = new short[w * w];
		int[] c = new int[w * w];
		short[] b = new short[w * w];
		byte[] wat = new byte[w * w];
		short[] under = new short[w * w];
		short[] ub = new short[w * w];
		int[] uc = new int[w * w];
		Layers l2 = new Layers(w * w);
		Arrays.fill(h, MapChunk.NONE);
		Arrays.fill(under, MapChunk.NONE);
		int version = sample(store, ox - s, oz - s, s, w, h, c, b, wat, under, ub, uc, l2);
		short[] gh = null;
		int[] gc = null;
		if (uvs == null && dev.pox.poxmap.Config.get().seeThroughGlass) {
			gh = new short[w * w];
			gc = new int[w * w];
			Arrays.fill(gh, MapChunk.NONE);
			seeThroughGlass(store, h, c, b, under, ub, uc, l2, gh, gc);
		}
		// End: old data has no underside; there a missing neighbour means void, so edges only get a short wall
		boolean voidDim = "DIM1".equals(store.dim);
		Sub sub = new Sub(store);
		boolean tex = uvs != null;
		// layer 2 (1.12.0): the surface near the middle without the chunks drawn block by block (render.DetailMesher)
		boolean skipDet = k.layer() == 2;
		Mesh m = new Mesh(k, tex);
		m.sourceVersion = version;
		int minH = Integer.MAX_VALUE;
		for (int z = 1; z <= n; z++) for (int x = 1; x <= n; x++) {
			int i = z * w + x;
			if (h[i] != MapChunk.NONE) minH = Math.min(minH, h[i]);
			if (l2.h[i] != MapChunk.NONE) minH = Math.min(minH, l2.h[i]);
		}
		if (gh != null) for (int z = 1; z <= n; z++) for (int x = 1; x <= n; x++) {
			if (gh[z * w + x] != MapChunk.NONE) minH = Math.min(minH, gh[z * w + x]);
		}
		if (minH == Integer.MAX_VALUE) return m;
		int base = minH - 3;
		for (int z = 1; z <= n; z++) {
			for (int x = 1; x <= n; x++) {
				int i = z * w + x;
				if (h[i] == MapChunk.NONE) continue;
				if (skipDet && l2.det[i]) continue;
				float top = h[i] + 1;
				int rgb = c[i];
				float lx = (x - 1) * s, lz = (z - 1) * s;
				// light from the north-west, like a map: higher than the neighbour = brighter
				float f = 1f;
				if (relief && wat[i] == 0) {
					int j = (z - 1) * w + (x - 1);
					int nh = h[j] != MapChunk.NONE ? h[j] : h[i];
					f = reliefF(h[i], nh, s);
				}
				int topCol = shade(rgb, f);
				if (!tex) {
					// merge a run of equal cells in this row
					int run = 1;
					while (x + run <= n) {
						int i2 = i + run;
						if (h[i2] != h[i] || c[i2] != c[i] || wat[i2] != wat[i]) break;
						if (skipDet && l2.det[i2]) break;
						if (relief && wat[i] == 0) {
							int j2 = (z - 1) * w + (x + run - 1);
							int nh2 = h[j2] != MapChunk.NONE ? h[j2] : h[i2];
							if (reliefF(h[i2], nh2, s) != f) break;
						}
						run++;
					}
					m.ensure(4);
					float x1 = lx + run * s;
					m.v(lx, top, lz, topCol, 0, 0); m.v(lx, top, lz + s, topCol, 0, 0);
					m.v(x1, top, lz + s, topCol, 0, 0); m.v(x1, top, lz, topCol, 0, 0);
					for (int r = 0; r < run; r++) { walls(m, h, c, b, wat, under, ub, uc, l2, w, x + r, z, s, base, voidDim, null, sub); layer2(m, l2, h, under, w, x + r, z, s, base, null); }
					x += run - 1;
				} else {
					float[] t = uvs.top(b[i]);
					int tc = uvs.tinted(b[i]) ? topCol : shade(0xFFFFFF, f);
					Mesh tm = m.to(b[i], uvs);
					boolean glass = uvs.glass(b[i]);
					if (glass) t = inner(t);
					tm.ensure(4);
					tm.v(lx, top, lz, tc, t[0], t[1]); tm.v(lx, top, lz + s, tc, t[0], t[3]);
					tm.v(lx + s, top, lz + s, tc, t[2], t[3]); tm.v(lx + s, top, lz, tc, t[2], t[1]);
					if (glass) glassTop(tm, h, b, w, x, z, i, lx, lz, s, top, tc, uvs.top(b[i]));
					walls(m, h, c, b, wat, under, ub, uc, l2, w, x, z, s, base, voidDim, uvs, sub);
					layer2(m, l2, h, under, w, x, z, s, base, uvs);
				}
			}
		}
		if (gh != null) {
			if (skipDet) for (int q = 0; q < gh.length; q++) if (l2.det[q]) gh[q] = MapChunk.NONE;
			glassPanes(m, gh, gc, h, w, n, s, base);
		}
		return m;
	}

	/** The glass that was looked through, as light see-through panes: its top and the sides that stand out. */
	private static void glassPanes(Mesh m, short[] gh, int[] gc, short[] h, int w, int n, int s, int base) {
		for (int z = 1; z <= n; z++) for (int x = 1; x <= n; x++) {
			int i = z * w + x;
			if (gh[i] == MapChunk.NONE) continue;
			if (m.glass == null) m.glass = new Mesh(m.key, false);
			Mesh gm = m.glass;
			float top = gh[i] + 1, lx = (x - 1) * s, lz = (z - 1) * s;
			int rgb = gc[i] & 0xFFFFFF;
			int tc = 0x30000000 | lighten(rgb);
			gm.ensure(4);
			gm.v(lx, top, lz, tc, 0, 0); gm.v(lx, top, lz + s, tc, 0, 0);
			gm.v(lx + s, top, lz + s, tc, 0, 0); gm.v(lx + s, top, lz, tc, 0, 0);
			// the frame where the pane ends, as 1 pixel lines (seen at any zoom, and inked on the old map)
			int fc = 0xC0000000 | (shade(rgb, 0.35f) & 0xFFFFFF);
			float yy = top + 0.02f;
			float groundF = h[i] != MapChunk.NONE ? h[i] + 1 : top - 1;
			for (int d = 0; d < 4; d++) {
				int j = (z + SIDES[d][1]) * w + (x + SIDES[d][0]);
				if (gh[j] == gh[i]) continue;
				float ax, az, bx, bz;
				switch (d) {
					case 0 -> { ax = lx + s; az = lz; bx = lx + s; bz = lz + s; }
					case 1 -> { ax = lx; az = lz + s; bx = lx + s; bz = lz + s; }
					case 2 -> { ax = lx; az = lz; bx = lx; bz = lz + s; }
					default -> { ax = lx; az = lz; bx = lx + s; bz = lz; }
				}
				if (m.glassFrame == null) { m.glassFrame = new Mesh(m.key, false); m.glassFrame.lines = true; }
				Mesh fm = m.glassFrame;
				fm.ensure(2);
				fm.v(ax, yy, az, fc, 0, 0); fm.v(bx, yy, bz, fc, 0, 0);
				// where the glass stands free (an outer wall), its foot too
				float other = gh[j] != MapChunk.NONE ? gh[j] + 1 : (h[j] != MapChunk.NONE ? h[j] + 1 : base);
				float foot = Math.max(other, groundF);
				if (foot < top - 0.5f && gh[j] == MapChunk.NONE) {
					fm.ensure(2);
					fm.v(ax, foot, az, fc, 0, 0); fm.v(bx, foot, bz, fc, 0, 0);
				}
			}
			float ground = h[i] != MapChunk.NONE ? h[i] + 1 : top - 1;
			for (int d = 0; d < 4; d++) {
				int j = (z + SIDES[d][1]) * w + (x + SIDES[d][0]);
				float other = Math.max(h[j] != MapChunk.NONE ? h[j] + 1 : base, gh[j] != MapChunk.NONE ? gh[j] + 1 : base);
				float bottom = Math.max(other, ground);
				if (bottom >= top) continue;
				float ax, az, bx, bz;
				switch (d) {
					case 0 -> { ax = lx + s; az = lz; bx = lx + s; bz = lz + s; }
					case 1 -> { ax = lx + s; az = lz + s; bx = lx; bz = lz + s; }
					case 2 -> { ax = lx; az = lz + s; bx = lx; bz = lz; }
					default -> { ax = lx; az = lz; bx = lx + s; bz = lz; }
				}
				int sc = 0x2C000000 | (shade(lighten(rgb), SIDE_SHADE[d]) & 0xFFFFFF);
				gm.ensure(4);
				gm.v(ax, top, az, sc, 0, 0); gm.v(bx, top, bz, sc, 0, 0);
				gm.v(bx, bottom, bz, sc, 0, 0); gm.v(ax, bottom, az, sc, 0, 0);
			}
		}
	}

	static int lighten(int rgb) {
		int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
		return ((r + 255) / 2 << 16) | ((g + 255) / 2 << 8) | ((b + 255) / 2);
	}

	private static final int[][] SIDES = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
	private static final float[] SIDE_SHADE = {0.66f, 0.82f, 0.66f, 0.82f};

	/**
	 * What lies under a top block that only has its edge on top (grass, mycelium, podzol, path, farmland: dirt;
	 * nylium: netherrack): on walls only the top block shows that block's side, the blocks below the substitute's
	 * (1.4.2 - before, a 4 deep pit showed 4 stacked grass edges).
	 */
	static final class Sub {
		private static final java.util.Map<String, String> BELOW = java.util.Map.of(
			"minecraft:grass_block", "minecraft:dirt", "minecraft:mycelium", "minecraft:dirt", "minecraft:podzol", "minecraft:dirt",
			"minecraft:dirt_path", "minecraft:dirt", "minecraft:farmland", "minecraft:dirt",
			"minecraft:crimson_nylium", "minecraft:netherrack", "minecraft:warped_nylium", "minecraft:netherrack");
		private static final java.util.Map<String, Integer> COLOR = new java.util.concurrent.ConcurrentHashMap<>();
		private final MapStore store;

		Sub(MapStore store) {
			this.store = store;
		}

		static String below(String name) {
			return BELOW.get(name);
		}

		/** Palette id of the block under this one (itself when there is no substitute). */
		short id(short blk) {
			String sub = BELOW.get(store.palette.name(blk));
			return sub == null ? blk : store.palette.id(sub);
		}

		/** Map colour of the substitute (fallback: the given colour). */
		int color(short blk, int fallback) {
			String sub = BELOW.get(store.palette.name(blk));
			if (sub == null) return fallback;
			return COLOR.computeIfAbsent(sub, n -> {
				try {
					var b = net.minecraft.registry.Registries.BLOCK.get(net.minecraft.util.Identifier.of(n));
					return b.getDefaultMapColor().color;
				} catch (Exception e) {
					return fallback;
				}
			});
		}
	}

	/** A wall piece that reaches up to the column's top: the top block for its top block, the substitute below. */
	private static void topWall(Mesh m, Sub sub, int rgb, short blk, int d, float lx, float lz, int s, float bottom, float top,
			MapRenderer.Uvs uvs) {
		short below = sub == null ? blk : sub.id(blk);
		if (below == blk || top - bottom <= 1) {
			wall(m, rgb, blk, d, lx, lz, s, bottom, top, uvs);
			return;
		}
		wall(m, rgb, blk, d, lx, lz, s, top - 1, top, uvs);
		wall(m, sub.color(blk, rgb), below, d, lx, lz, s, bottom, top - 1, uvs);
	}

	/**
	 * Wall from {@code a0} to {@code a1} below the top block's run: the block under the top block, then the one under
	 * that (1.6.1), and for a floating column its underside block for the last block.
	 */
	private static void bodyBelow(Mesh m, Layers l2, int i, int d, float lx, float lz, int s, float a0, float a1, float top,
			short under, int underCol, MapRenderer.Uvs uvs) {
		if (a0 >= a1) return;
		float lo = a0;
		if (under != 0 && under != l2.mb[i] && (l2.bd[i] == 0 || under != l2.bb[i]) && a1 - a0 > 1) {
			wall(m, underCol, under, d, lx, lz, s, a0, a0 + 1, uvs);
			lo = a0 + 1;
		}
		if (l2.bd[i] > 0) {
			float cut = Math.max(lo, Math.min(a1, top - l2.bd[i]));
			wall(m, l2.bc[i], l2.bb[i], d, lx, lz, s, lo, cut, uvs);
			wall(m, l2.mc[i], l2.mb[i], d, lx, lz, s, cut, a1, uvs);
		} else {
			wall(m, l2.mc[i], l2.mb[i], d, lx, lz, s, lo, a1, uvs);
		}
	}

	// ------------------------------------------------------------------ connected glass (1.6.0)
	// Glass is drawn like connected glass of a resource pack: inside of the texture on every face, the frame only
	// where the pane ends (at another block, another height or the open air).

	/** The texture without its 1 pixel frame. */
	static float[] inner(float[] t) {
		float du = (t[2] - t[0]) / 16f, dv = (t[3] - t[1]) / 16f;
		return new float[] {t[0] + du, t[1] + dv, t[2] - du, t[3] - dv};
	}

	/** Frame strips of the texture: the top row (horizontal edges) and the left column (vertical edges). */
	private static float[] rowUv(float[] t) {
		return new float[] {t[0], t[1], t[2], t[1] + (t[3] - t[1]) / 16f};
	}

	private static float[] colUv(float[] t) {
		return new float[] {t[0], t[1], t[0] + (t[2] - t[0]) / 16f, t[3]};
	}

	/** Same glass, same height: the pane goes on there. */
	private static boolean joins(short[] h, short[] b, int i, int j) {
		return h[j] == h[i] && b[j] == b[i];
	}

	private static void glassTop(Mesh tm, short[] h, short[] b, int w, int x, int z, int i, float lx, float lz, int s, float top,
			int col, float[] t) {
		float e = s / 16f, y = top + 0.01f;
		float[] r = rowUv(t), c = colUv(t);
		for (int d = 0; d < 4; d++) {
			int j = (z + SIDES[d][1]) * w + (x + SIDES[d][0]);
			if (joins(h, b, i, j)) continue;
			float x0, z0, x1, z1;
			float[] u;
			switch (d) {
				case 0 -> { x0 = lx + s - e; x1 = lx + s; z0 = lz; z1 = lz + s; u = c; }
				case 1 -> { x0 = lx; x1 = lx + s; z0 = lz + s - e; z1 = lz + s; u = r; }
				case 2 -> { x0 = lx; x1 = lx + e; z0 = lz; z1 = lz + s; u = c; }
				default -> { x0 = lx; x1 = lx + s; z0 = lz; z1 = lz + e; u = r; }
			}
			tm.ensure(4);
			tm.v(x0, y, z0, col, u[0], u[1]); tm.v(x0, y, z1, col, u[0], u[3]);
			tm.v(x1, y, z1, col, u[2], u[3]); tm.v(x1, y, z0, col, u[2], u[1]);
		}
	}

	/**
	 * Frame of a glass wall piece from {@code bottom} to {@code top} on side {@code d}: along its top and bottom edge
	 * and at its ends where the neighbouring cell along the wall is not the same pane.
	 */
	private static void glassWall(Mesh m, short[] h, short[] b, int w, int x, int z, int i, int d, float lx, float lz, int s,
			float bottom, float top, boolean topEdge, boolean bottomEdge, MapRenderer.Uvs uvs) {
		if (bottom >= top) return;
		short blk = b[i];
		Mesh tm = m.to(blk, uvs);
		float[] t = uvs.side(blk), r = rowUv(t), c = colUv(t);
		int col = shade(0xFFFFFF, SIDE_SHADE[d]);
		float ax, az, bx, bz, nx = SIDES[d][0] * 0.01f, nz = SIDES[d][1] * 0.01f;
		switch (d) {
			case 0 -> { ax = lx + s; az = lz; bx = lx + s; bz = lz + s; }
			case 1 -> { ax = lx + s; az = lz + s; bx = lx; bz = lz + s; }
			case 2 -> { ax = lx; az = lz + s; bx = lx; bz = lz; }
			default -> { ax = lx; az = lz; bx = lx + s; bz = lz; }
		}
		ax += nx; bx += nx; az += nz; bz += nz;
		float e = 1 / 16f;
		if (topEdge) quad(tm, ax, az, bx, bz, top - e, top, col, r);
		if (bottomEdge) quad(tm, ax, az, bx, bz, bottom, bottom + e, col, r);
		// ends: the cell next to this one along the wall (a end, b end)
		int[][] along = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
		int pa = (z + along[d][1]) * w + (x + along[d][0]);
		int pb = (z - along[d][1]) * w + (x - along[d][0]);
		float sx = (bx - ax) / s * (s / 16f), sz = (bz - az) / s * (s / 16f);
		if (!joins(h, b, i, pa)) quad(tm, ax, az, ax + sx, az + sz, bottom, top, col, c);
		if (!joins(h, b, i, pb)) quad(tm, bx - sx, bz - sz, bx, bz, bottom, top, col, c);
	}

	private static void quad(Mesh tm, float ax, float az, float bx, float bz, float y0, float y1, int col, float[] u) {
		tm.ensure(4);
		tm.v(ax, y1, az, col, u[0], u[1]); tm.v(bx, y1, bz, col, u[2], u[1]);
		tm.v(bx, y0, bz, col, u[2], u[3]); tm.v(ax, y0, az, col, u[0], u[3]);
	}

	/** Second layer of every cell (ground under a roof, island under a ship ...). */
	static final class Layers {
		final short[] h, b, under;
		final int[] c;
		// the block under the top block of the top body (MapChunk.midBlock / midColor / midDepth)
		final short[] mb, bb;
		final int[] mc, bc;
		final byte[] md, bd;
		/** 1.12.0: the column's chunk has complete building details (drawn block by block near the middle). */
		final boolean[] det;

		Layers(int n) {
			det = new boolean[n];
			h = new short[n]; b = new short[n]; under = new short[n]; c = new int[n];
			mb = new short[n]; mc = new int[n]; md = new byte[n];
			bb = new short[n]; bc = new int[n]; bd = new byte[n];
			Arrays.fill(h, MapChunk.NONE);
			Arrays.fill(under, MapChunk.NONE);
		}
	}

	/** Solid parts of a cell as y intervals [lo, hi): the top body and the second layer (missing = empty). */
	private static float[] bodies(short[] h, short[] under, Layers l2, int i, int base, boolean voidDim) {
		if (h[i] == MapChunk.NONE) return new float[0];
		float top = h[i] + 1;
		float lo1 = under[i] != MapChunk.NONE ? under[i] : (voidDim ? top - 8 : base);
		if (l2.h[i] == MapChunk.NONE) return new float[] {lo1, top};
		float lo2 = l2.under[i] != MapChunk.NONE ? l2.under[i] : (voidDim ? l2.h[i] + 1 - 8 : base);
		return new float[] {lo1, top, lo2, l2.h[i] + 1};
	}

	/** [lo, hi) minus the intervals in {@code cut} (pairs): the pieces that stay, as pairs. */
	private static float[] minus(float lo, float hi, float[] cut) {
		float[] out = {lo, hi};
		for (int k = 0; k + 1 < cut.length; k += 2) {
			float c0 = cut[k], c1 = cut[k + 1];
			float[] next = new float[out.length + 2];
			int m = 0;
			for (int q = 0; q + 1 < out.length; q += 2) {
				float a0 = out[q], a1 = out[q + 1];
				if (c1 <= a0 || c0 >= a1) { next[m++] = a0; next[m++] = a1; continue; }
				if (c0 > a0) { next[m++] = a0; next[m++] = c0; }
				if (c1 < a1) { next[m++] = c1; next[m++] = a1; }
			}
			out = Arrays.copyOf(next, m);
		}
		return out;
	}

	private static void walls(Mesh m, short[] h, int[] c, short[] b, byte[] wat, short[] under, short[] ub, int[] uc, Layers l2,
			int w, int x, int z, int s, int base, boolean voidDim, MapRenderer.Uvs uvs, Sub sub) {
		int i = z * w + x;
		float top = h[i] + 1;
		float lx = (x - 1) * s, lz = (z - 1) * s;
		boolean floats = under[i] != MapChunk.NONE;
		float lo1 = under[i] != MapChunk.NONE ? under[i] : (voidDim ? top - 8 : base);
		int topRgb = wat[i] > 0 ? shade(c[i], 0.9f) & 0xFFFFFF : c[i];
		for (int d = 0; d < 4; d++) {
			int j = (z + SIDES[d][1]) * w + (x + SIDES[d][0]);
			boolean edge = h[j] == MapChunk.NONE;
			float[] open = minus(lo1, top, bodies(h, under, l2, j, base, voidDim));
			for (int q = 0; q + 1 < open.length; q += 2) {
				float a0 = open[q], a1 = open[q + 1];
				int md = l2.md[i];
				boolean glass = uvs != null && uvs.glass(b[i]);
				if (a1 >= top && md > 0) {
					// 1.6.0: the top block as deep as it goes, then the block under it (a rim on blackstone, glass on
					// a wall, grass on dirt)
					float cut = Math.max(a0, top - md);
					wall(m, topRgb, b[i], d, lx, lz, s, cut, a1, uvs);
					if (glass) glassWall(m, h, b, w, x, z, i, d, lx, lz, s, cut, a1, a1 >= top, true, uvs);
					bodyBelow(m, l2, i, d, lx, lz, s, a0, cut, top, floats ? ub[i] : 0, floats ? uc[i] : 0, uvs);
				} else if (a1 >= top) {
					if (glass) glassWall(m, h, b, w, x, z, i, d, lx, lz, s, a0, a1, true, true, uvs);
					if (edge && floats && a1 - a0 > 3) {
						// open to the void from the top down: the top block for its top 3 blocks, the underside below
						topWall(m, sub, topRgb, b[i], d, lx, lz, s, a1 - 3, a1, uvs);
						wall(m, uc[i], ub[i], d, lx, lz, s, a0, a1 - 3, uvs);
					} else {
						// sticking out above the neighbour: the top block
						topWall(m, sub, topRgb, b[i], d, lx, lz, s, a0, a1, uvs);
					}
				} else {
					// lower parts (below a neighbour's roof or underside): the underside block (standing on the
					// ground: the block under the top block, when known)
					if (floats) wall(m, uc[i], ub[i], d, lx, lz, s, a0, a1, uvs);
					else if (md > 0 && a1 <= top - md) bodyBelow(m, l2, i, d, lx, lz, s, a0, a1, top, (short) 0, 0, uvs);
					else wall(m, topRgb, b[i], d, lx, lz, s, a0, a1, uvs);
				}
			}
		}
	}

	/** Top and walls of the second layer (a little darker: it lies in the shade of what is above it). */
	private static void layer2(Mesh m, Layers l2, short[] h, short[] under, int w, int x, int z, int s, int base, MapRenderer.Uvs uvs) {
		int i = z * w + x;
		if (l2.h[i] == MapChunk.NONE) return;
		float top = l2.h[i] + 1, lx = (x - 1) * s, lz = (z - 1) * s;
		int rgb = shade(l2.c[i], 0.8f) & 0xFFFFFF;
		if (uvs == null) {
			int col = 0xFF000000 | rgb;
			m.ensure(4);
			m.v(lx, top, lz, col, 0, 0); m.v(lx, top, lz + s, col, 0, 0);
			m.v(lx + s, top, lz + s, col, 0, 0); m.v(lx + s, top, lz, col, 0, 0);
		} else {
			float[] t = uvs.top(l2.b[i]);
			int col = uvs.tinted(l2.b[i]) ? 0xFF000000 | rgb : shade(0xFFFFFF, 0.8f);
			Mesh tm = m.to(l2.b[i], uvs);
			tm.ensure(4);
			tm.v(lx, top, lz, col, t[0], t[1]); tm.v(lx, top, lz + s, col, t[0], t[3]);
			tm.v(lx + s, top, lz + s, col, t[2], t[3]); tm.v(lx + s, top, lz, col, t[2], t[1]);
		}
		float lo = l2.under[i] != MapChunk.NONE ? l2.under[i] : base;
		for (int d = 0; d < 4; d++) {
			int j = (z + SIDES[d][1]) * w + (x + SIDES[d][0]);
			float[] open = minus(lo, top, bodies(h, under, l2, j, base, false));
			for (int q = 0; q + 1 < open.length; q += 2) wall(m, rgb, l2.b[i], d, lx, lz, s, open[q], open[q + 1], uvs);
		}
	}

	private static void wall(Mesh m, int rgb, short blk, int d, float lx, float lz, int s, float bottom, float top,
			MapRenderer.Uvs uvs) {
		{
			if (bottom >= top) return;
			if (uvs != null) m = m.to(blk, uvs);
			int col;
			float[] t = null;
			if (uvs != null) {
				t = uvs.side(blk);
				if (uvs.glass(blk)) t = inner(t);
				col = uvs.tinted(blk) && uvs.sideTinted(blk) ? shade(rgb, SIDE_SHADE[d]) : shade(0xFFFFFF, SIDE_SHADE[d]);
			} else col = shade(rgb, SIDE_SHADE[d]);
			float ax, az, bx, bz;
			switch (d) {
				case 0 -> { ax = lx + s; az = lz; bx = lx + s; bz = lz + s; }
				case 1 -> { ax = lx + s; az = lz + s; bx = lx; bz = lz + s; }
				case 2 -> { ax = lx; az = lz + s; bx = lx; bz = lz; }
				default -> { ax = lx; az = lz; bx = lx + s; bz = lz; }
			}
			if (t == null) {
				m.ensure(4);
				m.v(ax, top, az, col, 0, 0); m.v(bx, top, bz, col, 0, 0);
				m.v(bx, bottom, bz, col, 0, 0); m.v(ax, bottom, az, col, 0, 0);
			} else {
				// textures: one block high pieces (a stretched texture looks wrong), at most 24 of them
				float step = Math.max(1, (top - bottom) / 24f);
				for (float y1 = top; y1 > bottom; y1 -= step) {
					float y0 = Math.max(bottom, y1 - step);
					m.ensure(4);
					m.v(ax, y1, az, col, t[0], t[1]); m.v(bx, y1, bz, col, t[2], t[1]);
					m.v(bx, y0, bz, col, t[2], t[3]); m.v(ax, y0, az, col, t[0], t[3]);
				}
			}
		}
	}

	/**
	 * Copies the cells of a w x w grid starting at block (x0, z0), cell size s (the highest known column of each
	 * cell wins). Regions that are not in RAM leave their cells unknown. Returns a sum of the region versions read.
	 */
	private static int sample(MapStore store, int x0, int z0, int s, int w, short[] h, int[] c, short[] b, byte[] wat, short[] under,
			short[] ub, int[] uc, Layers l2) {
		int version = 0;
		Region last = null;
		int lastRx = Integer.MIN_VALUE, lastRz = Integer.MIN_VALUE;
		for (int cz = 0; cz < w; cz++) {
			for (int cx = 0; cx < w; cx++) {
				int bx0 = x0 + cx * s, bz0 = z0 + cz * s;
				int best = MapChunk.NONE, bi = -1;
				MapChunk bestChunk = null;
				for (int dz = 0; dz < s; dz++) for (int dx = 0; dx < s; dx++) {
					int bx = bx0 + dx, bz = bz0 + dz;
					int rx = bx >> 9, rz = bz >> 9;
					if (rx != lastRx || rz != lastRz) {
						last = store.region(rx, rz);
						lastRx = rx; lastRz = rz;
						if (last != null) version += last.version * 31 + rx * 7 + rz;
					}
					if (last == null) continue;
					MapChunk ch;
					synchronized (last) { ch = last.get((bx >> 4) & 31, (bz >> 4) & 31); }
					if (ch == null) continue;
					int i = ((bz & 15) << 4) | (bx & 15);
					short hh = ch.height[i];
					if (hh != MapChunk.NONE && hh > best) { best = hh; bi = i; bestChunk = ch; }
				}
				if (bestChunk != null) {
					int k = cz * w + cx;
					h[k] = (short) best;
					c[k] = bestChunk.color[bi];
					b[k] = bestChunk.block[bi];
					wat[k] = bestChunk.water[bi];
					under[k] = bestChunk.bottom[bi];
					ub[k] = bestChunk.underBlock[bi];
					uc[k] = bestChunk.underColor[bi];
					l2.h[k] = bestChunk.height2[bi];
					l2.b[k] = bestChunk.block2[bi];
					l2.c[k] = bestChunk.color2[bi];
					l2.under[k] = bestChunk.bottom2[bi];
					l2.mb[k] = bestChunk.midBlock[bi];
					l2.mc[k] = bestChunk.midColor[bi];
					l2.md[k] = bestChunk.midDepth[bi];
					l2.bb[k] = bestChunk.baseBlock[bi];
					l2.bc[k] = bestChunk.baseColor[bi];
					l2.bd[k] = bestChunk.baseDepth[bi];
					l2.det[k] = bestChunk.detailDone;
				}
			}
		}
		return version;
	}

	/**
	 * Glass can be looked through on the map (owner 2026-11-29; colour look and the ink map): what is under a glass top
	 * is drawn - the block below its glass (a wall's rim), the ground under a glass roof (second layer), nothing for
	 * glass over the void - and the glass itself as light see-through panes on top ({@link #glassPanes}). Glass that goes
	 * deeper than recorded stays a solid column.
	 */
	static void seeThroughGlass(MapStore store, short[] h, int[] c, short[] b, short[] under, short[] ub, int[] uc, Layers l2,
			short[] gh, int[] gc) {
		java.util.Map<Short, Boolean> glass = new java.util.HashMap<>();
		for (int k = 0; k < h.length; k++) {
			if (h[k] == MapChunk.NONE) continue;
			short id = b[k];
			if (!glass.computeIfAbsent(id, i -> { String n = store.palette.name(i); return n != null && n.endsWith("glass"); })) continue;
			if (l2.md[k] == 0 && l2.h[k] == MapChunk.NONE && under[k] == MapChunk.NONE) continue;   // glass all the way down: stays
			gh[k] = h[k];
			gc[k] = c[k];
			if (l2.md[k] > 0) {
				h[k] -= l2.md[k];
				b[k] = l2.mb[k];
				c[k] = l2.mc[k];
				l2.md[k] = (byte) (l2.bd[k] > 0 ? l2.bd[k] - l2.md[k] : 0);
				l2.mb[k] = l2.bb[k];
				l2.mc[k] = l2.bc[k];
				l2.bd[k] = 0;
			} else if (l2.h[k] != MapChunk.NONE) {
				h[k] = l2.h[k];
				b[k] = l2.b[k];
				c[k] = l2.c[k];
				under[k] = l2.under[k];
				ub[k] = 0;
				l2.h[k] = MapChunk.NONE;
			} else if (under[k] != MapChunk.NONE) {
				h[k] = MapChunk.NONE;
				under[k] = MapChunk.NONE;
			}
		}
	}

	// ------------------------------------------------------------------ caves

	static Mesh caves(MapStore store, MapRenderer.Key k, MapRenderer.Uvs uvs) {
		int size = groupSize(0), ox = k.gx() * size, oz = k.gz() * size;
		Mesh m = new Mesh(k, uvs != null);
		Region r = store.region(ox >> 9, oz >> 9);
		if (r == null) return m;
		int cut = k.cut();
		m.sourceVersion = r.version;
		int lcx0 = (ox >> 4) & 31, lcz0 = (oz >> 4) & 31;
		it.unimi.dsi.fastutil.longs.LongOpenHashSet set = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
		java.util.List<int[]> blocks = new java.util.ArrayList<>();
		synchronized (r) {
			for (int cz = 0; cz < 8; cz++) for (int cx = 0; cx < 8; cx++) {
				MapChunk ch = r.get(lcx0 + cx, lcz0 + cz);
				if (ch == null || ch.caveCount == 0) continue;
				for (int i = 0; i < ch.caveCount; i++) {
					int p = ch.cavePos[i], y = MapChunk.py(p);
					if (y > cut || y < cut - 96) continue;
					int x = cx * 16 + MapChunk.px(p), z = cz * 16 + MapChunk.pz(p);
					set.add(key3(x, y, z));
					blocks.add(new int[] {x, y, z, ch.caveColor[i], ch.caveBlock[i]});
				}
			}
		}
		for (int[] bl : blocks) {
			int x = bl[0], y = bl[1], z = bl[2], rgb = bl[3];
			// darker further below the cut: depth is easier to read
			float depthF = 1f - Math.min(0.45f, (cut - y) * 0.012f);
			float[] t = uvs == null ? null : uvs.top((short) bl[4]);
			boolean tint = uvs != null && uvs.tinted((short) bl[4]);
			cube(m.to((short) bl[4], uvs), x, y, z, rgb, depthF, set, t, uvs == null || tint);
		}
		return m;
	}

	private static long key3(int x, int y, int z) {
		return ((long) (y + 4096) << 32) | ((long) (x & 0xFFFF) << 16) | (z & 0xFFFF);
	}

	private static void cube(Mesh m, int x, int y, int z, int rgb, float f, it.unimi.dsi.fastutil.longs.LongOpenHashSet set,
			float[] t, boolean useColor) {
		int base = useColor ? rgb : 0xFFFFFF;
		float x0 = x, x1 = x + 1, y0 = y, y1 = y + 1, z0 = z, z1 = z + 1;
		float u0 = t == null ? 0 : t[0], v0 = t == null ? 0 : t[1], u1 = t == null ? 0 : t[2], v1 = t == null ? 0 : t[3];
		if (!set.contains(key3(x, y + 1, z))) {
			int c = shade(base, f);
			m.ensure(4);
			m.v(x0, y1, z0, c, u0, v0); m.v(x0, y1, z1, c, u0, v1); m.v(x1, y1, z1, c, u1, v1); m.v(x1, y1, z0, c, u1, v0);
		}
		if (!set.contains(key3(x + 1, y, z))) {
			int c = shade(base, f * 0.66f);
			m.ensure(4);
			m.v(x1, y1, z0, c, u0, v0); m.v(x1, y1, z1, c, u1, v0); m.v(x1, y0, z1, c, u1, v1); m.v(x1, y0, z0, c, u0, v1);
		}
		if (!set.contains(key3(x - 1, y, z))) {
			int c = shade(base, f * 0.66f);
			m.ensure(4);
			m.v(x0, y1, z1, c, u0, v0); m.v(x0, y1, z0, c, u1, v0); m.v(x0, y0, z0, c, u1, v1); m.v(x0, y0, z1, c, u0, v1);
		}
		if (!set.contains(key3(x, y, z + 1))) {
			int c = shade(base, f * 0.82f);
			m.ensure(4);
			m.v(x1, y1, z1, c, u0, v0); m.v(x0, y1, z1, c, u1, v0); m.v(x0, y0, z1, c, u1, v1); m.v(x1, y0, z1, c, u0, v1);
		}
		if (!set.contains(key3(x, y, z - 1))) {
			int c = shade(base, f * 0.82f);
			m.ensure(4);
			m.v(x0, y1, z0, c, u0, v0); m.v(x1, y1, z0, c, u1, v0); m.v(x1, y0, z0, c, u1, v1); m.v(x0, y0, z0, c, u0, v1);
		}
		if (!set.contains(key3(x, y - 1, z))) {
			int c = shade(base, f * 0.5f);
			m.ensure(4);
			m.v(x0, y0, z0, c, u0, v0); m.v(x1, y0, z0, c, u1, v0); m.v(x1, y0, z1, c, u1, v1); m.v(x0, y0, z1, c, u0, v1);
		}
	}
}
