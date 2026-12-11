package dev.pox.poxmap.screen;

import dev.pox.poxmap.data.Waypoints;
import dev.pox.poxmap.scroll.Ink;
import dev.pox.poxmap.scroll.Look;
import dev.pox.poxmap.scroll.Quad;
import dev.pox.poxmap.ui.Gfx;
import dev.pox.poxmap.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import org.lwjgl.glfw.GLFW;
import dev.pox.poxmap.core.PoxClippings;

import java.util.ArrayList;
import java.util.List;

/**
 * Cutting a piece out of the map for another mod that keeps it (the shared {@link PoxClippings}, e.g. PoxJournal's
 * atlas): the view turns to look straight down, the player drags a frame (outside it the map gets darker; the
 * corners can be pulled, the frame moved), then the scissors run round the dashed line, the piece lifts off and
 * flies down out of the map, and the receiving mod takes over.
 */
final class Cutter {
	private final MapScreen screen;
	boolean active;
	/** 0 marking the piece, 1 cut wanted (taken from the next drawn map), 2 the scissors and the flight. */
	private int phase;
	private float x0, y0, x1, y1;
	private int drag = -1;
	private double downX, downY;
	private float sx0, sy0, sx1, sy1;
	private double oldYaw, oldPitch;
	private long cutAt;
	private Identifier pieceTex;
	private PoxClippings.Clipping clip;
	private final List<float[]> buttons = new ArrayList<>();
	private final List<Runnable> buttonRuns = new ArrayList<>();
	private int snips;

	Cutter(MapScreen screen) {
		this.screen = screen;
	}

	static boolean available() {
		return PoxClippings.available();
	}

	static String label() {
		String l = PoxClippings.label();
		return l == null ? "the journal" : l;
	}

	/** Starts marking: the view looks straight down, north up; a frame in the middle. */
	void enter() {
		if (screen.view == null) return;
		active = true;
		phase = 0;
		oldYaw = MapScreen.want.yaw;
		oldPitch = MapScreen.want.pitch;
		MapScreen.want.yaw = 0;
		MapScreen.want.pitch = MapScreen.MAX_PITCH;
		var v = screen.view;
		float w = v.w * 0.5f, h = v.h * 0.5f;
		x0 = v.x + (v.w - w) / 2f;
		y0 = v.y + (v.h - h) / 2f;
		x1 = x0 + w;
		y1 = y0 + h;
		sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.2f);
	}

	void cancel() {
		active = false;
		phase = 0;
		MapScreen.want.yaw = oldYaw;
		MapScreen.want.pitch = oldPitch;
		freeTex();
	}

	private void freeTex() {
		if (pieceTex != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(pieceTex);
		pieceTex = null;
	}

	/** The whole map view as the piece. */
	void wholeView() {
		var v = screen.view;
		x0 = v.x + 2;
		y0 = v.y + 2;
		x1 = v.x + v.w - 2;
		y1 = v.y + v.h - 2;
		cut();
	}

	void cut() {
		if (x1 - x0 < 12 || y1 - y0 < 12) return;
		phase = 1;
	}

	boolean wantsCapture() {
		return active && phase == 1;
	}

	// ------------------------------------------------------------------ taking the piece (called while the map is drawn)

	/** The map is drawn (no marks yet): the piece is read from the screen. */
	void capture(DrawContext g, MapScreen.MapView v) {
		phase = 2;
		cutAt = System.currentTimeMillis();
		snips = 0;
		try {
			g.draw();
			MinecraftClient mc = MinecraftClient.getInstance();
			double sf = mc.getWindow().getScaleFactor();
			NativeImage full = ScreenshotRecorder.takeScreenshot(mc.getFramebuffer());
			int px = (int) Math.round(x0 * sf), py = (int) Math.round(y0 * sf);
			int pw = Math.min(full.getWidth() - px, (int) Math.round((x1 - x0) * sf)), ph = Math.min(full.getHeight() - py, (int) Math.round((y1 - y0) * sf));
			if (pw < 8 || ph < 8) {
				full.close();
				cancel();
				return;
			}
			int ow = Math.min(pw, 900), oh = Math.max(1, ph * ow / pw);
			NativeImage crop = new NativeImage(ow, oh, false);
			full.resizeSubRectTo(px, py, pw, ph, crop);
			full.close();
			byte[] png = crop.getBytes();
			// what area of the world it shows, and the pins on it
			double[] a = world(v, x0, y0), b = world(v, x1, y1);
			String dim = mc.world == null ? "" : mc.world.getRegistryKey().getValue().toString();
			int ax = (int) Math.floor(Math.min(a[0], b[0])), az = (int) Math.floor(Math.min(a[1], b[1]));
			int bx = (int) Math.ceil(Math.max(a[0], b[0])), bz = (int) Math.ceil(Math.max(a[1], b[1]));
			List<PoxClippings.Mark> marks = new ArrayList<>();
			for (Waypoints.Shown s : Waypoints.shown(dim)) {
				if (!s.wp().visible || s.x() < ax || s.x() > bx || s.z() < az || s.z() > bz) continue;
				marks.add(new PoxClippings.Mark(s.wp().name, s.x(), s.y(), s.z(), s.wp().color & 0xFFFFFF));
			}
			clip = new PoxClippings.Clipping("poxmap", null, dim, ax, az, bx, bz, png, marks);
			NativeImageBackedTexture t = new NativeImageBackedTexture(crop);
			pieceTex = Identifier.of("poxmap", "cut/" + System.nanoTime());
			mc.getTextureManager().registerTexture(pieceTex, t);
			t.setFilter(true, false);
		} catch (Exception e) {
			dev.pox.poxmap.PoxMap.LOG.warn("PoxMap: could not cut the piece out", e);
			cancel();
		}
	}

	/** GUI point -> world x, z (the view looks straight down at the target's height). */
	private static double[] world(MapScreen.MapView v, double gx, double gy) {
		MapScreen.Cam c = MapScreen.cam;
		double[] p0 = v.project(c.tx, c.ty, c.tz), px = v.project(c.tx + 1, c.ty, c.tz), pz = v.project(c.tx, c.ty, c.tz + 1);
		double ax = px[0] - p0[0], ay = px[1] - p0[1], bx = pz[0] - p0[0], by = pz[1] - p0[1];
		double det = ax * by - bx * ay;
		if (Math.abs(det) < 1e-9) return new double[] {c.tx, c.tz};
		double rx = gx - p0[0], ry = gy - p0[1];
		double dx = (rx * by - bx * ry) / det, dz = (ax * ry - rx * ay) / det;
		return new double[] {c.tx + dx, c.tz + dz};
	}

	// ------------------------------------------------------------------ drawing

	void draw(DrawContext g, int mx, int my, Look ink) {
		if (!active || screen.view == null) return;
		var v = screen.view;
		var m = g.getMatrices();
		m.push();
		m.translate(0, 0, 250);
		long now = System.currentTimeMillis();
		if (phase == 2) {
			drawCut(g, v, frozen >= 0 ? frozen : now - cutAt, ink);
			m.pop();
			return;
		}
		// outside the frame the map is darker
		int dark = 0x88000000;
		Quad.fill(g, v.x, v.y, v.x + v.w, v.y, v.x + v.w, y0, v.x, y0, dark);
		Quad.fill(g, v.x, y1, v.x + v.w, y1, v.x + v.w, v.y + v.h, v.x, v.y + v.h, dark);
		Quad.fill(g, v.x, y0, x0, y0, x0, y1, v.x, y1, dark);
		Quad.fill(g, x1, y0, v.x + v.w, y0, v.x + v.w, y1, x1, y1, dark);
		int lineC = ink != null ? ink.ink() : 0xFFFFFFFF;
		dashed(g, x0, y0, x1, y0, lineC, 0, 1);
		dashed(g, x1, y0, x1, y1, lineC, 0, 1);
		dashed(g, x1, y1, x0, y1, lineC, 0, 1);
		dashed(g, x0, y1, x0, y0, lineC, 0, 1);
		for (float[] c : corners()) {
			boolean hv = Math.abs(mx - c[0]) < 6 && Math.abs(my - c[1]) < 6;
			int col = ink != null ? (hv ? ink.redInk() : ink.ink()) : (hv ? Theme.ACCENT : 0xFFFFFFFF);
			Quad.fill(g, c[0] - 3, c[1] - 3, c[0] + 3, c[1] - 3, c[0] + 3, c[1] + 3, c[0] - 3, c[1] + 3, col);
		}
		// the scissors wait at the top left corner (on a light spot in the plain dark window)
		if (ink == null) Gfx.box(g, (int) x0 - 24, (int) y0 - 30, 38, 38, 0xEEE6E8EB, Theme.PANEL_BORDER);
		Quad.rect(g, Identifier.of("poxmap", "textures/gui/scissors.png"), x0 - 22, y0 - 28, 34, 34, 0, 0, 0.5f, 1, 0xFFFFFFFF);
		// size of the piece in blocks
		double[] a = world(v, x0, y0), b = world(v, x1, y1);
		String size = Math.round(Math.abs(b[0] - a[0])) + " x " + Math.round(Math.abs(b[1] - a[1])) + " blocks";
		if (ink != null) Ink.draw(g, size, ink.small(), x1 - Ink.width(size, ink.small()), y1 + 3, 0xFFE6D3A8);
		else Gfx.textRight(g, size, (int) x1, (int) y1 + 3, Theme.TEXT);
		drawBar(g, v, mx, my, ink);
		m.pop();
	}

	private List<float[]> corners() {
		return List.of(new float[] {x0, y0}, new float[] {x1, y0}, new float[] {x1, y1}, new float[] {x0, y1});
	}

	/** A dashed line; part 0..cut of it already cut (solid). */
	private static void dashed(DrawContext g, float ax, float ay, float bx, float by, int col, float cutFrom, float cutTo) {
		float len = (float) Math.hypot(bx - ax, by - ay);
		if (len < 1) return;
		float dx = (bx - ax) / len, dy = (by - ay) / len;
		for (float d = 0; d < len; d += 6) {
			float e = Math.min(len, d + 3.5f);
			line(g, ax + dx * d, ay + dy * d, ax + dx * e, ay + dy * e, 1f, col);
		}
	}

	private static void line(DrawContext g, float x0, float y0, float x1, float y1, float w, int c) {
		float dx = x1 - x0, dy = y1 - y0, l = (float) Math.sqrt(dx * dx + dy * dy);
		if (l < 0.01f) return;
		float nx = -dy / l * w / 2, ny = dx / l * w / 2;
		Quad.fill(g, x0 + nx, y0 + ny, x1 + nx, y1 + ny, x1 - nx, y1 - ny, x0 - nx, y0 - ny, c);
	}

	private void drawBar(DrawContext g, MapScreen.MapView v, int mx, int my, Look ink) {
		buttons.clear();
		buttonRuns.clear();
		String head = "Cut out for " + label() + ": drag over the map to mark the piece";
		String[] labels = {"cut it out", "the whole view", "cancel"};
		Runnable[] runs = {this::cut, this::wholeView, this::cancel};
		int w = 0;
		if (ink != null) {
			int lw = 0;
			for (String l : labels) lw += Ink.width(l, ink.italic()) + 14;
			w = Math.max(Ink.width(head, ink.body()) + 20, lw + 10);
			float bx = v.x + (v.w - w) / 2f, by = v.y + v.h - 40;
			Quad.rect(g, ink.tex("slip"), bx + 2, by + 3, w, 32, 0x55000000);
			Quad.rect(g, ink.tex("slip"), bx, by, w, 32, 0xFFFFFFFF);
			Ink.draw(g, head, ink.body(), bx + 10, by + 5, ink.ink());
			float lx = bx + 10;
			for (int i = 0; i < labels.length; i++) {
				int tw = Ink.width(labels[i], ink.italic());
				boolean hv = mx >= lx && mx < lx + tw && my >= by + 17 && my < by + 29;
				int c = i == 0 ? ink.redInk() : ink.ink();
				Ink.draw(g, labels[i], ink.italic(), lx, by + 18, hv ? ink.redInk() : c);
				Ink.underline(g, lx, by + 27, tw, Quad.alpha(c, hv ? 0.9f : 0.35f));
				buttons.add(new float[] {lx, by + 16, tw, 13});
				buttonRuns.add(runs[i]);
				lx += tw + 14;
			}
		} else {
			int lw = 0;
			for (String l : labels) lw += Gfx.width(l) + 16;
			w = Math.max(Gfx.width(head) + 16, lw + 8);
			int bx = (int) (v.x + (v.w - w) / 2f), by = v.y + v.h - 42;
			Gfx.box(g, bx, by, w, 36, Theme.PANEL, Theme.PANEL_BORDER);
			Gfx.text(g, head, bx + 8, by + 5, Theme.TEXT);
			int lx = bx + 8;
			for (int i = 0; i < labels.length; i++) {
				int tw = Gfx.width(labels[i]) + 10;
				boolean hv = mx >= lx && mx < lx + tw && my >= by + 17 && my < by + 33;
				Gfx.box(g, lx, by + 17, tw, 15, i == 0 ? (hv ? Theme.ACCENT : Theme.SELECTED) : (hv ? Theme.ROW_HOVER : Theme.PANEL_LIGHT),
					i == 0 ? Theme.ACCENT : Theme.PANEL_BORDER);
				Gfx.text(g, labels[i], lx + 5, by + 21, Theme.TEXT);
				buttons.add(new float[] {lx, by + 17, tw, 15});
				buttonRuns.add(runs[i]);
				lx += tw + 6;
			}
		}
	}

	/** The scissors round the frame, then the piece lifts and flies down out of the map. */
	private void drawCut(DrawContext g, MapScreen.MapView v, long t, Look ink) {
		float per = 2 * ((x1 - x0) + (y1 - y0));
		float run = Math.min(1, t / 620f);
		int lineC = ink != null ? ink.ink() : 0xFFFFFFFF;
		int dark = 0x88000000;
		float lift = Math.max(0, Math.min(1, (t - 650) / 260f)), fly = Math.max(0, Math.min(1, (t - 950) / 520f));
		// the map round the piece: darker as the piece goes
		Quad.fill(g, v.x, v.y, v.x + v.w, v.y, v.x + v.w, v.y + v.h, v.x, v.y + v.h, Quad.alpha(0xFF000000, 0.15f + 0.4f * fly));
		if (lift <= 0) {
			Quad.fill(g, v.x, v.y, v.x + v.w, v.y, v.x + v.w, y0, v.x, y0, dark);
			Quad.fill(g, v.x, y1, v.x + v.w, y1, v.x + v.w, v.y + v.h, v.x, v.y + v.h, dark);
			Quad.fill(g, v.x, y0, x0, y0, x0, y1, v.x, y1, dark);
			Quad.fill(g, x1, y0, v.x + v.w, y0, v.x + v.w, y1, x1, y1, dark);
		}
		// the line: cut (solid) up to where the scissors are, dashed after
		float done = per * run;
		float[][] pts = {{x0, y0}, {x1, y0}, {x1, y1}, {x0, y1}, {x0, y0}};
		float acc = 0, scX = x0, scY = y0, ang = 0;
		for (int i = 0; i < 4; i++) {
			float ax = pts[i][0], ay = pts[i][1], bx = pts[i + 1][0], by = pts[i + 1][1];
			float len = (float) Math.hypot(bx - ax, by - ay);
			float cutHere = Math.max(0, Math.min(len, done - acc));
			if (cutHere > 0 && lift <= 0) line(g, ax, ay, ax + (bx - ax) * cutHere / len, ay + (by - ay) * cutHere / len, 1.2f, lineC);
			if (cutHere < len && lift <= 0) dashed(g, ax + (bx - ax) * cutHere / len, ay + (by - ay) * cutHere / len, bx, by, lineC, 0, 1);
			if (done >= acc && done <= acc + len) {
				scX = ax + (bx - ax) * cutHere / len;
				scY = ay + (by - ay) * cutHere / len;
				ang = (float) Math.atan2(by - ay, bx - ax);
			}
			acc += len;
		}
		// snip, snip
		int snip = (int) (run * 5);
		if (snip > snips && run < 1) {
			snips = snip;
			sound(SoundEvents.ENTITY_SHEEP_SHEAR, 1.2f + snip * 0.05f);
		}
		// the piece: lifts, turns a little, flies down
		if (lift > 0 && pieceTex != null) {
			float w = x1 - x0, h = y1 - y0;
			var m = g.getMatrices();
			m.push();
			float e = fly * fly;
			m.translate(x0 + w / 2, y0 + h / 2 + e * (screen.height + h), 0);
			m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-6 * lift - 14 * e));
			float sc = 1 + 0.06f * lift - 0.25f * e;
			m.scale(sc, sc, 1);
			float sh = 3 + 9 * lift;
			Quad.fill(g, -w / 2 + sh, -h / 2 + sh, w / 2 + sh, -h / 2 + sh, w / 2 + sh, h / 2 + sh, -w / 2 + sh, h / 2 + sh, 0x66000000);
			Quad.rect(g, pieceTex, -w / 2, -h / 2, w, h, 0xFFFFFFFF);
			m.pop();
		}
		if (run < 1) {
			var m = g.getMatrices();
			m.push();
			m.translate(scX, scY, 0);
			m.multiply(RotationAxis.POSITIVE_Z.rotation(ang + 0.6f));
			boolean open = (t / 90) % 2 == 0;
			if (ink == null) Quad.fill(g, -15, -24, 23, -24, 23, 14, -15, 14, 0xEEE6E8EB);
			Quad.rect(g, Identifier.of("poxmap", "textures/gui/scissors.png"), -13, -22, 34, 34, open ? 0 : 0.5f, 0, open ? 0.5f : 1, 1, 0xFFFFFFFF);
			m.pop();
		}
		if (t > 650 && t - 650 < 40 && lift < 0.2f && !lifted) {
			lifted = true;
			sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.4f);
		}
		if (t >= 1480) finish();
	}

	private boolean lifted;

	private void finish() {
		frozen = -1;
		PoxClippings.Clipping c = clip;
		clip = null;
		active = false;
		phase = 0;
		lifted = false;
		MapScreen.want.yaw = oldYaw;
		MapScreen.want.pitch = oldPitch;
		freeTex();
		if (c == null) return;
		net.minecraft.client.gui.screen.Screen before = MinecraftClient.getInstance().currentScreen;
		if (!PoxClippings.send(c)) screen.flash("Nothing took the piece.");
		else if (MinecraftClient.getInstance().currentScreen == before) screen.flash("Cut out for " + label() + ".");
	}

	// ------------------------------------------------------------------ input

	boolean click(double mx, double my, int button) {
		if (phase != 0) return true;
		for (int i = 0; i < buttons.size(); i++) {
			float[] b = buttons.get(i);
			if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) {
				buttonRuns.get(i).run();
				return true;
			}
		}
		if (button != 0) return true;
		var v = screen.view;
		downX = mx;
		downY = my;
		sx0 = x0;
		sy0 = y0;
		sx1 = x1;
		sy1 = y1;
		List<float[]> cs = corners();
		drag = -1;
		for (int i = 0; i < 4; i++) if (Math.abs(mx - cs.get(i)[0]) < 7 && Math.abs(my - cs.get(i)[1]) < 7) drag = 2 + i;
		if (drag < 0 && mx > x0 && mx < x1 && my > y0 && my < y1) drag = 1;
		if (drag < 0 && mx >= v.x && mx < v.x + v.w && my >= v.y && my < v.y + v.h) {
			drag = 0;
			x0 = x1 = (float) mx;
			y0 = y1 = (float) my;
		}
		return true;
	}

	boolean dragged(double mx, double my) {
		if (phase != 0 || drag < 0) return true;
		var v = screen.view;
		float cx = (float) Math.max(v.x, Math.min(v.x + v.w, mx)), cy = (float) Math.max(v.y, Math.min(v.y + v.h, my));
		float dx = (float) (mx - downX), dy = (float) (my - downY);
		switch (drag) {
			case 0 -> {
				x0 = (float) Math.min(downX, cx);
				x1 = (float) Math.max(downX, cx);
				y0 = (float) Math.min(downY, cy);
				y1 = (float) Math.max(downY, cy);
			}
			case 1 -> {
				float w = sx1 - sx0, h = sy1 - sy0;
				x0 = Math.max(v.x, Math.min(v.x + v.w - w, sx0 + dx));
				y0 = Math.max(v.y, Math.min(v.y + v.h - h, sy0 + dy));
				x1 = x0 + w;
				y1 = y0 + h;
			}
			case 2 -> {
				x0 = cx;
				y0 = cy;
			}
			case 3 -> {
				x1 = cx;
				y0 = cy;
			}
			case 4 -> {
				x1 = cx;
				y1 = cy;
			}
			case 5 -> {
				x0 = cx;
				y1 = cy;
			}
			default -> {
			}
		}
		return true;
	}

	boolean released() {
		if (drag >= 0) {
			float a = Math.min(x0, x1), b = Math.max(x0, x1), c = Math.min(y0, y1), d = Math.max(y0, y1);
			x0 = a;
			x1 = b;
			y0 = c;
			y1 = d;
			if (x1 - x0 < 12 || y1 - y0 < 12) {
				x0 = sx0;
				y0 = sy0;
				x1 = sx1;
				y1 = sy1;
			}
		}
		drag = -1;
		return true;
	}

	/** Enter cuts, Esc stops. */
	boolean key(int key) {
		if (key == GLFW.GLFW_KEY_ESCAPE) {
			if (phase == 0) cancel();
			return true;
		}
		if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && phase == 0) {
			cut();
			return true;
		}
		return phase != 0;
	}

	private static void sound(SoundEvent e, float pitch) {
		MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(e, pitch, 0.6f));
	}

	// ------------------------------------------------------------------ test bench

	/** Bench: mark this frame (GUI px) and cut. */
	void benchCut(float ax, float ay, float bx, float by) {
		if (!active) enter();
		x0 = ax;
		y0 = ay;
		x1 = bx;
		y1 = by;
		cut();
	}

	/** Bench: the cut stands at this moment (ms after the piece was read); 1480 and more finishes it. */
	void benchAt(long ms) {
		cutAt = System.currentTimeMillis() - ms;
		frozen = ms;
	}

	/** Bench: keeps the cut at the moment set (no running on with the real clock), -1 = runs. */
	long frozen = -1;

	void benchStart() {
		enter();
	}

	int benchPhase() {
		return active ? phase : -1;
	}
}
