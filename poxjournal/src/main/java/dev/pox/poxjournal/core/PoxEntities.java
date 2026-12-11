package dev.pox.poxjournal.core;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import org.joml.Quaternionf;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The few entity helpers a public Pox mod uses: the species of a Cobblemon Pokémon and its model drawn like in
 * Cobblemon's own screens (read by reflection; without Cobblemon nothing is drawn and the callers show their stand-in).
 */
public final class PoxEntities {
	private PoxEntities() {}

	public static final String POKEMON = "cobblemon:pokemon";

	private static Object call(Object o, String m) {
		if (o == null) return null;
		try {
			Method x = o.getClass().getMethod(m);
			return x.invoke(o);
		} catch (Throwable t) {
			return null;
		}
	}

	/** "cobblemon:snorunt" for a Pokémon entity, else null. */
	public static String speciesOf(Entity e) {
		try {
			if (!POKEMON.equals(net.minecraft.registry.Registries.ENTITY_TYPE.getId(e.getType()).toString())) return null;
			Object id = call(call(call(e, "getPokemon"), "getSpecies"), "getResourceIdentifier");
			return id == null ? null : id.toString();
		} catch (Throwable t) {
			return null;
		}
	}

	private static Method draw;
	private static boolean failed;
	private static final Map<String, Object> STATES = new HashMap<>();
	private static final Set<String> BAD = new HashSet<>();

	private static Method method() {
		if (draw != null || failed) return draw;
		try {
			Class<?> c = Class.forName("com.cobblemon.mod.common.client.gui.PokemonGuiUtilsKt");
			for (Method m : c.getMethods())
				if (m.getName().equals("drawProfilePokemon$default") && m.getParameterCount() == 18
					&& m.getParameterTypes()[0].getName().endsWith("RenderablePokemon")) draw = m;
		} catch (Throwable ignored) {
		}
		if (draw == null) failed = true;
		return draw;
	}

	private static Object species(String id) {
		try {
			Class<?> c = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
			Object inst = c.getField("INSTANCE").get(null);
			for (Method m : c.getMethods())
				if (m.getName().equals("getByIdentifier") && m.getParameterCount() == 1)
					return m.invoke(inst, net.minecraft.util.Identifier.of(id));
		} catch (Throwable ignored) {
		}
		return null;
	}

	private static Object make(String cls, Object... args) {
		try {
			for (var k : Class.forName(cls).getConstructors()) {
				if (k.getParameterCount() != args.length) continue;
				Class<?>[] p = k.getParameterTypes();
				if (p.length > 0 && p[p.length - 1].getName().equals("kotlin.jvm.internal.DefaultConstructorMarker")) continue;
				return k.newInstance(args);
			}
		} catch (Throwable ignored) {
		}
		return null;
	}

	/** The model of a Pokémon species ("cobblemon:snorunt") in the square x, y, size; false when it cannot be drawn. */
	public static boolean drawPreview(DrawContext g, String typeId, String variant, int x, int y, int size, boolean spin) {
		if (!POKEMON.equals(typeId) || variant == null || BAD.contains(variant) || method() == null) return false;
		Object sp = species(variant.contains("|") ? variant.substring(0, variant.indexOf('|')) : variant);
		Object renderable = sp == null ? null : make("com.cobblemon.mod.common.pokemon.RenderablePokemon", sp, Set.of(), net.minecraft.item.ItemStack.EMPTY);
		Object state = STATES.computeIfAbsent(variant, k -> make("com.cobblemon.mod.common.client.render.models.blockbench.FloatingState"));
		if (renderable == null || state == null) {
			BAD.add(variant);
			return false;
		}
		MatrixStack ms = g.getMatrices();
		boolean pushed = false;
		try {
			float k = size / 25f;
			g.enableScissor(x, y, x + size, y + size);
			ms.push();
			pushed = true;
			ms.translate(x + size / 2.0, y + size * 0.04, 12.0 * k + 100);
			ms.scale(2.5f * k, 2.5f * k, 2.5f * k);
			float turn = spin ? (System.currentTimeMillis() % 12000L) / 12000f * 360f : 0f;
			Quaternionf rot = new Quaternionf().rotationXYZ((float) Math.toRadians(13), (float) Math.toRadians(35 + turn), 0f);
			draw.invoke(null, renderable, ms, rot, null, state, 0f, 4.5f, null, false, 0f, 0f, 0f, 0f, 0f, 0f, 0, 65416, null);
			ms.pop();
			g.disableScissor();
			return true;
		} catch (Throwable t) {
			if (pushed) ms.pop();
			try {
				g.disableScissor();
			} catch (Throwable ignored) {
			}
			BAD.add(variant);
			return false;
		}
	}
}
