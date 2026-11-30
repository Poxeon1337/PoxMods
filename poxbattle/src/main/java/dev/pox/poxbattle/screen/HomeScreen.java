package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.List;

/**
 * Start window: the way into the battles first, the tools, and every dex as its own button (so you see at once
 * which dexes there are). Practice and test tool, not a ranking: only wins and losses are shown.
 */
public class HomeScreen extends PbScreen {
	public HomeScreen(Screen parent) { super("PoxBattle", parent); }

	@Override
	protected void build() {
		int cx = width / 2;
		int big = height >= 300 ? 3 : 2;
		int y = Math.max(10, height / 2 - 150);
		root.add(new Title("PoxBattle", big)).bounds(cx - Gfx.width("PoxBattle") * big / 2, y, Gfx.width("PoxBattle") * big, 8 * big);
		y += 8 * big + 6;
		Records.Stats st = Records.get();
		String line = "Practice battles, team building and tests" + (st.wins + st.losses > 0 ? " · " + st.wins + " wins · " + st.losses + " losses" : "");
		root.add(new Centered(line, Theme.TEXT_DIM)).bounds(M, y, width - 2 * M, 10);
		y += 18;

		// Battle in the middle, the daily challenge and the tournament beside it
		int sideW = Math.min(120, (width - 2 * M - 160) / 2 - 6);
		int bw = Math.min(200, width - 2 * M - 2 * (sideW + 6)), bh = 36;
		// light / dark, one click
		Button mode = root.add(new Button(Theme.light() ? Icon.MOON : Icon.SUN, () -> {
			Config c = Config.get();
			c.light = !c.light;
			Theme.apply(c.light);
			Config.save();
			rebuild();
		}));
		mode.tip(Theme.light() ? "Switch to dark mode" : "Switch to light mode");
		mode.bounds(width - M - 20, M, 20, 20);
		Button battle = root.add(new Button("Battle", () -> client.setScreen(new LobbyScreen(this))).style(Button.Style.ACCENT).withIcon(Icon.PLAY));
		battle.tip("Choose an opponent, your team and the rules  [Enter]");
		battle.bounds(cx - bw / 2, y, bw, bh);
		long today = Daily.today();
		Trainers.Trainer dt = Daily.trainer(today);
		int streak = Records.dailyStreakNow(today);
		String dsub = Daily.doneToday() ? "done today · streak " + streak : "vs " + dt.name + (streak > 0 ? " · streak " + streak : "");
		root.add(new Card("Daily challenge", dsub, Daily.doneToday() ? Theme.GOOD : Theme.ACCENT_LIGHT, this::startDaily)
			.tip("Every day one opponent and two random teams of Delta ranked sets, the same for everyone.\nToday: " + dt.name + " (" + dt.level.label + ")"
				+ "\nWin on days in a row for a streak (best " + Records.get().dailyBest + ")")).bounds(cx - bw / 2 - 6 - sideW, y, sideW, bh);
		Tournament tour = Tournament.get();
		String tsub = tour == null ? "8 trainers · Best of 3" : tour.champion() != null ? "finished" : tour.youAreOut() ? "you are out" : tour.yourMatch() == null ? "8 trainers"
			: Tournament.roundName(tour.yourMatch()[0]).toLowerCase(java.util.Locale.ROOT);
		root.add(new Card("Tournament", tsub, Theme.ACCENT_LIGHT, () -> client.setScreen(new TournamentScreen(this)))
			.tip("Knock-out of 8: you and seven trainers, Best of 3, a cup badge for the winner")).bounds(cx + bw / 2 + 6, y, sideW, bh);
		y += bh + 8;

		// --- tools: one tile each, name and what it is for
		String[][] tools = {
			{"Team builder", "your teams", "Build and save your teams"},
			{"Damage calc", "one hit, exact", "Two sets against each other"},
			{"Team analysis", "types, threats", "Type matchups, speed and threats of your selected team"},
			{"Type chart", "who hits whom", "All types against each other, and what a Pokemon is weak to"},
			{"Stat ranking", "Speed, Attack", "Ranked Pokemon sorted by Speed, Attack ... with your team marked"},
			{"Matchups", "vs the top 30", "Your selected team one-on-one against the 30 most used ranked Pokemon"},
			{"Missing piece", "what is missing", "Which Pokemon would close the gaps of your selected team"},
			{"Compare", "team vs team", "Two of your teams side by side, and ten battles of one against the other"},
			{"Simulation", "auto battles", "Your team plays 10 - 50 battles against a trainer by itself: win rate, who faints first, unused moves"},
			{"Scenarios", "endgames", "Late positions of a battle that you take over - each one checked to be winnable"},
			{"Tier list", "tiers and bans", "Every Pokemon by tier, and which ones are banned"}};
		Runnable[] ta = {
			() -> client.setScreen(new TeamBuilderScreen(this, Config.get().team)),
			() -> client.setScreen(new CalcScreen(this)),
			this::openAnalysis,
			() -> client.setScreen(new TypeChartScreen(this)),
			() -> client.setScreen(new StatListScreen(this)),
			() -> withTeam((n, t) -> client.setScreen(new MatchupScreen(this, n, t))),
			() -> withTeam((n, t) -> client.setScreen(new GapScreen(this, n, t))),
			() -> client.setScreen(new CompareScreen(this)),
			() -> client.setScreen(new SimScreen(this)),
			() -> client.setScreen(new ScenarioScreen(this)),
			() -> client.setScreen(new TierListScreen(this))};
		int dw = Math.min(width - 2 * M, 560);
		int dx = cx - dw / 2;
		root.add(new Hdr("TOOLS")).bounds(dx, y, dw, 10);
		y += 14;
		int cols = 6, tcw = (dw - 4 * (cols - 1)) / cols, th = 24;
		int gap = 6;
		for (int i = 0; i < tools.length; i++)
			root.add(new Card(tools[i][0], tools[i][1], Theme.WHITE, ta[i]).plain().tip(tools[i][2])).bounds(dx + (i % cols) * (tcw + 4), y + (i / cols) * (th + 4), tcw, th);
		y += 2 * (th + 4) + 6;

		// --- dexes, one button each
		root.add(new Hdr("DEXES")).bounds(dx, y, dw, 10);
		y += 14;
		String[][] dex = {
			{"Pokedex", "every Pokemon"}, {"MoveDex", "every move"}, {"AbilityDex", "every ability"},
			{"ItemDex", "items, stones"}, {"PlushDex", "plushies"}};
		Icon[] di = {Icon.DEX_MON, Icon.DEX_MOVE, Icon.DEX_ABILITY, Icon.DEX_ITEM, Icon.DEX_PLUSH};
		Runnable[] da = {
			() -> client.setScreen(new PokedexScreen(this)),
			() -> client.setScreen(new MoveDexScreen(this, "")),
			() -> client.setScreen(new InfoDexScreen(this, InfoDexScreen.Kind.ABILITY, "")),
			() -> client.setScreen(new InfoDexScreen(this, InfoDexScreen.Kind.ITEM, "")),
			() -> client.setScreen(new PlushDexScreen(this))};
		int[] dc = {0xFFD23B36, 0xFF3F7FE0, 0xFF3F8F3A, 0xFFB07A10, 0xFFC0528F};
		int cw = (dw - gap * 4) / 5, ch = Math.max(40, Math.min(64, bottom() - y - 30));
		for (int i = 0; i < 5; i++)
			root.add(new DexCard(dex[i][0], dex[i][1], di[i], da[i], dc[i])).bounds(dx + i * (cw + gap), y, cw, ch);
		y += ch + 10;

		// new or changed skins / plushies since the last look: a button to all of them
		int fresh = Textures.freshCount();
		if (fresh > 0) {
			// the list is a history; the number is what came since it was last opened
			int unseen = Textures.unseenCount();
			String lab = unseen > 0 ? "New textures (" + unseen + ")" : "New textures";
			int nw = Gfx.width(lab) + 30;
			Button nt = new Button(lab, () -> client.setScreen(new NewTexturesScreen(this))).withIcon(Icon.STAR);
			if (unseen > 0) nt.style(Button.Style.ACCENT);
			root.add(nt.tip(unseen > 0 ? Textures.summary() + " since you last looked" : "New and changed skins and plushies of the last " + Textures.KEEP_DAYS + " days, with the date"))
				.bounds(width - M - 24 - nw, M, nw, 18);
		}
		// the ranked usage moved (new season, or a week later): a button to what went up and down
		int moved = UsageNews.changes(Data.get()).size();
		if (moved > 0) {
			String lab = "Usage changes (" + moved + ")";
			int nw = Gfx.width(lab) + 30;
			root.add(new Button(lab, () -> client.setScreen(new UsageNewsScreen(this))).style(Button.Style.ACCENT).withIcon(Icon.LIST)
				.tip("Ranked usage since " + UsageNews.since() + ": who went up, who went down, who is new")).bounds(width - M - 24 - nw, M + (fresh > 0 ? 22 : 0), nw, 18);
		}
		String[] more = {"Stats", "Replays", "Settings"};
		Icon[] mi = {Icon.STAR, Icon.PLAY, Icon.GEAR};
		Runnable[] ma = {
			() -> client.setScreen(new RecordsScreen(this)),
			() -> client.setScreen(new RecordsScreen(this, true)),
			() -> client.setScreen(new SettingsScreen(this))};
		String[] mt = {"Wins and losses per trainer", "Saved battles to watch again", "Data, interface, animations, trainers"};
		row(more, mi, ma, mt, Math.min(y, bottom() - 18), 16);
	}

	private void row(String[] labels, Icon[] icons, Runnable[] actions, String[] tips, int y, int h) {
		int gap = 6, total = -gap;
		int[] ws = new int[labels.length];
		for (int i = 0; i < labels.length; i++) { ws[i] = Gfx.width(labels[i]) + 30; total += ws[i] + gap; }
		int x = width / 2 - total / 2;
		for (int i = 0; i < labels.length; i++) {
			root.add(new Button(labels[i], actions[i]).withIcon(icons[i]).tip(tips[i])).bounds(x, y, ws[i], h);
			x += ws[i] + gap;
		}
	}

	private String dailyNote = "";
	private boolean dailyBuilding;

	/** Test bench: starts today's challenge. */
	public void benchDaily() { startDaily(); }

	/** Today's challenge: builds the two teams (same for everyone), then the battle. */
	private void startDaily() {
		if (dailyBuilding || !Data.get().loaded()) return;
		long today = Daily.today();
		Trainers.Trainer t = Daily.trainer(today);
		dailyBuilding = true;
		dailyNote = "Building today's teams...";
		Daily.teams(today, Data.get()).whenComplete((teams, err) -> client.execute(() -> {
			dailyBuilding = false;
			if (teams == null || teams.get(0).isEmpty() || teams.get(1).isEmpty()) { dailyNote = "Could not build today's teams (no ranked data?)"; return; }
			dailyNote = "";
			dev.pox.poxbattle.battle.BattleSession s = new dev.pox.poxbattle.battle.BattleSession(t, t.level, Rules.RANKED, teams.get(0), teams.get(1));
			s.daily = today;
			client.setScreen(new BattleScreen(this, s));
			s.start();
		}));
	}

	private int texTicks;

	@Override
	public void tick() {
		super.tick();
		// compares the loaded looks once per resource reload (in the background), then tells about new ones once
		if (texTicks++ % 20 == 0 && Data.get().loaded()) Textures.check(() -> { if (client.currentScreen == this) rebuild(); });
		if (!hasPopup() && Textures.takeNews()) { rebuild(); openPopup(newsPopup()); }
	}

	private Popup newsPopup() {
		String text = Textures.summary() + " since you last looked.";
		Popup p = new Popup("Texture update") {
			@Override
			protected void build(int sw, int sh) {
				int w = Math.min(260, sw - 16);
				Dialogs.Label l = new Dialogs.Label(text, w - 16);
				center(sw, sh, w, 22 + l.h + 4 + 30);
				add(l).bounds(x + 8, contentY() + 2, w - 16, l.h);
				int by = y + h - 24;
				add(new Button("Later", this::close)).bounds(x + w - 8 - 60 - 4 - 70, by, 60, 18);
				add(new Button("Show", () -> { close(); client.setScreen(new NewTexturesScreen(HomeScreen.this)); }).style(Button.Style.ACCENT)).bounds(x + w - 8 - 70, by, 70, 18);
			}
		};
		p.titleIcon = Icon.STAR;
		p.onEnter = () -> { p.close(); client.setScreen(new NewTexturesScreen(this)); };
		return p;
	}

	@Override
	protected void renderContent(DrawContext g, int mx, int my, float delta) {
		if (!dailyNote.isEmpty()) Gfx.textCentered(g, dailyNote, width / 2, bottom() - 30, Theme.TEXT_DIM);
	}

	/** A small card button: title and a line below. */
	static final class Card extends Comp {
		final String title, sub;
		final int color;
		final Runnable action;
		Card(String title, String sub, int color, Runnable action) { this.title = title; this.sub = sub; this.color = color; this.action = action; }
		private boolean plain;
		/** A tool tile: the name as written, the line under it dimmer. */
		Card plain() { plain = true; return this; }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean hov = over(mx, my);
			Gfx.box(g, x, y, w, h, hov ? Theme.ROW_HOVER : Theme.PANEL, hov ? Theme.ACCENT : Theme.PANEL_BORDER);
			if (plain) {
				Gfx.text(g, Gfx.trim(title, w - 10), x + 6, y + 4, Theme.WHITE);
				Gfx.text(g, Gfx.trim(sub, w - 10), x + 6, y + h - 11, Theme.TEXT_MUTED);
				return;
			}
			Gfx.text(g, Gfx.trim(title.toUpperCase(java.util.Locale.ROOT), w - 10), x + 6, y + 5, color);
			Gfx.text(g, Gfx.trim(sub, w - 10), x + 6, y + h - 13, Theme.TEXT);
		}
		@Override public boolean click(double mx, double my, int b) { if (b != 0) return false; action.run(); return true; }
		@Override public boolean interactive() { return true; }
	}

	/** Runs something with the selected team (the team builder opens when there is none yet). */
	private void withTeam(java.util.function.BiConsumer<String, List<TeamSet>> use) {
		List<String> names = Teams.names();
		String n = names.contains(Config.get().team) ? Config.get().team : names.isEmpty() ? "" : names.get(0);
		if (n.isEmpty()) { client.setScreen(new TeamBuilderScreen(this, "")); return; }
		use.accept(n, Teams.load(n));
	}

	private void openAnalysis() {
		List<String> names = Teams.names();
		String n = names.contains(Config.get().team) ? Config.get().team : names.isEmpty() ? "" : names.get(0);
		if (n.isEmpty()) { client.setScreen(new TeamBuilderScreen(this, "")); return; }
		client.setScreen(new AnalysisScreen(this, n, Teams.load(n)));
	}

	@Override
	protected boolean onKey(int key, int scan, int mods) {
		if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) { client.setScreen(new LobbyScreen(this)); return true; }
		return super.onKey(key, scan, mods);
	}

	@Override
	protected String status() {
		Data d = Data.get();
		return d.loaded() ? d.status() + " · " + d.species.size() + " Pokemon" : d.status();
	}

	/** A dex: icon, name and what is inside. */
	static final class DexCard extends Comp {
		final String name, desc;
		final Icon icon;
		final Runnable action;
		final int color;
		DexCard(String name, String desc, Icon icon, Runnable action, int color) { this.name = name; this.desc = desc; this.icon = icon; this.action = action; this.color = color; }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean hov = over(mx, my);
			// each dex in its own colour, text in white on it
			Gfx.box(g, x, y, w, h, hov ? Col.lighten(color, 0.12f) : color, hov ? Theme.WHITE : Col.shade(color, 0.7f));
			// the dex's own icon: white, its second layer in a dark shade of the card's colour
			int is = Math.max(0, Math.min(28, h - 27));
			if (is >= 8) Gfx.icon(g, icon, x + (w - is) / 2, y + 4, is, Theme.ON_COLOR, Col.shade(color, 0.42f), 0xCCFFFFFF);
			Gfx.textCentered(g, Gfx.trim(name, w - 6), x + w / 2, y + h - 22, Theme.ON_COLOR);
			Gfx.textCentered(g, Gfx.trim(desc, w - 6), x + w / 2, y + h - 11, 0xE6FFFFFF);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			action.run();
			return true;
		}

		@Override public boolean interactive() { return true; }
		@Override public String tooltipAt(double mx, double my) { return name + ": " + desc; }
	}

	static final class Title extends Comp {
		final String text;
		final int scale;
		Title(String text, int scale) { this.text = text; this.scale = scale; }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			var m = g.getMatrices();
			m.push();
			m.translate(x, y, 0);
			m.scale(scale, scale, 1);
			Gfx.text(g, text, 0, 0, Theme.WHITE);
			m.pop();
		}
		@Override public boolean over(double mx, double my) { return false; }
	}

	static final class Hdr extends Comp {
		final String text;
		Hdr(String text) { this.text = text; }
		@Override public void render(DrawContext g, int mx, int my, float delta) { Gfx.header(g, text, x, y, w); }
		@Override public boolean over(double mx, double my) { return false; }
	}

	static final class Centered extends Comp {
		final String text;
		final int color;
		Centered(String text, int color) { this.text = text; this.color = color; }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) { Gfx.textCentered(g, Gfx.trim(text, w), x + w / 2, y, color); }
		@Override public boolean over(double mx, double my) { return false; }
	}
}
