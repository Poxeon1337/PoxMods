package dev.pox.poxbattle.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.pox.poxbattle.PoxBattle;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * A knock-out tournament of 8: you and seven trainers, Best of 3 per match, your team fixed for the whole tournament.
 * Your matches are played; the matches between two trainers are decided by chance weighted by their level (Expert
 * beats Easy most of the time). Winning the final gives a cup badge. Saved in config/poxbattle/tournament.json.
 */
public final class Tournament {
	public static final String YOU = "you";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Round 0: 4 matches, round 1: 2, round 2: the final. Entries are trainer ids or "you". */
	public List<List<String>> rounds = new ArrayList<>();
	/** Score per match "round/match" -> {wins of the first, wins of the second}. */
	public Map<String, int[]> scores = new LinkedHashMap<>();
	public String team = "";
	public String rules = "Ranked";
	public long started;
	public boolean finished;

	private static Tournament current;

	private static Path file() { return PoxBattle.dir().resolve("tournament.json"); }

	public static synchronized Tournament get() {
		if (current != null) return current;
		try {
			if (Files.exists(file())) current = GSON.fromJson(Files.readString(file()), Tournament.class);
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: tournament.json unreadable ({})", e.toString());
		}
		return current;
	}

	public static synchronized void save() {
		try {
			Files.createDirectories(PoxBattle.dir());
			if (current == null) Files.deleteIfExists(file());
			else Files.writeString(file(), GSON.toJson(current));
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: could not save the tournament ({})", e.toString());
		}
	}

	/** A new tournament: you and seven trainers drawn from the list (random ranked teams fill up when there are fewer). */
	public static synchronized Tournament start(String team, String rules) {
		List<Trainers.Trainer> pool = new ArrayList<>();
		for (Trainers.Trainer t : Trainers.all()) if (t.kind == Trainers.Kind.TRAINER) pool.add(t);
		Collections.shuffle(pool, new Random());
		List<String> eight = new ArrayList<>();
		eight.add(YOU);
		for (int i = 0; i < 7 && i < pool.size(); i++) eight.add(pool.get(i).id);
		while (eight.size() < 8) eight.add("random");   // fewer than seven trainers: random ranked teams fill up
		// you play the first round against one of them; the rest is drawn
		List<String> rest = new ArrayList<>(eight.subList(1, 8));
		Collections.shuffle(rest, new Random());
		List<String> r0 = new ArrayList<>();
		r0.add(YOU);
		r0.addAll(rest);
		Tournament t = new Tournament();
		t.rounds.add(r0);
		t.team = team;
		t.rules = rules;
		t.started = System.currentTimeMillis();
		current = t;
		t.playBots();
		save();
		return t;
	}

	public static synchronized void giveUp() { current = null; save(); }

	public static String key(int round, int match) { return round + "/" + match; }

	public int[] score(int round, int match) { return scores.getOrDefault(key(round, match), new int[2]); }

	/** Winner of a match, or null while it is open. */
	public String winner(int round, int match) {
		if (round >= rounds.size()) return null;
		List<String> r = rounds.get(round);
		if (2 * match + 1 >= r.size()) return null;
		int[] s = score(round, match);
		return s[0] >= 2 ? r.get(2 * match) : s[1] >= 2 ? r.get(2 * match + 1) : null;
	}

	/** Your open match: {round, match}, or null when you are out or the tournament is over. */
	public int[] yourMatch() {
		for (int r = 0; r < rounds.size(); r++) {
			List<String> l = rounds.get(r);
			for (int m = 0; m * 2 + 1 < l.size(); m++)
				if ((l.get(2 * m).equals(YOU) || l.get(2 * m + 1).equals(YOU)) && winner(r, m) == null) return new int[]{r, m};
		}
		return null;
	}

	public String opponent(int[] match) {
		List<String> l = rounds.get(match[0]);
		return l.get(2 * match[1]).equals(YOU) ? l.get(2 * match[1] + 1) : l.get(2 * match[1]);
	}

	public boolean youAreOut() {
		for (int r = 0; r < rounds.size(); r++) {
			List<String> l = rounds.get(r);
			for (int m = 0; m * 2 + 1 < l.size(); m++) {
				String w = winner(r, m);
				if (w != null && !w.equals(YOU) && (l.get(2 * m).equals(YOU) || l.get(2 * m + 1).equals(YOU))) return true;
			}
		}
		return false;
	}

	/** Result of your Best of 3: your wins and losses. */
	public synchronized void yourResult(int[] match, int wins, int losses) {
		boolean first = rounds.get(match[0]).get(2 * match[1]).equals(YOU);
		scores.put(key(match[0], match[1]), first ? new int[]{wins, losses} : new int[]{losses, wins});
		playBots();
		if (champion() != null && !finished) {
			finished = true;
			if (champion().equals(YOU)) Records.badge("cup-" + started);
		}
		save();
	}

	/** Plays every open match between two trainers, and fills the next round when a round is complete. */
	private void playBots() {
		Random rnd = new Random();
		for (int r = 0; r < rounds.size(); r++) {
			List<String> l = rounds.get(r);
			for (int m = 0; m * 2 + 1 < l.size(); m++) {
				String a = l.get(2 * m), b = l.get(2 * m + 1);
				if (a.equals(YOU) || b.equals(YOU) || winner(r, m) != null) continue;
				double pa = strength(a) / (strength(a) + strength(b));
				int[] s = new int[2];
				while (s[0] < 2 && s[1] < 2) s[rnd.nextDouble() < pa ? 0 : 1]++;
				scores.put(key(r, m), s);
			}
			// next round once every match of this one has a winner
			if (r == rounds.size() - 1 && l.size() > 2) {
				List<String> next = new ArrayList<>();
				for (int m = 0; m * 2 + 1 < l.size(); m++) {
					String w = winner(r, m);
					if (w == null) return;
					next.add(w);
				}
				rounds.add(next);
			}
		}
	}

	private static double strength(String id) {
		if (id.equals("random")) return 2;
		Trainers.Trainer t = Trainers.byId(id);
		return t.level == null ? 2 : 1 + t.level.ordinal() * 1.5;
	}

	public String champion() {
		int last = rounds.size() - 1;
		if (last < 0 || rounds.get(last).size() != 2) return null;
		return winner(last, 0);
	}

	public static String name(String id) {
		if (id.equals(YOU)) return "You";
		if (id.equals("random")) return "Random team";
		return Trainers.byId(id).name;
	}

	public static String roundName(int r) { return r == 0 ? "Quarter final" : r == 1 ? "Semi final" : "Final"; }
}
