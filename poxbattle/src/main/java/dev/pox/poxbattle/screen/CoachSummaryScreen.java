package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.battle.CoachSummary;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;

/** The coach's findings over the last battles: what comes back most. */
public class CoachSummaryScreen extends PbScreen {
	private CoachSummary sum;
	private int lastDone = -1;

	public CoachSummaryScreen(Screen parent) { super("PoxBattle coach summary", parent); }

	@Override
	protected void build() {
		if (sum == null) sum = CoachSummary.start();
		root.add(new TitleBar(Icon.SEARCH, "PoxBattle", "Coach summary · your last " + sum.total + " saved battles")).bounds(0, 0, width, TITLE_H);
		int top = top(), bottom = bottom();
		int lw = (width - 3 * M) * 3 / 5;
		Panel p = panel("What comes back", M, top, lw, bottom - top);
		p.rightText = sum.running ? "reading battle " + Math.min(sum.total, sum.done + 1) + " of " + sum.total : sum.won + " won · " + sum.lost + " lost";
		if (sum.total == 0) { root.add(new Panel.Text("No saved battles yet (Settings: Save replays)", Theme.TEXT_MUTED)).bounds(M + 8, top + 24, lw - 16, 10); return; }
		root.add(new Kinds()).bounds(M + 8, top + 24, lw - 16, bottom - top - 28);
		int x = M + lw + M, w = width - x - M;
		panel("Your Pokemon", x, top, w, bottom - top);
		StringBuilder sb = new StringBuilder();
		synchronized (sum) {
			sb.append("Stayed on the bench the whole battle:\n");
			if (sum.neverUsed.isEmpty()) sb.append("nobody\n");
			else top(sum.neverUsed).forEach(e -> sb.append(e.getKey()).append(" · in ").append(e.getValue()).append(e.getValue() == 1 ? " battle\n" : " battles\n"));
			sb.append("\nWould have been the better switch:\n");
			if (sum.betterSwitch.isEmpty()) sb.append("nothing found\n");
			else top(sum.betterSwitch).forEach(e -> sb.append(e.getKey()).append(" · ").append(e.getValue()).append(e.getValue() == 1 ? " time\n" : " times\n"));
		}
		root.add(new Dialogs.Label(sb.toString(), w - 16)).bounds(x + 8, top + 24, w - 16, bottom - top - 28);
	}

	private static List<Map.Entry<String, Integer>> top(Map<String, Integer> m) {
		List<Map.Entry<String, Integer>> l = new ArrayList<>(m.entrySet());
		l.sort((a, b) -> b.getValue() - a.getValue());
		return l.subList(0, Math.min(6, l.size()));
	}

	@Override
	public void tick() {
		super.tick();
		if (sum != null && sum.done != lastDone && !hasPopup()) { lastDone = sum.done; rebuild(); }
	}

	@Override
	protected String status() { return "From the coach review of each battle (damage formula, your moves and switches) · a single battle: Replay > Coach review"; }

	final class Kinds extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int max = 1;
			for (int c : sum.count) max = Math.max(max, c);
			int rh = Math.max(20, Math.min(30, h / CoachSummary.KINDS.length));
			for (int k = 0; k < CoachSummary.KINDS.length; k++) {
				int ry = y + k * rh;
				boolean good = k >= 4;
				if (k == 4) Gfx.fill(g, x, ry - 2, w, 1, Theme.PANEL_BORDER);
				Gfx.text(g, CoachSummary.KINDS[k], x, ry, sum.count[k] == 0 ? Theme.TEXT_MUTED : Theme.TEXT);
				Gfx.textRight(g, sum.count[k] + "x · in " + sum.battles[k] + " of " + Math.max(1, sum.done) + " battles", x + w, ry, Theme.TEXT_DIM);
				Gfx.fill(g, x, ry + 11, w, 4, Theme.INPUT_BG);
				Gfx.fill(g, x, ry + 11, w * sum.count[k] / max, 4, good ? Theme.GOOD : k == 0 ? Theme.DANGER : Theme.CONFLICT);
			}
		}
		@Override public boolean over(double mx, double my) { return false; }
	}
}
