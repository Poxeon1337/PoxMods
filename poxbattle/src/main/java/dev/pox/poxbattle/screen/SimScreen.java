package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.battle.Simulation;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;

/**
 * Mass simulation: your team plays 10 / 25 / 50 battles against a trainer by itself; shows the win rate, who of your
 * Pokemon faints first, who survives, and moves that are never used. Runs in the background.
 */
public class SimScreen extends PbScreen {
	private static int count = 25;
	private static boolean allStyles, mind;
	private String problem = "";
	private int lastDone = -1;
	private boolean lastRunning;

	public SimScreen(Screen parent) { super("PoxBattle simulation", parent); }

	@Override
	protected void build() {
		root.add(new TitleBar(Icon.PLAY, "PoxBattle", "Simulation · your team plays many battles by itself")).bounds(0, 0, width, TITLE_H);
		Config c = Config.get();
		Simulation sim = Simulation.current();
		int top = top(), bottom = bottom();
		List<String> names = Teams.names();
		String team = names.contains(c.team) ? c.team : names.isEmpty() ? "" : names.get(0);
		Trainers.Trainer tr = Trainers.byId(c.opponent);
		Rules rules = Rules.byName(c.rules);
		int lw = Math.min(210, width / 3);
		panel("Setup", M, top, lw, bottom - top);
		int y = top + 22;
		root.add(new Panel.Text("Your team", Theme.TEXT_DIM)).bounds(M + 8, y, lw - 16, 10);
		final int y1 = y;
		root.add(new Button(team.isEmpty() ? "No team yet" : team, () -> {
			Menu m = new Menu(M + 8, y1 + 28);
			for (String n : names) m.item(n, "", () -> { c.team = n; Config.save(); rebuild(); });
			openPopup(m);
		}).withIcon(Icon.ARROW_DOWN)).bounds(M + 8, y + 11, lw - 16, 16);
		y += 34;
		root.add(new Panel.Text("Against", Theme.TEXT_DIM)).bounds(M + 8, y, lw - 16, 10);
		final int y2 = y;
		root.add(new Button(allStyles ? "All ranked styles" : tr.name + " · " + tr.style, () -> {
			Menu m = new Menu(M + 8, y2 + 28);
			m.item("All ranked styles", "one after the other", () -> { allStyles = true; rebuild(); });
			for (Trainers.Trainer t : Trainers.all()) if (t.kind == Trainers.Kind.TRAINER) m.item(t.name, t.level == null ? "" : t.level.label, () -> { allStyles = false; c.opponent = t.id; Config.save(); rebuild(); });
			openPopup(m);
		}).withIcon(Icon.ARROW_DOWN)).bounds(M + 8, y + 11, lw - 16, 16);
		y += 34;
		root.add(new Panel.Text("Battles", Theme.TEXT_DIM)).bounds(M + 8, y, lw - 16, 10);
		int[] counts = {10, 25, 50};
		int bw = (lw - 16 - 4) / 3;
		for (int i = 0; i < 3; i++) {
			int n = counts[i];
			Button b = root.add(new Button(String.valueOf(n), () -> count = n));
			b.activeWhen(() -> count == n);
			b.bounds(M + 8 + i * (bw + 2), y + 11, bw, 16);
		}
		y += 34;
		root.add(new Panel.Text("Both sides play", Theme.TEXT_DIM)).bounds(M + 8, y, lw - 16, 10);
		int pw2 = (lw - 16 - 2) / 2;
		Button quickB = root.add(new Button("Quick", () -> mind = false));
		quickB.activeWhen(() -> !mind);
		quickB.tip("Each side takes what looks best for one turn and switches only when nothing else helps. Fast");
		quickB.bounds(M + 8, y + 11, pw2, 16);
		Button mindB = root.add(new Button("Mind games", () -> mind = true));
		mindB.activeWhen(() -> mind);
		mindB.tip("Each side guesses the other's move or switch and answers it (like the Master trainers).\nCloser to a real player, about ten times slower");
		mindB.bounds(M + 8 + pw2 + 2, y + 11, pw2, 16);
		y += 34;
		root.add(new Dialogs.Label("Both sides are played by the program and see everything, so this shows how the teams match, not how a "
			+ tr.name + " battle feels. Your first Pokemon leads; \"Test every lead\" lets each one lead. Rules: " + rules.name + ". It keeps running when you leave this window.", lw - 16)).bounds(M + 8, y, lw - 16, 60);
		Simulation.Suite suite = Simulation.suite();
		boolean running = (sim != null && sim.running) || (suite != null && suite.running);
		Button go = root.add(running ? new Button("Stop", () -> { if (suite != null && suite.running) suite.stop(); else sim.stop(); }).style(Button.Style.DANGER).withIcon(Icon.CLOSE)
			: new Button(allStyles ? "Start " + count + " per style" : "Start " + count + " battles", () -> { if (allStyles) startStyles(team, rules); else start(team, tr, rules); }).style(Button.Style.ACCENT).withIcon(Icon.PLAY));
		if (!running) go.enabledWhen(() -> Data.get().loaded() && !team.isEmpty());
		go.bounds(M + 8, bottom - 24, lw - 16, 18);
		if (!running) {
			Button leads = root.add(new Button("Test every lead · " + count + " each", () -> startLeads(team, tr, rules)).withIcon(Icon.PLAY));
			leads.enabledWhen(() -> Data.get().loaded() && !team.isEmpty() && !allStyles);
			leads.tip(allStyles ? "Choose one trainer to test the leads against" : "Every Pokemon of your team leads " + count + " battles against " + tr.name + "'s team");
			leads.bounds(M + 8, bottom - 44, lw - 16, 18);
		}
		if (!problem.isEmpty()) root.add(new Panel.Text(problem, Theme.CONFLICT)).bounds(M + 8, bottom - 58, lw - 16, 10);

		int x = M + lw + M, w = width - x - M;
		if (suite != null) {
			Panel sp = panel(suite.myName + " " + (suite.title.isEmpty() ? "against the ranked styles" : suite.title), x, top, w, bottom - top);
			int doneRuns = 0;
			for (Simulation r : suite.runs) if (!r.running) doneRuns++;
			sp.rightText = suite.running ? (suite.title.isEmpty() ? "style " : "run ") + Math.min(suite.names.size(), doneRuns + 1) + " of " + suite.names.size() : suite.stopped ? "stopped" : "done";
			root.add(new SuiteResult(suite)).bounds(x + 8, top + 22, w - 16, bottom - top - 26);
			return;
		}
		Panel rp = panel(sim == null ? "Result" : sim.myName + " vs " + sim.theirName + (sim.mind ? " · mind games" : ""), x, top, w, bottom - top);
		if (sim == null) { root.add(new Panel.Text("No simulation yet", Theme.TEXT_MUTED)).bounds(x + 8, top + 24, w - 16, 10); return; }
		int left = sim.secondsLeft();
		rp.rightText = sim.running ? sim.done + " / " + sim.total + (left >= 0 ? " · about " + (left >= 90 ? left / 60 + " min" : left + " s") + " left" : "")
			: sim.error.isEmpty() ? sim.done + " battles" + (sim.stopped && sim.done < sim.total ? " (stopped)" : "") : "failed: " + sim.error;
		root.add(new Result(sim)).bounds(x + 8, top + 22, w - 16, bottom - top - 26);
	}

	/** Your team against every ranked-style trainer, one after the other. */
	private void startStyles(String team, Rules rules) {
		List<TeamSet> mine = Teams.load(team);
		List<String> errs = rules.check(mine, Data.get());
		if (!errs.isEmpty()) { problem = "Your team: " + errs.get(0); rebuild(); return; }
		Trainers.refreshArchetypes(Data.get(), rules);
		List<String> names = new ArrayList<>();
		List<List<TeamSet>> teams = new ArrayList<>();
		for (Archetypes.Arch a : Archetypes.current()) { names.add(a.name()); teams.add(a.team()); }
		if (names.isEmpty()) { problem = "The styles are still being read from the usage - try again in a moment"; rebuild(); return; }
		problem = "";
		Simulation.startSuite(team, mine, names, teams, null, rules, count, mind);
		rebuild();
	}

	/** Win rate per style, weakest first once all are done. */
	static final class SuiteResult extends Comp {
		final Simulation.Suite s;
		SuiteResult(Simulation.Suite s) { this.s = s; }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			List<Simulation> runs;
			synchronized (s.runs) { runs = new ArrayList<>(s.runs); }
			if (!s.running) runs.sort(Comparator.comparingDouble(r -> r.done == 0 ? 2 : r.wins / (double) r.done));
			int rh = Math.max(18, Math.min(26, (h - 24) / Math.max(1, s.names.size())));
			int nameW = Math.min(170, w / 2);
			int yy = y;
			int won = 0, played = 0;
			for (Simulation r : runs) {
				won += r.wins; played += r.done;
				Gfx.text(g, Gfx.trim(r.theirName, nameW - 6), x, yy + 2, Theme.TEXT);
				int bw = w - nameW - 90;
				Gfx.fill(g, x + nameW, yy + 3, bw, 6, Theme.INPUT_BG);
				if (r.done > 0) {
					Gfx.fill(g, x + nameW, yy + 3, bw, 6, Theme.CONFLICT);
					Gfx.fill(g, x + nameW, yy + 3, bw * r.wins / r.done, 6, Theme.GOOD);
				}
				String t = r.done == 0 ? "playing..." : Math.round(r.wins * 100.0 / r.done) + "% · " + r.wins + " - " + r.losses + (r.running ? " ..." : "");
				Gfx.textRight(g, t, x + w, yy + 2, r.done > 0 && r.wins * 2 < r.done ? Theme.CONFLICT : Theme.TEXT_DIM);
				yy += rh;
			}
			for (int i = runs.size(); i < s.names.size(); i++) { Gfx.text(g, Gfx.trim(s.names.get(i), nameW - 6), x, yy + 2, Theme.TEXT_MUTED); Gfx.textRight(g, "waiting", x + w, yy + 2, Theme.TEXT_MUTED); yy += rh; }
			if (played > 0) Gfx.text(g, "All together: " + Math.round(won * 100.0 / played) + "% wins in " + played + " battles" + (s.running ? "" : s.title.isEmpty() ? " · weakest style first" : " · weakest first"), x, y + h - 10, Theme.TEXT_DIM);
		}
		@Override public boolean over(double mx, double my) { return false; }
	}

	/** Every Pokemon of your team leads once against the trainer's team. */
	private void startLeads(String team, Trainers.Trainer tr, Rules rules) {
		List<TeamSet> mine = Teams.load(team);
		List<String> errs = rules.check(mine, Data.get());
		if (!errs.isEmpty()) { problem = "Your team: " + errs.get(0); rebuild(); return; }
		problem = "Building " + tr.name + "'s team...";
		rebuild();
		LobbyScreen.teamFor(tr, rules, theirs -> {
			if (theirs.isEmpty()) { problem = "No team for " + tr.name; rebuild(); return; }
			problem = "";
			Simulation.startLeads(team, mine, tr.name, theirs, rules, count, mind);
			if (client.currentScreen == this) rebuild();
		});
	}

	private void start(String team, Trainers.Trainer tr, Rules rules) {
		List<TeamSet> mine = Teams.load(team);
		List<String> errs = rules.check(mine, Data.get());
		if (!errs.isEmpty()) { problem = "Your team: " + errs.get(0); rebuild(); return; }
		problem = "Building " + tr.name + "'s team...";
		rebuild();
		LobbyScreen.teamFor(tr, rules, theirs -> {
			if (theirs.isEmpty()) { problem = "No team for " + tr.name; rebuild(); return; }
			problem = "";
			Simulation.start(team, mine, tr.name, theirs, rules, count, mind);
			if (client.currentScreen == this) rebuild();
		});
	}

	@Override
	public void tick() {
		super.tick();
		Simulation s = Simulation.current();
		Simulation.Suite su = Simulation.suite();
		int key = s == null ? -1 : s.done + (su == null ? 0 : su.runs.size() * 1000);
		boolean run = (s != null && s.running) || (su != null && su.running);
		if (s != null && (key != lastDone || run != lastRunning) && !hasPopup()) { lastDone = key; lastRunning = run; rebuild(); }
	}

	@Override
	protected String status() { return "Shift+Esc leaves PoxBattle while it runs; P brings you back here"; }

	/** Win bar, first to faint, survival per Pokemon, unused moves. */
	static final class Result extends Comp {
		final Simulation s;
		Result(Simulation s) { this.s = s; }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int n = Math.max(1, s.done);
			// progress
			Gfx.fill(g, x, y, w, 4, Theme.PANEL_LIGHT);
			Gfx.fill(g, x, y, w * s.done / Math.max(1, s.total), 4, s.running ? Theme.ACCENT : Theme.TEXT_MUTED);
			int yy = y + 10;
			if (s.done == 0) { Gfx.text(g, s.running ? "Playing the first battle..." : "No battle finished", x, yy, Theme.TEXT_MUTED); return; }
			var m = g.getMatrices();
			m.push();
			m.translate(x, yy, 0);
			m.scale(2, 2, 1);
			Gfx.text(g, Math.round(s.wins * 100.0 / n) + "% wins", 0, 0, s.wins * 2 >= n ? Theme.GOOD : Theme.CONFLICT);
			m.pop();
			Gfx.text(g, s.wins + " won · " + s.losses + " lost" + (s.ties > 0 ? " · " + s.ties + " tied" : "") + " · " + s.turnsSum / n + " turns on average", x + 110, yy + 5, Theme.TEXT_DIM);
			yy += 24;
			Gfx.fill(g, x, yy, w, 6, Theme.CONFLICT);
			Gfx.fill(g, x, yy, w * s.wins / n, 6, Theme.GOOD);
			yy += 14;
			int half = (w - 10) / 2;
			Gfx.text(g, "FAINTS FIRST", x, yy, Theme.TEXT_MUTED);
			Gfx.text(g, "FAINTED IN (of " + s.done + " battles)", x + half + 10, yy, Theme.TEXT_MUTED);
			int ly = yy + 12;
			List<Map.Entry<String, Integer>> first = new ArrayList<>(s.firstFaint.entrySet());
			first.sort((a, b) -> b.getValue() - a.getValue());
			for (Map.Entry<String, Integer> e : first) { if (ly + 10 > y + h - 40) break; bar(g, x, ly, half, e.getKey(), e.getValue(), n, Theme.CONFLICT); ly += 12; }
			int ry = yy + 12;
			for (TeamSet t : s.mine) {
				int f = 0;
				for (Map.Entry<String, Integer> e : s.fainted.entrySet()) if (Data.toId(e.getKey()).startsWith(Data.toId(t.species)) || Data.toId(t.species).startsWith(Data.toId(e.getKey()))) f += e.getValue();
				if (ry + 10 > y + h - 40) break;
				bar(g, x + half + 10, ry, half, t.species, f, n, Theme.ACCENT_LIGHT);
				ry += 12;
			}
			int by = Math.max(ly, ry) + 6;
			List<String> unused = s.unusedMoves();
			Gfx.text(g, "MOVES NEVER USED", x, by, Theme.TEXT_MUTED);
			String txt = unused.isEmpty() ? "Every move was used at least once" : String.join("  ·  ", unused);
			int k = 0;
			for (String line : Dialogs.wrap(txt, w)) { if (by + 12 + k * 10 + 8 > y + h) break; Gfx.text(g, line, x, by + 12 + k * 10, unused.isEmpty() ? Theme.GOOD : Theme.TEXT); k++; }
		}

		private void bar(DrawContext g, int bx, int by, int bw, String name, int v, int n, int col) {
			int nameW = Math.min(110, bw / 2);
			Gfx.text(g, Gfx.trim(name, nameW - 4), bx, by, Theme.TEXT);
			int barW = bw - nameW - 34;
			Gfx.fill(g, bx + nameW, by + 1, barW, 6, Theme.INPUT_BG);
			Gfx.fill(g, bx + nameW, by + 1, barW * v / n, 6, col);
			Gfx.textRight(g, Math.round(v * 100.0 / n) + "%", bx + bw, by, Theme.TEXT_DIM);
		}

		@Override public boolean over(double mx, double my) { return false; }
	}
}
