package dev.pox.poxmap.screen;

import dev.pox.poxmap.Config;
import dev.pox.poxmap.data.MapStore;
import dev.pox.poxmap.scroll.Ink;
import dev.pox.poxmap.scroll.Look;
import dev.pox.poxmap.scroll.Quad;
import dev.pox.poxmap.seed.BiomeLook;
import dev.pox.poxmap.seed.Kinds;
import dev.pox.poxmap.seed.Seeds;
import dev.pox.poxmap.ui.Gfx;
import dev.pox.poxmap.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 1.13.0: what the seed tells, drawn over the map in screen space. The scroll: biome patterns in ink (trees, waves,
 * peaks ...) on the land you have not seen, dotted biome borders, biome names in italics, structure symbols (faded in
 * a dotted ring while only the seed tells, full ink with a tick once you have been there). The plain window: biome
 * names on dark plates (the colours are a sheet under the map, render.SeedPlane) and structure plates.
 */
final class SeedLayer {
	private SeedLayer() {}

	static final Identifier SYMBOLS = Identifier.of("poxmap", "textures/seed/symbols.png");
	static final Identifier GLYPHS = Identifier.of("poxmap", "textures/seed/glyphs.png");

	/** The structure under the mouse (this frame). */
	static Seeds.Mark hover;
	static float hoverX, hoverY;

	private static final Map<Integer, BiomeLook.Pattern> patterns = new HashMap<>();

	static BiomeLook.Pattern pattern(int index) {
		return patterns.computeIfAbsent(index, i -> BiomeLook.pattern(Seeds.biomeId(i)));
	}

	/** Symbol of a kind (white, tinted) in the 8 x 3 texture. */
	static void symbol(DrawContext g, int kind, float x, float y, float size, int argb) {
		int col = kind % 8, row = kind / 8;
		Quad.rect(g, SYMBOLS, x, y, size, size, col / 8f, row / 3f, (col + 1) / 8f, (row + 1) / 3f, argb);
	}

	private static void glyph(DrawContext g, BiomeLook.Pattern p, float x, float y, float size, int argb) {
		int i = p.ordinal();
		Quad.rect(g, GLYPHS, x, y, size, size, i / 16f, 0f, (i + 1) / 16f, 1f, argb);
	}

	private static int hash(int x, int z) {
		int h = x * 73856093 ^ z * 19349663;
		h ^= h >>> 13;
		h *= 0x5bd1e995;
		return h ^ (h >>> 15);
	}

	/**
	 * Draws the layer. {@code lk} null = the plain window. Returns nothing; {@link #hover} is set.
	 */
	static void draw(DrawContext g, MapScreen.MapView v, Look lk, int mx, int my) {
		hover = null;
		MinecraftClient mc = MinecraftClient.getInstance();
		Config c = Config.get();
		if (mc.world == null || MapScreen.caves || !Seeds.active()) return;
		if (Seeds.ready() == null) {
			String st = Seeds.state();
			if (!st.isEmpty()) {
				if (lk != null) Ink.draw(g, st, lk.italic(), v.x + 8, v.y + v.h - 14, lk.faded());
				else Gfx.text(g, st, v.x + 6, v.y + v.h - 12, Theme.TEXT_MUTED);
			}
			return;
		}
		String dim = mc.world.getRegistryKey().getValue().toString();
		MapStore store = MapStore.current();
		boolean ink = lk != null;
		float x0 = Float.isNaN(v.clipX0) ? v.x : Math.max(v.x, v.clipX0), x1 = Float.isNaN(v.clipX1) ? v.x + v.w : Math.min(v.x + v.w, v.clipX1);
		float y0 = v.y, y1 = v.y + v.h;
		if (x1 <= x0) return;
		// the part of the world in view (on the sea level plane)
		double py = 63;
		double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
		for (float[] p : new float[][] {{x0, y0}, {x1, y0}, {x0, y1}, {x1, y1}, {(x0 + x1) / 2, (y0 + y1) / 2}}) {
			double[] w = v.onPlane(p[0], p[1], py);
			if (w == null) continue;
			minX = Math.min(minX, w[0]); maxX = Math.max(maxX, w[0]);
			minZ = Math.min(minZ, w[1]); maxZ = Math.max(maxZ, w[1]);
		}
		if (minX > maxX) return;
		double camX = MapScreen.cam.tx, camZ = MapScreen.cam.tz, lim = 6000;
		minX = Math.max(minX, camX - lim); maxX = Math.min(maxX, camX + lim);
		minZ = Math.max(minZ, camZ - lim); maxZ = Math.min(maxZ, camZ + lim);
		double ppb = MapScreen.cam.ppb;

		if (c.seedBiomes) biomes(g, v, lk, dim, store, ink, c, ppb, minX, maxX, minZ, maxZ, x0, x1, y0, y1);
		if (c.seedStructures) structures(g, v, lk, dim, store, ink, ppb, minX, maxX, minZ, maxZ, x0, x1, y0, y1, mx, my);
	}

	// ------------------------------------------------------------------ biomes

	private static void biomes(DrawContext g, MapScreen.MapView v, Look lk, String dim, MapStore store, boolean ink, Config c, double ppb,
			double minX, double maxX, double minZ, double maxZ, float x0, float x1, float y0, float y1) {
		boolean names = !ink ? c.seedBiomeLook != 1 : true;
		Seeds.Lookup lu = Seeds.lookup(dim);
		if (lu == null) return;
		// a world grid fine enough for ~20 px between patterns
		int step = 8;
		while (step * ppb < 20 && step < 2048) step *= 2;
		int gx0 = (int) Math.floor(minX / step) - 1, gx1 = (int) Math.ceil(maxX / step) + 1;
		int gz0 = (int) Math.floor(minZ / step) - 1, gz1 = (int) Math.ceil(maxZ / step) + 1;
		int nx = gx1 - gx0 + 1, nz = gz1 - gz0 + 1;
		if ((long) nx * nz > 9000) return;
		int[] id = new int[nx * nz];
		boolean[] seen = new boolean[nx * nz];
		for (int iz = 0; iz < nz; iz++) for (int ix = 0; ix < nx; ix++) {
			int bx = (gx0 + ix) * step, bz = (gz0 + iz) * step;
			id[iz * nx + ix] = lu.at(bx, bz);
			seen[iz * nx + ix] = store != null && store.chunk(bx >> 4, bz >> 4) != null;
		}
		int inkC = ink ? lk.ink() : 0xFFFFFFFF;
		// names: where each biome's points gather
		Map<Integer, double[]> sum = new HashMap<>();
		for (int iz = 0; iz < nz; iz++) for (int ix = 0; ix < nx; ix++) {
			int b = id[iz * nx + ix];
			if (b < 0) continue;
			int bx = (gx0 + ix) * step, bz = (gz0 + iz) * step;
			double[] p = v.project(bx, 63, bz);
			if (p[0] < x0 - 20 || p[0] > x1 + 20 || p[1] < y0 - 20 || p[1] > y1 + 20) continue;
			if (ink && !seen[iz * nx + ix]) {
				// the pattern, a little off the grid so it looks drawn by hand
				int h = hash(gx0 + ix, gz0 + iz);
				float jx = ((h & 255) / 255f - 0.5f) * 0.6f * step, jz = (((h >> 8) & 255) / 255f - 0.5f) * 0.6f * step;
				BiomeLook.Pattern pt = pattern(b);
				if (pt != BiomeLook.Pattern.NONE) {
					double[] q = v.project(bx + jx, 63, bz + jz);
					float s = 11;
					glyph(g, pt, (float) q[0] - s / 2, (float) q[1] - s * 0.8f, s, Quad.alpha(inkC, 0.62f));
				}
			}
			double[] sm = sum.computeIfAbsent(b, k -> new double[3]);
			sm[0] += p[0]; sm[1] += p[1]; sm[2]++;
		}
		if (ink) borders(g, v, lu, store, inkC, step, minX, maxX, minZ, maxZ, x0, x1, y0, y1);
		if (!names) return;
		for (Map.Entry<Integer, double[]> e : sum.entrySet()) {
			double[] sm = e.getValue();
			if (sm[2] < 6) continue;
			double cx = sm[0] / sm[2], cy = sm[1] / sm[2];
			// the point of this biome nearest to the middle of its points
			double best = Double.MAX_VALUE, bx = cx, by = cy;
			for (int iz = 0; iz < nz; iz++) for (int ix = 0; ix < nx; ix++) {
				if (id[iz * nx + ix] != e.getKey()) continue;
				double[] p = v.project((gx0 + ix) * step, 63, (gz0 + iz) * step);
				double d = (p[0] - cx) * (p[0] - cx) + (p[1] - cy) * (p[1] - cy);
				if (d < best) { best = d; bx = p[0]; by = p[1]; }
			}
			if (bx < x0 + 10 || bx > x1 - 10 || by < y0 + 8 || by > y1 - 8) continue;
			String name = BiomeLook.name(Seeds.biomeId(e.getKey()));
			if (ink) {
				int w = Ink.width(name, lk.italic());
				Quad.fill(g, (float) bx - w / 2f - 3, (float) by - 1, (float) bx + w / 2f + 3, (float) by - 1, (float) bx + w / 2f + 3, (float) by + 10,
					(float) bx - w / 2f - 3, (float) by + 10, 0x70E9DAB4);
				Ink.draw(g, name, lk.italic(), (float) bx - w / 2f, (float) by, Quad.alpha(lk.ink(), 0.95f));
			} else {
				int w = Gfx.width(name);
				int lx = (int) Math.round(bx - w / 2.0), ly = (int) Math.round(by);
				Gfx.fill(g, lx - 3, ly - 2, w + 6, 12, 0xC00E0F12);
				Gfx.text(g, name, lx, ly, Theme.TEXT);
			}
		}
	}

	/**
	 * Dotted lines between biomes, from a grid four times finer than the patterns (so they follow the land), one dot
	 * every few pixels.
	 */
	private static void borders(DrawContext g, MapScreen.MapView v, Seeds.Lookup lu, MapStore store, int inkC, int step,
			double minX, double maxX, double minZ, double maxZ, float x0, float x1, float y0, float y1) {
		int fs = Math.max(Seeds.CELL, step / 4);
		int gx0 = (int) Math.floor(minX / fs), gx1 = (int) Math.ceil(maxX / fs);
		int gz0 = (int) Math.floor(minZ / fs), gz1 = (int) Math.ceil(maxZ / fs);
		while ((long) (gx1 - gx0 + 1) * (gz1 - gz0 + 1) > 60000) {
			fs *= 2;
			gx0 = (int) Math.floor(minX / fs); gx1 = (int) Math.ceil(maxX / fs);
			gz0 = (int) Math.floor(minZ / fs); gz1 = (int) Math.ceil(maxZ / fs);
		}
		int nx = gx1 - gx0 + 1, nz = gz1 - gz0 + 1;
		int[] id = new int[nx * nz];
		for (int iz = 0; iz < nz; iz++) for (int ix = 0; ix < nx; ix++) id[iz * nx + ix] = lu.at((gx0 + ix) * fs, (gz0 + iz) * fs);
		// one dot per ~4 px: thin the border cells by their position
		double[] o = v.project(0, 63, 0), e = v.project(fs, 63, 0);
		double cellPx = Math.max(0.5, Math.hypot(e[0] - o[0], e[1] - o[1]));
		int every = Math.max(1, (int) Math.round(4 / cellPx));
		int c = Quad.alpha(inkC, 0.7f);
		for (int iz = 0; iz < nz - 1; iz++) for (int ix = 0; ix < nx - 1; ix++) {
			int b = id[iz * nx + ix];
			if (b < 0) continue;
			int r = id[iz * nx + ix + 1], d = id[(iz + 1) * nx + ix];
			boolean br = r >= 0 && r != b, bd = d >= 0 && d != b;
			if (!br && !bd) continue;
			if (((gx0 + ix) + (gz0 + iz)) % every != 0) continue;
			int bx = (gx0 + ix) * fs, bz = (gz0 + iz) * fs;
			if (store != null && store.chunk(bx >> 4, bz >> 4) != null) continue;
			double[] p = v.project(bx + (br ? fs / 2.0 : 0), 63, bz + (bd && !br ? fs / 2.0 : 0));
			float px = (float) p[0], py = (float) p[1];
			if (px < x0 || px > x1 || py < y0 || py > y1) continue;
			Quad.fill(g, px - 0.75f, py - 0.75f, px + 0.75f, py - 0.75f, px + 0.75f, py + 0.75f, px - 0.75f, py + 0.75f, c);
		}
	}

	// ------------------------------------------------------------------ structures

	private static void structures(DrawContext g, MapScreen.MapView v, Look lk, String dim, MapStore store, boolean ink, double ppb,
			double minX, double maxX, double minZ, double maxZ, float x0, float x1, float y0, float y1, int mx, int my) {
		List<Seeds.Mark> marks = Seeds.structures(dim, (int) minX - 64, (int) minZ - 64, (int) maxX + 64, (int) maxZ + 64);
		if (marks.size() > 600) return;
		boolean labels = marks.size() <= 40;
		double bestD = 11 * 11;
		Seeds.Mark best = null;
		float bx = 0, by = 0;
		float size = ink ? 20 : 12;
		for (Seeds.Mark m : marks) {
			int y = m.f().y() == 0 ? 64 : m.f().y();
			double[] p = v.project(m.f().x(), y, m.f().z());
			float sx = (float) p[0], sy = (float) p[1];
			if (sx < x0 - 10 || sx > x1 + 10 || sy < y0 - 10 || sy > y1 + 10) continue;
			boolean seen = store != null && store.chunk(m.f().x() >> 4, m.f().z() >> 4) != null;
			if (ink) {
				int inkC = lk.ink();
				if (!seen) {
					Quad.fill(g, sx - 11, sy - 11, sx + 11, sy - 11, sx + 11, sy + 11, sx - 11, sy + 11, 0x40E9DAB4);
					symbol(g, Kinds.RING, sx - 14, sy - 14, 28, Quad.alpha(inkC, 0.65f));
				}
				symbol(g, m.kind(), sx - size / 2, sy - size / 2, size, Quad.alpha(inkC, seen ? 1f : 0.6f));
				if (seen) symbol(g, Kinds.TICK, sx + 6, sy - 13, 9, lk.redInk());
				if (labels) {
					String t = m.name() + (seen ? "" : "?");
					int w = Ink.width(t, lk.hand());
					Ink.draw(g, t, lk.hand(), sx - w / 2f, sy + 12, Quad.alpha(inkC, seen ? 1f : 0.7f));
				}
			} else {
				int ix = Math.round(sx), iy = Math.round(sy);
				Gfx.box(g, ix - 8, iy - 8, 16, 16, seen ? Theme.PANEL_LIGHT : Theme.INPUT_BG, seen ? Theme.ACCENT : Theme.PANEL_BORDER);
				symbol(g, m.kind(), ix - 6, iy - 6, 12, seen ? 0xFFFFFFFF : 0xFFA3A9B2);
			}
			double d = (sx - mx) * (sx - mx) + (sy - my) * (sy - my);
			if (d < bestD) {
				bestD = d;
				best = m;
				bx = sx;
				by = sy;
			}
		}
		hover = best;
		hoverX = bx;
		hoverY = by;
		if (best != null && !ink) tooltip(g, best, store, bx, by);
		if (best != null && ink && !labels) {
			boolean seen = store != null && store.chunk(best.f().x() >> 4, best.f().z() >> 4) != null;
			String t = best.name() + (seen ? "" : "?");
			int w = Ink.width(t, lk.hand());
			Ink.draw(g, t, lk.hand(), bx - w / 2f, by + 12, lk.ink());
		}
	}

	private static void tooltip(DrawContext g, Seeds.Mark m, MapStore store, float x, float y) {
		boolean seen = store != null && store.chunk(m.f().x() >> 4, m.f().z() >> 4) != null;
		MinecraftClient mc = MinecraftClient.getInstance();
		String l1 = m.name() + (m.variant().isEmpty() ? "" : " (" + m.variant() + ")");
		String l2 = seen ? "You have been here" : "From the seed - not seen yet";
		String l3 = m.f().x() + ", " + m.f().z();
		if (mc.player != null) {
			double d = Math.hypot(m.f().x() - mc.player.getX(), m.f().z() - mc.player.getZ());
			l3 = (int) d + " blocks " + direction(m.f().x() - mc.player.getX(), m.f().z() - mc.player.getZ()) + "  -  " + BiomeLook.name(m.f().biome());
		}
		int w = Math.max(Gfx.width(l1), Math.max(Gfx.width(l2), Gfx.width(l3))) + 10;
		int tx = (int) x + 12, ty = (int) y - 18;
		var mm = g.getMatrices();
		mm.push();
		mm.translate(0, 0, 400);
		Gfx.box(g, tx, ty, w, 36, Theme.PANEL, Theme.PANEL_BORDER);
		Gfx.text(g, l1, tx + 5, ty + 3, Theme.WHITE);
		Gfx.text(g, l2, tx + 5, ty + 14, seen ? Theme.GOOD : Theme.CONFLICT);
		Gfx.text(g, l3, tx + 5, ty + 25, Theme.TEXT_DIM);
		mm.pop();
	}

	/** "north-east" etc. from a block step (north = -z). */
	static String direction(double dx, double dz) {
		String[] n = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
		double a = Math.toDegrees(Math.atan2(dz, dx));
		int i = (int) Math.round(((a % 360) + 360) % 360 / 45.0) % 8;
		return n[i];
	}

	static String shortDirection(double dx, double dz) {
		String[] n = {"E", "SE", "S", "SW", "W", "NW", "N", "NE"};
		double a = Math.toDegrees(Math.atan2(dz, dx));
		int i = (int) Math.round(((a % 360) + 360) % 360 / 45.0) % 8;
		return n[i];
	}
}
