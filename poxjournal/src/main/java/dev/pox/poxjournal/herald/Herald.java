package dev.pox.poxjournal.herald;

import dev.pox.poxjournal.Dex;
import dev.pox.poxjournal.Entry;
import dev.pox.poxjournal.Expeditions;
import dev.pox.poxjournal.Kind;
import dev.pox.poxjournal.Names;
import dev.pox.poxjournal.Store;
import dev.pox.poxjournal.book.Pages;
import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Azure Alcove Town Herald: a black and white weekly paper about the player's world. Each finished week gets one issue
 * (made the first time the book is opened after it, kept for good): a front page story made from the week in the
 * journal, and stories from the pool - mostly about the mobs and Pokémon the player has met, with letters, myths, the
 * weather, sport, notices and small ads. The week still running can be read as an early edition.
 */
public final class Herald {
	private Herald() {}

	/** One story as printed. */
	public static final class Article {
		public String section = "", head = "", deck = "", by = "";
		public List<String> body = new ArrayList<>();
	}

	/** One issue. */
	public static final class Issue {
		public String week = "";
		public int no;
		public long made;
		/** Monday of the week (yyyy-mm-dd). */
		public String monday = "";
		public Article lead = new Article();
		public List<Article> stories = new ArrayList<>();
		/** Picture of the week (file in the screenshots folder) and its caption, null = none. */
		public String picture;
		public String pictureCap = "";
		/** "The week in numbers": label -> value, in order. */
		public LinkedHashMap<String, String> numbers = new LinkedHashMap<>();
		/** Short sayings to fill a gap in a column. */
		public List<String> sayings = new ArrayList<>();
		/** Not stored: the week still running. */
		public transient boolean early;

		public List<Article> of(String section) {
			List<Article> l = new ArrayList<>();
			for (Article a : stories) if (a.section.equals(section)) l.add(a);
			return l;
		}
	}

	/** Sections that are not ordinary stories. */
	static final Set<String> COLUMNS = Set.of("myth", "letter", "weather", "sport", "notice", "ad");

	// ------------------------------------------------------------------ which issues there are

	/** Makes the issues of finished weeks that were played and have none yet. Returns the newest new one, or null. */
	public static Issue ensure() {
		if (!Store.loaded() || Store.readingOther()) return null;
		Store.Data d = Store.data();
		LocalDate today = LocalDate.now();
		String thisWeek = Pages.weekKey(today);
		// the last few played weeks before this one (not further back than 4: an old journal gets no pile of papers)
		List<String> weeks = new ArrayList<>();
		for (int back = 4; back >= 1; back--) {
			LocalDate m = today.with(DayOfWeek.MONDAY).minusWeeks(back);
			if (played(m)) weeks.add(Pages.weekKey(m));
		}
		Issue made = null;
		for (String w : weeks) {
			if (w.equals(thisWeek) || d.herald.containsKey(w)) continue;
			LocalDate monday = mondayOf(w);
			if (monday == null) continue;
			Issue is = make(monday, d.herald.size() + 1, false);
			d.herald.put(w, is);
			made = is;
		}
		if (made != null) Store.changed();
		return made;
	}

	private static boolean played(LocalDate monday) {
		for (int i = 0; i < 7; i++) {
			LocalDate x = monday.plusDays(i);
			if (Store.played(x) > 0 || !Store.of(x).isEmpty()) return true;
		}
		return false;
	}

	static LocalDate mondayOf(String week) {
		try {
			String[] p = week.split("-W");
			var wf = java.time.temporal.WeekFields.ISO;
			return LocalDate.of(Integer.parseInt(p[0]), 6, 1).with(wf.weekBasedYear(), Integer.parseInt(p[0]))
				.with(wf.weekOfWeekBasedYear(), Integer.parseInt(p[1])).with(DayOfWeek.MONDAY);
		} catch (Exception e) {
			return null;
		}
	}

	/** Printed issues, oldest first, and this week's early edition at the end. */
	public static List<Issue> issues() {
		List<Issue> l = new ArrayList<>();
		if (!Store.loaded()) return l;
		l.addAll(Store.data().herald.values());
		l.sort((a, b) -> a.week.compareTo(b.week));
		LocalDate monday = LocalDate.now().with(DayOfWeek.MONDAY);
		if (!Store.data().herald.containsKey(Pages.weekKey(monday))) l.add(make(monday, l.size() + 1, true));
		return l;
	}

	/** A printed issue nobody has read yet (it arrives with a toss onto the book), or null. */
	public static Issue unread() {
		if (!Store.loaded() || !dev.pox.poxjournal.Config.get().herald) return null;
		Issue best = null;
		for (Issue i : Store.data().herald.values())
			if (i.week.compareTo(Store.data().heraldRead) > 0 && (best == null || i.week.compareTo(best.week) > 0)) best = i;
		return best;
	}

	public static void markRead(Issue i) {
		if (i == null || i.early || !Store.loaded()) return;
		if (i.week.compareTo(Store.data().heraldRead) > 0) {
			Store.data().heraldRead = i.week;
			Store.changed();
		}
	}

	// ------------------------------------------------------------------ making an issue

	/** What was met: ever and in the week. */
	private static final class Ctx {
		Random rnd;
		Set<String> ever = new HashSet<>(), week = new HashSet<>();
		List<String> places = new ArrayList<>(), biomes = new ArrayList<>();
		String player = "the adventurer", world = "Overworld", town = TOWN;
		Map<String, String> facts = new LinkedHashMap<>();
	}

	private static final String[] SAYINGS = {"A torch in the hand is worth two in the chest.", "Never dig straight down, and never trust a quiet cave.",
		"The creeper you do not hear is the one you meet.", "Measure twice, place once.", "He who sleeps at night keeps the phantoms away.",
		"Look an Enderman in the eye only once.", "Rain is the sky's way of saying: stay in and craft.", "The best house is the one you come back to.",
		"Slow as a Slowpoke, sure as the sunrise.", "A full chest is a happy chest, until it is not.", "Every mountain is a pile of stone someone forgot to tidy.",
		"Bread today, cake tomorrow, milk for everything else.", "Plant a tree for every tree you cut, and two for the ones you burned.",
		"An unlit cave is an invitation.", "Do not count your eggs before the chicken has stopped throwing them.", "Gold for the piglin, iron for the golem, bread for the rest of us.",
		"The road home is always shorter than the road out.", "A wise trainer carries more potions than pride.", "What the river takes, the river keeps."};

	/** The town that prints the paper and where most stories happen (the owner's server town). */
	public static final String TOWN = "Azure Alcove Town";

	/** Neighbouring villages, now and then the place of a story. */
	private static final String[] TOWNS = {"Mossbrook", "Little Fernby", "Oakhollow", "Saltmarsh", "Thornbury", "Cobble Cross",
		"Lower Puddleby", "Ashwick", "Brambledown", "Kettleford", "Willowmere", "Stonebridge"};
	private static final String[] REPORTERS = {"Benny Quill", "our own reporter", "M. Featherstone", "the night desk",
		"P. Inkwell", "a correspondent", "Poxeon Ashby", "our travel desk"};

	static Issue make(LocalDate monday, int no, boolean early) {
		Store.Data d = Store.data();
		Issue is = new Issue();
		is.week = Pages.weekKey(monday);
		is.no = no;
		is.made = System.currentTimeMillis();
		is.monday = monday.toString();
		is.early = early;
		Ctx c = new Ctx();
		long seed = (Store.key() == null ? 0 : Store.key().hashCode()) * 31L + monday.toEpochDay();
		c.rnd = new Random(seed);
		c.ever.addAll(d.met.keySet());
		for (var e : d.dex.entrySet()) c.ever.add("mon:" + e.getKey());
		List<Entry> week = new ArrayList<>();
		for (int i = 0; i < 7; i++) {
			LocalDate x = monday.plusDays(i);
			Store.Day info = Store.dayOrNull(x);
			if (info != null) c.week.addAll(info.met);
			week.addAll(Store.of(x));
		}
		week.sort((a, b) -> Long.compare(a.time, b.time));
		try {
			c.player = MinecraftClient.getInstance().getSession().getUsername();
		} catch (Throwable ignored) {
		}
		if (d.name != null && !d.name.isBlank()) c.world = d.name;
		c.town = TOWN;
		for (Entry e : d.entries) {
			if (e.title.startsWith("Waypoint: ")) c.places.add(e.title.substring(10));
			if (e.title.startsWith("New biome: ")) c.biomes.add(e.title.substring(11));
		}
		facts(c, monday, week);
		is.numbers.putAll(numbers(c, monday, week));
		// picture of the week: the last one with a caption, else the last one
		Entry pic = null;
		for (Entry e : week) if (e.kind() == Kind.PICTURE && e.file != null && (pic == null || !e.note.isEmpty() || pic.note.isEmpty())) pic = e;
		if (pic != null) {
			is.picture = pic.file;
			is.pictureCap = pic.note.isEmpty() ? "Seen by " + c.player + " on " + weekday(pic.day()) + "." : pic.note;
		}
		is.lead = lead(c, week, d);
		// the stories: what was met this week first, nothing printed lately
		List<Stories.Story> pool = new ArrayList<>();
		for (Stories.Story s : Stories.all()) if (!s.isLead() && met(s, c.ever)) pool.add(s);
		Set<String> used = new HashSet<>(d.heraldUsed);
		Set<String> taken = new HashSet<>();
		pick(is, c, pool, used, taken, null, true, 1);                  // the front page's second story: a quarrel
		pick(is, c, pool, used, taken, null, false, 6);                 // more stories (as many as there is room for)
		pick(is, c, pool, used, taken, "myth", false, 1);
		pick(is, c, pool, used, taken, "letter", false, 3);
		pick(is, c, pool, used, taken, "weather", false, 1);
		pick(is, c, pool, used, taken, "sport", false, 1);
		pick(is, c, pool, used, taken, "notice", false, 2);
		pick(is, c, pool, used, taken, "ad", false, 4);
		// three sayings for gaps in the columns
		List<String> say = new ArrayList<>(List.of(SAYINGS));
		java.util.Collections.shuffle(say, c.rnd);
		is.sayings.addAll(say.subList(0, 3));
		if (!early) {
			d.heraldUsed.addAll(taken);
			while (d.heraldUsed.size() > 400) d.heraldUsed.remove(0);
		}
		return is;
	}

	static boolean met(Stories.Story s, Set<String> ever) {
		for (List<String> group : s.needs()) {
			boolean ok = false;
			for (String k : group) if (ever.contains(k)) ok = true;
			if (!ok) return false;
		}
		return true;
	}

	private static int weekScore(Stories.Story s, Set<String> week) {
		int n = 0;
		for (List<String> group : s.needs()) for (String k : group) if (week.contains(k)) n++;
		return n;
	}

	/**
	 * Takes n stories of a section (null = ordinary stories) for the issue: met this week counts most, then stories
	 * about someone at all, never one printed lately (unless nothing else is left), a little luck on top.
	 */
	private static void pick(Issue is, Ctx c, List<Stories.Story> pool, Set<String> used, Set<String> taken, String section,
		boolean quarrel, int n) {
		for (int k = 0; k < n; k++) {
			Stories.Story best = null;
			double bestScore = -1e9;
			for (Stories.Story s : pool) {
				if (taken.contains(s.id())) continue;
				boolean column = COLUMNS.contains(s.section());
				if (section == null ? column : !s.section().equals(section)) continue;
				if (quarrel && s.needs().isEmpty()) continue;
				double score = weekScore(s, c.week) * 4 + s.needs().size() * (quarrel ? 3 : 1) + c.rnd.nextDouble() * 3;
				if (used.contains(s.id())) score -= 100;
				if (score > bestScore) {
					bestScore = score;
					best = s;
				}
			}
			if (best == null) return;
			taken.add(best.id());
			Article a = fill(best, c);
			a.section = section == null ? (quarrel ? "feud" : "story") : section;
			is.stories.add(a);
		}
	}

	private static Article fill(Stories.Story s, Ctx c) {
		Article a = new Article();
		// headlines are set in capitals, names put in included
		a.head = text(s.head(), c).toUpperCase(Locale.ROOT);
		a.deck = text(s.deck(), c);
		for (String p : s.body()) a.body.add(text(p, c));
		a.by = REPORTERS[c.rnd.nextInt(REPORTERS.length)];
		return a;
	}

	// ------------------------------------------------------------------ the front page story

	private static Article lead(Ctx c, List<Entry> week, Store.Data d) {
		List<String> types = new ArrayList<>();
		if (!c.facts.getOrDefault("expedition", "").isEmpty()) types.add("expedition");
		if (!c.facts.getOrDefault("legend", "").isEmpty()) types.add("legend");
		if (!c.facts.getOrDefault("boss", "").isEmpty()) types.add("boss");
		if (num(c, "deaths") >= 3) types.add("deaths");
		if (!c.facts.getOrDefault("build", "").isEmpty()) types.add("build");
		if (num(c, "biomes") >= 3) types.add("biomes");
		if (num(c, "catches") >= 3) types.add("catch");
		if (num(c, "pictures") >= 3) types.add("pictures");
		if (num(c, "kmRaw") >= 5) types.add("travel");
		types.add("quiet");
		// the first kind that happened (the order is how big the news is)
		for (String t : types) {
			List<Stories.Story> l = new ArrayList<>();
			for (Stories.Story s : Stories.all()) if (s.section().equals("lead:" + t)) l.add(s);
			if (l.isEmpty()) continue;
			Stories.Story s = l.get(c.rnd.nextInt(l.size()));
			Article a = fill(s, c);
			a.section = "lead";
			return a;
		}
		Article a = new Article();
		a.section = "lead";
		a.head = "A WEEK IN THE " + c.world.toUpperCase(Locale.ROOT);
		return a;
	}

	private static double num(Ctx c, String k) {
		try {
			return Double.parseDouble(c.facts.getOrDefault(k, "0"));
		} catch (Exception e) {
			return 0;
		}
	}

	private static void facts(Ctx c, LocalDate monday, List<Entry> week) {
		double blocks = 0;
		int secs = 0;
		for (int i = 0; i < 7; i++) {
			LocalDate x = monday.plusDays(i);
			Store.Day info = Store.dayOrNull(x);
			if (info != null) blocks += info.walk + info.fly + info.ride + info.swim;
			secs += Store.played(x);
		}
		int deaths = 0, biomes = 0, pictures = 0, catches = 0;
		String legend = "", boss = "", build = "", newbiome = "", newmon = "";
		int buildBlocks = 0;
		for (Entry e : week) {
			switch (e.kind()) {
				case DEATH -> deaths++;
				case PICTURE -> pictures++;
				case BUILD -> {
					if (e.blocks > buildBlocks) {
						buildBlocks = e.blocks;
						build = e.title;
					}
				}
				default -> {
				}
			}
			if (e.title.startsWith("New biome: ")) {
				biomes++;
				newbiome = e.title.substring(11);
			}
			if (e.title.startsWith("Legendary Pokémon met: ") || e.title.startsWith("Mythical Pokémon met: ")) {
				legend = e.title.substring(e.title.indexOf(": ") + 2).replaceAll(" \\(Lv \\d+\\)", "").replace("shiny ", "");
			}
			if (e.title.startsWith("Beat ")) boss = e.title.substring(5);
			if (e.title.startsWith("New Pokémon: ")) {
				catches++;
				newmon = e.title.substring(13).replaceAll(" ×\\d+", "").replaceAll(" \\(Lv.*$", "");
			}
		}
		long from = monday.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
		long to = from + 7L * 86400_000L;
		String exp = "";
		int expDays = 0;
		double expKm = 0;
		if (Store.loaded()) for (Expeditions.Expedition x : Store.data().expeditions) {
			if (x.end != 0 && x.end >= from && x.end < to) {
				exp = x.name;
				expDays = x.days();
				expKm = x.length() / 1000;
			}
		}
		c.facts.put("expedition", exp);
		c.facts.put("days", String.valueOf(expDays));
		c.facts.put("km", exp.isEmpty() ? String.format(Locale.ROOT, "%.1f", blocks / 1000) : String.format(Locale.ROOT, "%.1f", expKm));
		c.facts.put("kmRaw", String.valueOf(blocks / 1000));
		c.facts.put("deaths", String.valueOf(deaths));
		c.facts.put("legend", legend);
		c.facts.put("boss", boss);
		c.facts.put("build", build);
		c.facts.put("biomes", String.valueOf(biomes));
		c.facts.put("newbiome", newbiome.isEmpty() ? "somewhere new" : newbiome);
		c.facts.put("catches", String.valueOf(catches));
		c.facts.put("newmon", newmon.isEmpty() ? "a new friend" : newmon);
		c.facts.put("pictures", String.valueOf(pictures));
		c.facts.put("hours", String.valueOf(Math.max(1, Math.round(secs / 3600f))));
		c.facts.put("mobs", String.valueOf(c.week.size()));
		int b = 0, w = 0;
		for (int i = 0; i < 7; i++) {
			Store.Day info = Store.dayOrNull(monday.plusDays(i));
			if (info != null) {
				b += info.battles;
				w += info.battlesWon;
			}
		}
		c.facts.put("battles", String.valueOf(b));
		c.facts.put("won", String.valueOf(w));
	}

	private static LinkedHashMap<String, String> numbers(Ctx c, LocalDate monday, List<Entry> week) {
		LinkedHashMap<String, String> m = new LinkedHashMap<>();
		m.put("Distance travelled", String.format(Locale.ROOT, "%.1f km", num(c, "kmRaw")));
		m.put("Hours in the world", c.facts.get("hours"));
		m.put("Deaths (all brave)", c.facts.get("deaths"));
		m.put("Kinds of creature met", c.facts.get("mobs"));
		if (dev.pox.poxjournal.Cobble.LOADED) {
			m.put("Pokémon battles, won", c.facts.get("battles") + ", " + c.facts.get("won"));
			m.put("New in the team", c.facts.get("catches"));
		}
		m.put("New lands found", c.facts.get("biomes"));
		m.put("Pictures taken", c.facts.get("pictures"));
		return m;
	}

	// ------------------------------------------------------------------ placeholders

	private static final Pattern PH = Pattern.compile("\\{([a-z]+)(?::([^}]*))?}");

	static String text(String s, Ctx c) {
		if (s == null || s.isEmpty()) return "";
		Matcher m = PH.matcher(s);
		StringBuilder out = new StringBuilder();
		while (m.find()) {
			String k = m.group(1), arg = m.group(2);
			String v = switch (k) {
				case "player" -> c.player;
				case "world" -> c.world;
				case "town" -> c.rnd.nextInt(6) == 0 ? TOWNS[c.rnd.nextInt(TOWNS.length)] : c.town;
				case "day" -> weekdayName(DayOfWeek.of(1 + c.rnd.nextInt(7)));
				case "reporter" -> REPORTERS[c.rnd.nextInt(REPORTERS.length)];
				case "n" -> number(arg, c.rnd);
				case "pick" -> {
					String[] o = arg == null ? new String[] {""} : arg.split("\\|");
					yield o[c.rnd.nextInt(o.length)];
				}
				case "place" -> !c.places.isEmpty() && c.rnd.nextInt(3) > 0 ? c.places.get(c.rnd.nextInt(c.places.size()))
					: !c.biomes.isEmpty() ? "the " + c.biomes.get(c.rnd.nextInt(c.biomes.size())).toLowerCase(Locale.ROOT) : "the old oak";
				case "biome" -> c.biomes.isEmpty() ? "the plains" : c.biomes.get(c.rnd.nextInt(c.biomes.size()));
				case "mob" -> creature(c, "mob:", "zombie");
				case "mon" -> creature(c, "mon:", "Pikachu");
				default -> c.facts.containsKey(k) ? c.facts.get(k) : m.group(0);
			};
			m.appendReplacement(out, Matcher.quoteReplacement(v));
		}
		m.appendTail(out);
		return out.toString();
	}

	private static String number(String arg, Random r) {
		try {
			String[] p = arg.split("-");
			int a = Integer.parseInt(p[0].trim()), b = Integer.parseInt(p[1].trim());
			return String.valueOf(a + r.nextInt(Math.max(1, b - a + 1)));
		} catch (Exception e) {
			return "7";
		}
	}

	private static String creature(Ctx c, String prefix, String fallback) {
		List<String> l = new ArrayList<>();
		for (String k : c.ever) if (k.startsWith(prefix)) l.add(k);
		if (l.isEmpty()) return fallback;
		java.util.Collections.sort(l);
		return name(l.get(c.rnd.nextInt(l.size())));
	}

	/** Shown name of a met key ("mob:creeper" -> "Creeper", "mon:kyogre" -> "Kyogre"). */
	public static String name(String key) {
		if (key.startsWith("mon:")) {
			Dex.Info i = Store.loaded() ? Store.data().dex.get(key.substring(4)) : null;
			return i != null && !i.name.isEmpty() ? i.name : Names.pretty(key.substring(4));
		}
		String id = key.startsWith("mob:") ? key.substring(4) : key;
		try {
			Identifier ident = id.contains(":") ? Identifier.of(id) : Identifier.ofVanilla(id);
			return Registries.ENTITY_TYPE.get(ident).getName().getString();
		} catch (Throwable t) {
			return Names.pretty(id);
		}
	}

	static String weekday(LocalDate d) {
		return weekdayName(d.getDayOfWeek());
	}

	static String weekdayName(DayOfWeek w) {
		return w.getDisplayName(TextStyle.FULL, Locale.ENGLISH);
	}

	/** "Monday, 7th December 2026" */
	public static String dateLine(Issue is) {
		try {
			LocalDate m = LocalDate.parse(is.monday);
			LocalDate d = is.early ? LocalDate.now() : m.plusDays(7);
			return weekday(d) + ", " + ordinal(d.getDayOfMonth()) + " " + d.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + d.getYear();
		} catch (Exception e) {
			return "";
		}
	}

	private static String ordinal(int n) {
		String s = (n % 100 >= 11 && n % 100 <= 13) ? "th" : switch (n % 10) {
			case 1 -> "st";
			case 2 -> "nd";
			case 3 -> "rd";
			default -> "th";
		};
		return n + s;
	}

	/** Test bench: every story fills without leftover placeholders; returns the problems. */
	public static List<String> check() {
		List<String> bad = new ArrayList<>();
		Ctx c = new Ctx();
		c.rnd = new Random(1);
		c.facts.put("expedition", "To the Ice Spikes");
		for (String k : List.of("days", "km", "deaths", "legend", "boss", "build", "biomes", "newbiome", "catches", "newmon", "pictures",
			"hours", "mobs", "battles", "won")) c.facts.putIfAbsent(k, "3");
		for (Stories.Story s : Stories.all()) {
			String all = text(s.head(), c) + " " + text(s.deck(), c);
			for (String p : s.body()) all += " " + text(p, c);
			if (all.contains("{") || all.contains("}")) bad.add(s.id() + ": " + all.substring(0, Math.min(60, all.length())));
			if (s.head().isBlank()) bad.add(s.id() + ": no headline");
			if (!s.section().equals("ad") && !s.isLead() && s.body().isEmpty() && !s.section().equals("notice")) bad.add(s.id() + ": no text");
		}
		return bad;
	}
}
