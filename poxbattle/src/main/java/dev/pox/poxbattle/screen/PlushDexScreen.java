package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.data.Data;
import dev.pox.poxbattle.render.Plushes;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;

/**
 * PlushDex: the Delta server's plushies, one entry per Pokemon sorted by name, with all its plush variants (Delta,
 * Molten, Steampunk, Christmas ...) and colours (normal, Shiny, Golden). The plush is shown large and can be turned
 * (drag, arrow buttons; scroll zooms; nothing turns by itself). Needs the server's resource pack.
 */
public class PlushDexScreen extends PbScreen {
	private static String query = "", base = "", variant = "default", color = "";
	private static double scroll;
	private float yaw = -25, pitch = 10, zoom = 1;
	private TileGrid list;
	private static String sortBy = "Name", theme = "All";

	public PlushDexScreen(Screen parent) { this(parent, ""); }

	/** Opens on the plushies of one Pokemon (from the Pokedex). */
	public PlushDexScreen(Screen parent, String pokemon) {
		super("PoxBattle PlushDex", parent);
		if (pokemon != null && !pokemon.isEmpty()) {
			List<Plushes.Plush> l = Plushes.of(pokemon);
			if (!l.isEmpty()) { base = l.get(0).base(); variant = l.get(0).variant(); color = ""; query = ""; scroll = -1; }
		}
	}

	/** Opens on one plush (from the list of new textures). */
	public PlushDexScreen(Screen parent, String plushBase, String plushVariant, String plushColor) {
		super("PoxBattle PlushDex", parent);
		base = plushBase; variant = plushVariant; color = plushColor == null ? "" : plushColor; query = ""; scroll = -1;
	}

	/** The Pokemon (bases) in name order, each with its plushies. */
	private static LinkedHashMap<String, List<Plushes.Plush>> groups() {
		LinkedHashMap<String, List<Plushes.Plush>> g = new LinkedHashMap<>();
		for (Plushes.Plush p : Plushes.all()) g.computeIfAbsent(p.base(), k -> new ArrayList<>()).add(p);
		return g;
	}

	private Plushes.Plush current(List<Plushes.Plush> of) {
		for (Plushes.Plush p : of) if (p.variant().equals(variant)) return p;
		return of.isEmpty() ? null : of.get(0);
	}

	@Override
	protected void build() {
		LinkedHashMap<String, List<Plushes.Plush>> groups = groups();
		root.add(new TitleBar(Icon.DEX_PLUSH, "PoxBattle", "PlushDex")).bounds(0, 0, width, TITLE_H);
		int top = top(), bottom = bottom();
		int lw = Math.min(250, width / 3);
		Panel lp = panel("Plushies", M, top, lw, bottom - top);
		boolean filtered = !theme.equals("All") || !sortBy.equals("Name");
		int fbw = Gfx.width("Filter" + (theme.equals("All") ? "" : " (1)")) + 26;
		TextBox box = root.add(new TextBox(this, query, 30).placeholder("Search Pokemon or theme...").onChange(q -> { query = q; scroll = 0; fill(groups); }));
		box.bounds(M + 6, top + 20, lw - 12 - fbw - 4, 16);
		Button fb0 = root.add(new Button("Filter" + (theme.equals("All") ? "" : " (1)"), null).withIcon(Icon.FILTER));
		fb0.action = () -> openPopup(new TileGrid.FilterPopup(M + lw, top + 20, List.of(
			new TileGrid.FilterPopup.Group("Sort by", List.of("Name", "Theme", "Variants"), () -> sortBy, v -> sortBy = v),
			new TileGrid.FilterPopup.Group("Theme", themes(), () -> theme, v -> theme = v)),
			() -> { scroll = 0; rebuild(); }, () -> { sortBy = "Name"; theme = "All"; }));
		if (filtered) fb0.style(Button.Style.ACCENT);
		fb0.tip("Sort by name, theme or number of variants; show one theme");
		fb0.bounds(M + lw - 6 - fbw, top + 20, fbw, 16);
		list = root.add(new TileGrid());
		list.emptyText = Plushes.all().isEmpty() ? "No plushies: needs the Delta server's resource pack" : "Nothing matches the search";
		list.onSelect = t -> {
			String key = (String) t.data;
			base = key.contains("|") ? key.substring(0, key.indexOf('|')) : key;
			List<Plushes.Plush> of = groups.getOrDefault(base, List.of());
			if (key.contains("|")) variant = key.substring(key.indexOf('|') + 1);
			else { Plushes.Plush p = current(of); variant = p == null ? "default" : p.variant(); }
			Plushes.Plush p = current(of);
			if (p != null && !p.colors().contains(color)) color = "";
			scroll = list.scroll;
			rebuild();
		};
		list.bounds(M + 4, top + 40, lw - 6, bottom - top - 42);
		fill(groups);
		lp.rightText = Plushes.all().size() + "";

		int rx = M + lw + M, rw = width - rx - M;
		List<Plushes.Plush> of = groups.getOrDefault(base, List.of());
		Plushes.Plush p = current(of);
		Panel vp = panel(p == null ? "Plush" : p.name(), rx, top, rw, bottom - top);
		if (p == null) {
			root.add(new Panel.Text(Plushes.all().isEmpty() ? "The plushies come with the Delta server's resource pack (join the server once)."
				: "Choose a Pokemon on the left", Theme.TEXT_MUTED)).bounds(rx + 8, top + 24, rw - 16, 10);
			return;
		}
		vp.rightText = of.size() + (of.size() == 1 ? " plush" : " plushies");
		// variants
		int bx = rx + 8, by = top + 20;
		for (Plushes.Plush v : of) {
			int bw = Gfx.width(v.variantName()) + 12;
			if (bx + bw > rx + rw - 8) { bx = rx + 8; by += 18; }
			Button b = root.add(new Button(v.variantName(), () -> { variant = v.variant(); if (!v.colors().contains(color)) color = ""; rebuild(); }));
			b.activeWhen(() -> variant.equals(v.variant()));
			b.bounds(bx, by, bw, 16);
			bx += bw + 4;
		}
		int vy = by + 22, vh = bottom - vy - 26;
		root.add(new View(p)).bounds(rx + 8, vy, rw - 16, vh);
		// colours inside the picture, top left
		int cx = rx + 12;
		for (String c : p.colors()) {
			String label = c.isEmpty() ? "Normal" : c.equals("shiny") ? "Shiny" : "Golden";
			int cw = Gfx.width(label) + 12;
			Button b = root.add(new Button(label, () -> { color = c; rebuild(); }));
			b.activeWhen(() -> color.equals(c));
			b.bounds(cx, vy + 4, cw, 14);
			cx += cw + 3;
		}
		if (dev.pox.poxbattle.dev.Dev.PRESENT) {
			// save the plush as it is shown (variant, colour, the way it is turned)
			int ex = cx + 4, ey = vy + 19;
			Button exp = root.add(new Button("Export", () -> {
				float ya = yaw, pi = pitch;
				String col = color;
				dev.pox.poxbattle.dev.Dev.exportMenu(this, ex, ey, p.base() + "_plush" + (p.variant().equals("default") ? "" : "_" + p.variant()) + (col.isEmpty() ? "" : "_" + col),
					(g, bx2, by2, bw2, bh2) -> Plushes.draw(g, p, col, bx2, by2, bw2, bh2, ya, pi, 0.9f), p.model(), List.of(p.texture(col)));
			}).withIcon(Icon.DOWNLOAD));
			exp.tip("Save this plush in the colour shown: picture, Blockbench files or 3D file");
			exp.bounds(ex, vy + 4, Gfx.width("Export") + 24, 14);
		}
		// turn buttons, bottom right inside
		int tb = rx + rw - 8 - 3 * 20 - 4;
		root.add(new Button(Icon.ARROW_LEFT, () -> yaw += 30).tip("Turn left")).bounds(tb, vy + vh - 22, 18, 18);
		root.add(new Button(Icon.RESET, () -> { yaw = -25; pitch = 10; zoom = 1; }).tip("Front view")).bounds(tb + 20, vy + vh - 22, 18, 18);
		root.add(new Button(Icon.ARROW_RIGHT, () -> yaw -= 30).tip("Turn right")).bounds(tb + 40, vy + vh - 22, 18, 18);
		root.add(new Panel.Text(Gfx.trim(p.model().getPath().replaceFirst(".*/", "") + " · " + p.colors().size() + " colours", rw - 160), Theme.TEXT_MUTED))
			.bounds(rx + rw - 8 - Math.min(rw - 160, 260), bottom - 16, Math.min(rw - 160, 260), 10);
	}

	/** The themes (plush variants) there are: Normal first, then by name. */
	private static List<String> themes() {
		TreeSet<String> t = new TreeSet<>();
		for (Plushes.Plush p : Plushes.all()) if (!p.variant().equals("default")) t.add(p.variantName());
		List<String> out = new ArrayList<>(List.of("All", "Normal"));
		out.addAll(t);
		return out;
	}

	private void fill(LinkedHashMap<String, List<Plushes.Plush>> groups) {
		if (list == null) return;
		String q = query.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
		List<TileGrid.Tile> tiles = new ArrayList<>();
		boolean models = Config.get().models;
		if (sortBy.equals("Theme")) {
			// one tile per plush, grouped by theme
			Map<String, List<Plushes.Plush>> byTheme = new TreeMap<>((a, b) -> a.equals("Normal") ? (b.equals("Normal") ? 0 : -1) : b.equals("Normal") ? 1 : a.compareTo(b));
			for (Plushes.Plush p : Plushes.all()) {
				if (!theme.equals("All") && !p.variantName().equals(theme)) continue;
				String name = p.name().split(" · ")[0];
				if (!q.isEmpty() && !(name + " " + p.variantName()).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "").contains(q)) continue;
				byTheme.computeIfAbsent(p.variantName(), k -> new ArrayList<>()).add(p);
			}
			for (Map.Entry<String, List<Plushes.Plush>> e : byTheme.entrySet()) {
				tiles.add(TileGrid.Tile.header(e.getKey() + "  " + e.getValue().size()));
				for (Plushes.Plush p : e.getValue())
					tiles.add(new TileGrid.Tile(p.name().split(" · ")[0], p.variantName(), p.base() + "|" + p.variant(),
						models ? (g, x, y, size) -> Plushes.draw(g, p, "", x, y, size, size, -25, 10, 1.25f) : null));
			}
			list.setTiles(tiles);
			list.selected = base + "|" + variant;
		} else {
			List<Map.Entry<String, List<Plushes.Plush>>> es = new ArrayList<>(groups.entrySet());
			if (sortBy.equals("Variants")) es.sort(Comparator.comparingInt(e -> -e.getValue().size()));
			for (Map.Entry<String, List<Plushes.Plush>> e : es) {
				List<Plushes.Plush> of = e.getValue();
				if (!theme.equals("All") && of.stream().noneMatch(p -> p.variantName().equals(theme))) continue;
				String name = of.get(0).name().split(" · ")[0];
				StringBuilder vars = new StringBuilder();
				for (Plushes.Plush p : of) if (!p.variant().equals("default")) vars.append(vars.length() == 0 ? "" : ", ").append(p.variantName());
				if (!q.isEmpty() && !(name + " " + vars).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "").contains(q)) continue;
				Plushes.Plush first = theme.equals("All") ? of.get(0) : of.stream().filter(p -> p.variantName().equals(theme)).findFirst().orElse(of.get(0));
				tiles.add(new TileGrid.Tile(name, of.size() == 1 ? "1 plush" : of.size() + " plushies", e.getKey(),
					models ? (g, x, y, size) -> Plushes.draw(g, first, "", x, y, size, size, -25, 10, 1.25f) : null));
			}
			list.setTiles(tiles);
			list.selected = base;
		}
		if (scroll < 0) { list.reveal(); scroll = list.scroll; }
		else list.scroll = Math.max(0, scroll);
	}

	/** The plush, large; drag to turn, scroll to zoom. */
	final class View extends Comp {
		final Plushes.Plush p;
		View(Plushes.Plush p) { this.p = p; }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.INPUT_BG, Theme.PANEL_BORDER);
			if (!Config.get().models) { Gfx.textCentered(g, "3D models are off (Settings)", x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED); return; }
			g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
			boolean ok = Plushes.draw(g, p, color, x + 10, y + 22, w - 20, h - 50, yaw, pitch, 0.9f * zoom);
			g.disableScissor();
			if (!ok) Gfx.textCentered(g, "This plush could not be loaded", x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED);
		}

		@Override public boolean click(double mx, double my, int button) { return button == 0; }

		@Override
		public void drag(double mx, double my, int button, double dx, double dy) {
			yaw -= (float) dx * 0.8f;
			pitch = Math.max(-30, Math.min(60, pitch + (float) dy * 0.5f));
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			zoom = (float) Math.max(0.5, Math.min(2.5, zoom * Math.pow(1.12, amount)));
			return true;
		}
	}

	@Override
	protected String status() {
		String note = dev.pox.poxbattle.dev.Dev.exportNote();
		return note.isEmpty() ? Plushes.all().size() + " plushies of " + groups().size() + " Pokemon · drag to turn · scroll to zoom" : note;
	}

	/** Test bench: sort order. */
	public void benchSort(String s) { sortBy = s; scroll = -1; rebuild(); }

	/** Test bench: turns the plush. */
	public void benchTurn(float d) { yaw += d; }
}
