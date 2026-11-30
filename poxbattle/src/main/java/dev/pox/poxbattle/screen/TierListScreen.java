package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;

/**
 * Tier list: every Pokemon of the Delta tier sheet by tier (Banned, S, A, A-, B, B-, C, D), with a search. For each
 * one it says whether it may be used under the rules chosen in the lobby (banned by the sheet, or kept out by the
 * preset: no Delta form, legendary). The banned moves and abilities of those rules stand under the tiers.
 */
public class TierListScreen extends PbScreen {
	private static String tier = "Banned";
	/** Test bench: which tier is shown. */
	public static void benchTier(String t) { tier = t; }
	private static String query = "";
	private TextBox search;
	private ListView list;
	private boolean wasLoaded;

	public TierListScreen(Screen parent) { super("PoxBattle tier list", parent); }

	private static int color(String t) {
		return switch (t) {
			case "Banned" -> Theme.DANGER;
			case "S" -> 0xFFE0A100;
			case "A", "A-" -> Theme.GOOD;
			case "B", "B-" -> Theme.ACCENT;
			default -> Theme.TEXT_MUTED;
		};
	}

	@Override
	protected void build() {
		Data d = Data.get();
		Rules rules = Rules.byName(Config.get().rules);
		wasLoaded = d.loaded() && d.tiers.loaded();
		root.add(new TitleBar(Icon.LIST, "PoxBattle", "Tier list · " + (d.tiers.source.isEmpty() ? "the Delta tiers" : "from the " + d.tiers.source) + ", and what the rules \"" + rules.name + "\" allow")).bounds(0, 0, width, TITLE_H);
		int top = top(), bottom = bottom();
		Map<String, List<String>> tiers = d.tiers.byTier();
		int lw = Math.min(150, width / 4);
		panel("Tiers", M, top, lw, bottom - top);
		if (!wasLoaded) { root.add(new Panel.Text(d.loaded() ? "The tier sheet is not available" : "Loading...", Theme.TEXT_MUTED)).bounds(M + 8, top + 24, lw - 16, 10); return; }
		if (!tiers.containsKey(tier) && !tier.equals("All")) tier = tiers.isEmpty() ? "All" : tiers.keySet().iterator().next();
		int y = top + 22;
		List<String> names = new ArrayList<>(tiers.keySet());
		names.add("All");
		for (String t : names) {
			int n = t.equals("All") ? tiers.values().stream().mapToInt(List::size).sum() : tiers.get(t).size();
			Button b = root.add(new Button((t.equals("Banned") || t.equals("All") ? t : t + " tier") + "  " + n, () -> { tier = t; rebuild(); }));
			b.activeWhen(() -> tier.equals(t));
			b.bounds(M + 8, y, lw - 16, 16);
			y += 18;
		}
		// what else the rules ban
		StringBuilder also = new StringBuilder();
		if (!rules.bannedMoves.isEmpty()) also.append("Banned moves: ").append(pretty(rules.bannedMoves, d, true));
		if (!rules.bannedAbilities.isEmpty()) also.append(also.length() > 0 ? "\n" : "").append("Banned abilities: ").append(pretty(rules.bannedAbilities, d, false));
		if (also.length() > 0 && bottom - y > 40) root.add(new Dialogs.Label(also.toString(), lw - 16)).bounds(M + 8, y + 6, lw - 16, bottom - y - 10);

		int x = M + lw + M, w = width - x - M;
		Panel p = panel(tier.equals("All") ? "All tiers" : tier.equals("Banned") ? "Banned" : tier + " tier", x, top, w, bottom - top);
		search = root.add(new TextBox(this, query, 40).placeholder("Search a Pokemon...").onChange(t -> { query = t; fill(); }));
		search.bounds(x + 8, top + 22, Math.min(220, w - 16), 16);
		list = root.add(new ListView());
		list.rowH = 22;
		list.frame = false;
		list.emptyText = "Nothing found";
		list.onSelect = r -> { if (r.data != null) client.setScreen(new PokedexScreen(this, (String) r.data)); };
		list.bounds(x + 4, top + 42, w - 8, bottom - top - 46);
		int shown = fill();
		p.rightText = shown + " Pokemon";
	}

	private static String pretty(Set<String> ids, Data d, boolean moves) {
		List<String> out = new ArrayList<>();
		for (String id : ids) {
			String n = id;
			if (moves && d.moveById.get(id) != null) n = d.moveById.get(id).name();
			else if (!moves && d.abilityById.get(id) != null) n = d.abilityById.get(id).name();
			out.add(n);
		}
		Collections.sort(out);
		return String.join(", ", out);
	}

	private int fill() {
		Data d = Data.get();
		Rules rules = Rules.byName(Config.get().rules);
		String q = Data.toId(query);
		List<ListView.Row> rows = new ArrayList<>();
		int n = 0;
		for (Map.Entry<String, List<String>> e : d.tiers.byTier().entrySet()) {
			if (!tier.equals("All") && !tier.equals(e.getKey())) continue;
			List<ListView.Row> part = new ArrayList<>();
			for (String id : e.getValue()) {
				Data.Species sp = d.speciesById.get(id);
				String name = sp == null ? d.tiers.nameOf(id) : sp.name();
				if (!q.isEmpty() && !Data.toId(name).contains(q)) continue;
				String why = sp == null ? null : rules.speciesProblem(sp, d);
				boolean banned = e.getKey().equals("Banned");
				String sub = (sp == null ? "not in the game data" : String.join(" / ", sp.types()))
					+ (why == null ? "" : why.equals("banned") ? "" : " · not allowed: " + why);
				ListView.Row r = new ListView.Row(name).sub(sub).right(banned ? "banned" : why != null ? "not allowed" : "allowed")
					.dot(banned || why != null ? Theme.DANGER : Theme.GOOD).data(sp == null ? null : name);
				if (banned) r.color(Theme.DANGER);
				if (sp != null && Config.get().models) r.icon((g, ix, iy, size) -> Models.portrait(g, "tier", name, Set.of(), ix, iy, size, false));
				part.add(r);
			}
			if (part.isEmpty()) continue;
			if (tier.equals("All")) {
				ListView.Row h = new ListView.Row((e.getKey().equals("Banned") ? "BANNED" : e.getKey() + " TIER") + " · " + part.size());
				h.header = true;
				h.color(color(e.getKey()));
				rows.add(h);
			}
			rows.addAll(part);
			n += part.size();
		}
		list.setRows(rows);
		return n;
	}

	@Override
	public void tick() {
		super.tick();
		Data d = Data.get();
		if (!wasLoaded && d.loaded() && d.tiers.loaded() && !hasPopup()) rebuild();
	}

	@Override
	protected String status() { return "Click a Pokemon for its Pokedex page · the rules are the ones chosen in the lobby"; }
}
