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
 * Draws a Pokemon's 3D model in a square, the way Cobblemon's PC slots do (its own drawProfilePokemon), only at any
 * size. Each Pokemon keeps its own animation state; small cells stand still, the stage model idles calmly.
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

	private static boolean drawRenderable(DrawContext g, Object renderable, Object state, int x, int y, int size, float partialTicks,
		boolean animate, double z, float zoom, boolean failAll, float yaw) {
		Method m = method();
		if (m == null) return false;
		boolean pushed = false;
		try {
			float k = size / 25f * zoom;
			g.enableScissor(x, y, x + size, y + size);
			MatrixStack ms = g.getMatrices();
			ms.push();
			pushed = true;
			// depth scaled like width and height (owner 2026-12-05: textures flickered on the big stage model): with
			// z kept at 1 a model 10x the slot size was squashed flat, and its layers (eyes, overlays) fought for the
			// same depth. Moved forward by about half its depth so its back stays in front of the place's background.
			ms.translate(x + size / 2.0, y + size * (0.5 - 0.46 * zoom), z + 12.0 * k);
			ms.scale(2.5f * k, 2.5f * k, 2.5f * k);
			Quaternionf rot = rotation(yaw);
			// (renderable, matrices, rotation, poseType*, state, partialTicks, scale, transform*, bool*, 6 floats*, int*, mask, marker)
			m.invoke(null, renderable, ms, rot, null, state, animate ? partialTicks : 0f, 4.5f, null, false,
				0f, 0f, 0f, 0f, 0f, 0f, 0, 65416, null);
			ms.pop();
			g.disableScissor();
			return true;
		} catch (Throwable t) {
			if (pushed) g.getMatrices().pop();
			try {
				g.disableScissor();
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
