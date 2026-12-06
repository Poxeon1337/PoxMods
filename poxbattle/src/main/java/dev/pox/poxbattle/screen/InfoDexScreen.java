package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.data.Data;
import dev.pox.poxbattle.data.Ranked;
import dev.pox.poxbattle.render.ItemIcons;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;

/**
 * AbilityDex / ItemDex: every ability or item with search; the chosen one with its full description, what it does for
 * which Pokemon (Mega Stone, Z-Crystal, form item), the Pokemon that have the ability, and who uses it in Delta ranked.
 * Clicking a Pokemon opens it in the Pokedex.
 */
public class InfoDexScreen extends PbScreen {
	public enum Kind { ABILITY, ITEM }

	private final Kind kind;
	private static String queryA = "", queryI = "", lastA = "", lastI = "";
	private static boolean allForms, favOnly;
	private static double scrollA, scrollI;
	private String sel;
	private CatGrid list;

	public InfoDexScreen(Screen parent, Kind kind, String id) {
		super(kind == Kind.ABILITY ? "PoxBattle AbilityDex" : "PoxBattle ItemDex", parent);
		this.kind = kind;
		this.sel = id == null || id.isEmpty() ? (kind == Kind.ABILITY ? lastA : lastI) : Data.toId(id);
	}

	private String query() { return kind == Kind.ABILITY ? queryA : queryI; }

	@Override
	protected void build() {
		boolean ab = kind == Kind.ABILITY;
		root.add(new TitleBar(ab ? Icon.DEX_ABILITY : Icon.DEX_ITEM, "PoxBattle", ab ? "AbilityDex" : "ItemDex")).bounds(0, 0, width, TITLE_H);
		// one kind at a time: Abilities or Items (switch in the title bar), never mixed
		int sx = width - M;
		for (Kind k : new Kind[]{Kind.ITEM, Kind.ABILITY}) {
			String lab = k == Kind.ABILITY ? "Abilities" : "Items";
			int bw = Gfx.width(lab) + 14;
			sx -= bw;
			Button b = root.add(new Button(lab, () -> { if (k != kind) client.setScreen(new InfoDexScreen(parent, k, "")); }));
			b.activeWhen(() -> kind == k);
			b.tip(k == Kind.ABILITY ? "Show the abilities" : "Show the items");
			b.bounds(sx, 3, bw, 18);
			sx -= 2;
		}
		Data d = Data.get();
		int top = top(), bottom = bottom();
		int rw = Math.min(260, width / 3);
		int lw = width - 3 * M - rw;
		List<Data.Named> all = ab ? d.abilities : d.items;
		panel(ab ? "Abilities by what they do" : "Items by what they do", M, top, lw, bottom - top).rightText = (ab || !battleOnly ? all.size() : (int) all.stream().filter(n -> !Data.noBattleUse(n)).count()) + "";
		int y = top + 20;
		TextBox box = root.add(new TextBox(this, query(), 40).placeholder("Search name or description...").onChange(q -> {
			if (ab) queryA = q; else queryI = q;
			fill();
		}));
		box.bounds(M + 6, y, Math.min(240, lw - 12 - 20), 16);
		Button favB = root.add(new Button(Icon.STAR, () -> { favOnly = !favOnly; fill(); }));
		favB.activeWhen(() -> favOnly);
		favB.tip("Only your favourites");
		favB.bounds(M + 6 + Math.min(240, lw - 12 - 20) + 4, y, 16, 16);
		if (!ab) {
			// items that do nothing in a battle (Poke Balls, fossils, evolution items) are left out unless asked for
			String lab = "Battle items only";
			Button bo = root.add(new Button(lab, () -> { battleOnly = !battleOnly; rebuild(); }));
			bo.activeWhen(() -> battleOnly);
			bo.tip("On: only items that do something in a battle\nOff: Poke Balls, fossils and items that only evolve a Pokemon too");
			int bx = M + 6 + Math.min(240, lw - 12 - 20) + 24;
			if (bx + Gfx.width(lab) + 12 <= M + lw - 6) bo.bounds(bx, y, Gfx.width(lab) + 12, 16);
			else bo.bounds(0, 0, 0, 0);
		}
		y += 20;
		list = root.add(new CatGrid());
		list.emptyText = d.loaded() ? "Nothing matches the search" : "Loading data...";
		list.onSelect = id -> {
			sel = id;
			if (ab) { lastA = sel; scrollA = list.scroll; } else { lastI = sel; scrollI = list.scroll; }
			rebuild();
		};
		list.bounds(M + 4, y, lw - 8, bottom - y - 4);
		fill();
		list.scroll = ab ? scrollA : scrollI;
		if (list.scroll == 0) list.reveal();

		int rx = M + lw + M;
		Data.Named n = (ab ? d.abilityById : d.itemById).get(sel);
		panel(n == null ? (ab ? "Ability" : "Item") : n.name(), rx, top, rw, bottom - top);
		if (n == null) { root.add(new Panel.Text("Choose " + (ab ? "an ability" : "an item") + " on the left", Theme.TEXT_MUTED)).bounds(rx + 8, top + 24, rw - 16, 10); return; }
		int dy = top + 22;
		String favKind = ab ? dev.pox.poxbattle.data.Favorites.ABILITY : dev.pox.poxbattle.data.Favorites.ITEM;
		Button star = root.add(new Button("Favourite", () -> { dev.pox.poxbattle.data.Favorites.toggle(favKind, n.id()); rebuild(); }).withIcon(Icon.STAR));
		star.activeWhen(() -> dev.pox.poxbattle.data.Favorites.has(favKind, n.id()));
		star.bounds(rx + rw - 8 - Gfx.width("Favourite") - 24, top + 2, Gfx.width("Favourite") + 24, 14);
		int tx = rx + 8;
		if (!ab && ItemIcons.has(n.name())) { root.add(new Badge(n.name())).bounds(rx + 8, dy - 2, 16, 16); tx += 20; }
		String text = n.fullDesc() == null || n.fullDesc().isEmpty() ? "No description" : n.fullDesc();
		int lines = Math.max(1, Math.min(6, Gfx.width(text) / Math.max(1, rw - 16 - (tx - rx - 8)) + 1));
		root.add(new Dialogs.Label(text, rw - 16 - (tx - rx - 8))).bounds(tx, dy, rw - 16 - (tx - rx - 8), lines * 10);
		dy += lines * 10 + 8;

		// what the item does for which Pokemon
		List<String> facts = new ArrayList<>();
		if (!ab) {
			if (n.mega() != null && n.from() != null) facts.add("Mega Stone: " + n.from() + " becomes " + n.mega());
			if (n.zMove() != null) facts.add("Z-Crystal: " + (n.zFrom() == null ? "" : n.zFrom() + " becomes ") + n.zMove()
				+ (n.userList().isEmpty() ? "" : " for " + String.join(", ", n.userList())));
			for (Data.Species s : d.species) if (Data.requires(s, n.name()) && (n.mega() == null || !Data.toId(n.mega()).equals(s.id())))
				facts.add("Form: " + s.name() + " needs it");
		}
		for (String f : facts) {
			root.add(new Panel.Text(Gfx.trim(f, rw - 16), Theme.ACCENT_LIGHT)).tip(f).bounds(rx + 8, dy, rw - 16, 10);
			dy += 12;
			if (dy > top + (bottom - top) / 3) break;
		}
		if (!facts.isEmpty()) dy += 4;

		// who uses it in ranked (pages loaded so far)
		List<String> ranked = new ArrayList<>();
		for (Ranked.Share s : d.ranked.index) {
			Ranked.Usage u = d.ranked.peek(s.name());
			if (u == null) continue;
			for (Ranked.Share x : ab ? u.abilities : u.items)
				if (Data.toId(x.name()).equals(n.id()) && x.pct() >= 5) { ranked.add(d.pretty(s.name()) + String.format(Locale.ROOT, " %.0f%%", x.pct())); break; }
			if (ranked.size() >= 12) break;
		}
		String rk = ranked.isEmpty() ? "RANKED  no use found in the loaded pages" : "RANKED  " + String.join(" · ", ranked);
		root.add(new Panel.Text(Gfx.trim(rk, rw - 16), Theme.TEXT_DIM)).tip(ranked.isEmpty() ? "Delta ranked (the pages loaded so far)" : "Used in Delta ranked by:\n" + String.join("\n", ranked)).bounds(rx + 8, dy, rw - 16, 10);
		dy += 16;

		if (!ab) return;
		// Pokemon with the ability
		List<ListView.Row> rows = new ArrayList<>();
		int hidden = 0;
		for (Data.Species s : d.species) {
			String slot = null;
			for (Map.Entry<String, String> a : s.abilities().entrySet()) if (Data.toId(a.getValue()).equals(n.id())) slot = a.getKey();
			if (slot == null) continue;
			if (!allForms && hiddenForm(s)) { hidden++; continue; }
			ListView.Row r = new ListView.Row(s.name()).sub("H".equals(slot) ? "Hidden ability" : "Ability " + (Character.isDigit(slot.charAt(0)) ? Integer.parseInt(slot) + 1 : slot))
				.right(s.num() >= 1 ? "#" + (int) s.num() : "Delta").data(s.name());
			if ("H".equals(slot)) r.color(Theme.TEXT_DIM);
			if (Config.get().models) { String nm = s.name(); r.icon((g, x, yy, size) -> Models.portrait(g, "adx", nm, Set.of(), x, yy, size, false)); }
			rows.add(r);
		}
		int fw = Gfx.width("All forms") + 12;
		root.add(new Panel.Text("POKEMON WITH IT  " + rows.size() + (hidden > 0 ? " (+" + hidden + " battle forms)" : ""), Theme.TEXT_MUTED)).bounds(rx + 8, dy + 3, rw - 24 - fw, 10);
		Button af = root.add(new Button("All forms", () -> { allForms = !allForms; rebuild(); }));
		af.activeWhen(() -> allForms);
		af.tip("Also show Mega, Gigantamax and other battle-only forms");
		af.bounds(rx + rw - 8 - fw, dy, fw, 14);
		dy += 18;
		ListView mons = root.add(new ListView());
		mons.rowH = 20;
		mons.emptyText = "No Pokemon has it";
		mons.setRows(rows);
		mons.onSelect = r -> client.setScreen(new PokedexScreen(this, (String) r.data));
		mons.bounds(rx + 6, dy, rw - 12, bottom - dy - 4);
	}

	/** ItemDex: only items that do something in a battle (the usual view). */
	private static boolean battleOnly = true;
	private static Set<String> formItems;

	/** Items some form needs (masks, plates, drives, orbs ...), found once. */
	private static Set<String> formItems() {
		if (formItems != null) return formItems;
		Set<String> out = new HashSet<>();
		for (Data.Named n : Data.get().items) for (Data.Species sp : Data.get().species) if (Data.requires(sp, n.name())) { out.add(n.id()); break; }
		return formItems = out;
	}

	static boolean hiddenForm(Data.Species sp) {
		String f = sp.forme() == null ? "" : sp.forme();
		return Data.itemOrBattleForm(sp) || f.contains("Mega") || f.contains("Primal") || f.contains("Gmax");
	}

	private static final Map<String, String> CAT_A = new HashMap<>(), CAT_I = new HashMap<>();
	static final List<String> ORDER_A = List.of("Weather & terrain", "Type change", "Immunity & absorbing", "Healing", "Stat changes", "Damage boost", "Other");
	static final List<String> ORDER_I = List.of("Mega Stones", "Z-Crystals", "Form items", "Choice & boosts", "Healing", "Berries", "Other held items");

	/** What an ability does, from its description (first group that fits). */
	static String category(Data.Named n, boolean ab) {
		Map<String, String> cache = ab ? CAT_A : CAT_I;
		return cache.computeIfAbsent(n.id(), k -> {
			String t = (n.desc() == null ? "" : n.desc()).toLowerCase(Locale.ROOT);
			if (ab) {
				if (has(t, "rain", "sunlight", "sandstorm", "snow", "hail", "terrain", "weather")) return "Weather & terrain";
				if (has(t, "-type moves become", "moves become", "changes its type", "type changes", "becomes the type")) return "Type change";
				if (has(t, "immune", "immunity", "absorb", "draws ", "redirect", "is not affected", "cannot be")) return "Immunity & absorbing";
				if (has(t, "heal", "restores", "recover")) return "Healing";
				if (has(t, "raises", "lowers", "boost", "stat stage", "stats are")) return "Stat changes";
				if (has(t, "power", "damage", "1.5x", "1.3x", "1.2x", "critical")) return "Damage boost";
				return "Other";
			}
			if (n.mega() != null) return "Mega Stones";
			if (n.zMove() != null) return "Z-Crystals";
			if (formItems().contains(n.id())) return "Form items";
			if (n.name().endsWith(" Berry")) return "Berries";
			if (n.name().startsWith("Choice") || has(t, "power of", "1.2x", "1.3x", "1.5x", "boost", "raises", "damage")) return "Choice & boosts";
			if (has(t, "heal", "restores", "recover")) return "Healing";
			return "Other held items";
		});
	}

	private static boolean has(String t, String... words) {
		for (String w : words) if (t.contains(w)) return true;
		return false;
	}

	/** Test bench: how many items the list has with the battle filter on and off. */
	public static String benchItems() {
		int no = 0;
		StringBuilder b = new StringBuilder();
		for (Data.Named n : Data.get().items) if (Data.noBattleUse(n)) { if (no++ < 6) b.append(' ').append(n.name()).append(','); }
		return "all " + Data.get().items.size() + ", without battle use " + no + ":" + b;
	}

	private void fill() {
		if (list == null) return;
		Data d = Data.get();
		boolean ab = kind == Kind.ABILITY;
		String q = query().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
		List<Data.Named> src = new ArrayList<>(ab ? d.abilities : d.items);
		src.sort(Comparator.comparing(Data.Named::name));
		LinkedHashMap<String, List<Data.Named>> cats = new LinkedHashMap<>();
		for (String c : ab ? ORDER_A : ORDER_I) cats.put(c, new ArrayList<>());
		for (Data.Named n : src) {
			if (!q.isEmpty() && !(n.name() + " " + n.desc()).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "").contains(q)) continue;
			if (favOnly && !dev.pox.poxbattle.data.Favorites.has(ab ? dev.pox.poxbattle.data.Favorites.ABILITY : dev.pox.poxbattle.data.Favorites.ITEM, n.id())) continue;
			if (!ab && battleOnly && Data.noBattleUse(n)) continue;
			cats.get(category(n, ab)).add(n);
		}
		cats.values().removeIf(List::isEmpty);
		list.set(cats, sel, !ab);
		list.scroll = 0;
	}

	/**
	 * The abilities / items in boxes by what they do (weather, type change ... / Mega Stones, berries ...), the boxes
	 * flowing in 2-3 columns; scrolls.
	 */
	static final class CatGrid extends Comp {
		LinkedHashMap<String, List<Data.Named>> cats = new LinkedHashMap<>();
		String sel;
		boolean icons;
		double scroll;
		private final ScrollBar bar = new ScrollBar();
		String emptyText = "";
		java.util.function.Consumer<String> onSelect;
		private final List<int[]> boxes = new ArrayList<>();   // x, y, w, h of each box (scroll 0)
		private final List<String> keys = new ArrayList<>();
		private int contentH, laidW = -1;
		static final int ROW = 12;

		void set(LinkedHashMap<String, List<Data.Named>> c, String sel, boolean icons) { cats = c; this.sel = sel; this.icons = icons; laidW = -1; }

		private void layout() {
			if (laidW == w) return;
			laidW = w;
			boxes.clear(); keys.clear();
			int cols = w >= 420 ? 3 : w >= 260 ? 2 : 1, gap = 6, cw = (w - 4 - gap * (cols - 1)) / cols;
			int[] colY = new int[cols];
			for (Map.Entry<String, List<Data.Named>> e : cats.entrySet()) {
				int c = 0;
				for (int i = 1; i < cols; i++) if (colY[i] < colY[c]) c = i;
				int bh = 16 + e.getValue().size() * ROW + 4;
				boxes.add(new int[]{c * (cw + gap), colY[c], cw, bh});
				keys.add(e.getKey());
				colY[c] += bh + gap;
			}
			contentH = Arrays.stream(colY).max().orElse(0);
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			layout();
			scroll = Math.max(0, Math.min(Math.max(0, contentH - h), scroll));
			if (cats.isEmpty()) { Gfx.text(g, emptyText, x + 2, y + 4, Theme.TEXT_MUTED); return; }
			g.enableScissor(x, y, x + w, y + h);
			for (int i = 0; i < boxes.size(); i++) {
				int[] b = boxes.get(i);
				int bx = x + b[0], by = y + b[1] - (int) scroll;
				if (by + b[3] < y || by > y + h) continue;
				List<Data.Named> items = cats.get(keys.get(i));
				Gfx.box(g, bx, by, b[2], b[3], Theme.PANEL_LIGHT, Theme.PANEL_BORDER);
				Gfx.text(g, Gfx.trim(keys.get(i).toUpperCase(Locale.ROOT), b[2] - 30), bx + 5, by + 4, Theme.TEXT_MUTED);
				Gfx.textRight(g, String.valueOf(items.size()), bx + b[2] - 5, by + 4, Theme.TEXT_MUTED);
				for (int k = 0; k < items.size(); k++) {
					Data.Named n = items.get(k);
					int ry = by + 16 + k * ROW;
					if (ry + ROW < y || ry > y + h) continue;
					boolean s = n.id().equals(sel), hov = mx >= bx && mx < bx + b[2] && my >= ry && my < ry + ROW && my >= y && my < y + h;
					if (s || hov) Gfx.fill(g, bx + 2, ry, b[2] - 4, ROW, s ? Theme.SELECTED : Theme.ROW_HOVER);
					int tx = bx + 5;
					if (icons && ItemIcons.draw(g, n.name(), tx, ry + 1, 10)) tx += 12;
					Gfx.text(g, Gfx.trim(n.name(), bx + b[2] - 4 - tx), tx, ry + 2, s ? Theme.WHITE : Theme.TEXT);
				}
			}
			g.disableScissor();
			bar.draw(g, mx, my, x, y, w, h, contentH, scroll);
		}

		/** Scrolls so the selected entry is in view. */
		void reveal() {
			layout();
			for (int i = 0; i < boxes.size(); i++) {
				List<Data.Named> items = cats.get(keys.get(i));
				for (int k = 0; k < items.size(); k++)
					if (items.get(k).id().equals(sel)) { int ry = boxes.get(i)[1] + 16 + k * ROW; scroll = Math.max(0, ry - h / 3); return; }
			}
		}

		private Data.Named at(double mx, double my) {
			layout();
			for (int i = 0; i < boxes.size(); i++) {
				int[] b = boxes.get(i);
				int bx = x + b[0], by = y + b[1] - (int) scroll;
				if (mx < bx || mx >= bx + b[2] || my < by + 16 || my >= by + b[3] - 4) continue;
				int k = (int) ((my - by - 16) / ROW);
				List<Data.Named> items = cats.get(keys.get(i));
				if (k >= 0 && k < items.size()) return items.get(k);
			}
			return null;
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			layout();
			if (bar.click(mx, my, x, y, w, h, contentH, scroll)) { scroll = bar.scroll(my, y, h, contentH); return true; }
			Data.Named n = at(mx, my);
			if (n != null && onSelect != null) onSelect.accept(n.id());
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
			scroll = Math.max(0, Math.min(Math.max(0, contentH - h), scroll - amount * 30));
			return true;
		}

		@Override public boolean interactive() { return true; }

		@Override
		public String tooltipAt(double mx, double my) {
			Data.Named n = at(mx, my);
			return n == null ? null : n.name() + (n.desc() == null || n.desc().isEmpty() ? "" : "\n" + n.desc());
		}
	}

	/** An item's texture. */
	static final class Badge extends Comp {
		final String item;
		Badge(String item) { this.item = item; }
		@Override public void render(DrawContext g, int mx, int my, float delta) { ItemIcons.draw(g, item, x, y, w); }
		@Override public boolean over(double mx, double my) { return false; }
	}

	@Override
	protected String status() { return "Click a Pokemon to open it in the Pokedex"; }
}
