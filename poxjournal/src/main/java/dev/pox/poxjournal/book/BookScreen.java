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
import java.util.HashSet;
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

	/** Opened right after a picture: write its caption. */
	public static Entry pendingCaption;

	public BookScreen(Screen parent, boolean settings) {
		this(parent, settings, false);
	}

	/** fromShelf: taken out of the shelf (closing puts it back and returns there). */
	public BookScreen(Screen parent, boolean settings, boolean fromShelf) {
		super(Text.literal("PoxJournal"));
		this.parent = parent;
		this.toSettings = settings;
		this.fromShelf = fromShelf;
	}

	private final boolean fromShelf;

	// ------------------------------------------------------------------ setup

	@Override
	protected void init() {
		Config c = Config.get();
		// not in a world: the shelf with the books there are
		if (!Store.loaded() && !fromShelf && !Store.books().isEmpty()) {
			client.setScreen(new ShelfScreen(parent));
			return;
		}
		if (state == null) {
			boolean open = c.startOpen || !Store.loaded() || pendingCaption != null;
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
		Config c = Config.get();
		if (c.lookPerWorld && Store.loaded() && !Store.data().theme.isEmpty()) return Theme.of(Store.data().theme);
		return Theme.of(c.theme);
	}

	private int writing = -1;

	private void layoutIfNeeded() {
		Theme t = wantedTheme();
		Config c = Config.get();
		Theme.strong = c.strongInk;
		if (t != theme || c.writing != writing) {
			theme = t;
			writing = c.writing;
			pages = new Pages(t, c.writing);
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
			if (!toSettings && c.rememberPage && Store.loaded() && !Store.data().lastPage.isEmpty()) {
				String lp = Store.data().lastPage;
				int hash = lp.lastIndexOf('#');
				try {
					int i = indexOf(hash > 0 ? lp.substring(0, hash) : lp, hash > 0 ? Integer.parseInt(lp.substring(hash + 1)) : 0);
					if (i >= 0) cur = i;
				} catch (Exception ignored) {
				}
			}
			// the place the book was closed at, offered for a while ("continue reading")
			if (!toSettings && !c.rememberPage && Store.loaded() && !Store.data().lastPage.isEmpty()) {
				String lp = Store.data().lastPage;
				int hash = lp.lastIndexOf('#');
				try {
					int i = indexOf(hash > 0 ? lp.substring(0, hash) : lp, hash > 0 ? Integer.parseInt(lp.substring(hash + 1)) : 0);
					if (i > 0 && i != cur) {
						continueIdx = i;
						continueAt = Anim.now();
					}
				} catch (Exception ignored) {
				}
			}
			if (pendingCaption != null) {
				Entry e = pendingCaption;
				pendingCaption = null;
				int i = indexOf("day:" + e.day(), 99);
				if (i >= 0) cur = i;
				editNote(e);
			}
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
		checkArrivals();
		geometry();
		long now = clockTick();
		lastMx = mx;
		lastMy = my;
		float speed = Math.max(0.25f, Config.get().animSpeed);
		// Shift held: leaf through quickly
		if (state == State.TURNING && hasShiftDown()) speed *= 3;
		switch (state) {
			case CLOSED -> {
				drawClosedOrOpening(g, 0, mx, my);
				if (shelfShown()) {
					Rect r = shelfLink();
					boolean hv = r.over(mx, my);
					var it = theme.italic();
					String t = "the shelf (" + Store.books().size() + " books)";
					Ink.draw(g, t, it, r.x, r.y, hv ? 0xFFFFE6B0 : 0xFFD8C8A4);
					Ink.underline(g, r.x, r.y + 10, r.w, hv ? 0xCCFFE6B0 : 0x66D8C8A4);
				}
			}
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
		if (savePicture && state == State.OPEN) {
			savePicture = false;
			savePagesPicture();
		}
		// the candle stays under a picture that is looked at big
		if (lightbox == null) drawCandle(g, now);
		drawMemory(g, mx, my);
		drawContinue(g, mx, my);
		drawPreview(g, mx, my);
		drawUndo(g, mx, my);
		drawToolbar(g, mx, my);
		if (flash != null && Anim.now() - flashAt < 2200) {
			var it = theme.italic();
			int w = Ink.width(flash, it) + 16;
			float x = (width - w) / 2f, y = top - 2;
			Quad.rect(g, theme.tex("slip"), x, y - 16, w, 16, 0xFFFFFFFF);
			Ink.draw(g, flash, it, x + 8, y - 12, theme.ink());
		}
		drawGlue(g);
		drawStampAnim(g);
		drawSpecies(g, mx, my);
		if (slip != null) slip.render(g, mx, my, delta);
		else if (state == State.OPEN && lightbox == null && species == null) tooltip(g, mx, my);
		drawLightbox(g, mx, my);
		if (slip == null && reopenSpecies != null) {
			species = reopenSpecies;
			reopenSpecies = null;
		}
		// a new paper: tossed onto the (closed) book once it is drawn
		if (pendingHerald != null && slip == null) {
			var is = pendingHerald;
			pendingHerald = null;
			client.setScreen(new HeraldScreen(this, true, is));
		}
	}

	// ------------------------------------------------------------------ the candle in the dark

	/** The left hand holds a candle (it is dark where the player stands). */
	private boolean candleOn;
	private float candleIn; // 0..1, the candle coming in / going away
	private long candleLast;

	private boolean darkHere() {
		var mc = client;
		if (mc.player == null || mc.world == null) return false;
		var pos = mc.player.getBlockPos().up();
		int block = mc.world.getLightLevel(net.minecraft.world.LightType.BLOCK, pos);
		int sky = mc.world.getLightLevel(net.minecraft.world.LightType.SKY, pos) - mc.world.getAmbientDarkness();
		int light = Math.max(block, sky);
		// a little hysteresis, so it does not come and go at the edge of a torch's light
		return candleOn ? light < 8 : light < 6;
	}

	/** The light's last place on the screen (for grabbing it). */
	private float lightHandX, lightHandY, lightSize;
	private float[] lightBox;
	/** Dragging the light: where it was grabbed, relative to the hand. */
	private boolean lightDrag;
	private float lightGrabX, lightGrabY;

	/** Where the hand holds the light: the player's place for it, else left of the book's tabs. */
	private float[] lightHome(Lights.Light held, float size) {
		Config c = Config.get();
		float hx, hy;
		if (c.lightMoved) {
			hx = leftPageX(openSpine) + c.lightDx * ph;
			hy = pageTop() + c.lightDy * ph;
		} else {
			boolean hangs = held != null && held.hangs();
			// a grip on the side (K1's ring): the light stands right of the hand
			boolean side = held != null && Math.abs(held.grip()[0] - held.center()[0]) > 3;
			float tabs = leftTabRect(openSpine, 0).x;
			hx = tabs - size * (side ? 1.05f : 0.6f);
			hy = pageTop() + ph * (hangs ? 0.5f : 0.72f);
		}
		hx = Math.max(size * 0.35f, Math.min(width - size * 0.35f, hx));
		hy = Math.max(size * 0.3f, Math.min(height - size * 0.2f, hy));
		return new float[] {hx, hy};
	}

	/** The mouse is on the light in the hand (with a little room round it). */
	private boolean overLight(double mx, double my) {
		if (!candleOn || candleIn < 0.9f || lightBox == null) return false;
		float pad = lightSize * 0.08f;
		return mx >= lightBox[0] - pad && mx <= lightBox[2] + pad && my >= lightBox[1] - pad && my <= lightBox[3] + pad
			|| Math.hypot(mx - lightHandX, my - lightHandY) < lightSize * 0.25f;
	}

	private void drawCandle(DrawContext g, long now) {
		Config c = Config.get();
		boolean want = c.candle && Store.loaded() && darkHere() && state != State.CLOSED;
		long dt = candleLast == 0 ? 0 : Math.min(100, now - candleLast);
		candleLast = now;
		float step = c.calm ? 1 : dt / 500f;
		candleIn = Anim.clamp(candleIn + (want ? step : -step));
		candleOn = candleIn > 0.5f || want;
		if (candleIn <= 0) {
			candleOn = false;
			return;
		}
		float e = Anim.inOut(candleIn);
		// the arm reaches in from the left and holds the light by its grip (a lantern hangs from its handle and swings
		// a little, a candlestick is held by its ring), low at the left page
		Lights.Light held = Lights.get(c.light);
		boolean hangs = held != null && held.hangs();
		float size = ph * 0.32f;
		// where it is held: left of the book and its tabs, so it covers nothing (a candlestick held by its side ring
		// stands right of the hand, so the hand goes further out); the player can drag it anywhere
		float[] hp = lightHome(held, size);
		float hx = hp[0], hy = hp[1];
		float handX = Anim.lerp(-ph * 0.4f, hx, e), handY = Anim.lerp(hy + ph * 0.3f, hy, e);
		lightHandX = handX;
		lightHandY = handY;
		lightSize = size;
		double tm = now / 1000.0;
		// the flame flickers, the light turns and swings a little (not in the calm book)
		float flick = c.calm ? 1 : (float) (1 + 0.035 * Math.sin(tm * 11.3) + 0.025 * Math.sin(tm * 23.7 + 1.3) + 0.02 * Math.sin(tm * 5.1));
		// a light held by a ring on its side turns that side to the hand
		float yaw0 = hangs ? -35 : 145;
		float yaw = c.calm ? yaw0 : (float) (yaw0 + 7 * Math.sin(tm * 0.6));
		float swing = c.calm || !hangs ? 0 : (float) (3.5 * Math.sin(tm * 1.7) + 1.5 * Math.sin(tm * 0.9 + 1));
		float[] lp = Lights.lightPos(c.light, handX, handY, size, yaw, swing);
		lightBox = Lights.screenBox(c.light, handX, handY, size, yaw, swing);
		float flameX = lp[0], flameY = lp[1];
		int col = Lights.color(c.light, c.neutralLight);
		// the light falls on the journal: dark all round, clear where the light is. The pool lies between the light
		// and the middle of the book and reaches over the whole spread, brightest near the light, in its colour.
		float bookCx = openSpine, bookCy = pageTop() + ph / 2f;
		float lx = Anim.lerp(flameX, bookCx, 0.42f), ly = Anim.lerp(flameY, bookCy, 0.42f);
		float far = 0;
		for (float[] cnr : new float[][] {{leftPageX(openSpine), pageTop()}, {rightPageX(openSpine) + pw, pageTop()}, {rightPageX(openSpine) + pw, pageTop() + ph},
			{leftPageX(openSpine), pageTop() + ph}})
			far = Math.max(far, (float) Math.hypot(cnr[0] - lx, cnr[1] - ly));
		float r = far * 1.12f * flick;
		int dark = Quad.alpha(0xFF050505, 0.62f * e);
		int x0 = (int) Math.floor(lx - r), y0 = (int) Math.floor(ly - r), x1 = (int) Math.ceil(lx + r), y1 = (int) Math.ceil(ly + r);
		g.fill(0, 0, width, Math.max(0, y0), dark);
		g.fill(0, Math.min(height, y1), width, height, dark);
		g.fill(0, Math.max(0, y0), Math.max(0, x0), Math.min(height, y1), dark);
		g.fill(Math.min(width, x1), Math.max(0, y0), width, Math.min(height, y1), dark);
		Quad.rect(g, theme.tex("dark_hole"), x0, y0, x1 - x0, y1 - y0, dark);
		// the light's colour on the pages: multiplied on like real coloured light, strongest near it
		Quad.multiply = true;
		float rw = far * 1.05f * flick;
		Quad.rect(g, theme.tex("glow_pm"), flameX - rw, flameY - rw, rw * 2, rw * 2, Quad.alpha(col, 0.85f * e));
		Quad.multiply = false;
		RenderSystem.defaultBlendFunc();
		// the light, then the arm whose fist closes round the grip
		Lights.draw(g, c.light, handX, handY, 300, size, yaw, swing, flick);
		drawArmHolding(g, handX, handY);
		var m = g.getMatrices();
		m.push();
		m.translate(0, 0, 660);
		float fs = size * 0.55f * flick;
		Quad.additive = true;
		Quad.rect(g, theme.tex("glow"), flameX - fs, flameY - fs, fs * 2, fs * 2, Quad.alpha(Lights.color(c.light, false), 0.45f * e));
		Quad.additive = false;
		RenderSystem.defaultBlendFunc();
		m.pop();
	}

	// ------------------------------------------------------------------ "on this day" (30 days, a year ago)

	private List<Entry> memories;
	private LocalDate memoryDay;
	private String memoryWhen;
	private long memoryAt = -1;
	private boolean memoryLooked;

	private void findMemories() {
		memoryLooked = true;
		if (!Config.get().onThisDay || !Store.loaded()) return;
		LocalDate today = LocalDate.now();
		for (Object[] w : new Object[][] {{today.minusYears(1), "A year ago today"}, {today.minusDays(30), "30 days ago"}}) {
			LocalDate d = (LocalDate) w[0];
			List<Entry> es = new ArrayList<>(Store.of(d));
			if (es.isEmpty()) continue;
			es.sort((x, z) -> x.pinned != z.pinned ? (x.pinned ? -1 : 1) : Long.compare(x.time, z.time));
			memories = es.subList(0, Math.min(3, es.size()));
			memoryDay = d;
			memoryWhen = (String) w[1];
			memoryAt = Anim.now();
			return;
		}
	}

	private Rect memoryRect() {
		float w = Math.min(190, width * 0.3f), h = 18 + memories.size() * 11;
		return new Rect(rightPageX(openSpine) + pw + 22 * s, pageTop() + ph * 0.55f, w, h);
	}

	private void drawMemory(DrawContext g, int mx, int my) {
		if (state != State.OPEN && state != State.TURNING) return;
		if (!memoryLooked) findMemories();
		if (memories == null) return;
		long age = Anim.now() - memoryAt;
		if (age > 14000) {
			memories = null;
			return;
		}
		Rect r = memoryRect();
		if (r.x + r.w > width - 2) r = new Rect(width - r.w - 2, r.y, r.w, r.h);
		float a = Math.min(1, Math.min(age / 400f, (14000 - age) / 600f));
		boolean hv = r.over(mx, my);
		var m = g.getMatrices();
		m.push();
		m.translate(r.x + r.w / 2, r.y + r.h / 2, 200);
		m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(2f));
		m.translate(-r.w / 2, -r.h / 2, 0);
		Quad.rect(g, theme.tex("slip"), 0, 0, r.w, r.h, Quad.alpha(0xFFFFFFFF, a));
		Ink.draw(g, memoryWhen, theme.italic(), 7, 4, Quad.alpha(hv ? theme.redInk() : theme.faded(), a));
		float ly = 15;
		for (Entry e : memories) {
			Pages.symbol(g, theme, Pages.symbolName(e.kind()), 7, ly, 7, Quad.alpha(Pages.ink(e.kind()), a));
			Ink.draw(g, Ink.trim(e.title, theme.small(), (int) r.w - 22), theme.small(), 17, ly, Quad.alpha(theme.ink(), a));
			ly += 11;
		}
		m.pop();
	}

	private boolean clickMemory(double mx, double my) {
		if (memories == null || state != State.OPEN) return false;
		Rect r = memoryRect();
		if (r.x + r.w > width - 2) r = new Rect(width - r.w - 2, r.y, r.w, r.h);
		if (!r.over(mx, my)) return false;
		LocalDate d = memoryDay;
		memories = null;
		turnToDay(d);
		return true;
	}

	// ------------------------------------------------------------------ the open pages as a picture

	private boolean savePicture;

	private void savePagesPicture() {
		ensureFb();
		snapshot(fbA, cur);
		snapsReady = false;
		double gs = client.getWindow().getScaleFactor();
		int x0 = (int) (leftPageX(openSpine) * gs), y0 = (int) (pageTop() * gs);
		int w = (int) ((rightPageX(openSpine) + pw) * gs) - x0, h = (int) (ph * gs);
		try (net.minecraft.client.texture.NativeImage all = net.minecraft.client.util.ScreenshotRecorder.takeScreenshot(fbA)) {
			x0 = Math.max(0, Math.min(all.getWidth() - 1, x0));
			y0 = Math.max(0, Math.min(all.getHeight() - 1, y0));
			w = Math.min(w, all.getWidth() - x0);
			h = Math.min(h, all.getHeight() - y0);
			net.minecraft.client.texture.NativeImage out = new net.minecraft.client.texture.NativeImage(w, h, false);
			// the pictures keep the paper's torn edges see-through
			for (int yy = 0; yy < h; yy++) for (int xx = 0; xx < w; xx++) out.setColor(xx, yy, all.getColor(x0 + xx, y0 + yy));
			Pages.Spread sp = spreads.get(cur);
			String name = "journal_" + (sp.day != null ? sp.day.toString() : sp.key.replace(':', '_')) + "_" + System.currentTimeMillis() % 100000 + ".png";
			File dir = new File(client.runDirectory, "screenshots");
			dir.mkdirs();
			File f = new File(dir, name);
			Util.getIoWorkerExecutor().execute(() -> {
				try (out) {
					out.writeTo(f);
				} catch (Exception ex) {
					dev.pox.poxjournal.PoxJournal.LOG.warn("PoxJournal: could not save the page picture", ex);
				}
			});
			note("Saved as screenshots/" + name);
		} catch (Exception ex) {
			note("The picture could not be saved");
		}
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
		Pages.Hit hp = hoverLeft >= 0 ? sp.left.hits.get(hoverLeft) : hoverRight >= 0 ? sp.right.hits.get(hoverRight) : null;
		Entry pic = hp == null ? null : hp.picture();
		if (pic != previewEntry) {
			previewEntry = pic;
			previewSince = System.currentTimeMillis();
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
		// a little paper tag with the bookmark's note, tied to the end
		String nt = bookmarkSet() ? Store.data().bookmarkNote : "";
		if (!nt.isEmpty()) {
			var st = theme.hand();
			String shown = Ink.trim(nt, st, 70);
			float tw = Ink.width(shown, st) + 10, th0 = 12;
			var m = g.getMatrices();
			m.push();
			m.translate(cx + lean, y1 - 1, 0);
			m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-8));
			float k = Math.max(0.8f, Math.min(1.3f, s));
			m.scale(k, k, 1);
			Quad.rect(g, theme.tex("slip"), -3, 0, tw, th0, 0xFFF8EED8);
			Ink.draw(g, shown, st, 2, 2, theme.blueInk());
			m.pop();
		}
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
		if (off) Store.data().bookmarkNote = "";
		Store.changed();
		// taken out while today is open: it stays lying here, nothing to move
		boolean moves = off ? ribbonTarget() != cur : before != 0;
		if (animPages() && moves) {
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
		// one paper per sheet: the right page n and, on its back, the left page n + 1 (owner 2026-12-16: a dog-ear has
		// to show on both sides of the sheet), chosen by the right page's number
		int sheet = left ? no - 1 : no;
		int variant = Math.floorMod((int) (worldSeed() * 31 + sheet * 7L + 3), 10);
		return theme.tex((left ? "page_left_" : "page_right_") + variant);
	}

	private static int mulTint(int a, int b) {
		int r = ((a >> 16 & 255) * (b >> 16 & 255)) / 255, gg = ((a >> 8 & 255) * (b >> 8 & 255)) / 255, bl = ((a & 255) * (b & 255)) / 255;
		return 0xFF000000 | (r << 16) | (gg << 8) | bl;
	}

	/** One page: paper, writing, page number, corner label (also used for the pictures of a double page). */
	private void drawPage(DrawContext g, Pages.Spread sp, boolean left, float x, float y) {
		Pages.Page p = left ? sp.left : sp.right;
		if (sp.torn) {
			// torn out: the page under it shows, a ragged stub stays at the gutter
			Quad.rect(g, theme.tex(left ? "page_left" : "page_right"), x, y, pw, ph, Quad.gray(0.78f, 1));
			float sw = pw * 64 / 480f, sh = 7 * s;
			// the stub throws a shadow on the page under it, so the tear can be seen
			if (left) Quad.hshade(g, x + pw - sw - sh, y, sh, ph, 0x00000000, 0x66000000);
			else Quad.hshade(g, x + sw, y, sh, ph, 0x66000000, 0x00000000);
			Quad.rect(g, theme.tex(left ? "torn_left" : "torn_right"), left ? x + pw - sw : x, y, sw, ph, ageTint(sp));
			if (left && sp.day != null) {
				var m0 = g.getMatrices();
				m0.push();
				m0.translate(x, y, 0);
				m0.scale(s, s, 1);
				var it = theme.italic();
				String d0 = Pages.weekday(sp.day) + ", " + sp.day.getDayOfMonth() + " " + sp.day.getMonth().getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH);
				float mid = (pages.W - 64 * pages.W / 480f) / 2f;
				Ink.draw(g, d0, it, mid - Ink.width(d0, it) / 2f, pages.H / 2f - 8, Quad.alpha(theme.faded(), 0.75f));
				String t = "torn out";
				Ink.draw(g, t, it, mid - Ink.width(t, it) / 2f, pages.H / 2f + 4, Quad.alpha(theme.faded(), 0.6f));
				m0.pop();
			}
			return;
		}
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
		if (sp.rain) {
			// a rainy day: dried water stains (which one and how it lies: by the day)
			int v = Math.floorMod((int) (sp.day == null ? 0 : sp.day.toEpochDay()) + (left ? 0 : 1), 2);
			Quad.rect(g, theme.tex("rain_" + v), 0, 0, pages.W, pages.H, left ? 0 : 1, 0, left ? 1 : 0, 1, 0xE0FFFFFF);
		}
		if (!sp.flowers.isEmpty()) pressedFlowers(g, sp, left);
		Pages.draw(g, theme, p, left ? hoverLeft : hoverRight);
		drawSketch(g, pageKey(sp, left));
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

	/** Name of a page for its sketches: the double page's key, which one of that key, left or right. */
	private String pageKey(Pages.Spread sp, boolean left) {
		int nth = 0;
		for (Pages.Spread x : spreads) {
			if (x == sp) break;
			if (x.key.equals(sp.key)) nth++;
		}
		return sp.key + "#" + nth + (left ? ":L" : ":R");
	}

	/** A picked flower that lies flat when pressed (no leaves, saplings or blocks that draw as cubes). */
	public static boolean pressable(String itemId) {
		net.minecraft.util.Identifier id = net.minecraft.util.Identifier.tryParse(itemId);
		if (id == null || !net.minecraft.registry.Registries.ITEM.containsId(id)) return false;
		net.minecraft.item.ItemStack st = new net.minecraft.item.ItemStack(net.minecraft.registry.Registries.ITEM.get(id));
		return st.isIn(net.minecraft.registry.tag.ItemTags.SMALL_FLOWERS) || st.isIn(net.minecraft.registry.tag.ItemTags.TALL_FLOWERS);
	}

	/**
	 * First flowers of the day, dried and flat between the pages: in the free space under the writing (the page with
	 * the most room first), never over the entries; when both pages are full, small in the outer margin.
	 */
	private void pressedFlowers(DrawContext g, Pages.Spread sp, boolean left) {
		List<String> fl = new ArrayList<>();
		for (String f : sp.flowers) if (pressable(f)) fl.add(f);
		if (fl.isEmpty()) return;
		float bottomY = pages.H - pages.bottom - 2;
		float freeL = bottomY - Math.max(pages.top, sp.left.used) - 4, freeR = bottomY - Math.max(pages.top, sp.right.used) - 4;
		float big = 24;
		int per = (int) (pages.innerW() / (big + 4));
		// which flower goes where: first onto the page with more room, then the other, the rest into the margins
		int onR = freeR >= big ? Math.min(per, fl.size()) : 0, onL = 0;
		if (freeL >= big) onL = Math.min(per, fl.size() - onR);
		if (freeL > freeR && freeL >= big) {
			onL = Math.min(per, fl.size());
			onR = freeR >= big ? Math.min(per, fl.size() - onL) : 0;
		}
		var m = g.getMatrices();
		for (int i = 0; i < fl.size(); i++) {
			String f = fl.get(i);
			java.util.Random r = new java.util.Random(f.hashCode() + (sp.day == null ? 0 : sp.day.toEpochDay()));
			boolean leftFirst = freeL > freeR;
			int idx;
			boolean onLeft;
			boolean margin = false;
			if (leftFirst ? i < onL : i >= onR && i < onR + onL) {
				onLeft = true;
				idx = leftFirst ? i : i - onR;
			} else if (leftFirst ? i < onL + onR : i < onR) {
				onLeft = false;
				idx = leftFirst ? i - onL : i;
			} else {
				int k = i - onL - onR;
				onLeft = k % 2 == 0;
				idx = k / 2;
				margin = true;
			}
			if (onLeft != left) continue;
			float size, fx, fy;
			if (!margin) {
				float free = onLeft ? freeL : freeR;
				size = Math.min(big + r.nextFloat() * 4, free);
				// from the outer side inwards, low in the free space
				float x0 = left ? pages.outer : pages.W - pages.outer - size;
				fx = left ? x0 + idx * (big + 4) : x0 - idx * (big + 4);
				fy = bottomY - size - r.nextFloat() * Math.max(0, Math.min(10, free - size));
			} else {
				// the outer margin, beside the writing, above the corner label
				size = Math.max(10, Math.min(18, pages.outer - 3));
				fx = left ? 1.5f : pages.W - 1.5f - size;
				fy = bottomY - 30 - size - idx * (size + 6);
				if (fy < pages.top) continue;
			}
			net.minecraft.item.ItemStack st = new net.minecraft.item.ItemStack(net.minecraft.registry.Registries.ITEM.get(net.minecraft.util.Identifier.tryParse(f)));
			g.draw();
			m.push();
			m.translate(fx + size / 2, fy + size / 2, 0);
			m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees((r.nextFloat() - 0.5f) * 70));
			m.scale(size / 16f, size / 16f, 0.01f);
			// dried: brownish and a little see-through
			RenderSystem.setShaderColor(0.82f, 0.72f, 0.56f, 0.85f);
			g.drawItem(st, -8, -8);
			g.draw();
			RenderSystem.setShaderColor(1, 1, 1, 1);
			m.pop();
		}
	}

	/** The player's sketch on a page (page units). */
	private void drawSketch(DrawContext g, String key) {
		if (!Store.loaded()) return;
		List<Store.Stroke> list = Store.data().drawings.get(key);
		if (list == null) return;
		for (Store.Stroke st : list) {
			int col = strokeColor(st.tool);
			for (int i = 0; i + 3 < st.pts.size(); i += 2)
				Pages.penLine(g, st.pts.get(i), st.pts.get(i + 1), st.pts.get(i + 2), st.pts.get(i + 3), st.width, col);
		}
	}

	private int strokeColor(String tool) {
		return switch (tool) {
			case "ink" -> theme.ink();
			case "blue" -> theme.blueInk();
			case "red" -> theme.redInk();
			default -> 0xB05E5850; // pencil: grey and a bit see-through
		};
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
		// tabs on the left edge: find, settings, the sections behind the days, sketching
		String section = spreads.get(cur).section;
		List<String> lt = leftTabs();
		for (int i = 0; i < lt.size(); i++) {
			String k = lt.get(i);
			Rect r = leftTabRect(spine, i);
			boolean active = k.equals("draw") ? drawing : k.equals(section) || k.equals("settings") && spreads.get(cur).settings;
			boolean hv = slip == null && state == State.OPEN && r.over(mx, my);
			int col = active ? 0xFFE6CFA0 : hv ? 0xFFF8EED6 : 0xFFF0E2C0;
			float ox = active ? -2 * s : 0;
			Quad.rect(g, theme.tex("slip"), r.x + ox, r.y, r.w - ox, r.h, 0.1f, 0.1f, 0.4f, 0.9f, col);
			Quad.hshade(g, r.x + r.w - 2 * s, r.y, 2 * s, r.h, 0x00000000, 0x55000000);
			vertical(g, leftTabLabel(k), new Rect(r.x + ox, r.y, r.w, r.h));
		}
		drawTopTabs(g, spine, mx, my);
	}

	/** Keys of the left tabs, top to bottom. */
	private List<String> leftTabs() {
		List<String> l = new ArrayList<>(List.of("find", "settings", "places"));
		if (Pages.anyPinned()) l.add("pinned");
		l.add("album");
		if (dev.pox.poxjournal.Cobble.dex()) l.add("pokemon");
		l.add("stats");
		l.add("draw");
		return l;
	}

	private String leftTabLabel(String k) {
		return switch (k) {
			case "find" -> query.isBlank() ? "Find…" : "Find: " + Ink.trim(query, theme.small(), 40);
			case "settings" -> spreads.get(cur).settings ? "Today" : "Settings";
			case "places" -> "Places";
			case "pinned" -> "Pinned";
			case "album" -> "Album";
			case "pokemon" -> "Pokémon";
			case "stats" -> "Numbers";
			default -> drawing ? "Done" : "Sketch";
		};
	}

	private Rect leftTabRect(float spine, int i) {
		int n = leftTabs().size();
		float h = (ph - 20 * s) / n;
		return new Rect(leftPageX(spine) - 11 * s, pageTop() + 10 * s + i * h, 13 * s, h - 2 * s);
	}

	/** A click on a left tab. */
	private void leftTabClick(String k) {
		switch (k) {
			case "find" -> clickFind();
			case "settings" -> startTurn(spreads.get(cur).settings ? todayIndex() : indexOf("settings", 0));
			case "draw" -> {
				drawing = !drawing;
				sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.7f);
			}
			default -> {
				if (spreads.get(cur).section.equals(k)) startTurn(todayIndex());
				else {
					if (!query.isEmpty()) {
						query = "";
						relayout = true;
						layoutIfNeeded();
					}
					startTurn(indexOf(k, 0));
				}
			}
		}
	}

	private void clickFind() {
		askText("Find in the journal", "letters, a word, #tag or near:here – empty shows all again", query, v -> {
			query = v.trim();
			expanded = -1;
			relayout = true;
			layoutIfNeeded();
			cur = query.isEmpty() ? todayIndex() : indexOf("search", 0);
		});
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
		return leftTabRect(spine, 0);
	}

	private Rect settingsRect(float spine) {
		return leftTabRect(spine, 1);
	}

	// ------------------------------------------------------------------ tabs on the top edge: expeditions, atlas, the Herald, the Long Scroll

	private static final String[] TOP_TABS = {"expeditions", "atlas", "herald", "scroll"};

	private String topTabLabel(String k) {
		return switch (k) {
			case "expeditions" -> "Expeditions";
			case "atlas" -> "Atlas";
			case "herald" -> "The Herald";
			default -> "Long Scroll";
		};
	}

	private Rect topTabRect(float spine, int i) {
		// at the outer ends of the pages: the middle above the book stays free for "continue reading" and notes
		float tw = (pw - 24 * s) / 4f, th = 11 * s;
		float x = i < 2 ? leftPageX(spine) + 10 * s + i * (tw + 2 * s) : rightPageX(spine) + pw - 10 * s - (4 - i) * tw - (3 - i) * 2 * s;
		return new Rect(x, pageTop() - th + 1.5f * s, tw, th);
	}

	private void drawTopTabs(DrawContext g, float spine, int mx, int my) {
		String section = spreads.get(cur).section;
		for (int i = 0; i < TOP_TABS.length; i++) {
			String k = TOP_TABS[i];
			Rect r = topTabRect(spine, i);
			boolean active = k.equals(section);
			boolean hv = slip == null && state == State.OPEN && r.over(mx, my);
			int col = active ? 0xFFE6CFA0 : hv ? 0xFFF8EED6 : 0xFFF0E2C0;
			float oy = active ? -2 * s : 0;
			Quad.rect(g, theme.tex("slip"), r.x, r.y + oy, r.w, r.h - oy, 0.1f, 0.1f, 0.9f, 0.5f, col);
			Quad.fill(g, r.x, r.y + r.h - 1.5f * s, r.x + r.w, r.y + r.h - 1.5f * s, r.x + r.w, r.y + r.h, r.x, r.y + r.h, 0x33000000);
			var st = theme.small();
			float sc = Math.min(1.2f, s);
			String t = Ink.trim(topTabLabel(k), st, (int) ((r.w - 6 * s) / sc));
			Ink.draw(g, t, st, r.x + (r.w - Ink.width(t, st) * sc) / 2f, r.y + oy + (r.h - 8 * sc) / 2f + 0.5f * s, theme.ink(), sc);
			// a new paper waits: a red dot
			if (k.equals("herald") && dev.pox.poxjournal.herald.Herald.unread() != null)
				Quad.fill(g, r.x + r.w - 4 * s, r.y + oy + 2 * s, r.x + r.w - 1.5f * s, r.y + oy + 2 * s, r.x + r.w - 1.5f * s, r.y + oy + 4.5f * s,
					r.x + r.w - 4 * s, r.y + oy + 4.5f * s, 0xFFB3261E);
		}
	}

	private boolean clickTopTabs(double mx, double my) {
		for (int i = 0; i < TOP_TABS.length; i++) {
			if (!topTabRect(openSpine, i).over(mx, my)) continue;
			String k = TOP_TABS[i];
			switch (k) {
				case "herald" -> client.setScreen(new HeraldScreen(this, false));
				case "scroll" -> client.setScreen(new LongScrollScreen(this));
				default -> {
					if (spreads.get(cur).section.equals(k)) startTurn(todayIndex());
					else {
						if (!query.isEmpty()) {
							query = "";
							relayout = true;
							layoutIfNeeded();
						}
						startTurn(indexOf(k, 0));
					}
				}
			}
			sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.6f);
			return true;
		}
		return false;
	}

	// ------------------------------------------------------------------ the Herald arrives, a piece is glued in, the stamp comes down

	private boolean arrivalsChecked;
	private dev.pox.poxjournal.herald.Herald.Issue pendingHerald;
	private long glueAt = -1;
	private dev.pox.poxjournal.Atlas.Piece gluePiece;
	private long stampAt = -1;
	private dev.pox.poxjournal.Expeditions.Expedition stampExp;
	private static final long GLUE_MS = 2300, STAMP_MS = 1100;

	/** First look after opening: a piece to glue in, an expedition to stamp, a new paper. */
	private void checkArrivals() {
		if (arrivalsChecked || !Store.loaded() || Store.readingOther()) return;
		arrivalsChecked = true;
		if (dev.pox.poxjournal.Atlas.justGlued != null) {
			gluePiece = dev.pox.poxjournal.Atlas.justGlued;
			dev.pox.poxjournal.Atlas.justGlued = null;
			int i = indexOf("atlas:" + gluePiece.id, 0);
			if (i >= 0) cur = i;
			state = State.OPEN;
			glueAt = animOk() ? clockNow() + 250 : -1;
			if (glueAt < 0) gluePiece = null;
			return;
		}
		dev.pox.poxjournal.Expeditions.Expedition x = dev.pox.poxjournal.Expeditions.toStamp();
		if (x != null) {
			stampExp = x;
			int i = indexOf("exp:" + x.id, 0);
			if (i >= 0) cur = i;
			state = State.OPEN;
			if (!animOk()) {
				x.stamped = true;
				Store.changed();
				stampExp = null;
			}
			return;
		}
		if (dev.pox.poxjournal.Config.get().herald) {
			dev.pox.poxjournal.herald.Herald.ensure();
			// the new paper is tossed onto the book (else it waits in its tab, marked with a red dot)
			if (dev.pox.poxjournal.Config.get().heraldToss) pendingHerald = dev.pox.poxjournal.herald.Herald.unread();
		}
	}

	@Override
	public boolean pieceHidden(dev.pox.poxjournal.Atlas.Piece p) {
		return gluePiece == p && glueAt >= 0;
	}

	@Override
	public boolean stampHidden(dev.pox.poxjournal.Expeditions.Expedition x) {
		return stampExp == x;
	}

	/** The piece coming down onto the page, pressed flat, taped, its caption written (screen overlay). */
	private void drawGlue(DrawContext g) {
		if (gluePiece == null || glueAt < 0 || state != State.OPEN) return;
		long t = clockNow() - glueAt;
		if (t < 0) return;
		boolean last = t >= GLUE_MS;
		if (last) t = GLUE_MS;
		float[] r = pages.pieceRect(gluePiece);
		float lx = leftPageX(openSpine), pt = pageTop();
		float x = lx + r[0] * s, y = pt + r[1] * s, w = r[2] * s, h = r[3] * s;
		float drop = Anim.clamp(t / 650f);
		float e = Anim.out(drop);
		float scale = Anim.lerp(1.7f, 1f, e);
		if (t > 650 && t < 820) scale = 1f - 0.03f * (float) Math.sin((t - 650) / 170f * Math.PI);
		float lift = (1 - e) * height * 0.45f;
		float rot = Anim.lerp(-11f, 0f, e);
		if (t >= 650 && !glueSounded[0]) {
			glueSounded[0] = true;
			sound(SoundEvents.ITEM_BOOK_PUT, 1.1f);
		}
		var m = g.getMatrices();
		m.push();
		m.translate(0, 0, 200);
		// the shadow stays on the page and comes closer
		float sh = (1 - e) * 18 * s + 2 * s;
		Quad.fill(g, x + sh, y + sh, x + w + sh, y + sh, x + w + sh, y + h + sh, x + sh, y + h + sh, Quad.alpha(0x55000000, 0.4f + 0.6f * e));
		m.push();
		m.translate(x + w / 2, y + h / 2 - lift, 0);
		m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(rot));
		m.scale(scale * s, scale * s, 1);
		m.translate(-r[2] / 2, -r[3] / 2, 0);
		Pages.drawPiece(g, gluePiece, 0, 0, r[2], r[3], 1f, false);
		m.pop();
		// the tape: two strips, one after the other
		m.push();
		m.translate(lx, pt, 0);
		m.scale(s, s, 1);
		int strips = t < 850 ? 0 : t < 1150 ? 1 : 2;
		if (strips >= 1 && !glueSounded[1]) {
			glueSounded[1] = true;
			sound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1.3f);
		}
		if (strips >= 2 && !glueSounded[2]) {
			glueSounded[2] = true;
			sound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1.5f);
		}
		if (strips > 0) Pages.tapes(g, gluePiece, r[0], r[1], r[2], r[3], strips, 1f);
		// the caption, written letter by letter
		if (t > 1350) {
			String cap = gluePiece.caption.isEmpty() ? "" : gluePiece.caption;
			int n = (int) Math.min(cap.length(), (t - 1350) / 900f * cap.length() + 1);
			String part = Ink.trim(cap, theme.hand(), pages.innerW()).substring(0, Math.min(n, Ink.trim(cap, theme.hand(), pages.innerW()).length()));
			float cw0 = Ink.width(Ink.trim(cap, theme.hand(), pages.innerW()), theme.hand());
			Ink.draw(g, part, theme.hand(), pages.leftX() + (pages.innerW() - cw0) / 2f, r[1] + r[3] + 12, theme.blueInk());
		}
		m.pop();
		m.pop();
		if (last) {
			// done: the page draws it from the next frame on
			gluePiece = null;
			glueAt = -1;
			snapsReady = false;
		}
	}

	private final boolean[] glueSounded = new boolean[3];

	/** The stamp of a finished expedition comes down on the right page (screen overlay). */
	private void drawStampAnim(DrawContext g) {
		if (stampExp == null || state != State.OPEN) return;
		if (spreads.get(cur).key.equals("exp:" + stampExp.id) && stampAt < 0) stampAt = clockNow() + 350;
		if (stampAt < 0) return;
		long t = clockNow() - stampAt;
		if (t < 0) return;
		if (t >= STAMP_MS) {
			stampExp.stamped = true;
			Store.changed();
			stampExp = null;
			stampAt = -1;
			snapsReady = false;
			// this frame still from here (the page draws it from the next one on)
			t = STAMP_MS;
		}
		float k = Anim.clamp(t / 320f);
		float e = Anim.in(k);
		if (k >= 1 && !stampSounded) {
			stampSounded = true;
			sound(SoundEvents.BLOCK_WOOD_PLACE, 0.7f);
		}
		float rx = rightPageX(openSpine), pt = pageTop();
		float size = 60;
		float sx = pages.rightX() + pages.innerW() - 58, sy = pages.H - pages.bottom - 62;
		var m = g.getMatrices();
		m.push();
		m.translate(rx + (sx + size / 2) * s, pt + (sy + size / 2) * s, 220);
		float sc = Anim.lerp(2.4f, 1f, e);
		// a little shake when it hits
		if (k >= 1 && t < 470) m.translate((float) Math.sin(t * 0.3) * 0.8f * s, 0, 0);
		m.scale(sc * s, sc * s, 1);
		Pages.stamp(g, -size / 2, -size / 2, size, 0.2f + 0.8f * e);
		m.pop();
	}

	private boolean stampSounded;

	// ------------------------------------------------------------------ the Pokédex card

	private String species;
	private long speciesAt;

	@Override
	public void openSpecies(String id) {
		species = id;
		speciesAt = System.currentTimeMillis();
		sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.5f);
	}

	private Rect speciesRect() {
		float w = Math.min(width * 0.62f, 300 * Math.max(1, s * 0.9f)), h = Math.min(height * 0.8f, w * 0.68f);
		return new Rect((width - w) / 2, (height - h) / 2, w, h);
	}

	private void drawSpecies(DrawContext g, int mx, int my) {
		if (species == null || !Store.loaded()) return;
		dev.pox.poxjournal.Dex.Info i = Store.data().dex.get(species);
		if (i == null) {
			species = null;
			return;
		}
		g.fill(0, 0, width, height, 0x99000000);
		Rect r = speciesRect();
		var m = g.getMatrices();
		m.push();
		m.translate(0, 0, 400);
		float k = Math.max(1, s * 0.9f);
		Quad.rect(g, theme.tex("slip"), r.x - 4, r.y - 4, r.w + 8, r.h + 8, 0.05f, 0.1f, 0.95f, 0.9f, 0xFFF4EAD0);
		var title = theme.title();
		var it = theme.italic();
		var body = theme.body();
		var hand = theme.hand();
		float pad = 12 * k;
		// left: the model in an ink frame
		float box = Math.min(r.h - 2 * pad - 14 * k, r.w * 0.42f);
		float bx = r.x + pad, by = r.y + pad + 12 * k;
		Pages.penLine(g, bx, by, bx + box, by, 0.8f * k, theme.ink());
		Pages.penLine(g, bx, by + box, bx + box, by + box, 0.8f * k, theme.ink());
		Pages.penLine(g, bx, by, bx, by + box, 0.8f * k, theme.ink());
		Pages.penLine(g, bx + box, by, bx + box, by + box, 0.8f * k, theme.ink());
		m.pop();
		boolean drawn = dev.pox.poxjournal.Dex.drawModel(g, i, (int) (bx + 3), (int) (by + 3), (int) (box - 6));
		m.push();
		m.translate(0, 0, 500);
		if (!drawn) {
			String q = "?";
			Ink.draw(g, q, title, bx + box / 2 - Ink.width(q, title) * k, by + box / 2 - 10 * k, Quad.alpha(theme.faded(), 0.6f), 2 * k);
			String n2 = dev.pox.poxjournal.Cobble.LOADED ? "no picture of it" : "Cobblemon is not here";
			Ink.draw(g, n2, it, bx + (box - Ink.width(n2, it) * k) / 2, by + box - 14 * k, theme.faded(), k);
		}
		String no = i.no > 0 ? "No. " + String.format(Locale.ROOT, "%03d", i.no) : "";
		Ink.draw(g, no, it, bx, r.y + pad - 2 * k, theme.faded(), k);
		// right: the name and what the journal knows
		float tx = bx + box + pad, tw = r.x + r.w - pad - tx;
		float ty = r.y + pad;
		Ink.draw(g, Ink.trim(i.name, title, (int) (tw / (theme.titleScale() * k))), title, tx, ty, theme.ink(), theme.titleScale() * k);
		ty += 22 * k;
		List<String[]> rows = new ArrayList<>();
		if (i.seen > 0) rows.add(new String[] {"First met", Pages.shortDate(i.seen)});
		if (i.dim != null && !i.biome.isEmpty()) rows.add(new String[] {"Where", i.biome});
		if (i.dim != null) rows.add(new String[] {"At", i.x + " " + i.y + " " + i.z});
		rows.add(new String[] {"Met", i.count <= 1 ? "once" : i.count + " times"});
		rows.add(new String[] {"Caught", i.caught > 0 ? Pages.shortDate(i.caught) : "not yet"});
		if (i.shiny) rows.add(new String[] {"Shiny", "seen one!"});
		for (String[] row : rows) {
			Ink.draw(g, row[0], it, tx, ty, theme.faded(), k);
			String v = Ink.trim(row[1], body, (int) ((tw - 56 * k) / k));
			Ink.draw(g, v, body, tx + 56 * k, ty, theme.ink(), k);
			ty += 11 * k;
		}
		if (i.caught > 0) Pages.stampRing(g, r.x + r.w - pad - 26 * k, r.y + pad + 2 * k, 24 * k, theme.redInk());
		// the note
		ty += 4 * k;
		String note = i.note.isEmpty() ? "write about it…" : i.note;
		List<String> nl = Ink.wrap(note, hand, (int) (tw / k));
		boolean hvNote = mx >= tx && mx < tx + tw && my >= ty - 2 && my < ty + Math.max(1, nl.size()) * 11 * k;
		for (int n = 0; n < nl.size() && ty + n * 11 * k < r.y + r.h - 24 * k; n++)
			Ink.draw(g, nl.get(n), hand, tx, ty + n * 11 * k, i.note.isEmpty() ? (hvNote ? theme.redInk() : theme.faded()) : theme.blueInk(), k);
		speciesNote = new Rect(tx, ty - 2, tw, Math.max(1, nl.size()) * 11 * k);
		// links
		String[] links = i.dim != null && dev.pox.poxjournal.core.PoxMapMarks.canShow() ? new String[] {"where it was met, on the map", "close"} : new String[] {"close"};
		float lx = r.x + r.w - pad;
		float ly = r.y + r.h - pad - 6 * k;
		speciesLinks.clear();
		for (int n = links.length - 1; n >= 0; n--) {
			float lw = Ink.width(links[n], it) * k;
			lx -= lw;
			boolean hv = mx >= lx && mx < lx + lw && my >= ly - 2 && my < ly + 10 * k;
			Ink.draw(g, links[n], it, lx, ly, hv ? theme.redInk() : theme.ink(), k);
			Ink.underline(g, lx, ly + 9 * k, lw, Quad.alpha(theme.ink(), hv ? 0.9f : 0.35f));
			speciesLinks.add(0, new Rect(lx, ly - 2, lw, 12 * k));
			lx -= 12 * k;
		}
		m.pop();
	}

	private Rect speciesNote;
	private final List<Rect> speciesLinks = new ArrayList<>();

	private boolean clickSpecies(double mx, double my) {
		if (species == null) return false;
		dev.pox.poxjournal.Dex.Info i = Store.loaded() ? Store.data().dex.get(species) : null;
		String id = species;
		if (i != null && speciesNote != null && speciesNote.over(mx, my)) {
			askText("About " + i.name, "a few words for its page", i.note, v -> {
				i.note = v.trim();
				Store.changed();
			});
			species = null;
			reopenSpecies = id;
			return true;
		}
		for (int n = 0; n < speciesLinks.size(); n++) {
			if (!speciesLinks.get(n).over(mx, my)) continue;
			if (n == 0 && speciesLinks.size() == 2 && i != null) {
				species = null;
				if (!dev.pox.poxjournal.core.PoxMapMarks.show(i.dim, i.x, i.y, i.z)) note("The map opens there only in " + dev.pox.poxjournal.Names.dimension(i.dim));
				return true;
			}
		}
		if (!speciesRect().over(mx, my) || !speciesLinks.isEmpty() && speciesLinks.get(speciesLinks.size() - 1).over(mx, my)) species = null;
		return true;
	}

	/** After writing a note on a card the card comes back. */
	private String reopenSpecies;

	// ------------------------------------------------------------------ actions of the new sections

	@Override
	public void turnTo(String key) {
		int i = indexOf(key, 0);
		if (i >= 0) startTurn(i);
	}

	@Override
	public void startExpedition() {
		askText("Set out on an expedition", "a name for it, e.g. \"To the Ice Spikes\" - it starts where you stand", "", v -> {
			dev.pox.poxjournal.Expeditions.Expedition x = dev.pox.poxjournal.Expeditions.start(v);
			if (x == null) return;
			relayout = true;
			layoutIfNeeded();
			turnTo("exp:" + x.id);
			note("Good luck on the road! The compass on the screen points home.");
		});
	}

	@Override
	public void endExpedition(dev.pox.poxjournal.Expeditions.Expedition x) {
		slip = new Slip("End the expedition?", "\"" + x.name + "\" ends here (it ends by itself when you are home again).", null, null);
		slip.yes = "end it";
		slip.no = "go on";
		slip.onYes = () -> {
			dev.pox.poxjournal.Expeditions.finish(x, false);
			relayout = true;
		};
		slip.init();
	}

	@Override
	public void renameExpedition(dev.pox.poxjournal.Expeditions.Expedition x) {
		askText("Name of the expedition", "", x.name, v -> {
			if (v.isBlank()) return;
			x.name = v.trim();
			Store.changed();
		});
	}

	@Override
	public void noteExpedition(dev.pox.poxjournal.Expeditions.Expedition x) {
		askText("About " + x.name, "how it was - a few words", x.note, v -> {
			x.note = v.trim();
			Store.changed();
		});
	}

	@Override
	public void captionPiece(dev.pox.poxjournal.Atlas.Piece p) {
		askText("A caption for the piece", "e.g. \"Home valley\" - empty: where it is", p.caption, v -> {
			p.caption = v.trim();
			Store.changed();
		});
	}

	@Override
	public void showPiece(dev.pox.poxjournal.Atlas.Piece p) {
		if (!dev.pox.poxjournal.core.PoxMapMarks.show(p.dim, (p.x0 + p.x1) / 2, 64, (p.z0 + p.z1) / 2))
			note("The map opens there only in " + dev.pox.poxjournal.Names.dimension(p.dim));
	}

	@Override
	public void removePiece(dev.pox.poxjournal.Atlas.Piece p) {
		slip = new Slip("Take the piece out?", "\"" + p.title() + "\" leaves the atlas for good.", null, null);
		slip.yes = "take it out";
		slip.no = "keep it";
		slip.onYes = () -> {
			dev.pox.poxjournal.Atlas.remove(p);
			relayout = true;
			startTurn(indexOf("atlas", 0));
		};
		slip.init();
	}

	// ------------------------------------------------------------------ turning pages

	/** Where the reader came from before jumping (Backspace / the mouse's back button goes there again). */
	private final java.util.ArrayDeque<String> history = new java.util.ArrayDeque<>();
	private boolean goingBack;

	private void goBack() {
		while (!history.isEmpty()) {
			String k = history.pop();
			int hash = k.lastIndexOf('#');
			int i = indexOf(k.substring(0, hash), Integer.parseInt(k.substring(hash + 1)));
			if (i >= 0 && i != cur) {
				goingBack = true;
				startTurn(i);
				goingBack = false;
				return;
			}
		}
		note("Nothing to go back to");
	}

	/** The first day in the book (Home). */
	private int firstDayIndex() {
		for (int i = 0; i < spreads.size(); i++) if (spreads.get(i).key.startsWith("day:")) return i;
		return 0;
	}

	private void startTurn(int to) {
		if (to < 0 || to >= spreads.size() || to == cur) return;
		// a jump (not one page on) is remembered for going back
		if (!goingBack && Math.abs(to - cur) > 1 && cur < spreads.size()) {
			history.push(bookmarkKey(cur));
			while (history.size() > 30) history.removeLast();
		}
		ribbonAnimAt = -1;
		Config c = Config.get();
		if (!animPages() || state != State.OPEN) {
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
		return Config.get().hand && !Config.get().calm && client.player != null;
	}

	/** Animations are wanted (not the calm book). */
	static boolean animOk() {
		return Config.get().animOpen && !Config.get().calm;
	}

	private static boolean animPages() {
		return Config.get().animPages && !Config.get().calm;
	}

	private static boolean animOpen() {
		return Config.get().animOpen && !Config.get().calm;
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
		// turned by its corner: the page's edge follows the mouse; let go, it turns over or falls back
		boolean byHand = manualT >= 0 || releaseFrom >= 0;
		boolean done = false;
		if (manualT >= 0) {
			tt = ttForEdge((float) lastMx);
			manualT = tt;
		} else if (releaseFrom >= 0) {
			float target = releaseOver ? 1 : 0;
			float dur = Math.max(140, Math.abs(target - releaseFrom) * 650) / speed;
			float k = Anim.clamp((now - releaseAt) / dur);
			tt = releaseFrom + (target - releaseFrom) * Anim.out(k);
			done = k >= 1;
		}
		float spine = openSpine;
		// the book's position glides with the sheet; the pages lying still (pictures) are drawn in the stack
		turnPos = cur + (turnTo - cur) * Anim.inOut(tt);
		drawBoards(g, spine);
		drawExtras(g, spine, -1, -1);
		float[] edge = drawSheet(g, spine, tt);
		drawRibbonTail(g, spine, 5 * s);
		if (byHand) {
			if (hand && manualT >= 0) drawArm(g, (float) lastMx, (float) lastMy, forward || candleOn);
			else if (hand && releaseFrom >= 0 && !done) drawArm(g, edge[0], edge[1], forward || candleOn);
			if (done) {
				boolean over = releaseOver;
				releaseFrom = -1;
				if (over) cur = turnTo;
				setState(State.OPEN);
				sound(SoundEvents.ITEM_BOOK_PAGE_TURN, over ? 1.1f : 0.8f);
			}
			return;
		}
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

	/** Screen x of the page's outer edge (low on the page) when turned by tt - the same as drawSheet, nothing drawn. */
	private float edgeX(float tt) {
		float pt = pageTop(), cy = top + ch / 2, F = ch * 4;
		float eSpine = Anim.inOut(tt), eEdge = Anim.inOut(Math.min(1, tt * 1.25f));
		float aSpine = (float) (eSpine * Math.PI), aEdge = (float) (eEdge * Math.PI);
		if (!forward) {
			aSpine = (float) Math.PI - aSpine;
			aEdge = (float) Math.PI - aEdge;
		}
		int n = 22;
		float spine = openSpine, x = spine + 1.5f * s * (float) Math.cos(aSpine), z = 0, ex = spine;
		for (int i = 0; i < n - 1; i++) {
			float f0 = (float) i / n, f1 = (float) (i + 1) / n;
			float a = aSpine + (aEdge - aSpine) * (float) Math.pow((f0 + f1) / 2, 1.3);
			float dd = pw / n;
			x += dd * (float) Math.cos(a);
			z += dd * (float) Math.sin(a);
			ex = spine + (x - spine) * (F / (F - z));
		}
		return ex;
	}

	/** How far the page must be turned for its edge to be at screen x (the mouse). */
	private float ttForEdge(float mx) {
		float lo = 0, hi = 1;
		for (int i = 0; i < 22; i++) {
			float mid = (lo + hi) / 2;
			float ex = edgeX(mid);
			boolean further = forward ? ex > mx : ex < mx; // the edge has not reached the mouse yet
			if (further) lo = mid;
			else hi = mid;
		}
		return (lo + hi) / 2;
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
		boolean right = forward || candleOn; // the left hand holds the candle
		// start: the edge where the turn begins (outer edge of the page, low)
		float pt = pageTop();
		// the page that turns decides where the hand goes (forward: the right page, back: the left page), the arm
		// only where it comes from: the right arm turning back (the left one holds the light) goes straight to the left
		float startX = forward ? rightPageX(openSpine) + pw * 0.95f : leftPageX(openSpine) + pw * 0.05f;
		float startY = pt + ph * 0.8f;
		float outX = right == forward ? (right ? width * 0.86f : width * 0.14f) : width * 0.5f, outY = height + ph * 0.25f;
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
			float endX = forward ? leftPageX(openSpine) + pw * 0.12f : rightPageX(openSpine) + pw * 0.88f;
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
		drawArm(g, hx, hy, right, shX, shY, ph * 0.85f);
	}

	/** The left arm held out from the side, its fist round the grip of the light (thinner: the arm is further away). */
	private void drawArmHolding(DrawContext g, float hx, float hy) {
		drawArm(g, hx, hy, false, -ph * 0.45f, hy + ph * 0.16f, ph * 0.55f);
	}

	private void drawArm(DrawContext g, float hx, float hy, boolean right, float shX, float shY, float size) {
		AbstractClientPlayerEntity player = client.player;
		if (player == null) return;
		// the shoulder stays off the screen: the arm points from there to the hand
		float ang = (float) Math.atan2(shY - hy, shX - hx); // direction hand -> shoulder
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
		if (lightbox != null) return clickLightbox(mx, my);
		if (slip == null && clickSpecies(mx, my)) return true;
		if (glueAt >= 0 || stampAt >= 0) return true;
		if (slip != null) return slip.click(mx, my, button);
		if (button == 3 && state == State.OPEN) {
			goBack();
			return true;
		}
		if (state == State.OPEN && clickContinue(mx, my)) return true;
		// the light in the hand: drag it somewhere else, right click puts it back to its place
		if (state == State.OPEN && overLight(mx, my)) {
			if (button == 1) {
				Config.get().lightMoved = false;
				Config.get().save();
				sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.6f);
				return true;
			}
			if (button == 0) {
				lightDrag = true;
				lightGrabX = (float) mx - lightHandX;
				lightGrabY = (float) my - lightHandY;
				return true;
			}
		}
		if (clickUndo(mx, my)) return true;
		if (clickMemory(mx, my)) return true;
		if (!Store.loaded()) return super.mouseClicked(mx, my, button);
		switch (state) {
			case CLOSED -> {
				if (shelfShown() && shelfLink().over(mx, my)) {
					shelf();
					return true;
				}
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
		if (animOpen()) setState(State.OPENING);
		else setState(State.OPEN);
	}

	private boolean clickOpen(double mx, double my, int button) {
		float spine = openSpine, pt = pageTop();
		Pages.Spread sp = spreads.get(cur);
		if (button == 0 && clickTopTabs(mx, my)) return true;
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
		List<String> lt = leftTabs();
		for (int i = 0; i < lt.size(); i++) {
			if (leftTabRect(spine, i).over(mx, my)) {
				leftTabClick(lt.get(i));
				return true;
			}
		}
		// red ribbon: left click goes to the marked page, right click puts the bookmark here (or takes it out)
		Rect rt = ribbonTailRect(spine);
		if (mx >= rt.x && mx < rt.x + rt.w && my > pt + ph && my < rt.y + rt.h) {
			if (button == 1 && hasShiftDown() && bookmarkSet()) {
				// Shift + right click: a note on the ribbon
				askText("A note on the ribbon", "why you marked the page - empty: no note", Store.data().bookmarkNote, v -> {
					Store.data().bookmarkNote = v.trim();
					Store.changed();
				});
			} else if (button == 1) {
				toggleBookmark();
			} else if (ribbonTarget() != cur) startTurn(ribbonTarget());
			return true;
		}
		float lx = leftPageX(spine), rx = rightPageX(spine);
		// sketching: pen down on a page
		if (drawing) {
			boolean onL = mx >= lx && mx < lx + pw && my >= pt && my < pt + ph, onR = mx >= rx && mx < rx + pw && my >= pt && my < pt + ph;
			if ((onL || onR) && !sp.torn) {
				strokeLeft = onL;
				strokeKey = pageKey(sp, onL);
				stroke = new Store.Stroke();
				stroke.tool = tool;
				stroke.width = tool.equals("pencil") ? 0.7f : tool.equals("eraser") ? 0 : 1.0f;
				addStrokePoint(mx, my);
				return true;
			}
			if (clickToolbar(mx, my)) return true;
		}
		int hl = hitAt(sp.left, mx, my, lx, pt), hr = hitAt(sp.right, mx, my, rx, pt);
		if ((hl >= 0 || hr >= 0) && button == 0) {
			Pages.Hit h = hl >= 0 ? sp.left.hits.get(hl) : sp.right.hits.get(hr);
			long nowMs = System.currentTimeMillis();
			// a double click: the first click's opening is taken back, then the double click's own thing (copy the place)
			if (lastDbl != null && nowMs - lastClickAt < 350 && Math.hypot(mx - lastClickX, my - lastClickY) < 5) {
				h.action().run();
				lastDbl.run();
				lastDbl = null;
				return true;
			}
			h.action().run();
			lastDbl = h.dbl();
			lastClickAt = nowMs;
			lastClickX = mx;
			lastClickY = my;
			return true;
		}
		// lower corners turn the page
		boolean inLeft = mx >= lx && mx < lx + pw && my >= pt && my < pt + ph, inRight = mx >= rx && mx < rx + pw && my >= pt && my < pt + ph;
		// lower corners: a click turns the page; pulling the corner turns it by hand
		if (inLeft && my > pt + ph - 24 * s && cur > 0) {
			cornerArm = -1;
			cornerX = mx;
			cornerY = my;
			return true;
		}
		if (inRight && my > pt + ph - 24 * s && cur < spreads.size() - 1) {
			cornerArm = 1;
			cornerX = mx;
			cornerY = my;
			return true;
		}
		if (mx < lx || mx > rx + pw) {
			// outside the book: nothing
			return false;
		}
		return true;
	}

	// ------------------------------------------------------------------ sketching

	private boolean drawing;
	private String tool = "pencil";
	private Store.Stroke stroke;
	private String strokeKey;
	private boolean strokeLeft;
	private static final String[] TOOLS = {"pencil", "ink", "blue", "red", "eraser", "undo"};

	private void addStrokePoint(double mx, double my) {
		float px = (float) ((mx - (strokeLeft ? leftPageX(openSpine) : rightPageX(openSpine))) / s);
		float py = (float) ((my - pageTop()) / s);
		px = Math.max(0, Math.min(pages.W, px));
		py = Math.max(0, Math.min(pages.H, py));
		if (stroke.tool.equals("eraser")) {
			// the eraser takes away every line it touches
			List<Store.Stroke> list = Store.data().drawings.get(strokeKey);
			float ex = px, ey = py;
			if (list != null && list.removeIf(st -> near(st, ex, ey))) Store.changed();
			return;
		}
		int n = stroke.pts.size();
		if (n >= 2) {
			float dx = px - stroke.pts.get(n - 2), dy = py - stroke.pts.get(n - 1);
			if (dx * dx + dy * dy < 0.8f) return;
		}
		stroke.pts.add(px);
		stroke.pts.add(py);
		if (n == 0) Store.data().drawings.computeIfAbsent(strokeKey, k -> new ArrayList<>()).add(stroke);
		Store.changed();
	}

	private static boolean near(Store.Stroke st, float x, float y) {
		for (int i = 0; i + 1 < st.pts.size(); i += 2) {
			float dx = st.pts.get(i) - x, dy = st.pts.get(i + 1) - y;
			if (dx * dx + dy * dy < 16) return true;
		}
		return false;
	}

	private Rect toolRect(int i) {
		float w = 46, h = 14;
		float x0 = width / 2f - TOOLS.length * (w + 4) / 2f;
		return new Rect(x0 + i * (w + 4), Math.max(2, top - 20), w, h);
	}

	private void drawToolbar(DrawContext g, int mx, int my) {
		if (!drawing || state != State.OPEN) return;
		var it = theme.italic();
		for (int i = 0; i < TOOLS.length; i++) {
			Rect r = toolRect(i);
			boolean on = TOOLS[i].equals(tool);
			boolean hv = r.over(mx, my);
			Quad.rect(g, theme.tex("slip"), r.x, r.y, r.w, r.h, on ? 0xFFE6CFA0 : hv ? 0xFFFFF6E2 : 0xFFF0E2C0);
			int col = switch (TOOLS[i]) {
				case "eraser", "undo" -> theme.faded();
				default -> strokeColor(TOOLS[i]) | 0xFF000000;
			};
			Ink.draw(g, TOOLS[i], it, r.x + r.w / 2 - Ink.width(TOOLS[i], it) / 2f, r.y + 3, col);
			if (on) Ink.underline(g, r.x + 6, r.y + 12, r.w - 12, theme.ink());
		}
	}

	private boolean clickToolbar(double mx, double my) {
		for (int i = 0; i < TOOLS.length; i++) {
			if (!toolRect(i).over(mx, my)) continue;
			if (TOOLS[i].equals("undo")) {
				// takes back the last line drawn on the open double page
				Pages.Spread sp = spreads.get(cur);
				for (String key : new String[] {pageKey(sp, false), pageKey(sp, true)}) {
					List<Store.Stroke> l = Store.data().drawings.get(key);
					if (l != null && !l.isEmpty()) {
						l.remove(l.size() - 1);
						Store.changed();
						break;
					}
				}
			} else tool = TOOLS[i];
			sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.9f);
			return true;
		}
		return false;
	}

	// ------------------------------------------------------------------ turning a page by its corner

	/** 1 / -1: the mouse went down on the lower right / left corner (0 = no). */
	private int cornerArm;
	private double cornerX, cornerY;
	/** The page follows the mouse: how far it is turned (0..1), -1 = not by hand. */
	private float manualT = -1;
	/** Let go: from where it goes on, and whether it turns over (else falls back). */
	private float releaseFrom = -1;
	private boolean releaseOver;
	private long releaseAt;
	private double lastMx, lastMy;

	@Override
	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		lastMx = mx;
		lastMy = my;
		if (lightDrag) {
			Config c = Config.get();
			float hx = Math.max(lightSize * 0.35f, Math.min(width - lightSize * 0.35f, (float) mx - lightGrabX));
			float hy = Math.max(lightSize * 0.3f, Math.min(height - lightSize * 0.2f, (float) my - lightGrabY));
			c.lightMoved = true;
			c.lightDx = (hx - leftPageX(openSpine)) / ph;
			c.lightDy = (hy - pageTop()) / ph;
			return true;
		}
		if (stroke != null) {
			addStrokePoint(mx, my);
			return true;
		}
		if (cornerArm != 0 && manualT < 0 && Math.hypot(mx - cornerX, my - cornerY) > 5 * Math.max(1, s / 2)) {
			int to = cur + cornerArm;
			if (animPages() && to >= 0 && to < spreads.size()) {
				turnTo = to;
				forward = cornerArm > 0;
				renderSnapshots = true;
				manualT = 0;
				releaseFrom = -1;
				setState(State.TURNING);
				sound(SoundEvents.ITEM_BOOK_PAGE_TURN, forward ? 1f : 0.9f);
			}
			cornerArm = 0;
		}
		if (manualT >= 0) {
			manualT = manualFromMouse(mx);
			return true;
		}
		return super.mouseDragged(mx, my, button, dx, dy);
	}

	/** How far the page is turned when its corner is at mouse x. */
	private float manualFromMouse(double mx) {
		float lx = leftPageX(openSpine), rx = rightPageX(openSpine);
		float t = forward ? (float) ((rx + pw - mx) / (rx + pw - lx)) : (float) ((mx - lx) / (rx + pw - lx));
		return Anim.clamp(t);
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		if (lightDrag) {
			lightDrag = false;
			Config.get().save();
			return true;
		}
		if (stroke != null) {
			stroke = null;
			return true;
		}
		if (manualT >= 0) {
			releaseFrom = manualT;
			releaseOver = manualT > 0.35f;
			releaseAt = clockNow();
			manualT = -1;
			return true;
		}
		if (cornerArm != 0) {
			int to = cur + cornerArm;
			cornerArm = 0;
			startTurn(to);
			return true;
		}
		return super.mouseReleased(mx, my, button);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		// the wheel over the kind tabs goes through them: only one kind at a time
		if (slip == null && state == State.OPEN) {
			Kind[] ks = Kind.values();
			for (int i = 0; i < ks.length; i++) {
				if (!tabRect(openSpine, i).over(mx, my)) continue;
				int at = kinds.size() == 1 ? kinds.iterator().next().ordinal() : i - (v < 0 ? 1 : -1);
				int next = Math.floorMod(at + (v < 0 ? 1 : -1), ks.length);
				kinds.clear();
				kinds.add(ks[next]);
				relayout = true;
				sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.6f);
				return true;
			}
		}
		if (slip != null || state != State.OPEN && state != State.TURNING) return true;
		int to = v < 0 ? cur + 1 : cur - 1;
		if (state == State.TURNING) queued = Math.max(0, Math.min(spreads.size() - 1, v < 0 ? turnTo + 1 : turnTo - 1));
		else startTurn(to);
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (lightbox != null) {
			if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_SPACE) lightbox = null;
			return true;
		}
		if (slip != null) return slip.key(key, scan, mods);
		if (drawing && key == GLFW.GLFW_KEY_ESCAPE) {
			drawing = false;
			return true;
		}
		boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
		if (ctrl && state == State.OPEN) {
			switch (key) {
				case GLFW.GLFW_KEY_F -> {
					clickFind();
					return true;
				}
				case GLFW.GLFW_KEY_G -> {
					Pages.Spread sp = spreads.get(cur);
					calendar(sp.day);
					return true;
				}
				case GLFW.GLFW_KEY_S -> {
					savePicture = true;
					return true;
				}
				case GLFW.GLFW_KEY_Z -> {
					if (undoAction != null && Anim.now() - undoAt < 5000) {
						Runnable r = undoAction;
						undoAction = null;
						r.run();
						relayout = true;
					}
					return true;
				}
				default -> {
				}
			}
		}
		if (key == GLFW.GLFW_KEY_ESCAPE || PoxJournal.openKey.matchesKey(key, scan)) {
			close();
			return true;
		}
		// while a page turns: the arrows go on to the next ones
		if (state == State.TURNING && manualT < 0 && releaseFrom < 0) {
			if (key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_PAGE_DOWN) queued = Math.min(spreads.size() - 1, turnTo + 1);
			if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_PAGE_UP) queued = Math.max(0, turnTo - 1);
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
				case GLFW.GLFW_KEY_HOME -> startTurn(firstDayIndex());
				case GLFW.GLFW_KEY_BACKSPACE -> goBack();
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
			clickFind();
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
		if (species != null) {
			species = null;
			return;
		}
		boolean anim = animOpen() && Store.loaded() && (state == State.OPEN);
		if (anim) {
			setState(State.CLOSING);
			return;
		}
		if (state == State.CLOSING) return;
		finishClose();
	}

	/** Bench: the screen middle of a page's hit with that tip (the n-th), or null. */
	float[] benchHit(boolean left, String tip, int nth) {
		Pages.Spread sp = spreads.get(cur);
		Pages.Page p = left ? sp.left : sp.right;
		float px = left ? leftPageX(openSpine) : rightPageX(openSpine), py = pageTop();
		for (Pages.Hit h : p.hits) {
			if (!tip.equals(h.tip())) continue;
			if (nth-- > 0) continue;
			return new float[] {px + (h.x() + h.w() / 2) * s, py + (h.y() + h.h() / 2) * s};
		}
		return null;
	}

	/** Bench: a point in the right page's lower corner. */
	float[] benchCorner() {
		return new float[] {rightPageX(openSpine) + pw - 6, pageTop() + ph - 6};
	}

	private void finishClose() {
		if (Store.loaded() && !spreads.isEmpty() && cur < spreads.size()) {
			Store.data().lastPage = bookmarkKey(cur);
			Store.changed();
		}
		Store.save();
		if (Store.readingOther()) Store.closeOther();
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
		List<String> lt = leftTabs();
		for (int i = 0; i < lt.size(); i++) {
			if (!leftTabRect(openSpine, i).over(mx, my)) continue;
			tip = switch (lt.get(i)) {
				case "find" -> "Find  [Ctrl + F] · near:here finds what is close";
				case "settings" -> spreads.get(cur).settings ? "Back to today" : "Settings";
				case "places" -> "Every place, how far and which way";
				case "album" -> "All pictures";
				case "pokemon" -> "Pokémon met and caught";
				case "stats" -> "The book in numbers";
				default -> drawing ? "Stop sketching  [Esc]" : "Sketch on the pages";
			};
		}
		if (state == State.OPEN && spreads.get(cur).day != null && tip == null && my < pageTop() && my > pageTop() - 14) tip = "Calendar  [Ctrl + G]";
		Rect rt = ribbonTailRect(openSpine);
		if (mx >= rt.x && mx < rt.x + rt.w && my > pageTop() + ph && my < rt.y + rt.h) {
			boolean here = ribbonTarget() == cur;
			String nt = bookmarkSet() ? Store.data().bookmarkNote : "";
			tip = (bookmarkSet() ? (here ? "Your bookmark" : "To your bookmark") : (here ? "Today" : "To today"))
				+ (nt.isEmpty() ? "" : ": " + nt)
				+ " · right click: " + (bookmarkSet() && bookmarkKey(cur).equals(Store.data().bookmark) ? "take the bookmark out" : "bookmark this page")
				+ (bookmarkSet() ? " · Shift + right click: a note" : "");
		}
		if (overLight(mx, my)) tip = Config.get().lightMoved ? "Drag to move the light · right click: back to its place" : "Drag to move the light";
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
		askText(e.kind() == Kind.PICTURE ? "A caption" : "Your note", "“" + e.title + "”", e.note, v -> {
			e.note = v.trim();
			if (slipInk != null && e.manual) e.ink = slipInk;
			Store.changed();
		});
		slip.multiline = true;
		if (e.manual) slip.ink = e.ink;
	}

	/** The ink chosen on the last note slip (read when it is accepted). */
	private String slipInk;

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
			int at = Store.data().entries.indexOf(e);
			Store.remove(e);
			sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.6f);
			undo("Torn out", () -> {
				Store.data().entries.add(Math.max(0, Math.min(at, Store.data().entries.size())), e);
				Store.changed();
			});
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
			e.ink = slipInk == null ? "" : slipInk;
			if (!Store.readingOther()) Recorder.at(e, client);
			Store.add(e);
		});
		slip.multiline = true;
		slip.ink = lastInk;
	}

	/** The ink of the last own note (the next one starts with it). */
	private static String lastInk = "";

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
	public void dayMenu(LocalDate day) {
		Store.Day info = Store.day(day);
		Slip m = new Slip(Pages.weekday(day) + ", " + Pages.ordinal(day.getDayOfMonth()) + " " + Pages.month(day), "what to do with this day", null, null);
		m.options = new ArrayList<>();
		m.optionActions = new ArrayList<>();
		m.options.add(info.name.isEmpty() ? "give the day a name" : "rename the day");
		m.optionActions.add(() -> askText("A name for the day", "e.g. \"The great move\" - empty: no name", info.name, v -> {
			info.name = v.trim();
			Store.changed();
		}));
		m.options.add(info.folded ? "open the day again" : "fold the day up");
		m.optionActions.add(() -> {
			info.folded = !info.folded;
			Store.changed();
		});
		m.options.add("copy the day as text");
		m.optionActions.add(() -> {
			client.keyboard.setClipboard(dayText(day));
			note("The day is in the clipboard");
		});
		m.options.add("save these pages as a picture");
		m.optionActions.add(() -> savePicture = true);
		m.options.add("look for another day (calendar)");
		m.optionActions.add(() -> calendar(day));
		if (day.equals(LocalDate.now()) && !Store.readingOther()) {
			var run = dev.pox.poxjournal.Expeditions.current();
			m.options.add(run == null ? "set out on an expedition from here" : "end the expedition \"" + run.name + "\"");
			m.optionActions.add(() -> {
				if (run == null) startExpedition();
				else endExpedition(run);
			});
		}
		m.options.add("tear the day out");
		m.optionActions.add(() -> tearOutDay(day));
		m.init();
		slip = m;
	}

	/** The day as plain text: head, facts, every entry with time, note and place. */
	private String dayText(LocalDate day) {
		StringBuilder b = new StringBuilder();
		Store.Day info = Store.dayOrNull(day);
		b.append(Pages.weekday(day)).append(", ").append(Pages.ordinal(day.getDayOfMonth())).append(" ").append(Pages.month(day)).append(" ").append(day.getYear());
		if (info != null && !info.name.isEmpty()) b.append(" - ").append(info.name);
		b.append('\n');
		String facts = info == null ? "" : Pages.dayFacts(info);
		if (!facts.isEmpty()) b.append(facts).append('\n');
		List<Entry> es = new ArrayList<>(Store.of(day));
		es.sort((x, z) -> Long.compare(x.time, z.time));
		for (Entry e : es) {
			b.append(e.local().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))).append("  ").append(e.title);
			if (e.hasPos()) b.append("  (").append(e.coords()).append(")");
			b.append('\n');
			if (!e.note.isEmpty()) b.append("        ").append(e.note.replace("\n", "\n        ")).append('\n');
		}
		return b.toString();
	}

	private void tearOutDay(LocalDate day) {
		Runnable go = () -> {
			List<Entry> gone = new ArrayList<>(Store.of(day));
			Store.data().entries.removeAll(gone);
			Store.data().torn.add(day.toString());
			Store.changed();
			sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.5f);
			sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.4f);
			undo("The day is torn out", () -> {
				Store.data().entries.addAll(gone);
				Store.data().torn.remove(day.toString());
				Store.changed();
			});
		};
		if (!Config.get().confirmDelete) {
			go.run();
			return;
		}
		Slip q = new Slip("Tear the day out?", "Everything of that day goes - a stub stays in the book.", null, null);
		q.yes = "tear it out";
		q.no = "keep it";
		q.onYes = go;
		q.init();
		slip = q;
	}

	/** Opened hour groups of "First …" finds (kept while the game runs). */
	private static final Set<String> openGroups = new HashSet<>();

	@Override
	public boolean groupOpen(String key) {
		return openGroups.contains(key);
	}

	@Override
	public void toggleGroup(String key) {
		if (!openGroups.remove(key)) openGroups.add(key);
		sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.6f);
		relayout = true;
	}

	@Override
	public void showOnMap(Entry e) {
		if (!dev.pox.poxjournal.core.PoxMapMarks.show(e.dim, e.x, e.y, e.z)) note("The map opens there only in " + dev.pox.poxjournal.Names.dimension(e.dim));
	}

	@Override
	public void toggleFirsts() {
		Config c = Config.get();
		c.hideFirsts = !c.hideFirsts;
		c.save();
		sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.6f);
		relayout = true;
	}

	@Override
	public void copy(String text, String what) {
		client.keyboard.setClipboard(text);
		note(what + " is in the clipboard: " + text);
	}

	// ------------------------------------------------------------------ double clicks, "continue reading", picture preview

	private Runnable lastDbl;
	private long lastClickAt;
	private double lastClickX, lastClickY;

	private int continueIdx = -1;
	private long continueAt;

	private Rect continueRect() {
		var it = theme.italic();
		String t = continueText();
		int w = Ink.width(t, it);
		return new Rect(width / 2f - w / 2f, pageTop() - 14 * Math.max(1, s * 0.8f), w, 11);
	}

	private String continueText() {
		return continueIdx >= 0 && continueIdx < spreads.size() ? "continue reading: " + spreads.get(continueIdx).label + " ›" : "";
	}

	private void drawContinue(DrawContext g, int mx, int my) {
		if (continueIdx < 0 || state != State.OPEN && state != State.TURNING) return;
		long age = Anim.now() - continueAt;
		if (age > 12000 || cur == continueIdx || continueIdx >= spreads.size()) {
			continueIdx = -1;
			return;
		}
		float a = Math.min(1, Math.min(age / 400f, (12000 - age) / 600f));
		Rect r = continueRect();
		boolean hv = r.over(mx, my);
		var it = theme.italic();
		int col = hv ? 0xFFFFE6B0 : 0xFFE8D8B4;
		Ink.draw(g, continueText(), it, r.x, r.y, Quad.alpha(col, a));
		Ink.underline(g, r.x, r.y + 10, r.w, Quad.alpha(col, a * 0.5f));
	}

	private boolean clickContinue(double mx, double my) {
		if (continueIdx < 0 || !continueRect().over(mx, my)) return false;
		int to = continueIdx;
		continueIdx = -1;
		startTurn(to);
		return true;
	}

	private Entry previewEntry;
	private long previewSince;

	/** A picture glued in, shown bigger beside the mouse while it rests on it. */
	private void drawPreview(DrawContext g, int mx, int my) {
		long rest = System.currentTimeMillis() - previewSince;
		if (previewEntry == null || state != State.OPEN || slip != null || lightbox != null || rest < 300) return;
		Identifier img = Photos.full(previewEntry.file);
		if (img == null) img = Photos.get(previewEntry.file);
		if (img == null) return;
		float asp = Photos.aspect(previewEntry.file);
		float w = Math.min(width * 0.38f, 260), h = w / asp;
		if (h > height * 0.5f) {
			h = height * 0.5f;
			w = h * asp;
		}
		float x = mx + 14, y = my - h - 10;
		if (x + w + 6 > width) x = mx - w - 14;
		if (y < 4) y = my + 16;
		var m = g.getMatrices();
		m.push();
		m.translate(0, 0, 450);
		float a = Math.min(1, (rest - 300) / 200f);
		g.fill((int) (x - 4), (int) (y - 4), (int) (x + w + 4), (int) (y + h + 4), Quad.alpha(0xFFF4ECD8, a));
		Quad.rect(g, img, x, y, w, h, Quad.alpha(0xFFFFFFFF, a));
		m.pop();
	}

	@Override
	public void backups() {
		List<String> list = Store.backups();
		if (list.isEmpty()) return;
		Slip m = new Slip("Older copies", "the journal is copied once a day - choose one to bring back", null, null);
		m.options = new ArrayList<>();
		m.optionActions = new ArrayList<>();
		for (String b : list) {
			String day = b.length() >= 10 ? b.substring(0, 10) : b;
			String label;
			try {
				LocalDate d = LocalDate.parse(day);
				label = Pages.weekday(d) + ", " + Pages.ordinal(d.getDayOfMonth()) + " " + Pages.month(d) + (b.endsWith("-before") ? " (before bringing one back)" : "");
			} catch (Exception ex) {
				label = b;
			}
			int n = Store.backupEntries(b);
			if (n >= 0) label += " · " + n + " entries";
			String lab = label;
			m.options.add(label);
			m.optionActions.add(() -> {
				Slip q = new Slip("Bring this copy back?", lab + " - the journal as it is now is kept as a copy too.", null, null);
				q.yes = "bring it back";
				q.no = "keep it as it is";
				q.onYes = () -> {
					if (Store.restore(b)) {
						relayout = true;
						note("The copy is back");
					} else note("The copy could not be read");
				};
				q.init();
				slip = q;
			});
		}
		m.init();
		slip = m;
	}

	@Override
	public void nameChapter(String week) {
		String old = Store.data().chapters.getOrDefault(week, "");
		askText("The chapter's name", "e.g. \"Down into the deep\" - empty: no name", old, v -> {
			if (v.isBlank()) Store.data().chapters.remove(week);
			else Store.data().chapters.put(week, v.trim());
			Store.changed();
		});
	}

	@Override
	public void pickLight() {
		Config c = Config.get();
		Slip m = new Slip("The light in the dark", "arrows or a click on the sides: the next one", null, null);
		m.lightIdx = Math.max(0, Lights.order().indexOf(c.light));
		m.lightNeutral = c.neutralLight;
		m.yes = "take it";
		m.onYes = () -> {
			c.light = Lights.order().get(m.lightIdx);
			c.neutralLight = m.lightNeutral;
			c.save();
		};
		m.init();
		slip = m;
	}

	@Override
	public void sticker(Entry e) {
		Slip m = new Slip("Stickers", "click to stick one on or take it off (up to 3)", null, null);
		m.stickerEntry = e;
		m.init();
		slip = m;
	}

	@Override
	public void turnToDay(LocalDate day) {
		query = "";
		relayout = true;
		layoutIfNeeded();
		int i = indexOf("day:" + day, 0);
		if (i >= 0) startTurn(i);
	}

	/** Calendar slip: pick a day to turn to. */
	private void calendar(LocalDate around) {
		Slip m = new Slip("Calendar", "days with entries are underlined", null, null);
		m.month = java.time.YearMonth.from(around == null ? LocalDate.now() : around);
		m.init();
		slip = m;
	}

	@Override
	public void export() {
		try {
			java.nio.file.Path dir = dev.pox.poxjournal.Export.run();
			if (dir == null) return;
			note("Written: journal.html and journal.pdf");
			Util.getOperatingSystem().open(dir.toFile());
		} catch (Exception ex) {
			dev.pox.poxjournal.PoxJournal.LOG.warn("PoxJournal: export failed", ex);
			note("The book could not be written out");
		}
	}

	@Override
	public void shelf() {
		Store.save();
		if (Store.readingOther()) Store.closeOther();
		client.setScreen(fromShelf ? parent : new ShelfScreen(parent));
	}

	/** "the shelf (n books)" under the closed book. */
	private Rect shelfLink() {
		var it = theme.italic();
		int n = Store.books().size();
		String t = "the shelf (" + n + " books)";
		int w = Ink.width(t, it);
		// above the book (below it lies the hotbar)
		return new Rect(width / 2f - w / 2f, top >= 18 ? top - 15 : top + ch + 6, w, 12);
	}

	private boolean shelfShown() {
		return Config.get().shelf && !fromShelf && Store.books().size() > 1;
	}

	@Override
	public void countDaysHere() {
		dev.pox.poxjournal.Track.countHere();
		note(client.world == null ? "Not in a world" : "The Minecraft days are counted here now");
	}

	// ------------------------------------------------------------------ undo (5 seconds)

	private String undoText;
	private Runnable undoAction;
	private long undoAt;

	private void undo(String text, Runnable back) {
		undoText = text;
		undoAction = back;
		undoAt = Anim.now();
	}

	private Rect undoRect() {
		var it = theme.italic();
		String t = undoText + " - put it back";
		int w = Ink.width(t, it) + 16;
		return new Rect((width - w) / 2f, top + ch + 6, w, 16, 0, 0, 1, 1);
	}

	private void drawUndo(DrawContext g, int mx, int my) {
		if (undoAction == null) return;
		long age = Anim.now() - undoAt;
		if (age > 5000) {
			undoAction = null;
			return;
		}
		Rect r = undoRect();
		float a = Math.min(1, (5000 - age) / 400f);
		var it = theme.italic();
		Quad.rect(g, theme.tex("slip"), r.x, r.y, r.w, r.h, Quad.alpha(0xFFFFFFFF, a));
		Ink.draw(g, undoText + " - ", it, r.x + 8, r.y + 4, Quad.alpha(theme.faded(), a));
		float px = r.x + 8 + Ink.width(undoText + " - ", it);
		boolean hv = r.over(mx, my);
		Ink.draw(g, "put it back", it, px, r.y + 4, Quad.alpha(hv ? theme.redInk() : theme.ink(), a));
		Ink.underline(g, px, r.y + 13, Ink.width("put it back", it), Quad.alpha(theme.ink(), a * (hv ? 0.9f : 0.4f)));
	}

	private boolean clickUndo(double mx, double my) {
		if (undoAction == null || Anim.now() - undoAt > 5000 || !undoRect().over(mx, my)) return false;
		Runnable r = undoAction;
		undoAction = null;
		r.run();
		sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.3f);
		relayout = true;
		return true;
	}

	// ------------------------------------------------------------------ a picture looked at big, in the book

	private Entry lightbox;

	@Override
	public void lightbox(Entry e) {
		lightbox = e;
		sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.5f);
	}

	private Rect lightboxRect() {
		float asp = Photos.aspect(lightbox.file);
		float maxW = width * 0.8f, maxH = height * 0.72f;
		float w = Math.min(maxW, maxH * asp), h = w / asp;
		return new Rect((width - w) / 2, (height - h) / 2 - 8, w, h, 0, 0, 1, 1);
	}

	private void drawLightbox(DrawContext g, int mx, int my) {
		if (lightbox == null) return;
		g.fill(0, 0, width, height, 0xAA000000);
		Rect r = lightboxRect();
		// the picture in its own size; the small page copy until that is read
		Identifier img = Photos.full(lightbox.file);
		if (img == null) img = Photos.get(lightbox.file);
		var m = g.getMatrices();
		m.push();
		m.translate(0, 0, 400);
		Quad.rect(g, theme.tex("slip"), r.x - 6, r.y - 6, r.w + 12, r.h + 30, 0.05f, 0.1f, 0.95f, 0.9f, 0xFFF8F0DC);
		if (img != null) Quad.rect(g, img, r.x, r.y, r.w, r.h, 0xFFFFFFFF);
		else g.fill((int) r.x, (int) r.y, (int) (r.x + r.w), (int) (r.y + r.h), 0xFF6B4A2E);
		String cap = lightbox.note.isEmpty() ? lightbox.local().format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", Locale.ENGLISH)) : lightbox.note.replace('\n', ' ');
		Ink.draw(g, Ink.trim(cap, theme.hand(), (int) r.w - 160), theme.hand(), r.x, r.y + r.h + 8, theme.ink(), 1.2f);
		String[] links = {"write a caption", "open in Windows", "close"};
		float lx = r.x + r.w;
		for (int i = links.length - 1; i >= 0; i--) {
			int lw = Ink.width(links[i], theme.italic());
			lx -= lw;
			boolean hv = mx >= lx && mx < lx + lw && my >= r.y + r.h + 8 && my < r.y + r.h + 20;
			Ink.draw(g, links[i], theme.italic(), lx, r.y + r.h + 10, hv ? theme.redInk() : theme.ink());
			Ink.underline(g, lx, r.y + r.h + 19, lw, Quad.alpha(theme.ink(), hv ? 0.9f : 0.35f));
			lx -= 12;
		}
		m.pop();
	}

	private boolean clickLightbox(double mx, double my) {
		if (lightbox == null) return false;
		Rect r = lightboxRect();
		String[] links = {"write a caption", "open in Windows", "close"};
		float lx = r.x + r.w;
		for (int i = links.length - 1; i >= 0; i--) {
			int lw = Ink.width(links[i], theme.italic());
			lx -= lw;
			if (mx >= lx && mx < lx + lw && my >= r.y + r.h + 6 && my < r.y + r.h + 22) {
				Entry e = lightbox;
				lightbox = null;
				if (i == 0) editNote(e);
				else if (i == 1) openPicture(e);
				return true;
			}
			lx -= 12;
		}
		lightbox = null;
		return true;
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

	// ------------------------------------------------------------------ the slip (input / question / menu / stickers / calendar)

	/** A line break inside a note (the text field keeps no real line breaks). */
	static final char NL = '\u2028';

	private final class Slip {
		final String title, hint;
		final Consumer<String> done;
		String yes = "write", no = "cancel";
		Runnable onYes, onNo;
		TextFieldWidget field;
		final String value;
		float x, y, w, h;
		/** A menu: labels and what they do (no text field, no yes / no). */
		List<String> options;
		List<Runnable> optionActions;
		/** Sticker sheet for this entry. */
		Entry stickerEntry;
		/** Calendar of this month. */
		java.time.YearMonth month;
		/** Own notes: choose the ink (null = no choice shown). */
		String ink;
		/** Notes may have more than one line (Shift + Enter). */
		boolean multiline;
		/** Choosing the light: index into Lights.order() (-1: not this slip). */
		int lightIdx = -1;
		boolean lightNeutral;

		Slip(String title, String hint, String value, Consumer<String> done) {
			this.title = title;
			this.hint = hint;
			this.value = value;
			this.done = done;
		}

		/** Scale of the slip: the same as the book's writing (at least 1). */
		float k = 1;

		int lines() {
			if (field == null) return 1;
			int n = 1;
			for (char c : field.getText().toCharArray()) if (c == NL) n++;
			return Math.min(5, n);
		}

		void init() {
			k = Math.max(1f, Math.min(s, (width - 20) / 260f));
			w = 260;
			x = 0;
			y = 0;
			if (options != null) h = 34 + options.size() * 13 + 6;
			else if (stickerEntry != null) h = 34 + 2 * 26 + 24;
			else if (month != null) h = 46 + 7 * 14 + 18;
			else if (lightIdx >= 0) h = 40 + 104 + 18 + 24;
			else h = done == null ? 70 : 84 + (ink != null ? 12 : 0);
			if (done != null && options == null && stickerEntry == null && month == null) {
				field = new TextFieldWidget(textRenderer, 16, 40, (int) w - 32, 14, Text.literal(title));
				field.setMaxLength(600);
				field.setDrawsBackground(false);
				field.setEditableColor(theme == null ? 0x3B2716 : theme.blueInk() & 0xFFFFFF);
				var st = (theme == null ? Theme.PAINTED : theme).hand();
				field.setRenderTextProvider((s0, i) -> OrderedText.styledForwardsVisitedString(s0, st));
				field.setText(value == null ? "" : value.replace('\n', NL));
				field.setFocused(true);
				setFocused(field);
			}
		}

		float height() {
			return h + (field != null ? (lines() - 1) * 11 : 0);
		}

		void tick() {
		}

		/** Screen point -> slip point. */
		double lx(double mx) {
			return (mx - width / 2.0) / k + w / 2.0;
		}

		double ly(double my) {
			return (my - height / 2.0) / k + height() / 2.0;
		}

		void render(DrawContext g, int mx, int my, float delta) {
			g.fill(0, 0, width, height, 0x66000000);
			Theme th = theme == null ? Theme.PAINTED : theme;
			float hh = height();
			var m = g.getMatrices();
			m.push();
			m.translate(width / 2f, height / 2f, 800); // above the light in the hand
			m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-0.8f));
			m.scale(k, k, 1);
			m.translate(-w / 2, -hh / 2, 0);
			int lmx = (int) lx(mx), lmy = (int) ly(my);
			Quad.rect(g, th.tex("slip"), x, y, w, hh, 0xFFFFFFFF);
			Ink.draw(g, title, th.title(), x + 14, y + 10, th.ink(), th.titleScale() * 0.75f);
			Ink.draw(g, Ink.trim(hint, th.italic(), (int) w - 28), th.italic(), x + 14, y + 26, th.faded());
			if (options != null) {
				for (int i = 0; i < options.size(); i++) {
					float oy = y + 40 + i * 13;
					boolean hv = lmx >= x + 14 && lmx < x + w - 14 && lmy >= oy - 2 && lmy < oy + 11;
					String o = options.get(i);
					int c = o.startsWith("tear") ? th.redInk() : hv ? th.redInk() : th.ink();
					Ink.draw(g, o, th.body(), x + 18, oy, c);
					Ink.underline(g, x + 18, oy + 9, Ink.width(o, th.body()), Quad.alpha(c, hv ? 0.9f : 0.25f));
				}
				m.pop();
				return;
			}
			if (stickerEntry != null) {
				for (int i = 0; i < Pages.STICKERS.length; i++) {
					float sx = x + 18 + (i % 6) * 38, sy = y + 40 + (i / 6) * 26;
					boolean on = stickerEntry.stickers.contains(Pages.STICKERS[i]);
					boolean hv = lmx >= sx - 3 && lmx < sx + 23 && lmy >= sy - 3 && lmy < sy + 23;
					if (on) g.fill((int) sx - 3, (int) sy - 3, (int) sx + 23, (int) sy + 23, Quad.alpha(th.blueInk(), 0.18f));
					Pages.sticker(g, th, Pages.STICKERS[i], sx - (hv ? 1 : 0), sy - (hv ? 1 : 0), hv ? 22 : 20, (i * 37 % 11) - 5);
				}
				String done0 = "done";
				Ink.draw(g, done0, th.italic(), x + w - 16 - Ink.width(done0, th.italic()), y + hh - 16, th.ink());
				m.pop();
				return;
			}
			if (month != null) {
				drawCalendar(g, th, lmx, lmy);
				m.pop();
				return;
			}
			if (lightIdx >= 0) drawLightChoice(g, th, lmx, lmy);
			if (field != null) {
				Ink.underline(g, x + 14, y + 52 + (lines() - 1) * 11, w - 28, Quad.alpha(th.faded(), 0.7f));
				drawField(g, th);
				if (ink != null) {
					String[] inks = {"", "black", "red", "green", "pencil"};
					float iy = y + 58 + (lines() - 1) * 11;
					Ink.draw(g, "ink:", th.small(), x + 14, iy, th.faded());
					for (int i = 0; i < inks.length; i++) {
						float ix = x + 40 + i * 16;
						boolean on = ink.equals(inks[i]);
						g.fill((int) ix, (int) iy, (int) ix + 9, (int) iy + 9, th.noteInk(inks[i]));
						if (on) Ink.underline(g, ix - 1, iy + 11, 11, th.ink());
					}
				}
			}
			float by = y + hh - 16;
			boolean hy = overYes(lmx, lmy), hn = overNo(lmx, lmy);
			Ink.draw(g, yes, th.italic(), yesX(), by, done == null && lightIdx < 0 ? th.redInk() : th.ink());
			Ink.underline(g, yesX(), by + 9, Ink.width(yes, th.italic()), Quad.alpha(th.ink(), hy ? 0.9f : 0.3f));
			Ink.draw(g, no, th.italic(), noX(), by, th.faded());
			Ink.underline(g, noX(), by + 9, Ink.width(no, th.italic()), Quad.alpha(th.faded(), hn ? 0.9f : 0.3f));
			if (multiline) {
				String tip = "Shift + Enter: new line";
				Ink.draw(g, tip, th.small(), x + 14, by + 1, th.faded());
			}
			m.pop();
		}

		/** The light chooser: the light itself, turning, its name, arrows, "neutral light". */
		void drawLightChoice(DrawContext g, Theme th, int lmx, int lmy) {
			List<String> ids = Lights.order();
			String id = ids.get(lightIdx);
			Lights.Light l = Lights.get(id);
			float cy = y + 40 + 92;
			// its light behind it
			int col = Lights.color(id, false);
			float[] lp = Lights.lightPos(id, x + w / 2, cy - 64 * l.grip()[1] / 16f, 64, (float) (Anim.now() / 40.0 % 360), 0);
			Quad.rect(g, th.tex("glow"), lp[0] - 60, lp[1] - 60, 120, 120, Quad.alpha(col, 0.55f));
			// well in front of the paper: the model is deep, its back must not sink into the slip
			Lights.draw(g, id, x + w / 2, cy - 64 * Lights.get(id).grip()[1] / 16f, 160, 64, (float) (Anim.now() / 40.0 % 360), 0, 1);
			String nm = (lightIdx + 1) + " / " + ids.size() + "   " + l.name();
			Ink.draw(g, nm, th.body(), x + w / 2 - Ink.width(nm, th.body()) / 2f, y + 40 + 100, th.ink());
			boolean hl = lmx < x + 46 && lmy > y + 40 && lmy < y + 140, hr = lmx > x + w - 46 && lmy > y + 40 && lmy < y + 140;
			Pages.symbol(g, th, "arrow_l", x + 22, y + 82, 12, hl ? th.redInk() : th.ink());
			Pages.symbol(g, th, "arrow_r", x + w - 34, y + 82, 12, hr ? th.redInk() : th.ink());
			String nt = (lightNeutral ? "[x]" : "[ ]") + " neutral light on the pages";
			Ink.draw(g, nt, th.small(), x + 14, y + 40 + 114, th.faded());
		}

		void drawCalendar(DrawContext g, Theme th, int lmx, int lmy) {
			String head = month.getMonth().getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH) + " " + month.getYear();
			Ink.draw(g, head, th.body(), x + w / 2 - Ink.width(head, th.body()) / 2f, y + 38, th.ink());
			Pages.symbol(g, th, "arrow_l", x + 30, y + 38, 8, th.ink());
			Pages.symbol(g, th, "arrow_r", x + w - 38, y + 38, 8, th.ink());
			String[] wd = {"Mo", "Tu", "We", "Th", "Fr", "Sa", "Su"};
			float cw0 = (w - 44) / 7f;
			for (int i = 0; i < 7; i++) Ink.draw(g, wd[i], th.small(), x + 22 + i * cw0 + cw0 / 2 - Ink.width(wd[i], th.small()) / 2f, y + 52, th.faded());
			java.time.LocalDate first = month.atDay(1);
			int off = first.getDayOfWeek().getValue() - 1;
			java.util.Set<java.time.LocalDate> have = new java.util.HashSet<>(Store.days());
			for (int d = 1; d <= month.lengthOfMonth(); d++) {
				int cell = off + d - 1;
				float cx = x + 22 + (cell % 7) * cw0, cy = y + 64 + (cell / 7) * 14;
				java.time.LocalDate day = month.atDay(d);
				boolean has = have.contains(day), today = day.equals(LocalDate.now());
				boolean hv = has && lmx >= cx && lmx < cx + cw0 && lmy >= cy - 2 && lmy < cy + 11;
				String t = String.valueOf(d);
				if (today) g.fill((int) cx + 2, (int) cy - 2, (int) (cx + cw0 - 2), (int) cy + 10, Quad.alpha(th.redInk(), 0.15f));
				Ink.draw(g, t, has ? th.body() : th.small(), cx + cw0 / 2 - Ink.width(t, has ? th.body() : th.small()) / 2f, cy, has ? (hv ? th.redInk() : th.ink()) : Quad.alpha(th.faded(), 0.6f));
				if (has) Ink.underline(g, cx + cw0 / 2 - 4, cy + 9, 8, Quad.alpha(th.ink(), hv ? 0.9f : 0.3f));
			}
		}

		/**
		 * The typed line in hand writing, drawn like ink on the paper: the text field only keeps the text and the
		 * cursor, its own drawing (game font measure, dark shadow under every letter) looked doubled and smeared.
		 */
		void drawField(DrawContext g, Theme th) {
			var st = th.hand();
			String text = field.getText();
			int cursor = Math.max(0, Math.min(text.length(), field.getCursor()));
			float fx = x + 16, fy0 = y + 41, fw = w - 34;
			int col = ink != null ? th.noteInk(ink) : th.blueInk();
			// more lines: each its own row; the cursor's row keeps the cursor in view
			String[] rows = text.split(String.valueOf(NL), -1);
			int start = Math.max(0, rows.length - 5);
			int pos = 0, curRow = 0, curCol = 0;
			for (int r = 0; r < rows.length; r++) {
				if (cursor >= pos && cursor <= pos + rows[r].length()) {
					curRow = r;
					curCol = cursor - pos;
					break;
				}
				pos += rows[r].length() + 1;
			}
			String sel = field.getSelectedText();
			if (!sel.isEmpty() && sel.equals(text)) {
				g.fill((int) fx - 1, (int) fy0 - 1, (int) (fx + fw) + 1, (int) (fy0 + 11 * Math.min(5, rows.length)), Quad.alpha(th.blueInk(), 0.18f));
			}
			for (int r = start; r < rows.length; r++) {
				String row = rows[r];
				float fy = fy0 + (r - start) * 11;
				int c0 = r == curRow ? curCol : row.length();
				float before = Ink.width(row.substring(0, Math.min(c0, row.length())), st);
				float shift = Math.max(0, before - fw + 4);
				int from = 0;
				while (from < c0 && Ink.width(row.substring(0, from + 1), st) <= shift) from++;
				float off = Ink.width(row.substring(0, from), st);
				String shown = row.substring(from);
				while (!shown.isEmpty() && Ink.width(shown, st) > fw) shown = shown.substring(0, shown.length() - 1);
				Ink.draw(g, shown, st, fx, fy, col);
				if (r == curRow && field.isFocused() && (Util.getMeasuringTimeMs() / 500) % 2 == 0) {
					float cx = fx + before - off;
					g.fill((int) cx, (int) fy - 1, (int) cx + 1, (int) fy + 10, Quad.alpha(col, 0.85f));
				}
			}
		}

		float yesX() {
			return x + w - 16 - Ink.width(yes, theme.italic());
		}

		float noX() {
			return yesX() - 16 - Ink.width(no, theme.italic());
		}

		boolean overYes(double mx, double my) {
			float hh = height();
			return mx >= yesX() - 2 && mx < yesX() + Ink.width(yes, theme.italic()) + 2 && my >= y + hh - 18 && my < y + hh - 4;
		}

		boolean overNo(double mx, double my) {
			float hh = height();
			return mx >= noX() - 2 && mx < noX() + Ink.width(no, theme.italic()) + 2 && my >= y + hh - 18 && my < y + hh - 4;
		}

		/** Text typed that would be lost by closing. */
		boolean hasNewText() {
			return field != null && !field.getText().isBlank() && !field.getText().equals(value == null ? "" : value.replace('\n', NL));
		}

		boolean click(double mx0, double my0, int button) {
			double mx = lx(mx0), my = ly(my0);
			float hh = height();
			boolean outside = mx < x || mx > x + w || my < y || my > y + hh;
			if (options != null) {
				for (int i = 0; i < options.size(); i++) {
					float oy = y + 40 + i * 13;
					if (mx >= x + 14 && mx < x + w - 14 && my >= oy - 2 && my < oy + 11) {
						slip = null;
						optionActions.get(i).run();
						return true;
					}
				}
				if (outside) slip = null;
				return true;
			}
			if (stickerEntry != null) {
				for (int i = 0; i < Pages.STICKERS.length; i++) {
					float sx = x + 18 + (i % 6) * 38, sy = y + 40 + (i / 6) * 26;
					if (mx >= sx - 3 && mx < sx + 23 && my >= sy - 3 && my < sy + 23) {
						String st = Pages.STICKERS[i];
						if (!stickerEntry.stickers.remove(st)) {
							if (stickerEntry.stickers.size() >= 3) stickerEntry.stickers.remove(0);
							stickerEntry.stickers.add(st);
						}
						Store.changed();
						sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.9f);
						return true;
					}
				}
				if (outside || my > y + hh - 20) slip = null;
				return true;
			}
			if (month != null) {
				if (my >= y + 34 && my < y + 48) {
					if (mx < x + 50) month = month.minusMonths(1);
					else if (mx > x + w - 50) month = month.plusMonths(1);
					return true;
				}
				float cw0 = (w - 44) / 7f;
				int off = month.atDay(1).getDayOfWeek().getValue() - 1;
				java.util.Set<java.time.LocalDate> have = new java.util.HashSet<>(Store.days());
				for (int d = 1; d <= month.lengthOfMonth(); d++) {
					int cell = off + d - 1;
					float cx = x + 22 + (cell % 7) * cw0, cy = y + 64 + (cell / 7) * 14;
					if (mx >= cx && mx < cx + cw0 && my >= cy - 2 && my < cy + 11 && have.contains(month.atDay(d))) {
						slip = null;
						turnToDay(month.atDay(d));
						return true;
					}
				}
				if (outside) slip = null;
				return true;
			}
			if (lightIdx >= 0 && !overYes(mx, my) && !overNo(mx, my) && !outside) {
				int n = Lights.order().size();
				if (my > y + 40 && my < y + 140 && mx < x + 46) lightIdx = (lightIdx + n - 1) % n;
				else if (my > y + 40 && my < y + 140 && mx > x + w - 46) lightIdx = (lightIdx + 1) % n;
				else if (my >= y + 40 + 112 && my < y + 40 + 124) lightNeutral = !lightNeutral;
				sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.8f);
				return true;
			}
			if (overYes(mx, my)) {
				accept();
				return true;
			}
			if (ink != null && field != null) {
				float iy = y + 58 + (lines() - 1) * 11;
				String[] inks = {"", "black", "red", "green", "pencil"};
				for (int i = 0; i < inks.length; i++) {
					float ix = x + 40 + i * 16;
					if (mx >= ix - 2 && mx < ix + 11 && my >= iy - 2 && my < iy + 11) {
						ink = inks[i];
						return true;
					}
				}
			}
			if (overNo(mx, my) || outside) {
				if (outside && hasNewText()) askThrowAway(this);
				else {
					slip = null;
					if (onNo != null) onNo.run();
				}
				return true;
			}
			if (field != null) field.mouseClicked(mx, my, button);
			return true;
		}

		void accept() {
			slip = null;
			slipInk = ink;
			if (ink != null) lastInk = ink;
			if (done != null && field != null) done.accept(field.getText().replace(NL, '\n'));
			if (onYes != null) onYes.run();
			relayout = true;
		}

		boolean key(int key, int scan, int mods) {
			if (key == GLFW.GLFW_KEY_ESCAPE) {
				if (hasNewText()) askThrowAway(this);
				else {
					slip = null;
					if (onNo != null) onNo.run();
				}
				return true;
			}
			if (lightIdx >= 0 && (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT)) {
				int n = Lights.order().size();
				lightIdx = (lightIdx + (key == GLFW.GLFW_KEY_LEFT ? n - 1 : 1)) % n;
				return true;
			}
			if (options != null || stickerEntry != null || month != null) {
				if (month != null && key == GLFW.GLFW_KEY_LEFT) month = month.minusMonths(1);
				if (month != null && key == GLFW.GLFW_KEY_RIGHT) month = month.plusMonths(1);
				return true;
			}
			if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
				if (multiline && (mods & GLFW.GLFW_MOD_SHIFT) != 0 && field != null) {
					if (lines() < 5) field.write(String.valueOf(NL));
					return true;
				}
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

	/** Esc / click outside a slip with new writing: ask first. */
	private void askThrowAway(Slip writing) {
		Slip q = new Slip("Throw it away?", "What you wrote is not kept.", null, null);
		q.yes = "throw away";
		q.no = "keep writing";
		q.onYes = () -> slip = null;
		// "keep writing" brings the slip back
		q.onNo = () -> slip = writing;
		q.init();
		slip = q;
	}
}
