package dev.pox.poxbattle.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.PoxBattle;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * What moved in the ranked usage since the player last looked: the usage list is remembered (usage-seen.json); when
 * a new season is there, or the remembered list is a week old and the numbers changed, the risers, fallers and new
 * names are offered on Home. Looking at them remembers the list of now.
 */
public final class UsageNews {
	public record Change(String name, double before, double now, int rankBefore, int rankNow) {
		public double delta() { return now - before; }
	}

	private static final class Seen { String season = "", elo = ""; long time; LinkedHashMap<String, Double> usage = new LinkedHashMap<>(); }
	private static final Gson GSON = new GsonBuilder().create();
	private static final long WEEK = 7L * 24 * 3600 * 1000;
	private static Seen seen;
	private static List<Change> changes = List.of();
	private static String checkedFor = "", from = "";

	private static Path file() { return PoxBattle.dir().resolve("usage-seen.json"); }

	private static Seen seen() {
		if (seen != null) return seen;
		try { if (Files.exists(file())) seen = GSON.fromJson(Files.readString(file()), Seen.class); } catch (Exception ignored) {}
		if (seen == null) seen = new Seen();
		if (seen.usage == null) seen.usage = new LinkedHashMap<>();
		return seen;
	}

	private static void remember(Data d) {
		Seen s = new Seen();
		s.season = d.ranked.seasonKey(); s.elo = Config.get().rankedElo; s.time = System.currentTimeMillis();
		for (Ranked.Share sh : d.ranked.index) s.usage.put(sh.name(), sh.pct());
		seen = s;
		try { Files.createDirectories(file().getParent()); Files.writeString(file(), GSON.toJson(s)); } catch (Exception e) { PoxBattle.LOG.warn("PoxBattle: could not save the usage list ({})", e.toString()); }
	}

	/** The changes worth showing (empty: nothing new). Cheap after the first call for a list. */
	public static synchronized List<Change> changes(Data d) {
		if (!d.loaded() || d.ranked.index.isEmpty()) return List.of();
		String key = d.ranked.seasonKey() + "|" + Config.get().rankedElo + "|" + d.ranked.index.size();
		if (key.equals(checkedFor)) return changes;
		checkedFor = key;
		Seen s = seen();
		if (s.usage.isEmpty() || !s.elo.equals(Config.get().rankedElo)) { remember(d); changes = List.of(); return changes; }
		boolean newSeason = !s.season.equals(d.ranked.seasonKey());
		if (!newSeason && System.currentTimeMillis() - s.time < WEEK) { changes = List.of(); return changes; }
		List<String> before = new ArrayList<>(s.usage.keySet());
		List<Change> out = new ArrayList<>();
		for (int i = 0; i < d.ranked.index.size(); i++) {
			Ranked.Share sh = d.ranked.index.get(i);
			Double old = s.usage.get(sh.name());
			int rb = before.indexOf(sh.name());
			if (old == null) { if (i < 60) out.add(new Change(sh.name(), 0, sh.pct(), -1, i + 1)); }
			else if (Math.abs(sh.pct() - old) >= 1.0 || (Math.abs(rb - i) >= 5 && i < 40)) out.add(new Change(sh.name(), old, sh.pct(), rb + 1, i + 1));
		}
		Set<String> nowNames = new HashSet<>();
		for (Ranked.Share sh : d.ranked.index) nowNames.add(sh.name());
		for (int i = 0; i < before.size() && i < 60; i++) if (!nowNames.contains(before.get(i))) out.add(new Change(before.get(i), s.usage.get(before.get(i)), 0, i + 1, -1));
		from = newSeason ? s.season.replace('-', ' ') : "a week ago";
		changes = out;
		if (out.isEmpty()) remember(d);
		return changes;
	}

	/** Test bench: forget what was read, so a changed usage-seen.json counts. */
	public static synchronized void benchReset() { seen = null; checkedFor = ""; changes = List.of(); }

	/** "season 5" or "a week ago": what the changes are compared with. */
	public static String since() { return from; }

	/** The player has looked: from now on the list of today counts. */
	public static synchronized void markSeen(Data d) { remember(d); changes = List.of(); }
}
