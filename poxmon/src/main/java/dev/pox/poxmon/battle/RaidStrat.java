package dev.pox.poxmon.battle;

import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Tera raid plan (owner 2026-12-02), kept as plain text in the owner's own format so a strat can be pasted
 * straight from a chat and edited line by line in the game (config/poxmon/raid-strat.txt):
 * <pre>
 * REG                         a round: any line without " - " or ":" that is not "Turn n"
 * Turn 1:                     a turn
 * Deox - nasty plot           who does what (the first word is matched against your Pokemon)
 * Insert stat reset           any other line inside a turn is a note
 * Acid round mons             a line ending in "mons" starts the boss lists
 * Clear body: Regis, ...      label: Pokemon (the label is also checked as an ability)
 * inner focus: crobat, ...    labels with "inner focus" / "flinch" mean: cannot be flinched
 * </pre>
 * Rounds named with "acid" are used against the bosses in the lists, rounds with "reset" after the boss reset your
 * stat boosts, the first other round is the normal one.
 */
public final class RaidStrat {
	public static final class Line {
		public final String who, what;

		Line(String who, String what) {
			this.who = who;
			this.what = what;
		}

		public boolean note() {
			return who.isEmpty();
		}
	}

	public static final class Round {
		public final String name;
		public final List<List<Line>> turns = new ArrayList<>();

		Round(String name) {
			this.name = name;
		}

		public boolean acid() {
			return name.toLowerCase(Locale.ROOT).contains("acid");
		}

		public boolean reset() {
			return name.toLowerCase(Locale.ROOT).contains("reset");
		}
	}

	/** One boss list: its label and the Pokemon in it (normalised). */
	public record BossList(String label, List<String> mons, boolean noFlinch) {}

	public final List<Round> rounds = new ArrayList<>();
	public final List<BossList> lists = new ArrayList<>();

	public static final String DEFAULT = """
		REG
		Turn 1:
		Deox - nasty plot
		smeargle - decorate
		smeargle - decorate
		lopunny - fake out
		mewrai - fake tears / tailwind(if faster than 400)

		Turn 2:
		Deox - stored power
		smeargle - helping hand
		smeargle - helping hand
		lopunny - helping hand
		mewrai - helping hand

		ACID ROUND
		Turn 1:
		Deox - psychic terrain
		smeargle - fake tears (taunt for certain mons)
		smeargle - gastric acid
		lopunny - fake out
		mewrai - fake tears

		Turn 2:
		Deox - protect
		smeargle - decorate
		smeargle - decorate
		lopunny - decorate
		mewrai - fake tears

		Turn 3:
		Deox - stored power
		smeargle - helping hand
		smeargle - helping hand
		lopunny - helping hand
		mewrai - helping hand

		STAT RESET
		Turn 1:
		Deox - nasty plot
		smeargle - decorate
		smeargle - decorate
		lopunny - decorate
		mewrai - fake tears / tailwind(if faster than 400)
		Insert stat reset

		Turn 2:
		Deox - protect
		smeargle - decorate
		smeargle - decorate
		lopunny - decorate
		mewrai - fake tears

		Turn 3:
		Deox - stored power
		smeargle - helping hand
		smeargle - helping hand
		lopunny - helping hand
		mewrai - helping hand

		Acid round mons
		Clear body: Regis, gardevoir, metagross, klingklang, dragapult, garganacal
		unaware: clefable, dondozo, skeledirge
		sturdy: golem, donphan, aggron, bastiodon, gigalith, magnezone
		contrary: serperior
		Bulky mons: mantine, goodra, deelix, blissey
		Protect users: KlingKlang, florges
		inner focus: crobat, alakazam, dragonite, annihilape
		""";

	private static RaidStrat current;
	private static String text;

	public static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxmon").resolve("raid-strat.txt");
	}

	public static String text() {
		if (text == null) {
			try {
				Path f = file();
				text = Files.exists(f) ? Files.readString(f, StandardCharsets.UTF_8) : DEFAULT;
			} catch (Exception e) {
				text = DEFAULT;
			}
		}
		return text;
	}

	public static RaidStrat get() {
		if (current == null) current = parse(text());
		return current;
	}

	public static void save(String t) {
		text = t;
		current = parse(t);
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), t, StandardCharsets.UTF_8);
		} catch (Exception e) {
			dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: raid strat not saved: {}", e.toString());
		}
	}

	/** Lower case letters and digits only: "Mr. Mime" and "mr mime" are the same. */
	public static String norm(String s) {
		return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
	}

	public static RaidStrat parse(String src) {
		RaidStrat s = new RaidStrat();
		Round round = null;
		List<Line> turn = null;
		boolean inLists = false;
		for (String raw : src.split("\\R")) {
			String l = raw.trim();
			if (l.isEmpty()) continue;
			String low = l.toLowerCase(Locale.ROOT);
			if (low.matches("turn\\s*\\d+\\s*:?.*")) {
				if (round == null) s.rounds.add(round = new Round("REG"));
				round.turns.add(turn = new ArrayList<>());
				inLists = false;
				continue;
			}
			int colon = l.indexOf(':');
			if (inLists && colon > 0) {
				String label = l.substring(0, colon).trim();
				List<String> mons = new ArrayList<>();
				for (String m : l.substring(colon + 1).split("[,;/]")) if (!norm(m).isEmpty()) mons.add(norm(m));
				String ll = label.toLowerCase(Locale.ROOT);
				s.lists.add(new BossList(label, mons, ll.contains("inner focus") || ll.contains("flinch")));
				continue;
			}
			int dash = l.indexOf(" - ");
			if (dash > 0 && turn != null && !inLists) {
				turn.add(new Line(l.substring(0, dash).trim(), l.substring(dash + 3).trim()));
				continue;
			}
			if (low.endsWith("mons") || low.contains("boss list")) {
				inLists = true;
				turn = null;
				continue;
			}
			if (colon < 0 && dash < 0 && (turn == null || l.equals(l.toUpperCase(Locale.ROOT)))) {
				// a round header ("1. REG", "ACID ROUND", "STAT RESET")
				s.rounds.add(round = new Round(l.replaceFirst("^\\d+\\.\\s*", "")));
				turn = null;
				inLists = false;
				continue;
			}
			if (turn != null) turn.add(new Line("", l));
			else if (inLists && colon < 0) s.lists.add(new BossList(l, List.of(), false));
		}
		return s;
	}

	public Round normal() {
		for (Round r : rounds) if (!r.acid() && !r.reset()) return r;
		return rounds.isEmpty() ? null : rounds.get(0);
	}

	public Round acid() {
		for (Round r : rounds) if (r.acid()) return r;
		return normal();
	}

	public Round reset() {
		for (Round r : rounds) if (r.reset()) return r;
		return normal();
	}

	/** Which lists name this boss, or have its ability label among its possible abilities: label → "species" / "ability". */
	public Map<BossList, String> matches(String species, List<String> abilities) {
		Map<BossList, String> out = new LinkedHashMap<>();
		String sp = norm(species);
		for (BossList b : lists) {
			boolean byName = false;
			for (String m : b.mons) {
				// "Regis" covers Regirock, Regice, ...; "Deox" covers Deoxys
				String stem = m.endsWith("s") && m.length() > 4 ? m.substring(0, m.length() - 1) : m;
				if (sp.equals(m) || sp.startsWith(m) || m.length() >= 4 && sp.startsWith(stem)) byName = true;
			}
			if (byName) {
				out.put(b, "species");
				continue;
			}
			String lab = norm(b.label);
			for (String a : abilities) if (!lab.isEmpty() && norm(a).equals(lab)) out.put(b, "ability");
		}
		return out;
	}
}
