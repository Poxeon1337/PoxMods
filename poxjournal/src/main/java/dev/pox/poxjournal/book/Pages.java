package dev.pox.poxjournal.book;

import dev.pox.poxjournal.Atlas;
import dev.pox.poxjournal.Config;
import dev.pox.poxjournal.Dex;
import dev.pox.poxjournal.Expeditions;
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
import java.util.Map;
import java.util.LinkedHashMap;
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
		this(th, 0);
	}

	/** writing: 0 normal, 1 bigger, 2 biggest (the page has fewer units, so the same book shows them bigger). */
	public Pages(Theme th, int writing) {
		this.theme = th;
		float f = writing <= 0 ? 1f : writing == 1 ? 1.15f : 1.3f;
		if (th == Theme.PIXEL) {
			W = Math.round(160 / f);
			H = Math.round(226 / f);
			top = Math.round(14 / f);
			bottom = Math.round(20 / f);
			outer = Math.round(14 / f);
			gutter = Math.round(12 / f);
		} else {
			W = Math.round(200 / f);
			H = Math.round(283 / f);
			top = Math.round(20 / f);
			bottom = Math.round(24 / f);
			outer = Math.round(20 / f);
			gutter = Math.round(16 / f);
		}
	}

	final Theme theme;

	/** Something drawn on a page (page units, the matrix is already set). */
	public interface Op {
		void draw(DrawContext g, Theme th, boolean hover);
	}

	/** Clickable area on a page. */
	/** Clickable area on a page; dbl: what a double click does (null: nothing more), picture: shown big on hover. */
	public record Hit(float x, float y, float w, float h, Runnable action, String tip, Runnable dbl, Entry picture) {
		public Hit(float x, float y, float w, float h, Runnable action, String tip) {
			this(x, y, w, h, action, tip, null, null);
		}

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
		/** How far down the page is written (page units; 0 = not known, take it as full). Pressed flowers go below. */
		public float used;
	}

	public static final class Spread {
		public Page left = new Page(), right = new Page();
		/** "Thursday" etc. for the corner labels; key to find the same place again after a change. */
		public String label = "", key = "";
		public LocalDate day;
		public boolean settings;
		/** Torn out of the book: only the stubs are drawn. */
		public boolean torn;
		/** A rainy day: water stains on the paper. */
		public boolean rain;
		/** Flowers pressed into this double page (item ids). */
		public List<String> flowers = new ArrayList<>();
		/** Section for the tabs on the left: "places", "album", "pokemon", "stats" ("" = none). */
		public String section = "";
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
		/** Click on a day's head: name it, fold it, copy it, save it as a picture, tear it out. */
		void dayMenu(LocalDate day);
		/** Click on a chapter's name. */
		void nameChapter(String week);
		/** Stick a sticker next to an entry (or take one off). */
		void sticker(Entry e);
		/** Turn to a day. */
		void turnToDay(LocalDate day);
		/** Look at a picture big, in the book. */
		void lightbox(Entry e);
		/** Settings: the world one is in now counts the Minecraft days. */
		void countDaysHere();
		/** Choose the light carried in the dark. */
		void pickLight();
		/** Write the whole book out as HTML and PDF. */
		void export();
		/** The shelf with the other books. */
		void shelf();
		/** Choose a daily copy of the journal to bring back. */
		void backups();
		/** An hour's "First …" finds shown one by one (open) or as one line. */
		boolean groupOpen(String key);
		void toggleGroup(String key);
		/** Opens the map at the entry's place. */
		void showOnMap(Entry e);
		/** Show or hide the "First …" finds in all days. */
		void toggleFirsts();
		/** Copies text to the clipboard with a short note. */
		void copy(String text, String what);
		/** Turns to the double page with that key. */
		void turnTo(String key);
		/** Expeditions: set out (asks for a name), end, rename, write about it. */
		void startExpedition();
		void endExpedition(Expeditions.Expedition x);
		void renameExpedition(Expeditions.Expedition x);
		void noteExpedition(Expeditions.Expedition x);
		/** The stamp is drawn by the screen right now (it is coming down). */
		boolean stampHidden(Expeditions.Expedition x);
		/** Atlas: caption, show on the map, take out; the piece is drawn by the screen right now (being glued in). */
		void captionPiece(Atlas.Piece p);
		void showPiece(Atlas.Piece p);
		void removePiece(Atlas.Piece p);
		boolean pieceHidden(Atlas.Piece p);
		/** Pokédex: the card of one species. */
		void openSpecies(String id);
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

	/** Notes how far down the current page is written. */
	private void mark() {
		if (cur != null) page().used = Math.max(page().used, y);
	}

	private void newSpread(String label, String key, LocalDate day) {
		mark();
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
		mark();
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
		else {
			days(a, kinds, pinnedOnly);
			places(a);
			expeditions(a);
			atlas(a);
			pinned(a);
			album(a);
			if (dev.pox.poxjournal.Cobble.dex()) pokemon(a);
			stats(a);
		}
		settings(a);
		mark();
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
		Store.Data data = Store.data();
		String lastWeek = null;
		for (LocalDate day : all) {
			// a new week starts a chapter (only when the book has more than a few days)
			String week = weekKey(day);
			if (all.size() > 3 && !week.equals(lastWeek)) chapter(a, week, all);
			lastWeek = week;
			String wd = weekday(day);
			if (data != null && data.torn.contains(day.toString())) {
				newSpread(wd, "day:" + day, day);
				cur.torn = true;
				continue;
			}
			List<Entry> es = new ArrayList<>();
			for (Entry e : Store.of(day)) if (shown(e, kinds, pinnedOnly)) es.add(e);
			// a diary reads from morning to evening; pinned ones stay on top
			es.sort((x, z) -> x.pinned != z.pinned ? (x.pinned ? -1 : 1) : Long.compare(x.time, z.time));
			newSpread(wd, "day:" + day, day);
			Store.Day info = Store.dayOrNull(day);
			Config c = Config.get();
			if (info != null) {
				cur.rain = info.rain && c.rainStains;
				if (c.flowers) cur.flowers = new ArrayList<>(info.flowers);
			}
			dayHead(a, day, info);
			String cont = wd + ", " + ordinal(day.getDayOfMonth()) + " " + month(day) + " (continued)";
			if (info != null && info.folded) {
				int n = es.size();
				String s0 = n + (n == 1 ? " entry" : " entries") + " folded away - click the day to open it";
				Style it = theme.italic();
				float yy = y + 2, cx = px();
				page().ops.add((g, th, hv) -> Ink.draw(g, Ink.trim(s0, it, innerW()), it, cx, yy, th.faded()));
				y += 14;
				if (day.equals(today)) writeLine(a, cont, day);
				continue;
			}
			if (es.isEmpty()) {
				String s0 = Store.of(day).isEmpty() ? "Nothing written down." : "Nothing of the chosen kinds.";
				Style it = theme.italic();
				float yy = y + 2, cx = px();
				page().ops.add((g, th, hv) -> Ink.draw(g, s0, it, cx, yy, th.faded()));
				y += 14;
			}
			dayEntries(a, es, cont, day);
			if (day.equals(today)) writeLine(a, cont, day);
			if (info != null && c.travel) dayMap(day, info, Store.of(day), cont);
		}
	}

	/** A plain "First …" find: one of many on a long day (not rare, nothing added by the player). */
	static boolean isFirst(Entry e) {
		return e.kind() == Kind.FIND && !e.manual && e.title.startsWith("First ") && !e.pinned && e.note.isEmpty() && e.stickers.isEmpty()
			&& e.tags.isEmpty();
	}

	private static final String[] PARTS = {"Night", "Morning", "Afternoon", "Evening"};

	/**
	 * The entries of a day: an hour's plain "First …" finds (three or more) as one line that opens, hidden when the
	 * player chose so; on long days (8 hours and more) a small head for night, morning, afternoon and evening.
	 */
	private void dayEntries(Actions a, List<Entry> es, String cont, LocalDate day) {
		Config c = Config.get();
		int firsts = 0;
		for (Entry e : es) if (isFirst(e)) firsts++;
		if (firsts > 0) firstsLink(a, firsts, c.hideFirsts, cont, day);
		boolean parts = Store.played(day) >= 8 * 3600;
		int part = -1;
		for (int i = 0; i < es.size(); ) {
			Entry e = es.get(i);
			if (isFirst(e) && c.hideFirsts) {
				i++;
				continue;
			}
			// the part of the day only above something that is shown
			if (parts && !e.pinned) {
				int pt = e.local().getHour() / 6;
				if (pt != part) {
					part = pt;
					partHead(PARTS[pt], cont, day);
				}
			}
			if (isFirst(e)) {
				// the run of firsts in this hour (and this part of the day)
				int hour = e.local().getHour();
				int j = i;
				List<Entry> run = new ArrayList<>();
				while (j < es.size() && isFirst(es.get(j)) && es.get(j).local().getHour() == hour) run.add(es.get(j++));
				if (run.size() >= 3) {
					String key = day + ":" + hour + ":" + run.get(0).id;
					firstGroup(a, key, run, cont, day);
					if (a.groupOpen(key)) for (Entry r : run) entry(a, r, cont, day);
					i = j;
					continue;
				}
			}
			entry(a, e, cont, day);
			i++;
		}
	}

	/** "34 first finds · hide them" under the day's head. */
	private void firstsLink(Actions a, int n, boolean hidden, String cont, LocalDate day) {
		room(12, cont, day, "day:" + day);
		Page p = page();
		Style it = theme.italic();
		float x = px(), yy = y - 2;
		y += 11;
		String t = hidden ? n + (n == 1 ? " first find hidden · show" : " first finds hidden · show them") : "hide the " + n + " “first” finds";
		float w = Ink.width(t, it);
		float tx = x + innerW() - w;
		int hi = p.hits.size();
		p.hits.add(new Hit(tx - 2, yy - 1, w + 4, 11, a::toggleFirsts, hidden ? "Show the “First …” finds again" : "Hide the “First …” finds in every day"));
		p.ops.add((g, th, hv) -> {
			Ink.draw(g, t, it, tx, yy, hv ? th.redInk() : th.faded());
			Ink.underline(g, tx, yy + 9.5f, w, Quad.alpha(hv ? th.redInk() : th.faded(), 0.45f));
		});
		p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
	}

	/** A small head for a part of a long day. */
	private void partHead(String name, String cont, LocalDate day) {
		// never alone at the foot of a page: room for the head and a few lines under it
		room(15 + 36, cont, day, "day:" + day);
		Page p = page();
		Style it = theme.italic();
		float x = px(), yy = y + 3;
		y += 15;
		float w = innerW();
		p.ops.add((g, th, hv) -> {
			float tw = Ink.width(name, it);
			Ink.draw(g, name, it, x + w / 2 - tw / 2, yy, th.faded());
			Ink.underline(g, x + 8, yy + 4.5f, w / 2 - tw / 2 - 14, Quad.alpha(th.faded(), 0.4f));
			Ink.underline(g, x + w / 2 + tw / 2 + 6, yy + 4.5f, w / 2 - tw / 2 - 14, Quad.alpha(th.faded(), 0.4f));
		});
	}

	/** An hour's "First …" finds as one line: how many, and what (opens to show them one by one). */
	private void firstGroup(Actions a, String key, List<Entry> run, String cont, LocalDate day) {
		boolean open = a.groupOpen(key);
		boolean pix = theme == Theme.PIXEL;
		Style body = theme.body(), small = theme.small();
		int tx = pix ? 42 : 36, tw = innerW() - tx;
		// what was found, by its last word (Stained Glass ×5, Fence ×3, ...)
		Map<String, Integer> what = new LinkedHashMap<>();
		for (Entry e : run) {
			String n = e.title.substring("First ".length());
			what.merge(n, 1, Integer::sum);
		}
		StringBuilder sb = new StringBuilder();
		for (var w0 : what.entrySet()) {
			if (sb.length() > 0) sb.append(", ");
			sb.append(w0.getKey());
		}
		List<String> names = Ink.wrap(sb.toString(), small, tw);
		if (names.size() > 2) {
			names = new ArrayList<>(names.subList(0, 2));
			names.set(1, Ink.trim(names.get(1) + " …", small, tw));
		}
		String title = run.size() + " new things" + (open ? "" : "");
		float h = 10 + (open ? 0 : names.size() * 9) + 4;
		room(h, cont, day, "day:" + day);
		Page p = page();
		float x = px(), yy = y;
		y += h;
		String time = run.get(0).local().format(DateTimeFormatter.ofPattern("HH:mm"));
		int col = ink(Kind.FIND);
		List<String> fNames = names;
		int hi = p.hits.size();
		p.hits.add(new Hit(x - 4, yy - 2, innerW() + 8, h - 2, () -> a.toggleGroup(key), open ? "Fold them up again" : "Show them one by one"));
		p.ops.add((g, th, hv) -> {
			Ink.draw(g, time, small, x, yy + (pix ? 0 : 1), th.faded());
			symbol(g, th, "find", x + tx - (pix ? 10 : 11), yy, 8, col);
			Ink.draw(g, title, body, x + tx, yy, hv ? th.redInk() : th.ink());
			String mark = open ? "‹" : "›";
			Ink.draw(g, mark, body, x + tx + Ink.width(title, body) + 4, yy, th.faded());
			if (open) return;
			float ly = yy + 10;
			for (String l : fNames) {
				Ink.draw(g, l, small, x + tx, ly, th.faded());
				ly += 9;
			}
		});
		p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
	}

	public static String weekKey(LocalDate d) {
		var wf = java.time.temporal.WeekFields.ISO;
		return d.get(wf.weekBasedYear()) + "-W" + String.format(Locale.ROOT, "%02d", d.get(wf.weekOfWeekBasedYear()));
	}

	/** The days of a week from the list. */
	private static List<LocalDate> weekDays(String week, List<LocalDate> all) {
		List<LocalDate> out = new ArrayList<>();
		for (LocalDate d : all) if (weekKey(d).equals(week)) out.add(d);
		return out;
	}

	private void dayHead(Actions a, LocalDate day, Store.Day info) {
		Style title = theme.title(), it = theme.italic(), small = theme.small(), hand = theme.hand();
		float ts = theme.titleScale();
		String wd = weekday(day);
		String name = info == null ? "" : info.name;
		String sub = (name.isEmpty() ? "" : wd + ", ") + "the " + ordinal(day.getDayOfMonth()) + " of " + month(day);
		String pl = played(Store.played(day));
		String extra = info == null ? "" : dayFacts(info);
		float x = px(), yy = y;
		float w = innerW();
		boolean pix = theme == Theme.PIXEL;
		float subY = yy + (pix ? 19 : 17), lineY = subY + 12;
		String subLine = Ink.trim(sub + (pl.isEmpty() ? "" : " · " + pl), it, (int) w);
		List<String> facts = extra.isEmpty() ? List.of() : Ink.wrap(extra, small, (int) w);
		float h = (pix ? 36 : 34) + facts.size() * 10;
		Page p = page();
		int hi = p.hits.size();
		p.hits.add(new Hit(x - 2, yy - 2, w + 4, h - 4, () -> a.dayMenu(day), "This day: name it, fold it, copy it, tear it out"));
		p.ops.add((g, th, hv) -> {
			if (name.isEmpty()) Ink.draw(g, wd, title, x, yy, hv ? th.redInk() : th.ink(), ts);
			else Ink.draw(g, Ink.trim(name, hand, (int) (w / 1.35f)), hand, x, yy - 2, hv ? th.redInk() : th.blueInk(), 1.35f);
			Ink.draw(g, subLine, it, x, subY, th.faded());
			float fy = subY + 12;
			for (String f : facts) {
				Ink.draw(g, f, small, x, fy, th.faded());
				fy += 10;
			}
			Ink.underline(g, x, yy + h - 5, w, Quad.alpha(th.faded(), 0.7f));
		});
		p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
		y += h;
	}

	/** "Minecraft day 120 · walked 2.4 km · from -54 to 182 · 5 battles, 3 won" */
	public static String dayFacts(Store.Day info) {
		Config c = Config.get();
		List<String> parts = new ArrayList<>();
		if (c.mcDays && info.mcFrom > 0)
			parts.add(info.mcTo > info.mcFrom ? "Minecraft days " + info.mcFrom + "-" + info.mcTo : "Minecraft day " + info.mcFrom);
		if (c.travel) {
			List<String> way = new ArrayList<>();
			if (info.walk >= 50) way.add("walked " + dist(info.walk));
			if (info.fly >= 50) way.add("flew " + dist(info.fly));
			if (info.ride >= 50) way.add("rode " + dist(info.ride));
			if (info.swim >= 50) way.add("swam " + dist(info.swim));
			if (!way.isEmpty()) parts.add(String.join(", ", way));
			if (info.minY != Integer.MAX_VALUE && info.maxY - info.minY >= 8) parts.add("from " + info.minY + " up to " + info.maxY);
		}
		if (c.tally) {
			if (info.battles > 0) {
				String b = info.battles + (info.battles == 1 ? " battle" : " battles");
				if (info.battlesWon > 0) b += ", " + info.battlesWon + " won";
				parts.add(b);
			} else if (info.kills > 0) parts.add(info.kills + (info.kills == 1 ? " mob" : " mobs") + " beaten");
		}
		return String.join(" · ", parts);
	}

	public static String distText(double blocks) {
		return dist(blocks);
	}

	static String dist(double blocks) {
		return blocks >= 1000 ? String.format(Locale.ROOT, "%.1f km", blocks / 1000) : Math.round(blocks / 10) * 10 + " m";
	}

	// ------------------------------------------------------------------ the day's way, drawn in ink

	/** One world's way on a day: its points (x, z pairs, MIN_VALUE = a break) and their box. */
	private record Way(String dim, List<Integer> r, int n, int minX, int maxX, int minZ, int maxZ) {
		int spanX() {
			return Math.max(16, maxX - minX);
		}

		int spanZ() {
			return Math.max(16, maxZ - minZ);
		}
	}

	/** The way in one world, or null when it is too short to draw (under 8 points, or hardly moved). */
	private static Way way(String dim, List<Integer> r) {
		if (r == null) return null;
		int n = 0, minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
		for (int i = 0; i + 1 < r.size(); i += 2) {
			if (r.get(i) == Integer.MIN_VALUE) continue;
			n++;
			minX = Math.min(minX, r.get(i));
			maxX = Math.max(maxX, r.get(i));
			minZ = Math.min(minZ, r.get(i + 1));
			maxZ = Math.max(maxZ, r.get(i + 1));
		}
		if (n < 8 || (maxX - minX < 24 && maxZ - minZ < 24)) return null;
		return new Way(dim, r, n, minX, maxX, minZ, maxZ);
	}

	/**
	 * The day's way in every world the player travelled in (owner 2026-12-16): the longest one big, the others as small
	 * taped notes below it, two in a row.
	 */
	private void dayMap(LocalDate day, Store.Day info, List<Entry> es, String cont) {
		List<Way> ways = new ArrayList<>();
		for (var en : info.route.entrySet()) {
			Way w = way(en.getKey(), en.getValue());
			if (w != null) ways.add(w);
		}
		if (ways.isEmpty()) return;
		ways.sort((u, v) -> Integer.compare(v.n(), u.n()));
		bigWay(day, ways.get(0), es, cont);
		float gap = 8, nw = (innerW() - gap) / 2f, nh = Math.min(nw * 0.86f, 96);
		for (int i = 1; i < ways.size(); i += 2) {
			room(nh + 10, cont, day, "day:" + day);
			Page p = page();
			float x0 = px(), y0 = y + 4;
			y += nh + 10;
			for (int k = 0; k < 2 && i + k < ways.size(); k++) {
				Way w = ways.get(i + k);
				float nx = x0 + k * (nw + gap);
				long seed = day.toEpochDay() * 31 + w.dim().hashCode();
				float tilt = (float) ((new java.util.Random(seed).nextFloat() - 0.5f) * 4.5f);
				p.ops.add((g, th, hv) -> noteWay(g, th, w, es, seed, nx, y0, nw, nh, tilt));
			}
		}
	}

	private void bigWay(LocalDate day, Way w, List<Entry> es, String cont) {
		float boxW = innerW(), boxH = Math.min(boxW * 0.8f, 130);
		room(boxH + 22, cont, day, "day:" + day);
		Page p = page();
		float x0 = px(), y0 = y + 4;
		y += boxH + 22;
		int spanX = w.spanX(), spanZ = w.spanZ();
		float sc = Math.min((boxW - 16) / spanX, (boxH - 16) / spanZ);
		float ox = x0 + (boxW - spanX * sc) / 2, oz = y0 + 12 + (boxH - 16 - spanZ * sc) / 2;
		// scale bar: a round number of blocks about a quarter of the box
		int bar = niceBlocks(spanX / 4f);
		Style it = theme.italic(), small = theme.small();
		String head = "The way of the day" + (w.dim().equals("minecraft:overworld") ? "" : " (" + Names.dimension(w.dim()) + ")");
		long seed = day.toEpochDay();
		p.ops.add((g, th, hv) -> {
			Ink.draw(g, Ink.trim(head, it, (int) boxW), it, x0, y0 - 2, th.faded());
			drawWay(g, th, w, es, seed, ox, oz, sc, 1f);
			// north and the scale
			Ink.draw(g, "N", small, x0 + boxW - 8, y0 + 10, th.faded());
			penLine(g, x0 + boxW - 5.5f, y0 + 20, x0 + boxW - 5.5f, y0 + 27, 0.7f, th.faded());
			float bl = bar * sc;
			float by = y0 + boxH + 4;
			penLine(g, x0, by, x0 + bl, by, 0.8f, th.faded());
			penLine(g, x0, by - 2, x0, by + 2, 0.7f, th.faded());
			penLine(g, x0 + bl, by - 2, x0 + bl, by + 2, 0.7f, th.faded());
			Ink.draw(g, bar + " blocks", small, x0 + bl + 4, by - 4, th.faded());
		});
	}

	/** A small note with the way in another world: a scrap of paper, a strip of tape, the world's name and the way. */
	private static void noteWay(DrawContext g, Theme th, Way w, List<Entry> es, long seed, float x, float y, float nw, float nh, float tilt) {
		var m = g.getMatrices();
		m.push();
		m.translate(x + nw / 2, y + nh / 2, 0);
		m.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees(tilt));
		m.translate(-nw / 2, -nh / 2, 0);
		// shadow, paper (a piece out of the middle of a page, a little lighter), a thin worn edge
		Quad.fill(g, 1.2f, 1.6f, nw + 1.2f, 1.6f, nw + 1.2f, nh + 1.6f, 1.2f, nh + 1.6f, 0x38000000);
		float u0 = 0.18f + (Math.floorMod(seed, 7)) * 0.04f, v0 = 0.2f + (Math.floorMod(seed >> 3, 5)) * 0.08f;
		Quad.rect(g, th.tex("page_right"), 0, 0, nw, nh, u0, v0, u0 + 0.32f, v0 + 0.32f * nh / nw * 480 / 680f, 0xFFFFF6E4);
		int edge = Quad.alpha(th.faded(), 0.45f);
		penLine(g, 0, 0, nw, 0, 0.5f, edge);
		penLine(g, nw, 0, nw, nh, 0.5f, edge);
		penLine(g, nw, nh, 0, nh, 0.5f, edge);
		penLine(g, 0, nh, 0, 0, 0.5f, edge);
		// the world's name and the way
		Style it = th.italic(), small = th.small();
		String name = Ink.trim(Names.dimension(w.dim()), it, (int) (nw - 10));
		Ink.draw(g, name, it, (nw - Ink.width(name, it)) / 2f, 5, th.faded());
		float top = 17, pad = 6, bh = nh - top - 12, bw = nw - 2 * pad;
		int spanX = w.spanX(), spanZ = w.spanZ();
		float sc = Math.min(bw / spanX, bh / spanZ);
		float ox = pad + (bw - spanX * sc) / 2, oz = top + (bh - spanZ * sc) / 2;
		drawWay(g, th, w, es, seed, ox, oz, sc, 0.75f);
		// a short scale bar in the corner
		int bar = niceBlocks(spanX / 3f);
		float bl = bar * sc, by = nh - 6;
		penLine(g, pad, by, pad + bl, by, 0.6f, th.faded());
		penLine(g, pad, by - 1.5f, pad, by + 1.5f, 0.5f, th.faded());
		penLine(g, pad + bl, by - 1.5f, pad + bl, by + 1.5f, 0.5f, th.faded());
		var ms = g.getMatrices();
		ms.push();
		ms.translate(pad + bl + 3, by - 2.6f, 0);
		ms.scale(0.7f, 0.7f, 1);
		Ink.draw(g, bar + " blocks", small, 0, 0, th.faded());
		ms.pop();
		m.pop();
		// tape over the top edge, a little crooked
		Identifier t = Identifier.of("poxjournal", "textures/book/tape.png");
		float tw = Math.max(20, nw * 0.34f), tht = tw / 3f;
		m.push();
		m.translate(x + nw / 2, y + nh / 2, 0);
		m.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees(tilt));
		m.translate(0, -nh / 2, 0);
		m.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees((Math.floorMod(seed, 2) == 0 ? 1 : -1) * 4));
		Quad.rect(g, t, -tw / 2, -tht / 2, tw, tht, 0xFFFFFFFF);
		m.pop();
	}

	/** The way itself in page units (origin ox / oz, sc page units per block), with start, end and what happened on it. */
	private static void drawWay(DrawContext g, Theme th, Way w, List<Entry> es, long seed, float ox, float oz, float sc, float k) {
		List<Integer> r = w.r();
		int fMinX = w.minX(), fMinZ = w.minZ(), spanX = w.spanX(), spanZ = w.spanZ();
		int ink = Quad.alpha(th.ink(), 0.85f);
		// the way: a slightly shaky pen line, broken where the player jumped (portal, teleport)
		java.util.Random rnd = new java.util.Random(seed);
		float px0 = Float.NaN, pz0 = 0;
		for (int i = 0; i + 1 < r.size(); i += 2) {
			if (r.get(i) == Integer.MIN_VALUE) {
				px0 = Float.NaN;
				continue;
			}
			float px1 = ox + (r.get(i) - fMinX) * sc + (rnd.nextFloat() - 0.5f) * 0.6f * k;
			float pz1 = oz + (r.get(i + 1) - fMinZ) * sc + (rnd.nextFloat() - 0.5f) * 0.6f * k;
			if (!Float.isNaN(px0)) penLine(g, px0, pz0, px1, pz1, 0.9f * k, ink);
			px0 = px1;
			pz0 = pz1;
		}
		// start: a dot, end: a cross
		int sx = -1;
		for (int i = 0; i + 1 < r.size(); i += 2) if (r.get(i) != Integer.MIN_VALUE) { sx = i; break; }
		int ex = -1;
		for (int i = r.size() - 2; i >= 0; i -= 2) if (r.get(i) != Integer.MIN_VALUE) { ex = i; break; }
		float d = 1.75f * k, c = 3 * k;
		if (sx >= 0) {
			float a0 = ox + (r.get(sx) - fMinX) * sc, b0 = oz + (r.get(sx + 1) - fMinZ) * sc;
			Quad.fill(g, a0 - d, b0 - d, a0 + d, b0 - d, a0 + d, b0 + d, a0 - d, b0 + d, th.ink());
		}
		if (ex >= 0) {
			float a1 = ox + (r.get(ex) - fMinX) * sc, b1 = oz + (r.get(ex + 1) - fMinZ) * sc;
			penLine(g, a1 - c, b1 - c, a1 + c, b1 + c, 1.1f * k, th.redInk());
			penLine(g, a1 + c, b1 - c, a1 - c, b1 + c, 1.1f * k, th.redInk());
		}
		// what happened on the way
		float ss = 6 * k;
		for (Entry e : es) {
			if (!e.hasPos() || !w.dim().equals(e.dim)) continue;
			if (e.x < fMinX - 8 || e.x > fMinX + spanX + 8 || e.z < fMinZ - 8 || e.z > fMinZ + spanZ + 8) continue;
			float ex1 = ox + (e.x - fMinX) * sc, ez1 = oz + (e.z - fMinZ) * sc;
			symbol(g, th, symbol(e.kind()), ex1 - ss / 2, ez1 - ss / 2, ss, ink(e.kind()));
		}
	}

	static int niceBlocks(float v) {
		int[] steps = {10, 20, 50, 100, 200, 500, 1000, 2000, 5000, 10000};
		int best = 10;
		for (int s0 : steps) if (s0 <= v) best = s0;
		return best;
	}

	/** A pen line in page units. */
	static void penLine(DrawContext g, float x0, float y0, float x1, float y1, float w, int color) {
		float dx = x1 - x0, dy = y1 - y0, l = (float) Math.sqrt(dx * dx + dy * dy);
		if (l < 0.01f) return;
		float nx = -dy / l * w / 2, ny = dx / l * w / 2;
		Quad.fill(g, x0 + nx, y0 + ny, x1 + nx, y1 + ny, x1 - nx, y1 - ny, x0 - nx, y0 - ny, color);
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

	public static final String[] STICKERS = {"star", "heart", "skull", "crown", "flower", "sun", "moon", "gem", "flame", "leaf", "note", "paw"};

	/** Draws a sticker from the sticker strip, turned a little. */
	public static void sticker(DrawContext g, Theme th, String name, float x, float y, float size, float deg) {
		int i = -1;
		for (int k = 0; k < STICKERS.length; k++) if (STICKERS[k].equals(name)) i = k;
		if (i < 0) return;
		float n = STICKERS.length;
		var m = g.getMatrices();
		m.push();
		m.translate(x + size / 2, y + size / 2, 0);
		m.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees(deg));
		Quad.rect(g, th.tex("stickers"), -size / 2, -size / 2, size, size, i / n, 0, (i + 1) / n, 1, 0xFFFFFFFF);
		m.pop();
	}

	private void entry(Actions a, Entry e, String cont, LocalDate day) {
		boolean open = a.expanded(e);
		boolean pix = theme == Theme.PIXEL;
		Style body = theme.body(), it = theme.italic(), small = theme.small(), hand = theme.hand();
		int tx = pix ? 42 : 36, tw = innerW() - tx;
		boolean note = e.kind() == Kind.NOTE && e.manual;
		Style ts = note ? hand : body;
		List<String> title = Ink.wrap(e.title, ts, tw - (e.pinned ? 9 : 0) - Math.min(3, e.stickers.size()) * 10);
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
		List<String> detailL = new ArrayList<>(), noteL = new ArrayList<>(), lostL = new ArrayList<>();
		List<String[]> acts = new ArrayList<>();
		if (open) {
			String det = e.detail.isEmpty() ? e.kind().single : e.kind().single + " · " + e.detail;
			detailL = Ink.wrap(det, it, tw);
			h += detailL.size() * 10 + 2;
			if (e.hasPos()) h += 10;
			if (!e.lost.isEmpty()) {
				lostL = Ink.wrap("Lost: " + String.join(", ", e.lost), it, tw);
				h += lostL.size() * 10 + 2;
			}
			noteL = Ink.wrap(e.note.isEmpty() ? "add a note…" : e.note, hand, tw);
			h += noteL.size() * 11 + 2;
			h += 11; // tags
			acts.add(new String[] {"rewrite", "rw"});
			acts.add(new String[] {e.pinned ? "unpin" : "pin", "pin"});
			acts.add(new String[] {"sticker", "stk"});
			if (e.hasPos()) acts.add(new String[] {"copy place", "copy"});
			if (e.hasPos() && PoxWaypoints.available()) acts.add(new String[] {"mark on map", "map"});
			if (e.hasPos() && dev.pox.poxjournal.core.PoxMapMarks.canShow()) acts.add(new String[] {"show on map", "show"});
			if (pic) acts.add(new String[] {"look at it", "pic"});
			if (e.open) acts.add(new String[] {"finish the build", "fin"});
			acts.add(new String[] {"tear out", "tear"});
			h += actionLines(acts, small, tw) * 10 + 4;
		}
		h += 4;
		// an entry opened at the foot of a page stays on its page: when it would no longer fit but its closed line
		// still does, it opens upwards as a slip of paper over the lines above (the next entries go to the next page)
		float closedH = title.size() * lh + (pic ? photoH + 16 : 0) + 4;
		boolean lift = open && y + h > H - bottom && y + closedH <= H - bottom && h <= H - bottom - top;
		if (!lift) room(h, cont, day, "day:" + day);
		Page p = page();
		float x = px(), yy = lift ? H - bottom - h : y;
		float bh = h;
		if (lift) {
			boolean onR = onRight;
			float cyy = yy;
			// the slip: the page's own paper, a thin edge and a soft shadow, so it reads as lying on top
			p.ops.add((g, th, hv) -> {
				Quad.hshade(g, x - 7, cyy - 9, innerW() + 14, 6, 0x00000000, 0x33000000);
				Quad.rect(g, th.tex(onR ? "page_right" : "page_left"), x - 6, cyy - 4, innerW() + 12, bh + 2, (x - 6) / W, (cyy - 4) / H,
					(x + innerW() + 6) / W, (cyy - 2 + bh) / H, 0xFFFFFFFF);
				g.fill((int) (x - 6), (int) (cyy - 4), (int) (x + innerW() + 6), (int) (cyy - 3), Quad.alpha(th.faded(), 0.45f));
			});
			// nothing under the slip can be clicked
			p.hits.add(new Hit(x - 6, cyy - 4, innerW() + 12, bh + 2, () -> {}, null));
			y = H - bottom;
		} else y += h;
		// background of an opened entry, time, symbol, title
		String time = e.local().format(DateTimeFormatter.ofPattern("HH:mm"));
		int col = ink(e.kind());
		final List<String> fDetail = detailL, fNote = noteL, fLost = lostL;
		int rowHit = p.hits.size();
		Runnable copyPlace = e.hasPos() ? () -> a.copy(e.x + " " + e.y + " " + e.z, "The place") : null;
		p.hits.add(new Hit(x - 4, yy - 2, innerW() + 8, title.size() * lh + 2, () -> a.toggle(e), open ? "Close" : "Open", copyPlace, null));
		p.ops.add((g, th, hv) -> {
			if (open) {
				var m = g.getMatrices();
				g.fill((int) (x - 4), (int) (yy - 3), (int) (x + innerW() + 4), (int) (yy + bh - 3), Quad.alpha(th.redInk(), 0.09f));
			}
			Ink.draw(g, time, small, x, yy + (pix ? 0 : 1), th.faded());
			symbol(g, th, symbol(e.kind()), x + tx - (pix ? 10 : 11), yy, pix ? 8 : 8, col);
			int c = note ? th.noteInk(e.ink) : th.ink();
			float ly = yy;
			for (String l : title) {
				Ink.draw(g, l, ts, x + tx, ly - (note ? 1 : 0), c);
				ly += lh;
			}
			if (e.pinned) symbol(g, th, "pin", x + innerW() - 7, yy, 7, th.redInk());
			// stickers stuck at the end of the first line, a little crooked
			float sx = x + innerW() - (e.pinned ? 17 : 9);
			int k = 0;
			for (String st : e.stickers) {
				if (k >= 3) break;
				sticker(g, th, st, sx - k * 10, yy - 1, 9, (e.id * 7 + k * 13) % 11 - 5);
				k++;
			}
		});
		p.hoverOps.add(new int[] {rowHit});
		float cy = yy + title.size() * lh;
		if (pic) {
			float pxx = x + tx + 4, pyy = cy + 4, pw = photoW, ph = photoH;
			String cap = e.local().format(DateTimeFormatter.ofPattern("HH:mm"));
			p.ops.add((g, th, hv) -> photo(g, th, a.photo(e), pxx, pyy, pw, ph, cap));
			p.hits.add(new Hit(pxx, pyy, pw, ph + 10, () -> a.lightbox(e), "Look at it", null, e));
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
		if (!fLost.isEmpty()) {
			float c1 = cy;
			p.ops.add((g, th, hv) -> {
				float ly = c1;
				for (String l : fLost) {
					Ink.draw(g, l, it, dx, ly, th.redInk());
					ly += 10;
				}
			});
			cy += fLost.size() * 10 + 2;
		}
		float c2 = cy;
		boolean emptyNote = e.note.isEmpty();
		int noteHit = p.hits.size();
		p.hits.add(new Hit(dx, c2, tw, fNote.size() * 11, () -> a.editNote(e), "Write your note"));
		p.ops.add((g, th, hv) -> {
			float ly = c2;
			for (String l : fNote) {
				Ink.draw(g, l, hand, dx, ly, emptyNote ? th.faded() : th.noteInk(e.ink));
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
				case "show" -> () -> a.showOnMap(e);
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
		// a build project only in the book of the world you are in
		boolean here = !Store.readingOther();
		if (here) p.hits.add(new Hit(x, yy + 14, Ink.width(b, small), 10, a::newProject, "Blocks you place near it count into it"));
		int h1 = p.hits.size() - (here ? 2 : 1);
		p.ops.add((g, th, hv) -> {
			Ink.underline(g, x, yy + 11, w, Quad.alpha(th.faded(), 0.6f));
			Ink.draw(g, s, hand, x + 2, yy, th.faded());
			if (!here) return;
			Ink.draw(g, b, small, x, yy + 15, th.faded());
			Ink.underline(g, x, yy + 23.5f, Ink.width(b, small), Quad.alpha(th.faded(), 0.4f));
		});
		y += 30;
	}

	// ------------------------------------------------------------------ chapters: one per week

	private void chapter(Actions a, String week, List<LocalDate> all) {
		List<LocalDate> days = weekDays(week, all);
		if (days.isEmpty()) return;
		Store.Data d = Store.data();
		int no = 0;
		{
			java.util.Set<String> weeks = new java.util.LinkedHashSet<>();
			for (LocalDate x : all) weeks.add(weekKey(x));
			for (String w0 : weeks) {
				no++;
				if (w0.equals(week)) break;
			}
		}
		newSpread("Chapter " + no, "chapter:" + week, days.get(0));
		Style title = theme.title(), it = theme.italic(), hand = theme.hand(), body = theme.body(), small = theme.small();
		float ts = theme.titleScale();
		String name = d == null ? "" : d.chapters.getOrDefault(week, "");
		LocalDate first = days.get(0), last = days.get(days.size() - 1);
		String range = first.equals(last) ? "the " + ordinal(first.getDayOfMonth()) + " of " + month(first)
			: "the " + ordinal(first.getDayOfMonth()) + " of " + month(first) + " to the " + ordinal(last.getDayOfMonth()) + " of " + month(last);
		String chap = "Chapter " + romanNum(no);
		// left: the chapter's title page
		{
			Page p = cur.left;
			float cx = W / 2f + 4;
			int hi = p.hits.size();
			p.hits.add(new Hit(outer, H * 0.4f - 4, innerW(), 22, () -> a.nameChapter(week), "Give the chapter a name"));
			p.ops.add((g, th, hv) -> {
				float w = Ink.width(chap, title) * ts * 1.2f;
				Ink.draw(g, chap, title, cx - w / 2, H * 0.28f, th.ink(), ts * 1.2f);
				String nm = name.isEmpty() ? "name this chapter…" : name;
				float nw = Math.min(innerW(), Ink.width(nm, hand) * 1.3f);
				Ink.draw(g, Ink.trim(nm, hand, (int) (innerW() / 1.3f)), hand, cx - nw / 2, H * 0.4f, name.isEmpty() ? (hv ? th.redInk() : th.faded()) : th.blueInk(), 1.3f);
				// the dates, on two lines when they do not fit on one
				float fy = H * 0.4f + 42;
				if (Ink.width(range, it) <= innerW()) Ink.draw(g, range, it, cx - Ink.width(range, it) / 2f, H * 0.4f + 26, th.faded());
				else {
					int cut = range.indexOf(" to the ");
					String l1 = cut > 0 ? range.substring(0, cut) : range, l2 = cut > 0 ? range.substring(cut + 1) : "";
					Ink.draw(g, Ink.trim(l1, it, (int) innerW()), it, cx - Math.min(innerW(), Ink.width(l1, it)) / 2f, H * 0.4f + 26, th.faded());
					Ink.draw(g, Ink.trim(l2, it, (int) innerW()), it, cx - Math.min(innerW(), Ink.width(l2, it)) / 2f, H * 0.4f + 37, th.faded());
					fy += 11;
				}
				// a small flourish
				penLine(g, cx - 30, fy, cx + 30, fy, 0.6f, Quad.alpha(th.faded(), 0.7f));
				g.fill((int) cx - 1, (int) (fy - 1), (int) cx + 2, (int) (fy + 2), th.faded());
			});
			p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
		}
		// right: what happened that week
		onRight = true;
		y = top;
		int secs = 0;
		double way = 0;
		int[] perKind = new int[Kind.values().length];
		List<Entry> places = new ArrayList<>();
		Entry pic = null;
		for (LocalDate x : days) {
			secs += Store.played(x);
			Store.Day info = Store.dayOrNull(x);
			if (info != null) way += info.walk + info.fly + info.ride + info.swim;
			for (Entry e : Store.of(x)) {
				perKind[e.kind().ordinal()]++;
				if (e.kind() == Kind.PLACE && places.size() < 5 && e.title.startsWith("New")) places.add(e);
				if (e.kind() == Kind.PICTURE && e.file != null && (pic == null || e.pinned && !pic.pinned)) pic = e;
			}
		}
		float x0 = px();
		String headR = "What happened";
		float y0 = y;
		page().ops.add((g, th, hv) -> Ink.draw(g, headR, it, x0, y0, th.redInk()));
		y += 14;
		List<String> lines = new ArrayList<>();
		if (secs > 0) lines.add(played(secs).replace("played", "Played"));
		if (way >= 100) lines.add("On the way " + dist(way));
		for (String l : lines) {
			float yy = y;
			page().ops.add((g, th, hv) -> Ink.draw(g, Ink.trim(l, body, innerW()), body, x0, yy, th.ink()));
			y += 11;
		}
		y += 3;
		for (Kind k : Kind.values()) {
			int n = perKind[k.ordinal()];
			if (n == 0) continue;
			String l = n + " " + (n == 1 ? k.single : k.plural).toLowerCase(Locale.ROOT);
			float yy = y;
			int col = ink(k);
			page().ops.add((g, th, hv) -> {
				symbol(g, th, symbol(k), x0, yy, 8, col);
				Ink.draw(g, l, body, x0 + 12, yy, th.ink());
			});
			y += 10;
		}
		if (!places.isEmpty()) {
			y += 4;
			float yy0 = y;
			page().ops.add((g, th, hv) -> Ink.draw(g, "New places", it, x0, yy0, th.faded()));
			y += 11;
			for (Entry e : places) {
				float yy = y;
				String t = Ink.trim(e.title.replace("New biome: ", "").replace("New dimension: ", ""), small, innerW() - 8);
				page().ops.add((g, th, hv) -> Ink.draw(g, "· " + t, small, x0 + 4, yy, th.ink()));
				y += 10;
			}
		}
		if (pic != null && y + 70 < H - bottom) {
			Entry fp = pic;
			float maxW = innerW() - 12, asp = Photos.aspect(fp.file);
			float phh = Math.min(maxW * 9 / 16f, Math.min(H - bottom - y - 22, maxW / asp)), pww = phh * asp;
			float pxx = x0 + (innerW() - pww) / 2, pyy = y + 8;
			Page p = page();
			p.ops.add((g, th, hv) -> photo(g, th, a.photo(fp), pxx, pyy, pww, phh, "picture of the week"));
			p.hits.add(new Hit(pxx, pyy, pww, phh + 10, () -> a.lightbox(fp), "Look at it"));
		}
	}

	private static String romanNum(int n) {
		if (n <= 0 || n > 3999) return String.valueOf(n);
		int[] v = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
		String[] r = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < v.length; i++) while (n >= v[i]) {
			b.append(r[i]);
			n -= v[i];
		}
		return b.toString();
	}

	// ------------------------------------------------------------------ sections behind the days

	private void sectionHead(String label, String key, String title0, String sub) {
		newSpread(label, key, null);
		cur.section = key;
		Style title = theme.title(), it = theme.italic();
		float ts = theme.titleScale();
		float x0 = px(), y0 = y;
		page().ops.add((g, th, hv) -> {
			Ink.draw(g, title0, title, x0, y0, th.ink(), ts);
			Ink.draw(g, Ink.trim(sub, it, innerW()), it, x0, y0 + (theme == Theme.PIXEL ? 19 : 17), th.faded());
			Ink.underline(g, x0, y0 + (theme == Theme.PIXEL ? 31 : 29), innerW(), Quad.alpha(th.faded(), 0.7f));
		});
		y += 36;
	}

	/** Every place written down, with how far and where it is from the player. */
	private void places(Actions a) {
		List<Entry> list = new ArrayList<>();
		if (Store.loaded()) for (Entry e : Store.data().entries)
			if (e.hasPos() && (e.kind() == Kind.PLACE || e.kind() == Kind.BUILD) && !e.title.startsWith("New dimension")) list.add(e);
		list.sort((x, z) -> Long.compare(z.time, x.time));
		sectionHead("Places", "places", "Places", list.size() + (list.size() == 1 ? " place" : " places") + ", how far and which way from you");
		Style body = theme.body(), small = theme.small();
		for (Entry e : list) {
			room(11, "Places (continued)", null, "places");
			Page p = page();
			float x = px(), yy = y;
			y += 11;
			int col = ink(e.kind());
			String t = e.title.replace("Waypoint: ", "").replace("New biome: ", "");
			int tw = innerW() - 70;
			String shown0 = Ink.trim(t, body, tw);
			int hi = p.hits.size();
			p.hits.add(new Hit(x - 2, yy - 1, innerW() + 4, 11, () -> a.jump(e), shown0.equals(t) ? "Turn to its day" : t));
			p.ops.add((g, th, hv) -> {
				symbol(g, th, symbol(e.kind()), x, yy, 8, col);
				Ink.draw(g, shown0, body, x + 11, yy, hv ? th.redInk() : th.ink());
				// how far and which way, from where the player stands now
				var mc = MinecraftClient.getInstance();
				String far;
				float ang = Float.NaN;
				if (mc.player != null && mc.world != null && e.dim.equals(mc.world.getRegistryKey().getValue().toString())) {
					double dx = e.x + 0.5 - mc.player.getX(), dz = e.z + 0.5 - mc.player.getZ();
					far = dist(Math.sqrt(dx * dx + dz * dz));
					ang = (float) Math.atan2(dz, dx);
				} else far = Names.dimension(e.dim);
				String f2 = Ink.trim(far, small, 52);
				Ink.draw(g, f2, small, x + innerW() - 12 - Ink.width(f2, small), yy + 1, th.faded());
				if (!Float.isNaN(ang)) {
					var m = g.getMatrices();
					m.push();
					m.translate(x + innerW() - 4, yy + 4, 0);
					// the page's up is north
					m.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotation(ang));
					symbol(g, th, "arrow_r", -3.5f, -3.5f, 7, th.blueInk());
					m.pop();
				}
			});
			p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
		}
		if (list.isEmpty()) {
			float yy = y, cx = px();
			Style it = theme.italic();
			page().ops.add((g, th, hv) -> Ink.draw(g, "No places yet.", it, cx, yy, th.faded()));
		}
	}

	/** Whether any entry is pinned (then the book has a "Pinned" section). */
	public static boolean anyPinned() {
		if (!Store.loaded()) return false;
		for (Entry e : Store.data().entries) if (e.pinned) return true;
		return false;
	}

	/** Every pinned entry in one place, newest first, with its day: a click turns to it. */
	private void pinned(Actions a) {
		if (!anyPinned()) return;
		List<Entry> list = new ArrayList<>();
		for (Entry e : Store.data().entries) if (e.pinned) list.add(e);
		list.sort((x, z) -> Long.compare(z.time, x.time));
		sectionHead("Pinned", "pinned", "Pinned", list.size() + (list.size() == 1 ? " pinned entry" : " pinned entries") + " - a click turns to its day");
		Style body = theme.body(), small = theme.small();
		for (Entry e : list) {
			room(11, "Pinned (continued)", null, "pinned");
			Page p = page();
			float x = px(), yy = y;
			y += 11;
			int col = ink(e.kind());
			String when = e.day().getDayOfMonth() + " " + month(e.day()).substring(0, 3);
			float ww = Ink.width(when, small);
			int tw = (int) (innerW() - 16 - ww);
			String shown0 = Ink.trim(e.title, body, tw);
			int hi = p.hits.size();
			p.hits.add(new Hit(x - 2, yy - 1, innerW() + 4, 11, () -> a.jump(e), shown0.equals(e.title) ? "Turn to its day" : e.title));
			p.ops.add((g, th, hv) -> {
				symbol(g, th, symbol(e.kind()), x, yy, 8, col);
				Ink.draw(g, shown0, body, x + 11, yy, hv ? th.redInk() : th.ink());
				Ink.draw(g, when, small, x + innerW() - ww, yy + 1, th.faded());
			});
			p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
		}
	}

	/** All pictures glued in like an album, two in a row, with their captions. */
	private void album(Actions a) {
		List<Entry> list = new ArrayList<>();
		if (Store.loaded()) for (Entry e : Store.data().entries) if (e.kind() == Kind.PICTURE && e.file != null) list.add(e);
		list.sort((x, z) -> Long.compare(x.time, z.time));
		sectionHead("Album", "album", "Album", list.size() + (list.size() == 1 ? " picture" : " pictures") + " - click one to look at it");
		float cellW = (innerW() - 10) / 2f;
		int col = 0;
		float rowH = 0;
		for (Entry e : list) {
			float asp = Photos.aspect(e.file);
			float pw0 = cellW - 8, ph0 = Math.min(pw0 * 3 / 4f, pw0 / asp);
			pw0 = ph0 * asp;
			float h = ph0 + 24;
			if (col == 0) {
				room(h, "Album (continued)", null, "album");
				rowH = h;
			}
			Page p = page();
			float x = px() + col * (cellW + 10) + (cellW - pw0) / 2, yy = y + 4;
			String cap = e.note.isEmpty() ? e.local().format(DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH)) : e.note;
			String cap2 = Ink.trim(cap, theme.hand(), (int) cellW);
			float fw = pw0, fh = ph0;
			p.ops.add((g, th, hv) -> photo(g, th, a.photo(e), x, yy, fw, fh, cap2));
			p.hits.add(new Hit(x, yy, fw, fh + 10, () -> a.lightbox(e), cap2.equals(cap) ? "Look at it" : cap));
			col++;
			if (col == 2) {
				col = 0;
				y += rowH;
			}
		}
		if (col == 1) y += rowH;
		if (list.isEmpty()) {
			float yy = y, cx = px();
			Style it = theme.italic();
			page().ops.add((g, th, hv) -> Ink.draw(g, "No pictures yet. F2 glues one in.", it, cx, yy, th.faded()));
		}
	}

	/** Cobblemon: the Pokémon of this world - legendary and mythical ones met, shinies, every new one. */
	private void pokemon(Actions a) {
		List<Entry> list = new ArrayList<>();
		if (Store.loaded()) for (Entry e : Store.data().entries) if (e.kind() == Kind.POKEMON) list.add(e);
		list.sort((x, z) -> Long.compare(x.time, z.time));
		sectionHead("Pokémon", "pokemon", "Pokémon", Store.loaded() ? Store.data().dex.size() + " species met, " + Dex.caughtCount() + " caught - a cell shows one" : "");
		pokedex(a);
		List<Entry> rare = new ArrayList<>(), shiny = new ArrayList<>(), all = new ArrayList<>();
		for (Entry e : list) {
			if (e.title.startsWith("Legendary") || e.title.startsWith("Mythical")) rare.add(e);
			else if (e.title.contains("shiny")) shiny.add(e);
			else all.add(e);
		}
		monList(a, "Legendary and mythical", rare);
		monList(a, "Shiny", shiny);
		monList(a, "New in the party", all);
		// battles of all days
		int b = 0, w = 0, wild = 0, tr = 0, pl = 0;
		if (Store.loaded()) for (Store.Day d : Store.data().dayInfo.values()) {
			b += d.battles;
			w += d.battlesWon;
			wild += d.battlesWild;
			tr += d.battlesTrainer;
			pl += d.battlesPlayer;
		}
		if (b > 0) {
			room(30, "Pokémon (continued)", null, "pokemon");
			float x = px(), yy = y + 4;
			String l1 = b + (b == 1 ? " battle" : " battles") + ", " + w + " won";
			String l2 = wild + " wild, " + tr + " against trainers, " + pl + " against players";
			Style body = theme.body(), small = theme.small();
			page().ops.add((g, th, hv) -> {
				Ink.draw(g, "Battles", theme.italic(), x, yy, th.redInk());
				Ink.draw(g, l1, body, x, yy + 11, th.ink());
				Ink.draw(g, Ink.trim(l2, small, innerW()), small, x, yy + 21, th.faded());
			});
			y += 34;
		}
	}

	private void monList(Actions a, String head0, List<Entry> list) {
		if (list.isEmpty()) return;
		Style it = theme.italic(), body = theme.body(), small = theme.small();
		room(24, "Pokémon (continued)", null, "pokemon");
		float x0 = px(), y0 = y + 4;
		page().ops.add((g, th, hv) -> Ink.draw(g, head0, it, x0, y0, th.redInk()));
		y += 16;
		for (Entry e : list) {
			room(11, "Pokémon (continued)", null, "pokemon");
			Page p = page();
			float x = px(), yy = y;
			y += 11;
			String t = e.title.replace("New Pokémon: ", "").replace("Legendary Pokémon met: ", "").replace("Mythical Pokémon met: ", "");
			String date = e.local().format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH));
			String shown0 = Ink.trim(t, body, innerW() - 40);
			int hi = p.hits.size();
			p.hits.add(new Hit(x - 2, yy - 1, innerW() + 4, 11, () -> a.jump(e), shown0.equals(t) ? "Turn to its day" : t));
			p.ops.add((g, th, hv) -> {
				symbol(g, th, "pokemon", x, yy, 8, ink(Kind.POKEMON));
				Ink.draw(g, shown0, body, x + 11, yy, hv ? th.redInk() : th.ink());
				Ink.draw(g, date, small, x + innerW() - Ink.width(date, small), yy + 1, th.faded());
			});
			p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
		}
		y += 4;
	}

	/** Numbers of the whole book, drawn as ink charts. */
	private void stats(Actions a) {
		sectionHead("Statistics", "stats", "Statistics", "the whole book in numbers");
		Store.Data d = Store.data();
		if (d == null) return;
		LocalDate today = LocalDate.now();
		// play time, last 14 days
		float[] hours = new float[14], way = new float[14];
		String[] labels = new String[14];
		for (int i = 0; i < 14; i++) {
			LocalDate x = today.minusDays(13 - i);
			hours[i] = Store.played(x) / 3600f;
			Store.Day info = d.dayInfo.get(x.toString());
			way[i] = info == null ? 0 : (float) ((info.walk + info.fly + info.ride + info.swim) / 1000);
			labels[i] = i % 2 == 1 ? String.valueOf(x.getDayOfMonth()) : "";
		}
		barChart("Played, the last 14 days (hours)", hours, labels, false);
		barChart("On the way, the last 14 days (km)", way, labels, false);
		// entries by kind
		int[] per = new int[Kind.values().length];
		for (Entry e : d.entries) per[e.kind().ordinal()]++;
		kindChart(per);
		// totals
		List<String> lines = new ArrayList<>();
		int secs = 0;
		for (int v : d.playtime.values()) secs += v;
		if (secs > 0) lines.add(played(secs).replace("played", "Played") + " in all");
		lines.add(d.seenBiomes.size() + " biomes, " + d.seenDims.size() + " dimensions, " + d.seenItems.size() + " kinds of items");
		double walk = 0, fly = 0;
		int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, kills = 0, battles = 0, won = 0;
		for (Store.Day x : d.dayInfo.values()) {
			walk += x.walk + x.swim + x.ride;
			fly += x.fly;
			if (x.minY != Integer.MAX_VALUE) lo = Math.min(lo, x.minY);
			if (x.maxY != Integer.MIN_VALUE) hi = Math.max(hi, x.maxY);
			kills += x.kills;
			battles += x.battles;
			won += x.battlesWon;
		}
		if (walk + fly >= 100) lines.add("On foot and riding " + dist(walk) + ", flying " + dist(fly));
		if (lo != Integer.MAX_VALUE) lines.add("Deepest " + lo + ", highest " + hi);
		if (battles > 0) lines.add(battles + " Pokémon battles, " + won + " won");
		if (kills > 0) lines.add(kills + " mobs beaten");
		int deaths = per[Kind.DEATH.ordinal()];
		lines.add(deaths == 0 ? "Never died" : "Died " + deaths + (deaths == 1 ? " time" : " times"));
		Style body = theme.body(), it = theme.italic();
		room(16, "Statistics (continued)", null, "stats");
		float x0 = px(), y0 = y + 4;
		page().ops.add((g, th, hv) -> Ink.draw(g, "In all", it, x0, y0, th.redInk()));
		y += 16;
		for (String l : lines) {
			List<String> w = Ink.wrap(l, body, innerW());
			room(w.size() * 10 + 1, "Statistics (continued)", null, "stats");
			float x = px(), yy = y;
			page().ops.add((g, th, hv) -> {
				float ly = yy;
				for (String s0 : w) {
					Ink.draw(g, s0, body, x, ly, th.ink());
					ly += 10;
				}
			});
			y += w.size() * 10 + 1;
		}
	}

	/** Bars drawn with a pen: a little uneven, hatched inside. */
	private void barChart(String title0, float[] v, String[] labels, boolean ints) {
		float h = 70;
		room(h + 26, "Statistics (continued)", null, "stats");
		float x0 = px(), y0 = y + 4, w = innerW();
		y += h + 26;
		float max = 0;
		for (float f : v) max = Math.max(max, f);
		float top0 = max <= 0 ? 1 : max;
		Style it = theme.italic(), small = theme.small();
		String maxL = max <= 0 ? "" : max >= 10 ? String.valueOf(Math.round(max)) : String.format(Locale.ROOT, "%.1f", max);
		p_add((g, th, hv) -> {
			Ink.draw(g, Ink.trim(title0, it, (int) w), it, x0, y0, th.redInk());
			float bx = x0 + 14, by = y0 + 14 + h - 12, bw = (w - 18) / v.length;
			penLine(g, bx - 2, by, bx + bw * v.length, by, 0.7f, th.ink());
			penLine(g, bx - 2, by, bx - 2, y0 + 14, 0.7f, th.ink());
			if (!maxL.isEmpty()) Ink.draw(g, maxL, small, x0, y0 + 13, th.faded());
			java.util.Random r = new java.util.Random(title0.hashCode());
			for (int i = 0; i < v.length; i++) {
				float bh = (h - 16) * v[i] / top0;
				float l = bx + i * bw + 1.5f, rr = l + bw - 3;
				if (bh > 0.5f) {
					float j = (r.nextFloat() - 0.5f) * 0.8f;
					// outline and hatching
					penLine(g, l, by, l + j, by - bh, 0.6f, th.ink());
					penLine(g, rr, by, rr + j, by - bh, 0.6f, th.ink());
					penLine(g, l + j, by - bh, rr + j, by - bh, 0.6f, th.ink());
					for (float hy = by - 2.5f; hy > by - bh + 1; hy -= 2.5f) penLine(g, l + 0.5f, hy, rr - 0.5f, hy - 1.2f, 0.35f, Quad.alpha(th.blueInk(), 0.7f));
				}
				if (labels[i] != null && !labels[i].isEmpty())
					Ink.draw(g, labels[i], small, l + (bw - 3) / 2 - Ink.width(labels[i], small) / 2f, by + 2, th.faded());
			}
		});
	}

	private void kindChart(int[] per) {
		int n = 0, max = 1;
		for (int v : per) if (v > 0) {
			n++;
			max = Math.max(max, v);
		}
		if (n == 0) return;
		room(n * 11 + 20, "Statistics (continued)", null, "stats");
		float x0 = px(), y0 = y + 4, w = innerW();
		y += n * 11 + 20;
		int fmax = max;
		Style it = theme.italic(), small = theme.small();
		p_add((g, th, hv) -> {
			Ink.draw(g, "Entries by kind", it, x0, y0, th.redInk());
			float ly = y0 + 14;
			for (Kind k : Kind.values()) {
				int v = per[k.ordinal()];
				if (v == 0) continue;
				symbol(g, th, symbol(k), x0, ly, 8, ink(k));
				float bw = (w - 46) * v / (float) fmax;
				g.fill((int) (x0 + 12), (int) (ly + 2), (int) (x0 + 12 + Math.max(1, bw)), (int) (ly + 7), Quad.alpha(ink(k), 0.75f));
				String vs = String.valueOf(v);
				Ink.draw(g, vs, small, x0 + 15 + bw, ly, th.faded());
				ly += 11;
			}
		});
	}

	private void p_add(Op op) {
		page().ops.add(op);
	}

	// ------------------------------------------------------------------ search

	private void search(Actions a, String q, Set<Kind> kinds, boolean pinnedOnly) {
		List<Entry> hits = new ArrayList<>();
		// "near:here" / "near:300": everything written down within that many blocks of where the player stands
		String ql = q.toLowerCase(Locale.ROOT);
		double[] here = null;
		int radius = 0;
		String rest = q;
		if (ql.startsWith("near:")) {
			String arg = ql.substring(5).trim();
			int sp = arg.indexOf(' ');
			String num = sp < 0 ? arg : arg.substring(0, sp);
			rest = sp < 0 ? "" : q.substring(5).trim().substring(sp).trim();
			try {
				radius = num.equals("here") || num.isEmpty() ? 200 : Integer.parseInt(num);
			} catch (Exception ex) {
				radius = 200;
			}
			var mc = MinecraftClient.getInstance();
			if (mc.player != null && mc.world != null)
				here = new double[] {mc.player.getX(), mc.player.getZ(), mc.world.getRegistryKey().getValue().toString().hashCode()};
		}
		String fRest = rest;
		if (Store.loaded()) for (Entry e : Store.data().entries) {
			if (!shown(e, kinds, pinnedOnly)) continue;
			if (here != null) {
				if (!e.hasPos() || e.dim.hashCode() != (int) here[2]) continue;
				double dx = e.x - here[0], dz = e.z - here[1];
				if (dx * dx + dz * dz > (double) radius * radius) continue;
				if (!fRest.isEmpty() && !e.matches(fRest)) continue;
			} else if (!e.matches(q)) continue;
			hits.add(e);
		}
		if (here != null) {
			double[] h0 = here;
			hits.sort((x, z) -> Double.compare((x.x - h0[0]) * (x.x - h0[0]) + (x.z - h0[1]) * (x.z - h0[1]),
				(z.x - h0[0]) * (z.x - h0[0]) + (z.z - h0[1]) * (z.z - h0[1])));
		} else hits.sort((x, z) -> Long.compare(z.time, x.time));
		String mark = here != null ? fRest : q.startsWith("#") ? q.substring(1) : q;
		newSpread("Found", "search", null);
		Style title = theme.title(), it = theme.italic(), body = theme.body(), small = theme.small();
		float ts = theme.titleScale();
		float x0 = px(), y0 = y;
		String head = "Found";
		String sub = hits.size() + (hits.size() == 1 ? " entry" : " entries") + (here != null ? " within " + radius + " blocks of you" + (fRest.isEmpty() ? "" : " for “" + fRest + "”") : " for “" + q + "”");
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
					// what was searched for gets a yellow marker behind it
					if (!mark.isBlank()) {
						String ll = l.toLowerCase(Locale.ROOT), mm = mark.toLowerCase(Locale.ROOT).trim();
						int at = mm.isEmpty() ? -1 : ll.indexOf(mm);
						while (at >= 0) {
							float mx0 = x + 44 + Ink.width(l.substring(0, at), body);
							float mw = Ink.width(l.substring(at, at + mm.length()), body);
							Quad.fill(g, mx0 - 1, ly - 0.5f, mx0 + mw + 1, ly - 1.2f, mx0 + mw + 1.5f, ly + 8.5f, mx0 - 0.5f, ly + 9, 0x66F2D21C);
							at = ll.indexOf(mm, at + mm.length());
						}
					}
					Ink.draw(g, l, body, x + 44, ly, th.ink());
					ly += 10;
				}
			});
		}
		if (hits.isEmpty()) {
			float yy = y, cx = px();
			page().ops.add((g, th, hv) -> Ink.draw(g, Ink.trim("Nothing found. Try fewer letters, #tag or near:here.", it, innerW()), it, cx, yy, th.faded()));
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
		toggle(a, "Pictures (F2)", () -> c.pictures, v -> c.pictures = v);
		toggle(a, "Waypoints you make", () -> c.waypoints, v -> c.waypoints = v);
		toggle(a, "Play time per day", () -> c.playtime, v -> c.playtime = v);
		toggle(a, "Bosses met and beaten", () -> c.bosses, v -> c.bosses = v);
		if (dev.pox.poxjournal.Cobble.LOADED) toggle(a, "Legendary and mythical Pokémon met", () -> c.legends, v -> c.legends = v);
		toggle(a, dev.pox.poxjournal.Cobble.LOADED ? "Pokémon battles per day" : "Mobs beaten per day", () -> c.tally, v -> c.tally = v);
		toggle(a, "What a death cost (without keep-inventory)", () -> c.deathReport, v -> c.deathReport = v);
		toggle(a, "Way, distance and height per day", () -> c.travel, v -> c.travel = v);
		toggle(a, "Flowers pressed into the pages", () -> c.flowers, v -> c.flowers = v);
		toggle(a, "Water stains on rainy days", () -> c.rainStains, v -> c.rainStains = v);
		toggle(a, "Minecraft days under the date", () -> c.mcDays, v -> c.mcDays = v);
		link(a, "    count the days in the world you are in", a::countDaysHere);
		head("The book");
		choice(a, "Look", Theme.values(), () -> Theme.of(c.lookPerWorld && Store.loaded() && !Store.data().theme.isEmpty() ? Store.data().theme : c.theme), v -> {
			c.theme = v.name();
			if (c.lookPerWorld && Store.loaded()) {
				Store.data().theme = v.name();
				Store.changed();
			}
		});
		toggle(a, "Open with the animation", () -> c.animOpen, v -> c.animOpen = v);
		toggle(a, "Turn pages with the animation", () -> c.animPages, v -> c.animPages = v);
		toggle(a, "Your hand turns the pages", () -> c.hand, v -> c.hand = v);
		stepper(a, "Speed of the animations", () -> String.format(Locale.ROOT, "%.2fx", c.animSpeed),
			d -> c.animSpeed = Math.round(Math.max(0.5f, Math.min(2f, c.animSpeed + d * 0.25f)) * 100) / 100f);
		toggle(a, "Start open (no closed book)", () -> c.startOpen, v -> c.startOpen = v);
		toggle(a, "Sounds of leather and paper", () -> c.bookSounds, v -> c.bookSounds = v);
		toggle(a, "A calm book (no animations, no hand)", () -> c.calm, v -> c.calm = v);
		toggle(a, "Open where you closed it", () -> c.rememberPage, v -> c.rememberPage = v);
		toggle(a, "Each world keeps its own look", () -> c.lookPerWorld, v -> c.lookPerWorld = v);
		stepper(a, "Size of the writing", () -> c.writing == 0 ? "normal" : c.writing == 1 ? "bigger" : "biggest",
			d -> c.writing = Math.max(0, Math.min(2, c.writing + d)));
		toggle(a, "Stronger ink", () -> c.strongInk, v -> c.strongInk = v);
		toggle(a, "A look back when you leave a world", () -> c.recap, v -> c.recap = v);
		if (dev.pox.poxjournal.core.PoxMapMarks.canShow()) toggle(a, "Today's entries as marks on the map", () -> c.mapMarks, v -> c.mapMarks = v);
		toggle(a, "The Azure Alcove Town Herald: a paper every week", () -> c.herald, v -> c.herald = v);
		if (c.herald) toggle(a, "  The new paper is tossed onto the book", () -> c.heraldToss, v -> c.heraldToss = v);
		toggle(a, "On an expedition: the compass on the screen", () -> c.expeditionCompass, v -> c.expeditionCompass = v);
		toggle(a, "A light in the dark", () -> c.candle, v -> c.candle = v);
		if (c.candle) link(a, "the light: " + Lights.get(c.light).name() + (c.neutralLight ? " (neutral light)" : ""), a::pickLight);
		toggle(a, "\"On this day\" when the book opens", () -> c.onThisDay, v -> c.onThisDay = v);
		toggle(a, "A shelf with the books of all worlds", () -> c.shelf, v -> c.shelf = v);
		head("Footprints and chests");
		toggle(a, "Leave footprints behind you", () -> c.footprints, v -> c.footprints = v);
		if (c.footprints) {
			stepper(a, "    they stay", () -> c.footprintMinutes <= 0 ? "until you leave the world" : c.footprintMinutes + " minutes",
				d -> c.footprintMinutes = dev.pox.poxjournal.Steps.MINUTES[Math.floorMod(idx(dev.pox.poxjournal.Steps.MINUTES, c.footprintMinutes) + d, dev.pox.poxjournal.Steps.MINUTES.length)]);
			toggle(a, "    other players' steps too, in their colour", () -> c.footprintsOthers, v -> c.footprintsOthers = v);
		}
		toggle(a, "Chests you opened sparkle", () -> c.chestMarks, v -> c.chestMarks = v);
		if (c.chestMarks) {
			toggle(a, "    only in the places you choose", () -> c.chestMarksOnlyChosen, v -> c.chestMarksOnlyChosen = v);
			if (c.chestMarksOnlyChosen) chestPlaces(a, c);
		}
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
		link(a, "write the book out (HTML and PDF)", a::export);
		if (!Store.backups().isEmpty()) link(a, "bring back an older copy (one a day, " + Store.BACKUPS + " kept)", a::backups);
		if (c.shelf && Store.books().size() > 1) link(a, "the shelf with the other books", a::shelf);
		room(18, null, null, "settings");
		float yy = y + 6, cx = px();
		String keep = "Entries are kept until you tear them out.";
		page().ops.add((g, th, hv) -> Ink.draw(g, Ink.trim(keep, it, innerW()), it, cx, yy, th.faded()));
		y += 16;
	}

	/**
	 * The places where opened chests sparkle (owner 2026-12-30): the dimension the player is in, every dimension of its
	 * mod (dungeons that get a new world each time) or the whole server, then the other chosen places to untick.
	 */
	private void chestPlaces(Actions a, Config c) {
		String server = dev.pox.poxjournal.core.PoxWorld.name(), dimId = dev.pox.poxjournal.core.PoxWorld.dimension();
		String srv = server == null || server.isEmpty() ? "this world" : server;
		String dim = dimId == null ? "" : Names.dimension(dimId);
		String pd = dev.pox.poxjournal.Steps.placeDimension(), pn = dev.pox.poxjournal.Steps.placeNamespace(),
			ps = dev.pox.poxjournal.Steps.placeServer();
		java.util.Set<String> shown = new java.util.HashSet<>();
		if (pd != null) {
			place(a, c, pd, "      here: " + dim, dim + " on " + srv);
			shown.add(pd);
		}
		if (pn != null) {
			String ns = dimId.substring(0, dimId.indexOf(':'));
			place(a, c, pn, "      every " + Names.pretty(ns) + " world here", "every " + Names.pretty(ns) + " world on " + srv);
			shown.add(pn);
		}
		if (ps != null) {
			place(a, c, ps, "      anywhere on " + srv, "anywhere on " + srv);
			shown.add(ps);
		}
		for (var en : new ArrayList<>(c.chestMarkPlaces.entrySet()))
			if (!shown.contains(en.getKey())) place(a, c, en.getKey(), "      " + en.getValue(), en.getValue());
	}

	private void place(Actions a, Config c, String key, String label, String name) {
		toggle(a, label, () -> c.chestMarkPlaces.containsKey(key), v -> {
			if (v) c.chestMarkPlaces.put(key, name);
			else c.chestMarkPlaces.remove(key);
		});
	}

	private static int idx(int[] a, int v) {
		for (int i = 0; i < a.length; i++) if (a[i] == v) return i;
		return 2;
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

	// ------------------------------------------------------------------ expeditions

	/** A link in any section (key: the section the page belongs to). */
	private void linkIn(String label, Runnable r, String key, String cont) {
		Style it = theme.italic();
		room(11, cont, null, key);
		Page p = page();
		float x = px(), yy = y;
		int w = Ink.width(label.trim(), it);
		int hi = p.hits.size();
		p.hits.add(new Hit(x, yy - 1, w, 11, r, null));
		p.ops.add((g, th, hv) -> {
			Ink.draw(g, label.trim(), it, x, yy, th.blueInk());
			Ink.underline(g, x, yy + 9, w, Quad.alpha(th.blueInk(), hv ? 0.9f : 0.35f));
		});
		p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
		y += 11;
	}

	/** Plain lines of text (wrapped), style and colour. */
	private void lines(String text, Style st, int color, String key, String cont, float lh) {
		for (String l : Ink.wrap(text, st, innerW())) {
			room(lh, cont, null, key);
			float x = px(), yy = y;
			page().ops.add((g, th, hv) -> Ink.draw(g, l, st, x, yy, color == 0 ? th.ink() : color == 1 ? th.faded() : color == 2 ? th.redInk() : th.blueInk()));
			y += lh;
		}
	}

	static String shortDate(long ms) {
		LocalDate d = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate();
		return d.getDayOfMonth() + " " + month(d).substring(0, 3) + " " + d.getYear();
	}

	private void expeditions(Actions a) {
		List<Expeditions.Expedition> list = Store.loaded() ? new ArrayList<>(Store.data().expeditions) : new ArrayList<>();
		Expeditions.Expedition run = Expeditions.current();
		sectionHead("Expeditions", "expeditions", "Expeditions", list.isEmpty() ? "journeys away from home, with their way in ink"
			: list.size() + (list.size() == 1 ? " expedition" : " expeditions") + " - a click turns to one");
		String key = "expeditions", cont = "Expeditions (continued)";
		if (run != null) {
			lines("On the road now: " + run.name + " (day " + run.days() + ").", theme.body(), 0, key, cont, 11);
			linkIn("turn to it", () -> a.turnTo("exp:" + run.id), key, cont);
			linkIn("end the expedition here", () -> a.endExpedition(run), key, cont);
		} else linkIn("set out on an expedition…", a::startExpedition, key, cont);
		y += 6;
		Style body = theme.body(), small = theme.small();
		for (int i = list.size() - 1; i >= 0; i--) {
			Expeditions.Expedition x = list.get(i);
			room(21, cont, null, key);
			Page p = page();
			float xx = px(), yy = y;
			y += 21;
			String t = Ink.trim(x.name, body, innerW() - 12);
			String sub = shortDate(x.start) + (x.running() ? " · on the road" : " · " + x.days() + (x.days() == 1 ? " day" : " days")) + " · " + dist(x.length());
			int hi = p.hits.size();
			p.hits.add(new Hit(xx - 2, yy - 1, innerW() + 4, 20, () -> a.turnTo("exp:" + x.id), "Turn to it"));
			p.ops.add((g, th, hv) -> {
				symbol(g, th, "place", xx, yy, 8, ink(Kind.PLACE));
				Ink.draw(g, t, body, xx + 11, yy, hv ? th.redInk() : th.ink());
				Ink.draw(g, Ink.trim(sub, small, innerW() - 12), small, xx + 11, yy + 10, th.faded());
			});
			p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
		}
		if (list.isEmpty()) lines("Name an expedition when you set out: the journal draws the way, puts a tent where you spent each night "
			+ "and stamps it when you are home again.", theme.italic(), 1, key, cont, 10);
		for (Expeditions.Expedition x : list) expedition(a, x);
	}

	/** One expedition: the way on the left page, what the road gave on the right. */
	private void expedition(Actions a, Expeditions.Expedition x) {
		String key = "exp:" + x.id;
		newSpread(x.name, key, null);
		cur.section = "expeditions";
		Style title = theme.title(), it = theme.italic(), body = theme.body(), small = theme.small(), hand = theme.hand();
		float ts = theme.titleScale();
		// left: the name, the dates, the map
		{
			Page p = cur.left;
			float x0 = leftX();
			String name = x.name;
			String when = shortDate(x.start) + (x.running() ? " - on the road" : " to " + shortDate(x.end));
			int hi = p.hits.size();
			p.hits.add(new Hit(x0, top - 2, innerW(), 18, () -> a.renameExpedition(x), "Rename it"));
			p.ops.add((g, th, hv) -> {
				String n = Ink.trim(name, title, (int) (innerW() / ts));
				Ink.draw(g, n, title, x0, top, hv ? th.redInk() : th.ink(), ts);
				Ink.draw(g, Ink.trim(when, it, innerW()), it, x0, top + (theme == Theme.PIXEL ? 19 : 17), th.faded());
			});
			p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
			float my = top + 34, mw = innerW(), mh = H - bottom - my - 6;
			routeMap(p, x, x0, my, mw, mh);
			p.used = H - bottom;
		}
		// right: facts, log, note, stamp
		onRight = true;
		y = top;
		Page p = cur.right;
		float x0 = rightX();
		p.ops.add((g, th, hv) -> {
			Ink.draw(g, "What the road gave", it, x0, top, th.redInk());
			Ink.underline(g, x0, top + 10, innerW(), Quad.alpha(th.faded(), 0.6f));
		});
		y = top + 16;
		List<Entry> es = x.entries();
		int deaths = 0, biomes = 0, mons = 0, pics = 0;
		for (Entry e : es) {
			if (e.kind() == Kind.DEATH) deaths++;
			if (e.title.startsWith("New biome")) biomes++;
			if (e.kind() == Kind.POKEMON) mons++;
			if (e.kind() == Kind.PICTURE) pics++;
		}
		List<String[]> facts = new ArrayList<>();
		facts.add(new String[] {"Days on the road", String.valueOf(x.days())});
		facts.add(new String[] {"Way", dist(x.length())});
		facts.add(new String[] {"Furthest from home", dist(x.furthest)});
		facts.add(new String[] {"Nights out", String.valueOf(x.nights.size() / 2)});
		if (deaths > 0) facts.add(new String[] {"Deaths", String.valueOf(deaths)});
		if (biomes > 0) facts.add(new String[] {"New lands", String.valueOf(biomes)});
		if (mons > 0) facts.add(new String[] {"Pokémon", String.valueOf(mons)});
		if (pics > 0) facts.add(new String[] {"Pictures", String.valueOf(pics)});
		for (String[] f : facts) {
			float yy = y;
			p.ops.add((g, th, hv) -> {
				Ink.draw(g, f[0], body, x0, yy, th.ink());
				Ink.draw(g, f[1], theme.italic(), x0 + innerW() - Ink.width(f[1], theme.italic()), yy, th.blueInk());
			});
			y += 10;
		}
		y += 4;
		// the log: what happened on the way (not the long lists of first finds)
		List<Entry> log = new ArrayList<>();
		for (Entry e : es) if (!isFirst(e) && !e.title.startsWith("Set out") && !e.title.startsWith("Back home") && !e.title.startsWith("Expedition ended")) log.add(e);
		// the note's lines and the stamp need room under the log
		String note0 = x.note.isEmpty() ? "write a few words about it…" : x.note;
		int noteLines = Math.min(4, Ink.wrap(note0, hand, innerW() - (x.home ? 66 : 0)).size());
		float logMax = H - bottom - 10 - noteLines * 11;
		if (x.home) logMax = Math.min(logMax, H - bottom - 70);
		if (!log.isEmpty()) {
			float yy0 = y;
			p.ops.add((g, th, hv) -> Ink.draw(g, "On the way", it, x0, yy0, th.redInk()));
			y += 11;
			for (Entry e : log) {
				if (y > logMax) {
					int left = log.size() - log.indexOf(e);
					float yy = y;
					p.ops.add((g, th, hv) -> Ink.draw(g, "… and " + left + " more in the days", it, x0, yy, th.faded()));
					y += 10;
					break;
				}
				float yy = y;
				String t = Ink.trim(e.title, small, innerW() - 34);
				String tm = e.local().format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH));
				int hi = p.hits.size();
				p.hits.add(new Hit(x0 - 2, yy - 1, innerW() + 4, 9, () -> a.jump(e), "Turn to its day"));
				p.ops.add((g, th, hv) -> {
					Ink.draw(g, tm, small, x0, yy, th.faded());
					Ink.draw(g, t, small, x0 + 30, yy, hv ? th.redInk() : th.ink());
				});
				p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
				y += 9;
			}
		}
		// the note in handwriting
		y += 4;
		String note = x.note.isEmpty() ? "write a few words about it…" : x.note;
		// ended at home: the stamp sits in the lower right corner, the writing keeps clear of it
		List<String> nl = Ink.wrap(note, hand, innerW() - (x.home ? 66 : 0));
		float ny = y;
		int hi = p.hits.size();
		p.hits.add(new Hit(x0, ny - 1, innerW(), Math.max(11, nl.size() * 11), () -> a.noteExpedition(x), "Write about it"));
		p.ops.add((g, th, hv) -> {
			for (int i = 0; i < nl.size() && ny + i * 11 < H - bottom - 4; i++)
				Ink.draw(g, nl.get(i), hand, x0, ny + i * 11, x.note.isEmpty() ? (hv ? th.redInk() : th.faded()) : th.blueInk());
		});
		p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
		// running: end it; ended at home: the stamp in the corner
		if (x.running()) {
			float ly = H - bottom - 11;
			String l = "end the expedition here";
			int w = Ink.width(l, it);
			int h2 = p.hits.size();
			p.hits.add(new Hit(x0, ly - 1, w, 11, () -> a.endExpedition(x), null));
			p.ops.add((g, th, hv) -> {
				Ink.draw(g, l, it, x0, ly, th.blueInk());
				Ink.underline(g, x0, ly + 9, w, Quad.alpha(th.blueInk(), hv ? 0.9f : 0.35f));
			});
			p.hoverOps.add(new int[] {h2, p.ops.size() - 1});
		} else if (x.home) {
			float sx = x0 + innerW() - 58, sy = H - bottom - 62;
			p.ops.add((g, th, hv) -> {
				if (a.stampHidden(x)) return;
				stamp(g, sx, sy, 60, 1f);
			});
		}
		p.used = H - bottom;
	}

	/** A ring of ink with a tick (a stamp), x/y its top left, size its width. */
	static void stampRing(DrawContext g, float x, float y, float size, int color) {
		float cx = x + size / 2, cy = y + size / 2, r = size / 2 - 1;
		for (int k = 0; k < 20; k++) {
			double a0 = k / 20.0 * Math.PI * 2, a1 = (k + 1) / 20.0 * Math.PI * 2;
			penLine(g, cx + (float) Math.cos(a0) * r, cy + (float) Math.sin(a0) * r, cx + (float) Math.cos(a1) * r, cy + (float) Math.sin(a1) * r,
				size / 14f, Quad.alpha(color, 0.85f));
		}
		penLine(g, cx - r * 0.45f, cy, cx - r * 0.1f, cy + r * 0.4f, size / 12f, color);
		penLine(g, cx - r * 0.1f, cy + r * 0.4f, cx + r * 0.5f, cy - r * 0.4f, size / 12f, color);
	}

	/** The red "Back home" stamp, a little turned. */
	static void stamp(DrawContext g, float x, float y, float size, float alpha) {
		var m = g.getMatrices();
		m.push();
		m.translate(x + size / 2, y + size / 2, 0);
		m.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees(-14));
		Quad.rect(g, Identifier.of("poxjournal", "textures/book/stamp.png"), -size / 2, -size / 2, size, size, Quad.alpha(0xFFFFFFFF, alpha * 0.92f));
		m.pop();
	}

	/** The expedition's way in ink: home (a little house), a tent for each night, the furthest point, north, scale. */
	private void routeMap(Page p, Expeditions.Expedition x, float bx, float by, float bw, float bh) {
		List<Integer> r = x.route;
		int minX = x.hx, maxX = x.hx, minZ = x.hz, maxZ = x.hz;
		for (int i = 0; i + 1 < r.size(); i += 2) {
			if (r.get(i) == Integer.MIN_VALUE) continue;
			minX = Math.min(minX, r.get(i));
			maxX = Math.max(maxX, r.get(i));
			minZ = Math.min(minZ, r.get(i + 1));
			maxZ = Math.max(maxZ, r.get(i + 1));
		}
		int spanX = Math.max(32, maxX - minX), spanZ = Math.max(32, maxZ - minZ);
		float sc = Math.min((bw - 20) / spanX, (bh - 28) / spanZ);
		float ox = bx + (bw - spanX * sc) / 2, oz = by + 10 + (bh - 24 - spanZ * sc) / 2;
		int fMinX = minX, fMinZ = minZ;
		int bar = niceBlocks(spanX / 4f);
		Style small = theme.small();
		long seed = x.id;
		List<Entry> es = x.entries();
		p.ops.add((g, th, hv) -> {
			int ink = Quad.alpha(th.ink(), 0.85f);
			// a faint frame like a map drawn in the book
			penLine(g, bx, by, bx + bw, by, 0.5f, Quad.alpha(th.faded(), 0.5f));
			penLine(g, bx, by + bh, bx + bw, by + bh, 0.5f, Quad.alpha(th.faded(), 0.5f));
			penLine(g, bx, by, bx, by + bh, 0.5f, Quad.alpha(th.faded(), 0.5f));
			penLine(g, bx + bw, by, bx + bw, by + bh, 0.5f, Quad.alpha(th.faded(), 0.5f));
			java.util.Random rnd = new java.util.Random(seed);
			float px0 = Float.NaN, pz0 = 0;
			// dotted: the way walked
			for (int i = 0; i + 1 < r.size(); i += 2) {
				if (r.get(i) == Integer.MIN_VALUE) {
					px0 = Float.NaN;
					continue;
				}
				float px1 = ox + (r.get(i) - fMinX) * sc + (rnd.nextFloat() - 0.5f) * 0.6f;
				float pz1 = oz + (r.get(i + 1) - fMinZ) * sc + (rnd.nextFloat() - 0.5f) * 0.6f;
				if (!Float.isNaN(px0)) penLine(g, px0, pz0, px1, pz1, 0.9f, ink);
				px0 = px1;
				pz0 = pz1;
			}
			// home: a little house
			float hx = ox + (x.hx - fMinX) * sc, hz = oz + (x.hz - fMinZ) * sc;
			penLine(g, hx - 4, hz + 3, hx + 4, hz + 3, 0.9f, th.ink());
			penLine(g, hx - 4, hz + 3, hx - 4, hz - 1, 0.9f, th.ink());
			penLine(g, hx + 4, hz + 3, hx + 4, hz - 1, 0.9f, th.ink());
			penLine(g, hx - 5.5f, hz - 0.5f, hx, hz - 5, 0.9f, th.ink());
			penLine(g, hx + 5.5f, hz - 0.5f, hx, hz - 5, 0.9f, th.ink());
			Ink.draw(g, "home", small, hx + 6, hz - 2, th.faded());
			// the nights: tents
			int no = 0;
			for (int i = 0; i + 1 < x.nights.size(); i += 2) {
				float tx = ox + (x.nights.get(i) - fMinX) * sc, tz = oz + (x.nights.get(i + 1) - fMinZ) * sc;
				int tc = 0xFF2F5130;
				penLine(g, tx - 4, tz + 3, tx, tz - 4, 0.9f, tc);
				penLine(g, tx + 4, tz + 3, tx, tz - 4, 0.9f, tc);
				penLine(g, tx - 4.5f, tz + 3, tx + 4.5f, tz + 3, 0.8f, tc);
				penLine(g, tx, tz - 4, tx, tz + 3, 0.6f, tc);
				no++;
				Ink.draw(g, String.valueOf(no), small, tx + 5, tz - 5, Quad.alpha(tc, 0.9f));
			}
			// the end of the way: a flag (on the road: a cross where the player is)
			int n = r.size();
			int ex = -1;
			for (int i = n - 2; i >= 0; i -= 2) if (r.get(i) != Integer.MIN_VALUE) { ex = i; break; }
			if (ex >= 0 && n > 2) {
				float fx = ox + (r.get(ex) - fMinX) * sc, fz = oz + (r.get(ex + 1) - fMinZ) * sc;
				if (x.running()) {
					penLine(g, fx - 3, fz - 3, fx + 3, fz + 3, 1.1f, th.redInk());
					penLine(g, fx + 3, fz - 3, fx - 3, fz + 3, 1.1f, th.redInk());
				}
			}
			// the furthest point: a flag
			float best = -1, fx = 0, fz = 0;
			for (int i = 0; i + 1 < r.size(); i += 2) {
				if (r.get(i) == Integer.MIN_VALUE) continue;
				float d = (float) Math.hypot(r.get(i) - x.hx, r.get(i + 1) - x.hz);
				if (d > best) {
					best = d;
					fx = ox + (r.get(i) - fMinX) * sc;
					fz = oz + (r.get(i + 1) - fMinZ) * sc;
				}
			}
			if (best > 20) {
				penLine(g, fx, fz + 3, fx, fz - 8, 0.9f, th.ink());
				Quad.fill(g, fx, fz - 8, fx + 6, fz - 6.5f, fx + 6, fz - 5.5f, fx, fz - 4, th.redInk());
			}
			// what happened on the way, as the kinds' signs
			for (Entry e : es) {
				if (!e.hasPos() || !x.dim.equals(e.dim) || isFirst(e)) continue;
				if (e.x < fMinX - 8 || e.x > fMinX + spanX + 8 || e.z < fMinZ - 8 || e.z > fMinZ + spanZ + 8) continue;
				float ex1 = ox + (e.x - fMinX) * sc, ez1 = oz + (e.z - fMinZ) * sc;
				symbol(g, th, symbol(e.kind()), ex1 - 3, ez1 - 3, 6, ink(e.kind()));
			}
			// north and scale
			Ink.draw(g, "N", small, bx + bw - 9, by + 4, th.faded());
			penLine(g, bx + bw - 6.5f, by + 13, bx + bw - 6.5f, by + 20, 0.7f, th.faded());
			float bl = bar * sc, sy = by + bh - 7;
			penLine(g, bx + 5, sy, bx + 5 + bl, sy, 0.8f, th.faded());
			penLine(g, bx + 5, sy - 2, bx + 5, sy + 2, 0.7f, th.faded());
			penLine(g, bx + 5 + bl, sy - 2, bx + 5 + bl, sy + 2, 0.7f, th.faded());
			Ink.draw(g, bar + " blocks", small, bx + 9 + bl, sy - 4, th.faded());
		});
	}

	// ------------------------------------------------------------------ the atlas

	private void atlas(Actions a) {
		List<Atlas.Piece> list = Store.loaded() ? new ArrayList<>(Store.data().atlas) : new ArrayList<>();
		sectionHead("Atlas", "atlas", "Atlas", list.isEmpty() ? "pieces of the map, cut out and glued in"
			: list.size() + (list.size() == 1 ? " piece of the map" : " pieces of the map") + " - a click turns to one");
		String key = "atlas", cont = "Atlas (continued)";
		Style body = theme.body(), small = theme.small();
		for (int i = 0; i < list.size(); i++) {
			Atlas.Piece pc = list.get(i);
			room(21, cont, null, key);
			Page p = page();
			float xx = px(), yy = y;
			y += 21;
			String t = Ink.trim(pc.title(), body, innerW() - 20);
			String sub = shortDate(pc.time) + " · " + Names.dimension(pc.dim) + " · " + pc.blocksWide() + " blocks wide · " + pc.marks.size()
				+ (pc.marks.size() == 1 ? " place" : " places");
			int no = i + 1;
			int hi = p.hits.size();
			p.hits.add(new Hit(xx - 2, yy - 1, innerW() + 4, 20, () -> a.turnTo("atlas:" + pc.id), "Turn to it"));
			p.ops.add((g, th, hv) -> {
				Ink.draw(g, romanNum(no) + ".", theme.italic(), xx, yy, th.faded());
				Ink.draw(g, t, body, xx + 18, yy, hv ? th.redInk() : th.ink());
				Ink.draw(g, Ink.trim(sub, small, innerW() - 20), small, xx + 18, yy + 10, th.faded());
			});
			p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
		}
		if (list.isEmpty()) {
			boolean map = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("poxmap");
			lines(map ? "Open the map (PoxMap), right click on it and choose \"Cut out for the journal\": mark the piece you want, "
				+ "and it is cut out and glued in here with the places on it."
				: "A map mod that can cut out pieces (PoxMap) glues them in here.", theme.italic(), 1, key, cont, 10);
		}
		for (int i = 0; i < list.size(); i++) piece(a, list.get(i), i + 1);
	}

	/** One piece: glued onto the left page with its numbers, what is on it on the right. */
	private void piece(Actions a, Atlas.Piece pc, int no) {
		newSpread("Atlas " + romanNum(no), "atlas:" + pc.id, null);
		cur.section = "atlas";
		Style it = theme.italic(), body = theme.body(), small = theme.small(), hand = theme.hand();
		float[] r = pieceRect(pc);
		{
			Page p = cur.left;
			p.ops.add((g, th, hv) -> {
				if (a.pieceHidden(pc)) return;
				drawPiece(g, pc, r[0], r[1], r[2], r[3], 1f, true);
			});
			String cap = pc.caption.isEmpty() ? "write a caption…" : pc.caption;
			float cy = r[1] + r[3] + 12;
			String c2 = Ink.trim(cap, hand, innerW());
			int hi = p.hits.size();
			p.hits.add(new Hit(leftX(), cy - 1, innerW(), 12, () -> a.captionPiece(pc), "Write a caption"));
			p.ops.add((g, th, hv) -> {
				if (a.pieceHidden(pc)) return;
				Ink.draw(g, c2, hand, leftX() + (innerW() - Ink.width(c2, hand)) / 2f, cy, pc.caption.isEmpty() ? (hv ? th.redInk() : th.faded()) : th.blueInk());
			});
			p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
			p.used = H - bottom;
		}
		onRight = true;
		y = top;
		Page p = cur.right;
		float x0 = rightX();
		p.ops.add((g, th, hv) -> {
			Ink.draw(g, "On this piece", it, x0, top, th.redInk());
			Ink.underline(g, x0, top + 10, innerW(), Quad.alpha(th.faded(), 0.6f));
		});
		y = top + 16;
		if (pc.marks.isEmpty()) {
			float yy = y;
			p.ops.add((g, th, hv) -> Ink.draw(g, "No marked places on it.", it, x0, yy, th.faded()));
			y += 11;
		}
		for (int i = 0; i < pc.marks.size(); i++) {
			Atlas.Mark mk = pc.marks.get(i);
			float yy = y;
			String n = String.valueOf(i + 1);
			String t = Ink.trim(mk.label.isEmpty() ? "a place" : mk.label, body, innerW() - 60);
			String c = mk.x + " " + mk.z;
			p.ops.add((g, th, hv) -> {
				numberDot(g, x0 + 4, yy + 4, n, th);
				Ink.draw(g, t, body, x0 + 12, yy, th.ink());
				Ink.draw(g, c, small, x0 + innerW() - Ink.width(c, small), yy + 1, th.faded());
			});
			y += 11;
		}
		y += 6;
		String where = Names.dimension(pc.dim) + " · from " + pc.x0 + " " + pc.z0 + " to " + pc.x1 + " " + pc.z1;
		lines(where, small, 1, "atlas:" + pc.id, null, 9);
		lines("Cut out on " + shortDate(pc.time) + ", " + pc.blocksWide() + " blocks wide.", small, 1, "atlas:" + pc.id, null, 9);
		y += 6;
		linkIn("write a caption", () -> a.captionPiece(pc), "atlas:" + pc.id, null);
		if (dev.pox.poxjournal.core.PoxMapMarks.canShow()) linkIn("show it on the map", () -> a.showPiece(pc), "atlas:" + pc.id, null);
		linkIn("take it out of the book", () -> a.removePiece(pc), "atlas:" + pc.id, null);
		p.used = H - bottom;
	}

	/** Where the piece lies on the left page (x, y, w, h in page units). */
	float[] pieceRect(Atlas.Piece pc) {
		float maxW = innerW() - 8, maxH = H - top - bottom - 40;
		float asp = pc.h <= 0 ? 1 : pc.w / (float) pc.h;
		float w = maxW, h = w / asp;
		if (h > maxH) {
			h = maxH;
			w = h * asp;
		}
		return new float[] {leftX() + (innerW() - w) / 2f, top + 8, w, h};
	}

	static void numberDot(DrawContext g, float cx, float cy, String n, Theme th) {
		Quad.fill(g, cx - 4, cy - 4, cx + 4, cy - 4, cx + 4, cy + 4, cx - 4, cy + 4, 0x00000000);
		for (int k = 0; k < 10; k++) {
			double a0 = k / 10.0 * Math.PI * 2, a1 = (k + 1) / 10.0 * Math.PI * 2;
			penLine(g, cx + (float) Math.cos(a0) * 4, cy + (float) Math.sin(a0) * 4, cx + (float) Math.cos(a1) * 4, cy + (float) Math.sin(a1) * 4, 0.7f, th.redInk());
		}
		Style sm = th.small();
		Ink.draw(g, n, sm, cx - Ink.width(n, sm) / 2f, cy - 3.5f, th.redInk());
	}

	/** The glued piece: shadow, the picture, a cut edge, tape on two corners and the numbered places. */
	static void drawPiece(DrawContext g, Atlas.Piece pc, float x, float y, float w, float h, float alpha, boolean tape) {
		Identifier tex = Atlas.texture(pc);
		var m = g.getMatrices();
		m.push();
		m.translate(x + w / 2, y + h / 2, 0);
		m.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees(pc.tilt));
		m.translate(-w / 2, -h / 2, 0);
		Quad.fill(g, 1.5f, 2, w + 1.5f, 2, w + 1.5f, h + 2, 1.5f, h + 2, Quad.alpha(0x40000000, alpha));
		if (tex != null) Quad.rect(g, tex, 0, 0, w, h, Quad.alpha(0xFFFFFFFF, alpha));
		else Quad.fill(g, 0, 0, w, 0, w, h, 0, h, Quad.alpha(0x30000000, alpha));
		// the scissors' edge: a thin uneven dark line round it
		java.util.Random rnd = new java.util.Random(pc.id);
		int edge = Quad.alpha(0x99402A14, alpha);
		float step = 6;
		for (float t = 0; t < w; t += step) {
			penLine(g, t, (rnd.nextFloat() - 0.5f) * 0.6f, Math.min(w, t + step), (rnd.nextFloat() - 0.5f) * 0.6f, 0.6f, edge);
			penLine(g, t, h + (rnd.nextFloat() - 0.5f) * 0.6f, Math.min(w, t + step), h + (rnd.nextFloat() - 0.5f) * 0.6f, 0.6f, edge);
		}
		for (float t = 0; t < h; t += step) {
			penLine(g, (rnd.nextFloat() - 0.5f) * 0.6f, t, (rnd.nextFloat() - 0.5f) * 0.6f, Math.min(h, t + step), 0.6f, edge);
			penLine(g, w + (rnd.nextFloat() - 0.5f) * 0.6f, t, w + (rnd.nextFloat() - 0.5f) * 0.6f, Math.min(h, t + step), 0.6f, edge);
		}
		// the places on it
		Theme th = Theme.of(Config.get().theme);
		for (int i = 0; i < pc.marks.size(); i++) {
			Atlas.Mark mk = pc.marks.get(i);
			float u = (mk.x - pc.x0) / (float) Math.max(1, pc.x1 - pc.x0), v = (mk.z - pc.z0) / (float) Math.max(1, pc.z1 - pc.z0);
			if (u < 0 || v < 0 || u > 1 || v > 1) continue;
			numberDot(g, u * w, v * h, String.valueOf(i + 1), th);
		}
		m.pop();
		if (tape) tapes(g, pc, x, y, w, h, 2, alpha);
	}

	/** n strips of tape over the corners (1: only the first). */
	static void tapes(DrawContext g, Atlas.Piece pc, float x, float y, float w, float h, int n, float alpha) {
		Identifier t = Identifier.of("poxjournal", "textures/book/tape.png");
		var m = g.getMatrices();
		float tw = Math.max(22, w * 0.18f), th = tw / 3f;
		float[][] at = {{x + 2, y + 2, -38}, {x + w - 2, y + h - 2, -38}};
		for (int i = 0; i < Math.min(n, at.length); i++) {
			m.push();
			m.translate(at[i][0], at[i][1], 0);
			m.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotationDegrees(at[i][2] + pc.tilt));
			Quad.rect(g, t, -tw / 2, -th / 2, tw, th, Quad.alpha(0xFFFFFFFF, alpha));
			m.pop();
		}
	}

	// ------------------------------------------------------------------ the Pokédex (Cobblemon)

	private void pokedex(Actions a) {
		List<Map.Entry<String, Dex.Info>> all = Dex.sorted();
		int caught = 0;
		for (var e : all) if (e.getValue().caught > 0) caught++;
		int total = Dex.total();
		String key = "pokemon", cont = "Pokédex (continued)";
		{
			room(24, cont, null, key);
			float x = px(), yy = y + 2;
			int c0 = caught, s0 = all.size();
			Style it = theme.italic(), small = theme.small();
			page().ops.add((g, th, hv) -> {
				Ink.draw(g, "Pokédex", it, x, yy, th.redInk());
				String l = s0 + " met · " + c0 + " caught" + (total > 0 ? " · of " + total : "");
				Ink.draw(g, l, small, x + innerW() - Ink.width(l, small), yy + 1, th.faded());
				// progress: met (light) and caught (dark)
				float bw = innerW(), by = yy + 12;
				Quad.fill(g, x, by, x + bw, by, x + bw, by + 4, x, by + 4, Quad.alpha(th.faded(), 0.15f));
				if (total > 0) {
					float m0 = bw * Math.min(1, s0 / (float) total), m1 = bw * Math.min(1, c0 / (float) total);
					Quad.fill(g, x, by, x + m0, by, x + m0, by + 4, x, by + 4, Quad.alpha(th.blueInk(), 0.35f));
					Quad.fill(g, x, by, x + m1, by, x + m1, by + 4, x, by + 4, Quad.alpha(th.redInk(), 0.75f));
				}
			});
			y += 24;
		}
		if (all.isEmpty()) {
			lines("Every Pokémon you meet gets a cell here; the ones you catch get a stamp.", theme.italic(), 1, key, cont, 10);
			y += 6;
			return;
		}
		int cols = 5;
		float gap = 3, cw = (innerW() - gap * (cols - 1)) / cols, chh = cw + 8;
		Style small = theme.small();
		int col = 0;
		for (var en : all) {
			if (col == 0) room(chh + gap, cont, null, key);
			Page p = page();
			String id = en.getKey();
			Dex.Info i = en.getValue();
			float cx = px() + col * (cw + gap), cy = y;
			String no = i.no > 0 ? "#" + String.format(Locale.ROOT, "%03d", i.no) : "#?";
			String name = Ink.trim(i.name.isEmpty() ? id : i.name, small, (int) cw - 2);
			int hi = p.hits.size();
			p.hits.add(new Hit(cx, cy, cw, chh, () -> a.openSpecies(id), i.name));
			p.ops.add((g, th, hv) -> {
				int line = Quad.alpha(th.ink(), hv ? 0.8f : 0.35f);
				penLine(g, cx, cy, cx + cw, cy, 0.5f, line);
				penLine(g, cx, cy + chh, cx + cw, cy + chh, 0.5f, line);
				penLine(g, cx, cy, cx, cy + chh, 0.5f, line);
				penLine(g, cx + cw, cy, cx + cw, cy + chh, 0.5f, line);
				Ink.draw(g, no, small, cx + 2, cy + 1.5f, th.faded());
				Ink.draw(g, name, small, cx + (cw - Ink.width(name, small)) / 2f, cy + chh - 9, i.caught > 0 ? th.ink() : th.faded());
				float rr = Math.min(cw, chh) * 0.22f, ry0 = cy + chh * 0.5f;
				if (i.caught > 0) stampRing(g, cx + cw / 2f - rr, ry0 - rr, rr * 2, th.redInk());
				else {
					String sn = "seen";
					Ink.draw(g, sn, theme.italic(), cx + (cw - Ink.width(sn, theme.italic())) / 2f, ry0 - 4.5f, Quad.alpha(th.faded(), 0.8f));
				}
				if (i.shiny) sticker(g, th, "star", cx + cw - 5, cy + 5, 7, 0);
			});
			p.hoverOps.add(new int[] {hi, p.ops.size() - 1});
			col++;
			if (col == cols) {
				col = 0;
				y += chh + gap;
			}
		}
		if (col > 0) y += chh + gap;
		y += 6;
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
