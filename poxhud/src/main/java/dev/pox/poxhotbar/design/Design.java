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
	/** Panel backgrounds by PoxPanel id ("*" = all panels). */
	public Map<String, Bg> panels = new LinkedHashMap<>();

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
		public boolean glow = true;
		/** picture file in the design folder for shape "image" */
		public String image = "";
	}

	public static final class Sel {
		/** ring, glow, fill */
		public String style = "ring";
		public int color = 0xFF3B82F6;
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
		/** picture file in the design folder for shape "image" */
		public String image = "";
		/** states of the own drawing painted by hand (else coloured from the full heart) */
		public boolean[] painted = new boolean[6];
	}

	public static final class Bar {
		public int color = 0xFFA88BFF;
		public int track = 0x66000000;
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
	}

	static Design read(Path dir) {
		try {
			Design d = GSON.fromJson(Files.readString(dir.resolve("design.json"), StandardCharsets.UTF_8), Design.class);
			if (d == null) return null;
			if (d.panels == null) d.panels = new LinkedHashMap<>();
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
	}

	/** Standard style chosen: no custom design. */
	public static void useStandard(int style) {
		Config.style = style;
		Config.customDesign = "";
		activeSlug = null;
		Config.save();
		Art.changed();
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
		for (Object o : new Object[] {plate, slots, sel, heart, xp, armour, food}) if (o != null) n++;
		return n + (panels.isEmpty() ? 0 : 1);
	}
}
