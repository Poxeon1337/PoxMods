package dev.pox.poxbattle.screen;

import com.google.gson.JsonObject;
import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.battle.BattleSession;
import dev.pox.poxbattle.battle.Coach;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.nio.file.Path;
import java.util.*;

/** Coach review of a saved battle: mistakes, missed chances and good turns, each with a "Show turn" link. */
public class CoachScreen extends PbScreen {
	private final Path file;
	private JsonObject rep;
	private Coach.Report report;
	private volatile int done;
	private int total;
	private String error = "";
	private double scroll;

	public CoachScreen(Screen parent, Path file) {
		super("PoxBattle coach", parent);
		this.file = file;
		try {
			rep = Records.load(file);
			total = rep.getAsJsonArray("frames").size();
			new Coach(rep).run(i -> done = i).whenComplete((r, err) -> client.execute(() -> {
				if (err != null) error = "The review failed: " + err.getMessage();
				report = r;
				if (client.currentScreen == this) rebuild();
			}));
		} catch (Exception e) {
			error = "The replay could not be read: " + e.getMessage();
		}
	}

	private String str(String k) { return rep != null && rep.has(k) ? rep.get(k).getAsString() : ""; }

	@Override
	protected void build() {
		root.add(new TitleBar(Icon.SEARCH, "PoxBattle", "Coach review · vs " + str("trainer") + " · " + str("result") + " in " + str("turns") + " turns")).bounds(0, 0, width, TITLE_H);
		int rw = Gfx.width("Open replay") + 26;
		root.add(new Button("Open replay", () -> client.setScreen(new ReplayScreen(this, file))).withIcon(Icon.PLAY)).bounds(width - M - rw, 3, rw, 18);
		if (report == null) return;
		int top = top(), bottom = bottom();
		int sw = Math.min(200, width / 3), lw = width - 3 * M - sw;
		Panel lp = panel("Turns to look at", M, top, lw, bottom - top);
		long big = report.tips.stream().filter(t -> t.kind() == Coach.Kind.BIG).count(), missed = report.tips.stream().filter(t -> t.kind() == Coach.Kind.MISSED).count();
		lp.rightText = big + " big · " + missed + " missed · " + (report.tips.size() - big - missed) + " good";
		root.add(new Tips()).bounds(M + 6, top + 20, lw - 12, bottom - top - 24);

		int x = M + lw + M;
		panel("Summary", x, top, sw, 92);
		String[][] kv = {{"Mistakes", big + " big · " + missed + " small"}, {"Switches", String.valueOf(report.switches)},
			{"Damage dealt", Math.round(report.dealt) + " %"}, {"Damage taken", Math.round(report.taken) + " %"}, {"Steps", String.valueOf(report.steps)}};
		int y = top + 22;
		for (String[] r : kv) {
			root.add(new Panel.Text(r[0], Theme.TEXT_MUTED)).bounds(x + 8, y, 80, 10);
			root.add(new Panel.Text(r[1], Theme.TEXT)).bounds(x + 90, y, sw - 98, 10);
			y += 13;
		}
		y = top + 92 + M;
		StringBuilder tip = new StringBuilder();
		if (!report.neverUsed.isEmpty()) tip.append(String.join(", ", report.neverUsed)).append(report.neverUsed.size() == 1 ? " was" : " were").append(" never used. ");
		report.betterSwitch.entrySet().stream().max(Map.Entry.comparingByValue())
			.ifPresent(e -> tip.append(e.getKey()).append(" would have been the better switch ").append(e.getValue()).append(e.getValue() == 1 ? " time. " : " times. "));
		if (tip.length() == 0) tip.append(big + missed == 0 ? "No clear mistakes found. Well played!" : "Look at the turns on the left.");
		int th = Math.max(50, Math.min(100, bottom - y - 30));
		panel("Tip for next time", x, y, sw, th);
		root.add(new Dialogs.Label(tip.toString(), sw - 16)).bounds(x + 8, y + 22, sw - 16, th - 26);
		Button again = root.add(new Button("Rematch, same teams", this::rematch).style(Button.Style.ACCENT).withIcon(Icon.PLAY));
		again.enabledWhen(() -> Data.get().loaded());
		again.bounds(x, bottom - 18, sw, 18);
	}

	private void rematch() {
		Trainers.Trainer t = Trainers.byId(str("trainerId").isEmpty() ? Config.get().opponent : str("trainerId"));
		Rules rules = Rules.byName(str("rules"));
		List<TeamSet> mine = TeamSet.parse(str("mine")), theirs = TeamSet.parse(str("theirs"));
		if (mine.isEmpty() || theirs.isEmpty()) return;
		BattleSession s = new BattleSession(t, Trainers.level(str("level"), Trainers.Level.HARD), rules, mine, theirs);
		client.setScreen(new BattleScreen(parent, s));
		s.start();
	}

	@Override
	protected void renderContent(DrawContext g, int mx, int my, float delta) {
		if (!error.isEmpty()) { Gfx.textCentered(g, error, width / 2, height / 2, Theme.DANGER); return; }
		if (report == null) {
			Gfx.textCentered(g, "Going through the battle... step " + done + " / " + total, width / 2, height / 2 - 8, Theme.TEXT_DIM);
			int bw = Math.min(240, width - 40), bx = width / 2 - bw / 2;
			Gfx.fill(g, bx, height / 2 + 6, bw, 4, Theme.PANEL_LIGHT);
			Gfx.fill(g, bx, height / 2 + 6, bw * done / Math.max(1, total), 4, Theme.ACCENT);
		}
	}

	@Override
	public void tick() {
		super.tick();
	}

	/** The tips as cards: kind, turn, title, explanation, "Show turn". */
	final class Tips extends Comp {
		static final int CARD = 52;

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			List<Coach.Tip> tips = report.tips;
			scroll = Math.max(0, Math.min(Math.max(0, tips.size() * (CARD + 4) - h), scroll));
			if (tips.isEmpty()) { Gfx.text(g, "Nothing clear to point out in this battle.", x + 2, y + 4, Theme.TEXT_MUTED); return; }
			g.enableScissor(x, y, x + w, y + h);
			for (int i = 0; i < tips.size(); i++) {
				Coach.Tip t = tips.get(i);
				int cy = y + i * (CARD + 4) - (int) scroll;
				if (cy + CARD < y || cy > y + h) continue;
				int col = t.kind() == Coach.Kind.BIG ? Theme.DANGER : t.kind() == Coach.Kind.MISSED ? Theme.CONFLICT : Theme.GOOD;
				String kind = t.kind() == Coach.Kind.BIG ? "BIG MISTAKE" : t.kind() == Coach.Kind.MISSED ? "MISSED CHANCE" : "GOOD";
				Gfx.box(g, x, cy, w, CARD, Theme.PANEL_LIGHT, Theme.PANEL_BORDER);
				Gfx.fill(g, x + 1, cy + 1, 3, CARD - 2, col);
				Gfx.text(g, "TURN " + t.turn(), x + 8, cy + 4, Theme.TEXT_MUTED);
				Gfx.text(g, kind, x + 8 + Gfx.width("TURN " + t.turn()) + 8, cy + 4, col);
				boolean hov = mx >= x + w - 68 && mx < x + w - 6 && my >= cy + 3 && my < cy + 17;
				Gfx.box(g, x + w - 68, cy + 3, 62, 14, hov ? Theme.ROW_HOVER : Theme.PANEL, Theme.PANEL_BORDER);
				Gfx.textCentered(g, "Show turn", x + w - 37, cy + 6, Theme.TEXT);
				Gfx.text(g, Gfx.trim(t.title(), w - 16), x + 8, cy + 18, Theme.WHITE);
				List<String> lines = Dialogs.wrap(t.text(), w - 16);
				for (int k = 0; k < lines.size() && k < 2; k++)
					Gfx.text(g, k == 1 && lines.size() > 2 ? Gfx.trim(lines.get(1) + " " + lines.get(2), w - 16) : lines.get(k), x + 8, cy + 30 + k * 10, Theme.TEXT_DIM);
			}
			g.disableScissor();
		}

		@Override
		public boolean click(double mx, double my, int b) {
			int i = (int) ((my - y + scroll) / (CARD + 4));
			if (i < 0 || i >= report.tips.size()) return true;
			int cy = y + i * (CARD + 4) - (int) scroll;
			if (mx >= x + w - 68 && my >= cy + 3 && my < cy + 17) client.setScreen(new ReplayScreen(CoachScreen.this, file, report.tips.get(i).frame()));
			return true;
		}

		@Override public boolean scroll(double mx, double my, double a) { scroll -= a * 30; return true; }
		@Override public boolean interactive() { return true; }

		@Override
		public String tooltipAt(double mx, double my) {
			int i = (int) ((my - y + scroll) / (CARD + 4));
			if (i < 0 || i >= report.tips.size()) return null;
			Coach.Tip t = report.tips.get(i);
			return t.title() + "\n" + t.text() + "\n\nThe coach only checks damage and simple switches; hazards, the opponent's next choice and luck are not looked at.";
		}
	}

	@Override
	protected String status() { return report == null ? "Each step is checked with the damage calculator" : "Show turn opens the replay at that step"; }
}
