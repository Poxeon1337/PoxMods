package dev.pox.poxhotbar;

import net.fabricmc.loader.api.FabricLoader;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** PoxHud settings, stored in config/poxhud.properties (taken over once from PoxHotbar). Every change is saved immediately. */
public final class Config {
	private Config() {}

	// general
	public static boolean enabled = true;
	public static boolean animations = true;
	public static boolean tooltips = true;
	public static boolean sounds = true;
	public static boolean hoverSounds = true;
	// style: index into PoxHud.STYLE_IDS (saved as id: poxui, minimal, royal, cyber ...); symbol: 0 Heart, 1 Globe, 2 Ring, 3 Custom; hpColour: 0 green, 1 red
	public static int style = defaultStyle();

	private static int defaultStyle() {
		return styleIndex("cyber");
	}

	public static int styleIndex(String id) {
		for (int k = 0; k < PoxHud.STYLE_IDS.length; k++) if (PoxHud.STYLE_IDS[k].equals(id)) return k;
		return 0;
	}
	public static int symbol = 0;
	// window designs: "off", "hotbar" (same as the hotbar) or a style id; emblem = style symbol on the window
	public static String screenStyle = "hotbar";
	public static boolean screenEmblem = true;
	/** Cobblemon party HUD: off / staggered / leader; style "hotbar" or a style id */
	public static String partyLayout = "staggered", partyStyle = "hotbar";
	public static int hpColour = 0;
	public static boolean wings = true;
	// layout
	public static boolean offhandAlways = true;
	public static boolean slotNumbers = false;
	public static boolean itemName = true;
	public static double scale = 1.0;
	public static double opacity = 0.85;
	// stats
	public static boolean statNumbers = true;
	public static boolean xpBar = true;
	public static boolean effects = true;
	public static boolean air = true;
	public static boolean mount = true;
	// durability
	public static boolean armorGauge = true;
	public static boolean heldDurability = true;
	public static boolean durabilityPanel = true;   // panel with the held tools (moved here from PoxInventory)
	public static boolean durabilityArmor = false;  // ... and the armour
	public static int durabilityCorner = 0;         // 0 top left, 1 top right, 2 bottom left, 3 bottom right
	// warning
	public static boolean lowHealth = true;
	public static double lowHealthThreshold = 0.30;
	public static boolean vitalsWarning = true;     // message + sound once when health / food get low
	// "Move HUD" editor (read again by EditorGuard at start: a change needs a restart)
	public static boolean editor = true;
	// to-do list
	public static boolean todoHud = true;           // checklist on the HUD
	public static boolean todoChests = true;        // count what PoxInventory remembers in chests
	public static boolean todoIngredients = true;   // ingredient lines below item goals on the HUD
	public static boolean todoOtherMods = true;     // lists of other Pox mods (e.g. PoxShapes projects)
	public static boolean todoHideDone = false;     // finished tasks are not shown on the HUD
	public static boolean todoNotify = true;        // message + sound when an item goal is reached
	public static int todoWidth = 160;              // HUD panel width
	public static int todoLines = 14;               // HUD lines at most
	// effects panel (poxhud:effects), ammo / totem marks at the slots, saturation + food preview, real-time clock
	public static boolean effectsPanel = true;
	public static boolean effectsHideVanilla = true; // vanilla effect icons top right are not drawn while the panel is on
	public static boolean effectsWarn = true;        // message once when an effect has 10 s left
	public static boolean ammoCount = true;
	public static boolean totemMark = true;
	public static boolean saturation = true;
	public static boolean foodPreview = true;
	public static boolean clock = true;
	public static boolean clock24 = true;
	// Cobblemon party tiles
	public static boolean partyXp = true, partyTypes = true, partyHeld = true;
	public static boolean bossBars = true;
	// Cobblemon battle screen: 0 Cobblemon's own, 1 Duel, 2 Versus; details on mouse-over; battle log place / size (-1 = default)
	public static int battleLayout = 1;
	public static boolean battleHover = true;
	public static int logX = -1, logY = -1, logW = -1, logH = -1;           // boss bars in the hotbar style
	// style by place: "same" or a style id per place
	public static boolean placeStyles = false;
	public static String styleNether = "same", styleEnd = "same", styleNight = "same";
	// own colours per designed style: id -> {hue -180..180, saturation 0..2, brightness 0.5..1.5, health symbol 0/1}
	public static final java.util.Map<String, double[]> colours = new java.util.HashMap<>();

	public static double[] colours(String id) {
		double[] c = id == null ? null : colours.get(id);
		return c != null ? c : new double[] {0, 1, 1, 0};
	}

	public static boolean recoloured(String id) {
		double[] c = colours(id);
		return c[0] != 0 || c[1] != 1 || c[2] != 1;
	}

	/** Index of the hotbar style in use right now (style by place, else the chosen one). */
	public static int activeStyle() {
		if (!placeStyles) return style;
		try {
			net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
			if (mc.world == null) return style;
			var key = mc.world.getRegistryKey();
			String id = "same";
			if (key == net.minecraft.world.World.NETHER) id = styleNether;
			else if (key == net.minecraft.world.World.END) id = styleEnd;
			else if (key == net.minecraft.world.World.OVERWORLD) {
				long t = mc.world.getTimeOfDay() % 24000L;
				if (t >= 13000 && t < 23000) id = styleNight;
			}
			if (id == null || id.equals("same")) return style;
			for (int k = 0; k < PoxHud.STYLE_IDS.length; k++) if (PoxHud.STYLE_IDS[k].equals(id)) return k;
		} catch (Throwable ignored) {
		}
		return style;
	}

	/** Id of the hotbar style in use right now. */
	public static String activeStyleId() {
		return PoxHud.STYLE_IDS[Math.max(0, Math.min(PoxHud.STYLE_IDS.length - 1, activeStyle()))];
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxhud.properties");
	}

	public static void resetDefaults() {
		style = defaultStyle(); symbol = 0; screenStyle = "hotbar"; screenEmblem = true; partyLayout = "staggered"; partyStyle = "hotbar"; hpColour = 0; wings = true;
		enabled = true; animations = true; tooltips = true; sounds = true; hoverSounds = true;
		offhandAlways = true; slotNumbers = false; itemName = true; scale = 1.0; opacity = 0.85;
		statNumbers = true; xpBar = true; effects = true; air = true; mount = true;
		armorGauge = true; heldDurability = true; durabilityPanel = true; durabilityArmor = false; durabilityCorner = 0;
		lowHealth = true; lowHealthThreshold = 0.30; vitalsWarning = true;
		editor = true;
		todoHud = true; todoChests = true; todoIngredients = true; todoOtherMods = true; todoHideDone = false; todoNotify = true;
		todoWidth = 160; todoLines = 14;
		effectsPanel = true; effectsHideVanilla = true; effectsWarn = true; ammoCount = true; totemMark = true;
		saturation = true; foodPreview = true; clock = true; clock24 = true;
		partyXp = true; partyTypes = true; partyHeld = true; bossBars = true;
		battleLayout = 1; battleHover = true; logX = logY = logW = logH = -1;
		placeStyles = false; styleNether = "same"; styleEnd = "same"; styleNight = "same";
		colours.clear();
		save();
		Recolor.changed();
	}

	public static void load() {
		Properties p = new Properties();
		Path f = file();
		if (Files.exists(f)) {
			try (InputStream in = Files.newInputStream(f)) {
				p.load(in);
			} catch (Exception ignored) {
			}
		}
		enabled = b(p, "enabled", enabled);
		animations = b(p, "animations", animations);
		tooltips = b(p, "tooltips", tooltips);
		sounds = b(p, "sounds", sounds);
		hoverSounds = b(p, "hoverSounds", hoverSounds);
		String sid = p.getProperty("styleId");
		style = sid == null ? defaultStyle() : styleIndex(sid.trim());
		symbol = i(p, "symbol", symbol, 0, 3);
		hpColour = i(p, "hpColour", hpColour, 0, 1);
		screenStyle = p.getProperty("screenStyle", screenStyle).trim();
		screenEmblem = b(p, "screenEmblem", screenEmblem);
		partyLayout = p.getProperty("partyLayout", partyLayout).trim();
		partyStyle = p.getProperty("partyStyle", partyStyle).trim();
		wings = b(p, "wings", wings);
		offhandAlways = b(p, "offhandAlways", offhandAlways);
		slotNumbers = b(p, "slotNumbers", slotNumbers);
		itemName = b(p, "itemName", itemName);
		scale = d(p, "scale", scale, 0.5, 1.5);
		opacity = d(p, "opacity", opacity, 0.0, 1.0);
		statNumbers = b(p, "statNumbers", statNumbers);
		xpBar = b(p, "xpBar", xpBar);
		effects = b(p, "effects", effects);
		air = b(p, "air", air);
		mount = b(p, "mount", mount);
		armorGauge = b(p, "armorGauge", armorGauge);
		heldDurability = b(p, "heldDurability", heldDurability);
		durabilityPanel = b(p, "durabilityPanel", durabilityPanel);
		durabilityArmor = b(p, "durabilityArmor", durabilityArmor);
		durabilityCorner = (int) d(p, "durabilityCorner", durabilityCorner, 0, 3);
		vitalsWarning = b(p, "vitalsWarning", vitalsWarning);
		lowHealth = b(p, "lowHealth", lowHealth);
		lowHealthThreshold = d(p, "lowHealthThreshold", lowHealthThreshold, 0.1, 0.5);
		editor = b(p, "editor", editor);
		todoHud = b(p, "todoHud", todoHud);
		todoChests = b(p, "todoChests", todoChests);
		todoIngredients = b(p, "todoIngredients", todoIngredients);
		todoOtherMods = b(p, "todoOtherMods", todoOtherMods);
		todoHideDone = b(p, "todoHideDone", todoHideDone);
		todoNotify = b(p, "todoNotify", todoNotify);
		todoWidth = i(p, "todoWidth", todoWidth, 100, 300);
		todoLines = i(p, "todoLines", todoLines, 3, 40);
		effectsPanel = b(p, "effectsPanel", effectsPanel);
		effectsHideVanilla = b(p, "effectsHideVanilla", effectsHideVanilla);
		effectsWarn = b(p, "effectsWarn", effectsWarn);
		ammoCount = b(p, "ammoCount", ammoCount);
		totemMark = b(p, "totemMark", totemMark);
		saturation = b(p, "saturation", saturation);
		foodPreview = b(p, "foodPreview", foodPreview);
		clock = b(p, "clock", clock);
		clock24 = b(p, "clock24", clock24);
		partyXp = b(p, "partyXp", partyXp);
		partyTypes = b(p, "partyTypes", partyTypes);
		partyHeld = b(p, "partyHeld", partyHeld);
		bossBars = b(p, "bossBars", bossBars);
		battleLayout = i(p, "battleLayout", battleLayout, 0, 2);
		battleHover = b(p, "battleHover", battleHover);
		logX = i(p, "logX", logX, -1, 10000);
		logY = i(p, "logY", logY, -1, 10000);
		logW = i(p, "logW", logW, -1, 10000);
		logH = i(p, "logH", logH, -1, 10000);
		placeStyles = b(p, "placeStyles", placeStyles);
		styleNether = p.getProperty("styleNether", styleNether).trim();
		styleEnd = p.getProperty("styleEnd", styleEnd).trim();
		styleNight = p.getProperty("styleNight", styleNight).trim();
		colours.clear();
		for (String k : p.stringPropertyNames()) {
			if (!k.startsWith("colours.")) continue;
			try {
				String[] v = p.getProperty(k).split(",");
				colours.put(k.substring(8), new double[] {
					Math.max(-180, Math.min(180, Double.parseDouble(v[0]))),
					Math.max(0, Math.min(2, Double.parseDouble(v[1]))),
					Math.max(0.5, Math.min(1.5, Double.parseDouble(v[2]))),
					v.length > 3 && Double.parseDouble(v[3]) != 0 ? 1 : 0});
			} catch (Exception ignored) {
			}
		}
	}

	public static void save() {
		Properties p = new Properties();
		p.setProperty("enabled", String.valueOf(enabled));
		p.setProperty("animations", String.valueOf(animations));
		p.setProperty("tooltips", String.valueOf(tooltips));
		p.setProperty("sounds", String.valueOf(sounds));
		p.setProperty("hoverSounds", String.valueOf(hoverSounds));
		p.setProperty("styleId", PoxHud.STYLE_IDS[Math.max(0, Math.min(PoxHud.STYLE_IDS.length - 1, style))]);
		p.setProperty("symbol", String.valueOf(symbol));
		p.setProperty("hpColour", String.valueOf(hpColour));
		p.setProperty("screenStyle", screenStyle);
		p.setProperty("screenEmblem", String.valueOf(screenEmblem));
		p.setProperty("partyLayout", partyLayout);
		p.setProperty("partyStyle", partyStyle);
		p.setProperty("wings", String.valueOf(wings));
		p.setProperty("offhandAlways", String.valueOf(offhandAlways));
		p.setProperty("slotNumbers", String.valueOf(slotNumbers));
		p.setProperty("itemName", String.valueOf(itemName));
		p.setProperty("scale", String.valueOf(scale));
		p.setProperty("opacity", String.valueOf(opacity));
		p.setProperty("statNumbers", String.valueOf(statNumbers));
		p.setProperty("xpBar", String.valueOf(xpBar));
		p.setProperty("effects", String.valueOf(effects));
		p.setProperty("air", String.valueOf(air));
		p.setProperty("mount", String.valueOf(mount));
		p.setProperty("armorGauge", String.valueOf(armorGauge));
		p.setProperty("heldDurability", String.valueOf(heldDurability));
		p.setProperty("durabilityPanel", String.valueOf(durabilityPanel));
		p.setProperty("durabilityArmor", String.valueOf(durabilityArmor));
		p.setProperty("durabilityCorner", String.valueOf(durabilityCorner));
		p.setProperty("vitalsWarning", String.valueOf(vitalsWarning));
		p.setProperty("lowHealth", String.valueOf(lowHealth));
		p.setProperty("lowHealthThreshold", String.valueOf(lowHealthThreshold));
		p.setProperty("editor", String.valueOf(editor));
		p.setProperty("todoHud", String.valueOf(todoHud));
		p.setProperty("todoChests", String.valueOf(todoChests));
		p.setProperty("todoIngredients", String.valueOf(todoIngredients));
		p.setProperty("todoOtherMods", String.valueOf(todoOtherMods));
		p.setProperty("todoHideDone", String.valueOf(todoHideDone));
		p.setProperty("todoNotify", String.valueOf(todoNotify));
		p.setProperty("todoWidth", String.valueOf(todoWidth));
		p.setProperty("todoLines", String.valueOf(todoLines));
		p.setProperty("effectsPanel", String.valueOf(effectsPanel));
		p.setProperty("effectsHideVanilla", String.valueOf(effectsHideVanilla));
		p.setProperty("effectsWarn", String.valueOf(effectsWarn));
		p.setProperty("ammoCount", String.valueOf(ammoCount));
		p.setProperty("totemMark", String.valueOf(totemMark));
		p.setProperty("saturation", String.valueOf(saturation));
		p.setProperty("foodPreview", String.valueOf(foodPreview));
		p.setProperty("clock", String.valueOf(clock));
		p.setProperty("clock24", String.valueOf(clock24));
		p.setProperty("partyXp", String.valueOf(partyXp));
		p.setProperty("partyTypes", String.valueOf(partyTypes));
		p.setProperty("partyHeld", String.valueOf(partyHeld));
		p.setProperty("bossBars", String.valueOf(bossBars));
		p.setProperty("battleLayout", String.valueOf(battleLayout));
		p.setProperty("battleHover", String.valueOf(battleHover));
		p.setProperty("logX", String.valueOf(logX));
		p.setProperty("logY", String.valueOf(logY));
		p.setProperty("logW", String.valueOf(logW));
		p.setProperty("logH", String.valueOf(logH));
		p.setProperty("placeStyles", String.valueOf(placeStyles));
		p.setProperty("styleNether", styleNether);
		p.setProperty("styleEnd", styleEnd);
		p.setProperty("styleNight", styleNight);
		for (var e : colours.entrySet()) {
			double[] c = e.getValue();
			if (c[0] == 0 && c[1] == 1 && c[2] == 1 && c[3] == 0) continue;
			p.setProperty("colours." + e.getKey(), c[0] + "," + c[1] + "," + c[2] + "," + c[3]);
		}
		try {
			Files.createDirectories(file().getParent());
			try (OutputStream out = Files.newOutputStream(file())) {
				p.store(out, "PoxHud settings");
			}
		} catch (Exception ignored) {
		}
		applyUi();
	}

	public static void applyUi() {
		dev.pox.poxhotbar.ui.UiSettings.tooltips = tooltips;
		dev.pox.poxhotbar.ui.UiSettings.sounds = sounds;
		dev.pox.poxhotbar.ui.UiSettings.hoverSounds = hoverSounds;
	}

	private static boolean b(Properties p, String k, boolean def) {
		String v = p.getProperty(k);
		return v == null ? def : Boolean.parseBoolean(v.trim());
	}

	private static int i(Properties p, String k, int def, int min, int max) {
		try {
			String v = p.getProperty(k);
			if (v == null) return def;
			return Math.max(min, Math.min(max, Integer.parseInt(v.trim())));
		} catch (NumberFormatException e) {
			return def;
		}
	}

	private static double d(Properties p, String k, double def, double min, double max) {
		try {
			String v = p.getProperty(k);
			if (v == null) return def;
			return Math.max(min, Math.min(max, Double.parseDouble(v.trim())));
		} catch (NumberFormatException e) {
			return def;
		}
	}
}
