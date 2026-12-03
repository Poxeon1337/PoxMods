package dev.pox.poxjournal;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * New Pokémon of the same kind on the same day share one line ("New Pokémon: Carbink ×9 (Lv 18–20)") instead of one
 * line each. Shiny ones keep their own line.
 */
public final class Mons {
	private Mons() {}

	static final String PARTY = "In your party";
	private static final Pattern TITLE = Pattern.compile("^New Pokémon: (.+?)(?: ×(\\d+))? \\(Lv (\\d+)(?:–(\\d+))?\\)$");

	public static String title(String name, int count, int lo, int hi) {
		String lv = lo == hi ? "Lv " + lo : "Lv " + lo + "–" + hi;
		return "New Pokémon: " + name + (count > 1 ? " ×" + count : "") + " (" + lv + ")";
	}

	/** {name, count, lo, hi} of a joinable line, null for anything else (shiny, own notes, ...). */
	static Object[] parse(Entry e) {
		if (e.kind() != Kind.POKEMON || e.manual || !e.detail.startsWith(PARTY) || e.title.contains("shiny")) return null;
		Matcher m = TITLE.matcher(e.title);
		if (!m.matches()) return null;
		int count = m.group(2) == null ? 1 : Integer.parseInt(m.group(2));
		int lo = Integer.parseInt(m.group(3)), hi = m.group(4) == null ? lo : Integer.parseInt(m.group(4));
		return new Object[] {m.group(1), count, lo, hi};
	}

	/** Adds one more of a kind to today's line of it; false when there is none yet (then a new line is written). */
	public static boolean join(String name, int level, LocalDate day) {
		for (Entry e : Store.of(day)) {
			Object[] p = parse(e);
			if (p == null || !p[0].equals(name)) continue;
			e.title = title(name, (int) p[1] + 1, Math.min((int) p[2], level), Math.max((int) p[3], level));
			Store.changed();
			return true;
		}
		return false;
	}

	private static boolean plain(Entry e) {
		return e.note.isEmpty() && !e.pinned && e.stickers.isEmpty() && e.tags.isEmpty();
	}

	/** Joins the lines that were written one by one before (once, on load). Returns true when something changed. */
	public static boolean joinOld(Store.Data d) {
		Map<String, Entry> first = new LinkedHashMap<>();
		List<Entry> gone = new ArrayList<>();
		List<Entry> sorted = new ArrayList<>(d.entries);
		sorted.sort((a, b) -> Long.compare(a.time, b.time));
		for (Entry e : sorted) {
			Object[] p = parse(e);
			if (p == null) continue;
			String k = e.day() + "|" + p[0];
			Entry f = first.get(k);
			if (f == null) {
				first.put(k, e);
				continue;
			}
			if (!plain(e)) continue;
			Object[] q = parse(f);
			f.title = title((String) p[0], (int) q[1] + (int) p[1], Math.min((int) q[2], (int) p[2]), Math.max((int) q[3], (int) p[3]));
			gone.add(e);
		}
		if (gone.isEmpty()) return false;
		for (Iterator<Entry> it = d.entries.iterator(); it.hasNext();) if (gone.contains(it.next())) it.remove();
		return true;
	}
}
