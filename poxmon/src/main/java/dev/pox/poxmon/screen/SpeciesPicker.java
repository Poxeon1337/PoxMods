package dev.pox.poxmon.screen;

import dev.pox.poxmon.cobble.SpeciesList;
import dev.pox.poxmon.pc.Models;
import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Comp;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.KScreen;
import dev.pox.poxmon.ui.Popup;
import dev.pox.poxmon.ui.TextBox;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Pokemon picker like PoxBattle's (owner 2026-12-02): tiles with the Pokemon's model and name from Cobblemon's own
 * species list (the server's own Pokemon included), a search field (name or id), Enter adds the first hit and clears
 * the field for the next one. Clicking a tile adds or removes it; the picker stays open until Done.
 */
public final class SpeciesPicker extends Popup {
	private final KScreen owner;
	private final java.util.function.Predicate<String> chosen;
	private final Consumer<SpeciesList.Entry> toggle;
	private final List<SpeciesList.Entry> all;
	private String query = "";
	private Grid grid;
	private TextBox box;

	public SpeciesPicker(KScreen owner, String title, java.util.function.Predicate<String> chosen, Consumer<SpeciesList.Entry> toggle) {
		super(title);
		this.owner = owner;
		this.chosen = chosen;
		this.toggle = toggle;
		this.all = SpeciesList.all();
		this.closeOnOutside = true;
		this.titleIcon = Icon.SEARCH;
		this.onEnter = this::takeFirst;
	}

	@Override
	protected void build(int sw, int sh) {
		int w = Math.min(560, sw - 16), h = Math.min(380, sh - 16);
		center(sw, sh, w, h);
		box = add(new TextBox(owner, query, 40).placeholder("Search a Pokemon, Enter adds the first one"));
		box.onChange(q -> {
			query = q;
			filter();
		});
		box.onEnter = this::takeFirst;
		box.bounds(x + 8, contentY() + 4, w - 16, 16);
		grid = add(new Grid());
		grid.bounds(x + 8, contentY() + 24, w - 16, h - (contentY() - y) - 54);
		add(new Button("Done", this::close).withIcon(Icon.CHECK)).bounds(x + w - 8 - 64, y + h - 24, 64, 18);
		filter();
		owner.focusText(box);
	}

	private void takeFirst() {
		if (grid == null || grid.shown.isEmpty() || query.isBlank()) return;
		SpeciesList.Entry e = grid.shown.get(0);
		if (!chosen.test(e.id())) toggle.accept(e);
		query = "";
		box.setText("");
		filter();
	}

	private void filter() {
		if (grid == null) return;
		String q = SpeciesList.norm(query);
		List<SpeciesList.Entry> out = new ArrayList<>();
		List<SpeciesList.Entry> starts = new ArrayList<>();
		for (SpeciesList.Entry e : all) {
			String n = SpeciesList.norm(e.name());
			if (q.isEmpty()) out.add(e);
			else if (n.startsWith(q) || e.id().startsWith(q)) starts.add(e);
			else if (n.contains(q) || e.id().contains(q)) out.add(e);
		}
		starts.addAll(out); // names that start with the search come first
		grid.shown = starts;
		grid.scroll = 0;
	}

	/** Test bench: search and return the first hits. */
	public String benchSearch(String q) {
		query = q;
		if (box != null) box.setText(q);
		filter();
		return q + " -> " + grid.shown.stream().limit(4).map(SpeciesList.Entry::name).toList();
	}

	final class Grid extends Comp {
		List<SpeciesList.Entry> shown = List.of();
		double scroll;
		static final int TW = 60, TH = 66;

		int cols() {
			return Math.max(1, (w - 6) / TW);
		}

		int tileW() {
			return (w - 6) / cols();
		}

		int contentH() {
			return (shown.size() + cols() - 1) / cols() * TH;
		}

		int at(double mx, double my) {
			int cols = cols(), tw = tileW();
			int col = (int) ((mx - x - 1) / tw), row = (int) ((my - y - 1 + scroll) / TH);
			int i = row * cols + col;
			return col >= 0 && col < cols && i >= 0 && i < shown.size() && my >= y && my < y + h ? i : -1;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.INPUT_BG, Theme.PANEL_BORDER);
			scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH() - (h - 2))));
			if (shown.isEmpty()) {
				Gfx.textCentered(g, "No Pokemon found", x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED);
				return;
			}
			int cols = cols(), tw = tileW();
			int first = (int) (scroll / TH) * cols, last = Math.min(shown.size() - 1, (int) ((scroll + h) / TH + 1) * cols + cols - 1);
			for (int i = first; i <= last; i++) {
				int tx = x + 1 + (i % cols) * tw, ty = y + 1 + (i / cols) * TH - (int) scroll;
				if (ty + TH < y + 1 || ty > y + h - 1) continue;
				SpeciesList.Entry e = shown.get(i);
				boolean hover = mx >= tx && mx < tx + tw && my >= Math.max(ty, y) && my < Math.min(ty + TH, y + h);
				boolean sel = chosen.test(e.id());
				int top = Math.max(ty, y + 1), bottom = Math.min(ty + TH - 2, y + h - 1);
				if (bottom <= top) continue;
				Gfx.fill(g, tx + 1, top, tw - 2, bottom - top, sel ? Theme.SELECTED : hover ? Theme.ROW_HOVER : Theme.PANEL);
				int ms = Math.min(tw - 8, TH - 20);
				int cy0 = Math.max(ty + 2, y + 1), cy1 = Math.min(ty + 2 + ms, y + h - 1);
				if (cy1 - cy0 > 4) {
					g.enableScissor(tx + 1, cy0, tx + tw - 1, cy1);
					boolean drawn = Models.drawSpecies(g, e.species(), tx + (tw - ms) / 2, ty + 2, ms, 1.1f);
					g.disableScissor();
					if (!drawn && ty + ms / 2 > y && ty + ms / 2 < y + h - 8) Gfx.textCentered(g, "?", tx + tw / 2, ty + ms / 2 - 2, Theme.TEXT_MUTED);
				}
				g.getMatrices().push();
				g.getMatrices().translate(0, 0, 150);
				int ny = ty + TH - 16;
				if (ny > y && ny + 8 < y + h)
					Gfx.textCentered(g, Gfx.trim(e.name(), tw - 4), tx + tw / 2, ny, sel ? Theme.WHITE : hover ? Theme.WHITE : Theme.TEXT);
				if (ty + 3 > y && e.dex() >= 1) Gfx.text(g, "#" + e.dex(), tx + 3, ty + 3, Theme.TEXT_MUTED);
				if (sel && ty + 3 > y) Gfx.icon(g, Icon.CHECK, tx + tw - 13, ty + 3, 10, Theme.GOOD, Theme.GOOD);
				g.getMatrices().pop();
			}
			if (contentH() > h - 2) {
				int ih = h - 2, barH = Math.max(10, ih * ih / contentH());
				int barY = y + 1 + (int) ((ih - barH) * (scroll / Math.max(1, contentH() - ih)));
				Gfx.fill(g, x + w - 4, barY, 2, barH, Theme.TEXT_MUTED);
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			int i = at(mx, my);
			if (i >= 0) toggle.accept(shown.get(i));
			return true;
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			scroll = Math.max(0, Math.min(scroll - amount * TH / 2.0, Math.max(0, contentH() - (h - 2))));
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
			SpeciesList.Entry e = shown.get(i);
			return e.name() + (e.dex() >= 1 ? "  #" + e.dex() : "") + "\n" + (chosen.test(e.id()) ? "Click: remove" : "Click: add");
		}
	}
}
