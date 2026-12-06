package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Tiles with a picture, a name and a small line, 2 or 3 per row (fits the width, so it follows the GUI scale), with
 * group headers, scrolling and the selected tile marked. Used by the Pokedex and the PlushDex.
 */
public class TileGrid extends Comp {
	public interface Painter { void draw(DrawContext g, int x, int y, int size); }

	public static final class Tile {
		public final String label, sub;
		public final Object data;
		public final Painter painter;
		public final boolean header;
		public int labelColor = Theme.TEXT;
		public Tile(String label, String sub, Object data, Painter painter) { this(label, sub, data, painter, false); }
		private Tile(String label, String sub, Object data, Painter painter, boolean header) {
			this.label = label; this.sub = sub; this.data = data; this.painter = painter; this.header = header;
		}
		public static Tile header(String s) { return new Tile(s, "", null, null, true); }
		/** A header that can be clicked (opens / closes its group): data is what {@link TileGrid#onHeader} gets. */
		public static Tile header(String s, Object key) { return new Tile(s, "", key, null, true); }
		public Tile color(int c) { labelColor = c; return this; }
	}

	public final List<Tile> tiles = new ArrayList<>();
	public Object selected;
	public double scroll;
	public Consumer<Tile> onSelect;
	/** Called when a header with a key is clicked. */
	public Consumer<Tile> onHeader;
	public String emptyText = "Nothing here";
	private final List<int[]> boxes = new ArrayList<>();   // x, y, w, h, index (layout at scroll 0)
	private int contentH, laidW = -1;
	private final ScrollBar bar = new ScrollBar();

	public void setTiles(List<Tile> list) { tiles.clear(); tiles.addAll(list); laidW = -1; }

	public int cols() { return w >= 190 ? 3 : 2; }

	private void layout() {
		if (laidW == w) return;
		laidW = w;
		boxes.clear();
		int c = cols(), gap = 3, tw = (w - 6 - gap * (c - 1)) / c, th = tw * 3 / 4 + 18;
		int col = 0, yy = 0;
		for (int i = 0; i < tiles.size(); i++) {
			Tile t = tiles.get(i);
			if (t.header) {
				if (col != 0) { yy += th + gap; col = 0; }
				boxes.add(new int[]{0, yy, w - 6, 12, i});
				yy += 13;
				continue;
			}
			boxes.add(new int[]{col * (tw + gap), yy, tw, th, i});
			if (++col == c) { col = 0; yy += th + gap; }
		}
		if (col != 0) yy += th + gap;
		contentH = yy;
	}

	/** Scrolls so the selected tile is in view. */
	public void reveal() {
		layout();
		for (int[] b : boxes) {
			Tile t = tiles.get(b[4]);
			if (t.header || t.data == null || !t.data.equals(selected)) continue;
			if (b[1] < scroll) scroll = b[1];
			else if (b[1] + b[3] > scroll + h - 4) scroll = b[1] + b[3] - (h - 4);
			return;
		}
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		layout();
		clampScroll();
		if (tiles.isEmpty()) { Gfx.text(g, Gfx.trim(emptyText, w - 4), x + 2, y + 4, Theme.TEXT_MUTED); return; }
		g.enableScissor(x, y, x + w, y + h);
		for (int[] b : boxes) {
			int bx = x + b[0], by = y + b[1] - (int) scroll;
			if (by + b[3] < y || by > y + h) continue;
			Tile t = tiles.get(b[4]);
			if (t.header) {
				if (t.data != null && onHeader != null && mx >= bx && mx < bx + b[2] && my >= by && my < by + b[3] && my >= y && my < y + h) Gfx.fill(g, bx, by, b[2], b[3], Theme.ROW_HOVER);
				Gfx.text(g, Gfx.trim(t.label.toUpperCase(java.util.Locale.ROOT), b[2]), bx + 1, by + 2, t.labelColor == Theme.TEXT ? Theme.TEXT_MUTED : t.labelColor);
				continue;
			}
			boolean sel = t.data != null && t.data.equals(selected);
			boolean hov = mx >= bx && mx < bx + b[2] && my >= by && my < by + b[3] && my >= y && my < y + h;
			Gfx.box(g, bx, by, b[2], b[3], sel ? Theme.SELECTED : hov ? Theme.ROW_HOVER : Theme.PANEL_LIGHT, sel ? Theme.ACCENT : Theme.PANEL_BORDER);
			int ps = Math.min(b[2] - 8, b[3] - 20);
			if (t.painter != null && ps > 6) t.painter.draw(g, bx + (b[2] - ps) / 2, by + 2, ps);
			Gfx.textCentered(g, Gfx.trim(t.label, b[2] - 4), bx + b[2] / 2, by + b[3] - 17, sel ? Theme.WHITE : t.labelColor);
			if (!t.sub.isEmpty()) {
				var m = g.getMatrices();
				m.push();
				m.translate(bx + b[2] / 2f, by + b[3] - 8, 0);
				m.scale(0.75f, 0.75f, 1);
				Gfx.textCentered(g, Gfx.trim(t.sub, (int) ((b[2] - 4) / 0.75f)), 0, 0, Theme.TEXT_MUTED);
				m.pop();
			}
		}
		g.disableScissor();
		bar.draw(g, mx, my, x, y, w, h, contentH, scroll);
	}

	private void clampScroll() { scroll = Math.max(0, Math.min(Math.max(0, contentH - h), scroll)); }

	@Override
	public boolean click(double mx, double my, int button) {
		if (button != 0) return false;
		layout();
		if (bar.click(mx, my, x, y, w, h, contentH, scroll)) { scroll = bar.scroll(my, y, h, contentH); return true; }
		for (int[] b : boxes) {
			int bx = x + b[0], by = y + b[1] - (int) scroll;
			if (mx >= bx && mx < bx + b[2] && my >= by && my < by + b[3]) {
				Tile t = tiles.get(b[4]);
				if (t.header && t.data != null && onHeader != null) { onHeader.accept(t); return true; }
				if (t.header || t.data == null) return true;
				selected = t.data;
				if (onSelect != null) onSelect.accept(t);
				return true;
			}
		}
		return true;
	}

	@Override
	public void drag(double mx, double my, int button, double dx, double dy) {
		if (bar.dragging()) scroll = bar.scroll(my, y, h, contentH);
	}

	@Override
	public void release(double mx, double my, int button) { bar.release(); }

	@Override
	public boolean scroll(double mx, double my, double amount) {
		scroll -= amount * 30;
		clampScroll();
		return true;
	}

	@Override public boolean interactive() { return true; }

	@Override
	public String tooltipAt(double mx, double my) {
		layout();
		if (bar.dragging()) return null;
		for (int[] b : boxes) {
			int bx = x + b[0], by = y + b[1] - (int) scroll;
			if (mx >= bx && mx < bx + b[2] && my >= by && my < by + b[3]) {
				Tile t = tiles.get(b[4]);
				return t.header ? (t.data != null && onHeader != null ? "Click: open / close" : null) : t.label + (t.sub.isEmpty() ? "" : "\n" + t.sub);
			}
		}
		return null;
	}

	/**
	 * Popup with groups of choices (sort, show, type ...): one active choice per group; Reset and Done. Changes apply
	 * at once.
	 */
	public static final class FilterPopup extends Popup {
		/** color: an own colour per choice (null or 0 = the usual look), e.g. the colours of the Pokemon types. */
		public record Group(String title, List<String> options, java.util.function.Supplier<String> get, Consumer<String> set,
							java.util.function.ToIntFunction<String> color) {
			public Group(String title, List<String> options, java.util.function.Supplier<String> get, Consumer<String> set) { this(title, options, get, set, null); }
		}
		private final List<Group> groups;
		private final Runnable onChange, onReset;
		private final int ax, ay;
		/** Widest the popup may get (more room for long groups of choices). */
		public int maxW = 260;

		public FilterPopup(int ax, int ay, List<Group> groups, Runnable onChange, Runnable onReset) {
			super("Filter & sort");
			this.ax = ax; this.ay = ay; this.groups = groups; this.onChange = onChange; this.onReset = onReset;
			titleIcon = Icon.FILTER;
			closeOnOutside = true;
			modal = false;
		}

		@Override
		protected void build(int sw, int sh) {
			int w = Math.min(maxW, sw - 16);
			// height: each group = title + rows of buttons
			int hh = 22, ix = 0;
			List<int[]> rows = new ArrayList<>();
			for (Group gr : groups) {
				int lines = 1, lx = 0;
				for (String o : gr.options) { int bw = Gfx.width(o) + 10; if (lx + bw > w - 16) { lines++; lx = 0; } lx += bw + 2; }
				rows.add(new int[]{lines});
				hh += 12 + lines * 16 + 4;
			}
			hh += 26;
			x = Math.max(4, Math.min(ax, sw - w - 4));
			y = Math.max(4, Math.min(ay, sh - hh - 4));
			this.w = w; this.h = hh;
			int cy = contentY() + 2;
			for (Group gr : groups) {
				add(new Panel.Text(gr.title.toUpperCase(java.util.Locale.ROOT), Theme.TEXT_MUTED)).bounds(x + 8, cy, w - 16, 10);
				cy += 12;
				int lx = x + 8;
				for (String o : gr.options) {
					int bw = Gfx.width(o) + 10;
					if (lx + bw > x + w - 8) { lx = x + 8; cy += 16; }
					Button b = add(new Button(o, () -> { gr.set.accept(o); onChange.run(); }));
					b.activeWhen(() -> o.equals(gr.get.get()));
					if (gr.color != null) b.tint(gr.color.applyAsInt(o));
					b.bounds(lx, cy, bw, 14);
					lx += bw + 2;
				}
				cy += 16 + 4;
			}
			add(new Button("Reset", () -> { onReset.run(); onChange.run(); })).bounds(x + w - 8 - 50 - 4 - 50, y + h - 22, 50, 16);
			add(new Button("Done", this::close).style(Button.Style.ACCENT)).bounds(x + w - 8 - 50, y + h - 22, 50, 16);
		}
	}
}
