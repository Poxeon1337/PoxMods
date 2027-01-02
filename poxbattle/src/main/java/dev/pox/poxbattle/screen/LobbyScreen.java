package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.PoxBattle;
import dev.pox.poxbattle.battle.BattleSession;
import dev.pox.poxbattle.battle.Series;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Battle lobby in three steps: 1 the opponent (sortable table, trainers can be edited, deleted and made), 2 your team
 * (cards, hover shows all six, new presets), 3 rules and match, then start.
 */
public class LobbyScreen extends PbScreen {
	static final Map<String, List<TeamSet>> TEAMS = new HashMap<>();
	private static int step = 1;
	private static String filterLevel = "";      // "" = all
	private static boolean notBeatenOnly;
	private static String sortBy = "level";
	private static boolean sortDown;
	private static String search = "";
	private Trainers.Trainer selected;
	private Trainers.Level freeLevel = Trainers.Level.HARD;
	private String mirrorTeam = "";
	private String problem = "";
	private int ticks;

	public LobbyScreen(Screen parent) {
		super("PoxBattle lobby", parent);
		selected = Trainers.byId(Config.get().opponent);
	}

	/** For the test bench: which step the lobby opens on. */
	public static void benchStep(int s) { step = s; }

	/** Forgets the team shown for a trainer (after it was edited). */
	static void forget(String id) { TEAMS.remove(id); SEEDS.remove(id); }

	@Override
	protected void build() {
		selected = Trainers.byId(selected.id);
		String[] names = {"Opponent", "Your team", "Rules & match"};
		root.add(new TitleBar(Icon.SHIELD, "Battle lobby", "Step " + step + " of 3 · " + names[step - 1])).bounds(0, 0, width, TITLE_H);
		int bx = width - M;
		int hw = Gfx.width("Home") + 24;
		bx -= hw;
		root.add(new Button("Home", () -> client.setScreen(parent)).withIcon(Icon.HOME).tip("Back to the start  [Esc]")).bounds(bx, 3, hw, 18);
		if (step == 1) {
			int nw = Gfx.width("New trainer") + 24;
			bx -= nw + 4;
			root.add(new Button("New trainer", () -> client.setScreen(new TrainerEditScreen(this, null))).withIcon(Icon.PLUS)
				.tip("Make your own opponent: name, level, theme and team")).bounds(bx, 3, nw, 18);
		}
		int top = top();
		root.add(new Steps(names, step, s -> { if (s < step || canGo(s)) { step = s; problem = ""; rebuild(); } })).bounds(M, top, width - 2 * M, 18);
		int y = top + 18 + 6;
		switch (step) {
			case 1 -> buildOpponent(y);
			case 2 -> buildTeam(y);
			default -> buildRules(y);
		}
	}

	private boolean canGo(int s) {
		if (s >= 2 && selected == null) return false;
		if (s >= 3 && myTeamName().isEmpty() && !Rules.byName(Config.get().rules).random) { problem = "Build a team first"; return false; }
		return true;
	}

	// ---- step 1: opponent ----------------------------------------------------------------------------------------

	private void buildOpponent(int y) {
		int bottom = bottom();
		TextBox sb = root.add(new TextBox(this, search, 40)).placeholder("Search trainer or theme...");
		sb.onChange(v -> { search = v; table().setRows(rows()); });
		sb.bounds(M, y, Math.min(150, width / 4), 16);
		int x = M + Math.min(150, width / 4) + 6;
		String[] lv = {"", "Easy", "Medium", "Hard", "Expert", "Master"};
		for (String l : lv) {
			String lab = l.isEmpty() ? "All" : l;
			int w = Gfx.width(lab) + 12;
			Button b = root.add(new Button(lab, () -> { filterLevel = l; rebuild(); }));
			b.activeWhen(() -> filterLevel.equals(l));
			b.bounds(x, y, w, 16);
			x += w + 2;
		}
		int nw = Gfx.width("Not beaten only") + 12;
		Button nb = root.add(new Button("Not beaten only", () -> { notBeatenOnly = !notBeatenOnly; rebuild(); }));
		nb.activeWhen(() -> notBeatenOnly);
		nb.tip("Only trainers you have not won against yet");
		nb.bounds(width - M - nw, y, nw, 16);
		y += 22;

		int stripH = Math.max(56, Math.min(96, (bottom - y) / 3));
		int tableH = bottom - y - stripH - 6 - 24;
		Table t = root.add(new Table());
		t.bounds(M, y, width - 2 * M, tableH);
		t.setRows(rows());
		t.reveal();

		// selected trainer's team
		int sy = y + tableH + 6;
		List<TeamSet> theirs = opponentTeam();
		Panel tp = panel(selected.kind == Trainers.Kind.MINE ? "Mirror team" : selected.name + "'s team", M, sy, width - 2 * M, stripH);
		tp.rightText = Config.get().seesTeam ? "Team preview on" : "Hidden until sent out";
		int rx = width - M - 8 - Gfx.width(tp.rightText) - 8;
		if (selected.kind != Trainers.Kind.MINE) {
			boolean own = !Trainers.signature(selected.id).isEmpty();
			int w = Gfx.width("New team") + 12;
			rx -= w;
			root.add(new Button("New team", () -> { newTeam(); rebuild(); })
				.tip(own ? "A ranked team built from the usage instead of " + selected.name + "'s own team" : "Build another team for this opponent")).bounds(rx, sy + 3, w, 14);
			if (own && usesRolled(selected)) {
				int ow = Gfx.width("Own team") + 12;
				rx -= ow + 4;
				root.add(new Button("Own team", () -> { Config.get().rolledTrainers.remove(selected.id); Config.save(); forget(selected.id); rebuild(); })
					.style(Button.Style.ACCENT).tip(selected.name + "'s own team again (" + selected.style + ")")).bounds(rx, sy + 3, ow, 14);
			}
		} else {
			List<String> mine = Teams.names();
			int w = Math.min(150, width / 3);
			rx -= w;
			final int bxx = rx;
			root.add(new Button(mirrorTeam.isEmpty() ? "Pick their team" : "Their team: " + mirrorTeam, () -> {
				Menu m = new Menu(bxx, sy + 18);
				for (String n : mine) m.item(n, "", () -> { mirrorTeam = n; TEAMS.remove("mine"); rebuild(); });
				openPopup(m);
			})).bounds(rx, sy + 3, w, 14);
		}
		root.add(new LobbyScreen.TeamStrip(theirs)).bounds(M + 8, sy + 22, width - 2 * M - 16, stripH - 28);

		int nxw = Gfx.width("Next: your team") + 30;
		Button next = root.add(new Button("Next: your team", () -> { step = 2; rebuild(); }).style(Button.Style.ACCENT).withIcon(Icon.ARROW_RIGHT));
		next.bounds(width - M - nxw, bottom - 18, nxw, 18);
		if (Opponents.hiddenCount() > 0)
			root.add(new Panel.Text(Opponents.hiddenCount() + " default trainers hidden · Settings > Trainers & teams brings them back", Theme.TEXT_MUTED)).bounds(M, bottom - 14, width - nxw - 3 * M, 10);
	}

	private Table table() {
		for (Comp c : root.children) if (c instanceof Table t) return t;
		return new Table();
	}

	private List<Trainers.Trainer> rows() {
		Records.Stats st = Records.get();
		String q = search.trim().toLowerCase(Locale.ROOT);
		List<Trainers.Trainer> out = new ArrayList<>();
		for (Trainers.Trainer t : Trainers.all()) {
			if (!filterLevel.isEmpty() && (t.level == null || !t.level.label.equals(filterLevel))) continue;
			int[] wl = st.trainers.getOrDefault(t.id, new int[2]);
			if (notBeatenOnly && wl[0] > 0) continue;
			if (!q.isEmpty() && !(t.name + " " + t.style).toLowerCase(Locale.ROOT).contains(q)) continue;
			out.add(t);
		}
		Comparator<Trainers.Trainer> c = switch (sortBy) {
			case "name" -> Comparator.comparing(t -> t.name.toLowerCase(Locale.ROOT));
			case "theme" -> Comparator.comparing(t -> t.style.toLowerCase(Locale.ROOT));
			case "record" -> Comparator.comparingInt(t -> { int[] wl = st.trainers.getOrDefault(t.id, new int[2]); return wl[0] - wl[1]; });
			default -> Comparator.comparingInt(t -> t.level == null ? 9 : t.level.ordinal());
		};
		out.sort(sortDown ? c.reversed() : c);
		return out;
	}

	private void deleteBot(Trainers.Trainer t) {
		boolean custom = Opponents.isCustom(t.id);
		openPopup(Dialogs.confirm("Delete trainer", custom ? "Your trainer " + t.name + " and its team are gone." : t.name + " is hidden from the list.",
			custom ? "Its record and replays stay." : "Settings > Trainers & teams > Restore default trainers brings it back.", "Delete", () -> {
				Opponents.delete(t.id);
				forget(t.id);
				if (selected.id.equals(t.id)) selected = Trainers.all().isEmpty() ? Trainers.DEFAULTS.get(0) : Trainers.all().get(0);
				Config.get().opponent = selected.id;
				Config.save();
				rebuild();
			}));
	}

	/** The trainers as a sortable table with Edit / Delete per row. */
	final class Table extends Comp {
		List<Trainers.Trainer> list = List.of();
		double scroll;
		long lastClick;
		static final int HEAD = 14, ROW = 18;

		void setRows(List<Trainers.Trainer> l) { list = l; scroll = 0; }

		/** Scrolls so the selected trainer is in view. */
		void reveal() {
			for (int i = 0; i < list.size(); i++)
				if (list.get(i).id.equals(selected.id)) { scroll = Math.max(0, (i + 1) * ROW - (h - HEAD - 2)); return; }
		}

		int[] cols() {
			int nameW = Math.max(90, w * 24 / 100), lvW = 50, recW = Gfx.width("Your record") + 10, stW = 62, actW = 62;
			int themeW = Math.max(40, w - nameW - lvW - recW - stW - actW - 8);
			return new int[]{x + 4, x + 4 + nameW, x + 4 + nameW + lvW, x + 4 + nameW + lvW + themeW, x + 4 + nameW + lvW + themeW + recW,
				x + w - actW - 4};
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.PANEL, Theme.PANEL_BORDER);
			int[] c = cols();
			String[] heads = {"Trainer", "Level", "Theme", "Your record", "Status"};
			String[] keys = {"name", "level", "theme", "record", ""};
			for (int i = 0; i < heads.length; i++) {
				String hd = heads[i] + (keys[i].equals(sortBy) ? (sortDown ? " ▲" : " ▼") : "");
				Gfx.text(g, hd, c[i] + 2, y + 4, keys[i].equals(sortBy) ? Theme.ACCENT_LIGHT : Theme.TEXT_MUTED);
			}
			Gfx.fill(g, x + 1, y + HEAD, w - 2, 1, Theme.PANEL_BORDER);
			Records.Stats st = Records.get();
			g.enableScissor(x + 1, y + HEAD + 1, x + w - 1, y + h - 1);
			int ry = y + HEAD + 1 - (int) scroll;
			if (list.isEmpty()) Gfx.text(g, "No trainer fits the filters", x + 8, ry + 6, Theme.TEXT_MUTED);
			for (int i = 0; i < list.size(); i++, ry += ROW) {
				if (ry + ROW < y + HEAD || ry > y + h) continue;
				Trainers.Trainer t = list.get(i);
				boolean sel = t.id.equals(selected.id), hov = mx >= x && mx < x + w && my >= ry && my < ry + ROW && my > y + HEAD;
				Gfx.fill(g, x + 1, ry, w - 2, ROW, sel ? Theme.SELECTED : hov ? Theme.ROW_HOVER : (i % 2 == 0 ? Theme.PANEL : Theme.PANEL_LIGHT));
				int lc = levelColor(t.level);
				Gfx.fill(g, x + 1, ry, 2, ROW, lc);
				Gfx.text(g, Gfx.trim(t.name, c[1] - c[0] - 6), c[0] + 4, ry + 5, Theme.WHITE);
				Gfx.text(g, t.level == null ? "any" : t.level.label, c[1] + 2, ry + 5, t.level == null ? Theme.TEXT_MUTED : lc);
				Gfx.text(g, Gfx.trim(t.style, c[3] - c[2] - 6), c[2] + 2, ry + 5, Theme.TEXT_DIM);
				int[] wl = st.trainers.getOrDefault(t.id, new int[2]);
				Gfx.text(g, wl[0] + " - " + wl[1], c[3] + 2, ry + 5, wl[0] + wl[1] == 0 ? Theme.TEXT_MUTED : Theme.TEXT);
				String status = Opponents.isCustom(t.id) ? "own trainer" : wl[0] > 0 ? "beaten" : t.kind == Trainers.Kind.TRAINER ? "not beaten" : "";
				Gfx.text(g, status, c[4] + 2, ry + 5, wl[0] > 0 ? Theme.GOOD : Theme.TEXT_MUTED);
				// actions
				int ax = c[5];
				if (Trainers.editable(t)) drawAct(g, "Edit", ax, ry + 2, 34, mx, my, false);
				drawAct(g, null, ax + 38, ry + 2, 18, mx, my, true);
			}
			g.disableScissor();
		}

		private void drawAct(DrawContext g, String label, int ax, int ay, int aw, int mx, int my, boolean danger) {
			boolean hov = mx >= ax && mx < ax + aw && my >= ay && my < ay + 14;
			Gfx.box(g, ax, ay, aw, 14, hov ? (danger ? Theme.DANGER_FILL : Theme.ROW_HOVER) : Theme.PANEL_LIGHT, danger && hov ? Theme.DANGER : Theme.PANEL_BORDER);
			if (label != null) Gfx.textCentered(g, label, ax + aw / 2, ay + 3, Theme.TEXT);
			else Gfx.icon(g, Icon.TRASH, ax + 3, ay + 1, 12, hov ? Theme.WHITE : Theme.TEXT_DIM, Theme.DANGER);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			int[] c = cols();
			if (my < y + HEAD) {
				String[] keys = {"name", "level", "theme", "record"};
				for (int i = keys.length - 1; i >= 0; i--)
					if (mx >= c[i]) { if (sortBy.equals(keys[i])) sortDown = !sortDown; else { sortBy = keys[i]; sortDown = false; } setRows(rows()); return true; }
				return true;
			}
			int i = (int) ((my - y - HEAD - 1 + scroll) / ROW);
			if (i < 0 || i >= list.size()) return true;
			Trainers.Trainer t = list.get(i);
			int ry = y + HEAD + 1 - (int) scroll + i * ROW;
			if (my >= ry + 2 && my < ry + 16) {
				if (Trainers.editable(t) && mx >= c[5] && mx < c[5] + 34) { client.setScreen(new TrainerEditScreen(LobbyScreen.this, t.id)); return true; }
				if (mx >= c[5] + 38 && mx < c[5] + 56) { deleteBot(t); return true; }
			}
			boolean dbl = t.id.equals(selected.id) && System.currentTimeMillis() - lastClick < 350;
			lastClick = System.currentTimeMillis();
			selected = t;
			Config.get().opponent = t.id;
			Config.save();
			if (dbl) step = 2;
			rebuild();
			return true;
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			int max = Math.max(0, list.size() * ROW - (h - HEAD - 2));
			scroll = Math.max(0, Math.min(max, scroll - amount * ROW * 2));
			return true;
		}

		@Override public boolean interactive() { return true; }

		@Override
		public String tooltipAt(double mx, double my) {
			int[] c = cols();
			if (my < y + HEAD) return mx < c[4] ? "Click to sort" : null;
			int i = (int) ((my - y - HEAD - 1 + scroll) / ROW);
			if (i < 0 || i >= list.size()) return null;
			if (mx >= c[5]) return mx >= c[5] + 38 ? "Delete " + list.get(i).name : "Edit name, level, theme and team";
			return "Click to choose · double click: next step";
		}
	}

	static int levelColor(Trainers.Level l) {
		if (l == null) return Theme.TEXT_MUTED;
		return switch (l) { case EASY -> Theme.GOOD; case MEDIUM -> Theme.ACCENT_LIGHT; case HARD -> Theme.CONFLICT; case EXPERT -> Theme.DANGER; case MASTER -> Theme.WHITE; };
	}

	// ---- step 2: your team ---------------------------------------------------------------------------------------

	private void buildTeam(int y) {
		int bottom = bottom();
		root.add(new Panel.Text(Rules.byName(Config.get().rules).random ? "Random battle is on: both sides get a random team (your choice here is not used)"
			: "Which team do you take against " + selected.name + "?", Theme.WHITE)).bounds(M, y, width - 2 * M, 12);
		y += 18;
		List<String> names = Teams.names();
		Rules rules = Rules.byName(Config.get().rules);
		int cols = width >= 520 ? 3 : 2, gap = 6;
		int cw = (width - 2 * M - gap * (cols - 1)) / cols, ch = 52;
		int maxRows = Math.max(1, (bottom - 24 - y) / (ch + gap));
		int i = 0;
		String cur = myTeamName();
		List<String> ordered = new ArrayList<>();
		for (List<String> l : Teams.byFolder().values()) ordered.addAll(l);   // folder by folder
		for (String n : ordered) {
			if (i >= maxRows * cols - 1) break;
			List<TeamSet> team = Teams.load(n);
			List<String> errs = rules.check(team, Data.get());
			String note = (Teams.folder(n).isEmpty() ? "" : Teams.folder(n) + " · ") + (errs.isEmpty() ? team.size() + " Pokemon · fits " + rules.name : errs.get(0));
			root.add(new TeamCard(n, team, note, !errs.isEmpty(), n.equals(cur), () -> { Config.get().team = n; Config.save(); rebuild(); }))
				.bounds(M + (i % cols) * (cw + gap), y + (i / cols) * (ch + gap), cw, ch);
			i++;
		}
		int ax = M + (i % cols) * (cw + gap), ay = y + (i / cols) * (ch + gap);
		root.add(new AddCard(() -> newPreset(ax, ay + ch))).bounds(ax, ay, cw, ch);

		root.add(new Button("Back", () -> { step = 1; rebuild(); }).withIcon(Icon.ARROW_LEFT)).bounds(M, bottom - 18, Gfx.width("Back") + 26, 18);
		int nxw = Gfx.width("Next: rules") + 30;
		Button next = root.add(new Button("Next: rules", () -> { if (canGo(3)) { step = 3; rebuild(); } }).style(Button.Style.ACCENT).withIcon(Icon.ARROW_RIGHT));
		next.enabledWhen(() -> !myTeamName().isEmpty());
		next.bounds(width - M - nxw, bottom - 18, nxw, 18);
		int ew = Gfx.width("Edit team") + 26;
		root.add(new Button("Edit team", () -> client.setScreen(new TeamBuilderScreen(this, myTeamName()))).withIcon(Icon.EDIT))
			.bounds(width - M - nxw - 4 - ew, bottom - 18, ew, 18);
	}

	private void newPreset(int x, int y) {
		Menu m = new Menu(x, y);
		m.item("Build a new team", "team builder", () -> client.setScreen(new TeamBuilderScreen(this, "")));
		m.item("Paste Showdown text", "from the clipboard", () -> {
			List<TeamSet> t = TeamSet.parse(client.keyboard.getClipboard());
			if (t.isEmpty()) { openPopup(Dialogs.message("Paste team", "The clipboard holds no Showdown team text.")); return; }
			openPopup(Dialogs.prompt(this, "New team preset", "Name of the team", Teams.freeName("Pasted team"), "Save", n -> {
				String name = Teams.freeName(n.isBlank() ? "Pasted team" : n.trim());
				Teams.save(name, t);
				Config.get().team = name;
				Config.save();
				rebuild();
			}));
		});
		List<TeamSet> theirs = opponentTeam();
		if (!theirs.isEmpty() && selected.kind != Trainers.Kind.MINE)
			m.item("Copy " + selected.name + "'s team", "as your own preset", () -> {
				String name = Teams.freeName(selected.name + "'s team");
				Teams.save(name, theirs);
				Config.get().team = name;
				Config.save();
				rebuild();
			});
		openPopup(m);
	}

	/** One saved team: name, the six portraits, whether it fits the rules; hover lists all six with item and moves. */
	static final class TeamCard extends Comp {
		final String name, note;
		final List<TeamSet> team;
		final boolean bad, sel;
		final Runnable action;
		TeamCard(String name, List<TeamSet> team, String note, boolean bad, boolean sel, Runnable action) {
			this.name = name; this.team = team; this.note = note; this.bad = bad; this.sel = sel; this.action = action;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean hov = over(mx, my);
			Gfx.box(g, x, y, w, h, sel ? Theme.SELECTED : hov ? Theme.ROW_HOVER : Theme.PANEL, sel ? Theme.ACCENT : Theme.PANEL_BORDER);
			Gfx.text(g, Gfx.trim(name, w - 12), x + 6, y + 5, Theme.WHITE);
			int ps = 18;
			for (int i = 0; i < team.size() && i < 6; i++) {
				TeamSet s = team.get(i);
				int px = x + 6 + i * (ps + 3);
				Gfx.box(g, px, y + 16, ps, ps, Theme.INPUT_BG, Theme.PANEL_BORDER);
				if (Config.get().models) Models.portrait(g, "card", s.species, Models.look(s), px + 1, y + 17, ps - 2, false);
			}
			Gfx.text(g, Gfx.trim(note, w - 12), x + 6, y + h - 12, bad ? Theme.CONFLICT : Theme.TEXT_MUTED);
		}

		@Override public boolean click(double mx, double my, int b) { if (b != 0) return false; action.run(); return true; }
		@Override public boolean interactive() { return true; }

		@Override
		public String tooltipAt(double mx, double my) {
			StringBuilder sb = new StringBuilder(name.toUpperCase(Locale.ROOT));
			for (TeamSet s : team) {
				sb.append("\n").append(s.species).append(s.item == null || s.item.isEmpty() ? "" : " @ " + s.item);
				List<String> mv = new ArrayList<>();
				for (String m : s.moves) if (m != null && !m.isEmpty()) mv.add(m);
				if (!mv.isEmpty()) sb.append("\n   ").append(String.join(", ", mv));
			}
			return sb.toString();
		}
	}

	static final class AddCard extends Comp {
		final Runnable action;
		AddCard(Runnable action) { this.action = action; }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean hov = over(mx, my);
			Gfx.box(g, x, y, w, h, hov ? Theme.ROW_HOVER : Theme.PANEL_LIGHT, hov ? Theme.ACCENT : Theme.PANEL_BORDER);
			Gfx.icon(g, Icon.PLUS, x + w / 2 - 6, y + 8, 12, Theme.TEXT, Theme.ACCENT);
			Gfx.textCentered(g, "New team preset", x + w / 2, y + 24, Theme.TEXT);
			Gfx.textCentered(g, Gfx.trim("build, paste or copy a trainer's team", w - 8), x + w / 2, y + 36, Theme.TEXT_MUTED);
		}
		@Override public boolean click(double mx, double my, int b) { if (b != 0) return false; action.run(); return true; }
		@Override public boolean interactive() { return true; }
	}

	// ---- step 3: rules and match ---------------------------------------------------------------------------------

	private void buildRules(int y) {
		Config c = Config.get();
		int bottom = bottom(), ph = bottom - y - 24;
		int sumW = Math.min(170, width / 4), pw = (width - 2 * M - sumW - 2 * M) / 2;
		int x1 = M, x2 = M + pw + M, x3 = x2 + pw + M;

		panel("Rules", x1, y, pw, ph);
		int ry = y + 22;
		Rules rules = Rules.byName(c.rules);
		for (Rules r : Rules.PRESETS) {
			Button b = root.add(new Button(r.name, () -> { c.rules = r.name; Config.save(); rebuild(); }));
			b.activeWhen(() -> c.rules.equals(r.name));
			b.tip(r.description);
			b.bounds(x1 + 8, ry, pw - 16, 16);
			ry += 18;
		}
		ry += 4;
		root.add(new Dialogs.Label(rules.description, pw - 16)).bounds(x1 + 8, ry, pw - 16, Math.max(10, y + ph - ry - 4));

		panel("Match", x2, y, pw, ph);
		ry = y + 22;
		int hw = (pw - 16 - 4) / 3;
		Button single = root.add(new Button("Single", () -> { c.bestOf3 = false; Config.save(); }));
		single.activeWhen(() -> !c.bestOf3);
		single.tip("One battle");
		single.bounds(x2 + 8, ry, hw, 16);
		Button bo3 = root.add(new Button("Best of 3", () -> { c.bestOf3 = true; Config.save(); }));
		bo3.activeWhen(() -> c.bestOf3);
		bo3.tip("First to two wins, same teams");
		bo3.bounds(x2 + 10 + hw, ry, hw, 16);
		Button gauntlet = root.add(new Button("Gauntlet", this::startGauntlet).withIcon(Icon.STAR));
		gauntlet.enabledWhen(() -> Data.get().loaded() && !myTeamName().isEmpty());
		Records.Stats rec = Records.get();
		gauntlet.tip("Starts now: all " + Series.gauntlet().queue.size() + " trainers in a row, easiest first. One loss ends the run."
			+ (rec.gauntletRuns > 0 ? "\nBest run: " + rec.gauntletBest + " trainers beaten" : ""));
		gauntlet.bounds(x2 + 12 + 2 * hw, ry, pw - 16 - 4 - 2 * hw, 16);
		ry += 22;
		root.add(new Panel.Text("Difficulty" + (selected.level != null ? " (fixed for " + selected.name + ")" : ""), Theme.TEXT_DIM)).bounds(x2 + 8, ry, pw - 16, 10);
		ry += 12;
		int segW = (pw - 16) / Trainers.Level.values().length;
		for (Trainers.Level lv : Trainers.Level.values()) {
			int i = lv.ordinal();
			Button b = root.add(new Button(lv.label, () -> { if (selected.level == null) { freeLevel = lv; rebuild(); } }));
			b.activeWhen(() -> level() == lv);
			b.enabledWhen(() -> selected.level == null || selected.level == lv);
			b.bounds(x2 + 8 + i * segW, ry, segW - (i == Trainers.Level.values().length - 1 ? 0 : 2), 16);
		}
		ry += 22;
		Slider think = root.add(new Slider("Think time", 1, 10, 1, () -> c.thinkMs / 1000.0, v -> c.thinkMs = (int) Math.round(v) * 1000));
		think.fmt(v -> (int) Math.round(v) + " s");
		think.onRelease = Config::save;
		think.tip("Time the opponent may think per turn\nMore time = stronger on Hard, Expert and Master\nMaster guesses your move or switch and answers it");
		think.bounds(x2 + 8, ry, pw - 16, 16);
		ry += 22;
		root.add(new Panel.Text("OPPONENT SEES", Theme.TEXT_MUTED)).bounds(x2 + 8, ry, pw - 16, 10);
		ry += 12;
		root.add(new Switch("Your team (preview)", () -> c.seesTeam, v -> { c.seesTeam = v; Config.save(); })).bounds(x2 + 4, ry, pw - 8, 18);
		root.add(new Switch("Your moves", () -> c.seesMoves, v -> { c.seesMoves = v; Config.save(); })).bounds(x2 + 4, ry + 19, pw - 8, 18);
		root.add(new Switch("Items & abilities", () -> c.seesItems, v -> { c.seesItems = v; Config.save(); })).bounds(x2 + 4, ry + 38, pw - 8, 18);
		root.add(new Switch("Stats, IVs & EVs", () -> c.seesStats, v -> { c.seesStats = v; Config.save(); })
			.desc("Hidden parts are guessed from Delta ranked usage, like a strong player would")).bounds(x2 + 4, ry + 57, pw - 8, 18);

		panel("Summary", x3, y, sumW, ph);
		ry = y + 22;
		int[] wl = Records.get().trainers.getOrDefault(selected.id, new int[2]);
		String[][] kv = {{"Opponent", selected.name}, {"Level", level().label}, {"Your team", myTeamName().isEmpty() ? "none" : myTeamName()},
			{"Rules", rules.name}, {"Match", c.bestOf3 ? "Best of 3" : "Single"}, {"Record", wl[0] + " - " + wl[1]}};
		for (String[] r : kv) {
			root.add(new Panel.Text(r[0], Theme.TEXT_MUTED)).bounds(x3 + 8, ry, 60, 10);
			root.add(new Panel.Text(r[1], Theme.TEXT)).bounds(x3 + 70, ry, sumW - 78, 10);
			ry += 13;
		}

		root.add(new Button("Back", () -> { step = 2; rebuild(); }).withIcon(Icon.ARROW_LEFT)).bounds(M, bottom - 18, Gfx.width("Back") + 26, 18);
		int startW = Gfx.width("Start battle") + 30;
		Button start = root.add(new Button("Start battle", this::startBattle).style(Button.Style.ACCENT).withIcon(Icon.PLAY));
		start.enabledWhen(() -> Data.get().loaded() && (!myTeamName().isEmpty() || Rules.byName(Config.get().rules).random) && !rolling);
		start.tip("[Enter]");
		start.bounds(width - M - startW, bottom - 18, startW, 18);
	}

	@Override
	protected boolean onKey(int key, int scan, int mods) {
		if ((key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) && !hasPopup()) {
			if (step < 3) { if (canGo(step + 1)) { step++; rebuild(); } }
			else startBattle();
			return true;
		}
		return super.onKey(key, scan, mods);
	}

	@Override
	protected void onEscape() {
		if (step > 1) { step--; problem = ""; rebuild(); return; }
		super.onEscape();
	}

	private Trainers.Level level() { return selected.level != null ? selected.level : freeLevel; }

	private String myTeamName() {
		List<String> names = Teams.names();
		String t = Config.get().team;
		return names.contains(t) ? t : names.isEmpty() ? "" : names.get(0);
	}

	@Override
	protected void renderContent(DrawContext g, int mx, int my, float delta) {
		if (!problem.isEmpty()) Gfx.textCentered(g, Gfx.trim(problem, width / 2), width / 2, bottom() - 13, Theme.CONFLICT);
	}

	@Override
	protected String status() {
		Data d = Data.get();
		if (!d.loaded()) return d.status();
		return switch (step) {
			case 1 -> "Click a column to sort · double click a trainer for the next step · Edit / Delete per trainer";
			case 2 -> "Hover a team to see all six with item and moves · Enter: next";
			default -> "Enter: start · Esc: one step back";
		};
	}

	@Override
	public void tick() {
		super.tick();
		if (step == 1 && ticks % 40 == 7 && Trainers.refreshArchetypes(Data.get(), Rules.RANKED) && !hasPopup()) rebuild();
		if (step == 1 && ++ticks % 20 == 0 && (!Data.get().loaded() || !TEAMS.containsKey(selected.id)) && !hasPopup() && !building) rebuild();
	}

	/** Step boxes on top; click goes back (or on when the earlier steps are done). */
	static final class Steps extends Comp {
		final String[] names;
		final int now;
		final java.util.function.IntConsumer go;
		Steps(String[] names, int now, java.util.function.IntConsumer go) { this.names = names; this.now = now; this.go = go; }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int gap = 6, sw = (w - gap * (names.length - 1)) / names.length;
			for (int i = 0; i < names.length; i++) {
				int sx = x + i * (sw + gap), n = i + 1;
				boolean cur = n == now, done = n < now, hov = mx >= sx && mx < sx + sw && my >= y && my < y + h;
				Gfx.box(g, sx, y, sw, h, cur ? Theme.SELECTED : hov ? Theme.ROW_HOVER : Theme.PANEL, cur ? Theme.ACCENT : Theme.PANEL_BORDER);
				Gfx.fill(g, sx + 4, y + 3, 12, 12, done ? Theme.GOOD : cur ? Theme.ACCENT : Theme.PANEL_LIGHT);
				if (done) Gfx.icon(g, Icon.CHECK, sx + 4, y + 3, 12, Theme.BG, Theme.BG);
				else Gfx.textCentered(g, String.valueOf(n), sx + 10, y + 5, cur ? Theme.WHITE : Theme.TEXT_MUTED);
				Gfx.text(g, Gfx.trim(names[i], sw - 26), sx + 22, y + 5, cur || done ? Theme.WHITE : Theme.TEXT_MUTED);
			}
		}

		@Override
		public boolean click(double mx, double my, int b) {
			int gap = 6, sw = (w - gap * (names.length - 1)) / names.length;
			int i = (int) ((mx - x) / (sw + gap));
			if (i >= 0 && i < names.length) go.accept(i + 1);
			return true;
		}

		@Override public boolean interactive() { return true; }
	}

	// ---- teams of the opponents (shared with the battle screen for series) ---------------------------------------

	/** Seed of the team on screen per opponent (trainers start with their own fixed seed, "New team" rolls). */
	private static final Map<String, Long> SEEDS = new HashMap<>();
	private boolean building;
	private int waited;

	private List<TeamSet> opponentTeam() {
		Data d = Data.get();
		if (!d.loaded()) return List.of();
		List<TeamSet> t = TEAMS.get(selected.id);
		if (t != null) return t;
		if (selected.kind == Trainers.Kind.MINE) {
			if (mirrorTeam.isEmpty()) return List.of();
			t = Teams.load(mirrorTeam);
			TEAMS.put(selected.id, t);
			return t;
		}
		if (selected.kind == Trainers.Kind.TRAINER && !usesRolled(selected)) {
			t = Trainers.signature(selected.id);
			if (!t.isEmpty()) { TEAMS.put(selected.id, t); return t; }
		}
		if (selected.kind == Trainers.Kind.TRAINER && !SEEDS.containsKey(selected.id) && !rolledEachTime(selected)) {
			t = loadSaved(fileId(selected.id, d));
			if (!t.isEmpty()) { TEAMS.put(selected.id, t); return t; }
		}
		long seed = SEEDS.computeIfAbsent(selected.id, k -> selected.seed != 0 && !rolledEachTime(selected) ? selected.seed : new Random().nextLong());
		build(seed);
		return List.of();
	}

	private static boolean rolledEachTime(Trainers.Trainer t) {
		Opponents.Def d = Opponents.def(t.id);
		return d != null && d.rolled;
	}

	private void build(long seed) {
		if (building) return;
		building = true;
		Data d = Data.get();
		Trainers.Trainer tr = selected;
		Rules rules = Rules.byName(Config.get().rules);
		boolean patient = waited < 8;   // wait up to ~8 s for the ranked pages, then build without them
		TeamGen.build(seed, tr.kind, tr.topUsage, level(), rules, d, patient).whenComplete((t, err) -> client.execute(() -> {
			building = false;
			if (err != null) PoxBattle.LOG.warn("PoxBattle: team failed", err);
			if (t == null || t.size() < 6) {
				waited++;
				if (err != null || (t != null && !patient)) TEAMS.put(tr.id, t == null || t.isEmpty() ? Trainers.fallback(level()) : t);
				return;
			}
			waited = 0;
			TEAMS.put(tr.id, t);
			if (tr.kind == Trainers.Kind.TRAINER && !rolledEachTime(tr)) saveTeam(fileId(tr.id, d), t);
			if (!hasPopup()) rebuild();
		}));
	}

	private static String fileId(String id, Data d) { return d.ranked.index.isEmpty() ? id + ".offline" : id; }

	/** A named trainer with an own team plays a rolled ranked team only after "New team". */
	static boolean usesRolled(Trainers.Trainer t) {
		return Trainers.signature(t.id).isEmpty() || Config.get().rolledTrainers.contains(t.id);
	}

	private void newTeam() {
		if (selected.kind == Trainers.Kind.MINE) return;
		if (selected.kind == Trainers.Kind.TRAINER && Config.get().rolledTrainers.add(selected.id)) Config.save();
		TEAMS.remove(selected.id);
		SEEDS.put(selected.id, new Random().nextLong());
		waited = 0;
		opponentTeam();
	}

	private static Path trainerFile(String id) { return PoxBattle.dir().resolve("trainers").resolve(id + ".txt"); }

	private static List<TeamSet> loadSaved(String id) {
		try {
			Path f = trainerFile(id);
			if (!Files.exists(f)) return new ArrayList<>();
			String text = Files.readString(f);
			for (Trainers.Level l : Trainers.Level.values()) if (TeamSet.format(Trainers.fallback(l)).equals(text)) return new ArrayList<>();
			return TeamSet.parse(text);
		}
		catch (Exception e) { return new ArrayList<>(); }
	}

	private static void saveTeam(String id, List<TeamSet> t) {
		try { Files.createDirectories(trainerFile(id).getParent()); Files.writeString(trainerFile(id), TeamSet.format(t)); }
		catch (Exception ignored) {}
	}

	private boolean rolling;

	private void startBattle() {
		Config c = Config.get();
		Rules rules = Rules.byName(c.rules);
		if (rules.random) { startRandom(rules); return; }
		List<TeamSet> mine = myTeamChecked(rules);
		if (mine == null) return;
		List<TeamSet> theirs = opponentTeam();
		if (theirs.isEmpty()) { problem = "The opponent has no team yet"; return; }
		problem = "";
		BattleSession s = new BattleSession(selected, level(), rules, mine, theirs);
		if (c.bestOf3) s.series = Series.bestOf3();
		if (rolledEachTime(selected)) forget(selected.id);   // a new team next time
		client.setScreen(new BattleScreen(this, s));
		s.start();
	}

	/** Random battle: a random team of ranked sets for both sides, then the battle. */
	private void startRandom(Rules rules) {
		if (rolling) return;
		rolling = true;
		problem = "Building two random teams...";
		Data d = Data.get();
		Random rnd = new Random();
		Trainers.Trainer tr = selected;
		Trainers.Level lv = level();
		TeamGen.build(rnd.nextLong(), Trainers.Kind.RANDOM, 80, Trainers.Level.HARD, Rules.RANKED, d, false)
			.thenCombine(TeamGen.build(rnd.nextLong(), Trainers.Kind.RANDOM, 80, lv, Rules.RANKED, d, false), (a, b) -> new Object[]{a, b})
			.whenComplete((r, err) -> client.execute(() -> {
				rolling = false;
				@SuppressWarnings("unchecked") List<TeamSet> mine = r == null ? null : (List<TeamSet>) r[0];
				@SuppressWarnings("unchecked") List<TeamSet> theirs = r == null ? null : (List<TeamSet>) r[1];
				if (mine == null || theirs == null || mine.isEmpty() || theirs.isEmpty()) { problem = "Could not build random teams (no ranked data?)"; return; }
				problem = "";
				BattleSession s = new BattleSession(tr, lv, rules, mine, theirs);
				if (Config.get().bestOf3) s.series = Series.bestOf3();
				client.setScreen(new BattleScreen(this, s));
				s.start();
			}));
	}

	private List<TeamSet> myTeamChecked(Rules rules) {
		List<TeamSet> mine = Teams.load(myTeamName());
		List<String> errs = rules.check(mine, Data.get());
		if (!errs.isEmpty()) { problem = "Your team: " + errs.get(0); return null; }
		return mine;
	}

	private void startGauntlet() {
		Rules rules = Rules.byName(Config.get().rules);
		List<TeamSet> mine = myTeamChecked(rules);
		if (mine == null) return;
		Series series = Series.gauntlet();
		if (series.current() == null) { problem = "No trainers with a level for a gauntlet"; return; }
		problem = "Building " + series.current().name + "'s team...";
		startInSeries(client, this, series, series.current(), rules, mine, err -> problem = err);
	}

	/** Starts the next battle of a series against trainer t (its team is built first when needed). */
	static void startInSeries(net.minecraft.client.MinecraftClient mc, Screen back, Series series, Trainers.Trainer t, Rules rules,
	                          List<TeamSet> mine, java.util.function.Consumer<String> onError) {
		teamFor(t, rules, theirs -> {
			if (theirs.isEmpty()) { onError.accept("No team for " + t.name); return; }
			BattleSession s = new BattleSession(t, t.level != null ? t.level : Trainers.Level.HARD, rules, mine, theirs);
			s.series = series;
			mc.setScreen(new BattleScreen(back, s));
			s.start();
		});
	}

	/** A named trainer's team (shown / saved one, else built now); the callback runs on the client thread. */
	static void teamFor(Trainers.Trainer t, Rules rules, java.util.function.Consumer<List<TeamSet>> done) {
		net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
		Data d = Data.get();
		List<TeamSet> have = TEAMS.get(t.id);
		if (have == null && !usesRolled(t)) have = Trainers.signature(t.id);
		if ((have == null || have.isEmpty()) && !SEEDS.containsKey(t.id) && !rolledEachTime(t)) {
			List<TeamSet> saved = loadSaved(fileId(t.id, d));
			if (!saved.isEmpty()) have = saved;
		}
		if (have != null && !have.isEmpty()) { done.accept(have); return; }
		Trainers.Level lv = t.level != null ? t.level : Trainers.Level.HARD;
		TeamGen.build(t.seed != 0 && !rolledEachTime(t) ? t.seed : new Random().nextLong(), t.kind, t.topUsage, lv, rules, d, false).whenComplete((team, err) -> mc.execute(() -> {
			List<TeamSet> got = team == null || team.isEmpty() ? Trainers.fallback(lv) : team;
			if (team != null && team.size() >= 6 && !rolledEachTime(t)) { TEAMS.put(t.id, team); saveTeam(fileId(t.id, d), team); }
			done.accept(got);
		}));
	}

	/** Row of up to six Pokemon: model, name, types and tier. */
	static final class TeamStrip extends Comp {
		final List<TeamSet> team;
		TeamStrip(List<TeamSet> team) { this.team = team; }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			if (team.isEmpty()) { Gfx.text(g, Data.get().loaded() ? "Building the team..." : "Loading...", x, y + 4, Theme.TEXT_MUTED); return; }
			int cw = w / 6;
			for (int i = 0; i < team.size() && i < 6; i++) {
				TeamSet s = team.get(i);
				int cx = x + i * cw;
				Gfx.box(g, cx, y, cw - 4, h, Theme.INPUT_BG, Theme.PANEL_BORDER);
				Data.Species sp = Data.get().speciesById.get(Data.toId(s.species));
				int textH = h >= 70 ? 34 : 24;
				int top = y + 2;
				if (Config.get().models && h - textH >= 24) {
					g.enableScissor(cx + 1, y + 1, cx + cw - 5, y + h - textH);
					Models.drawFit(g, "strip", s.species, Set.of(), cx + 2, top, cw - 8, h - textH - 2, 0.9f, 35);
					g.disableScissor();
					top = y + h - textH;
				} else if (Config.get().models && h >= 30) {
					Models.portrait(g, "strip", s.species, Set.of(), cx + 2, y + (h - 20) / 2, 20, false);
					Gfx.text(g, Gfx.trim(s.species, cw - 34), cx + 26, y + h / 2 - 8, TeamSet.isSpecial(sp) ? Theme.ACCENT_LIGHT : Theme.TEXT);
					if (sp != null) Gfx.text(g, Gfx.trim(String.join("/", sp.types()), cw - 34), cx + 26, y + h / 2 + 2, Theme.TEXT_MUTED);
					continue;
				}
				Gfx.text(g, Gfx.trim(s.species, cw - 10), cx + 4, top + 2, TeamSet.isSpecial(sp) ? Theme.ACCENT_LIGHT : Theme.TEXT);
				if (sp != null) {
					if (h >= 70) TypeChips.draw(g, sp.types(), cx + 4, top + 12, TypeChips.width(sp.types(), false) > cw - 12);
					else Gfx.text(g, Gfx.trim(String.join("/", sp.types()), cw - 50), cx + 4, top + 12, Theme.TEXT_MUTED);
				}
				String tier = Data.get().tiers.tier(s.species);
				if (!tier.isEmpty() && h > 28) Gfx.textRight(g, "Tier " + tier, cx + cw - 8, top + (h >= 70 ? 24 : 12), Theme.TEXT_MUTED);
			}
		}

		@Override
		public String tooltipAt(double mx, double my) {
			if (team.isEmpty()) return null;
			int i = (int) ((mx - x) / (w / 6.0));
			if (i < 0 || i >= team.size()) return null;
			TeamSet s = team.get(i);
			String tier = Data.get().tiers.tier(s.species);
			return s.species + (tier.isEmpty() ? "" : "\nTier " + tier) + "\nMoves, items and stats stay hidden until the battle shows them";
		}
	}
}
