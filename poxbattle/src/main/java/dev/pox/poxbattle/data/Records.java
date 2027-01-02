package dev.pox.poxbattle.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pox.poxbattle.PoxBattle;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/**
 * The player's record: wins and losses (the old Elo numbers stay in the file but are no longer shown) per trainer, the best gauntlet run, and saved battles (replays).
 * Saved in config/poxbattle/records.json and config/poxbattle/replays/.
 */
public final class Records {
	private Records() {}
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	public static final int START_ELO = 1000, KEEP_REPLAYS = 40;

	public static final class Stats {
		public int elo = START_ELO, best = START_ELO;
		public int wins, losses, ties;
		/** trainer id -> {wins, losses} */
		public Map<String, int[]> trainers = new LinkedHashMap<>();
		public int gauntletBest, gauntletRuns, gauntletCleared;
		public int streak, bestStreak;              // wins in a row
		public long dailyDone;                      // epoch day of the last won daily challenge
		public int dailyStreak, dailyBest;          // daily challenges won on days in a row
		/** Badges: trainer id -> time of the first win against it; "cup" ids for tournament wins. */
		public Map<String, Long> badges = new LinkedHashMap<>();
	}

	private static Stats stats;

	private static Path file() { return PoxBattle.dir().resolve("records.json"); }
	public static Path replayDir() { return PoxBattle.dir().resolve("replays"); }

	public static synchronized Stats get() {
		if (stats != null) return stats;
		try {
			if (Files.exists(file())) stats = GSON.fromJson(Files.readString(file()), Stats.class);
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: records unreadable ({})", e.toString());
		}
		if (stats == null) stats = new Stats();
		if (stats.trainers == null) stats.trainers = new LinkedHashMap<>();
		if (stats.badges == null) stats.badges = new LinkedHashMap<>();
		// badges for wins from before badges existed
		for (Map.Entry<String, int[]> e : stats.trainers.entrySet()) if (e.getValue()[0] > 0) stats.badges.putIfAbsent(e.getKey(), 0L);
		return stats;
	}

	private static synchronized void save() {
		try {
			Files.createDirectories(PoxBattle.dir());
			Files.writeString(file(), GSON.toJson(get()));
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: could not save records ({})", e.toString());
		}
	}

	/** Rating of a difficulty (the trainers' Elo). */
	public static int rating(Trainers.Level l) {
		return switch (l == null ? Trainers.Level.MEDIUM : l) { case EASY -> 1000; case MEDIUM -> 1200; case HARD -> 1400; case EXPERT -> 1600; case MASTER -> 1800; };
	}

	/** Counts a finished battle; returns the Elo change. score: 1 win, 0.5 tie, 0 loss. */
	public static synchronized int finish(String trainerId, Trainers.Level level, double score) {
		Stats s = get();
		double expected = 1 / (1 + Math.pow(10, (rating(level) - s.elo) / 400.0));
		int delta = (int) Math.round(32 * (score - expected));
		s.elo = Math.max(100, s.elo + delta);
		s.best = Math.max(s.best, s.elo);
		int[] wl = s.trainers.computeIfAbsent(trainerId, k -> new int[2]);
		if (score >= 1) { s.wins++; wl[0]++; s.streak++; s.bestStreak = Math.max(s.bestStreak, s.streak); s.badges.putIfAbsent(trainerId, System.currentTimeMillis()); }
		else if (score <= 0) { s.losses++; wl[1]++; s.streak = 0; }
		else { s.ties++; s.streak = 0; }
		save();
		return delta;
	}

	/** A finished daily challenge: a win on the day after the last one continues the streak. */
	public static synchronized void daily(long day, boolean won) {
		Stats s = get();
		if (!won || s.dailyDone == day) return;
		s.dailyStreak = s.dailyDone == day - 1 ? s.dailyStreak + 1 : 1;
		s.dailyBest = Math.max(s.dailyBest, s.dailyStreak);
		s.dailyDone = day;
		save();
	}

	/** The daily streak as it stands today (0 when a day was missed). */
	public static int dailyStreakNow(long today) {
		Stats s = get();
		return s.dailyDone >= today - 1 ? s.dailyStreak : 0;
	}

	/** Gives a badge (e.g. a tournament cup); true when it is new. */
	public static synchronized boolean badge(String id) {
		boolean neu = get().badges.putIfAbsent(id, System.currentTimeMillis()) == null;
		if (neu) save();
		return neu;
	}

	/** Forgets every result, badge and the gauntlet record (replays stay). */
	public static synchronized void reset() {
		stats = new Stats();
		save();
	}

	/** End of a gauntlet run: how many trainers were beaten, and whether all were. */
	public static synchronized void gauntlet(int beaten, boolean cleared) {
		Stats s = get();
		s.gauntletRuns++;
		s.gauntletBest = Math.max(s.gauntletBest, beaten);
		if (cleared) s.gauntletCleared++;
		save();
	}

	// --- replays -------------------------------------------------------------------------------------------------

	public record Replay(Path file, String trainer, String level, String rules, String result, int turns, long time, int delta) {}

	public static Path saveReplay(JsonObject replay) {
		try {
			Files.createDirectories(replayDir());
			long t = replay.get("time").getAsLong();
			String name = new java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new Date(t)) + "_" + Data.toId(replay.get("trainer").getAsString()) + ".json";
			Path out = replayDir().resolve(name);
			Files.writeString(out, replay.toString());
			List<Replay> all = replays();
			for (int i = KEEP_REPLAYS; i < all.size(); i++) Files.deleteIfExists(all.get(i).file());
			return out;
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: could not save the replay ({})", e.toString());
			return null;
		}
	}

	/** Saved battles, newest first (only the header is read). */
	public static List<Replay> replays() {
		List<Replay> out = new ArrayList<>();
		if (!Files.isDirectory(replayDir())) return out;
		try (Stream<Path> files = Files.list(replayDir())) {
			for (Path f : files.filter(p -> p.toString().endsWith(".json")).toList()) {
				try {
					JsonObject o = load(f);
					out.add(new Replay(f, str(o, "trainer"), str(o, "level"), str(o, "rules"), str(o, "result"),
						o.has("turns") ? o.get("turns").getAsInt() : 0, o.has("time") ? o.get("time").getAsLong() : 0,
						o.has("delta") ? o.get("delta").getAsInt() : 0));
				} catch (Exception ignored) {}
			}
		} catch (Exception ignored) {}
		out.sort(Comparator.comparingLong(Replay::time).reversed());
		return out;
	}

	public static JsonObject load(Path f) throws Exception { return JsonParser.parseString(Files.readString(f)).getAsJsonObject(); }

	public static void delete(Path f) {
		try { Files.deleteIfExists(f); } catch (Exception ignored) {}
	}

	private static String str(JsonObject o, String k) { return o.has(k) ? o.get(k).getAsString() : ""; }
}
