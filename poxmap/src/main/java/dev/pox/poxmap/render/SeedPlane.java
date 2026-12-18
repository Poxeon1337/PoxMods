package dev.pox.poxmap.render;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.pox.poxmap.seed.Seeds;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.GameRenderer;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 1.13.0: biome colours worked out from the seed as a flat sheet under the map (plain and modern looks). It lies just
 * under sea level, so the land you explored covers it and the rest of the world shows its biomes.
 */
public final class SeedPlane {
	private SeedPlane() {}

	private record Gpu(VertexBuffer vb, Seeds.Tile tile, int alpha) {}

	private static final Map<String, Gpu> gpu = new HashMap<>();
	private static final Map<String, Long> lastDraw = new HashMap<>();

	public static void clear() {
		for (Gpu g : gpu.values()) if (g.vb != null) g.vb.close();
		gpu.clear();
		lastDraw.clear();
	}

	/** Height of the sheet in a dimension. */
	public static float planeY(String dim) {
		return switch (dim) {
			case "minecraft:the_end" -> -1f;
			case "minecraft:the_nether" -> 30.5f;
			default -> 61.6f;
		};
	}

	/** Draws the tiles around (cx, cz) within {@code radius} blocks (same matrices as the map). */
	public static void draw(String dim, Matrix4f mvAtOrigin, Matrix4f proj, double ox, double oz, double cx, double cz, double radius, int alpha) {
		ShaderProgram shader = GameRenderer.getPositionColorProgram();
		if (shader == null) return;
		int T = Seeds.TILE;
		int tx0 = (int) Math.floor((cx - radius) / T), tx1 = (int) Math.floor((cx + radius) / T);
		int tz0 = (int) Math.floor((cz - radius) / T), tz1 = (int) Math.floor((cz + radius) / T);
		if ((long) (tx1 - tx0 + 1) * (tz1 - tz0 + 1) > 2500) {
			int cxT = (int) Math.floor(cx / T), czT = (int) Math.floor(cz / T);
			tx0 = cxT - 25; tx1 = cxT + 25; tz0 = czT - 25; tz1 = czT + 25;
		}
		Seeds.Lookup lu = Seeds.lookup(dim);
		if (lu == null) return;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.depthMask(true);
		int built = 0;
		long now = System.currentTimeMillis();
		float y = planeY(dim);
		for (int tz = tz0; tz <= tz1; tz++) for (int tx = tx0; tx <= tx1; tx++) {
			Seeds.Tile t = lu.tile(tx, tz);
			if (t == null) continue;
			String key = dim + "|" + tx + "|" + tz;
			Gpu g = gpu.get(key);
			if (g == null || g.tile != t || g.alpha != alpha) {
				if (built >= 16) continue;
				built++;
				if (g != null && g.vb != null) g.vb.close();
				g = new Gpu(MapRenderer.put(null, mesh(t, y, alpha)), t, alpha);
				gpu.put(key, g);
			}
			lastDraw.put(key, now);
			if (g.vb == null) continue;
			g.vb.bind();
			g.vb.draw(new Matrix4f(mvAtOrigin).translate((float) (tx * (double) T - ox), 0f, (float) (tz * (double) T - oz)), proj, shader);
		}
		VertexBuffer.unbind();
		RenderSystem.disableBlend();
		// tiles not drawn for a while are let go
		if (gpu.size() > 1500) {
			Iterator<Map.Entry<String, Gpu>> it = gpu.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<String, Gpu> e = it.next();
				Long ld = lastDraw.get(e.getKey());
				if (ld == null || now - ld > 10_000) {
					if (e.getValue().vb != null) e.getValue().vb.close();
					it.remove();
					lastDraw.remove(e.getKey());
				}
			}
		}
	}

	/** Cells of one biome next to each other in a row become one quad. */
	private static Mesher.Mesh mesh(Seeds.Tile t, float y, int alpha) {
		Mesher.Mesh m = new Mesher.Mesh(new MapRenderer.Key(0, 0, -5, 9, 0, 0), false);
		int n = Seeds.CELLS, c = Seeds.CELL;
		for (int z = 0; z < n; z++) {
			int x = 0;
			while (x < n) {
				int id = t.ids[z * n + x];
				int e = x + 1;
				while (e < n && t.ids[z * n + e] == id) e++;
				int col = (alpha << 24) | (Seeds.biomeColor(id) & 0xFFFFFF);
				m.ensure(4);
				m.v(x * c, y, z * c, col, 0, 0);
				m.v(x * c, y, (z + 1) * c, col, 0, 0);
				m.v(e * c, y, (z + 1) * c, col, 0, 0);
				m.v(e * c, y, z * c, col, 0, 0);
				x = e;
			}
		}
		return m;
	}
}
