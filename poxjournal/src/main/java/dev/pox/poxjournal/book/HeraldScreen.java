package dev.pox.poxjournal.book;

import dev.pox.poxjournal.Config;
import dev.pox.poxjournal.herald.Herald;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Azure Alcove Town Herald, as a real old newspaper: black ink on newsprint, the town's seal, a Rye and blackletter masthead, columns, rules and a
 * printed photo. Two pages (the front page and the inside). A new issue is tossed onto the book and unfolds; from the
 * book's tab it just unfolds. A click on a story opens it as a cutting to read in bigger print.
 */
public class HeraldScreen extends Screen {
	/** Paper size in paper units. */
	static final float PW = 320, PH = 440;
	private static final int INK = 0xFF161616, GREY = 0xFF5A5A58, RULE = 0xFF2A2A2A;

	private final Screen parent;
	private final boolean toss;
	private List<Herald.Issue> issues = new ArrayList<>();
	private int idx;
	private int page;
	private long openAt, closeAt = -1, turnAt = -1;
	private int turnTo;
	private boolean landed;
	private float s, x0, y0;
	private Herald.Article reading;
	private float readScroll, readMax;

	private interface Op {
		void draw(DrawContext g);
	}

	private record Hit(float x, float y, float w, float h, Herald.Article a, Runnable r) {
		boolean over(double px, double py) {
			return px >= x && py >= y && px < x + w && py < y + h;
		}
	}

	private final List<List<Op>> ops = new ArrayList<>();
	private final List<List<Hit>> hits = new ArrayList<>();
	private String laidOut = "";

	public HeraldScreen(Screen parent, boolean toss) {
		this(parent, toss, null);
	}

	/** issue: open at this one (null = the newest). */
	public HeraldScreen(Screen parent, boolean toss, Herald.Issue issue) {
		super(Text.literal("The Azure Alcove Town Herald"));
		this.parent = parent;
		this.toss = toss && Config.get().heraldToss && BookScreen.animOk();
		issues = Herald.issues();
		idx = issues.size() - 1;
		if (issue != null) for (int i = 0; i < issues.size(); i++) if (issues.get(i).week.equals(issue.week)) idx = i;
		// from the tab: the newest printed issue (the running week's early edition is one step further)
		else if (idx > 0 && issues.get(idx).early) idx--;
		openAt = Anim.now();
		if (idx >= 0) Herald.markRead(issues.get(idx));
	}

	private Herald.Issue issue() {
		return idx >= 0 && idx < issues.size() ? issues.get(idx) : null;
	}

	// ------------------------------------------------------------------ fonts

	private static Style font(String n) {
		return Style.EMPTY.withFont(Identifier.of("poxjournal", n));
	}

	static final Style BODY = font("news"), BOLD = font("news_bold"), ITAL = font("news_italic"), RYE = font("rye"), COOK = font("cook");
	/** The seal of Azure Alcove Town, the paper's publisher. */
	static final Identifier CREST = Identifier.of("poxjournal", "textures/book/crest.png");
	/** Ops of the front page's head (masthead, date line): the folded paper shows these. */
	private int mastOps = 14;

	// ------------------------------------------------------------------ geometry

	@Override
	protected void init() {
		s = Math.min((height - 26) / PH, (width - 60) / PW);
		x0 = (width - PW * s) / 2f;
		y0 = (height - PH * s) / 2f;
		laidOut = "";
	}

	private void layoutIfNeeded() {
		Herald.Issue is = issue();
		String key = (is == null ? "" : is.week + is.early) + width + "x" + height;
		if (key.equals(laidOut)) return;
		laidOut = key;
		ops.clear();
		hits.clear();
		ops.add(new ArrayList<>());
		ops.add(new ArrayList<>());
		hits.add(new ArrayList<>());
		hits.add(new ArrayList<>());
		if (is == null) return;
		front(is, ops.get(0), hits.get(0));
		inside(is, ops.get(1), hits.get(1));
	}

	// ------------------------------------------------------------------ text helpers (paper units)

	/** Draws text at (x, y), scale sc. */
	private static Op text(String t, Style st, float x, float y, float sc, int col) {
		return g -> Ink.draw(g, t, st, x, y, col, sc);
	}

	private static float w(String t, Style st, float sc) {
		return Ink.width(t, st) * sc;
	}

	private static List<String> wrap(String t, Style st, float sc, float width) {
		return Ink.wrap(t, st, (int) (width / sc));
	}

	private static Op hrule(float x, float y, float len, float th) {
		return g -> {
			var m = g.getMatrices();
			m.push();
			m.translate(x, y, 0);
			m.scale(len, th, 1);
			g.fill(0, 0, 1, 1, RULE);
			m.pop();
		};
	}

	private static Op vrule(float x, float y, float len, float th) {
		return g -> {
			var m = g.getMatrices();
			m.push();
			m.translate(x, y, 0);
			m.scale(th, len, 1);
			g.fill(0, 0, 1, 1, RULE);
			m.pop();
		};
	}

	private static Op box(float x, float y, float bw, float bh) {
		return g -> {
			var m = g.getMatrices();
			m.push();
			m.translate(x, y, 0);
			m.scale(bw, 0.6f, 1);
			g.fill(0, 0, 1, 1, RULE);
			m.pop();
			m.push();
			m.translate(x, y + bh, 0);
			m.scale(bw, 0.6f, 1);
			g.fill(0, 0, 1, 1, RULE);
			m.pop();
			m.push();
			m.translate(x, y, 0);
			m.scale(0.6f, bh, 1);
			g.fill(0, 0, 1, 1, RULE);
			m.pop();
			m.push();
			m.translate(x + bw, y, 0);
			m.scale(0.6f, bh + 0.6f, 1);
			g.fill(0, 0, 1, 1, RULE);
			m.pop();
		};
	}

	/** Headline lines (bold), centred or left; returns the height used. */
	private static float headline(List<Op> o, String t, float x, float y, float width, float sc, int maxLines, boolean centre) {
		List<String> lines = wrap(t, BOLD, sc, width);
		float lh = 9.6f * sc;
		int n = Math.min(lines.size(), maxLines);
		for (int i = 0; i < n; i++) {
			String l = lines.get(i);
			if (i == n - 1 && lines.size() > n) l = trimTo(l + "…", BOLD, sc, width);
			float lx = centre ? x + (width - w(l, BOLD, sc)) / 2f : x;
			o.add(text(l, BOLD, lx, y + i * lh, sc, INK));
		}
		return n * lh;
	}

	private static String trimTo(String l, Style st, float sc, float width) {
		while (l.length() > 2 && w(l, st, sc) > width) l = l.substring(0, l.length() - 2) + "…";
		return l;
	}

	/** Text lines of paragraphs (the first line of each indented; "" = a small gap between paragraphs). */
	private static List<String> lines(List<String> paras, Style st, float sc, float width) {
		List<String> out = new ArrayList<>();
		for (int p = 0; p < paras.size(); p++) {
			List<String> l = wrap("   " + paras.get(p), st, sc, width);
			out.addAll(l);
		}
		return out;
	}

	/**
	 * Flows text into columns (x of each, same top and height). When it does not fit, the last line says where to read
	 * on. Returns true when all of it fitted.
	 */
	private static boolean flow(List<Op> o, List<String> paras, float[] xs, float top, float colW, float colH, float sc, int col) {
		float lh = 8.2f * sc;
		List<String> ls = lines(paras, BODY, sc, colW);
		int max = Math.max(1, (int) (colH / lh));
		// balanced: the columns get the same number of lines (the last one may have fewer)
		int per = Math.min(max, Math.max(1, (int) Math.ceil(ls.size() / (double) xs.length)));
		int cap = per * xs.length;
		boolean all = ls.size() <= cap;
		int k = 0;
		for (int c = 0; c < xs.length && k < ls.size(); c++) {
			for (int i = 0; i < per && k < ls.size(); i++, k++) {
				String l = ls.get(k);
				boolean last = !all && k == cap - 1;
				if (last) {
					o.add(text(trimTo("(read on - click)", ITAL, sc, colW), ITAL, xs[c], top + i * lh, sc, GREY));
					return false;
				}
				o.add(text(l, BODY, xs[c], top + i * lh, sc, col));
			}
		}
		return all;
	}

	private static float flowHeight(List<String> paras, float colW, float sc, int cols) {
		float lh = 8.2f * sc;
		int n = lines(paras, BODY, sc, colW).size();
		return (float) Math.ceil(n / (double) cols) * lh;
	}

	private static Op caps(String t, float x, float y, float width, float sc) {
		// a small section title between two rules
		return g -> {
			float tw = w(t, BOLD, sc);
			float cx = x + (width - tw) / 2f;
			Ink.draw(g, t, BOLD, cx, y, INK, sc);
			var m = g.getMatrices();
			for (float lx : new float[] {x, cx + tw + 4}) {
				float len = (lx == x ? cx - 4 - x : x + width - lx);
				if (len <= 0) continue;
				m.push();
				m.translate(lx, y + 3.4f * sc, 0);
				m.scale(len, 0.5f, 1);
				g.fill(0, 0, 1, 1, RULE);
				m.pop();
			}
		};
	}

	// ------------------------------------------------------------------ the front page

	private void front(Herald.Issue is, List<Op> o, List<Hit> h) {
		float m = 12, cw = PW - 2 * m;
		// the town's seal on the left, the price on the right, the name in two lines between
		o.add(g -> Quad.rect(g, CREST, m - 2, 4, 50, 50, 0xFFFFFFFF));
		o.add(box(PW - m - 58, 16, 58, 26));
		o.add(text("PRICE", BOLD, PW - m - 54, 19, 0.62f, INK));
		o.add(text("ONE EMERALD", BODY, PW - m - 54, 26, 0.62f, INK));
		o.add(text(is.early ? "EARLY EDITION" : "WEEKLY", BODY, PW - m - 54, 33, 0.62f, is.early ? 0xFF7A1F1A : INK));
		String town = "The Azure Alcove Town";
		float ts = Math.min(0.95f, (cw - 140) / Math.max(1, w(town, RYE, 1)));
		o.add(text(town, RYE, (PW - w(town, RYE, ts)) / 2f, 5, ts, INK));
		// the blackletter's tall glyphs reach about 16 px above their line, so the line sits low under the town name
		String mast = "Herald";
		float ms = Math.min(1.25f, (cw - 140) / Math.max(1, w(mast, COOK, 1)));
		o.add(text(mast, COOK, (PW - w(mast, COOK, ms)) / 2f, 33, ms, INK));
		o.add(hrule(m, 55, cw, 1.4f));
		o.add(hrule(m, 57.2f, cw, 0.5f));
		String info = "No. " + is.no + "   ·   Vol. " + is.monday.substring(0, 4) + "   ·   " + Herald.dateLine(is) + "   ·   Printed in " + Herald.TOWN;
		info = trimTo(info, ITAL, 0.68f, cw);
		o.add(text(info, ITAL, (PW - w(info, ITAL, 0.68f)) / 2f, 59.5f, 0.68f, INK));
		o.add(hrule(m, 66, cw, 0.5f));
		o.add(hrule(m, 68, cw, 1.4f));
		mastOps = o.size();
		float y = 73;
		// the lead
		Herald.Article lead = is.lead;
		float hy = y;
		y += headline(o, lead.head, m, y, cw, 1.45f, 2, true) + 2;
		if (!lead.deck.isEmpty()) {
			for (String l : wrap(lead.deck, ITAL, 0.9f, cw).subList(0, Math.min(2, wrap(lead.deck, ITAL, 0.9f, cw).size()))) {
				o.add(text(l, ITAL, (PW - w(l, ITAL, 0.9f)) / 2f, y, 0.9f, INK));
				y += 8.4f;
			}
		}
		y += 2;
		float gap = 8, col = (cw - 2 * gap) / 3f;
		float[] cx = {m, m + col + gap, m + 2 * (col + gap)};
		float blockH = 138;
		String pic = is.picture;
		float top = y;
		if (pic != null) {
			float pw = col * 2 + gap, ph = Math.min(104, pw / Math.max(0.5f, Halftone.aspect(pic)));
			float py = y;
			String cap = is.pictureCap;
			o.add(g -> {
				Identifier tex = Halftone.get(pic);
				if (tex != null) Quad.rect(g, tex, m, py, pw, ph, 0xFFFFFFFF);
				else Quad.fill(g, m, py, m + pw, py, m + pw, py + ph, m, py + ph, 0x22000000);
			});
			o.add(box(m, py, pw, ph));
			List<String> cl = wrap(cap, ITAL, 0.72f, pw);
			float cy = py + ph + 2;
			for (int i = 0; i < Math.min(2, cl.size()); i++) o.add(text(cl.get(i), ITAL, m, cy + i * 7, 0.72f, GREY));
			float below = ph + 3 + Math.min(2, cl.size()) * 7 + 3;
			// the text: the third column from the top, then the two under the picture
			List<Op> tmp = new ArrayList<>();
			flowSplit(tmp, lead, cx, top, col, blockH, below);
			o.addAll(tmp);
			h.add(new Hit(m, hy, cw, top + blockH - hy, lead, null));
		} else {
			blockH = Math.min(blockH, flowHeight(withBy(lead), col, 0.82f, 3) + 6);
			flow(o, withBy(lead), cx, top, col, blockH, 0.82f, INK);
			for (int c = 1; c < 3; c++) o.add(vrule(cx[c] - gap / 2f, top, blockH - 4, 0.4f));
			h.add(new Hit(m, hy, cw, top + blockH - hy, lead, null));
		}
		y = top + blockH + 2;
		o.add(hrule(m, y, cw, 0.8f));
		y += 4;
		// the quarrel (two columns) and the week in numbers
		Herald.Article feud = first(is, "feud");
		float fH = 108;
		if (feud != null) {
			float fy = y;
			float fw = col * 2 + gap;
			float hh = headline(o, feud.head, m, y, fw, 1.05f, 2, false);
			float yy = y + hh + 1;
			if (!feud.deck.isEmpty()) {
				o.add(text(trimTo(feud.deck, ITAL, 0.78f, fw), ITAL, m, yy, 0.78f, INK));
				yy += 8;
			}
			o.add(vrule(m + col + gap / 2f, yy, fH - (yy - fy) - 2, 0.4f));
			flow(o, withBy(feud), new float[] {cx[0], cx[1]}, yy + 1, col, fH - (yy - fy) - 3, 0.8f, INK);
			h.add(new Hit(m, fy, fw, fH, feud, null));
		}
		numbers(o, is, cx[2], y, col, fH);
		o.add(vrule(cx[2] - gap / 2f, y, fH, 0.4f));
		y += fH + 2;
		o.add(hrule(m, y, cw, 0.8f));
		y += 4;
		// more stories across the page while there is room
		int si = 0;
		while (true) {
			Herald.Article more = nth(is, "story", si == 0 ? 0 : 4 + si);
			float rest = PH - 22 - y;
			if (more == null || rest < 34) break;
			float sy = y;
			float hh = headline(o, more.head, m, y, cw, 1.0f, 1, false);
			float yy = y + hh + 1;
			float need = flowHeight(more.body, col, 0.78f, 3) + 2;
			float th = Math.min(rest - hh - 3, need);
			for (int c = 1; c < 3; c++) o.add(vrule(cx[c] - gap / 2f, yy, th, 0.4f));
			flow(o, more.body, cx, yy + 1, col, th, 0.78f, INK);
			h.add(new Hit(m, sy, cw, hh + th + 2, more, null));
			y = yy + th + 4;
			si++;
			if (PH - 22 - y < 34) break;
			o.add(hrule(m + cw * 0.3f, y - 2, cw * 0.4f, 0.5f));
			y += 2;
		}
		// a saying in the last gap
		if (PH - 22 - y > 14 && !is.sayings.isEmpty()) {
			String sa = "\u201C" + is.sayings.get(0) + "\u201D";
			sa = trimTo(sa, ITAL, 0.8f, cw);
			o.add(text(sa, ITAL, (PW - w(sa, ITAL, 0.8f)) / 2f, y + (PH - 22 - y) / 2f - 4, 0.8f, GREY));
		}
		// foot: what is inside
		o.add(hrule(m, PH - 18, cw, 0.8f));
		String inside = "INSIDE: Letters to the Editor · Mysteries & Myths · Weather · Sport · Notices · Small Ads   →";
		inside = trimTo(inside, BOLD, 0.62f, cw);
		float iw = w(inside, BOLD, 0.62f);
		o.add(text(inside, BOLD, (PW - iw) / 2f, PH - 14, 0.62f, INK));
		h.add(new Hit(m, PH - 19, cw, 14, null, () -> turn(1)));
	}

	/** The lead's text: the third column from the top, then under the picture in the first two. */
	private boolean flowSplit(List<Op> o, Herald.Article a, float[] cx, float top, float col, float blockH, float below) {
		float sc = 0.82f, lh = 8.2f * sc;
		List<String> ls = lines(withBy(a), BODY, sc, col);
		int perFull = (int) ((blockH - 2) / lh), perLow = Math.max(0, (int) ((blockH - below - 2) / lh));
		float[][] cols = {{cx[2], top, perFull}, {cx[0], top + below, perLow}, {cx[1], top + below, perLow}};
		int cap = perFull + 2 * perLow;
		int k = 0;
		for (float[] c : cols) {
			for (int i = 0; i < (int) c[2] && k < ls.size(); i++, k++) {
				if (ls.size() > cap && k == cap - 1) {
					o.add(text("(read on - click)", ITAL, c[0], c[1] + i * lh, sc, GREY));
					return false;
				}
				o.add(text(ls.get(k), BODY, c[0], c[1] + i * lh, sc, INK));
			}
		}
		return true;
	}

	private static List<String> withBy(Herald.Article a) {
		List<String> l = new ArrayList<>(a.body);
		return l;
	}

	private void numbers(List<Op> o, Herald.Issue is, float x, float y, float width, float hgt) {
		o.add(caps("THE WEEK IN NUMBERS", x, y, width, 0.66f));
		float yy = y + 11;
		for (Map.Entry<String, String> e : is.numbers.entrySet()) {
			if (yy > y + hgt - 16) break;
			String v = e.getValue();
			float vs = 1.15f;
			o.add(text(v, BOLD, x + (width - w(v, BOLD, vs)) / 2f, yy, vs, INK));
			String l = trimTo(e.getKey(), ITAL, 0.66f, width);
			o.add(text(l, ITAL, x + (width - w(l, ITAL, 0.66f)) / 2f, yy + 10.5f, 0.66f, GREY));
			yy += 19;
		}
	}

	private static Herald.Article first(Herald.Issue is, String section) {
		for (Herald.Article a : is.stories) if (a.section.equals(section)) return a;
		return null;
	}

	private static Herald.Article nth(Herald.Issue is, String section, int n) {
		int k = 0;
		for (Herald.Article a : is.stories) if (a.section.equals(section) && k++ == n) return a;
		return null;
	}

	// ------------------------------------------------------------------ the inside page

	private void inside(Herald.Issue is, List<Op> o, List<Hit> h) {
		float m = 12, cw = PW - 2 * m, gap = 8, col = (cw - 2 * gap) / 3f;
		float[] cx = {m, m + col + gap, m + 2 * (col + gap)};
		String head = "THE AZURE ALCOVE TOWN HERALD";
		o.add(text(head, BOLD, m, 10, 0.7f, INK));
		String r = "No. " + is.no + "  ·  " + Herald.dateLine(is) + "  ·  Page 2";
		o.add(text(r, ITAL, PW - m - w(r, ITAL, 0.7f), 10, 0.7f, INK));
		o.add(hrule(m, 18, cw, 1.2f));
		o.add(hrule(m, 20, cw, 0.4f));
		float top = 25, bottomBand = 118, colBottom = PH - 14 - bottomBand;
		for (int c = 1; c < 3; c++) o.add(vrule(cx[c] - gap / 2f, top, colBottom - top, 0.4f));
		// column 1 and 2: two more stories, then weather and sport
		float[] ys = {top, top};
		for (int c = 0; c < 2; c++) {
			Herald.Article a = nth(is, "story", 1 + c);
			float spaceForColumn = colBottom - ys[c] - 50;
			if (a != null) ys[c] += story(o, h, a, cx[c], ys[c], col, Math.min(spaceForColumn, 165));
		}
		Herald.Article weather = first(is, "weather"), sport = first(is, "sport");
		ys[0] += column(o, h, "WEATHER", weather, cx[0], ys[0] + 2, col, colBottom - ys[0] - 4);
		ys[1] += column(o, h, "SPORT", sport, cx[1], ys[1] + 2, col, colBottom - ys[1] - 4);
		// column 3: myths, letters
		float y3 = top;
		Herald.Article myth = first(is, "myth");
		y3 += column(o, h, "MYSTERIES & MYTHS", myth, cx[2], y3, col, 128);
		o.add(caps("LETTERS TO THE EDITOR", cx[2], y3 + 2, col, 0.6f));
		y3 += 12;
		for (Herald.Article l : is.of("letter")) {
			float hh = letter(o, h, l, cx[2], y3, col, colBottom - y3 - 2);
			y3 += hh + 3;
			if (y3 > colBottom - 20) break;
		}
		// the rest of the stories go where there is the most room; a saying fills what is left
		float[] free = {ys[0], ys[1], y3};
		int next = 3;
		while (true) {
			Herald.Article a = nth(is, "story", next);
			int c = 0;
			for (int k = 1; k < 3; k++) if (free[k] < free[c]) c = k;
			if (a == null || colBottom - free[c] < 64) break;
			free[c] += story(o, h, a, cx[c], free[c] + 3, col, colBottom - free[c] - 6) + 3;
			next++;
		}
		int sayN = 1;
		for (int c = 0; c < 3; c++) {
			if (colBottom - free[c] < 26 || sayN >= is.sayings.size()) continue;
			String sa = "\u201C" + is.sayings.get(sayN++) + "\u201D";
			List<String> sl = wrap(sa, ITAL, 0.78f, col - 8);
			float sy = free[c] + (colBottom - free[c] - sl.size() * 7.4f) / 2f;
			o.add(hrule(cx[c] + col * 0.35f, sy - 5, col * 0.3f, 0.5f));
			for (int i = 0; i < sl.size(); i++)
				o.add(text(sl.get(i), ITAL, cx[c] + (col - w(sl.get(i), ITAL, 0.78f)) / 2f, sy + i * 7.4f, 0.78f, GREY));
		}
		// bottom band: notices and small ads
		float by = colBottom + 3;
		o.add(hrule(m, by, cw, 1.2f));
		o.add(hrule(m, by + 2, cw, 0.4f));
		by += 6;
		o.add(caps("NOTICES", cx[0], by, col, 0.62f));
		float ny = by + 11;
		for (Herald.Article n : is.of("notice")) {
			float hh = headline(o, n.head, cx[0], ny, col, 0.62f, 2, false);
			List<Op> tmp = new ArrayList<>();
			flow(tmp, n.body, new float[] {cx[0]}, ny + hh + 0.5f, col, 30, 0.66f, INK);
			o.addAll(tmp);
			h.add(new Hit(cx[0], ny, col, hh + 32, n, null));
			ny += hh + 35;
			if (ny > PH - 30) break;
		}
		float ax = cx[1], aw = col * 2 + gap;
		o.add(caps("SMALL ADVERTISEMENTS", ax, by, aw, 0.62f));
		List<Herald.Article> ads = is.of("ad");
		float cellW = (aw - 4) / 2f, cellH = (PH - 16 - (by + 11)) / 2f - 3;
		for (int i = 0; i < ads.size() && i < 4; i++) {
			Herald.Article a = ads.get(i);
			float ax0 = ax + (i % 2) * (cellW + 4), ay0 = by + 11 + (i / 2) * (cellH + 4);
			o.add(box(ax0, ay0, cellW, cellH));
			float hh = headline(o, a.head, ax0 + 3, ay0 + 3, cellW - 6, 0.66f, 2, true);
			List<String> dl = wrap(a.deck, ITAL, 0.64f, cellW - 8);
			for (int k = 0; k < dl.size() && ay0 + 4 + hh + k * 6.6f < ay0 + cellH - 6; k++) {
				String l = dl.get(k);
				o.add(text(l, ITAL, ax0 + (cellW - w(l, ITAL, 0.64f)) / 2f, ay0 + 4 + hh + k * 6.6f, 0.64f, INK));
			}
		}
		o.add(hrule(m, PH - 12, cw, 0.6f));
		String back = "←   back to the front page";
		o.add(text(back, ITAL, m, PH - 10, 0.62f, GREY));
		h.add(new Hit(m, PH - 12, 120, 10, null, () -> turn(0)));
	}

	/** A story in one column: headline, line under it, the text. Returns the height used. */
	private float story(List<Op> o, List<Hit> h, Herald.Article a, float x, float y, float col, float maxH) {
		float hh = headline(o, a.head, x, y, col, 0.86f, 3, false);
		float yy = y + hh + 1;
		if (!a.deck.isEmpty()) {
			List<String> dl = wrap(a.deck, ITAL, 0.7f, col);
			for (int i = 0; i < Math.min(2, dl.size()); i++, yy += 6.8f) o.add(text(dl.get(i), ITAL, x, yy, 0.7f, INK));
		}
		float th = Math.min(flowHeight(a.body, col, 0.76f, 1), maxH - (yy - y) - 2);
		flow(o, a.body, new float[] {x}, yy + 1, col, th + 0.5f, 0.76f, INK);
		float used = (yy - y) + th + 5;
		o.add(hrule(x + col * 0.3f, y + used - 2, col * 0.4f, 0.5f));
		h.add(new Hit(x, y, col, used, a, null));
		return used;
	}

	/** A boxed column with a small title (weather, sport, myths). Returns the height used. */
	private float column(List<Op> o, List<Hit> h, String title, Herald.Article a, float x, float y, float col, float maxH) {
		if (a == null || maxH < 30) return 0;
		o.add(caps(title, x, y, col, 0.6f));
		float yy = y + 10;
		float hh = headline(o, a.head, x, yy, col, 0.74f, 3, false);
		yy += hh + 1;
		float th = Math.min(flowHeight(a.body, col, 0.72f, 1), maxH - (yy - y) - 2);
		flow(o, a.body, new float[] {x}, yy, col, th + 0.5f, 0.72f, INK);
		float used = (yy - y) + th + 4;
		h.add(new Hit(x, y, col, used, a, null));
		return used;
	}

	private float letter(List<Op> o, List<Hit> h, Herald.Article a, float x, float y, float col, float maxH) {
		if (maxH < 16) return 0;
		float th = Math.min(flowHeight(a.body, col, 0.7f, 1), maxH);
		List<Op> tmp = new ArrayList<>();
		flow(tmp, a.body, new float[] {x}, y, col, th + 0.5f, 0.7f, 0xFF262626);
		o.addAll(tmp);
		h.add(new Hit(x, y, col, th, a, null));
		return th;
	}

	// ------------------------------------------------------------------ drawing

	@Override
	public void renderBackground(DrawContext g, int mx, int my, float delta) {
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		layoutIfNeeded();
		if (parent != null) parent.render(g, -1, -1, delta);
		long now = Anim.now();
		float t = (now - openAt) / 1000f;
		float close = closeAt < 0 ? 0 : Math.min(1, (now - closeAt) / 260f);
		if (closeAt >= 0 && close >= 1) {
			client.setScreen(parent);
			return;
		}
		g.fill(0, 0, width, height, Quad.alpha(0xAA000000, Math.min(1, t * 3) * (1 - close)));
		Herald.Issue is = issue();
		if (is == null) {
			String n = "No paper yet: the Herald is printed after a week in this world.";
			g.drawText(textRenderer, n, (width - textRenderer.getWidth(n)) / 2, height / 2, 0xFFE8D8B4, false);
			return;
		}
		var m = g.getMatrices();
		float fly = toss ? 0.62f : 0f, unfoldAt = toss ? 0.85f : 0f, unfoldLen = toss ? 0.55f : 0.32f;
		if (toss && t < unfoldAt) {
			drawFolded(g, t, fly);
			return;
		}
		float u = Anim.inOut(Anim.clamp((t - unfoldAt) / unfoldLen));
		if (closeAt >= 0) u = 1 - Anim.inOut(close);
		// the paper grows from the folded size to full and opens its right half
		float k = 0.45f + 0.55f * u;
		float cx = width / 2f, cy = height / 2f + (1 - u) * (toss ? height * 0.18f : 0);
		float turn = 1;
		int shownPage = page;
		if (turnAt >= 0) {
			float tt = Math.min(1, (now - turnAt) / 300f);
			turn = Math.abs(1 - 2 * tt);
			shownPage = tt < 0.5f ? page : turnTo;
			if (tt >= 1) {
				page = turnTo;
				turnAt = -1;
			}
		}
		m.push();
		m.translate(cx, cy, 300);
		m.scale(k * turn, k, 1);
		m.translate(-PW * s / 2f, -PH * s / 2f, 0);
		// shadow
		Quad.fill(g, 6, 8, PW * s + 6, 8, PW * s + 6, PH * s + 8, 6, PH * s + 8, 0x55000000);
		m.scale(s, s, 1);
		drawPaper(g, shownPage, u, mx, my);
		m.pop();
		if (u >= 1 && closeAt < 0) {
			drawChrome(g, mx, my);
			if (reading != null) drawReading(g, mx, my);
		}
	}

	/** One page of paper (paper units, matrix set); u < 1: the right half still folded over. */
	private void drawPaper(DrawContext g, int pg, float u, int mx, int my) {
		Quad.rect(g, Identifier.of("poxjournal", "textures/book/news.png"), 0, 0, PW, PH, 0xFFFFFFFF);
		// fold lines
		Quad.fill(g, PW / 2f - 0.4f, 0, PW / 2f + 0.4f, 0, PW / 2f + 0.4f, PH, PW / 2f - 0.4f, PH, 0x18000000);
		Quad.fill(g, 0, PH / 2f - 0.4f, PW, PH / 2f - 0.4f, PW, PH / 2f + 0.4f, 0, PH / 2f + 0.4f, 0x12000000);
		if (pg < ops.size()) for (Op o : ops.get(pg)) o.draw(g);
		// the hovered story gets a faint frame
		if (u >= 1 && reading == null && pg < hits.size()) {
			double px = (mx - x0) / s, py = (my - y0) / s;
			for (Hit h : hits.get(pg)) {
				if (!h.over(px, py)) continue;
				Quad.fill(g, h.x - 2, h.y - 1, h.x + h.w + 2, h.y - 1, h.x + h.w + 2, h.y + h.h + 1, h.x - 2, h.y + h.h + 1, 0x0A000000);
				break;
			}
		}
		if (u < 1) {
			// the half not yet open: darker as it lies folded
			Quad.fill(g, PW / 2f, 0, PW, 0, PW, PH, PW / 2f, PH, Quad.alpha(0xFF000000, (1 - u) * 0.45f));
		}
	}

	/** The folded paper flying in and landing on the book (t seconds). */
	private void drawFolded(DrawContext g, float t, float fly) {
		var m = g.getMatrices();
		float k = Anim.clamp(t / fly);
		float e = Anim.out(k);
		float fw = PW * s * 0.5f, fh = PH * s * 0.36f;
		float sx = width + fw, sy = -fh * 0.6f, ex = width / 2f, ey = height / 2f + height * 0.18f;
		float px = Anim.lerp(sx, ex, e), py = Anim.lerp(sy, ey, e) - (float) Math.sin(k * Math.PI) * height * 0.12f;
		float rot = Anim.lerp(220, -7, e);
		if (k >= 1 && !landed) {
			landed = true;
			sound(SoundEvents.ITEM_BOOK_PUT, 0.8f);
		}
		float bounce = k >= 1 ? (float) Math.sin(Math.min(1, (t - fly) / 0.18f) * Math.PI) * 3 : 0;
		m.push();
		m.translate(px, py - bounce, 300);
		m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(rot));
		Quad.fill(g, -fw / 2 + 5, -fh / 2 + 7, fw / 2 + 5, -fh / 2 + 7, fw / 2 + 5, fh / 2 + 7, -fw / 2 + 5, fh / 2 + 7, 0x66000000);
		// the folded front shows the top of the front page (masthead, ears, date)
		m.push();
		m.translate(-fw / 2, -fh / 2, 0);
		Quad.rect(g, Identifier.of("poxjournal", "textures/book/news.png"), 0, 0, fw, fh, 0, 0, 0.5f, 0.36f, 0xFFFFFFFF);
		float sc = fw / (PW * 0.5f) * 0.5f;
		m.scale(sc, sc, 1);
		m.translate(0, 4, 0);
		if (!ops.isEmpty()) {
			int n = Math.min(mastOps, ops.get(0).size());
			for (int i = 0; i < n; i++) ops.get(0).get(i).draw(g);
		}
		m.pop();
		Quad.fill(g, -fw / 2, fh / 2 - 1.2f, fw / 2, fh / 2 - 1.2f, fw / 2, fh / 2, -fw / 2, fh / 2, 0x33000000);
		m.pop();
	}

	/** Arrows to older / newer issues and the page; shown round the paper. */
	private void drawChrome(DrawContext g, int mx, int my) {
		Herald.Issue is = issue();
		int col = 0xFFE8D8B4, dim = 0x99E8D8B4;
		float px = x0 + PW * s;
		if (idx > 0) {
			String l = "‹ older";
			boolean hv = overOlder(mx, my);
			g.drawText(textRenderer, l, (int) (x0 - 8 - textRenderer.getWidth(l)), height / 2 - 4, hv ? 0xFFFFFFFF : col, false);
		}
		if (idx < issues.size() - 1) {
			Herald.Issue nx = issues.get(idx + 1);
			String l = nx.early ? "this week so far ›" : "newer ›";
			boolean hv = overNewer(mx, my);
			g.drawText(textRenderer, l, (int) (px + 8), height / 2 - 4, hv ? 0xFFFFFFFF : col, false);
		}
		String pg = (page == 0 ? "front page" : "page 2") + "  ·  click a story to read it  ·  ← → turn  ·  Esc";
		g.drawText(textRenderer, pg, (width - textRenderer.getWidth(pg)) / 2, (int) (y0 + PH * s + 3), dim, false);
	}

	private boolean overOlder(double mx, double my) {
		return idx > 0 && mx < x0 - 2 && mx > x0 - 90 && Math.abs(my - height / 2.0) < 10;
	}

	private boolean overNewer(double mx, double my) {
		float px = x0 + PW * s;
		return idx < issues.size() - 1 && mx > px + 2 && mx < px + 110 && Math.abs(my - height / 2.0) < 10;
	}

	// ------------------------------------------------------------------ reading a story big

	private static final float RW = 250;

	private float readScale() {
		return Math.min((height - 30) / 300f, (width - 40) / RW) * 1.0f;
	}

	private void drawReading(DrawContext g, int mx, int my) {
		Herald.Article a = reading;
		float rs = readScale();
		g.fill(0, 0, width, height, 0x88000000);
		var m = g.getMatrices();
		float rw = RW, inner = rw - 24;
		List<String> head = wrap(a.head, BOLD, 1.15f, inner);
		List<String> deck = a.deck.isEmpty() ? List.of() : wrap(a.deck, ITAL, 0.95f, inner);
		List<String> body = new ArrayList<>();
		for (String p : a.body) {
			body.addAll(wrap("   " + p, BODY, 0.95f, inner));
			body.add("");
		}
		float total = 14 + head.size() * 11.5f + deck.size() * 9 + 6 + body.size() * 9.2f + 16;
		float rh = Math.min(total, (height - 30) / rs);
		readMax = Math.max(0, total - rh);
		readScroll = Math.max(0, Math.min(readMax, readScroll));
		float bx = (width - rw * rs) / 2f, by = (height - rh * rs) / 2f;
		m.push();
		m.translate(bx, by, 400);
		m.scale(rs, rs, 1);
		m.translate(rw / 2f, rh / 2f, 0);
		m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-0.8f));
		m.translate(-rw / 2f, -rh / 2f, 0);
		Quad.fill(g, 4, 5, rw + 4, 5, rw + 4, rh + 5, 4, rh + 5, 0x66000000);
		Quad.rect(g, Identifier.of("poxjournal", "textures/book/news.png"), 0, 0, rw, rh, 0, 0, rw / 320f, rh / 440f, 0xFFFFFFFF);
		g.enableScissor((int) bx, (int) (by + 2 * rs), (int) (bx + rw * rs), (int) (by + (rh - 2) * rs));
		float y = 12 - readScroll;
		for (String l : head) {
			Ink.draw(g, l, BOLD, 12, y, INK, 1.15f);
			y += 11.5f;
		}
		for (String l : deck) {
			Ink.draw(g, l, ITAL, 12, y, INK, 0.95f);
			y += 9;
		}
		y += 2;
		Ink.underline(g, 12, y, inner, RULE);
		y += 4;
		for (String l : body) {
			if (!l.isEmpty()) Ink.draw(g, l, BODY, 12, y, INK, 0.95f);
			y += l.isEmpty() ? 3 : 9.2f;
		}
		if (!a.by.isEmpty()) Ink.draw(g, "- " + a.by, ITAL, rw - 12 - w("- " + a.by, ITAL, 0.85f), y + 2, GREY, 0.85f);
		g.disableScissor();
		m.pop();
		String hint = readMax > 0 ? "scroll to read on  ·  click outside or Esc to put it down" : "click outside or Esc to put it down";
		g.drawText(textRenderer, hint, (width - textRenderer.getWidth(hint)) / 2, (int) (by + rh * rs + 4), 0x99E8D8B4, false);
		readBox = new float[] {bx, by, rw * rs, rh * rs};
	}

	private float[] readBox;

	// ------------------------------------------------------------------ input

	private void turn(int to) {
		if (to == page || turnAt >= 0) return;
		turnTo = to;
		turnAt = Anim.now();
		sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.1f);
	}

	private void issueStep(int d) {
		int n = idx + d;
		if (n < 0 || n >= issues.size()) return;
		idx = n;
		page = 0;
		laidOut = "";
		Herald.markRead(issue());
		sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.9f);
	}

	private boolean ready() {
		float t = (Anim.now() - openAt) / 1000f;
		return closeAt < 0 && t > (toss ? 1.4f : 0.32f);
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (!ready()) {
			// a click skips the animation
			openAt -= 5000;
			return true;
		}
		if (reading != null) {
			if (readBox == null || mx < readBox[0] || my < readBox[1] || mx > readBox[0] + readBox[2] || my > readBox[1] + readBox[3])
				reading = null;
			return true;
		}
		if (overOlder(mx, my)) {
			issueStep(-1);
			return true;
		}
		if (overNewer(mx, my)) {
			issueStep(1);
			return true;
		}
		double px = (mx - x0) / s, py = (my - y0) / s;
		if (px < 0 || py < 0 || px > PW || py > PH) {
			close();
			return true;
		}
		if (page < hits.size()) for (Hit h : hits.get(page)) {
			if (!h.over(px, py)) continue;
			if (h.r != null) h.r.run();
			else if (h.a != null) {
				reading = h.a;
				readScroll = 0;
				sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.5f);
			}
			return true;
		}
		// the lower right corner turns the page
		if (px > PW - 40 && py > PH - 40) turn(1 - page);
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		if (reading != null) {
			readScroll = Math.max(0, Math.min(readMax, readScroll - (float) v * 14));
			return true;
		}
		if (v < 0) turn(1);
		else if (v > 0) turn(0);
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (key == GLFW.GLFW_KEY_ESCAPE) {
			if (reading != null) reading = null;
			else close();
			return true;
		}
		if (reading != null) return true;
		if (key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_PAGE_DOWN) turn(1);
		if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_PAGE_UP) turn(0);
		if (key == GLFW.GLFW_KEY_COMMA) issueStep(-1);
		if (key == GLFW.GLFW_KEY_PERIOD) issueStep(1);
		return true;
	}

	@Override
	public void close() {
		if (closeAt >= 0) return;
		if (!ready()) {
			client.setScreen(parent);
			return;
		}
		closeAt = Anim.now();
		sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.7f);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	private void sound(SoundEvent e, float pitch) {
		if (!Config.get().bookSounds) return;
		MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(e, pitch, 0.6f));
	}

	// ------------------------------------------------------------------ test bench

	/** Bench: open the n-th story of the page for reading (by its headline start), true when found. */
	public boolean benchRead(String headStart) {
		for (List<Hit> l : hits) for (Hit h : l) if (h.a != null && h.a.head.startsWith(headStart)) {
			reading = h.a;
			return true;
		}
		return false;
	}

	public void benchPage(int p) {
		layoutIfNeeded();
		page = p;
		reading = null;
	}

	public void benchSkip() {
		openAt -= 10000;
	}

	/** Bench: the animation stands at this moment (ms after opening; with Anim's clock stopped). */
	public void benchAt(long ms) {
		openAt = Anim.now() - ms;
		landed = ms > 620;
	}

	public void benchIssue(int step) {
		issueStep(step);
	}

	public boolean benchEarly() {
		Herald.Issue i = issue();
		return i != null && i.early;
	}

	public int benchStories() {
		layoutIfNeeded();
		int n = 0;
		for (List<Hit> l : hits) for (Hit h : l) if (h.a != null) n++;
		return n;
	}

	public String benchFirstHead() {
		Herald.Issue is = issue();
		return is == null ? "" : is.lead.head;
	}

	static String upper(String s) {
		return s.toUpperCase(Locale.ROOT);
	}
}
