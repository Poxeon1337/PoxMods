package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.battle.BattleSession;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.screen.Screen;

import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Scenario training: late positions that can always be won (see {@link Scenarios}). List on the left, the selected
 * one on the right with Play, Solution and Delete; "New scenario" looks for one with your team or random ranked teams.
 */
public class ScenarioScreen extends PbScreen {
	private static long selectedTime;
	private static int situation, maxLine;
	private static final String[] SITUATIONS = {"Any", "Ahead", "Even", "Behind"};
	private static final int[] LINES = {0, 6, 10};
	private boolean wasRunning;
	private String lastStatus = "";

	public ScenarioScreen(Screen parent) { super("PoxBattle scenarios", parent); }

	@Override
	protected void build() {
		root.add(new TitleBar(Icon.SHIELD, "PoxBattle", "Scenario training · late positions you can always win")).bounds(0, 0, width, TITLE_H);
		int top = top(), bottom = bottom();
		List<Scenarios.Scenario> all = Scenarios.all();
		Scenarios.Job job = Scenarios.job();
		boolean running = job != null && job.running;
		Scenarios.Scenario sel = all.stream().filter(s -> s.time() == selectedTime).findFirst().orElse(all.isEmpty() ? null : all.get(0));
		int lw = Math.min(260, width * 2 / 5);
		Panel lp = panel("Scenarios", M, top, lw, bottom - top);
		lp.rightText = all.stream().filter(Scenarios.Scenario::solved).count() + " of " + all.size() + " solved";
		ListView list = root.add(new ListView());
		list.rowH = 22;
		list.frame = false;
		list.emptyText = "No scenario yet - make one below";
		SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm");
		List<ListView.Row> rows = new ArrayList<>();
		for (Scenarios.Scenario s : all)
			rows.add(new ListView.Row(s.title()).sub(String.join(", ", s.left1()) + " · " + fmt.format(new Date(s.time()))).right(s.solved() ? "solved" : s.proven() ? "open" : "no proof")
				.dot(s.solved() ? Theme.GOOD : Theme.TEXT_MUTED).data(s));
		list.setRows(rows);
		list.selected = sel == null ? -1 : all.indexOf(sel);
		list.onSelect = r -> { selectedTime = ((Scenarios.Scenario) r.data).time(); rebuild(); };
		list.bounds(M + 4, top + 20, lw - 8, bottom - top - 20 - 46 - 36);
		// what kind of scenario to look for
		int oy = bottom - 42 - 36;
		root.add(new Panel.Text("Start", Theme.TEXT_MUTED)).bounds(M + 8, oy + 3, 40, 10);
		int ox = M + 8 + 44, sbw = (lw - 16 - 44 - 6) / 4;
		for (int i = 0; i < 4; i++) {
			int n = i;
			Button b = root.add(new Button(SITUATIONS[i], () -> situation = n));
			b.activeWhen(() -> situation == n);
			b.tip(i == 0 ? "Even or ahead, whatever comes first" : i == 3 ? "You start behind - still winnable, but the search takes longer" : "How the position starts for you");
			b.bounds(ox + i * (sbw + 2), oy, sbw, 14);
		}
		root.add(new Panel.Text("Solution", Theme.TEXT_MUTED)).bounds(M + 8, oy + 19, 44, 10);
		int lbw = (lw - 16 - 44 - 4) / 3;
		for (int i = 0; i < 3; i++) {
			int n = LINES[i];
			Button b = root.add(new Button(n == 0 ? "any length" : "max " + n, () -> maxLine = n));
			b.activeWhen(() -> maxLine == n);
			b.tip(n == 0 ? "The winning line may be as long as it takes" : "Only positions with a winning line of at most " + n + " choices");
			b.bounds(ox + i * (lbw + 2), oy + 16, lbw, 14);
		}
		// new scenario
		int ny = bottom - 42;
		List<String> names = Teams.names();
		String team = names.contains(Config.get().team) ? Config.get().team : "";
		if (running) {
			root.add(new Panel.Text(Gfx.trim(job.status, lw - 16), Theme.TEXT_DIM)).bounds(M + 8, ny, lw - 16, 10);
			root.add(new Button("Stop", () -> { job.stop = true; }).withIcon(Icon.CLOSE)).bounds(M + 8, ny + 14, lw - 16, 18);
		} else {
			if (job != null && !job.error.isEmpty()) root.add(new Panel.Text(Gfx.trim(job.error, lw - 16), Theme.CONFLICT)).bounds(M + 8, ny, lw - 16, 10);
			else root.add(new Panel.Text("New scenario with", Theme.TEXT_MUTED)).bounds(M + 8, ny, lw - 16, 10);
			int bw = (lw - 16 - 4) / 2;
			Button mine = root.add(new Button(team.isEmpty() ? "My team" : Gfx.trim(team, bw - 24), () -> find(Teams.load(team))).withIcon(Icon.PLUS));
			mine.enabledWhen(() -> Data.get().loaded() && !team.isEmpty());
			mine.tip(team.isEmpty() ? "Select a team in the lobby or the team builder first" : "A position from a battle of " + team + " against a random ranked team");
			mine.bounds(M + 8, ny + 14, bw, 18);
			Button rnd = root.add(new Button("Random teams", () -> find(null)).withIcon(Icon.PLUS));
			rnd.enabledWhen(() -> Data.get().loaded());
			rnd.tip("Both sides get a random team of ranked sets");
			rnd.bounds(M + 8 + bw + 4, ny + 14, bw, 18);
		}

		int x = M + lw + M, w = width - x - M;
		panel(sel == null ? "Scenario" : sel.title(), x, top, w, bottom - top);
		if (sel == null) {
			root.add(new Dialogs.Label("A scenario is the end of a battle: two or three Pokemon are left on each side and you take over.\n\n"
				+ "Each one can be won. The opponent always answers by the same fixed rule and the dice are fixed, so the same choices always lead to the same battle - "
				+ "and a scenario is only kept after a winning line was found. If you are stuck, Solution shows that line.", w - 16)).bounds(x + 8, top + 24, w - 16, 90);
			return;
		}
		String text = "You: " + String.join(", ", sel.left1()) + "\n" + sel.p2() + ": " + String.join(", ", sel.left2())
			+ "\n\nRules: " + sel.rules() + " · " + (sel.solved() ? "solved" : "not solved yet")
			+ (sel.proven() ? "" : "\n\nThis position comes from one of your battles and no winning line was found for it: it may not be winnable. The same choices still always give the same battle.")
			+ (!sel.proven() ? "" : "\n\nIt can be won: the same choices always give the same battle here, so you can try again as often as you like (Rematch after the battle). "
			+ "The winning line that was found has " + sel.line().size() + " choices; there may be shorter ones.");
		root.add(new Dialogs.Label(text, w - 16)).bounds(x + 8, top + 24, w - 16, bottom - top - 60);
		int by = bottom - 24, bx = x + 8;
		Scenarios.Scenario sc = sel;
		int pw = Gfx.width("Play") + 30;
		root.add(new Button("Play", () -> play(sc)).style(Button.Style.ACCENT).withIcon(Icon.PLAY)).bounds(bx, by, pw, 18);
		bx += pw + 4;
		int sw = Gfx.width("Solution") + 26;
		root.add(new Button("Solution", () -> openPopup(Dialogs.message("A line that wins", String.join("\n", sc.line().size() > 24 ? sc.line().subList(0, 24) : sc.line())
			+ (sc.line().size() > 24 ? "\n... and " + (sc.line().size() - 24) + " more of the same kind" : "")))).withIcon(Icon.SEARCH)
			.enabledWhen(sc::proven)
			.tip(sc.proven() ? "Shows the choices that were found to win this position" : "No winning line is known for this one")).bounds(bx, by, sw, 18);
		int dw = Gfx.width("Delete") + 26;
		root.add(new Button("Delete", () -> openPopup(Dialogs.confirm("Delete scenario", "This scenario is removed for good.", sc.title(), "Delete", () -> { Scenarios.delete(sc); rebuild(); })))
			.style(Button.Style.DANGER).withIcon(Icon.TRASH)).bounds(x + w - 8 - dw, by, dw, 18);
	}

	private void find(List<TeamSet> mine) {
		Rules rules = Rules.byName(Config.get().rules);
		if (rules.random) rules = Rules.RANKED;
		if (mine != null) {
			List<String> errs = rules.check(mine, Data.get());
			if (!errs.isEmpty()) { openPopup(Dialogs.message("Team not allowed", "Under the rules \"" + rules.name + "\": " + errs.get(0), true)); return; }
		}
		var p = client.player;
		Scenarios.find(mine, rules, p == null ? "You" : p.getName().getString(), Data.get(), situation, maxLine);
		rebuild();
	}

	private void play(Scenarios.Scenario sc) {
		Trainers.Trainer rival = new Trainers.Trainer("scenario", sc.p2(), "Scenario", Trainers.Level.HARD, Trainers.Kind.TRAINER, 0, 0);
		BattleSession s = new BattleSession(rival, Trainers.Level.HARD, Rules.byName(sc.rules()), TeamSet.parse(sc.mine()), TeamSet.parse(sc.theirs()));
		s.scenario = sc;
		client.setScreen(new BattleScreen(this, s));
		s.start();
	}

	@Override
	public void tick() {
		super.tick();
		Scenarios.Job job = Scenarios.job();
		if (job == null || hasPopup()) return;
		if (job.running != wasRunning || !job.status.equals(lastStatus)) {
			if (wasRunning && !job.running && job.result != null) selectedTime = job.result.time();
			wasRunning = job.running;
			lastStatus = job.status;
			rebuild();
		}
	}

	@Override
	protected String status() { return "Every scenario was checked to be winnable · not counted in your stats"; }
}
