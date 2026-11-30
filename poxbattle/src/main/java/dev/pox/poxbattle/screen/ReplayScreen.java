package dev.pox.poxbattle.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.data.Data;
import dev.pox.poxbattle.data.Records;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.*;

/**
 * A saved battle (drafts A + C): turn cards on top (both HP bars per turn, KOs marked), the stage with both teams and
 * the log of the chosen turn beside it, a timeline below (click to jump, KOs marked) and play / step buttons. Play
 * moves on one step per second (2x: twice as fast); nothing moves the camera.
 */
public class ReplayScreen extends PbScreen {
	private final Path file;
	private JsonObject rep;
	private final List<JsonObject> frames = new ArrayList<>();
	private final List<Integer> turnStart = new ArrayList<>();   // first frame of every turn
	private final Set<Integer> koFrames = new HashSet<>();
	private int at;
	private String error = "";
	private boolean playing;
	private static int speed = 1;
	private int playTicks;

	/** Opens at one step (from the coach review). */
	public ReplayScreen(Screen parent, Path file, int frame) {
		this(parent, file);
		at = Math.max(0, Math.min(frames.size() - 1, frame));
	}

	public ReplayScreen(Screen parent, Path file) {
		super("PoxBattle replay", parent);
		this.file = file;
		try {
			rep = Records.load(file);
			for (JsonElement e : rep.getAsJsonArray("frames")) frames.add(e.getAsJsonObject());
			int lastTurn = -1;
			for (int i = 0; i < frames.size(); i++) {
				int t = frames.get(i).get("turn").getAsInt();
				if (t != lastTurn) { turnStart.add(i); lastTurn = t; }
				for (JsonElement l : frames.get(i).getAsJsonArray("log")) if (l.getAsString().contains("fainted")) { koFrames.add(i); break; }
			}
			// starts where both Pokemon are on the field (after the team preview)
			for (int i = 0; i < frames.size(); i++) {
				JsonObject st = frames.get(i).getAsJsonObject("state");
				if (active(st, "p1") != null && active(st, "p2") != null) { at = i; break; }
			}
		} catch (Exception e) {
			error = "The replay could not be read: " + e.getMessage();
		}
	}

	public Path file() { return file; }

	private JsonObject state() { return frames.isEmpty() ? null : frames.get(at).getAsJsonObject("state"); }

	private static JsonObject active(JsonObject st, String side) {
		if (st == null) return null;
		JsonArray a = st.getAsJsonObject(side).getAsJsonArray("active");
		return a.isEmpty() || a.get(0).isJsonNull() ? null : a.get(0).getAsJsonObject();
	}

	private int turnOf(int frame) {
		int t = 0;
		for (int i = 0; i < turnStart.size(); i++) if (turnStart.get(i) <= frame) t = i;
		return t;
	}

	@Override
	protected void build() {
		String head = rep == null ? "Replay" : "Replay · vs " + str("trainer") + " · " + str("result") + " · " + str("rules") + " · " + str("level");
		root.add(new TitleBar(Icon.PLAY, "PoxBattle", head)).bounds(0, 0, width, TITLE_H);
		if (rep == null || frames.isEmpty()) return;
		int cw = Gfx.width("Copy log") + 26;
		root.add(new Button("Copy log", this::copyLog).withIcon(Icon.COPY).tip("The whole battle log as text in the clipboard")).bounds(width - M - cw, 3, cw, 18);
		if (!(parent instanceof CoachScreen)) {
			int kw = Gfx.width("Coach review") + 26;
			root.add(new Button("Coach review", () -> client.setScreen(new CoachScreen(this, file))).withIcon(Icon.SEARCH)
				.tip("Mistakes, missed chances and good turns of this battle")).bounds(width - M - cw - 4 - kw, 3, kw, 18);
		}
		if (!(parent instanceof CoachScreen)) {
			int kw = Gfx.width("Coach review") + 26, ww = Gfx.width("What if...") + 26;
			Button wi = root.add(new Button("What if...", this::whatIf).withIcon(Icon.PLAY));
			boolean can = rep.has("seed") && rep.has("picks");
			wi.enabledWhen(() -> can && at < frames.size() - 1);
			wi.tip(can ? "Play on from the step you are looking at: the battle is played again up to here with the same dice, then you choose differently  [W]"
				: "Only for battles saved from PoxBattle 0.1.33 on (older replays do not have the dice and choices)");
			wi.bounds(width - M - cw - 4 - kw - 4 - ww, 3, ww, 18);
		}
		int top = top(), bottom = bottom();
		root.add(new TurnCards()).bounds(M, top, width - 2 * M, 34);

		// controls at the bottom
		int by = bottom - 18;
		int bx = M;
		Object[][] btns = {{"|<", (Runnable) () -> go(0), "First step  [Home]"}, {Icon.ARROW_LEFT, (Runnable) () -> go(at - 1), "Back one step  [Left]"},
			{null, (Runnable) () -> playing = !playing, "Play / pause  [Space]"},
			{Icon.ARROW_RIGHT, (Runnable) () -> go(at + 1), "Next step  [Right]"}, {">|", (Runnable) () -> go(frames.size() - 1), "Last step  [End]"}};
		for (Object[] b0 : btns) {
			boolean play = b0[0] == null;
			int bw = play ? Gfx.width("Pause") + 26 : 22;
			Button b = root.add(new Button(b0[0] instanceof String s ? s : null, (Runnable) b0[1]));
			if (b0[0] instanceof Icon ic) b.icon = ic;
			if (play) {
				b.icon = Icon.PLAY;
				b.style(Button.Style.ACCENT);
				b.label = playing ? "Pause" : "Play";
				Button pb = b;
				b.action = () -> { playing = !playing; pb.label = playing ? "Pause" : "Play"; pb.icon = playing ? Icon.PAUSE : Icon.PLAY; };
				if (playing) b.icon = Icon.PAUSE;
			}
			b.tip((String) b0[2]);
			b.bounds(bx, by, bw, 18);
			bx += bw + 4;
		}
		int sw = Gfx.width("Speed 2x") + 14;
		if (!(parent instanceof CoachScreen)) {
			int aw = Gfx.width("As scenario") + 14;
			Button as = root.add(new Button("As scenario", this::asScenario));
			boolean can = rep.has("seed") && rep.has("picks");
			as.enabledWhen(() -> can && at < frames.size() - 1);
			as.tip(can ? "Saves the position of this step as a scenario to practise. A winning line is looked for; without one it is kept anyway, marked \"no proof\"  [S]"
				: "Only for battles saved from PoxBattle 0.1.33 on");
			as.bounds(width - M - sw - 4 - aw, by, aw, 18);
			sw += aw + 4;
		}
		int spw = Gfx.width("Speed 2x") + 14;
		root.add(new Button("Speed " + speed + "x", () -> { speed = speed == 1 ? 2 : 1; rebuild(); }).tip("Play speed: one step per second, or two"))
			.bounds(width - M - spw, by, spw, 18);
		root.add(new Timeline()).bounds(bx + 8, by + 3, width - M - sw - 8 - bx - 8, 12);
	}

	/** The shown step as a scenario (see data/Scenarios.fromReplay); opens the scenario window, which shows the search. */
	private void asScenario() {
		if (rep == null || !rep.has("seed") || !rep.has("picks") || at >= frames.size() - 1) return;
		com.google.gson.JsonArray first = new com.google.gson.JsonArray();
		for (com.google.gson.JsonElement e : rep.getAsJsonArray("picks")) {
			com.google.gson.JsonObject o = e.getAsJsonObject();
			if (o.get("f").getAsInt() > at) continue;
			com.google.gson.JsonArray p = new com.google.gson.JsonArray();
			p.add(o.get("s").getAsString()); p.add(o.get("c").getAsString());
			first.add(p);
		}
		dev.pox.poxbattle.data.Scenarios.fromReplay(dev.pox.poxbattle.data.Rules.byName(str("rules")), str("mine"), str("theirs"),
			str("player").isEmpty() ? "You" : str("player"), str("trainer"), str("seed"), first.toString());
		client.setScreen(new ScenarioScreen(this));
	}

	/** Plays the battle again up to the shown step (same dice, same choices) and hands it to the player. */
	private void whatIf() {
		if (rep == null || !rep.has("seed") || !rep.has("picks") || at >= frames.size() - 1) return;
		java.util.List<String[]> first = new java.util.ArrayList<>();
		for (com.google.gson.JsonElement e : rep.getAsJsonArray("picks")) {
			com.google.gson.JsonObject o = e.getAsJsonObject();
			if (o.get("f").getAsInt() <= at) first.add(new String[]{o.get("s").getAsString(), o.get("c").getAsString()});
		}
		dev.pox.poxbattle.data.Trainers.Trainer tr = null;
		for (dev.pox.poxbattle.data.Trainers.Trainer t : dev.pox.poxbattle.data.Trainers.all()) if (t.id.equals(str("trainerId"))) tr = t;
		dev.pox.poxbattle.data.Trainers.Level lv = dev.pox.poxbattle.data.Trainers.Level.HARD;
		for (dev.pox.poxbattle.data.Trainers.Level l : dev.pox.poxbattle.data.Trainers.Level.values()) if (l.label.equals(str("level"))) lv = l;
		// the opponent's name must be the one of the saved battle (the engine knows the sides by name)
		if (tr == null || !tr.name.equals(str("trainer")))
			tr = new dev.pox.poxbattle.data.Trainers.Trainer(str("trainerId").isEmpty() ? "whatif" : str("trainerId"), str("trainer"), "What if", lv, dev.pox.poxbattle.data.Trainers.Kind.TRAINER, 0, 30);
		dev.pox.poxbattle.battle.BattleSession s = new dev.pox.poxbattle.battle.BattleSession(tr, lv, dev.pox.poxbattle.data.Rules.byName(str("rules")),
			dev.pox.poxbattle.data.TeamSet.parse(str("mine")), dev.pox.poxbattle.data.TeamSet.parse(str("theirs")));
		s.branchSeed = str("seed");
		s.branchPicks = first;
		client.setScreen(new BattleScreen(this, s));
		s.start();
	}

	private String str(String k) { return rep != null && rep.has(k) ? rep.get(k).getAsString() : ""; }

	private void copyLog() {
		StringBuilder b = new StringBuilder();
		for (JsonObject f : frames) for (JsonElement l : f.getAsJsonArray("log")) b.append(l.getAsString().replaceAll("§.", "")).append('\n');
		client.keyboard.setClipboard(b.toString());
	}

	private static int pct(JsonObject p) {
		int max = p.get("maxhp").getAsInt();
		return max <= 0 ? 0 : (int) Math.ceil(p.get("hp").getAsInt() * 100.0 / max);
	}

	private void go(int i) {
		int n = Math.max(0, Math.min(frames.size() - 1, i));
		if (n != at) { at = n; rebuild(); }
	}

	@Override
	public void tick() {
		super.tick();
		if (!playing) return;
		if (++playTicks >= 20 / speed) {
			playTicks = 0;
			if (at >= frames.size() - 1) { playing = false; rebuild(); }
			else go(at + 1);
		}
	}

	@Override
	protected boolean onKey(int key, int scan, int mods) {
		if (key == GLFW.GLFW_KEY_LEFT) { go(at - 1); return true; }
		if (key == GLFW.GLFW_KEY_RIGHT) { go(at + 1); return true; }
		if (key == GLFW.GLFW_KEY_HOME) { go(0); return true; }
		if (key == GLFW.GLFW_KEY_END) { go(frames.size() - 1); return true; }
		if (key == GLFW.GLFW_KEY_SPACE) { playing = !playing; rebuild(); return true; }
		if (key == GLFW.GLFW_KEY_W && !(parent instanceof CoachScreen)) { whatIf(); return true; }
		if (key == GLFW.GLFW_KEY_S && !(parent instanceof CoachScreen)) { asScenario(); return true; }
		return false;
	}

	@Override
	protected void renderContent(DrawContext g, int mx, int my, float delta) {
		if (!error.isEmpty()) { Gfx.textCentered(g, error, width / 2, height / 2, Theme.DANGER); return; }
		if (frames.isEmpty()) { Gfx.textCentered(g, "This replay has no steps", width / 2, height / 2, Theme.TEXT_MUTED); return; }
		int top = top() + 34 + 6, bottom = bottom() - 24;
		int logW = Math.min(220, width / 3);
		int cx = M, cw = width - 3 * M - logW, stageH = bottom - top;
		JsonObject st = state();
		// stage: their Pokemon up right, yours down left, as in the battle
		Gfx.box(g, cx, top, cw, stageH, Theme.INPUT_BG, Theme.PANEL_BORDER);
		JsonObject foe = active(st, "p2"), mine = active(st, "p1");
		if (Config.get().models) {
			g.enableScissor(cx + 1, top + 1, cx + cw - 1, top + stageH - 1);
			Models.live = true;   // idle movement, as in the battle
			if (foe != null && foe.get("hp").getAsInt() > 0)
				Models.drawFit(g, "rp2", foe.get("species").getAsString(), Set.of(), cx + (int) (cw * 0.55f), top + (int) (stageH * 0.22f), (int) (cw * 0.30f), (int) (stageH * 0.40f), 0.9f, 35);
			if (mine != null && mine.get("hp").getAsInt() > 0)
				Models.drawFit(g, "rp1", mine.get("species").getAsString(), Set.of(), cx + (int) (cw * 0.08f), top + (int) (stageH * 0.30f), (int) (cw * 0.38f), (int) (stageH * 0.55f), 0.9f, 215);
			Models.live = false;
			g.draw();
			g.disableScissor();
			com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, net.minecraft.client.MinecraftClient.IS_SYSTEM_MAC);
		}
		int pw = Math.min(150, cw / 2 - 12);
		hpPanel(g, foe, cx + 8, top + 8, pw);
		hpPanel(g, mine, cx + cw - 8 - pw, top + stageH - 8 - 26, pw);
		// both teams as small pictures with HP: theirs top right, yours bottom left
		strip(g, st, "p2", cx + cw - 8 - 6 * 22, top + 8, true);
		strip(g, st, "p1", cx + 8, top + stageH - 8 - 26, false);

		// log of this turn on the right (earlier steps of the same turn dim)
		int lx = cx + cw + M;
		Gfx.box(g, lx, top, logW, stageH, Theme.PANEL, Theme.PANEL_BORDER);
		int t = turnOf(at), from = turnStart.get(t);
		Gfx.text(g, "TURN " + frames.get(at).get("turn").getAsInt() + "  ·  STEP " + (at + 1) + " / " + frames.size(), lx + 8, top + 7, Theme.TEXT_MUTED);
		Gfx.fill(g, lx + 8, top + 17, logW - 16, 1, Theme.PANEL_BORDER);
		List<List<BattleScreen.Seg>> lines = new ArrayList<>();
		List<Boolean> now = new ArrayList<>();
		for (int f = from; f <= at; f++)
			for (JsonElement l : frames.get(f).getAsJsonArray("log"))
				for (List<BattleScreen.Seg> w : BattleScreen.wrap(BattleScreen.segments(l.getAsString()), logW - 16)) { lines.add(w); now.add(f == at); }
		int max = Math.max(1, (stageH - 26) / 10), start = Math.max(0, lines.size() - max);
		for (int i = start; i < lines.size(); i++) {
			int x = lx + 8;
			for (BattleScreen.Seg sg : lines.get(i)) {
				Gfx.text(g, sg.text(), x, top + 22 + (i - start) * 10, now.get(i) ? sg.color() : Theme.TEXT_MUTED);
				x += Gfx.width(sg.text());
			}
		}
	}

	private static void strip(DrawContext g, JsonObject st, String side, int x, int y, boolean foe) {
		if (st == null) return;
		JsonArray team = st.getAsJsonObject(side).getAsJsonArray("team");
		for (int i = 0; i < team.size() && i < 6; i++) {
			JsonObject p = team.get(i).getAsJsonObject();
			int px = x + i * 22;
			boolean fainted = p.get("fainted").getAsBoolean(), active = p.get("active").getAsBoolean();
			Gfx.box(g, px, y, 20, 20, Theme.PANEL, active ? (foe ? 0xFF8A3D3D : Theme.ACCENT) : Theme.PANEL_BORDER);
			if (Config.get().models) Models.portrait(g, "rps", p.get("species").getAsString(), Set.of(), px + 1, y + 1, 18, foe);
			if (fainted) Gfx.fill(g, px + 1, y + 1, 18, 18, 0xB00E0F12);
			int hp = pct(p);
			Gfx.fill(g, px, y + 22, 20, 3, Theme.PANEL_LIGHT);
			if (!fainted) Gfx.fill(g, px, y + 22, Math.max(1, 20 * hp / 100), 3, hp > 50 ? Theme.GOOD : hp > 20 ? Theme.CONFLICT : Theme.DANGER);
		}
	}

	private static void hpPanel(DrawContext g, JsonObject p, int x, int y, int w) {
		if (p == null) return;
		Gfx.box(g, x, y, w, 26, Theme.PANEL, Theme.PANEL_BORDER);
		String st = p.get("status").getAsString();
		Gfx.text(g, Gfx.trim(p.get("species").getAsString(), w - 40), x + 5, y + 4, Theme.TEXT);
		Gfx.textRight(g, pct(p) + "%" + (st.isEmpty() ? "" : " " + st.toUpperCase(Locale.ROOT)), x + w - 5, y + 4, Theme.TEXT_DIM);
		int bw = w - 10, fill = (int) Math.round(bw * pct(p) / 100.0);
		Gfx.fill(g, x + 5, y + 16, bw, 4, Theme.INPUT_BG);
		Gfx.fill(g, x + 5, y + 16, fill, 4, pct(p) > 50 ? Theme.GOOD : pct(p) > 20 ? Theme.CONFLICT : Theme.DANGER);
	}

	/** One card per turn: turn number, your HP bar, theirs, "KO" when someone fainted; click jumps there. */
	final class TurnCards extends Comp {
		int first() {
			int n = visible(), t = turnOf(at);
			return Math.max(0, Math.min(turnStart.size() - n, t - n / 2));
		}
		int visible() { return Math.max(1, w / 60); }
		int cardW() { return (w - (visible() - 1) * 3) / visible(); }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int n = visible(), cw = cardW(), f = first(), cur = turnOf(at);
			for (int k = 0; k < n && f + k < turnStart.size(); k++) {
				int t = f + k, fi = turnStart.get(t), end = t + 1 < turnStart.size() ? turnStart.get(t + 1) - 1 : frames.size() - 1;
				boolean ko = false;
				for (int i = fi; i <= end; i++) if (koFrames.contains(i)) ko = true;
				int cx = x + k * (cw + 3);
				boolean hov = mx >= cx && mx < cx + cw && my >= y && my < y + h;
				Gfx.box(g, cx, y, cw, h, t == cur ? Theme.SELECTED : hov ? Theme.ROW_HOVER : Theme.PANEL, t == cur ? Theme.ACCENT : ko ? Theme.CONFLICT : Theme.PANEL_BORDER);
				Gfx.text(g, "Turn " + frames.get(fi).get("turn").getAsInt(), cx + 4, y + 4, t == cur ? Theme.WHITE : Theme.TEXT_MUTED);
				if (ko) Gfx.textRight(g, "KO", cx + cw - 4, y + 4, Theme.CONFLICT);
				JsonObject st = frames.get(end).getAsJsonObject("state");
				bar(g, active(st, "p1"), cx + 4, y + 16, cw - 8, Theme.ACCENT_LIGHT);
				bar(g, active(st, "p2"), cx + 4, y + 23, cw - 8, 0xFFE07070);
			}
		}

		private void bar(DrawContext g, JsonObject p, int bx, int by, int bw, int col) {
			Gfx.fill(g, bx, by, bw, 4, Theme.INPUT_BG);
			if (p != null) Gfx.fill(g, bx, by, bw * pct(p) / 100, 4, col);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			int k = (int) ((mx - x) / (cardW() + 3)), t = first() + k;
			if (t >= 0 && t < turnStart.size()) go(turnStart.get(t));
			return true;
		}

		@Override public boolean interactive() { return true; }
		@Override public String tooltipAt(double mx, double my) { return "Top bar: your Pokemon's HP · lower bar: theirs (end of the turn) · click: go there"; }
	}

	/** All steps as a bar: done part blue, KOs orange; click jumps. */
	final class Timeline extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int n = frames.size();
			Gfx.fill(g, x, y + 4, w, 4, Theme.PANEL_LIGHT);
			Gfx.fill(g, x, y + 4, (int) ((long) w * (at + 1) / n), 4, Theme.ACCENT);
			for (int i : koFrames) { int kx = x + (int) ((long) w * i / n); Gfx.fill(g, kx, y, 2, 12, Theme.CONFLICT); }
			int cx = x + (int) ((long) w * at / n);
			Gfx.fill(g, cx - 1, y, 3, 12, Theme.WHITE);
		}
		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			go((int) ((mx - x) * frames.size() / Math.max(1, w)));
			return true;
		}
		@Override public void drag(double mx, double my, int button, double dx, double dy) { click(mx, my, 0); }
		@Override public boolean interactive() { return true; }
		@Override public String tooltipAt(double mx, double my) { return "Click or drag to jump · orange: a Pokemon fainted"; }
	}

	@Override
	protected String status() { return rep == null ? "" : str("player") + " vs " + str("trainer") + " · " + str("result") + " · Space: play / pause"; }

	@Override
	protected String statusRight() { return "Left / Right: step · Esc: back"; }
}
