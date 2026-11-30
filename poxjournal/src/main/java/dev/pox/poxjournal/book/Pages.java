package dev.pox.poxjournal.book;

import dev.pox.poxjournal.Config;
import dev.pox.poxjournal.Entry;
import dev.pox.poxjournal.Kind;
import dev.pox.poxjournal.Names;
import dev.pox.poxjournal.Store;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Style;
import net.minecraft.util.Identifier;
import dev.pox.poxjournal.core.PoxWaypoints;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * What is written in the book, laid out in page units (a page is {@link #W} x {@link #H}; the screen scales it).
 * Owner's draft B: one day starts a double page, entries run down the left page and on to the right one, a day too
 * long for two pages goes on over the leaf ("continued"). In front a title page, behind the days the settings.
 */
public final class Pages {
	public final int W, H;
	final int top, bottom, outer, gutter;

	public Pages(Theme th) {
		this.theme = th;
		if (th == Theme.PIXEL) {
			W = 160;
			H = 226;
			top = 14;
			bottom = 20;
			outer = 14;
			gutter = 12;
		} else {
			W = 200;
			H = 283;
			top = 20;
			bottom = 24;
			outer = 20;
			gutter = 16;
		}
	}

	final Theme theme;

	/** Something drawn on a page (page units, the matrix is already set). */
	public interface Op {
		void draw(DrawContext g, Theme th, boolean hover);
	}

	/** Clickable area on a page. */
	public record Hit(float x, float y, float w, float h, Runnable action, String tip) {
		boolean over(double px, double py) {
			return px >= x && py >= y && px < x + w && py < y + h;
		}
	}

	public static final class Page {
		public final List<Op> ops = new ArrayList<>();
		public final List<Hit> hits = new ArrayList<>();
		/** Ops that change look under the mouse, with their hit (index into hits). */
		final List<int[]> hoverOps = new ArrayList<>();
		public String number = "";
	}

	public static final class Spread {
		public Page left = new Page(), right = new Page();
		/** "Thursday" etc. for the corner labels; key to find the same place again after a change. */
		public String label = "", key = "";
		public LocalDate day;
		public boolean settings;
	}

	/** What the pages may do (the book screen). */
	public interface Actions {
		void toggle(Entry e);
		boolean expanded(Entry e);
		void editNote(Entry e);
		void addTag(Entry e);
		void removeTag(Entry e, String tag);
		void copy(Entry e);
		void waypoint(Entry e);
		void openPicture(Entry e);
		void finish(Entry e);
		void pin(Entry e);
		void rewrite(Entry e);
		void tearOut(Entry e);
		void newNote();
		void newProject();
		void editRare();
		void openFolder();
		void moveHud();
		void jump(Entry e);
		void relayout();
		Identifier photo(Entry e);
		String owner();
	}

	// ------------------------------------------------------------------ building

	private List<Spread> spreads;
	private Spread cur;
	private boolean onRight;
	private float y;
	private int pageNo;

	int innerW() {
		return W - outer - gutter;
	}

	float leftX() {
		return outer;
	}

	float rightX() {
		return gutter;
	}

	private Page page() {
		return onRight ? cur.right : cur.left;
	}

	private float px() {
		return onRight ? rightX() : leftX();
	}

	private void newSpread(String label, String key, LocalDate day) {
		cur = new Spread();
		cur.label = label;
		cur.key = key;
		cur.day = day;
		cur.left.number = roman(++pageNo);
		cur.right.number = roman(++pageNo);
		spreads.add(cur);
		onRight = false;
		y = top;
	}

	private static String roman(int n) {
		return String.valueOf(n);
	}

	/** Room for h more units on this page? Else the next page (and the next spread when needed). */
	private boolean room(float h, String contLabel, LocalDate day, String key) {
		if (y + h <= H - bottom) return true;
		if (!onRight) {
			onRight = true;
			y = top;
			return true;
		}
		newSpread(cur.label, key, day);
		if (contLabel != null) {
			String c = contLabel;
			Style it = theme.italic();
			float yy = y, cx = px();
			String ct = Ink.trim(c, it, innerW());
			page().ops.add((g, th, hv) -> Ink.draw(g, ct, it, cx, yy, th.faded()));
			y += 14;
		}
		return false;
	}

	public List<Spread> build(Actions a, String query, Set<Kind> kinds, boolean pinnedOnly) {
		spreads = new ArrayList<>();
		pageNo = 0;
		titleSpread(a);
		if (query != null && !query.isBlank()) search(a, query.trim(), kinds, pinnedOnly);
		else days(a, kinds, pinnedOnly);
		settings(a);
		return spreads;
	}

	// ------------------------------------------------------------------ title page

	private void titleSpread(Actions a) {
		newSpread("Title", "title", null);
		Store.Data d = Store.data();
		String world = d == null ? "" : d.name;
		LocalDate first = null;
		if (d != null) for (LocalDate x : Store.days()) first = x;
		String since = first == null ? "" : "begun the " + ordinal(first.getDayOfMonth()) + " of " + month(first) + " " + first.getYear();
		String owner = a.owner();
		Style title = theme.title(), it = theme.italic(), hand = theme.hand();
		float ts = theme.titleScale();
		// left: ex libris
		cur.left.ops.add((g, th, hv) -> {
			float cx = W / 2f + 4;
			String l1 = "This journal belongs to";
			Ink.draw(g, l1, it, cx - Ink.width(l1, it) / 2f, H * 0.38f, th.faded());
			float hw = Ink.width(owner, hand) * 1.4f;
			Ink.draw(g, owner, hand, cx - hw / 2f, H * 0.38f + 14, th.blueInk(), 1.4f);
			Ink.underline(g, cx - 50, H * 0.38f + 32, 100, th.faded());
		});
		cur.right.ops.add((g, th, hv) -> {
			float cx = W / 2f - 4;
			String t = "Journal";
			float w = Ink.width(t, title) * ts * 1.3f;
			Ink.draw(g, t, title, cx - w / 2f, H * 0.28f, th.ink(), ts * 1.3f);
			String o = "~ of ~";
			Ink.draw(g, o, it, cx - Ink.width(o, it) / 2f, H * 0.28f + 30 * Math.max(1, ts * 0.7f), th.faded());
			String wn = Ink.trim(world.isEmpty() ? "this world" : world, title, (int) ((W - 40) / ts));
			float ww = Ink.width(wn, title) * ts;
			Ink.draw(g, wn, title, cx - ww / 2f, H * 0.28f + 44 * Math.max(1, ts * 0.7f), th.ink(), ts);
			Ink.draw(g, since, it, cx - Ink.width(since, it) / 2f, H * 0.62f, th.faded());
			String n = d == null ? "" : d.entries.size() + (d.entries.size() == 1 ? " entry" : " entries");
			Ink.draw(g, n, it, cx - Ink.width(n, it) / 2f, H * 0.62f + 12, th.faded());
		});
	}

	static String ordinal(int n) {
		String s = (n % 100 >= 11 && n % 100 <= 13) ? "th" : switch (n % 10) {
			case 1 -> "st";
			case 2 -> "nd";
			case 3 -> "rd";
			default -> "th";
		};
		return n + s;
	}

	static String month(LocalDate d) {
		return d.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
	}

	static String weekday(LocalDate d) {
		return d.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
	}

	static String played(int s) {
		if (s <= 0) return "";
		int m = s / 60;
		if (m < 1) return "played a moment";
		int h = m / 60;
		m %= 60;
		return "played " + (h > 0 ? h + (h == 1 ? " hour " : " hours ") : "") + (m > 0 || h == 0 ? m + (m == 1 ? " minute" : " minutes") : "").trim();
	}

	// ------------------------------------------------------------------ days

	private static boolean shown(Entry e, Set<Kind> kinds, boolean pinnedOnly) {
		return kinds.contains(e.kind()) && (!pinnedOnly || e.pinned);
	}

	private void days(Actions a, Set<Kind> kinds, boolean pinnedOnly) {
		List<LocalDate> all = Store.days();
		java.util.Collections.reverse(all); // oldest first, like a real diary
		LocalDate today = LocalDate.now();
		if (all.isEmpty() || !all.get(all.size() - 1).equals(today)) all.add(today);
		for (LocalDate day : all) {
			List<Entry> es = new ArrayList<>();
			for (Entry e : Store.of(day)) if (shown(e, kinds, pinnedOnly)) es.add(e);
			// a diary reads from morning to evening; pinned ones stay on top
			es.sort((x, z) -> x.pinned != z.pinned ? (x.pinned ? -1 : 1) : Long.compare(x.time, z.time));
			String wd = weekday(day);
			newSpread(wd, "day:" + day, day);
			dayHead(day);
			if (es.isEmpty()) {
				String s = Store.of(day).isEmpty() ? "Nothing written down." : "Nothing of the chosen kinds.";
				Style it = theme.italic();
				float yy = y + 2, cx = px();
				page().ops.add((g, th, hv) -> Ink.draw(g, s, it, cx, yy, th.faded()));
				y += 14;
			}
			String cont = wd + ", " + ordinal(day.getDayOfMonth()) + " " + month(day) + " (continued)";
			for (Entry e : es) entry(a, e, cont, day);
			if (day.equals(today)) writeLine(a, cont, day);
		}
	}

	private void dayHead(LocalDate day) {
		Style title = theme.title(), it = theme.italic();
		float ts = theme.titleScale();
		String wd = weekday(day);
		String sub = "the " + ordinal(day.getDayOfMonth()) + " of " + month(day);
		String pl = played(Store.played(day));
		float x = px(), yy = y;
		float w = innerW();
		boolean pix = theme == Theme.PIXEL;
		page().ops.add((g, th, hv) -> {
			Ink.draw(g, wd, title, x, yy, th.ink(), ts);
			Ink.draw(g, sub + (pl.isEmpty() ? "" : " · " + pl), it, x, yy + (pix ? 19 : 17), th.faded());
			Ink.underline(g, x, yy + (pix ? 31 : 29), w, Quad.alpha(th.faded(), 0.7f));
		});
		y += pix ? 36 : 34;
	}

	private static final Identifier NONE = null;

	public static String symbolName(Kind k) {
		return symbol(k);
	}

	static String symbol(Kind k) {
		return switch (k) {
			case DEATH -> "death";
			case FIND -> "find";
			case PLACE -> "place";
			case POKEMON -> "pokemon";
			case BUILD -> "build";
			case PICTURE -> "picture";
			case ADVANCEMENT -> "advancement";
			case NOTE -> "note";
		};
	}

	/** Ink colours of the kinds (darker than the screen colours, like old ink). */
	public static int ink(Kind k) {
		return switch (k) {
			case DEATH -> 0xFF7A1F1A;
			case FIND -> 0xFF1F4E5F;
			case PLACE -> 0xFF2F5130;
			case POKEMON -> 0xFF9A7414;
			case BUILD -> 0xFF5B2F5E;
			case PICTURE -> 0xFF2E3A6B;
			case ADVANCEMENT -> 0xFF4F6B1D;
			case NOTE -> 0xFF5A4630;
		};
	}

	static final String[] SYMBOLS = {"death", "find", "place", "pokemon", "build", "picture", "advancement", "note", "check", "box", "pin", "arrow_l", "arrow_r"};

	/** Draws one ink symbol from the symbol strip. */
	public static void symbol(DrawContext g, Theme th, String name, float x, float y, float size, int color) {
		int i = 0;
		for (int k = 0; k < SYMBOLS.length; k++) if (SYMBOLS[k].equals(name)) i = k;
		float n = SYMBOLS.length;
		Quad.rect(g, th.tex("ink"), x, y, size, size, i / n, 0, (i + 1) / n, 1, color);
	}

	private void entry(Actions a, Entry e, String cont, LocalDate day) {
		boolean open = a.expanded(e);
		boolean pix = theme == Theme.PIXEL;
		Style body = theme.body(), it = theme.italic(), small = theme.small(), hand = theme.hand();
		int tx = pix ? 42 : 36, tw = innerW() - tx;
		boolean note = e.kind() == Kind.NOTE && e.manual;
		Style ts = note ? hand : body;
		List<String> title = Ink.wrap(e.title, ts, tw - (e.pinned ? 9 : 0));
		int lh = pix ? 10 : note ? 11 : 10;
		float h = title.size() * lh;
		// pictures are glued in
		boolean pic = e.kind() == Kind.PICTURE && e.file != null;
		// the picture keeps its own shape: as high as a 16:9 one at most, wider screens give wider, lower pictures
		float maxW = tw - 6, base = Math.min(maxW, pix ? 100 : 120), asp = pic ? Photos.aspect(e.file) : 16 / 9f;
		float photoH = Math.min(base * 9 / 16f, maxW / asp), photoW = photoH * asp;
		if (pic) h += photoH + 16;
		// opened: everything else about it
		List<Runnable> extra = new ArrayList<>();
		List<String> detailL = new ArrayList<>(), noteL = new ArrayList<>();
		List<String[]> acts = new ArrayList<>();
		if (open) {
			String det = e.detail.isEmpty() ? e.kind().single : e.kind().single + " · " + e.detail;
			detailL = Ink.wrap(det, it, tw);
			h += detailL.size() * 10 + 2;
			if (e.hasPos()) h += 10;
			noteL = Ink.wrap(e.note.isEmpty() ? "add a note…" : e.note, hand, tw);
			h += noteL.size() * 11 + 2;
			h += 11; // tags
			acts.add(new String[] {"rewrite", "rw"});
			acts.add(new String[] {e.pinned ? "unpin" : "pin", "pin"});
			if (e.hasPos()) acts.add(new String[] {"copy place", "copy"});
			if (e.hasPos() && PoxWaypoints.available()) acts.add(new String[] {"mark on map", "map"});
			if (pic) acts.add(new String[] {"open picture", "pic"});
			if (e.open) acts.add(new String[] {"finish the build", "fin"});
			acts.add(new String[] {"tear out", "tear"});
			h += actionLines(acts, small, tw) * 10 + 4;
		}
		h += 4;
		room(h, cont, day, "day:" + day);
		Page p = page();
		float x = px(), yy = y;
		float bh = h;
		y += h;
		// background of an opened entry, time, symbol, title
		String time = e.local().format(DateTimeFormatter.ofPattern("HH:mm"));
		int col = ink(e.kind());
		final List<String> fDetail = detailL, fNote = noteL;
		int rowHit = p.hits.size();
		p.hits.add(new Hit(x - 4, yy - 2, innerW() + 8, title.size() * lh + 2, () -> a.toggle(e), open ? "Close" : "Open"));
		p.ops.add((g, th, hv) -> {
			if (open) {
				var m = g.getMatrices();
				g.fill((int) (x - 4), (int) (yy - 3), (int) (x + innerW() + 4), (int) (yy + bh - 3), Quad.alpha(th.redInk(), 0.09f));
			}
			Ink.draw(g, time, small, x, yy + (pix ? 0 : 1), th.faded());
			symbol(g, th, symbol(e.kind()), x + tx - (pix ? 10 : 11), yy, pix ? 8 : 8, col);
			int c = note ? th.blueInk() : th.ink();
			float ly = yy;
			for (String l : title) {
				Ink.draw(g, l, ts, x + tx, ly - (note ? 1 : 0), c);
				ly += lh;
			}
			if (e.pinned) symbol(g, th, "pin", x + innerW() - 7, yy, 7, th.redInk());
		});
		p.hoverOps.add(new int[] {rowHit});
		float cy = yy + title.size() * lh;
		if (pic) {
			float pxx = x + tx + 4, pyy = cy + 4, pw = photoW, ph = photoH;
			String cap = e.local().format(DateTimeFormatter.ofPattern("HH:mm")) + (e.title.startsWith("Picture") ? ", from the phone" : "");
			p.ops.add((g, th, hv) -> photo(g, th, a.photo(e), pxx, pyy, pw, ph, cap));
			p.hits.add(new Hit(pxx, pyy, pw, ph + 10, () -> a.openPicture(e), "Open the picture"));
			cy += photoH + 16;
		}
		if (!open) return;
		float dx = x + tx;
		float c0 = cy + 2;
		p.ops.add((g, th, hv) -> {
			float ly = c0;
			for (String l : fDetail) {
				Ink.draw(g, l, it, dx, ly, th.faded());
				ly += 10;
			}
		});
		cy += fDetail.size() * 10 + 2;
		if (e.hasPos()) {
			String place = Names.dimension(e.dim) + " · " + e.x + " / " + e.y + " / " + e.z;
			float c1 = cy;
			p.ops.add((g, th, hv) -> Ink.draw(g, Ink.trim(place, small, tw), small, dx, c1, th.faded()));
			cy += 10;
		}
		float c2 = cy;
		boolean emptyNote = e.note.isEmpty();
		int noteHit = p.hits.size();
		p.hits.add(new Hit(dx, c2, tw, fNote.size() * 11, () -> a.editNote(e), "Write your note"));
		p.ops.add((g, th, hv) -> {
			float ly = c2;
			for (String l : fNote) {
				Ink.draw(g, l, hand, dx, ly, emptyNote ? th.faded() : th.blueInk());
				ly += 11;
			}
		});
		cy += fNote.size() * 11 + 2;
		// tags: "#tag ×" each takes the tag off; "+ tag" adds one
		float tagX = dx, c3 = cy;
		for (String t : e.tags) {
			String s = "#" + t + " ×";
			int w = Ink.width(s, small);
			if (tagX + w > dx + tw - 30) break;
			float fx = tagX;
			p.hits.add(new Hit(fx, c3 - 1, w, 10, () -> a.removeTag(e, t), "Take the tag off"));
			p.ops.add((g, th, hv) -> Ink.draw(g, s, small, fx, c3, th.ink()));
			tagX += w + 6;
		}
		String add = "+ tag";
		float ax = tagX;
		p.hits.add(new Hit(ax, c3 - 1, Ink.width(add, small), 10, () -> a.addTag(e), "Add a tag (search with #tag)"));
		p.ops.add((g, th, hv) -> Ink.draw(g, add, small, ax, c3, th.faded()));
		cy += 11;
		// actions as underlined words
		float lx = dx, ly = cy + 2;
		int space = Ink.width(" · ", small);
		for (String[] act : acts) {
			int w = Ink.width(act[0], small);
			if (lx + w > dx + tw) {
				lx = dx;
				ly += 10;
			}
			float fx = lx, fy = ly;
			boolean red = act[1].equals("tear");
			Runnable r = switch (act[1]) {
				case "rw" -> () -> a.rewrite(e);
				case "pin" -> () -> a.pin(e);
				case "copy" -> () -> a.copy(e);
				case "map" -> () -> a.waypoint(e);
				case "pic" -> () -> a.openPicture(e);
				case "fin" -> () -> a.finish(e);
				default -> () -> a.tearOut(e);
			};
			int hi = p.hits.size();
			p.hits.add(new Hit(fx, fy - 1, w, 10, r, null));
			String label = act[0];
			p.ops.add((g, th, hv) -> {
				int c = red ? th.redInk() : th.ink();
				Ink.draw(g, label, small, fx, fy, c);
				Ink.underline(g, fx, fy + 8.5f, w, Quad.alpha(c, hv ? 0.9f : 0.35f));
			});
			p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
			lx += w + space;
		}
	}

	private int actionLines(List<String[]> acts, Style small, int tw) {
		int lines = 1;
		float lx = 0;
		int space = Ink.width(" · ", small);
		for (String[] act : acts) {
			int w = Ink.width(act[0], small);
			if (lx + w > tw) {
				lines++;
				lx = 0;
			}
			lx += w + space;
		}
		return lines;
	}

	/** A glued-in photo: white border, dark corners, caption in hand writing. */
	static void photo(DrawContext g, Theme th, Identifier img, float x, float y, float w, float h, String cap) {
		var m = g.getMatrices();
		m.push();
		m.translate(x + w / 2, y + h / 2, 0);
		m.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees(-1.2f));
		m.translate(-w / 2, -h / 2, 0);
		Quad.rect(g, th.tex("slip"), -3, -3, w + 6, h + 13, 0.05f, 0.1f, 0.95f, 0.9f, 0xFFF8F0DC);
		if (img != null) Quad.rect(g, img, 0, 0, w, h, 0xFFE8D8C0);
		else g.fill(0, 0, (int) w, (int) h, 0xFF6B4A2E);
		int dark = th.ink();
		for (int k = 0; k < 4; k++) {
			float cx = (k & 1) == 0 ? -3 : w + 3, cy = k < 2 ? -3 : h + 3;
			float sx = (k & 1) == 0 ? 1 : -1, sy = k < 2 ? 1 : -1;
			Quad.fill(g, cx, cy, cx + sx * 9, cy, cx + sx * 9, cy, cx, cy + sy * 9, Quad.alpha(dark, 0.9f));
		}
		Ink.draw(g, cap, th.hand(), w / 2 - Ink.width(cap, th.hand()) / 2f, h + 1, th.ink());
		m.pop();
	}

	private void writeLine(Actions a, String cont, LocalDate day) {
		Style hand = theme.hand(), small = theme.small();
		room(30, cont, day, "day:" + day);
		Page p = page();
		float x = px(), yy = y + 6;
		String s = "write a line for today…";
		String b = "start a build project here";
		int w = innerW();
		p.hits.add(new Hit(x, yy - 2, w, 13, a::newNote, "A note where you stand  [N]"));
		p.hits.add(new Hit(x, yy + 14, Ink.width(b, small), 10, a::newProject, "Blocks you place near it count into it"));
		int h1 = p.hits.size() - 2;
		p.ops.add((g, th, hv) -> {
			Ink.underline(g, x, yy + 11, w, Quad.alpha(th.faded(), 0.6f));
			Ink.draw(g, s, hand, x + 2, yy, th.faded());
			Ink.draw(g, b, small, x, yy + 15, th.faded());
			Ink.underline(g, x, yy + 23.5f, Ink.width(b, small), Quad.alpha(th.faded(), 0.4f));
		});
		y += 30;
	}

	// ------------------------------------------------------------------ search

	private void search(Actions a, String q, Set<Kind> kinds, boolean pinnedOnly) {
		List<Entry> hits = new ArrayList<>();
		if (Store.loaded()) for (Entry e : Store.data().entries) if (shown(e, kinds, pinnedOnly) && e.matches(q)) hits.add(e);
		hits.sort((x, z) -> Long.compare(z.time, x.time));
		newSpread("Found", "search", null);
		Style title = theme.title(), it = theme.italic(), body = theme.body(), small = theme.small();
		float ts = theme.titleScale();
		float x0 = px(), y0 = y;
		String head = "Found";
		String sub = hits.size() + (hits.size() == 1 ? " entry" : " entries") + " for “" + q + "”";
		page().ops.add((g, th, hv) -> {
			Ink.draw(g, head, title, x0, y0, th.ink(), ts);
			Ink.draw(g, Ink.trim(sub, it, innerW()), it, x0, y0 + (theme == Theme.PIXEL ? 19 : 17), th.faded());
		});
		y += 34;
		for (Entry e : hits) {
			String date = e.local().format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH));
			List<String> lines = Ink.wrap(e.title, body, innerW() - 44);
			float h = lines.size() * 10 + 4;
			room(h, "Found (continued)", null, "search");
			Page p = page();
			float x = px(), yy = y;
			y += h;
			int col = ink(e.kind());
			p.hits.add(new Hit(x - 2, yy - 1, innerW() + 4, h - 2, () -> a.jump(e), "Turn to this day"));
			p.ops.add((g, th, hv) -> {
				Ink.draw(g, date, small, x, yy + 1, th.faded());
				symbol(g, th, symbol(e.kind()), x + 32, yy, 8, col);
				float ly = yy;
				for (String l : lines) {
					Ink.draw(g, l, body, x + 44, ly, th.ink());
					ly += 10;
				}
			});
		}
		if (hits.isEmpty()) {
			float yy = y, cx = px();
			page().ops.add((g, th, hv) -> Ink.draw(g, "Nothing found. Try fewer letters, or #tag.", it, cx, yy, th.faded()));
			y += 14;
		}
	}

	// ------------------------------------------------------------------ settings

	private void settings(Actions a) {
		Config c = Config.get();
		newSpread("Settings", "settings", null);
		cur.settings = true;
		Style title = theme.title(), it = theme.italic();
		float ts = theme.titleScale();
		float x0 = px(), y0 = y;
		page().ops.add((g, th, hv) -> {
			Ink.draw(g, "Settings", title, x0, y0, th.ink(), ts);
			Ink.draw(g, "everything here is kept at once", it, x0, y0 + (theme == Theme.PIXEL ? 19 : 17), th.faded());
		});
		y += 32;
		head("What the journal writes down");
		toggle(a, "Deaths, with place and cause", () -> c.deaths, v -> c.deaths = v);
		toggle(a, "New biomes", () -> c.biomes, v -> c.biomes = v);
		toggle(a, "New dimensions", () -> c.dimensions, v -> c.dimensions = v);
		toggle(a, "Every new item", () -> c.everyNewItem, v -> c.everyNewItem = v);
		toggle(a, "Rare items", () -> c.rareItems, v -> c.rareItems = v);
		link(a, "    edit the list of rare items", a::editRare);
		toggle(a, "Advancements", () -> c.advancements, v -> c.advancements = v);
		toggle(a, "Pokémon new in the party", () -> c.pokemon, v -> c.pokemon = v);
		toggle(a, "Builds", () -> c.builds, v -> c.builds = v);
		stepper(a, "    from", () -> c.buildBlocks + " blocks", d -> c.buildBlocks = Math.max(50, Math.min(1000, c.buildBlocks + d * 50)));
		toggle(a, "Pictures (F2 and the phone)", () -> c.pictures, v -> c.pictures = v);
		toggle(a, "Waypoints you make", () -> c.waypoints, v -> c.waypoints = v);
		toggle(a, "Play time per day", () -> c.playtime, v -> c.playtime = v);
		head("The book");
		choice(a, "Look", Theme.values(), () -> Theme.of(c.theme), v -> c.theme = v.name());
		toggle(a, "Open with the animation", () -> c.animOpen, v -> c.animOpen = v);
		toggle(a, "Turn pages with the animation", () -> c.animPages, v -> c.animPages = v);
		toggle(a, "Your hand turns the pages", () -> c.hand, v -> c.hand = v);
		stepper(a, "Speed of the animations", () -> String.format(Locale.ROOT, "%.2fx", c.animSpeed),
			d -> c.animSpeed = Math.round(Math.max(0.5f, Math.min(2f, c.animSpeed + d * 0.25f)) * 100) / 100f);
		toggle(a, "Start open (no closed book)", () -> c.startOpen, v -> c.startOpen = v);
		toggle(a, "Sounds of leather and paper", () -> c.bookSounds, v -> c.bookSounds = v);
		head("The note on the screen");
		toggle(a, "Show \"new entry\"", () -> c.hint, v -> c.hint = v);
		toggle(a, "Bigger, with the time", () -> c.hintBig, v -> c.hintBig = v);
		toggle(a, "Fade in and out", () -> c.hintFade, v -> c.hintFade = v);
		toggle(a, "A quiet page sound", () -> c.hintSound, v -> c.hintSound = v);
		toggle(a, "Also for every new item", () -> c.hintItems, v -> c.hintItems = v);
		stepper(a, "Shown for", () -> c.hintSeconds + " seconds", d -> c.hintSeconds = Math.max(2, Math.min(15, c.hintSeconds + d)));
		if (dev.pox.poxjournal.core.PoxHud.editorAvailable()) link(a, "place it on the screen (Move HUD)", a::moveHud);
		head("Entries");
		toggle(a, "Ask before tearing a page out", () -> c.confirmDelete, v -> c.confirmDelete = v);
		link(a, "open the folder with all journals", a::openFolder);
		room(18, null, null, "settings");
		float yy = y + 6, cx = px();
		String keep = "Entries are kept until you tear them out.";
		page().ops.add((g, th, hv) -> Ink.draw(g, Ink.trim(keep, it, innerW()), it, cx, yy, th.faded()));
		y += 16;
	}

	private void head(String s) {
		Style it = theme.italic();
		room(22, null, null, "settings");
		float x = px(), yy = y + 6;
		int w = innerW();
		page().ops.add((g, th, hv) -> {
			Ink.draw(g, Ink.trim(s, it, w), it, x, yy, th.redInk());
			Ink.underline(g, x, yy + 10, w, Quad.alpha(th.redInk(), 0.35f));
		});
		y += 20;
	}

	private void toggle(Actions a, String label, BooleanSupplier get, Consumer<Boolean> set) {
		Style body = theme.body();
		room(11, null, null, "settings");
		Page p = page();
		float x = px(), yy = y;
		int hi = p.hits.size();
		p.hits.add(new Hit(x - 2, yy - 1, innerW() + 4, 11, () -> {
			set.accept(!get.getAsBoolean());
			Config.get().save();
			a.relayout();
		}, null));
		p.ops.add((g, th, hv) -> {
			symbol(g, th, "box", x, yy, 8, th.ink());
			if (get.getAsBoolean()) symbol(g, th, "check", x, yy - 1, 9, th.blueInk());
			Ink.draw(g, Ink.trim(label, body, innerW() - 12), body, x + 12, yy, hv ? th.redInk() : th.ink());
		});
		p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
		y += 11;
	}

	private void link(Actions a, String label, Runnable r) {
		Style it = theme.italic();
		room(11, null, null, "settings");
		Page p = page();
		float x = px(), yy = y;
		int w = Ink.width(label.trim(), it);
		float lx = x + Ink.width(label, it) - w;
		int hi = p.hits.size();
		p.hits.add(new Hit(lx, yy - 1, w, 11, r, null));
		p.ops.add((g, th, hv) -> {
			Ink.draw(g, label.trim(), it, lx, yy, th.ink());
			Ink.underline(g, lx, yy + 9, w, Quad.alpha(th.ink(), hv ? 0.9f : 0.35f));
		});
		p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
		y += 11;
	}

	private void stepper(Actions a, String label, java.util.function.Supplier<String> value, java.util.function.IntConsumer step) {
		Style body = theme.body();
		room(11, null, null, "settings");
		Page p = page();
		float x = px(), yy = y;
		float vx = x + innerW() - (theme == Theme.PIXEL ? 76 : 70);
		p.hits.add(new Hit(vx - 2, yy - 1, 12, 11, () -> {
			step.accept(-1);
			Config.get().save();
			a.relayout();
		}, "Less"));
		p.hits.add(new Hit(vx + 60, yy - 1, 12, 11, () -> {
			step.accept(1);
			Config.get().save();
			a.relayout();
		}, "More"));
		p.ops.add((g, th, hv) -> {
			float lx0 = x + (label.startsWith(" ") ? 12 : 0);
			Ink.draw(g, Ink.trim(label.trim(), body, (int) (vx - lx0 - 4)), body, lx0, yy, th.ink());
			symbol(g, th, "arrow_l", vx, yy, 8, th.ink());
			String v = value.get();
			Ink.draw(g, v, theme.italic(), vx + 35 - Ink.width(v, theme.italic()) / 2f, yy, th.blueInk());
			symbol(g, th, "arrow_r", vx + 62, yy, 8, th.ink());
		});
		y += 11;
	}

	private void choice(Actions a, String label, Theme[] options, java.util.function.Supplier<Theme> get, Consumer<Theme> set) {
		Style body = theme.body(), it = theme.italic();
		room(11 + options.length * 11, null, null, "settings");
		Page p = page();
		float x = px(), yy = y;
		p.ops.add((g, th, hv) -> Ink.draw(g, label, body, x, yy, th.ink()));
		y += 11;
		for (Theme o : options) {
			float oy = y;
			int hi = p.hits.size();
			p.hits.add(new Hit(x + 8, oy - 1, innerW() - 8, 11, () -> {
				set.accept(o);
				Config.get().save();
				a.relayout();
			}, null));
			p.ops.add((g, th, hv) -> {
				boolean on = get.get() == o;
				g.fill((int) (x + 12), (int) (oy + 2), (int) (x + 17), (int) (oy + 7), Quad.alpha(th.ink(), on ? 1f : 0.25f));
				Ink.draw(g, o.label, on ? body : it, x + 22, oy, on ? th.ink() : hv ? th.redInk() : th.faded());
			});
			p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
			y += 11;
		}
	}

	// ------------------------------------------------------------------ drawing a page

	/** Draws a page's writing (paper is drawn by the caller) with the matrix set to page units. */
	public static void draw(DrawContext g, Theme th, Page p, int hoverHit) {
		for (int i = 0; i < p.ops.size(); i++) {
			boolean hv = false;
			for (int[] ho : p.hoverOps) if (ho.length > 1 && ho[1] == i && ho[0] == hoverHit) hv = true;
			p.ops.get(i).draw(g, th, hv);
		}
	}
}
