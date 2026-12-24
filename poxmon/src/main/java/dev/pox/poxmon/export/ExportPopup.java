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
	private Button cancel, export, close, folder, file, again;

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
		center(sw, sh, 8 + lw + gap + rw + 8, 22 + Math.max(leftH, rightH) + 10 + 22);
		int lx = x + 8, ty = contentY(), rx = lx + lw + gap;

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
			add(new Switch(g.label, () -> o.groups.contains(g), v -> {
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

		int by = y + h - 22, bx = x + w - 8;
		add(new Status()).bounds(x + 8, by, w - 16 - 222, 16);
		export = add(new Button("Export", this::start).style(Button.Style.ACCENT).withIcon(Icon.DOWNLOAD).enabledWhen(() -> count(o.scope) > 0)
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
				String files = "Excel" + (o.csv ? " + CSV" : "") + (o.pictures ? ", with pictures" : "");
				Gfx.text(g, Gfx.trim(count(o.scope) + " Pokemon  \u00b7  " + files, w), x, y + 4, Theme.TEXT_DIM);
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
