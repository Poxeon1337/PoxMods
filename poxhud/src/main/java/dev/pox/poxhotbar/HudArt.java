package dev.pox.poxhotbar;

import dev.pox.poxhotbar.ui.Col;
import dev.pox.poxhotbar.ui.DynTex;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;

import java.io.InputStream;

/**
 * The HUD pictures made by tools/draw_hud.py: white / grey masks (shading baked into the grey value)
 * that are tinted while drawing and use smooth filtering.
 */
public final class HudArt {
	private HudArt() {}

	/** A texture loaded from the mod jar (or any stream). */
	public static final class Atlas {
		private final String path, name;
		DynTex tex;
		private boolean failed;
		public int w, h;

		Atlas(String path, String name) {
			this.path = path;
			this.name = name;
		}

		boolean load() {
			if (tex != null) return true;
			if (failed) return false;
			try (InputStream in = HudArt.class.getResourceAsStream(path)) {
				if (in == null) throw new IllegalStateException(path + " missing");
				tex = upload(in, name);
				w = tex.width();
				h = tex.height();
				return true;
			} catch (Exception e) {
				failed = true;
				return false;
			}
		}

		void draw(DrawContext g, int argb, float x, float y, float dw, float dh, int u, int v, int rw, int rh) {
			if (Col.a(argb) == 0 || dw <= 0 || dh <= 0 || rw <= 0 || rh <= 0 || !load()) return;
			Tint.draw(g, tex, argb, x, y, dw, dh, u, v, rw, rh);
		}
	}

	/** Reads a PNG into a smooth-filtered dynamic texture. */
	static DynTex upload(InputStream in, String name) throws java.io.IOException {
		return upload(in, name, null);
	}

	/** Same, with a change of the pixels (ARGB, width) before the upload. */
	static DynTex upload(InputStream in, String name, java.util.function.ObjIntConsumer<int[]> change) throws java.io.IOException {
		NativeImage img = NativeImage.read(NativeImage.Format.RGBA, in);
		int[] px;
		int w, h;
		try {
			w = img.getWidth();
			h = img.getHeight();
			px = new int[w * h];
			for (int y = 0; y < h; y++)
				for (int x = 0; x < w; x++) px[y * w + x] = Col.swapRB(img.getColor(x, y));
		} finally {
			img.close();
		}
		if (change != null) change.accept(px, w);
		DynTex t = new DynTex(name);
		t.linear = true;
		t.upload(px, w, h);
		return t;
	}

	static final Atlas HUD = new Atlas("/assets/poxhotbar/textures/gui/hud.png", "hud");
	static final Atlas RING = new Atlas("/assets/poxhotbar/textures/gui/ring.png", "ring");
	static final Atlas WINGS = new Atlas("/assets/poxhotbar/textures/gui/wings.png", "wings");

	public static boolean available() {
		return HUD.load();
	}

	// ------------------------------------------------------------------ emblems (heart, globe)
	/** Emblem cell in GUI px; the shape box (46x42..44) sits at (4,4) inside. */
	public static final int CELL_W = 54, CELL_H = 52;
	public static final int FILL = 0, BACK = 1, RIM = 2, SHINE = 3, SHADE = 4, GLOW = 5;
	/** Vertical extent of the shape interior inside the cell (for the liquid level). */
	public static final float TOP = 6.5f, BOTTOM = 47f;
	private static final int EK = 4, ETW = CELL_W * EK, ETH = CELL_H * EK;

	/** row: 0 = heart, 1 = globe */
	public static void emblem(DrawContext g, int row, int layer, float x, float y, int argb) {
		HUD.draw(g, argb, x, y, CELL_W, CELL_H, layer * ETW, row * ETH, ETW, ETH);
	}

	/** Liquid inside the emblem: filled to level (0..1) with a moving wave on top. */
	public static void liquid(DrawContext g, int row, float x, float y, float level, float time, float amp, int argb) {
		if (level <= 0) return;
		strips(g, HUD, x, y, CELL_W, CELL_H, FILL * ETW, row * ETH, ETW, ETH, level, time, amp, argb);
	}

	/**
	 * Draws a texture region as vertical strips, each cut at the liquid surface (wave) - works for any mask.
	 * The level is measured between TOP and BOTTOM of the cell.
	 */
	static void strips(DrawContext g, Atlas a, float x, float y, float cw, float ch, int u, int v, int rw, int rh,
			float level, float time, float amp, int argb) {
		level = Math.min(1f, level);
		float kx = rw / cw, ky = rh / ch;
		float top = TOP * ch / CELL_H, bottom = BOTTOM * ch / CELL_H;
		float base = bottom - level * (bottom - top);
		if (level >= 0.999f) amp = 0;
		int n = 27;
		float sw = cw / n;
		for (int i = 0; i < n; i++) {
			float sx = i * sw;
			float wave = amp == 0 ? 0 : amp * (float) (Math.sin(time * 2.4 + sx * 0.32) * 0.7 + Math.sin(time * 1.3 - sx * 0.19) * 0.3);
			float sy = Math.max(0, base + wave);
			if (sy >= ch) continue;
			int u0 = u + Math.round(sx * kx), u1 = u + Math.round((sx + sw) * kx);
			int v0 = v + Math.round(sy * ky);
			a.draw(g, argb, x + (u0 - u) / kx, y + (v0 - v) / ky, (u1 - u0) / kx, ch - (v0 - v) / ky, u0, v0, u1 - u0, v + rh - v0);
		}
	}

	// ------------------------------------------------------------------ ring gauge
	public static final int R_BACK = 0, R_TRACK = 1, R_RIMS = 2, R_SHINE = 3, R_GLOW = 4, R_FRAMES = 32;
	private static final int RK = 3, RTW = CELL_W * RK, RTH = CELL_H * RK, RCOLS = 8;

	public static void ring(DrawContext g, int idx, float x, float y, int argb) {
		int u = (idx % RCOLS) * RTW, v = (idx / RCOLS) * RTH;
		RING.draw(g, argb, x, y, CELL_W, CELL_H, u, v, RTW, RTH);
	}

	/** Ring arc filled to level (0..1), from the top clockwise. */
	public static void ringLevel(DrawContext g, float x, float y, float level, int argb) {
		int f = Math.round(Math.max(0f, Math.min(1f, level)) * R_FRAMES);
		if (f > 0) ring(g, 4 + f, x, y, argb);
	}

	// ------------------------------------------------------------------ sockets, discs, capsule
	public static final int SOCKET_CELL = 28;
	public static final int S_BACK = 0, S_RIM = 1, S_SHINE = 2, S_HALO = 3;
	private static final int SY0 = 2 * ETH, STW = SOCKET_CELL * EK;

	/** Round socket layer; (x, y) = top-left of the 20x20 slot. */
	public static void socket(DrawContext g, int layer, float x, float y, int argb) {
		HUD.draw(g, argb, x - 4, y - 4, SOCKET_CELL, SOCKET_CELL, layer * STW, SY0, STW, STW);
	}

	/** Smooth filled circle. */
	public static void disc(DrawContext g, float cx, float cy, float r, int argb) {
		HUD.draw(g, argb, cx - r, cy - r, 2 * r, 2 * r, 4 * STW, SY0, 16, 16);
	}

	private static final int CAP_U = 4 * STW + 16, CAP_W = 25, CAP_H = 24, CAP = 12;
	public static final int C_FILL = 0, C_RIM = 1, C_SHINE = 2;

	/** Capsule bar layer of width w / height h, filled to level from the left. */
	public static void capsule(DrawContext g, int layer, float x, float y, float w, float h, float level, int argb) {
		if (level <= 0 || w < h) return;
		level = Math.min(1f, level);
		float cap = h / 2f, fw = w * level;
		int u = CAP_U + layer * CAP_W;
		piece(g, argb, x, y, h, fw, 0, cap, u, CAP);
		piece(g, argb, x, y, h, fw, cap, w - cap, u + CAP, 1);
		piece(g, argb, x, y, h, fw, w - cap, w, u + CAP + 1, CAP);
	}

	private static void piece(DrawContext g, int argb, float x, float y, float h, float fw, float p0, float p1, int u, int uw) {
		float e = Math.min(fw, p1);
		if (e - p0 <= 0.01f) return;
		float f = (e - p0) / (p1 - p0);
		int ue = uw == 1 ? 1 : Math.max(1, Math.round(uw * f));
		HUD.draw(g, argb, x + p0, y, e - p0, h, u, SY0, ue, CAP_H);
	}

	// ------------------------------------------------------------------ wings
	public static final int WING_W = 116, WING_H = 28, WING_FRAMES = 20;
	/** Where the wing starts (emblem side) inside its cell; the right wing is mirrored. */
	public static final int WING_START_X = 112, WING_START_Y = 17;
	private static final int WK = 3, WTW = WING_W * WK, WTH = WING_H * WK;

	/** layer: 0 = track, 1 = highlight, 2.. = fill frames. right = mirrored wing. */
	private static void wingCell(DrawContext g, int row, boolean right, float x, float y, int argb) {
		WINGS.draw(g, argb, x, y, WING_W, WING_H, right ? WTW : 0, row * WTH, WTW, WTH);
	}

	public static void wingTrack(DrawContext g, boolean right, float x, float y, int argb) {
		wingCell(g, 0, right, x, y, argb);
	}

	public static void wingShine(DrawContext g, boolean right, float x, float y, int argb) {
		wingCell(g, 1, right, x, y, argb);
	}

	public static void wingFill(DrawContext g, boolean right, float x, float y, float level, int argb) {
		int f = Math.round(Math.max(0f, Math.min(1f, level)) * WING_FRAMES);
		if (f > 0) wingCell(g, 1 + f, right, x, y, argb);
	}
}
