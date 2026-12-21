package dev.pox.poxmon.screen;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.cobble.Research;
import dev.pox.poxmon.pc.Models;
import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Comp;
import dev.pox.poxmon.look.St;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.TextBox;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Research (owner 2026-12-14, drafts A + C): first the Pokedexes as cards (research % per dex, a calm blue hover),
 * a click opens that dex as small tiles (model, name, research % below) with the tasks of the chosen Pokemon in a
 * column on the right and the pinned Pokemon under it. Pinned Pokemon show their tasks on the HUD.
 */
public final class ResearchScreen extends Base {
	private static final int HOVER_FILL = 0xFF1A2130, HOVER_BORDER = 0xFF2C4468;
	static final String[] FILTERS = {"All", "Not done", "Pinned", "Caught", "Seen"};

	private List<Research.DexInfo> dexes = List.of();
	private Research.DexInfo dex;
	private List<Research.Mon> mons = List.of();
	private List<Research.Mon> shown = List.of();
	private Research.Mon selected;
	private String query = "";
	private int filter = 0;
	private boolean leastDone;
	private Tiles tiles;
	private TextBox search;

	public ResearchScreen(Screen parent) {
		super(parent, Icon.GLOBE, "Research");
		Research.requestSync(true);
	}

	/** Opens straight into a Pokedex (bench and "back to the last dex"). */
	public ResearchScreen(Screen parent, String dexId) {
		this(parent);
		for (Research.DexInfo d : Research.dexes()) if (d.id().equals(dexId)) openDex(d);
	}

	@Override
	protected void build() {
		dexes = Research.dexes();
		titleBar();
		if (dex == null) buildDexes();
		else buildDex();
	}

	/** Darkened background (owner 2026-12-14): the world and the HUD stay faintly visible, the tiles read clearly. */
	@Override
	protected void drawBackdrop(DrawContext g, float delta) {
		super.drawBackdrop(g, delta);
		Gfx.fill(g, 0, 0, width, height, 0xD00E0F12);
	}

	// ------------------------------------------------------------------ step 1: Pokedexes

	private int sideW() {
		return width >= 420 ? Math.min(170, width / 3) : 0;
	}

	private final List<Comp> cards = new ArrayList<>();

	private void buildDexes() {
		cards.clear();
		int side = sideW();
		int x0 = 8, y0 = TITLE_H + 8, aw = width - 16 - (side > 0 ? side + 8 : 0), ah = height - y0 - STATUS_H - 8;
		int cols = Math.max(1, Math.min(4, aw / 120));
		int rows = Math.max(1, (dexes.size() + cols - 1) / cols);
		int gap = 6, cw = (aw - gap * (cols - 1)) / cols, ch = Math.max(44, Math.min(70, (ah - gap * (rows - 1)) / rows));
		for (int i = 0; i < dexes.size(); i++) {
			Research.DexInfo d = dexes.get(i);
			cards.add(root.add(new DexCard(d)).bounds(x0 + (i % cols) * (cw + gap), y0 + (i / cols) * (ch + gap), cw, ch));
		}
		if (side > 0) {
			int sx = width - 8 - side;
			int ph = Math.min(ah - 26, 24 + Math.max(1, Config.get().researchPinned.size()) * 14);
			root.add(new PinnedList()).bounds(sx, y0, side, ph);
			hudButtons(sx, y0 + ph + 6, side);
		}
	}

	private void hudButtons(int x, int y, int w) {
		int bw = (w - 4) / 2;
		root.add(new Button("Move HUD", () -> dev.pox.poxmon.core.PoxHud.openEditor(this)).withIcon(Icon.MOVE)
			.enabledWhen(dev.pox.poxmon.core.PoxHud::editorAvailable).tip("Place the research panel on the screen")).bounds(x, y, bw, 16);
		root.add(new Button(styleName(), () -> {
			Config c = Config.get();
			c.researchStyle = (c.researchStyle + 1) % 3;
			c.save();
			rebuild();
		}).withIcon(Icon.LIST).tip("HUD style: List (open and close each Pokemon, click it while the chat is open), "
			+ "Compact (names + %), One Pokemon (all its tasks)")).bounds(x + bw + 4, y, w - bw - 4, 16);
	}

	static String styleName() {
		return switch (Config.get().researchStyle) {
			case 1 -> "Compact";
			case 2 -> "One Pokemon";
			default -> "List";
		};
	}

	private void openDex(Research.DexInfo d) {
		dex = d;
		mons = Research.mons(d);
		Config c = Config.get();
		c.researchDex = d.id();
		c.save();
		selected = null;
		for (Research.Mon m : mons) if (c.researchPinned.contains(m.id())) {
			selected = m;
			break;
		}
		if (selected == null && !mons.isEmpty()) selected = mons.get(0);
		query = "";
		refilter();
	}

	final class DexCard extends Comp {
		final Research.DexInfo d;
		final List<Research.Mon> list;
		final int[] tot;

		DexCard(Research.DexInfo d) {
			this.d = d;
			this.list = Research.mons(d);
			this.tot = Research.totals(list);
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean hover = over(mx, my);
			Gfx.box(g, x, y, w, h, hover ? HOVER_FILL : Theme.PANEL, hover ? HOVER_BORDER : Theme.PANEL_BORDER);
			int p = tot[2];
			Gfx.text(g, Gfx.trim(d.name(), w - 40), x + 7, y + 6, Theme.WHITE);
			Gfx.textRight(g, p < 0 ? "-" : p + "%", x + w - 7, y + 6, pctColor(p));
			bar(g, x + 7, y + 17, w - 14, 3, p);
			Gfx.text(g, Gfx.trim("Seen " + tot[0] + "/" + list.size() + "  Caught " + tot[1], w - 14), x + 7, y + 24, Theme.TEXT_DIM);
			if (h >= 58) {
				int n = 0, s = 16;
				for (Research.Mon m : list) {
					if (m.state() < 2) continue;
					if (7 + (n + 1) * (s + 2) > w - 7) break;
					Models.drawSpecies(g, m.species(), x + 7 + n * (s + 2), y + h - s - 5, s, 1.1f);
					n++;
				}
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			openDex(d);
			rebuild();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			return d.name() + ": " + list.size() + " Pokemon\nClick: open";
		}
	}

	// ------------------------------------------------------------------ step 2: one Pokedex

	private void buildDex() {
		int y = TITLE_H + 6, x = 8;
		Button back = root.add(new Button("Dexes", () -> {
			dex = null;
			rebuild();
		}).withIcon(Icon.ARROW_LEFT).tip("Back to the Pokedexes"));
		back.bounds(x, y, back.preferredWidth(), 16);
		x += back.w + 6;
		search = root.add(new TextBox(this, query, 30).placeholder("Search"));
		search.onChange(q -> {
			query = q;
			refilter();
		});
		search.bounds(x, y, Math.min(120, width / 5), 16);
		x += search.w + 6;
		for (int i = 0; i < FILTERS.length; i++) {
			int f = i;
			Button b = root.add(new Button(FILTERS[i], () -> {
				filter = f;
				refilter();
			}).activeWhen(() -> filter == f));
			int bw = b.preferredWidth();
			if (x + bw > width - 90) break;
			b.bounds(x, y, bw, 16);
			x += bw + 3;
		}
		Button sort = root.add(new Button(leastDone ? "Least done" : "Dex no.", () -> {
			leastDone = !leastDone;
			refilter();
			rebuild();
		}).withIcon(Icon.FILTER).tip("Sort by Pokedex number or by research left"));
		sort.bounds(width - 8 - sort.preferredWidth(), y, sort.preferredWidth(), 16);

		int top = y + 22, bottom = height - STATUS_H - 6;
		int side = width >= 360 ? Math.max(150, Math.min(210, width * 3 / 10)) : 0;
		tiles = root.add(new Tiles());
		tiles.bounds(8, top, width - 16 - (side > 0 ? side + 8 : 0), bottom - top);
		if (side > 0) {
			int sx = width - 8 - side;
			int th = Math.min((bottom - top) * 3 / 5, 30 + 12 * Math.max(4, selected == null ? 4 : Research.tasks(selected.dex()).size()));
			root.add(new TaskCard()).bounds(sx, top, side, th);
			int py = top + th + 6, ph = bottom - py - 22;
			if (ph >= 30) root.add(new PinnedList()).bounds(sx, py, side, ph);
			hudButtons(sx, bottom - 16, side);
		}
		if (tiles != null) tiles.reveal();
	}

	private void refilter() {
		String q = query.toLowerCase(Locale.ROOT).trim();
		List<Research.Mon> out = new ArrayList<>();
		List<String> pinned = Config.get().researchPinned;
		for (Research.Mon m : mons) {
			if (!q.isEmpty() && !(m.state() > 0 && m.name().toLowerCase(Locale.ROOT).contains(q)) && !String.valueOf(m.dex()).equals(q)) continue;
			int p = Research.percent(m.dex());
			boolean ok = switch (filter) {
				case 1 -> p < 100;
				case 2 -> pinned.contains(m.id());
				case 3 -> m.state() == 2;
				case 4 -> m.state() >= 1;
				default -> true;
			};
			if (ok) out.add(m);
		}
		if (leastDone) out.sort(Comparator.comparingInt((Research.Mon m) -> {
			int p = Research.percent(m.dex());
			return p < 0 ? 1000 : p;
		}).thenComparingInt(Research.Mon::dex));
		shown = out;
		if (tiles != null) tiles.scroll = 0;
	}

	public static void togglePin(String id) {
		Config c = Config.get();
		if (!c.researchPinned.remove(id)) c.researchPinned.add(id);
		c.save();
	}

	static int pctColor(int p) {
		return p >= 100 ? Theme.GOOD : p > 0 ? Theme.ACCENT_LIGHT : Theme.TEXT_MUTED;
	}

	static void bar(DrawContext g, int x, int y, int w, int h, int p) {
		Gfx.fill(g, x, y, w, h, 0xFF24272D);
		if (p > 0) Gfx.fill(g, x, y, Math.max(1, w * Math.min(100, p) / 100), h, p >= 100 ? Theme.GOOD : Theme.ACCENT);
	}

	final class Tiles extends Comp {
		static final int TW = 58, TH = 66;
		double scroll;

		int cols() {
			return Math.max(1, (w - 4) / TW);
		}

		int tw() {
			return (w - 4) / cols();
		}

		int contentH() {
			return (shown.size() + cols() - 1) / cols() * TH;
		}

		void reveal() {
			int i = selected == null ? -1 : shown.indexOf(selected);
			if (i < 0) return;
			int row = i / cols();
			if (row * TH < scroll || row * TH + TH > scroll + h) scroll = Math.max(0, row * TH - TH);
		}

		int at(double mx, double my) {
			int cols = cols(), tw = tw();
			int col = (int) ((mx - x - 2) / tw), row = (int) ((my - y - 2 + scroll) / TH);
			int i = row * cols + col;
			return mx >= x && col >= 0 && col < cols && i >= 0 && i < shown.size() && my >= y && my < y + h ? i : -1;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH() - h)));
			if (shown.isEmpty()) {
				Gfx.textCentered(g, mons.isEmpty() ? "This Pokedex is empty" : "No Pokemon found", x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED);
				return;
			}
			List<String> pinned = Config.get().researchPinned;
			int cols = cols(), tw = tw();
			g.enableScissor(x, y, x + w, y + h);
			int first = (int) (scroll / TH) * cols, last = Math.min(shown.size() - 1, (int) ((scroll + h) / TH + 1) * cols + cols - 1);
			for (int i = first; i <= last; i++) {
				int tx = x + 2 + (i % cols) * tw, ty = y + 2 + (i / cols) * TH - (int) scroll;
				Research.Mon m = shown.get(i);
				boolean sel = m.equals(selected), hover = mx >= tx && mx < tx + tw - 3 && my >= ty && my < ty + TH - 3 && my >= y && my < y + h;
				int bw = tw - 3, bh = TH - 3;
				Gfx.box(g, tx, ty, bw, bh, sel ? Theme.SELECTED : hover ? HOVER_FILL : Theme.PANEL, sel ? Theme.ACCENT_LIGHT : hover ? HOVER_BORDER : Theme.PANEL_BORDER);
				int ms = Math.min(bw - 12, 34);
				boolean known = m.state() > 0;
				if (known) Models.drawSpecies(g, m.species(), tx + (bw - ms) / 2, ty + 9, ms, 1.1f);
				g.getMatrices().push();
				g.getMatrices().translate(0, 0, 200);
				if (!known) Gfx.textCentered(g, "?", tx + bw / 2, ty + 9 + ms / 2 - 4, Theme.TEXT_MUTED);
				Gfx.text(g, String.format(Locale.ROOT, "%04d", m.dex()), tx + 3, ty + 3, Theme.TEXT_MUTED);
				int p = Research.percent(m.dex());
				if (pinned.contains(m.id())) Gfx.icon(g, Icon.PIN, tx + bw - 11, ty + 2, 9, Theme.ACCENT_LIGHT, Theme.ACCENT_LIGHT);
				else if (p >= 100) Gfx.icon(g, Icon.CHECK, tx + bw - 11, ty + 2, 9, Theme.GOOD, Theme.GOOD);
				Gfx.textCentered(g, Gfx.trim(known ? m.name() : "???", bw - 4), tx + bw / 2, ty + bh - 20, known ? (sel || hover ? Theme.WHITE : Theme.TEXT) : Theme.TEXT_MUTED);
				String ps = p < 0 ? "-" : p + "%";
				int pw = Gfx.width(ps);
				bar(g, tx + 4, ty + bh - 8, bw - 10 - pw, 2, Math.max(0, p));
				Gfx.textRight(g, ps, tx + bw - 3, ty + bh - 11, pctColor(p));
				g.getMatrices().pop();
			}
			g.disableScissor();
			if (contentH() > h) {
				int barH = Math.max(10, h * h / contentH());
				int barY = y + (int) ((h - barH) * (scroll / Math.max(1, contentH() - h)));
				Gfx.fill(g, x + w - 2, barY, 2, barH, Theme.TEXT_MUTED);
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			int i = at(mx, my);
			if (i < 0) return false;
			Research.Mon m = shown.get(i);
			if (button == 1 || net.minecraft.client.gui.screen.Screen.hasShiftDown()) togglePin(m.id());
			else selected = m;
			rebuild();
			return true;
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			scroll = Math.max(0, Math.min(scroll - amount * TH / 2.0, Math.max(0, contentH() - h)));
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			int i = at(mx, my);
			if (i < 0) return null;
			Research.Mon m = shown.get(i);
			int p = Research.percent(m.dex());
			return (m.state() > 0 ? m.name() : "???") + "  #" + m.dex() + "\nResearch " + (p < 0 ? "-" : p + "%")
				+ "\nClick: tasks  ·  Right click: " + (Config.get().researchPinned.contains(m.id()) ? "unpin" : "pin to the HUD");
		}
	}

	/** The tasks of the chosen Pokemon (draft C: a column on the right, always open). */
	final class TaskCard extends Comp {
		int pinX, pinW;

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			St.panel(g, x, y, w, h); // 1.22.0: the window style
			if (selected == null) {
				Gfx.textCentered(g, "Pick a Pokemon", x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED);
				return;
			}
			Research.Mon m = selected;
			boolean pinned = Config.get().researchPinned.contains(m.id());
			String pl = pinned ? "Pinned" : "Pin";
			pinW = Gfx.width(pl) + 18;
			pinX = x + w - 5 - pinW;
			boolean ph = mx >= pinX && mx < pinX + pinW && my >= y + 4 && my < y + 18;
			Gfx.box(g, pinX, y + 4, pinW, 14, pinned ? Theme.SELECTED : ph ? Theme.ROW_HOVER : Theme.PANEL_LIGHT, pinned ? Theme.ACCENT_LIGHT : Theme.PANEL_BORDER);
			Gfx.icon(g, Icon.PIN, pinX + 3, y + 6, 10, pinned ? Theme.ACCENT_LIGHT : Theme.TEXT_DIM, Theme.ACCENT_LIGHT);
			Gfx.text(g, pl, pinX + 15, y + 7, pinned ? Theme.WHITE : Theme.TEXT);
			int p = Research.percent(m.dex());
			String ps = p < 0 ? "-" : p + "%";
			Gfx.textRight(g, ps, pinX - 5, y + 7, pctColor(p));
			String head = String.format(Locale.ROOT, "%04d ", m.dex());
			Gfx.text(g, head, x + 6, y + 7, Theme.TEXT_MUTED);
			int hx = x + 6 + Gfx.width(head);
			Gfx.text(g, Gfx.trim(m.state() > 0 ? m.name() : "???", pinX - 10 - Gfx.width(ps) - hx), hx, y + 7, Theme.WHITE);
			Gfx.fill(g, x + 1, y + 21, w - 2, 1, Theme.PANEL_BORDER);
			taskLines(g, m.dex(), x + 6, y + 26, w - 12, y + h - 4, 12);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (selected != null && mx >= pinX && mx < pinX + pinW && my >= y + 4 && my < y + 18) {
				togglePin(selected.id());
				rebuild();
				return true;
			}
			return false;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	/** Draws the task lines of a Pokemon (also used for "no data" hints); returns the y after the last line. */
	static int taskLines(DrawContext g, int dex, int x, int y, int w, int maxY, int line) {
		if (!Research.available()) {
			Gfx.text(g, Gfx.trim("No research data on this server", w), x, y, Theme.TEXT_MUTED);
			return y + line;
		}
		if (!Research.synced()) {
			Gfx.text(g, "Loading research...", x, y, Theme.TEXT_MUTED);
			return y + line;
		}
		List<Research.Task> tasks = Research.tasks(dex);
		if (tasks.isEmpty()) {
			Gfx.text(g, Gfx.trim("No research tasks", w), x, y, Theme.TEXT_MUTED);
			return y + line;
		}
		for (Research.Task t : tasks) {
			if (y + 9 > maxY) {
				Gfx.text(g, "...", x, y - 3, Theme.TEXT_MUTED);
				break;
			}
			if (t.done()) Gfx.icon(g, Icon.CHECK, x, y - 1, 9, Theme.GOOD, Theme.GOOD);
			else Gfx.outline(g, x + 1, y, 7, 7, Theme.TEXT_MUTED);
			int rw = Gfx.width(t.right());
			int bw = Math.min(30, w / 6);
			boolean bar = !t.right().isEmpty() && w >= 140;
			int textW = w - 12 - rw - (bar ? bw + 6 : 0) - 4;
			Gfx.text(g, Gfx.trim(t.left(), textW), x + 12, y, t.done() ? Theme.TEXT_DIM : Theme.TEXT);
			if (bar) bar(g, x + w - rw - 4 - bw, y + 3, bw, 2, Math.round(t.fraction() * 100));
			Gfx.textRight(g, t.right(), x + w, y, t.done() ? Theme.GOOD : pctColor(Math.round(t.fraction() * 100)));
			y += line;
		}
		return y;
	}

	/** Pinned Pokemon (click: show its tasks, right click: unpin). */
	final class PinnedList extends Comp {
		int rowAt(double mx, double my) {
			int i = (int) ((my - y - 18) / 14);
			return mx >= x && mx < x + w && my >= y + 18 && i >= 0 && i < Config.get().researchPinned.size() ? i : -1;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			List<String> pins = Config.get().researchPinned;
			St.panel(g, x, y, w, h);
			Gfx.header(g, "PINNED ON THE HUD", x + 6, y + 5, w - 12);
			if (pins.isEmpty()) {
				Gfx.text(g, Gfx.trim("Right click a Pokemon to pin it", w - 12), x + 6, y + 20, Theme.TEXT_MUTED);
				return;
			}
			int hov = rowAt(mx, my);
			for (int i = 0; i < pins.size(); i++) {
				int ry = y + 18 + i * 14;
				if (ry + 12 > y + h) break;
				Research.Mon m = Research.mon(pins.get(i));
				if (hov == i) Gfx.fill(g, x + 1, ry - 2, w - 2, 14, Theme.ROW_HOVER);
				Gfx.icon(g, Icon.PIN, x + 5, ry, 9, Theme.ACCENT_LIGHT, Theme.ACCENT_LIGHT);
				int p = m == null ? -1 : Research.percent(m.dex());
				String ps = p < 0 ? "-" : p + "%";
				Gfx.textRight(g, ps, x + w - 6, ry + 1, pctColor(p));
				bar(g, x + w - 12 - Gfx.width("100%") - 30, ry + 4, 30, 2, Math.max(0, p));
				Gfx.text(g, Gfx.trim(m == null ? pins.get(i) : m.name(), w - 60 - Gfx.width("100%")), x + 17, ry + 1, Theme.TEXT);
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			int i = rowAt(mx, my);
			if (i < 0) return false;
			String id = Config.get().researchPinned.get(i);
			if (button == 1) {
				togglePin(id);
			} else if (dex != null) {
				for (Research.Mon m : mons) if (m.id().equals(id)) selected = m;
			} else {
				for (Research.DexInfo d : dexes) if (d.id().endsWith(":national")) openDex(d);
				for (Research.Mon m : mons) if (m.id().equals(id)) selected = m;
			}
			rebuild();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			return rowAt(mx, my) >= 0 ? "Click: show the tasks  ·  Right click: unpin" : null;
		}
	}

	@Override
	protected boolean onKey(int key, int scan, int mods) {
		if (dex != null && selected != null && key == GLFW.GLFW_KEY_P && !isTyping()) {
			togglePin(selected.id());
			rebuild();
			return true;
		}
		return false;
	}

	@Override
	protected void onEscape() {
		if (dex != null && !hasPopup()) {
			dex = null;
			rebuild();
			return;
		}
		super.onEscape();
	}

	@Override
	protected String status() {
		if (dex == null) return "Click a Pokedex to open it · % = research done in that dex";
		int[] t = Research.totals(mons);
		return dex.name() + ": seen " + t[0] + "/" + mons.size() + ", caught " + t[1] + ", research " + (t[2] < 0 ? "-" : t[2] + "%")
			+ " · Right click or Shift-click pins to the HUD";
	}

	// ------------------------------------------------------------------ bench

	public int[] benchCardCenter(int i) {
		Comp c = cards.get(i);
		return new int[] {c.x + c.w / 2, c.y + c.h / 2};
	}

	public int benchDexIndex(String id) {
		for (int i = 0; i < dexes.size(); i++) if (dexes.get(i).id().equals(id)) return i;
		return -1;
	}

	public String benchDexNames() {
		return dexes.stream().map(Research.DexInfo::name).toList().toString();
	}

	public int benchDexCount() {
		return dexes.size();
	}

	public String benchState() {
		return (dex == null ? "dexes" : dex.name()) + " shown=" + shown.size() + " selected=" + (selected == null ? "-" : selected.name());
	}

	public void benchOpen(int i) {
		openDex(dexes.get(i));
		rebuild();
	}

	public void benchSelect(String id) {
		for (Research.Mon m : mons) if (m.id().equals(id)) selected = m;
		rebuild();
	}
}
