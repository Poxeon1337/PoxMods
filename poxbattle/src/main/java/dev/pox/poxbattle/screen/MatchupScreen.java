package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;

/**
 * Matchup table: your team (rows) against the most used ranked Pokemon with their most common set (columns). A cell
 * is green when your Pokemon wins the one-on-one (needs fewer hits, or as many and is faster), red when it loses;
 * a small mark shows who is faster. A column without a green cell is a Pokemon you have no answer to. The numbers
 * come from the engine's damage formula at full HP; switching, hazards and boosts are not part of it.
 */
public class MatchupScreen extends PbScreen {
	private static final int COLS = 30;
	private final String teamName;
	private final List<TeamSet> team;
	private Analysis.Result result;
	private String state = "Loading the ranked usage...";
	private boolean started;
	private int ticks;

	public MatchupScreen(Screen parent, String teamName, List<TeamSet> team) {
		super("PoxBattle matchups", parent);
		this.teamName = teamName;
		this.team = team.stream().filter(t -> !t.species.isEmpty()).toList();
	}

	private void run() {
		Data d = Data.get();
		if (started || !d.loaded()) return;
		Rules rules = Rules.byName(Config.get().rules);
		List<TeamSet> threats = d.ranked.index.isEmpty() && ticks < 60 ? null : Analysis.topSets(COLS, rules, d, ticks > 160 || !d.ranked.available);
		if (threats == null) return;
		started = true;
		if (threats.isEmpty()) { state = "Needs the Delta ranked usage (not available offline without a saved copy)"; return; }
		state = "Calculating " + team.size() + " x " + threats.size() + " one-on-ones...";
		Analysis.run(team, threats, rules).whenComplete((r, err) -> client.execute(() -> {
			if (err != null || r == null) state = "The calculation failed";
			else {
				// columns in usage order (the analysis sorts by danger)
				r.threats.sort(Comparator.comparingDouble((Analysis.Threat t) -> -t.usage));
				result = r;
				state = "";
			}
			if (client.currentScreen == this) rebuild();
		}));
	}

	@Override
	public void tick() {
		super.tick();
		ticks++;
		if (!started && ticks % 10 == 0) { run(); if (started) rebuild(); }
	}

	@Override
	protected void build() {
		run();
		root.add(new TitleBar(Icon.LIST, "PoxBattle", "Matchups · " + teamName + " against the most used ranked Pokemon")).bounds(0, 0, width, TITLE_H);
		int top = top(), bottom = bottom();
		Panel p = panel("One-on-one: your Pokemon (rows) against theirs (columns)", M, top, width - 2 * M, bottom - top);
		if (result == null) { root.add(new Panel.Text(state, Theme.TEXT_MUTED)).bounds(M + 8, top + 24, width - 2 * M - 16, 10); return; }
		long open = result.threats.stream().filter(t -> t.beats == t.vs.size()).count();
		p.rightText = open == 0 ? "an answer to every one" : open + " without an answer";
		root.add(new Grid()).bounds(M + 8, top + 22, width - 2 * M - 16, bottom - top - 26);
	}

	final class Grid extends Comp {
		int nameW() { return Math.min(100, w / 5); }
		int cell() { return Math.max(12, Math.min(24, (w - nameW()) / Math.max(1, result.threats.size()))); }
		int rowH() { return Math.max(16, Math.min(26, (h - cell() - 30) / Math.max(1, result.mine.size()))); }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int nw = nameW(), c = cell(), rh = rowH(), n = result.threats.size();
			for (int j = 0; j < n; j++) {
				Analysis.Threat t = result.threats.get(j);
				int cx = x + nw + j * c;
				boolean none = t.beats == t.vs.size();
				Gfx.box(g, cx, y, c - 1, c - 1, Theme.INPUT_BG, none ? Theme.DANGER : Theme.PANEL_BORDER);
				if (Config.get().models) Models.portrait(g, "mu", t.species, Set.of(), cx + 1, y + 1, c - 3, true);
			}
			for (int i = 0; i < result.mine.size(); i++) {
				int ry = y + c + 2 + i * rh;
				Analysis.Mon mon = result.mine.get(i);
				if (Config.get().models) Models.portrait(g, "mu", mon.species, Set.of(), x, ry + (rh - 14) / 2, 14, false);
				Gfx.text(g, Gfx.trim(mon.species, nw - 20), x + 17, ry + (rh - 8) / 2, Theme.TEXT);
				for (int j = 0; j < n; j++) {
					Analysis.Duel d = result.threats.get(j).vs.get(i);
					boolean win = Analysis.checks(d);
					int mine = Analysis.hits(d.me), theirs = Analysis.hits(d.them);
					int col = win ? (mine < theirs ? 0xFF1F6B4E : 0xFF2A5244) : (mine > theirs ? 0xFF7A2626 : 0xFF5A3030);
					int cx = x + nw + j * c;
					Gfx.fill(g, cx, ry, c - 1, rh - 1, col);
					if (d.faster != 0) Gfx.fill(g, cx + 1, d.faster > 0 ? ry + 1 : ry + rh - 4, c - 3, 2, d.faster > 0 ? Theme.GOOD : Theme.CONFLICT);   // top line: you are faster
				}
			}
			// answers per column
			int ay = y + c + 2 + result.mine.size() * rh + 2;
			Gfx.text(g, "answers", x + 17, ay + 1, Theme.TEXT_MUTED);
			for (int j = 0; j < n; j++) {
				Analysis.Threat t = result.threats.get(j);
				int a = t.vs.size() - t.beats;
				Gfx.textCentered(g, String.valueOf(a), x + nw + j * c + (c - 1) / 2, ay + 1, a == 0 ? Theme.DANGER : a == 1 ? Theme.CONFLICT : Theme.TEXT_DIM);
			}
			Gfx.text(g, "Green: yours wins · red: it loses · line on top: you are faster, at the bottom: slower · red frame: no answer", x, y + h - 9, Theme.TEXT_MUTED);
		}

		@Override
		public String tooltipAt(double mx, double my) {
			int nw = nameW(), c = cell(), rh = rowH();
			int j = (int) Math.floor((mx - x - nw) / c), i = (int) Math.floor((my - y - c - 2) / rh);
			if (j < 0 || j >= result.threats.size()) return null;
			Analysis.Threat t = result.threats.get(j);
			if (i < 0 || i >= result.mine.size())
				return t.species + (t.item.isEmpty() ? "" : " @ " + t.item) + String.format(Locale.ROOT, "\n%.1f%% of ranked teams · Speed %d", t.usage, t.speed)
					+ "\nYour answers: " + (t.vs.size() - t.beats) + " of " + t.vs.size();
			Analysis.Duel d = t.vs.get(i);
			String me = result.mine.get(i).species;
			return me + " against " + t.species
				+ "\nYou: " + hit(d.me) + "\nThey: " + hit(d.them)
				+ "\n" + (d.faster > 0 ? me + " is faster" : d.faster < 0 ? t.species + " is faster" : "Same speed")
				+ "\n" + (Analysis.checks(d) ? me + " wins the one-on-one" : t.species + " wins the one-on-one");
		}

		private String hit(Analysis.Hit h) {
			if (h == null || h.max <= 0) return "no damaging move";
			return String.format(Locale.ROOT, "%s %.0f-%.0f%% (%d %s)", h.move, h.min, h.max, Analysis.hits(h), Analysis.hits(h) == 1 ? "hit" : "hits");
		}
	}

	@Override
	protected String status() { return "Hover a cell for the numbers · full HP, most common sets, no switching or boosts"; }
}
