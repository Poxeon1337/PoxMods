package dev.pox.poxjournal.book;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.pox.poxjournal.PoxJournal;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The lights the player can carry over the book: small Minecraft-style models made of cuboids with 16 px textures
 * (candles, lamps, lanterns), drawn in 3D with flickering flames. The models come from
 * {@code assets/poxjournal/lights.json}, written by {@code tools/journal_lights/export.py} from the design sheets.
 */
public final class Lights {
	private Lights() {}

	public static final String DEFAULT = "K1";
	/** The light's colour when "neutral light" is on: white, the pages keep their own colour. */
	public static final int NEUTRAL = 0xFFFFFFFF;

	private static final float[] SHADE = {1.0f, 0.5f, 0.8f, 0.8f, 0.6f, 0.6f}; // up, down, s, n, e, w
	private static final String[] FACES = {"up", "down", "s", "n", "e", "w"};

	/** One texel of a face: 4 corners in model units and its colour. */
	private record Quad4(float[] p, int argb, boolean translucent) {}

	/** grip: where the hand holds it (the handle's bar, a finger ring, a stem), in model units. */
	public record Light(String id, String name, int color, float[] lightAt, float[] center, float[] grip, List<float[]> flames,
		List<Boolean> blue, List<Quad4> quads) {
		/** The model's box {x0, y0, z0, x1, y1, z1} in model units. */
		public float[] bounds() {
			float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
			for (Quad4 q : quads) {
				for (int k = 0; k < 12; k++) {
					b[k % 3] = Math.min(b[k % 3], q.p()[k]);
					b[3 + k % 3] = Math.max(b[3 + k % 3], q.p()[k]);
				}
			}
			return b;
		}

		/** Hangs from its handle (and swings), or is held firm (candlestick ring, lamp stem, foot). */
		public boolean hangs() {
			return grip[1] > 8;
		}
	}

	private static Map<String, Light> all;
	private static List<String> order;

	private static synchronized void load() {
		if (all != null) return;
		all = new LinkedHashMap<>();
		order = new ArrayList<>();
		try (InputStream in = Lights.class.getResourceAsStream("/assets/poxjournal/lights.json")) {
			JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
			Map<String, int[][]> mats = new HashMap<>();
			for (var me : root.getAsJsonObject("materials").entrySet()) {
				JsonArray a = me.getValue().getAsJsonArray();
				int[][] pal = new int[a.size()][];
				for (int i = 0; i < a.size(); i++) {
					JsonArray c = a.get(i).getAsJsonArray();
					pal[i] = new int[] {c.get(0).getAsInt(), c.get(1).getAsInt(), c.get(2).getAsInt()};
				}
				mats.put(me.getKey(), pal);
			}
			JsonObject lights = root.getAsJsonObject("lights");
			for (JsonElement idE : root.getAsJsonArray("order")) {
				String id = idE.getAsString();
				JsonObject o = lights.getAsJsonObject(id);
				List<Quad4> quads = new ArrayList<>();
				for (JsonElement be : o.getAsJsonArray("boxes")) {
					JsonObject b = be.getAsJsonObject();
					List<String> only = new ArrayList<>();
					for (JsonElement f : b.getAsJsonArray("f")) only.add(f.getAsString());
					box(quads, floats(b.getAsJsonArray("a")), floats(b.getAsJsonArray("b")), b.get("m").getAsString(), b.get("s").getAsInt(),
						b.get("e").getAsBoolean(), only, mats);
				}
				List<float[]> flames = new ArrayList<>();
				List<Boolean> blue = new ArrayList<>();
				for (JsonElement fe : o.getAsJsonArray("flames")) {
					JsonObject f = fe.getAsJsonObject();
					float[] p = floats(f.getAsJsonArray("p"));
					flames.add(new float[] {p[0], p[1], p[2], f.get("h").getAsFloat()});
					blue.add(f.get("blue").getAsBoolean());
				}
				JsonArray lc = o.getAsJsonArray("light");
				int color = 0xFF000000 | lc.get(0).getAsInt() << 16 | lc.get(1).getAsInt() << 8 | lc.get(2).getAsInt();
				float[] center = floats(o.getAsJsonArray("center"));
				float[] grip = o.has("grip") ? floats(o.getAsJsonArray("grip")) : new float[] {center[0], 0, center[2]};
				all.put(id, new Light(id, o.get("name").getAsString(), color, floats(o.getAsJsonArray("lightAt")), center, grip, flames, blue, quads));
				order.add(id);
			}
		} catch (Exception e) {
			PoxJournal.LOG.warn("PoxJournal: the lights could not be read", e);
		}
	}

	private static float[] floats(JsonArray a) {
		float[] f = new float[a.size()];
		for (int i = 0; i < f.length; i++) f[i] = a.get(i).getAsFloat();
		return f;
	}

	public static List<String> order() {
		load();
		return order;
	}

	public static Light get(String id) {
		load();
		Light l = all.get(id);
		return l != null ? l : all.get(DEFAULT);
	}

	/** The colour the light throws on the pages. */
	public static int color(String id, boolean neutral) {
		Light l = get(id);
		return neutral || l == null ? NEUTRAL : l.color();
	}

	// ------------------------------------------------------------------ building the texel quads (as in the design tool)

	private static double rnd(int u, int v, int seed, String face) {
		long h = u * 73856093L ^ v * 19349663L ^ seed * 83492791L ^ face.hashCode() * 2654435761L;
		h += 0x9E3779B97F4A7C15L;
		h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
		h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
		h ^= h >>> 31;
		return (h >>> 11) * 0x1.0p-53;
	}

	/** ARGB of a texel, 0 for a hole. */
	private static int texel(String mat, String face, int u, int v, int seed, int nu, int nv, Map<String, int[][]> mats) {
		int[][] pal = mats.getOrDefault(mat, mats.get("brass"));
		double r = rnd(u, v, seed, face);
		if (mat.equals("grate")) {
			if (u % 3 != 0 && v % 3 != 0) return 0;
			return rgb(mats.get("polcu")[r < 0.7 ? 1 : 2], 255);
		}
		if (mat.equals("mesh")) {
			if ((u + v) % 2 == 0) return 0;
			return rgb(mats.get("brass")[2], 255);
		}
		if (mat.equals("glass") || mat.equals("glasslit")) {
			boolean edge = u == 0 || v == 0 || u == nu - 1 || v == nv - 1;
			if (mat.equals("glasslit")) return edge ? argb(150, 255, 232, 186) : argb(46, 255, 206, 130);
			return edge ? argb(150, 236, 248, 255) : argb(36, 220, 240, 255);
		}
		int n = pal.length;
		int i = n > 1 ? 1 : 0;
		boolean soft = mat.equals("ivory") || mat.equals("bees") || mat.equals("honey") || mat.equals("wick");
		if (!soft) {
			if (nu > 2 && u == 0 || nv > 2 && v == 0) i = 0;
			else if (nu > 2 && u == nu - 1 || nv > 2 && v == nv - 1) i = Math.min(n - 1, 2);
		}
		if (r < 0.12) i = Math.max(0, i - 1);
		else if (r > 0.9) i = Math.min(n - 1, i + 1);
		if (mat.equals("copper") && r > 0.97 && n > 3) i = 3;
		if ((mat.equals("ivory") || mat.equals("bees") || mat.equals("honey")) && v == 0) i = 0;
		return rgb(pal[i], 255);
	}

	private static int rgb(int[] c, int a) {
		return argb(a, c[0], c[1], c[2]);
	}

	private static int argb(int a, int r, int g, int b) {
		return a << 24 | r << 16 | g << 8 | b;
	}

	private static void box(List<Quad4> out, float[] a, float[] b, String mat, int seed, boolean emissive, List<String> only,
		Map<String, int[][]> mats) {
		float x0 = a[0], y0 = a[1], z0 = a[2], x1 = b[0], y1 = b[1], z1 = b[2];
		boolean glass = mat.startsWith("glass");
		for (int fi = 0; fi < 6; fi++) {
			String f = FACES[fi];
			if (!only.isEmpty() && !only.contains(f)) continue;
			float du, dv;
			switch (f) {
				case "up", "down" -> {
					du = x1 - x0;
					dv = z1 - z0;
				}
				case "s", "n" -> {
					du = x1 - x0;
					dv = y1 - y0;
				}
				default -> {
					du = z1 - z0;
					dv = y1 - y0;
				}
			}
			if (du <= 0 || dv <= 0) continue;
			int nu = Math.max(1, (int) Math.rint(du)), nv = Math.max(1, (int) Math.rint(dv));
			for (int iu = 0; iu < nu; iu++) {
				for (int iv = 0; iv < nv; iv++) {
					float u0 = iu * du / nu, v0 = iv * dv / nv, u1 = (iu + 1) * du / nu, v1 = (iv + 1) * dv / nv;
					int c = texel(mat, f, iu, iv, seed, nu, nv, mats);
					if (c >>> 24 == 0) continue;
					float sh = emissive ? 1 : SHADE[fi];
					int col = (c & 0xFF000000) | (int) (((c >> 16) & 255) * sh) << 16 | (int) (((c >> 8) & 255) * sh) << 8 | (int) ((c & 255) * sh);
					float[] p = new float[12];
					float[][] cs = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
					for (int k = 0; k < 4; k++) {
						float u = cs[k][0], v = cs[k][1];
						float[] q = switch (f) {
							case "up" -> new float[] {x0 + u, y1, z0 + v};
							case "down" -> new float[] {x0 + u, y0, z0 + v};
							case "s" -> new float[] {x0 + u, y1 - v, z1};
							case "n" -> new float[] {x1 - u, y1 - v, z0};
							case "e" -> new float[] {x1, y1 - v, z1 - u};
							default -> new float[] {x0, y1 - v, z0 + u};
						};
						System.arraycopy(q, 0, p, k * 3, 3);
					}
					out.add(new Quad4(p, col, glass || (c >>> 24) < 255));
				}
			}
		}
	}

	// ------------------------------------------------------------------ drawing

	private static final String[] FLAME = {"..y..", ".yyy.", ".ywy.", "yywyy", ".yoy.", "..r.."};
	private static final String[] FLAME_BLUE = {"..c..", ".ccc.", ".cwc.", "ccwcc", ".cbc.", "..b.."};

	private static int flameColor(char ch) {
		return switch (ch) {
			case 'y' -> 0xFFFFD65C;
			case 'w' -> 0xFFFFFADC;
			case 'o' -> 0xFFFF9628;
			case 'r' -> 0xFFDC5014;
			case 'c' -> 0xFF78DCFF;
			case 'b' -> 0xFF3C8CE6;
			default -> 0;
		};
	}

	/**
	 * Draws a light held at (x, y) - its grip - with 16 model units = size screen units, turned by yaw and swung by
	 * swing degrees round the grip. flick scales the flames. Returns where its light comes from on the screen.
	 */
	public static float[] draw(DrawContext g, String id, float x, float y, float z, float size, float yaw, float swing, float flick) {
		Light l = get(id);
		if (l == null) return new float[] {x, y - size / 2};
		g.draw();
		MatrixStack m = g.getMatrices();
		m.push();
		m.multiplyPositionMatrix(local(l, x, y, z, size, yaw, swing));
		Matrix4f mat = m.peek().getPositionMatrix();

		List<Quad4> glass = new ArrayList<>();
		RenderSystem.enableDepthTest();
		RenderSystem.disableCull();
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.setShader(GameRenderer::getPositionColorProgram);
		BufferBuilder bb = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
		int n = 0;
		for (Quad4 q : l.quads()) {
			if (q.translucent()) {
				glass.add(q);
				continue;
			}
			put(bb, mat, q.p(), q.argb());
			n++;
		}
		// the flames: two crossed planes of flame pixels
		for (int fi = 0; fi < l.flames().size(); fi++) {
			float[] f = l.flames().get(fi);
			String[] pic = l.blue().get(fi) ? FLAME_BLUE : FLAME;
			float h = f[3] * flick;
			int rows = pic.length;
			for (int plane = 0; plane < 2; plane++) {
				for (int r = 0; r < rows; r++) {
					for (int k = 0; k < 5; k++) {
						char ch = pic[r].charAt(k);
						if (ch == '.') continue;
						float a0 = (k - 2.5f) * 0.5f, a1 = a0 + 0.5f;
						float yy1 = f[1] + (rows - r) * h / rows, yy0 = yy1 - h / rows;
						float[] p = plane == 0
							? new float[] {f[0] + a0, yy1, f[2], f[0] + a1, yy1, f[2], f[0] + a1, yy0, f[2], f[0] + a0, yy0, f[2]}
							: new float[] {f[0], yy1, f[2] + a0, f[0], yy1, f[2] + a1, f[0], yy0, f[2] + a1, f[0], yy0, f[2] + a0};
						put(bb, mat, p, flameColor(ch));
						n++;
					}
				}
			}
		}
		if (n > 0) BufferRenderer.drawWithGlobalProgram(bb.end());
		// glass last, far to near, without writing depth
		if (!glass.isEmpty()) {
			Vector3f t = new Vector3f();
			glass.sort((qa, qb) -> Float.compare(depth(mat, qa.p(), t), depth(mat, qb.p(), t)));
			RenderSystem.depthMask(false);
			BufferBuilder gb = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
			for (Quad4 q : glass) put(gb, mat, q.p(), q.argb());
			BufferRenderer.drawWithGlobalProgram(gb.end());
			RenderSystem.depthMask(true);
		}
		RenderSystem.enableCull();
		Vector3f at = mat.transformPosition(l.lightAt()[0], l.lightAt()[1], l.lightAt()[2], new Vector3f());
		m.pop();
		return new float[] {at.x, at.y};
	}

	/** Model units -> screen: the grip at (x, y), 16 units = size, seen from a little above, turned by yaw, swung round the grip. */
	private static Matrix4f local(Light l, float x, float y, float z, float size, float yaw, float swing) {
		float s = size / 16f;
		return new Matrix4f().translate(x, y, z).scale(s, -s, s).rotateZ((float) Math.toRadians(swing)).rotateX((float) Math.toRadians(28))
			.rotateY((float) Math.toRadians(yaw)).translate(-l.grip()[0], -l.grip()[1], -l.grip()[2]);
	}

	/** Where the light of a light held at (x, y) comes from on the screen (same numbers as {@link #draw}). */
	public static float[] lightPos(String id, float x, float y, float size, float yaw, float swing) {
		Light l = get(id);
		if (l == null) return new float[] {x, y + size / 2};
		Vector3f at = local(l, x, y, 0, size, yaw, swing).transformPosition(l.lightAt()[0], l.lightAt()[1], l.lightAt()[2], new Vector3f());
		return new float[] {at.x, at.y};
	}

	/** The screen rectangle {x0, y0, x1, y1} a light held at (x, y) covers (its model box seen from the front). */
	public static float[] screenBox(String id, float x, float y, float size, float yaw, float swing) {
		Light l = get(id);
		if (l == null) return new float[] {x - size / 2, y - size, x + size / 2, y + size};
		float[] b = l.bounds();
		Matrix4f mat = local(l, x, y, 0, size, yaw, swing);
		float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
		Vector3f v = new Vector3f();
		for (int i = 0; i < 8; i++) {
			mat.transformPosition((i & 1) == 0 ? b[0] : b[3], (i & 2) == 0 ? b[1] : b[4], (i & 4) == 0 ? b[2] : b[5], v);
			x0 = Math.min(x0, v.x);
			y0 = Math.min(y0, v.y);
			x1 = Math.max(x1, v.x);
			y1 = Math.max(y1, v.y);
		}
		return new float[] {x0, y0, x1, y1};
	}

	private static float depth(Matrix4f mat, float[] p, Vector3f t) {
		mat.transformPosition((p[0] + p[6]) / 2, (p[1] + p[7]) / 2, (p[2] + p[8]) / 2, t);
		return t.z;
	}

	private static void put(BufferBuilder bb, Matrix4f mat, float[] p, int argb) {
		for (int k = 0; k < 4; k++) bb.vertex(mat, p[k * 3], p[k * 3 + 1], p[k * 3 + 2]).color(argb);
	}
}
