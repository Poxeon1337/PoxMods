package dev.pox.poxhotbar.skin;

/**
 * The picture behind one Pokemon tile of the party HUD, made from a style's window data: rounded plate with the
 * style's gradient and pattern, two-tone rim, and the style's slot socket as the portrait frame on the left.
 * Pure Java (no Minecraft classes), {@link #K} texture pixels per GUI pixel.
 */
public final class PartyArt {
	private PartyArt() {}

	public static final int K = 4;
	/** tile size in GUI pixels */
	public static final int W = 60, H = 26;
	/** portrait frame: square at (0, 0) of this size (GUI px) */
	public static final int FRAME = 26;
	public static final float RADIUS = 6f;

	/** @param selected the slot Cobblemon has selected (brighter, wider rim) */
	public static int[] plate(SkinProcessor.Params p, boolean selected) {
		int tw = W * K, th = H * K;
		int[] out = new int[tw * th];
		float rimW = selected ? 2f : 1f;
		int rimSel = SkinProcessor.withAlpha(p.rimLight, 255);
		for (int y = 0; y < th; y++) {
			float gy = (y + 0.5f) / K;
			float t = gy / H;
			int base = SkinProcessor.lerp(p.plateTop, p.plateBottom, t);
			// the selected Pokemon: plate lit a little with the rim colour
			if (selected) base = SkinProcessor.withAlpha(SkinProcessor.lerp(base, SkinProcessor.withAlpha(p.rimLight, SkinProcessor.a(base)), 0.14f), Math.max(SkinProcessor.a(base), 225));
			int rim = selected ? rimSel : SkinProcessor.lerp(SkinProcessor.withAlpha(p.rimLight, 255), SkinProcessor.withAlpha(p.rimDark, 255), Math.min(1f, t * 1.3f));
			for (int x = 0; x < tw; x++) {
				float gx = (x + 0.5f) / K;
				float d = roundRect(gx, gy, W, H, RADIUS);
				float cover = clamp(0.5f - d * K);
				if (cover <= 0) continue;
				int c = base;
				if (p.tile != null) c = SkinProcessor.over(c, p.tile[((y * 3 / K) % p.tileH) * p.tileW + ((x * 3 / K) % p.tileW)]);
				c = SkinProcessor.withAlpha(c, Math.max(SkinProcessor.a(base), SkinProcessor.a(c)));
				// portrait frame (the style's slot socket)
				if (p.socket != null && gx < FRAME && gy < FRAME) {
					float sx = gx / FRAME * p.socketW - 0.5f, sy = gy / FRAME * p.socketH - 0.5f;
					c = SkinProcessor.over(c, bilinear(p.socket, p.socketW, p.socketH, sx, sy));
				}
				// rim band along the edge
				float f = clamp((d + rimW) * K);
				if (f > 0) c = SkinProcessor.lerp(c, rim, f);
				out[y * tw + x] = SkinProcessor.withAlpha(c, Math.round(SkinProcessor.a(c) * cover));
			}
		}
		return out;
	}

	// ------------------------------------------------------------------ portrait opening (inside the socket)
	private static final java.util.Map<SkinProcessor.Params, boolean[]> openings = new java.util.IdentityHashMap<>();

	/**
	 * The socket's opening in socket pixels: flood fill from the centre over the dark, even interior; stops at the
	 * bright frame. Works for round, octagonal and square sockets alike.
	 */
	static boolean[] opening(SkinProcessor.Params p) {
		boolean[] o = openings.get(p);
		if (o != null) return o;
		int w = p.socketW, h = p.socketH;
		o = new boolean[w * h];
		if (p.socket != null) {
			int limit = lum(p.socket[(h / 2) * w + w / 2]) + 35;
			// 1. strict: the inside is visible and dark (stops at the frame and at transparent gaps)
			boolean[] strict = new boolean[w * h], loose = new boolean[w * h];
			for (int i = 0; i < w * h; i++) {
				int c = p.socket[i];
				boolean bright = SkinProcessor.a(c) >= 60 && lum(c) > limit;
				strict[i] = SkinProcessor.a(c) >= 60 && !bright;
				loose[i] = !bright;
			}
			o = symmetric(fill(strict, w, h), w, h);
			// 2. nearly see-through sockets (hologram): transparent pixels count as inside
			if (count(o) < w * h / 6) {
				boolean[] l = fill(loose, w, h);
				if (!touchesEdge(l, w, h)) o = symmetric(l, w, h);
				else {
					java.util.Arrays.fill(o, false);
					for (int y = h / 5; y < h - h / 5; y++) for (int x = w / 5; x < w - w / 5; x++) o[y * w + x] = true;
				}
			}
			// close small bites (see-through details inside the socket), never into the bright frame
			o = close(o, loose, w, h, Math.max(2, w / 12));
			// one pixel in from the frame, so no frame pixel is lost
			boolean[] e = o.clone();
			for (int y = 1; y < h - 1; y++)
				for (int x = 1; x < w - 1; x++) {
					int i = y * w + x;
					if (o[i] && (!o[i - 1] || !o[i + 1] || !o[i - w] || !o[i + w])) e[i] = false;
				}
			o = e;
		}
		openings.put(p, o);
		return o;
	}

	/** flood fill from the centre over the allowed pixels */
	static boolean[] fill(boolean[] allowed, int w, int h) {
		boolean[] o = new boolean[w * h];
		int start = (h / 2) * w + w / 2;
		if (!allowed[start]) return o;
		java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
		q.add(start);
		o[start] = true;
		while (!q.isEmpty()) {
			int i = q.poll(), x = i % w, y = i / w;
			int[] nb = {x > 0 ? i - 1 : -1, x < w - 1 ? i + 1 : -1, y > 0 ? i - w : -1, y < h - 1 ? i + w : -1};
			for (int n : nb) {
				if (n < 0 || o[n] || !allowed[n]) continue;
				o[n] = true;
				q.add(n);
			}
		}
		return o;
	}

	/** keeps only what is open on both sides of the centre (a gap in the frame cannot pull the shape out) */
	static boolean[] symmetric(boolean[] o, int w, int h) {
		boolean[] s = new boolean[w * h];
		for (int y = 0; y < h; y++)
			for (int x = 0; x < w; x++)
				s[y * w + x] = o[y * w + x] && o[(h - 1 - y) * w + (w - 1 - x)];
		return s;
	}

	/** morphological closing with a square of radius r, limited to the allowed pixels */
	static boolean[] close(boolean[] o, boolean[] allowed, int w, int h, int r) {
		boolean[] d = new boolean[w * h], e = new boolean[w * h];
		for (int y = 0; y < h; y++)
			for (int x = 0; x < w; x++) {
				boolean any = false;
				for (int dy = -r; dy <= r && !any; dy++)
					for (int dx = -r; dx <= r; dx++) {
						int xx = x + dx, yy = y + dy;
						if (xx >= 0 && yy >= 0 && xx < w && yy < h && o[yy * w + xx]) { any = true; break; }
					}
				d[y * w + x] = any;
			}
		for (int y = 0; y < h; y++)
			for (int x = 0; x < w; x++) {
				boolean all = true;
				for (int dy = -r; dy <= r && all; dy++)
					for (int dx = -r; dx <= r; dx++) {
						int xx = x + dx, yy = y + dy;
						if (xx < 0 || yy < 0 || xx >= w || yy >= h || !d[yy * w + xx]) { all = false; break; }
					}
				e[y * w + x] = (all && allowed[y * w + x]) || o[y * w + x];
			}
		return e;
	}

	static int count(boolean[] o) {
		int n = 0;
		for (boolean b : o) if (b) n++;
		return n;
	}

	static boolean touchesEdge(boolean[] o, int w, int h) {
		for (int x = 0; x < w; x++) if (o[x] || o[(h - 1) * w + x]) return true;
		for (int y = 0; y < h; y++) if (o[y * w] || o[y * w + w - 1]) return true;
		return false;
	}

	static int lum(int c) {
		return ((c >> 16 & 255) + (c >> 8 & 255) + (c & 255)) / 3;
	}

	/** bounding box of the opening in tile GUI px: x, y, w, h (whole frame if nothing was found) */
	public static float[] openingBox(SkinProcessor.Params p) {
		boolean[] o = opening(p);
		int w = p.socketW, h = p.socketH, x0 = w, y0 = h, x1 = -1, y1 = -1;
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (o[y * w + x]) { x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); }
		if (x1 < x0 || (x1 - x0) < w / 4) return new float[] {5, 5, 16, 16};
		float f = (float) FRAME / w;
		return new float[] {x0 * f, y0 * f, (x1 - x0 + 1) * f, (y1 - y0 + 1) * f};
	}

	/**
	 * Drawn over the portrait: the plate and frame around the portrait with a hole in the shape of the socket's
	 * opening, so the Pokemon is cut to the circle / octagon / square of the style. Same size as {@link #plate}.
	 */
	public static int[] frameMask(SkinProcessor.Params p, boolean selected) {
		int[] img = plate(p, selected);
		boolean[] o = opening(p);
		float[] box = openingBox(p);
		int tw = W * K, th = H * K, fw = FRAME * K;
		for (int y = 0; y < th; y++)
			for (int x = 0; x < tw; x++) {
				int i = y * tw + x;
				if (x >= fw || y >= fw) { img[i] = 0; continue; }
				// 4 samples per pixel for a soft edge
				int in = 0;
				for (int s = 0; s < 4; s++) {
					float gx = (x + 0.25f + 0.5f * (s & 1)) / K, gy = (y + 0.25f + 0.5f * (s >> 1)) / K;
					int sx = Math.min(p.socketW - 1, (int) (gx / FRAME * p.socketW)), sy = Math.min(p.socketH - 1, (int) (gy / FRAME * p.socketH));
					if (o[sy * p.socketW + sx]) in++;
				}
				int c = img[i];
				// inside the portrait box the mask must hide the Pokemon even on see-through plates
				float gx = (x + 0.5f) / K, gy = (y + 0.5f) / K;
				if (gx >= box[0] && gx <= box[0] + box[2] && gy >= box[1] && gy <= box[1] + box[3])
					c = SkinProcessor.over(SkinProcessor.withAlpha(p.plateBottom, 255), c);
				img[i] = in > 0 ? SkinProcessor.withAlpha(c, SkinProcessor.a(c) * (4 - in) / 4) : c;
			}
		return img;
	}

	/** glow margin around the selected tile (GUI px) */
	public static final int GLOW = 5;

	/** soft glow in the rim colour around a tile, (W + 2 GLOW) x (H + 2 GLOW) GUI px, empty inside the tile */
	public static int[] glow(SkinProcessor.Params p) {
		int gw = (W + 2 * GLOW) * K, gh = (H + 2 * GLOW) * K;
		int[] out = new int[gw * gh];
		int col = p.rimLight & 0xFFFFFF;
		for (int y = 0; y < gh; y++)
			for (int x = 0; x < gw; x++) {
				float gx = (x + 0.5f) / K - GLOW, gy = (y + 0.5f) / K - GLOW;
				float d = roundRect(gx, gy, W, H, RADIUS);
				if (d <= -0.5f || d >= GLOW) continue;
				float f = 1f - Math.max(0, d) / GLOW;
				out[y * gw + x] = (Math.round(f * f * 210) << 24) | col;
			}
		return out;
	}

	/** signed distance to a rounded rectangle (0,0)-(w,h), negative inside */
	static float roundRect(float x, float y, float w, float h, float r) {
		float qx = Math.abs(x - w / 2f) - (w / 2f - r), qy = Math.abs(y - h / 2f) - (h / 2f - r);
		float ox = Math.max(qx, 0), oy = Math.max(qy, 0);
		return (float) Math.sqrt(ox * ox + oy * oy) + Math.min(Math.max(qx, qy), 0) - r;
	}

	static float clamp(float v) { return v < 0 ? 0 : Math.min(1, v); }

	static int bilinear(int[] img, int w, int h, float x, float y) {
		int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
		float fx = x - x0, fy = y - y0;
		int c00 = px(img, w, h, x0, y0), c10 = px(img, w, h, x0 + 1, y0), c01 = px(img, w, h, x0, y0 + 1), c11 = px(img, w, h, x0 + 1, y0 + 1);
		return SkinProcessor.lerp(SkinProcessor.lerp(c00, c10, fx), SkinProcessor.lerp(c01, c11, fx), fy);
	}

	static int px(int[] img, int w, int h, int x, int y) {
		if (x < 0 || y < 0 || x >= w || y >= h) return 0;
		return img[y * w + x];
	}
}
