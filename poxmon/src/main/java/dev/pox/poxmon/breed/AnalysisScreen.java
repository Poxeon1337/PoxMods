package dev.pox.poxmon.breed;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.cobble.Cobble;
import dev.pox.poxmon.cobble.Dex;
import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.pc.Draw;
import dev.pox.poxmon.screen.Base;
import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Dialogs;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.ListView;
import dev.pox.poxmon.ui.Panel;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.List;

/**
 * Box analysis (owner 2026-11-29): every breedable line in your party and PC with the values a finished one needs
 * (Delta ranked set through PoxBattle) and how far you are. Lines that already have a finished Pokemon are "done" and
 * listed last (hidden with one click). A line opens in the planner with its goal as target.
 */
public final class AnalysisScreen extends Base {
	private static boolean showDone = true;
	private volatile List<Analysis.Line> lines = new ArrayList<>();
	private volatile boolean busy;
	private List<Mon> mons = new ArrayList<>();
	private Analysis.Line selected;
	private ListView list;
	private int px, py, pw, ph;
	private long lastRun;

	public AnalysisScreen(Screen parent) {
		super(parent, Icon.SEARCH, "Box analysis");
	}

	@Override
	protected void init() {
		mons = Cobble.all();
		run();
		super.init();
	}

	private void run() {
		if (busy) return;
		busy = true;
		lastRun = System.currentTimeMillis();
		List<Mon> copy = new ArrayList<>(mons);
		Thread t = new Thread(() -> {
			try {
				List<Analysis.Line> l = Analysis.run(copy);
				MinecraftClient.getInstance().execute(() -> {
					lines = l;
					if (selected != null) for (Analysis.Line x : l) if (x.base.equals(selected.base)) selected = x;
					if (selected == null && !l.isEmpty()) selected = l.get(0);
					busy = false;
					rebuild();
				});
			} catch (Throwable e) {
				busy = false;
			}
		}, "PoxMon analysis");
		t.setDaemon(true);
		t.start();
	}

	@Override
	public void tick() {
		super.tick();
		// ranked sets come in one by one: look again while some are still loading
		boolean loading = false;
		for (Analysis.Line l : lines) if (l.loading) loading = true;
		boolean waitingIndex = RankedSets.installed() && !RankedSets.start();
		if ((loading || waitingIndex) && System.currentTimeMillis() - lastRun > 1500) run();
	}

	@Override
	protected void build() {
		titleBar();
		int top = TITLE_H + 8, bottom = height - STATUS_H - 8;
		root.add(new Button(showDone ? "Hide done" : "Show done", () -> {
			showDone = !showDone;
			rebuild();
		}).tip("Lines that already have a finished Pokemon")).bounds(width - 8 - 70, 4, 70, 16);
		root.add(new Button("Again", () -> {
			mons = Cobble.all();
			run();
		}).withIcon(Icon.REDO).tip("Read the boxes again")).bounds(width - 8 - 70 - 4 - 60, 4, 60, 16);

		pw = Math.min(230, width / 2 - 12);
		px = width - 8 - pw;
		py = top;
		ph = bottom - top;
		int lw = px - 8 - 8;
		list = root.add(new ListView());
		list.rowH = 22;
		list.emptyText = busy ? "Reading your boxes..." : "No breedable Pokemon in party or PC";
		list.bounds(8, top + 12, lw, bottom - top - 12);
		List<ListView.Row> rows = new ArrayList<>();
		int done = 0;
		for (Analysis.Line l : lines) if (l.state == Analysis.State.DONE) done++;
		boolean doneHeader = false;
		int sel = -1;
		for (Analysis.Line l : lines) {
			if (l.state == Analysis.State.DONE) {
				if (!showDone) continue;
				if (!doneHeader) {
					rows.add(ListView.Row.header("Done (" + done + ")"));
					doneHeader = true;
				}
			}
			String goal = (l.goal.nature.isEmpty() ? "any nature" : l.goal.nature) + " - " + Analysis.ivText(l.goal.perfect)
				+ (l.goal.hiddenAbility ? " - " + l.ability + " (H)" : l.ability.isEmpty() ? "" : " - " + l.ability);
			ListView.Row r = new ListView.Row(l.title).sub(goal).right(status(l)).data(l);
			r.dot(switch (l.state) {
				case DONE -> Theme.GOOD;
				case PAIR -> Theme.ACCENT_LIGHT;
				case LOADING -> Theme.TEXT_MUTED;
				case STEPS -> Theme.CONFLICT;
			});
			if (selected != null && l.base.equals(selected.base)) sel = rows.size();
			rows.add(r);
		}
		list.setRows(rows);
		if (sel >= 0) list.selected = sel;
		list.onSelect = r -> {
			selected = (Analysis.Line) r.data;
			rebuild();
		};
		root.add(new Panel(selected == null ? "Line" : selected.title)).bounds(px, py, pw, ph);
		if (selected != null && !selected.loading) {
			Analysis.Line s = selected;
			root.add(new Button(s.state == Analysis.State.DONE ? "Open in planner" : "Plan this", () -> {
				Config.Target t = Config.get().target;
				t.species = s.goal.species;
				t.nature = s.goal.nature;
				t.hiddenAbility = s.goal.hiddenAbility;
				t.perfect = s.goal.perfect.clone();
				Config.get().save();
				MinecraftClient.getInstance().setScreen(new PlannerScreen(this));
			}).style(Button.Style.ACCENT).tip("Sets this goal as the planner's target")).bounds(px + 6, py + ph - 22, pw - 12, 16);
		}
	}

	private static String status(Analysis.Line l) {
		return switch (l.state) {
			case DONE -> "done";
			case PAIR -> Breeding.chanceText(l.pair.chance);
			case LOADING -> "loading...";
			case STEPS -> "more steps";
		};
	}

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		super.renderOverlay(g, mx, my, delta);
		String src = !RankedSets.installed() ? "PoxBattle not installed: goals are six 31s"
			: RankedSets.available() ? "Goals from Delta ranked (" + RankedSets.source() + ") through PoxBattle"
			: RankedSets.start() ? "Ranked site not reachable: goals are six 31s" : "Reading the ranked list...";
		Draw.header(g, "BREEDABLE LINES IN YOUR BOXES", null, 8, list.y - 12, list.w, 0);
		Analysis.Line s = selected;
		if (s == null) return;
		int x = px + 6, w = pw - 12, y = py + 22;
		if (s.loading) {
			Gfx.text(g, "Reading the ranked set...", x, y, Theme.TEXT_MUTED);
			return;
		}
		Draw.header(g, "GOAL", s.fromRanked ? s.note : null, x, y, w, Theme.TEXT_MUTED);
		y += 11;
		Draw.kv(g, "Nature", s.goal.nature.isEmpty() ? "any" : natureText(s.goal.nature), x, y, w, Theme.TEXT);
		y += 10;
		Draw.kv(g, "IVs", Analysis.ivText(s.goal.perfect), x, y, w, Theme.TEXT);
		y += 10;
		Draw.kv(g, "Ability", s.ability.isEmpty() ? "any" : s.ability + (s.goal.hiddenAbility ? " (H)" : ""), x, y, w,
			s.goal.hiddenAbility ? Theme.CONFLICT : Theme.TEXT);
		y += 10;
		if (!s.spread.isEmpty()) {
			Draw.kv(g, "EVs (train later)", s.spread, x, y, w, Theme.TEXT_DIM);
			y += 10;
		}
		if (!s.fromRanked) {
			Gfx.text(g, Gfx.trim(s.note, w), x, y, Theme.TEXT_MUTED);
			y += 10;
		}
		y += 4;
		Draw.header(g, "YOUR BOXES", s.owned.size() + " of this line", x, y, w, Theme.TEXT_MUTED);
		y += 11;
		switch (s.state) {
			case DONE -> {
				Gfx.text(g, Gfx.trim("Done: " + s.done.name + " " + s.done.genderMark() + " (" + s.done.where() + ")", w), x, y, Theme.GOOD);
				y += 10;
				for (String l : Dialogs.wrap("This line is solved; nothing to breed.", w)) {
					Gfx.text(g, l, x, y, Theme.TEXT_DIM);
					y += 10;
				}
			}
			case PAIR -> {
				Breeding.Pair p = s.pair;
				Gfx.text(g, Gfx.trim("Best pair: " + Breeding.chanceText(p.chance), w), x, y, Theme.ACCENT_LIGHT);
				y += 10;
				Gfx.text(g, Gfx.trim(p.mother.name + p.mother.genderMark() + " (" + p.mother.where() + ")", w), x, y, Theme.TEXT);
				y += 10;
				Mon o = p.mother == p.a ? p.b : p.a;
				Gfx.text(g, Gfx.trim("x " + o.name + o.genderMark() + " (" + o.where() + ")", w), x, y, Theme.TEXT);
				y += 10;
				Gfx.text(g, Gfx.trim("Destiny Knot: " + p.knotOn, w), x, y, Theme.TEXT_DIM);
				y += 10;
				if (!p.everstoneOn.isEmpty()) {
					Gfx.text(g, Gfx.trim("Everstone: " + p.everstoneOn, w), x, y, Theme.TEXT_DIM);
					y += 10;
				}
			}
			default -> {
				for (String l : Dialogs.wrap("No pair in your boxes gives it yet. Breed the closest one up first, or catch "
					+ "better parents (Ditto with many 31s helps every line).", w)) {
					Gfx.text(g, l, x, y, Theme.TEXT_DIM);
					y += 10;
				}
			}
		}
		if (s.state != Analysis.State.DONE && s.closest != null) {
			y += 4;
			Gfx.text(g, Gfx.trim("Closest: " + s.closest.name + s.closest.genderMark() + " (" + s.closest.where() + ")", w), x, y, Theme.TEXT);
			y += 10;
			for (String l : Dialogs.wrap("Missing: " + s.missing, w)) {
				if (y > py + ph - 34) break;
				Gfx.text(g, l, x, y, Theme.CONFLICT);
				y += 10;
			}
		}
		Gfx.text(g, Gfx.trim(src, w), x, py + ph - 34, Theme.TEXT_MUTED);
	}

	private static String natureText(String n) {
		int[] e = Dex.nature(n);
		return e[0] < 0 ? n : n + " +" + Dex.STATS[e[0]] + " -" + Dex.STATS[e[1]];
	}

	@Override
	protected String status() {
		int done = 0, pair = 0;
		for (Analysis.Line l : lines) {
			if (l.state == Analysis.State.DONE) done++;
			if (l.state == Analysis.State.PAIR) pair++;
		}
		return busy && lines.isEmpty() ? "Reading..." : lines.size() + " breedable lines - " + done + " done - " + pair
			+ " can be bred now - no legendary, mythical, ultra beast, paradox, Undiscovered or Ditto";
	}

}
