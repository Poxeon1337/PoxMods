package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.data.Data;
import dev.pox.poxbattle.data.TeamGen;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;

import java.util.*;
import java.util.function.Consumer;

/**
 * Pokemon picker of the team builder: tiles with the Pokemon's normal model (standing still) and its name, in
 * Pokedex order (forms right after their base Pokemon). A search box filters by name or type; Enter takes the first.
 */
public class SpeciesPopup extends Popup {
	private final KScreen owner;
	private final Consumer<Data.Species> pick;
	private final List<Data.Species> all;
	private final String current;
	private String query = "";
	private Grid grid;
	private Button showButton;
	/** Which Pokemon the picker shows (stays for the next time it opens). */
	static final String[] SHOWS = {"All", "Legendary", "Mythical"};
	private static String show = "All";

	public SpeciesPopup(KScreen owner, String current, Consumer<Data.Species> pick) {
		super("Pokemon");
		this.owner = owner;
		this.pick = pick;
		this.current = current;
		this.closeOnOutside = true;
		this.titleIcon = Icon.SEARCH;
		all = new ArrayList<>();
		// forms that only exist during a battle (Mega, Primal, Gigantamax, Zen Mode ...) are not picked here: a Mega
		// comes from its Mega Stone, the team builder shows its look
		for (Data.Species sp : Data.get().species) {
			String f = sp.forme() == null ? "" : sp.forme();
			// forms that come from an item (masks, plates, drives, Mega Stones ...) or only exist in a battle are chosen
			// with the item in the team builder; regional and Delta forms stay
			if (Data.itemOrBattleForm(sp) || f.contains("Mega") || f.contains("Primal") || f.contains("Gmax")) continue;
			all.add(sp);
		}
		// Pokedex order; numbers below 1 (Delta's own entries) at the end; same number: base form first
		all.sort(Comparator.<Data.Species>comparingDouble(s -> s.num() >= 1 ? s.num() : 1e6 - s.num())
			.thenComparing(s -> s.forme() == null || s.forme().isEmpty() ? 0 : 1).thenComparing(Data.Species::name));
		this.onEnter = () -> { if (grid != null && !grid.shown.isEmpty()) take(grid.shown.get(0)); };
	}

	@Override
	protected void build(int sw, int sh) {
		int w = Math.min(560, sw - 16), h = Math.min(380, sh - 16);
		center(sw, sh, w, h);
		TextBox box = add(new TextBox(owner, query, 40).placeholder("Search name or type...").onChange(q -> { query = q; filter(); }));
		int bw = Gfx.width("Legendary") + 22;
		box.bounds(x + 8, contentY() + 4, w - 16 - bw - 4, 16);
		Button[] sbRef = new Button[1];
		Button sb = add(new Button(show, () -> {
			int i = java.util.Arrays.asList(SHOWS).indexOf(show);
			show = SHOWS[(i + 1) % SHOWS.length];
			sbRef[0].label = show;
			filter();
		}));
		sbRef[0] = sb;
		showButton = sb;
		sb.activeWhen(() -> !show.equals("All"));
		sb.tip("Show: all Pokemon, only Legendary or only Mythical ones (click to change)");
		sb.bounds(x + w - 8 - bw, contentY() + 4, bw, 16);
		box.onEnter = onEnter;
		grid = add(new Grid());
		grid.bounds(x + 8, contentY() + 24, w - 16, h - (contentY() - y) - 54);
		add(new Button("Cancel", this::close)).bounds(x + w - 8 - 60, y + h - 24, 60, 18);
		filter();
		owner.focusText(box);
	}

	private void take(Data.Species s) {
		close();
		pick.accept(s);
	}

	private void filter() {
		if (grid == null) return;
		String q = query.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
		List<Data.Species> out = new ArrayList<>();
		for (Data.Species s : all) {
			String hay = (s.name() + String.join("", s.types())).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
			if (show.equals("Legendary") && !Data.get().isLegendary(s)) continue;
			if (show.equals("Mythical") && !Data.get().isMythical(s)) continue;
			if (q.isEmpty() || hay.contains(q)) out.add(s);
		}
		grid.shown = out;
		grid.scroll = 0;
	}

	/** Test bench: the filter and how many Pokemon it leaves. */
	public String benchShow(String sh) { show = sh; if (showButton != null) showButton.label = sh; filter(); return sh + "=" + grid.shown.size() + (grid.shown.isEmpty() ? "" : " (" + grid.shown.get(0).name() + " ...)"); }

	/** Scrollable grid of tiles; only the visible tiles draw their model. */
	final class Grid extends Comp {
		List<Data.Species> shown = List.of();
		double scroll;
		static final int TW = 64, TH = 72;

		int cols() { return Math.max(1, (w - 6) / TW); }
		int tileW() { return (w - 6) / cols(); }
		int contentH() { return (shown.size() + cols() - 1) / cols() * TH; }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.INPUT_BG, Theme.PANEL_BORDER);
			scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH() - (h - 2))));
			if (shown.isEmpty()) { Gfx.textCentered(g, "No Pokemon found", x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED); return; }
			int cols = cols(), tw = tileW();
			int first = (int) (scroll / TH) * cols, last = Math.min(shown.size() - 1, (int) ((scroll + h) / TH + 1) * cols + cols - 1);
			for (int i = first; i <= last; i++) {
				int tx = x + 1 + (i % cols) * tw, ty = y + 1 + (i / cols) * TH - (int) scroll;
				if (ty + TH < y + 1 || ty > y + h - 1) continue;
				Data.Species s = shown.get(i);
				boolean hover = mx >= tx && mx < tx + tw && my >= Math.max(ty, y) && my < Math.min(ty + TH, y + h);
				boolean sel = s.name().equals(current);
				int top = Math.max(ty, y + 1), bottom = Math.min(ty + TH - 2, y + h - 1);
				if (bottom <= top) continue;
				Gfx.fill(g, tx + 1, top, tw - 2, bottom - top, sel ? Theme.SELECTED : hover ? Theme.ROW_HOVER : Theme.PANEL);
				// model in the upper part of the tile, clipped to the tile and the grid
				int mh = TH - 18;
				int cy0 = Math.max(ty + 1, y + 1), cy1 = Math.min(ty + mh, y + h - 1);
				if (cy1 > cy0) {
					g.enableScissor(tx + 1, cy0, tx + tw - 1, cy1);
					boolean drawn = Models.drawFit(g, "tile", s.name(), Set.of(), tx + 3, ty + 12, tw - 6, mh - 12, 0.9f, 35);
					g.draw();
					g.disableScissor();
					com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, net.minecraft.client.MinecraftClient.IS_SYSTEM_MAC);
					if (!drawn && ty + mh / 2 > y && ty + mh / 2 < y + h - 8) Gfx.textCentered(g, "?", tx + tw / 2, ty + mh / 2 - 4, Theme.TEXT_MUTED);
				}
				int ny = ty + TH - 16;
				if (ny > y && ny + 8 < y + h) {
					String why = dev.pox.poxbattle.data.Rules.byName(dev.pox.poxbattle.Config.get().rules).speciesProblem(s, Data.get());
					int c = why != null ? Theme.DANGER : TeamGen.isSpecialForm(s) ? Theme.ACCENT_LIGHT : sel || hover ? Theme.WHITE : Theme.TEXT;
					Gfx.textCentered(g, Gfx.trim(s.name(), tw - 4), tx + tw / 2, ny, c);
					if (why != null && ty + 3 > y) Gfx.textRight(g, why, tx + tw - 3, ty + 3, Theme.DANGER);   // not allowed under the chosen rules
				}
				int dy = ty + 3;
				if (dy > y && dy + 8 < y + h && s.num() >= 1) Gfx.text(g, "#" + (int) s.num(), tx + 3, dy, Theme.TEXT_MUTED);
			}
			if (contentH() > h - 2) {
				int ih = h - 2, barH = Math.max(10, ih * ih / contentH());
				int barY = y + 1 + (int) ((ih - barH) * (scroll / Math.max(1, contentH() - ih)));
				Gfx.fill(g, x + w - 4, barY, 2, barH, Theme.LINE_A);
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			int cols = cols(), tw = tileW();
			int col = (int) ((mx - x - 1) / tw), row = (int) ((my - y - 1 + scroll) / TH);
			int i = row * cols + col;
			if (col >= 0 && col < cols && i >= 0 && i < shown.size()) take(shown.get(i));
			return true;
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			scroll = Math.max(0, Math.min(scroll - amount * TH / 2.0, Math.max(0, contentH() - (h - 2))));
			return true;
		}

		@Override
		public boolean interactive() { return true; }

		@Override
		public String tooltipAt(double mx, double my) {
			int cols = cols(), tw = tileW();
			int col = (int) ((mx - x - 1) / tw), row = (int) ((my - y - 1 + scroll) / TH);
			int i = row * cols + col;
			if (col < 0 || col >= cols || i < 0 || i >= shown.size()) return null;
			Data.Species s = shown.get(i);
			return s.name() + "\n" + String.join(" / ", s.types()) + (s.num() >= 1 ? "\n#" + (int) s.num() : "");
		}
	}
}
