package dev.pox.poxmon.pc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Marks on Pokemon (1.21.0, owner 2026-12-21): your own marks with any name and any colour, as many per Pokemon as you
 * like (e.g. "Raid", "Sell", "Ranked"). The list's order is also the order of Sort › Marks. Shown as one stripe per mark
 * along a place's bottom edge; searching a mark's name lights its Pokemon in that colour.
 * <p>
 * Kept in config/poxmon/marks.json. The first version (2026-12-03: one of six colours and a note per Pokemon) is turned
 * into marks once: a note becomes a mark of that name in the old colour, a colour without a note a mark named like the
 * colour. The old file stays as marks-v1.json.
 */
public final class Marks {
	private Marks() {}

	/** The six colours of the first version (and the default swatches). */
	public static final String[] OLD_NAMES = {"Red", "Orange", "Yellow", "Green", "Blue", "Purple"};
	public static final int[] OLD_COLORS = {0xFFEF4444, 0xFFF59E0B, 0xFFEAB308, 0xFF34D399, 0xFF3B82F6, 0xFFA855F7};
	/** Swatches offered for new marks. */
	public static final int[] SWATCHES = {0xFF2DD4BF, 0xFFFB923C, 0xFFF472B6, 0xFFA78BFA, 0xFF34D399, 0xFFFACC15, 0xFF60A5FA, 0xFFEF4444,
		0xFFE6E8EB, 0xFF94A3B8};

	public static final class Tag {
		public String id = "";
		public String name = "";
		public int color = 0xFF2DD4BF;
	}

	static final class Data {
		int version = 2;
		List<Tag> tags = new ArrayList<>();
		Map<String, List<String>> marks = new LinkedHashMap<>();
		List<Integer> recent = new ArrayList<>();
	}

	private static Data data;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxmon").resolve("marks.json");
	}

	private static Data data() {
		if (data == null) {
			data = new Data();
			try {
				if (Files.exists(file())) {
					JsonElement j = JsonParser.parseString(Files.readString(file(), StandardCharsets.UTF_8));
					if (j.isJsonObject() && j.getAsJsonObject().has("version")) {
						Data d = GSON.fromJson(j, Data.class);
						if (d != null) data = d;
					} else if (j.isJsonObject()) migrate(j.getAsJsonObject());
				}
			} catch (Exception e) {
				dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: marks not read: {}", e.toString());
			}
			if (data.tags == null) data.tags = new ArrayList<>();
			if (data.marks == null) data.marks = new LinkedHashMap<>();
			if (data.recent == null) data.recent = new ArrayList<>();
		}
		return data;
	}

	/** The first version: {uuid: {color: 0..5 or -1, note: "..."}}. */
	private static void migrate(JsonObject old) {
		for (Map.Entry<String, JsonElement> e : old.entrySet()) {
			if (!e.getValue().isJsonObject()) continue;
			JsonObject m = e.getValue().getAsJsonObject();
			int c = m.has("color") ? m.get("color").getAsInt() : -1;
			String note = m.has("note") && !m.get("note").isJsonNull() ? m.get("note").getAsString().trim() : "";
			int col = c >= 0 && c < OLD_COLORS.length ? OLD_COLORS[c] : 0xFF94A3B8;
			String name = !note.isEmpty() ? note : c >= 0 && c < OLD_NAMES.length ? OLD_NAMES[c] : "";
			if (name.isEmpty()) continue;
			Tag t = byName(name);
			if (t == null) t = add(name, col, false);
			data.marks.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(t.id);
		}
		try {
			Files.copy(file(), file().resolveSibling("marks-v1.json"), StandardCopyOption.REPLACE_EXISTING);
		} catch (Exception ignored) {
		}
		save();
	}

	public static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(data()), StandardCharsets.UTF_8);
		} catch (Exception e) {
			dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: marks not saved: {}", e.toString());
		}
	}

	// ------------------------------------------------------------------ the marks

	public static List<Tag> tags() {
		return data().tags;
	}

	public static Tag tag(String id) {
		for (Tag t : tags()) if (t.id.equals(id)) return t;
		return null;
	}

	public static Tag byName(String name) {
		for (Tag t : tags()) if (t.name.equalsIgnoreCase(name.trim())) return t;
		return null;
	}

	public static Tag add(String name, int color) {
		return add(name, color, true);
	}

	private static Tag add(String name, int color, boolean save) {
		Tag t = new Tag();
		int n = 1;
		while (tag("m" + n) != null) n++;
		t.id = "m" + n;
		t.name = name.trim().isEmpty() ? "Mark " + n : name.trim();
		t.color = color | 0xFF000000;
		data().tags.add(t);
		if (save) save();
		return t;
	}

	/** Removes a mark from the list and from every Pokemon. */
	public static void delete(String id) {
		tags().removeIf(t -> t.id.equals(id));
		for (List<String> l : data().marks.values()) l.remove(id);
		data().marks.values().removeIf(List::isEmpty);
		save();
	}

	/** Moves a mark one place up (-1) or down (+1) in the list. */
	public static void shift(String id, int d) {
		List<Tag> l = tags();
		for (int i = 0; i < l.size(); i++)
			if (l.get(i).id.equals(id)) {
				int j = i + d;
				if (j < 0 || j >= l.size()) return;
				l.add(j, l.remove(i));
				save();
				return;
			}
	}

	/** Position in the list (for Sort › Marks); unmarked Pokemon come after all. */
	public static int rank(UUID id) {
		List<Tag> on = of(id);
		if (on.isEmpty()) return Integer.MAX_VALUE;
		int best = Integer.MAX_VALUE;
		for (Tag t : on) best = Math.min(best, tags().indexOf(t));
		return best;
	}

	/** Colours used lately (the picker's "Recent"). */
	public static List<Integer> recent() {
		return data().recent;
	}

	public static void used(int color) {
		List<Integer> r = data().recent;
		r.remove(Integer.valueOf(color));
		r.add(0, color);
		while (r.size() > 8) r.remove(r.size() - 1);
	}

	// ------------------------------------------------------------------ on Pokemon

	/** The marks of this Pokemon, in the list's order. */
	public static List<Tag> of(UUID id) {
		List<Tag> out = new ArrayList<>();
		if (id == null) return out;
		List<String> ids = data().marks.get(id.toString());
		if (ids == null) return out;
		for (Tag t : tags()) if (ids.contains(t.id)) out.add(t);
		return out;
	}

	public static boolean has(UUID id, String tag) {
		List<String> ids = id == null ? null : data().marks.get(id.toString());
		return ids != null && ids.contains(tag);
	}

	public static void toggle(UUID id, String tag) {
		if (id == null || tag(tag) == null) return;
		List<String> ids = data().marks.computeIfAbsent(id.toString(), k -> new ArrayList<>());
		if (!ids.remove(tag)) ids.add(tag);
		if (ids.isEmpty()) data().marks.remove(id.toString());
		save();
	}

	/** How many Pokemon carry the mark. */
	public static int count(String tag) {
		int n = 0;
		for (List<String> l : data().marks.values()) if (l.contains(tag)) n++;
		return n;
	}

	/** Words for the search: the names of its marks. */
	public static String searchText(UUID id) {
		StringBuilder b = new StringBuilder();
		for (Tag t : of(id)) b.append("marked ").append(t.name).append(' ');
		return b.toString();
	}

	/**
	 * The colour a search shows this Pokemon in: the first of its marks whose name a word of the query is part of (the
	 * search "raid" colours Raid's Pokemon in Raid's colour); 0 when the search does not name a mark.
	 */
	public static int searchColor(UUID id, String query) {
		if (id == null || query == null || query.isBlank()) return 0;
		String[] words = query.toLowerCase(Locale.ROOT).trim().split("\\s+");
		for (Tag t : of(id)) {
			String n = t.name.toLowerCase(Locale.ROOT);
			for (String w : words) if (w.length() >= 2 && n.contains(w)) return t.color;
		}
		return 0;
	}

	/** For the bench: forget what is loaded (the next call reads the file again). */
	public static void reload() {
		data = null;
	}
}
