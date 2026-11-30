package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.data.Records;
import dev.pox.poxbattle.data.Trainers;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Stats (draft A, no Elo): four numbers on top, the badges (first win against each trainer, tournament cups), wins
 * and losses per trainer as bars, and the last battles. "Replays" opens the same screen as a full list of the saved
 * battles (click one to watch it).
 */
public class RecordsScreen extends PbScreen {
	private final boolean replaysOnly;

	public RecordsScreen(Screen parent) { this(parent, false); }

	public RecordsScreen(Screen parent, boolean replaysOnly) {
		super(replaysOnly ? "PoxBattle replays" : "PoxBattle stats", parent);
		this.replaysOnly = replaysOnly;
	}

	@Override
	protected void build() {
		root.add(new TitleBar(replaysOnly ? Icon.PLAY : Icon.STAR, "PoxBattle", replaysOnly ? "Replays" : "Stats")).bounds(0, 0, width, TITLE_H);
		int top = top(), bottom = bottom();
		Records.Stats st = Records.get();
		List<Records.Replay> reps = Records.replays();
		if (replaysOnly) {
			Panel rp = panel("Saved battles", M, top, width - 2 * M, bottom - top);
			rp.rightText = reps.size() + (Config.get().replays ? "" : " · saving off");
			replayList(reps, M + 6, top + 20, width - 2 * M - 12, bottom - top - 22, Integer.MAX_VALUE);
			return;
		}
		int rw = Gfx.width("Reset stats") + 26;
		root.add(new Button("Reset stats", () -> openPopup(Dialogs.confirm("Reset stats", "All wins, losses, streaks and badges are gone.",
			"Saved replays stay.", "Reset", () -> { Records.reset(); rebuild(); }))).style(Button.Style.DANGER).withIcon(Icon.TRASH)).bounds(width - M - rw, 3, rw, 18);

		if (!replaysOnly) {
			int sw0 = Gfx.width("Coach summary") + 26;
			root.add(new Button("Coach summary", () -> client.setScreen(new CoachSummaryScreen(this))).withIcon(Icon.SEARCH)
				.tip("What the coach found over your last " + dev.pox.poxbattle.battle.CoachSummary.BATTLES + " saved battles: the mistakes that come back")).bounds(width - M - rw - 4 - sw0, 3, sw0, 18);
		}
		// --- four numbers
		int games = st.wins + st.losses + st.ties;
		String[][] tiles = {{st.wins + " - " + st.losses, "wins - losses"}, {games == 0 ? "-" : Math.round(st.wins * 100.0 / games) + " %", "win rate"},
			{String.valueOf(st.bestStreak), "best streak (now " + st.streak + ")"}, {String.valueOf(st.gauntletBest), "best gauntlet run"}};
		int gap = 6, tw = (width - 2 * M - 3 * gap) / 4;
		for (int i = 0; i < 4; i++) root.add(new Tile(tiles[i][0], tiles[i][1], i == 2 ? Theme.ACCENT_LIGHT : Theme.WHITE)).bounds(M + i * (tw + gap), top, tw, 30);
		int y = top + 36;

		// --- badges
		List<Trainers.Trainer> named = new ArrayList<>();
		for (Trainers.Trainer t : Trainers.all()) if (t.kind == Trainers.Kind.TRAINER) named.add(t);
		int got = 0;
		for (Trainers.Trainer t : named) if (st.badges.containsKey(t.id)) got++;
		long cups = st.badges.keySet().stream().filter(k -> k.startsWith("cup")).count();
		Panel bp = panel("Badges", M, y, width - 2 * M, 50);
		bp.rightText = got + " / " + named.size() + (cups > 0 ? " · " + cups + " cups" : "");
		root.add(new Badges(named, st)).bounds(M + 8, y + 20, width - 2 * M - 16, 26);
		y += 50 + M;

		// --- per trainer + last battles
		int lw = (width - 3 * M) / 2;
		panel("Per trainer", M, y, lw, bottom - y);
		root.add(new Bars(Trainers.all().stream().filter(t -> t.kind == Trainers.Kind.TRAINER || st.trainers.containsKey(t.id)).toList(), st)).bounds(M + 8, y + 20, lw - 16, bottom - y - 24);
		int rx = M + lw + M;
		Panel lp = panel("Last battles", rx, y, width - rx - M, bottom - y);
		lp.rightText = reps.size() + " saved";
		int aw = Gfx.width("All replays") + 26;
		root.add(new Button("All replays", () -> client.setScreen(new RecordsScreen(this, true))).withIcon(Icon.LIST)).bounds(width - M - 8 - aw, bottom - 22, aw, 16);
		replayList(reps, rx + 6, y + 20, width - rx - M - 12, bottom - y - 46, 8);
	}

	private void replayList(List<Records.Replay> reps, int x, int y, int w, int h, int max) {
		ListView list = root.add(new ListView());
		list.rowH = 20;
		list.frame = false;
		list.emptyText = Config.get().replays ? "No saved battles yet" : "Saving replays is off (Settings)";
		SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm");
		List<ListView.Row> rr = new ArrayList<>();
		for (Records.Replay r : reps) {
			if (rr.size() >= max) break;
			ListView.Row row = new ListView.Row("vs " + r.trainer() + " · " + r.result())
				.sub(fmt.format(new Date(r.time())) + " · " + r.turns() + " turns · " + r.rules() + " · " + r.level())
				.right("watch ›").data(r);
			row.dot(r.result().equals("Won") ? Theme.GOOD : r.result().equals("Lost") ? Theme.CONFLICT : Theme.TEXT_MUTED);
			rr.add(row);
		}
		list.setRows(rr);
		list.onSelect = r -> client.setScreen(new ReplayScreen(this, ((Records.Replay) r.data).file()));
		list.bounds(x, y, w, h);
	}

	@Override
	protected String status() { return replaysOnly ? "Click a battle to watch it again · the last " + Records.KEEP_REPLAYS + " are kept" : "A badge for the first win against each trainer · cups from tournaments"; }

	/** A big number with a small note. */
	static final class Tile extends Comp {
		final String main, note;
		final int color;
		Tile(String main, String note, int color) { this.main = main; this.note = note; this.color = color; }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.PANEL, Theme.PANEL_BORDER);
			var m = g.getMatrices();
			m.push();
			m.translate(x + 8, y + 4, 0);
			m.scale(1.5f, 1.5f, 1);
			Gfx.text(g, main, 0, 0, color);
			m.pop();
			Gfx.text(g, Gfx.trim(note, w - 16), x + 8, y + h - 11, Theme.TEXT_MUTED);
		}
		@Override public boolean over(double mx, double my) { return false; }
	}

	/** One diamond per trainer: bright when beaten once; tournament cups at the end. */
	static final class Badges extends Comp {
		final List<Trainers.Trainer> trainers;
		final Records.Stats st;
		Badges(List<Trainers.Trainer> trainers, Records.Stats st) { this.trainers = trainers; this.st = st; }

		private List<String[]> items() {
			List<String[]> out = new ArrayList<>();
			for (Trainers.Trainer t : trainers) out.add(new String[]{t.id, t.name});
			for (String k : st.badges.keySet()) if (k.startsWith("cup")) out.add(new String[]{k, "Cup"});
			return out;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			List<String[]> it = items();
			int cw = Math.max(36, Math.min(64, w / Math.max(1, it.size())));
			for (int i = 0; i < it.size() && (i + 1) * cw <= w; i++) {
				boolean have = st.badges.containsKey(it.get(i)[0]);
				boolean cup = it.get(i)[0].startsWith("cup");
				int cx = x + i * cw + cw / 2;
				// a small diamond from stacked lines
				for (int r = 0; r < 7; r++) {
					int half = r < 4 ? r : 6 - r;
					Gfx.fill(g, cx - half - 1, y + r * 2, half * 2 + 2, 2, have ? (cup ? Theme.CONFLICT : Theme.ACCENT) : Theme.PANEL_LIGHT);
				}
				Gfx.textCentered(g, Gfx.trim(it.get(i)[1], cw - 2), cx, y + 16, have ? Theme.TEXT : Theme.TEXT_MUTED);
			}
		}

		@Override
		public String tooltipAt(double mx, double my) {
			List<String[]> it = items();
			int cw = Math.max(36, Math.min(64, w / Math.max(1, it.size())));
			int i = (int) ((mx - x) / cw);
			if (i < 0 || i >= it.size()) return null;
			Long t = st.badges.get(it.get(i)[0]);
			String name = it.get(i)[1];
			if (t == null) return name + ": not beaten yet";
			return name + (it.get(i)[0].startsWith("cup") ? " tournament won" : " beaten") + (t > 0 ? " on " + new SimpleDateFormat("yyyy-MM-dd").format(new Date(t)) : "");
		}
	}

	/** Wins (green) and losses (orange) per trainer as bars. */
	static final class Bars extends Comp {
		final List<Trainers.Trainer> trainers;
		final Records.Stats st;
		Bars(List<Trainers.Trainer> trainers, Records.Stats st) { this.trainers = trainers; this.st = st; }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int maxGames = 1;
			for (Trainers.Trainer t : trainers) { int[] wl = st.trainers.getOrDefault(t.id, new int[2]); maxGames = Math.max(maxGames, wl[0] + wl[1]); }
			int nameW = Math.min(80, w / 3), barW = w - nameW - 44, rh = 13;
			for (int i = 0; i < trainers.size() && (i + 1) * rh <= h; i++) {
				Trainers.Trainer t = trainers.get(i);
				int[] wl = st.trainers.getOrDefault(t.id, new int[2]);
				int ry = y + i * rh;
				Gfx.text(g, Gfx.trim(t.name, nameW - 4), x, ry + 2, wl[0] + wl[1] == 0 ? Theme.TEXT_MUTED : Theme.TEXT);
				Gfx.fill(g, x + nameW, ry + 2, barW, 8, Theme.INPUT_BG);
				int ww = barW * wl[0] / maxGames, lw = barW * wl[1] / maxGames;
				Gfx.fill(g, x + nameW, ry + 2, ww, 8, Theme.GOOD);
				Gfx.fill(g, x + nameW + ww, ry + 2, lw, 8, Theme.CONFLICT);
				Gfx.textRight(g, wl[0] + " - " + wl[1], x + w, ry + 2, Theme.TEXT_DIM);
			}
		}
		@Override public boolean over(double mx, double my) { return false; }
	}
}
