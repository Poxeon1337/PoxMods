package dev.pox.poxmon.track;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.pox.poxmon.Config;
import dev.pox.poxmon.PoxMon;
import dev.pox.poxmon.track.WonderTrade.Line;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Every Wonder Trade line seen (1.31.0, owner 2026-12-25: "see what was taken out, what was put in"): per server, in
 * time order. Kept in config/poxmon/wondertrade-history.jsonl, one line per trade line, appended every few seconds
 * (no full rewrite on every line). The normal build keeps the newest {@link #keep} per server; PoxMon Dev keeps all of
 * them in a file of its own (it sets {@link #keep} and {@link #fileName} before the first line).
 */
public final class TradeLog {
	private TradeLog() {}

	/** How many lines per server stay (newest). */
	public static int keep = 2000;
	/** The file in config/poxmon. */
	public static String fileName = "wondertrade-history.jsonl";

	private static Map<String, List<Line>> lines;
	private static String loadedFrom;
	private static final List<String> pending = new ArrayList<>();
	private static long lastFlush;
	private static int fileLines, version;
	private static final Gson GSON = new Gson();

	private static Path file() {
		return Config.dir().resolve(fileName);
	}

	private static synchronized Map<String, List<Line>> data() {
		if (lines == null || !fileName.equals(loadedFrom)) {
			lines = new HashMap<>();
			loadedFrom = fileName;
			pending.clear();
			fileLines = 0;
			try {
				Path f = file();
				if (Files.exists(f)) {
					for (String row : Files.readAllLines(f, StandardCharsets.UTF_8)) {
						if (row.isBlank()) continue;
						fileLines++;
						try {
							JsonObject o = GSON.fromJson(row, JsonObject.class);
							String server = o.get("s").getAsString();
							Line l = new Line(o.get("a").getAsBoolean(), o.get("p").getAsString(), o.get("n").getAsString(),
								o.get("g").getAsInt(), o.get("t").getAsLong(), o.has("i") ? o.get("i").getAsLong() : 0);
							lines.computeIfAbsent(server, k -> new ArrayList<>()).add(l);
						} catch (Exception bad) {
							// a broken line (game closed while writing): skip it
						}
					}
				}
				boolean cut = false;
				for (List<Line> l : lines.values()) {
					if (once(l)) cut = true;
					l.sort((a, b) -> Long.compare(a.at(), b.at()));
					if (l.size() > keep) {
						l.subList(0, l.size() - keep).clear();
						cut = true;
					}
				}
				if (cut) rewrite();
			} catch (Exception e) {
				PoxMon.LOG.warn("PoxMon: {}: {}", fileName, e.toString());
			}
		}
		return lines;
	}

	/** Takes out lines that are there twice (same person, Pokemon and millisecond: the same line read in again). */
	private static boolean once(List<Line> l) {
		java.util.Set<Line> set = new java.util.LinkedHashSet<>(l);
		if (set.size() == l.size()) return false;
		PoxMon.LOG.info("PoxMon: {}: {} lines were there more than once, taken out", fileName, l.size() - set.size());
		l.clear();
		l.addAll(set);
		return true;
	}

	/** A line of this server (from WonderTrade). */
	static synchronized void add(String server, Line l) {
		List<Line> list = data().computeIfAbsent(server, k -> new ArrayList<>());
		int i = list.size();
		while (i > 0 && list.get(i - 1).at() > l.at()) i--; // in time order, also when a line comes late
		list.add(i, l);
		if (list.size() > keep) list.remove(0);
		pending.add(json(server, l));
		version++;
	}

	/** Lines of another time (PoxMon Dev: its older list), merged in time order; the file is written anew. */
	public static synchronized void importLines(String server, Collection<Line> more) {
		if (more.isEmpty()) return;
		List<Line> list = data().computeIfAbsent(server, k -> new ArrayList<>());
		list.addAll(more);
		once(list);
		list.sort((a, b) -> Long.compare(a.at(), b.at()));
		if (list.size() > keep) list.subList(0, list.size() - keep).clear();
		pending.clear();
		rewrite();
		version++;
	}

	/** The lines of a server, oldest first (a copy: callers keep it until {@link #version()} changes). */
	public static synchronized List<Line> lines(String server) {
		List<Line> l = data().get(server);
		return l == null ? List.of() : new ArrayList<>(l);
	}

	/** How many were put in [0] and taken out [1] on a server since a time (no copy). */
	public static synchronized int[] since(String server, long from) {
		int[] n = new int[2];
		List<Line> l = data().get(server);
		if (l != null) for (int i = l.size() - 1; i >= 0 && l.get(i).at() >= from; i--) n[l.get(i).added() ? 0 : 1]++;
		return n;
	}

	/** Changes with every new line. */
	public static synchronized int version() {
		return version;
	}

	/** At most every 5 s, when something new came. */
	static void flushSoon() {
		if (!pending.isEmpty() && System.currentTimeMillis() - lastFlush > 5000) flush();
	}

	static synchronized void flush() {
		if (pending.isEmpty()) return;
		lastFlush = System.currentTimeMillis();
		try {
			int kept = 0;
			for (List<Line> l : data().values()) kept += l.size();
			if (fileLines + pending.size() > 2L * Math.max(kept, 1) + 200) {
				// the file holds far more than is kept: write it anew instead of growing it
				pending.clear();
				rewrite();
				return;
			}
			Files.createDirectories(Config.dir());
			StringBuilder b = new StringBuilder();
			for (String s : pending) b.append(s).append('\n');
			Files.writeString(file(), b, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
			fileLines += pending.size();
			pending.clear();
		} catch (Exception e) {
			PoxMon.LOG.warn("PoxMon: {}: {}", fileName, e.toString());
		}
	}

	private static void rewrite() {
		try {
			Files.createDirectories(Config.dir());
			StringBuilder b = new StringBuilder();
			int n = 0;
			for (var e : lines.entrySet())
				for (Line l : e.getValue()) {
					b.append(json(e.getKey(), l)).append('\n');
					n++;
				}
			Path tmp = file().resolveSibling(fileName + ".tmp");
			Files.writeString(tmp, b, StandardCharsets.UTF_8);
			Files.move(tmp, file(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			fileLines = n;
		} catch (Exception e) {
			PoxMon.LOG.warn("PoxMon: {}: {}", fileName, e.toString());
		}
	}

	private static String json(String server, Line l) {
		JsonObject o = new JsonObject();
		o.addProperty("s", server);
		o.addProperty("a", l.added());
		o.addProperty("p", l.player());
		o.addProperty("n", l.species());
		o.addProperty("g", l.signs());
		o.addProperty("t", l.at());
		if (l.inFor() > 0) o.addProperty("i", l.inFor());
		return GSON.toJson(o);
	}

	/** Test bench only: forget a server's lines. */
	static synchronized void benchClear(String server) {
		data().remove(server);
		pending.clear();
		rewrite();
		version++;
	}
}
