package dev.pox.poxmon.pc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Marks on Pokemon in the PC (owner 2026-12-03): a colour and a short note per Pokemon (by its UUID), e.g. "sell",
 * "breeding", "raid". Shown as a coloured edge on the place and on the stage; colour name and note are searchable.
 * Kept in config/poxmon/marks.json.
 */
public final class Marks {
	private Marks() {}

	public static final String[] NAMES = {"Red", "Orange", "Yellow", "Green", "Blue", "Purple"};
	public static final int[] COLORS = {0xFFEF4444, 0xFFF59E0B, 0xFFEAB308, 0xFF34D399, 0xFF3B82F6, 0xFFA855F7};

	public static final class Mark {
		public int color = -1;
		public String note = "";

		public boolean empty() {
			return color < 0 && (note == null || note.isBlank());
		}
	}

	private static Map<String, Mark> marks;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxmon").resolve("marks.json");
	}

	private static Map<String, Mark> all() {
		if (marks == null) {
			marks = new HashMap<>();
			try {
				if (Files.exists(file())) {
					Map<String, Mark> m = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), new TypeToken<Map<String, Mark>>() {}.getType());
					if (m != null) marks.putAll(m);
				}
			} catch (Exception e) {
				dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: marks not read: {}", e.toString());
			}
		}
		return marks;
	}

	/** The mark of this Pokemon, or null. */
	public static Mark get(UUID id) {
		return id == null ? null : all().get(id.toString());
	}

	public static void set(UUID id, int color, String note) {
		if (id == null) return;
		Mark m = new Mark();
		m.color = color;
		m.note = note == null ? "" : note.trim();
		if (m.empty()) all().remove(id.toString());
		else all().put(id.toString(), m);
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(all()), StandardCharsets.UTF_8);
		} catch (Exception e) {
			dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: marks not saved: {}", e.toString());
		}
	}

	/** Words for the search: colour name and note ("mark red sell"). */
	public static String searchText(UUID id) {
		Mark m = get(id);
		if (m == null) return "";
		return "marked " + (m.color >= 0 && m.color < NAMES.length ? NAMES[m.color] + " " : "") + (m.note == null ? "" : m.note);
	}

	public static int color(Mark m) {
		return m == null || m.color < 0 || m.color >= COLORS.length ? 0 : COLORS[m.color];
	}
}
