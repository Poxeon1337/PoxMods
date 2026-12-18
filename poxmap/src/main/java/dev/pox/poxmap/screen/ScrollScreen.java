package dev.pox.poxmap.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.pox.poxmap.Config;
import dev.pox.poxmap.data.MapStore;
import dev.pox.poxmap.data.Waypoints;
import dev.pox.poxmap.render.MapRenderer;
import dev.pox.poxmap.scroll.Anim;
import dev.pox.poxmap.scroll.Arms;
import dev.pox.poxmap.scroll.Ink;
import dev.pox.poxmap.scroll.Look;
import dev.pox.poxmap.scroll.Quad;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Style;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The map as an old parchment scroll (owner 2026-11-29: exception from PoxUI for the map window, like PoxJournal).
 * Rolled up and tied first; the player's own hands open it sideways (the rollers turn and move apart). The 3D map is
 * drawn on it in ink; waypoints are map pins through a paper note with the name; a brass card compass lies on it and
 * points north as the view turns. Menus are in a small leather book the left hand brings in ({@link ScrollBook}).
 * Two looks (painted, pixel); animations, hands, speed and sounds can be switched in the book.
 */
public class ScrollScreen extends MapScreen {
	enum Phase { CLOSED, OPENING, OPEN, CLOSING }

	Phase phase = Phase.CLOSED;
	long phaseStart;
	final ScrollBook book = new ScrollBook(this);
	/** Clickable spots drawn this frame (topmost last). */
	final List<Hot> hots = new ArrayList<>();
	/** A small paper slip with choices (right click on the map). */
	Slip menu;
	/** Writing a name on a slip (new or renamed waypoint). */
	Edit edit;
	/** A pin being put in by the right hand. */
	Waypoints.Waypoint placing;
	long placeStart;
	String status = "";

	record Hot(float x, float y, float w, float h, Runnable run) {
		boolean over(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	static final class Slip {
		final float x, y;
		final List<String> labels = new ArrayList<>();
		final List<Runnable> runs = new ArrayList<>();
		final List<Boolean> red = new ArrayList<>();

		Slip(float x, float y) {
			this.x = x;
			this.y = y;
		}

		Slip item(String label, Runnable r) {
			labels.add(label);
			runs.add(r);
			red.add(false);
			return this;
		}

		Slip danger(String label, Runnable r) {
			item(label, r);
			red.set(red.size() - 1, true);
			return this;
		}
	}

	static final class Edit {
		final Waypoints.Waypoint wp;
		final boolean isNew;
		final StringBuilder text;

		Edit(Waypoints.Waypoint wp, boolean isNew) {
			this.wp = wp;
			this.isNew = isNew;
			this.text = new StringBuilder(wp.name == null ? "" : wp.name);
		}
	}

	public ScrollScreen(Screen parent) {
		super(parent);
		Config c = Config.get();
		if (c.startOpen || !c.scrollAnimations) phase = Phase.OPEN;
		phaseStart = Anim.now();
	}

	Look look() {
		return Config.get().look == 1 ? Look.PIXEL : Look.PAINTED;
	}

	// ------------------------------------------------------------------ layout

	/** Sizes of this frame (GUI px). */
	final class Geo {
		float rollW, knobH, paperW, paperH, top, cx, mapX, mapY, mapW, mapH;

		Geo() {
			rollW = Math.max(12, Math.min(26, height * 0.055f));
			knobH = rollW * 0.85f;
			paperH = height - 2 * (knobH + 8);
			paperW = Math.min(width - 2 * rollW - 24, paperH * 2.2f);
			top = (height - paperH) / 2;
			cx = width / 2f;
			float side = Math.max(10, paperH * 0.045f);
			mapX = cx - paperW / 2 + side;
			mapW = paperW - 2 * side;
			mapY = top + Math.max(26, paperH * 0.115f);
			mapH = paperH - (mapY - top) - Math.max(24, paperH * 0.1f);
		}
	}

	Geo geo;

	@Override
	protected void build() {
		initCamera();
		geo = new Geo();
		view = root.add(new MapView());
		view.bounds(Math.round(geo.mapX), Math.round(geo.mapY), Math.round(geo.mapW), Math.round(geo.mapH));
		// the ink comes from the calm colour look; the modern map is the look chosen in the settings
		MapRenderer.forceStyle = Config.get().inkMap ? 0 : -1;
	}

	@Override
	protected boolean inkLook() {
		return Config.get().inkMap;
	}

	@Override
	protected boolean fillBackground() {
		return false;
	}

	@Override
	protected float inkPixel() {
		return look() == Look.PIXEL ? 2 : 0;
	}

	// ------------------------------------------------------------------ animation

	float speed() {
		return Config.get().scrollSpeed;
	}

	boolean hands() {
		return Config.get().hands && client != null && client.player != null;
	}

	long openMs() {
		return Math.round((hands() ? 1700 : 1000) / speed());
	}

	/** How far the scroll is unrolled (0..1) and the animation's raw progress. */
	float openness() {
		float p = phaseProgress();
		return switch (phase) {
			case CLOSED -> 0;
			case OPEN -> 1;
			case OPENING -> Anim.inOut(Anim.phase(p, hands() ? 0.38f : 0.15f, hands() ? 0.86f : 1f));
			case CLOSING -> 1 - Anim.inOut(Anim.phase(p, hands() ? 0.14f : 0f, hands() ? 0.62f : 0.85f));
		};
	}

	float phaseProgress() {
		if (phase == Phase.OPEN || phase == Phase.CLOSED) return 1;
		return Anim.clamp((Anim.now() - phaseStart) / (float) openMs());
	}

	void startOpen() {
		if (phase != Phase.CLOSED) return;
		if (!Config.get().scrollAnimations) {
			phase = Phase.OPEN;
			return;
		}
		phase = Phase.OPENING;
		phaseStart = Anim.now();
		sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.7f);
	}

	@Override
	public void close() {
		if (phase == Phase.CLOSING) return;
		menu = null;
		edit = null;
		if (book.shown()) book.putAway(true);
		if (!Config.get().scrollAnimations || phase == Phase.CLOSED) {
			finish();
			return;
		}
		phase = Phase.CLOSING;
		phaseStart = Anim.now();
		sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.6f);
	}

	void finish() {
		MapRenderer.forceStyle = -1;
		MapRenderer.glassAlpha = 1f;
		client.setScreen(parent);
	}

	@Override
	public void removed() {
		MapRenderer.forceStyle = -1;
		MapRenderer.glassAlpha = 1f;
		super.removed();
	}

	void sound(SoundEvent e, float pitch) {
		if (!Config.get().scrollSounds || client == null) return;
		client.getSoundManager().play(PositionedSoundInstance.master(e, pitch, 0.5f));
	}

	// ------------------------------------------------------------------ drawing

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		if (geo == null) geo = new Geo();
		if (phase == Phase.OPENING && phaseProgress() >= 1) phase = Phase.OPEN;
		if (phase == Phase.CLOSING && phaseProgress() >= 1) {
			finish();
			return;
		}
		book.tick();
		hots.clear();
		// ink map: the panes faint (the glass is seen, the ink under it keeps its lines), their frames full
		MapRenderer.glassAlpha = Config.get().inkMap ? 0.3f : 1f;
		float t = openness();
		float rev = geo.paperW * t;
		// even rolled up a sliver is drawn, so the map pictures are being made while the scroll opens
		view.clipX0 = Math.min(geo.cx - 1, geo.cx - rev / 2 + 2);
		view.clipX1 = Math.max(geo.cx + 1, geo.cx + rev / 2 - 2);
		super.render(g, mx, my, delta);
	}

	@Override
	protected void renderContent(DrawContext g, int mx, int my, float delta) {
		Look lk = look();
		float t = openness(), rev = geo.paperW * t;
		float x0 = geo.cx - rev / 2;
		if (rev > 1) {
			// shadow under the sheet, the sheet (it does not slide: the middle part is shown), its curl at the rollers
			Quad.fill(g, x0 + 6, geo.top + 10, x0 + rev + 6, geo.top + 10, x0 + rev + 6, geo.top + geo.paperH + 10, x0 + 6, geo.top + geo.paperH + 10, 0x66000000);
			float u0 = 0.5f - t / 2, u1 = 0.5f + t / 2;
			Quad.rect(g, lk.tex("paper"), x0, geo.top, rev, geo.paperH, u0, 0, u1, 1, 0xFFFFFFFF);
			float curl = Math.min(rev / 2, geo.rollW * 0.9f);
			Quad.hshade(g, x0, geo.top + 2, curl, geo.paperH - 4, 0x66301808, 0x00301808);
			Quad.hshade(g, x0 + rev - curl, geo.top + 2, curl, geo.paperH - 4, 0x00301808, 0x66301808);
			g.enableScissor((int) Math.floor(x0), 0, (int) Math.ceil(x0 + rev), height);
			// title and the double frame round the map
			String title = dimName();
			float ts = lk.titleScale();
			int tw = Ink.width(title, lk.title());
			Ink.draw(g, title, lk.title(), geo.cx - tw * ts / 2, geo.top + (geo.mapY - geo.top) * 0.6f - 6 * ts, lk.ink(), ts);
			frame(g, geo.mapX - 4, geo.mapY - 4, geo.mapW + 8, geo.mapH + 8, 1.2f, lk.ink());
			frame(g, geo.mapX - 1.5f, geo.mapY - 1.5f, geo.mapW + 3, geo.mapH + 3, 0.6f, Quad.alpha(lk.ink(), 0.7f));
			g.disableScissor();
		}
	}

	String dimName() {
		if (client == null || client.world == null) return "";
		String n = MapScreen.dimName(client.world.getRegistryKey().getValue().toString());
		return n.startsWith("The ") ? n : "The " + n;
	}

	static void frame(DrawContext g, float x, float y, float w, float h, float lw, int c) {
		Quad.fill(g, x, y, x + w, y, x + w, y + lw, x, y + lw, c);
		Quad.fill(g, x, y + h - lw, x + w, y + h - lw, x + w, y + h, x, y + h, c);
		Quad.fill(g, x, y, x + lw, y, x + lw, y + h, x, y + h, c);
		Quad.fill(g, x + w - lw, y, x + w, y, x + w, y + h, x + w - lw, y + h, c);
	}

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		Look lk = look();
		float t = openness(), rev = geo.paperW * t;
		float x0 = geo.cx - rev / 2;
		if (rev > 1) {
			g.enableScissor((int) Math.floor(x0), 0, (int) Math.ceil(x0 + rev), height);
			drawCompassOnPaper(g, lk, mx, my);
			// where the mouse points, in pencil under the map
			if (phase == Phase.OPEN && view.over(mx, my) && !view.dragging && menu == null && edit == null) {
				double[] p = view.pick(mx, my);
				status = p == null ? "" : "x " + (int) Math.floor(p[0]) + "   y " + (int) Math.round(p[1]) + "   z " + (int) Math.floor(p[2]);
			}
			if (!status.isEmpty()) Ink.draw(g, status, lk.hand(), geo.mapX + 4, geo.mapY + geo.mapH + 9, Quad.alpha(lk.faded(), 0.9f));
			// 1.13.0: how well the seed fits the land seen, in pencil on the right
			if (dev.pox.poxmap.seed.Seeds.seed() != null && Config.get().seedCheck && (Config.get().seedBiomes || Config.get().seedStructures)) {
				int fit = dev.pox.poxmap.seed.Seeds.fitPercent();
				String st = fit < 0 ? "seed known - still checking it against the land" : "seed known - fits the land I saw: " + fit + " in 100";
				int sw = Ink.width(st, lk.hand());
				Ink.draw(g, st, lk.hand(), geo.mapX + geo.mapW - sw - 4, geo.mapY + geo.mapH + 9, Quad.alpha(lk.faded(), 0.9f));
			}
			g.disableScissor();
		}
		drawRolls(g, lk, x0, rev, t);
		drawHandsForScroll(g);
		if (phase == Phase.CLOSED) {
			String hint = "click to open";
			int w = Ink.width(hint, lk.italic());
			Ink.draw(g, hint, lk.italic(), geo.cx - w / 2f, geo.top + geo.paperH + geo.knobH + 2, 0xCCE6D3A8);
			hots.add(new Hot(geo.cx - geo.rollW * 2.2f, geo.top - geo.knobH, geo.rollW * 4.4f, geo.paperH + 2 * geo.knobH, this::startOpen));
		}
		if (phase == Phase.OPEN || book.shown()) book.render(g, lk, mx, my);
		drawPlacingHand(g, lk);
		cutter.draw(g, mx, my, lk);
		if (menu != null) drawMenu(g, lk, mx, my);
		if (edit != null) drawEdit(g, lk);
		if (phase == Phase.OPEN && !book.shown() && menu == null && edit == null && !cutter.active) {
			String hint = "drag: turn    right drag: move    right click: notes    B: book    wheel: zoom";
			Ink.draw(g, hint, lk.small(), 90, height - 10, 0x99E6D3A8);
		}
	}

	/** Rollers (rolled paper round a rod with turned knobs) at both sides of the unrolled part; the cord when closed. */
	void drawRolls(DrawContext g, Look lk, float x0, float rev, float t) {
		float rw = geo.rollW;
		float lx = x0 - rw + Math.min(2, rev), rx = x0 + rev - Math.min(2, rev);
		// the rolls get thinner as paper comes off them
		float thick = 1 - 0.25f * t;
		for (int side = 0; side < 2; side++) {
			float w = rw * thick;
			float x = side == 0 ? lx + (rw - w) : rx;
			float y0 = geo.top + 4, y1 = geo.top + geo.paperH - 4;
			Quad.fill(g, x + 5, y0 + 6, x + w + 5, y0 + 6, x + w + 5, y1 + 8, x + 5, y1 + 8, 0x55000000);
			// rolled paper turns while it unrolls: the texture slides along the roll's width a little
			float spin = (side == 0 ? 1 : -1) * t * 0.35f;
			Quad.rect(g, lk.tex("roll"), x, y0, w, y1 - y0, 0, spin, 1, spin + 1, 0xFFFFFFFF);
			float eh = w * 0.34f;
			Quad.rect(g, lk.tex("roll_end"), x, y0 - eh / 2, w, eh, 0xFFFFFFFF);
			Quad.rect(g, lk.tex("roll_end"), x, y1 - eh / 2, w, eh, 0xFFFFFFFF);
			float kw = rw * 0.78f, kh = geo.knobH;
			float kx = x + w / 2 - kw / 2;
			Quad.rect(g, lk.tex("knob"), kx, y0 - eh / 2 - kh + 2, kw, kh, 0xFFFFFFFF);
			Quad.rect(g, lk.tex("knob"), kx, y1 + eh / 2 - 2, kw, kh, 0, 1, 1, 0, 0xFFFFFFFF);
		}
		// leather cord round the closed rolls: slips off when opening, put back when closing
		float cordA = phase == Phase.CLOSED ? 1 : phase == Phase.OPENING ? 1 - Anim.phase(phaseProgress(), hands() ? 0.22f : 0f, hands() ? 0.36f : 0.15f)
			: phase == Phase.CLOSING ? Anim.phase(phaseProgress(), 0.66f, 0.85f) : 0;
		if (cordA > 0.01f) {
			float drop = (1 - cordA) * geo.paperH * 0.18f;
			float cy = geo.top + geo.paperH * 0.5f + drop;
			float cw = rw * 2.6f + rev;
			int a = Quad.alpha(0xFFFFFFFF, cordA);
			Quad.rect(g, lk.tex("cord"), geo.cx - cw / 2, cy - 3, cw, 6, a);
			Quad.rect(g, lk.tex("cord"), geo.cx - cw / 2, cy + 4, cw, 6, a);
			float ks = rw * 1.3f;
			Quad.rect(g, lk.tex("knot"), geo.cx - ks / 2, cy - ks * 0.3f, ks, ks, a);
		}
	}

	/** Hands holding the rollers while the scroll opens or closes. */
	void drawHandsForScroll(DrawContext g) {
		if (!hands() || (phase != Phase.OPENING && phase != Phase.CLOSING)) return;
		float p = phaseProgress();
		// opening: come in 0-0.22, hold while the cord slips off and the rolls move, leave 0.88-1
		// closing: come in 0-0.12, push together, leave 0.86-1 (after the cord)
		float in = phase == Phase.OPENING ? Anim.out(Anim.phase(p, 0, 0.22f)) : Anim.out(Anim.phase(p, 0, 0.12f));
		float out = phase == Phase.OPENING ? Anim.in(Anim.phase(p, 0.88f, 1f)) : Anim.in(Anim.phase(p, 0.66f, 0.86f));
		float k = in * (1 - out);
		if (k <= 0.001f) return;
		float t = openness(), rev = geo.paperW * t;
		float size = geo.paperH * 0.45f;
		float hy = geo.top + geo.paperH * 0.66f;
		for (int side = 0; side < 2; side++) {
			boolean right = side == 1;
			float rollX = right ? geo.cx + rev / 2 + geo.rollW * 0.4f : geo.cx - rev / 2 - geo.rollW * 0.4f;
			float shX = right ? width * 0.86f : width * 0.14f, shY = height + size * 0.6f;
			float hx = Anim.lerp(shX, rollX, k), hhy = Anim.lerp(shY, hy, k);
			Arms.draw(g, hx, hhy, right, shX, shY, size);
		}
	}

	// ------------------------------------------------------------------ compass

	float compassAngle() {
		double[] a0 = view.project(cam.tx, cam.ty, cam.tz), a1 = view.project(cam.tx, cam.ty, cam.tz - 10);
		return (float) Math.atan2(a1[0] - a0[0], -(a1[1] - a0[1]));
	}

	void drawCompassOnPaper(DrawContext g, Look lk, int mx, int my) {
		float s = Math.max(34, Math.min(70, geo.mapH * 0.23f));
		float ccx = geo.mapX + geo.mapW - s * 0.62f, ccy = geo.mapY + geo.mapH - s * 0.58f;
		var m = g.getMatrices();
		// shadow, brass case, the turning card, light on the glass
		Quad.fill(g, ccx - s * 0.42f + 3, ccy - s * 0.40f + 4, ccx + s * 0.46f + 3, ccy - s * 0.40f + 4, ccx + s * 0.46f + 3, ccy + s * 0.48f + 4, ccx - s * 0.42f + 3, ccy + s * 0.48f + 4, 0x00000000);
		Quad.rect(g, lk.tex("compass_case"), ccx - s / 2 + 2, ccy - s / 2 + 3, s, s, 0x66000000);
		// silver pocket compass (owner's pick): the bone face with degrees stays, the needle turns to north
		float cs = s * 0.73f;
		Quad.rect(g, lk.tex("compass_card"), ccx - cs / 2, ccy - cs / 2, cs, cs, 0xFFFFFFFF);
		m.push();
		m.translate(ccx, ccy, 0);
		m.multiply(RotationAxis.POSITIVE_Z.rotation(compassAngle()));
		Quad.rect(g, lk.tex("compass_needle"), -cs / 2 + 1, -cs / 2 + 1.5f, cs, cs, 0x55000000);
		Quad.rect(g, lk.tex("compass_needle"), -cs / 2, -cs / 2, cs, cs, 0xFFFFFFFF);
		m.pop();
		Quad.rect(g, lk.tex("compass_case"), ccx - s / 2, ccy - s / 2, s, s, 0xFFFFFFFF);
		Quad.rect(g, lk.tex("compass_glass"), ccx - s / 2, ccy - s / 2, s, s, 0xFFFFFFFF);
		hots.add(new Hot(ccx - s / 2, ccy - s / 2, s, s, () -> {
			// turn the map so north is up (the short way round)
			double two = Math.PI * 2;
			want.yaw = Math.round(want.yaw / two) * two;
		}));
	}

	@Override
	protected boolean drawCompass(DrawContext g, MapView v) {
		return false;
	}

	@Override
	protected void noMap(DrawContext g, MapView v) {
		Look lk = look();
		String s = "Nothing drawn here yet";
		Ink.draw(g, s, lk.italic(), v.x + v.w / 2f - Ink.width(s, lk.italic()) / 2f, v.y + v.h / 2f - 4, lk.faded());
	}

	// ------------------------------------------------------------------ waypoints: a pin through a paper note

	record NoteBox(Waypoints.Waypoint wp, float x, float y, float w, float h, float px, float py) {}

	final List<NoteBox> notes = new ArrayList<>();

	static int hash(String s) {
		return s == null ? 0 : s.hashCode() & 0x7FFFFFFF;
	}

	@Override
	protected void drawModMark(DrawContext g, float px, float py, int argb) {
		// a drop of ink in the mark's colour
		Look lk = look();
		Quad.rect(g, lk.tex("pin"), px - 2.5f, py - 2.5f, 5, 5, argb);
	}

	@Override
	protected void drawModMarkLabel(DrawContext g, String text, float px, float py) {
		Look lk = look();
		Style hand = lk.hand();
		String name = Ink.trim(text, hand, 160);
		float w = Ink.width(name, hand) + 12, h = 13;
		Quad.rect(g, lk.tex("note_0"), px - w / 2, py - h - 6, w, h, 0xFFFFFFFF);
		Ink.draw(g, name, hand, px - w / 2 + 6, py - h - 3, lk.ink());
	}

	/** 1.13.0: biomes and structures from the seed, in ink. */
	@Override
	protected void drawSeed(DrawContext g, MapView v, MinecraftClient mc, int mx, int my) {
		SeedLayer.draw(g, v, look(), mx, my);
	}

	@Override
	protected void drawWaypoints(DrawContext g, MapView v, MinecraftClient mc, int mx, int my) {
		drawModMarks(g, v, mc, mx, my);
		Look lk = look();
		notes.clear();
		String dim = mc.world.getRegistryKey().getValue().toString();
		Style hand = lk.hand();
		for (Waypoints.Shown s : Waypoints.shown(dim)) {
			Waypoints.Waypoint wp = s.wp();
			if (!wp.visible && wp != selected) continue;
			if (wp == placing && placeProgress() < 0.55f) continue;   // still in the hand
			double[] p = v.project(s.x() + 0.5, s.y(), s.z() + 0.5);
			drawPinNote(g, lk, hand, wp, (float) p[0], (float) p[1], s.converted() || !wp.visible ? 0.6f : 1f, true);
		}
		// where you are: a small arrow in red ink
		if (mc.player != null) {
			double[] p = v.project(mc.player.getX(), mc.player.getY(), mc.player.getZ());
			double yaw = Math.toRadians(mc.player.getYaw());
			double[] q = v.project(mc.player.getX() - Math.sin(yaw) * 4, mc.player.getY(), mc.player.getZ() + Math.cos(yaw) * 4);
			float ang = (float) Math.atan2(q[0] - p[0], -(q[1] - p[1]));
			var m = g.getMatrices();
			m.push();
			m.translate((float) p[0], (float) p[1], 0);
			m.multiply(RotationAxis.POSITIVE_Z.rotation(ang));
			Quad.rect(g, lk.tex("arrow"), -6, -7, 12, 12, 0xFFFFFFFF);
			m.pop();
		}
	}

	/** The note with the name (slightly turned, its own scrap of paper) and the brass pin through its corner. */
	void drawPinNote(DrawContext g, Look lk, Style hand, Waypoints.Waypoint wp, float px, float py, float alpha, boolean record) {
		String name = Ink.trim(wp.name == null ? "" : wp.name, hand, 120);
		int tw = Ink.width(name, hand);
		float w = tw + 14, h = 13;
		int hs = hash(wp.name + wp.x + wp.z);
		float rot = ((hs % 9) - 4) * 0.022f;
		boolean sel = wp == selected;
		var m = g.getMatrices();
		m.push();
		m.translate(px, py, 0);
		m.multiply(RotationAxis.POSITIVE_Z.rotation(rot));
		float nx = -4, ny = -h + 3;
		Quad.rect(g, lk.tex("note_" + (hs % 4)), nx + 1.5f, ny + 2.5f, w, h, Quad.alpha(0x55000000, alpha * (sel ? 1.4f : 1f)));
		Quad.rect(g, lk.tex("note_" + (hs % 4)), nx, ny, w, h, Quad.alpha(0xFFFFFFFF, alpha));
		Ink.draw(g, name, hand, nx + 8, ny + 3, Quad.alpha(lk.ink(), alpha));
		if (sel) Ink.underline(g, nx + 8, ny + h - 2.5f, tw, Quad.alpha(lk.redInk(), alpha));
		// the pin: a short shadow of the needle, the brass head
		Quad.fill(g, -0.5f, 0, 0.5f, 0, 2.5f, 3, 1.5f, 3, Quad.alpha(0x66000000, alpha));
		Quad.rect(g, lk.tex("pin"), -3.5f, -3.5f, 7, 7, Quad.alpha(0xFFFFFFFF, alpha));
		m.pop();
		if (record) notes.add(new NoteBox(wp, px + nx, py + ny, w, h, px, py));
	}

	@Override
	protected Waypoints.Waypoint waypointAt(MapView v, double mx, double my) {
		for (int i = notes.size() - 1; i >= 0; i--) {
			NoteBox n = notes.get(i);
			if (mx >= n.x() - 2 && mx <= n.x() + n.w() + 2 && my >= n.y() - 2 && my <= n.py() + 4) return n.wp();
		}
		return null;
	}

	float placeProgress() {
		if (placing == null) return 1;
		float dur = (hands() ? 900 : 1) / speed();
		return Anim.clamp((Anim.now() - placeStart) / dur);
	}

	/** A new waypoint: the right hand brings its pin and note and pushes it in, then the name is written. */
	void place(Waypoints.Waypoint wp) {
		Waypoints.add(wp);
		selected = wp;
		if (Config.get().scrollAnimations && hands()) {
			placing = wp;
			placeStart = Anim.now();
		} else {
			edit = new Edit(wp, true);
		}
	}

	void drawPlacingHand(DrawContext g, Look lk) {
		if (placing == null) return;
		float p = placeProgress();
		if (p >= 1) {
			edit = new Edit(placing, true);   // the hand is gone: now its name is written
			placing = null;
			return;
		}
		double[] at = view.project(placing.x + 0.5, placing.y, placing.z + 0.5);
		float tx = (float) at[0], ty = (float) at[1];
		float size = geo.paperH * 0.5f;
		float shX = width * 0.9f, shY = height + size * 0.6f;
		float come = Anim.out(Anim.phase(p, 0, 0.45f)), press = Anim.phase(p, 0.45f, 0.6f), leave = Anim.in(Anim.phase(p, 0.6f, 1f));
		float hx = Anim.lerp(shX, tx + 5, come) + leave * (shX - tx) * 0.9f;
		float hy = Anim.lerp(shY, ty + 6, come) + (float) Math.sin(press * Math.PI) * 2 + leave * (shY - ty);
		if (p >= 0.55f && p < 0.6f) sound(SoundEvents.BLOCK_WOOD_HIT, 1.6f);
		Arms.draw(g, hx, hy, true, shX, shY, size);
		// the note and pin are still in the hand (held between the fingers, in front)
		if (p < 0.55f) drawPinNote(g, lk, lk.hand(), placing, hx - 6, hy - 8, 1f, false);
	}

	// ------------------------------------------------------------------ right click: a slip with choices

	@Override
	public void openContextMenu(int mx, int my) {
		if (phase != Phase.OPEN) return;
		Waypoints.Waypoint hit = view.markerAt(mx, my);
		Slip s = new Slip(mx, my);
		dev.pox.poxmap.seed.Seeds.Mark sm = hit == null ? seedAt(mx, my) : null;
		if (sm != null) {
			var f = sm.f();
			int fy = f.y() == 0 ? 64 : f.y();
			s.item("pin a note here", () -> {
					Waypoints.Waypoint wp = newAtPlayer();
					wp.name = sm.name();
					wp.x = f.x(); wp.y = fy; wp.z = f.z();
					place(wp);
				})
				.item("show me the way", () -> guideTo(sm.name(), f.x(), fy, f.z()))
				.item("copy the place", () -> copyCoords(f.x(), fy, f.z()))
				.item("look here", () -> flyTo(f.x() + 0.5, fy, f.z() + 0.5, true));
			menu = s;
			sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.3f);
			return;
		}
		if (hit != null) {
			selected = hit;
			boolean guided = Waypoints.focus == hit;
			s.item("rename", () -> edit = new Edit(hit, false))
				.item(guided ? "stop guiding" : "guide me there", () -> Waypoints.focus = guided ? null : hit)
				.item(hit.visible ? "hide in the world" : "show in the world", () -> { hit.visible = !hit.visible; Waypoints.save(); })
				.item("copy the place", () -> copyCoords(hit.x, hit.y, hit.z))
				.item("open in the book", () -> book.show(0))
				.danger("pull the pin out", () -> { Waypoints.remove(hit); if (selected == hit) selected = null; sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.4f); });
		} else {
			double[] p = view.pick(mx, my);
			if (p == null) return;
			int bx = (int) Math.floor(p[0]), by = (int) Math.round(p[1]), bz = (int) Math.floor(p[2]);
			s.item("pin a note here", () -> {
					Waypoints.Waypoint wp = newAtPlayer();
					wp.x = bx; wp.y = by; wp.z = bz;
					place(wp);
				})
				.item("copy the place", () -> copyCoords(bx, by, bz))
				.item("look here", () -> flyTo(bx + 0.5, by, bz + 0.5, true));
			if (Cutter.available()) s.item("cut out for " + Cutter.label() + "…", cutter::enter);
		}
		menu = s;
		sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.3f);
	}

	@Override
	void flash(String text) {
		status = text;
	}

	void drawMenu(DrawContext g, Look lk, int mx, int my) {
		Style st = lk.body();
		int maxW = 0;
		for (String l : menu.labels) maxW = Math.max(maxW, Ink.width(l, st));
		float w = maxW + 20, rowH = 11, h = menu.labels.size() * rowH + 10;
		float x = Math.min(menu.x, width - w - 4), y = Math.min(menu.y, height - h - 4);
		var m = g.getMatrices();
		m.push();
		m.translate(0, 0, 300);
		Quad.rect(g, lk.tex("slip"), x + 2, y + 3, w, h, 0x55000000);
		Quad.rect(g, lk.tex("slip"), x, y, w, h, 0xFFFFFFFF);
		for (int i = 0; i < menu.labels.size(); i++) {
			float ry = y + 5 + i * rowH;
			boolean over = mx >= x && mx < x + w && my >= ry && my < ry + rowH;
			int c = menu.red.get(i) ? lk.redInk() : lk.ink();
			Ink.draw(g, menu.labels.get(i), st, x + 10, ry + 1, c);
			if (over) Ink.underline(g, x + 10, ry + 9.5f, Ink.width(menu.labels.get(i), st), c);
			Runnable r = menu.runs.get(i);
			hots.add(new Hot(x, ry, w, rowH, () -> { menu = null; r.run(); }));
		}
		m.pop();
	}

	void drawEdit(DrawContext g, Look lk) {
		double[] at = view.project(edit.wp.x + 0.5, edit.wp.y, edit.wp.z + 0.5);
		Style hand = lk.hand();
		String text = edit.text.toString();
		boolean blink = (Anim.now() / 500) % 2 == 0;
		String shown = text + (blink ? "|" : " ");
		String head = edit.isNew ? "write its name:" : "a new name:";
		float w = Math.max(Math.max(110, Ink.width(head, lk.small()) + Ink.width("enter: keep", lk.small()) + 26), Ink.width(shown, hand) + 24), h = 34;
		float x = Math.max(4, Math.min(width - w - 4, (float) at[0] - 10)), y = Math.max(4, Math.min(height - h - 4, (float) at[1] + 10));
		var m = g.getMatrices();
		m.push();
		m.translate(0, 0, 300);
		Quad.rect(g, lk.tex("slip"), x + 2, y + 3, w, h, 0x55000000);
		Quad.rect(g, lk.tex("slip"), x, y, w, h, 0xFFFFFFFF);
		Ink.draw(g, head, lk.small(), x + 8, y + 5, lk.faded());
		Ink.draw(g, shown, hand, x + 8, y + 15, lk.ink());
		Ink.draw(g, "enter: keep", lk.small(), x + w - 8 - Ink.width("enter: keep", lk.small()), y + 5, lk.faded());
		m.pop();
	}

	void endEdit(boolean keep) {
		if (edit == null) return;
		if (keep) {
			String n = edit.text.toString().trim();
			if (!n.isEmpty()) edit.wp.name = n;
			Waypoints.save();
		}
		edit = null;
	}

	// ------------------------------------------------------------------ input

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (hasPopup()) return super.mouseClicked(mx, my, button);
		if (cutter.active && menu == null) return cutter.click(mx, my, button);
		if (edit != null) {
			endEdit(true);
			return true;
		}
		book.typing = false;
		for (int i = hots.size() - 1; i >= 0; i--) {
			Hot h = hots.get(i);
			if (button == 0 && h.over(mx, my)) {
				h.run().run();
				return true;
			}
		}
		if (menu != null) {
			menu = null;
			return true;
		}
		if (book.over(mx, my)) return true;
		if (phase != Phase.OPEN) return true;
		return super.mouseClicked(mx, my, button);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
		if (book.over(mx, my)) {
			book.scroll(vertical);
			return true;
		}
		if (phase != Phase.OPEN || menu != null || edit != null) return true;
		return super.mouseScrolled(mx, my, horizontal, vertical);
	}

	@Override
	public boolean charTyped(char chr, int mods) {
		if (book.typing && book.shown()) {
			if (chr >= ' ' && book.biomeText.length() < 30) {
				book.biomeText.append(chr);
				book.find();
			}
			return true;
		}
		if (edit != null) {
			if (chr >= ' ' && edit.text.length() < 40) edit.text.append(chr);
			return true;
		}
		return super.charTyped(chr, mods);
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (cutter.active && edit == null && menu == null && cutter.key(key)) return true;
		if (book.typing && book.shown()) {
			switch (key) {
				case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_ESCAPE -> book.typing = false;
				case GLFW.GLFW_KEY_BACKSPACE -> {
					if (!book.biomeText.isEmpty()) {
						book.biomeText.setLength(book.biomeText.length() - 1);
						book.find();
					}
				}
				default -> { }
			}
			return true;
		}
		if (edit != null) {
			switch (key) {
				case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> endEdit(true);
				case GLFW.GLFW_KEY_ESCAPE -> endEdit(edit.isNew);
				case GLFW.GLFW_KEY_BACKSPACE -> { if (!edit.text.isEmpty()) edit.text.setLength(edit.text.length() - 1); }
				default -> { }
			}
			return true;
		}
		if (menu != null && key == GLFW.GLFW_KEY_ESCAPE) {
			menu = null;
			return true;
		}
		return super.keyPressed(key, scan, mods);
	}

	@Override
	protected boolean onKey(int key, int scan, int mods) {
		if (phase == Phase.CLOSED) {
			if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_KP_ENTER) {
				startOpen();
				return true;
			}
		}
		if (key == GLFW.GLFW_KEY_B || key == GLFW.GLFW_KEY_TAB) {
			if (book.shown()) book.putAway(false);
			else if (phase == Phase.OPEN) book.show(book.page);
			return true;
		}
		if (phase != Phase.OPEN && key != GLFW.GLFW_KEY_ESCAPE) return true;
		return super.onKey(key, scan, mods);
	}

	@Override
	protected void onEscape() {
		if (book.shown()) {
			book.putAway(false);
			return;
		}
		close();
	}

	/** Test bench: the scroll as it is at this point of its opening (0..1), with the animation clock stopped. */
	public void benchPhase(String p) {
		phase = Phase.valueOf(p);
		phaseStart = Anim.now();
	}

	/** Test bench: book shown on a spread (0, 1) or put away (-1), at once. */
	public void benchBook(int page) {
		boolean anim = Config.get().scrollAnimations;
		Config.get().scrollAnimations = false;
		if (page < 0) book.putAway(true);
		else book.show(page);
		book.page = Math.max(0, page);
		Config.get().scrollAnimations = anim;
	}

	/** Test bench: book coming in, from now. */
	public void benchBookMove() {
		book.putAway(true);
		book.show(0);
	}

	/** Test bench: a new pin put in by the hand, from now. */
	public void benchPlace(Waypoints.Waypoint wp) {
		place(wp);
	}

	public String benchState() {
		return "phase " + phase + ", placing " + (placing == null ? "-" : placing.name) + ", edit " + (edit == null ? "-" : edit.wp.name) + ", notes " + notes.size();
	}

	public void setCavesForBench(boolean on) {
		MapScreen.caves = on;
	}

	public boolean cavesForBench() {
		return MapScreen.caves;
	}

	public boolean benchOpen() {
		return phase == Phase.OPEN;
	}

	static String dist(double d) {
		return d >= 1000 ? String.format(Locale.ROOT, "%.1f km", d / 1000) : (int) d + " m";
	}

	static Identifier id(String s) {
		return Identifier.of("poxmap", s);
	}
}
