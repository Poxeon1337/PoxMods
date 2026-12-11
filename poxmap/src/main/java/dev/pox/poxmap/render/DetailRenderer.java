package dev.pox.poxmap.render;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.pox.poxmap.Config;
import dev.pox.poxmap.PoxMap;
import dev.pox.poxmap.data.MapStore;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gl.VertexBuffer;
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
 * 1.12.0 building details on the graphics card: one vertex buffer set per cell of 32 x 32 blocks (built on a thread of
 * its own by {@link DetailMesher}), drawn instead of the simple columns near the middle of the map.
 */
final class DetailRenderer {
	private DetailRenderer() {}

	/** Range of each setting step in blocks (0 = off). */
	static final int[] RANGE = {0, 64, 128, 256, 512};

	static final class Gpu {
		VertexBuffer main, trans, glass, frame;
		int verts, sourceVersion;
		long lastDraw, builtAt;
	}

	private static final Map<MapRenderer.Key, Gpu> gpu = new HashMap<>();
	private static final Set<MapRenderer.Key> pending = ConcurrentHashMap.newKeySet();
	private static final ConcurrentLinkedQueue<Mesher.Mesh> done = new ConcurrentLinkedQueue<>();
	private static ExecutorService worker;
	private static long verts;
	/** Measured: cells built and ms spent (bench / settings). */
	static volatile long built, buildNanos;

	private static ExecutorService worker() {
		if (worker == null) worker = Executors.newSingleThreadExecutor(r -> {
			Thread t = new Thread(r, "PoxMap details");
			t.setDaemon(true);
			t.setPriority(Thread.MIN_PRIORITY + 1);
			return t;
		});
		return worker;
	}

	static void clear() {
		for (Gpu g : gpu.values()) close(g);
		gpu.clear();
		pending.clear();
		done.clear();
		verts = 0;
	}

	private static void close(Gpu g) {
		if (g.main != null) g.main.close();
		if (g.trans != null) g.trans.close();
		if (g.glass != null) g.glass.close();
		if (g.frame != null) g.frame.close();
	}

	static long vertices() {
		return verts;
	}

	static MapRenderer.Key key(int gx, int gz, int style) {
		return new MapRenderer.Key(gx, gz, -1, 3, 0, style);
	}

	/** Uploads finished cells (a few ms per frame at most). */
	static void upload() {
		long start = System.nanoTime();
		Mesher.Mesh m;
		while ((m = done.poll()) != null) {
			pending.remove(m.key);
			Gpu g = gpu.computeIfAbsent(m.key, k -> new Gpu());
			g.sourceVersion = m.sourceVersion;
			g.builtAt = System.currentTimeMillis();
			verts -= g.verts;
			g.main = MapRenderer.put(g.main, m);
			g.trans = MapRenderer.put(g.trans, m.trans);
			g.glass = MapRenderer.put(g.glass, m.glass);
			g.frame = MapRenderer.put(g.frame, m.glassFrame);
			g.verts = m.verts + (m.trans == null ? 0 : m.trans.verts) + (m.glass == null ? 0 : m.glass.verts)
				+ (m.glassFrame == null ? 0 : m.glassFrame.verts);
			verts += g.verts;
			if (System.nanoTime() - start > 4_000_000) break;
		}
	}

	/**
	 * Asks for the cells of a group of the simple map (128 x 128 blocks = 4 x 4 cells). Returns the cells that have
	 * details, or null while one of them is not built yet (then the group is drawn the simple way).
	 */
	static List<MapRenderer.Key> cellsOf(MapStore store, MapRenderer.Key group, int style, int[] requests) {
		int per = Mesher.groupSize(0) / DetailMesher.CELL;
		List<MapRenderer.Key> out = new ArrayList<>();
		boolean ready = true;
		long now = System.currentTimeMillis();
		for (int dz = 0; dz < per; dz++) for (int dx = 0; dx < per; dx++) {
			int gx = group.gx() * per + dx, gz = group.gz() * per + dz;
			if (!DetailMesher.hasDetail(store, gx, gz)) continue;
			MapRenderer.Key k = key(gx, gz, style);
			out.add(k);
			Gpu g = gpu.get(k);
			int stamp = DetailMesher.stamp(store, gx, gz);
			if (g == null) ready = false;
			boolean stale = g == null || (g.sourceVersion != stamp && now - g.builtAt > 1500);
			if (stale && !pending.contains(k) && requests[0] < 24) {
				request(store, k, stamp);
				requests[0]++;
			}
		}
		return ready ? out : null;
	}

	private static void request(MapStore store, MapRenderer.Key k, int stamp) {
		if (!pending.add(k)) return;
		boolean textured = k.style() == 1;
		boolean see = Config.get().seeThroughGlass;
		worker().execute(() -> {
			try {
				if (MapStore.current() != store) { pending.remove(k); return; }
				long t0 = System.nanoTime();
				Mesher.Mesh m = DetailMesher.build(store, k, textured, see);
				m.sourceVersion = stamp;
				buildNanos += System.nanoTime() - t0;
				built++;
				done.add(m);
			} catch (Throwable t) {
				PoxMap.LOG.warn("[PoxMap] detail mesh failed: " + t);
				pending.remove(k);
			}
		});
	}

	private static Matrix4f cellMatrix(Matrix4f mvAtOrigin, MapRenderer.Key k, double ox, double oz) {
		return new Matrix4f(mvAtOrigin).translate((float) (k.gx() * (double) DetailMesher.CELL - ox), 0f,
			(float) (k.gz() * (double) DetailMesher.CELL - oz));
	}

	/** The solid and cut-out blocks (same shader and texture as the simple map). */
	static void drawSolid(List<MapRenderer.Key> cells, Matrix4f mv, Matrix4f proj, double ox, double oz, ShaderProgram shader) {
		long now = System.currentTimeMillis();
		for (MapRenderer.Key k : cells) {
			Gpu g = gpu.get(k);
			if (g == null) continue;
			g.lastDraw = now;
			if (g.main == null) continue;
			g.main.bind();
			g.main.draw(cellMatrix(mv, k, ox, oz), proj, shader);
		}
	}

	/** Water, stained glass, ice: blended, after everything solid. */
	static void drawTranslucent(List<MapRenderer.Key> cells, Matrix4f mv, Matrix4f proj, double ox, double oz, ShaderProgram shader) {
		boolean any = false;
		for (MapRenderer.Key k : cells) { Gpu g = gpu.get(k); if (g != null && g.trans != null) { any = true; break; } }
		if (!any) return;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.depthMask(false);
		for (MapRenderer.Key k : cells) {
			Gpu g = gpu.get(k);
			if (g == null || g.trans == null) continue;
			g.trans.bind();
			g.trans.draw(cellMatrix(mv, k, ox, oz), proj, shader);
		}
		RenderSystem.depthMask(true);
		RenderSystem.disableBlend();
	}

	/** See-through glass of the colour look (blending already on): panes or frames. */
	static void drawGlass(List<MapRenderer.Key> cells, Matrix4f mv, Matrix4f proj, double ox, double oz, ShaderProgram shader, boolean frames) {
		for (MapRenderer.Key k : cells) {
			Gpu g = gpu.get(k);
			VertexBuffer vb = g == null ? null : frames ? g.frame : g.glass;
			if (vb == null) continue;
			vb.bind();
			vb.draw(cellMatrix(mv, k, ox, oz), proj, shader);
		}
	}

	static boolean anyGlass(List<MapRenderer.Key> cells) {
		for (MapRenderer.Key k : cells) { Gpu g = gpu.get(k); if (g != null && (g.glass != null || g.frame != null)) return true; }
		return false;
	}

	/** Frees the least recently drawn cells above the graphics memory limit. */
	static void trim() {
		long limit = Config.get().memoryMb * 1024L * 1024L / 24;
		if (verts <= limit) return;
		List<Map.Entry<MapRenderer.Key, Gpu>> list = new ArrayList<>(gpu.entrySet());
		list.sort((a, b) -> Long.compare(a.getValue().lastDraw, b.getValue().lastDraw));
		long now = System.currentTimeMillis();
		for (Map.Entry<MapRenderer.Key, Gpu> e : list) {
			if (verts <= limit * 0.8) break;
			if (now - e.getValue().lastDraw < 500) break;
			close(e.getValue());
			verts -= e.getValue().verts;
			gpu.remove(e.getKey());
		}
	}
}
