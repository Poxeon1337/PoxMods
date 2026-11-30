package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * "What is my team missing?": finds the most used ranked Pokemon your team has no answer to (nobody wins the
 * one-on-one), then tries the other allowed ranked Pokemon as a further team member and lists the ones that answer
 * the most of them (weighted by usage) and resist the types your team is weak to.
 */
public class GapScreen extends PbScreen {
	private static final int THREATS = 30, CANDIDATES = 60;
	private final String teamName;
	private final List<TeamSet> team;
	private String state = "Loading the ranked usage...";
	private boolean started;
	private int ticks, done, total;
	private String shown = "";
	private List<String> openThreats = List.of(), weakTypes = List.of();
	private final List<Pick> picks = new ArrayList<>();

	private record Pick(TeamSet set, List<String> answers, List<String> resists, double score) {}

	public GapScreen(Screen parent, String teamName, List<TeamSet> team) {
		super("PoxBattle missing piece", parent);
		this.teamName = teamName;
		this.team = team.stream().filter(t -> !t.species.isEmpty()).toList();
	}

	private void run() {
		Data d = Data.get();
		if (started || !d.loaded()) return;
		Rules rules = Rules.byName(Config.get().rules);
		d.ranked.prefetch(CANDIDATES);
		List<TeamSet> all = d.ranked.index.isEmpty() && ticks < 60 ? null : Analysis.topSets(CANDIDATES, rules, d, ticks > 200 || !d.ranked.available);
		if (all == null) return;
		started = true;
		if (all.isEmpty()) { state = "Needs the Delta ranked usage (not available offline without a saved copy)"; return; }
		List<TeamSet> threats = all.subList(0, Math.min(THREATS, all.size()));
		state = "Looking at your team...";
		Analysis.run(team, threats, rules).thenCompose(r -> {
			// threats nobody answers, and the types the team is weak to (3+ weak, or 2+ weak and nobody resists)
			List<String> open = new ArrayList<>();
			for (Analysis.Threat t : r.threats) if (t.beats == t.vs.size()) open.add(t.species);
			List<String> weak = new ArrayList<>();
			for (int k = 0; k < r.types.size(); k++) {
				int w = 0, res = 0;
				for (Analysis.Mon m : r.mine) { double v = m.vs.get(k); if (v > 1) w++; else if (v < 1) res++; }
				if (w >= 3 || (w >= 2 && res == 0)) weak.add(r.types.get(k));
			}
			openThreats = open;
			weakTypes = weak;
			Set<String> have = new HashSet<>();
			for (TeamSet t : team) have.add(Data.toId(d.baseOf(t.species)));
			List<TeamSet> cand = new ArrayList<>();
			for (TeamSet t : all) if (!have.contains(Data.toId(d.baseOf(t.species)))) cand.add(t);
			total = (cand.size() + 5) / 6;
			// the candidates only have to be tried against what is still open
			List<TeamSet> against = new ArrayList<>();
			for (TeamSet t : threats) if (open.contains(t.species)) against.add(t);
			if (against.isEmpty()) against.add(threats.get(0));
			CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);
			for (int i = 0; i < cand.size(); i += 6) {
				List<TeamSet> chunk = cand.subList(i, Math.min(i + 6, cand.size()));
				chain = chain.thenCompose(v -> Analysis.run(chunk, against, rules).thenAccept(cr -> {
					for (int m = 0; m < cr.mine.size() && m < chunk.size(); m++) {
						List<String> ans = new ArrayList<>();
						double score = 0;
						for (Analysis.Threat t : cr.threats) if (open.contains(t.species) && m < t.vs.size() && Analysis.checks(t.vs.get(m))) { ans.add(t.species); score += 1 + t.usage / 10; }
						List<String> res = new ArrayList<>();
						for (int k = 0; k < cr.types.size(); k++) if (weak.contains(cr.types.get(k)) && cr.mine.get(m).vs.get(k) < 1) { res.add(cr.types.get(k)); score += 0.75; }
						if (score > 0) synchronized (picks) { picks.add(new Pick(chunk.get(m), ans, res, score)); }
					}
					done++;
					state = "Trying " + cand.size() + " ranked Pokemon as a team member... " + done + " / " + total;
				}));
			}
			return chain;
		}).whenComplete((v, err) -> client.execute(() -> {
			state = err != null ? "The calculation failed" : "";
			synchronized (picks) { picks.sort(Comparator.comparingDouble((Pick p) -> -p.score())); }
			if (client.currentScreen == this) rebuild();
		}));
	}

	@Override
	public void tick() {
		super.tick();
		ticks++;
		if (!started && ticks % 10 == 0) { run(); if (started) rebuild(); }
		if (!state.equals(shown) && !hasPopup()) { shown = state; rebuild(); }
	}

	@Override
	protected void build() {
		run();
		root.add(new TitleBar(Icon.SEARCH, "PoxBattle", "Missing piece · what " + teamName + " lacks")).bounds(0, 0, width, TITLE_H);
		int top = top(), bottom = bottom();
		int lw = Math.min(200, width / 3);
		panel("Your gaps", M, top, lw, bottom - top);
		String gaps = !state.isEmpty() && openThreats.isEmpty() && weakTypes.isEmpty() ? "" :
			(openThreats.isEmpty() ? "You have an answer to each of the " + THREATS + " most used ranked Pokemon." : "No answer to: " + String.join(", ", openThreats))
			+ "\n\n" + (weakTypes.isEmpty() ? "No type hits most of your team." : "Types that hit much of your team: " + String.join(", ", weakTypes));
		root.add(new Dialogs.Label(gaps, lw - 16)).bounds(M + 8, top + 22, lw - 16, bottom - top - 26);
		int x = M + lw + M, w = width - x - M;
		Panel p = panel("Pokemon that would close the most", x, top, w, bottom - top);
		if (!state.isEmpty()) { root.add(new Panel.Text(state, Theme.TEXT_MUTED)).bounds(x + 8, top + 24, w - 16, 10); return; }
		List<Pick> best;
		synchronized (picks) { best = new ArrayList<>(picks.subList(0, Math.min(8, picks.size()))); }
		p.rightText = best.isEmpty() ? "" : "best first";
		if (best.isEmpty()) { root.add(new Dialogs.Label("Nothing to close: your team already answers the most used ranked Pokemon and no type hits most of it.", w - 16)).bounds(x + 8, top + 24, w - 16, 30); return; }
		int rh = Math.max(26, Math.min(34, (bottom - top - 26) / best.size()));
		int y = top + 22;
		boolean full = team.size() >= 6;
		for (Pick pk : best) {
			if (y + rh > bottom - 2) break;
			root.add(new PickRow(pk)).bounds(x + 6, y, w - 12 - 84, rh - 2);
			Button add = root.add(new Button(full ? "Pokedex" : "Add", () -> {
				if (full) { client.setScreen(new PokedexScreen(this, pk.set().species)); return; }
				List<TeamSet> t = new ArrayList<>(Teams.load(teamName));
				if (t.size() >= 6) return;
				t.add(pk.set().copy());
				Teams.save(teamName, t);
				client.setScreen(new TeamBuilderScreen(parent instanceof TeamBuilderScreen ? ((PbScreen) parent).parentScreen() : parent, teamName));
			}).withIcon(full ? Icon.SEARCH : Icon.PLUS));
			add.tip(full ? "Your team is full: look at it in the Pokedex and decide whom it would replace" : "Adds it to " + teamName + " with its most used ranked set");
			add.bounds(x + w - 6 - 80, y + (rh - 18) / 2, 80, 16);
			y += rh;
		}
	}

	final class PickRow extends Comp {
		final Pick p;
		PickRow(Pick p) { this.p = p; }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.PANEL_LIGHT, Theme.PANEL_BORDER);
			if (Config.get().models) Models.portrait(g, "gap", p.set().species, Set.of(), x + 2, y + (h - 20) / 2, 20, false);
			Gfx.text(g, Gfx.trim(p.set().species + (p.set().item.isEmpty() ? "" : " @ " + p.set().item), w - 30), x + 26, y + 3, Theme.WHITE);
			String line = (p.answers().isEmpty() ? "" : "answers " + String.join(", ", p.answers()))
				+ (p.resists().isEmpty() ? "" : (p.answers().isEmpty() ? "" : " · ") + "resists " + String.join(", ", p.resists()));
			Gfx.text(g, Gfx.trim(line, w - 30), x + 26, y + 14, p.answers().isEmpty() ? Theme.TEXT_DIM : Theme.GOOD);
		}
		@Override
		public String tooltipAt(double mx, double my) {
			return p.set().format().trim() + "\n\nAnswers (wins the one-on-one): " + (p.answers().isEmpty() ? "none of the open ones" : String.join(", ", p.answers()))
				+ "\nResists: " + (p.resists().isEmpty() ? "none of your weak types" : String.join(", ", p.resists()));
		}
	}

	@Override
	protected String status() { return "One-on-ones at full HP with the most common ranked sets · a hint, not a verdict"; }
}
