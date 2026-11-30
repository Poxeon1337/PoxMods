package dev.pox.poxbattle.battle;

import java.util.Locale;

/** Turns Showdown protocol lines into short English battle log lines (null = not shown). */
public final class LogText {
	private LogText() {}

	public static String of(String line, BattleSession s) {
		if (line == null || !line.startsWith("|")) return null;
		String[] p = line.split("\\|", -1);
		if (p.length < 2) return null;
		String kind = p[1];
		String from = fromTag(p);
		try {
			return switch (kind) {
				case "turn" -> "— Turn " + p[2] + " —";
				case "move" -> who(p[2], s, true) + " used " + mark('M', p[3]) + "!";
				case "switch", "drag" -> p[2].startsWith("p1") ? "Go! " + who(p[2], s, false) + "!" : mark('O', s.trainer.name) + " sent out " + mark('O', s.nameOf(p[2]).replaceFirst("^the opposing ", "")) + "!";
				case "-damage" -> who(p[2], s, true) + (p[3].startsWith("0") ? " has no HP left" : " is down to " + percent(p[3])) + (from.isEmpty() ? "." : " (" + from + ").");
				case "-heal" -> who(p[2], s, true) + " recovered to " + percent(p[3]) + (from.isEmpty() ? "." : " (" + from + ").");
				case "faint" -> who(p[2], s, true) + " fainted!";
				case "-supereffective" -> "It's super effective!";
				case "-resisted" -> "It's not very effective...";
				case "-crit" -> "A critical hit!";
				case "-miss" -> who(p[2], s, true) + "'s attack missed!";
				case "-immune" -> "It doesn't affect " + who(p[2], s, false) + (from.isEmpty() ? "..." : " (" + from + ").");
				case "-fail" -> "But it failed!";
				case "-status" -> who(p[2], s, true) + " " + status(p[3]) + (from.isEmpty() ? "!" : " (" + from + ")!");
				case "-curestatus" -> who(p[2], s, true) + " is no longer " + statusWord(p[3]) + ".";
				case "-boost" -> who(p[2], s, true) + "'s " + stat(p[3]) + rise(p[4], true) + (from.isEmpty() ? "!" : " (" + from + ")!");
				case "-unboost" -> who(p[2], s, true) + "'s " + stat(p[3]) + rise(p[4], false) + (from.isEmpty() ? "!" : " (" + from + ")!");
				case "-weather" -> p[2].equals("none") ? "The weather cleared." : p.length > 3 && p[3].equals("[upkeep]") ? null : weather(p[2]) + (from.isEmpty() ? "" : " (" + from + ")");
				case "-fieldstart" -> effect(p[2]) + " started.";
				case "-fieldend" -> effect(p[2]) + " ended.";
				case "-sidestart" -> effect(p[3]) + " on " + (p[2].startsWith("p1") ? mark('A', "your side") : mark('O', "the opposing side")) + ".";
				case "-sideend" -> effect(p[3]) + " is gone from " + (p[2].startsWith("p1") ? mark('A', "your side") : mark('O', "the opposing side")) + ".";
				case "-ability" -> who(p[2], s, true) + "'s " + mark('B', clean(p[3])) + "!";
				case "-item" -> who(p[2], s, true) + " has " + mark('B', clean(p[3])) + (from.isEmpty() ? "." : " (" + from + ").");
				case "-enditem" -> who(p[2], s, true) + "'s " + mark('B', clean(p[3])) + " was used up.";
				case "-start" -> who(p[2], s, true) + ": " + effect(p[3]) + (from.isEmpty() ? "" : " (" + from + ")");
				case "-end" -> who(p[2], s, true) + ": " + effect(p[3]) + " ended.";
				case "-activate" -> p.length > 3 ? who(p[2], s, true) + ": " + effect(p[3]) : null;
				case "-mega" -> who(p[2], s, true) + " Mega Evolved!";
				case "-terastallize" -> who(p[2], s, true) + " terastallized into the " + p[3] + " type!";
				case "cant" -> who(p[2], s, true) + " can't move (" + clean(p[3]) + ").";
				case "-clearallboost" -> "All stat changes were removed.";
				case "-clearboost" -> who(p[2], s, true) + "'s stat changes were removed.";
				case "-hitcount" -> "Hit " + p[3] + " time(s)!";
				case "-ohko" -> "It's a one-hit KO!";
				case "win" -> mark(p[2].equals(s.trainer.name) ? 'O' : 'A', p[2]) + " won the battle!";
				case "tie" -> "The battle ended in a tie.";
				default -> null;
			};
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static String fromTag(String[] p) {
		for (String x : p) if (x.startsWith("[from]")) return effect(x.substring(6).trim());
		return "";
	}

	/** Colour markers read by the battle screen: \u0001 + kind + text + \u0002. Kinds: A your side, O opponent, M move, B ability / item. */
	public static String mark(char kind, String text) { return "\u0001" + kind + text + "\u0002"; }

	/** A Pokemon of a protocol ident, coloured by side ("the opposing X" for the opponent). */
	private static String who(String ident, BattleSession s, boolean capital) {
		String n = s.nameOf(ident);
		if (ident.startsWith("p2")) {
			String bare = n.replaceFirst("^the opposing ", "");
			return (capital ? "The" : "the") + " opposing " + mark('O', bare);
		}
		return mark('A', n);
	}

	/** "move: Protect" / "ability: Levitate" / "item: Leftovers" coloured; anything else plain. */
	static String effect(String raw) {
		String r = raw.trim();
		if (r.startsWith("move:")) return mark('M', clean(r));
		if (r.startsWith("ability:") || r.startsWith("item:")) return mark('B', clean(r));
		// Protosynthesis / Quark Drive name the raised stat in the effect id ("protosynthesisatk")
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)^(protosynthesis|quarkdrive)(atk|def|spa|spd|spe)$").matcher(r);
		if (m.matches()) {
			String ab = m.group(1).equalsIgnoreCase("quarkdrive") ? "Quark Drive" : "Protosynthesis";
			String st = switch (m.group(2).toLowerCase()) { case "atk" -> "Attack"; case "def" -> "Defense"; case "spa" -> "Sp. Atk"; case "spd" -> "Sp. Def"; default -> "Speed"; };
			return mark('B', ab) + " (" + st + ")";
		}
		return clean(r);
	}

	static String clean(String s) {
		String t = s.replaceFirst("^(move|ability|item|condition): ", "").trim();
		switch (t) {
			case "brn": return "burn";
			case "psn": case "tox": return "poison";
			case "par": return "paralysis";
			case "slp": return "sleep";
			case "frz": return "freeze";
			case "confusion": return "confusion";
			default: break;
		}
		return t.isEmpty() ? s : Character.toUpperCase(t.charAt(0)) + t.substring(1);
	}

	private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

	private static String plain(String s) { return s.startsWith("the opposing ") ? s.substring(13) : s; }

	private static String percent(String hp) {
		String h = hp.split(" ")[0];
		int slash = h.indexOf('/');
		if (slash < 0) return h;
		double a = Double.parseDouble(h.substring(0, slash)), b = Double.parseDouble(h.substring(slash + 1));
		return Math.round(a * 100 / b) + "%";
	}

	private static String stat(String s) {
		return switch (s) { case "atk" -> "Attack"; case "def" -> "Defense"; case "spa" -> "Sp. Atk"; case "spd" -> "Sp. Def";
			case "spe" -> "Speed"; case "accuracy" -> "accuracy"; case "evasion" -> "evasiveness"; default -> s; };
	}

	private static String rise(String n, boolean up) {
		int k = Integer.parseInt(n);
		if (k == 0) return up ? " won't go any higher" : " won't go any lower";
		String how = k == 1 ? "" : k == 2 ? " sharply" : " drastically";
		return how + (up ? " rose" : " fell");
	}

	private static String status(String s) {
		return switch (s) { case "brn" -> "was burned"; case "par" -> "is paralyzed"; case "psn" -> "was poisoned";
			case "tox" -> "was badly poisoned"; case "slp" -> "fell asleep"; case "frz" -> "was frozen solid"; default -> "got " + s; };
	}

	private static String statusWord(String s) {
		return switch (s) { case "brn" -> "burned"; case "par" -> "paralyzed"; case "psn", "tox" -> "poisoned";
			case "slp" -> "asleep"; case "frz" -> "frozen"; default -> s; };
	}

	private static String weather(String w) {
		return switch (w.toLowerCase(Locale.ROOT)) {
			case "raindance" -> "It started to rain!"; case "sunnyday" -> "The sunlight turned harsh!";
			case "sandstorm" -> "A sandstorm kicked up!"; case "snow", "snowscape" -> "It started to snow!"; case "hail" -> "It started to hail!";
			case "primordialsea" -> "A heavy rain began to fall!"; case "desolateland" -> "The sunlight turned extremely harsh!";
			case "deltastream" -> "Mysterious strong winds are protecting Flying-type Pokemon!";
			default -> clean(w) + " started.";
		};
	}
}
