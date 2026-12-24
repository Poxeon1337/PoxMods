package dev.pox.poxmon.pc;

import dev.pox.poxmon.cobble.R;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Quaternionf;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Draws a Pokemon's 3D model in a square with Cobblemon's own drawProfilePokemon, at any size. Each Pokemon keeps its
 * own animation state; small cells stand still, the stage model idles calmly.
 * <p>
 * Whole and in the middle (1.25.0): Cobblemon places every species by hand-set numbers made for its small PC slots, so
 * big Pokemon and many forms stuck out of the square or sat off to one side. Now each model is measured once (its
 * real corners, the same drawing call with the vertices counted instead of drawn, see {@code BufferBuilderStorageMixin}) and then
 * scaled and moved so its whole body fills the square and sits in its middle.
 */
public final class Models {
	private Models() {}

	private static Method draw;
	private static boolean failed;
	private static final Map<Object, Object> STATES = new HashMap<>();

	private static Method method() {
		if (draw != null || failed) return draw;
		try {
			Class<?> c = Class.forName("com.cobblemon.mod.common.client.gui.PokemonGuiUtilsKt");
			for (Method m : c.getMethods())
				if (m.getName().equals("drawProfilePokemon$default") && m.getParameterCount() == 18
					&& m.getParameterTypes()[0].getName().endsWith("RenderablePokemon")) draw = m;
		} catch (Throwable ignored) {
		}
		if (draw == null) {
			failed = true;
			dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: Cobblemon model drawing not found; the PC shows names only");
		}
		return draw;
	}

	static boolean available() {
		return method() != null;
	}

	private static Method euler;

	/** Cobblemon's own slot rotation (13, 35, 0 degrees, its Euler order). */
	private static Quaternionf rotation(float yaw) {
		try {
			if (euler == null) euler = Class.forName("com.cobblemon.mod.common.util.math.QuaternionUtilsKt")
				.getMethod("fromEulerXYZDegrees", Quaternionf.class, org.joml.Vector3f.class);
			return (Quaternionf) euler.invoke(null, new Quaternionf(), new org.joml.Vector3f(13f, 35f + yaw, 0f));
		} catch (Throwable t) {
			return new Quaternionf().rotationXYZ((float) Math.toRadians(13), (float) Math.toRadians(35 + yaw), 0f);
		}
	}

	private static Object state(Object mon) {
		UUID id = (UUID) R.call(mon, "getUuid");
		return id == null ? null : stateFor(id);
	}

	private static Object stateFor(Object id) {
		if (STATES.size() > 600) STATES.clear();
		return STATES.computeIfAbsent(id, k -> {
			try {
				return Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.FloatingState").getConstructor().newInstance();
			} catch (Throwable t) {
				return null;
			}
		});
	}

	/**
	 * Draws the model of {@code mon} into the square x, y, size (GUI px), clipped to it. Cobblemon's slot is 25 px with
	 * a 2.5 x scale and a profile scale of 4.5; everything here is that, scaled.
	 */
	static boolean draw(DrawContext g, Object mon, int x, int y, int size, float partialTicks, boolean animate, double z, float zoom) {
		if (mon == null || method() == null) return false;
		Object renderable = R.call(mon, "asRenderablePokemon");
		Object state = state(mon);
		if (renderable == null || state == null) return false;
		return drawRenderable(g, renderable, state, x, y, size, partialTicks, animate, z, zoom, true, 0f);
	}

	/** While on, models are drawn without the screen's clipping (pictures drawn into an own image, 1.27.0 export). */
	private static boolean noClip;

	/**
	 * 1.27.0 (PC export): draws {@code mon} standing still into the square 0, 0, size of whatever target is bound right
	 * now (an image of its own, not the screen), whole and in the middle like in the PC.
	 */
	public static boolean drawPicture(DrawContext g, Object mon, int size, float zoom) {
		if (mon == null || method() == null) return false;
		Object renderable = R.call(mon, "asRenderablePokemon");
		Object state = newState();
		if (renderable == null || state == null) return false;
		noClip = true;
		try {
			return drawRenderable(g, renderable, state, 0, 0, size, 0f, false, 0, zoom, false, 0f);
		} finally {
			noClip = false;
		}
	}

	private static final java.util.Set<String> BAD_SPECIES = new java.util.HashSet<>();

	/** A species' normal look (no aspects), standing still, in the square x, y, size; false when it cannot be drawn. */
	public static boolean drawSpecies(DrawContext g, Object species, int x, int y, int size, float zoom) {
		if (species == null || method() == null) return false;
		String key = String.valueOf(R.call(species, "showdownId"));
		if (BAD_SPECIES.contains(key)) return false;
		Object renderable = R.make("com.cobblemon.mod.common.pokemon.RenderablePokemon", species, java.util.Set.of(), net.minecraft.item.ItemStack.EMPTY);
		Object state = stateFor("species:" + key);
		if (renderable == null || state == null) return false;
		boolean ok = drawRenderable(g, renderable, state, x, y, size, 0f, false, 0, zoom, false, 0f);
		if (!ok) BAD_SPECIES.add(key);
		return ok;
	}

	/**
	 * A Pokemon from its species id and aspects ("shiny", forms, ...) as the server describes it (GTS listings), turned
	 * by {@code yaw} degrees (the player drags it; it never spins by itself). {@code key} keeps its animation state.
	 */
	public static boolean drawAspects(DrawContext g, String speciesId, java.util.Collection<String> aspects, String key, int x, int y,
		int size, float zoom, float yaw, boolean animate, float partialTicks) {
		if (method() == null || speciesId == null) return false;
		String path = speciesId.substring(speciesId.indexOf(':') + 1);
		dev.pox.poxmon.cobble.SpeciesList.Entry e = dev.pox.poxmon.cobble.SpeciesList.get(path);
		if (e == null || e.species() == null) return false;
		String bad = path + aspects;
		if (BAD_SPECIES.contains(bad)) return false;
		Object renderable = R.make("com.cobblemon.mod.common.pokemon.RenderablePokemon", e.species(), new java.util.HashSet<>(aspects),
			net.minecraft.item.ItemStack.EMPTY);
		Object state = stateFor("gts:" + key);
		if (renderable == null || state == null) return false;
		boolean ok = drawRenderable(g, renderable, state, x, y, size, partialTicks, animate, 0, zoom, false, yaw);
		if (!ok) BAD_SPECIES.add(bad);
		return ok;
	}

	/** How much of the square the larger side of a model fills at zoom 1 (the PC cells use zoom 1.3: 82 %). */
	static final float FILL = 0.63f;

	/** Measured models: species + aspects -> x0, y0, z0, x1, y1, z1 at Cobblemon's slot size; null = not measurable. */
	private static final Map<String, float[]> BOUNDS = new HashMap<>();
	private static final Corners CORNERS = new Corners();
	private static boolean measuring;

	private static Probe probe;

	/** While a model is measured: the buffer source Cobblemon gets (for {@code BufferBuilderStorageMixin}); else null. */
	public static net.minecraft.client.render.VertexConsumerProvider.Immediate measuring() {
		if (!measuring) return null;
		if (probe == null) probe = new Probe();
		return probe;
	}

	/** A buffer source that hands out the corner counter for every layer and draws nothing. */
	private static final class Probe extends net.minecraft.client.render.VertexConsumerProvider.Immediate {
		Probe() {
			super(new net.minecraft.client.util.BufferAllocator(256), new java.util.LinkedHashMap<>());
		}

		@Override
		public net.minecraft.client.render.VertexConsumer getBuffer(net.minecraft.client.render.RenderLayer layer) {
			return CORNERS;
		}

		@Override
		public void drawCurrentLayer() {}

		@Override
		public void draw() {}

		@Override
		public void draw(net.minecraft.client.render.RenderLayer layer) {}
	}

	/** Takes the vertices of a model while it is measured: keeps only the smallest and largest x, y, z. */
	private static final class Corners implements net.minecraft.client.render.VertexConsumer {
		float x0, y0, z0, x1, y1, z1;
		int n;

		void reset() {
			x0 = y0 = z0 = Float.MAX_VALUE;
			x1 = y1 = z1 = -Float.MAX_VALUE;
			n = 0;
		}

		@Override
		public net.minecraft.client.render.VertexConsumer vertex(float x, float y, float z) {
			if (Float.isFinite(x) && Float.isFinite(y) && Float.isFinite(z)) {
				x0 = Math.min(x0, x);
				y0 = Math.min(y0, y);
				z0 = Math.min(z0, z);
				x1 = Math.max(x1, x);
				y1 = Math.max(y1, y);
				z1 = Math.max(z1, z);
				n++;
			}
			return this;
		}

		@Override
		public net.minecraft.client.render.VertexConsumer color(int r, int g, int b, int a) {
			return this;
		}

		@Override
		public net.minecraft.client.render.VertexConsumer texture(float u, float v) {
			return this;
		}

		@Override
		public net.minecraft.client.render.VertexConsumer overlay(int u, int v) {
			return this;
		}

		@Override
		public net.minecraft.client.render.VertexConsumer light(int u, int v) {
			return this;
		}

		@Override
		public net.minecraft.client.render.VertexConsumer normal(float x, float y, float z) {
			return this;
		}
	}

	/** The cache key of a model: its species and aspects (forms, gender, shiny ...). */
	private static String key(Object renderable) {
		Object species = R.call(renderable, "getSpecies");
		Object id = species == null ? null : R.call(species, "getResourceIdentifier");
		Object aspects = R.call(renderable, "getAspects");
		java.util.TreeSet<String> sorted = new java.util.TreeSet<>();
		if (aspects instanceof java.util.Collection<?> c) for (Object a : c) sorted.add(String.valueOf(a));
		return id + "|" + String.join(",", sorted);
	}

	/**
	 * The corners of a model in its slot pose (standing, Cobblemon's turn) at 2.5 x, measured once: drawn with a fresh
	 * state into a matrix of its own while {@link #measuring()} catches the vertices, so nothing reaches the screen.
	 */
	private static float[] bounds(Method m, Object renderable) {
		String key = key(renderable);
		if (BOUNDS.containsKey(key)) return BOUNDS.get(key);
		if (BOUNDS.size() > 3000) BOUNDS.clear();
		float[] b = null;
		Object st = newState();
		if (st != null) {
			MatrixStack ms = new MatrixStack();
			ms.scale(2.5f, 2.5f, 2.5f);
			CORNERS.reset();
			measuring = true;
			try {
				m.invoke(null, renderable, ms, rotation(0f), null, st, 0f, 4.5f, null, false, 0f, 0f, 0f, 0f, 0f, 0f, 0, 65416, null);
			} catch (Throwable t) {
				CORNERS.n = 0;
			} finally {
				measuring = false;
			}
			Corners c = CORNERS;
			float w = c.x1 - c.x0, h = c.y1 - c.y0;
			if (c.n >= 8 && w > 0.5f && h > 0.5f && w < 5000 && h < 5000) b = new float[] {c.x0, c.y0, c.z0, c.x1, c.y1, c.z1};
		}
		BOUNDS.put(key, b);
		if (benchLog && b != null)
			dev.pox.poxmon.PoxMon.LOG.info("[POXMON] model {} {}x{} at {},{}", key, Math.round(b[3] - b[0]), Math.round(b[4] - b[1]),
				Math.round((b[0] + b[3]) / 2), Math.round((b[1] + b[4]) / 2));
		return b;
	}

	/** Forgets every measured model (new resources or a new server: forms may look different now). */
	public static void measureAgain() {
		BOUNDS.clear();
	}

	/** For the bench: write every measured model into the log. */
	public static boolean benchLog;

	/** For the bench: the measured size of a model key ("cobblemon:blissey|"), or null. */
	public static float[] benchBounds(String key) {
		return BOUNDS.get(key);
	}

	private static Object newState() {
		try {
			return Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.FloatingState").getConstructor().newInstance();
		} catch (Throwable t) {
			return null;
		}
	}

	private static boolean drawRenderable(DrawContext g, Object renderable, Object state, int x, int y, int size, float partialTicks,
		boolean animate, double z, float zoom, boolean failAll, float yaw) {
		Method m = method();
		if (m == null) return false;
		boolean pushed = false;
		try {
			float[] b = bounds(m, renderable);
			float k = size / 25f * zoom;
			if (!noClip) g.enableScissor(x, y, x + size, y + size);
			MatrixStack ms = g.getMatrices();
			ms.push();
			pushed = true;
			if (b != null) {
				// whole and in the middle: the larger side fills FILL * zoom of the square, the middle of the body
				// sits in the middle of the square, the back just in front of the place's background (depth scaled
				// like width and height, owner 2026-12-05: a flat-squashed model made its layers flicker)
				float f = FILL * zoom * size / Math.max(b[3] - b[0], b[4] - b[1]);
				ms.translate(x + size / 2.0 - f * (b[0] + b[3]) / 2.0, y + size / 2.0 - f * (b[1] + b[4]) / 2.0, z + 1.0 - f * b[2]);
				ms.scale(f, f, f);
				ms.scale(2.5f, 2.5f, 2.5f);
			} else {
				// not measurable: Cobblemon's own slot placement, scaled (moved forward by about half its depth)
				ms.translate(x + size / 2.0, y + size * (0.5 - 0.46 * zoom), z + 12.0 * k);
				ms.scale(2.5f * k, 2.5f * k, 2.5f * k);
			}
			Quaternionf rot = rotation(yaw);
			// (renderable, matrices, rotation, poseType*, state, partialTicks, scale, transform*, bool*, 6 floats*, int*, mask, marker)
			m.invoke(null, renderable, ms, rot, null, state, animate ? partialTicks : 0f, 4.5f, null, false,
				0f, 0f, 0f, 0f, 0f, 0f, 0, 65416, null);
			ms.pop();
			if (!noClip) g.disableScissor();
			return true;
		} catch (Throwable t) {
			if (pushed) g.getMatrices().pop();
			try {
				if (!noClip) g.disableScissor();
			} catch (Throwable ignored) {
			}
			if (failAll) {
				failed = true;
				draw = null;
			}
			dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: model drawing failed: {}", t.toString());
			return false;
		}
	}
}
