package dev.pox.poxjournal.book;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.pox.poxjournal.Builds;
import dev.pox.poxjournal.Config;
import dev.pox.poxjournal.Entry;
import dev.pox.poxjournal.Kind;
import dev.pox.poxjournal.PoxJournal;
import dev.pox.poxjournal.Recorder;
import dev.pox.poxjournal.Store;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.RotationAxis;
import org.lwjgl.glfw.GLFW;
import dev.pox.poxjournal.core.PoxWaypoints;

import java.io.File;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * PoxJournal as an old leather journal (owner's exception from PoxUI, 2026-11-28). The book first lies closed:
 * strap with a key round it, the flap over the front. A click opens it: the strap slides off, the flap swings open,
 * the cover (with the pages in front of the ribbon) turns over the spine and the book slides to the middle. Pages are
 * turned over the spine as a bent sheet in perspective - showing what is really written on both sides (both double
 * pages are drawn into pictures first) - and, when switched on, the player's own arm (his skin) reaches in and turns
 * them. Two looks with the same layout: painted leather and pixels.
 */
public class BookScreen extends Screen implements Pages.Actions {
	private enum State { CLOSED, OPENING, OPEN, TURNING, CLOSING }

	private final Screen parent;
	private final boolean toSettings;
	private State state;
	private long stateAt;

	private Theme theme;
	private Pages pages;
	private List<Pages.Spread> spreads = new ArrayList<>();
	private int cur;
	private int seenRevision = -1;
	private boolean relayout = true;

	// turning
	private int turnTo;
	private boolean forward;
	private SimpleFramebuffer fbA, fbB;
	private boolean snapsReady;
	private int queued = -1;

	// what is shown
	static String query = "";
	static final Set<Kind> kinds = EnumSet.allOf(Kind.class);
	static boolean pinnedOnly;
	static long expanded = -1;

	// slip on top (input or question)
	private Slip slip;

	public BookScreen(Screen parent, boolean settings) {
		super(Text.literal("PoxJournal"));
		this.parent = parent;
		this.toSettings = settings;
	}

	// ------------------------------------------------------------------ setup

	@Override
	protected void init() {
		Config c = Config.get();
		if (state == null) {
			boolean open = c.startOpen || !Store.loaded();
			state = open ? State.OPEN : State.CLOSED;
			stateAt = clockNow();
		}
		if (slip != null) slip.init();
		relayout = true;
		// new window size: the pictures of the pages are drawn again
		snapsReady = false;
		if (state == State.TURNING) renderSnapshots = true;
	}

	private Theme wantedTheme() {
		return Theme.of(Config.get().theme);
	}

	private void layoutIfNeeded() {
		Theme t = wantedTheme();
		if (t != theme) {
			theme = t;
			pages = new Pages(t);
			relayout = true;
		}
		if (!relayout && Store.revision() == seenRevision) return;
		String key = spreads.isEmpty() || cur >= spreads.size() ? null : spreads.get(cur).key;
		int nth = 0;
		if (key != null) for (int i = 0; i < cur; i++) if (spreads.get(i).key.equals(key)) nth++;
		boolean first = spreads.isEmpty();
		spreads = pages.build(this, query, kinds, pinnedOnly);
		seenRevision = Store.revision();
		relayout = false;
		snapsReady = false;
		if (first) {
			cur = toSettings ? indexOf("settings", 0) : todayIndex();
			return;
		}
		int i = key == null ? -1 : indexOf(key, nth);
		cur = i >= 0 ? i : Math.min(cur, spreads.size() - 1);
	}

	private int indexOf(String key, int nth) {
		int seen = 0, last = -1;
		for (int i = 0; i < spreads.size(); i++) {
			if (!spreads.get(i).key.equals(key)) continue;
			last = i;
			if (seen++ == nth) return i;
		}
		return last;
	}

	private int todayIndex() {
		int i = indexOf("day:" + LocalDate.now(), 99);
		if (i < 0) i = indexOf("search", 0);
		return i < 0 ? 0 : i;
	}

	// ------------------------------------------------------------------ geometry (GUI pixels)

	private float s;          // page unit -> GUI px
	private float cw, ch;     // cover size in GUI px
	private float pw, ph;     // page size in GUI px
	private float top;        // cover top
	private float openSpine, closedSpine;

	private void geometry() {
		float uw = pages.W + 10, uh = pages.H + 14;
		float sc = Math.min((height - 62) / uh, (width - 16) / (uw * 2.35f));
		if (theme == Theme.PIXEL && sc >= 1) sc = (float) Math.floor(sc * 2) / 2f;
		s = Math.max(0.3f, sc);
		cw = uw * s;
		ch = uh * s;
		pw = pages.W * s;
		ph = pages.H * s;
		top = (height - ch) / 2f + 2;
		openSpine = width / 2f - cw * 0.12f;
		closedSpine = width / 2f - cw / 2f;
	}

	private float pageTop() {
		return top + 7 * s;
	}

	private float rightPageX(float spine) {
		return spine + 1.5f * s;
	}

	private float leftPageX(float spine) {
		return spine - 1.5f * s - pw;
	}

	// ------------------------------------------------------------------ frame

	@Override
	public void renderBackground(DrawContext g, int mx, int my, float delta) {
		// the game stays visible, a little darker; no blur
		g.fill(0, 0, width, height, 0x88000000);
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		renderBackground(g, mx, my, delta);
		if (!Store.loaded()) {
			g.drawCenteredTextWithShadow(textRenderer, "Open the journal in a world or on a server.", width / 2, height / 2, 0xFFE8D8B4);
			return;
		}
		layoutIfNeeded();
		geometry();
		long now = clockTick();
		float speed = Math.max(0.25f, Config.get().animSpeed);
		switch (state) {
			case CLOSED -> drawClosedOrOpening(g, 0, mx, my);
			case OPENING, CLOSING -> {
				float dur = (state == State.OPENING ? 1700 : 1300) / speed;
				float t = Anim.clamp((now - stateAt) / dur);
				sounds(t);
				if (state == State.CLOSING) t = 1 - t;
				if (state == State.OPENING && t >= 1) {
					setState(State.OPEN);
					drawOpen(g, mx, my);
				} else if (state == State.CLOSING && t <= 0) {
					drawClosedOrOpening(g, 0, mx, my);
					finishClose();
				} else drawClosedOrOpening(g, t, mx, my);
			}
			case OPEN -> {
				if (ribbonAnimAt >= 0 && ribbonLazy) drawRibbonLazy(g);
				else drawOpen(g, mx, my);
				if (ribbonAnimAt >= 0) drawRibbonAnim(g);
			}
			case TURNING -> drawTurning(g, now, speed);
		}
		if (flash != null && Anim.now() - flashAt < 2200) {
			var it = theme.italic();
			int w = Ink.width(flash, it) + 16;
			float x = (width - w) / 2f, y = top - 2;
			Quad.rect(g, theme.tex("slip"), x, y - 16, w, 16, 0xFFFFFFFF);
			Ink.draw(g, flash, it, x + 8, y - 12, theme.ink());
		}
		if (slip != null) slip.render(g, mx, my, delta);
		else if (state == State.OPEN) tooltip(g, mx, my);
	}

	/**
	 * The book's own animation clock: follows real time, but never jumps more than 40 ms from one frame to the next.
	 * A stutter of the game (a slow frame) then only slows the animation for a moment instead of letting pages skip.
	 */
	private long clock = -1, clockReal;

	private long clockTick() {
		long real = Anim.now();
		if (Anim.fixed >= 0) return clock = real;
		if (clock < 0) clock = real;
		else clock += Math.max(0, Math.min(40, real - clockReal));
		clockReal = real;
		return clock;
	}

	private long clockNow() {
		if (Anim.fixed >= 0) return Anim.fixed;
		return clock < 0 ? Anim.now() : clock;
	}

	private void setState(State st) {
		state = st;
		stateAt = clockNow();
		lastSoundPhase = -1;
	}

	// ------------------------------------------------------------------ closed book and opening

	/** t: 0 = closed, 1 = open. */
	private void drawClosedOrOpening(DrawContext g, float t, int mx, int my) {
		float tStrap = Anim.phase(t, 0f, 0.24f), tFlap = Anim.inOut(Anim.phase(t, 0.14f, 0.46f)), tCover = Anim.inOut(Anim.phase(t, 0.4f, 1f));
		float spine = Anim.lerp(closedSpine, openSpine, tCover);
		float thick = 7 * s;
		boolean pix = theme == Theme.PIXEL;
		// shadow on the ground
		float sw = Anim.lerp(cw, cw * 2, tCover);
		float sx = Anim.lerp(spine, spine - cw, tCover);
		g.fill((int) (sx + 4 * s), (int) (top + 5 * s), (int) (sx + sw + 5 * s), (int) (top + ch + 6 * s), 0x55000000);
		if (tCover > 0) {
			drawOpenBase(g, spine, tCover);
		} else {
			// back board and the page block seen from a little below-right
			float dx = thick * 0.45f, dy = thick;
			Quad.rect(g, theme.tex("cover"), spine + dx, top + dy, cw, ch, 0xFF8A8A8A);
			Quad.quad(g, theme.tex("block"), 0, spine + 4 * s, top + ch - 2 * s, spine + cw - 3 * s, top + ch - 2 * s,
				spine + cw - 3 * s + dx, top + ch - 2 * s + dy, spine + 4 * s + dx, top + ch - 2 * s + dy, 0, 0, 1, 1, 0xFFFFFFFF);
			Quad.quad(g, theme.tex("block"), 0, spine + cw - 2 * s, top + 4 * s, spine + cw - 2 * s, top + ch - 3 * s,
				spine + cw - 2 * s + dx, top + ch - 3 * s + dy, spine + cw - 2 * s + dx, top + 4 * s + dy, 0, 0, 1, 1, 0xFFE0E0E0);
		}
		// the cover: lying closed, or turning over the spine (its back is the left page)
		if (tCover <= 0) {
			drawCoverFront(g, spine, top, cw, ch, 0xFFFFFFFF);
		} else {
			drawSlab(g, spine, tCover);
		}
		// flap: belongs to the back board (right side), swings open to the right
		drawFlap(g, spine + (tCover > 0 ? 0 : 0), tFlap, tCover);
		// strap with the key: slides off to the right and fades
		if (tStrap < 1) drawStrap(g, spine, tStrap, pix);
		if (t == 0 && state == State.CLOSED) {
			String hint = "click the book to open it";
			Ink.draw(g, hint, theme.italic(), width / 2f - Ink.width(hint, theme.italic()) / 2f, top + ch + 12 * s, 0xFFE8D8B4);
		}
	}

	private void drawCoverFront(DrawContext g, float x, float y, float w, float h, int tint) {
		Quad.rect(g, theme.tex("cover"), x, y, w, h, tint);
		// laced spine
		Quad.rect(g, theme.tex("lacing"), x - w * 0.01f, y + 3 * s, w * 0.075f, h - 6 * s, tint);
	}

	/** Strap around the closed book, loop with two rivets on the flap, the key hanging from it (swaying a little). */
	private void drawStrap(DrawContext g, float spine, float t, boolean pix) {
		float pull = Anim.inOut(t);
		float fade = 1 - Anim.phase(t, 0.55f, 1f);
		float sy = top + ch * 0.55f, shh = ch * 0.07f;
		// the strap is pulled out to the right: its left end runs over the cover to the loop and beyond
		float x0 = spine - 3 * s + (cw * 0.75f) * pull, x1 = spine + cw + 7 * s + cw * 0.25f * pull;
		int tint = Quad.alpha(0xFFFFFFFF, fade);
		Quad.rect(g, theme.tex("strap"), x0, sy, Math.max(0, x1 - x0), shh, 1 - (x1 - x0) / (cw + 10 * s + cw * 0.25f), 0, 1, 1, tint);
		// loop + rivets on the flap where the strap goes through (they stay with the flap and fade with the strap)
		float lx = spine + cw * 0.56f, lw = cw * 0.16f, lh = ch * 0.11f;
		int lt = Quad.alpha(0xFFFFFFFF, 1 - Anim.phase(t, 0.3f, 0.7f));
		Quad.rect(g, theme.tex("loop"), lx, sy - (lh - shh) / 2, lw, lh, lt);
		Quad.rect(g, theme.tex("rivet"), lx + lw * 0.12f, sy + shh * 0.25f, shh * 0.5f, shh * 0.5f, lt);
		Quad.rect(g, theme.tex("rivet"), lx + lw * 0.7f, sy + shh * 0.25f, shh * 0.5f, shh * 0.5f, lt);
		// the key hangs from the strap's ring, sways, and swings out with the strap
		float kw = cw * 0.13f, kh = kw * 2;
		float sway = (float) Math.sin(Anim.now() / 700.0) * 4f * (1 - pull) + pull * 55f;
		float kx = lx + lw * 0.45f + cw * 0.45f * pull, ky = sy + shh * 0.7f + ch * 0.05f * Anim.in(t);
		var m = g.getMatrices();
		m.push();
		m.translate(kx, ky, 0);
		m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-18 + sway));
		Quad.rect(g, theme.tex("key"), -kw / 2, -kw * 0.2f, kw, kh, tint);
		m.pop();
	}

	/**
	 * The flap from the back board: closed it lies on the right part of the front cover; opening it swings round the
	 * right edge until it lies flat to the right of the book (then its inside shows).
	 */
	private void drawFlap(DrawContext g, float spineNow, float tFlap, float tCover) {
		float fw = cw * 0.5f;
		// hinge: right edge of the back board, which moves with the book while it slides to the middle
		float hinge = Anim.lerp(closedSpine, openSpine, tCover) + cw + (tCover > 0 ? 0 : 7 * s * 0.45f) * (1 - tCover);
		float phi = (float) (tFlap * Math.PI);
		float F = ch * 4;
		float cy = top + ch / 2;
		int strips = 12;
		for (int i = 0; i < strips; i++) {
			float d0 = fw * i / strips, d1 = fw * (i + 1) / strips;
			float x0 = (float) (hinge - d1 * Math.cos(phi)), z0 = (float) (d1 * Math.sin(phi));
			float x1 = (float) (hinge - d0 * Math.cos(phi)), z1 = (float) (d0 * Math.sin(phi));
			float k0 = F / (F - z0), k1 = F / (F - z1);
			float px0 = hinge + (x0 - hinge) * k0, px1 = hinge + (x1 - hinge) * k1;
			// u: 0 at the flap's nose (far from the hinge), 1 at the hinge
			float u0 = 1 - d1 / fw, u1 = 1 - d0 / fw;
			float shade = 0.62f + 0.38f * (float) Math.abs(Math.cos(phi));
			boolean front = px1 > px0; // still the outside facing up
			Identifier tex = theme.tex(front ? "flap" : "flap_in");
			int col = Quad.gray(shade, 1);
			Quad.quad(g, tex, 0, px0, cy + (top - cy) * k0, px1, cy + (top - cy) * k1, px1, cy + (top + ch - cy) * k1, px0, cy + (top + ch - cy) * k0,
				u0, 0, u1, 1, col);
		}
	}

	/** Open book without the moving cover: boards, page blocks, pages. tCover < 1 while opening. */
	private void drawOpenBase(DrawContext g, float spine, float tCover) {
		// back board under the right pages, page block edges
		Quad.rect(g, theme.tex("inside"), spine, top, cw, ch, 0xFFFFFFFF);
		float rx = rightPageX(spine), pt = pageTop();
		for (int k = 3; k >= 1; k--) Quad.rect(g, theme.tex("page_right"), rx + k * 0.8f * s, pt + k * 0.9f * s, pw, ph, Quad.gray(0.72f + k * 0.04f, 1));
		drawPage(g, spreads.get(cur), false, rx, pt);
		// shadow the turning cover throws on the right page
		if (tCover < 1) g.fill((int) rx, (int) pt, (int) (rx + pw), (int) (pt + ph), Quad.alpha(0xFF000000, 0.55f * (1 - tCover) * (1 - tCover)));
	}

	/**
	 * The cover with the pages in front of the ribbon, turning over the spine: front = leather, back = the left page of
	 * the double page the book opens at (from a picture of it).
	 */
	private void drawSlab(DrawContext g, float spine, float t) {
		ensureSnapshot(fbA, cur);
		float theta = (float) (t * Math.PI);
		float F = ch * 4, cy = top + ch / 2;
		int strips = 16;
		Rect lp = pageRectInSnapshot(true);
		for (int i = 0; i < strips; i++) {
			float d0 = cw * i / strips, d1 = cw * (i + 1) / strips;
			float x0 = (float) (spine + d0 * Math.cos(theta)), z0 = (float) (d0 * Math.sin(theta));
			float x1 = (float) (spine + d1 * Math.cos(theta)), z1 = (float) (d1 * Math.sin(theta));
			float k0 = F / (F - z0), k1 = F / (F - z1);
			float px0 = spine + (x0 - spine) * k0, px1 = spine + (x1 - spine) * k1;
			float shade = 0.6f + 0.4f * (float) Math.abs(Math.cos(theta));
			int col = Quad.gray(shade, 1);
			if (px1 >= px0) {
				Quad.quad(g, theme.tex("cover"), 0, px0, cy + (top - cy) * k0, px1, cy + (top - cy) * k1, px1, cy + (top + ch - cy) * k1, px0, cy + (top + ch - cy) * k0,
					d0 / cw, 0, d1 / cw, 1, col);
			} else {
				// back: the inside of the cover, and the left page on it
				Quad.quad(g, theme.tex("inside"), 0, px0, cy + (top - cy) * k0, px1, cy + (top - cy) * k1, px1, cy + (top + ch - cy) * k1, px0, cy + (top + ch - cy) * k0,
					1 - d0 / cw, 0, 1 - d1 / cw, 1, col);
			}
		}
		// the left page lies on the cover's back: drawn as its own bent-free plane once it shows
		if (Math.cos(theta) < 0) {
			float pt = pageTop(), pb = pt + ph;
			for (int i = 0; i < strips; i++) {
				float d0 = 1.5f * s + pw * i / strips, d1 = 1.5f * s + pw * (i + 1) / strips;
				float x0 = (float) (spine + d0 * Math.cos(theta)), z0 = (float) (d0 * Math.sin(theta)) + 2;
				float x1 = (float) (spine + d1 * Math.cos(theta)), z1 = (float) (d1 * Math.sin(theta)) + 2;
				float k0 = F / (F - z0), k1 = F / (F - z1);
				float px0 = spine + (x0 - spine) * k0, px1 = spine + (x1 - spine) * k1;
				float shade = 0.6f + 0.4f * (float) Math.abs(Math.cos(theta));
				float f0 = (d0 - 1.5f * s) / pw, f1 = (d1 - 1.5f * s) / pw;
				float u0 = lp.u1 - (lp.u1 - lp.u0) * f0, u1 = lp.u1 - (lp.u1 - lp.u0) * f1;
				Quad.quad(g, null, fbA.getColorAttachment(), px0, cy + (pt - cy) * k0, px1, cy + (pt - cy) * k1, px1, cy + (pb - cy) * k1, px0, cy + (pb - cy) * k0,
					u0, lp.v0, u1, lp.v1, Quad.gray(shade, 1));
			}
		}
	}

	// ------------------------------------------------------------------ open book

	private void drawOpen(DrawContext g, int mx, int my) {
		float spine = openSpine;
		drawBoards(g, spine);
		Pages.Spread sp = spreads.get(cur);
		float lx = leftPageX(spine), rx = rightPageX(spine), pt = pageTop();
		hoverLeft = hoverRight = -1;
		if (slip == null) {
			hoverLeft = hitAt(sp.left, mx, my, lx, pt);
			hoverRight = hitAt(sp.right, mx, my, rx, pt);
		}
		drawPage(g, sp, true, lx, pt);
		drawPage(g, sp, false, rx, pt);
		drawExtras(g, spine, mx, my);
	}

	private int hoverLeft = -1, hoverRight = -1;

	/** Both boards (inside), page blocks, the open flap and the strap lying to the right. */
	private void drawBoards(DrawContext g, float spine) {
		g.fill((int) (spine - cw + 4 * s), (int) (top + 5 * s), (int) (spine + cw + 5 * s), (int) (top + ch + 6 * s), 0x55000000);
		Quad.rect(g, theme.tex("inside"), spine - cw, top, cw, ch, 1, 0, 0, 1, 0xFFFFFFFF);
		Quad.rect(g, theme.tex("inside"), spine, top, cw, ch, 0xFFFFFFFF);
		drawFlap(g, spine, 1, 1);
		float lx = leftPageX(spine), rx = rightPageX(spine), pt = pageTop();
		drawRibbonTail(g, spine);
		drawStack(g, spine);
		drawRibbonAnimUnder(g, spine);
	}

	/**
	 * Where the book stands, as a number between spreads: while a page turns it moves smoothly from the old spread to
	 * the new one (eased like the turning sheet), so every sheet glides to its new place instead of jumping.
	 */
	private float turnPos = 0;

	private float bookPos() {
		return state == State.TURNING ? turnPos : cur;
	}

	/**
	 * The sheets under the open pages. Sheet j = the right page of spread j (its back is the left page of spread j+1).
	 * Each real sheet keeps its own small faults (a bit bigger or smaller, a little crooked, world + sheet number); how
	 * deep it lies follows bookPos(), so while turning everything settles smoothly into the end state. While turning,
	 * the two pages lying still (pictures) are part of the stack too.
	 */
	private void drawStack(DrawContext g, float spine) {
		float f = bookPos();
		float lx = leftPageX(spine), rx = rightPageX(spine), pt = pageTop();
		boolean turning = state == State.TURNING;
		int sR = turning ? (forward ? turnTo : cur) : -99, sL = turning ? (forward ? cur - 1 : turnTo - 1) : -99;
		int max = 7;
		java.util.List<float[]> list = new java.util.ArrayList<>(); // {side(0 left,1 right), sheet, depth}
		int lo = Math.max(-1, (int) Math.floor(f) - max - 1), hi = Math.min(spreads.size() - 1, (int) Math.ceil(f) + max);
		for (int j = lo; j <= hi; j++) {
			if (j == sR) list.add(new float[] {1, j, Math.max(0, j - f)});
			else if (j == sL) list.add(new float[] {0, j, Math.max(0, f - 1 - j)});
			else if (j > f + 0.001f && j - f <= max) list.add(new float[] {1, j, j - f});
			else if (j < f - 1.001f && f - 1 - j <= max) list.add(new float[] {0, j, f - 1 - j});
		}
		list.sort((u, v) -> Float.compare(v[2], u[2]));
		for (float[] e : list) {
			boolean left = e[0] == 0;
			int j = (int) e[1];
			float d = e[2];
			float x = left ? lx : rx;
			float[] q = sheetCorners(left, j, d, x, pt);
			int tint = Quad.gray(sheetShade(d), 1);
			if (j == sR || j == sL) {
				Rect rc = pageRectInSnapshot(left);
				SimpleFramebuffer fb = j == (forward ? cur - 1 : cur) ? fbA : fbB;
				Quad.quad(g, null, fb.getColorAttachment(), q[0], q[1], q[2], q[3], q[4], q[5], q[6], q[7], rc.u0, rc.v0, rc.u1, rc.v1, tint);
			} else {
				// the same paper the page shows when it lies open (sheet j: right page of spread j, its back is the
				// left page of spread j + 1), so nothing changes its look when it moves between picture and stack
				int si = left ? j + 1 : j;
				Identifier tex = si >= 0 && si < spreads.size() ? paperOf(spreads.get(si), left) : theme.tex(left ? "page_left" : "page_right");
				int age = si >= 0 && si < spreads.size() ? ageTint(spreads.get(si)) : 0xFFFFFFFF;
				Quad.quad(g, tex, 0, q[0], q[1], q[2], q[3], q[4], q[5], q[6], q[7], 0, 0, 1, 1, mulTint(tint, age));
			}
			// the sheet lying on it throws a thin shadow with its own torn edge, so every sheet can be told apart
			if (d > 0.01f) {
				float[] o = sheetCorners(left, left ? j + 1 : j - 1, d - 1, x, pt);
				float sx = (left ? -0.5f : 0.5f) * s, sy = 0.7f * s;
				Identifier tex = theme.tex(left ? "page_left" : "page_right");
				Quad.quad(g, tex, 0, o[0] + sx, o[1] + sy, o[2] + sx, o[3] + sy, o[4] + sx, o[5] + sy, o[6] + sx, o[7] + sy, 0, 0, 1, 1,
					Quad.alpha(0x60000000, Math.min(1, d)));
			}
		}
	}

	/** Paper under the open page is darker, so the sheets stand apart (owner liked the dark edges). */
	private static float sheetShade(float d) {
		if (d <= 0) return 1;
		if (d < 1) return 1 - 0.24f * d;
		return 0.76f - 0.03f * (Math.min(d, 4.5f) - 1);
	}

	/** Corners (TL, TR, BR, BL) of a sheet lying d deep; d = 0 is the open page itself, exactly in place. */
	private float[] sheetCorners(boolean left, int sheet, float d, float x, float y) {
		if (d <= 0) return new float[] {x, y, x + pw, y, x + pw, y + ph, x, y + ph};
		java.util.Random r = new java.util.Random(worldSeed() ^ (sheet * 0x9E3779B97F4A7C15L + 7));
		// its faults show the deeper it lies, but deep down (4..6) all sheets melt into the even block, so a sheet that
		// comes into or leaves the drawn stack down there cannot be seen popping
		float a = Math.min(1, d) * (1 - Anim.clamp((d - 4) / 2));
		d = Math.min(d, 4.5f);
		float out = left ? -1 : 1;
		float sc = 1 + a * (r.nextFloat() * 0.05f - 0.02f);       // some sheets are a bit bigger
		float dx = out * (d * 0.5f + a * (r.nextFloat() - 0.3f) * 3f) * s;
		float dy = (d * 0.6f + a * (r.nextFloat() - 0.4f) * 3f) * s;
		float ang = a * (r.nextFloat() - 0.5f) * 0.018f;
		float w = pw * sc, h = ph * sc;
		// the spine side stays at the spine
		float cx = (left ? x + pw - w / 2 : x + w / 2) + dx, cy = y + ph / 2 + dy;
		float c = (float) Math.cos(ang), sn = (float) Math.sin(ang);
		float[] q = new float[8];
		float[][] corners = {{-w / 2, -h / 2}, {w / 2, -h / 2}, {w / 2, h / 2}, {-w / 2, h / 2}};
		for (int i = 0; i < 4; i++) {
			q[i * 2] = cx + corners[i][0] * c - corners[i][1] * sn;
			q[i * 2 + 1] = cy + corners[i][0] * sn + corners[i][1] * c;
		}
		return q;
	}

	// ------------------------------------------------------------------ the ribbon (bookmark, else today)

	/** The spread the ribbon lies in: the player's bookmark if there is one, else today. */
	private int ribbonTarget() {
		String b = Store.loaded() ? Store.data().bookmark : "";
		if (b != null && !b.isEmpty()) {
			int hash = b.lastIndexOf('#');
			int nth = 0;
			try {
				nth = Integer.parseInt(b.substring(hash + 1));
			} catch (Exception ignored) {
			}
			int i = indexOf(hash > 0 ? b.substring(0, hash) : b, nth);
			if (i >= 0) return i;
		}
		return todayIndex();
	}

	private boolean bookmarkSet() {
		return Store.loaded() && Store.data().bookmark != null && !Store.data().bookmark.isEmpty();
	}

	/** Key of a spread for the bookmark: its key plus which one of the spreads with that key (long days go on). */
	private String bookmarkKey(int index) {
		String key = spreads.get(index).key;
		int nth = 0;
		for (int i = 0; i < index; i++) if (spreads.get(i).key.equals(key)) nth++;
		return key + "#" + nth;
	}

	/** The ribbon lies in the gutter of the open spread (also while turning to or away from it, under the sheet). */
	private boolean ribbonInGutter() {
		int t = ribbonTarget();
		if (state == State.OPEN) return t == cur;
		return state == State.TURNING && (t == cur || t == turnTo);
	}

	/** -1 .. 1: where the ribbon's end hangs out, sliding along with the pages (left = marked page further front). */
	private float ribbonSlide() {
		return Math.max(-1, Math.min(1, ribbonTarget() - bookPos()));
	}

	/** Where the end of the ribbon hangs out under the pages. */
	private Rect ribbonTailRect(float spine) {
		float cx = spine + ribbonSlide() * 4 * s;
		float pt = pageTop();
		return new Rect(cx - 5 * s, pt + ph - 4 * s, 10 * s, 30 * s, 0, 0, 1, 1);
	}

	/** The ribbon's end, hanging out at the bottom (drawn before the pages, so it comes out from under them). */
	private void drawRibbonTail(DrawContext g, float spine) {
		drawRibbonTail(g, spine, 0);
	}

	/**
	 * The ribbon's end; from = 0 draws all of it (under the pages, it comes out from under them), from > 0 only the
	 * part from that far below its start (drawn again over a turning sheet, whose lifted lower edge would hide it).
	 */
	private void drawRibbonTail(DrawContext g, float spine, float from) {
		if (ribbonAnimAt >= 0) return;
		Rect t = ribbonTailRect(spine);
		float side = ribbonSlide();
		float cx = t.x + t.w / 2, y0 = t.y, y1 = t.y + t.h;
		float lean = (1.5f + side * 2f) * s;   // falls a little outwards
		float hw = 2.6f * s;
		float f = Math.min(0.9f, from / t.h);
		float ya = y0 + (y1 - y0) * f, la = lean * f, va = 0.7f + 0.3f * f;
		Quad.quad(g, theme.tex("ribbon"), 0, cx - hw + la, ya, cx + hw + la, ya, cx + hw + lean, y1, cx - hw + lean, y1, 0, va, 1, 1, RIBBON);
	}

	/** The ribbon lying in the gutter, moved by (dx, dy) (it lies on a page that is sinking while a page turns). */
	private void drawStripe(DrawContext g, float spine, float dx, float dy) {
		float pt = pageTop();
		Quad.hshade(g, spine + 2 * s + dx, pt + dy, 2.5f * s, ph, 0x40000000, 0x00000000);
		Quad.quad(g, theme.tex("ribbon"), 0, spine - 2 * s + dx, pt - 1.5f * s + dy, spine + 2 * s + dx, pt - 1.5f * s + dy,
			spine + 2.4f * s + dx, pt + ph + 0.5f * s + dy, spine - 1.6f * s + dx, pt + ph + 0.5f * s + dy, 0, 0, 1, 0.7f, RIBBON);
	}

	/** A straight piece of ribbon from (x0, y0) to (x1, y1), texture rows v0..v1 (v = 1 is the cut end). */
	private void band(DrawContext g, float x0, float y0, float x1, float y1, float v0, float v1) {
		band(g, x0, y0, x1, y1, v0, v1, RIBBON);
	}

	/** The ribbon lying loose on the paper: a soft shadow just below it, then the ribbon. */
	private void bandOnPaper(DrawContext g, float x0, float y0, float x1, float y1) {
		float dx = 0.9f * s, dy = 1.4f * s;
		band(g, x0 + dx, y0 + dy, x1 + dx, y1 + dy, 0, 1, 0x38000000);
		band(g, x0, y0, x1, y1, 0, 1, RIBBON);
	}

	private void band(DrawContext g, float x0, float y0, float x1, float y1, float v0, float v1, int col) {
		float dx = x1 - x0, dy = y1 - y0, l = (float) Math.sqrt(dx * dx + dy * dy);
		if (l < 0.01f) return;
		float hw = 2.1f * s, nx = -dy / l * hw, ny = dx / l * hw;
		Quad.quad(g, theme.tex("ribbon"), 0, x0 - nx, y0 - ny, x0 + nx, y0 + ny, x1 + nx, y1 + ny, x1 - nx, y1 - ny, 0, v0, 1, v1, col);
	}

	// ------------------------------------------------------------------ laying the ribbon into a page (animation)

	/** Start of the ribbon animation (-1 = none), where its end hung before, and whether it is taken out. */
	private long ribbonAnimAt = -1;
	private float ribbonAnimSlide;
	private boolean ribbonAnimOut;

	private float ribbonAnimDur() {
		return (ribbonLazy ? 1600 : 2000) / Math.max(0.25f, Config.get().animSpeed);
	}

	/**
	 * Moving the bookmark. The ribbon is fixed at the head of the spine and never goes through paper. k: 0 = lying in
	 * the book elsewhere (end hanging out at the bottom), 1 = lying in this gutter; taking it out plays it backwards.
	 * Usually (9 of 10) the hand takes the end, carries it round the outside of the book (bottom corner, up the side,
	 * over the top) to the head, which pulls the ribbon out from between the sheets, and lays it down the gutter.
	 * Sometimes (1 of 10, "lazy") it is simply pulled out from under the pages: the top page gives way and lifts with
	 * it, so one can look into the pages below, and drops back when the ribbon has slipped out.
	 */
	private float ribbonAnimK() {
		float t = Anim.clamp((clockNow() - ribbonAnimAt) / ribbonAnimDur());
		return ribbonAnimOut ? 1 - t : t;
	}

	private boolean ribbonLazy, ribbonLazyShots;

	private float ribbonSide() {
		return ribbonAnimSlide < 0 ? -1 : 1;
	}

	/** The ribbon's end hanging out at the bottom, and where it comes out from under the pages. */
	private float[] ribbonEnd() {
		float spine = openSpine, pt = pageTop(), slide = ribbonAnimSlide;
		return new float[] {spine + slide * 4 * s + (1.5f + slide * 2) * s, pt + ph + 26 * s, spine + slide * 4 * s, pt + ph - 2 * s};
	}

	private float ribbonOuter() {
		float spine = openSpine, sg = ribbonSide();
		return (sg > 0 ? rightPageX(spine) + pw : leftPageX(spine)) + sg * 9 * s;
	}

	private static float[] lerp2(float[] a, float[] b, float t) {
		return new float[] {Anim.lerp(a[0], b[0], t), Anim.lerp(a[1], b[1], t)};
	}

	/*
	 * The normal way, like with a real book: the ribbon is fixed at the head of the spine and lies between two sheets
	 * further on. The hand takes its end at the bottom and carries it round the outside of the pages (lower outer
	 * corner, up the fore edge, over the upper corner) to above the head. Being fixed at the head, the ribbon swings
	 * with the hand like a hand of a clock, sliding out between the sheets, which stay where they are; so it is always
	 * a straight line from the head to the hand, only seen where it is outside the pages. Above the head it is free and
	 * is laid down the gutter of the open pages, its end hanging out at the bottom.
	 */
	private static final float R_REACH = 0.12f, R_ROUND = 0.56f, R_LAY = 0.9f;

	private float[] ribbonHead() {
		return new float[] {openSpine + 0.2f * s, pageTop() - 1.5f * s};
	}

	/** Where the hand holds the end at k. */
	private float[] ribbonTip(float k) {
		float spine = openSpine, pt = pageTop(), sg = ribbonSide();
		float[] end = ribbonEnd();
		float outer = ribbonOuter();
		float[][] path = {{end[0], end[1]}, {outer, pt + ph + 12 * s}, {outer, pt - 12 * s}, {spine + sg * 9 * s, pt - 17 * s}};
		if (k < R_REACH) return path[0];
		if (k < R_ROUND) {
			float share = Anim.inOut(Anim.phase(k, R_REACH, R_ROUND));
			float total = 0;
			for (int i = 1; i < path.length; i++) total += (float) Math.hypot(path[i][0] - path[i - 1][0], path[i][1] - path[i - 1][1]);
			float want = share * total;
			for (int i = 1; i < path.length; i++) {
				float d = (float) Math.hypot(path[i][0] - path[i - 1][0], path[i][1] - path[i - 1][1]);
				if (want <= d || i == path.length - 1) return lerp2(path[i - 1], path[i], d < 1e-3f ? 1 : Math.min(1, want / d));
				want -= d;
			}
		}
		// down the gutter, held a little up and out while it goes
		float l = Anim.inOut(Anim.phase(k, R_ROUND, R_LAY));
		float[] gut = {spine + 0.4f * s, pt + ph + 22 * s};
		float[] t = lerp2(path[3], gut, l);
		t[0] += (float) Math.sin(l * Math.PI) * sg * 10 * s;
		return t;
	}

	/** The ribbon between the sheets on its way round: drawn under the open pages, so only the outside part shows. */
	private void drawRibbonAnimUnder(DrawContext g, float spine) {
		if (ribbonLazy || ribbonAnimAt < 0 || state != State.OPEN) return;
		float k = ribbonAnimK();
		if (k >= R_ROUND) return;
		float[] h = ribbonHead(), t = ribbonTip(k);
		band(g, h[0], h[1], t[0], t[1], 0, 1);
	}

	/** The ribbon lying loose over the pages while it is laid down, and the hand (drawn after everything). */
	private void drawRibbonAnim(DrawContext g) {
		if (Anim.clamp((clockNow() - ribbonAnimAt) / ribbonAnimDur()) >= 1) {
			ribbonAnimAt = -1;
			return;
		}
		if (ribbonLazy) {
			drawRibbonLazyHand(g);
			return;
		}
		float k = ribbonAnimK();
		float[] t = ribbonTip(k);
		if (k >= R_ROUND) {
			float[] h = ribbonHead();
			bandOnPaper(g, h[0], h[1], t[0], t[1]);
		}
		ribbonHand(g, k, t[0], t[1], R_REACH, R_LAY);
	}

	/** The hand holding the end: reaches in from the side, follows it, lets go in the gutter and goes. */
	private void ribbonHand(DrawContext g, float k, float tipX, float tipY, float reach, float let) {
		if (!handOn()) return;
		boolean right = ribbonSide() > 0;
		float gX = openSpine + 0.4f * s, gY = pageTop() + ph + 22 * s;
		float outX = right ? width + ph * 0.2f : -ph * 0.2f, outY = height * 0.8f;
		float hx = tipX, hy = tipY;
		if (k < reach) {
			float r = Anim.out(k / reach);
			hx = Anim.lerp(outX, tipX, r);
			hy = Anim.lerp(outY, tipY, r);
		} else if (k > let) {
			float r = Anim.in((k - let) / (1 - let));
			hx = Anim.lerp(gX, outX, r);
			hy = Anim.lerp(gY, outY, r);
		}
		drawArmFromSide(g, hx, hy, right);
	}

	// ------------------------------------------------------------------ the lazy way: pulled out from under the page

	private static final float L_REACH = 0.12f, L_PULL = 0.5f, L_LAY = 0.9f;

	/** How far the page over the ribbon is lifted (0..1): it goes up with the pull and drops back with a bounce. */
	private static float lazyLift(float k) {
		if (k < 0.2f) return 0;
		if (k < L_PULL) return Anim.inOut((k - 0.2f) / (L_PULL - 0.2f));
		float d = Anim.clamp((k - L_PULL) / 0.2f);
		return (1 - d) * (1 - d) + 0.12f * (float) Math.sin(d * Math.PI) * (1 - d);
	}

	/** Where the end is held the lazy way: round the lower corner and up the side, then down the gutter. */
	private float[] lazyTip(float k) {
		float pt = pageTop(), sg = ribbonSide();
		float[] end = ribbonEnd();
		float[] b = {end[0], end[1]};
		float outer = ribbonOuter();
		float[] c1 = {outer, pt + ph + 13 * s}, up = {outer + sg * 6 * s, pt + ph * 0.3f};
		float[] gut = {openSpine + 0.4f * s, pt + ph + 22 * s};
		if (k < L_REACH) return b;
		if (k < L_PULL) {
			float e = Anim.inOut(Anim.phase(k, L_REACH, L_PULL));
			return e < 0.35f ? lerp2(b, c1, e / 0.35f) : lerp2(c1, up, (e - 0.35f) / 0.65f);
		}
		float l = Anim.inOut(Anim.phase(k, L_PULL + 0.08f, L_LAY));
		float[] t = lerp2(up, gut, l);
		t[0] += (float) Math.sin(l * Math.PI) * sg * 14 * s;
		return t;
	}

	/** The open book while the ribbon is pulled out the lazy way (replaces drawOpen for that time). */
	private void drawRibbonLazy(DrawContext g) {
		float sg = ribbonSide();
		int other = cur + (sg > 0 ? 1 : -1);
		if (ribbonLazyShots) {
			ensureFb();
			snapshot(fbA, cur);
			snapshot(fbB, other);
			ribbonLazyShots = false;
		}
		float k = ribbonAnimK();
		float spine = openSpine, pt = pageTop();
		hoverLeft = hoverRight = -1;
		drawBoards(g, spine);
		boolean liftRight = sg > 0;
		Rect lr = pageRectInSnapshot(true), rr = pageRectInSnapshot(false);
		SimpleFramebuffer leftFb = liftRight ? fbA : fbB, rightFb = liftRight ? fbB : fbA;
		Quad.rect(g, leftFb.getColorAttachment(), leftPageX(spine), pt, pw, ph, lr.u0, lr.v0, lr.u1, lr.v1, 0xFFFFFFFF);
		Quad.rect(g, rightFb.getColorAttachment(), rightPageX(spine), pt, pw, ph, rr.u0, rr.v0, rr.u1, rr.v1, 0xFFFFFFFF);
		drawExtras(g, spine, -1, -1);
		float hX = spine + 0.2f * s, hY = pt - 1.5f * s;
		float[] tip = lazyTip(k);
		// under the page it is pulled from the head to the hand, the page goes up with it where it is pulled
		if (k < L_PULL) band(g, hX, hY, tip[0], tip[1], 0, 1);
		boolean fw = forward;
		forward = liftRight;
		drawSheet(g, spine, 0.36f * lazyLift(k));
		forward = fw;
		if (k >= L_PULL) bandOnPaper(g, hX, hY, tip[0], tip[1]);        // slipped out, lies on top
	}

	private void drawRibbonLazyHand(DrawContext g) {
		float k = ribbonAnimK();
		float[] tip = lazyTip(k);
		ribbonHand(g, k, tip[0], tip[1], L_REACH, L_LAY);
	}

	/** Right click on the ribbon: puts the bookmark into the open double page, or takes it out if it is here. */
	private void toggleBookmark() {
		if (ribbonAnimAt >= 0) return;
		String here = bookmarkKey(cur);
		boolean off = here.equals(Store.data().bookmark);
		float before = ribbonSlide();
		Store.data().bookmark = off ? "" : here;
		Store.changed();
		// taken out while today is open: it stays lying here, nothing to move
		boolean moves = off ? ribbonTarget() != cur : before != 0;
		if (Config.get().animPages && moves) {
			ribbonAnimAt = clockNow();
			ribbonAnimOut = off;
			ribbonAnimSlide = off ? ribbonSlide() : before;
			int other = cur + (ribbonAnimSlide < 0 ? -1 : 1);
			// the lazy way only when fetching the ribbon onto this page
			ribbonLazy = !off && Math.random() < 0.1 && other >= 0 && other < spreads.size();
			ribbonLazyShots = ribbonLazy;
		}
		sound(SoundEvents.ITEM_BOOK_PAGE_TURN, off ? 1.4f : 1.8f);
	}

	private static final int RIBBON = 0xFFA8262A;


	/** The paper of a page (same kind and age colour as when the page lies open), so a sheet keeps its look in the stack. */
	private Identifier paperOf(Pages.Spread sp, boolean left) {
		Pages.Page p = left ? sp.left : sp.right;
		int no;
		try {
			no = Integer.parseInt(p.number);
		} catch (Exception e) {
			no = 0;
		}
		int variant = Math.floorMod((int) (worldSeed() * 31 + no * 7L + 3), 10);
		return theme.tex((left ? "page_left_" : "page_right_") + variant);
	}

	private static int mulTint(int a, int b) {
		int r = ((a >> 16 & 255) * (b >> 16 & 255)) / 255, gg = ((a >> 8 & 255) * (b >> 8 & 255)) / 255, bl = ((a & 255) * (b & 255)) / 255;
		return 0xFF000000 | (r << 16) | (gg << 8) | bl;
	}

	/** One page: paper, writing, page number, corner label (also used for the pictures of a double page). */
	private void drawPage(DrawContext g, Pages.Spread sp, boolean left, float x, float y) {
		Pages.Page p = left ? sp.left : sp.right;
		// every page has its own paper (10 kinds per side, chosen by the page number, so a page always looks the same)
		int no;
		try {
			no = Integer.parseInt(p.number);
		} catch (Exception e) {
			no = 0;
		}
		long world = worldSeed();
		Quad.rect(g, paperOf(sp, left), x, y, pw, ph, ageTint(sp));
		var m = g.getMatrices();
		m.push();
		m.translate(x, y, 0);
		m.scale(s, s, 1);
		finds(g, left, no, world);
		Pages.draw(g, theme, p, left ? hoverLeft : hoverRight);
		// page number and corner labels
		var sm = theme.small();
		String num = "— " + p.number + " —";
		Ink.draw(g, num, sm, pages.W / 2f - Ink.width(num, sm) / 2f, pages.H - 14, theme.faded());
		int i = spreads.indexOf(sp);
		if (left && i > 0) {
			String l = "‹ " + spreads.get(i - 1).label;
			Ink.draw(g, l, theme.italic(), pages.outer, pages.H - 15, theme.ink());
		}
		if (!left && i >= 0 && i < spreads.size() - 1) {
			String l = spreads.get(i + 1).label + " ›";
			Ink.draw(g, l, theme.italic(), pages.W - pages.outer - Ink.width(l, theme.italic()), pages.H - 15, theme.ink());
		}
		m.pop();
	}

	/** Different for every world / server, so each journal has its own pages. */
	private static long worldSeed() {
		String k = Store.key();
		return k == null ? 0 : k.hashCode() * 0x9E3779B97F4A7C15L;
	}

	private static final int FINDS = 20, FIND_VARIANTS = 4;
	/** Finds (as letters a = 0 ...) that may lie at any angle. */
	private static final String FREE_TURN = "abcdhijopq";
	/** Test bench only: a find on every page. */
	static boolean allFinds;
	private static final String[] LINES = {"don't dig straight down", "Poxeon was here", "remember the bed!",
		"the cave goes deeper...", "never again lava", "who keeps opening my chests?", "x 128 / z -44 ?",
		"it was already night", "bring more torches", "the sheep looked at me", "Benny owes me 3 iron",
		"this page smells of smoke", "do not trust the gravel", "look behind the waterfall"};

	/** Now and then something on a page (where depends on the world): pressed, spilt or scribbled in the margin. */
	private void finds(DrawContext g, boolean left, int no, long world) {
		java.util.Random r = new java.util.Random(world ^ (no * 0x5DEECE66DL + (left ? 17 : 91)));
		float W = pages.W, H = pages.H;
		var m = g.getMatrices();
		boolean topUsed = false;
		if (r.nextFloat() < 0.32f || allFinds) {
			int i = r.nextInt(FINDS), v = r.nextInt(FIND_VARIANTS);
			float sz = theme == Theme.PIXEL ? 14 : 16 + r.nextFloat() * 4;
			float cx, cy;
			int spot = r.nextInt(3);
			if (spot == 1) {
				// in the top margin
				cx = pages.outer + sz + r.nextFloat() * (W - 2 * pages.outer - 2 * sz);
				cy = 3 + sz / 2;
				topUsed = true;
			} else {
				// in the outer margin
				float mid = (left ? 1 : W - pages.outer + 1) + (pages.outer - 2) / 2f;
				cx = mid;
				cy = 34 + r.nextFloat() * (H - 100);
			}
			// things that fell onto the page lie any way round; drawn things stay roughly upright
			float rot = FREE_TURN.indexOf((char) ('a' + i)) >= 0 ? r.nextFloat() * 360 : (r.nextFloat() - 0.5f) * 60;
			boolean flip = r.nextBoolean();
			float u0 = i / (float) FINDS, u1 = (i + 1) / (float) FINDS;
			m.push();
			m.translate(cx, cy, 0);
			m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(rot));
			Quad.rect(g, theme.tex("eggs"), -sz / 2, -sz / 2, sz, sz, flip ? u1 : u0, v / (float) FIND_VARIANTS, flip ? u0 : u1, (v + 1) / (float) FIND_VARIANTS, 0xD8FFFFFF);
			m.pop();
		}
		if (r.nextFloat() < 0.14f || allFinds) {
			String line = LINES[r.nextInt(LINES.length)];
			var st = theme.hand();
			int col = 0x6A4E4842;
			m.push();
			if (!topUsed && r.nextBoolean()) {
				float tw = Ink.width(line, st);
				m.translate(pages.outer + r.nextFloat() * Math.max(1, W - 2 * pages.outer - tw), theme == Theme.PIXEL ? 2 : 6, 0);
				m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees((r.nextFloat() - 0.5f) * 5));
			} else {
				// written along the outer margin
				float x = left ? 5 : W - 5;
				m.translate(x, left ? H * 0.55f + r.nextFloat() * H * 0.3f : H * 0.15f + r.nextFloat() * H * 0.3f, 0);
				m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(left ? -90 : 90));
			}
			float sc = theme == Theme.PIXEL ? 1f : 0.85f;
			String t = Ink.trim(line, st, (int) (H * 0.4f / sc));
			Ink.draw(g, t, st, 0, 0, col, sc);
			m.pop();
		}
	}

	/** Older days have yellower paper (up to two months). */
	private static int ageTint(Pages.Spread sp) {
		if (sp.day == null) return 0xFFFFFFFF;
		long days = java.time.temporal.ChronoUnit.DAYS.between(sp.day, LocalDate.now());
		float f = Math.max(0, Math.min(1, days / 60f));
		int r = Math.round(255 * (1 - 0.05f * f)), gg = Math.round(255 * (1 - 0.09f * f)), b = Math.round(255 * (1 - 0.16f * f));
		return 0xFF000000 | (r << 16) | (gg << 8) | b;
	}

	/** Paper tabs for the kinds on the right edge (owner: like draft A), find and settings tabs on the left, the red ribbon (today). */
	private void drawExtras(DrawContext g, float spine, int mx, int my) {
		float pt = pageTop();
		Kind[] ks = Kind.values();
		for (int i = 0; i < ks.length; i++) {
			Rect r = tabRect(spine, i);
			boolean on = kinds.contains(ks[i]);
			boolean hv = slip == null && state == State.OPEN && r.over(mx, my);
			float w = on ? r.w : r.w * 0.62f;
			int col = mixColor(Pages.ink(ks[i]), 0xFFF0E2C0, on ? 0.45f : 0.7f);
			if (hv) col = brighten(col, 1.08f);
			Quad.rect(g, theme.tex("slip"), r.x, r.y, w, r.h, 0.55f, 0.15f, 0.95f, 0.85f, col);
			// a thin shadow where the tab goes under the page
			Quad.hshade(g, r.x, r.y, 2 * s, r.h, 0x55000000, 0x00000000);
			if (theme == Theme.PIXEL) {
				// the pixel font is too wide for the tabs: the kind's ink sign instead (the name is in the tooltip)
				float sz = Math.min(r.h - 4 * s, 8 * s);
				Pages.symbol(g, theme, Pages.symbolName(ks[i]), r.x + 3 * s + (w - 3 * s - sz) / 2f, r.y + (r.h - sz) / 2f, sz,
					Quad.alpha(Pages.ink(ks[i]), on ? 1f : 0.5f));
			} else verticalIn(g, TAB_LABELS[i], r.x + 2.5f * s, r.y, Math.max(1, w - 3 * s), r.h, on ? theme.ink() : theme.faded());
		}
		// the red silk ribbon lies in the gutter of the page it marks (bookmark, else today) and hangs out at the bottom
		if (state == State.OPEN && ribbonTarget() == cur && ribbonAnimAt < 0) drawStripe(g, spine, 0, 0);
		// find tab and settings tab on the left edge
		Rect f = findRect(spine), st = settingsRect(spine);
		Quad.rect(g, theme.tex("slip"), f.x, f.y, f.w, f.h, 0.1f, 0.1f, 0.4f, 0.9f, 0xFFF0E2C0);
		Quad.rect(g, theme.tex("slip"), st.x, st.y, st.w, st.h, 0.1f, 0.1f, 0.4f, 0.9f, 0xFFF0E2C0);
		Quad.hshade(g, f.x + f.w - 2 * s, f.y, 2 * s, f.h, 0x00000000, 0x55000000);
		Quad.hshade(g, st.x + st.w - 2 * s, st.y, 2 * s, st.h, 0x00000000, 0x55000000);
		vertical(g, query.isBlank() ? "Find…" : "Find: " + Ink.trim(query, theme.small(), 60), f);
		vertical(g, spreads.get(cur).settings ? "Today" : "Settings", st);
	}

	private static final String[] TAB_LABELS = {"Deaths", "Finds", "Places", "Pokémon", "Builds", "Pictures", "Feats", "Notes"};

	private static int mixColor(int a, int b, float t) {
		int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
		int gg = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
		int bb = (int) ((a & 255) * (1 - t) + (b & 255) * t);
		return 0xFF000000 | (r << 16) | (gg << 8) | bb;
	}

	/** Text written downwards inside a tab, centred. */
	private void verticalIn(DrawContext g, String text, float x, float y, float w, float h, int color) {
		var st = theme.small();
		float sc = Math.min(1.2f, s);
		String t = Ink.trim(text, st, (int) ((h - 4 * s) / sc));
		float tw = Ink.width(t, st) * sc;
		var m = g.getMatrices();
		m.push();
		m.translate(x + w / 2f + 4 * sc, y + (h - tw) / 2f, 0);
		m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(90));
		Ink.draw(g, t, st, 0, 0, color, sc);
		m.pop();
	}

	private static int brighten(int argb, float f) {
		int r = Math.min(255, (int) (((argb >> 16) & 255) * f)), gg = Math.min(255, (int) (((argb >> 8) & 255) * f)), b = Math.min(255, (int) ((argb & 255) * f));
		return (argb & 0xFF000000) | (r << 16) | (gg << 8) | b;
	}

	private void vertical(DrawContext g, String s0, Rect r) {
		var m = g.getMatrices();
		m.push();
		m.translate(r.x + r.w / 2f + 4 * s * 0.9f, r.y + 4 * s, 0);
		m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(90));
		float sc = Math.min(1.2f, s);
		String t = Ink.trim(s0, theme.small(), (int) ((r.h - 8 * s) / sc));
		Ink.draw(g, t, theme.small(), 0, 0, theme.ink(), sc);
		m.pop();
	}

	record Rect(float x, float y, float w, float h, float u0, float v0, float u1, float v1) {
		Rect(float x, float y, float w, float h) {
			this(x, y, w, h, 0, 0, 1, 1);
		}

		boolean over(double px, double py) {
			return px >= x && py >= y && px < x + w && py < y + h;
		}
	}

	/** Tab of a kind: sticks out of the right page's outer edge, one under the other. */
	private Rect tabRect(float spine, int i) {
		float n = Kind.values().length;
		float h = (ph - 14 * s) / n;
		return new Rect(rightPageX(spine) + pw - 2 * s, pageTop() + 7 * s + i * h, 16 * s, h - 1.2f * s);
	}

	private Rect findRect(float spine) {
		return new Rect(leftPageX(spine) - 11 * s, pageTop() + 12 * s, 13 * s, 62 * s);
	}

	private Rect settingsRect(float spine) {
		return new Rect(leftPageX(spine) - 11 * s, pageTop() + 80 * s, 13 * s, 62 * s);
	}

	// ------------------------------------------------------------------ turning pages

	private void startTurn(int to) {
		if (to < 0 || to >= spreads.size() || to == cur) return;
		ribbonAnimAt = -1;
		Config c = Config.get();
		if (!c.animPages || state != State.OPEN) {
			cur = to;
			sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1f);
			return;
		}
		turnTo = to;
		forward = to > cur;
		renderSnapshots = true;
		setState(State.TURNING);
		sound(SoundEvents.ITEM_BOOK_PAGE_TURN, forward ? 1f : 0.9f);
	}

	private boolean renderSnapshots;

	private boolean handOn() {
		return Config.get().hand && client.player != null;
	}

	private void drawTurning(DrawContext g, long now, float speed) {
		hoverLeft = hoverRight = -1;
		if (renderSnapshots) {
			ensureFb();
			snapshot(fbA, cur);
			snapshot(fbB, turnTo);
			renderSnapshots = false;
		}
		boolean hand = handOn();
		float total = (hand ? 1050 : 620) / speed;
		float t = Anim.clamp((now - stateAt) / total);
		// with the hand: reach in, turn, take the hand away
		float tt = hand ? Anim.phase(t, 0.2f, 0.84f) : t;
		float spine = openSpine;
		// the book's position glides with the sheet; the pages lying still (pictures) are drawn in the stack
		turnPos = cur + (turnTo - cur) * Anim.inOut(tt);
		drawBoards(g, spine);
		drawExtras(g, spine, -1, -1);
		float[] edge = drawSheet(g, spine, tt);
		drawRibbonTail(g, spine, 5 * s);
		if (hand) drawHand(g, t, edge);
		if (t >= 1) {
			cur = turnTo;
			setState(State.OPEN);
			if (queued >= 0) {
				int q = queued;
				queued = -1;
				startTurn(q);
			}
		}
	}

	/**
	 * The turning sheet: rotates over the spine, its outer edge ahead of the part at the spine, so it bends. Front and
	 * back are the real pages from the pictures. Returns the screen point of the outer edge, low on the page (for the
	 * hand).
	 */
	private float[] drawSheet(DrawContext g, float spine, float t) {
		float pt = pageTop(), pb = pt + ph, cy = top + ch / 2, F = ch * 4;
		// forward: angle 0 (lying right) -> PI (lying left); back the other way
		float eSpine = Anim.inOut(t), eEdge = Anim.inOut(Math.min(1, t * 1.25f));
		float aSpine = (float) (eSpine * Math.PI), aEdge = (float) (eEdge * Math.PI);
		if (!forward) {
			aSpine = (float) Math.PI - aSpine;
			aEdge = (float) Math.PI - aEdge;
		}
		Rect lr = pageRectInSnapshot(true), rr = pageRectInSnapshot(false);
		int n = 22;
		// the hinge goes from where the right page starts to where the left page ends, so the sheet lands exactly
		float x = spine + 1.5f * s * (float) Math.cos(aSpine), z = 0;
		float[] edge = {spine, pt + ph * 0.8f};
		// shadow on the page underneath
		float lift = (float) Math.sin((aSpine + aEdge) / 2);
		float shadowW = pw * (float) Math.abs(Math.cos((aSpine + aEdge) / 2));
		boolean overRight = Math.cos((aSpine + aEdge) / 2) > 0;
		if (lift > 0.02f) {
			int sh = Quad.alpha(0xFF000000, 0.35f * lift);
			if (overRight) Quad.hshade(g, rightPageX(spine), pt, Math.max(4, pw - shadowW * 0.3f), ph, sh, 0x00000000);
			else Quad.hshade(g, leftPageX(spine) + shadowW * 0.3f, pt, pw - shadowW * 0.3f, ph, 0x00000000, sh);
		}
		for (int i = 0; i < n; i++) {
			float f0 = (float) i / n, f1 = (float) (i + 1) / n;
			float a = aSpine + (aEdge - aSpine) * (float) Math.pow((f0 + f1) / 2, 1.3);
			float dd = pw / n;
			float x1 = x + dd * (float) Math.cos(a), z1 = z + dd * (float) Math.sin(a);
			float k0 = F / (F - z), k1 = F / (F - z1);
			float sx0 = spine + (x - spine) * k0, sx1 = spine + (x1 - spine) * k1;
			float shade = 0.62f + 0.38f * (float) Math.abs(Math.cos(a));
			int col = Quad.gray(shade, 1);
			boolean faceRight = sx1 >= sx0; // the side that faces up when the sheet lies right
			int fbTex;
			float u0, u1;
			Rect rc;
			if (faceRight) {
				// the page as a right page: forward = old right page (A), back turn = new right page (B)
				rc = rr;
				fbTex = (forward ? fbA : fbB).getColorAttachment();
				u0 = rc.u0 + (rc.u1 - rc.u0) * f0;
				u1 = rc.u0 + (rc.u1 - rc.u0) * f1;
			} else {
				rc = lr;
				fbTex = (forward ? fbB : fbA).getColorAttachment();
				u0 = rc.u1 - (rc.u1 - rc.u0) * f0;
				u1 = rc.u1 - (rc.u1 - rc.u0) * f1;
			}
			Quad.quad(g, null, fbTex, sx0, cy + (pt - cy) * k0, sx1, cy + (pt - cy) * k1, sx1, cy + (pb - cy) * k1, sx0, cy + (pb - cy) * k0,
				u0, rc.v0, u1, rc.v1, col);
			x = x1;
			z = z1;
			if (i == n - 2) edge = new float[] {sx1, cy + (pt + ph * 0.78f - cy) * k1};
			if (i == 0) {
				r0x = sx0; r0k = k0; r1x = sx1; r1k = k1; rFace = faceRight; rShade = col;
			}
		}
		drawRibbonOnSheet(g, spine, aSpine, pt, pb, cy, pw / n);
		return edge;
	}

	private float r0x, r0k, r1x, r1k;
	private boolean rFace;
	private int rShade;

	/**
	 * The ribbon travels with the turning sheet (owner's choice): it lies on that sheet's face that belongs to the
	 * marked double page, at the spine edge. Leaving the marked page it goes over with the sheet and ends under it;
	 * coming to it, it lies on the face that lands. Flat on the book it lies in the middle of the gutter, like when the
	 * book is open, and it slides onto the sheet as soon as the sheet lifts.
	 */
	private void drawRibbonOnSheet(DrawContext g, float spine, float aSpine, float pt, float pb, float cy, float strip) {
		if (state != State.TURNING) return;
		int t = ribbonTarget();
		boolean leaving = t == cur, arriving = t == turnTo;
		if (!leaving && !arriving) return;
		boolean wantFront = leaving == forward;   // front = the face that lies up while the sheet is on the right
		if (rFace != wantFront) return;
		// a fixed piece across the hinge line, the same as when it lies open: it turns with the sheet without sliding
		float a0 = -3.5f * s, a1 = 0.9f * s;
		float[] x = new float[2], k = new float[2];
		float[] along = {a0, a1};
		for (int i = 0; i < 2; i++) {
			float u = along[i] / strip;
			x[i] = r0x + (r1x - r0x) * u;
			k[i] = r0k + (r1k - r0k) * u;
		}
		float topY0 = cy + (pt - 1.5f * s - cy) * k[0], topY1 = cy + (pt - 1.5f * s - cy) * k[1];
		float botY0 = cy + (pb + 0.5f * s - cy) * k[0], botY1 = cy + (pb + 0.5f * s - cy) * k[1];
		Quad.quad(g, theme.tex("ribbon"), 0, x[0], topY0, x[1], topY1, x[1], botY1, x[0], botY0, 0, 0, 1, 0.7f, mulTint(RIBBON, rShade));
	}

	/**
	 * The player's own arm (his skin, with the sleeve layer): reaches in from below, holds the page edge while it turns
	 * and goes away again. Right arm for turning forward, left arm for turning back.
	 */
	private void drawHand(DrawContext g, float t, float[] edge) {
		AbstractClientPlayerEntity player = client.player;
		if (player == null) return;
		boolean right = forward;
		// start: the edge where the turn begins (outer edge of the page, low)
		float pt = pageTop();
		float startX = right ? rightPageX(openSpine) + pw * 0.95f : leftPageX(openSpine) + pw * 0.05f;
		float startY = pt + ph * 0.8f;
		float outX = right ? width * 0.86f : width * 0.14f, outY = height + ph * 0.25f;
		float hx, hy;
		if (t < 0.2f) {
			float k = Anim.out(t / 0.2f);
			hx = Anim.lerp(outX, startX, k);
			hy = Anim.lerp(outY, startY, k);
		} else if (t < 0.84f) {
			hx = edge[0];
			hy = edge[1];
		} else {
			float k = Anim.in((t - 0.84f) / 0.16f);
			float endX = right ? leftPageX(openSpine) + pw * 0.12f : rightPageX(openSpine) + pw * 0.88f;
			hx = Anim.lerp(endX, right ? width * 0.62f : width * 0.38f, k);
			hy = Anim.lerp(pt + ph * 0.78f, outY + ph * 0.3f, k);
		}
		drawArm(g, hx, hy, right);
	}

	/** The player's bare arm with the hand at (hx, hy), coming from a shoulder below the screen. */
	private void drawArm(DrawContext g, float hx, float hy, boolean right) {
		drawArm(g, hx, hy, right, right ? width * 0.78f : width * 0.22f, height + ph * 0.55f);
	}

	/** The arm reaching in from the side of the screen (for the ribbon, which goes round the book). */
	private void drawArmFromSide(DrawContext g, float hx, float hy, boolean right) {
		drawArm(g, hx, hy, right, right ? width + ph * 0.1f : -ph * 0.1f, hy + ph * 0.45f);
	}

	private void drawArm(DrawContext g, float hx, float hy, boolean right, float shX, float shY) {
		AbstractClientPlayerEntity player = client.player;
		if (player == null) return;
		// the shoulder stays off the screen: the arm points from there to the hand
		float ang = (float) Math.atan2(shY - hy, shX - hx); // direction hand -> shoulder
		float size = ph * 0.85f;
		// an arm that would end in the air is stretched a bit, so it always comes from outside the screen
		float reach = (float) Math.hypot(shX - hx, shY - hy), armLen = size * 12 / 16f;
		float stretch = Math.max(1, Math.min(1.5f, reach / armLen));
		var m = g.getMatrices();
		g.draw();
		m.push();
		m.translate(hx, hy, 400);
		// model: arm hangs along +y from the shoulder to the hand; turn it so the hand end is at (hx, hy)
		m.multiply(RotationAxis.POSITIVE_Z.rotation(ang + (float) Math.PI / 2));
		m.scale(size, size * stretch, -size);
		m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(right ? 160 : -160));
		m.translate(right ? 6 / 16f : -6 / 16f, -11 / 16f, 0);
		DiffuseLighting.method_34742();
		VertexConsumerProvider.Immediate vc = client.getBufferBuilders().getEntityVertexConsumers();
		RenderSystem.enableDepthTest();
		try {
			// only the bare arm and sleeve of the skin: the game's own arm drawing also carries whatever
			// other mods hang onto it (armor, cosmetics, items), which looks wrong over a book
			PlayerEntityRenderer r = (PlayerEntityRenderer) client.getEntityRenderDispatcher().getRenderer(player);
			var model = r.getModel();
			var arm = right ? model.rightArm : model.leftArm;
			var sleeve = right ? model.rightSleeve : model.leftSleeve;
			var skin = player.getSkinTextures().texture();
			int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
			arm.resetTransform();
			arm.visible = true;
			arm.render(m, vc.getBuffer(net.minecraft.client.render.RenderLayer.getEntitySolid(skin)), light, net.minecraft.client.render.OverlayTexture.DEFAULT_UV);
			if (player.isPartVisible(right ? net.minecraft.entity.player.PlayerModelPart.RIGHT_SLEEVE : net.minecraft.entity.player.PlayerModelPart.LEFT_SLEEVE)) {
				sleeve.resetTransform();
				sleeve.visible = true;
				sleeve.render(m, vc.getBuffer(net.minecraft.client.render.RenderLayer.getEntityTranslucent(skin)), light, net.minecraft.client.render.OverlayTexture.DEFAULT_UV);
			}
		} catch (Throwable ignored) {
			// another player model mod: no hand then
		}
		vc.draw();
		DiffuseLighting.enableGuiDepthLighting();
		m.pop();
	}

	// ------------------------------------------------------------------ pictures of double pages

	private void ensureFb() {
		Framebuffer main = client.getFramebuffer();
		int w = main.textureWidth, h = main.textureHeight;
		if (fbA == null) {
			fbA = new SimpleFramebuffer(w, h, true, MinecraftClient.IS_SYSTEM_MAC);
			fbB = new SimpleFramebuffer(w, h, true, MinecraftClient.IS_SYSTEM_MAC);
		} else if (fbA.textureWidth != w || fbA.textureHeight != h) {
			fbA.resize(w, h, MinecraftClient.IS_SYSTEM_MAC);
			fbB.resize(w, h, MinecraftClient.IS_SYSTEM_MAC);
		}
	}

	private int snapOf = -1;

	private void ensureSnapshot(SimpleFramebuffer fb, int index) {
		ensureFb();
		if (snapOf != index || !snapsReady) {
			snapshot(fbA, index);
			snapOf = index;
			snapsReady = true;
		}
	}

	/** Draws both pages of a double page (open position) into a picture. */
	private void snapshot(SimpleFramebuffer fb, int index) {
		DrawContext g = new DrawContext(client, client.getBufferBuilders().getEntityVertexConsumers());
		fb.setClearColor(0, 0, 0, 0);
		fb.clear(MinecraftClient.IS_SYSTEM_MAC);
		fb.beginWrite(true);
		int hl = hoverLeft, hr = hoverRight;
		hoverLeft = hoverRight = -1;
		Pages.Spread sp = spreads.get(Math.max(0, Math.min(spreads.size() - 1, index)));
		Quad.intoSnapshot = true;
		try {
			drawPage(g, sp, true, leftPageX(openSpine), pageTop());
			drawPage(g, sp, false, rightPageX(openSpine), pageTop());
			g.draw();
		} finally {
			Quad.intoSnapshot = false;
			RenderSystem.defaultBlendFunc();
		}
		hoverLeft = hl;
		hoverRight = hr;
		client.getFramebuffer().beginWrite(true);
		if (fb == fbA) snapOf = index;
	}

	private Rect pageRectInSnapshot(boolean left) {
		double gs = client.getWindow().getScaleFactor();
		Framebuffer main = client.getFramebuffer();
		float x = left ? leftPageX(openSpine) : rightPageX(openSpine), y = pageTop();
		float u0 = (float) (x * gs / main.textureWidth), u1 = (float) ((x + pw) * gs / main.textureWidth);
		float v0 = 1 - (float) (y * gs / main.textureHeight), v1 = 1 - (float) ((y + ph) * gs / main.textureHeight);
		return new Rect(x, y, pw, ph, u0, v0, u1, v1);
	}

	// ------------------------------------------------------------------ sounds of the opening

	private int lastSoundPhase = -1;

	private void sounds(float t) {
		if (!Config.get().bookSounds) return;
		int ph = state == State.OPENING ? (t > 0.42f ? 3 : t > 0.16f ? 2 : t > 0.01f ? 1 : 0) : (t > 0.6f ? 3 : t > 0.3f ? 2 : t > 0.02f ? 1 : 0);
		if (ph == lastSoundPhase) return;
		lastSoundPhase = ph;
		if (state == State.OPENING) {
			if (ph == 1) sound(SoundEvents.ITEM_ARMOR_EQUIP_LEATHER.value(), 1.1f);
			if (ph == 2) sound(SoundEvents.ITEM_ARMOR_EQUIP_LEATHER.value(), 0.8f);
			if (ph == 3) sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.8f);
		} else {
			if (ph == 1) sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.7f);
			if (ph == 3) sound(SoundEvents.ITEM_BOOK_PUT, 1f);
		}
	}

	private void sound(SoundEvent e, float pitch) {
		if (!Config.get().bookSounds) return;
		client.getSoundManager().play(PositionedSoundInstance.master(e, pitch, 0.7f));
	}

	// ------------------------------------------------------------------ input

	private int hitAt(Pages.Page p, double mx, double my, float px, float py) {
		double ux = (mx - px) / s, uy = (my - py) / s;
		for (int i = p.hits.size() - 1; i >= 0; i--) if (p.hits.get(i).over(ux, uy)) return i;
		return -1;
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (slip != null) return slip.click(mx, my, button);
		if (!Store.loaded()) return super.mouseClicked(mx, my, button);
		switch (state) {
			case CLOSED -> {
				if (mx >= closedSpine && mx < closedSpine + cw && my >= top && my < top + ch) {
					open();
					return true;
				}
				return false;
			}
			case OPEN -> {
				return clickOpen(mx, my, button);
			}
			case TURNING -> {
				// a click while turning: go on to the next one
				if (mx > openSpine) queued = Math.min(spreads.size() - 1, turnTo + 1);
				else queued = Math.max(0, turnTo - 1);
				return true;
			}
			default -> {
				return true;
			}
		}
	}

	private void open() {
		if (Config.get().animOpen) setState(State.OPENING);
		else setState(State.OPEN);
	}

	private boolean clickOpen(double mx, double my, int button) {
		float spine = openSpine, pt = pageTop();
		Pages.Spread sp = spreads.get(cur);
		// ribbons for the kinds
		Kind[] ks = Kind.values();
		for (int i = 0; i < ks.length; i++) {
			Rect r = tabRect(spine, i);
			if (r.over(mx, my)) {
				if (kinds.contains(ks[i]) && kinds.size() > 1) kinds.remove(ks[i]);
				else kinds.add(ks[i]);
				if (button == 1) { // right click: only this kind / all again
					boolean only = kinds.size() == 1 && kinds.contains(ks[i]);
					kinds.clear();
					if (only) kinds.addAll(EnumSet.allOf(Kind.class));
					else kinds.add(ks[i]);
				}
				sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.6f);
				relayout = true;
				return true;
			}
		}
		if (findRect(spine).over(mx, my)) {
			askText("Find in the journal", "letters, a word or #tag – empty shows all again", query, v -> {
				query = v.trim();
				expanded = -1;
				relayout = true;
				layoutIfNeeded();
				cur = query.isEmpty() ? todayIndex() : indexOf("search", 0);
			});
			return true;
		}
		if (settingsRect(spine).over(mx, my)) {
			startTurn(sp.settings ? todayIndex() : indexOf("settings", 0));
			return true;
		}
		// red ribbon: left click goes to the marked page, right click puts the bookmark here (or takes it out)
		Rect rt = ribbonTailRect(spine);
		if (mx >= rt.x && mx < rt.x + rt.w && my > pt + ph && my < rt.y + rt.h) {
			if (button == 1) {
				toggleBookmark();
			} else if (ribbonTarget() != cur) startTurn(ribbonTarget());
			return true;
		}
		float lx = leftPageX(spine), rx = rightPageX(spine);
		int hl = hitAt(sp.left, mx, my, lx, pt), hr = hitAt(sp.right, mx, my, rx, pt);
		if (hl >= 0 && button == 0) {
			sp.left.hits.get(hl).action().run();
			return true;
		}
		if (hr >= 0 && button == 0) {
			sp.right.hits.get(hr).action().run();
			return true;
		}
		// lower corners turn the page
		boolean inLeft = mx >= lx && mx < lx + pw && my >= pt && my < pt + ph, inRight = mx >= rx && mx < rx + pw && my >= pt && my < pt + ph;
		if (inLeft && my > pt + ph - 24 * s) {
			startTurn(cur - 1);
			return true;
		}
		if (inRight && my > pt + ph - 24 * s) {
			startTurn(cur + 1);
			return true;
		}
		if (mx < lx || mx > rx + pw) {
			// outside the book: nothing
			return false;
		}
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		if (slip != null || state != State.OPEN && state != State.TURNING) return true;
		int to = v < 0 ? cur + 1 : cur - 1;
		if (state == State.TURNING) queued = Math.max(0, Math.min(spreads.size() - 1, v < 0 ? turnTo + 1 : turnTo - 1));
		else startTurn(to);
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (slip != null) return slip.key(key, scan, mods);
		if (key == GLFW.GLFW_KEY_ESCAPE || PoxJournal.openKey.matchesKey(key, scan)) {
			close();
			return true;
		}
		if (state == State.CLOSED && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_SPACE)) {
			open();
			return true;
		}
		if (state == State.OPEN) {
			switch (key) {
				case GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_PAGE_DOWN -> startTurn(cur + 1);
				case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_PAGE_UP -> startTurn(cur - 1);
				case GLFW.GLFW_KEY_HOME -> startTurn(0);
				case GLFW.GLFW_KEY_END -> startTurn(todayIndex());
				case GLFW.GLFW_KEY_N -> noteNextTick = true;
				case GLFW.GLFW_KEY_F -> findNextTick = true;
				default -> {
					return super.keyPressed(key, scan, mods);
				}
			}
			return true;
		}
		return super.keyPressed(key, scan, mods);
	}

	private boolean noteNextTick, findNextTick;

	@Override
	public void tick() {
		if (noteNextTick) {
			noteNextTick = false;
			newNote();
		}
		if (findNextTick) {
			findNextTick = false;
			clickOpen(findRect(openSpine).x + 2, findRect(openSpine).y + 2, 0);
		}
		if (slip != null) slip.tick();
	}

	@Override
	public boolean charTyped(char c, int mods) {
		if (slip != null) return slip.charTyped(c, mods);
		return super.charTyped(c, mods);
	}

	@Override
	public void close() {
		if (slip != null) {
			slip = null;
			return;
		}
		boolean anim = Config.get().animOpen && Store.loaded() && (state == State.OPEN);
		if (anim) {
			setState(State.CLOSING);
			return;
		}
		if (state == State.CLOSING) return;
		finishClose();
	}

	private void finishClose() {
		Store.save();
		client.setScreen(parent);
	}

	@Override
	public void removed() {
		if (fbA != null) {
			fbA.delete();
			fbB.delete();
			fbA = fbB = null;
		}
		Photos.freeAll();
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	// ------------------------------------------------------------------ tooltip in the book's style

	private void tooltip(DrawContext g, int mx, int my) {
		String tip = null;
		Pages.Spread sp = spreads.get(cur);
		if (hoverLeft >= 0 && hoverLeft < sp.left.hits.size()) tip = sp.left.hits.get(hoverLeft).tip();
		if (hoverRight >= 0 && hoverRight < sp.right.hits.size()) tip = sp.right.hits.get(hoverRight).tip();
		Kind[] ks = Kind.values();
		for (int i = 0; i < ks.length; i++) {
			if (tabRect(openSpine, i).over(mx, my)) tip = ks[i].plural + (kinds.contains(ks[i]) ? " (shown)" : " (hidden)") + " · right click: only these";
		}
		if (findRect(openSpine).over(mx, my)) tip = "Find  [F]";
		Rect rt = ribbonTailRect(openSpine);
		if (mx >= rt.x && mx < rt.x + rt.w && my > pageTop() + ph && my < rt.y + rt.h) {
			boolean here = ribbonTarget() == cur;
			tip = (bookmarkSet() ? (here ? "Your bookmark" : "To your bookmark") : (here ? "Today" : "To today"))
				+ " · right click: " + (bookmarkSet() && bookmarkKey(cur).equals(Store.data().bookmark) ? "take the bookmark out" : "bookmark this page");
		}
		if (settingsRect(openSpine).over(mx, my)) tip = spreads.get(cur).settings ? "Back to today" : "Settings";
		if (tip == null) return;
		var it = theme.italic();
		int w = Ink.width(tip, it) + 12;
		float x = Math.min(mx + 10, width - w - 2), y = my - 18;
		Quad.rect(g, theme.tex("slip"), x, y, w, 15, 0xFFFFFFFF);
		Ink.draw(g, tip, it, x + 6, y + 4, theme.ink());
	}

	// ------------------------------------------------------------------ Pages.Actions

	@Override
	public void toggle(Entry e) {
		expanded = expanded == e.id ? -1 : e.id;
		sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.8f);
		relayout = true;
	}

	@Override
	public boolean expanded(Entry e) {
		return expanded == e.id;
	}

	@Override
	public void editNote(Entry e) {
		askText("Your note", "“" + e.title + "”", e.note, v -> {
			e.note = v.trim();
			Store.changed();
		});
	}

	@Override
	public void addTag(Entry e) {
		List<String> all = Store.allTags();
		String hint = all.isEmpty() ? "one word, e.g. base-trip" : "yours: " + String.join(", ", all.subList(0, Math.min(5, all.size())));
		askText("A tag", hint, "", v -> {
			String t = v.trim().toLowerCase(Locale.ROOT).replaceAll("^#", "").replaceAll("\\s+", "-");
			if (t.isEmpty() || e.tags.contains(t)) return;
			e.tags.add(t);
			if (!Store.data().tags.contains(t)) Store.data().tags.add(t);
			Store.changed();
		});
	}

	@Override
	public void removeTag(Entry e, String tag) {
		e.tags.remove(tag);
		Store.changed();
	}

	@Override
	public void copy(Entry e) {
		client.keyboard.setClipboard(e.coords());
		note("Copied: " + e.coords());
	}

	@Override
	public void waypoint(Entry e) {
		boolean ok = PoxWaypoints.add(e.title, e.dim, e.x, e.y, e.z, e.kind().color & 0xFFFFFF);
		note(ok ? "Marked on the map" : "No map took it");
	}

	@Override
	public void openPicture(Entry e) {
		if (e.file == null || e.file.contains("/") || e.file.contains("\\") || e.file.contains("..")) return;
		File f = new File(new File(client.runDirectory, "screenshots"), e.file);
		if (f.isFile()) Util.getOperatingSystem().open(f);
		else note("The picture is gone");
	}

	@Override
	public void finish(Entry e) {
		Builds.finish(e);
	}

	@Override
	public void pin(Entry e) {
		e.pinned = !e.pinned;
		Store.changed();
	}

	@Override
	public void rewrite(Entry e) {
		askText("Rewrite", "the line in the journal", e.title, v -> {
			if (!v.isBlank()) {
				e.title = v.trim();
				Store.changed();
			}
		});
	}

	@Override
	public void tearOut(Entry e) {
		Runnable go = () -> {
			if (expanded == e.id) expanded = -1;
			Store.remove(e);
			sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.6f);
		};
		if (!Config.get().confirmDelete) {
			go.run();
			return;
		}
		slip = new Slip("Tear this out?", "“" + e.title + "” – it cannot be written back.", null, null);
		slip.yes = "tear out";
		slip.no = "keep it";
		slip.onYes = go;
		slip.init();
	}

	@Override
	public void newNote() {
		askText("A line for today", "your position is written with it", "", v -> {
			if (v.isBlank()) return;
			Entry e = new Entry();
			e.kind = Kind.NOTE.name();
			e.manual = true;
			e.title = v.trim();
			e.detail = "Your note";
			Recorder.at(e, client);
			Store.add(e);
		});
	}

	@Override
	public void newProject() {
		askText("A build project", "its name – blocks you place within 64 blocks count into it", "", v -> {
			Entry e = Builds.startProject(v);
			if (e != null) expanded = e.id;
		});
	}

	@Override
	public void editRare() {
		Config c = Config.get();
		askText("Rare items", "item ids, with commas (\"diamond\" = minecraft:diamond)", String.join(", ", c.rareList), v -> {
			List<String> l = new ArrayList<>();
			for (String x : v.split("[,\\s]+")) {
				String t = x.trim().toLowerCase(Locale.ROOT);
				if (!t.isEmpty()) l.add(t.contains(":") ? t : "minecraft:" + t);
			}
			c.rareList = l;
			c.save();
		});
	}

	@Override
	public void openFolder() {
		File f = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("poxjournal").resolve("worlds").toFile();
		f.mkdirs();
		Util.getOperatingSystem().open(f);
	}

	@Override
	public void moveHud() {
		dev.pox.poxjournal.core.PoxHud.openEditor(this);
	}

	@Override
	public void jump(Entry e) {
		query = "";
		expanded = e.id;
		kinds.add(e.kind());
		relayout = true;
		layoutIfNeeded();
		int target = indexOf("day:" + e.day(), 0);
		// the entry may be on a later "continued" double page
		for (int i = Math.max(0, target); i < spreads.size(); i++) {
			if (!spreads.get(i).key.equals("day:" + e.day())) break;
			boolean here = false;
			for (Pages.Hit h : spreads.get(i).left.hits) here |= "Close".equals(h.tip());
			for (Pages.Hit h : spreads.get(i).right.hits) here |= "Close".equals(h.tip());
			if (here) target = i;
		}
		startTurn(target);
	}

	@Override
	public void relayout() {
		relayout = true;
	}

	@Override
	public Identifier photo(Entry e) {
		return Photos.get(e.file);
	}

	@Override
	public String owner() {
		return client.getSession().getUsername();
	}

	private String flash;
	private long flashAt;

	private void note(String s) {
		flash = s;
		flashAt = Anim.now();
	}

	private void askText(String title, String hint, String value, Consumer<String> done) {
		slip = new Slip(title, hint, value, done);
		slip.init();
	}

	// ------------------------------------------------------------------ the slip (input / question)

	private final class Slip {
		final String title, hint;
		final Consumer<String> done;
		String yes = "write", no = "cancel";
		Runnable onYes;
		TextFieldWidget field;
		final String value;
		float x, y, w, h;

		Slip(String title, String hint, String value, Consumer<String> done) {
			this.title = title;
			this.hint = hint;
			this.value = value;
			this.done = done;
		}

		/** Scale of the slip: the same as the book's writing (at least 1). */
		float k = 1;

		void init() {
			k = Math.max(1f, Math.min(s, (width - 20) / 260f));
			w = 260;
			h = done == null ? 70 : 84;
			x = 0;
			y = 0;
			if (done != null) {
				field = new TextFieldWidget(textRenderer, 16, 40, (int) w - 32, 14, Text.literal(title));
				field.setMaxLength(400);
				field.setDrawsBackground(false);
				field.setEditableColor(theme == null ? 0x3B2716 : theme.blueInk() & 0xFFFFFF);
				var st = (theme == null ? Theme.PAINTED : theme).hand();
				field.setRenderTextProvider((s0, i) -> OrderedText.styledForwardsVisitedString(s0, st));
				field.setText(value == null ? "" : value);
				field.setFocused(true);
				setFocused(field);
			}
		}

		void tick() {
		}

		/** Screen point -> slip point. */
		double lx(double mx) {
			return (mx - width / 2.0) / k + w / 2.0;
		}

		double ly(double my) {
			return (my - height / 2.0) / k + h / 2.0;
		}

		void render(DrawContext g, int mx, int my, float delta) {
			g.fill(0, 0, width, height, 0x66000000);
			Theme th = theme == null ? Theme.PAINTED : theme;
			var m = g.getMatrices();
			m.push();
			m.translate(width / 2f, height / 2f, 500);
			m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-0.8f));
			m.scale(k, k, 1);
			m.translate(-w / 2, -h / 2, 0);
			int lmx = (int) lx(mx), lmy = (int) ly(my);
			Quad.rect(g, th.tex("slip"), x, y, w, h, 0xFFFFFFFF);
			Ink.draw(g, title, th.title(), x + 14, y + 10, th.ink(), th.titleScale() * 0.75f);
			Ink.draw(g, Ink.trim(hint, th.italic(), (int) w - 28), th.italic(), x + 14, y + 26, th.faded());
			if (field != null) {
				Ink.underline(g, x + 14, y + 52, w - 28, Quad.alpha(th.faded(), 0.7f));
				field.render(g, lmx, lmy, delta);
			}
			float by = y + h - 16;
			boolean hy = overYes(lmx, lmy), hn = overNo(lmx, lmy);
			Ink.draw(g, yes, th.italic(), yesX(), by, done == null ? th.redInk() : th.ink());
			Ink.underline(g, yesX(), by + 9, Ink.width(yes, th.italic()), Quad.alpha(th.ink(), hy ? 0.9f : 0.3f));
			Ink.draw(g, no, th.italic(), noX(), by, th.faded());
			Ink.underline(g, noX(), by + 9, Ink.width(no, th.italic()), Quad.alpha(th.faded(), hn ? 0.9f : 0.3f));
			m.pop();
		}

		float yesX() {
			return x + w - 16 - Ink.width(yes, theme.italic());
		}

		float noX() {
			return yesX() - 16 - Ink.width(no, theme.italic());
		}

		boolean overYes(double mx, double my) {
			return mx >= yesX() - 2 && mx < yesX() + Ink.width(yes, theme.italic()) + 2 && my >= y + h - 18 && my < y + h - 4;
		}

		boolean overNo(double mx, double my) {
			return mx >= noX() - 2 && mx < noX() + Ink.width(no, theme.italic()) + 2 && my >= y + h - 18 && my < y + h - 4;
		}

		boolean click(double mx0, double my0, int button) {
			double mx = lx(mx0), my = ly(my0);
			if (overYes(mx, my)) {
				accept();
				return true;
			}
			if (overNo(mx, my) || mx < x || mx > x + w || my < y || my > y + h) {
				slip = null;
				return true;
			}
			if (field != null) field.mouseClicked(mx, my, button);
			return true;
		}

		void accept() {
			slip = null;
			if (done != null) done.accept(field.getText());
			if (onYes != null) onYes.run();
			relayout = true;
		}

		boolean key(int key, int scan, int mods) {
			if (key == GLFW.GLFW_KEY_ESCAPE) {
				slip = null;
				return true;
			}
			if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
				accept();
				return true;
			}
			if (field != null) field.keyPressed(key, scan, mods);
			return true;
		}

		boolean charTyped(char c, int mods) {
			if (field != null) field.charTyped(c, mods);
			return true;
		}
	}
}
