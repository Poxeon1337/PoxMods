package dev.pox.poxbattle.ui;

import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Scrollable list. Rows 16px (or taller with icons), 2px scrollbar, 4x4 status dot. */
public class ListView extends Comp {
	public interface IconPainter { void draw(DrawContext g, int x, int y, int size); }

	public static class Row {
		public String label;
		public String sub;
		public String right;
		public int dot;
		public int labelColor = Theme.TEXT;
		public Object data;
		public IconPainter icon;
		public boolean header;
		/** Tooltip of this row. */
		public String tip;
		/** Values in columns of the same width at the right edge (a table), instead of {@link #right}. */
		public String[] cells;

		public Row(String label) { this.label = label; }
		public Row sub(String s) { this.sub = s; return this; }
		public Row right(String s) { this.right = s; return this; }
		public Row dot(int c) { this.dot = c; return this; }
		public Row data(Object d) { this.data = d; return this; }
		public Row icon(IconPainter p) { this.icon = p; return this; }
		public Row cells(String... c) { this.cells = c; return this; }
		public Row color(int c) { this.labelColor = c; return this; }
		public Row tip(String s) { this.tip = s; return this; }
		public static Row header(String s) { Row r = new Row(s); r.header = true; return r; }
	}

	public final List<Row> rows = new ArrayList<>();
	public int rowH = Theme.ROW;
	public int selected = -1;
	public double scroll;
	public Consumer<Row> onSelect;
	public Consumer<Row> onActivate;
	public String emptyText = "Nothing here";
	public boolean frame = true;
	/** Width of one column of {@link Row#cells} and the column drawn bright (-1 none). */
	public int cellW = 30, cellHi = -1;

	/** The right edge of column i of n (for a header line above the list). */
	public int cellRight(int i, int n) {
		int ix = x + (frame ? 1 : 0), iw = w - (frame ? 2 : 0);
		return ix + iw - (contentH() > innerH() ? 6 : 3) - (n - 1 - i) * cellW;
	}
	private int lastClickRow = -1;
	private long lastClickTime;
	private boolean draggingBar;

	public void setRows(List<Row> list) {
		rows.clear();
		rows.addAll(list);
		selected = -1;
		clampScroll();
	}

	public Row selectedRow() {
		return selected >= 0 && selected < rows.size() ? rows.get(selected) : null;
	}

	private int innerH() { return h - (frame ? 2 : 0); }

	private int contentH() { return rows.size() * rowH; }

	private void clampScroll() {
		scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH() - innerH())));
	}

	public void scrollTo(int index) {
		int top = index * rowH;
		if (top < scroll) scroll = top;
		else if (top + rowH > scroll + innerH()) scroll = top + rowH - innerH();
		clampScroll();
	}

	@Override
	public String tooltipAt(double mx, double my) {
		int iy = y + (frame ? 1 : 0);
		int i = (int) Math.floor((my - iy + scroll) / rowH);
		if (my < iy || my >= iy + innerH() || i < 0 || i >= rows.size() || rows.get(i).tip == null) return tooltip;
		return rows.get(i).tip;
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		clampScroll();
		if (frame) Gfx.box(g, x, y, w, h, Theme.PANEL, Theme.PANEL_BORDER);
		int ix = x + (frame ? 1 : 0), iy = y + (frame ? 1 : 0), iw = w - (frame ? 2 : 0), ih = innerH();
		if (rows.isEmpty()) {
			Gfx.textCentered(g, emptyText, x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED);
			return;
		}
		g.enableScissor(ix, iy, ix + iw, iy + ih);
		int first = (int) (scroll / rowH);
		int last = Math.min(rows.size() - 1, (int) ((scroll + ih) / rowH));
		boolean scrollable = contentH() > ih;
		int textRight = ix + iw - (scrollable ? 6 : 3);
		for (int i = Math.max(0, first); i <= last; i++) {
			Row r = rows.get(i);
			int ry = iy + i * rowH - (int) scroll;
			boolean hover = !r.header && mx >= ix && mx < ix + iw && my >= Math.max(ry, iy) && my < Math.min(ry + rowH, iy + ih);
			if (r.header) {
				Gfx.text(g, r.label.toUpperCase(), ix + 4, ry + rowH - 11, Theme.TEXT_MUTED);
				continue;
			}
			if (i == selected) Gfx.fill(g, ix, ry, iw, rowH, Theme.SELECTED);
			else if (hover) Gfx.fill(g, ix, ry, iw, rowH, Theme.ROW_HOVER);
			int tx = ix + 4;
			if (r.dot != 0) {
				Gfx.fill(g, tx, ry + (rowH - 4) / 2, 4, 4, r.dot);
				tx += 8;
			}
			if (r.icon != null) {
				int s = rowH - 4;
				r.icon.draw(g, tx, ry + 2, s);
				tx += s + 4;
			}
			int rightW = r.cells != null ? r.cells.length * cellW + 6 : r.right != null ? Gfx.width(r.right) + 6 : 0;
			int labelColor = i == selected || hover ? Theme.WHITE : r.labelColor;
			if (r.sub != null && rowH >= 20) {
				Gfx.text(g, Gfx.trim(r.label, textRight - tx - rightW), tx, ry + 2, labelColor);
				Gfx.text(g, Gfx.trim(r.sub, textRight - tx - rightW), tx, ry + 12, Theme.TEXT_MUTED);
			} else {
				Gfx.text(g, Gfx.trim(r.label, textRight - tx - rightW), tx, ry + (rowH - 8) / 2, labelColor);
			}
			if (r.cells != null) {
				for (int c = 0; c < r.cells.length; c++)
					Gfx.textRight(g, r.cells[c], textRight - (r.cells.length - 1 - c) * cellW, ry + (rowH - 8) / 2, c == cellHi ? Theme.WHITE : Theme.TEXT_DIM);
			} else if (r.right != null) Gfx.textRight(g, r.right, textRight, ry + (rowH - 8) / 2, Theme.TEXT_DIM);
		}
		g.disableScissor();
		if (scrollable) {
			int barH = Math.max(10, ih * ih / contentH());
			int barY = iy + (int) ((ih - barH) * (scroll / Math.max(1, contentH() - ih)));
			Gfx.fill(g, ix + iw - 3, barY, 2, barH, Theme.LINE_A);
		}
	}

	@Override
	public boolean click(double mx, double my, int button) {
		if (button != 0) return false;
		int ix = x + (frame ? 1 : 0), iw = w - (frame ? 2 : 0);
		if (contentH() > innerH() && mx >= ix + iw - 6) {
			draggingBar = true;
			scrollFromMouse(my);
			return true;
		}
		int iy = y + (frame ? 1 : 0);
		int idx = (int) ((my - iy + scroll) / rowH);
		if (idx < 0 || idx >= rows.size() || rows.get(idx).header) return true;
		long now = System.currentTimeMillis();
		boolean dbl = idx == lastClickRow && now - lastClickTime < 350;
		lastClickRow = idx;
		lastClickTime = now;
		selected = idx;
		if (onSelect != null) onSelect.accept(rows.get(idx));
		if (dbl && onActivate != null) onActivate.accept(rows.get(idx));
		return true;
	}

	private void scrollFromMouse(double my) {
		double t = (my - y) / Math.max(1, h);
		scroll = t * (contentH() - innerH());
		clampScroll();
	}

	@Override
	public void drag(double mx, double my, int button, double dx, double dy) {
		if (draggingBar) scrollFromMouse(my);
	}

	@Override
	public void release(double mx, double my, int button) {
		draggingBar = false;
	}

	@Override
	public boolean scroll(double mx, double my, double amount) {
		scroll -= amount * rowH * 2;
		clampScroll();
		return true;
	}

	@Override
	public boolean interactive() {
		return true;
	}
}
