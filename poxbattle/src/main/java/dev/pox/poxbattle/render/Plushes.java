package dev.pox.poxbattle.render;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.pox.poxbattle.PoxBattle;
import dev.pox.poxbattle.data.Data;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.resource.Resource;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import org.joml.Vector4f;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * The Delta server's plushies, read from its resource pack: models in delta:models/bedrock/models/<name>_plush.geo.json
 * (Bedrock format, turned into a Minecraft model with Cobblemon's own loader, TexturedModel), textures in
 * delta:models/bedrock/textures/<pokemon>_plush/<variant>[_shiny|_golden].png. Nothing is shown without the pack.
 */
public final class Plushes {
	private Plushes() {}

	/** One plush model: the Pokemon (base), the variant ("default", "delta", "molten" ...) and its colours. */
	public record Plush(String base, String variant, Identifier model, String dir, List<String> colors) {
		/** "Gible", "Gible · Delta Christmas". */
		public String name() { return baseName(base) + (variant.equals("default") ? "" : " · " + words(variant)); }
		public String variantName() { return variant.equals("default") ? "Normal" : words(variant); }
		public Identifier texture(String color) {
			String file = variant.equals("default") ? (color.isEmpty() ? "default" : color) : (color.isEmpty() ? variant : variant + "_" + color);
			return Identifier.of("delta", "models/bedrock/textures/" + dir + "/" + file + ".png");
		}
	}

	private static List<Plush> all;
	private static String packs = "";
	private static final Map<Identifier, Optional<ModelPart>> MODELS = new HashMap<>();
	private static final Set<Identifier> WARNED = new HashSet<>();

	/** Every plush, sorted by Pokemon name and then by variant (Normal first); read once from the resource pack. */
	public static synchronized List<Plush> all() {
		// read again when other resource packs are on (the server pack comes when joining)
		String now = String.valueOf(MinecraftClient.getInstance().getResourcePackManager().getEnabledIds());
		if (!now.equals(packs)) { packs = now; all = null; MODELS.clear(); BOUNDS.clear(); }
		if (all != null) return all;
		List<Plush> out = new ArrayList<>();
		try {
			var rm = MinecraftClient.getInstance().getResourceManager();
			Map<String, Set<String>> dirs = new HashMap<>();
			for (Identifier id : rm.findResources("models/bedrock/textures", i -> i.getNamespace().equals("delta") && i.getPath().endsWith(".png") && i.getPath().contains("_plush/")).keySet()) {
				String p = id.getPath().substring("models/bedrock/textures/".length());
				int s = p.indexOf('/');
				if (s < 0) continue;
				dirs.computeIfAbsent(p.substring(0, s), k -> new HashSet<>()).add(p.substring(s + 1, p.length() - 4));
			}
			Map<String, Map<String, Identifier>> models = new HashMap<>();
			Map<String, Set<String>> used = new HashMap<>();
			List<String> bases = new ArrayList<>();
			for (String d : dirs.keySet()) bases.add(d.substring(0, d.length() - "_plush".length()));
			bases.sort(Comparator.comparingInt(String::length).reversed());   // longest first: "mr_mime" before "mr"
			for (Identifier id : rm.findResources("models/bedrock/models", i -> i.getNamespace().equals("delta") && i.getPath().endsWith("_plush.geo.json")).keySet()) {
				String file = id.getPath().substring(id.getPath().lastIndexOf('/') + 1);
				String m = file.substring(0, file.length() - "_plush.geo.json".length());
				String base = null;
				for (String b : bases) if (m.equals(b) || m.startsWith(b + "_")) { base = b; break; }
				if (base == null) continue;
				String variant = m.equals(base) ? "default" : m.substring(base.length() + 1);
				Set<String> tex = dirs.get(base + "_plush");
				List<String> colors = new ArrayList<>();
				for (String c : new String[]{"", "shiny", "golden"}) {
					String f = variant.equals("default") ? (c.isEmpty() ? "default" : c) : (c.isEmpty() ? variant : variant + "_" + c);
					if (tex.contains(f)) colors.add(c);
				}
				models.computeIfAbsent(base, k -> new HashMap<>()).put(variant, id);
				if (colors.isEmpty()) continue;   // a model without a texture of its own
				out.add(new Plush(base, variant, id, base + "_plush", colors));
				for (String c : colors) used.computeIfAbsent(base, k -> new HashSet<>()).add(variant.equals("default") ? (c.isEmpty() ? "default" : c) : (c.isEmpty() ? variant : variant + "_" + c));
			}
			// variants that are only a texture on the Pokemon's normal plush model ("shadow", "alolan", "male" ...)
			for (Map.Entry<String, Set<String>> e : dirs.entrySet()) {
				String base = e.getKey().substring(0, e.getKey().length() - "_plush".length());
				Map<String, Identifier> ms = models.get(base);
				if (ms == null || ms.isEmpty()) continue;
				Identifier model = ms.containsKey("default") ? ms.get("default") : ms.values().iterator().next();
				Set<String> left = new TreeSet<>(e.getValue());
				left.removeAll(used.getOrDefault(base, Set.of()));
				Set<String> names = new TreeSet<>();
				for (String f : left) names.add(f.endsWith("_shiny") ? f.substring(0, f.length() - 6) : f.endsWith("_golden") ? f.substring(0, f.length() - 7) : f);
				for (String v : names) {
					// "shiny_mega": a colour named the other way round, of a variant that is already there
					if (v.equals("default") || v.equals("shiny") || v.equals("golden") || v.startsWith("shiny_") || v.startsWith("golden_") || ms.containsKey(v)) continue;
					List<String> colors = new ArrayList<>();
					for (String c : new String[]{"", "shiny", "golden"}) if (e.getValue().contains(c.isEmpty() ? v : v + "_" + c)) colors.add(c);
					if (!colors.isEmpty()) out.add(new Plush(base, v, model, e.getKey(), colors));
				}
			}
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: could not read the plushies ({})", e.toString());
		}
		out.sort(Comparator.comparing((Plush p) -> baseName(p.base()).toLowerCase(Locale.ROOT))
			.thenComparing(p -> p.variant().equals("default") ? "" : p.variant()));
		all = out;
		return all;
	}

	/** Plushies of one Pokemon (by its name or id), Normal first. */
	public static List<Plush> of(String pokemon) {
		String id = Data.toId(pokemon);
		List<Plush> out = new ArrayList<>();
		for (Plush p : all()) if (Data.toId(p.base()).equals(id)) out.add(p);
		return out;
	}

	/** Forget the list and models (a different resource pack was loaded). */
	public static synchronized void reset() { all = null; MODELS.clear(); BOUNDS.clear(); }

	static String baseName(String base) {
		String pretty = Data.get().loaded() ? Data.get().pretty(base) : base;
		return pretty.equals(base) ? words(base) : pretty;
	}

	static String words(String s) {
		StringBuilder b = new StringBuilder();
		for (String w : s.split("_")) {
			if (w.isEmpty()) continue;
			if (b.length() > 0) b.append(' ');
			b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
		}
		return b.toString();
	}

	/** The Minecraft model of a plush (Cobblemon's Bedrock loader), or null when it cannot be read. */
	private static ModelPart model(Plush p) { return part(p.model()); }

	/** The Minecraft model of a Bedrock model file (.geo.json) of the loaded packs, in its resting pose; null when it cannot be read. */
	public static ModelPart part(Identifier modelFile) {
		return MODELS.computeIfAbsent(modelFile, id -> {
			try {
				Optional<Resource> r = MinecraftClient.getInstance().getResourceManager().getResource(id);
				if (r.isEmpty()) return Optional.empty();
				String json;
				try (InputStream in = r.get().getInputStream()) { json = new String(in.readAllBytes(), StandardCharsets.UTF_8); }
				Class<?> tm = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.TexturedModel");
				Object companion = tm.getField("Companion").get(null);
				Object model = companion.getClass().getMethod("from", String.class).invoke(companion, json);
				TexturedModelData data = (TexturedModelData) tm.getMethod("create").invoke(model);
				return Optional.of(data.createModel());
			} catch (Throwable t) {
				if (WARNED.add(id)) PoxBattle.LOG.warn("PoxBattle: plush model {} not readable ({})", id, t.toString());
				return Optional.empty();
			}
		}).orElse(null);
	}

	/**
	 * Turns the model for the screen. The screen's y axis points down like the model's, which alone would show it
	 * mirrored (and inside out once back faces are left out); the mirror in x makes it the plush as seen in the world.
	 */
	private static void turn(MatrixStack m, float yaw, float pitch) {
		m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pitch));
		m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(yaw + 180));
		m.scale(-1, 1, 1);
	}

	/** The model's 3D box (unturned): {minX, minY, minZ, maxX, maxY, maxZ}, measured once from its boxes. */
	private static final Map<Identifier, float[]> BOUNDS = new HashMap<>();

	private static float[] bounds(Plush p, ModelPart root) {
		return BOUNDS.computeIfAbsent(p.model(), id -> {
			float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
			root.forEachCuboid(new MatrixStack(), (entry, path, index, c) -> {
				for (int i = 0; i < 8; i++) {
					Vector4f v = new Vector4f(((i & 1) == 0 ? c.minX : c.maxX) / 16f, ((i & 2) == 0 ? c.minY : c.maxY) / 16f, ((i & 4) == 0 ? c.minZ : c.maxZ) / 16f, 1)
						.mul(entry.getPositionMatrix());
					b[0] = Math.min(b[0], v.x); b[1] = Math.min(b[1], v.y); b[2] = Math.min(b[2], v.z);
					b[3] = Math.max(b[3], v.x); b[4] = Math.max(b[4], v.y); b[5] = Math.max(b[5], v.z);
				}
			});
			return b;
		});
	}

	/**
	 * Draws a plush into the box, turning in place like the Pokedex models: it turns around the middle of its 3D box
	 * and its size comes from the box's diagonal, so it neither moves nor changes size while turning and never sticks
	 * out at any angle. Returns false when the model or the pack is missing.
	 */
	public static boolean draw(DrawContext g, Plush p, String color, int x, int y, int w, int h, float yaw, float pitch, float fill) {
		ModelPart root = model(p);
		if (root == null) return false;
		float[] b = bounds(p, root);
		if (b[0] >= b[3] || b[1] >= b[4]) return false;
		float dx = b[3] - b[0], dy = b[4] - b[1], dz = b[5] - b[2];
		float diag = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		float s = Math.min(w, h) * fill / diag;
		MatrixStack m = g.getMatrices();
		g.draw();
		m.push();
		m.translate(x + w / 2f, y + h / 2f, 150);
		// the same scale in depth: squeezing it made close layers (thin hair plates) flicker in stripes; the depth is
		// cleared below, so nothing drawn before can hide parts of it
		m.scale(s, s, s);
		turn(m, yaw, pitch);
		m.translate(-(b[0] + b[3]) / 2f, -(b[1] + b[4]) / 2f, -(b[2] + b[5]) / 2f);
		RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, MinecraftClient.IS_SYSTEM_MAC);
		DiffuseLighting.method_34742();
		// back faces left out, as in the world: thin plates (hair, fins) have their front and back on the same spot,
		// drawing both made them fight for the pixels (stripes)
		VertexConsumer vc = g.getVertexConsumers().getBuffer(RenderLayer.getEntityCutout(p.texture(color)));
		root.render(m, vc, LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV);
		g.draw();
		DiffuseLighting.enableGuiDepthLighting();
		m.pop();
		return true;
	}
}
