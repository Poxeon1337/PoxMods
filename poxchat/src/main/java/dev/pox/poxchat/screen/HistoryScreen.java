package dev.pox.poxchat.screen;

import dev.pox.poxchat.ChatLogic;
import dev.pox.poxchat.ChatTab;
import dev.pox.poxchat.Config;
import dev.pox.poxchat.History;
import dev.pox.poxchat.Line;
import dev.pox.poxchat.ui.Button;
import dev.pox.poxchat.ui.Comp;
import dev.pox.poxchat.ui.Gfx;
import dev.pox.poxchat.ui.Icon;
import dev.pox.poxchat.ui.KScreen;
import dev.pox.poxchat.ui.TextBox;
import dev.pox.poxchat.ui.Theme;
import dev.pox.poxchat.ui.TitleBar;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.OrderedText;
import net.minecraft.text.StringVisitable;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/** Searchable chat history of one server (newest first). Click a line to copy it. */
public class HistoryScreen extends KScreen {
	private static final int TITLE_H = 24, STATUS_H = 16, LIMIT = 5000;
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE dd.MM.yyyy", Locale.ENGLISH);

	private final Screen parent;
	private final List<Path> servers = History.servers();
	private int serverIndex;
	private String query = "", tabFilter = ChatTab.ALL;
	private boolean regex, onlyHidden;
	private volatile List<History.Entry> results = List.of();
	private volatile boolean searching;
	private volatile String error;
	private final AtomicInteger generation = new AtomicInteger();
	private TitleBar titleBar;
	private TextBox search;
	private Results list;
	private long copiedAt;

	public HistoryScreen(Screen parent) {
		this(parent, "");
	}

	/** Opens with a search already typed (the chat panel's "search the history" button). */
	public HistoryScreen(Screen parent, String query) {
		super("PoxChat - History");
		this.parent = parent;
		this.query = query == null ? "" : query;
	}

	@Override
	protected void init() {
		super.init();
		if (results.isEmpty() && !searching) runSearch();
	}

	@Override
	protected void build() {
		titleBar = new TitleBar(Icon.CHAT, "PoxChat", "Chat history");
		titleBar.bounds(0, 0, width, TITLE_H);
		int y = TITLE_H + 6, x = 8, w = width - 16;
		String srv = servers.isEmpty() ? "No history yet" : History.label(servers.get(serverIndex));
		Button server = root.add(new Button(Gfx.trim(srv, 150), () -> {
			if (servers.isEmpty()) return;
			serverIndex = (serverIndex + 1) % servers.size();
			rebuild();
			runSearch();
		}).withIcon(Icon.SERVER));
		server.tip("Server (click for the next one)\n" + servers.size() + " with a history");
		server.bounds(x, y, Math.min(170, w / 4), 18);
		int sx = x + server.w + 4;
		Button tab = root.add(new Button("Tab: " + tabFilter, () -> {
			List<String> names = new ArrayList<>();
			names.add(ChatTab.ALL);
			for (ChatTab t : Config.get().tabList) if (t.enabled) names.add(t.name);
			tabFilter = names.get((Math.max(0, names.indexOf(tabFilter)) + 1) % names.size());
			rebuild();
			runSearch();
		}).withIcon(Icon.FILTER));
		tab.tip("Only lines of this tab (click to change)");
		tab.bounds(sx, y, 90, 18);
		sx += 94;
		int toggles = 2 * 58 + 8;
		search = root.add(new TextBox(this, query, 200).placeholder("Search (text" + (regex ? " / regex" : "") + ")..."));
		search.onChange(v -> {
			query = v;
			runSearch();
		});
		search.bounds(sx, y + 1, Math.max(60, x + w - toggles - sx), 16);
		int tx = x + w - toggles + 4;
		root.add(new Button("Regex", () -> {
			regex = !regex;
			runSearch();
		}).activeWhen(() -> regex).tip("Search with a regular expression")).bounds(tx, y, 56, 18);
		root.add(new Button("Hidden", () -> {
			onlyHidden = !onlyHidden;
			runSearch();
		}).activeWhen(() -> onlyHidden).tip("Only lines your spam rules hid")).bounds(tx + 60, y, 56, 18);
		list = root.add(new Results());
		list.bounds(x, y + 24, w, height - STATUS_H - 6 - (y + 24));
		focusText(search);
	}

	private void runSearch() {
		int gen = generation.incrementAndGet();
		if (servers.isEmpty()) {
			results = List.of();
			return;
		}
		Path dir = servers.get(serverIndex);
		String q = query.strip();
		Predicate<String> text;
		error = null;
		if (q.isEmpty()) {
			text = s -> true;
		} else if (regex) {
			try {
				Pattern p = Pattern.compile(q, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
				text = s -> p.matcher(s).find();
			} catch (Exception e) {
				error = "Regex not valid";
				results = List.of();
				return;
			}
		} else {
			String low = q.toLowerCase(Locale.ROOT);
			text = s -> s.toLowerCase(Locale.ROOT).contains(low);
		}
		ChatTab tab = ChatLogic.tab(tabFilter);
		boolean hiddenOnly = onlyHidden;
		Predicate<String> fText = text;
		Predicate<History.Entry> filter = e -> (!hiddenOnly || e.hidden) && fText.test(e.plain)
			&& (tab == null || tab.matches(ChatLogic.analyze(e.plain)));
		searching = true;
		Thread t = new Thread(() -> {
			List<History.Entry> found = History.search(dir, filter, LIMIT, () -> generation.get() != gen);
			if (generation.get() == gen) {
				results = found;
				searching = false;
				if (list != null) list.scroll = 0;
			}
		}, "PoxChat history search");
		t.setDaemon(true);
		t.start();
	}

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		Gfx.fill(g, 0, 0, width, TITLE_H, Theme.BG);
		titleBar.render(g, mx, my, delta);
		int sy = height - STATUS_H;
		Gfx.fill(g, 0, sy, width, STATUS_H, Theme.PANEL);
		Gfx.fill(g, 0, sy, width, 1, Theme.PANEL_BORDER);
		List<History.Entry> r = results;
		String s = error != null ? error : searching ? "Searching..." : r.isEmpty() ? "Nothing found"
			: r.size() >= LIMIT ? "First " + LIMIT + " lines (newest first) - search to narrow down" : r.size() + (r.size() == 1 ? " line" : " lines");
		if (System.currentTimeMillis() - copiedAt < 1500) s = "Copied to the clipboard";
		Gfx.text(g, Gfx.trim(s, width / 2), 8, sy + 4, error != null ? Theme.DANGER : Theme.TEXT_MUTED);
		Gfx.textRight(g, "Click: copy line   Esc: back", width - 8, sy + 4, Theme.TEXT_MUTED);
	}

	@Override
	public void close() {
		generation.incrementAndGet();
		client.setScreen(parent);
	}

	/** The result lines with time and day separators, drawn with their own colours / fonts. */
	private class Results extends Comp {
		static final int ROW = 11;
		double scroll;

		private List<Object> rows() {
			List<Object> out = new ArrayList<>();
			LocalDate last = null;
			for (History.Entry e : results) {
				LocalDate d = LocalDate.ofInstant(Instant.ofEpochMilli(e.time), ZoneId.systemDefault());
				if (!d.equals(last)) {
					out.add(d);
					last = d;
				}
				out.add(e);
			}
			return out;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.PANEL, Theme.PANEL_BORDER);
			List<Object> rows = rows();
			int inner = h - 4, content = rows.size() * ROW;
			scroll = Math.max(0, Math.min(scroll, Math.max(0, content - inner)));
			g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
			int first = (int) (scroll / ROW);
			for (int i = first; i < rows.size(); i++) {
				int ry = y + 2 + i * ROW - (int) scroll;
				if (ry > y + h) break;
				Object o = rows.get(i);
				if (o instanceof LocalDate d) {
					Gfx.text(g, DAY.format(d).toUpperCase(Locale.ENGLISH), x + 6, ry + 2, Theme.TEXT_MUTED);
					Gfx.fill(g, x + 6 + Gfx.width(DAY.format(d).toUpperCase(Locale.ENGLISH)) + 6, ry + 6, w - 120, 1, Theme.PANEL_BORDER);
					continue;
				}
				History.Entry e = (History.Entry) o;
				boolean hover = mx >= x && mx < x + w && my >= ry && my < ry + ROW && my >= y && my < y + h;
				if (hover) Gfx.fill(g, x + 1, ry, w - 2, ROW, Theme.ROW_HOVER);
				String time = TIME.format(Instant.ofEpochMilli(e.time).atZone(ZoneId.systemDefault()));
				Gfx.text(g, time, x + 6, ry + 2, e.hidden ? Theme.TEXT_MUTED : Theme.TEXT_DIM);
				int tx = x + 6 + Gfx.width("00:00") + 6;
				StringVisitable cut = Gfx.font().trimToWidth(e.text(), x + w - 8 - tx);
				OrderedText ot = net.minecraft.util.Language.getInstance().reorder(cut);
				g.drawText(Gfx.font(), ot, tx, ry + 2, e.hidden ? 0xFF8A8F98 : 0xFFFFFFFF, true);
			}
			g.disableScissor();
			if (content > inner) {
				int barH = Math.max(10, inner * inner / content);
				int barY = y + 2 + (int) ((inner - barH) * (scroll / Math.max(1, content - inner)));
				Gfx.fill(g, x + w - 4, barY, 2, barH, Theme.LINE_A);
			}
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			scroll -= amount * ROW * 3;
			return true;
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			List<Object> rows = rows();
			int i = (int) ((my - y - 2 + scroll) / ROW);
			if (i >= 0 && i < rows.size() && rows.get(i) instanceof History.Entry e) {
				client.keyboard.setClipboard(Line.readable(e.plain));
				copiedAt = System.currentTimeMillis();
			}
			return true;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			List<Object> rows = rows();
			int i = (int) ((my - y - 2 + scroll) / ROW);
			if (i >= 0 && i < rows.size() && rows.get(i) instanceof History.Entry e && Gfx.width(e.plain) > w - 60) {
				return String.join("\n", dev.pox.poxchat.ui.Dialogs.wrap(Line.readable(e.plain), 300));
			}
			return null;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}
}
