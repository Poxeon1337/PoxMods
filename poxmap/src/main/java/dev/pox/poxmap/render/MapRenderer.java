package dev.pox.poxmap.render;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.pox.poxmap.Config;
import dev.pox.poxmap.PoxMap;
import dev.pox.poxmap.data.MapStore;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gl.VertexBuffer;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Draws the map: one vertex buffer per group (built on a background thread, uploaded a few per frame), coarser groups
 * when zoomed out. GPU memory is limited (setting "Memory"); groups not drawn for a while are freed first.
 */
public final class MapRenderer {
	private MapRenderer() {}

	/** A mesh: group position, level of detail, layer (0 surface, 1 caves), cut height (caves), look (0 colours, 1 textures). */
	/** Style used whatever the setting (the scroll draws its ink from the colour look), -1 = the setting. */
	public static int forceStyle = -1;
	/** Test bench: groups with see-through glass on the graphics card, and their level of detail. */
	public static String glassInfo() {
		StringBuilder b = new StringBuilder();
		for (var e : gpu.entrySet()) if (e.getValue().glass != null) b.append(e.getKey().lod()).append('/').append(e.getKey().style()).append(' ');
		return b.toString();
	}

	/** Strength of the see-through glass panes (the ink map draws only their frame, so what is under them keeps its lines). */
	public static float glassAlpha = 1f;

	public record Key(int gx, int gz, int lod, int layer, int cut, int style) {}

	private static final class Gpu {
		VertexBuffer vb;
		/** Chests, drawn with the chest texture atlas. */
		VertexBuffer chest;
		/** See-through glass (colour look), drawn last with blending. */
		VertexBuffer glass, glassFrame;
		int verts;
		int sourceVersion;
		long lastDraw;
		long builtAt;
	}

	private static final Map<Key, Gpu> gpu = new HashMap<>();
	private static final Set<Key> pending = ConcurrentHashMap.newKeySet();
	private static final ConcurrentLinkedQueue<Mesher.Mesh> done = new ConcurrentLinkedQueue<>();
	private static ExecutorService worker;
	private static MapStore gpuFor;
	private static long gpuVerts;
	private static Uvs uvs;
	/** Measured: meshes built, ms spent building them (background thread), vertices on the GPU, last frame's draw time. */
	public static volatile long built, buildNanos;
	public static double lastDrawMs;

	private static ExecutorService worker() {
		if (worker == null) worker = Executors.newSingleThreadExecutor(r -> {
			Thread t = new Thread(r, "PoxMap meshes");
			t.setDaemon(true);
			t.setPriority(Thread.MIN_PRIORITY + 1);
			return t;
		});
		return worker;
	}

	/** Frees everything on the graphics card (map or look changed, resource reload). Render thread. */
	public static void clear() {
		for (Gpu g : gpu.values()) { if (g.vb != null) g.vb.close(); if (g.chest != null) g.chest.close(); if (g.glass != null) g.glass.close(); if (g.glassFrame != null) g.glassFrame.close(); }
		gpu.clear();
		pending.clear();
		done.clear();
		gpuVerts = 0;
		uvs = null;
		DetailRenderer.clear();
	}

	public static long gpuVertices() {
		return gpuVerts + DetailRenderer.vertices();
	}

	// ------------------------------------------------------------------ texture coordinates per block

	/** Top / side texture coordinates of each palette block in the block atlas (render thread fills, worker reads). */
	public static final class Uvs {
		private final Map<Integer, float[]> top = new ConcurrentHashMap<>(), side = new ConcurrentHashMap<>();
		private final Map<Integer, Boolean> tint = new ConcurrentHashMap<>(), sideTint = new ConcurrentHashMap<>();
		private static final float[] NONE = {0, 0, 0, 0};
		int filled;

		float[] top(short id) { return top.getOrDefault((int) id, NONE); }
		float[] side(short id) { return side.getOrDefault((int) id, NONE); }
		boolean tinted(short id) { return tint.getOrDefault((int) id, Boolean.FALSE); }
		boolean sideTinted(short id) { return sideTint.getOrDefault((int) id, Boolean.FALSE); }
		private final java.util.Set<Integer> chests = ConcurrentHashMap.newKeySet();
		/** Chests are block entities: their texture is in the chest atlas (the block model only has planks). */
		boolean chestAtlas(short id) { return chests.contains((int) id); }
		private final java.util.Set<Integer> glass = ConcurrentHashMap.newKeySet();
		/** Glass blocks (1.6.0): drawn connected - a frame only around the whole pane, not around every block. */
		boolean glass(short id) { return glass.contains((int) id); }

		/** Looks up the textures of palette entries that are new since the last call. */
		void fill(MapStore store) {
			MinecraftClient mc = MinecraftClient.getInstance();
			Random rnd = Random.create(42);
			// the blocks under grass & co. (Mesher.Sub) get their textures too
			for (int k = 0; k < store.palette.size(); k++) {
				String below = Mesher.Sub.below(store.palette.name(k));
				if (below != null) store.palette.id(below);
			}
			int n = store.palette.size();
			for (int i = filled; i < n; i++) {
				String name = store.palette.name(i);
				try {
					Identifier id = Identifier.tryParse(name);
					Block b = id == null ? null : Registries.BLOCK.get(id);
					if (b == null) continue;
					BlockState st = b.getDefaultState();
					if (name.endsWith("glass")) glass.add(i);
					Sprite ts, ss;
					boolean t = false, stint = false;
					net.minecraft.client.util.SpriteIdentifier chestTex = switch (name) {
						case "minecraft:chest" -> net.minecraft.client.render.TexturedRenderLayers.NORMAL;
						case "minecraft:trapped_chest" -> net.minecraft.client.render.TexturedRenderLayers.TRAPPED;
						case "minecraft:ender_chest" -> net.minecraft.client.render.TexturedRenderLayers.ENDER;
						default -> null;
					};
					if (chestTex != null) {
						// chest texture (64 x 64): lid outside at 28,0..42,14 (14,0..28,14 is the lid's inside), body front
						// at 14,33..28,43
						Sprite cs = chestTex.getSprite();
						float du = cs.getMaxU() - cs.getMinU(), dv = cs.getMaxV() - cs.getMinV();
						top.put(i, new float[] {cs.getMinU() + du * 28 / 64f, cs.getMinV(), cs.getMinU() + du * 42 / 64f, cs.getMinV() + dv * 14 / 64f});
						side.put(i, new float[] {cs.getMinU() + du * 14 / 64f, cs.getMinV() + dv * 33 / 64f, cs.getMinU() + du * 28 / 64f, cs.getMinV() + dv * 43 / 64f});
						tint.put(i, false);
						sideTint.put(i, false);
						chests.add(i);
						continue;
					}
					if (!st.getFluidState().isEmpty()) {
						boolean water = name.contains("water");
						ts = ss = mc.getSpriteAtlas(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE)
							.apply(Identifier.ofVanilla(water ? "block/water_still" : "block/lava_still"));
						t = stint = water;
					} else {
						BakedModel m = mc.getBlockRenderManager().getModel(st);
						List<BakedQuad> up = m.getQuads(st, Direction.UP, rnd);
						List<BakedQuad> north = m.getQuads(st, Direction.NORTH, rnd);
						if (up.isEmpty()) up = m.getQuads(st, null, rnd);
						ts = up.isEmpty() ? m.getParticleSprite() : up.get(0).getSprite();
						t = !up.isEmpty() && up.get(0).hasColor();
						ss = north.isEmpty() ? ts : north.get(0).getSprite();
						stint = !north.isEmpty() && north.get(0).hasColor();
					}
					top.put(i, new float[] {ts.getMinU(), ts.getMinV(), ts.getMaxU(), ts.getMaxV()});
					side.put(i, new float[] {ss.getMinU(), ss.getMinV(), ss.getMaxU(), ss.getMaxV()});
					tint.put(i, t);
					sideTint.put(i, stint);
				} catch (Exception e) {
					PoxMap.LOG.debug("[PoxMap] no texture for " + name + ": " + e);
				}
			}
			filled = n;
		}
	}

	// ------------------------------------------------------------------ requesting and uploading

	private static void request(MapStore store, Key k, boolean caves, int stamp) {
		if (!pending.add(k)) return;
		Uvs u = k.style() == 1 ? uvs : null;
		boolean relief = Config.get().relief;
		worker().execute(() -> {
			try {
				if (MapStore.current() != store) return;
				long t0 = System.nanoTime();
				Mesher.Mesh m = caves ? Mesher.caves(store, k, u) : Mesher.surface(store, k, u, relief);
				m.sourceVersion = stamp;
				buildNanos += System.nanoTime() - t0;
				built++;
				done.add(m);
			} catch (Throwable t) {
				PoxMap.LOG.warn("[PoxMap] mesh failed: " + t);
				pending.remove(k);
			}
		});
	}

	/** Uploads finished meshes, at most ~4 ms of work per frame. */
	private static void upload() {
		long start = System.nanoTime();
		Mesher.Mesh m;
		while ((m = done.poll()) != null) {
			pending.remove(m.key);
			Gpu g = gpu.computeIfAbsent(m.key, k -> new Gpu());
			g.sourceVersion = m.sourceVersion;
			g.builtAt = System.currentTimeMillis();
			gpuVerts -= g.verts;
			g.vb = put(g.vb, m);
			g.chest = put(g.chest, m.chest);
			g.glass = put(g.glass, m.glass);
			g.glassFrame = put(g.glassFrame, m.glassFrame);
			g.verts = m.verts + (m.chest == null ? 0 : m.chest.verts) + (m.glass == null ? 0 : m.glass.verts) + (m.glassFrame == null ? 0 : m.glassFrame.verts);
			gpuVerts += g.verts;
			if (System.nanoTime() - start > 4_000_000) break;
		}
	}

	/** Uploads a mesh into a vertex buffer (made / freed as needed); returns the buffer or null when empty. */
	static VertexBuffer put(VertexBuffer vb, Mesher.Mesh m) {
		if (m == null || m.verts == 0) {
			if (vb != null) vb.close();
			return null;
		}
		boolean tex = m.uv != null;
		VertexFormat fmt = tex ? VertexFormats.POSITION_TEXTURE_COLOR : VertexFormats.POSITION_COLOR;
		try (BufferAllocator alloc = new BufferAllocator(m.verts * fmt.getVertexSizeByte() + 64)) {
			BufferBuilder bb = new BufferBuilder(alloc, m.lines ? VertexFormat.DrawMode.DEBUG_LINES : quads(), fmt);
			for (int i = 0; i < m.verts; i++) {
				bb.vertex(m.pos[i * 3], m.pos[i * 3 + 1], m.pos[i * 3 + 2]);
				if (tex) bb.texture(m.uv[i * 2], m.uv[i * 2 + 1]);
				bb.color(m.col[i]);
			}
			BuiltBuffer built = bb.endNullable();
			if (built == null) {
				if (vb != null) vb.close();
				return null;
			}
			if (vb == null) vb = new VertexBuffer(VertexBuffer.Usage.values()[0]);
			vb.bind();
			vb.upload(built);
			VertexBuffer.unbind();
			return vb;
		}
	}

	private static VertexFormat.DrawMode quadsMode;

	static VertexFormat.DrawMode quads() {
		if (quadsMode == null)
			for (VertexFormat.DrawMode mode : VertexFormat.DrawMode.values())
				if (mode.firstVertexCount == 4 && mode.additionalVertexCount == 4 && !mode.shareVertices) { quadsMode = mode; break; }
		return quadsMode;
	}

	/** Frees the least recently drawn meshes above the GPU memory limit. */
	private static void trim() {
		long limitVerts = Config.get().memoryMb * 1024L * 1024L / 16;
		if (gpuVerts <= limitVerts) return;
		List<Map.Entry<Key, Gpu>> list = new ArrayList<>(gpu.entrySet());
		list.sort((a, b) -> Long.compare(a.getValue().lastDraw, b.getValue().lastDraw));
		long now = System.currentTimeMillis();
		for (Map.Entry<Key, Gpu> e : list) {
			if (gpuVerts <= limitVerts * 0.8) break;
			if (now - e.getValue().lastDraw < 500) break;   // drawn just now
			Gpu g = e.getValue();
			if (g.vb != null) g.vb.close();
			if (g.chest != null) g.chest.close();
			if (g.glass != null) g.glass.close();
			if (g.glassFrame != null) g.glassFrame.close();
			gpuVerts -= g.verts;
			gpu.remove(e.getKey());
		}
	}

	// ------------------------------------------------------------------ drawing

	/** Level of detail for a zoom (GUI pixels per block). */
	public static int lodFor(double ppb) {
		double real = ppb * MinecraftClient.getInstance().getWindow().getScaleFactor();
		double want = switch (Config.get().detail) { case 0 -> 3.0; case 2 -> 0.8; default -> 1.5; };
		int lod = 0;
		while (lod < 4 && real * (1 << lod) < want) lod++;
		return lod;
	}

	private static int shownLod = -1, shownLayer = -1, shownCut, shownStyle = -1;

	/**
	 * Draws all groups within {@code radius} blocks of (cx, cz). {@code mvAtOrigin}: world -> GUI matrix for world
	 * positions relative to (ox, oz) (keeps the floats small far from 0,0).
	 *
	 * @param caves draw the cave layer up to {@code cut} instead of the surface
	 */
	public static void draw(MapStore store, Matrix4f mvAtOrigin, Matrix4f proj, double ox, double oz, double cx, double cz,
			double radius, int lod, boolean caves, int cut) {
		long t0 = System.nanoTime();
		if (store != gpuFor) {
			clear();
			gpuFor = store;
			shownLod = -1;
		}
		int style = forceStyle >= 0 ? forceStyle : Math.max(0, Config.get().style);
		if (style == 1) {
			if (uvs == null) uvs = new Uvs();
			if (uvs.filled < store.palette.size()) uvs.fill(store);
		}
		upload();
		if (caves) lod = 0;
		int layer = caves ? 1 : 0, kcut = caves ? cut : 0;
		List<Key> want = keys(store, cx, cz, radius, lod, layer, kcut, style);
		long now = System.currentTimeMillis();
		int ready = 0, requests = 0;
		for (Key k : want) {
			Gpu g = gpu.get(k);
			int stamp = stamp(store, k);
			boolean loaded = store.region(Math.floorDiv(k.gx() * Mesher.groupSize(k.lod()), 512),
				Math.floorDiv(k.gz() * Mesher.groupSize(k.lod()), 512)) != null;
			if (g != null) ready++;
			boolean stale = g == null || (g.sourceVersion != stamp && now - g.builtAt > 1500);
			if (loaded && stale && !pending.contains(k) && requests < 16) {
				request(store, k, caves, stamp);
				requests++;
			}
		}
		// while a new level of detail / layer is being built, the old complete one stays on screen (no holes)
		List<Key> show = want;
		boolean complete = ready >= want.size();
		if (complete) {
			shownLod = lod; shownLayer = layer; shownCut = kcut; shownStyle = style;
		} else if (shownLod >= 0 && (shownLod != lod || shownLayer != layer || shownCut != kcut) && shownStyle == style) {
			show = keys(store, cx, cz, radius, shownLod, shownLayer, shownCut, style);
		}
		// 1.12.0 building details: groups near the middle are drawn block by block (cells) plus the simple columns
		// of the chunks without details (layer 2); until all of a group is built, the simple group stays
		int range = !caves && Config.get().detailRange > 0 ? DetailRenderer.RANGE[Config.get().detailRange] : 0;
		List<Key> cells = new ArrayList<>();
		if (range > 0) {
			DetailRenderer.upload();
			int[] req = {0};
			List<Key> mixed = new ArrayList<>(show.size());
			for (Key k : show) {
				if (k.lod() == 0 && k.layer() == 0 && near(k, cx, cz, range)) {
					Key k2 = new Key(k.gx(), k.gz(), 0, 2, 0, k.style());
					Gpu g2 = gpu.get(k2);
					int stamp = stamp(store, k2);
					boolean stale = g2 == null || (g2.sourceVersion != stamp && now - g2.builtAt > 1500);
					if (stale && !pending.contains(k2) && requests < 24) {
						request(store, k2, false, stamp);
						requests++;
					}
					List<Key> cs = DetailRenderer.cellsOf(store, k, style, req);
					if (g2 != null && cs != null) {
						mixed.add(k2);
						cells.addAll(cs);
						continue;
					}
				}
				mixed.add(k);
			}
			show = mixed;
		}
		lastDetailCells = cells.size();
		ShaderProgram shader = style == 1 ? GameRenderer.getPositionTexColorProgram() : GameRenderer.getPositionColorProgram();
		if (shader == null) return;
		if (style == 1) RenderSystem.setShaderTexture(0, SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
		RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		boolean anyChest = false;
		for (Key k : show) {
			Gpu g = gpu.get(k);
			if (g == null) continue;
			g.lastDraw = now;
			anyChest |= g.chest != null;
			if (g.vb == null) continue;
			g.vb.bind();
			g.vb.draw(groupMatrix(mvAtOrigin, k, ox, oz), proj, shader);
		}
		if (!cells.isEmpty()) DetailRenderer.drawSolid(cells, mvAtOrigin, proj, ox, oz, shader);
		if (anyChest && style == 1) {
			// chests come from their own texture atlas
			RenderSystem.setShaderTexture(0, net.minecraft.client.render.TexturedRenderLayers.CHEST_ATLAS_TEXTURE);
			for (Key k : show) {
				Gpu g = gpu.get(k);
				if (g == null || g.chest == null) continue;
				g.chest.bind();
				g.chest.draw(groupMatrix(mvAtOrigin, k, ox, oz), proj, shader);
			}
			RenderSystem.setShaderTexture(0, SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
		}
		if (!cells.isEmpty()) DetailRenderer.drawTranslucent(cells, mvAtOrigin, proj, ox, oz, shader);
		// see-through glass over everything else, without hiding what is behind it
		boolean anyGlass = !cells.isEmpty() && DetailRenderer.anyGlass(cells);
		for (Key k : show) { Gpu g = gpu.get(k); if (g != null && (g.glass != null || g.glassFrame != null)) { anyGlass = true; break; } }
		if (anyGlass && style == 0) {
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			RenderSystem.depthMask(false);
			RenderSystem.setShaderColor(1f, 1f, 1f, glassAlpha);
			if (glassAlpha > 0.001f) for (Key k : show) {
				Gpu g = gpu.get(k);
				if (g == null || g.glass == null) continue;
				g.glass.bind();
				g.glass.draw(groupMatrix(mvAtOrigin, k, ox, oz), proj, shader);
			}
			if (glassAlpha > 0.001f && !cells.isEmpty()) DetailRenderer.drawGlass(cells, mvAtOrigin, proj, ox, oz, shader, false);
			RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
			for (Key k : show) {
				Gpu g = gpu.get(k);
				if (g == null || g.glassFrame == null) continue;
				g.glassFrame.bind();
				g.glassFrame.draw(groupMatrix(mvAtOrigin, k, ox, oz), proj, shader);
			}
			if (!cells.isEmpty()) DetailRenderer.drawGlass(cells, mvAtOrigin, proj, ox, oz, shader, true);
			RenderSystem.depthMask(true);
			RenderSystem.disableBlend();
			RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		}
		VertexBuffer.unbind();
		trim();
		DetailRenderer.trim();
		lastDrawMs = (System.nanoTime() - t0) / 1e6;
	}

	/** Bench / settings: detail cells drawn in the last frame. */
	public static int lastDetailCells;

	/** Measured: detail cells built, ms spent (bench). */
	public static String detailInfo() {
		return "cells built " + DetailRenderer.built + ", " + String.format(java.util.Locale.ROOT, "%.1f", DetailRenderer.buildNanos / 1e6)
			+ " ms, blocks " + DetailMesher.blocksDrawn + " (failed " + DetailMesher.blocksFailed + "), drawn now " + lastDetailCells
			+ ", vertices " + DetailRenderer.vertices();
	}

	/** A group of the simple map lies (partly) within {@code range} blocks of the middle. */
	private static boolean near(Key k, double cx, double cz, int range) {
		int size = Mesher.groupSize(k.lod());
		double x0 = k.gx() * (double) size, z0 = k.gz() * (double) size;
		double dx = Math.max(0, Math.max(x0 - cx, cx - (x0 + size))), dz = Math.max(0, Math.max(z0 - cz, cz - (z0 + size)));
		return dx * dx + dz * dz <= (double) range * range;
	}

	private static Matrix4f groupMatrix(Matrix4f mvAtOrigin, Key k, double ox, double oz) {
		int gs = Mesher.groupSize(k.lod());
		return new Matrix4f(mvAtOrigin).translate((float) (k.gx() * (double) gs - ox), 0f, (float) (k.gz() * (double) gs - oz));
	}

	private static List<Key> keys(MapStore store, double cx, double cz, double radius, int lod, int layer, int cut, int style) {
		int size = Mesher.groupSize(lod), per = 512 / size;
		List<Key> want = new ArrayList<>();
		for (long[] rc : store.allRegions()) {
			double rx0 = rc[0] * 512.0, rz0 = rc[1] * 512.0;
			if (rx0 > cx + radius || rx0 + 512 < cx - radius || rz0 > cz + radius || rz0 + 512 < cz - radius) continue;
			for (int gz = 0; gz < per; gz++) for (int gx = 0; gx < per; gx++) {
				double x0 = rx0 + gx * size, z0 = rz0 + gz * size;
				double dx = Math.max(0, Math.max(x0 - cx, cx - (x0 + size))), dz = Math.max(0, Math.max(z0 - cz, cz - (z0 + size)));
				if (dx * dx + dz * dz > radius * radius) continue;
				want.add(new Key((int) (rc[0] * per + gx), (int) (rc[1] * per + gz), lod, layer, cut, style));
			}
		}
		// nearest first, so the middle of the view fills in first
		want.sort((a, b) -> Double.compare(dist(a, size, cx, cz), dist(b, size, cx, cz)));
		return want;
	}

	private static double dist(Key k, int size, double cx, double cz) {
		double x = k.gx() * (double) size + size / 2.0 - cx, z = k.gz() * (double) size + size / 2.0 - cz;
		return x * x + z * z;
	}

	/** Versions of the regions a mesh reads (its own and, for the surface's edges, the ones around it). */
	private static int stamp(MapStore store, Key k) {
		int size = Mesher.groupSize(k.lod());
		int rx = Math.floorDiv(k.gx() * size, 512), rz = Math.floorDiv(k.gz() * size, 512);
		if (k.layer() == 1) {
			var r = store.region(rx, rz);
			return r == null ? 0 : r.version + 1;
		}
		int h = 17;
		for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
			boolean edge = dx != 0 || dz != 0;
			if (edge) {
				// only neighbours the group touches
				int x0 = k.gx() * size, z0 = k.gz() * size;
				int nx = Math.floorDiv(dx < 0 ? x0 - 1 : dx > 0 ? x0 + size : x0, 512);
				int nz = Math.floorDiv(dz < 0 ? z0 - 1 : dz > 0 ? z0 + size : z0, 512);
				if (nx == rx && nz == rz) continue;
				var r = store.region(nx, nz);
				h = h * 31 + (r == null ? 0 : r.version + 1);
			} else {
				var r = store.region(rx, rz);
				h = h * 31 + (r == null ? 0 : r.version + 1);
			}
		}
		return h;
	}
}
