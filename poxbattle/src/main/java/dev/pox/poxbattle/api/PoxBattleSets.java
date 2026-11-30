package dev.pox.poxbattle.api;

import dev.pox.poxbattle.data.Data;
import dev.pox.poxbattle.data.Ranked;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Small read-only door into PoxBattle's ranked usage for other mods (used by PoxMon's box analysis, called by
 * reflection, so neither mod needs the other). Only plain Java types go out. Nothing here changes PoxBattle.
 */
public final class PoxBattleSets {
	private PoxBattleSets() {}

	private static volatile boolean started;

	/** Starts reading the ranked list (saved copy first) if PoxBattle has not done so; true once it is read. */
	public static boolean start() {
		Ranked r = Data.get().ranked;
		if (!started && !r.done) {
			started = true;
			CompletableFuture.runAsync(() -> r.loadIndex(24));
		}
		return r.done;
	}

	/** true when the list was read and the ranked site was reachable (or a saved copy exists). */
	public static boolean available() {
		Ranked r = Data.get().ranked;
		return r.done && r.available;
	}

	/** Usage in percent (0 when the species is not in the ranked list). */
	public static double usage(String species) {
		return Data.get().ranked.usageOf(species);
	}

	/** The ranked season and rating used, e.g. "season-7 1000+". */
	public static String source() {
		Ranked r = Data.get().ranked;
		return (r.file != null ? r.file.label() : r.season) + " " + dev.pox.poxbattle.Config.get().rankedElo + "+";
	}

	/**
	 * Most used set of a species: "nature" (String), "evs" (int[6]), "spreadPct" (double), "ability" (String),
	 * "moves" (List of String, most used first), "items" (List of String), "usage" (double). null while it is still
	 * loading (the first call starts the download) or when the species is not in the ranked list.
	 */
	public static Map<String, Object> set(String species) {
		Ranked.Usage u = Data.get().ranked.of(species);
		if (u == null) return null;
		Map<String, Object> m = new HashMap<>();
		if (!u.spreads.isEmpty()) {
			Ranked.Spread s = u.spreads.get(0);
			m.put("nature", s.nature());
			m.put("evs", s.evs().clone());
			m.put("spreadPct", s.pct());
		}
		if (!u.abilities.isEmpty()) m.put("ability", u.abilities.get(0).name());
		List<String> moves = new ArrayList<>(), items = new ArrayList<>();
		for (Ranked.Share s : u.moves) moves.add(s.name());
		for (Ranked.Share s : u.items) items.add(s.name());
		m.put("moves", moves);
		m.put("items", items);
		m.put("usage", u.usage);
		return m;
	}
}
