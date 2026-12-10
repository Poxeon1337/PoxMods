package dev.pox.poxjournal.book;

import dev.pox.poxjournal.Atlas;
import dev.pox.poxjournal.Config;
import dev.pox.poxjournal.Entry;
import dev.pox.poxjournal.Expeditions;
import dev.pox.poxjournal.Kind;
import dev.pox.poxjournal.Store;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import org.lwjgl.glfw.GLFW;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * The Long Scroll: the whole journal as one long parchment between two wooden rolls - months, weeks, every played
 * day as an ink dot, and wax seals for the big moments (new dimensions, legends, bosses, expeditions, named days,
 * pinned entries, atlas pieces). It rises tied with a red ribbon, the ribbon slips off, it unrolls and the seals are
 * pressed on one after the other. Drag or scroll to move along it; a seal turns the book to its day.
 */
public class LongScrollScreen extends Screen {
	private final Screen parent;
	private long openAt, closeAt = -1;
	private float k;
	private float dayW;
	private double scroll;
	private boolean dragging;
	private double dragFrom, scrollFrom;
	private LocalDate first, last;
	private final List<Seal> seals = new ArrayList<>();
	private final List<Band> bands = new ArrayList<>();
	private final boolean anim;
	private int sealSounds;

	/** A big moment: its day, title, wax colour, the entry (or null) and which row of labels. */
	record Seal(LocalDate day, String title, int color, Entry entry, int row) {}

	/** An expedition: a band above the line from its first to its last day. */
	record Band(LocalDate from, LocalDate to, String name) {}

	public LongScrollScreen(Screen parent) {
		super(Text.literal("The Long Scroll"));
		this.parent = parent;
		this.anim = BookScreen.animOk();
		openAt = Anim.now();
		collect();
	}

	// ------------------------------------------------------------------ what goes on the scroll

	private void collect() {
		List<LocalDate> days = Store.days();
		last = LocalDate.now();
		first = last.minusDays(13);
		for (LocalDate d : days) if (d.isBefore(first)) first = d;
		if (!Store.loaded()) return;
		Store.Data d = Store.data();
		List<Entry> es = new ArrayList<>(d.entries);
		es.sort((a, b) -> Long.compare(a.time, b.time));
		boolean firstMon = true;
		for (Entry e : es) {
			String t = e.title;
			Integer col = null;
			String label = null;
			if (t.startsWith("New dimension")) {
				col = 0xFF6B3A8C;
				label = t.replace("New dimension: ", "");
			} else if (t.startsWith("Legendary Pokémon met") || t.startsWith("Mythical Pokémon met")) {
				col = 0xFFC9A23A;
				label = t.substring(t.indexOf(": ") + 2).replaceAll(" \\(Lv \\d+\\)", "");
			} else if (t.startsWith("Beat ")) {
				col = 0xFF9E2A22;
				label = t;
			} else if (t.startsWith("New Pokémon") && firstMon) {
				firstMon = false;
				col = 0xFFD8B04A;
				label = "First Pokémon: " + t.substring(13).replaceAll(" \\(Lv.*$", "");
			} else if (e.pinned) {
				col = 0xFF2E4A8C;
				label = t;
			} else if (e.kind() == Kind.BUILD && e.blocks >= 500) {
				col = 0xFF6E5A3A;
				label = t;
			}
			if (col != null) seals.add(new Seal(e.day(), label, col, e, 0));
		}
		for (var en : d.dayInfo.entrySet()) {
			if (en.getValue().name == null || en.getValue().name.isBlank()) continue;
			try {
				seals.add(new Seal(LocalDate.parse(en.getKey()), "\"" + en.getValue().name + "\"", 0xFF7A4A2A, null, 0));
			} catch (Exception ignored) {
			}
		}
		for (Atlas.Piece p : d.atlas) seals.add(new Seal(day(p.time), "Atlas: " + p.title(), 0xFF2F6E6A, null, 0));
		for (Expeditions.Expedition x : d.expeditions) {
			bands.add(new Band(day(x.start), x.running() ? LocalDate.now() : day(x.end), x.name));
			seals.add(new Seal(day(x.start), "Set out: " + x.name, 0xFF2F5130, null, 0));
		}
		seals.add(new Seal(first, "The journal begins", 0xFF5A4632, null, 0));
		seals.sort((a, b) -> a.day.compareTo(b.day));
		// rows: labels of seals close together go up and down in turns
		List<Seal> out = new ArrayList<>();
		LocalDate prev = null;
		int row = 0;
		for (Seal s : seals) {
			if (prev != null && ChronoUnit.DAYS.between(prev, s.day) < 5) row = (row + 1) % 4;
			else row = 0;
			out.add(new Seal(s.day, s.title, s.color, s.entry, row));
			prev = s.day;
		}
		seals.clear();
		seals.addAll(out);
	}

	private static LocalDate day(long ms) {
		return java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate();
	}

	// ------------------------------------------------------------------ geometry

	@Override
	protected void init() {
		k = Math.max(0.8f, Math.min(1.8f, height / 240f));
		long days = ChronoUnit.DAYS.between(first, last) + 1;
		// few days: they spread over the whole scroll; many: 14 units each and the scroll moves
		dayW = Math.max(14 * k, (paperW() - 70 * k) / Math.max(1, days));
		// start with today at the right end
		scroll = Math.max(0, contentW() - paperW() + 30 * k);
	}

	private float rollW() {
		return 18 * k;
	}

	private float paperH() {
		return Math.min(height * 0.62f, 150 * k);
	}

	private float paperX0() {
		return 18 * k + rollW();
	}

	private float paperW() {
		return width - 2 * paperX0();
	}

	private float paperY() {
		return (height - paperH()) / 2f;
	}

	private float contentW() {
		return (ChronoUnit.DAYS.between(first, last) + 1) * dayW + 60 * k;
	}

	private float xOf(LocalDate d) {
		return (float) (paperX0() + 30 * k + ChronoUnit.DAYS.between(first, d) * dayW + dayW / 2 - scroll);
	}

	// ------------------------------------------------------------------ drawing

	@Override
	public void renderBackground(DrawContext g, int mx, int my, float delta) {
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		if (parent != null) parent.render(g, -1, -1, delta);
		long now = Anim.now();
		float t = (now - openAt) / 1000f;
		if (!anim) t = 10;
		float close = closeAt < 0 ? 0 : Math.min(1, (now - closeAt) / 450f);
		if (closeAt >= 0 && close >= 1) {
			client.setScreen(parent);
			return;
		}
		g.fill(0, 0, width, height, Quad.alpha(0xB0000000, Math.min(1, t * 3) * (1 - close)));
		var m = g.getMatrices();
		m.push();
		m.translate(0, 0, 300);
		// rising (0 - 0.35 s), ribbon off (0.35 - 0.6 s), unrolling (0.6 - 1.4 s), seals (from 1.2 s)
		float rise = Anim.out(Anim.clamp(t / 0.35f));
		float ribbon = Anim.clamp((t - 0.35f) / 0.25f);
		float unroll = Anim.inOut(Anim.clamp((t - 0.6f) / 0.8f));
		if (closeAt >= 0) unroll = 1 - Anim.inOut(Math.min(1, close * 1.4f));
		float py = paperY() + (1 - rise) * height * 0.6f, ph = paperH();
		float full = paperW();
		float vis = full * unroll;
		float leftRollX = paperX0() - rollW() + (1 - unroll) * (full / 2f), x0 = leftRollX + rollW();
		if (unroll > 0.01f) {
			// the paper between the rolls, its texture moving with the scroll
			float u0 = (float) ((scroll / (256 * k)) % 1.0);
			Quad.fill(g, x0 + 3, py + 5, x0 + vis + 3, py + 5, x0 + vis + 3, py + ph + 5, x0 + 3, py + ph + 5, 0x55000000);
			Quad.rect(g, Identifier.of("poxjournal", "textures/book/scroll.png"), x0, py, vis, ph, u0, 0, u0 + vis / (256 * k), 1, 0xFFFFFFFF);
			g.enableScissor((int) x0, (int) py, (int) Math.ceil(x0 + vis), (int) Math.ceil(py + ph));
			drawContent(g, py, ph, t, mx, my);
			g.disableScissor();
		}
		// the rolls
		drawRoll(g, leftRollX, py - 8 * k, ph + 16 * k);
		drawRoll(g, x0 + vis, py - 8 * k, ph + 16 * k);
		// the ribbon round the rolled scroll, slipping off
		if (ribbon < 1 && closeAt < 0) {
			float rx = (leftRollX + x0 + vis + rollW()) / 2f, ry = py + ph / 2f;
			m.push();
			m.translate(rx + ribbon * 30 * k, ry + ribbon * ribbon * height * 0.5f, 0);
			m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(ribbon * 70));
			int red = Quad.alpha(0xFF8E1B1B, 1 - ribbon * 0.5f);
			Quad.fill(g, -rollW() * 1.4f, -3 * k, rollW() * 1.4f, -3 * k, rollW() * 1.4f, 3 * k, -rollW() * 1.4f, 3 * k, red);
			Quad.fill(g, 0, 0, 6 * k, 14 * k, 3 * k, 15 * k, -2 * k, 1, red);
			Quad.fill(g, 0, 0, -6 * k, 13 * k, -9 * k, 12 * k, -2 * k, 0, red);
			m.pop();
			if (ribbon > 0 && !ribbonSounded) {
				ribbonSounded = true;
				sound(SoundEvents.ITEM_ARMOR_EQUIP_LEATHER.value(), 1.4f);
			}
		}
		if (unroll > 0 && !unrollSounded && closeAt < 0) {
			unrollSounded = true;
			sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.6f);
		}
		m.pop();
		if (closeAt < 0 && t > 1.4f) {
			String h = "drag or scroll to move along it  ·  a seal turns the book to its day  ·  Esc";
			g.drawText(textRenderer, h, (width - textRenderer.getWidth(h)) / 2, (int) (py + ph + 14 * k), 0x99E8D8B4, false);
			String title = "The Long Scroll";
			var st = Theme.PAINTED.title();
			float tw = Ink.width(title, st) * k;
			Ink.draw(g, title, st, (width - tw) / 2f, py - 28 * k, 0xFFE8D8B4, k);
		}
	}

	private boolean ribbonSounded, unrollSounded;

	private void drawRoll(DrawContext g, float x, float y, float h) {
		Quad.fill(g, x + 3, y + 4, x + rollW() + 3, y + 4, x + rollW() + 3, y + h + 4, x + 3, y + h + 4, 0x44000000);
		Quad.rect(g, Identifier.of("poxjournal", "textures/book/roll.png"), x, y, rollW(), h, 0xFFFFFFFF);
	}

	private Seal hoverSeal;

	private void drawContent(DrawContext g, float py, float ph, float t, int mx, int my) {
		Theme th = Theme.PAINTED;
		var it = th.italic();
		var small = th.small();
		var hand = th.hand();
		int ink = 0xFF3B2716, faded = 0xFF7A6448;
		float base = py + ph * 0.56f;
		float left = paperX0(), right = paperX0() + paperW();
		// the line
		Pages.penLine(g, left, base, right, base, 0.9f * k, Quad.alpha(ink, 0.8f));
		// months and weeks
		LocalDate d = first;
		while (!d.isAfter(last)) {
			float x = xOf(d);
			if (x > left - 60 * k && x < right + 10) {
				if (d.getDayOfMonth() == 1 || d.equals(first)) {
					String mn = Pages.month(d) + " " + d.getYear();
					Ink.draw(g, mn, it, x - dayW / 2, py + 8 * k, ink, k);
					Pages.penLine(g, x - dayW / 2, py + 19 * k, x - dayW / 2, base + 6 * k, 0.6f * k, Quad.alpha(faded, 0.5f));
				}
				if (d.getDayOfWeek() == java.time.DayOfWeek.MONDAY) {
					Pages.penLine(g, x - dayW / 2, base - 4 * k, x - dayW / 2, base + 4 * k, 0.7f * k, faded);
					Ink.draw(g, String.valueOf(d.getDayOfMonth()), small, x - dayW / 2 + 1.5f * k, base + 4 * k, faded, k * 0.9f);
				}
				// a played day: an ink dot, bigger with more time
				int secs = Store.played(d);
				if (secs > 0 || !Store.of(d).isEmpty()) {
					float r = Math.min(3.2f, 1.1f + secs / 3600f * 0.6f) * k;
					Quad.fill(g, x - r, base - r, x + r, base - r, x + r, base + r, x - r, base + r, Quad.alpha(ink, 0.85f));
				}
			}
			d = d.plusDays(1);
		}
		// expeditions: a band just above the line, the name over it
		for (Band b : bands) {
			float x1 = xOf(b.from) - dayW / 2, x2 = xOf(b.to) + dayW / 2;
			float by = base - 11 * k;
			Quad.fill(g, x1, by, x2, by, x2, by + 3 * k, x1, by + 3 * k, 0x662F5130);
			String n = Ink.trim(b.name, it, (int) Math.max(30, (x2 - x1) / (k * 0.85f)));
			Ink.draw(g, n, it, x1, by - 9 * k, 0xFF2F5130, k * 0.85f);
		}
		// today
		float tx = xOf(LocalDate.now());
		Pages.penLine(g, tx, base - 6 * k, tx, base + 12 * k, 1.1f * k, 0xFFA02A1E);
		Ink.draw(g, "today", it, tx + 2 * k, base + 10 * k, 0xFFA02A1E, k * 0.9f);
		// the seals, pressed on one after the other while it unrolls: the moments of a day stand in a column (above
		// and below the line in turns); a name is written only where it does not run into another one
		hoverSeal = null;
		// first where each seal goes, then the seals, then the names (a name only where it hits no seal and no name)
		List<float[]> pos = new ArrayList<>();
		java.util.Map<LocalDate, Integer> perDay = new java.util.HashMap<>();
		for (Seal s : seals) {
			int nth = perDay.merge(s.day, 1, Integer::sum) - 1;
			boolean up = nth % 2 == 0;
			int level = nth / 2;
			float sy = up ? base - 34 * k - level * 19 * k : base + 32 * k + level * 19 * k;
			pos.add(new float[] {xOf(s.day), sy, level, up ? 1 : 0});
		}
		List<float[]> labelBoxes = new ArrayList<>();
		float[] appearOf = new float[seals.size()];
		int n = 0;
		for (int i = 0; i < seals.size(); i++) {
			Seal s = seals.get(i);
			float x = pos.get(i)[0], sy = pos.get(i)[1];
			boolean up = pos.get(i)[3] > 0;
			int level = (int) pos.get(i)[2];
			appearOf[i] = -1;
			if (sy < py + 20 * k || sy > py + ph - 10 * k) continue;
			if (x < left - 20 * k || x > right + 20 * k) {
				n++;
				continue;
			}
			float appear = anim ? Anim.clamp((t - 1.15f - n * 0.07f) / 0.14f) : 1;
			n++;
			appearOf[i] = appear;
			if (appear <= 0) continue;
			if (appear >= 1 && anim && closeAt < 0 && sealSounds < 8 && pressed.add(s)) {
				sealSounds++;
				sound(SoundEvents.BLOCK_WOOD_PLACE, 1.3f + sealSounds * 0.03f);
			}
			float size = 15 * k * Anim.lerp(1.7f, 1f, Anim.in(appear));
			if (level == 0) Pages.penLine(g, x, base, x, sy + (up ? 7 * k : -7 * k), 0.5f * k, Quad.alpha(faded, appear));
			boolean hv = closeAt < 0 && Math.abs(mx - x) < 8 * k && Math.abs(my - sy) < 8 * k;
			if (hv) hoverSeal = s;
			Quad.rect(g, Identifier.of("poxjournal", "textures/book/seal.png"), x - size / 2, sy - size / 2, size, size, Quad.alpha(s.color, appear));
		}
		float ls = k * 0.88f;
		for (int i = 0; i < seals.size(); i++) {
			if (appearOf[i] <= 0) continue;
			Seal s = seals.get(i);
			float x = pos.get(i)[0], sy = pos.get(i)[1];
			String lab = Ink.trim(s.title, small, 120);
			float lw = Ink.width(lab, small) * ls, lx = x + 9 * k, ly = sy - 3.5f * k;
			boolean hv = hoverSeal == s;
			boolean free = lx + lw < right - 2;
			for (float[] b : labelBoxes) if (lx < b[2] && lx + lw > b[0] && ly < b[3] && ly + 8 * k > b[1]) free = false;
			for (int j = 0; j < pos.size(); j++) {
				if (j == i || appearOf[j] <= 0) continue;
				float[] q = pos.get(j);
				if (q[0] + 8 * k > lx && q[0] - 8 * k < lx + lw && Math.abs(q[1] - sy) < 10 * k) free = false;
			}
			if (free || hv) {
				labelBoxes.add(new float[] {lx, ly, lx + lw, ly + 8 * k});
				Ink.draw(g, lab, small, lx, ly, Quad.alpha(hv ? 0xFFA02A1E : ink, appearOf[i]), ls);
			}
		}
		if (hoverSeal != null) {
			String when = Pages.weekday(hoverSeal.day) + ", " + Pages.ordinal(hoverSeal.day.getDayOfMonth()) + " " + Pages.month(hoverSeal.day) + " "
				+ hoverSeal.day.getYear() + ":  " + hoverSeal.title;
			when = Ink.trim(when, it, (int) ((right - left - 20 * k) / k));
			float w = Ink.width(when, it) * k;
			float bx = Math.max(left + 6 * k, Math.min(right - w - 6 * k, mx - w / 2)), by = py + ph - 14 * k;
			Ink.draw(g, when, it, bx, by, 0xFFA02A1E, k);
		}
	}

	private final java.util.Set<Seal> pressed = new java.util.HashSet<>();

	// ------------------------------------------------------------------ input

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (closeAt >= 0) return true;
		if (anim && Anim.now() - openAt < 1400) {
			openAt -= 5000;
			return true;
		}
		if (hoverSeal != null && parent instanceof BookScreen b) {
			LocalDate d = hoverSeal.day;
			client.setScreen(parent);
			b.turnToDay(d);
			return true;
		}
		if (my < paperY() - 10 || my > paperY() + paperH() + 10) {
			close();
			return true;
		}
		dragging = true;
		dragFrom = mx;
		scrollFrom = scroll;
		return true;
	}

	@Override
	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		if (dragging) setScroll(scrollFrom - (mx - dragFrom));
		return true;
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		dragging = false;
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		setScroll(scroll - (v + h) * dayW * 4);
		return true;
	}

	private void setScroll(double v) {
		scroll = Math.max(0, Math.min(Math.max(0, contentW() - paperW() + 30 * k), v));
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (key == GLFW.GLFW_KEY_ESCAPE) {
			close();
			return true;
		}
		if (key == GLFW.GLFW_KEY_LEFT) setScroll(scroll - dayW * 7);
		if (key == GLFW.GLFW_KEY_RIGHT) setScroll(scroll + dayW * 7);
		if (key == GLFW.GLFW_KEY_HOME) setScroll(0);
		if (key == GLFW.GLFW_KEY_END) setScroll(1e9);
		return true;
	}

	@Override
	public void close() {
		if (closeAt >= 0) return;
		if (!anim) {
			client.setScreen(parent);
			return;
		}
		closeAt = Anim.now();
		sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.5f);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	private void sound(SoundEvent e, float pitch) {
		if (!Config.get().bookSounds) return;
		MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(e, pitch, 0.5f));
	}

	// ------------------------------------------------------------------ test bench

	public int benchSeals() {
		return seals.size();
	}

	public void benchSkip() {
		openAt -= 10000;
	}

	/** Bench: the animation stands at this moment (ms after opening; with Anim's clock stopped). */
	public void benchAt(long ms) {
		openAt = Anim.now() - ms;
	}

	public void benchScroll(double v) {
		setScroll(v);
	}

	/** Screen position of the n-th seal (after skipping), or null when off the paper. */
	public float[] benchSeal(int n) {
		if (n >= seals.size()) return null;
		Seal s = seals.get(n);
		int nth = 0;
		for (int i = 0; i < n; i++) if (seals.get(i).day.equals(s.day)) nth++;
		float base = paperY() + paperH() * 0.56f;
		boolean up = nth % 2 == 0;
		int level = nth / 2;
		return new float[] {xOf(s.day), up ? base - 34 * k - level * 19 * k : base + 32 * k + level * 19 * k};
	}
}
