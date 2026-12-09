package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.PoxBattle;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;

/**
 * Team analysis: type matchups of the whole team, the team building checklist ({@link Checklist}), speed order next to the most used ranked Pokemon,
 * and the threats among them (one-on-one numbers from the engine's damage formula, their most common set).
 */
public class AnalysisScreen extends PbScreen {
	static final int THREATS = 24;
	private final String teamName;
	private final List<TeamSet> team;
	private final Rules rules;
	private Analysis.Result result;
	private boolean running;
	private String state = "Loading ranked usage...";
	private int ticks;
	private Analysis.Threat selected;

	public AnalysisScreen(Screen parent, String teamName, List<TeamSet> team) {
		super("PoxBattle team analysis", parent);
		this.teamName = teamName;
		this.team = team.stream().filter(t -> !t.species.isEmpty()).map(TeamSet::copy).toList();
		this.rules = Rules.byName(Config.get().rules);
		Data.get().ranked.prefetch(THREATS + 10);
	}

	@Override
	public void tick() {
		super.tick();
		ticks++;
		if (result != null || running || !Data.get().loaded()) return;
		Data d = Data.get();
		// waits up to ~8 s for the usage pages, then uses what is there (none at all: matchups and roles only)
		List<TeamSet> threats = d.ranked.index.isEmpty() && ticks < 60 ? null : Analysis.topSets(THREATS, rules, d, ticks > 160 || !d.ranked.available);
		if (threats == null) return;
		// the S rank Pokemon are threats too, used much or not (the checklist asks for an answer to each)
		threats = new ArrayList<>(threats);
		Set<String> have = new HashSet<>();
		for (TeamSet t : threats) have.add(Data.toId(t.species));
		for (String id : d.tiers.byTier().getOrDefault("S", List.of())) {
			Data.Species sp = d.speciesById.get(id);
			if (sp == null || !have.add(id)) continue;
			TeamSet t = TeamGen.set(sp.name(), 0, rules, d);
			if (t != null && !t.moves.isEmpty()) threats.add(t);
		}
		running = true;
		state = "Calculating...";
		Analysis.run(team, threats, rules).whenComplete((r, err) -> client.execute(() -> {
			running = false;
			if (err != null) { state = "Analysis failed: " + err.getMessage(); PoxBattle.LOG.warn("PoxBattle analysis", err); result = new Analysis.Result(); }
			else { result = r; state = ""; if (!r.threats.isEmpty()) selected = r.threats.get(0); }
			rebuild();
		}));
	}

	@Override
	protected void build() {
		root.add(new TitleBar(Icon.SEARCH, "PoxBattle", "Team analysis · " + teamName + " · " + rules.name)).bounds(0, 0, width, TITLE_H);
		int top = top(), bottom = bottom();
		int gw = Math.min(270, width * 2 / 5), mw = Math.min(170, width / 4);
		int mx = M + gw + M, tx = mx + mw + M, tw = width - tx - M;
		Data d = Data.get();

		panel("Type matchups", M, top, gw, bottom - top).rightText = "damage taken";
		root.add(new Grid()).bounds(M + 6, top + 20, gw - 12, bottom - top - 24);

		// checklist: what the team needs, what is nice to have, the meta
		int rolesH = Math.max(80, (bottom - top - M) * 62 / 100);
		Panel cp = panel("Checklist", mx, top, mw, rolesH);
		ListView check = root.add(new ListView());
		check.rowH = 12;
		check.emptyText = result == null ? state : "No Pokemon in the team";
		List<ListView.Row> crows = new ArrayList<>();
		if (result != null && !result.mine.isEmpty()) {
			List<Checklist.Item> items = Checklist.of(team, result, d, rules.level);
			int need = 0, needOk = 0;
			String group = "";
			for (Checklist.Item it : items) {
				if (!it.group().equals(group)) { group = it.group(); crows.add(ListView.Row.header(group)); }
				if (it.group().equals(Checklist.NEEDS)) { need++; if (it.ok()) needOk++; }
				boolean soft = !it.group().equals(Checklist.NEEDS) && !it.group().equals(Checklist.META);
				ListView.Row row = new ListView.Row(it.name()).right(it.note()).tip(it.name() + "\n" + it.tip());
				row.dot(it.ok() ? Theme.GOOD : soft ? Theme.TEXT_MUTED : Theme.CONFLICT);
				row.color(it.ok() ? Theme.TEXT : soft ? Theme.TEXT_MUTED : Theme.CONFLICT);
				crows.add(row);
			}
			cp.rightText = needOk + "/" + need + " needs";
		}
		check.setRows(crows);
		check.bounds(mx + 4, top + 20, mw - 8, rolesH - 22);

		// speed order: your Pokemon among the most used ones
		int sy = top + rolesH + M;
		panel("Speed order", mx, sy, mw, bottom - sy).rightText = "Lv " + (rules.level > 0 ? rules.level : 100);
		ListView speed = root.add(new ListView());
		speed.rowH = 13;
		speed.emptyText = state.isEmpty() ? "No data" : state;
		List<ListView.Row> rows = new ArrayList<>();
		if (result != null) {
			record Entry(String name, int spe, String note, boolean mine) {}
			List<Entry> all = new ArrayList<>();
			for (Analysis.Mon m : result.mine) all.add(new Entry(m.species, m.scarf ? m.speed * 3 / 2 : m.speed, m.scarf ? "Scarf" : "", true));
			for (Analysis.Threat t : result.threats) all.add(new Entry(t.species, t.speed, Data.toId(t.item).equals("choicescarf") ? "Scarf" : "", false));
			all.sort(Comparator.comparingInt(Entry::spe).reversed());
			for (Entry e : all) {
				ListView.Row r = new ListView.Row(e.name()).right(e.spe() + (e.note().isEmpty() ? "" : " " + e.note()));
				r.color(e.mine() ? Theme.ACCENT_LIGHT : Theme.TEXT_DIM);
				if (e.mine()) r.dot(Theme.ACCENT);
				rows.add(r);
			}
		}
		speed.setRows(rows);
		speed.bounds(mx + 4, sy + 20, mw - 8, bottom - sy - 22);

		// threats
		Panel tp = panel("Threats", tx, top, tw, bottom - top);
		tp.rightText = result == null ? "" : "top " + result.threats.size() + " ranked";
		int listH = (bottom - top - 22) * 55 / 100;
		ListView list = root.add(new ListView());
		list.rowH = 20;
		list.emptyText = result == null ? state : d.ranked.index.isEmpty() ? "Needs the Delta ranked usage (online)" : "No threats found";
		List<ListView.Row> tr = new ArrayList<>();
		int sel = -1;
		if (result != null) for (Analysis.Threat t : result.threats) {
			int n = t.vs.size();
			ListView.Row r = new ListView.Row(t.species).right("beats " + t.beats + "/" + n).data(t);
			List<String> ko = new ArrayList<>();
			for (int i = 0; i < n; i++) if (Analysis.hits(t.vs.get(i).them) == 1) ko.add(result.mine.get(i).species);
			r.sub((ko.isEmpty() ? "" : "OHKOs " + String.join(", ", ko) + " · ") + String.format(Locale.ROOT, "%.1f%% usage", t.usage));
			r.dot(t.beats >= Math.max(3, n / 2 + 1) ? Theme.DANGER : t.beats >= n / 3 + 1 ? Theme.CONFLICT : Theme.GOOD);
			String sp = t.species;
			if (Config.get().models) r.icon((g, x, y, size) -> Models.portrait(g, "thr", sp, Set.of(), x, y, size, true));
			if (t == selected) sel = tr.size();
			tr.add(r);
		}
		list.setRows(tr);
		list.selected = sel;
		list.onSelect = r -> { selected = (Analysis.Threat) r.data; rebuild(); };
		list.bounds(tx + 4, top + 20, tw - 8, listH);
		root.add(new Detail()).bounds(tx + 6, top + 24 + listH, tw - 12, bottom - top - 28 - listH);
	}

	/** A check (green) or a cross (orange) icon before a text. */
	static final class Mark extends Comp {
		final boolean ok;
		final String text;
		Mark(boolean ok, String text) { this.ok = ok; this.text = text; }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int c = ok ? Theme.GOOD : Theme.CONFLICT;
			Gfx.icon(g, ok ? Icon.CHECK : Icon.CLOSE, x, y + 1, 8, c, c);
			Gfx.text(g, Gfx.trim(text, w - 11), x + 11, y + 1, ok ? Theme.TEXT : Theme.CONFLICT);
		}
	}

	/** Type chart: one row per attacking type, one column per Pokemon, then the number of weak and resisting ones. */
	final class Grid extends Comp {
		static final int TYPE_W = 34, SUM_W = 24, HEAD = 18;

		int colW() { return result == null || result.mine.isEmpty() ? 0 : Math.min(24, (w - TYPE_W - 2 * SUM_W) / result.mine.size()); }
		int rowH() { return result == null || result.types.isEmpty() ? 10 : Math.max(9, Math.min(13, (h - HEAD) / result.types.size())); }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			if (result == null) { Gfx.text(g, state, x + 2, y + 4, Theme.TEXT_MUTED); return; }
			if (result.mine.isEmpty()) { Gfx.text(g, "No Pokemon in the team", x + 2, y + 4, Theme.TEXT_MUTED); return; }
			int cw = colW(), rh = rowH(), n = result.mine.size();
			int sumX = x + TYPE_W + n * cw;
			for (int i = 0; i < n; i++) {
				int hx = x + TYPE_W + i * cw + (cw - 16) / 2;
				if (!Config.get().models || !Models.portrait(g, "ana", result.mine.get(i).species, Set.of(), hx, y, 16, false))
					Gfx.textCentered(g, result.mine.get(i).species.substring(0, Math.min(3, result.mine.get(i).species.length())), hx + 8, y + 4, Theme.TEXT_DIM);
			}
			Gfx.textCentered(g, "Weak", sumX + SUM_W / 2, y + 5, Theme.TEXT_MUTED);
			Gfx.textCentered(g, "Res", sumX + SUM_W + SUM_W / 2, y + 5, Theme.TEXT_MUTED);
			for (int t = 0; t < result.types.size(); t++) {
				int ry = y + HEAD + t * rh;
				int weak = 0, res = 0;
				for (Analysis.Mon m : result.mine) { double v = m.vs.get(t); if (v > 1) weak++; else if (v < 1) res++; }
				boolean bad = weak >= 3 || (weak >= 2 && res == 0);
				if (bad) Gfx.fill(g, x, ry, w, rh - 1, 0x40F59E0B);
				else if (t % 2 == 1) Gfx.fill(g, x, ry, w, rh - 1, 0x14FFFFFF);
				TypeChips.draw(g, List.of(result.types.get(t)), x, ry + (rh - 10) / 2, true);
				for (int i = 0; i < n; i++) {
					double v = result.mine.get(i).vs.get(t);
					String s = v == 0 ? "0" : v >= 4 ? "4x" : v >= 2 ? "2x" : v <= 0.25 ? "¼" : v < 1 ? "½" : "";
					int c = v == 0 ? Theme.ACCENT_LIGHT : v >= 4 ? Theme.DANGER : v >= 2 ? Theme.CONFLICT : Theme.GOOD;
					if (!s.isEmpty()) Gfx.textCentered(g, s, x + TYPE_W + i * cw + cw / 2, ry + (rh - 8) / 2, c);
				}
				Gfx.textCentered(g, String.valueOf(weak), sumX + SUM_W / 2, ry + (rh - 8) / 2, weak >= 3 ? Theme.CONFLICT : weak == 0 ? Theme.TEXT_MUTED : Theme.TEXT);
				Gfx.textCentered(g, String.valueOf(res), sumX + SUM_W + SUM_W / 2, ry + (rh - 8) / 2, res == 0 ? Theme.CONFLICT : Theme.TEXT);
			}
			int ly = y + HEAD + result.types.size() * rh + 6;
			if (ly + 20 < y + h) {
				Gfx.text(g, "Orange rows: 3+ weak, or 2 weak and nothing resists.", x, ly, Theme.TEXT_MUTED);
				Gfx.text(g, "Levitate, Flash Fire, Air Balloon ... count.", x, ly + 10, Theme.TEXT_MUTED);
			}
		}

		@Override
		public String tooltipAt(double mx, double my) {
			if (result == null || result.mine.isEmpty()) return null;
			int cw = colW(), rh = rowH();
			int t = (int) ((my - y - HEAD) / rh), i = (int) ((mx - x - TYPE_W) / Math.max(1, cw));
			if (my < y + HEAD) {
				if (mx >= x + TYPE_W && i >= 0 && i < result.mine.size()) {
					Analysis.Mon m = result.mine.get(i);
					return m.species + "  " + String.join(" / ", m.types) + (m.ability.isEmpty() ? "" : "\n" + m.ability);
				}
				return null;
			}
			if (t < 0 || t >= result.types.size()) return null;
			String type = result.types.get(t);
			if (mx < x + TYPE_W || i >= result.mine.size()) {
				StringBuilder b = new StringBuilder(type + " attacks:");
				for (Analysis.Mon m : result.mine) b.append("\n  ").append(m.species).append(": ").append(word(m.vs.get(t)));
				return b.toString();
			}
			if (i < 0) return null;
			Analysis.Mon m = result.mine.get(i);
			return type + " against " + m.species + ": " + word(m.vs.get(t));
		}

		String word(double v) {
			return v == 0 ? "no effect" : v >= 4 ? "4x (very weak)" : v >= 2 ? "2x (weak)" : v <= 0.25 ? "1/4 (resists a lot)" : v < 1 ? "1/2 (resists)" : "normal";
		}
	}

	/** The selected threat against each of your Pokemon. */
	final class Detail extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Analysis.Threat t = selected;
			if (result == null || t == null) return;
			Gfx.text(g, Gfx.trim(t.species + (t.item.isEmpty() ? "" : " @ " + t.item) + " · Speed " + t.speed, w), x, y, Theme.WHITE);
			int ly = y + 12;
			for (int i = 0; i < t.vs.size() && ly + 10 <= y + h; i++) {
				Analysis.Duel du = t.vs.get(i);
				String mine = result.mine.get(i).species;
				boolean ok = Analysis.checks(du);
				String line = mine + ": takes " + pct(du.them) + ", deals " + pct(du.me) + (du.faster > 0 ? ", faster" : du.faster < 0 ? ", slower" : ", speed tie");
				Gfx.icon(g, ok ? Icon.CHECK : Icon.CLOSE, x, ly, 8, ok ? Theme.GOOD : Theme.CONFLICT, ok ? Theme.GOOD : Theme.CONFLICT);
				Gfx.text(g, Gfx.trim(line, w - 10), x + 9, ly, ok ? Theme.TEXT_DIM : Theme.TEXT);
				ly += 10;
			}
		}

		@Override
		public String tooltipAt(double mx, double my) {
			Analysis.Threat t = selected;
			if (result == null || t == null) return null;
			int i = (int) ((my - y - 12) / 10);
			if (i < 0 || i >= t.vs.size()) return null;
			Analysis.Duel du = t.vs.get(i);
			String mine = result.mine.get(i).species;
			return mine + " vs " + t.species + "\n" + t.species + ": " + (du.them.move.isEmpty() ? "no damaging move" : du.them.move + " " + range(du.them) + " · " + n(Analysis.hits(du.them)))
				+ "\n" + mine + ": " + (du.me.move.isEmpty() ? "no damaging move" : du.me.move + " " + range(du.me) + " · " + n(Analysis.hits(du.me)))
				+ "\n" + (Analysis.checks(du) ? mine + " wins the one-on-one" : t.species + " wins the one-on-one")
				+ "\nFrom full HP, no boosts, its most common ranked set";
		}

		String pct(Analysis.Hit h) { return h.move.isEmpty() ? "nothing" : Math.round(h.min) + "-" + Math.round(h.max) + "%"; }
		String range(Analysis.Hit h) { return String.format(Locale.ROOT, "%.1f-%.1f%%", h.min, h.max); }
		String n(int hits) { return hits >= 99 ? "no KO" : hits == 1 ? "OHKO" : hits + "HKO"; }
	}

	/** Test bench: the checklist as text. */
	public String benchChecklist() {
		if (result == null) return state;
		StringBuilder b = new StringBuilder();
		for (Checklist.Item it : Checklist.of(team, result, Data.get(), rules.level)) b.append(it.ok() ? " +" : " -").append(it.name()).append(it.note().isEmpty() ? "" : " " + it.note());
		return b.toString();
	}

	/** Test bench: finished, and a summary of the result. */
	public boolean benchDone() { return result != null; }
	public String benchSummary() {
		if (result == null) return state;
		StringBuilder b = new StringBuilder(result.threats.size() + " threats, " + result.mine.size() + " mine");
		for (int i = 0; i < Math.min(5, result.threats.size()); i++) b.append(" | ").append(result.threats.get(i).species).append(" beats ").append(result.threats.get(i).beats);
		return b.toString();
	}

	@Override
	protected String status() {
		return state.isEmpty() ? "One-on-one numbers: full HP, no boosts, the threat's most common Delta ranked set · " + Config.get().rankedElo + "+ usage" : state;
	}
}
