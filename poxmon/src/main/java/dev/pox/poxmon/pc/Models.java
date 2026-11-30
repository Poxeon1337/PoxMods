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
final class Models {
	private Models() {}

	private static Method draw;
	private static boolean failed;
	private static final Map<UUID, Object> STATES = new HashMap<>();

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
	private static Quaternionf rotation() {
		try {
			if (euler == null) euler = Class.forName("com.cobblemon.mod.common.util.math.QuaternionUtilsKt")
				.getMethod("fromEulerXYZDegrees", Quaternionf.class, org.joml.Vector3f.class);
			return (Quaternionf) euler.invoke(null, new Quaternionf(), new org.joml.Vector3f(13f, 35f, 0f));
		} catch (Throwable t) {
			return new Quaternionf().rotationXYZ((float) Math.toRadians(13), (float) Math.toRadians(35), 0f);
		}
	}

	private static Object state(Object mon) {
		UUID id = (UUID) R.call(mon, "getUuid");
		if (id == null) return null;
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
		Method m = method();
		if (m == null || mon == null) return false;
		boolean pushed = false;
		try {
			Object renderable = R.call(mon, "asRenderablePokemon");
			Object state = state(mon);
			if (renderable == null || state == null) return false;
			float k = size / 25f * zoom;
			g.enableScissor(x, y, x + size, y + size);
			MatrixStack ms = g.getMatrices();
			ms.push();
			pushed = true;
			ms.translate(x + size / 2.0, y + size * (0.5 - 0.46 * zoom), z);
			ms.scale(2.5f * k, 2.5f * k, 1f);
			Quaternionf rot = rotation();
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
			failed = true;
			draw = null;
			dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: model drawing failed: {}", t.toString());
			return false;
		}
	}
}
