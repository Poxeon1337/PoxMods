package dev.pox.poxmon.look;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The look of PoxMon's windows (1.22.0, owner 2026-12-21: "custom borders etc., like PoxHud's HUD designer, in an extra
 * window"): panel fill (colour, gradient, the background picture, none) and opacity, frame (line, double, pixel, glow,
 * none) with colour and width, corners (cut, round, square) with radius, joining of touching parts and their gap, text
 * colours, title alignment and the shape of the places. One style for all PoxMon windows, plus saved designs.
 * Kept in config/poxmon/style.json.
 */
public final class WinStyle {
	public static final int FILL_COLOUR = 0, FILL_GRADIENT = 1, FILL_PICTURE = 2, FILL_NONE = 3;
	public static final int FRAME_LINE = 0, FRAME_DOUBLE = 1, FRAME_PIXEL = 2, FRAME_GLOW = 3, FRAME_NONE = 4;
	public static final int CORNER_CUT = 0, CORNER_ROUND = 1, CORNER_SQUARE = 2;
	public static final int PLACE_SQUARE = 0, PLACE_ROUND = 1, PLACE_CIRCLE = 2;

	public int fill = FILL_COLOUR;
	public int color1 = 0x0E0F12, color2 = 0x1B2A44;
	/** 0-100. */
	public int opacity = 72;
	public int frame = FRAME_LINE;
	public int frameColor = 0x30FFFFFF;
	public int frameWidth = 1;
	public int corners = CORNER_CUT;
	public int radius = 1;
	public boolean join = true;
	public int gap = 4;
	public int text = 0xFFE6E8EB, muted = 0xFF6B717B, dim = 0xFFA3A9B2, accent = 0xFF3B82F6;
	/** 0 left, 1 centre, 2 right. */
	public int titleAlign = 0;
	public int places = PLACE_SQUARE;

	public WinStyle copy() {
		return GSON.fromJson(GSON.toJson(this), WinStyle.class);
	}

	/** PoxMon's own look (the glass of 1.6.0 - 1.21.0). */
	public static WinStyle poxui() {
		return new WinStyle();
	}

	static final class Data {
		int version = 1;
		WinStyle current = new WinStyle();
		String name = "PoxUI (default)";
		Map<String, WinStyle> designs = new LinkedHashMap<>();
	}

	private static Data data;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxmon").resolve("style.json");
	}

	private static Data data() {
		if (data == null) {
			data = new Data();
			try {
				if (Files.exists(file())) {
					Data d = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), Data.class);
					if (d != null) data = d;
				}
			} catch (Exception e) {
				dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: style not read: {}", e.toString());
			}
			if (data.current == null) data.current = new WinStyle();
			if (data.designs == null) data.designs = new LinkedHashMap<>();
			if (data.name == null) data.name = "";
			if (data.designs.isEmpty()) { // two to start with
				WinStyle ocean = new WinStyle();
				ocean.fill = FILL_GRADIENT;
				ocean.color1 = 0x0B2B3A;
				ocean.color2 = 0x081622;
				ocean.opacity = 82;
				ocean.frameColor = 0xFF2DD4BF;
				ocean.corners = CORNER_ROUND;
				ocean.radius = 5;
				ocean.accent = 0xFF2DD4BF;
				ocean.places = PLACE_ROUND;
				data.designs.put("Ocean", ocean);
				WinStyle night = new WinStyle();
				night.fill = FILL_GRADIENT;
				night.color1 = 0x2A1238;
				night.color2 = 0x0E0F12;
				night.opacity = 86;
				night.frame = FRAME_GLOW;
				night.frameColor = 0xFFF472B6;
				night.corners = CORNER_ROUND;
				night.radius = 6;
				night.accent = 0xFFF472B6;
				data.designs.put("Raid night", night);
			}
			clamp(data.current);
		}
		return data;
	}

	static void clamp(WinStyle s) {
		s.opacity = Math.max(0, Math.min(100, s.opacity));
		s.frameWidth = Math.max(1, Math.min(3, s.frameWidth));
		s.radius = Math.max(0, Math.min(10, s.radius));
		s.gap = Math.max(0, Math.min(10, s.gap));
		s.fill = Math.max(0, Math.min(3, s.fill));
		s.frame = Math.max(0, Math.min(4, s.frame));
		s.corners = Math.max(0, Math.min(2, s.corners));
		s.titleAlign = Math.max(0, Math.min(2, s.titleAlign));
		s.places = Math.max(0, Math.min(2, s.places));
	}

	/** The style in use. */
	public static WinStyle get() {
		return data().current;
	}

	public static String name() {
		return data().name;
	}

	public static void changed() {
		clamp(data().current);
		data().name = "";
		save();
	}

	public static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(data()), StandardCharsets.UTF_8);
		} catch (Exception e) {
			dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: style not saved: {}", e.toString());
		}
	}

	public static Map<String, WinStyle> designs() {
		return data().designs;
	}

	public static void use(String name, WinStyle s) {
		data().current = s.copy();
		data().name = name;
		save();
	}

	public static void keep(String name) {
		data().designs.put(name, data().current.copy());
		data().name = name;
		save();
	}

	public static void forget(String name) {
		data().designs.remove(name);
		save();
	}
}
