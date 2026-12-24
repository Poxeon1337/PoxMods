package dev.pox.poxmon.export;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.export.Columns.Group;
import dev.pox.poxmon.export.Exporter.Phase;
import dev.pox.poxmon.export.Exporter.Scope;
import dev.pox.poxmon.pc.PcSearch;
import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Comp;
import dev.pox.poxmon.ui.Fx;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.Popup;
import dev.pox.poxmon.ui.Switch;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Util;

import java.nio.file.Path;
import java.util.List;

/**
 * The export window (1.27.0), the same in PoxMon's PC and in Cobblemon's PC: what to export (this box, chosen boxes,
 * the whole PC, the party, the search hits), which column groups, which sheets, pictures, colours and filters, CSV.
 * The choices are kept. The work goes on when the window is closed (the chat says when the file is there).
 */
public final class ExportPopup extends Popup {
	private final Exporter.Source src;
	private final Exporter.Options o;
	private final int[] boxCount;
	private final String[] boxNames;
	private final int partyCount;
	private Exporter.Job mine;
	private Button cancel, export, close, folder, file, again, allOn;
	/** 0 = the choices, 1 = Advanced: every column on its own (owner 2026-12-24). */
	private int tab;
	private double listScroll;

	public ExportPopup(Exporter.Source src) {
		super("Export to Excel");
		titleIcon = Icon.DOWNLOAD;
		this.src = src;
		o = Exporter.fromConfig(Config.get());
		List<?> bl = Exporter.boxes(src.pc());
		boxCount = new int[bl.size()];
		boxNames = new String[bl.size()];
		for (int b = 0; b < bl.size(); b++) {
			boxCount[b] = Exporter.count(Exporter.slots(bl.get(b)));
			boxNames[b] = Exporter.boxName(src.pc(), b);
		}
		partyCount = Exporter.count(Exporter.slots(src.party()));
		o.boxes.removeIf(b -> b < 0 || b >= boxCount.length);
		if (o.boxes.isEmpty() && src.box() >= 0 && src.box() < boxCount.length) o.boxes.add(src.box());
		if (count(o.scope) == 0) o.scope = Scope.BOX;
		Exporter.Job j = Exporter.job;
		if (j != null && working(j)) mine = j; // opened again while one is running: show it
		onEnter = () -> {
			if (idle()) start();
		};
	}

	private static boolean working(Exporter.Job j) {
		return j.phase == Phase.READ || j.phase == Phase.PICTURES || j.phase == Phase.WRITE;
	}

	private boolean idle() {
		return mine == null;
	}

	private int count(Scope s) {
		return switch (s) {
			case BOX -> src.box() >= 0 && src.box() < boxCount.length ? boxCount[src.box()] : 0;
			case BOXES -> {
				int n = 0;
				for (int b : o.boxes) if (b >= 0 && b < boxCount.length) n += boxCount[b];
				yield n;
			}
			case PC -> {
				int n = 0;
				for (int c : boxCount) n += c;
				yield n;
			}
			case PARTY -> partyCount;
			case SEARCH -> {
				if (!PcSearch.active()) yield 0;
				int n = 0;
				for (int c : PcSearch.hits().values()) n += c;
				yield n;
			}
		};
	}

	private String scopeLabel(Scope s) {
		String l = switch (s) {
			case BOX -> "This box: " + (src.box() >= 0 && src.box() < boxNames.length ? boxNames[src.box()] : "-");
			case BOXES -> "Chosen boxes (" + o.boxes.size() + ")";
			case SEARCH -> PcSearch.active() ? "Search hits: \"" + PcSearch.query.trim() + "\"" : "Search hits (search first)";
			default -> s.label;
		};
		return l;
	}

	private void pick(Scope s) {
		if (mine != null && working(mine)) return;
		mine = null; // after a finished export: back to the choices
		o.scope = s;
		save();
		relayout();
	}

	/** A change of the choices; ignored while working, after a finished export it goes back to the choices. */
	private boolean change() {
		if (mine != null && working(mine)) return false;
		mine = null;
		return true;
	}

	/** Opens on the Advanced tab (test bench). */
	public ExportPopup advanced() {
		tab = 1;
		return this;
	}

	private void setTab(int t) {
		tab = t;
		relayout();
	}

	private int shownColumns() {
		return Columns.of(o.groups, o.hidden).size();
	}

	private String groupLabel(Group g) {
		List<Columns.Column> cs = Columns.inGroup(g);
		int on = 0;
		for (Columns.Column c : cs) if (!o.hidden.contains(c.header())) on++;
		return on == cs.size() ? g.label : g.label + "  (" + on + "/" + cs.size() + ")";
	}

	private void relayout() {
		if (screen != null) layout(screen.width, screen.height);
	}

	private void save() {
		Exporter.toConfig(o, Config.get());
	}

	private void start() {
		if (count(o.scope) == 0) return;
		save();
		Exporter.job = null;
		mine = Exporter.start(src, o);
	}

	@Override
	public void close() {
		if (mine != null && working(mine)) mine.announce = true;
		super.close();
	}

	// ------------------------------------------------------------------ layout

	@Override
	protected void build(int sw, int sh) {
		int rh = sh < 330 ? 14 : 16, step = rh + 2;
		int lw = 200, rw = 196, gap = 12, perRow = 10;
		int n = boxCount.length, gridRows = o.scope == Scope.BOXES ? (n + perRow - 1) / perRow : 0;
		int leftH = 14 + Scope.values().length * step + (gridRows > 0 ? 2 + gridRows * rh + 2 + step : 0);
		int rightH = 14 + Group.values().length * rh + 8 + 14 + 5 * rh;
		center(sw, sh, 8 + lw + gap + rw + 8, 22 + 22 + Math.max(Math.max(leftH, rightH), 230) + 10 + 22);
		int lx = x + 8, ty = contentY(), rx = lx + lw + gap;
		add(new Button("Export", () -> setTab(0)).activeWhen(() -> tab == 0).tip("What to export, column groups, sheets and files")).bounds(lx, ty, 70, 16);
		add(new Button("Advanced", () -> setTab(1)).activeWhen(() -> tab == 1)
			.tip("Every column on its own: switch off what you do not want (e.g. the nicknames)")).bounds(lx + 74, ty, 84, 16);
		ty += 22;

		if (tab == 1) {
			add(new ColumnList()).bounds(lx, ty, w - 16, y + h - 30 - ty);
		} else {
			add(new Head("WHAT")).bounds(lx, ty, lw, 12);
			int yy = ty + 14;
			for (Scope s : Scope.values()) {
				Button b = new Button(scopeLabel(s) + "  \u00b7  " + count(s), () -> pick(s)).activeWhen(() -> o.scope == s)
					.enabledWhen(() -> s == Scope.BOXES || count(s) > 0);
				b.tip(switch (s) {
					case BOX -> "The box you are looking at";
					case BOXES -> "Pick the boxes below";
					case PC -> "Every box of your PC";
					case PARTY -> "The six in your party";
					case SEARCH -> "What the PC search finds right now (party and PC)";
				});
				add(b).bounds(lx, yy, lw, rh);
				yy += step;
			}
			if (gridRows > 0) {
				yy += 2;
				int bw = (lw - (perRow - 1) * 2) / perRow;
				for (int b = 0; b < n; b++) {
					int box = b;
					BoxChip chip = new BoxChip(box);
					chip.tip(boxNames[b] + "  \u00b7  " + boxCount[b] + " Pokemon");
					add(chip).bounds(lx + (b % perRow) * (bw + 2), yy + (b / perRow) * rh, bw, rh - 2);
				}
				yy += gridRows * rh + 2;
				add(new Button("All", () -> {
					if (!change()) return;
					for (int b = 0; b < n; b++) o.boxes.add(b);
					save();
					relayout();
				})).bounds(lx, yy, 50, rh);
				add(new Button("None", () -> {
					if (!change()) return;
					o.boxes.clear();
					save();
					relayout();
				})).bounds(lx + 54, yy, 50, rh);
			}

			add(new Head("COLUMNS")).bounds(rx, ty, rw, 12);
			int ry = ty + 14;
			for (Group g : Group.values()) {
				add(new Switch(groupLabel(g), () -> o.groups.contains(g), v -> {
					if (!change()) return;
					if (v) o.groups.add(g);
					else if (o.groups.size() > 1) o.groups.remove(g);
					save();
				}).tip(g.tip)).bounds(rx, ry, rw, rh);
				ry += rh;
			}
			ry += 8;
			add(new Head("SHEETS AND FILES")).bounds(rx, ry, rw, 12);
			ry += 14;
			add(new Switch("Overview sheet", () -> o.overview, v -> {
				if (!change()) return;
				o.overview = v;
				save();
			}).tip("Totals (shiny, 6 IVs ...), types, boxes and the species you have most often")).bounds(rx, ry, rw, rh);
			ry += rh;
			add(new Switch("Box sheets like the PC", () -> o.boxView, v -> {
				if (!change()) return;
				o.boxView = v;
				save();
			}).tip("A sheet per box: the Pokemon where they lie in the PC, 6 per row, with name, level and IV %")).bounds(rx, ry, rw, rh);
			ry += rh;
			add(new Switch("Pictures", () -> o.pictures, v -> {
				if (!change()) return;
				o.pictures = v;
				save();
			}).tip("A picture of every Pokemon (its model as in the PC). Size in PoxMon's settings")).bounds(rx, ry, rw, rh);
			ry += rh;
			add(new Switch("Colours and filters", () -> o.colors, v -> {
				if (!change()) return;
				o.colors = v;
				save();
			}).tip("IV 31 green, 0 red, type colours, shiny rows gold,\nfilter arrows on the headers, the header row stays on top")).bounds(rx, ry, rw, rh);
			ry += rh;
			add(new Switch("Also as CSV", () -> o.csv, v -> {
				if (!change()) return;
				o.csv = v;
				save();
			}).tip("A .csv next to the Excel file (no pictures), for other programs")).bounds(rx, ry, rw, rh);
		}

		int by = y + h - 22, bx = x + w - 8;
		add(new Status()).bounds(x + 8, by, w - 16 - 222, 16);
		export = add(new Button("Export", this::start).style(Button.Style.ACCENT).withIcon(Icon.DOWNLOAD).enabledWhen(() -> count(o.scope) > 0 && shownColumns() > 0)
			.tip("Write the file  [Enter]"));
		export.bounds(bx - 72, by, 72, 16);
		cancel = add(new Button("Cancel", this::close));
		cancel.bounds(bx - 72 - 4 - 58, by, 58, 16);
		close = add(new Button("Close", this::close).tip("While it works: the export goes on, the chat says when the file is there"));
		close.bounds(bx - 58, by, 58, 16);
		again = add(new Button("Again", () -> mine = null).tip("Back to the choices"));
		again.bounds(bx - 58 - 4 - 52, by, 52, 16);
		file = add(new Button("Open file", () -> open(mine.file)).style(Button.Style.ACCENT).tip("Open it in Excel (or what opens .xlsx files)"));
		file.bounds(bx - 58 - 4 - 52 - 4 - 70, by, 70, 16);
		allOn = add(new Button("All on", () -> {
			if (!change()) return;
			o.hidden.clear();
			o.groups.addAll(java.util.EnumSet.allOf(Group.class));
			save();
		}).tip("Every column on again"));
		allOn.bounds(bx - 72 - 4 - 58 - 4 - 56, by, 56, 16);
		folder = add(new Button(Icon.FOLDER, () -> open(Exporter.folder())).tip("Open the folder with the exports"));
		folder.bounds(bx - 58 - 4 - 52 - 4 - 70 - 4 - 18, by, 18, 16);
	}

	private static void open(Path p) {
		if (p == null) return;
		try {
			if (p.equals(Exporter.folder())) java.nio.file.Files.createDirectories(p);
		} catch (Exception ignored) {
		}
		Util.getOperatingSystem().open(p.toFile());
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		boolean idle = idle();
		Phase ph = mine == null ? null : mine.phase;
		boolean done = ph == Phase.DONE, failed = ph == Phase.FAILED;
		if (export != null) {
			export.visible = idle;
			cancel.visible = idle;
			close.visible = !idle;
			file.visible = done;
			folder.visible = done;
			again.visible = done || failed;
			allOn.visible = idle && tab == 1;
		}
		super.render(g, mx, my, delta);
	}

	/** A box number to pick (on = taken), the number always whole. */
	private final class BoxChip extends Comp {
		final int box;

		BoxChip(int box) {
			this.box = box;
		}

		@Override
		public boolean interactive() {
			return true;
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0 || !change()) return true;
			if (!o.boxes.remove(box)) o.boxes.add(box);
			pressSound();
			save();
			relayout();
			return true;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean on = o.boxes.contains(box), hover = over(mx, my), empty = boxCount[box] == 0;
			Gfx.box(g, x, y, w, h, on ? Theme.SELECTED : hover ? Theme.ROW_HOVER : Theme.PANEL_LIGHT, on ? Theme.ACCENT : hover ? Theme.ACCENT_LIGHT : Theme.PANEL_BORDER);
			Gfx.textCentered(g, String.valueOf(box + 1), x + w / 2, y + (h - 8) / 2, on || hover ? Theme.WHITE : empty ? Theme.TEXT_MUTED : Theme.TEXT);
		}
	}

	/**
	 * Advanced tab: every column with its own switch, in its group (two per row). A group's head switches the whole
	 * group and has All / None for its columns. Scroll with the wheel; points at a column for what it holds.
	 */
	private final class ColumnList extends Comp {
		static final int HEAD = 18, ROW = 14, LEVER = 22;

		private record Item(boolean head, Group g, Columns.Column c, int half, int y) {}

		private List<Item> items;
		private int total;

		private void lay() {
			items = new java.util.ArrayList<>();
			int yy = 2;
			for (Group g : Group.values()) {
				items.add(new Item(true, g, null, 0, yy));
				yy += HEAD + 2;
				List<Columns.Column> cs = Columns.inGroup(g);
				for (int i = 0; i < cs.size(); i++) items.add(new Item(false, g, cs.get(i), i % 2, yy + (i / 2) * ROW));
				yy += (cs.size() + 1) / 2 * ROW + 6;
			}
			total = yy;
		}

		private int maxScroll() {
			return Math.max(0, total - (h - 2));
		}

		private int cellW() {
			return (w - 10) / 2;
		}

		/** x, y, w, h of the All, None and group lever spots of a head at row y (screen coordinates). */
		private int[][] headSpots(int hy) {
			int lx = x + w - 10 - LEVER, ly = hy + 4;
			int allW = Gfx.width("All") + 8, noneW = Gfx.width("None") + 8;
			int ax = lx - 8 - allW, nx = ax - 4 - noneW;
			return new int[][] {{ax, hy + 3, allW, 12}, {nx, hy + 3, noneW, 12}, {lx, ly, LEVER, 10}};
		}

		private static boolean in(int[] r, double mx, double my) {
			return mx >= r[0] && my >= r[1] && mx < r[0] + r[2] && my < r[1] + r[3];
		}

		private Item at(double mx, double my) {
			if (items == null || mx < x || my < y || mx >= x + w - 6 || my >= y + h) return null;
			double ly = my - y + listScroll;
			for (Item it : items) {
				if (it.head) {
					if (ly >= it.y && ly < it.y + HEAD) return it;
				} else {
					int cx = x + 4 + it.half * cellW();
					if (ly >= it.y && ly < it.y + ROW && mx >= cx && mx < cx + cellW()) return it;
				}
			}
			return null;
		}

		@Override
		public boolean interactive() {
			return true;
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			listScroll = Math.max(0, Math.min(maxScroll(), listScroll - amount * 28));
			return true;
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return true;
			if (mx >= x + w - 6 && maxScroll() > 0) { // the scroll bar: jump there
				listScroll = Math.max(0, Math.min(maxScroll(), (my - y) / (double) h * total - h / 2.0));
				return true;
			}
			Item it = at(mx, my);
			if (it == null || !change()) return true;
			if (it.head) {
				int hy = (int) Math.round(y + it.y - listScroll);
				int[][] sp = headSpots(hy);
				List<Columns.Column> cs = Columns.inGroup(it.g);
				if (in(sp[0], mx, my)) { // All
					for (Columns.Column c : cs) o.hidden.remove(c.header());
					o.groups.add(it.g);
				} else if (in(sp[1], mx, my)) { // None
					for (Columns.Column c : cs) o.hidden.add(c.header());
				} else if (o.groups.contains(it.g)) {
					if (o.groups.size() > 1) o.groups.remove(it.g);
				} else o.groups.add(it.g);
			} else {
				String hd = it.c.header();
				if (!o.groups.contains(it.g)) { // a column of a group that is off: the group comes on with this column
					o.groups.add(it.g);
					o.hidden.remove(hd);
				} else if (!o.hidden.remove(hd)) o.hidden.add(hd);
			}
			pressSound();
			save();
			return true;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			Item it = at(mx, my);
			if (it == null) return null;
			if (it.head) return it.g.tip + "\nClick: the whole group on / off";
			String t = Columns.TIPS.get(it.c.header());
			return t;
		}

		private void lever(DrawContext g, int lx, int ly, boolean on, boolean dim) {
			Fx.sunken(g, lx, ly, LEVER, 10, on && !dim ? Theme.SELECTED : Theme.INPUT_BG, on && !dim ? Theme.ACCENT : Theme.PANEL_BORDER);
			Gfx.fill(g, on ? lx + LEVER - 10 : lx + 2, ly + 2, 8, 6, on ? (dim ? Theme.TEXT_MUTED : Theme.WHITE) : Theme.TEXT_MUTED);
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			lay();
			listScroll = Math.max(0, Math.min(maxScroll(), listScroll));
			Gfx.box(g, x, y, w, h, Theme.INPUT_BG, Theme.PANEL_BORDER);
			g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
			Item hover = at(mx, my);
			int cw = cellW();
			for (Item it : items) {
				int iy = (int) Math.round(y + it.y - listScroll);
				if (iy + HEAD < y || iy > y + h) continue;
				boolean groupOn = o.groups.contains(it.g);
				if (it.head) {
					Gfx.fill(g, x + 2, iy, w - 10, HEAD, Theme.PANEL_LIGHT);
					List<Columns.Column> cs = Columns.inGroup(it.g);
					int on = 0;
					for (Columns.Column c : cs) if (!o.hidden.contains(c.header())) on++;
					String t = it.g.label.toUpperCase(java.util.Locale.ROOT);
					Gfx.text(g, t, x + 7, iy + 5, groupOn ? Theme.WHITE : Theme.TEXT_MUTED);
					Gfx.text(g, groupOn ? on + " / " + cs.size() : "off", x + 7 + Gfx.width(t) + 8, iy + 5, Theme.TEXT_MUTED);
					int[][] sp = headSpots(iy);
					for (int k = 0; k < 2; k++) {
						boolean hv = in(sp[k], mx, my);
						Gfx.box(g, sp[k][0], sp[k][1], sp[k][2], sp[k][3], hv ? Theme.ROW_HOVER : Theme.PANEL, hv ? Theme.ACCENT_LIGHT : Theme.PANEL_BORDER);
						Gfx.textCentered(g, k == 0 ? "All" : "None", sp[k][0] + sp[k][2] / 2, sp[k][1] + 2, hv ? Theme.WHITE : Theme.TEXT);
					}
					lever(g, sp[2][0], sp[2][1], groupOn, false);
				} else {
					int cx = x + 4 + it.half * cw;
					boolean on = !o.hidden.contains(it.c.header());
					if (it == hover) Gfx.fill(g, cx, iy, cw - 2, ROW, Theme.ROW_HOVER);
					Gfx.text(g, Gfx.trim(it.c.header(), cw - LEVER - 14), cx + 4, iy + 3, on && groupOn ? Theme.TEXT : Theme.TEXT_MUTED);
					lever(g, cx + cw - LEVER - 6, iy + 2, on, !groupOn);
				}
			}
			g.disableScissor();
			if (maxScroll() > 0) { // scroll bar
				int th = Math.max(16, (h - 4) * (h - 2) / Math.max(1, total));
				int ty = y + 2 + (int) Math.round((h - 4 - th) * (listScroll / maxScroll()));
				Gfx.fill(g, x + w - 5, y + 2, 3, h - 4, Theme.PANEL);
				Gfx.fill(g, x + w - 5, ty, 3, th, Theme.ACCENT);
			}
		}
	}

	/** A section name. */
	private static final class Head extends Comp {
		final String text;

		Head(String text) {
			this.text = text;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.header(g, text, x, y + 2, w);
		}
	}

	/** Under the choices: how many and which file; while working a bar; then where the file is. */
	private final class Status extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			if (mine == null) {
				int cols = shownColumns();
				if (cols == 0) {
					Gfx.text(g, Gfx.trim("No column switched on", w), x, y + 4, Theme.CONFLICT);
					return;
				}
				if (tab == 1) {
					Gfx.text(g, Gfx.trim(cols + " of " + Columns.ALL.size() + " columns  \u00b7  " + count(o.scope) + " Pokemon", w), x, y + 4, Theme.TEXT_DIM);
					return;
				}
				String files = "Excel" + (o.csv ? " + CSV" : "") + (o.pictures ? ", with pictures" : "");
				Gfx.text(g, Gfx.trim(count(o.scope) + " Pokemon  \u00b7  " + cols + " columns  \u00b7  " + files, w), x, y + 4, Theme.TEXT_DIM);
				return;
			}
			Exporter.Job j = mine;
			switch (j.phase) {
				case DONE -> {
					String t = "Saved: " + (j.file == null ? "" : j.file.getFileName()) + (j.csvFile != null ? " (+ CSV)" : "");
					Gfx.text(g, Gfx.trim(t, w), x, y + 4, Theme.GOOD);
				}
				case FAILED -> Gfx.text(g, Gfx.trim("Failed: " + j.error, w), x, y + 4, Theme.DANGER);
				default -> {
					int total = Math.max(1, j.total());
					float f = j.phase == Phase.WRITE ? 1f : Math.min(1f, j.done / (float) total);
					String t = switch (j.phase) {
						case READ -> "Reading " + j.done + " / " + total;
						case PICTURES -> "Drawing pictures " + j.done + " / " + total;
						default -> "Writing the file ...";
					};
					Fx.sunken(g, x, y + 2, w, 12, Theme.INPUT_BG, Theme.PANEL_BORDER);
					Gfx.fill(g, x + 1, y + 3, Math.round((w - 2) * f), 10, Theme.SELECTED);
					Gfx.text(g, Gfx.trim(t, w - 8), x + 4, y + 4, Theme.WHITE);
				}
			}
		}
	}
}
