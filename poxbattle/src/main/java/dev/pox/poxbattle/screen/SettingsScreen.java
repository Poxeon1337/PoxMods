package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.data.Opponents;
import dev.pox.poxbattle.data.Data;
import dev.pox.poxbattle.data.Net;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.screen.Screen;

/** Settings with a sidebar of sections: battle, animations, sound & help, trainers & teams, data. Saved at once. */
public class SettingsScreen extends PbScreen {
	private static final String[] SECTIONS = {"Battle", "Animations", "Sound & help", "Trainers & teams", "Data & downloads"};
	private static int section = 0;
	private String note = "";

	/** For the test bench: which section opens. */
	public static void benchSection(int s) { section = s; }

	public SettingsScreen(Screen parent) {
		super("PoxBattle settings", parent);
	}

	@Override
	protected void build() {
		root.add(new TitleBar(Icon.GEAR, "PoxBattle", "Settings")).bounds(0, 0, width, TITLE_H);
		int top = top(), bottom = bottom();
		int sw = Math.min(130, width / 4);
		root.add(new Panel(null)).bounds(M, top, sw, bottom - top);
		for (int i = 0; i < SECTIONS.length; i++) {
			int n = i;
			Button b = root.add(new Button(SECTIONS[i], () -> { section = n; note = ""; rebuild(); }));
			b.activeWhen(() -> section == n);
			b.bounds(M + 4, top + 4 + i * 20, sw - 8, 18);
		}
		int x = M + sw + M, w = Math.min(380, width - x - M);
		Panel p = panel(SECTIONS[section], x, top, w, bottom - top);
		int ry = top + 22;
		Config c = Config.get();
		switch (section) {
			case 0 -> {
				ry = sw(new Switch("Damage calculator", () -> c.calc, v -> { c.calc = v; Config.save(); })
					.desc("Damage ranges and KO chances of both sides in the battle"), x, ry, w);
				ry = sw(new Switch("Pokemon models", () -> c.models, v -> { c.models = v; Config.save(); })
					.desc("Cobblemon's 3D models, standing still"), x, ry, w);
				ry = sw(new Switch("Ask before forfeiting", () -> c.confirmForfeit, v -> { c.confirmForfeit = v; Config.save(); }), x, ry, w);
				ry = sw(new Switch("Coach review button", () -> c.coach, v -> { c.coach = v; Config.save(); })
					.desc("After a battle: mistakes, missed chances and good turns (needs saved replays)"), x, ry, w);
				ry = sw(new Switch("Lead hint", () -> c.leadHint, v -> { c.leadHint = v; Config.save(); })
					.desc("Team preview: marks the Pokemon that wins the most one-on-ones against the opponent's team"), x, ry, w);
				ry = sw(new Switch("Speed check in the battle", () -> c.speedCheck, v -> { c.speedCheck = v; Config.save(); })
					.desc("Under the opponent's plate: Faster or slower - your real speed against its possible range"), x, ry, w);
				ry = sw(new Switch("Speed line in the team builder", () -> c.speedLine, v -> { c.speedLine = v; Config.save(); })
					.desc("One line under the stats: how many of the most used ranked Pokemon you outspeed, and the next one"), x, ry, w);
				ry = sw(new Switch("Save replays", () -> c.replays, v -> { c.replays = v; Config.save(); })
					.desc("Keeps the last " + dev.pox.poxbattle.data.Records.KEEP_REPLAYS + " battles to watch again"), x, ry, w);
			}
			case 1 -> {
				ry = sw(new Switch("Light mode", () -> c.light, v -> { c.light = v; Theme.apply(v); Config.save(); rebuild(); })
					.desc("Light surfaces with dark text instead of the dark look. Also the sun / moon button on Home"), x, ry, w);
				ry = sw(new Switch("Animations", () -> c.animations, v -> { c.animations = v; Config.save(); })
					.desc("Calm HP bar movement. Off: values jump straight to the new number"), x, ry, w);
				ry = sw(new Switch("Pokemon animations", () -> c.modelAnimations, v -> { c.modelAnimations = v; Config.save(); })
					.desc("Models move in the battle and the big views; attack, hit, faint and cry in the battle. Off: they stand still"), x, ry, w);
				root.add(new Dialogs.Label("PoxBattle never moves the camera. Small pictures (tiles, lists, team rows) always stand still.", w - 16)).bounds(x + 8, ry + 4, w - 16, 30);
			}
			case 2 -> {
				ry = sw(new Switch("Tooltips", () -> c.tooltips, v -> { c.tooltips = v; Config.save(); }).desc("after 450 ms"), x, ry, w);
				ry = sw(new Switch("Sounds", () -> c.sounds, v -> { c.sounds = v; Config.save(); }).desc("click on press"), x, ry, w);
				ry = sw(new Switch("Hover sounds", () -> c.hoverSounds, v -> { c.hoverSounds = v; Config.save(); }), x, ry, w);
			}
			case 3 -> {
				int hidden = Opponents.hiddenCount(), edited = Opponents.get().edited.size();
				p.rightText = Opponents.get().custom.size() + " own trainers";
				root.add(new Dialogs.Label(hidden + " default trainers hidden · " + edited + " default trainers changed. Your own trainers are not touched.", w - 16))
					.bounds(x + 8, ry, w - 16, 20);
				ry += 24;
				Button rb = root.add(new Button("Restore default trainers", () -> openPopup(Dialogs.confirm("Restore default trainers",
					"Changes to the default trainers are lost.", "Hidden default trainers come back, their names, levels and teams are as shipped.", "Restore",
					() -> { Opponents.restoreDefaults(); note = "Default trainers restored"; rebuild(); }))).withIcon(Icon.RESET));
				rb.enabledWhen(() -> Opponents.hiddenCount() + Opponents.get().edited.size() > 0);
				rb.bounds(x + 8, ry, Math.min(200, w - 16), 18);
				ry += 24;
				Button rt = root.add(new Button("Default teams for all trainers", () -> {
					c.rolledTrainers.clear(); Config.save(); LobbyScreen.TEAMS.clear(); note = "Trainers play their own teams again"; rebuild();
				}).withIcon(Icon.RESET).tip("Undo every \"New team\" in the lobby"));
				rt.enabledWhen(() -> !c.rolledTrainers.isEmpty());
				rt.bounds(x + 8, ry, Math.min(200, w - 16), 18);
				ry += 24;
			}
			default -> {
				ry = sw(new Switch("Load at game start", () -> c.preload, v -> { c.preload = v; Config.save(); })
					.desc("Loads the Pokemon data in the background when the game starts, so nothing waits later"), x, ry, w);
				ry = sw(new Switch("Offline mode", () -> c.offline, v -> { c.offline = v; Config.save(); })
					.desc("Only use the saved copy of the Delta data, never download"), x, ry, w);
for (Switch extra : dev.pox.poxbattle.dev.Dev.switches()) ry = sw(extra, x, ry, w);
				Data dd = Data.get();
root.add(new Panel.Text("Ranked usage: " + dd.ranked.source(), Theme.TEXT_MUTED)).bounds(x + 8, ry + 2, w - 16, 10);
				ry += 12;
				String read = dev.pox.poxbattle.dev.Dev.status();
				for (String line : read.isEmpty() ? new String[0] : read.split("\n")) { root.add(new Panel.Text(line, Theme.TEXT_MUTED)).bounds(x + 8, ry + 2, w - 16, 10); ry += 12; }
				ry += 4;
				root.add(new Panel.Text("Ranked usage from", Theme.TEXT)).bounds(x + 8, ry, 120, 18);
				int bw = 50;
				String[] elos = {"1000", "1300", "1500"};
				for (int i = 0; i < elos.length; i++) {
					String e = elos[i];
					Button b = root.add(new Button(e + "+", () -> { c.rankedElo = e; Config.save(); Data.get().ranked.loadIndex(24); rebuild(); }));
					b.activeWhen(() -> c.rankedElo.equals(e));
					b.tip("Delta ranked players with at least " + e + " rating");
					b.bounds(x + w - 8 - (3 - i) * (bw + 2), ry + 1, bw, 16);
				}
				ry += 22;
				Button upd = root.add(new Button("Update Delta data now", () -> {
					note = "Downloading...";
					Data.get().refreshFiles().thenRun(() -> note = "Downloaded. New moves and Pokemon are used after a game restart.");
				}).withIcon(Icon.DOWNLOAD));
				upd.enabledWhen(() -> !c.offline);
				upd.bounds(x + 8, ry + 1, w - 16, 16);
				ry += 22;
				if (note.isEmpty()) note = savedText();
			}
		}
		if (!note.isEmpty()) root.add(new Panel.Text(note, Theme.TEXT_MUTED)).bounds(x + 8, ry + 2, w - 16, 10);
	}

	private int sw(Switch s, int x, int y, int w) {
		root.add(s).bounds(x + 4, y, w - 8, 18);
		return y + 22;
	}

	private static String savedText() {
		String s = Net.savedAt("delta/moves.js");
		return s == null ? "No saved Delta data yet" : "Saved copy from " + s;
	}

	@Override
	protected String status() { return "Changes are saved immediately"; }
}
