package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;

/**
 * Every Pokemon of the game data (Delta's own, Megas and other forms included) as a table sorted by one stat.
 * "Base stats": the six base stats and their total in columns. "At level N": the real value of the sorting stat -
 * a ranked Pokemon with its most used set ("usual"), every other one with full investment (252 EVs and a boosting
 * nature, "max"), your team's Pokemon with their own sets ("yours"); Speed also with Choice Scarf and in Tailwind.
 */
public class StatListScreen extends PbScreen {
	private static final String[] NAMES = {"HP", "Atk", "Def", "SpA", "SpD", "Spe", "Total"};
	private static final String[] LONG = {"HP", "Attack", "Defense", "Sp. Atk", "Sp. Def", "Speed", "Base stat total"};
	private static final String[] KEYS = {"hp", "atk", "def", "spa", "spd", "spe"};
	private static final String[] BOOST = {"Serious", "Adamant", "Bold", "Modest", "Calm", "Jolly"};
	private static final String[] SHOW = {"All Pokemon", "Fully evolved", "Megas", "Delta ranked"};
	private static int stat = 5, show;
	private static boolean atLevel;
	private static String query = "";
	private static double scroll;

	private ListView list;
	private Panel panel;
	private int lv;
	private String teamName = "";

	public StatListScreen(Screen parent) { super("PoxBattle stat list", parent); }

	private record Row(Data.Species sp, int sort, int value, String how, boolean mine, String item) {}

	@Override
	protected void build() {
		root.add(new TitleBar(Icon.LIST, "PoxBattle", "Stat ranking · every Pokemon, Megas and Delta's own included")).bounds(0, 0, width, TITLE_H);
		int top = top(), bottom = bottom();
		Rules rules = Rules.byName(Config.get().rules);
		lv = rules.level > 0 ? rules.level : 100;
		if (atLevel && stat == 6) stat = 5;
		int x = M;
		for (int i = 0; i < (atLevel ? 6 : 7); i++) {
			int k = i, bw = Gfx.width(NAMES[i]) + 12;
			Button b = root.add(new Button(NAMES[i], () -> { stat = k; scroll = 0; rebuild(); }));
			b.activeWhen(() -> stat == k);
			b.tip("Sort by " + LONG[i]);
			b.bounds(x, top, bw, 16);
			x += bw + 2;
		}
		x += 6;
		for (int i = 0; i < 2; i++) {
			boolean level = i == 1;
			String label = level ? "At level " + lv : "Base stats";
			int bw = Gfx.width(label) + 12;
			Button b = root.add(new Button(label, () -> { atLevel = level; scroll = 0; rebuild(); }));
			b.activeWhen(() -> atLevel == level);
			b.tip(level ? "The real value in a battle: most used ranked set, else 252 EVs and a boosting nature" : "The six base stats and their total");
			b.bounds(x, top, bw, 16);
			x += bw + 2;
		}
		List<String> names = Teams.names();
		teamName = names.contains(Config.get().team) ? Config.get().team : names.isEmpty() ? "" : names.get(0);
		int tw = Math.min(150, width / 4);
		root.add(new Button(teamName.isEmpty() ? "No team" : "Team: " + teamName, () -> {
			Menu m = new Menu(width - M - tw, top + 18);
			for (String n : names) m.item(n, "", () -> { Config.get().team = n; Config.save(); rebuild(); });
			openPopup(m);
		}).withIcon(Icon.ARROW_DOWN).tip("Your team's Pokemon are marked blue")).bounds(width - M - tw, top, tw, 16);

		panel = panel(LONG[stat] + (atLevel ? " at level " + lv : ""), M, top + 22, width - 2 * M, bottom - top - 22);
		int sw = Math.min(160, (width - 2 * M) / 3);
		TextBox search = root.add(new TextBox(this, query, 40).placeholder("Search a Pokemon or type...").onChange(t -> { query = t; scroll = 0; fill(); }));
		search.bounds(M + 8, top + 42, sw, 16);
		Button sh = root.add(new Button(SHOW[show], () -> { show = (show + 1) % SHOW.length; scroll = 0; rebuild(); }));
		sh.tip("Which Pokemon are listed: all - fully evolved only - Megas only - only those of the Delta ranked usage");
		sh.bounds(M + 12 + sw, top + 42, Math.min(96, Gfx.width("Fully evolved") + 14), 16);

		list = root.add(new ListView());
		list.rowH = 22;
		list.frame = false;
		list.emptyText = Data.get().loaded() ? "Nothing found" : "Loading...";
		list.cellW = atLevel ? 48 : 28;
		list.cellHi = atLevel ? 1 : stat;
		list.bounds(M + 4, top + 62, width - 2 * M - 8, bottom - top - 66);
		list.onSelect = r -> { scroll = list.scroll; if (r.data != null) client.setScreen(new PokedexScreen(this, (String) r.data)); };
		// the titles of the columns, above the values
		String[] heads = atLevel ? (stat == 5 ? new String[]{"Base", "Lv " + lv, "Scarf", "Tailwind"} : new String[]{"Base", "Lv " + lv}) : new String[]{"HP", "Atk", "Def", "SpA", "SpD", "Spe", "BST"};
		ListView lref = list;
		root.add(new Comp() {
			@Override
			public void render(DrawContext g, int mx, int my, float delta) {
				for (int i = 0; i < heads.length; i++)
					Gfx.textRight(g, heads[i].toUpperCase(), lref.cellRight(i, heads.length), y + 4, i == lref.cellHi ? Theme.TEXT : Theme.TEXT_MUTED);
			}
		}).bounds(M + 4, top + 42, width - 2 * M - 8, 16);
		fill();
		list.scroll = scroll;
	}

	private void fill() {
		Data d = Data.get();
		Rules rules = Rules.byName(Config.get().rules);
		String q = query.trim().toLowerCase(Locale.ROOT);
		Set<String> ranked = new HashSet<>();
		for (Ranked.Share s : d.ranked.index) ranked.add(Data.toId(s.name()));
		Map<String, TeamSet> mine = new LinkedHashMap<>();
		if (!teamName.isEmpty()) for (TeamSet t : Teams.load(teamName)) if (!t.species.isEmpty()) mine.put(Data.toId(t.species), t);

		List<Row> rows = new ArrayList<>();
		for (Data.Species sp : d.species) {
			if (sp.stats() == null || sp.stats().isEmpty()) continue;
			boolean mega = sp.forme() != null && sp.forme().contains("Mega");
			if (show == 1 && ((sp.evos() != null && !sp.evos().isEmpty()) || mega)) continue;
			if (show == 2 && !mega) continue;
			if (show == 3 && !ranked.contains(sp.id())) continue;
			if (!q.isEmpty() && !sp.name().toLowerCase(Locale.ROOT).contains(q) && sp.types().stream().noneMatch(t -> t.toLowerCase(Locale.ROOT).equals(q))) continue;
			int base = stat == 6 ? total(sp) : sp.stats().getOrDefault(KEYS[stat], 0);
			if (!atLevel) { rows.add(new Row(sp, base, base, "", mine.containsKey(sp.id()), "")); continue; }
			TeamSet usual = ranked.contains(sp.id()) && d.ranked.peek(sp.name()) != null ? TeamGen.set(sp.name(), 0, rules, d) : null;
			if (usual != null && !usual.moves.isEmpty()) {
				int v = usual.stats(sp, lv)[stat];
				rows.add(new Row(sp, v, v, "usual", false, usual.item));
			} else {
				TeamSet max = new TeamSet();
				max.species = sp.name();
				max.evs[stat] = 252;
				max.nature = BOOST[stat];
				int v = max.stats(sp, lv)[stat];
				rows.add(new Row(sp, v, v, "max", false, ""));
			}
		}
		if (atLevel) for (TeamSet t : mine.values()) {
			Data.Species sp = d.speciesById.get(Data.toId(t.species));
			if (sp == null) continue;
			int v = t.stats(sp, lv)[stat];
			rows.add(new Row(sp, v, v, "yours", true, t.item));
		}
		rows.sort(Comparator.comparingInt((Row r) -> -r.sort()).thenComparing(r -> !r.mine()).thenComparing(r -> r.sp().name()));

		List<ListView.Row> lr = new ArrayList<>();
		int rank = 0, last = Integer.MIN_VALUE, place = 0;
		for (Row r : rows) {
			Data.Species sp = r.sp();
			boolean own = atLevel && r.mine();
			if (!own) { rank++; if (r.sort() != last) { place = rank; last = r.sort(); } }
			String tier = d.tiers.tier(sp.name());
			String sub = String.join(" / ", sp.types()) + (tier.isEmpty() ? "" : " · " + (tier.equals("Banned") ? "banned" : tier + " tier"))
				+ (atLevel ? " · " + r.how() + (Data.toId(r.item()).equals("choicescarf") ? " · holds a Scarf" : "") : "");
			ListView.Row row = new ListView.Row((own ? "▶ " : place + ". ") + sp.name()).sub(sub).data(sp.name());
			if (atLevel) {
				String base = String.valueOf(sp.stats().getOrDefault(KEYS[stat], 0));
				row.cells(stat == 5 ? new String[]{base, String.valueOf(r.value()), String.valueOf(r.value() * 3 / 2), String.valueOf(r.value() * 2)} : new String[]{base, String.valueOf(r.value())});
			} else {
				String[] c = new String[7];
				for (int i = 0; i < 6; i++) c[i] = String.valueOf(sp.stats().getOrDefault(KEYS[i], 0));
				c[6] = String.valueOf(total(sp));
				row.cells(c);
			}
			if (r.mine()) row.color(Theme.ACCENT_LIGHT).dot(Theme.ACCENT);
			String head = sp.name();
			if (Config.get().models) row.icon((g, ix, iy, sz) -> Models.portrait(g, "stat", head, Set.of(), ix, iy, sz, false));
			lr.add(row);
		}
		list.setRows(lr);
		panel.rightText = !d.loaded() ? "loading" : rank + " Pokemon" + (atLevel ? " · usual = most used ranked set, max = 252 EVs + nature" : "");
	}

	/** Test bench: sorting stat, base stats or values at level, and which Pokemon. */
	public void benchMode(int s, boolean level, int which) { stat = s; atLevel = level; show = which; query = ""; scroll = 0; rebuild(); }
	public int benchRows() { return list.rows.size(); }

	private static int total(Data.Species sp) {
		int t = 0;
		for (String k : KEYS) t += sp.stats().getOrDefault(k, 0);
		return t;
	}

	@Override
	protected String status() { return "Click a Pokemon for its Pokedex page · blue = your team · same value, same place"; }
}
