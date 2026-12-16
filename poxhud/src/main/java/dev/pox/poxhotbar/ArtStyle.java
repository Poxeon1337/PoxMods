package dev.pox.poxhotbar;

import dev.pox.poxhotbar.ui.Col;
import dev.pox.poxhotbar.ui.DynTex;
import net.minecraft.client.gui.DrawContext;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * A pre-rendered HUD style (made by tools/export.py): one atlas PNG plus a meta file listing
 * the layers (base plate, selected slot, 21 health frames, armour / food / XP bars) and their
 * positions in GUI px relative to (screen centre, screen bottom).
 */
public final class ArtStyle {
	public static final String[] IDS = {"royal", "cyber", "arcane", "action", "nature", "inferno", "frost", "steampunk",
		"retro", "celestial", "blackhole", "gargantua", "horizon", "monochrome", "shattered", "redops", "synthwave", "hologram"};
	public static final String[] NAMES = {"Royal", "Cyber", "Arcane", "Action", "Nature", "Inferno", "Frost", "Steampunk",
		"Retro", "Celestial", "Black Hole", "Gargantua", "Event Horizon", "Monochrome", "Shattered", "Red Ops", "Synthwave", "Hologram"};

	/** One picture inside the atlas. */
	public static final class Layer {
		int u, v, w, h;       // atlas px
		float x, y;           // GUI offset of the top-left corner
		String[] extra = new String[0];
		float gw() { return w / scale; }
		float gh() { return h / scale; }
		static float scale = 3;
	}

	private static final Map<String, ArtStyle> CACHE = new HashMap<>();

	public final String id;
	public String name = "";
	public float scale = 3;
	public float hpY = -36, hpScale = 1.5f;
	public int hpColor = 0xFFFFFFFF;
	public boolean hpShadow = true, numShadow = true;
	public int armColor = 0xFFFFFFFF, foodColor = 0xFFFFFFFF, lvColor = 0xFFFFFFFF;
	public String lvLabel = "LV";
	/** Base plate without the offhand slot: atlas column of the cut and the width taken out (one slot step). */
	public int offCut = -1, offStep = 78;
	final Map<String, Layer> layers = new HashMap<>();
	private DynTex tex;
	/** The base plate without its slot sockets (HUD Designer: own slot shapes on a designed plate). */
	private DynTex plateTex;
	private boolean plateFailed;
	private boolean failed;

	private ArtStyle(String id) {
		this.id = id;
	}

	/** Style for the given index into IDS, or null if it cannot be loaded. */
	public static ArtStyle get(int index) {
		if (index < 0 || index >= IDS.length) return null;
		String id = IDS[index];
		ArtStyle s = CACHE.computeIfAbsent(id, ArtStyle::new);
		return s.load() ? s : null;
	}

	private static int hex(String s) {
		return 0xFF000000 | Integer.parseInt(s, 16);
	}

	private boolean load() {
		if (tex != null) return true;
		if (failed) return false;
		String base = "/assets/poxhotbar/styles/" + id;
		try (InputStream meta = ArtStyle.class.getResourceAsStream(base + ".txt");
			 InputStream png = ArtStyle.class.getResourceAsStream(base + ".png")) {
			if (meta == null || png == null) throw new IllegalStateException("style " + id + " missing");
			BufferedReader r = new BufferedReader(new InputStreamReader(meta, StandardCharsets.UTF_8));
			String line;
			while ((line = r.readLine()) != null) {
				String[] p = line.trim().split("\\s+");
				if (p.length == 0 || p[0].isEmpty()) continue;
				switch (p[0]) {
					case "name" -> name = p[1].replace('_', ' ');
					case "scale" -> scale = Float.parseFloat(p[1]);
					case "hp" -> {
						hpY = Float.parseFloat(p[1]);
						hpColor = hex(p[2]);
						hpScale = Float.parseFloat(p[3]);
						hpShadow = !"0".equals(p[4]);
					}
					case "nums" -> {
						armColor = hex(p[1]);
						foodColor = hex(p[2]);
						lvColor = hex(p[3]);
						numShadow = !"0".equals(p[4]);
					}
					case "lv" -> lvLabel = p[1];
					case "offcut" -> {
						offCut = Integer.parseInt(p[1]);
						if (p.length > 2) offStep = Integer.parseInt(p[2]);
					}
					case "layer" -> {
						Layer l = new Layer();
						l.u = Integer.parseInt(p[2]);
						l.v = Integer.parseInt(p[3]);
						l.w = Integer.parseInt(p[4]);
						l.h = Integer.parseInt(p[5]);
						l.x = Float.parseFloat(p[6]);
						l.y = Float.parseFloat(p[7]);
						if (p.length > 8) {
							l.extra = new String[p.length - 8];
							System.arraycopy(p, 8, l.extra, 0, l.extra.length);
						}
						layers.put(p[1], l);
					}
					default -> { }
				}
			}
			double[] col = Config.colours(id);
			tex = HudArt.upload(png, "style_" + id, Config.recoloured(id) ? (px, w) -> recolour(px, w, col) : null);
			return true;
		} catch (Exception e) {
			failed = true;
			return false;
		}
	}

	/** Own colours of the player; the health frames only when chosen. */
	private void recolour(int[] px, int w, double[] col) {
		boolean[] keep = new boolean[px.length];
		if (col[3] == 0) {
			for (var e : layers.entrySet()) {
				if (!e.getKey().startsWith("hp")) continue;
				Layer l = e.getValue();
				for (int y = l.v; y < l.v + l.h; y++)
					for (int x = l.u; x < l.u + l.w; x++) {
						int i = y * w + x;
						if (i >= 0 && i < keep.length) keep[i] = true;
					}
			}
		}
		Recolor.Mat m = Recolor.matrix(col);
		for (int i = 0; i < px.length; i++) if (!keep[i]) px[i] = m.apply(px[i]);
	}

	/** Drops every loaded style (colours changed); loaded again on next use. */
	static void invalidateAll() {
		for (ArtStyle s : CACHE.values()) {
			if (s.tex != null) s.tex.close();
			if (s.plateTex != null) s.plateTex.close();
		}
		CACHE.clear();
	}

	public Layer layer(String key) {
		return layers.get(key);
	}

	/** Draws a whole layer at (cx, b) + its offset + (dx, dy), tinted. */
	public void draw(DrawContext g, String key, float cx, float b, float dx, float dy, int argb) {
		Layer l = layers.get(key);
		if (l == null || tex == null || Col.a(argb) == 0) return;
		region(g, l, cx + l.x + dx, b + l.y + dy, 0, l.w, argb);
	}

	/**
	 * The base plate; without the offhand slot the plate's left end (left of the cut) moves right by one slot step and
	 * the columns of the offhand slot are left out, so the plate starts at the first slot (owner 2026-12-11).
	 */
	public void drawBase(DrawContext g, float cx, float b, boolean offhand, int argb) {
		Layer l = layers.get("base");
		if (l == null || tex == null || Col.a(argb) == 0) return;
		float x = cx + l.x, y = b + l.y;
		if (offhand || offCut <= 0 || offCut + offStep >= l.w) {
			region(g, l, x, y, 0, l.w, argb);
			return;
		}
		region(g, l, x, y, offCut + offStep, l.w, argb);
		region(g, l, x + offStep / scale, y, 0, offCut, argb);
	}

	/**
	 * The base plate without the slot sockets ({@code styles/<id>_plate.png}, made by tools/style_plates.py: the
	 * socket band is filled row by row from the plate left and right of it). Same offhand handling as drawBase.
	 * False when the picture is missing (then nothing is drawn).
	 */
	public boolean drawPlate(DrawContext g, float cx, float b, boolean offhand, int argb) {
		Layer l = layers.get("base");
		if (l == null || Col.a(argb) == 0) return l != null;
		if (plateTex == null && !plateFailed) {
			try (InputStream png = ArtStyle.class.getResourceAsStream("/assets/poxhotbar/styles/" + id + "_plate.png")) {
				if (png == null) throw new IllegalStateException();
				double[] col = Config.colours(id);
				Recolor.Mat m = Config.recoloured(id) ? Recolor.matrix(col) : null;
				plateTex = HudArt.upload(png, "plate_" + id, m == null ? null : (px, w) -> {
					for (int i = 0; i < px.length; i++) px[i] = m.apply(px[i]);
				});
			} catch (Exception e) {
				plateFailed = true;
			}
		}
		if (plateTex == null) return false;
		float x = cx + l.x, y = b + l.y;
		if (offhand || offCut <= 0 || offCut + offStep >= l.w) {
			plateRegion(g, l, x, y, 0, l.w, argb);
		} else {
			plateRegion(g, l, x, y, offCut + offStep, l.w, argb);
			plateRegion(g, l, x + offStep / scale, y, 0, offCut, argb);
		}
		return true;
	}

	private void plateRegion(DrawContext g, Layer l, float x, float y, int c0, int c1, int argb) {
		c0 = Math.max(0, c0);
		c1 = Math.min(l.w, c1);
		if (c1 <= c0) return;
		Tint.draw(g, plateTex, argb, x + c0 / scale, y, (c1 - c0) / scale, l.h / scale, c0, 0, c1 - c0, l.h);
	}

	/** GUI px the plate's left end moves when the offhand slot is left out. */
	public float offShift(boolean offhand) {
		return offhand || offCut <= 0 ? 0 : offStep / scale;
	}

	/** Draws the atlas columns [c0, c1) (relative to the layer) of a layer. */
	private void region(DrawContext g, Layer l, float x, float y, int c0, int c1, int argb) {
		c0 = Math.max(0, c0);
		c1 = Math.min(l.w, c1);
		if (c1 <= c0) return;
		Tint.draw(g, tex, argb, x + c0 / scale, y, (c1 - c0) / scale, l.h / scale, l.u + c0, l.v, c1 - c0, l.h);
	}

	/** Health frame for a level 0..1 (21 frames). */
	public void health(DrawContext g, float cx, float b, float level, int argb) {
		int k = Math.round(Math.max(0f, Math.min(1f, level)) * 20f);
		if (k == 0 && level > 0.001f) k = 1;
		draw(g, "hp" + k, cx, b, 0, 0, argb);
	}

	/** Bar layer ("arm", "food", "xp") cropped to a fill level 0..1. */
	public void bar(DrawContext g, String key, float cx, float b, float level, int argb) {
		Layer l = layers.get(key);
		if (l == null || tex == null || level <= 0) return;
		level = Math.min(1f, level);
		boolean fromLeft = l.extra.length < 3 || "L".equals(l.extra[0]);
		float e0 = l.extra.length >= 3 ? Float.parseFloat(l.extra[1]) : l.x;
		float e1 = l.extra.length >= 3 ? Float.parseFloat(l.extra[2]) : l.x + l.gw();
		float x = cx + l.x, y = b + l.y;
		if (level >= 0.999f) {
			region(g, l, x, y, 0, l.w, argb);
		} else if (fromLeft) {
			float edge = e0 + (e1 - e0) * level;                 // GUI offset of the fill edge
			region(g, l, x, y, 0, Math.round((edge - l.x) * scale), argb);
		} else {
			float edge = e1 - (e1 - e0) * level;
			region(g, l, x, y, Math.round((edge - l.x) * scale), l.w, argb);
		}
	}

	/** Bar that adds light to what is below it. */
	public void barShine(DrawContext g, String key, float cx, float b, float level, int argb) {
		Tint.additive = true;
		try {
			bar(g, key, cx, b, level, argb);
		} finally {
			Tint.additive = false;
		}
	}

	/** GUI x of the slot the selection layer was rendered on. */
	public float selRef() {
		Layer l = layers.get("sel");
		return l != null && l.extra.length > 0 ? Float.parseFloat(l.extra[0]) : -118;
	}
}
