package dev.pox.poxhotbar.skin;

import java.util.ArrayList;
import java.util.List;

/**
 * Repaints vanilla container textures in a hotbar style (pure Java, no Minecraft classes, so it can be tested alone).
 *
 * Vanilla container pictures use a few fixed greys: 198 panel, 139 slot / inset, 55 slot shadow, 85 panel shadow,
 * 255 highlight, 0 outline. The processor finds the panel border, the slots (139 squares with a 55 top/left and a
 * 255 bottom/right edge) and the panel area, and draws them again K times larger: panel = style gradient + pattern
 * tile, border = style rim colours with rounded corners, slots = the style's socket picture, other greys = a colour
 * ramp of the style. Coloured pixels (flames, XP, icons) keep their colour.
 */
public final class SkinProcessor {
	private SkinProcessor() {}

	/** Everything a style needs (all colours ARGB). */
	public static final class Params {
		public int plateTop, plateBottom, rimLight, rimDark, label;
		/** socket picture (cell of {@link #socketCell} GUI px around a 20 px hotbar slot) */
		public int[] socket;
		public int socketW, socketH;
		public float socketCell = 28;
		/** widest visible part of the socket picture (alpha >= 50 %), in socket pixels; computed on first use */
		int socketSpan = -1;
		/** seamless pattern tile, drawn 1:1 at output resolution */
		public int[] tile;
		public int tileW, tileH;
		/** HUD Designer: how solid the dark parts (wells, lists) and the rim are (1 = as the style), own well colour (0 = auto) */
		public float opacity = 1f, rimOpacity = 1f;
		public int well;

		/** A copy (own colours for one use, e.g. the party tiles). */
		public Params copy() {
			Params c = new Params();
			c.plateTop = plateTop; c.plateBottom = plateBottom; c.rimLight = rimLight; c.rimDark = rimDark; c.label = label;
			c.socket = socket; c.socketW = socketW; c.socketH = socketH; c.socketCell = socketCell;
			c.tile = tile; c.tileW = tileW; c.tileH = tileH;
			c.opacity = opacity; c.rimOpacity = rimOpacity; c.well = well;
			return c;
		}
	}

	public static final class Rect {
		public final int x, y, w, h;
		public Rect(int x, int y, int w, int h) { this.x = x; this.y = y; this.w = w; this.h = h; }
	}

	// ------------------------------------------------------------------ colour helpers
	static int a(int c) { return c >>> 24; }
	static int r(int c) { return (c >> 16) & 255; }
	static int g(int c) { return (c >> 8) & 255; }
	static int b(int c) { return c & 255; }
	static int argb(int a, int r, int g, int b) {
		return (clamp(a) << 24) | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
	}
	static int clamp(int v) { return v < 0 ? 0 : Math.min(255, v); }
	static int lerp(int c1, int c2, float t) {
		return argb(Math.round(a(c1) + (a(c2) - a(c1)) * t), Math.round(r(c1) + (r(c2) - r(c1)) * t),
			Math.round(g(c1) + (g(c2) - g(c1)) * t), Math.round(b(c1) + (b(c2) - b(c1)) * t));
	}
	static int scale(int c, float f) { return argb(a(c), Math.round(r(c) * f), Math.round(g(c) * f), Math.round(b(c) * f)); }
	static int withAlpha(int c, int al) { return (c & 0xFFFFFF) | (clamp(al) << 24); }

	/** source over destination, straight alpha */
	static int over(int dst, int src) {
		int sa = a(src);
		if (sa == 255) return src;
		if (sa == 0) return dst;
		int da = a(dst);
		float s = sa / 255f, d = da / 255f, oa = s + d * (1 - s);
		if (oa <= 0) return 0;
		return argb(Math.round(oa * 255), Math.round((r(src) * s + r(dst) * d * (1 - s)) / oa),
			Math.round((g(src) * s + g(dst) * d * (1 - s)) / oa), Math.round((b(src) * s + b(dst) * d * (1 - s)) / oa));
	}

	static int rimA(Params p) {
		return Math.round(255 * Math.max(0, Math.min(1, p.rimOpacity)));
	}

	/** grey level of a grey pixel, -1 if the pixel is coloured or transparent */
	static int grey(int c) {
		if (a(c) < 8) return -1;
		int mx = Math.max(r(c), Math.max(g(c), b(c))), mn = Math.min(r(c), Math.min(g(c), b(c)));
		return mx - mn <= 8 ? (r(c) + g(c) + b(c)) / 3 : -1;
	}

	/** like {@link #grey} but also accepts the warm greys of the enchanting / stonecutter / loom panels */
	static int warmGrey(int c) {
		int l = grey(c);
		if (l >= 0 || a(c) < 8) return l;
		int r = r(c), g = g(c), b = b(c);
		if (r >= g && g >= b && r - b <= r / 3 + 8) return (r + g + b) / 3;
		return -1;
	}

	/** maps a vanilla grey to the style (semantic anchors, linear in between) */
	public static int ramp(Params p, int lum) {
		int[] at = {0, 55, 85, 139, 198, 255};
		int dark = Math.round(Math.max(220, a(p.plateBottom)) * p.opacity), well = Math.round(Math.max(230, a(p.plateBottom)) * p.opacity);
		int[] col = {
			withAlpha(scale(p.plateBottom, 0.35f), dark),
			withAlpha(scale(p.plateBottom, 0.45f), dark),
			withAlpha(scale(p.plateBottom, 0.55f), dark),
			// 139 = inset areas (lists, slot wells): a dark well with a hint of the rim colour
			p.well != 0 ? p.well : withAlpha(lerp(scale(p.plateBottom, 0.6f), withAlpha(p.rimDark, 255), 0.15f), well),
			p.plateTop,
			withAlpha(p.rimLight, Math.round(255 * p.rimOpacity))};
		for (int i = 1; i < at.length; i++) {
			if (lum <= at[i]) return lerp(col[i - 1], col[i], (lum - at[i - 1]) / (float) (at[i] - at[i - 1]));
		}
		return col[col.length - 1];
	}

	// ------------------------------------------------------------------ slot detection
	/** 139 squares with a 55 top / left edge and a 255 bottom / right edge (vanilla slots, also the big 26 px ones). */
	public static List<Rect> findSlots(int[] src, int w, int h) {
		List<Rect> out = new ArrayList<>();
		boolean[] used = new boolean[w * h];
		for (int y = 1; y < h - 1; y++) {
			for (int x = 1; x < w - 1; x++) {
				int i = y * w + x;
				if (used[i] || grey(src[i]) != 139 || grey(src[i - 1]) != 55 || grey(src[i - w]) != 55) continue;
				int iw = 0;
				while (x + iw < w && grey(src[y * w + x + iw]) == 139 && grey(src[(y - 1) * w + x + iw]) == 55) iw++;
				int ih = 0;
				while (y + ih < h && grey(src[(y + ih) * w + x]) == 139 && grey(src[(y + ih) * w + x - 1]) == 55) ih++;
				if (iw < 14 || ih < 14 || iw > 30 || ih > 30 || Math.abs(iw - ih) > 2) continue;
				if (x + iw >= w || y + ih >= h) continue;
				if (grey(src[y * w + x + iw]) != 255 || grey(src[(y + ih) * w + x]) != 255) continue;
				Rect r = new Rect(x - 1, y - 1, iw + 2, ih + 2);
				for (int yy = r.y; yy < r.y + r.h && yy < h; yy++)
					for (int xx = r.x; xx < r.x + r.w && xx < w; xx++) used[yy * w + xx] = true;
				out.add(r);
			}
		}
		return out;
	}

	// ------------------------------------------------------------------ panels (full container textures)
	public static int[] panel(int[] src, int w, int h, Params p, int K) {
		return panel(src, w, h, p, K, null);
	}

	/**
	 * @param hints where the screen really has its slots (texture pixels), or null. Used when the picture does not
	 *              have vanilla slots (resource packs / mods with their own inventory picture).
	 */
	public static int[] panel(int[] src, int w, int h, Params p, int K, List<Rect> hints) {
		int W = w * K, H = h * K;
		int[] out = new int[W * H];
		boolean[] opaque = new boolean[w * h];
		int top = h, bottom = 0;
		for (int i = 0; i < w * h; i++) {
			opaque[i] = a(src[i]) > 16;
			if (opaque[i]) { int y = i / w; top = Math.min(top, y); bottom = Math.max(bottom, y); }
		}
		if (top > bottom) return upscaleOnly(src, w, h, K);
		// chessboard distance to the outside (capped at 5)
		int[] dist = new int[w * h];
		for (int i = 0; i < w * h; i++) dist[i] = opaque[i] ? 99 : 0;
		for (int pass = 1; pass <= 5; pass++) {
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					int i = y * w + x;
					if (dist[i] < pass) continue;
					boolean edge = x == 0 || y == 0 || x == w - 1 || y == h - 1;
					if (!edge) {
						for (int dy = -1; dy <= 1 && !edge; dy++)
							for (int dx = -1; dx <= 1; dx++) if (dist[(y + dy) * w + x + dx] == pass - 1) { edge = true; break; }
					}
					if (edge) dist[i] = pass;
				}
			}
		}
		List<Rect> slots = findSlots(src, w, h);
		if (hints != null && slots.size() * 2 < hints.size()) {
			// the picture is not drawn like vanilla: take the slot positions from the screen
			slots = new ArrayList<>();
			for (Rect r : hints) if (r.x >= 0 && r.y >= 0 && r.x + r.w <= w && r.y + r.h <= h) slots.add(r);
		}
		boolean[] inSlot = new boolean[w * h];
		for (Rect r : slots)
			for (int yy = r.y; yy < r.y + r.h; yy++)
				for (int xx = r.x; xx < r.x + r.w; xx++) inSlot[yy * w + xx] = true;
		int span = Math.max(1, bottom - top);
		// pictures with another base colour than vanilla's 198 grey (dark packs, mods): its most common grey is the
		// plate, the other greys are scaled to vanilla levels and the outer ring becomes the rim
		int bg = baseGrey(src, w, h, inSlot, dist);
		boolean foreign = bg >= 0 && Math.abs(bg - 198) > 8;

		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int i = y * w + x, c = src[i];
				if (!opaque[i]) continue;
				int lum = warmGrey(c);
				int col;
				boolean plate = false;
				if (foreign && lum >= 0 && !inSlot[i]) {
					if (dist[i] <= 1) {
						fill(out, W, x * K, y * K, K, lum * 198 / Math.max(1, bg) >= 198 ? withAlpha(p.rimLight, rimA(p)) : withAlpha(p.rimDark, rimA(p)));
						continue;
					}
					lum = Math.abs(lum - bg) <= 4 ? 198 : Math.min(255, lum * 198 / Math.max(1, bg));
				}
				if (inSlot[i]) plate = true;
				else if (lum < 0) col = c;
				else if (dist[i] <= 3 && (lum == 0 || lum == 255 || lum == 85 || lum == 55)) {
					col = lum == 0 ? scale(withAlpha(p.rimDark, rimA(p)), 0.55f) : lum == 255 ? withAlpha(p.rimLight, rimA(p)) : withAlpha(p.rimDark, rimA(p));
					fill(out, W, x * K, y * K, K, col);
					continue;
				} else if (lum >= 190 && lum <= 206) plate = true;
				else {
					col = withAlpha(ramp(p, lum), a(c) * a(ramp(p, lum)) / 255);
					fill(out, W, x * K, y * K, K, col);
					continue;
				}
				if (plate) {
					for (int sy = 0; sy < K; sy++) {
						float t = (y + sy / (float) K - top) / span;
						int base = lerp(p.plateTop, p.plateBottom, Math.max(0, Math.min(1, t)));
						for (int sx = 0; sx < K; sx++) {
							int X = x * K + sx, Y = y * K + sy;
							int pc = base;
							if (p.tile != null) pc = over(pc, p.tile[(Y % p.tileH) * p.tileW + (X % p.tileW)]);
							out[Y * W + X] = withAlpha(pc, Math.max(a(base), a(pc)));
						}
					}
					continue;
				}
				fill(out, W, x * K, y * K, K, c);
			}
		}
		// sockets on top of the slots
		for (Rect r : slots) drawSocket(out, W, H, r, p, K);
		roundEdges(out, W, H, opaque, w, h, K);
		return out;
	}

	/** most common grey just inside the panel border (the panel colour), -1 if there is none */
	static int baseGrey(int[] src, int w, int h, boolean[] inSlot, int[] dist) {
		int[] n = new int[256];
		for (int i = 0; i < w * h; i++) {
			if (inSlot[i] || a(src[i]) < 200 || dist[i] < 3 || dist[i] > 5) continue;
			int l = grey(src[i]);
			if (l >= 0) n[l]++;
		}
		int best = -1;
		for (int l = 0; l < 256; l++) if (n[l] > 0 && (best < 0 || n[l] > n[best])) best = l;
		return best;
	}

	/** small sprites (arrows, buttons, text fields): greys mapped onto the style, slots get sockets */
	public static int[] sprite(int[] src, int w, int h, Params p, int K) {
		return sprite(src, w, h, p, K, false);
	}

	/** @param warm also repaint warm greys (the beige enchanting table option buttons) */
	public static int[] sprite(int[] src, int w, int h, Params p, int K, boolean warm) {
		int W = w * K, H = h * K;
		int[] out = new int[W * H];
		List<Rect> slots = findSlots(src, w, h);
		boolean[] inSlot = new boolean[w * h];
		for (Rect r : slots)
			for (int yy = r.y; yy < r.y + r.h; yy++)
				for (int xx = r.x; xx < r.x + r.w; xx++) inSlot[yy * w + xx] = true;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int c = src[y * w + x];
				if (a(c) == 0 || inSlot[y * w + x]) continue;
				int lum = warm ? warmGrey(c) : grey(c);
				int col = lum < 0 ? c : withAlpha(ramp(p, lum), a(c) * a(ramp(p, lum)) / 255);
				fill(out, W, x * K, y * K, K, col);
			}
		}
		for (Rect r : slots) drawSocket(out, W, H, r, p, K);
		return out;
	}

	static int[] upscaleOnly(int[] src, int w, int h, int K) {
		int W = w * K;
		int[] out = new int[W * h * K];
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) fill(out, W, x * K, y * K, K, src[y * w + x]);
		return out;
	}

	static void fill(int[] out, int W, int x0, int y0, int K, int c) {
		for (int y = y0; y < y0 + K; y++) for (int x = x0; x < x0 + K; x++) out[y * W + x] = c;
	}

	/** the style socket, scaled from a 20 px hotbar slot to this slot, centred, bilinear */
	static void drawSocket(int[] out, int W, int H, Rect r, Params p, int K) {
		if (p.socket == null) return;
		float slotGui = r.w;                         // 18 or 26 texture px
		// the visible socket fills the slot square exactly, so neighbouring sockets never overlap
		float size = p.socketCell * slotGui / 20f;   // socket cell in texture px (hotbar proportions)
		int span = socketSpan(p);
		if (span > 0) size = Math.min(size, slotGui * p.socketW / (float) span);
		float cx = (r.x + r.w / 2f) * K, cy = (r.y + r.h / 2f) * K;
		float S = size * K;
		int x0 = (int) Math.floor(cx - S / 2), y0 = (int) Math.floor(cy - S / 2), x1 = (int) Math.ceil(cx + S / 2), y1 = (int) Math.ceil(cy + S / 2);
		for (int Y = Math.max(0, y0); Y < Math.min(H, y1); Y++) {
			for (int X = Math.max(0, x0); X < Math.min(W, x1); X++) {
				float u = (X + 0.5f - (cx - S / 2)) / S * p.socketW - 0.5f;
				float v = (Y + 0.5f - (cy - S / 2)) / S * p.socketH - 0.5f;
				int c = sample(p.socket, p.socketW, p.socketH, u, v);
				if (a(c) == 0) continue;
				out[Y * W + X] = over(out[Y * W + X], c);
			}
		}
	}

	static int socketSpan(Params p) {
		if (p.socketSpan >= 0) return p.socketSpan;
		int x0 = p.socketW, y0 = p.socketH, x1 = -1, y1 = -1;
		for (int y = 0; y < p.socketH; y++)
			for (int x = 0; x < p.socketW; x++)
				if (a(p.socket[y * p.socketW + x]) >= 128) { x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); }
		p.socketSpan = x1 < 0 ? 0 : Math.max(x1 - x0 + 1, y1 - y0 + 1);
		return p.socketSpan;
	}

	static int sample(int[] img, int w, int h, float u, float v) {
		int x0 = (int) Math.floor(u), y0 = (int) Math.floor(v);
		float fx = u - x0, fy = v - y0;
		int c00 = px(img, w, h, x0, y0), c10 = px(img, w, h, x0 + 1, y0), c01 = px(img, w, h, x0, y0 + 1), c11 = px(img, w, h, x0 + 1, y0 + 1);
		// premultiplied bilinear
		float aa = 0, rr = 0, gg = 0, bb = 0;
		int[] cs = {c00, c10, c01, c11};
		float[] ws = {(1 - fx) * (1 - fy), fx * (1 - fy), (1 - fx) * fy, fx * fy};
		for (int k = 0; k < 4; k++) {
			float al = a(cs[k]) / 255f * ws[k];
			aa += al; rr += r(cs[k]) * al; gg += g(cs[k]) * al; bb += b(cs[k]) * al;
		}
		if (aa <= 0.001f) return 0;
		return argb(Math.round(aa * 255), Math.round(rr / aa), Math.round(gg / aa), Math.round(bb / aa));
	}

	static int px(int[] img, int w, int h, int x, int y) {
		if (x < 0 || y < 0 || x >= w || y >= h) return 0;
		return img[y * w + x];
	}

	/** rounds the convex corners of the panel: alpha from a blurred opacity mask at output resolution */
	static void roundEdges(int[] out, int W, int H, boolean[] opaque, int w, int h, int K) {
		float[] m = new float[W * H];
		for (int Y = 0; Y < H; Y++) for (int X = 0; X < W; X++) m[Y * W + X] = opaque[(Y / K) * w + X / K] ? 1f : 0f;
		int rad = Math.max(1, K);
		m = boxBlur(boxBlur(m, W, H, rad), W, H, rad);
		for (int i = 0; i < W * H; i++) {
			if (m[i] >= 0.999f || a(out[i]) == 0) continue;
			float f = Math.max(0, Math.min(1, (m[i] - 0.38f) / 0.24f));
			out[i] = withAlpha(out[i], Math.round(a(out[i]) * f));
		}
	}

	static float[] boxBlur(float[] in, int W, int H, int r) {
		float[] tmp = new float[W * H], out = new float[W * H];
		for (int y = 0; y < H; y++) {
			float s = 0; int n = 0;
			for (int x = -r; x <= r; x++) if (x >= 0 && x < W) { s += in[y * W + x]; n++; }
			for (int x = 0; x < W; x++) {
				tmp[y * W + x] = s / (2 * r + 1);
				int xo = x - r, xi = x + r + 1;
				if (xo >= 0) s -= in[y * W + xo];
				if (xi < W) s += in[y * W + xi];
			}
		}
		for (int x = 0; x < W; x++) {
			float s = 0;
			for (int y = -r; y <= r; y++) if (y >= 0 && y < H) s += tmp[y * W + x];
			for (int y = 0; y < H; y++) {
				out[y * W + x] = s / (2 * r + 1);
				int yo = y - r, yi = y + r + 1;
				if (yo >= 0) s -= tmp[yo * W + x];
				if (yi < H) s += tmp[yi * W + x];
			}
		}
		return out;
	}
}
