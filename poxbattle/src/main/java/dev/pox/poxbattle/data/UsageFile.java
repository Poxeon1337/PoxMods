package dev.pox.poxbattle.data;

import com.google.gson.Gson;
import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.PoxBattle;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ranked usage of one season stage and rating as one file ("usage-1500.json"): the list of Pokemon with their usage
 * and, for those it has, their moves, items, abilities, team mates and spreads - the same content as the ranked
 * website's pages, for seasons the website does not have. Looked for in config/poxbattle/usage-export (a file made on
 * this computer), then downloaded from {@link #SHARED} (or the address "usageUrl" in the settings file; "off" = never).
 */
public final class UsageFile {
	public int format = 1, season, stage, bracket, tier;
	/** When the data was read from the game (ms). */
	public long captured;
	public int battles, teams;
	/** Pokemon in usage order: name and usage in percent. */
	public List<Ranked.Share> index = new ArrayList<>();
	/** id -> details, for the Pokemon whose details are in the file. */
	public Map<String, Ranked.Usage> usage = new LinkedHashMap<>();

	/** Where the shared usage files are (the public repository of the Pox mods). */
	public static final String SHARED = "https://raw.githubusercontent.com/Poxeon1337/PoxMods/main/data/poxbattle/";

	private static final Gson GSON = new Gson();

	public static Path exportDir() { return PoxBattle.dir().resolve("usage-export"); }

	public static String fileName(String elo) { return "usage-" + elo + ".json"; }

	/** "Season 10 end" */
	public String label() { return "Season " + season + (stage == 0 ? " mid" : " end"); }

	public String toJson() { return GSON.toJson(this); }

	static UsageFile parse(String json) {
		try {
			UsageFile f = json == null ? null : GSON.fromJson(json, UsageFile.class);
			if (f == null || f.index == null || f.index.isEmpty()) return null;
			if (f.usage == null) f.usage = new LinkedHashMap<>();
			return f;
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: usage file unreadable ({})", e.toString());
			return null;
		}
	}

	/** The file for a rating ("1000", "1300", "1500"), or null: this computer's own first, then the download. again: see {@link Net#cached}. */
	public static UsageFile load(String elo, double maxAgeHours, Runnable again) {
		try {
			Path own = exportDir().resolve(fileName(elo));
			if (Files.exists(own)) {
				UsageFile f = parse(Files.readString(own, StandardCharsets.UTF_8));
				if (f != null) return f;
			}
		} catch (Exception ignored) {}
		String url = Config.get().usageUrl;
		if (url == null || url.isBlank()) url = SHARED;
		if (url.equalsIgnoreCase("off")) return null;
		if (!url.endsWith("/")) url += "/";
		String cache = "usage/" + fileName(elo);
		return parse(maxAgeHours <= 0 ? Net.get(url + fileName(elo), cache, 0) : Net.cached(url + fileName(elo), cache, maxAgeHours, again));
	}
}
