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

	/**
	 * One boss list: its label and the Pokemon in it (species ids, letters and digits only, as the picker adds them;
	 * hand-typed names still work by their start, "Regis" = every Regi). noFlinch: bosses that cannot be flinched.
	 */
	public static final class BossList {
		public String label;
		public final List<String> mons;
		public boolean noFlinch;

		public BossList(String label, List<String> mons, boolean noFlinch) {
			this.label = label;
			this.mons = new ArrayList<>(mons);
			this.noFlinch = noFlinch;
		}

		public String label() {
			return label;
		}

		public List<String> mons() {
			return mons;
		}

		public boolean noFlinch() {
			return noFlinch;
		}

		String line() {
			String l = label.replace(":", "");
			String ll = l.toLowerCase(Locale.ROOT);
			boolean implied = ll.contains("inner focus") || ll.contains("flinch");
			if (noFlinch && !implied) l += " [no flinch]";
			if (!noFlinch && implied) l += " [acid]";
			return l + ": " + String.join(", ", mons);
		}
	}

	public final List<Round> rounds = new ArrayList<>();
	public final List<BossList> lists = new ArrayList<>();
	/** The text before the boss lists (rounds and turns), as written. */
	public String plan = "";

	public static final String LISTS_HEADER = "Acid round mons";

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
		Clear body: regirock, regice, registeel, regieleki, regidrago, regiroot, regisurge, regiblaze, regisand, regipsych, gardevoir, metagross, klinklang, dragapult, garganacl
		unaware: clefable, dondozo, skeledirge
		sturdy: golem, donphan, aggron, bastiodon, gigalith, magnezone
		contrary: serperior
		Protect users: klinklang, florges
		inner focus: crobat, alakazam, dragonite, annihilape
		Bulky Mons: mantine, goodra, steelix, blissey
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

	/** The whole strat text: the plan, then the boss lists. */
	public String fullText() {
		StringBuilder b = new StringBuilder(plan.stripTrailing()).append("\n\n").append(LISTS_HEADER).append('\n');
		for (BossList l : lists) b.append(l.line()).append('\n');
		return b.toString();
	}

	/** Saves a new plan (rounds and turns) and keeps the boss lists. */
	public static void savePlan(String newPlan) {
		RaidStrat s = get();
		s.plan = newPlan;
		save(s.fullText());
	}

	/** Saves the boss lists as they are now in {@link #get()}. */
	public static void saveLists() {
		write(get().fullText()); // the same objects stay (screens hold them)
	}

	public static void save(String t) {
		current = parse(t);
		write(t);
	}

	private static void write(String t) {
		text = t;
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
		boolean inLists = false, seenLists = false;
		StringBuilder plan = new StringBuilder();
		for (String raw : src.split("\\R")) {
			if (!seenLists) {
				String lw = raw.trim().toLowerCase(Locale.ROOT);
				if (!raw.contains(" - ") && !lw.contains(":") && (lw.endsWith("mons") || lw.contains("boss list"))) seenLists = true;
				else plan.append(raw).append('\n');
			}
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
				for (String m : l.substring(colon + 1).split("[,;/]")) if (!norm(m).isEmpty() && !mons.contains(norm(m))) mons.add(norm(m));
				String ll = label.toLowerCase(Locale.ROOT);
				boolean nf = ll.contains("inner focus") || ll.contains("flinch");
				if (ll.contains("[acid]")) nf = false;
				label = label.replace("[no flinch]", "").replace("[acid]", "").trim();
				s.lists.add(new BossList(label, mons, nf));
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
		s.plan = plan.toString().stripTrailing();
		return s;
	}

	/** Edit distance (letters to change, add or remove). */
	public static int distance(String a, String b) {
		int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
		for (int j = 0; j <= b.length(); j++) prev[j] = j;
		for (int i = 1; i <= a.length(); i++) {
			cur[0] = i;
			for (int j = 1; j <= b.length(); j++)
				cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
			int[] t = prev;
			prev = cur;
			cur = t;
		}
		return prev[b.length()];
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
				if (sp.equals(m)) byName = true;
				else if (dev.pox.poxmon.cobble.SpeciesList.get(m) == null) {
					// typed by hand and no species of that name: by its start ("Regis" = Regirock, Regice ...)
					String stem = m.endsWith("s") && m.length() > 4 ? m.substring(0, m.length() - 1) : m;
					if (sp.startsWith(m) || m.length() >= 4 && sp.startsWith(stem)) byName = true;
					// a typo ("klingklang", "deelix"): close enough to the boss's name
					else if (m.length() >= 5 && Math.abs(m.length() - sp.length()) <= 2 && distance(m, sp) <= 2) byName = true;
				}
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
