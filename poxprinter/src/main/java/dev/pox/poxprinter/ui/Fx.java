package dev.pox.poxprinter.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.client.gui.DrawContext;

/**
 * PoxUI "machine" look (2026-11, design B3): raised keys and plates with an edge to the bottom right (light from the
 * top left), sunken fields, LEDs, cracks on keys that cannot be used, falling plastic bits, and the UI sounds.
 */
public final class Fx {
	private Fx() {}

	// ------------------------------------------------------------------ colours
	public static final int KEY_EDGE = 0xFF24272D, ACCENT_EDGE = 0xFF24539F, DANGER_EDGE = 0xFF651C1C;
	public static final int PLATE = 0xFF1E2126, PLATE_EDGE = 0xFF0C0D0F;
	public static final int SHADE = 0x73000000;
	public static final int GREY_FACE = 0xFF1C1E22, GREY_BORDER = 0xFF26292E, BROKEN_FACE = 0xFF1A1B1F, BROKEN_TEXT = 0xFF5B6069;
	public static final int CRACK = 0xFF050607, CRACK_RIM = 0xFF33363D, CHIP = 0xFF0E0F12;

	/** Animations of the look (keys sinking, cracks, lever, tooltip fade). Off: everything jumps. */
	public static boolean motion() {
		return UiSettings.animations && dev.pox.poxprinter.core.PoxUi.animations();
	}

	// ------------------------------------------------------------------ shapes

	/** A raised key or plate: the edge is a copy of the face moved dx right and dy down. */
	public static void raised(DrawContext g, int x, int y, int w, int h, int dx, int dy, int fill, int border, int edge) {
		Gfx.box(g, x + dx, y + dy, w, h, edge, edge);
		Gfx.box(g, x, y, w, h, fill, border);
	}

	/** A sunken field: box plus a shadow inside along the top and left. */
	public static void sunken(DrawContext g, int x, int y, int w, int h, int fill, int border) {
		Gfx.box(g, x, y, w, h, fill, border);
		Gfx.fill(g, x + 1, y + 1, w - 2, 1, SHADE);
		Gfx.fill(g, x + 1, y + 2, 1, h - 3, SHADE);
	}

	/** Status lamp, 5x5 with a lighter pixel inside; off = dark. */
	public static void led(DrawContext g, int x, int y, int color, boolean on) {
		if (!on && morseOn()) {
			Gfx.box(g, x, y, 5, 5, 0xFFE6E8EB, 0xFF7C8594);
			Gfx.fill(g, x + 1, y + 1, 2, 2, 0xFFFFFFFF);
			return;
		}
		if (!on) {
			Gfx.box(g, x, y, 5, 5, 0xFF2A2D33, 0xFF1F2227);
			return;
		}
		Gfx.box(g, x, y, 5, 5, color, mix(color, 0xFF000000, 0.4f));
		Gfx.fill(g, x + 1, y + 1, 2, 2, mix(color, 0xFFFFFFFF, 0.6f));
	}

	static int mix(int a, int b, float t) {
		int r = Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
		int gg = Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
		int bb = Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
		return (a & 0xFF000000) | (r << 16) | (gg << 8) | bb;
	}

	/** Name of a plate as a small sunken label at its top left. */
	public static int plateTitle(DrawContext g, String title, int x, int y) {
		String t = title.toUpperCase();
		int w = Gfx.width(t) + 8;
		Gfx.fill(g, x, y, w, 11, 0xFF17191D);
		Gfx.fill(g, x, y, w, 1, SHADE);
		Gfx.fill(g, x, y + 1, 1, 10, SHADE);
		Gfx.text(g, t, x + 4, y + 2, Theme.TEXT_MUTED);
		return w;
	}

	// ------------------------------------------------------------------ cracks

	/** Pixel cracks of one key: cells in drawing order, plus the chipped corner. Different for every break. */
	public static final class Cracks {
		final int[] cells; // x,y pairs relative to the face
		final int chipCorner, chipSize;
		public final long seed;

		Cracks(long seed, int w, int h) {
			this.seed = seed;
			Random r = new Random(seed);
			List<int[]> list = new ArrayList<>();
			int lines = 1 + (r.nextFloat() < 0.7f ? 1 : 0) + (r.nextFloat() < 0.4f ? 1 : 0);
			for (int l = 0; l < lines; l++) {
				boolean top = r.nextBoolean();
				int cx = 2 + r.nextInt(Math.max(1, w - 4)), cy = top ? 0 : h - 1;
				int len = l == 0 ? h + r.nextInt(h) : 3 + r.nextInt(Math.max(1, h / 2));
				float bias = (r.nextFloat() - 0.5f) * 0.5f;
				list.add(new int[] {cx, cy});
				for (int i = 0; i < len; i++) {
					if (r.nextFloat() < 0.45f) cx = Math.max(0, Math.min(w - 1, cx + (r.nextFloat() < 0.5f + bias ? 1 : -1)));
					else cy += top ? 1 : -1;
					if (cy < 0 || cy >= h) break;
					list.add(new int[] {cx, cy});
				}
			}
			cells = new int[list.size() * 2];
			for (int i = 0; i < list.size(); i++) {
				cells[i * 2] = list.get(i)[0];
				cells[i * 2 + 1] = list.get(i)[1];
			}
			chipCorner = r.nextInt(5); // 4 = none
			chipSize = 2 + r.nextInt(3);
		}

		/** Draws the first part (0..1) of the cracks in a face at fx, fy (inside its border). */
		public void draw(DrawContext g, int fx, int fy, int fw, int fh, float part) {
			int n = (int) Math.ceil(cells.length / 2 * Math.max(0, Math.min(1, part)));
			// dark crack with a light rim on its lower right side, so it reads on the dark key
			for (int i = 0; i < n; i++) {
				int cx = fx + cells[i * 2], cy = fy + cells[i * 2 + 1];
				if (cx + 1 < fx + fw) Gfx.fill(g, cx + 1, cy, 1, 1, CRACK_RIM);
			}
			for (int i = 0; i < n; i++) Gfx.fill(g, fx + cells[i * 2], fy + cells[i * 2 + 1], 1, 1, CRACK);
			if (chipCorner < 4 && part >= 0.5f) {
				for (int i = 0; i < chipSize; i++) {
					int len = chipSize - i;
					int yy = (chipCorner >= 2) ? fy + fh + 1 - 1 - i : fy - 1 + i;
					int xx = (chipCorner % 2 == 1) ? fx + fw + 1 - len : fx - 1;
					Gfx.fill(g, xx, yy, len, 1, CHIP);
				}
			}
		}
	}

	public static Cracks cracks(long seed, int w, int h) {
		return new Cracks(seed, Math.max(2, w), Math.max(2, h));
	}

	// ------------------------------------------------------------------ falling plastic bits

	private static final class Bit {
		float x, y, vx, vy;
		int size, color;
		long born, delay;
	}

	private static final List<Bit> BITS = new ArrayList<>();
	private static final Random RND = new Random();

	/** A few small plastic bits fall from the bottom edge of a key and fade. */
	public static void crumble(int x, int y, int w) {
		if (!motion()) return;
		int[] cols = {0xFF2A2D33, 0xFF3A3E45, 0xFF1F2227, 0xFF30343B};
		long now = System.currentTimeMillis();
		int n = 3 + RND.nextInt(4);
		for (int i = 0; i < n && BITS.size() < 80; i++) {
			Bit b = new Bit();
			b.x = x + 2 + RND.nextInt(Math.max(1, w - 4));
			b.y = y;
			b.vx = (RND.nextFloat() - 0.5f) * 14f;
			b.vy = 4f + RND.nextFloat() * 6f;
			b.size = 1 + RND.nextInt(2);
			b.color = cols[RND.nextInt(cols.length)];
			b.born = now;
			b.delay = RND.nextInt(120);
			BITS.add(b);
		}
	}

	/** Called by KScreen after everything else (pixel steps, 0.7 s, fading). */
	public static void drawBits(DrawContext g) {
		if (BITS.isEmpty()) return;
		long now = System.currentTimeMillis();
		BITS.removeIf(b -> now - b.born - b.delay > 700);
		for (Bit b : BITS) {
			float t = (now - b.born - b.delay) / 1000f;
			if (t < 0) continue;
			float step = Math.round(t * 12) / 12f; // whole pixel steps
			int px = Math.round(b.x + b.vx * step), py = Math.round(b.y + b.vy * step + 40 * step * step);
			int a = (int) (255 * (1 - t / 0.7f));
			Gfx.fill(g, px, py, b.size, b.size, (Math.max(0, a) << 24) | (b.color & 0xFFFFFF));
		}
	}

	// ------------------------------------------------------------------ sounds

	private static long downAt, lastCrack, lastNotch;
	private static float downPitch = 1;

	private static void sound(String kind, float pitch, float volume) {
		if (!UiSettings.sounds) return;
		dev.pox.poxprinter.core.PoxUi.sound(kind, pitch, volume);
	}

	/** Pressing a key: a little higher or lower each time. Many presses in a row start the concert. */
	public static void press() {
		downAt = System.currentTimeMillis();
		downPitch = dev.pox.poxprinter.core.PoxUi.vary(1f, 0.12f);
		sound("press", downPitch, 1f);
		if (PRESSES.hit(20, 15_000) && eggs() && SHOW_AT == 0) startShow();
	}

	/** Letting go after holding a key (none after a quick tap): very quiet. */
	public static void release() {
		if (System.currentTimeMillis() - downAt < 90) return;
		sound("release", downPitch, 0.35f);
	}

	/** Mouse over something you can use. */
	public static void hover() {
		if (!UiSettings.hoverSounds) return;
		sound("hover", dev.pox.poxprinter.core.PoxUi.vary(1f, 0.15f), 1f);
	}

	/** Switch on (higher) / off (lower). */
	public static void toggle(boolean on) {
		downAt = System.currentTimeMillis();
		downPitch = dev.pox.poxprinter.core.PoxUi.vary(on ? 1.25f : 0.8f, 0.08f);
		sound(on ? "on" : "off", downPitch, 1f);
	}

	/** Red keys: deeper. */
	public static void danger() {
		downAt = System.currentTimeMillis();
		downPitch = dev.pox.poxprinter.core.PoxUi.vary(1f, 0.08f);
		sound("danger", downPitch, 1f);
	}

	/** Pressing a key that is already pressed in: a dull "tock". */
	public static void blocked() {
		sound("blocked", dev.pox.poxprinter.core.PoxUi.vary(1f, 0.05f), 1f);
	}

	/** Clicking a broken key: brittle. */
	public static void broken() {
		sound("broken", dev.pox.poxprinter.core.PoxUi.vary(1f, 0.1f), 1f);
	}

	/** Keys break (once for all keys breaking at the same moment). */
	public static void crack() {
		long now = System.currentTimeMillis();
		if (now - lastCrack < 250) return;
		lastCrack = now;
		sound("crack", dev.pox.poxprinter.core.PoxUi.vary(1f, 0.1f), 0.8f);
	}

	/** A key mends itself. */
	public static void repair() {
		sound("repair", dev.pox.poxprinter.core.PoxUi.vary(1f, 0.05f), 0.8f);
	}

	/** One notch of a slider: higher further right, at most ~20 per second, quieter when dragged fast. */
	public static void notch(double t) {
		long now = System.currentTimeMillis(), dt = now - lastNotch;
		if (dt < 45) return;
		lastNotch = now;
		sound("notch", 0.7f + (float) t * 0.8f, dt < 120 ? 0.5f : 1f);
	}

	public static void egg(String kind) {
		sound(kind, dev.pox.poxprinter.core.PoxUi.vary(1f, 0.06f), 1f);
	}

	// ------------------------------------------------------------------ easter eggs

	public static boolean eggs() {
		return dev.pox.poxprinter.core.PoxUi.easterEggs();
	}

	/** Counts events; hit() is true once n of them came within the time window (then it starts over). */
	public static final class Burst {
		private final long[] times = new long[64];
		private int n;

		public boolean hit(int count, long window) {
			long now = System.currentTimeMillis();
			times[n++ % times.length] = now;
			int c = 0;
			for (long t : times) if (t != 0 && now - t <= window) c++;
			if (c >= count) {
				java.util.Arrays.fill(times, 0);
				return true;
			}
			return false;
		}
	}

	private static final Burst PRESSES = new Burst();

	/** Flying things (the lever head): a raised box under gravity, gone after life ms. */
	private static final class Fly {
		float x, y, vx, vy;
		int w, h, face, border, edge;
		long born, life;
	}

	private static final List<Fly> FLIES = new ArrayList<>();

	public static void fling(int x, int y, int w, int h, int face, int border, int edge) {
		Fly f = new Fly();
		f.x = x;
		f.y = y;
		f.vx = (RND.nextBoolean() ? 1 : -1) * (40 + RND.nextInt(60));
		f.vy = -120 - RND.nextInt(60);
		f.w = w;
		f.h = h;
		f.face = face;
		f.border = border;
		f.edge = edge;
		f.born = System.currentTimeMillis();
		f.life = 1500;
		FLIES.add(f);
	}

	/** A few yellow and white pixels jumping around a key (electric shock). */
	public static void sparks(DrawContext g, int x, int y, int w, int h) {
		for (int i = 0; i < 7; i++) {
			int px = x - 2 + RND.nextInt(w + 4), py = y - 2 + RND.nextInt(h + 4);
			Gfx.fill(g, px, py, 1, 1, RND.nextBoolean() ? 0xFFF5D90B : 0xFFFFFFFF);
		}
	}

	/** Morse "POX" on lamps that are off, now and then (decided when a screen opens). */
	private static long morseFrom;

	/** KScreen.init (also on resize and rebuild): a running concert goes on on the same screen, stops on another. */
	public static void screenOpened(Object screen) {
		if (screen != currentScreen) morseFrom = eggs() && RND.nextInt(20) == 0 ? System.currentTimeMillis() + 600 : 0;
		currentScreen = screen;
		if (SHOW_AT != 0 && screen != showScreen) SHOW_AT = 0;
	}

	private static final String MORSE = ".--. --- -..-"; // P O X

	static boolean morseOn() {
		if (morseFrom == 0) return false;
		long t = (System.currentTimeMillis() - morseFrom) / 110; // time unit
		if (t < 0) return false;
		long u = 0;
		for (char ch : MORSE.toCharArray()) {
			if (ch == ' ') {
				u += 2; // + the gap after the last sign = 3
				continue;
			}
			int len = ch == '.' ? 1 : 3;
			if (t < u + len) return true;
			u += len + 1;
			if (t < u) return false;
		}
		if (t > u + 30) morseFrom = 0;
		return false;
	}

	// ---- the concert: keys with wings fly in and play Beethoven's Moonlight Sonata, 1st movement (1801, public
	// domain, notes from the shared code). It only ends with its screen: another screen, or the menu closed.

	private static long SHOW_AT, lastShowDraw;
	private static Object showScreen;
	private static int showNext;
	private static final String[] NAMES = {"C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"};
	private static final long TICK = 75, IN = 1200; // 1/48 whole note = 75 ms (a whole note 3.6 s)
	private static final long[] keyHit = new long[12];
	private static final int[] keyVoice = new int[12];
	private static final float[][] from = new float[12][2];

	static void startShow() {
		if (dev.pox.poxprinter.core.PoxUi.moonlightVoices().length == 0) return;
		SHOW_AT = System.currentTimeMillis();
		lastShowDraw = SHOW_AT;
		showScreen = currentScreen;
		showNext = 0;
		java.util.Arrays.fill(keyHit, 0);
		for (float[] f : from) {
			f[0] = RND.nextBoolean() ? -0.15f : 1.15f;
			f[1] = RND.nextFloat();
		}
	}

	private static Object currentScreen;

	private static void drawShow(DrawContext g, int sw, int sh) {
		long now = System.currentTimeMillis();
		long stall = now - lastShowDraw;
		if (stall > 8000) { // the menu was closed in between
			SHOW_AT = 0;
			return;
		}
		// 3.10.2: a hitch of the game (loading, garbage collection) pauses the music instead of skipping or bunching
		// notes: the concert's clock waits for the frames
		if (stall > 150) SHOW_AT += stall - 50;
		lastShowDraw = now;
		long t = now - SHOW_AT;
		int[] m = dev.pox.poxprinter.core.PoxUi.moonlightVoices();
		int played = 0;
		while (showNext < m.length / 3 && t >= IN + m[showNext * 3] * TICK) {
			int midi = m[showNext * 3 + 1], voice = m[showNext * 3 + 2];
			if (played++ < 10) orchestra(m[showNext * 3], midi, voice); // never a flood after a stall
			keyHit[Math.floorMod(midi, 12)] = now;
			keyVoice[Math.floorMod(midi, 12)] = voice;
			showNext++;
		}
		long end = IN + (long) m[m.length - 3] * TICK + 1500, out = 1000;
		if (t > end + out) {
			SHOW_AT = 0;
			return;
		}
		int n = NAMES.length, kw = 24, kh = 16, gap = Math.max(8, Math.min(16, (sw - 20 - n * kw) / (n - 1)));
		int total = n * kw + (n - 1) * gap;
		int x0 = (sw - total) / 2, y0 = sh / 6;
		for (int k = 0; k < n; k++) {
			float tx = x0 + k * (kw + gap), ty = y0 + (NAMES[k].length() > 1 ? 0 : 8) + (float) Math.sin(now / 300.0 + k) * 2;
			float fx = from[k][0] * sw, fy = from[k][1] * sh;
			float p, x, y;
			if (t < IN) {
				p = Math.min(1, Math.max(0, (t - k * 50) / (float) (IN - 300)));
				p = 1 - (1 - p) * (1 - p);
				x = fx + (tx - fx) * p;
				y = fy + (ty - fy) * p;
			} else if (t > end) {
				p = Math.max(0, Math.min(1, (t - end - k * 40) / (float) out));
				x = tx + (k < n / 2 ? -1 : 1) * p * p * sw * 0.7f;
				y = ty - p * p * sh * 0.6f;
			} else {
				x = tx;
				y = ty;
			}
			drawWingedKey(g, Math.round(x), Math.round(y), kw, kh, NAMES[k], now - keyHit[k] < 140 ? keyVoice[k] : -1, now, k);
		}
	}

	/**
	 * The orchestra, many instruments at once: bass with didgeridoo below and a guitar octave above, a soft drum on
	 * every bar; the triplets on harp with electric piano, a guitar on each group and a quiet hat on the beat; the
	 * melody on flute with xylophone, and bell and chime an octave higher.
	 */
	private static void orchestra(int tick, int midi, int voice) {
		// main instruments always; the extra ones only while Minecraft has sound channels to spare (about 70 sounds
		// in the last 1.5 s), so nothing is cut off when the game is loud too
		if (voice == 0) {
			dev.pox.poxprinter.core.PoxUi.note(midi, midi < 54 ? "bass" : "guitar", 0.55f);
			if (midi <= 47 && room()) dev.pox.poxprinter.core.PoxUi.note(midi, "didgeridoo", 0.3f);
			if (room()) dev.pox.poxprinter.core.PoxUi.note(midi + 12, "guitar", 0.22f);
			if (tick % 48 == 0 && midi < 54 && room()) dev.pox.poxprinter.core.PoxUi.note(54, "basedrum", 0.35f);
		} else if (voice == 1) {
			dev.pox.poxprinter.core.PoxUi.note(midi, "harp", 0.4f);
			if (room()) dev.pox.poxprinter.core.PoxUi.note(midi, "pling", 0.16f);
			if (tick % 12 == 0 && room()) {
				dev.pox.poxprinter.core.PoxUi.note(midi - 12, "guitar", 0.2f);
				dev.pox.poxprinter.core.PoxUi.note(66, "hat", 0.06f);
			}
		} else {
			dev.pox.poxprinter.core.PoxUi.note(midi, midi >= 66 ? "flute" : "guitar", 0.8f);
			if (room()) dev.pox.poxprinter.core.PoxUi.note(midi, "iron_xylophone", 0.2f);
			if (room()) dev.pox.poxprinter.core.PoxUi.note(midi + 12, "bell", 0.18f);
			if (room()) dev.pox.poxprinter.core.PoxUi.note(midi + 12, "chime", 0.1f);
		}
	}

	private static final long[] SOUNDS_AT = new long[70];
	private static int soundsN;

	private static boolean room() {
		long now = System.currentTimeMillis();
		int i = soundsN % SOUNDS_AT.length;
		if (now - SOUNDS_AT[i] < 1500) return false; // the 70th sound back is younger than 1.5 s
		SOUNDS_AT[i] = now;
		soundsN++;
		return true;
	}

	private static void drawWingedKey(DrawContext g, int x, int y, int w, int h, String name, int voice, long now, int k) {
		boolean down = voice >= 0;
		boolean up = ((now / 110) + k) % 2 == 0;
		int wc = 0xFFE6E8EB, wd = 0xFFA3A9B2;
		for (int side = 0; side < 2; side++) {
			int ox = side == 0 ? x - 1 : x + w - 1, dir = side == 0 ? -1 : 1;
			for (int i = 0; i < 4; i++) {
				int len = 7 - i * 2, wy = up ? y + 2 - i : y + 4 + i;
				int wx = dir < 0 ? ox - len : ox + 1;
				Gfx.fill(g, wx, wy, len, 1, i == 0 ? wc : wd);
			}
		}
		int fy = down ? y + 2 : y;
		if (!down) Gfx.box(g, x + 1, y + 2, w - 1, h - 2, KEY_EDGE, KEY_EDGE);
		// colour of the instrument that plays: bass purple, harp blue, melody (flute) orange
		int face = !down ? Theme.PANEL_LIGHT : voice == 0 ? 0xFF4A2370 : voice == 2 ? 0xFF6B4208 : Theme.SELECTED;
		int border = !down ? Theme.PANEL_BORDER : voice == 0 ? 0xFFA855F7 : voice == 2 ? Theme.CONFLICT : Theme.ACCENT;
		Gfx.box(g, x, fy, w - 1, h - 2, face, border);
		Gfx.textCentered(g, name, x + (w - 1) / 2, fy + (h - 2 - 8) / 2 + 1, down ? Theme.WHITE : Theme.TEXT);
	}

	/** Bits, flying lever heads and the concert, drawn by KScreen after everything else. */
	public static void drawOverlay(DrawContext g, int sw, int sh) {
		drawBits(g);
		if (!FLIES.isEmpty()) {
			long now = System.currentTimeMillis();
			FLIES.removeIf(f -> now - f.born > f.life);
			for (Fly f : FLIES) {
				float s = (now - f.born) / 1000f;
				int x = Math.round(f.x + f.vx * s), y = Math.round(f.y + f.vy * s + 300 * s * s);
				raised(g, x, y, f.w, f.h, 1, 1, f.face, f.border, f.edge);
			}
		}
		if (SHOW_AT != 0) drawShow(g, sw, sh);
	}
}
