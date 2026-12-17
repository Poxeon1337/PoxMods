package dev.pox.poxhotbar.skin;

import dev.pox.poxhotbar.ArtStyle;
import dev.pox.poxhotbar.Config;
import dev.pox.poxhotbar.PoxHud;
import dev.pox.poxhotbar.ui.Col;
import dev.pox.poxhotbar.ui.DynTex;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteContents;
import net.minecraft.resource.Resource;
import net.minecraft.util.Identifier;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Window designs: while a vanilla container screen is drawn, its pictures (textures/gui/container/*,
 * the recipe book and the container / recipe book GUI sprites) are swapped for copies repainted in the
 * hotbar style. The copies are made from the textures of the running game (so resource packs are respected)
 * the first time they are needed and kept until the style or the resources change.
 */
public final class ScreenSkins {
	private ScreenSkins() {}

	/** output pixels per texture pixel (same density as the hotbar style art) */
	static final int K = 3;
	private static final boolean POXINV = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("poxinventory");
	private static final Object NONE = new Object();

	/** true while a vanilla container screen is rendered */
	private static boolean active;
	private static String loadedId;
	private static SkinProcessor.Params params;
	private static final Map<Identifier, Object> textures = new HashMap<>();
	private static final Map<Identifier, Identifier> skinIds = new HashMap<>();
	private static final Map<Sprite, Object> sprites = new IdentityHashMap<>();
	private static final java.util.Set<Identifier> panelIds = new java.util.HashSet<>();
	// panel rectangle drawn this frame (for the emblem)
	private static int px0, py0, px1, py1;
	private static boolean panelSeen, emblemDue;
	private static Screen current;

	/** id of the window style in use, or null when window designs are off */
	public static String styleId() {
		String s = Config.screenStyle;
		if (s == null || s.equals("off")) return null;
		if (s.equals("hotbar")) {
			return Config.activeStyleId();
		}
		return s;
	}

	/** vanilla container screens only (other mods' screens stay as they are) */
	public static boolean applies(Screen s) {
		if (!(s instanceof HandledScreen<?>) || styleId() == null) return false;
		String n = s.getClass().getName();
		return n.startsWith("net.minecraft.") || MOD_SCREENS.contains(n);
	}

	/**
	 * Windows of other mods that draw Minecraft's own container pictures (so the window design fits them exactly).
	 * Only these, every other mod window stays as it is. Add a class here when the owner asks for one.
	 */
	static final java.util.Set<String> MOD_SCREENS = java.util.Set.of(
		// DeltaClient (Cobblemon Delta server): bags / backpacks (Plasma Bag ...), academy bag, ruby chest; all use
		// textures/gui/container/generic_54.png like a vanilla chest
		"dev.delta.deltamod.items.pokebag.inventory.PokeBagScreen",
		"com.symstudios.deltaclient.academy.pokebag.AcademyPokeBagScreen",
		"dev.delta.deltamod.client.RubyChestDoubleScreen");

	public static void begin(Screen s) {
		current = s;
		active = applies(s) && ensureParams();
		panelSeen = false;
	}

	/** the screen finished its own drawing (end of renderWithTooltip): stop swapping, remember whether to draw the emblem */
	public static void screenDrawn() {
		emblemDue = active && panelSeen;
		active = false;
	}

	public static void end(DrawContext g, Screen s) {
		if (active) screenDrawn();   // in case renderWithTooltip was not used
		if (emblemDue && Config.screenEmblem && !(s instanceof CreativeInventoryScreen)) emblem(g);
		emblemDue = false;
	}

	/** drops every repainted picture (style changed, resources reloaded) */
	public static void invalidate() {
		for (DynTex t : PREVIEW.values()) t.close();
		PREVIEW.clear();
		for (Object o : textures.values()) if (o instanceof DynTex t) t.close();
		for (Object o : sprites.values()) if (o instanceof Swapped sw) sw.tex.close();
		textures.clear();
		skinIds.clear();
		sprites.clear();
		panelIds.clear();
		params = null;
		loadedId = null;
	}

	/** Drops the style data too (own colours changed). */
	public static void invalidateAll() {
		shared.clear();
		invalidate();
	}

	private static boolean ensureParams() {
		String id = styleId();
		if (id == null) return false;
		if (!id.equals(loadedId)) {
			invalidate();
			loadedId = id;
			params = loadParams(id);
		}
		return params != null;
	}

	// ------------------------------------------------------------------ hooks (DrawContext mixin)
	public static Identifier swapTexture(Identifier id) {
		if (!active || id == null || !"minecraft".equals(id.getNamespace())) return id;
		String p = id.getPath();
		boolean container = p.startsWith("textures/gui/container/");
		if (!container && !p.equals("textures/gui/recipe_book.png")) return id;
		Object o = textures.get(id);
		if (o == null) {
			o = repaintTexture(id);
			textures.put(id, o);
			if (o instanceof DynTex t) {
				skinIds.put(id, t.id());
				if (container) { panelIds.add(id); panelIds.add(t.id()); }
			}
		}
		return o instanceof DynTex t ? t.id() : id;
	}

	public static Sprite swapSprite(Sprite s) {
		if (!active || s == null || s instanceof SkinSprite) return s;
		Object o = sprites.get(s);
		if (o == null) {
			o = repaintSprite(s);
			sprites.put(s, o);
		}
		return o instanceof Swapped sw ? sw.sprite : s;
	}

	public static int textColor(int c) {
		if (active && params != null && (c & 0xFFFFFF) == 0x404040) return (c & 0xFF000000) | (params.label & 0xFFFFFF);
		return c;
	}

	/** remembers where the container panel was drawn (both pieces of the double chest) */
	public static void notePanel(Identifier id, int x1, int x2, int y1, int y2) {
		notePanel(null, id, x1, x2, y1, y2);
	}

	private static boolean drawingBehind;

	/** Same; before the first piece of the panel the HUD design's picture behind the window is drawn. */
	public static void notePanel(DrawContext g, Identifier id, int x1, int x2, int y1, int y2) {
		if (!active || drawingBehind || !panelIds.contains(id)) return;
		if (!panelSeen && g != null) behind(g);
		if (!panelSeen) { px0 = x1; px1 = x2; py0 = y1; py1 = y2; panelSeen = true; }
		else { px0 = Math.min(px0, x1); px1 = Math.max(px1, x2); py0 = Math.min(py0, y1); py1 = Math.max(py1, y2); }
	}

	/** Picture or colour of the HUD design behind the whole window (live, so GIFs move). */
	private static void behind(DrawContext g) {
		var d = dev.pox.poxhotbar.design.Design.chosen();
		if (d == null || d.windows == null || d.windows.background == null || "design".equals(d.windows.background.type)) return;
		if (!(current instanceof net.minecraft.client.gui.screen.ingame.HandledScreen<?> hs)) return;
		var b = (dev.pox.poxhotbar.mixin.HandledScreenBoundsAccessor) hs;
		drawingBehind = true;
		boolean was = active;
		active = false;
		try {
			dev.pox.poxhotbar.design.Skin.fill(g, d.windows.background, b.poxhotbar$x(), b.poxhotbar$y(), b.poxhotbar$w(), b.poxhotbar$h());
		} catch (Throwable ignored) {
		} finally {
			active = was;
			drawingBehind = false;
		}
	}

	// ------------------------------------------------------------------ repainting
	private record Swapped(DynTex tex, Sprite sprite) {}

	private static Object repaintTexture(Identifier id) {
		try {
			int[][] img = read(id, -1, -1);
			if (img == null) return NONE;
			int w = img[1][0], h = img[1][1];
			int[] out = SkinProcessor.panel(img[0], w, h, params, K, slotHints(id, w, h));
			DynTex t = new DynTex("skin");
			t.linear = true;
			t.upload(out, w * K, h * K);
			return t;
		} catch (Throwable e) {
			return NONE;
		}
	}

	private static Object repaintSprite(Sprite s) {
		try {
			SpriteContents c = s.getContents();
			Identifier sid = c.getId();
			if (!"minecraft".equals(sid.getNamespace())) return NONE;
			String p = sid.getPath();
			if (!p.startsWith("container/") && !p.startsWith("recipe_book/")) return NONE;
			int w = c.getWidth(), h = c.getHeight();
			int[][] img = read(Identifier.of(sid.getNamespace(), "textures/gui/sprites/" + p + ".png"), w, h);
			if (img == null) return NONE;
			int[] out = SkinProcessor.sprite(img[0], w, h, params, K, p.startsWith("container/enchanting_table/enchantment_slot"));
			DynTex t = new DynTex("skinsprite");
			t.linear = true;
			t.upload(out, w * K, h * K);
			return new Swapped(t, new SkinSprite(t.id(), c, w, h));
		} catch (Throwable e) {
			return NONE;
		}
	}

	/**
	 * Where the open screen has its slots, in pixels of the container picture (the panel is drawn from its top left
	 * corner). Lets the repaint find the slots on pictures that are not drawn like vanilla (DeltaClient's inventory,
	 * dark resource packs). Large chest pictures are shared by 1-6 rows, so their full 6-row layout is used.
	 */
	private static java.util.List<SkinProcessor.Rect> slotHints(Identifier id, int w, int h) {
		java.util.List<SkinProcessor.Rect> out = new java.util.ArrayList<>();
		if (!id.getPath().startsWith("textures/gui/container/")) return out;
		int f = Math.max(1, w / 256);   // logical pixels -> picture pixels (high resolution packs)
		if (id.getPath().endsWith("/generic_54.png")) {
			for (int r = 0; r < 6; r++) for (int c = 0; c < 9; c++) out.add(rect(7 + c * 18, 17 + r * 18, f));
			for (int r = 0; r < 3; r++) for (int c = 0; c < 9; c++) out.add(rect(7 + c * 18, 139 + r * 18, f));
			for (int c = 0; c < 9; c++) out.add(rect(7 + c * 18, 197, f));
			return out;
		}
		if (current instanceof HandledScreen<?> hs && !(current instanceof CreativeInventoryScreen)) {
			for (net.minecraft.screen.slot.Slot sl : hs.getScreenHandler().slots) out.add(rect(sl.x - 1, sl.y - 1, f));
		}
		return out;
	}

	private static SkinProcessor.Rect rect(int x, int y, int f) {
		return new SkinProcessor.Rect(x * f, y * f, 18 * f, 18 * f);
	}

	/** reads a texture of the running game; with w/h > 0 only that top-left part (first animation frame) */
	private static int[][] read(Identifier id, int w, int h) throws Exception {
		Optional<Resource> res = MinecraftClient.getInstance().getResourceManager().getResource(id);
		if (res.isEmpty()) return null;
		try (InputStream in = res.get().getInputStream(); NativeImage img = NativeImage.read(NativeImage.Format.RGBA, in)) {
			int iw = img.getWidth(), ih = img.getHeight();
			if (w <= 0) { w = iw; h = ih; }
			// sprites of high resolution packs: take every f-th pixel down to the logical size (first frame only)
			int f = Math.max(1, iw / w);
			int[] px = new int[w * h];
			for (int y = 0; y < h; y++)
				for (int x = 0; x < w; x++)
					px[y * w + x] = Col.swapRB(img.getColor(Math.min(iw - 1, x * f), Math.min(ih - 1, y * f)));
			return new int[][] {px, {w, h}};
		}
	}

	private static final Map<Identifier, DynTex> PREVIEW = new HashMap<>();

	/** Label colour of the window style in use (HUD Designer preview), 0x404040 when there is none. */
	public static int previewLabel() {
		return ensureParams() && params != null ? 0xFF000000 | (params.label & 0xFFFFFF) : 0xFF404040;
	}

	/** A container picture repainted with the window style in use (HUD Designer preview); null if not possible. */
	public static DynTex preview(Identifier id) {
		DynTex t = PREVIEW.get(id);
		if (t != null) return t;
		if (!ensureParams()) return null;
		try {
			int[][] img = read(id, -1, -1);
			if (img == null) return null;
			int w = img[1][0], h = img[1][1];
			Screen keep = current;
			current = null;
			int[] out = SkinProcessor.panel(img[0], w, h, params, K, slotHints(id, w, h));
			current = keep;
			t = new DynTex("skinpreview");
			t.linear = true;
			t.upload(out, w * K, h * K);
			PREVIEW.put(id, t);
			return t;
		} catch (Throwable e) {
			return null;
		}
	}

	/** Size of the preview pictures' source (texture px of the container picture). */
	public static final int PREVIEW_K = K;

	// ------------------------------------------------------------------ style data
	private static final Map<String, SkinProcessor.Params> shared = new HashMap<>();

	/** style data (plate colours, rim, label, socket, pattern) of a style id, cached; null if the style has none */
	public static SkinProcessor.Params params(String id) {
		if (id == null) return null;
		if (!shared.containsKey(id)) shared.put(id, loadParams(id));
		return shared.get(id);
	}

	private static SkinProcessor.Params loadParams(String id) {
		String base = "/assets/poxhotbar/skins/" + id;
		try (InputStream meta = ScreenSkins.class.getResourceAsStream(base + ".txt");
			 InputStream png = ScreenSkins.class.getResourceAsStream(base + ".png")) {
			if (meta == null || png == null) return null;
			SkinProcessor.Params p = new SkinProcessor.Params();
			int[] all;
			int iw, ih;
			try (NativeImage img = NativeImage.read(NativeImage.Format.RGBA, png)) {
				iw = img.getWidth();
				ih = img.getHeight();
				all = new int[iw * ih];
				for (int y = 0; y < ih; y++) for (int x = 0; x < iw; x++) all[y * iw + x] = Col.swapRB(img.getColor(x, y));
			}
			BufferedReader r = new BufferedReader(new InputStreamReader(meta, StandardCharsets.UTF_8));
			String line;
			while ((line = r.readLine()) != null) {
				String[] s = line.trim().split("\\s+");
				switch (s[0]) {
					case "socket" -> {
						int x = Integer.parseInt(s[1]), y = Integer.parseInt(s[2]);
						p.socketW = Integer.parseInt(s[3]);
						p.socketH = Integer.parseInt(s[4]);
						p.socketCell = Float.parseFloat(s[5]);
						p.socket = crop(all, iw, x, y, p.socketW, p.socketH);
					}
					case "tile" -> {
						int x = Integer.parseInt(s[1]), y = Integer.parseInt(s[2]);
						p.tileW = Integer.parseInt(s[3]);
						p.tileH = Integer.parseInt(s[4]);
						p.tile = crop(all, iw, x, y, p.tileW, p.tileH);
					}
					case "plate" -> { p.plateTop = rgba(s[1]); p.plateBottom = rgba(s[2]); }
					case "rim" -> { p.rimLight = rgba(s[1]); p.rimDark = rgba(s[2]); }
					case "label" -> p.label = rgba(s[1]);
					default -> { }
				}
			}
			if (dev.pox.poxhotbar.Config.recoloured(id)) {
				double[] c = dev.pox.poxhotbar.Config.colours(id);
				p.plateTop = dev.pox.poxhotbar.Recolor.apply(p.plateTop, c);
				p.plateBottom = dev.pox.poxhotbar.Recolor.apply(p.plateBottom, c);
				p.rimLight = dev.pox.poxhotbar.Recolor.apply(p.rimLight, c);
				p.rimDark = dev.pox.poxhotbar.Recolor.apply(p.rimDark, c);
				p.label = dev.pox.poxhotbar.Recolor.apply(p.label, c);
				dev.pox.poxhotbar.Recolor.apply(p.socket, c);
				dev.pox.poxhotbar.Recolor.apply(p.tile, c);
			}
			dev.pox.poxhotbar.design.WindowDesign.apply(p);
			return p;
		} catch (Exception e) {
			return null;
		}
	}

	/** RRGGBBAA -> ARGB */
	private static int rgba(String s) {
		long v = Long.parseLong(s, 16);
		return (int) (((v & 0xFF) << 24) | (v >>> 8));
	}

	private static int[] crop(int[] all, int iw, int x, int y, int w, int h) {
		int[] out = new int[w * h];
		for (int yy = 0; yy < h; yy++) System.arraycopy(all, (y + yy) * iw + x, out, yy * w, w);
		return out;
	}

	// ------------------------------------------------------------------ emblem: the style's health symbol on the panel top
	private static void emblem(DrawContext g) {
		String id = loadedId;
		int idx = -1;
		for (int k = 0; k < ArtStyle.IDS.length; k++) if (ArtStyle.IDS[k].equals(id)) idx = k;
		if (idx < 0) return;
		ArtStyle st = ArtStyle.get(idx);
		if (st == null) return;
		// PoxInventory puts a row of buttons above the middle of the window: the emblem moves to the right corner then
		float cx = POXINV ? px1 - 12 : (px0 + px1) / 2f, top = py0;
		g.getMatrices().push();
		g.getMatrices().translate(cx, top - 6, 120);   // sits on the rim, clear of centred titles
		g.getMatrices().scale(0.5f, 0.5f, 1f);
		st.health(g, 0, -st.hpY, 1f, 0xFFFFFFFF);
		g.getMatrices().pop();
	}
}
