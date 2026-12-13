package dev.pox.poxmon.cobble;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Research tasks of the server's Pokedex (owner 2026-12-14) and Cobblemon's Pokedexes. The tasks come from the server's
 * own client mod (its Pokedex "Research" page): a map Pokedex number -> task data, each task turned into lines the same
 * way that page does it (title, value, "done/max"). Everything by reflection; without that mod there are no tasks and
 * PoxMon says so. Values are read again at most once a second.
 */
public final class Research {
	private Research() {}

	public record Task(String left, String right, boolean done, float fraction) {}

	/** One Pokemon of a Pokedex: species id ("bulbasaur"), state 0 unseen, 1 seen, 2 caught. */
	public record Mon(String id, String name, int dex, Object species, int state) {}

	public record DexInfo(String id, String name, List<Object> entries) {}

	private static final String DATA = "com.symstudios.deltaclient.pokedex.PokedexData";
	private static final String CLIENT = "com.symstudios.deltaclient.DeltaClient";
	/** Getter, title: the order and names of the server's own Research page. */
	private static final String[][] FIELDS = {{"getCatch", "Catch"}, {"getCatchTimes", "Catch At"}, {"getDefeat", "Defeat"},
		{"getEvolve", "Evolve"}, {"getEvolveSpecific", "Evolve"}, {"getForms", "Catch Form"}, {"getMovesUsed", "Use Move"},
		{"getFullMoon", "Full Moon"}, {"getCatchWeather", "Catch In Weather"}, {"getCatchBall", "Catch With Ball"},
		{"getCatchGender", "Catch Gender"}, {"getCatchStatus", "Catch With Status"}, {"getShear", "Shear"}, {"getMilk", "Milk"},
		{"getHatch", "Hatch"}, {"getFish", "Fish"}};

	/** Test bench: tasks per Pokedex number instead of the server's (null = the real ones). */
	public static Map<Integer, List<Task>> fake;

	private static Object data;
	private static boolean looked;
	private static final Map<Integer, List<Task>> CACHE = new HashMap<>();
	private static long cacheAt;
	private static long lastSync;

	private static Object dataObject() {
		if (!looked) {
			looked = true;
			data = R.staticField(DATA, "INSTANCE");
		}
		return data;
	}

	/** True when research tasks can be shown (the server's client mod is installed, or the bench fakes them). */
	public static boolean available() {
		return fake != null || dataObject() != null;
	}

	/** True when the server has sent the tasks (asks once if not). */
	public static boolean synced() {
		if (fake != null) return true;
		Object d = dataObject();
		if (d == null) return false;
		boolean s = R.b(R.call(d, "getResearchTasksSynced"));
		if (!s) requestSync(false);
		return s;
	}

	/** Asks the server for the newest tasks (when the Research screen opens; at most every 20 s). */
	public static void requestSync(boolean again) {
		if (fake != null) return;
		long now = System.currentTimeMillis();
		if (now - lastSync < 20_000) return;
		lastSync = now;
		Object d = dataObject();
		Object c = R.staticField(CLIENT, "INSTANCE");
		if (d == null || c == null) return;
		if (again) R.call(d, "setResearchTasksRequested", Boolean.FALSE);
		R.call(c, "requestResearchSync");
		CACHE.clear();
	}

	private static void expire() {
		long now = System.currentTimeMillis();
		if (now - cacheAt > 1000) {
			CACHE.clear();
			cacheAt = now;
		}
	}

	/** The tasks of a Pokedex number, empty when there are none (or not synced yet). */
	public static List<Task> tasks(int dex) {
		if (fake != null) return fake.getOrDefault(dex, List.of());
		expire();
		List<Task> c = CACHE.get(dex);
		if (c != null) return c;
		List<Task> out = new ArrayList<>();
		Object d = dataObject();
		Object map = d == null ? null : R.call(d, "getResearchTasks");
		Object td = map instanceof Map<?, ?> m ? m.get(dex) : null;
		if (td != null) {
			for (String[] f : FIELDS) {
				Object task = R.call(td, f[0]);
				if (task == null) continue;
				Object lines = R.call(task, "createWidgets", f[1]);
				if (!(lines instanceof Iterable<?> it)) continue;
				for (Object e : it) {
					boolean done = R.b(R.call(e, "isComplete"));
					String left = R.str(R.call(e, "getLeftText")), right = R.str(R.call(e, "getRightText"));
					out.add(new Task(left, right, done, fraction(right, done)));
				}
			}
		}
		CACHE.put(dex, out);
		return out;
	}

	static float fraction(String right, boolean done) {
		if (done) return 1f;
		int s = right.indexOf('/');
		if (s > 0) {
			try {
				float a = Float.parseFloat(right.substring(0, s).trim()), b = Float.parseFloat(right.substring(s + 1).trim());
				if (b > 0) return Math.max(0f, Math.min(1f, a / b));
			} catch (NumberFormatException ignored) {
			}
		}
		return 0f;
	}

	/** Research done in %, -1 when the Pokemon has no tasks. */
	public static int percent(int dex) {
		List<Task> t = tasks(dex);
		if (t.isEmpty()) return -1;
		float s = 0;
		for (Task k : t) s += k.fraction();
		return Math.round(100f * s / t.size());
	}

	public static int doneCount(int dex) {
		int n = 0;
		for (Task k : tasks(dex)) if (k.done()) n++;
		return n;
	}

	// ------------------------------------------------------------------ Cobblemon's Pokedexes

	/** Cobblemon's Pokedexes (National, Kanto, ... and the server's own), in their order, "unknown" left out. */
	public static List<DexInfo> dexes() {
		List<DexInfo> out = new ArrayList<>();
		Object dexes = R.staticField("com.cobblemon.mod.common.api.pokedex.Dexes", "INSTANCE");
		Object map = R.call(dexes, "getDexEntryMap");
		if (!(map instanceof Map<?, ?> m)) return out;
		List<Object[]> sorted = new ArrayList<>();
		for (Map.Entry<?, ?> e : m.entrySet()) {
			String id = String.valueOf(e.getKey());
			if (id.endsWith(":unknown")) continue;
			Object def = e.getValue();
			Object entries = R.call(def, "getEntries");
			List<Object> list = new ArrayList<>();
			if (entries instanceof Iterable<?> it) for (Object o : it) list.add(o);
			if (list.isEmpty()) continue;
			sorted.add(new Object[] {R.i(R.call(def, "getSortOrder"), 0), new DexInfo(id, dexName(id), list)});
		}
		sorted.sort(Comparator.comparingInt(a -> (Integer) a[0]));
		for (Object[] a : sorted) out.add((DexInfo) a[1]);
		// National first, like Cobblemon's tabs
		for (int i = 0; i < out.size(); i++)
			if (out.get(i).id().endsWith(":national")) out.add(0, out.remove(i));
		return out;
	}

	static String dexName(String id) {
		String p = id.substring(id.indexOf(':') + 1).replace('_', ' ');
		StringBuilder b = new StringBuilder();
		for (String w : p.split(" ")) {
			if (w.isEmpty()) continue;
			if (b.length() > 0) b.append(' ');
			b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1).toLowerCase(Locale.ROOT));
		}
		return b.toString();
	}

	/** The Pokemon of a Pokedex with seen / caught from the player's own Pokedex. */
	public static List<Mon> mons(DexInfo dex) {
		Object client = R.staticField("com.cobblemon.mod.common.client.CobblemonClient", "INSTANCE");
		Object known = R.call(client, "getClientPokedexData");
		List<Mon> out = new ArrayList<>();
		java.util.Set<String> seen = new java.util.HashSet<>();
		for (Object entry : dex.entries()) {
			Object sid = R.call(entry, "getSpeciesId");
			String path = sid == null ? "" : String.valueOf(sid);
			path = path.substring(path.indexOf(':') + 1);
			SpeciesList.Entry sp = SpeciesList.get(path);
			if (sp == null || !seen.add(sp.id())) continue;
			Object k = known == null ? null : R.call(known, "getHighestKnowledgeFor", entry);
			String ks = R.str(k);
			int state = ks.equals("CAUGHT") || ks.equals("OWNED") ? 2 : ks.equals("ENCOUNTERED") || ks.equals("SEEN") ? 1 : 0;
			out.add(new Mon(sp.id(), sp.name(), sp.dex(), sp.species(), state));
		}
		return out;
	}

	/** Seen, caught, research % (average over the Pokemon with tasks) of a list. */
	public static int[] totals(List<Mon> mons) {
		int seen = 0, caught = 0, n = 0;
		float sum = 0;
		for (Mon m : mons) {
			if (m.state() >= 1) seen++;
			if (m.state() == 2) caught++;
			int p = percent(m.dex());
			if (p >= 0) {
				sum += p;
				n++;
			}
		}
		return new int[] {seen, caught, n == 0 ? -1 : Math.round(sum / n)};
	}

	/** A pinned species by id (for the HUD). */
	public static Mon mon(String id) {
		SpeciesList.Entry e = SpeciesList.get(id);
		return e == null ? null : new Mon(e.id(), e.name(), e.dex(), e.species(), 2);
	}
}
