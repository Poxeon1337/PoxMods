package dev.pox.poxhotbar.design;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.pox.poxhotbar.Config;
import dev.pox.poxhotbar.PoxHud;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * An own HUD design (HUD Designer, owner 2026-12-16): a standard style as base plus the parts the player changed.
 * Every part is null = "Design" (the base style draws it) or set = "Custom". Saved as
 * {@code config/poxhud/designs/<slug>/design.json}; the own heart drawing next to it as {@code heart.png}
 * (16 x 16 per state, states side by side), own slot / heart pictures as files in that folder.
 */
public final class Design {
	public static final int VERSION = 1;

	public int version = VERSION;
	public String name = "My design";
	/** Style id of the base (PoxHud.STYLE_IDS). */
	public String base = "poxui";

	public Plate plate;
	public Slots slots;
	public Sel sel;
	public Heart heart;
	public Bar xp, armour, food;
	/** 2.17.0 (owner 2027-01-02): own bars the styles do not have (null = off) */
	public Bar health, air, mount, saturation;
	/** 2.17.0: font and look of the HUD texts (null = as drawn) */
	public Texts texts;
	/** 2.17.0: shadow, glow, transparency and animation by part id (plate, slots, sel, heart, the bars, texts) */
	public Map<String, Fx> effects = new LinkedHashMap<>();
	/** Container windows (inventory, chests ...) */
	public Windows windows;
	/** Cobblemon party tiles */
	public Party party;
	/** Panel backgrounds by PoxPanel id ("*" = all panels). */
	public Map<String, Bg> panels = new LinkedHashMap<>();
	/** title place of HUD panels by id ("*" = all): left, centre, right (2.13.0) */
	public Map<String, String> titles = new LinkedHashMap<>();

	/** Folder name (not saved). */
	public transient String slug;
	/** Raised when heart.png changes (picture cache). */
	public transient int heartVersion;

	// ------------------------------------------------------------------ parts

	/** Background of the hotbar plate. */
	public static final class Plate {
		public Bg bg = new Bg();
	}

	public static final class Slots {
		/** circle, square, rounded, hex, diamond, image */
		public String shape = "rounded";
		/** socket size in % of the slot (70..130) */
		public int size = 100;
		/** corner of "rounded" in GUI px */
		public float corner = 4;
		public int fill = 0xE014122A, border = 0xFF8C7BE0;
		public float borderWidth = 1f;
		/** where the border grows: inside, centre, outside */
		public String borderAlign = "inside";
		public boolean glow = true;
		/** picture file in the design folder for shape "image" */
		public String image = "";
		// 2.17.0 (owner 2027-01-02): arrangement, numbers and item counts
		/** style (as the design), row, arc, column, rows (two rows), grid (3 x 3) */
		public String layout = "style";
		/** space between the slots, space in the middle (row, arc), bend of the arc (GUI px, + = ends up) */
		public float gap = 2, middle = 48, bend = 10;
		/** move of all slots (GUI px) */
		public float x, y;
		/** offhand slot: left or right of the slots */
		public String offhand = "left";
		/** slot numbers: corner (tl, tr, bl, br), size in %, colour (0 = as drawn), only on the selected slot */
		public String numCorner = "tl";
		public int numSize = 100, numColor = 0;
		public boolean numSelOnly;
		/** own item count: corner, size in %, colour */
		public boolean ownCount;
		public String countCorner = "br";
		public int countSize = 100, countColor = 0xFFFFFFFF;
	}

	public static final class Sel {
		/** ring, glow, fill */
		public String style = "ring";
		public int color = 0xFF3B82F6;
		/** 2.17.0: the selected slot bigger (%) and lifted (GUI px) */
		public int grow = 100;
		public float lift = 0;
	}

	public static final class Heart {
		/** design, heart, shield, gem, drawing, image */
		public String shape = "drawing";
		/** 0: 20, 1: 10.0, 2: 100%, 3: off */
		public int number = 0;
		public int textColor = 0xFFFFFFFF;
		public int fill = 0xFFE0284F;
		public int size = 100;
		public boolean ring = true;
		public boolean beat = true;
		public boolean goldAbsorb = true;
		/** GUI px up (+) / down (-) */
		public float up = 0;
		/** stretch of the heart: width / height in % */
		public int width = 100, height = 100;
		/** number: size in %, offsets in GUI px, shadow, outline */
		public int numberSize = 100;
		public float numberX = 0, numberY = 0;
		public boolean numberShadow = true, numberOutline = false;
		public int numberOutlineColor = 0xFF000000;
		/** picture file in the design folder for shape "image" */
		public String image = "";
		/** states of the own drawing painted by hand (else coloured from the full heart) */
		public boolean[] painted = new boolean[6];
		// 2.17.0 (owner 2027-01-02)
		/** GUI px left (-) / right (+), turn in degrees */
		public float side, angle;
		/** how it fills: up (from the bottom), down, right (from the left), left, grow (from the middle), fade */
		public String fillDir = "up";
		/** a ring around the heart for the armour points / the absorption */
		public boolean armourRing, absorbRing;
		public int armourColor = 0xFF9EC5EE, absorbColor = 0xFFF2C230;
		/** white flash and a small shake when hurt, light when healed */
		public boolean hurtFlash, healGlow;
	}

	public static final class Bar {
		public int color = 0xFFA88BFF;
		/** end colour of a gradient along the bar (0 = one colour) */
		public int color2 = 0;
		public int track = 0x66000000;
		/** 1 px outline (0 = none) */
		public int outline = 0;
		/** thickness in GUI px (0 = as the style) */
		public float height = 0;
		/** corner radius in GUI px (big = pill) */
		public float radius = 1.5f;
		/** length in % of the style's bar, centred */
		public int length = 100;
		/** pieces (0 = one smooth bar) */
		public int segments = 0;
		public boolean glow = false, shine = true;
		/** own pictures (PNG / GIF in the design folder): fill and track; "" = drawn */
		public String image = "", trackImage = "";
		/** how the fill picture follows the level: reveal (cut at the level), squeeze (whole picture), tile */
		public String imageFit = "reveal";
		/** tint the pictures with the colours */
		public boolean tintImage = false;
		// 2.13.0 (owner 2026-12-17: build bars like the designs' own, in the game)
		/** bar, wave (thickness swings like a glowing wave), spark (thin line with light knots), dots */
		public String shape = "bar";
		/** ends: round (by Rounding), flat, point */
		public String caps = "round";
		/** middle colour of a 3-colour gradient (0 = none) */
		public int colorMid = 0;
		/** colour by level: full = Colour, half = middle, low = low colour */
		public boolean byLevel = false;
		public int colorHalf = 0xFFF0C846, colorLow = 0xFFEB5046;
		/** glow size in GUI px and colour (0 = fill colour) */
		public float glowSize = 1.5f;
		public int glowColor = 0;
		/** shine strength in % */
		public int shineStrength = 25;
		/** none, pulse, flow (a light band runs along), shimmer (wave / knots move) */
		public String anim = "none";
		public int animSpeed = 5;
		/** the fill slides to a new level instead of jumping */
		public boolean smooth = false;
		/** text: none, value, percent */
		public String text = "none";
		/** centre, left, right, above, below */
		public String textPos = "centre";
		public int textColor = 0xFFFFFFFF, textSize = 60;
		public boolean textShadow = true;
		// 2.17.0 (owner 2027-01-02: curves, free place, fill direction, icons)
		/** move in GUI px and turn in degrees around the bar's middle */
		public float x, y, angle;
		/** line, bend (an arc through both ends), ring (part of a circle), curve (own curve with two handles) */
		public String path = "line";
		/** bend: how far the middle lifts, in % of half the length (- = sags) */
		public float bend = 40;
		/** ring: radius in GUI px and how much of the circle, in degrees */
		public float ringRadius = 14, ringArc = 180;
		/** own curve: handle 1 from the start, handle 2 from the end {x1, y1, x2, y2} in GUI px */
		public float[] curve = {24, -10, -24, -10};
		/** style (as the design), start, end, centre (from the middle out), ends (from both ends in) */
		public String fill = "style";
		/** form "icons": shape (heart, shield, gem, star, drop, bolt, orb, moon, circle, square, diamond, hex, image) */
		public String icon = "heart";
		public int icons = 10;
		/** icon size in GUI px (0 = from the thickness), half icons */
		public float iconSize = 0;
		public boolean halfIcons = true;
		/** own pictures for full and empty icons ("" = drawn) */
		public String iconImage = "", iconEmpty = "";
		/** air bar: also shown when full */
		public boolean always;

		/** Same shape with other colours (party HP / XP bars). */
		public Bar with(int color, int track) {
			Bar b = new Bar();
			b.color = color; b.color2 = color2; b.track = track; b.outline = outline; b.height = height; b.radius = radius;
			b.length = length; b.segments = segments; b.glow = glow; b.shine = shine; b.image = image; b.trackImage = trackImage;
			b.imageFit = imageFit; b.tintImage = tintImage;
			b.shape = shape; b.caps = caps; b.colorMid = colorMid; b.byLevel = byLevel; b.colorHalf = colorHalf; b.colorLow = colorLow;
			b.glowSize = glowSize; b.glowColor = glowColor; b.shineStrength = shineStrength; b.anim = anim; b.animSpeed = animSpeed;
			b.smooth = smooth; b.text = text; b.textPos = textPos; b.textColor = textColor; b.textSize = textSize; b.textShadow = textShadow;
			b.x = x; b.y = y; b.angle = angle; b.path = path; b.bend = bend; b.ringRadius = ringRadius; b.ringArc = ringArc;
			b.curve = curve; b.fill = fill; b.icon = icon; b.icons = icons; b.iconSize = iconSize; b.halfIcons = halfIcons;
			b.iconImage = iconImage; b.iconEmpty = iconEmpty; b.always = always;
			return b;
		}
	}

	/** 2.17.0: font and look of the HUD texts (numbers row, level, item name, infos; font also for the rest). */
	public static final class Texts {
		/** default (Minecraft) or uniform (smooth Unicode font) */
		public String font = "default";
		public boolean bold, italic;
		/** style (as drawn), on, off */
		public String shadow = "style";
		public boolean outline;
		public int outlineColor = 0xFF000000;
		/** size in % and one colour for all (0 = their own colours) */
		public int size = 100, color = 0;
		/** numbers row under the hotbar: up (+) / down (-) in GUI px */
		public float rowY;
		/** held item name: size, up / down, background */
		public int nameSize = 100;
		public float nameY;
		public boolean nameBg = true;
	}

	/** 2.17.0: effects of a part: transparency, shadow, glow, animation. */
	public static final class Fx {
		public int opacity = 100;
		public boolean shadow;
		public int shadowColor = 0xA0000000;
		public float shadowX = 1, shadowY = 1;
		public boolean glow;
		public int glowColor = 0xFFFFFFFF;
		public float glowSize = 1.5f;
		/** none, pulse, breathe, float, wobble, spin */
		public String anim = "none";
		public int animSpeed = 5;

		public boolean active() {
			return opacity < 100 || shadow || glow || (anim != null && !"none".equals(anim));
		}
	}

	/** Effects of a part (null = none). */
	public Fx fx(String part) {
		if (effects == null || effects.isEmpty()) return null;
		Fx f = effects.get(part);
		return f != null && f.active() ? f : null;
	}

	/** Container windows in the design: colours of the plate, rim, labels and the slot sockets. */
	public static final class Windows {
		public int plateTop = 0xF0241E3A, plateBottom = 0xF0120E22;
		public int rimLight = 0xFFA88BFF, rimDark = 0xFF5A4A9A;
		public int label = 0xFFE6E8EB;
		/** keep the style's pattern on the plate */
		public boolean pattern = true;
		/** sockets from the design's slot shape (when Slots is custom) */
		public boolean ownSlots = true;
		/** own sockets just for windows (null = like the hotbar slots / the style) */
		public Slots slots;
		/** plate, dark parts and rim: how solid (0..100 %) */
		public int opacity = 100, darkOpacity = 100, rimOpacity = 100;
		/** colour of the slot wells and lists (0 = from the plate) */
		public int well = 0;
		/** picture / colour behind the window (drawn live, GIFs move); null = none */
		public Bg background;
	}

	/** Cobblemon party tiles: tile colours, picture, text and bars. */
	public static final class Party {
		public int name = 0xFFFFFFFF, level = 0xFFFFFFFF;
		public int hpHigh = 0xFF5AD76E, hpMid = 0xFFF0C846, hpLow = 0xFFEB5046, xp = 0xFF6EC8FF, track = 0x96000000;
		/** own tile colours (false = the window / style colours) */
		public boolean ownColours = false;
		public int plateTop = 0xF0241E3A, plateBottom = 0xF0120E22, rimLight = 0xFFA88BFF, rimDark = 0xFF5A4A9A;
		/** how solid the tile is (0..100 %) */
		public int opacity = 100;
		/** picture / colour behind each tile; null = none */
		public Bg background;
		/** shape of the HP / XP bars (colours above); null = flat */
		public Bar bars;
		/** text size in % */
		public int nameSize = 100;
		public boolean dimOthers = true;
		// 2.13.0 (owner 2026-12-17): arrangement and the parts of a tile
		/** "" = as in the settings; staggered, leader, column, row, grid2, grid3 */
		public String layout = "";
		/** space between the tiles in GUI px, tile size in % */
		public float gap = 2;
		public int tileSize = 100;
		/** own move of each tile (x, y for slot 1 to 6), dragged in the designer */
		public float[] tileOffsets = new float[12];
		/** the parts of a tile (name, level, ball, held, hp, xp, types, status, where, fainted, gender, portrait) */
		public Map<String, Elem> elems = new LinkedHashMap<>();
	}

	/** One part of a party tile: move, size, hidden, colour (texts), own picture / GIF instead of the drawn part. */
	public static final class Elem {
		public float x, y;
		public int size = 100;
		public boolean hidden;
		/** 0 = as drawn */
		public int color = 0;
		public String image = "";
	}

	/** Title place of a panel for the shared PoxPanel.titleAlign: 0 left, 1 centre, 2 right. */
	public static int titleAlign(String id) {
		Design d = chosen();
		if (d == null || d.titles == null || d.titles.isEmpty()) return 0;
		String t = d.titles.get(id);
		if (t == null) t = d.titles.get("*");
		return "centre".equals(t) ? 1 : "right".equals(t) ? 2 : 0;
	}

	/** A background (plate or panel). */
	public static final class Bg {
		/** design, colour, gradient, image, none */
		public String type = "colour";
		public int color = 0xE0120E26, color2 = 0xE02A1F4A;
		/** file in config/poxhud/backgrounds */
		public String image = "";
		/** stretch, tile, cover, slice */
		public String fit = "tile";
		public int opacity = 85;
		public int tint = 0xFFFFFFFF;
		/** design, line, double, none */
		public String frame = "line";
		public int frameColor = 0xFF8C7BE0;
		/** cut, round, square */
		public String corners = "cut";
		/** radius of "round" corners in GUI px */
		public int radius = 3;

		public Bg copy() {
			return GSON.fromJson(GSON.toJson(this), Bg.class);
		}
	}

	// ------------------------------------------------------------------ files

	static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static Path root() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxhud").resolve("designs");
	}

	public static Path backgrounds() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxhud").resolve("backgrounds");
	}

	public Path folder() {
		return root().resolve(slug);
	}

	public Design copy() {
		Design d = GSON.fromJson(GSON.toJson(this), Design.class);
		d.slug = slug;
		return d;
	}

	public void save() {
		if (slug == null) slug = freeSlug(name);
		try {
			Files.createDirectories(folder());
			Files.writeString(folder().resolve("design.json"), GSON.toJson(this), StandardCharsets.UTF_8);
		} catch (IOException ignored) {
		}
		LIST = null;
		Art.changed();
		windowsChanged();
	}

	/** Window pictures and party tiles are made again (colours / sockets of the design). */
	static void windowsChanged() {
		try {
			dev.pox.poxhotbar.skin.ScreenSkins.invalidateAll();
			dev.pox.poxhotbar.party.PartyHud.invalidate();
		} catch (Throwable ignored) {
		}
	}

	static Design read(Path dir) {
		try {
			Design d = GSON.fromJson(Files.readString(dir.resolve("design.json"), StandardCharsets.UTF_8), Design.class);
			if (d == null) return null;
			if (d.panels == null) d.panels = new LinkedHashMap<>();
			if (d.titles == null) d.titles = new LinkedHashMap<>();
			if (d.effects == null) d.effects = new LinkedHashMap<>();
			d.slug = dir.getFileName().toString();
			return d;
		} catch (Exception e) {
			return null;
		}
	}

	/** Folder name from a design name (lower case, a-z 0-9 -), free in the designs folder. */
	public static String freeSlug(String name) {
		String s = name.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
		if (s.isEmpty()) s = "design";
		String t = s;
		for (int k = 2; Files.exists(root().resolve(t)); k++) t = s + "-" + k;
		return t;
	}

	private static List<Design> LIST;

	/** Own designs, by name; zip files dropped into the folder are unpacked first. */
	public static List<Design> all() {
		if (LIST != null) return LIST;
		List<Design> out = new ArrayList<>();
		try {
			Files.createDirectories(root());
			try (Stream<Path> s = Files.list(root())) {
				for (Path p : s.toList()) {
					String n = p.getFileName().toString().toLowerCase();
					if (Files.isRegularFile(p) && (n.endsWith(".zip") || n.endsWith(".poxdesign"))) unzip(p);
				}
			}
			try (Stream<Path> s = Files.list(root())) {
				for (Path p : s.toList()) {
					if (!Files.isDirectory(p) || !Files.exists(p.resolve("design.json"))) continue;
					Design d = read(p);
					if (d != null) out.add(d);
				}
			}
		} catch (IOException ignored) {
		}
		out.sort(Comparator.comparing(d -> d.name.toLowerCase()));
		LIST = out;
		return out;
	}

	public static void refresh() {
		LIST = null;
		active = null;
		activeSlug = null;
		Art.changed();
		windowsChanged();
	}

	public static Design bySlug(String slug) {
		if (slug == null || slug.isEmpty()) return null;
		for (Design d : all()) if (d.slug.equals(slug)) return d;
		return null;
	}

	// ------------------------------------------------------------------ active design

	private static Design active;
	private static String activeSlug;

	/** The design chosen in the designer (null: a standard design). */
	public static Design chosen() {
		String s = Config.customDesign;
		if (s == null || s.isEmpty()) return null;
		if (!s.equals(activeSlug)) {
			activeSlug = s;
			active = bySlug(s);
		}
		return active;
	}

	/** The custom design if it applies to the style drawn now (place styles can switch to another style). */
	public static Design forStyle(String styleId) {
		Design d = chosen();
		return d != null && d.base.equals(styleId) ? d : null;
	}

	public static void use(Design d) {
		Config.customDesign = d == null ? "" : d.slug;
		if (d != null) {
			for (int k = 0; k < PoxHud.STYLE_IDS.length; k++) if (PoxHud.STYLE_IDS[k].equals(d.base)) Config.style = k;
		}
		activeSlug = null;
		Config.save();
		Art.changed();
		windowsChanged();
	}

	/** Standard style chosen: no custom design. */
	public static void useStandard(int style) {
		Config.style = style;
		Config.customDesign = "";
		activeSlug = null;
		Config.save();
		Art.changed();
		windowsChanged();
	}

	/** New design based on a style. */
	public static Design create(String name, String base) {
		Design d = new Design();
		d.name = name;
		d.base = base;
		d.slug = freeSlug(name);
		d.save();
		return d;
	}

	public Design duplicate() {
		Design d = copy();
		d.name = name + " copy";
		d.slug = freeSlug(d.name);
		try {
			Files.createDirectories(d.folder());
			try (Stream<Path> s = Files.list(folder())) {
				for (Path p : s.toList()) if (Files.isRegularFile(p)) Files.copy(p, d.folder().resolve(p.getFileName()));
			}
		} catch (IOException ignored) {
		}
		d.save();
		return d;
	}

	public void delete() {
		try (Stream<Path> s = Files.walk(folder())) {
			for (Path p : s.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
		} catch (IOException ignored) {
		}
		if (slug.equals(Config.customDesign)) {
			Config.customDesign = "";
			Config.save();
		}
		refresh();
	}

	/** Writes {@code designs/export/<slug>.poxdesign} (a zip of the folder) and returns it. */
	public Path export() throws IOException {
		Path dir = root().resolve("export");
		Files.createDirectories(dir);
		Path out = dir.resolve(slug + ".poxdesign");
		try (OutputStream os = Files.newOutputStream(out); ZipOutputStream z = new ZipOutputStream(os); Stream<Path> s = Files.list(folder())) {
			for (Path p : s.toList()) {
				if (!Files.isRegularFile(p)) continue;
				z.putNextEntry(new ZipEntry(p.getFileName().toString()));
				Files.copy(p, z);
				z.closeEntry();
			}
		}
		return out;
	}

	/** Unpacks a dropped .poxdesign / .zip into a new folder, then moves the file into designs/imported. */
	private static void unzip(Path zip) {
		try {
			String base = zip.getFileName().toString().replaceAll("\\.(zip|poxdesign)$", "");
			String slug = freeSlug(base);
			Path dir = root().resolve(slug);
			Files.createDirectories(dir);
			try (InputStream in = Files.newInputStream(zip); ZipInputStream z = new ZipInputStream(in)) {
				for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
					String n = Path.of(e.getName()).getFileName().toString();
					if (e.isDirectory() || n.startsWith(".")) continue;
					if (!n.equals("design.json") && !n.toLowerCase().endsWith(".png")) continue;
					Files.copy(z, dir.resolve(n));
				}
			}
			if (!Files.exists(dir.resolve("design.json"))) {
				try (Stream<Path> s = Files.list(dir)) {
					for (Path p : s.toList()) Files.deleteIfExists(p);
				}
				Files.deleteIfExists(dir);
			}
			Path done = root().resolve("imported");
			Files.createDirectories(done);
			Files.move(zip, done.resolve(zip.getFileName()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException ignored) {
		}
	}

	/** Number of parts set to Custom. */
	public int changedParts() {
		int n = 0;
		for (Object o : new Object[] {plate, slots, sel, heart, xp, armour, food, windows, party, health, air, mount, saturation, texts}) if (o != null) n++;
		return n + (panels.isEmpty() ? 0 : 1) + (effects == null || effects.isEmpty() ? 0 : 1);
	}
}
