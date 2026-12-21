package dev.pox.poxmon.pc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The parts of PoxMon's PC and where they sit (1.22.0, owner 2026-12-21: "UI editor like PoxHud's HUD designer: take out
 * what you do not want, move it, make it bigger or smaller"). Without an own layout the PC lays itself out for the window
 * (the 1.21.0 layout); an own layout is kept as fractions of the window, so it follows a new size or GUI scale.
 * Parts of the same group (the Pokemon's parts, the box parts) that touch are drawn as one shape. Kept in
 * config/poxmon/layout.json.
 */
public final class PcLayout {
	private PcLayout() {}

	public static final int NONE = 0, MON = 1, BOX = 2;

	public enum Part {
		VALUES("Values", "IVs, EVs, base stats  ·  R: turn", MON, 90, 40),
		MODEL("Model", "3D model, name, types", MON, 60, 50),
		INFO("Info rows", "size, nature, ability, item ...", MON, 90, 30),
		MOVES("Moves", "the four moves", MON, 90, 30),
		MARKS("Marks row", "marks of the selected one, Copy", MON, 80, 16),
		TOOLBAR("Box row", "box, search hits, Sort, Marks, Team", NONE, 150, 18),
		SEARCH("Search", "search field and filters", NONE, 90, 16),
		GRID("Grid", "the open box", NONE, 6 * 14 + 15, 5 * 14 + 12),
		PARTY("Party", "column or row: follows its shape", BOX, 60, 40),
		RELEASE("Release", "drop a Pokemon here to release it", NONE, 20, 16),
		BOXES("Box list", "every box, how full, search hits", BOX, 70, 60),
		TEAMS("Team list", "your teams, always shown", BOX, 70, 40),
		STATUS("Status line", "what is going on", NONE, 60, 10);

		public final String label, sub;
		public final int group, minW, minH;

		Part(String label, String sub, int group, int minW, int minH) {
			this.label = label;
			this.sub = sub;
			this.group = group;
			this.minW = minW;
			this.minH = minH;
		}

		public boolean canHide() {
			return this != GRID;
		}
	}

	/** One part of an own layout: place and size as fractions of the window. */
	public static final class P {
		public float x, y, w, h;
		public boolean hidden;
	}

	static final class Data {
		int version = 1;
		/** Own places; empty = the PC lays itself out. */
		Map<String, P> pc = new LinkedHashMap<>();
		/** Shown / hidden without an own place (e.g. the team list "always show" on the normal layout). */
		Map<String, Boolean> shown = new LinkedHashMap<>();
		boolean valuesHorizontal;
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
			if (data.pc == null) data.pc = new LinkedHashMap<>();
			if (data.shown == null) data.shown = new LinkedHashMap<>();
		}
		return data;
	}

	public static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(data()), StandardCharsets.UTF_8);
		} catch (Exception e) {
			dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: layout not saved: {}", e.toString());
		}
	}

	public static boolean custom() {
		return !data().pc.isEmpty();
	}

	/** Own places in GUI px for a window of sw x sh, or null without an own layout. Parts missing in it keep {@code def}. */
	static EnumMap<Part, int[]> rects(int sw, int sh, EnumMap<Part, int[]> def) {
		if (!custom()) return null;
		EnumMap<Part, int[]> out = new EnumMap<>(Part.class);
		for (Part p : Part.values()) {
			P q = data().pc.get(p.name());
			if (q == null) {
				int[] d = def.get(p);
				if (d != null) out.put(p, d.clone());
				continue;
			}
			int w = Math.max(p.minW, Math.round(q.w * sw)), h = Math.max(p.minH, Math.round(q.h * sh));
			w = Math.min(w, sw);
			h = Math.min(h, sh);
			int x = Math.max(0, Math.min(sw - w, Math.round(q.x * sw))), y = Math.max(0, Math.min(sh - h, Math.round(q.y * sh)));
			out.put(p, new int[] {x, y, w, h});
		}
		return out;
	}

	/** Whether a part is shown; {@code def} when nothing was chosen. */
	static boolean shown(Part p, boolean def) {
		P q = data().pc.get(p.name());
		if (q != null) return !q.hidden;
		Boolean b = data().shown.get(p.name());
		return b == null ? def : b;
	}

	static void setShown(Part p, boolean on) {
		P q = data().pc.get(p.name());
		if (q != null) q.hidden = !on;
		data().shown.put(p.name(), on);
	}

	public static boolean valuesHorizontal() {
		return data().valuesHorizontal;
	}

	static void setValuesHorizontal(boolean b) {
		data().valuesHorizontal = b;
	}

	/** Keeps an own layout (every part's place as a fraction of the window). */
	static void keep(EnumMap<Part, int[]> rects, java.util.Set<Part> hidden, int sw, int sh) {
		data().pc.clear();
		for (Map.Entry<Part, int[]> e : rects.entrySet()) {
			int[] r = e.getValue();
			P q = new P();
			q.x = r[0] / (float) sw;
			q.y = r[1] / (float) sh;
			q.w = r[2] / (float) sw;
			q.h = r[3] / (float) sh;
			q.hidden = hidden.contains(e.getKey());
			data().pc.put(e.getKey().name(), q);
		}
		data().shown.clear();
		save();
	}

	public static void benchReset() {
		reset();
	}

	/** Back to the PC's own layout. */
	static void reset() {
		data().pc.clear();
		data().shown.clear();
		data().valuesHorizontal = false;
		save();
	}
}
