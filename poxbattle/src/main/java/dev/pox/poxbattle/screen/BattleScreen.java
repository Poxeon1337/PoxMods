package dev.pox.poxbattle.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.battle.BattleSession;
import dev.pox.poxbattle.battle.Series;
import dev.pox.poxbattle.data.Data;
import dev.pox.poxbattle.data.TeamSet;
import dev.pox.poxbattle.data.Trainers;
import dev.pox.poxbattle.render.ItemIcons;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.glfw.GLFW;

import java.util.*;

/**
 * The battle. Calm on purpose: no models flying around, no camera; only the HP bars move (eased, can be switched
 * off with "Animations" in the settings) and the log grows.
 */
public class BattleScreen extends PbScreen {
	private final BattleSession s;
	private String pendingMove = "";
	private boolean mega;
	private String message = "";
	private final Map<String, Float> shownHp = new HashMap<>();
	private int lastLog = -1;
	private String lastChoices = "";
	private boolean lastEnded, lastStarted, lastRecorded, lastReplay;
	private final List<MoveButton> moveButtons = new ArrayList<>();
	/** Side colours: your side blue (PoxUI accent), the opponent a soft red; moves white, abilities / items violet. */
	private int stageX, stageY, stageW, stageH, previewX, previewY, previewW, previewH;
	/** Test bench only: shows a card without a mouse (-Dpoxbattle.benchHover=<move slot 0-3, 9 = opponent>). */
	static final int BENCH_HOVER = Integer.getInteger("poxbattle.benchHover", -1);

	/** Width of the opponent's team column on the left (0 on narrow screens). */
	private int theirW() { return 0; }   // 0.1.24: their team sits on the stage (TheirStrip)
	/** Left edge of the stage (right of the opponent's column). */
	private int stageL() { return M + (theirW() > 0 ? theirW() + M : 0); }
	private int stageWidth(int rightW) { return width - rightW - 3 * M - (theirW() > 0 ? theirW() + M : 0); }

	public BattleScreen(Screen parent, BattleSession s) {
		super("PoxBattle", parent);
		this.s = s;
	}

	private JsonObject side(String id) { return s.state == null ? null : s.state.getAsJsonObject(id); }

	private JsonObject active(String id) {
		JsonObject side = side(id);
		if (side == null) return null;
		JsonArray a = side.getAsJsonArray("active");
		return a.isEmpty() || a.get(0).isJsonNull() ? null : a.get(0).getAsJsonObject();
	}

	@Override
	protected void build() {
		root.add(new TitleBar(Icon.SHIELD, "PoxBattle", "vs " + s.trainer.name + " · " + s.rules.name + " · " + s.level.label + (s.series == null ? "" : " · " + s.series.label()))).bounds(0, 0, width, TITLE_H);
		boolean ended = !s.winner.isEmpty() || s.failed;
		int fw = Gfx.width("Forfeit") + 26;
		if (!ended) {
			root.add(new Button("Forfeit", () -> {
				if (!Config.get().confirmForfeit) { s.forfeit(); return; }
				openPopup(Dialogs.confirm("Forfeit?", "You lose this battle.", "The opponent wins right away.", "Forfeit", () -> s.forfeit()));
			}).style(Button.Style.DANGER).withIcon(Icon.CLOSE)).bounds(width - M - fw, 3, fw, 18);
		}

		int top = top() + 14, bottom = bottom();
		int rightW = Math.min(170, width / 3);
		int leftW = stageWidth(rightW), L = stageL();
		int rx = L + leftW + M;
		int actionsH = 2 * 34 + 4;   // two rows of framed move buttons
		int stageBottom = bottom - actionsH - M;

		// --- right column: switch list + log
		JsonObject me = side("p1");
		int benchH = 20 + 6 * 24 + 4;
		boolean teamPreview = s.myChoices.stream().anyMatch(c -> c.startsWith("team "));
		boolean mustSwitch = !teamPreview && !s.myChoices.isEmpty() && s.myChoices.stream().allMatch(c -> c.startsWith("switch"));
		panel(teamPreview ? "Choose your lead" : mustSwitch ? "Choose who comes in" : "Switch", rx, top, rightW, benchH);
		if (me != null) {
			JsonArray team = me.getAsJsonArray("team");
			for (int i = 0; i < team.size(); i++) {
				JsonObject p = team.get(i).getAsJsonObject();
				int slot = i + 1;
				String choiceSwitch = "switch " + slot, choiceTeam = "team " + slot;
				boolean canSwitch = s.myChoices.contains(choiceSwitch), canLead = s.myChoices.contains(choiceTeam);
				String label = p.get("species").getAsString();
				String right = p.get("fainted").getAsBoolean() ? "fainted" : pct(p) + "%" + (p.get("status").getAsString().isEmpty() ? "" : " " + p.get("status").getAsString().toUpperCase(Locale.ROOT));
				MonButton b = root.add(new MonButton(label, look(label), right, itemName(p), false, () -> {
					if (canLead) choose(choiceTeam);
					else if (canSwitch) choose(choiceSwitch);
				}));
				b.head = shownMine(label);
				b.keyHint = String.valueOf(slot);
				b.activeWhen(() -> p.get("active").getAsBoolean());
				b.enabledWhen(() -> (canSwitch || canLead) && !s.busy());
				b.tip((canLead ? "Lead with " + label : canSwitch ? "Switch to " + label : label) + "  [Shift+" + slot + "]\n" + typesAndBoosts(p)
					+ (dev.pox.poxbattle.data.Notes.mon(Config.get().team, label).isEmpty() ? "" : "\nNote: " + dev.pox.poxbattle.data.Notes.mon(Config.get().team, label)));
				b.bounds(rx + 6, top + 20 + i * 24, rightW - 12, 22);
			}
		}
		// the opponent's team on the left: heads, HP, item / ability as far as seen, moves used, speed estimate
		{
			int pw = Math.min(170, leftW / 2 - 12);
			int cw = Math.max(24, Math.min(36, (leftW - pw - 30) / 6));
			int sw = 6 * cw;
			root.add(new TheirStrip(cw)).bounds(L + leftW - 8 - sw, top + 7, sw, cw + 10);
			root.add(new SpeedTag()).bounds(L + 8, top + 8 + 44 + 2, pw, 13);
		}
		panel("Battle log", rx, top + benchH + M, rightW, bottom - top - benchH - M);
		{
			String[] names = {"All", "Damage", "Key events"};
			int lfw = Gfx.width("Key events") + 10;
			Button lf = root.add(new Button(names[logFilter], null));
			lf.action = () -> { logFilter = (logFilter + 1) % 3; lf.label = names[logFilter]; };
			lf.tip("What the log shows: everything, only moves and damage, or only key events (knock-outs, switches, weather, status)");
			lf.bounds(rx + rightW - lfw - 4, top + benchH + M + 3, lfw, 14);
		}

		// --- moves
		JsonObject mine = active("p1");
		int ay = stageBottom + M;
		// left of the moves: what the game asks right now
		int dw = Math.max(80, Math.min(120, leftW / 5));
		root.add(new Prompt()).bounds(L, ay, dw, 72);
		int mx0 = L + dw + 4;
		int mw = (leftW - dw - 4 - 96 - M) / 2;
		moveButtons.clear();
		stageX = L; stageY = top; stageW = leftW; stageH = stageBottom - top;
		if (mine != null && !teamPreview) {
			JsonArray moves = mine.getAsJsonArray("moves");
			for (int i = 0; i < 4; i++) {
				int idx = i + 1;
				String name = i < moves.size() ? moves.get(i).getAsJsonObject().get("name").getAsString() : "-";
				String choice = "move " + idx;
				JsonObject mv = i < moves.size() ? moves.get(i).getAsJsonObject() : null;
				Data.Move m = mv == null ? null : Data.get().moveById.get(mv.get("id").getAsString());
				String info = m == null ? "" : m.type() + " · " + (m.cat().equals("Status") ? "Status" : m.cat().substring(0, 4) + " " + m.bp())
					+ " · " + mv.get("pp").getAsInt() + "/" + mv.get("maxpp").getAsInt() + " PP";
				final String baseInfo = info;
				final int slotIdx = i;
				if (m != null) info = (m.cat().equals("Status") ? "Status" : m.cat().substring(0, 4) + " " + m.bp());
				MoveButton b = root.add(new MoveButton(name, info, () -> select(choice)));
				b.type = m == null ? "" : m.type();
				b.pp = mv == null ? "" : mv.get("pp").getAsInt() + "/" + mv.get("maxpp").getAsInt();
				b.slot = slotIdx;
				b.keyHint = String.valueOf(idx);
				b.rightSupplier = () -> damageSuffix(slotIdx);
				moveButtons.add(b);
				b.activeWhen(() -> pendingMove.equals(choice));
				b.enabledWhen(() -> s.myChoices.contains(choice) && !s.busy());
				// with the damage calculator the move's card (on hover) has the description too
				if (!Config.get().calc) b.tip(m == null ? null : name + "  [" + idx + "]\n" + m.desc() + (Data.get().approximated.contains(m.id()) ? "\nDelta effect not rebuilt yet: plays with its numbers only" : ""));
				b.bounds(mx0 + (i % 2) * (mw + 4), ay + (i / 2) * 38, mw, 34);
			}
		}
		int cx = mx0 + 2 * (mw + 4) + 4, cw = leftW - (cx - L);
		Button megaB = root.add(new Button("Mega Evolve", () -> mega = !mega));
		megaB.activeWhen(() -> mega);
		megaB.enabledWhen(() -> s.myChoices.stream().anyMatch(c -> c.endsWith(" mega")));
		megaB.tip("Mega Evolve with the next move");
		megaB.bounds(cx, ay, cw, 20);
		Button tera = root.add(new Button(s.rules.tera ? "Tera" : "Tera (off)", () -> {}));
		tera.enabledWhen(() -> false);
		tera.bounds(cx, ay + 24, cw, 20);
		Button confirm = root.add(new Button("Confirm", this::confirm).style(Button.Style.ACCENT));
		confirm.enabledWhen(() -> !pendingMove.isEmpty() && !s.busy());
		confirm.tip("Use the selected move  [Enter]");
		confirm.bounds(cx, ay + 48, cw, 24);

		// team preview: both teams in the middle, your Pokemon can be clicked there too
		if (teamPreview && me != null) {
			JsonArray team = me.getAsJsonArray("team");
			int pw = Math.min(300, leftW - 40), ph = 20 + 3 * 22 + 42, px = L + (leftW - pw) / 2, py = top + Math.max(8, (stageBottom - top - ph) / 2);
			Panel pp = panel("Choose your lead", px, py, pw, ph);
			previewX = px; previewY = py; previewW = pw; previewH = ph;
			pp.rightText = "click one";
			boolean hint = Config.get().leadHint && !s.practice();
			if (hint) { s.askLeadHint(); if (!s.leadBest.isEmpty()) pp.rightText = "hint: " + s.leadBest; }
			String teamNote = dev.pox.poxbattle.data.Notes.team(Config.get().team);
			int bw = (pw - 20) / 2;
			for (int i = 0; i < team.size(); i++) {
				String c = "team " + (i + 1);
				JsonObject p0 = team.get(i).getAsJsonObject();
				String label = p0.get("species").getAsString();
				MonButton b = root.add(new MonButton(label, look(label), "", itemName(p0), false, () -> choose(c)));
				b.head = shownMine(label);
				b.enabledWhen(() -> !s.busy());
				Integer lw = hint ? s.leadWins.get(label) : null;
				String monNote = dev.pox.poxbattle.data.Notes.mon(Config.get().team, label);
				b.tip("Lead with " + label + (lw == null ? "" : "\nWins " + lw + " of " + s.leadTotal + " one-on-ones against their team (their most used sets)" + (label.equals(s.leadBest) ? " - best lead by this count" : ""))
					+ (monNote.isEmpty() ? "" : "\nNote: " + monNote) + (teamNote.isEmpty() ? "" : "\nTeam note: " + teamNote));
				b.bounds(px + 8 + (i % 2) * (bw + 4), py + 22 + (i / 2) * 22, bw, 20);
			}
		}
		// forced switch (your Pokemon fainted, or U-turn and the like): the choices in the middle, like the lead
		boolean forced = !teamPreview && !ended && me != null && !s.myChoices.isEmpty() && s.myChoices.stream().allMatch(c -> c.startsWith("switch"));
		if (forced) {
			JsonArray team = me.getAsJsonArray("team");
			List<Integer> slots = new ArrayList<>();
			for (int i = 0; i < team.size(); i++) if (s.myChoices.contains("switch " + (i + 1))) slots.add(i);
			int rows = (slots.size() + 1) / 2;
			int pw = Math.min(300, leftW - 40), ph = 20 + rows * 22 + 6, px = L + (leftW - pw) / 2, py = top + Math.max(8, (stageBottom - top - ph) / 2);
			Panel pp = panel("Who comes in next?", px, py, pw, ph);
			pp.rightText = "click one";
			int bw = (pw - 20) / 2;
			for (int k = 0; k < slots.size(); k++) {
				int i = slots.get(k);
				JsonObject p = team.get(i).getAsJsonObject();
				String c = "switch " + (i + 1);
				String label = p.get("species").getAsString();
				String st = p.get("status").getAsString();
				MonButton b = root.add(new MonButton(label, look(label), pct(p) + "%" + (st.isEmpty() ? "" : " " + st.toUpperCase(Locale.ROOT)), itemName(p), false, () -> choose(c)));
				b.head = shownMine(label);
				b.enabledWhen(() -> !s.busy());
				b.tip("Send out " + label);
				b.bounds(px + 8 + (k % 2) * (bw + 4), py + 22 + (k / 2) * 22, bw, 20);
			}
		}
		if (ended) {
			int bw = 110, by = stageBottom / 2 + top / 2 + 30;
			root.add(new Button("Back", () -> { s.close(); client.setScreen(parent); })).bounds(L + leftW / 2 - bw - 4, by, bw, 18);
			Series se = s.series;
			Button next;
			if (se == null) next = new Button("Rematch", this::rematch).tip("Same teams again");
			else if (se.onOver != null && se.over()) next = new Button("Back to tournament", () -> { s.close(); client.setScreen(parent); }).tip("The bracket with your result");
			else if (se.mode == Series.Mode.BO3) next = se.over() ? new Button("New series", () -> rematch(Series.bestOf3())).tip("Another Best of 3")
				: new Button("Game " + (se.wins + se.losses + 1), () -> rematch(se)).tip("Next game of the series, same teams");
			else {
				Trainers.Trainer t = se.over() ? null : se.next();
				next = t == null ? new Button("New gauntlet", () -> gauntletNext(Series.gauntlet())).tip("Start the gauntlet again from the first trainer")
					: new Button("Next: " + t.name, () -> gauntletNext(se)).tip(t.name + " · " + t.style + " · " + t.level.label);
			}
			next.style(Button.Style.ACCENT).enabledWhen(() -> !buildingNext);
			root.add(next).bounds(L + leftW / 2 + 4, by, bw, 18);
			if (s.replayFile != null && Config.get().coach) {
				Button coach = root.add(new Button("Coach review", () -> { s.close(); client.setScreen(new CoachScreen(parent, s.replayFile)); }).withIcon(Icon.SEARCH));
				coach.tip("Mistakes, missed chances and good turns of this battle");
				coach.bounds(L + leftW / 2 - bw / 2, by + 22, bw, 18);
			}
		}
		lastChoices = uiKey();
		lastEnded = ended;
		lastStarted = s.started;
		lastRecorded = s.recorded;
		lastReplay = s.replayFile != null;
	}

	private void select(String choice) {
		if (pendingMove.equals(choice)) { confirm(); return; }   // second click on the same move = use it
		pendingMove = choice;
	}

	private void confirm() {
		if (pendingMove.isEmpty()) return;
		String c = pendingMove + (mega && s.myChoices.contains(pendingMove + " mega") ? " mega" : "");
		pendingMove = "";
		mega = false;
		choose(c);
	}

	private void choose(String c) {
		message = "";
		s.choose(c).thenAccept(err -> { if (!err.isEmpty() && !err.equals("busy")) message = err; });
	}

	private String leadShown = "";

	private void rematch() { rematch(null); }

	private void rematch(Series series) {
		BattleSession again = s.again();
		again.series = series;
		s.close();
		client.setScreen(new BattleScreen(parent, again));
		again.start();
	}

	private boolean buildingNext;

	/** Gauntlet: the next trainer (its team is built first when it has none yet). */
	private void gauntletNext(Series se) {
		if (buildingNext) return;
		buildingNext = true;
		message = "Building " + se.current().name + "'s team...";
		s.close();
		LobbyScreen.startInSeries(client, parent, se, se.current(), s.rules, s.myTeam, err -> { buildingNext = false; message = err; });
	}

	/**
	 * What the buttons show: the choices plus your active Pokemon and its moves' PP. After a switch the choices look the
	 * same ("move 1-4, switch ..."), so without the Pokemon and PP the old moves stayed on the buttons.
	 */
	private String uiKey() {
		StringBuilder b = new StringBuilder(String.join(",", s.myChoices));
		JsonObject a = active("p1");
		if (a != null) {
			b.append('|').append(a.get("uuid").getAsString()).append('|').append(a.get("species").getAsString());
			for (JsonElement m : a.getAsJsonArray("moves")) b.append(',').append(m.getAsJsonObject().get("id").getAsString()).append(':').append(m.getAsJsonObject().get("pp").getAsInt());
		}
		return b.toString();
	}

	@Override
	public void tick() {
		if (!s.leadBest.equals(leadShown) && !hasPopup()) { leadShown = s.leadBest; rebuild(); }
		super.tick();
		String now = uiKey();
		boolean ended = !s.winner.isEmpty() || s.failed;
		if (!now.equals(lastChoices) || ended != lastEnded || s.started != lastStarted || s.recorded != lastRecorded || (s.replayFile != null) != lastReplay) rebuild();
	}

	@Override
	protected boolean onKey(int key, int scan, int mods) {
		if ((mods & GLFW.GLFW_MOD_SHIFT) != 0 && key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_6) {   // Shift+1-6: switch / lead
			int slot = key - GLFW.GLFW_KEY_1 + 1;
			if (s.busy()) return true;
			if (s.myChoices.contains("team " + slot)) choose("team " + slot);
			else if (s.myChoices.contains("switch " + slot)) choose("switch " + slot);
			return true;
		}
		if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_4) {
			String c = "move " + (key - GLFW.GLFW_KEY_1 + 1);
			if (s.myChoices.contains(c)) select(c);
			return true;
		}
		if (key == GLFW.GLFW_KEY_Z) { s.takeBack(); return true; }
		if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { confirm(); return true; }
		if (key == GLFW.GLFW_KEY_M) { mega = !mega; return true; }
		if (key == GLFW.GLFW_KEY_C && Config.get().calc) { s.toggleCrit(); return true; }
		return false;
	}

	@Override
	protected void onEscape() {
		if (s.winner.isEmpty() && !s.failed && s.started) {
			openPopup(Dialogs.confirm("Leave the battle?", "The battle is lost when you leave.", "You can start a new one any time.", "Leave",
				() -> { s.forfeit().whenComplete((v, t) -> s.close()); client.setScreen(parent); }));
			return;
		}
		s.close();
		client.setScreen(parent);
	}

	// ------------------------------------------------------------------ drawing

	@Override
	protected void renderContent(DrawContext g, int mx, int my, float delta) {
		int top = top(), bottom = bottom();
		int rightW = Math.min(170, width / 3);
		int leftW = stageWidth(rightW), L = stageL();
		int actionsH = 2 * 26 + 4;
		int stageBottom = bottom - actionsH - M;

		// field line
		JsonObject st = s.state;
		int fx = L;
		if (st != null) {
			fx = tag(g, fx, top, "Turn " + st.get("turn").getAsInt(), Theme.TEXT_DIM);
			String w = st.get("weather").getAsString();
			if (!w.isEmpty()) fx = tag(g, fx, top, nice(w) + (st.get("weatherTurns").getAsInt() > 0 ? " · " + st.get("weatherTurns").getAsInt() : ""), Theme.TEXT_DIM);
			String t = st.get("terrain").getAsString();
			if (!t.isEmpty()) fx = tag(g, fx, top, nice(t), Theme.TEXT_DIM);
			for (String sideId : new String[]{"p2", "p1"}) {
				for (JsonElement c : st.getAsJsonObject(sideId).getAsJsonArray("conditions")) {
					JsonObject o = c.getAsJsonObject();
					int layers = o.get("layers").getAsInt();
					fx = tag(g, fx, top, (sideId.equals("p1") ? "Your side: " : "Their side: ") + nice(o.get("id").getAsString()) + (layers > 1 ? " x" + layers : ""), Theme.TEXT_DIM);
				}
			}
		}

		// stage
		int sy = top + 14, sh = stageBottom - sy;
		Gfx.box(g, L, sy, leftW, sh, Theme.STAGE, Theme.PANEL_BORDER);
		// the ground, and a platform under each Pokemon
		int gh = (int) (sh * 0.44f);
		Gfx.fill(g, L + 1, sy + sh - gh - 1, leftW - 2, gh, Theme.STAGE_GROUND);
		if (s.started && !s.failed && s.myChoices.stream().noneMatch(c -> c.startsWith("team "))) {
			ellipse(g, L + (int) (leftW * 0.70f), sy + (int) (sh * 0.62f), (int) (leftW * 0.17f), Math.max(5, sh / 22));
			ellipse(g, L + (int) (leftW * 0.27f), sy + (int) (sh * 0.955f), (int) (leftW * 0.22f), Math.max(6, sh / 18));
		}
		if (!s.started && !s.failed) {
			Gfx.textCentered(g, "Starting the battle...", L + leftW / 2, sy + sh / 2 - 4, Theme.TEXT_MUTED);
		} else if (s.failed) {
			Gfx.textCentered(g, "The battle could not start", L + leftW / 2, sy + sh / 2 - 10, Theme.DANGER);
			Gfx.textCentered(g, Gfx.trim(s.error, leftW - 20), L + leftW / 2, sy + sh / 2 + 4, Theme.TEXT_DIM);
		} else {
			int pw = Math.min(170, leftW / 2 - 12);
			boolean preview = s.myChoices.stream().anyMatch(c -> c.startsWith("team "));
			if (!preview && Config.get().models) models(g, L, sy, leftW, sh);
			if (!preview) {
				monPanel(g, active("p2"), L + 8, sy + 8, pw, false);
				monPanel(g, active("p1"), L + leftW - 8 - pw, sy + sh - 8 - 44, pw, true);
			}
			String centre = !s.winner.isEmpty() ? (s.winner.equals(s.trainer.name) ? s.trainer.name + " won the battle" : "You won the battle!")
				: s.opponentThinking ? s.trainer.name + " is thinking..." : s.busy() ? "..." :
				"";
			boolean calcShown = false;
			int cy = preview ? sy + 40 : sy + sh / 2 - 4;
			if (!centre.isEmpty() && !preview) Gfx.textCentered(g, Gfx.trim(centre, leftW - 20), L + leftW / 2, cy,
				!s.winner.isEmpty() ? (s.winner.equals(s.trainer.name) ? Theme.CONFLICT : Theme.GOOD) : Theme.TEXT_DIM);
			if (!s.winner.isEmpty() && !preview && s.practice())
				Gfx.textCentered(g, s.scenario != null ? (s.winner.equals(s.trainer.name) ? "This position can be won - Rematch starts it again, the same way" : "Scenario solved") : "What if - not counted in your stats",
					L + leftW / 2, cy + 12, Theme.TEXT_DIM);
			else if (!s.winner.isEmpty() && !preview && s.recorded) {
				int[] wl = dev.pox.poxbattle.data.Records.get().trainers.getOrDefault(s.trainer.id, new int[2]);
				String elo = "Your record vs " + s.trainer.name + ": " + wl[0] + " - " + wl[1];
				if (s.series != null) elo = s.series.endText() + " · " + elo;
				Gfx.textCentered(g, Gfx.trim(elo, leftW - 20), L + leftW / 2, cy + 12, Theme.TEXT_DIM);
			}
			if (!message.isEmpty()) Gfx.textCentered(g, Gfx.trim(message, leftW - 20), L + leftW / 2, calcShown ? sy + 38 : sy + sh / 2 + 8, Theme.CONFLICT);
		}

	}


	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		super.renderOverlay(g, mx, my, delta);
		if (s.myChoices.stream().anyMatch(c -> c.startsWith("team ")) && previewW > 0) theirPreview(g, previewX + previewW / 2, previewY + previewH - 12);
		int top = top(), bottom = bottom();
		int rightW = Math.min(170, width / 3);
		int leftW = stageWidth(rightW);
		// log (newest at the bottom), coloured: your side / opponent / moves / abilities and items
		int rx = stageL() + leftW + M;
		int benchH = 20 + 6 * 24 + 4;
		int ly = top + 14 + benchH + M + 20, lh = bottom - ly - 4;
		List<List<Seg>> lines = new ArrayList<>();
		synchronized (s.log) {
			for (String l : s.log) if (logShows(l)) lines.addAll(wrap(segments(l), rightW - 16));
		}
		int max = Math.max(1, lh / 10);
		int from = Math.max(0, lines.size() - max);
		for (int i = from; i < lines.size(); i++) {
			int x = rx + 8;
			for (Seg sg : lines.get(i)) { Gfx.text(g, sg.text, x, ly + (i - from) * 10, sg.color); x += Gfx.width(sg.text); }
		}
		lastLog = lines.size();
		if (!s.winner.isEmpty() || !s.started) return;
		// damage calculator card: while the mouse is over one of your moves
		if (Config.get().calc) for (MoveButton b : moveButtons) if (b.over(mx, my) || b.slot == BENCH_HOVER) { moveCard(g, b); return; }
		// over a Pokemon (its panel or its model): types and stat changes (+ the calculator card for the opponent)
		int pw = Math.min(170, stageW / 2 - 12);
		float size = Math.min(stageH * 0.26f, stageW * 0.16f);
		JsonObject foe = active("p2"), mine = active("p1");
		boolean overFoe = BENCH_HOVER == 9 || (mx >= stageX + 8 && mx < stageX + 8 + pw && my >= stageY + 8 && my < stageY + 52)
			|| (Math.abs(mx - (stageX + stageW * 0.70f)) < size * 0.8f && Math.abs(my - (stageY + stageH * 0.36f)) < size * 0.8f);
		int myPx = stageX + stageW - 8 - pw, myPy = stageY + stageH - 52;
		float mySize = size * 1.2f;
		boolean overMine = BENCH_HOVER == 8 || (mx >= myPx && mx < myPx + pw && my >= myPy && my < myPy + 44)
			|| (Math.abs(mx - (stageX + stageW * 0.27f)) < mySize * 0.8f && Math.abs(my - (stageY + stageH * 0.68f)) < mySize * 0.8f);
		if (overFoe && foe != null) {
			int cx = stageX + 8;
			if (Config.get().calc && s.calc != null) { theirCard(g, cx, stageY + 72); cx += 204; }
			infoCard(g, foe, cx, stageY + 72, false);
		} else if (overMine && mine != null) {
			int h = infoHeight(mine);
			infoCard(g, mine, myPx, myPy - h - 4, true);
		}
	}

	/** The colour of a Pokemon type (0 for anything else, e.g. "Any"). */
	public static int typeColor(String type) { return TYPE_COLORS.getOrDefault(type, 0); }

	private static final Map<String, Integer> TYPE_COLORS = Map.ofEntries(
		Map.entry("Normal", 0xFFA8A77A), Map.entry("Fire", 0xFFEE8130), Map.entry("Water", 0xFF6390F0), Map.entry("Electric", 0xFFF7D02C),
		Map.entry("Grass", 0xFF7AC74C), Map.entry("Ice", 0xFF96D9D6), Map.entry("Fighting", 0xFFC22E28), Map.entry("Poison", 0xFFA33EA1),
		Map.entry("Ground", 0xFFE2BF65), Map.entry("Flying", 0xFFA98FF3), Map.entry("Psychic", 0xFFF95587), Map.entry("Bug", 0xFFA6B91A),
		Map.entry("Rock", 0xFFB6A136), Map.entry("Ghost", 0xFF735797), Map.entry("Dragon", 0xFF6F35FC), Map.entry("Dark", 0xFF8C7A6E),
		Map.entry("Steel", 0xFFB7B7CE), Map.entry("Fairy", 0xFFD685AD), Map.entry("Stellar", 0xFF40B5A5));
	private static final String[][] BOOSTS = {{"atk", "Atk"}, {"def", "Def"}, {"spa", "SpA"}, {"spd", "SpD"}, {"spe", "Spe"}, {"accuracy", "Accuracy"}, {"evasion", "Evasion"}};
	private static final Set<String> HIDDEN_VOLATILES = Set.of("lockedmove", "mustrecharge", "twoturnmove", "stall", "choicelock", "dynamax");

	/** "Normal / Psychic" plus the stat stages ("Atk +2, Spe -1") for tooltips. */
	private static String typesAndBoosts(JsonObject p) {
		List<String> types = new ArrayList<>();
		for (JsonElement t : p.getAsJsonArray("types")) types.add(t.getAsString());
		List<String> st = new ArrayList<>();
		JsonObject b = p.getAsJsonObject("boosts");
		for (String[] x : BOOSTS) { int v = b.has(x[0]) ? b.get(x[0]).getAsInt() : 0; if (v != 0) st.add(x[1] + " " + (v > 0 ? "+" : "") + v); }
		return String.join(" / ", types) + (st.isEmpty() ? "" : "\nStat changes: " + String.join(", ", st));
	}

	private List<String> effectsOf(JsonObject p) {
		List<String> out = new ArrayList<>();
		for (JsonElement v : p.getAsJsonArray("volatiles")) {
			String id = v.getAsString();
			if (!HIDDEN_VOLATILES.contains(id)) out.add(nice(id));
		}
		return out;
	}

	private int infoHeight(JsonObject p) {
		int lines = 3;   // name, types, stat changes
		if (!p.get("status").getAsString().isEmpty()) lines++;
		if (!effectsOf(p).isEmpty()) lines++;
		return 8 + lines * 11;
	}

	/** Card with a Pokemon's current types (after type changes), its stat stages, status and effects on it. */
	private void infoCard(DrawContext g, JsonObject p, int x, int y, boolean mine) {
		int w = 170, h = infoHeight(p);
		x = Math.max(2, Math.min(x, width - w - 2));
		y = Math.max(2, y);
		Gfx.box(g, x, y, w, h, Theme.PANEL, mine ? Theme.ACCENT : Theme.FOE_BORDER);
		int ly = y + 5;
		Gfx.text(g, Gfx.trim(p.get("species").getAsString(), w - 50), x + 6, ly, mine ? Theme.ACCENT_LIGHT : Theme.LOG_FOE);
		Gfx.textRight(g, "Lv " + p.get("level").getAsInt(), x + w - 6, ly, Theme.TEXT_DIM);
		ly += 11;
		int tx = x + 6;
		for (JsonElement t : p.getAsJsonArray("types")) {
			String type = t.getAsString();
			int c = TypeChips.COLORS.getOrDefault(type, Theme.TEXT);
			int tw = Gfx.width(type) + 8;
			Gfx.box(g, tx, ly - 1, tw, 10, Theme.light() ? Col.shade(c, 0.85f) : (c & 0x00FFFFFF) | 0x55000000, c);
			Gfx.text(g, type, tx + 4, ly, Theme.ON_COLOR);
			tx += tw + 3;
		}
		ly += 11;
		JsonObject b = p.getAsJsonObject("boosts");
		tx = x + 6;
		boolean any = false;
		for (String[] st : BOOSTS) {
			int v = b.has(st[0]) ? b.get(st[0]).getAsInt() : 0;
			if (v == 0) continue;
			String t = st[1] + " " + (v > 0 ? "+" : "") + v;
			if (tx + Gfx.width(t) > x + w - 4) break;
			Gfx.text(g, t, tx, ly, v > 0 ? NatureArrows.GREEN : NatureArrows.RED);
			tx += Gfx.width(t) + 6;
			any = true;
		}
		if (!any) Gfx.text(g, "No stat changes", x + 6, ly, Theme.TEXT_MUTED);
		ly += 11;
		String status = p.get("status").getAsString();
		if (!status.isEmpty()) {
			String name = switch (status) { case "brn" -> "Burned"; case "par" -> "Paralyzed"; case "slp" -> "Asleep"; case "frz" -> "Frozen";
				case "psn" -> "Poisoned"; case "tox" -> "Badly poisoned"; default -> status; };
			Gfx.text(g, name, x + 6, ly, Theme.CONFLICT);
			ly += 11;
		}
		List<String> fx = effectsOf(p);
		if (!fx.isEmpty()) Gfx.text(g, Gfx.trim(String.join(", ", fx), w - 12), x + 6, ly, Theme.LOG_EFFECT);
	}

	/** 0 all, 1 moves and damage, 2 key events. */
	private static int logFilter = 0;
	private static final String[] DAMAGE_WORDS = {" used ", " lost ", "fainted", "effective", "critical", "missed", "no effect", "Turn "};
	private static final String[] KEY_WORDS = {"fainted", "Turn ", "Go! ", "sent out", "withdrew", "come back", "Mega", "rain", "sunlight", "sandstorm", "snow", "hail",
		"Terrain", "terrain", "burned", "poisoned", "paralyzed", "asleep", "frozen", "confused", "Stealth Rock", "Spikes", "won", "forfeited"};

	static boolean logShows(String line) {
		if (logFilter == 0) return true;
		String t = line.replaceAll("\u0001.|\u0002", "");
		for (String w : logFilter == 1 ? DAMAGE_WORDS : KEY_WORDS) if (t.contains(w)) return true;
		return false;
	}

	// ------------------------------------------------------------------ coloured log

	record Seg(String text, int color) {}

	static List<Seg> segments(String line) {
		List<Seg> out = new ArrayList<>();
		int base = line.startsWith("— Turn") ? Theme.TEXT_MUTED : Theme.TEXT_DIM;
		StringBuilder cur = new StringBuilder();
		int col = base;
		for (int i = 0; i < line.length(); i++) {
			char ch = line.charAt(i);
			if (ch == '\u0001' && i + 1 < line.length()) {
				if (cur.length() > 0) { out.add(new Seg(cur.toString(), col)); cur.setLength(0); }
				char k = line.charAt(++i);
				col = k == 'A' ? Theme.ACCENT_LIGHT : k == 'O' ? Theme.LOG_FOE : k == 'M' ? Theme.WHITE : k == 'B' ? Theme.LOG_EFFECT : base;
			} else if (ch == '\u0002') {
				if (cur.length() > 0) { out.add(new Seg(cur.toString(), col)); cur.setLength(0); }
				col = base;
			} else cur.append(ch);
		}
		if (cur.length() > 0) out.add(new Seg(cur.toString(), col));
		// "fainted" / "won" lines stand out a little
		if (line.contains("fainted!") || line.contains("won the battle")) {
			List<Seg> b = new ArrayList<>();
			for (Seg sg : out) b.add(sg.color == base ? new Seg(sg.text, Theme.TEXT) : sg);
			return b;
		}
		return out;
	}

	/** Word wrap that keeps the colours of the segments. */
	static List<List<Seg>> wrap(List<Seg> segs, int width) {
		List<List<Seg>> lines = new ArrayList<>();
		List<Seg> line = new ArrayList<>();
		int w = 0;
		for (Seg sg : segs) {
			String[] words = sg.text.split("(?<= )");
			for (String word : words) {
				int ww = Gfx.width(word);
				if (w + ww > width && w > 0) {
					lines.add(line); line = new ArrayList<>(); w = 0;
					word = word.stripLeading();
					ww = Gfx.width(word);
				}
				if (!line.isEmpty() && line.get(line.size() - 1).color == sg.color) {
					Seg last = line.remove(line.size() - 1);
					line.add(new Seg(last.text + word, sg.color));
				} else line.add(new Seg(word, sg.color));
				w += ww;
			}
		}
		if (!line.isEmpty()) lines.add(line);
		return lines;
	}

	// ------------------------------------------------------------------ damage calculator cards

	/** Small card above a move button: damage, effectiveness, chance to hit, KO chance, HP left, description. */
	private void moveCard(DrawContext g, MoveButton b) {
		JsonObject c = s.calc;
		JsonObject me = active("p1"), them = active("p2");
		if (them == null || me == null) return;
		JsonObject e = null;
		if (c != null) {
			JsonArray mine = c.getAsJsonArray("mine");
			if (b.slot < mine.size()) e = mine.get(b.slot).getAsJsonObject();
		}
		Data.Move m = null;
		JsonArray moves = me.getAsJsonArray("moves");
		if (b.slot < moves.size()) m = Data.get().moveById.get(moves.get(b.slot).getAsJsonObject().get("id").getAsString());
		List<String> desc = m == null ? List.of() : Dialogs.wrap(m.desc(), 176);
		int w = 190, h = 16 + 12 * 3 + desc.size() * 10 + 6;
		int areaTop = b.y;
		for (MoveButton o : moveButtons) areaTop = Math.min(areaTop, o.y);
		int x = Math.min(b.x, width - w - 4), y = areaTop - h - 4;   // above all move buttons, never over one
		Gfx.box(g, x, y, w, h, Theme.PANEL, Theme.PANEL_BORDER);
		Gfx.text(g, Gfx.trim(b.label, w - 80), x + 6, y + 5, Theme.WHITE);
		Gfx.textRight(g, Gfx.trim("-> " + them.get("species").getAsString(), 80), x + w - 6, y + 5, Theme.LOG_FOE);
		Gfx.fill(g, x + 6, y + 15, w - 12, 1, Theme.PANEL_BORDER);
		int ly = y + 19;
		if (e == null) { Gfx.text(g, "Calculating...", x + 6, ly, Theme.TEXT_MUTED); ly += 36; }
		else ly = calcLines(g, e, x + 6, ly, w - 12);
		for (String d : desc) { Gfx.text(g, d, x + 6, ly, Theme.TEXT_MUTED); ly += 10; }
	}

	/** Card under the opponent's Pokemon: its moves (seen or guessed) against your active Pokemon. */
	private void theirCard(DrawContext g, int x, int y) {
		JsonObject c = s.calc;
		JsonObject me = active("p1"), them = active("p2");
		if (c == null || me == null || them == null) return;
		JsonArray theirs = c.getAsJsonArray("theirs");
		JsonObject set = c.has("set") && c.get("set").isJsonObject() ? c.getAsJsonObject("set") : null;
		int w = 200, h = 16 + 12 + Math.max(1, theirs.size()) * 24 + 4;
		Gfx.box(g, x, y, w, h, Theme.PANEL, Theme.PANEL_BORDER);
		Gfx.text(g, Gfx.trim(them.get("species").getAsString(), 90), x + 6, y + 5, Theme.LOG_FOE);
		Gfx.textRight(g, Gfx.trim("-> " + me.get("species").getAsString(), 100), x + w - 6, y + 5, Theme.ACCENT_LIGHT);
		Gfx.fill(g, x + 6, y + 15, w - 12, 1, Theme.PANEL_BORDER);
		if (set != null) {
			String item = set.get("item").getAsString(), ab = set.get("ability").getAsString();
			boolean ik = set.get("itemKnown").getAsBoolean(), ak = set.get("abilityKnown").getAsBoolean();
			String line = (item.isEmpty() ? (ik ? "no item" : "item ?") : item + (ik ? "" : "?")) + " · " + ab + (ak ? "" : "?") + " · " + set.get("nature").getAsString();
			Gfx.text(g, Gfx.trim(line, w - 12), x + 6, y + 18, Theme.LOG_EFFECT);
		}
		int ly = y + 30;
		if (theirs.isEmpty()) { Gfx.text(g, "No moves seen yet, no ranked set known", x + 6, ly, Theme.TEXT_MUTED); return; }
		for (JsonElement el : theirs) {
			JsonObject e = el.getAsJsonObject();
			boolean known = e.get("known").getAsBoolean();
			Gfx.text(g, Gfx.trim(e.get("name").getAsString() + (known ? "" : " ?"), w - 70), x + 6, ly, known ? Theme.WHITE : Theme.TEXT_DIM);
			String right = e.get("immune").getAsBoolean() ? "no effect" : e.get("status").getAsBoolean() ? "status" : e.has("minPct") ? pctRange(e) : "";
			Gfx.textRight(g, right, x + w - 6, ly, Theme.TEXT);
			String eff = effText(e), acc = accText(e), ko = e.has("ko") ? e.get("ko").getAsString() : "";
			String second = String.join(" · ", java.util.stream.Stream.of(eff, acc, ko).filter(t -> !t.isEmpty()).toList());
			Gfx.text(g, Gfx.trim(second, w - 12), x + 6, ly + 10, effColor(e));
			ly += 24;
		}
	}

	/** Three lines: damage + effectiveness, chance to hit + KO chance, bar with the HP left. Returns the next y. */
	private int calcLines(DrawContext g, JsonObject e, int x, int y, int w) {
		boolean immune = e.get("immune").getAsBoolean(), status = e.get("status").getAsBoolean();
		String eff = effText(e);
		if (immune) { Gfx.text(g, "No effect", x, y, Theme.TEXT_MUTED); return y + 36; }
		if (status) Gfx.text(g, "Status move", x, y, Theme.TEXT_DIM);
		else if (e.has("minPct")) Gfx.text(g, pctRange(e) + (s.calcCrit ? " (crit)" : ""), x, y, Theme.TEXT);
		if (!eff.isEmpty()) Gfx.textRight(g, eff, x + w, y, effColor(e));
		String acc = accText(e);
		Gfx.text(g, acc, x, y + 12, accColor(e));
		if (!status && e.has("ko")) {
			String ko = e.get("ko").getAsString();
			int kc = ko.startsWith("guaranteed OHKO") ? Theme.DANGER : ko.contains("OHKO") ? Theme.CONFLICT : Theme.TEXT_DIM;
			Gfx.textRight(g, ko, x + w, y + 12, kc);
			double maxhp = e.get("maxhp").getAsDouble(), hp = e.get("hpLeft").getAsDouble();
			double afterMax = Math.max(0, hp - e.get("min").getAsDouble()) / maxhp, afterMin = Math.max(0, hp - e.get("max").getAsDouble()) / maxhp;
			int by = y + 25;
			Gfx.box(g, x, by, w, 6, Theme.INPUT_BG, Theme.PANEL_BORDER);
			Gfx.fill(g, x + 1, by + 1, (int) Math.round((w - 2) * afterMax), 4, 0x66000000 | (Theme.GOOD & 0xFFFFFF));
			Gfx.fill(g, x + 1, by + 1, (int) Math.round((w - 2) * afterMin), 4, afterMin > 0.5 ? Theme.GOOD : afterMin > 0.2 ? Theme.CONFLICT : Theme.DANGER);
		}
		return y + 36;
	}

	/** The opponent's team during team preview (names in the opponent's colour). */
	private void theirPreview(DrawContext g, int cx, int y) {
		JsonObject them = side("p2");
		if (them == null) return;
		List<String> names = new ArrayList<>();
		for (JsonElement e : them.getAsJsonArray("team")) names.add(e.getAsJsonObject().get("species").getAsString());
		String all = String.join(" · ", names);
		if (Gfx.width(all) <= previewW - 16 || names.size() < 4) {
			Gfx.textCentered(g, s.trainer.name + "'s team", cx, y - 11, Theme.LOG_FOE);
			Gfx.textCentered(g, Gfx.trim(all, previewW - 16), cx, y, Theme.TEXT_DIM);
		} else {
			int half = (names.size() + 1) / 2;
			Gfx.textCentered(g, s.trainer.name + "'s team", cx, y - 21, Theme.LOG_FOE);
			Gfx.textCentered(g, Gfx.trim(String.join(" · ", names.subList(0, half)), previewW - 16), cx, y - 10, Theme.TEXT_DIM);
			Gfx.textCentered(g, Gfx.trim(String.join(" · ", names.subList(half, names.size())), previewW - 16), cx, y, Theme.TEXT_DIM);
		}
	}


	/** " · 34-41%" for the move button of that slot (from the damage calculator). */
	private String damageSuffix(int slot) {
		JsonObject c = s.calc;
		if (c == null || !Config.get().calc) return "";
		JsonArray mine = c.getAsJsonArray("mine");
		if (slot >= mine.size()) return "";
		JsonObject e = mine.get(slot).getAsJsonObject();
		if (e.has("immune") && e.get("immune").getAsBoolean()) return "no effect";
		if (!e.has("minPct")) return "";
		int k = e.has("eff") ? e.get("eff").getAsInt() : 0;
		return pctRange(e) + (k > 0 ? " x" + (1 << k) : k < 0 ? " x" + (k == -1 ? "0.5" : "0.25") : "");
	}

	private static String pctRange(JsonObject e) {
		double a = e.get("minPct").getAsDouble(), b = e.get("maxPct").getAsDouble();
		return fmt(a) + "-" + fmt(b) + "%";
	}

	private static String fmt(double v) {
		return v >= 100 || v == Math.floor(v) ? String.valueOf((int) Math.round(v)) : String.format(Locale.ROOT, "%.1f", v);
	}

	/** "Super effective x2", "Normal", "Not very effective x0.5", "No effect" (empty for status moves). */
	private static String effText(JsonObject e) {
		if (e.get("immune").getAsBoolean()) return "No effect";
		if (!e.has("eff")) return "";
		int k = e.get("eff").getAsInt();
		if (k > 0) return "Super effective x" + (1 << k);
		if (k < 0) return "Not very effective x" + (k == -1 ? "0.5" : "0.25");
		return "Normal";
	}

	private static int effColor(JsonObject e) {
		if (e.get("immune").getAsBoolean()) return Theme.TEXT_MUTED;
		int k = e.has("eff") ? e.get("eff").getAsInt() : 0;
		return k > 0 ? Theme.ACCENT_LIGHT : k < 0 ? Theme.TEXT_MUTED : Theme.TEXT_DIM;
	}

	/** "always hits" / "80% to hit". */
	private static String accText(JsonObject e) {
		if (!e.has("acc")) return "";
		String a = e.get("acc").getAsString();
		return a.equals("always") ? "always hits" : a + "% to hit";
	}

	private static int accColor(JsonObject e) {
		if (!e.has("acc") || e.get("acc").getAsString().equals("always")) return Theme.TEXT_DIM;
		int a = e.get("acc").getAsInt();
		return a >= 100 ? Theme.TEXT_DIM : a >= 80 ? Theme.TEXT_DIM : Theme.CONFLICT;
	}

	private static String evText(JsonObject evs) {
		List<String> parts = new ArrayList<>();
		String[] keys = {"hp", "atk", "def", "spa", "spd", "spe"}, names = {"HP", "Atk", "Def", "SpA", "SpD", "Spe"};
		for (int i = 0; i < 6; i++) if (evs.has(keys[i]) && evs.get(keys[i]).getAsInt() > 0) parts.add(evs.get(keys[i]).getAsInt() + " " + names[i]);
		return parts.isEmpty() ? "" : String.join("/", parts);
	}

	private int tag(DrawContext g, int x, int y, String text, int color) {
		int w = Gfx.width(text) + 8;
		if (x + w > width - Math.min(170, width / 3) - 2 * M) return x;
		Gfx.box(g, x, y, w, 12, Theme.PANEL_LIGHT, Theme.PANEL_BORDER);
		Gfx.text(g, text, x + 4, y + 2, color);
		return x + w + 4;
	}

	// --- model animations: the session's events, one after the other ----------------------------------------------
	private final java.util.ArrayDeque<Object[]> animQueue = new java.util.ArrayDeque<>();   // {time, side, kind, name}
	private long animCursor;
	private final long[] faintUntil = new long[2];
	/** Test bench: what was started, in order. */
	public final List<String> animsPlayed = new ArrayList<>();

	private static boolean sameMon(String a, String b) {
		String x = dev.pox.poxbattle.data.Data.toId(a), y = dev.pox.poxbattle.data.Data.toId(b);
		return !x.isEmpty() && !y.isEmpty() && (x.startsWith(y) || y.startsWith(x));
	}

	private void playAnims(JsonObject foe, JsonObject mine) {
		long now = System.currentTimeMillis();
		if (!Config.get().modelAnimations) { s.anims.clear(); animQueue.clear(); return; }
		String[] e;
		while ((e = s.anims.poll()) != null) {
			if (animCursor < now) animCursor = now;
			if (animCursor > now + 5000) animCursor = now + 5000;   // a long turn does not queue up for ever
			long at = animCursor;
			switch (e[1]) {
				case "recoil" -> { at = animCursor - 200; animCursor += 300; }
				case "faint" -> animCursor += 700;
				case "cry" -> animCursor += 400;
				default -> animCursor += 550;
			}
			animQueue.add(new Object[]{at, e[0], e[1], e[2]});
		}
		if (animsPlayed.size() > 200) animsPlayed.clear();
		while (!animQueue.isEmpty() && (long) animQueue.peek()[0] <= now) {
			Object[] a = animQueue.poll();
			String side = (String) a[1], kind = (String) a[2];
			JsonObject act = side.equals("p1") ? mine : foe;
			// only for the Pokemon that is on the stage (it may have been switched out in the same turn)
			if (act == null) animsPlayed.add(side + " " + kind + " (nobody on the stage)");
			else if (!(sameMon(act.get("species").getAsString(), (String) a[3]) || (act.has("name") && sameMon(act.get("name").getAsString(), (String) a[3])))) animsPlayed.add(side + " " + kind + " skipped: " + a[3] + " is not " + act.get("species").getAsString());
			if (act == null || !(sameMon(act.get("species").getAsString(), (String) a[3]) || (act.has("name") && sameMon(act.get("name").getAsString(), (String) a[3])))) continue;
			if (kind.equals("faint")) faintUntil[side.equals("p1") ? 0 : 1] = now + 1600;
			Models.play(side, kind);
			animsPlayed.add(side + " " + kind + (Models.playing(side) ? "" : " (model has none)"));
		}
	}

	/** The two Pokemon on the field: theirs up on the right facing you, yours down on the left seen from behind (yaw 35 = front). */
	private void models(DrawContext g, int x, int y, int w, int h) {
		g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
		JsonObject foe = active("p2"), mine = active("p1");
		// each model fitted into its part of the stage: theirs up right, yours down left (bigger, closer)
		playAnims(foe, mine);
		long now = System.currentTimeMillis();
		Models.live = true;
		try {
			// a Pokemon that just fainted stays for its faint animation
			if (foe != null && (foe.get("hp").getAsInt() > 0 || now < faintUntil[1]))
				Models.drawFit(g, "p2", foe.get("species").getAsString(), Set.of(), x + (int) (w * 0.55f), y + (int) (h * 0.22f), (int) (w * 0.30f), (int) (h * 0.40f), 0.9f, 35);
			if (mine != null && (mine.get("hp").getAsInt() > 0 || now < faintUntil[0]))
				Models.drawFit(g, "p1", mine.get("species").getAsString(), look(mine.get("species").getAsString()), x + (int) (w * 0.08f), y + (int) (h * 0.36f), (int) (w * 0.38f), (int) (h * 0.60f), 0.9f, 215);
		} finally {
			Models.live = false;
		}
		g.draw();
		g.disableScissor();
		// the models write depth: clear it so panels and buttons drawn later are never hidden behind a model
		com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, net.minecraft.client.MinecraftClient.IS_SYSTEM_MAC);
	}

	/** Head shown for one of your Pokemon in the lists: its Mega when it holds the Mega Stone (before it evolves too). */
	private String shownMine(String species) {
		for (TeamSet t : s.myTeam) if (Data.toId(t.species).equals(Data.toId(species))) return Data.get().lookSpecies(t);
		return species;
	}

	/** Display name of a Pokemon's item from the state (your own Pokemon: you know it). */
	private static String itemName(JsonObject p) {
		String id = p.has("item") ? p.get("item").getAsString() : "";
		if (id.isEmpty()) return "";
		Data.Named n = Data.get().itemById.get(id);
		return n == null ? id : n.name();
	}

	/** Possible speed of one opposing Pokemon {low, high}, or null when its species is unknown. */
	int[] speedRange(JsonObject p, String item) {
		Data.Species sp = Data.get().speciesById.get(Data.toId(p.get("species").getAsString()));
		if (sp == null) return null;
		int base = sp.stats().getOrDefault("spe", 0), lv = p.get("level").getAsInt();
		double lo = speedStat(base, lv, 0, 1.0), hi = speedStat(base, lv, 252, 1.1);
		if ("Choice Scarf".equals(item)) { lo *= 1.5; hi *= 1.5; }
		if (p.get("active").getAsBoolean()) {
			int b = p.getAsJsonObject("boosts").has("spe") ? p.getAsJsonObject("boosts").get("spe").getAsInt() : 0;
			double mul = b >= 0 ? (2 + b) / 2.0 : 2.0 / (2 - b);
			lo *= mul; hi *= mul;
		}
		if ("par".equals(p.get("status").getAsString())) { lo *= 0.5; hi *= 0.5; }
		return new int[]{(int) lo, (int) hi};
	}

	/** Who is faster: 1 you, -1 the opponent, 0 open (its speed training decides) - or 2 when nothing is on the field. */
	private int speedCheck(JsonObject mine, JsonObject foe) {
		if (mine == null || foe == null || mine.get("fainted").getAsBoolean() || foe.get("fainted").getAsBoolean()) return 2;
		JsonObject k = foe.getAsJsonObject("known");
		int[] r = speedRange(foe, k.get("item").isJsonNull() ? "" : k.get("item").getAsString());
		if (r == null) return 2;
		int my = mine.get("speed").getAsInt();
		return my > r[1] ? 1 : my < r[0] ? -1 : 0;
	}

	private boolean trickRoom() {
		if (s.state == null || !s.state.has("pseudo")) return false;
		for (JsonElement e : s.state.getAsJsonArray("pseudo")) if ("trickroom".equals(e.getAsString())) return true;
		return false;
	}

	/**
	 * Under the opponent's plate: do you outspeed it? Your Pokemon's real speed against the opponent's possible range
	 * (no speed training .. full speed, with Choice Scarf / boosts / paralysis as far as the battle showed them).
	 */
	final class SpeedTag extends Comp {
		private boolean hidden() {
			return !Config.get().speedCheck || !s.started || s.failed || !s.winner.isEmpty()
				|| s.myChoices.stream().anyMatch(c -> c.startsWith("team ")) || speedCheck(active("p1"), active("p2")) == 2;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			if (hidden()) return;
			JsonObject mine = active("p1"), foe = active("p2");
			int c = speedCheck(mine, foe);
			boolean tr = trickRoom();
			int first = tr ? -c : c;   // who moves first with moves of the same priority
			int col = first > 0 ? Theme.GOOD : first < 0 ? Theme.DANGER : Theme.CONFLICT;
			String text = c == 0 ? "Speed open" : tr ? (c > 0 ? "Faster - moves last" : "Slower - moves first") : c > 0 ? "Faster" : "Slower";
			JsonObject k = foe.getAsJsonObject("known");
			int[] r = speedRange(foe, k.get("item").isJsonNull() ? "" : k.get("item").getAsString());
			String nums = mine.get("speed").getAsInt() + " vs " + (r[0] == r[1] ? "" + r[0] : r[0] + "-" + r[1]);
			Gfx.box(g, x, y, w, h, Theme.PANEL, col);
			Gfx.fill(g, x + 1, y + 1, 3, h - 2, col);
			Gfx.icon(g, Icon.BOLT, x + 6, y + (h - 9) / 2, 9, col, col);
			int tx = x + 17;
			boolean both = Gfx.width(text) + Gfx.width(nums) + 26 <= w;
			Gfx.text(g, Gfx.trim(text, w - 21), tx, y + (h - 8) / 2, col);
			if (both) Gfx.textRight(g, nums, x + w - 4, y + (h - 8) / 2, Theme.TEXT_DIM);
		}

		@Override
		public String tooltipAt(double mx, double my) {
			if (hidden()) return null;
			JsonObject mine = active("p1"), foe = active("p2");
			JsonObject k = foe.getAsJsonObject("known");
			boolean scarf = !k.get("item").isJsonNull() && "Choice Scarf".equals(k.get("item").getAsString());
			int[] r = speedRange(foe, k.get("item").isJsonNull() ? "" : k.get("item").getAsString());
			int c = speedCheck(mine, foe);
			String me = mine.get("species").getAsString(), it = foe.get("species").getAsString();
			return "Your " + me + ": " + mine.get("speed").getAsInt() + " Speed (real, with item, boosts and status)"
				+ "\n" + it + ": " + r[0] + " (no speed training) to " + r[1] + " (full speed, +Spe nature)"
				+ (scarf ? "\nIts Choice Scarf is counted" : k.get("item").isJsonNull() ? "\nIts item is not known yet - a Choice Scarf would make it 1.5x faster" : "")
				+ "\n" + (c > 0 ? "You are faster whatever its training is" : c < 0 ? "It is faster whatever its training is" : "Open: its speed training decides")
				+ (trickRoom() ? "\nTrick Room: the slower Pokemon moves first" : "")
				+ "\nPriority moves (Sucker Punch, Extreme Speed ...) still go before normal moves";
		}
	}


	/** Speed stat at level lv: 31 IVs; low = no EVs, neutral nature; high = 252 EVs, speed nature. */
	static int speedStat(int base, int lv, int ev, double nature) {
		return (int) Math.floor((Math.floor((2 * base + 31 + ev / 4) * lv / 100.0) + 5) * nature);
	}

	/**
	 * The opponent's team as far as you know it (team preview, or the Pokemon it sent out): head, HP, item / ability
	 * the battle showed, the moves it used and how fast it can be (range from no to full speed training, times Choice
	 * Scarf / boosts / paralysis when known), compared with your Pokemon on the field.
	 */
	class TheirTeam extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			JsonObject side = side("p2"), mine = active("p1");
			if (side == null) return;
			JsonArray team = side.getAsJsonArray("team");
			int rh = Math.max(30, Math.min(48, h / 6));
			int mySpeed = mine == null ? -1 : mine.get("speed").getAsInt();
			for (int i = 0; i < team.size() && i < 6; i++) {
				JsonObject p = team.get(i).getAsJsonObject();
				int ry = y + i * rh;
				boolean known = s.rules.preview || p.get("revealed").getAsBoolean();
				boolean fainted = p.get("fainted").getAsBoolean(), active = p.get("active").getAsBoolean();
				Gfx.box(g, x, ry, w, rh - 2, active ? Theme.FOE_FILL : Theme.INPUT_BG, active ? Theme.FOE_BORDER : Theme.PANEL_BORDER);
				if (!known) { Gfx.text(g, "?", x + 6, ry + 4, Theme.TEXT_MUTED); continue; }
				String species = p.get("species").getAsString();
				int head = Math.min(20, rh - 6), tx = x + 4;
				if (Config.get().models && Models.portrait(g, "foe", species, Set.of(), x + 2, ry + 2, head, true)) tx = x + head + 5;
				int hpPct = pct(p);
				if (rh >= 40 && ry + rh - 13 > ry + 24) {
					List<String> types = new ArrayList<>();
					for (JsonElement t : p.getAsJsonArray("types")) types.add(t.getAsString());
					TypeChips.drawRight(g, types, x + w - 4, ry + rh - 14, true);
				}
				Gfx.textRight(g, fainted ? "fainted" : hpPct + "%", x + w - 4, ry + 3, fainted ? Theme.TEXT_MUTED : hpPct > 50 ? Theme.GOOD : hpPct > 20 ? Theme.CONFLICT : Theme.DANGER);
				Gfx.text(g, Gfx.trim(species, x + w - 30 - tx), tx, ry + 3, fainted ? Theme.TEXT_MUTED : Theme.LOG_FOE);
				JsonObject k = p.getAsJsonObject("known");
				String item = k.get("item").isJsonNull() ? "" : k.get("item").getAsString();
				String ability = k.get("ability").isJsonNull() ? "" : k.get("ability").getAsString();
				int ly = ry + 13;
				// item (icon + name) and ability, as far as the battle showed them
				int ix = tx;
				if (!item.isEmpty() && ItemIcons.draw(g, item, ix, ly - 1, 9)) ix += 11;
				String info = (item.isEmpty() ? "" : item) + (ability.isEmpty() ? "" : (item.isEmpty() ? "" : " · ") + ability);
				if (!info.isEmpty() && ly + 8 <= ry + rh - 2) { Gfx.text(g, Gfx.trim(info, x + w - 4 - ix), ix, ly, Theme.LOG_EFFECT); ly += 10; }
				// moves used so far
				List<String> used = new ArrayList<>();
				for (JsonElement m : p.getAsJsonArray("moves")) if (m.getAsJsonObject().get("used").getAsBoolean()) used.add(m.getAsJsonObject().get("name").getAsString());
				if (!used.isEmpty() && ly + 8 <= ry + rh - 2) { Gfx.text(g, Gfx.trim(String.join(", ", used), x + w - 4 - tx), tx, ly, Theme.WHITE); ly += 10; }
				// speed range
				if (!fainted && ly + 8 <= ry + rh - 2) {
					int[] r = speedRange(p, item);
					if (r != null) {
						String cmp = mySpeed < 0 ? "" : mySpeed > r[1] ? " faster" : mySpeed < r[0] ? " slower" : " maybe";
						int col = mySpeed < 0 ? Theme.TEXT_DIM : mySpeed > r[1] ? Theme.GOOD : mySpeed < r[0] ? Theme.DANGER : Theme.CONFLICT;
						Gfx.text(g, Gfx.trim("Spe " + r[0] + "-" + r[1] + cmp, x + w - 4 - tx), tx, ly, col);
					}
				}
			}
		}

		@Override
		public String tooltipAt(double mx, double my) {
			JsonObject side = side("p2");
			if (side == null) return null;
			JsonArray team = side.getAsJsonArray("team");
			int rh = Math.max(30, Math.min(48, h / 6));
			int i = (int) ((my - y) / rh);
			if (i < 0 || i >= team.size()) return null;
			JsonObject p = team.get(i).getAsJsonObject();
			if (!(s.rules.preview || p.get("revealed").getAsBoolean())) return "Not seen yet";
			JsonObject k = p.getAsJsonObject("known");
			StringBuilder b = new StringBuilder(p.get("species").getAsString());
			b.append("\n").append(typesAndBoosts(p));
			b.append("\nItem: ").append(k.get("item").isJsonNull() ? "not seen yet" : k.get("item").getAsString());
			b.append("\nAbility: ").append(k.get("ability").isJsonNull() ? "not seen yet" : k.get("ability").getAsString());
			List<String> used = new ArrayList<>();
			for (JsonElement m : p.getAsJsonArray("moves")) if (m.getAsJsonObject().get("used").getAsBoolean()) used.add(m.getAsJsonObject().get("name").getAsString());
			b.append("\nMoves used: ").append(used.isEmpty() ? "none yet" : String.join(", ", used));
			int[] r = speedRange(p, k.get("item").isJsonNull() ? "" : k.get("item").getAsString());
			if (r != null) b.append("\nSpeed: ").append(r[0]).append(" (no speed training) to ").append(r[1]).append(" (full speed, +Spe nature)");
			JsonObject mine = active("p1");
			if (mine != null) b.append("\nYour ").append(mine.get("species").getAsString()).append(": ").append(mine.get("speed").getAsInt());
			return b.toString();
		}
	}

	/**
	 * Their team on the stage, top right: a small picture of each Pokemon with a small HP bar under it; hover shows
	 * item, ability, the moves seen so far with their PP (max with PP Ups) and the speed range.
	 */
	final class TheirStrip extends TheirTeam {
		final int cw;
		TheirStrip(int cw) { this.cw = cw; }

		private boolean hidden() { return side("p2") == null || s.myChoices.stream().anyMatch(c -> c.startsWith("team ")); }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			if (hidden()) return;
			JsonArray team = side("p2").getAsJsonArray("team");
			Gfx.box(g, x - 3, y - 3, w + 6, h + 6, Col.withAlpha(Theme.PANEL, 0xE0), Theme.PANEL_BORDER);
			int head = cw - 6;
			for (int i = 0; i < 6; i++) {
				int cx = x + i * cw + 3;
				if (i >= team.size()) continue;
				JsonObject p = team.get(i).getAsJsonObject();
				boolean known = s.rules.preview || p.get("revealed").getAsBoolean();
				boolean fainted = p.get("fainted").getAsBoolean(), active = p.get("active").getAsBoolean();
				boolean hov = mx >= cx - 3 && mx < cx - 3 + cw && my >= y && my < y + h;
				Gfx.box(g, cx, y, head, head, active ? Theme.FOE_FILL : hov ? Theme.ROW_HOVER : Theme.INPUT_BG, active ? Theme.FOE_BORDER : Theme.PANEL_BORDER);
				int hpPct = pct(p);
				if (!known) {
					Gfx.textCentered(g, "?", cx + head / 2, y + head / 2 - 4, Theme.TEXT_MUTED);
				} else if (Config.get().models) {
					Models.portrait(g, "foe", p.get("species").getAsString(), Set.of(), cx + 1, y + 1, head - 2, true);
					if (fainted) Gfx.fill(g, cx + 1, y + 1, head - 2, head - 2, Col.withAlpha(Theme.BG, 0xB0));
				} else {
					Gfx.textCentered(g, Gfx.trim(p.get("species").getAsString(), head - 2), cx + head / 2, y + head / 2 - 4, Theme.LOG_FOE);
				}
				// small HP bar under the picture
				int by = y + head + 2;
				Gfx.fill(g, cx, by, head, 3, Theme.PANEL_LIGHT);
				if (known && !fainted) Gfx.fill(g, cx, by, Math.max(1, head * hpPct / 100), 3, hpPct > 50 ? Theme.GOOD : hpPct > 20 ? Theme.CONFLICT : Theme.DANGER);
				String t = !known ? "?" : fainted ? "KO" : hpPct + "%";
				var m = g.getMatrices();
				m.push();
				m.translate(cx + head / 2f, by + 4, 0);
				m.scale(0.75f, 0.75f, 1);
				Gfx.textCentered(g, t, 0, 0, fainted || !known ? Theme.TEXT_MUTED : Theme.TEXT_DIM);
				m.pop();
			}
		}

		@Override
		public boolean over(double mx, double my) { return !hidden() && super.over(mx, my); }

		@Override
		public String tooltipAt(double mx, double my) {
			if (hidden()) return null;
			JsonArray team = side("p2").getAsJsonArray("team");
			int i = (int) ((mx - x) / cw);
			if (i < 0 || i >= team.size()) return null;
			JsonObject p = team.get(i).getAsJsonObject();
			if (!(s.rules.preview || p.get("revealed").getAsBoolean())) return "Not seen yet";
			JsonObject k = p.getAsJsonObject("known");
			StringBuilder b = new StringBuilder(p.get("species").getAsString().toUpperCase(Locale.ROOT));
			b.append(p.get("fainted").getAsBoolean() ? "  fainted" : "  " + pct(p) + "% HP");
			b.append("\n").append(typesAndBoosts(p));
			b.append("\nItem: ").append(k.get("item").isJsonNull() ? "not seen yet" : k.get("item").getAsString());
			b.append("\nAbility: ").append(k.get("ability").isJsonNull() ? "not seen yet" : k.get("ability").getAsString());
			int seen = 0, total = 0;
			StringBuilder mv = new StringBuilder();
			for (JsonElement e : p.getAsJsonArray("moves")) {
				JsonObject m = e.getAsJsonObject();
				total++;
				if (!m.get("used").getAsBoolean()) continue;
				seen++;
				int max = m.has("maxpp") ? m.get("maxpp").getAsInt() : 0, now = m.has("pp") ? m.get("pp").getAsInt() : max;
				mv.append("\n   ").append(m.get("name").getAsString()).append("   PP ").append(now).append(" / ").append(max);
			}
			b.append("\nSeen moves").append(seen == 0 ? ": none yet" : ":").append(mv);
			if (seen > 0 && seen < Math.max(4, total)) b.append("\n   ").append(Math.max(4, total) - seen).append(" not seen yet · max PP with PP Ups");
			int[] r = speedRange(p, k.get("item").isJsonNull() ? "" : k.get("item").getAsString());
			if (r != null) {
				b.append("\nSpeed ").append(r[0]).append(" - ").append(r[1]);
				JsonObject mine = active("p1");
				if (mine != null) b.append(" · your ").append(mine.get("species").getAsString()).append(" ").append(mine.get("speed").getAsInt());
			}
			return b.toString();
		}
	}

	/** Skin and shiny of your Pokemon as set in the team builder (found by species, or its base after a Mega Evolution). */
	private Set<String> look(String species) {
		Data d = Data.get();
		Data.Species now = d.speciesById.get(Data.toId(species));
		for (TeamSet t : s.myTeam) {
			Data.Species sp = d.speciesById.get(Data.toId(t.species));
			boolean same = Data.toId(t.species).equals(Data.toId(species))
				|| (sp != null && now != null && Data.toId(sp.base() == null ? sp.name() : sp.base()).equals(Data.toId(now.base() == null ? now.name() : now.base())));
			if (!same) continue;
			Set<String> out = new HashSet<>();
			if (!t.skin.isEmpty() && Data.toId(t.species).equals(Data.toId(species))) out.add(t.skin);
			if (t.shiny) out.add("shiny");
			return out;
		}
		return Set.of();
	}

	private void monPanel(DrawContext g, JsonObject p, int x, int y, int w, boolean mine) {
		Gfx.box(g, x, y, w, 44, Theme.PANEL, mine ? Theme.ACCENT : Theme.FOE_BORDER);
		if (p == null) return;
		Gfx.text(g, Gfx.trim(p.get("species").getAsString(), w - 50), x + 6, y + 5, mine ? Theme.ACCENT_LIGHT : Theme.LOG_FOE);
		Gfx.textRight(g, "Lv " + p.get("level").getAsInt(), x + w - 6, y + 5, Theme.TEXT_DIM);
		float target = p.get("maxhp").getAsInt() == 0 ? 0 : p.get("hp").getAsFloat() / p.get("maxhp").getAsFloat();
		String key = p.get("uuid").getAsString();
		float shown = shownHp.getOrDefault(key, target);
		if (Config.get().animations) shown += (target - shown) * 0.12f; else shown = target;
		if (Math.abs(shown - target) < 0.002f) shown = target;
		shownHp.put(key, shown);
		int bw = w - 12;
		Gfx.box(g, x + 6, y + 17, bw, 6, Theme.INPUT_BG, Theme.PANEL_BORDER);
		int col = shown > 0.5f ? Theme.GOOD : shown > 0.2f ? Theme.CONFLICT : Theme.DANGER;
		Gfx.fill(g, x + 7, y + 18, Math.max(0, Math.round((bw - 2) * shown)), 4, col);
		String hp = mine ? p.get("hp").getAsInt() + " / " + p.get("maxhp").getAsInt() + " HP" : Math.round(target * 100) + "%";
		List<String> types = new ArrayList<>();
		for (JsonElement t : p.getAsJsonArray("types")) types.add(t.getAsString());
		int chipsLeft = TypeChips.drawRight(g, types, x + w - 6, y + 27, w < 150);
		int tx = x + 6;
		Gfx.text(g, hp, tx, y + 28, Theme.TEXT_DIM);
		tx += Gfx.width(hp) + 6;
		String status = p.get("status").getAsString();
		if (!status.isEmpty()) { Gfx.text(g, status.toUpperCase(Locale.ROOT), tx, y + 28, Theme.CONFLICT); tx += Gfx.width(status) + 10; }
		JsonObject boosts = p.getAsJsonObject("boosts");
		StringBuilder b = new StringBuilder();
		for (String k : new String[]{"atk", "def", "spa", "spd", "spe"}) {
			int v = boosts.has(k) ? boosts.get(k).getAsInt() : 0;
			if (v != 0) b.append(k.substring(0, 1).toUpperCase(Locale.ROOT)).append(k.substring(1)).append(v > 0 ? "+" : "").append(v).append(' ');
		}
		if (b.length() > 0) Gfx.text(g, Gfx.trim(b.toString().trim(), chipsLeft - 4 - tx), tx, y + 28, Theme.ACCENT_LIGHT);
	}

	private static int pct(JsonObject p) {
		int max = p.get("maxhp").getAsInt();
		return max == 0 ? 0 : Math.round(p.get("hp").getAsInt() * 100f / max);
	}

	private static String nice(String id) {
		String s = switch (id) {
			case "raindance" -> "Rain"; case "sunnyday" -> "Sun"; case "sandstorm" -> "Sandstorm"; case "snow", "snowscape" -> "Snow";
			case "stealthrock" -> "Stealth Rock"; case "toxicspikes" -> "Toxic Spikes"; case "stickyweb" -> "Sticky Web";
			case "reflect" -> "Reflect"; case "lightscreen" -> "Light Screen"; case "auroraveil" -> "Aurora Veil"; case "tailwind" -> "Tailwind";
			case "electricterrain" -> "Electric Terrain"; case "grassyterrain" -> "Grassy Terrain"; case "mistyterrain" -> "Misty Terrain";
			case "psychicterrain" -> "Psychic Terrain"; default -> id.isEmpty() ? id : Character.toUpperCase(id.charAt(0)) + id.substring(1);
		};
		return s;
	}

	@Override
	protected String status() {
		if (s.failed) return "Error: " + s.error;
		if (!s.winner.isEmpty()) return "Battle over";
		return s.opponentThinking ? s.trainer.name + " is thinking..." + (s.canTakeBack ? " · Z: take your choice back" : "") : "Keys 1-4 move · Shift+1-6 switch · Enter confirm · M Mega" + (Config.get().calc ? " · hover a move: damage · C crit" : "");
	}

	@Override
	protected String statusRight() { return "Showdown engine (Cobblemon) · Delta data"; }

	/** A flat ellipse (platform) around a middle point. */
	private static void ellipse(DrawContext g, int cx, int cy, int rx, int ry) {
		for (int dy = -ry; dy <= ry; dy++) {
			int half = (int) Math.round(rx * Math.sqrt(Math.max(0, 1 - (dy * dy) / (double) (ry * ry))));
			if (half <= 0) continue;
			Gfx.fill(g, cx - half, cy + dy, 2 * half, 1, Math.abs(dy) == ry || half < rx && dy > ry - 2 ? Theme.PANEL_BORDER : Theme.PLATFORM);
		}
	}

	/** The box left of the moves: the question of the moment, and under it the last thing that happened. */
	final class Prompt extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.PANEL, Theme.PANEL_BORDER);
			Gfx.box(g, x + 2, y + 2, w - 4, h - 4, Theme.PANEL, Theme.PANEL_BORDER);
			JsonObject mine = active("p1");
			String name = mine == null ? "" : mine.get("species").getAsString();
			String q;
			if (s.failed) q = "The battle could not start.";
			else if (!s.started) q = "Starting...";
			else if (!s.winner.isEmpty()) q = s.winner.equals(s.trainer.name) ? s.trainer.name + " won." : "You won!";
			else if (s.busy()) q = s.trainer.name + " is thinking...";
			else if (s.myChoices.stream().anyMatch(c -> c.startsWith("team "))) q = "Who goes first?";
			else if (!s.myChoices.isEmpty() && s.myChoices.stream().allMatch(c -> c.startsWith("switch"))) q = "Who comes in next?";
			else q = name.isEmpty() ? "Your move." : "What will " + name + " do?";
			int ly = y + 7;
			for (String line : Dialogs.wrap(q, w - 14)) { if (ly > y + h - 22) break; Gfx.text(g, line, x + 7, ly, Theme.WHITE); ly += 10; }
			String last = "";
			synchronized (s.log) {
				// the last thing that happened, not the turn marker
				for (int i = s.log.size() - 1; i >= 0 && last.isEmpty(); i--) if (!s.log.get(i).startsWith("\u2014")) last = s.log.get(i).replaceAll("\\u0001.|\\u0002", "");
			}
			List<String> ll = Dialogs.wrap(last, w - 14);
			int by = y + h - 7 - 10 * Math.min(2, ll.size());
			if (by >= ly + 2) for (int i = 0; i < Math.min(2, ll.size()); i++) Gfx.text(g, Gfx.trim(ll.get(i), w - 14), x + 7, by + i * 10, Theme.TEXT_MUTED);
		}
		@Override public boolean over(double mx, double my) { return false; }
	}

	/**
	 * A move: a wide frame in the colour of its type around a calm field with the name, a type label, the power and
	 * the PP. The chosen one gets a ring in the accent colour.
	 */
	static final class MoveButton extends Button {
		String type = "", pp = "";
		static final int FRAME = 3;

		private void frame(DrawContext g, int mx, int my) {
			boolean en = isEnabled(), on = isOn(), hover = en && over(mx, my);
			int tc = TypeChips.COLORS.getOrDefault(type, Theme.PANEL_BORDER);
			if (!en) tc = Col.lerp(tc, Theme.PANEL, 0.6f);
			if (on) Gfx.box(g, x - 2, y - 2, w + 4, h + 4, 0, Theme.ACCENT);
			Gfx.fill(g, x, y, w, h, tc);
			int fill = !en ? Theme.KEY_DISABLED : on ? Theme.SELECTED : hover ? Theme.ROW_HOVER : Theme.PANEL_LIGHT;
			Gfx.fill(g, x + FRAME, y + FRAME, w - 2 * FRAME, h - 2 * FRAME, Theme.PANEL_BORDER);
			Gfx.fill(g, x + FRAME + 1, y + FRAME + 1, w - 2 * FRAME - 2, h - 2 * FRAME - 2, fill);
			// corners cut, like every PoxUI box
			for (int[] c : new int[][]{{x, y}, {x + w - 1, y}, {x, y + h - 1}, {x + w - 1, y + h - 1}}) Gfx.fill(g, c[0], c[1], 1, 1, Theme.BG);
		}

		final String info;
		java.util.function.Supplier<String> rightSupplier;
		int slot;
		MoveButton(String label, String info, Runnable action) { super(label, action); this.info = info; }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			frame(g, mx, my);
			boolean en = isEnabled();
			int in = FRAME + 4;
			int nameY = y + FRAME + 3;
			int col = en ? Theme.WHITE : Theme.TEXT_MUTED;
			String right = rightSupplier == null ? "" : rightSupplier.get();
			if (keyHint != null) Gfx.textRight(g, keyHint, x + w - in, nameY, Theme.TEXT_MUTED);
			Gfx.text(g, Gfx.trim(label, w - 2 * in - (keyHint == null ? 0 : 10)), x + in, nameY, col);
			// second line: the type on its colour, power, PP and the key
			int ly = y + h - FRAME - 3 - 9, tx = x + in;   // at least 4 px under the name
			if (!type.isEmpty()) {
				String tl = TypeChips.label(type, w < 130).toUpperCase(Locale.ROOT);
				int tw = Gfx.width(tl) + 6;
				int tc = TypeChips.COLORS.getOrDefault(type, Theme.PANEL_BORDER);
				Gfx.fill(g, tx, ly - 1, tw, 10, en ? tc : Col.lerp(tc, Theme.PANEL, 0.6f));
				Gfx.text(g, tl, tx + 3, ly, Theme.ON_COLOR);
				tx += tw + 4;
			}
			// the damage against the opponent's Pokemon when known, else the move's power; PP on the right
			String mid = right.isEmpty() ? info : right;
			String ppText = pp.isEmpty() ? "" : (w >= 150 ? "PP " : "") + pp;
			int rw = Gfx.width(ppText);
			Gfx.text(g, Gfx.trim(mid, x + w - in - rw - 4 - tx), tx, ly, en ? Theme.TEXT_DIM : Theme.TEXT_MUTED);
			Gfx.textRight(g, ppText, x + w - in, ly, en ? Theme.TEXT : Theme.TEXT_MUTED);
		}
		String keyHint;
	}
}
