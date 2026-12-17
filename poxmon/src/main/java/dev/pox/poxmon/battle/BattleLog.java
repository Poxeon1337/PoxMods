package dev.pox.poxmon.battle;

import dev.pox.poxmon.PoxMon;
import dev.pox.poxmon.cobble.Cobble;
import dev.pox.poxmon.cobble.R;
import net.minecraft.text.OrderedText;
import net.minecraft.util.Language;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads Cobblemon's battle messages (the lines in the battle log) to learn what the client is not told directly:
 * weather, terrain / Trick Room, screens and hazards on each side, and what the opponent showed (moves, ability, item).
 * The messages arrive as finished text, so each line is matched against Cobblemon's own message patterns in the
 * language the game runs in ("%1$s used %2$s!" -> any language's version of it).
 */
public final class BattleLog {
	private BattleLog() {}

	/** What the opponent's Pokemon showed, by shown name. */
	public static final class Seen {
		public final Set<String> moves = new LinkedHashSet<>();
		public String ability = "", item = "", tera = "";
	}

	public static String weather = "";              // "rain", "sun", "sand", "hail", "snow"
	public static String terrain = "";              // "electric", "grassy", "misty", "psychic"
	public static boolean trickRoom;
	public static final Set<String> allySide = new LinkedHashSet<>(), foeSide = new LinkedHashSet<>();
	public static final Map<String, Seen> foe = new HashMap<>();
	public static final Set<String> myNames = new LinkedHashSet<>();

	private static Object battle;
	private static final List<Object[]> patterns = new ArrayList<>(); // {Pattern, kind, arg}
	private static String patternLang = "";

	/** Called every tick: subscribes to a new battle's message queue, forgets everything when the battle ends. */
	public static void tick() {
		Object b = Cobble.battle();
		if (b == battle) return;
		battle = b;
		weather = "";
		terrain = "";
		trickRoom = false;
		allySide.clear();
		foeSide.clear();
		foe.clear();
		myNames.clear();
		stageBook.clear();
		active[0] = active[1] = null;
		activeName[0] = activeName[1] = null;
		if (b == null) return;
		for (dev.pox.poxmon.cobble.Mon m : Cobble.party()) myNames.add(clean(m.name));
		Object queue = R.call(b, "getMessages");
		try {
			Class<?> fn = Class.forName("kotlin.jvm.functions.Function1");
			Object listener = Proxy.newProxyInstance(fn.getClassLoader(), new Class<?>[] {fn}, (proxy, m, args) -> {
				if (m.getName().equals("invoke") && args != null && args.length == 1) {
					if (args[0] instanceof OrderedText t) {
						try {
							line(text(t));
						} catch (Throwable e) {
							PoxMon.LOG.warn("PoxMon: battle line: {}", e.toString());
						}
					}
					return kotlinUnit();
				}
				if (m.getName().equals("hashCode")) return System.identityHashCode(proxy);
				if (m.getName().equals("equals")) return proxy == args[0];
				if (m.getName().equals("toString")) return "PoxMon battle log";
				return null;
			});
			R.call(queue, "subscribe", listener);
		} catch (Throwable t) {
			PoxMon.LOG.warn("PoxMon: cannot read battle messages: {}", t.toString());
		}
	}

	private static Object kotlinUnit() {
		return R.staticField("kotlin.Unit", "INSTANCE");
	}

	static String text(OrderedText t) {
		StringBuilder b = new StringBuilder();
		t.accept((i, style, cp) -> {
			b.appendCodePoint(cp);
			return true;
		});
		return b.toString().trim();
	}

	// ------------------------------------------------------------------ patterns

	private static void buildPatterns() {
		String lang = Language.getInstance().get("language.code", "");
		if (!patterns.isEmpty() && lang.equals(patternLang)) return;
		patternLang = lang;
		patterns.clear();
		String b = "cobblemon.battle.";
		add(b + "used_move", "move", "");
		add(b + "used_move_on", "move", "");
		add(b + "ability.generic", "ability", "");
		for (String k : new String[] {"heal.item", "damage.item", "enditem.generic", "enditem.eat", "item.airballoon", "item.eat"})
			add(b + k, "item", "");
		add(b + "item.frisk", "item", "");
		add(b + "terastallize", "tera", "");
		add(b + "clearallboost", "reset", "all");
		add(b + "clearboost", "reset", "");
		// stat stages: Cobblemon tells the client only at switch-in, the changes after that come as messages
		String[][] boosts = {{"boost.slight", "1"}, {"boost.sharp", "2"}, {"boost.severe", "3"}, {"boost.slight.zeffect", "1"},
			{"boost.sharp.zeffect", "2"}, {"boost.severe.zeffect", "3"}, {"unboost.slight", "-1"}, {"unboost.sharp", "-2"}, {"unboost.severe", "-3"}};
		for (String[] x : boosts) add(b + x[0], "boost", x[1]);
		add(b + "clearallnegativeboost", "stage", "noneg");
		add(b + "clearallnegativeboost.zeffect", "stage", "noneg");
		add(b + "invertboost", "stage", "invert");
		add(b + "setboost.bellydrum", "stage", "maxatk");
		add(b + "setboost.angerpoint", "stage", "maxatk");
		add(b + "copyboost.generic", "stage2", "copy");
		add(b + "swapboost.generic", "stage2", "swap");
		add(b + "swapboost.heartswap", "stage", "swapall");
		add(b + "swapboost.powerswap", "stage", "swappower");
		add(b + "swapboost.guardswap", "stage", "swapguard");
		String[][] weathers = {{"raindance", "rain"}, {"sunnyday", "sun"}, {"sandstorm", "sand"}, {"hail", "hail"}, {"snow", "snow"}};
		for (String[] w : weathers) {
			add(b + "weather." + w[0] + ".start", "weather", w[1]);
			add(b + "weather." + w[0] + ".upkeep", "weather", w[1]);
			add(b + "weather." + w[0] + ".end", "weather", "");
		}
		for (String t : new String[] {"electric", "grassy", "misty", "psychic"}) {
			add(b + "fieldstart." + t + "terrain", "terrain", t);
			add(b + "fieldend." + t + "terrain", "terrain", "");
		}
		add(b + "fieldstart.trickroom", "trickroom", "on");
		add(b + "fieldend.trickroom", "trickroom", "");
		for (String s : new String[] {"reflect", "lightscreen", "auroraveil", "stealthrock", "spikes", "toxicspikes", "stickyweb", "tailwind"}) {
			add(b + "sidestart.ally." + s, "ally+", s);
			add(b + "sideend.ally." + s, "ally-", s);
			add(b + "sidestart.opponent." + s, "foe+", s);
			add(b + "sideend.opponent." + s, "foe-", s);
		}
	}

	private static void add(String key, String kind, String arg) {
		String fmt = Language.getInstance().get(key, "");
		if (fmt.isEmpty() || fmt.equals(key)) return;
		// "%1$s used %2$s!" -> ^(?<a1>.+?) used (?<a2>.+?)!$
		StringBuilder re = new StringBuilder("^");
		Matcher m = Pattern.compile("%(\\d)\\$s|%s").matcher(fmt);
		int last = 0, auto = 1;
		List<Integer> order = new ArrayList<>();
		while (m.find()) {
			re.append(Pattern.quote(fmt.substring(last, m.start())));
			re.append("(.+?)");
			order.add(m.group(1) != null ? Integer.parseInt(m.group(1)) : auto++);
			last = m.end();
		}
		String tail = fmt.substring(last);
		// "." and "!" at the end are taken as the same (servers and languages mix them)
		if (tail.endsWith(".") || tail.endsWith("!")) re.append(Pattern.quote(tail.substring(0, tail.length() - 1))).append("[.!]?$");
		else re.append(Pattern.quote(tail)).append("$");
		patterns.add(new Object[] {Pattern.compile(re.toString()), kind, arg, order});
	}

	@SuppressWarnings("unchecked")
	static void line(String s) {
		buildPatterns();
		for (Object[] p : patterns) {
			Matcher m = ((Pattern) p[0]).matcher(s);
			if (!m.matches()) continue;
			List<Integer> order = (List<Integer>) p[3];
			Map<Integer, String> a = new HashMap<>();
			for (int i = 0; i < order.size(); i++) a.put(order.get(i), m.group(i + 1).trim());
			String kind = (String) p[1], arg = (String) p[2];
			switch (kind) {
				case "move" -> {
					if (isFoe(a.get(1))) seen(a.get(1)).moves.add(a.get(2));
				}
				case "ability" -> {
					if (isFoe(a.get(1))) seen(a.get(1)).ability = a.get(2);
				}
				case "item" -> {
					String who = a.get(1), item = a.get(2);
					if (who != null && item != null && isFoe(who)) seen(who).item = item;
				}
				case "tera" -> {
					if (isFoe(a.get(1)) && a.get(2) != null) seen(a.get(1)).tera = a.get(2);
				}
				case "reset" -> {
					if (arg.equals("all") || !isFoe(a.get(1))) resets++;
					if (arg.equals("all")) {
						for (Book bk : stageBook.values()) bk.set(new int[7]);
						for (int side = 0; side < 2; side++) if (activeName[side] != null) book(side == 1, activeName[side]).set(new int[7]);
					} else if (a.get(1) != null) book(a.get(1)).set(new int[7]);
				}
				case "boost" -> {
					int st = statIndex(a.get(2));
					if (a.get(1) != null && st >= 0) book(a.get(1)).add(st, Integer.parseInt(arg));
				}
				case "stage" -> {
					if (a.get(1) == null) break;
					Book bk = book(a.get(1));
					int[] v = bk.now();
					switch (arg) {
						case "noneg" -> {
							for (int i = 0; i < 7; i++) v[i] = Math.max(0, v[i]);
						}
						case "invert" -> {
							for (int i = 0; i < 7; i++) v[i] = -v[i];
						}
						case "maxatk" -> v[0] = 6;
						default -> {
							// the other active Pokemon: the opponent of the one named
							int side = bk.foe ? 0 : 1;
							if (activeName[side] == null) break;
							Book other = book(side == 1, activeName[side]);
							int[] o = other.now();
							int[] idx = arg.equals("swappower") ? new int[] {0, 2} : arg.equals("swapguard") ? new int[] {1, 3} : new int[] {0, 1, 2, 3, 4, 5, 6};
							for (int i : idx) {
								int t = v[i];
								v[i] = o[i];
								o[i] = t;
							}
							other.set(o);
						}
					}
					bk.set(v);
				}
				case "stage2" -> {
					if (a.get(1) == null || a.get(2) == null) break;
					Book x = book(a.get(1)), y = book(a.get(2));
					int[] vx = x.now(), vy = y.now();
					if (arg.equals("copy")) x.set(vy.clone());
					else {
						x.set(vy);
						y.set(vx);
					}
				}
				case "weather" -> weather = arg;
				case "terrain" -> terrain = arg;
				case "trickroom" -> trickRoom = !arg.isEmpty();
				case "ally+" -> allySide.add(arg);
				case "ally-" -> allySide.remove(arg);
				case "foe+" -> foeSide.add(arg);
				case "foe-" -> foeSide.remove(arg);
				default -> {
				}
			}
			return;
		}
		if (resetWords(s)) resets++;
	}

	/**
	 * Counts stat resets of your side (Cobblemon's "All stat changes were eliminated!" / "X's stat changes were
	 * removed!", and other messages about stats being reset, e.g. a raid's own text); the raid helper watches it.
	 */
	public static int resets;

	/** A message (battle log or chat) that says stats were reset / removed / eliminated. */
	public static boolean resetWords(String line) {
		String l = line.toLowerCase(Locale.ROOT);
		boolean stat = l.contains("stat") || l.contains("boost") || l.contains("werte");
		return stat && (l.contains("reset") || l.contains("eliminat") || l.contains("nullif") || l.contains("removed")
			|| l.contains("cleared") || l.contains("zurückgesetzt") || l.contains("aufgehoben"));
	}

	// ------------------------------------------------------------------ stat stages

	/**
	 * Stat stages of one Pokemon on the field: what the client was told at switch-in plus the changes the battle
	 * messages reported since (Cobblemon's client never updates the stages itself during a battle).
	 */
	static final class Book {
		final boolean foe;
		int[] base = new int[7];
		final int[] delta = new int[7];
		int[] fixed; // set after a reset / swap: the whole value is known

		Book(boolean foe) {
			this.foe = foe;
		}

		int[] now() {
			int[] v = new int[7];
			for (int i = 0; i < 7; i++) v[i] = clamp((fixed != null ? fixed[i] : base[i]) + delta[i]);
			return v;
		}

		void add(int stat, int d) {
			// keep the sum inside -6 .. +6 (a capped boost does nothing)
			int b = fixed != null ? fixed[stat] : base[stat];
			delta[stat] = clamp(b + delta[stat] + d) - b;
		}

		void set(int[] v) {
			fixed = v.clone();
			java.util.Arrays.fill(delta, 0);
		}

		static int clamp(int v) {
			return Math.max(-6, Math.min(6, v));
		}
	}

	private static final Map<String, Book> stageBook = new HashMap<>();
	private static final Object[] active = new Object[2];
	private static final String[] activeName = new String[2];

	private static Book book(String shownName) {
		return book(isFoe(shownName), shownName);
	}

	private static Book book(boolean foe, String name) {
		return stageBook.computeIfAbsent((foe ? "f:" : "m:") + clean(name), k -> new Book(foe));
	}

	/**
	 * The stat stages of an active Pokemon (Atk, Def, SpA, SpD, Spe, Acc, Eva). {@code fromClient} is what Cobblemon's
	 * client has (only right at switch-in); when another Pokemon comes in on that side, the one that left forgets its
	 * changes (switching out clears them).
	 */
	public static void stages(boolean foe, Object battlePokemon, String shownName, int[] fromClient) {
		int side = foe ? 1 : 0;
		if (battlePokemon != active[side]) {
			if (active[side] != null && activeName[side] != null && !clean(activeName[side]).equals(clean(shownName)))
				stageBook.remove((foe ? "f:" : "m:") + clean(activeName[side]));
			else if (active[side] != null) stageBook.remove((foe ? "f:" : "m:") + clean(shownName)); // came in again
			active[side] = battlePokemon;
			activeName[side] = shownName;
			// changes reported between the switch and now (Intimidate ...) stay, on top of the client's start values
			Book bk = book(foe, shownName);
			bk.base = fromClient.clone();
		}
		int[] v = book(foe, shownName).now();
		System.arraycopy(v, 0, fromClient, 0, 7);
	}

	private static String[] statNames;

	/** Index 0 Atk .. 6 Eva of a stat's shown name in the game's language. */
	static int statIndex(String shown) {
		if (shown == null) return -1;
		if (statNames == null || !patternLang.equals(Language.getInstance().get("language.code", ""))) {
			String[] keys = {"attack", "defence", "special_attack", "special_defence", "speed", "accuracy", "evasion"};
			statNames = new String[7];
			for (int i = 0; i < 7; i++) statNames[i] = Language.getInstance().get("cobblemon.stat." + keys[i] + ".name", keys[i]).toLowerCase(Locale.ROOT);
		}
		String n = shown.toLowerCase(Locale.ROOT).trim();
		for (int i = 0; i < 7; i++) if (statNames[i].equals(n)) return i;
		// English fallbacks (servers that send their own text)
		String[][] alt = {{"attack", "atk"}, {"defense", "def"}, {"special attack", "sp. atk", "spa"}, {"special defense", "sp. def", "spd"},
			{"speed", "spe"}, {"accuracy", "acc"}, {"evasiveness", "evasion", "eva"}};
		for (int i = 0; i < 7; i++) for (String x : alt[i]) if (x.equals(n)) return i;
		return -1;
	}

	/** A name in a message belongs to the opponent unless it is one of your own Pokemon. */
	private static boolean isFoe(String name) {
		if (name == null) return false;
		String low = name.toLowerCase(Locale.ROOT).trim();
		if (low.startsWith("the opposing ") || low.startsWith("opposing ") || low.startsWith("the wild ") || low.startsWith("wild ")) return true;
		String n = clean(name);
		Fight f = BattleHelp.fight();
		if (f != null && f.me != null && clean(f.me.name).equals(n)) return false;
		for (String my : myNames) if (my.equals(n)) return false;
		return true;
	}

	static String clean(String name) {
		String n = name.toLowerCase(Locale.ROOT);
		// "The opposing Larvitar" / "the wild Larvitar": the last words are the name
		for (String pre : new String[] {"the opposing ", "opposing ", "the wild ", "wild "}) if (n.startsWith(pre)) n = n.substring(pre.length());
		return n.trim();
	}

	static Seen seen(String name) {
		return foe.computeIfAbsent(clean(name), k -> new Seen());
	}

	/** What the opponent with this shown name revealed (empty if nothing). */
	public static Seen of(String name) {
		Seen s = foe.get(clean(name == null ? "" : name));
		return s == null ? new Seen() : s;
	}

	/** "Rain - Electric Terrain - Trick Room": what is active on the field, for the panels. */
	public static String fieldText() {
		List<String> l = new ArrayList<>();
		if (!weather.isEmpty()) l.add(switch (weather) {
			case "rain" -> "Rain";
			case "sun" -> "Sun";
			case "sand" -> "Sandstorm";
			case "hail" -> "Hail";
			default -> "Snow";
		});
		if (!terrain.isEmpty()) l.add(Character.toUpperCase(terrain.charAt(0)) + terrain.substring(1) + " Terrain");
		if (trickRoom) l.add("Trick Room");
		return String.join(" - ", l);
	}

	public static String sideText(Set<String> side) {
		List<String> l = new ArrayList<>();
		for (String s : side) l.add(switch (s) {
			case "reflect" -> "Reflect";
			case "lightscreen" -> "Light Screen";
			case "auroraveil" -> "Aurora Veil";
			case "stealthrock" -> "Stealth Rock";
			case "spikes" -> "Spikes";
			case "toxicspikes" -> "Toxic Spikes";
			case "stickyweb" -> "Sticky Web";
			default -> "Tailwind";
		});
		return String.join(", ", l);
	}

	// ------------------------------------------------------------------ move data by shown name

	private static Map<String, Object> movesByName;

	/** Cobblemon's move template for a shown move name in any language ("Dragon Claw", "Drachenklaue"). */
	public static Object moveByName(String shown) {
		if (shown == null || shown.isEmpty()) return null;
		String id = shown.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
		try {
			Class<?> c = Class.forName("com.cobblemon.mod.common.api.moves.Moves");
			Object t = c.getMethod("getByName", String.class).invoke(null, id);
			if (t != null) return t;
			if (movesByName == null) {
				movesByName = new HashMap<>();
				var byNum = c.getMethod("getByNumericalId", int.class);
				int misses = 0;
				for (int i = 1; i < 3000 && misses < 200; i++) {
					Object mt = byNum.invoke(null, i);
					if (mt == null) {
						misses++;
						continue;
					}
					misses = 0;
					movesByName.put(R.str(R.call(mt, "getDisplayName")).toLowerCase(Locale.ROOT), mt);
				}
			}
			return movesByName.get(shown.toLowerCase(Locale.ROOT));
		} catch (Throwable e) {
			return null;
		}
	}
}
