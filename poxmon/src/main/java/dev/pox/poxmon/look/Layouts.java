package dev.pox.poxmon.look;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Own layouts of PoxMon's windows ("pc", "gts"; layout editor, 1.22.0 / 1.23.0). Without an own layout a window lays
 * itself out for its size; an own layout is kept as fractions of the window, so it follows a new size or GUI scale.
 * Kept in config/poxmon/layout.json (1.22.0 kept only the PC's, turned into the "pc" window once).
 */
public final class Layouts {
	private Layouts() {}

	/** One part: place and size as fractions of the window. */
	static final class P {
		float x, y, w, h;
		boolean hidden;
	}

	static final class Win {
		/** Own places; empty = the window lays itself out. */
		Map<String, P> parts = new LinkedHashMap<>();
		/** Shown / hidden without an own place (e.g. the team list "always show" on the PC's own layout). */
		Map<String, Boolean> shown = new LinkedHashMap<>();
		boolean turned;
	}

	static final class Data {
		int version = 2;
		Map<String, Win> windows = new LinkedHashMap<>();
		// 1.22.0: only the PC
		Map<String, P> pc;
		Map<String, Boolean> shown;
		Boolean valuesHorizontal;
	}

	private static Data data;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxmon").resolve("layout.json");
	}

	static Data data() {
		if (data == null) {
			data = new Data();
			try {
				if (Files.exists(file())) {
					Data d = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), Data.class);
					if (d != null) data = d;
				}
			} catch (Exception e) {
				dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: layout not read: {}", e.toString());
			}
			if (data.windows == null) data.windows = new LinkedHashMap<>();
			if (data.pc != null || data.shown != null || data.valuesHorizontal != null) { // 1.22.0's file
				Win w = new Win();
				if (data.pc != null) w.parts.putAll(data.pc);
				if (data.shown != null) w.shown.putAll(data.shown);
				w.turned = Boolean.TRUE.equals(data.valuesHorizontal);
				data.windows.putIfAbsent("pc", w);
				data.pc = null;
				data.shown = null;
				data.valuesHorizontal = null;
				data.version = 2;
			}
			for (Win w : data.windows.values()) {
				if (w.parts == null) w.parts = new LinkedHashMap<>();
				if (w.shown == null) w.shown = new LinkedHashMap<>();
			}
		}
		return data;
	}

	static Win win(String key) {
		return data().windows.computeIfAbsent(key, k -> new Win());
	}

	public static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(data()), StandardCharsets.UTF_8);
		} catch (Exception e) {
			dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: layout not saved: {}", e.toString());
		}
	}

	public static boolean custom(String key) {
		return !win(key).parts.isEmpty();
	}

	/** Own places in GUI px for a window of sw x sh, or null without an own layout. Parts missing in it keep {@code def}. */
	public static <E extends Enum<E> & LayoutEditor.Spec> EnumMap<E, int[]> rects(String key, Class<E> type, int sw, int sh, EnumMap<E, int[]> def) {
		if (!custom(key)) return null;
		EnumMap<E, int[]> out = new EnumMap<>(type);
		for (E p : type.getEnumConstants()) {
			P q = win(key).parts.get(p.name());
			if (q == null) {
				int[] d = def.get(p);
				if (d != null) out.put(p, d.clone());
				continue;
			}
			int w = Math.min(sw, Math.max(p.minW(), Math.round(q.w * sw))), h = Math.min(sh, Math.max(p.minH(), Math.round(q.h * sh)));
			int x = Math.max(0, Math.min(sw - w, Math.round(q.x * sw))), y = Math.max(0, Math.min(sh - h, Math.round(q.y * sh)));
			out.put(p, new int[] {x, y, w, h});
		}
		return out;
	}

	/** Whether a part is shown; {@code def} when nothing was chosen. */
	public static boolean shown(String key, String part, boolean def) {
		P q = win(key).parts.get(part);
		if (q != null) return !q.hidden;
		Boolean b = win(key).shown.get(part);
		return b == null ? def : b;
	}

	public static boolean turned(String key) {
		return win(key).turned;
	}

	/** Keeps an own layout (every part's place as a fraction of the window). */
	public static <E extends Enum<E>> void keep(String key, EnumMap<E, int[]> rects, Set<E> hidden, boolean turned, int sw, int sh) {
		Win w = win(key);
		w.parts.clear();
		for (Map.Entry<E, int[]> e : rects.entrySet()) {
			int[] r = e.getValue();
			P q = new P();
			q.x = r[0] / (float) sw;
			q.y = r[1] / (float) sh;
			q.w = r[2] / (float) sw;
			q.h = r[3] / (float) sh;
			q.hidden = hidden.contains(e.getKey());
			w.parts.put(e.getKey().name(), q);
		}
		w.shown.clear();
		w.turned = turned;
		save();
	}

	/** Back to the window's own layout. */
	public static void reset(String key) {
		data().windows.remove(key);
		save();
	}
}
