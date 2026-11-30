package dev.pox.poxbattle.data;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.PoxBattle;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cobblemon Delta's own ranked usage (ranked.cobblemondelta.com): per Pokemon the share of moves, items, abilities,
 * EV spreads and teammates. Used for suggested sets, for the opponent's guesses of hidden sets and for the
 * trainers' teams. Pages are read lazily (one Pokemon at a time) and kept for a day.
 */
public final class Ranked {
	public record Share(String name, double pct) {}
	public record Spread(String nature, int[] evs, double pct) {}
	public static final class Usage {
		public String id = "", name = "";
		public double usage;
		public List<Share> moves = new ArrayList<>(), items = new ArrayList<>(), abilities = new ArrayList<>(), teammates = new ArrayList<>();
		public List<Spread> spreads = new ArrayList<>();
	}

	private static final Gson GSON = new Gson();
	private final ExecutorService pool = Executors.newFixedThreadPool(2, r -> { Thread t = new Thread(r, "PoxBattle ranked"); t.setDaemon(true); return t; });
	private final Map<String, Usage> byId = new ConcurrentHashMap<>();
	private final Set<String> asked = ConcurrentHashMap.newKeySet();
	public volatile List<Share> index = List.of();     // Pokemon in usage order (id = page name)
	public volatile String season = "";
	/** false when the ranked site could not be read (offline mode without a saved copy, no connection). */
	public volatile boolean available = true;
	/** true once the index was read (or failed); teams wait for it before they fall back to building without usage. */
	public volatile boolean done;

	/** The usage file in use (newer seasons than the website has), or null: then everything comes from the website. */
	public volatile UsageFile file;

	/** What the usage is from, for the player: "Season 10 end (game data, 219 Pokemon, sets of 37)" or "season 6 (ranked website)". */
	public String source() {
		UsageFile f = file;
		if (f != null) return f.label() + " · game data, " + f.index.size() + " Pokemon" + (f.usage.size() < f.index.size() ? ", sets of " + f.usage.size() : "");
		return season.isEmpty() ? "not loaded" : season.replace('-', ' ') + " · ranked website";
	}

	/** One word for "which season is this": changes when a newer one is in use. */
	public String seasonKey() { UsageFile f = file; return f != null ? "season-" + f.season + (f.stage == 0 ? "-mid" : "") : season; }

	/** The usage file changed (read again from the game, or downloaded): take it in. */
	public void reload() { pool.submit(() -> loadIndex(24)); }

	public String base() {
		return Config.get().rankedUrl + season + "/end/" + Config.get().rankedElo + "/";
	}

	/** Reads the list of Pokemon (newest season, end of season) and the saved pages. */
	public void loadIndex(double maxAgeHours) {
		byId.clear();
		asked.clear();
		try {
			// a saved copy is used at once; an old one is downloaded again in the background and the index read again then
			Runnable again = () -> loadIndex(maxAgeHours);
			String root = maxAgeHours <= 0 ? Net.get(Config.get().rankedUrl, "ranked/root.html", 0) : Net.cached(Config.get().rankedUrl, "ranked/root.html", maxAgeHours, again);
			int best = 0;
			if (root != null) {
				Matcher m = Pattern.compile("season-(\\d+)").matcher(root);
				while (m.find()) best = Math.max(best, Integer.parseInt(m.group(1)));
			}
			if (best == 0) best = 6;
			season = "season-" + best;
			// a usage file of a newer season than the website has goes first; the website stays the source for the
			// sets of Pokemon the file has no details for
			UsageFile f = UsageFile.load(Config.get().rankedElo, maxAgeHours, again);
			if (f != null && f.season >= best) {
				file = f;
				index = f.index;
				for (Map.Entry<String, Usage> e : f.usage.entrySet()) byId.put(Data.toId(e.getKey()), e.getValue());
				available = true;
				return;
			}
			file = null;
			// the site has no list page of its own: every division is reached through a Pokemon page (the start page
			// redirects to the 1000+ page of the most used Pokemon), whose side bar lists all Pokemon of the division
			List<Share> rootList = root == null ? List.of() : sidebar(root);
			String first = rootList.isEmpty() ? "greattusk" : rootList.get(0).name();
			String elo = Config.get().rankedElo;
			String page = maxAgeHours <= 0 ? Net.get(base() + first, "ranked/" + season + "-" + elo + ".html", 0)
				: Net.cached(base() + first, "ranked/" + season + "-" + elo + ".html", maxAgeHours, again);
			if (page == null || sidebar(page).isEmpty()) page = Net.get(base(), "ranked/" + season + "-" + elo + "-list.html", maxAgeHours);
			if ((page == null || sidebar(page).isEmpty()) && "1000".equals(elo) && !rootList.isEmpty()) page = root;
			available = page != null && !sidebar(page).isEmpty();
			if (!available) { PoxBattle.LOG.warn("PoxBattle: no ranked usage for {} {}+", season, elo); return; }
			List<Share> list = sidebar(page);
			index = list;
			// the page that was read is also the usage page of the Pokemon it was opened for
			String shown = page == root ? rootList.get(0).name() : first;
			Usage u = parse(page, shown);
			if (u != null) byId.put(Data.toId(u.id), u);
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: ranked index failed ({})", e.toString());
			available = false;
		} finally {
			done = true;
		}
	}

	private static final Pattern SIDEBAR = Pattern.compile("<a href=\"([a-z0-9-]+)\">\\s*<div class=\"sidebar-pokemon[^\"]*\">\\s*<p>([^<]*)</p>\\s*<p>([0-9.]+)%</p>");

	static List<Share> sidebar(String html) {
		List<Share> list = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		Matcher m = SIDEBAR.matcher(html);   // the page lists every Pokemon twice (wide and narrow layout)
		while (m.find()) if (seen.add(m.group(1))) list.add(new Share(m.group(1), Double.parseDouble(m.group(3))));
		return list;
	}

	/** Usage of one Pokemon (species name or id), or null while it is still loading / unknown. */
	public Usage of(String species) {
		String id = Data.toId(species);
		Usage u = byId.get(id);
		if (u != null) return u;
		String page = pageName(id);
		if (file != null) page = page == null ? null : webName(page);   // file in use: the website only knows its own spelling
		String pg = page;
		if (page != null && asked.add(id)) pool.submit(() -> {
			String html = Net.get(base() + pg, "ranked/" + season + "-" + Config.get().rankedElo + "-" + pg + ".html", 24);
			Usage p = html == null ? null : parse(html, pg);
			if (p != null) byId.put(id, p);
		});
		return null;
	}

	/** Usage of one Pokemon if it is loaded already (never starts a download). */
	public Usage peek(String species) { return byId.get(Data.toId(species)); }

	/** Loads the usage of the n most used Pokemon (for the trainers' teams). */
	public void prefetch(int n) {
		for (int i = 0; i < Math.min(n, index.size()); i++) of(index.get(i).name());
	}

	/** The website's page name of a Pokemon ("Tinkaton-Gamma" -> "tinkaton-gamma", "Great Tusk" -> "greattusk"). */
	private static String webName(String name) {
		StringBuilder b = new StringBuilder();
		for (String part : name.toLowerCase(Locale.ROOT).split("-")) { if (b.length() > 0) b.append('-'); b.append(part.replaceAll("[^a-z0-9]", "")); }
		return b.toString();
	}

	private String pageName(String id) {
		for (Share s : index) if (Data.toId(s.name()).equals(id)) return s.name();
		return null;
	}

	public double usageOf(String species) {
		String id = Data.toId(species);
		for (Share s : index) if (Data.toId(s.name()).equals(id)) return s.pct();
		return 0;
	}

	static Usage parse(String html, String page) {
		Usage u = new Usage();
		u.id = page;
		Matcher h = Pattern.compile("<h1>([^<]*)</h1>").matcher(html);
		if (h.find()) u.name = h.group(1).trim();
		Matcher pct = Pattern.compile("Usage Percent</p>\\s*<p[^>]*>([0-9.]+)%").matcher(html);
		if (pct.find()) u.usage = Double.parseDouble(pct.group(1));
		u.moves = section(html, "Moves");
		u.teammates = section(html, "Teammates");
		u.items = section(html, "Items");
		u.abilities = section(html, "Abilities");
		for (Share s : section(html, "EV Spreads")) {
			String[] p = s.name().split("\\s+");
			if (p.length != 2) continue;
			String[] v = p[1].split("/");
			if (v.length != 6) continue;
			int[] evs = new int[6];
			try { for (int i = 0; i < 6; i++) evs[i] = Integer.parseInt(v[i]); } catch (NumberFormatException e) { continue; }
			u.spreads.add(new Spread(p[0], evs, s.pct()));
		}
		return u.moves.isEmpty() && u.items.isEmpty() ? null : u;
	}

	/** Name / percent pairs of one section ("Moves", "Items" ...), "Other" left out. */
	private static List<Share> section(String html, String header) {
		List<Share> out = new ArrayList<>();
		int a = html.indexOf("<h2 class=\"data-header\">" + header);
		if (a < 0) return out;
		int b = html.indexOf("<h2 class=\"data-header\">", a + 10);
		String part = html.substring(a, b < 0 ? html.length() : b);
		Matcher m = Pattern.compile("<p[^>]*>([^<%]+)</p>|<p[^>]*>([0-9.]+)%</p>").matcher(part);
		String name = null;
		while (m.find()) {
			if (m.group(1) != null) name = m.group(1).trim();
			else if (name != null) {
				if (!name.equalsIgnoreCase("Other")) out.add(new Share(name, Double.parseDouble(m.group(2))));
				name = null;
			}
		}
		return out;
	}

	public String toJson() { return GSON.toJson(byId); }

	@SuppressWarnings("unused")
	private static final java.lang.reflect.Type TYPE = new TypeToken<Map<String, Usage>>() {}.getType();
}
