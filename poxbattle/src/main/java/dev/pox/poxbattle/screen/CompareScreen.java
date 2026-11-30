package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.battle.Simulation;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;

/**
 * Two of your teams side by side: their Pokemon, how many of the 30 most used ranked Pokemon each has an answer to,
 * which ones not, the types that hit much of the team - and, on request, ten battles of one against the other.
 */
public class CompareScreen extends PbScreen {
	private static String a = "", b = "";
	private final Map<String, Analysis.Result> results = new HashMap<>();
	private final Set<String> asked = new HashSet<>();
	private int ticks, lastSim = -1;
	private String problem = "";

	public CompareScreen(Screen parent) { super("PoxBattle team comparison", parent); }

	public CompareScreen(Screen parent, String first) { this(parent); a = first; }

	private void ask(String name) {
		Data d = Data.get();
		if (name.isEmpty() || !d.loaded() || !asked.add(name)) return;
		Rules rules = Rules.byName(Config.get().rules);
		List<TeamSet> threats = Analysis.topSets(30, rules, d, true);
		if (threats.isEmpty()) { asked.remove(name); return; }
		Analysis.run(Teams.load(name), threats, rules).whenComplete((r, err) -> client.execute(() -> {
			if (r != null) results.put(name, r);
			if (client.currentScreen == this) rebuild();
		}));
	}

	@Override
	protected void build() {
		root.add(new TitleBar(Icon.LIST, "PoxBattle", "Team comparison")).bounds(0, 0, width, TITLE_H);
		List<String> names = Teams.names();
		if (!names.contains(a)) a = names.contains(Config.get().team) ? Config.get().team : names.isEmpty() ? "" : names.get(0);
		if (!names.contains(b) || b.equals(a)) b = names.stream().filter(n -> !n.equals(a)).findFirst().orElse("");
		int top = top(), bottom = bottom() - 26;
		int cw = (width - 3 * M) / 2;
		side(a, true, M, top, cw, bottom - top, names);
		side(b, false, M + cw + M, top, cw, bottom - top, names);
		// one against the other
		Simulation sim = Simulation.current();
		boolean mine = sim != null && Simulation.suite() == null && sim.myName.equals(a) && sim.theirName.equals(b);
		int by = bottom + 6;
		int bw = Gfx.width("10 battles: A against B") + 30;
		Button go = root.add(new Button("10 battles: A against B", this::simulate).withIcon(Icon.PLAY));
		go.enabledWhen(() -> !a.isEmpty() && !b.isEmpty() && Data.get().loaded() && !(Simulation.current() != null && Simulation.current().running));
		go.tip("Both teams are played by the program with the same quick rule (see Simulation); takes a few minutes, in the background");
		go.bounds(M, by, bw, 18);
		String t = !problem.isEmpty() ? problem : !mine ? "" : sim.done == 0 ? "Playing the first battle..."
			: a + " wins " + Math.round(sim.wins * 100.0 / sim.done) + "% (" + sim.wins + " - " + sim.losses + ")" + (sim.running ? " · " + sim.done + " of " + sim.total + " played" : " of " + sim.done + " battles");
		root.add(new Panel.Text(t, !problem.isEmpty() ? Theme.CONFLICT : Theme.TEXT)).bounds(M + bw + 8, by + 5, width - 2 * M - bw - 8, 10);
	}

	private void simulate() {
		Rules rules = Rules.byName(Config.get().rules);
		if (rules.random) rules = Rules.RANKED;
		List<TeamSet> ta = Teams.load(a), tb = Teams.load(b);
		List<String> ea = rules.check(ta, Data.get()), eb = rules.check(tb, Data.get());
		if (!ea.isEmpty() || !eb.isEmpty()) { problem = (ea.isEmpty() ? b : a) + " is not allowed under " + rules.name + ": " + (ea.isEmpty() ? eb : ea).get(0); rebuild(); return; }
		problem = "";
		Simulation.start(a, ta, b, tb, rules, 10);
		rebuild();
	}

	private void side(String name, boolean first, int x, int y, int w, int h, List<String> names) {
		panel(first ? "Team A" : "Team B", x, y, w, h);
		root.add(new Button(name.isEmpty() ? "No other team" : name, () -> {
			Menu m = new Menu(x + 8, y + 36);
			for (String n : names) if (!n.equals(first ? b : a)) m.item(n, Teams.folder(n), () -> { if (first) a = n; else b = n; rebuild(); });
			openPopup(m);
		}).withIcon(Icon.ARROW_DOWN)).bounds(x + 8, y + 20, w - 16, 16);
		if (name.isEmpty()) return;
		ask(name);
		List<TeamSet> team = Teams.load(name).stream().filter(t -> !t.species.isEmpty()).toList();
		root.add(new Mons(team)).bounds(x + 8, y + 40, w - 16, 3 * 16);
		Analysis.Result r = results.get(name);
		String text;
		if (r == null) text = Data.get().loaded() ? "Calculating..." : "Loading data...";
		else {
			List<String> open = new ArrayList<>(), thin = new ArrayList<>();
			for (Analysis.Threat t : r.threats) { int ans = t.vs.size() - t.beats; if (ans == 0) open.add(t.species); else if (ans == 1) thin.add(t.species); }
			List<String> weak = new ArrayList<>();
			for (int k = 0; k < r.types.size(); k++) {
				int wk = 0, res = 0;
				for (Analysis.Mon m : r.mine) { double v = m.vs.get(k); if (v > 1) wk++; else if (v < 1) res++; }
				if (wk >= 3 || (wk >= 2 && res == 0)) weak.add(r.types.get(k));
			}
			text = "Answers to " + (r.threats.size() - open.size()) + " of the " + r.threats.size() + " most used ranked Pokemon"
				+ "\nNo answer: " + (open.isEmpty() ? "none" : String.join(", ", open))
				+ "\nOnly one answer: " + (thin.isEmpty() ? "none" : String.join(", ", thin))
				+ "\nTypes that hit much of it: " + (weak.isEmpty() ? "none" : String.join(", ", weak))
				+ (Notes.team(name).isEmpty() ? "" : "\nNote: " + Notes.team(name));
		}
		root.add(new Dialogs.Label(text, w - 16)).bounds(x + 8, y + 40 + 52, w - 16, h - 40 - 56);
	}

	@Override
	public void tick() {
		super.tick();
		if (++ticks % 20 == 0 && !hasPopup()) {
			Simulation s = Simulation.current();
			int k = s == null ? -1 : s.done * 2 + (s.running ? 1 : 0);
			boolean need = k != lastSim || (!a.isEmpty() && !asked.contains(a)) || (!b.isEmpty() && !asked.contains(b));
			lastSim = k;
			if (need) rebuild();
		}
	}

	@Override
	protected String status() { return "Answers = wins the one-on-one at full HP against the most used set · rules: " + Config.get().rules; }

	static final class Mons extends Comp {
		final List<TeamSet> team;
		Mons(List<TeamSet> team) { this.team = team; }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int cw = w / 2;
			for (int i = 0; i < team.size() && i < 6; i++) {
				int cx = x + (i % 2) * cw, cy = y + (i / 2) * 16;
				TeamSet t = team.get(i);
				if (Config.get().models) Models.portrait(g, "cmp", t.species, Set.of(), cx, cy, 14, false);
				Gfx.text(g, Gfx.trim(t.species + (t.item.isEmpty() ? "" : " @ " + t.item), cw - 20), cx + 17, cy + 3, Theme.TEXT);
			}
		}
		@Override public boolean over(double mx, double my) { return false; }
	}
}
