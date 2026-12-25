package dev.pox.poxmon.screen;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.cobble.SpeciesList;
import dev.pox.poxmon.pc.Models;
import dev.pox.poxmon.track.TradeLog;
import dev.pox.poxmon.track.WonderTrade;
import dev.pox.poxmon.track.WonderTrade.Line;
import dev.pox.poxmon.track.WonderTrade.PoolEntry;
import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Comp;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.TextBox;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.glfw.GLFW;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Wonder Trade window (1.30.0, owner 2026-12-24: "a list of which Pokemon lie in the Wonder Trade now, with the name,
 * the sender and a picture"; his pick: a window of its own, opened by a key). The pool as the server's lines tell it:
 * only shiny, legendary and mythical ones get a line, so only those are listed. On top: the timer, the last hour and
 * the server's own count.
 * <p>
 * 1.31.0 (owner 2026-12-25): a search for Pokemon (and players), the same Pokemon twice in the pool shows as one row
 * with "x2", entries that may be gone stand apart, and a History tab with every Pokemon put in and taken out. PoxMon
 * Dev adds a column of its own on the right.
 */
public final class WonderTradeScreen extends Base {
	/** PoxMon Dev puts its own column here; null in the normal build. */
	public static Supplier<Comp> devColumn;

	/** Kept while the game runs: search, tab (0 pool, 1 history), history filter (0 all, 1 put in, 2 taken). */
	private static String query = "";
	private static int tab, filter;

	private TextBox search;

	public WonderTradeScreen(Screen parent) {
		super(parent, Icon.SWAP, "Wonder Trade");
	}

	/** The search as typed (lower case, trimmed); also for PoxMon Dev's column. */
	public static String query() {
		return query.trim().toLowerCase(Locale.ROOT);
	}

	/** Does a name match the search? */
	public static boolean matches(String s) {
		String q = query();
		return q.isEmpty() || s != null && s.toLowerCase(Locale.ROOT).contains(q);
	}

	@Override
	protected void build() {
		titleBar();
		int top = TITLE_H + 6, bottom = height - STATUS_H - 6;
		Comp dev = devColumn == null ? null : devColumn.get();
		int w = width - 16, gap = 8;
		int mainW = dev == null ? Math.min(w, 580) : Math.max(260, (w - gap) * 11 / 20);
		int px = dev == null ? (width - mainW) / 2 : 8;
		int infoW = dev == null ? mainW : w;
		root.add(new Info()).bounds(px, top, infoW, 30);

		int ty = top + 36;
		int tabsW = 166;
		int sw = Math.max(80, mainW - tabsW - 6);
		search = root.add(new TextBox(this, query, 40).placeholder("Search Pokemon or player")
			.onChange(t -> query = t)).bounds(px, ty, sw, 16);
		search.tip("Finds Pokemon and players in every list here  [Ctrl+F]");
		int bx = px + sw + 6;
		root.add(new Button("In the pool", () -> setTab(0)).activeWhen(() -> tab == 0)
			.tip("What lies in the pool now, as far as the server's lines tell")).bounds(bx, ty, 82, 16);
		root.add(new Button("History", () -> setTab(1)).activeWhen(() -> tab == 1)
			.tip("Every Pokemon put in and taken out, newest first")).bounds(bx + 84, ty, 82, 16);
		int ly = ty + 22;
		root.add(tab == 0 ? new PoolList() : new HistoryList()).bounds(px, ly, mainW, bottom - ly);
		if (dev != null) root.add(dev).bounds(px + mainW + gap, ty, w - mainW - gap, bottom - ty);
	}

	private void setTab(int t) {
		if (tab == t) return;
		tab = t;
		rebuild();
	}

	@Override
	protected boolean onKey(int key, int scan, int mods) {
		if (key == GLFW.GLFW_KEY_F && (mods & GLFW.GLFW_MOD_CONTROL) != 0 && search != null) {
			search.focus();
			return true;
		}
		return false;
	}

	@Override
	protected String status() {
		return "Only shiny, legendary and mythical Pokemon show up: the server writes no line for the others.";
	}

	// ------------------------------------------------------------------ shared helpers (also for PoxMon Dev)

	/** "just now", "5 min ago", "2 h 5 min ago", "3 d 4 h ago". */
	public static String ago(long ms) {
		long s = Math.max(0, ms) / 1000;
		if (s < 60) return "just now";
		return length(ms) + " ago";
	}

	/** "5 min", "2 h 5 min", "3 d 4 h" (under a minute: "1 min"). */
	public static String length(long ms) {
		long m = Math.max(1, Math.max(0, ms) / 60_000);
		if (m < 60) return m + " min";
		long h = m / 60;
		if (h < 24) return h + " h " + (m % 60) + " min";
		return h / 24 + " d " + h % 24 + " h";
	}

	/** "7:41", "1:02:03" (a gap between two times). */
	public static String span(long ms) {
		long s = Math.max(0, ms) / 1000;
		if (s >= 3600) return String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
		return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
	}

	private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
	private static final DateTimeFormatter DHM = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH);

	/** Clock time of a moment: "00:44" today, "24 Dec 23:58" before. */
	public static String clockAt(long ms) {
		var t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault());
		return t.toLocalDate().equals(LocalDate.now()) ? HM.format(t) : DHM.format(t);
	}

	/** The species' model (shiny when the sign says so) in a square; a "?" when the name is not a known species. */
	public static void picture(DrawContext g, String species, int signs, String key, int x, int y, int size) {
		SpeciesList.Entry e = SpeciesList.get(species);
		Set<String> aspects = (signs & WonderTrade.SHINY) != 0 ? Set.of("shiny") : Set.of();
		if (e == null || !Models.drawAspects(g, e.id(), aspects, key, x, y, size, 1.3f, 0, false, 0))
			Gfx.textCentered(g, "?", x + size / 2, y + size / 2 - 4, Theme.TEXT_MUTED);
	}

	/** Small coloured tags for the signs; returns the x after them. */
	public static int tags(DrawContext g, int signs, int x, int y) {
		if ((signs & WonderTrade.SHINY) != 0) x = tag(g, "SHINY", 0xFFF2C14E, x, y);
		if ((signs & WonderTrade.LEGENDARY) != 0) x = tag(g, "LEGENDARY", 0xFFB794F4, x, y);
		if ((signs & WonderTrade.MYTHICAL) != 0) x = tag(g, "MYTHICAL", 0xFFF687B3, x, y);
		return x;
	}

	/** A small framed tag; returns the x after it. */
	public static int tag(DrawContext g, String t, int color, int x, int y) {
		int w = Gfx.width(t) + 6;
		Gfx.box(g, x, y, w, 10, Theme.PANEL, color);
		Gfx.text(g, t, x + 3, y + 1, color);
		return x + w + 3;
	}

	/** The player's own name (to write "you"). */
	public static String me() {
		MinecraftClient mc = MinecraftClient.getInstance();
		return mc.getSession() != null ? mc.getSession().getUsername() : "";
	}

	/** A list that scrolls with the wheel; rows of the given height. */
	public abstract static class Scroller extends Comp {
		protected double scroll;

		protected abstract int contentHeight();

		protected int maxScroll(int viewH) {
			return Math.max(0, contentHeight() - viewH);
		}

		@Override
		public boolean interactive() {
			return true;
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			scroll = Math.max(0, Math.min(maxScroll(h - 16), scroll - amount * 30));
			return true;
		}

		/**
		 * Small choice buttons right in the header line (labels from the right edge); returns the x where they start.
		 * on: index of the chosen one.
		 */
		protected int chips(DrawContext g, String[] labels, int on, int mx, int my) {
			int bx = x + w;
			for (int i = labels.length - 1; i >= 0; i--) {
				int bw = Gfx.width(labels[i]) + 8;
				bx -= bw;
				boolean hover = mx >= bx && mx < bx + bw && my >= y && my < y + 12;
				Gfx.box(g, bx, y, bw, 12, i == on ? Theme.SELECTED : hover ? Theme.ROW_HOVER : Theme.PANEL, i == on ? Theme.ACCENT : Theme.PANEL_BORDER);
				Gfx.text(g, labels[i], bx + 4, y + 2, i == on ? Theme.WHITE : Theme.TEXT_DIM);
				bx -= 2;
			}
			return bx;
		}

		/** Which header button is at the mouse (-1: none). */
		protected int chipAt(String[] labels, double mx, double my) {
			if (my < y || my >= y + 12) return -1;
			int bx = x + w;
			for (int i = labels.length - 1; i >= 0; i--) {
				int bw = Gfx.width(labels[i]) + 8;
				bx -= bw;
				if (mx >= bx && mx < bx + bw) return i;
				bx -= 2;
			}
			return -1;
		}

		/** The list's name label (PoxUI's plate title), trimmed to end before the given x. */
		protected void head(DrawContext g, String text, int right) {
			Gfx.header(g, Gfx.trim(text.toUpperCase(Locale.ROOT), right - x - 10), x, y + 2, right - x);
		}

		/** Scroll bar on the right of the list area (y0 = top of the list area). */
		protected void bar(DrawContext g, int y0, int viewH) {
			int max = maxScroll(viewH);
			if (max <= 0) return;
			int th = Math.max(16, viewH * viewH / Math.max(1, contentHeight()));
			int ty = y0 + (int) Math.round((viewH - th) * (scroll / max));
			Gfx.fill(g, x + w - 3, y0, 3, viewH, Theme.PANEL);
			Gfx.fill(g, x + w - 3, ty, 3, th, Theme.ACCENT);
		}
	}

	// ------------------------------------------------------------------ parts

	/** Timer, the pool as known, the last hour and the server's count. */
	private static final class Info extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.PANEL, Theme.PANEL_BORDER);
			int cw = w / 4;
			Config c = Config.get();
			long now = WonderTrade.now();
			long left = WonderTrade.left();
			String timer = !c.wtTimer ? "Timer off" : left > 0 ? WonderTrade.clock(left) : "Ready";
			cell(g, x + 8, cw, "YOUR NEXT TRADE", timer, !c.wtTimer ? Theme.TEXT_MUTED : left > 0 ? Theme.WHITE : Theme.GOOD);
			int sure = 0, unsure = 0;
			for (PoolEntry p : WonderTrade.pool()) {
				if (WonderTrade.unsure(p)) unsure++;
				else sure++;
			}
			cell(g, x + 8 + cw, cw, "IN THE POOL", sure + (unsure > 0 ? "  \u00b7  " + unsure + " maybe gone" : ""), Theme.TEXT);
			int[] hour = TradeLog.since(WonderTrade.serverKey(), now - 3600_000L);
			cell(g, x + 8 + 2 * cw, cw, "LAST HOUR", hour[0] + " put in  \u00b7  " + hour[1] + " taken", Theme.TEXT);
			long[] sc = WonderTrade.serverCount();
			String count = sc[0] < 0 && sc[1] < 0 ? "not said yet" : Math.max(0, sc[0]) + " shiny, " + Math.max(0, sc[1]) + " legendary";
			cell(g, x + 8 + 3 * cw, cw, "SERVER'S COUNT", count, Theme.TEXT_DIM);
		}

		private void cell(DrawContext g, int cx, int cw, String label, String value, int color) {
			Gfx.text(g, Gfx.trim(label, cw - 12), cx, y + 5, Theme.TEXT_MUTED);
			Gfx.text(g, Gfx.trim(value, cw - 12), cx, y + 17, color);
		}

		@Override
		public String tooltipAt(double mx, double my) {
			int cw = w / 4;
			if (mx >= x + 3 * cw) {
				long[] sc = WonderTrade.serverCount();
				return "What the server says every 10 minutes" + (sc[2] > 0 ? " (last: " + ago(WonderTrade.now() - sc[2]) + ")" : "")
					+ ".\nIt differs between the server's worlds and does not\nfollow the lines, so it is only shown, not used.";
			}
			if (mx >= x + cw && mx < x + 2 * cw)
				return "Maybe gone: seen before you were away from the server,\nor in for over " + Config.get().wtUnsureMin
					+ " minutes (PoxMon settings): the server\ntakes some out without writing a line.";
			return null;
		}
	}

	/**
	 * What lies in the pool: one row per Pokemon (the same one twice: one row with "x2" and both senders), newest first;
	 * those that may be gone apart below.
	 */
	private static final class PoolList extends Scroller {
		static final int ROW = 36, DIVIDER = 22;

		private record Group(String species, int signs, List<PoolEntry> items, boolean unsure) {
			long newest() {
				return items.get(items.size() - 1).at;
			}
		}

		/** A row: a group, or the "maybe gone" divider (group null). */
		private record Row(Group group, int y, int h) {}

		private final List<Row> rows = new ArrayList<>();
		private int total, shown, all;

		private void lay() {
			rows.clear();
			List<PoolEntry> pool = WonderTrade.pool();
			all = pool.size();
			Map<String, Group> sure = new LinkedHashMap<>(), unsure = new LinkedHashMap<>();
			shown = 0;
			for (PoolEntry p : pool) {
				if (!matches(p.species) && !matches(p.sender)) continue;
				shown++;
				boolean u = WonderTrade.unsure(p);
				Map<String, Group> m = u ? unsure : sure;
				m.computeIfAbsent(p.species.toLowerCase(Locale.ROOT) + "|" + p.signs, k -> new Group(p.species, p.signs, new ArrayList<>(), u)).items().add(p);
			}
			int yy = 0;
			List<Group> a = new ArrayList<>(sure.values()), b = new ArrayList<>(unsure.values());
			a.sort((p, q) -> Long.compare(q.newest(), p.newest()));
			b.sort((p, q) -> Long.compare(q.newest(), p.newest()));
			for (Group gr : a) {
				rows.add(new Row(gr, yy, ROW));
				yy += ROW + 2;
			}
			if (!b.isEmpty()) {
				rows.add(new Row(null, yy, DIVIDER));
				yy += DIVIDER;
				for (Group gr : b) {
					rows.add(new Row(gr, yy, ROW));
					yy += ROW + 2;
				}
			}
			total = yy;
		}

		@Override
		protected int contentHeight() {
			return total;
		}

		private Row at(double mx, double my) {
			int y0 = y + 16;
			if (mx < x || mx >= x + w - 4 || my < y0 || my >= y + h) return null;
			double ly = my - y0 + scroll;
			for (Row r : rows) if (ly >= r.y && ly < r.y + r.h) return r;
			return null;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			Row r = at(mx, my);
			if (r == null) return null;
			long now = WonderTrade.now();
			if (r.group == null)
				return "Seen before you were away from the server, or in for over\n" + Config.get().wtUnsureMin
					+ " minutes: they may have been taken without a line.";
			if (r.group.items.size() < 2) return null;
			StringBuilder b = new StringBuilder(r.group.items.size() + " in the pool:");
			String me = me();
			for (int i = r.group.items.size() - 1; i >= 0; i--) {
				PoolEntry p = r.group.items.get(i);
				b.append("\n").append(p.sender.equalsIgnoreCase(me) ? "you" : p.sender).append("  \u00b7  in for ").append(length(now - p.at));
			}
			b.append("\nWhen one is taken, the line does not say which one.");
			return b.toString();
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			lay();
			String q = query();
			head(g, q.isEmpty() ? "IN THE POOL" : "IN THE POOL  \u00b7  " + shown + " of " + all + " match", x + w);
			int y0 = y + 16, viewH = h - 16;
			scroll = Math.max(0, Math.min(maxScroll(viewH), scroll));
			if (!Config.get().wtPool) {
				Gfx.text(g, Gfx.trim("The pool list is switched off in PoxMon's settings.", w - 8), x + 4, y0 + 6, Theme.TEXT_MUTED);
				return;
			}
			if (rows.isEmpty()) {
				if (!q.isEmpty()) {
					Gfx.text(g, Gfx.trim("No Pokemon or sender matches \"" + query.trim() + "\".", w - 8), x + 4, y0 + 6, Theme.TEXT_MUTED);
					return;
				}
				Gfx.text(g, Gfx.trim("Nothing seen yet. The list fills when the server writes", w - 8), x + 4, y0 + 6, Theme.TEXT_MUTED);
				Gfx.text(g, Gfx.trim("that someone added a shiny, legendary or mythical Pokemon.", w - 8), x + 4, y0 + 18, Theme.TEXT_MUTED);
				return;
			}
			String me = me();
			long now = WonderTrade.now(), back = WonderTrade.backSince();
			Row hover = at(mx, my);
			g.enableScissor(x, y0, x + w, y0 + viewH);
			for (Row r : rows) {
				int ry = (int) Math.round(y0 + r.y - scroll);
				if (ry + r.h < y0 || ry > y0 + viewH) continue;
				if (r.group == null) {
					Gfx.header(g, "MAYBE GONE", x, ry + 8, w - 5);
					continue;
				}
				Group gr = r.group;
				PoolEntry newest = gr.items.get(gr.items.size() - 1);
				boolean shiny = (gr.signs & WonderTrade.SHINY) != 0;
				int border = gr.unsure ? Theme.PANEL_BORDER : shiny ? 0xFF8A6D1F : Theme.PANEL_BORDER;
				Gfx.box(g, x, ry, w - 5, ROW, r == hover ? Theme.ROW_HOVER : gr.unsure ? Theme.INPUT_BG : Theme.PANEL, border);
				picture(g, gr.species, gr.signs, "wtpool:" + gr.species + gr.signs, x + 3, ry + 2, ROW - 4);
				int tx = x + ROW + 4, nameMax = w - ROW - 150;
				Gfx.text(g, Gfx.trim(gr.species, nameMax), tx, ry + 6, gr.unsure ? Theme.TEXT_DIM : Theme.WHITE);
				int ax = tags(g, gr.signs, tx + Math.min(Gfx.width(gr.species), nameMax) + 6, ry + 5);
				if (gr.items.size() > 1) tag(g, "\u00d7" + gr.items.size(), Theme.ACCENT_LIGHT, ax, ry + 5);
				// senders
				StringBuilder from = new StringBuilder("from ");
				for (int i = gr.items.size() - 1; i >= 0; i--) {
					PoolEntry p = gr.items.get(i);
					if (i < gr.items.size() - 1) from.append(", ");
					from.append(p.sender.equalsIgnoreCase(me) ? "you" : p.sender);
					if (gr.items.size() > 1) from.append(" (").append(length(now - p.at)).append(")");
				}
				Gfx.text(g, Gfx.trim(from.toString(), w - ROW - 130), tx, ry + 21, Theme.TEXT_DIM);
				String right;
				if (gr.unsure) right = newest.at < back ? "before you were away" : "in for " + length(now - newest.at);
				else right = gr.items.size() > 1 ? "newest " + ago(now - newest.at) : "in for " + length(now - newest.at);
				Gfx.textRight(g, right, x + w - 12, ry + 21, Theme.TEXT_MUTED);
			}
			g.disableScissor();
			bar(g, y0, viewH);
		}
	}

	/** Every Pokemon put in and taken out (newest first), with who, when, and how long a taken one was in. */
	private static final class HistoryList extends Scroller {
		static final int ROW = 28;
		static final String[] FILTERS = {"All", "Put in", "Taken"};

		@Override
		public boolean click(double mx, double my, int button) {
			int c = chipAt(FILTERS, mx, my);
			if (button == 0 && c >= 0 && c != filter) {
				filter = c;
				pressSound();
			}
			return true;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			int c = chipAt(FILTERS, mx, my);
			return c == 0 ? "Everything put in and taken out" : c == 1 ? "Only what was put in" : c == 2 ? "Only what was taken out" : null;
		}
		private List<Line> rows = List.of();
		private int version = -1, lastFilter = -1, all, putIn, taken;
		private String lastQuery;

		private void lay() {
			int v = TradeLog.version();
			String q = query();
			if (v == version && q.equals(lastQuery) && filter == lastFilter) return;
			version = v;
			lastQuery = q;
			lastFilter = filter;
			List<Line> ls = TradeLog.lines(WonderTrade.serverKey());
			all = ls.size();
			List<Line> out = new ArrayList<>();
			putIn = taken = 0;
			for (int i = ls.size() - 1; i >= 0; i--) {
				Line l = ls.get(i);
				if (!matches(l.species()) && !matches(l.player())) continue;
				if (l.added()) putIn++;
				else taken++;
				if (filter == 1 && !l.added() || filter == 2 && l.added()) continue;
				out.add(l);
			}
			rows = out;
		}

		@Override
		protected int contentHeight() {
			return rows.size() * (ROW + 2);
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			lay();
			int cx = chips(g, FILTERS, filter, mx, my);
			head(g, "HISTORY  \u00b7  " + putIn + " PUT IN  \u00b7  " + taken + " TAKEN" + (query().isEmpty() ? "" : "  (SEARCH)"), cx - 4);
			int y0 = y + 16, viewH = h - 16;
			scroll = Math.max(0, Math.min(maxScroll(viewH), scroll));
			if (!Config.get().wtPool) {
				Gfx.text(g, Gfx.trim("The pool list is switched off in PoxMon's settings.", w - 8), x + 4, y0 + 6, Theme.TEXT_MUTED);
				return;
			}
			if (rows.isEmpty()) {
				String t = all == 0 ? "Nothing seen yet. Every line of the server about the Wonder Trade comes here." : "Nothing matches.";
				Gfx.text(g, Gfx.trim(t, w - 8), x + 4, y0 + 6, Theme.TEXT_MUTED);
				return;
			}
			String me = me();
			long now = WonderTrade.now();
			g.enableScissor(x, y0, x + w, y0 + viewH);
			int first = (int) Math.max(0, scroll / (ROW + 2));
			for (int i = first; i < rows.size(); i++) {
				int ry = (int) Math.round(y0 + i * (ROW + 2) - scroll);
				if (ry > y0 + viewH) break;
				Line l = rows.get(i);
				boolean mine = l.player().equalsIgnoreCase(me);
				boolean hover = mx >= x && mx < x + w - 4 && my >= Math.max(ry, y0) && my < Math.min(ry + ROW, y0 + viewH);
				Gfx.box(g, x, ry, w - 5, ROW, hover ? Theme.ROW_HOVER : Theme.PANEL, mine ? Theme.ACCENT : Theme.PANEL_BORDER);
				Gfx.fill(g, x + 1, ry + 1, 2, ROW - 2, l.added() ? Theme.GOOD : Theme.CONFLICT);
				picture(g, l.species(), l.signs(), "wtlog:" + l.species() + l.signs(), x + 5, ry + 2, ROW - 4);
				int tx = x + ROW + 6, nameMax = w - ROW - 150;
				Gfx.text(g, Gfx.trim(l.species(), nameMax), tx, ry + 4, Theme.WHITE);
				tags(g, l.signs(), tx + Math.min(Gfx.width(l.species()), nameMax) + 6, ry + 3);
				Gfx.textRight(g, clockAt(l.at()), x + w - 12, ry + 4, Theme.TEXT_DIM);
				String who = mine ? "you" : l.player();
				String what = l.added() ? "put in by " + who : "taken by " + who + (l.inFor() > 0 ? "  \u00b7  was in " + length(l.inFor()) : "");
				Gfx.icon(g, l.added() ? Icon.PLUS : Icon.MINUS, tx, ry + 16, 9, Theme.TEXT_DIM, l.added() ? Theme.GOOD : Theme.CONFLICT);
				Gfx.text(g, Gfx.trim(what, w - ROW - 110), tx + 12, ry + 17, Theme.TEXT_DIM);
				Gfx.textRight(g, ago(now - l.at()), x + w - 12, ry + 17, Theme.TEXT_MUTED);
			}
			g.disableScissor();
			bar(g, y0, viewH);
		}
	}
}
