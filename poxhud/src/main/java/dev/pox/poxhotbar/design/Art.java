package dev.pox.poxhotbar.design;

import dev.pox.poxhotbar.ui.Col;
import dev.pox.poxhotbar.ui.DynTex;
import net.minecraft.client.texture.NativeImage;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Pictures of the HUD Designer: slot and heart shapes drawn into textures (smooth edges, 4 texture px per GUI px),
 * the own pixel heart with its states, and PNG files (backgrounds, own pictures). Built once per setting.
 */
public final class Art {
	private Art() {}

	/** Texture px per GUI px of the drawn shapes. */
	public static final int K = 4;
	/** Room around a shape for its glow, GUI px. */
	public static final int GLOW = 4;

	private static final Map<String, DynTex> SHAPES = new HashMap<>();
	private static final Map<String, Long> FILE_TIME = new HashMap<>();
	private static long checked;

	/** Settings changed: shapes are drawn again, files read again. */
	public static void changed() {
		for (DynTex t : SHAPES.values()) t.close();
		SHAPES.clear();
		FILE_TIME.clear();
		PIX_VER.clear();
	}

	// ------------------------------------------------------------------ slot shapes

	/**
	 * Texture of a slot shape with side {@code side} GUI px: three cells side by side (fill, border, glow), each
	 * {@code (side + 2 * GLOW) * K} px square, white (tinted when drawn).
	 */
	public static DynTex slot(String shape, float side, float corner, float border) {
		return slot(shape, side, corner, border, "inside");
	}

	/** Same with the border inside, centred on the edge or outside the shape. */
	public static DynTex slot(String shape, float side, float corner, float border, String align) {
		String key = "slot/" + shape + "/" + side + "/" + corner + "/" + border + "/" + align;
		DynTex t = SHAPES.get(key);
		if (t != null) return t;
		int n = Math.round((side + 2 * GLOW) * K);
		int[] px = new int[n * 3 * n];
		float half = side / 2f, c = n / 2f;
		for (int y = 0; y < n; y++)
			for (int x = 0; x < n; x++) {
				float gx = (x + 0.5f - c) / K, gy = (y + 0.5f - c) / K;
				float d = sdf(shape, gx, gy, half, corner); // GUI px, < 0 inside
				float fill = clamp(0.5f - d * K);
				float in = "outside".equals(align) ? 0 : "centre".equals(align) ? border / 2f : border;
				float out = border - in;
				float rim = clamp(0.5f - (d - out) * K) * clamp(0.5f + (d + in) * K);
				float gd = d - out;
				float glow = gd <= 0 ? 0 : (float) Math.pow(clamp(1f - gd / GLOW), 2) * 0.8f;
				px[y * 3 * n + x] = white(fill);
				px[y * 3 * n + n + x] = white(rim);
				px[y * 3 * n + 2 * n + x] = white(glow);
			}
		t = new DynTex("slot");
		t.linear = true;
		t.upload(px, 3 * n, n);
		SHAPES.put(key, t);
		return t;
	}

	static float sdf(String shape, float x, float y, float half, float corner) {
		switch (shape) {
			case "circle":
				return (float) Math.hypot(x, y) - half;
			case "square":
				return box(x, y, half, half, 0);
			case "diamond":
				return (Math.abs(x) + Math.abs(y) - half) / 1.41421f;
			case "hex": {
				// hexagon with flat left / right sides (inner radius = half)
				float px = Math.abs(y), py = Math.abs(x);
				float kx = -0.8660254f, ky = 0.5f, kz = 0.57735f;
				float dot = Math.min(kx * px + ky * py, 0);
				px -= 2 * dot * kx;
				py -= 2 * dot * ky;
				float r = half;
				px -= Math.max(-kz * r, Math.min(kz * r, px));
				py -= r;
				return (float) Math.hypot(px, py) * Math.signum(py);
			}
			default: // rounded
				return box(x, y, half, half, Math.min(corner, half));
		}
	}

	private static float box(float x, float y, float hx, float hy, float r) {
		float qx = Math.abs(x) - (hx - r), qy = Math.abs(y) - (hy - r);
		float out = (float) Math.hypot(Math.max(qx, 0), Math.max(qy, 0));
		return out + Math.min(Math.max(qx, qy), 0) - r;
	}

	/**
	 * Rounded bar piece for 3-slice drawing: width 2 * ceil(r) + 2 GUI px, height h, corner radius r (white). Returns
	 * the texture; the caps are its left / right ceil(r) + 1 px, the middle column is stretched.
	 */
	public static DynTex bar(float h, float radius) {
		float r = Math.max(0, Math.min(radius, h / 2f));
		int cap = (int) Math.ceil(r) + 1;
		String key = "bar/" + h + "/" + r;
		DynTex t = SHAPES.get(key);
		if (t != null) return t;
		int w = 2 * cap * K, hh = Math.max(1, Math.round(h * K));
		int[] px = new int[w * hh];
		float hw = cap, hhalf = h / 2f;
		for (int y = 0; y < hh; y++)
			for (int x = 0; x < w; x++) {
				float gx = (x + 0.5f) / K - hw, gy = (y + 0.5f) / K - hhalf;
				float d = box(gx, gy, hw, hhalf, r);
				px[y * w + x] = white(clamp(0.5f - d * K));
			}
		t = new DynTex("bar");
		t.linear = true;
		t.upload(px, w, hh);
		SHAPES.put(key, t);
		return t;
	}

	// ------------------------------------------------------------------ heart shapes

	/** Side of the heart box at size 100 %, GUI px. */
	public static final int HEART = 32;

	/** Heart, shield or gem: three cells (fill, rim, glow) of (HEART + 2 GLOW) * K px. */
	public static DynTex heartShape(String shape) {
		String key = "heart/" + shape;
		DynTex t = SHAPES.get(key);
		if (t != null) return t;
		int n = (HEART + 2 * GLOW) * K;
		int[] px = new int[n * 3 * n];
		float inner = 1f - 2.4f / (HEART / 2f);
		for (int y = 0; y < n; y++)
			for (int x = 0; x < n; x++) {
				float fill = 0, inn = 0, near = 0;
				for (int sy = 0; sy < 4; sy++)
					for (int sx = 0; sx < 4; sx++) {
						float u = ((x + (sx + 0.5f) / 4f) / n * 2 - 1) * (HEART + 2f * GLOW) / HEART;
						float v = ((y + (sy + 0.5f) / 4f) / n * 2 - 1) * (HEART + 2f * GLOW) / HEART;
						if (inside(shape, u, v)) fill++;
						if (inside(shape, u / inner, v / inner)) inn++;
						if (inside(shape, u * 0.82f, v * 0.82f)) near++;
					}
				fill /= 16f;
				inn /= 16f;
				near /= 16f;
				px[y * 3 * n + x] = white(fill);
				px[y * 3 * n + n + x] = white(Math.max(0, fill - inn));
				px[y * 3 * n + 2 * n + x] = white(Math.max(0, near - fill) * 0.7f);
			}
		t = new DynTex("heart");
		t.linear = true;
		t.upload(px, 3 * n, n);
		SHAPES.put(key, t);
		return t;
	}

	/** u, v in -1..1 (v down). */
	static boolean inside(String shape, float u, float v) {
		switch (shape) {
			// 2.17.0 (owner 2027-01-02: more heart shapes and icons)
			case "star":
				return poly(u, v, STAR);
			case "drop": {
				if (Math.hypot(u, v - 0.28f) <= 0.64f) return true;
				if (v > 0.28f || v < -0.95f) return false;
				float w = 0.6f * (v + 0.95f) / 1.23f;
				return Math.abs(u) <= w;
			}
			case "bolt":
				return poly(u, v, new float[] {0.12f, -0.95f, -0.6f, 0.14f, -0.06f, 0.14f, -0.3f, 0.95f, 0.62f, -0.2f, 0.08f, -0.2f, 0.42f, -0.95f});
			case "orb":
				return Math.hypot(u, v) <= 0.9f;
			case "moon":
				return Math.hypot(u, v) <= 0.9f && Math.hypot(u - 0.42f, v + 0.2f) > 0.72f;
			case "shield":
				return poly(u, v, new float[] {-0.82f, -0.85f, 0.82f, -0.85f, 0.82f, 0.05f, 0f, 0.95f, -0.82f, 0.05f});
			case "gem":
				return poly(u, v, new float[] {-0.5f, -0.8f, 0.5f, -0.8f, 0.95f, -0.22f, 0f, 0.92f, -0.95f, -0.22f});
			default: {
				float x = u * 1.25f, y = -v * 1.25f + 0.3f;
				float a = x * x + y * y - 1;
				return a * a * a - x * x * y * y * y <= 0;
			}
		}
	}

	/** five-pointed star, tip up */
	private static final float[] STAR = new float[20];
	static {
		for (int i = 0; i < 10; i++) {
			double a = -Math.PI / 2 + i * Math.PI / 5;
			float r = i % 2 == 0 ? 0.98f : 0.42f;
			STAR[2 * i] = (float) (Math.cos(a) * r);
			STAR[2 * i + 1] = (float) (Math.sin(a) * r) + 0.08f;
		}
	}

	private static boolean poly(float x, float y, float[] p) {
		boolean in = false;
		for (int i = 0, j = p.length - 2; i < p.length; j = i, i += 2) {
			float xi = p[i], yi = p[i + 1], xj = p[j], yj = p[j + 1];
			if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) in = !in;
		}
		return in;
	}

	// ------------------------------------------------------------------ own pixel heart

	public static final int PIX = 16, STATES = 6;
	public static final String[] STATE_NAMES = {"Full", "Low HP", "Poison", "Wither", "Frozen", "Absorb"};

	private static final String[] DEFAULT = {
		"................",
		"..XXXX....XXXX..",
		".XWWRRX..XRRRRX.",
		"XWWRRRRXXRRRRRRX",
		"XWRRRRRRRRRRRRRX",
		"XRRRRRRRRRRRRRRX",
		"XRRRRRRRRRRRRRDX",
		"XRRRRRRRRRRRRRDX",
		".XRRRRRRRRRRRDX.",
		"..XRRRRRRRRRDX..",
		"...XRRRRRRRDX...",
		"....XRRRRRDX....",
		".....XRRRDX.....",
		"......XRDX......",
		".......XX.......",
		"................"};

	/** The built-in pixel heart (full state), ARGB 16 x 16. */
	public static int[] defaultHeart() {
		int[] px = new int[PIX * PIX];
		for (int y = 0; y < PIX; y++)
			for (int x = 0; x < PIX; x++) {
				px[y * PIX + x] = switch (DEFAULT[y].charAt(x)) {
					case 'X' -> 0xFF2A0B12;
					case 'R' -> 0xFFE0284F;
					case 'W' -> 0xFFFFC2D1;
					case 'D' -> 0xFF8E1534;
					default -> 0;
				};
			}
		return px;
	}

	/** Colours a state from the full heart (when it was not painted by hand). */
	public static int[] stateFrom(int[] full, int state) {
		int[] out = new int[full.length];
		for (int i = 0; i < full.length; i++) out[i] = stateColour(full[i], state);
		return out;
	}

	static int stateColour(int argb, int state) {
		int a = Col.a(argb);
		if (a == 0 || state == 0) return argb;
		float[] hsv = java.awt.Color.RGBtoHSB((argb >> 16) & 255, (argb >> 8) & 255, argb & 255, null);
		float h = hsv[0], s = hsv[1], v = hsv[2];
		switch (state) {
			case 1 -> { s = Math.min(1, s * 1.1f); v = Math.min(1, v * 1.2f + 0.05f); }
			case 2 -> h = 95 / 360f;
			case 3 -> { s *= 0.08f; v *= 0.55f; }
			case 4 -> { h = 195 / 360f; s *= 0.75f; v = Math.min(1, v * 1.1f + 0.08f); }
			case 5 -> { h = 45 / 360f; v = Math.min(1, v * 1.08f); }
			default -> { }
		}
		int rgb = java.awt.Color.HSBtoRGB(h, s, v) & 0xFFFFFF;
		return (a << 24) | rgb;
	}

	private static final Map<String, DynTex> PIX_TEX = new HashMap<>();
	private static final Map<String, Integer> PIX_VER = new HashMap<>();

	/** The pixel heart of a design: all states (painted or coloured from the full one), one texture 96 x 16. */
	public static DynTex pixelHeart(Design d) {
		String key = d.slug;
		DynTex t = PIX_TEX.get(key);
		Integer ver = PIX_VER.get(key);
		if (t != null && ver != null && ver == d.heartVersion) return t;
		int[][] st = pixelStates(d);
		int w = PIX * STATES;
		int[] px = new int[w * PIX];
		for (int s = 0; s < STATES; s++)
			for (int y = 0; y < PIX; y++)
				for (int x = 0; x < PIX; x++) px[y * w + s * PIX + x] = st[s][y * PIX + x];
		if (t == null) {
			t = new DynTex("pixheart");
			PIX_TEX.put(key, t);
		}
		t.upload(px, w, PIX);
		PIX_VER.put(key, d.heartVersion);
		return t;
	}

	/** The six state pictures of a design (from heart.png, else the default heart). */
	public static int[][] pixelStates(Design d) {
		int[][] st = new int[STATES][];
		int[] all = d == null ? null : readHeartFile(d);
		boolean[] painted = d == null || d.heart == null || d.heart.painted == null ? new boolean[STATES] : d.heart.painted;
		int[] full = new int[PIX * PIX];
		if (all != null) for (int y = 0; y < PIX; y++) System.arraycopy(all, y * PIX * STATES, full, y * PIX, PIX);
		else full = defaultHeart();
		st[0] = full;
		for (int s = 1; s < STATES; s++) {
			if (all != null && s < painted.length && painted[s]) {
				int[] one = new int[PIX * PIX];
				for (int y = 0; y < PIX; y++) System.arraycopy(all, y * PIX * STATES + s * PIX, one, y * PIX, PIX);
				st[s] = one;
			} else st[s] = stateFrom(full, s);
		}
		return st;
	}

	private static int[] readHeartFile(Design d) {
		Path f = d.folder().resolve("heart.png");
		if (!Files.exists(f)) return null;
		try (InputStream in = Files.newInputStream(f)) {
			NativeImage img = NativeImage.read(NativeImage.Format.RGBA, in);
			try {
				int w = PIX * STATES;
				if (img.getWidth() < PIX || img.getHeight() < PIX) return null;
				int[] px = new int[w * PIX];
				for (int y = 0; y < PIX; y++)
					for (int x = 0; x < w; x++)
						px[y * w + x] = x < img.getWidth() ? Col.swapRB(img.getColor(x, y)) : 0;
				return px;
			} finally {
				img.close();
			}
		} catch (Exception e) {
			return null;
		}
	}

	/** Saves the six states as heart.png (96 x 16). */
	public static void writeHeart(Design d, int[][] states) {
		int w = PIX * STATES;
		try (NativeImage img = new NativeImage(w, PIX, true)) {
			for (int s = 0; s < STATES; s++)
				for (int y = 0; y < PIX; y++)
					for (int x = 0; x < PIX; x++) img.setColor(s * PIX + x, y, Col.swapRB(states[s][y * PIX + x]));
			Files.createDirectories(d.folder());
			img.writeTo(d.folder().resolve("heart.png"));
		} catch (Exception ignored) {
		}
		d.heartVersion++;
	}

	// ------------------------------------------------------------------ picture files (PNG, animated GIF)

	/** A loaded picture: one frame, or the frames of a GIF in a grid. */
	public static final class Pic {
		public DynTex tex;
		/** size of one frame in texture px */
		public int w, h;
		int frames = 1, cols = 1;
		int[] ends = {1};
		int total = 1;

		/** Texture px (u, v) of the frame to show now. */
		public int u() {
			return (frame() % cols) * w;
		}

		public int v() {
			return (frame() / cols) * h;
		}

		private int frame() {
			if (frames <= 1) return 0;
			int t = (int) (System.currentTimeMillis() % total);
			for (int i = 0; i < frames; i++) if (t < ends[i]) return i;
			return frames - 1;
		}
	}

	private static final Map<String, Pic> PICS = new HashMap<>();

	/** Most texture px a GIF may use (all frames together). */
	static final int GIF_BUDGET = 4096 * 2048;
	static final int GIF_MAX_FRAMES = 150;

	/** A PNG or GIF (backgrounds folder or a design folder), read again when the file changes. Null when missing. */
	public static Pic pic(Path f, boolean smooth) {
		if (f == null) return null;
		String key = f.toString();
		long now = System.currentTimeMillis();
		Pic pic = PICS.get(key);
		Long seen = FILE_TIME.get(key);
		if (seen != null && now - checked < 2000) return pic;
		checked = now;
		long mt = mtime(f);
		if (seen != null && seen == mt) return pic;
		FILE_TIME.put(key, mt);
		if (mt == 0) return null;
		try {
			Pic loaded = key.toLowerCase().endsWith(".gif") ? readGif(f) : readPng(f);
			if (loaded == null) return pic;
			if (pic == null) {
				pic = new Pic();
				pic.tex = new DynTex("file");
				pic.tex.linear = smooth;
				PICS.put(key, pic);
			}
			pic.w = loaded.w;
			pic.h = loaded.h;
			pic.frames = loaded.frames;
			pic.cols = loaded.cols;
			pic.ends = loaded.ends;
			pic.total = loaded.total;
			pic.tex.upload(PIXELS, loaded.cols * loaded.w, ((loaded.frames + loaded.cols - 1) / loaded.cols) * loaded.h);
			PIXELS = null;
			return pic;
		} catch (Throwable e) {
			return pic;
		}
	}

	/** Pixels of the last read picture (handed to the upload). */
	private static int[] PIXELS;

	private static Pic readPng(Path f) throws Exception {
		try (InputStream in = Files.newInputStream(f)) {
			NativeImage img = NativeImage.read(NativeImage.Format.RGBA, in);
			try {
				Pic p = new Pic();
				p.w = img.getWidth();
				p.h = img.getHeight();
				int[] px = new int[p.w * p.h];
				for (int y = 0; y < p.h; y++)
					for (int x = 0; x < p.w; x++) px[y * p.w + x] = Col.swapRB(img.getColor(x, y));
				PIXELS = px;
				return p;
			} finally {
				img.close();
			}
		}
	}

	/** Every frame of a GIF drawn onto the full canvas (frame offsets, disposal), in a grid; big GIFs are scaled down. */
	private static Pic readGif(Path f) throws Exception {
		javax.imageio.ImageReader r = javax.imageio.ImageIO.getImageReadersByFormatName("gif").next();
		try (javax.imageio.stream.ImageInputStream in = javax.imageio.ImageIO.createImageInputStream(f.toFile())) {
			r.setInput(in, false);
			int n = Math.min(GIF_MAX_FRAMES, r.getNumImages(true));
			if (n <= 0) return null;
			int cw = 0, ch = 0;
			try {
				javax.imageio.metadata.IIOMetadata sm = r.getStreamMetadata();
				org.w3c.dom.Node root = sm.getAsTree("javax_imageio_gif_stream_1.0");
				for (org.w3c.dom.Node c = root.getFirstChild(); c != null; c = c.getNextSibling())
					if (c.getNodeName().equals("LogicalScreenDescriptor")) {
						cw = Integer.parseInt(attr(c, "logicalScreenWidth"));
						ch = Integer.parseInt(attr(c, "logicalScreenHeight"));
					}
			} catch (Exception ignored) {
			}
			if (cw <= 0 || ch <= 0) {
				cw = r.getWidth(0);
				ch = r.getHeight(0);
			}
			float scale = (float) Math.min(1, Math.sqrt(GIF_BUDGET / (double) (cw * (long) ch * n)));
			int fw = Math.max(1, Math.round(cw * scale)), fh = Math.max(1, Math.round(ch * scale));
			int cols = Math.max(1, Math.min(n, 4096 / fw));
			int rows = (n + cols - 1) / cols;
			int aw = cols * fw, ah = rows * fh;
			int[] out = new int[aw * ah];
			java.awt.image.BufferedImage canvas = new java.awt.image.BufferedImage(cw, ch, java.awt.image.BufferedImage.TYPE_INT_ARGB);
			java.awt.Graphics2D g = canvas.createGraphics();
			int[] ends = new int[n];
			int t = 0;
			for (int i = 0; i < n; i++) {
				java.awt.image.BufferedImage frame = r.read(i);
				int x = 0, y = 0, delay = 10;
				String disposal = "none";
				try {
					org.w3c.dom.Node root = r.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");
					for (org.w3c.dom.Node c = root.getFirstChild(); c != null; c = c.getNextSibling()) {
						if (c.getNodeName().equals("ImageDescriptor")) {
							x = Integer.parseInt(attr(c, "imageLeftPosition"));
							y = Integer.parseInt(attr(c, "imageTopPosition"));
						} else if (c.getNodeName().equals("GraphicControlExtension")) {
							delay = Integer.parseInt(attr(c, "delayTime"));
							disposal = attr(c, "disposalMethod");
						}
					}
				} catch (Exception ignored) {
				}
				java.awt.image.BufferedImage before = disposal.equals("restoreToPrevious") ? copy(canvas) : null;
				g.drawImage(frame, x, y, null);
				// this frame, scaled into its grid cell
				java.awt.image.BufferedImage cell = canvas;
				if (fw != cw || fh != ch) {
					cell = new java.awt.image.BufferedImage(fw, fh, java.awt.image.BufferedImage.TYPE_INT_ARGB);
					java.awt.Graphics2D cg = cell.createGraphics();
					cg.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
					cg.drawImage(canvas, 0, 0, fw, fh, null);
					cg.dispose();
				}
				int ox = (i % cols) * fw, oy = (i / cols) * fh;
				for (int yy = 0; yy < fh; yy++)
					for (int xx = 0; xx < fw; xx++) out[(oy + yy) * aw + ox + xx] = cell.getRGB(xx, yy);
				if (disposal.equals("restoreToBackgroundColor")) {
					g.setComposite(java.awt.AlphaComposite.Clear);
					g.fillRect(x, y, frame.getWidth(), frame.getHeight());
					g.setComposite(java.awt.AlphaComposite.SrcOver);
				} else if (before != null) {
					g.setComposite(java.awt.AlphaComposite.Src);
					g.drawImage(before, 0, 0, null);
					g.setComposite(java.awt.AlphaComposite.SrcOver);
				}
				t += Math.max(20, delay * 10);
				ends[i] = t;
			}
			g.dispose();
			Pic p = new Pic();
			p.w = fw;
			p.h = fh;
			p.frames = n;
			p.cols = cols;
			p.ends = ends;
			p.total = Math.max(1, t);
			PIXELS = out;
			return p;
		} finally {
			r.dispose();
		}
	}

	private static String attr(org.w3c.dom.Node n, String name) {
		org.w3c.dom.Node a = n.getAttributes().getNamedItem(name);
		return a == null ? "0" : a.getNodeValue();
	}

	private static java.awt.image.BufferedImage copy(java.awt.image.BufferedImage src) {
		java.awt.image.BufferedImage c = new java.awt.image.BufferedImage(src.getWidth(), src.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
		java.awt.Graphics2D g = c.createGraphics();
		g.drawImage(src, 0, 0, null);
		g.dispose();
		return c;
	}

	private static long mtime(Path f) {
		try {
			return Files.exists(f) ? Files.getLastModifiedTime(f).toMillis() : 0;
		} catch (Exception e) {
			return 0;
		}
	}

	/** First frame of a PNG / GIF as {width, height, pixels...} (ARGB), null if it cannot be read. */
	public static int[] pixels(Path f) {
		try {
			Pic p = f.toString().toLowerCase().endsWith(".gif") ? readGif(f) : readPng(f);
			int[] px = PIXELS;
			PIXELS = null;
			if (p == null || px == null) return null;
			int aw = p.cols * p.w;
			int[] out = new int[2 + p.w * p.h];
			out[0] = p.w;
			out[1] = p.h;
			for (int y = 0; y < p.h; y++) System.arraycopy(px, y * aw, out, 2 + y * p.w, p.w);
			return out;
		} catch (Throwable e) {
			return null;
		}
	}

	/** True for the picture files the designer offers (PNG, GIF). */
	public static boolean isPicture(String name) {
		String n = name.toLowerCase();
		return n.endsWith(".png") || n.endsWith(".gif");
	}

	/** Picture files (PNG, GIF) in the backgrounds folder. */
	public static java.util.List<String> backgroundFiles() {
		java.util.List<String> out = new java.util.ArrayList<>();
		try {
			Files.createDirectories(Design.backgrounds());
			try (var s = Files.list(Design.backgrounds())) {
				for (Path p : s.toList()) {
					String n = p.getFileName().toString();
					if (isPicture(n)) out.add(n);
				}
			}
		} catch (Exception ignored) {
		}
		out.sort(String.CASE_INSENSITIVE_ORDER);
		return out;
	}

	// ------------------------------------------------------------------ helpers

	private static float clamp(float v) {
		return v < 0 ? 0 : v > 1 ? 1 : v;
	}

	private static int white(float a) {
		int ai = Math.round(clamp(a) * 255);
		return ai == 0 ? 0 : (ai << 24) | 0xFFFFFF;
	}
}
