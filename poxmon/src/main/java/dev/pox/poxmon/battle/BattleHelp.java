package dev.pox.poxmon.battle;

import com.google.gson.JsonObject;
import dev.pox.poxmon.Config;
import dev.pox.poxmon.PoxMon;
import dev.pox.poxmon.cobble.Dex;
import dev.pox.poxmon.cobble.R;
import dev.pox.poxmon.cobble.SpeciesData;
import dev.pox.poxmon.pc.Draw;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Theme;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.LightType;
import dev.pox.poxmon.core.PoxHud;
import dev.pox.poxmon.core.PoxPanel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Battle helpers (owner's choice: drafts A + B): opponent, stat-stage and catch-rate panels on the HUD (PoxPanels,
 * movable in "Move HUD"), a tooltip on Cobblemon's move buttons, and a damage overlay toggled with B. Replaces the
 * separate move-inspector and catch-rate mods. Unknown opponent values are shown as ranges (no investment .. full
 * investment), never as guessed sets.
 */
public final class BattleHelp {
	private BattleHelp() {}

	static final String BATTLE_GUI = "com.cobblemon.mod.common.client.gui.battle.BattleGUI";
	static final String SWITCH_SELECTION = "com.cobblemon.mod.common.client.gui.battle.subscreen.BattleSwitchPokemonSelection";
	static final String MOVE_SELECTION = "com.cobblemon.mod.common.client.gui.battle.subscreen.BattleMoveSelection";
	static final String P_FOE = "poxmon:opponent", P_STAGES = "poxmon:stages", P_CATCH = "poxmon:catch", P_DMG = "poxmon:damage";

	private static Fight fight;
	private static long lastRead;

	public static void declarePanels() {
		PoxPanel.declare(P_FOE, "PoxMon opponent", PoxPanel.row("types", "Types"), PoxPanel.row("speed", "Speed"),
			PoxPanel.row("ability", "Possible abilities"), PoxPanel.row("weak", "Weaknesses"));
		PoxPanel.declare(P_STAGES, "PoxMon stat changes");
		PoxPanel.declare(P_CATCH, "PoxMon catch rate");
		PoxPanel.declare(P_DMG, "PoxMon damage", PoxPanel.row("mine", "Your moves"), PoxPanel.row("theirs", "Their moves on you"),
			PoxPanel.row("field", "Weather, terrain, screens"));
	}

	public static void benchRefresh() {
		fight = Fight.read();
	}

	public static String benchMove(dev.pox.poxmon.cobble.Mon.MoveInfo mv) {
		Fight f = fight();
		if (f == null) return "no fight";
		MoveCalc m = calcMove(f, mv);
		return m.name + " " + m.hitsText() + " one " + fmt(m.perMin) + "-" + fmt(m.perMax) + " all " + fmt(m.minPct) + "-" + fmt(m.maxPct) + " avg " + fmt(m.avgPct);
	}

	/** Bench: each own move with PoxMon's estimate and the engine's numbers, the speeds, their moves. */
	public static String benchNumbers() {
		Fight f = fight();
		if (f == null || f.me == null) return "no fight";
		StringBuilder b = new StringBuilder("engine " + (Sim.last(f) != null ? "yes" : "no (" + Sim.state + ")") + " |");
		for (var mv : f.me.moves) {
			benchNoEngine = true;
			MoveCalc est = calcMove(f, mv);
			benchNoEngine = false;
			MoveCalc m = calcMove(f, mv);
			b.append(" ").append(m.name).append(": est ").append(fmt(est.minPct)).append("-").append(fmt(est.maxPct))
				.append(m.sim ? " engine " + fmt(m.minPct) + "-" + fmt(m.maxPct) + (m.hits != null ? " " + m.hitsText() : "") : " (no engine)").append(";");
		}
		JsonObject r = Sim.last(f), e = Sim.mine(r, f.me.uuid);
		if (e != null) {
			b.append(" | speed mine ").append((int) Sim.num(e, "speed")).append(" foe ").append((int) Sim.num(r.getAsJsonObject("foe"), "speed"))
				.append(" (est ").append(f.myStat(5)).append(" vs ").append(f.foeRange(5)[0]).append("-").append(f.foeRange(5)[1]).append(") | theirs");
			if (e.has("theirs")) for (var x : e.getAsJsonArray("theirs"))
				b.append(" ").append(Sim.str(x.getAsJsonObject(), "id")).append(" ").append(fmt(Sim.num(x.getAsJsonObject(), "min"))).append("-")
					.append(fmt(Sim.num(x.getAsJsonObject(), "max")));
			b.append(" | foe set: ").append(Sim.str(r.getAsJsonObject("foe"), "ability")).append(" / ").append(Sim.str(r.getAsJsonObject("foe"), "item"));
		}
		return b.toString();
	}

	public static Fight fight() {
		long now = System.currentTimeMillis();
		if (now - lastRead > 200) {
			lastRead = now;
			try {
				fight = Fight.read();
				Sim.get(fight); // asks the battle engine again when the position changed
			} catch (Throwable t) {
				fight = null;
				PoxMon.LOG.warn("PoxMon: battle read failed: {}", t.toString());
			}
		}
		return fight;
	}

	public static void attach(Screen screen) {
		if (!R.isInstance(screen, BATTLE_GUI)) return;
		ScreenEvents.afterRender(screen).register((s, g, mx, my, delta) -> {
			try {
				Fight f = fight();
				if (f == null) return;
				if (Config.get().bestMove) bestMove(g, s, f);
				if (Config.get().moveTooltips) moveTooltip(s, g, f, mx, my);
				if (Config.get().switchPreview && R.isInstance(R.call(s, "getCurrentActionSelection"), SWITCH_SELECTION)) switchPreview(g, f, s.width, s.height);
			} catch (Throwable t) {
				PoxMon.LOG.warn("PoxMon: battle overlay error: {}", t.toString());
			}
		});
		ScreenKeyboardEvents.afterKeyPress(screen).register((s, key, scan, mods) -> {
			if (PoxMon.calcKey != null && !PoxMon.calcKey.isUnbound() && PoxMon.calcKey.matchesKey(key, scan)) toggleDamage();
		});
	}

	/** Optional key (unbound by default): damage panel on / off, same as the setting. */
	public static void toggleDamage() {
		Config c = Config.get();
		c.damagePanel = !c.damagePanel;
		c.save();
	}

	// ------------------------------------------------------------------ HUD panels

	public static void hud(DrawContext g, RenderTickCounter tick) {
		Config c = Config.get();
		if (!(c.opponentPanel || c.statPanel || c.catchPanel || c.damagePanel)) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.options.hudHidden) return;
		Fight f = fight();
		if (f == null || f.foeSpecies.isEmpty()) return;
		int sw = g.getScaledWindowWidth();
		int y = 64;
		if (c.opponentPanel) {
			int[] yy = {y};
			PoxHud.draw(g, P_FOE, "PoxMon opponent", () -> yy[0] += foePanel(g, f, sw - 166, yy[0]) + 4);
			y = yy[0];
		}
		if (c.catchPanel && f.wild) {
			int yy = y;
			PoxHud.draw(g, P_CATCH, "PoxMon catch rate", () -> catchPanel(g, f, sw - 166, yy));
		}
		int ly = 64;
		if (c.damagePanel && f.me != null) {
			int[] yy = {ly};
			PoxHud.draw(g, P_DMG, "PoxMon damage", () -> yy[0] += damagePanel(g, f, 6, yy[0]) + 4);
			ly = yy[0];
		}
		if (c.statPanel && (anyStage(f.myStages) || anyStage(f.foeStages))) {
			int sy = ly;
			PoxHud.draw(g, P_STAGES, "PoxMon stat changes", () -> stagePanel(g, f, 6, sy));
		}
	}

	private static boolean anyStage(int[] s) {
		for (int v : s) if (v != 0) return true;
		return false;
	}

	private static int foePanel(DrawContext g, Fight f, int x, int y) {
		PoxPanel.Builder p = PoxPanel.begin(P_FOE, 160);
		p.header("OPPONENT" + (f.wild ? " - WILD" : ""), "Lv. " + f.foeLevel);
		p.text("name", f.foeName, PoxPanel.TEXT);
		List<String> types = f.foeTypes;
		p.custom("types", 12, (gg, px, py, pw) -> {
			int cx = px;
			for (String t : types) cx += Draw.chip(gg, t, cx, py) + 2;
		});
		if (f.me != null) {
			JsonObject r0 = Sim.last(f), mineE = Sim.mine(r0, f.me.uuid);
			boolean tr = BattleLog.trickRoom;
			if (mineE != null) {
				// the engine's speeds: boosts, paralysis, Tailwind, items and abilities (the opponent's most likely set)
				int mine = (int) Sim.num(mineE, "speed"), theirs = (int) Sim.num(r0.getAsJsonObject("foe"), "speed");
				boolean first = tr ? mine < theirs : mine > theirs;
				String who = mine == theirs ? "speed tie" : first ? "you first" : "they first";
				p.row("speed", "Speed", who + (tr ? " (Trick Room)" : ""), PoxPanel.TEXT_DIM,
					mine == theirs ? Theme.TEXT_DIM : first ? Theme.GOOD : Theme.CONFLICT);
				String item = Sim.str(r0.getAsJsonObject("foe"), "item");
				String guess = BattleLog.of(f.foeName).itemId.isEmpty() && item.equals("choicescarf") ? " (if Scarf)" : "";
				p.row("speed", "", mine + " vs ~" + theirs + guess, PoxPanel.TEXT_DIM, PoxPanel.TEXT_DIM);
			} else {
				int mine = f.myStat(5);
				if (BattleLog.allySide.contains("tailwind")) mine *= 2;
				int[] r = f.foeRange(5);
				if (f.foeStatus.contains("paraly")) r = new int[] {r[0] / 2, r[1] / 2};
				if (BattleLog.foeSide.contains("tailwind")) r = new int[] {r[0] * 2, r[1] * 2};
				boolean first = tr ? mine < r[0] : mine > r[1], last = tr ? mine > r[1] : mine < r[0];
				String who = first ? "you first" : last ? "they first" : "could go either way";
				int col = first ? Theme.GOOD : last ? Theme.CONFLICT : Theme.TEXT_DIM;
				p.row("speed", "Speed", who + (tr ? " (Trick Room)" : ""), PoxPanel.TEXT_DIM, col);
				p.row("speed", "", mine + " vs " + r[0] + "-" + r[1], PoxPanel.TEXT_DIM, PoxPanel.TEXT_DIM);
			}
		}
		SpeciesData.Info info = f.foeInfo;
		if (info != null) {
			List<String> ab = new ArrayList<>();
			for (String a : info.abilities()) ab.add(pretty(a));
			if (info.hidden() != null) ab.add(pretty(info.hidden()) + " (H)");
			p.text("ability", String.join(", ", ab), PoxPanel.TEXT_DIM);
		}
		List<String> x4 = new ArrayList<>(), x2 = new ArrayList<>(), x0 = new ArrayList<>();
		for (String t : Dex.TYPES) {
			float m = Dex.effectiveness(t, f.foeTypeArray());
			if (m >= 4) x4.add(Dex.typeLabel(t));
			else if (m >= 2) x2.add(Dex.typeLabel(t));
			else if (m == 0) x0.add(Dex.typeLabel(t));
		}
		lines(p, "x4: ", x4, Theme.GOOD);
		lines(p, "x2: ", x2, Theme.GOOD);
		lines(p, "x0: ", x0, PoxPanel.TEXT_DIM);
		BattleLog.Seen seen = BattleLog.of(f.foeName);
		if (!seen.ability.isEmpty()) p.row("ability", "Ability", seen.ability + " (seen)", PoxPanel.TEXT_DIM, Theme.CONFLICT);
		if (!seen.item.isEmpty()) p.row("ability", "Item", seen.item + " (seen)", PoxPanel.TEXT_DIM, Theme.CONFLICT);
		if (!seen.moves.isEmpty()) p.text("ability", "Moves: " + String.join(", ", seen.moves), PoxPanel.TEXT_DIM);
		if (!f.foeStatus.isEmpty()) p.text("name", "Status: " + f.foeStatus, Theme.CONFLICT);
		return p.draw(g, x, y);
	}

	/** A list of type names over as many rows as needed (three per row). */
	private static void lines(PoxPanel.Builder p, String label, List<String> types, int color) {
		for (int i = 0; i < types.size(); i += 3) {
			String part = String.join(" ", types.subList(i, Math.min(types.size(), i + 3)));
			p.row("weak", i == 0 ? label.trim() : "", part, PoxPanel.TEXT_DIM, color);
		}
	}

	/** Shown name of an ability id ("runaway" -> "Run Away"). */
	private static String pretty(String id) {
		String key = "cobblemon.ability." + id;
		String s = net.minecraft.text.Text.translatable(key).getString();
		return s.equals(key) ? cap(id) : s;
	}

	private static void stagePanel(DrawContext g, Fight f, int x, int y) {
		PoxPanel.Builder p = PoxPanel.begin(P_STAGES, 150);
		p.header("STAT CHANGES", null);
		p.row("you", "You", stages(f.myStages), PoxPanel.TEXT_DIM, PoxPanel.TEXT);
		p.row("foe", "Foe", stages(f.foeStages), PoxPanel.TEXT_DIM, PoxPanel.TEXT);
		p.draw(g, x, y);
	}

	private static String stages(int[] s) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < 7; i++) if (s[i] != 0) b.append(b.length() == 0 ? "" : " ").append(Fight.STAGE_NAMES[i]).append(s[i] > 0 ? "+" : "").append(s[i]);
		return b.length() == 0 ? "-" : b.toString();
	}

	// ------------------------------------------------------------------ catch rate

	record Ball(String name, double mult, String note) {}

	static List<Ball> balls(Fight f) {
		List<Ball> l = new ArrayList<>();
		l.add(new Ball("Ultra Ball", 2, "x2"));
		l.add(new Ball("Great Ball", 1.5, "x1.5"));
		l.add(new Ball("Poke Ball", 1, "x1"));
		MinecraftClient mc = MinecraftClient.getInstance();
		int light = 15;
		if (mc.world != null && mc.player != null) {
			BlockPos pos = mc.player.getBlockPos();
			light = Math.max(mc.world.getLightLevel(LightType.BLOCK, pos), mc.world.getLightLevel(LightType.SKY, pos) - mc.world.getAmbientDarkness());
		}
		if (light <= 7) l.add(new Ball("Dusk Ball", 3, "dark here"));
		String[] t = f.foeTypeArray();
		for (String x : t) if (x.equalsIgnoreCase("bug") || x.equalsIgnoreCase("water")) {
			l.add(new Ball("Net Ball", 3.5, "Bug / Water"));
			break;
		}
		if (f.foeLevel < 30) l.add(new Ball("Nest Ball", Math.max(1, (41 - f.foeLevel) / 10.0), "low level"));
		if (f.foeStatus.contains("sleep")) l.add(new Ball("Dream Ball", 4, "asleep"));
		if (f.foeBase[5] >= 100) l.add(new Ball("Fast Ball", 4, "fast species"));
		if (mc.player != null && mc.player.isSubmergedInWater()) l.add(new Ball("Dive Ball", 3.5, "under water"));
		l.sort((a, b) -> Double.compare(b.mult, a.mult));
		l.add(new Ball("Quick Ball", 5, "turn 1"));
		return l;
	}

	private static void catchPanel(DrawContext g, Fight f, int x, int y) {
		int rate = f.foeInfo == null ? 45 : f.foeInfo.catchRate();
		double status = Calc.statusBonus(f.foeStatus);
		int thrower = f.me == null ? 0 : f.me.level;
		PoxPanel.Builder p = PoxPanel.begin(P_CATCH, 160);
		p.header("CATCH RATE", "HP " + Math.round(f.foeHp * 100) + "%");
		int n = 0;
		for (Ball b : balls(f)) {
			if (n++ >= 7) break;
			double c = Calc.catchChance(f.foeHp, rate, b.mult, status, f.foeLevel, thrower);
			int col = c >= 0.75 ? Theme.GOOD : c >= 0.4 ? Theme.ACCENT_LIGHT : PoxPanel.TEXT_DIM;
			p.row(b.name, b.name + "  " + b.note, pct(c), PoxPanel.TEXT_DIM, col);
		}
		if (status > 1) p.text("status", "Status bonus x" + status, Theme.CONFLICT);
		p.draw(g, x, y);
	}

	static String pct(double c) {
		if (c >= 0.995) return "100%";
		if (c < 0.01) return c <= 0 ? "0%" : "<1%";
		return Math.round(c * 100) + "%";
	}

	// ------------------------------------------------------------------ moves

	/** One move against the opponent. */
	static final class MoveCalc {
		String name, type, category;
		double power, accuracy;
		int priority, pp, maxPp;
		float eff = 1;
		double minPct, maxPct;
		String ko = "";
		String id = "";
		int[] hits;              // multi-hit: Calc.hits
		double perMin, perMax;   // one hit
		double avgPct;           // average number of hits (all of them for a one-hit move)
		boolean sim;             // numbers from the battle engine (PoxBattle), not PoxMon's estimate

		String hitsText() {
			return hits == null ? "" : hits[0] == hits[1] ? "x" + hits[0] : "x" + hits[0] + "-" + hits[1];
		}
	}

	static MoveCalc calcMove(Fight f, Object template, Object inBattleMove) {
		MoveCalc m = new MoveCalc();
		m.name = R.str(R.call(template, "getDisplayName"));
		m.id = R.str(R.call(template, "getName"));
		Object type = R.call(template, "getElementalType");
		m.type = R.str(R.call(type, "getName"));
		m.category = R.str(R.call(R.call(template, "getDamageCategory"), "getName"));
		m.power = R.f(R.call(template, "getPower"), 0);
		m.accuracy = R.f(R.call(template, "getAccuracy"), 0);
		m.priority = R.i(R.call(template, "getPriority"), 0);
		m.pp = R.i(R.call(inBattleMove, "getPp"), -1);
		m.maxPp = R.i(R.call(inBattleMove, "getMaxpp"), -1);
		return damage(f, m);
	}

	/** One move of yours from the party data (current moves of the active Pokemon). */
	static MoveCalc calcMove(Fight f, dev.pox.poxmon.cobble.Mon.MoveInfo mv) {
		MoveCalc m = new MoveCalc();
		m.name = mv.name();
		Object t = BattleLog.moveByName(mv.name());
		m.id = t == null ? mv.name() : R.str(R.call(t, "getName"));
		m.type = mv.type();
		m.category = mv.category();
		m.power = mv.power();
		m.accuracy = mv.accuracy();
		m.pp = mv.pp();
		m.maxPp = mv.maxPp();
		return damage(f, m);
	}

	private static MoveCalc damage(Fight f, MoveCalc m) {
		m.eff = Dex.effectiveness(m.type, f.foeTypeArray());
		if (m.power > 0 && f.me != null && !m.category.equalsIgnoreCase("status")) {
			boolean phys = m.category.equalsIgnoreCase("physical");
			int atk = f.myStat(phys ? 1 : 3);
			int[] def = f.foeRange(phys ? 2 : 4);
			int[] hp = f.foeRange(0);
			double mod = Calc.modifier(m.type, f.me.types, f.foeTypeArray(), phys, f.myStatus.contains("burn"))
				* field(m.type, phys, f.foeTypeArray(), BattleLog.foeSide);
			int[] d = Calc.damageRange(f.me.level, m.power, atk, def[0], def[1], mod);
			m.perMin = d[0] * 100.0 / hp[1];
			m.perMax = d[1] * 100.0 / hp[0];
			m.minPct = m.perMin;
			m.maxPct = m.perMax;
			m.avgPct = (m.perMin + m.perMax) / 2;
			m.hits = Calc.hits(m.id, f.me.abilityId, f.me.heldItem);
			if (m.hits != null) {
				// Triple Kick / Axel: power x1, x2, x3 -> six times one hit in all
				double total = m.hits[3] == 1 ? 6 : 1;
				m.minPct = m.perMin * (m.hits[3] == 1 ? total : m.hits[0]);
				m.maxPct = m.perMax * (m.hits[3] == 1 ? total : m.hits[1]);
				m.avgPct = (m.perMin + m.perMax) / 2 * (m.hits[3] == 1 ? total : m.hits[2] / 10.0);
			}
			m.ko = Calc.ko(m.minPct, m.maxPct, f.foeHp * 100);
		}
		fromEngine(f, m);
		return m;
	}

	/**
	 * The battle engine's numbers for this move when it has them (PoxBattle installed): its own 16 rolls with every
	 * ability, item, boost and move formula. Multi-hit moves: the engine counts 3 hits for 2-5 (the fixed number else),
	 * so one hit is taken from that and the hit counts are worked out as before.
	 */
	static boolean benchNoEngine;

	private static void fromEngine(Fight f, MoveCalc m) {
		if (benchNoEngine) return;
		JsonObject sm = Sim.move(Sim.mine(Sim.last(f), f.me == null ? null : f.me.uuid), "moves", m.id);
		if (sm == null || Sim.flag(sm, "status")) return;
		m.sim = true;
		if (Sim.flag(sm, "immune")) {
			m.eff = 0;
			m.minPct = m.maxPct = m.avgPct = m.perMin = m.perMax = 0;
			m.ko = "";
			return;
		}
		double mn = Sim.num(sm, "min"), mx = Sim.num(sm, "max"), avg = Sim.num(sm, "avg");
		if (mx <= 0) return;
		if (m.hits != null) {
			int[] base = Calc.hits(m.id, "", "");
			int eh = base == null ? 1 : base[0] == 2 && base[1] == 5 ? 3 : base[1];
			m.perMin = mn / eh;
			m.perMax = mx / eh;
			boolean steps = m.hits[3] == 1;
			m.minPct = m.perMin * (steps ? 6 : m.hits[0]);
			m.maxPct = m.perMax * (steps ? 6 : m.hits[1]);
			m.avgPct = avg / eh * (steps ? 6 : m.hits[2] / 10.0);
		} else {
			m.perMin = m.minPct = mn;
			m.perMax = m.maxPct = mx;
			m.avgPct = avg;
		}
		m.ko = Calc.ko(m.minPct, m.maxPct, f.foeHp * 100);
	}

	/** On Cobblemon's switch screen: how each of your Pokemon would do against the current opponent. */
	private static void switchPreview(DrawContext g, Fight f, int sw, int sh) {
		List<dev.pox.poxmon.cobble.Mon> party = dev.pox.poxmon.cobble.Cobble.party();
		int w = 230, rows = 0;
		for (var m : party) if (f.me == null || !m.uuid.equals(f.me.uuid)) rows++;
		int h = 20 + Math.max(1, rows) * 22 + 4;
		// beside Cobblemon's party grid (centre), not over the HUD panels at the edges
		int x = Math.min(sw - w - 8, sw / 2 + 180), y = Math.max(8, (sh - h) / 2);
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 400);
		Gfx.box(g, x, y, w, h, Theme.PANEL, Theme.PANEL_BORDER);
		dev.pox.poxmon.pc.Draw.header(g, "SWITCH VS " + f.foeName.toUpperCase(java.util.Locale.ROOT), null, x + 6, y + 6, w - 12, 0);
		int cy = y + 20;
		for (var m : party) {
			if (f.me != null && m.uuid.equals(f.me.uuid)) continue;
			boolean fainted = R.f(R.call(m.raw, "getCurrentHealth"), 1) <= 0;
			Fight o = f.as(m);
			// best own move on them, worst of their known hits on us
			double best = 0;
			String bestName = "-";
			for (var mv : m.moves) {
				MoveCalc c = calcMove(o, mv);
				if (c.maxPct > best) {
					best = c.maxPct;
					bestName = c.name;
				}
			}
			double worst = 0;
			BattleLog.Seen seen = BattleLog.of(f.foeName);
			for (String mvName : seen.moves) {
				Object t = BattleLog.moveByName(mvName);
				if (t == null) continue;
				double pow = R.f(R.call(t, "getPower"), 0);
				String cat = R.str(R.call(R.call(t, "getDamageCategory"), "getName"));
				if (pow > 0 && !cat.equalsIgnoreCase("status"))
					worst = Math.max(worst, theirHit(o, R.str(R.call(R.call(t, "getElementalType"), "getName")), pow, cat.equalsIgnoreCase("physical"))[1]);
			}
			if (seen.moves.isEmpty()) for (String t : f.foeTypes)
				worst = Math.max(worst, theirHit(o, t, 80, o.foeRange(1)[1] >= o.foeRange(3)[1])[1]);
			int mySpe = o.myStats[5];
			int[] r = f.foeRange(5);
			String spd = mySpe > r[1] ? "faster" : mySpe < r[0] ? "slower" : "speed tie?";
			JsonObject e = Sim.mine(Sim.last(f), m.uuid);
			if (e != null) {
				// the battle engine: what they do to this one (their likely moves too), and who is faster
				worst = 0;
				if (e.has("theirs")) for (var tx : e.getAsJsonArray("theirs"))
					if (tx.isJsonObject()) worst = Math.max(worst, Sim.num(tx.getAsJsonObject(), "max"));
				int ms = (int) Sim.num(e, "speed"), ts = (int) Sim.num(Sim.last(f).getAsJsonObject("foe"), "speed");
				boolean tr = BattleLog.trickRoom;
				mySpe = ms;
				r = new int[] {ts, ts};
				spd = ms == ts ? "speed tie" : (tr ? ms < ts : ms > ts) ? "faster" : "slower";
			}
			Gfx.text(g, Gfx.trim(m.name + " Lv. " + m.level, 120), x + 6, cy, fainted ? Theme.TEXT_MUTED : Theme.WHITE);
			Gfx.textRight(g, fainted ? "fainted" : spd, x + w - 6, cy, spd.equals("faster") ? Theme.GOOD : Theme.TEXT_DIM);
			if (!fainted) {
				String line = "takes up to " + fmt(worst) + "% - deals " + (best > 0 ? fmt(best) + "% (" + bestName + ")" : "-");
				int col = best >= 100 ? Theme.GOOD : worst >= 100 ? Theme.CONFLICT : Theme.TEXT_DIM;
				Gfx.text(g, Gfx.trim(line, w - 12), x + 6, cy + 10, col);
			}
			cy += 22;
		}
		g.getMatrices().pop();
	}

	/**
	 * What the field does to one hit (from the battle messages, {@link BattleLog}): weather, terrain (attacker taken
	 * as grounded), screens on the defender's side, sand / snow defence boosts of Rock / Ice defenders.
	 */
	static double field(String moveType, boolean phys, String[] defTypes, java.util.Set<String> defSide) {
		String t = moveType == null ? "" : moveType.toLowerCase(java.util.Locale.ROOT);
		double m = 1;
		switch (BattleLog.weather) {
			case "rain" -> m *= t.equals("water") ? 1.5 : t.equals("fire") ? 0.5 : 1;
			case "sun" -> m *= t.equals("fire") ? 1.5 : t.equals("water") ? 0.5 : 1;
			case "sand" -> {
				if (!phys && has(defTypes, "rock")) m /= 1.5;
			}
			case "snow" -> {
				if (phys && has(defTypes, "ice")) m /= 1.5;
			}
			default -> {
			}
		}
		switch (BattleLog.terrain) {
			case "electric" -> m *= t.equals("electric") ? 1.3 : 1;
			case "grassy" -> m *= t.equals("grass") ? 1.3 : 1;
			case "psychic" -> m *= t.equals("psychic") ? 1.3 : 1;
			case "misty" -> m *= t.equals("dragon") ? 0.5 : 1;
			default -> {
			}
		}
		if (defSide.contains("auroraveil") || (phys && defSide.contains("reflect")) || (!phys && defSide.contains("lightscreen"))) m *= 0.5;
		return m;
	}

	private static boolean has(String[] types, String t) {
		for (String x : types) if (x != null && x.equalsIgnoreCase(t)) return true;
		return false;
	}

	/** Attack boost of an item the opponent showed (Choice Band / Specs, Life Orb). */
	static double itemBoost(String item, boolean phys) {
		String i = item == null ? "" : item.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "");
		if (phys && i.equals("choiceband") || !phys && i.equals("choicespecs")) return 1.5;
		if (i.equals("lifeorb")) return 1.3;
		return 1;
	}

	/** One hit of the opponent on you: {min %, max %} of your HP. */
	static double[] theirHit(Fight f, String type, double power, boolean phys) {
		int[] atk = f.foeRange(phys ? 1 : 3);
		int def = f.myStat(phys ? 2 : 4);
		BattleLog.Seen seen = BattleLog.of(f.foeName);
		double mod = Calc.modifier(type, f.foeTypes, f.me.types.toArray(new String[0]), phys, f.foeStatus.contains("burn"))
			* field(type, phys, f.me.types.toArray(new String[0]), BattleLog.allySide) * itemBoost(seen.item, phys);
		double hp = Math.max(1, f.myStats[0]);
		int lo = (int) Math.floor(Calc.damage(f.foeLevel, power, atk[0], def, mod) * 0.85);
		int hi = (int) Math.floor(Calc.damage(f.foeLevel, power, atk[1], def, mod));
		return new double[] {lo * 100 / hp, hi * 100 / hp};
	}

	/**
	 * Marks the move that does the most damage on average (damage range x accuracy) on Cobblemon's move buttons
	 * (owner 2026-12-03). Status moves are never marked; nothing is marked when no move does damage.
	 */
	private static void bestMove(DrawContext g, Screen s, Fight f) {
		Object sel = R.call(s, "getCurrentActionSelection");
		if (!R.isInstance(sel, MOVE_SELECTION)) return;
		if (!(R.call(sel, "getMoveTiles") instanceof List<?> l)) return;
		Object best = null;
		double bestScore = 0;
		for (Object t : l) {
			Object template = R.call(t, "getMoveTemplate");
			if (template == null) continue;
			MoveCalc m = calcMove(f, template, R.call(t, "getMove"));
			if (m.maxPct <= 0 || m.pp == 0) continue;
			double score = m.avgPct * (m.accuracy > 0 ? m.accuracy / 100.0 : 1);
			if (score > bestScore) {
				bestScore = score;
				best = t;
			}
		}
		if (best == null) return;
		int tx = (int) R.f(R.call(best, "getX"), -999), ty = (int) R.f(R.call(best, "getY"), -999);
		if (tx < -500) return;
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 300);
		Gfx.outline(g, tx - 1, ty - 1, 94, 26, Theme.GOOD);
		String lab = "Best";
		int lw = Gfx.width(lab) + 6;
		Gfx.fill(g, tx + 92 - lw, ty - 10, lw, 10, 0xE00E0F12);
		Gfx.text(g, lab, tx + 92 - lw + 3, ty - 9, Theme.GOOD);
		g.getMatrices().pop();
	}

	private static void moveTooltip(Screen s, DrawContext g, Fight f, int mx, int my) {
		Object sel = R.call(s, "getCurrentActionSelection");
		if (!R.isInstance(sel, MOVE_SELECTION)) return;
		Object tiles = R.call(sel, "getMoveTiles");
		if (!(tiles instanceof List<?> l)) return;
		for (Object t : l) {
			float tx = R.f(R.call(t, "getX"), -999), ty = R.f(R.call(t, "getY"), -999);
			if (mx < tx || my < ty || mx >= tx + 92 || my >= ty + 24) continue;
			Object template = R.call(t, "getMoveTemplate");
			if (template == null) return;
			MoveCalc m = calcMove(f, template, R.call(t, "getMove"));
			drawMoveTip(g, m, f, (int) tx, (int) ty, s.width);
			return;
		}
	}

	private static void drawMoveTip(DrawContext g, MoveCalc m, Fight f, int tx, int ty, int sw) {
		int w = 150, h = 74 + (m.hits != null && m.maxPct > 0 ? 30 : 0);
		int x = Math.min(sw - w - 4, tx + 96), y = Math.max(4, ty - h + 24);
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 400);
		Gfx.box(g, x, y, w, h, Theme.PANEL, Theme.PANEL_BORDER);
		int cx = x + 6, cy = y + 5, iw = w - 12;
		Gfx.text(g, Gfx.trim(m.name, iw - 40), cx, cy, Theme.WHITE);
		Gfx.textRight(g, cap(m.category), cx + iw, cy, Theme.TEXT_DIM);
		cy += 11;
		Draw.chip(g, m.type, cx, cy);
		String eff = m.eff == 0 ? "No effect" : m.eff >= 2 ? Dex.mult(m.eff) + " super effective" : m.eff < 1 ? Dex.mult(m.eff) + " not very effective" : "x1";
		Gfx.textRight(g, eff, cx + iw, cy + 1, m.eff >= 2 ? Theme.GOOD : m.eff < 1 ? Theme.CONFLICT : Theme.TEXT_DIM);
		cy += 13;
		Draw.kv(g, "Power / Acc", (m.power > 0 ? String.valueOf((int) m.power) : "-") + " / " + (m.accuracy > 0 ? (int) m.accuracy + "%" : "always"), cx, cy, iw, Theme.TEXT);
		cy += 10;
		Draw.kv(g, "PP / Priority", (m.pp >= 0 ? m.pp + "/" + m.maxPp : "-") + " / " + (m.priority > 0 ? "+" : "") + m.priority, cx, cy, iw, Theme.TEXT);
		cy += 10;
		if (m.maxPct > 0) {
			if (m.hits != null) {
				// multi-hit: one hit, all hits, the average
				Draw.kv(g, "One hit", fmt(m.perMin) + " - " + fmt(m.perMax) + "%", cx, cy, iw, Theme.TEXT);
				cy += 10;
				boolean steps = m.hits[3] == 1;
				Draw.kv(g, steps ? "3 hits (x1, x2, x3)" : m.hits[0] == m.hits[1] ? m.hits[0] + " hits" : m.hits[1] + " hits",
					fmt(steps || m.hits[0] == m.hits[1] ? m.minPct : m.perMin * m.hits[1]) + " - " + fmt(m.maxPct) + "%", cx, cy, iw,
					m.perMin * m.hits[1] >= f.foeHp * 100 ? Theme.GOOD : Theme.TEXT);
				cy += 10;
				if (m.hits[0] != m.hits[1]) {
					Draw.kv(g, "Average (" + fmt(m.hits[2] / 10.0) + " hits)", "~" + fmt(m.avgPct) + "%", cx, cy, iw, Theme.ACCENT_LIGHT);
					cy += 10;
				}
				Draw.kv(g, "All hits", fmt(m.minPct) + " - " + fmt(m.maxPct) + "%", cx, cy, iw, m.minPct >= f.foeHp * 100 ? Theme.GOOD : Theme.TEXT_DIM);
				cy += 10;
			} else {
				Draw.kv(g, "Damage", fmt(m.minPct) + " - " + fmt(m.maxPct) + "%", cx, cy, iw, m.minPct >= f.foeHp * 100 ? Theme.GOOD : Theme.TEXT);
				cy += 10;
			}
			Draw.kv(g, "", m.ko, cx, cy, iw, Theme.TEXT_DIM);
		} else {
			Draw.kv(g, "Damage", m.power > 0 && m.eff > 0 ? "?" : "-", cx, cy, iw, Theme.TEXT_MUTED);
		}
		g.getMatrices().pop();
	}

	static String fmt(double v) {
		return String.format(Locale.ROOT, v >= 10 ? "%.0f" : "%.1f", v);
	}

	static String cap(String s) {
		return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase(Locale.ROOT);
	}

	// ------------------------------------------------------------------ damage panel (on by default, setting)

	/**
	 * Damage of your active Pokemon's moves on the opponent (exact own stats, opponent from no to full investment) and
	 * an 80-power hit of each of the opponent's types on you. A PoxPanel: movable in Move HUD.
	 */
	private static int damagePanel(DrawContext g, Fight f, int x, int y) {
		PoxPanel.Builder p = PoxPanel.begin(P_DMG, 180);
		p.header("DAMAGE", "foe HP " + Math.round(f.foeHp * 100) + "%");
		if (f.me.moves.isEmpty()) p.row("mine", "No moves known", "", PoxPanel.TEXT_DIM, PoxPanel.TEXT_DIM);
		for (dev.pox.poxmon.cobble.Mon.MoveInfo mv : f.me.moves) {
			MoveCalc m = calcMove(f, mv);
			String right;
			int col;
			if (m.maxPct > 0) {
				right = m.hits != null && m.hits[0] != m.hits[1] ? "~" + fmt(m.avgPct) + "% (" + fmt(m.minPct) + "-" + fmt(m.maxPct) + ")"
					: fmt(m.minPct) + "-" + fmt(m.maxPct) + "% " + m.ko;
				col = m.minPct >= f.foeHp * 100 ? Theme.GOOD : m.eff >= 2 ? Theme.ACCENT_LIGHT : PoxPanel.TEXT;
			} else {
				right = m.power > 0 && m.eff == 0 ? "no effect" : cap(m.category);
				col = PoxPanel.TEXT_DIM;
			}
			p.row("mine", m.hits == null ? m.name : m.name + " " + m.hitsText(), right, PoxPanel.TEXT_DIM, col);
		}
		// their side: from the battle engine (moves they used, then their most likely ones, marked "?"), else PoxMon's
		// estimate: moves they used (from the battle log), else one 80-power hit per type
		BattleLog.Seen seen = BattleLog.of(f.foeName);
		JsonObject mineE = Sim.mine(Sim.last(f), f.me.uuid);
		int shown = 0;
		if (mineE != null && mineE.has("theirs")) {
			for (var e : mineE.getAsJsonArray("theirs")) {
				if (!e.isJsonObject()) continue;
				JsonObject t = e.getAsJsonObject();
				String id = Sim.str(t, "id");
				Object tpl = BattleLog.moveByName(id);
				String name = tpl == null ? id : R.str(R.call(tpl, "getDisplayName"));
				boolean known = seen.moveIds.contains(id);
				String label = "Their " + name + (known ? "" : " ?");
				if (Sim.flag(t, "status")) p.row("theirs", label, "Status", PoxPanel.TEXT_DIM, PoxPanel.TEXT_DIM);
				else if (Sim.flag(t, "immune")) p.row("theirs", label, "no effect", PoxPanel.TEXT_DIM, PoxPanel.TEXT_DIM);
				else p.row("theirs", label, fmt(Sim.num(t, "min")) + "-" + fmt(Sim.num(t, "max")) + "% of you", PoxPanel.TEXT_DIM,
					Sim.num(t, "min") >= f.myHp * 100 ? Theme.CONFLICT : PoxPanel.TEXT);
				shown++;
			}
		}
		if (shown == 0)
		for (String mvName : seen.moves) {
			Object t = BattleLog.moveByName(mvName);
			if (t == null) continue;
			String type = R.str(R.call(R.call(t, "getElementalType"), "getName"));
			String cat = R.str(R.call(R.call(t, "getDamageCategory"), "getName"));
			double pow = R.f(R.call(t, "getPower"), 0);
			if (pow <= 0 || cat.equalsIgnoreCase("status")) {
				p.row("theirs", "Their " + mvName, "Status", PoxPanel.TEXT_DIM, PoxPanel.TEXT_DIM);
			} else {
				double[] h = theirHit(f, type, pow, cat.equalsIgnoreCase("physical"));
				p.row("theirs", "Their " + mvName, fmt(h[0]) + "-" + fmt(h[1]) + "% of you", PoxPanel.TEXT_DIM, PoxPanel.TEXT);
			}
			shown++;
		}
		if (shown == 0) for (String t : f.foeTypes) {
			boolean phys = f.foeRange(1)[1] >= f.foeRange(3)[1];
			double[] h = theirHit(f, t, 80, phys);
			p.row("theirs", "Their " + Dex.typeLabel(t), fmt(h[0]) + "-" + fmt(h[1]) + "% of you", PoxPanel.TEXT_DIM, PoxPanel.TEXT);
		}
		String fieldTxt = BattleLog.fieldText();
		if (!fieldTxt.isEmpty()) p.text("field", fieldTxt, Theme.ACCENT_LIGHT);
		if (Sim.on()) p.text("field", mineE != null ? "Engine numbers (likely set)" : "Estimate (engine " + (Sim.state.isEmpty() ? "starting" : Sim.state) + ")",
			PoxPanel.TEXT_DIM);
		if (!BattleLog.foeSide.isEmpty()) p.text("field", "Foe side: " + BattleLog.sideText(BattleLog.foeSide), PoxPanel.TEXT_DIM);
		if (!BattleLog.allySide.isEmpty()) p.text("field", "Your side: " + BattleLog.sideText(BattleLog.allySide), PoxPanel.TEXT_DIM);
		return p.draw(g, x, y);
	}
}
