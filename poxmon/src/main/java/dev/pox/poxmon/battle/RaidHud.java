package dev.pox.poxmon.battle;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.cobble.Cobble;
import dev.pox.poxmon.cobble.R;
import dev.pox.poxmon.cobble.SpeciesData;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import dev.pox.poxmon.core.PoxHud;
import dev.pox.poxmon.core.PoxPanel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tera raid helper (owner 2026-12-02): in a battle against a wild boss where your Pokemon is one of the strat's, a
 * PoxPanel shows which round to play (REG, or ACID when the boss is in a boss list or may have a listed ability, with
 * the reason), the current turn's line for every member (yours highlighted) and switches to the stat-reset round when
 * your Pokemon's stat boosts are suddenly all gone. Turns are counted from Cobblemon's move requests.
 */
public final class RaidHud {
	private RaidHud() {}

	static final String P = "poxmon:raid";

	private static Object battle, lastRequests;
	private static int turn;
	private static boolean statReset;
	private static int resetTurn;
	private static UUID lastMon;
	private static int lastBoosts, lastResets;
	/** Why the stat-reset round was chosen (for the panel). */
	private static String resetWhy = "";
	/** -1 = automatic, else index into the strat's rounds (key "Raid helper: next round"). */
	public static int forced = -1;

	public static void declarePanel() {
		PoxPanel.declare(P, "PoxMon Tera raid", PoxPanel.row("tera", "Tera type"), PoxPanel.row("why", "Why this round"),
			PoxPanel.row("next", "Next turn"));
	}

	public static void tick() {
		Object b = Cobble.battle();
		if (b != battle) {
			battle = b;
			lastRequests = null;
			turn = 0;
			statReset = false;
			resetTurn = 0;
			lastMon = null;
			lastBoosts = 0;
			lastResets = BattleLog.resets;
			resetWhy = "";
			forced = -1;
		}
		if (b == null) return;
		Object req = R.call(b, "getPendingActionRequests");
		if (req != lastRequests) {
			lastRequests = req;
			if (req instanceof List<?> l && !l.isEmpty()) {
				Object first = l.get(0);
				if (R.call(first, "getMoveSet") != null && !R.b(R.call(first, "getForceSwitch"))) turn++;
			}
		}
		// stat reset, 1: a message says so (Cobblemon's "All stat changes were eliminated!" or a raid's own text)
		if (BattleLog.resets != lastResets) {
			lastResets = BattleLog.resets;
			if (!statReset) resetTurn = turn;
			statReset = true;
			resetWhy = "the boss reset the stats (message)";
		}
		// 2: your active Pokemon had boosts and now has none (same Pokemon in this battle; works for a raid's copy too)
		Fight f = Fight.read();
		if (f == null || f.myBattleId == null) return;
		int boosts = 0;
		for (int i = 0; i < 5; i++) boosts += Math.max(0, f.myStages[i]);
		if (f.myBattleId.equals(lastMon) && lastBoosts > 0 && boosts == 0 && f.myHp > 0) {
			if (!statReset) resetTurn = turn;
			statReset = true;
			resetWhy = "your stat boosts were reset";
		}
		lastMon = f.myBattleId;
		lastBoosts = boosts;
	}

	private static String lastRound = "";

	/** For the bench: stat reset seen, why, at which turn, the round the panel showed last. */
	public static String benchState() {
		return "shown=" + lastRound + " statReset=" + statReset + " why='" + resetWhy + "' turn=" + turn + " resetTurn=" + resetTurn;
	}

	/** A chat line during a battle (raid plugins may say it there): counts as a reset when it talks about reset stats. */
	public static void chat(String text) {
		if (battle != null && BattleLog.resetWords(text)) BattleLog.resets++;
	}

	/** Cycles the shown round by hand (automatic → each round → automatic). */
	public static void nextRound() {
		int n = RaidStrat.get().rounds.size();
		forced = forced + 1 >= n ? -1 : forced + 1;
	}

	public static void hud(DrawContext g, RenderTickCounter tick) {
		if (!Config.get().raidPanel) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.options.hudHidden) return;
		Fight f = BattleHelp.fight();
		if (f == null || !f.wild || f.foeSpecies.isEmpty()) return;
		RaidStrat s = RaidStrat.get();
		if (s.rounds.isEmpty()) return;
		String mine = f.me == null ? "" : RaidStrat.norm(f.me.speciesName);
		String nick = f.me == null ? "" : RaidStrat.norm(f.me.name);
		boolean member = false;
		for (RaidStrat.Round r : s.rounds) for (List<RaidStrat.Line> t : r.turns) for (RaidStrat.Line l : t)
			if (!l.note() && matches(l.who, mine, nick)) member = true;
		if (!member && !Config.get().raidAlways) return;
		int sw = g.getScaledWindowWidth();
		PoxHud.draw(g, P, "PoxMon Tera raid", () -> panel(g, f, s, mine, nick, sw / 2 - 100, 4));
	}

	static boolean matches(String who, String species, String nick) {
		String w = RaidStrat.norm(who);
		if (w.isEmpty()) return false;
		return !species.isEmpty() && (species.startsWith(w) || w.startsWith(species)) || !nick.isEmpty() && nick.equals(w);
	}

	private static void panel(DrawContext g, Fight f, RaidStrat s, String mine, String nick, int x, int y) {
		List<String> abilities = new ArrayList<>(dev.pox.poxmon.cobble.SpeciesList.abilities(dev.pox.poxmon.cobble.SpeciesList.get(f.foeId)));
		SpeciesData.Info info = f.foeInfo;
		if (abilities.isEmpty() && info != null) {
			abilities.addAll(info.abilities());
			if (!info.hidden().isEmpty()) abilities.add(info.hidden());
		}
		String seen = BattleLog.of(f.foeName).ability;
		if (!seen.isEmpty()) {
			abilities.clear();
			abilities.add(seen); // the boss showed its ability: only that one counts
		}
		Map<RaidStrat.BossList, String> hit = s.matches(f.foeId, abilities);
		List<String> acidWhy = new ArrayList<>(), flinchWhy = new ArrayList<>();
		for (Map.Entry<RaidStrat.BossList, String> e : hit.entrySet()) {
			String why = e.getKey().label() + (e.getValue().equals("ability") ? (seen.isEmpty() ? " (possible ability)" : " (seen)") : "");
			(e.getKey().noFlinch() ? flinchWhy : acidWhy).add(why);
		}
		String tera = !BattleLog.of(f.foeName).tera.isEmpty() ? BattleLog.of(f.foeName).tera : f.foeTera;
		// owner 2026-12-04: a Stellar Tera boss is ALWAYS the acid round (only the key overrides it)
		boolean stellar = tera != null && tera.toLowerCase(java.util.Locale.ROOT).contains("stellar")
			|| f.foeName.toLowerCase(java.util.Locale.ROOT).contains("stellar");
		RaidStrat.Round round;
		String why;
		if (forced >= 0 && forced < s.rounds.size()) {
			round = s.rounds.get(forced);
			why = "chosen by hand";
		} else if (stellar) {
			round = s.acid();
			why = "Tera type Stellar";
		} else if (statReset) {
			round = s.reset();
			why = resetWhy.isEmpty() ? "your stat boosts were reset" : resetWhy;
		} else if (!acidWhy.isEmpty()) {
			round = s.acid();
			why = String.join(", ", acidWhy);
		} else {
			round = s.normal();
			why = "no boss list matches";
		}
		lastRound = round.name + " (" + why + ")";
		int idx;
		if (round.reset() && statReset && forced < 0) idx = Math.max(2, turn - resetTurn + 1);
		else idx = Math.max(1, turn);
		boolean repeat = idx > round.turns.size();
		int ti = Math.min(idx, round.turns.size()) - 1;

		PoxPanel.Builder p = PoxPanel.begin(P, 200);
		p.accent(round.acid() ? Theme.CONFLICT : round.reset() ? Theme.ACCENT_LIGHT : Theme.GOOD);
		String boss = f.foeName.isEmpty() ? f.foeSpecies : f.foeName;
		p.header(round.name.toUpperCase(), "Turn " + Math.min(idx, Math.max(1, round.turns.size())) + (repeat ? " (last again)" : ""));
		p.row("boss", "Boss", boss, PoxPanel.TEXT_DIM, PoxPanel.TEXT);
		if (tera != null && !tera.isBlank()) {
			String raw = tera.contains(":") ? tera.substring(tera.indexOf(':') + 1) : tera;
			String t = dev.pox.poxmon.cobble.Dex.typeLabel(raw);
			if (!t.isEmpty()) t = Character.toUpperCase(t.charAt(0)) + t.substring(1);
			p.row("tera", "Tera type", t, PoxPanel.TEXT_DIM, stellar ? Theme.CONFLICT : 0xFF000000 | dev.pox.poxmon.cobble.Dex.typeColor(t));
		}
		p.text("why", "Why: " + why, round.acid() ? Theme.CONFLICT : PoxPanel.TEXT_DIM);
		if (!flinchWhy.isEmpty() && !round.reset())
			p.text("why", "Cannot be flinched (" + String.join(", ", flinchWhy) + "): Protect on turn 1 instead of Fake Out", Theme.CONFLICT);
		if (ti >= 0) {
			p.separator();
			for (RaidStrat.Line l : round.turns.get(ti)) {
				if (l.note()) p.text("turn", l.what, Theme.CONFLICT);
				else {
					boolean me = matches(l.who, mine, nick);
					p.text("turn", (me ? "> " : "") + l.who + ": " + l.what, me ? Theme.WHITE : PoxPanel.TEXT_DIM);
				}
			}
			if (ti + 1 < round.turns.size() && p.shown("next")) {
				for (RaidStrat.Line l : round.turns.get(ti + 1))
					if (!l.note() && matches(l.who, mine, nick)) p.text("next", "Next turn: " + l.what, PoxPanel.TEXT_MUTED);
			}
		} else p.text("turn", "This round has no turns", PoxPanel.TEXT_DIM);
		p.draw(g, x, y);
	}
}
