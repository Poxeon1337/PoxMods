package dev.pox.poxbattle.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.pox.poxbattle.PoxBattle;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** The player's own notes: one per team and one per Pokemon of a team (notes.json); shown in the builder and in battle tooltips. */
public final class Notes {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Map<String, String> data;

	private static Path file() { return PoxBattle.dir().resolve("notes.json"); }

	@SuppressWarnings("unchecked")
	private static synchronized Map<String, String> data() {
		if (data != null) return data;
		data = new TreeMap<>();
		try {
			if (Files.exists(file())) { Map<String, String> m = GSON.fromJson(Files.readString(file()), Map.class); if (m != null) data.putAll(m); }
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: could not read the notes ({})", e.toString());
		}
		return data;
	}

	private static String monKey(String team, String species) { return "mon:" + team + "|" + Data.toId(species); }

	public static String team(String team) { return data().getOrDefault("team:" + team, ""); }
	public static String mon(String team, String species) { return team.isEmpty() ? "" : data().getOrDefault(monKey(team, species), ""); }

	public static void setTeam(String team, String text) { set("team:" + team, text); }
	public static void setMon(String team, String species, String text) { set(monKey(team, species), text); }

	private static synchronized void set(String key, String text) {
		if (text == null || text.isBlank()) data().remove(key); else data().put(key, text.trim());
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(data));
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: could not save the notes ({})", e.toString());
		}
	}

	/** Notes follow a renamed team. */
	public static synchronized void renamed(String from, String to) {
		Map<String, String> moved = new HashMap<>();
		for (Iterator<Map.Entry<String, String>> it = data().entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<String, String> e = it.next();
			if (e.getKey().equals("team:" + from)) { moved.put("team:" + to, e.getValue()); it.remove(); }
			else if (e.getKey().startsWith("mon:" + from + "|")) { moved.put("mon:" + to + e.getKey().substring(4 + from.length()), e.getValue()); it.remove(); }
		}
		if (moved.isEmpty()) return;
		data().putAll(moved);
		set("", "");
	}
}
