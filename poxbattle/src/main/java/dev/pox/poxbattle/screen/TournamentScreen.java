package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.battle.BattleSession;
import dev.pox.poxbattle.battle.Series;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.List;

/** Knock-out tournament of 8 (you + 7 trainers, Best of 3): the bracket, your next match, start / give up. */
public class TournamentScreen extends PbScreen {
	private String problem = "";
	private boolean building;

	public TournamentScreen(Screen parent) { super("PoxBattle tournament", parent); }

	@Override
	protected void build() {
		Tournament t = Tournament.get();
		root.add(new TitleBar(Icon.STAR, "PoxBattle", t == null ? "Tournament" : "Tournament · 8 · Best of 3 · " + t.rules)).bounds(0, 0, width, TITLE_H);
		int top = top(), bottom = bottom();
		if (t != null && !t.finished && !t.youAreOut()) {
			int gw = Gfx.width("Give up") + 26;
			root.add(new Button("Give up", () -> openPopup(Dialogs.confirm("Give up the tournament", "The tournament ends here.",
				"Your wins so far count in the stats.", "Give up", () -> { Tournament.giveUp(); rebuild(); }))).style(Button.Style.DANGER).withIcon(Icon.CLOSE))
				.bounds(width - M - gw, 3, gw, 18);
		}
		if (t == null) { startPanel(top, bottom); return; }

		root.add(new Bracket(t)).bounds(M, top, width - 2 * M, bottom - top - 30);
		int by = bottom - 24;
		root.add(new Panel(null)).bounds(M, by, width - 2 * M, 24);
		int[] m = t.yourMatch();
		String text;
		if (t.champion() != null) text = t.champion().equals(Tournament.YOU) ? "You won the tournament! The cup is in your badges." : Tournament.name(t.champion()) + " won the tournament.";
		else if (t.youAreOut()) text = "You are out. The other matches are decided by level.";
		else if (m == null) text = "";
		else {
			int[] s = t.score(m[0], m[1]);
			boolean first = t.rounds.get(m[0]).get(2 * m[1]).equals(Tournament.YOU);
			int w = first ? s[0] : s[1], l = first ? s[1] : s[0];
			text = Tournament.roundName(m[0]) + " vs " + Tournament.name(t.opponent(m)) + (w + l == 0 ? "" : " · " + w + " - " + l) + " · your team: " + t.team + " (fixed)";
		}
		root.add(new Panel.Text(problem.isEmpty() ? text : problem, problem.isEmpty() ? Theme.TEXT : Theme.CONFLICT)).bounds(M + 8, by + 7, width - 2 * M - 160, 10);
		int pw = 130;
		Button play;
		if (m != null && !t.youAreOut()) {
			play = new Button("Play the match", this::play).style(Button.Style.ACCENT).withIcon(Icon.PLAY);
			play.enabledWhen(() -> !building && Data.get().loaded());
		} else play = new Button("New tournament", () -> { Tournament.giveUp(); rebuild(); }).style(Button.Style.ACCENT).withIcon(Icon.RESET);
		root.add(play).bounds(width - M - 4 - pw, by + 3, pw, 18);
	}

	private void startPanel(int top, int bottom) {
		Config c = Config.get();
		int w = Math.min(360, width - 2 * M), x = (width - w) / 2, h = 150, y = top + Math.max(0, (bottom - top - h) / 3);
		panel("New tournament", x, y, w, h);
		root.add(new Dialogs.Label("You and seven trainers, knock-out, Best of 3 per match. Your team stays the same for the whole tournament. "
			+ "Matches between two trainers are decided by chance, weighted by their level. Win the final for a cup badge.", w - 16)).bounds(x + 8, y + 22, w - 16, 40);
		List<String> names = Teams.names();
		String team = names.contains(c.team) ? c.team : names.isEmpty() ? "" : names.get(0);
		int ry = y + 68;
		root.add(new Panel.Text("Your team", Theme.TEXT_DIM)).bounds(x + 8, ry + 4, 80, 10);
		root.add(new Button(team.isEmpty() ? "No team yet" : team, () -> {
			Menu menu = new Menu(x + 90, ry + 18);
			for (String n : names) menu.item(n, "", () -> { c.team = n; Config.save(); rebuild(); });
			openPopup(menu);
		}).withIcon(Icon.ARROW_DOWN)).bounds(x + 90, ry, w - 98, 16);
		root.add(new Panel.Text("Rules", Theme.TEXT_DIM)).bounds(x + 8, ry + 24, 80, 10);
		root.add(new Button(c.rules, () -> {
			Menu menu = new Menu(x + 90, ry + 38);
			for (Rules r : Rules.PRESETS) if (!r.random) menu.item(r.name, "", () -> { c.rules = r.name; Config.save(); rebuild(); });
			openPopup(menu);
		}).withIcon(Icon.ARROW_DOWN)).bounds(x + 90, ry + 20, w - 98, 16);
		Button go = root.add(new Button("Start tournament", () -> {
			Rules r = Rules.byName(c.rules);
			List<String> errs = r.check(Teams.load(team), Data.get());
			if (!errs.isEmpty()) { problem = "Your team: " + errs.get(0); rebuild(); return; }
			problem = "";
			Tournament.start(team, r.name);
			rebuild();
		}).style(Button.Style.ACCENT).withIcon(Icon.PLAY));
		go.enabledWhen(() -> !team.isEmpty() && Data.get().loaded());
		go.bounds(x + w - 8 - 130, y + h - 24, 130, 18);
		if (!problem.isEmpty()) root.add(new Panel.Text(problem, Theme.CONFLICT)).bounds(x + 8, y + h - 20, w - 150, 10);
	}

	private void play() {
		Tournament t = Tournament.get();
		int[] m = t == null ? null : t.yourMatch();
		if (m == null) return;
		Rules rules = Rules.byName(t.rules);
		List<TeamSet> mine = Teams.load(t.team);
		if (mine.isEmpty()) { problem = "Your tournament team \"" + t.team + "\" is gone"; rebuild(); return; }
		Trainers.Trainer opp = Trainers.byId(t.opponent(m));
		building = true;
		problem = "Building " + opp.name + "'s team...";
		LobbyScreen.teamFor(opp, rules, theirs -> {
			building = false;
			problem = "";
			if (theirs.isEmpty()) { problem = "No team for " + opp.name; return; }
			Series se = Series.bestOf3();
			se.title = "Tournament " + Tournament.roundName(m[0]).toLowerCase(java.util.Locale.ROOT);
			se.onOver = s -> { Tournament.get().yourResult(m, s.wins, s.losses); };
			BattleSession s = new BattleSession(opp, opp.level != null ? opp.level : Trainers.Level.HARD, rules, mine, theirs);
			s.series = se;
			client.setScreen(new BattleScreen(this, s));
			s.start();
		});
	}

	@Override
	protected String status() { return "Your matches are played · the others are decided by level"; }

	/** The bracket: quarter finals, semi finals, final, cup. */
	static final class Bracket extends Comp {
		final Tournament t;
		Bracket(Tournament t) { this.t = t; }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int cols = 4, gap = 16, cw = Math.min(150, (w - gap * (cols - 1)) / cols);
			int total = cols * cw + (cols - 1) * gap, x0 = x + (w - total) / 2;
			int mh = 26;
			for (int r = 0; r < 3; r++) {
				int n = 4 >> r;
				int cx = x0 + r * (cw + gap);
				Gfx.text(g, Tournament.roundName(r).toUpperCase(java.util.Locale.ROOT), cx, y, Theme.TEXT_MUTED);
				for (int m = 0; m < n; m++) {
					int slot = (h - 14) / n, my2 = y + 14 + m * slot + (slot - mh) / 2;
					String a = "?", b = "?";
					if (r < t.rounds.size()) { List<String> l = t.rounds.get(r); if (2 * m + 1 < l.size()) { a = l.get(2 * m); b = l.get(2 * m + 1); } }
					int[] s = t.score(r, m);
					String w0 = t.winner(r, m);
					boolean mine = a.equals(Tournament.YOU) || b.equals(Tournament.YOU), live = mine && w0 == null && !a.equals("?");
					Gfx.box(g, cx, my2, cw, mh, Theme.PANEL, live ? Theme.ACCENT : Theme.PANEL_BORDER);
					line(g, cx, my2 + 1, cw, a, s[0], w0 != null && w0.equals(a), w0 != null);
					line(g, cx, my2 + 13, cw, b, s[1], w0 != null && w0.equals(b), w0 != null);
					// connector to the next round
					if (r < 2) Gfx.fill(g, cx + cw, my2 + mh / 2, gap / 2, 1, Theme.PANEL_BORDER);
				}
			}
			// cup
			int cx = x0 + 3 * (cw + gap) + cw / 2, cy = y + h / 2 - 10;
			String champ = t.champion();
			int col = champ == null ? Theme.PANEL_LIGHT : champ.equals(Tournament.YOU) ? Theme.CONFLICT : Theme.TEXT_MUTED;
			for (int r = 0; r < 9; r++) { int half = r < 5 ? r : 8 - r; Gfx.fill(g, cx - half - 1, cy + r * 2, half * 2 + 2, 2, col); }
			Gfx.textCentered(g, champ == null ? "Cup" : Tournament.name(champ), cx, cy + 22, champ == null ? Theme.TEXT_MUTED : Theme.WHITE);
		}

		private static void line(DrawContext g, int x, int y, int w, String id, int score, boolean won, boolean done) {
			boolean you = id.equals(Tournament.YOU);
			if (you) Gfx.fill(g, x + 1, y, w - 2, 12, Theme.SELECTED);
			String name = id.equals("?") ? "?" : Tournament.name(id);
			Gfx.text(g, Gfx.trim(name, w - 24), x + 5, y + 2, done && !won ? Theme.TEXT_MUTED : you ? Theme.WHITE : Theme.TEXT);
			if (!id.equals("?")) Gfx.textRight(g, String.valueOf(score), x + w - 5, y + 2, won ? Theme.GOOD : Theme.TEXT_DIM);
		}

		@Override public boolean over(double mx, double my) { return false; }
	}
}
