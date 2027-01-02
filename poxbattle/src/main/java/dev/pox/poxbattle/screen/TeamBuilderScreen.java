package dev.pox.poxbattle.screen;

import com.google.gson.JsonParser;
import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.engine.Engine;
import dev.pox.poxbattle.render.ItemIcons;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;

/**
 * Free team building: every species and form the data knows (Delta forms included), level, nature, ability, item,
 * Tera type, 4 moves, EVs and IVs. Teams are saved as Showdown team text (Import / Export via the clipboard).
 */
public class TeamBuilderScreen extends PbScreen {
	private static final List<String> TYPES = List.of("Normal", "Fire", "Water", "Electric", "Grass", "Ice", "Fighting", "Poison",
		"Ground", "Flying", "Psychic", "Bug", "Rock", "Ghost", "Dragon", "Dark", "Steel", "Fairy", "Stellar");
	private String name;
	private List<TeamSet> team;
	private int sel;
	private boolean dirty;
	private final Map<String, Set<String>> learnsets = new HashMap<>();

	public TeamBuilderScreen(Screen parent, String teamName) {
		super("PoxBattle team builder", parent);
		List<String> names = Teams.names();
		name = teamName != null && names.contains(teamName) ? teamName : names.isEmpty() ? Teams.freeName("My team") : names.get(0);
		team = loadTeam(name);
		if (team.isEmpty()) team.add(new TeamSet());
		lastSnap = snap();
	}

	// --- undo / redo (every change of the team; a snapshot is taken whenever the screen is rebuilt) -------------

	private record Snap(List<String> sets, int sel) {}
	private final Deque<Snap> undoStack = new ArrayDeque<>(), redoStack = new ArrayDeque<>();
	private Snap lastSnap;

	private Snap snap() {
		List<String> l = new ArrayList<>();
		for (TeamSet t : team) l.add(t.species.isEmpty() ? "" : t.format());
		return new Snap(l, sel);
	}

	private void apply(Snap sn) {
		List<TeamSet> t = new ArrayList<>();
		for (String x : sn.sets()) t.add(x.isEmpty() ? new TeamSet() : TeamSet.parse(x).stream().findFirst().orElse(new TeamSet()));
		team = t.isEmpty() ? new ArrayList<>(List.of(new TeamSet())) : t;
		sel = Math.min(sn.sel(), team.size() - 1);
		megaView.clear();
		lastSnap = sn;
		dirty = true;
	}

	private void recordUndo() {
		if (lastSnap == null || team == null) return;
		Snap now = snap();
		if (now.sets().equals(lastSnap.sets())) { lastSnap = now; return; }
		undoStack.push(lastSnap);
		while (undoStack.size() > 100) undoStack.removeLast();
		redoStack.clear();
		lastSnap = now;
	}

	private void resetUndo() { undoStack.clear(); redoStack.clear(); lastSnap = snap(); }

	private void undo() {
		recordUndo();
		if (undoStack.isEmpty()) return;
		redoStack.push(lastSnap);
		apply(undoStack.pop());
		rebuild();
	}

	private void redo() {
		recordUndo();
		if (redoStack.isEmpty()) return;
		undoStack.push(lastSnap);
		apply(redoStack.pop());
		rebuild();
	}

	// --- EV presets and speed benchmarks --------------------------------------------------------------------------

	private static final Object[][] PRESETS = {
		{"Physical sweeper", "252 Atk / 252 Spe / 4 HP", new int[]{4, 252, 0, 0, 0, 252}},
		{"Special sweeper", "252 SpA / 252 Spe / 4 HP", new int[]{4, 0, 0, 252, 0, 252}},
		{"Mixed attacker", "128 Atk / 128 SpA / 252 Spe", new int[]{0, 128, 0, 128, 0, 252}},
		{"Bulky physical", "252 HP / 252 Atk / 4 SpD", new int[]{252, 252, 0, 0, 4, 0}},
		{"Bulky special", "252 HP / 252 SpA / 4 SpD", new int[]{252, 0, 0, 252, 4, 0}},
		{"Physical wall", "252 HP / 252 Def / 4 SpD", new int[]{252, 0, 252, 0, 4, 0}},
		{"Special wall", "252 HP / 4 Def / 252 SpD", new int[]{252, 0, 4, 0, 252, 0}},
		{"Trick Room", "252 HP / 252 Atk or SpA, 0 Speed IVs", null},
		{"Clear", "0 EVs everywhere", new int[6]}};

	private void presetMenu(TeamSet s, Data.Species sp, int x, int y) {
		Menu m = new Menu(x, y + 12);
		for (Object[] p : PRESETS) m.item((String) p[0], (String) p[1], () -> {
			int[] evs = (int[]) p[2];
			if (evs == null) {
				boolean special = sp != null && sp.stats().getOrDefault("spa", 0) > sp.stats().getOrDefault("atk", 0);
				evs = new int[]{252, special ? 0 : 252, 0, special ? 252 : 0, 4, 0};
				s.ivs[5] = 0;
			}
			System.arraycopy(evs, 0, s.evs, 0, 6);
			changed();
		});
		openPopup(m);
	}

	/** Speed against the most used ranked Pokemon (with their most common set). */
	private String speedTip(TeamSet s, Data.Species sp, int lv) {
		if (sp == null) return "Speed benchmarks";
		List<Analysis.Bench> b = Analysis.speedBenchmarks(40, rules(), Data.get());
		if (b.isEmpty()) return "Speed benchmarks need the Delta ranked usage";
		int me = s.stats(sp, lv)[5];
		long faster = b.stream().filter(x -> me > x.speed()).count();
		Analysis.Bench next = null;
		for (Analysis.Bench x : b) if (x.speed() >= me) next = x;
		return "Speed " + me + ": faster than " + faster + " of the " + b.size() + " most used ranked Pokemon"
			+ (next == null ? "" : "\nNext to outspeed: " + next.species() + " (" + next.speed() + (next.scarf() ? ", Scarf" : "") + ")")
			+ "\nClick: pick a Pokemon to outspeed (sets the fewest Speed EVs)";
	}

	private void speedMenu(TeamSet s, Data.Species sp, int lv, int x, int y) {
		if (sp == null) return;
		List<Analysis.Bench> b = Analysis.speedBenchmarks(40, rules(), Data.get());
		boolean scarf = Data.toId(s.item).equals("choicescarf");
		int me = s.stats(sp, lv)[5] * (scarf ? 3 : 2) / 2;
		List<ListView.Row> rows = new ArrayList<>();
		rows.add(new ListView.Row("Max speed").sub("252 Speed EVs").data(252));
		rows.add(new ListView.Row("Min speed (Trick Room)").sub("0 Speed EVs, 0 Speed IVs").data(-2));
		rows.add(ListView.Row.header("Outspeed (most used ranked sets)"));
		for (Analysis.Bench xb : b) {
			int need = Analysis.evsToOutspeed(s, sp, lv, xb.speed(), scarf);
			ListView.Row r = new ListView.Row(xb.species() + " · " + xb.speed() + (xb.scarf() ? " Scarf" : ""))
				.sub(need < 0 ? "not reachable with this nature" : need + " Speed EVs" + (scarf ? " (with your Scarf)" : ""))
				.right(me > xb.speed() ? "already faster" : need < 0 ? "out of reach" : "needs " + need + " EVs").data(need);
			r.color(me > xb.speed() ? Theme.GOOD : need < 0 ? Theme.TEXT_MUTED : Theme.TEXT);
			rows.add(r);
		}
		if (b.isEmpty()) rows.add(new ListView.Row("No ranked usage loaded").data(-1));
		openPopup(new SearchPopup(this, "Speed · now " + me + (scarf ? " with Scarf" : ""), rows, r -> {
			int v = (Integer) r.data;
			if (v == -2) { s.evs[5] = 0; s.ivs[5] = 0; }
			else if (v >= 0) { s.evs[5] = v; if (v > 0) s.ivs[5] = 31; }
			else return;
			changed();
		}));
	}

	private TeamSet cur() { return team.get(Math.min(sel, team.size() - 1)); }
	private Rules rules() { return Rules.byName(Config.get().rules); }
	private void changed() { dirty = true; rebuild(); }

	private static String cut(String s) { return s.isEmpty() ? "none yet" : s.length() > 22 ? s.substring(0, 20) + "..." : s; }

	/** Test bench: opens the More menu (0) or the earlier versions (1). */
	public void benchMore(int which) { if (which == 0) moreMenu(); else history(Teams.history(name)); }

	/** Notes and the team's earlier versions. */
	private void moreMenu() {
		Menu m = new Menu(width - M - 190, TITLE_H);
		TeamSet s = cur();
		m.item("Team note", cut(Notes.team(name)), () -> openPopup(Dialogs.prompt(this, "Note for the team " + name, "Shown here and in battle tooltips", Notes.team(name), "Save",
			t -> { Notes.setTeam(name, t); rebuild(); })));
		if (!s.species.isEmpty()) m.item("Note for " + s.species, cut(Notes.mon(name, s.species)), () -> openPopup(Dialogs.prompt(this, "Note for " + s.species, "Shown in its battle tooltip", Notes.mon(name, s.species), "Save",
			t -> { Notes.setMon(name, s.species, t); rebuild(); })));
		List<Teams.Version> hist = Teams.history(name);
		m.item("Earlier versions", hist.size() + " kept", () -> history(hist), () -> !hist.isEmpty());
		m.item("Compare with another team", "", () -> client.setScreen(new CompareScreen(this, name)));
		openPopup(m);
	}

	/** Earlier saved versions: what is different from the team as it is now; a click brings one back (undo works). */
	private void history(List<Teams.Version> hist) {
		java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("MM-dd HH:mm");
		List<ListView.Row> rows = new ArrayList<>();
		for (Teams.Version v : hist) {
			List<TeamSet> old = Teams.loadVersion(v);
			List<String> names = new ArrayList<>();
			for (TeamSet t : old) if (!t.species.isEmpty()) names.add(t.species);
			rows.add(new ListView.Row(fmt.format(new java.util.Date(v.time())) + " · " + Teams.diff(team, old) + " · " + String.join(", ", names)).data(old));
		}
		SearchPopup sp = new SearchPopup(this, "Earlier versions · +/- is what they had compared with now", rows, r -> {
			@SuppressWarnings("unchecked") List<TeamSet> old = (List<TeamSet>) r.data;
			team.clear();
			for (TeamSet t : old) team.add(t.copy());
			if (team.isEmpty()) team.add(new TeamSet());
			sel = 0;
			changed();
		});
		openPopup(sp);
	}

	@Override
	protected void build() {
		Data d = Data.get();
		root.add(new TitleBar(Icon.EDIT, "PoxBattle", "Team builder · " + name + (dirty ? "  ●" : ""))).bounds(0, 0, width, TITLE_H);
		int bx = width - M;
		for (Object[] b : new Object[][]{
			{"Save", Icon.SAVE, (Runnable) this::save, "Save the team  [Ctrl+S]"},
			{"Export", Icon.UPLOAD, (Runnable) this::export, "Copy the team as Showdown text"},
			{"Import", Icon.DOWNLOAD, (Runnable) this::importClip, "Paste a Showdown team from the clipboard"},
			{"Analysis", Icon.SEARCH, (Runnable) () -> client.setScreen(new AnalysisScreen(this, name, team)), "Type matchups, roles, speed order and the threats of the most used ranked Pokemon"},
			{"Random", Icon.SWAP, (Runnable) this::randomTeam, "Build a random team (from Delta ranked usage when available)"}}) {
			String label = (String) b[0];
			int w = Gfx.width(label) + 26;
			bx -= w;
			Button btn = root.add(new Button(label, (Runnable) b[2]).withIcon((Icon) b[1]).tip((String) b[3]));
			if (label.equals("Save")) btn.style(Button.Style.ACCENT);
			btn.bounds(bx, 3, w, 18);
			bx -= 4;
		}
		bx -= 18;
		Button more = root.add(new Button(Icon.LIST, this::moreMenu));
		more.tip("Notes for the team and its Pokemon, earlier versions of the team");
		more.bounds(bx, 3, 18, 18);
		bx -= 4;
		bx -= DexMenu.width();
		DexMenu.addAt(this, root, bx, width);
		bx -= 4 + 18;
		Button redo = root.add(new Button(Icon.REDO, this::redo));
		redo.tip("Redo  [Ctrl+Y]");
		redo.enabledWhen(() -> !redoStack.isEmpty());
		redo.bounds(bx, 3, 18, 18);
		bx -= 20;
		Button undo = root.add(new Button(Icon.UNDO, this::undo));
		undo.tip("Undo  [Ctrl+Z]");
		undo.enabledWhen(() -> !undoStack.isEmpty());
		undo.bounds(bx, 3, 18, 18);

		int top = top(), bottom = bottom();
		// GUI scale 3: the two side columns on the right (suggested sets, teams) share one place as tabs, so the
		// editor in the middle gets the room; every other scale keeps the four columns
		boolean compact = compact();
		int leftW = Math.min(150, width / 4), rightW = compact ? Math.min(170, width / 4) : Math.min(160, width / 5), teamsW = compact ? 0 : Math.min(140, width / 7);
		int cx = M + leftW + M, cw = width - leftW - rightW - teamsW - (compact ? 4 : 5) * M;

		// --- team list (heads, item icons)
		panel("Team", M, top, leftW, bottom - top).rightText = team.size() + "/6";
		int slotH = 22;
		for (int i = 0; i < team.size(); i++) {
			int idx = i;
			TeamSet s = team.get(i);
			String tier = tierOf(s);
			MonButton b = root.add(new MonButton(s.species, Models.look(s), tier, s.item, false, () -> { sel = idx; rebuild(); }));
			if (!tier.isEmpty()) b.tip(s.species + "\nTier " + tier + " (" + d.tiers.source + ")");
			b.head = shownSpecies(s);
			Data.Species tsp = d.speciesById.get(Data.toId(s.species));
			if (tsp != null) b.types = tsp.types();
			b.activeWhen(() -> sel == idx);
			b.bounds(M + 6, top + 22 + i * (slotH + 2), leftW - 12, slotH);
		}
		int listEnd = top + 22 + 6 * (slotH + 2);
		if (team.size() < 6) root.add(new Button("Add Pokemon", () -> { team.add(new TeamSet()); sel = team.size() - 1; changed(); }).withIcon(Icon.PLUS))
			.bounds(M + 6, top + 22 + team.size() * (slotH + 2), leftW - 12, 18);
		root.add(new Button("Remove", () -> {
			if (team.size() > 1) { team.remove(sel); sel = Math.max(0, sel - 1); changed(); }
		}).withIcon(Icon.TRASH)).bounds(M + 6, listEnd + 4, leftW - 12, 16);
		List<String> errs = rules().check(team, d);
		int ey = listEnd + 26;
		root.add(new Panel.Text("RULES CHECK · " + rules().name.toUpperCase(Locale.ROOT), Theme.TEXT_MUTED)).bounds(M + 8, ey, leftW - 16, 12);
		Dialogs.Label lab = root.add(new Dialogs.Label(errs.isEmpty() ? "Team is legal" : String.join("\n", errs.subList(0, Math.min(4, errs.size()))), leftW - 16));
		lab.color = errs.isEmpty() ? Theme.GOOD : Theme.CONFLICT;
		lab.bounds(M + 8, ey + 12, leftW - 16, Math.max(10, bottom - ey - 16));

		// --- editor: picture top left (look buttons inside, skin at its bottom), fields and moves to its right
		panel(null, cx, top, cw, bottom - top);
		TeamSet s = cur();
		Data.Species sp = d.speciesById.get(Data.toId(s.species));
		int x0 = cx + 8, y = top + 8;
		int topH = 30 + 32 + 12 + 52 + (compact ? 30 : 0);   // compact: the six fields in three rows of two
		int pw = Config.get().models ? Math.max(96, Math.min(150, cw / 4)) : 0;
		if (pw > 0) lookPicture(s, x0, y, pw, topH);
		int fx0 = x0 + (pw > 0 ? pw + 8 : 0), fW = cx + cw - 8 - fx0;
		int nc = compact ? 2 : 3;
		int col = (fW - 4 * (nc - 1)) / nc;
		// places of the six fields {column, row}: Pokemon, Level, Nature, Ability, Item, Tera
		int[][] at = compact ? new int[][]{{0, 0}, {0, 2}, {1, 0}, {0, 1}, {1, 1}, {1, 2}} : new int[][]{{0, 0}, {1, 0}, {2, 0}, {0, 1}, {1, 1}, {2, 1}};
		int[] rowY = {0, 30, 62};
		final int fy0 = y;
		java.util.function.IntUnaryOperator fx = i -> fx0 + at[i][0] * (col + 4), fy = i -> fy0 + rowY[at[i][1]];
		Data.Species look = d.speciesById.get(Data.toId(shownSpecies(s)));
		StringBuilder ptip = new StringBuilder(sp == null ? "" : String.join(" / ", sp.types()));
		if (look != null && look != sp) ptip.append("\nWith ").append(s.item).append(": ").append(look.name()).append(" (").append(String.join(" / ", look.types())).append(")");
		List<String[]> forms = sp == null ? List.of() : d.itemForms(s.species);
		if (!forms.isEmpty()) { ptip.append("\nForms by item:"); for (String[] f : forms) ptip.append("\n  ").append(f[0]).append(" -> ").append(f[1]); }
		field("Pokemon", s.species.isEmpty() ? "Choose..." : s.species, fx0, y, col, this::pickSpecies, sp == null ? null : ptip.toString());
		if (sp != null && TypeChips.width((look != null ? look : sp).types(), true) <= col - Gfx.width("Pokemon") - 6) root.add(new Chips((look != null ? look : sp).types())).bounds(fx0 + Gfx.width("Pokemon") + 6, y - 1, col - Gfx.width("Pokemon") - 6, 10);
		String tier = sp == null ? "" : tierOf(s);
		int chipsW = sp == null ? 0 : TypeChips.width((look != null ? look : sp).types(), true);
		if (chipsW > col - Gfx.width("Pokemon") - 6) chipsW = 0;   // the chips are not shown then
		if (!tier.isEmpty() && Gfx.width("Pokemon") + 6 + (chipsW > 0 ? chipsW + 6 : 0) + Gfx.width("Tier " + tier) + 2 <= col) {
			// the tier of the Pokemon, at the right end of the line above its name (the types go first: in a narrow column only the team list has the tier)
			String tt = "Tier " + tier;
			root.add(new Panel.Text(tt, tier.equals("Banned") ? Theme.DANGER : tier.equals("S") ? Theme.ACCENT_LIGHT : Theme.TEXT_DIM)).bounds(fx0 + col - Gfx.width(tt) - 2, y, Gfx.width(tt), 10);
		}
		levelField(s, fx.applyAsInt(1), fy.applyAsInt(1), col);
		String natureLabel = s.nature + "  " + Natures.effect(s.nature);
		if (Gfx.width(natureLabel) + 24 > col) natureLabel = s.nature;
		field("Nature", natureLabel, fx.applyAsInt(2), fy.applyAsInt(2), col, this::pickNature, natureHint(s.nature));
		y += 30;
		field("Ability", s.ability.isEmpty() ? "-" : s.ability, fx.applyAsInt(3), fy.applyAsInt(3), col, () -> pickAbility(sp), describe(d.abilityById.get(Data.toId(s.ability))));
		Button itemB = field("Item", s.item.isEmpty() ? "None" : (ItemIcons.has(s.item) ? "    " : "") + s.item, fx.applyAsInt(4), fy.applyAsInt(4), col, this::pickItem, describe(d.itemById.get(Data.toId(s.item))));
		if (ItemIcons.has(s.item)) {
			itemB.icon = null;
			// the icon sits right before the centred name
			int lw = Gfx.width(itemB.label), lx = itemB.x + Math.max(4, (itemB.w - lw) / 2);
			root.add(new ItemBadge(s.item)).bounds(lx, itemB.y + 2, 12, 12);
		}
		Button tera = field("Tera type", rules().tera ? (s.teraType.isEmpty() ? "-" : s.teraType) : "off in " + rules().name, fx.applyAsInt(5), fy.applyAsInt(5), col,
			() -> menu(TYPES, s.teraType, v -> { s.teraType = v; changed(); }), null);
		tera.enabledWhen(() -> rules().tera);
		y += 32 + (compact ? 30 : 0);

		root.add(new Panel.Text("MOVES", Theme.TEXT_MUTED)).bounds(fx0, y, 60, 10);
		Data.Species wsp = look != null ? look : sp;
		if (wsp != null && wsp.weightkg() > 0) {
			String wt = "Weight " + wsp.weightText();
			Panel.Text wl = root.add(new Panel.Text(wt, Theme.TEXT_DIM));
			wl.tip(wsp.name() + ": " + wsp.weightText() + "\nLow Kick / Grass Knot against it: " + wsp.lowKickPower() + " power\nHeavy Slam / Heat Crash depend on the weight too");
			wl.bounds(cx + cw - 8 - Gfx.width(wt), y, Gfx.width(wt), 10);
		}
		y += 12;
		int mw = (fW - 4) / 2;
		for (int i = 0; i < 4; i++) {
			int idx = i;
			String mv = i < s.moves.size() ? s.moves.get(i) : "";
			Data.Move m = d.moveById.get(Data.toId(mv));
			String label = mv.isEmpty() ? "-" : mv;
			Button b = root.add(new TeamBuilderMove(label, m == null ? "" : m.type() + " · " + (m.cat().equals("Status") ? "Status" : (compact ? "" : m.cat().substring(0, 4) + " ") + m.bp()),
				m != null && d.approximated.contains(m.id()), () -> pickMove(idx)));
			b.tip(m == null ? "Choose a move" : m.name() + "\n" + m.desc());
			b.bounds(fx0 + (i % 2) * (mw + 4), y + (i / 2) * 26, mw, 24);
		}
		y += 56;

		// the set's own level (chosen by the player); without one, the level of the rules
		int lv = setLevel(s);
		int[] st = s.stats(sp, lv);
		int statLv = lv;
		int presetW = Gfx.width("EV presets") + 22, speedW = Gfx.width("Speed") + 22;
		Panel.Text evHead = root.add(new Panel.Text("STATS · EVs " + s.evTotal() + " / 510 · Lv " + statLv
			+ " · arrows: nature " + s.nature + " (" + Natures.effect(s.nature) + ")", s.evTotal() > 510 ? Theme.CONFLICT : Theme.TEXT_MUTED));
		evHead.bounds(x0, y, cw - 16 - presetW - speedW - 8, 10);
		int hbx = cx + cw - 8 - speedW;
		Button speedB = root.add(new Button("Speed", () -> speedMenu(s, sp, statLv, cx + cw - 8 - 220, top + 8)).withIcon(Icon.ARROW_DOWN));
		speedB.enabledWhen(() -> sp != null);
		speedB.tip(speedTip(s, sp, statLv));
		speedB.bounds(hbx, y - 3, speedW, 14);
		final int py = y;
		Button presetB = root.add(new Button("EV presets", () -> presetMenu(s, sp, hbx - 4 - presetW, py)).withIcon(Icon.ARROW_DOWN));
		presetB.tip("Common EV spreads");
		presetB.bounds(hbx - 4 - presetW, y - 3, presetW, 14);
		y += 12;
		int[] pm = Natures.of(s.nature);
		boolean speedLine = Config.get().speedLine && sp != null;
		int rowH = Math.max(14, Math.min(18, (bottom - y - 8 - (speedLine ? 11 : 0)) / 6));
		int arrowsW = 11, barX = x0 + 60 + arrowsW + 4, barW = cw - 16 - (barX - x0) - 40;
		for (int i = 0; i < 6; i++) {
			int k = i;
			int base = sp == null ? 0 : sp.stats().getOrDefault(TeamSet.STATS[i], 0);
			root.add(new Panel.Text(TeamSet.STAT_NAMES[i] + " " + base, pm[0] == i ? NatureArrows.GREEN : pm[1] == i ? NatureArrows.RED : Theme.TEXT_DIM))
				.bounds(x0, y + i * rowH, 58, rowH - 2);
			if (i > 0) root.add(new NatureArrows(i, () -> Natures.of(s.nature)[0], () -> Natures.of(s.nature)[1],
				st0 -> setNatureStat(s, sp, st0, true), st0 -> setNatureStat(s, sp, st0, false))).bounds(x0 + 60, y + i * rowH, arrowsW, rowH - 2);
			Slider ev = root.add(new Slider("EV", 0, 252, 4, () -> s.evs[k], v -> { s.evs[k] = (int) Math.round(v); dirty = true; }));
			ev.onRelease = this::rebuild;
			ev.bounds(barX, y + i * rowH, barW * 2 / 3, rowH - 2);
			Slider iv = root.add(new Slider("IV", 0, 31, 1, () -> s.ivs[k], v -> { s.ivs[k] = (int) Math.round(v); dirty = true; }));
			iv.onRelease = this::rebuild;
			iv.bounds(barX + barW * 2 / 3 + 4, y + i * rowH, barW / 3 - 4, rowH - 2);
			root.add(new Panel.Text(String.valueOf(st[i]), pm[0] == i ? NatureArrows.GREEN : pm[1] == i ? NatureArrows.RED : Theme.TEXT)).bounds(x0 + cw - 16 - 34, y + i * rowH, 34, rowH - 2);
		}
		if (speedLine) {
			List<Analysis.Bench> bench = Analysis.speedBenchmarks(40, rules(), Data.get());
			int ly = y + 6 * rowH + 1, lw0 = cw - 16;
			root.add(new Comp() {
				@Override
				public void render(net.minecraft.client.gui.DrawContext g, int mx, int my, float delta) {
					if (bench.isEmpty()) { Gfx.text(g, "Speed line: needs the Delta ranked usage", x, y, Theme.TEXT_MUTED); return; }
					int me = s.stats(sp, statLv)[5];   // live while the slider moves
					long faster = bench.stream().filter(b -> me > b.speed()).count();
					Analysis.Bench next = null;
					for (Analysis.Bench b : bench) if (b.speed() >= me && (next == null || b.speed() < next.speed())) next = b;
					String t = "Faster than " + faster + " / " + bench.size()
						+ (next == null ? " · nobody left" : " · next: " + next.species() + " " + next.speed() + (next.scarf() ? " (Scarf)" : ""));
					Gfx.text(g, Gfx.trim(t, w), x, y, Theme.TEXT_DIM);
				}
				@Override public boolean over(double mx, double my) { return false; }
			}).bounds(x0, ly, lw0, 10);
		}

		// --- suggested sets
		int tx = width - M - teamsW;
		if (!compact) teamsColumn(tx, top, teamsW, bottom - top);
		int rx = compact ? width - M - rightW : tx - M - rightW;
		int rtop = top;
		if (compact) {
			String[] tabs = {"Sets", "Teams"};
			int tw2 = (rightW - 2) / 2;
			for (int i = 0; i < 2; i++) {
				int k = i;
				Button tb = root.add(new Button(tabs[i], () -> { rightTab = k; rebuild(); }));
				tb.activeWhen(() -> rightTab == k);
				tb.tip(i == 0 ? "Suggested sets for the selected Pokemon" : "Your saved teams");
				tb.bounds(rx + i * (tw2 + 2), top, tw2, 16);
			}
			rtop = top + 20;
			if (rightTab == 1) { teamsColumn(rx, rtop, rightW, bottom - rtop); return; }
		}
		Panel sp2 = panel("Suggested sets", rx, rtop, rightW, bottom - rtop);
		sp2.rightText = rightW >= 170 ? Config.get().rankedElo + "+" : null;
		int sy = rtop + 22;
		if (sp == null) {
			root.add(new Dialogs.Label("Choose a Pokemon to see what Delta ranked players use.", rightW - 16)).bounds(rx + 8, sy, rightW - 16, 30);
		} else {
			// group 1: what Delta ranked players use; group 2: Smogon's sets; teammates last
			Ranked.Usage u = d.ranked.of(sp.name());
			root.add(new GroupHead(rightW >= 170 ? "Delta ranked" : "Delta", Theme.ACCENT_LIGHT,
				u == null ? "" : String.format(Locale.ROOT, rightW >= 170 ? "%.1f%% of teams" : "%.1f%%", u.usage))).bounds(rx + 8, sy, rightW - 16, 12);
			sy += 15;
			if (u == null) {
				String why = !d.ranked.available ? "Delta ranked usage is not available (offline without a saved copy, or no connection)."
					: d.ranked.usageOf(sp.name()) > 0 || d.ranked.index.isEmpty() ? "Loading ranked usage..." : "Not used in Delta ranked this season.";
				root.add(new Dialogs.Label(why, rightW - 16)).bounds(rx + 8, sy, rightW - 16, 22);
				sy += 26;
			} else {
				List<String> lost = TeamGen.lostMoves(sp.name(), d);
				if (!lost.isEmpty()) {
					Dialogs.Label gone = root.add(new Dialogs.Label("Can no longer learn: " + String.join(", ", lost) + " - left out of the sets", rightW - 16));
					gone.color = Theme.CONFLICT;
					gone.bounds(rx + 8, sy, rightW - 16, 20);
					sy += 24;
				}
				for (int v = 0; v < 3; v++) {
					TeamSet set = TeamGen.set(sp.name(), v, rules(), d);
					if (set == null || (v > 0 && set.format().equals(TeamGen.set(sp.name(), v - 1, rules(), d).format()))) continue;
					String title = set.item.isEmpty() ? "Set " + (v + 1) : set.item;
					String sub = set.nature + " " + spread(set.evs);
					Button b = root.add(new SetButton(title, sub, String.join(", ", set.moves), () -> useSet(set)));
					b.tip(set.format().trim() + "\n\nClick: use this set (Delta ranked)");
					b.bounds(rx + 6, sy, rightW - 12, 34);
					sy += 38;
				}
			}
			// PoxBattle's own build for Delta's own Pokemon that nobody plays in ranked
			TeamSet own = u == null ? OwnSets.usable(sp, rules(), d) : null;
			if (own != null && sy + 50 <= bottom - 4) {
				root.add(new GroupHead(rightW >= 170 ? "PoxBattle build" : "Build", Theme.TEXT_DIM, "")).bounds(rx + 8, sy, rightW - 16, 12);
				sy += 15;
				Button b = root.add(new SetButton(own.item.isEmpty() ? "Build" : own.item, own.nature + " " + spread(own.evs), String.join(", ", own.moves), () -> useSet(own)));
				b.tip(own.format().trim() + "\n\nClick: use this set\nBuilt by PoxBattle from its stats, abilities and moves -\nno ranked player data behind it");
				b.bounds(rx + 6, sy, rightW - 12, 34);
				sy += 38;
			}
			// Smogon's sets for the normal Pokemon (an idea where Delta ranked has none)
			List<Smogon.Entry> sm = d.smogon.of(shownSpecies(cur()));
			if (!sm.isEmpty() || (!d.smogon.loaded && !TeamGen.isSpecialForm(sp))) {
				sy += 4;
				root.add(new GroupHead("Smogon", Theme.TEXT_DIM, sm.isEmpty() ? "" : sm.size() + " sets")).bounds(rx + 8, sy, rightW - 16, 12);
				sy += 15;
			}
			if (!sm.isEmpty()) {
				for (Smogon.Entry e : sm) {
					if (sy + 34 > bottom - 4) break;
					List<String> broken = rules().brokenBy(e.set(), d);
					String title = e.format() + " · " + e.name();
					String sub = (e.set().item.isEmpty() ? "" : e.set().item + " · ") + e.set().nature + " " + spread(e.set().evs);
					Button b = root.add(new SetButton(title, sub, String.join(", ", e.set().moves), () -> useSet(e.set())));
					b.tip(title + "\n" + e.set().format().trim() + (e.options().isEmpty() ? "" : "\n\nOptions:\n" + e.options())
						+ (broken.isEmpty() ? "" : "\n\nNot allowed in " + rules().name + ": " + String.join(", ", broken))
						+ "\n\nClick: use this set (Smogon, data.pkmn.cc)");
					if (!broken.isEmpty()) b.enabledWhen(() -> true);
					b.bounds(rx + 6, sy, rightW - 12, 34);
					sy += 38;
				}
			}
			if (u != null && !u.teammates.isEmpty() && sy + 34 <= bottom - 4) {
				sy += 4;
				root.add(new Panel.Text("COMMON TEAMMATES", Theme.TEXT_MUTED)).bounds(rx + 8, sy, rightW - 16, 10);
				List<String> mates = u.teammates.stream().limit(5).map(x -> d.pretty(x.name())).toList();
				String mateText = String.join(", ", mates);
				int mateLines = Math.max(1, Math.min((bottom - 4 - sy - 12) / 10, (Gfx.width(mateText) + rightW - 17) / (rightW - 16) + 1));
				root.add(new Dialogs.Label(mateText, rightW - 16)).bounds(rx + 8, sy + 12, rightW - 16, mateLines * 10);
			}
			if (sm.isEmpty() && !d.smogon.loaded && !TeamGen.isSpecialForm(sp))
				root.add(new Panel.Text("Loading Smogon sets...", Theme.TEXT_MUTED)).bounds(rx + 8, sy, rightW - 16, 10);
		}
	}

	/**
	 * Nature from the arrows: plus / minus on a stat. Choosing the stat that is on the other side swaps plus and
	 * minus; choosing the active arrow again makes the nature neutral. A missing side is filled with the attack stat
	 * the Pokemon uses least (minus) or most (plus).
	 */
	private void setNatureStat(TeamSet s, Data.Species sp, int stat, boolean isPlus) {
		int[] pm = Natures.of(s.nature);
		int plus = pm[0], minus = pm[1];
		int atk = sp == null ? 0 : sp.stats().getOrDefault("atk", 0), spa = sp == null ? 0 : sp.stats().getOrDefault("spa", 0);
		int weaker = spa < atk ? 3 : 1, stronger = weaker == 3 ? 1 : 3;
		if (isPlus) {
			if (plus == stat) { plus = -1; minus = -1; }
			else if (minus == stat) { minus = plus; plus = stat; }
			else { plus = stat; if (minus < 0) minus = stat == weaker ? stronger : weaker; }
		} else {
			if (minus == stat) { plus = -1; minus = -1; }
			else if (plus == stat) { plus = minus; minus = stat; }
			else { minus = stat; if (plus < 0) plus = stat == stronger ? 5 : stronger; }
		}
		if (plus == minus) { plus = -1; minus = -1; }
		s.nature = Natures.byPair(plus, minus);
		changed();
	}

	private void pickNature() {
		TeamSet s = cur();
		List<ListView.Row> rows = new ArrayList<>();
		for (String n : Natures.NAMES) rows.add(new ListView.Row(n).right(Natures.effect(n)).data(n));
		openPopup(new SearchPopup(this, "Nature", rows, r -> { s.nature = (String) r.data; changed(); }));
	}

	/** The picture of the selected Pokemon with its look buttons (top left inside) and the skin choice (bottom inside). */
	private void lookPicture(TeamSet s, int x, int y, int w, int h) {
		boolean has = !s.species.isEmpty();
		ModelView mv = root.add(new ModelView(s, has ? () -> client.setScreen(new ModelScreen(this, s, () -> dirty = true)) : this::pickSpecies, 20, 20));
		mv.shown = () -> shownSpecies(s);
		mv.bounds(x, y, w, h);
		if (!has) return;
		List<String> allLooks = Models.skins(s.species);
		boolean hasRadiant = allLooks.contains("radiant");
		List<String> skins = new ArrayList<>(allLooks);
		skins.remove("radiant");
		int bx = x + 3, by = y + 3;
		// Shiny and Radiant are the two colour variants: one or the other, never both
		Button shiny = root.add(new Button("Shiny", () -> { s.shiny = !s.shiny; if (s.shiny && "radiant".equals(s.skin)) s.skin = ""; changed(); }));
		shiny.activeWhen(() -> s.shiny && !"radiant".equals(s.skin) || Models.shinyOnly(s.species, s.skin));
		shiny.tip("Shiny colours (only the look; some skins exist only as shiny and are always shown that way)");
		int sw = Gfx.width("Shiny") + 10, rw = Gfx.width("Radiant") + 10;
		shiny.bounds(bx, by, sw, 14);
		Button rad = root.add(new Button("Radiant", () -> { s.skin = "radiant".equals(s.skin) ? "" : "radiant"; if ("radiant".equals(s.skin)) s.shiny = false; changed(); }));
		rad.activeWhen(() -> "radiant".equals(s.skin));
		rad.enabledWhen(() -> hasRadiant && (s.skin.isEmpty() || "radiant".equals(s.skin)));
		rad.tip(hasRadiant ? "Radiant colours (instead of Shiny; skins have no Radiant look)" : "No Radiant look for this Pokemon in the loaded resources");
		rad.bounds(bx + sw + 2, by, rw, 14);
		Button big = root.add(new Button(Icon.EYE, () -> client.setScreen(new ModelScreen(this, s, () -> dirty = true))));
		big.tip("Big view: turn the Pokemon, choose skin / Radiant / Shiny");
		big.enabledWhen(() -> Models.hasModel(s.species));
		if (bx + sw + rw + 4 + 14 <= x + w - 3) big.bounds(bx + sw + rw + 4, by, 14, 14);
		else big.bounds(x + w - 17, by + 16, 14, 14);
		String skinLabel = Models.skinName("radiant".equals(s.skin) ? "" : s.skin) + (skins.isEmpty() ? "" : "  (" + skins.size() + ")");
		Button skinB = root.add(new Button(skinLabel, () -> {
			List<String> names = new ArrayList<>(List.of("Normal"));
			for (String a : skins) names.add(Models.skinName(a));
			menu(names, Models.skinName("radiant".equals(s.skin) ? "" : s.skin), v -> {
				int i = names.indexOf(v);
				s.skin = i <= 0 ? "" : skins.get(i - 1);
				changed();
			});
		}).withIcon(Icon.ARROW_DOWN));
		skinB.tip(skins.isEmpty() ? (Models.hasModel(s.species) ? "No skins for this Pokemon in the loaded resources"
			: "No model loaded for this Pokemon (Delta skins come with the server's resource pack)") : "Skin (Delta): only the look, the battle is the same");
		skinB.enabledWhen(() -> !skins.isEmpty() || (!s.skin.isEmpty() && !"radiant".equals(s.skin)));
		List<String[]> megas = Data.get().megasOf(s.species);
		if (megas.isEmpty()) { skinB.bounds(x + 3, y + h - 17, w - 6, 14); return; }
		int megaW = Math.max(40, (w - 6) / 3);
		skinB.bounds(x + 3, y + h - 17, w - 6 - megaW - 2, 14);
		String now = shownSpecies(s);
		int cur = -1;
		for (int i = 0; i < megas.size(); i++) if (megas.get(i)[1].equals(now)) cur = i;
		final int curI = cur;
		String label = cur < 0 ? "Mega" : megas.size() > 1 ? "Mega " + (char) ('X' + cur) : "Mega";
		Button mega = root.add(new Button(label, () -> {
			// cycles: normal -> each Mega -> normal (only the picture; the battle Mega Evolves with the stone)
			int next = curI + 1 >= megas.size() ? -1 : curI + 1;
			megaView.put(s, next);
			rebuild();
		}));
		mega.activeWhen(() -> curI >= 0);
		StringBuilder tip = new StringBuilder("Show the Mega Evolution (only the look here)");
		for (String[] mg : megas) tip.append("\n").append(mg[1]).append(": ").append(mg[0]);
		if (!Data.get().lookSpecies(s).equals(s.species)) tip.append("\nHolds its Mega Stone: shown as Mega");
		mega.tip(tip.toString());
		mega.bounds(x + w - 3 - megaW, y + h - 17, megaW, 14);
	}

	/** Type chips (no clicks). */
	static final class Chips extends Comp {
		final List<String> types;
		Chips(List<String> types) { this.types = types; }
		@Override public void render(DrawContext g, int mx, int my, float delta) { TypeChips.draw(g, types, x, y, TypeChips.width(types, false) > w); }
		@Override public boolean over(double mx, double my) { return false; }
	}

	/** An item texture on top of a button (does not take clicks). */
	static final class ItemBadge extends Comp {
		final String item;
		ItemBadge(String item) { this.item = item; }
		@Override public void render(DrawContext g, int mx, int my, float delta) { ItemIcons.draw(g, item, x, y, w); }
		@Override public boolean over(double mx, double my) { return false; }
	}

	/** The selected Pokemon as Cobblemon draws it, with its skin, standing still. */
	static final class ModelView extends Comp {
		final TeamSet set;
		final Runnable open;
		final int padTop, padBottom;
		java.util.function.Supplier<String> shown;
		ModelView(TeamSet set, Runnable open) { this(set, open, 0, 0); }
		ModelView(TeamSet set, Runnable open, int padTop, int padBottom) {
			this.set = set; this.open = open; this.padTop = padTop; this.padBottom = padBottom;
			tip(set.species.isEmpty() ? "Click: choose a Pokemon" : "Click: big view");
		}

		@Override
		public boolean click(double mx, double my, int button) { if (button == 0 && open != null) { open.run(); return true; } return false; }

		@Override
		public boolean interactive() { return true; }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.INPUT_BG, Theme.PANEL_BORDER);
			Set<String> extra = Models.look(set);
			g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
			// Cobblemon's profile frame: the middle of the model sits about "size" below the anchor, height ~1.3 x size
			int ih = h - padTop - padBottom;
			String sp = shown == null ? set.species : shown.get();
			Models.live = true;
			boolean drawn = Models.drawFit(g, "builder", sp, extra, x + 2, y + padTop, w - 4, ih, 0.9f, 35);
			Models.live = false;
			g.draw();
			g.disableScissor();
			com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, net.minecraft.client.MinecraftClient.IS_SYSTEM_MAC);
			if (!drawn) Gfx.textCentered(g, Gfx.trim(set.species.isEmpty() ? "Choose a Pokemon" : "No model loaded", w - 8), x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED);
		}
	}

	private Button field(String label, String value, int x, int y, int w, Runnable action, String tip) {
		root.add(new Panel.Text(label, Theme.TEXT_DIM)).bounds(x, y, w, 10);
		Button b = root.add(new Button(value, action).withIcon(Icon.ARROW_DOWN));
		b.tip(tip);
		b.bounds(x, y + 11, w, 16);
		return b;
	}

	/** The level a set is shown with: its own, else the one of the rules (Ranked: 100), else 100. */
	private int setLevel(TeamSet s) { return s.level > 0 ? s.level : rules().level > 0 ? rules().level : 100; }

	/**
	 * The level is always the player's choice. Rules with a fixed level (Ranked: 100) set it only in their battles;
	 * the set keeps its own level, and the label says when a battle will use another one.
	 */
	private void levelField(TeamSet s, int x, int y, int w) {
		int fixed = rules().level;
		boolean other = fixed > 0 && setLevel(s) != fixed;
		String label = "Level";
		if (other) for (String t : new String[]{"Level · " + rules().name + ": " + fixed, "Level · battles: " + fixed, "Level *"})
			if (Gfx.width(t) <= w) { label = t; break; }
		root.add(new Panel.Text(label, other ? Theme.CONFLICT : Theme.TEXT_DIM)).bounds(x, y, w, 10);
		Slider l = root.add(new Slider("Lv", 1, 100, 1, () -> setLevel(s), v -> { s.level = (int) Math.round(v); dirty = true; }));
		l.onRelease = this::rebuild;
		l.tip(fixed > 0 ? "Your level for this Pokemon. " + rules().name + " battles are played at level " + fixed
			+ " - only there the level is set to " + fixed + "." : "Your level for this Pokemon");
		l.bounds(x, y + 11, w, 16);
	}

	private static String natureHint(String nature) {
		int[] pm = Natures.of(nature);
		return pm[0] < 0 ? "Neutral nature" : "+" + TeamSet.STAT_NAMES[pm[0]] + "  -" + TeamSet.STAT_NAMES[pm[1]];
	}

	private static String describe(Data.Named n) {
		if (n == null) return null;
		return n.name() + (n.desc().isEmpty() ? "" : "\n" + n.desc()) + (Data.get().approximated.contains(n.id()) ? "\nDelta effect not rebuilt yet in PoxBattle" : "");
	}

	private static String spread(int[] evs) {
		List<String> parts = new ArrayList<>();
		for (int i = 0; i < 6; i++) if (evs[i] > 0) parts.add(evs[i] + " " + TeamSet.STAT_NAMES[i]);
		return String.join(" / ", parts);
	}

	private void menu(List<String> items, String current, java.util.function.Consumer<String> set) {
		List<ListView.Row> rows = new ArrayList<>();
		for (String i : items) rows.add(new ListView.Row(i).right(i.equals(current) ? "✓" : null).data(i));
		openPopup(new SearchPopup(this, "Choose", rows, r -> set.accept((String) r.data)));
	}

	/** A saved team; item forms saved as their own Pokemon ("Ogerpon-Wellspring") become base Pokemon + item. */
	private static List<TeamSet> loadTeam(String n) {
		List<TeamSet> t = new ArrayList<>(Teams.load(n));
		TeamSet.normalizeForms(t);
		return t;
	}

	/** Puts a suggested set on the selected slot (level and look stay; an item form becomes base + item). */
	private void useSet(TeamSet set) {
		TeamSet t = set.copy();
		TeamSet old = cur();
		t.level = old.level;
		t.skin = old.skin;
		t.shiny = old.shiny;
		List<TeamSet> one = new ArrayList<>(List.of(t));
		TeamSet.normalizeForms(one);
		team.set(sel, one.get(0));
		changed();
	}

	/** Mega preview per set (identity): index into the Pokemon's megas, -1 = none; missing = follow the held item. */
	private final Map<TeamSet, Integer> megaView = new IdentityHashMap<>();

	/** What a set looks like here: its Mega when it holds the Mega Stone or the Mega preview is on, else itself. */
	String shownSpecies(TeamSet s) {
		List<String[]> megas = Data.get().megasOf(s.species);
		Integer v = megaView.get(s);
		if (v != null) return v >= 0 && v < megas.size() ? megas.get(v)[1] : s.species;
		return Data.get().lookSpecies(s);
	}

	/** The teams on the right: click opens, right click: open, rename, duplicate, delete. */
	private void teamsColumn(int x, int y, int w, int h) {
		Panel p = panel("Teams", x, y, w, h);
		List<String> names = Teams.names();
		p.rightText = String.valueOf(names.size());
		int half = (w - 14 - 20) / 2;
		root.add(new Button(half >= 70 ? "New team" : "New", this::newTeam).withIcon(Icon.PLUS).tip("Start an empty team")).bounds(x + 6, y + 20, half, 16);
		root.add(new Button(half >= 70 ? "My party" : "Party", this::fromParty).withIcon(Icon.DOWNLOAD)
			.tip("Takes over your Cobblemon party as a new team:\nPokemon, form, level, nature, ability, item, moves, IVs, EVs, shiny and skin")).bounds(x + 8 + half, y + 20, w - 14 - 20 - half, 16);
		boolean any = !names.isEmpty();
		Button del = root.add(new Button(Icon.TRASH, () -> deleteSeveral(null)).enabledWhen(() -> any));
		del.tip("Delete several teams at once: tick them in a list");
		del.bounds(x + w - 6 - 16, y + 20, 16, 16);
		int ry = y + 40;
		// by folder (teams without one first); a folder's header folds it
		LinkedHashMap<String, List<String>> groups = Teams.byFolder();
		if (!names.contains(name)) groups.computeIfAbsent("", k -> new ArrayList<>()).add(0, name);   // the team being built, not saved yet
		if (!groups.containsKey("")) { LinkedHashMap<String, List<String>> g2 = new LinkedHashMap<>(); g2.put("", new ArrayList<>()); g2.putAll(groups); groups = g2; }
		for (Map.Entry<String, List<String>> e : groups.entrySet()) {
			String folder = e.getKey();
			boolean folded = FOLDED.contains(folder) && !e.getValue().contains(name);
			if (!folder.isEmpty()) {
				if (ry + 14 > y + h - 4) break;
				Button hb = root.add(new Button((folded ? "+ " : "- ") + folder + "  (" + e.getValue().size() + ")", () -> {
					if (!FOLDED.remove(folder)) FOLDED.add(folder);
					rebuild();
				}));
				hb.tip("Folder " + folder + ": click to fold / unfold");
				hb.bounds(x + 6, ry, w - 12, 12);
				ry += 14;
			}
			if (folded) continue;
			for (String n : e.getValue()) {
				if (ry + 18 > y + h - 4) break;
				Button b = root.add(new TeamRow(n, () -> { if (!n.equals(name)) open(n); }, (mx, my) -> teamMenu(n, mx.intValue(), my.intValue())));
				b.activeWhen(() -> n.equals(name));
				b.tip(n + (n.equals(name) && dirty ? " (not saved)" : "") + "\nRight click: rename, duplicate, move to a folder, delete");
				b.bounds(x + 6 + (folder.isEmpty() ? 0 : 6), ry, w - 12 - (folder.isEmpty() ? 0 : 6), 16);
				ry += 18;
			}
		}
	}

	/** The tier of a team member ("A-", "Banned" ...; "" = none): of the form it is shown as (its Mega) when that has one, else of the Pokemon. */
	private String tierOf(TeamSet s) {
		Data d = Data.get();
		String t = d.tiers.tier(shownSpecies(s));
		return t.isEmpty() ? d.tiers.tier(s.species) : t;
	}

	/** Test bench: the popup on top, or null. */
	public dev.pox.poxbattle.ui.Popup benchPopup() { return popups.isEmpty() ? null : popups.get(popups.size() - 1); }

	/** Test bench: the tiers of the team. */
	/** Test bench: sets the selected Pokemon's level; the rules and the level the stats are shown with. */
	public String benchLevel(int lv) { cur().level = lv; rebuild(); return rules().name + " (Lv " + rules().level + "), set " + cur().species + " shown at Lv " + setLevel(cur()); }

	public String benchTiers() { StringBuilder b = new StringBuilder(); for (TeamSet s : team) b.append(' ').append(s.species).append('=').append(tierOf(s)); return b.toString(); }

	private static final Set<String> FOLDED = new HashSet<>();
	private static int rightTab = 0;

	/** True at GUI scale 3 (the owner's wish: only there the side columns become tabs). */
	private boolean compact() { return Math.round(client.getWindow().getScaleFactor()) == 3; }

	/** Test bench: the tab on the right in the compact layout. */
	public void benchTab(int t) { rightTab = t; rebuild(); }

	private void folderMenu(String n, int mx, int my) {
		Menu m = new Menu(mx, my);
		String cur = Teams.folder(n);
		for (String f : Teams.folders()) m.item(f, f.equalsIgnoreCase(cur) ? "now" : "", () -> { Teams.setFolder(n, f); rebuild(); });
		m.item("New folder...", "", () -> openPopup(Dialogs.prompt(this, "New folder", "Name of the folder (e.g. Ranked, Rain, Tests)", "", "Move", v -> {
			if (!v.isBlank()) { if (n.equals(name) && dirty) save(); Teams.setFolder(n, v); rebuild(); }
		})));
		if (!cur.isEmpty()) { m.separator(); m.item("No folder", "", () -> { Teams.setFolder(n, ""); rebuild(); }); }
		openPopup(m);
	}

	/** Your Cobblemon party as a new team. */
	private void fromParty() {
		PartyImport.Result r = PartyImport.read();
		if (r.team().isEmpty()) {
			openPopup(Dialogs.message("My party", r.notes().isEmpty() ? "Your party is empty, or you are not in a world yet." : String.join("\n", r.notes()), true));
			return;
		}
		if (dirty) save();
		name = Teams.freeName("My party");
		team = new ArrayList<>(r.team());
		sel = 0; dirty = true; resetUndo();
		save();
		rebuild();
		if (!r.notes().isEmpty()) openPopup(Dialogs.message("My party", "Taken over as \"" + name + "\". Not everything matched:\n" + String.join("\n", r.notes())));
	}

	private void newTeam() {
		if (dirty) save();
		name = Teams.freeName("My team");
		team = new ArrayList<>(List.of(new TeamSet()));
		sel = 0; dirty = true; resetUndo(); rebuild();
	}

	private void teamMenu(String n, int mx, int my) {
		Menu m = new Menu(mx, my);
		m.item("Open", "", () -> { if (!n.equals(name)) open(n); });
		m.item("Rename...", "", () -> openPopup(Dialogs.prompt(this, "Rename team", "Name", n, "Rename", v -> {
			String to = Teams.safe(v);
			if (to.equals(n)) return;
			if (Teams.names().contains(to)) { openPopup(Dialogs.message("Name taken", "There is already a team called " + to + ".", true)); return; }
			if (Teams.names().contains(n)) Teams.rename(n, to);
			if (n.equals(name)) { name = to; Config.get().team = to; Config.save(); }
			rebuild();
		})));
		m.item("Duplicate", "", () -> {
			if (n.equals(name) && dirty) save();
			String copy = Teams.freeName(n + " copy");
			Teams.save(copy, Teams.load(n));
			rebuild();
		});
		m.item("Move to folder...", Teams.folder(n), () -> { if (Teams.names().contains(n) || n.equals(name)) { if (n.equals(name) && dirty) save(); folderMenu(n, mx, my); } });
		m.separator();
		if (Teams.names().size() > 1) m.item("Delete several...", "", () -> deleteSeveral(List.of(n)));
		m.danger("Delete", () -> openPopup(Dialogs.confirm("Delete team?", "The team " + n + " is deleted.", "This cannot be undone.", "Delete", () -> deleted(List.of(n)))));
		openPopup(m);
	}

	/** The window to tick several teams and delete them at once (these ticked already, may be null). */
	private void deleteSeveral(List<String> ticked) {
		openPopup(new DeleteTeamsPopup(this, name, dirty, ticked, this::deleted));
	}

	/** Deletes these teams; if the open one is among them, the first team left opens (or a new one). */
	private void deleted(List<String> ns) {
		for (String n : ns) Teams.delete(n);
		if (ns.contains(name)) {
			List<String> left = Teams.names();
			name = left.isEmpty() ? Teams.freeName("My team") : left.get(0);
			team = loadTeam(name);
			if (team.isEmpty()) team.add(new TeamSet());
			sel = 0; dirty = false;
			resetUndo();
		}
		rebuild();
	}

	/** Test bench: opens the "delete several" window. */
	public void benchDeleteSeveral() { deleteSeveral(null); }

	/** A team name button that also takes right clicks. */
	static final class TeamRow extends Button {
		final java.util.function.BiConsumer<Double, Double> onRight;
		TeamRow(String label, Runnable action, java.util.function.BiConsumer<Double, Double> onRight) { super(label, action); this.onRight = onRight; }
		@Override
		public boolean click(double mx, double my, int button) {
			if (button == 1) { onRight.accept(mx, my); return true; }
			return super.click(mx, my, button);
		}
	}

	/** EVs of the selected Pokemon (test bench). */
	public String benchEvs() { return Arrays.toString(cur().evs) + " undo " + undoStack.size() + " redo " + redoStack.size(); }

	/** Opens a picker ("species", "item", "nature", "move", "speed") or runs "preset" / "undo" / "redo"; used by the test bench. */
	public void openPicker(String kind) {
		switch (kind) {
			case "species" -> pickSpecies(); case "item" -> pickItem(); case "nature" -> pickNature(); case "move" -> pickMove(0);
			case "speed" -> { Data.Species sp = Data.get().speciesById.get(Data.toId(cur().species)); speedMenu(cur(), sp, setLevel(cur()), 0, 0); }
			case "preset" -> { System.arraycopy((int[]) PRESETS[0][2], 0, cur().evs, 0, 6); changed(); }
			case "undo" -> undo();
			case "redo" -> redo();
			default -> {}
		}
	}

	private void pickSpecies() {
		openPopup(new SpeciesPopup(this, cur().species, x -> {
			TeamSet s = cur();
			s.species = x.name();
			s.skin = "";   // skins differ per Pokemon and form
			megaView.remove(s);
			if (!x.abilities().containsValue(s.ability)) s.ability = x.abilities().getOrDefault("0", "");
			s.moves.clear();
			changed();
		}));
	}


	private void pickAbility(Data.Species sp) {
		Data d = Data.get();
		List<ListView.Row> rows = new ArrayList<>();
		if (sp != null) for (Map.Entry<String, String> e : sp.abilities().entrySet()) {
			Data.Named a = d.abilityById.get(Data.toId(e.getValue()));
			ListView.Row r = new ListView.Row(e.getValue()).sub(a == null ? "" : a.desc()).right(e.getKey().equals("H") ? "Hidden" : null).data(e.getValue());
			String why = rules().abilityProblem(Data.toId(e.getValue()));
			if (why != null) r.color(Theme.DANGER).right(why + " in " + rules().name);
			rows.add(r);
		}
		rows.add(ListView.Row.header("All abilities"));
		for (Data.Named a : d.abilities) {
			ListView.Row r = new ListView.Row(a.name()).sub(a.desc()).data(a.name());
			String why = rules().abilityProblem(a.id());
			if (why != null) r.color(Theme.DANGER).right(why);
			rows.add(r);
		}
		openPopup(new SearchPopup(this, "Ability", rows, r -> { cur().ability = (String) r.data; changed(); }));
	}

	private void pickItem() {
		Data d = Data.get();
		List<ListView.Row> rows = new ArrayList<>();
		rows.add(new ListView.Row("None").data(""));
		List<Data.Named> list = new ArrayList<>(d.items);
		list.sort(Comparator.comparing(Data.Named::name));
		for (Data.Named i : list) {
			ListView.Row r = new ListView.Row(i.name()).sub(i.desc()).data(i.name());
			if (ItemIcons.has(i.name())) r.icon((g, x, y, size) -> ItemIcons.draw(g, i.name(), x, y, size));
			String why = rules().itemProblem(i);
			if (why != null) r.color(Theme.DANGER).right(why);
			rows.add(r);
		}
		openPopup(new SearchPopup(this, "Item", rows, r -> { cur().item = (String) r.data; changed(); }));
	}

	private void pickMove(int slot) {
		TeamSet s = cur();
		Data d = Data.get();
		String spId = Data.toId(s.species);
		Set<String> learn = learnsets.get(spId);
		if (learn == null && !spId.isEmpty()) {
			learnsets.put(spId, new HashSet<>());
			Engine.get().call("learnset", spId).thenAccept(json -> {
				Set<String> set = new HashSet<>();
				JsonParser.parseString(json).getAsJsonArray().forEach(e -> set.add(e.getAsString()));
				learnsets.put(spId, set);
				client.execute(() -> pickMove(slot));
			});
			return;
		}
		Ranked.Usage u = d.ranked.of(s.species);
		Map<String, Double> use = new HashMap<>();
		if (u != null) for (Ranked.Share m : u.moves) use.put(Data.toId(m.name()), m.pct());
		Set<String> onSet = new HashSet<>();
		for (String m : s.moves) onSet.add(Data.toId(m));
		openPopup(new MovePopup(this, "Move " + (slot + 1) + (s.species.isEmpty() ? "" : " · " + s.species), learn, use, onSet, mv -> {
			while (s.moves.size() <= slot) s.moves.add("");
			s.moves.set(slot, mv);
			s.moves.removeIf(String::isEmpty);
			changed();
		}));
	}

	private static List<Data.Move> sorted(List<Data.Move> ms) {
		List<Data.Move> l = new ArrayList<>(ms);
		l.sort(Comparator.comparing(Data.Move::name));
		return l;
	}

	private static ListView.Row moveRow(Data.Move m) {
		return new ListView.Row(m.name()).sub(m.type() + " " + (m.cat().equals("Status") ? "Status" : m.cat() + " " + m.bp())).data(m.name());
	}

	private void open(String n) {
		if (dirty) save();
		name = n;
		team = loadTeam(n);
		if (team.isEmpty()) team.add(new TeamSet());
		sel = 0; dirty = false;
		resetUndo();
		rebuild();
	}

	private void save() {
		team.removeIf(t -> t.species.isEmpty() && team.size() > 1);
		Teams.save(name, team);
		Config.get().team = name;
		Config.save();
		dirty = false;
		rebuild();
	}

	private boolean rolling;

	/** A random team: from the ranked usage like the trainers' teams; without it random Pokemon with strong moves. */
	private void randomTeam() {
		boolean has = team.stream().anyMatch(t -> !t.species.isEmpty());
		Runnable go = () -> {
			if (rolling) return;
			rolling = true;
			TeamGen.random(rules(), Data.get()).whenComplete((t, err) -> client.execute(() -> {
				rolling = false;
				if (t == null || t.isEmpty()) { openPopup(Dialogs.message("No random team", "The Pokemon data is not loaded yet.", true)); return; }
				team = new ArrayList<>(t);
				sel = 0;
				changed();
			}));
		};
		if (has) openPopup(Dialogs.confirm("Random team?", "The Pokemon of " + name + " are replaced.", "Save first if you want to keep them.", "Replace", go));
		else go.run();
	}

	private void export() {
		client.keyboard.setClipboard(TeamSet.format(team));
		openPopup(Dialogs.message("Copied", "The team is in the clipboard as Showdown text."));
	}

	private void importClip() {
		List<TeamSet> t = TeamSet.parse(client.keyboard.getClipboard());
		if (t.isEmpty()) { openPopup(Dialogs.message("Nothing to import", "The clipboard has no Showdown team text.", true)); return; }
		team = new ArrayList<>(t.subList(0, Math.min(6, t.size())));
		sel = 0;
		changed();
	}

	@Override
	protected boolean onKey(int key, int scan, int mods) {
		boolean ctrl = (mods & org.lwjgl.glfw.GLFW.GLFW_MOD_CONTROL) != 0;
		// the letter as the keyboard layout names it (on a German keyboard Z and Y are swapped against the US key codes)
		String ch = org.lwjgl.glfw.GLFW.glfwGetKeyName(key, scan);
		ch = ch == null ? "" : ch.toLowerCase(Locale.ROOT);
		if (ctrl && (ch.equals("s") || key == org.lwjgl.glfw.GLFW.GLFW_KEY_S && ch.isEmpty())) { save(); return true; }
		if (ctrl && ch.equals("z")) { if ((mods & org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT) != 0) redo(); else undo(); return true; }
		if (ctrl && ch.equals("y")) { redo(); return true; }
		return false;
	}

	@Override
	protected void onEscape() {
		if (dirty) {
			openPopup(Dialogs.confirm("Leave without saving?", "Your changes to " + name + " are lost.", "Save first with Ctrl+S.", "Leave",
				() -> client.setScreen(parent)));
			return;
		}
		client.setScreen(parent);
	}

	@Override
	protected String status() {
		return "Every species and form of the loaded data · Delta forms in blue · " + Data.get().status();
	}

	@Override
	public void tick() {
		super.tick();
		// the suggested sets appear when the ranked page has arrived
		if (++ticks % 20 == 0 && !hasPopup() && !cur().species.isEmpty() && Data.get().ranked.of(cur().species) != null && !shownUsage) { shownUsage = true; rebuild(); }
	}
	private int ticks;
	private boolean shownUsage;

	@Override
	public void rebuild() {
		recordUndo();
		shownUsage = Data.get().ranked.of(cur().species) != null;
		super.rebuild();
	}

	/** Move slot: name and a dimmer info line, warning colour when the Delta effect is not rebuilt yet. */
	static final class TeamBuilderMove extends Button {
		final String info;
		final boolean approx;
		TeamBuilderMove(String label, String info, boolean approx, Runnable action) { super(label, action); this.info = info; this.approx = approx; }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			String keep = label;
			label = "";
			super.render(g, mx, my, delta);
			label = keep;
			Gfx.text(g, Gfx.trim(label, w - 20), x + 6, y + 4, Theme.TEXT);
			Gfx.text(g, Gfx.trim(info, w - 20), x + 6, y + 14, Theme.TEXT_DIM);
			if (approx) Gfx.icon(g, Icon.WARN, x + w - 15, y + 6, 11, Theme.CONFLICT, Theme.CONFLICT);
		}
	}

	/** Header of a group of suggested sets: coloured CAPS name, a line, a note on the right. */
	static final class GroupHead extends Comp {
		final String text, right;
		final int color;
		GroupHead(String text, int color, String right) { this.text = text; this.color = color; this.right = right; }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			String t = text.toUpperCase(Locale.ROOT);
			Gfx.text(g, Gfx.trim(t, w - Gfx.width(right) - 6), x, y, color);
			if (!right.isEmpty()) Gfx.textRight(g, right, x + w, y, Theme.TEXT_MUTED);
			Gfx.fill(g, x, y + 10, w, 1, Theme.PANEL_BORDER);
		}
		@Override public boolean over(double mx, double my) { return false; }
	}

	/** Suggested set: item, spread and moves on three lines. */
	static final class SetButton extends Button {
		final String sub, moves;
		SetButton(String title, String sub, String moves, Runnable action) { super(title, action); this.sub = sub; this.moves = moves; }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			String keep = label;
			label = "";
			super.render(g, mx, my, delta);
			label = keep;
			Gfx.text(g, Gfx.trim(label, w - 10), x + 5, y + 3, Theme.TEXT);
			Gfx.text(g, Gfx.trim(sub, w - 10), x + 5, y + 13, Theme.TEXT_DIM);
			Gfx.text(g, Gfx.trim(moves, w - 10), x + 5, y + 23, Theme.TEXT_MUTED);
		}
	}
}
