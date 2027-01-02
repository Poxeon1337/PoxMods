package dev.pox.poxhotbar.design;

import dev.pox.poxhotbar.ArtStyle;
import dev.pox.poxhotbar.Config;
import dev.pox.poxhotbar.PoxHud;
import dev.pox.poxhotbar.ui.Button;
import dev.pox.poxhotbar.ui.Choice;
import dev.pox.poxhotbar.ui.Col;
import dev.pox.poxhotbar.ui.Comp;
import dev.pox.poxhotbar.ui.Dialogs;
import dev.pox.poxhotbar.ui.Gfx;
import dev.pox.poxhotbar.ui.Icon;
import dev.pox.poxhotbar.ui.KScreen;
import dev.pox.poxhotbar.ui.ScrollBox;
import dev.pox.poxhotbar.ui.Slider;
import dev.pox.poxhotbar.ui.Switch;
import dev.pox.poxhotbar.ui.Theme;
import dev.pox.poxhotbar.ui.TitleBar;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.util.Util;
import dev.pox.poxhotbar.core.PoxPanel;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * HUD Designer (owner 2026-12-16): one window with four tabs - Parts (plate, slot shapes, selected slot, bars),
 * Heart & bars (own heart: shapes, 16 x 16 pixel drawing with states, own picture, number), Backgrounds (every HUD
 * panel and the hotbar plate: colour, gradient, picture or GIF) and My designs (standard designs and own ones). Every
 * change is saved at once and shows live in the preview and in the game behind.
 */
public class DesignerScreen extends KScreen {
	private final Screen parent;

	static int tab;
	static String part = "slots";
	static String panel = "*";
	static String pick;
	static int backdrop;

	static final String[] TABS = {"Parts", "Heart", "Backgrounds", "Windows", "My designs"};
	static final String[] PARTS = {"plate", "slots", "sel", "xp", "armour", "food", "health", "air", "mount", "saturation", "texts"};
	static final String[] PART_NAMES = {"Hotbar plate", "Slots", "Selected slot", "XP bar", "Armour bar", "Food bar",
		"Health bar", "Air bar", "Mount health", "Saturation bar", "Texts"};
	/** 2.17.0: bars the styles do not draw (Look: Off / Custom) */
	static boolean extraBar(String id) {
		return id.equals("health") || id.equals("air") || id.equals("mount") || id.equals("saturation");
	}
	static final String[] SLOT_SHAPES = {"circle", "square", "rounded", "hex", "diamond", "image"};
	static final String[] SLOT_SHAPE_NAMES = {"Circle", "Square", "Rounded", "Hexagon", "Diamond", "Own picture"};
	static final String[] HEART_SHAPES = {"design", "heart", "shield", "gem", "drawing", "image", "star", "drop", "orb", "bolt", "moon", "none"};
	static final String[] HEART_SHAPE_NAMES = {"Design", "Heart", "Shield", "Gem", "Own drawing", "Own picture", "Star", "Drop", "Orb", "Bolt", "Moon", "Hidden"};
	static final String[] BG_TYPES = {"design", "colour", "gradient", "image", "none"};
	static final String[] BG_TYPE_NAMES = {"Design", "Colour", "Gradient", "Picture", "None"};
	static final String[] FITS = {"stretch", "tile", "cover", "slice"};
	static final String[] FIT_NAMES = {"Stretch", "Tile", "Cover", "9-slice"};
	static final String[] FRAMES = {"line", "double", "none"};
	static final String[] FRAME_NAMES = {"Line", "Double", "None"};
	static final String[] CORNERS = {"cut", "round", "square"};
	static final String[] CORNER_NAMES = {"Cut", "Round", "Square"};
	static final String[] BACKDROPS = {"Cave", "Day", "Nether"};

	/** Undo history (design.json texts) of the design being edited. */
	private static final List<String> HISTORY = new ArrayList<>();
	private static int histPos = -1;
	private static String histSlug;

	private int left, right, top, bottom, midX, midW;
	private PixelEditor pixels;

	/** Test bench: opens on a tab. */
	public static void tabForBench(int t) {
		tab = t;
	}

	/** Test bench: part of the Windows tab ("windows" or "party"). */
	public static void windowsPartForBench(String part) {
		winPart = part;
	}

	public DesignerScreen(Screen parent) {
		super("HUD Designer");
		this.parent = parent;
	}

	// ------------------------------------------------------------------ the design being edited

	static Design d() {
		return Design.chosen();
	}

	static String styleId() {
		return PoxHud.STYLE_IDS[Math.max(0, Math.min(PoxHud.STYLE_IDS.length - 1, Config.style))];
	}

	static String styleName(String id) {
		for (int k = 0; k < PoxHud.STYLE_IDS.length; k++) if (PoxHud.STYLE_IDS[k].equals(id)) return PoxHud.STYLES[k];
		return id;
	}

	/** The design to change; a standard style gets its own copy first ("My <style>"). */
	Design edit() {
		Design d = d();
		if (d == null) {
			d = Design.create("My " + styleName(styleId()), styleId());
			Design.use(d);
			d = d();
			HISTORY.clear();
			histPos = -1;
			remember();
		}
		return d;
	}

	/** Saves the design and keeps the state for Undo. */
	void commit() {
		Design d = d();
		if (d == null) return;
		d.save();
		remember();
	}

	static void remember() {
		Design d = d();
		if (d == null) return;
		if (!d.slug.equals(histSlug)) {
			HISTORY.clear();
			histPos = -1;
			histSlug = d.slug;
		}
		String json = Design.GSON.toJson(d);
		if (histPos >= 0 && HISTORY.get(histPos).equals(json)) return;
		while (HISTORY.size() > histPos + 1) HISTORY.remove(HISTORY.size() - 1);
		HISTORY.add(json);
		if (HISTORY.size() > 60) HISTORY.remove(0);
		histPos = HISTORY.size() - 1;
	}

	void undo(int step) {
		Design d = d();
		if (d == null || !d.slug.equals(histSlug)) return;
		int to = histPos + step;
		if (to < 0 || to >= HISTORY.size()) return;
		histPos = to;
		try {
			Files.writeString(d.folder().resolve("design.json"), HISTORY.get(to));
		} catch (Exception ignored) {
		}
		Design.refresh();
		rebuild();
	}

	// ------------------------------------------------------------------ layout

	@Override
	protected void build() {
		BENCH_ROWS.clear();
		if (histPos < 0) remember();
		left = Math.min(118, Math.max(90, width / 5));
		right = Math.min(170, Math.max(130, width / 4));
		top = 24 + 20;
		bottom = height - 14;
		midX = left;
		midW = width - left - right;
		root.add(new TitleBar(Icon.BRUSH, "PoxHud", "HUD Designer")).bounds(0, 0, width, 24);
		int bx = width - 8 - 50;
		root.add(new Button("Done", this::close).style(Button.Style.ACCENT)).bounds(bx, 3, 50, 18);
		bx -= 4 + 20;
		root.add(new Button(Icon.REDO, () -> undo(1)).enabledWhen(() -> histPos < HISTORY.size() - 1).tip("Redo\nThe change you undid")).bounds(bx, 3, 20, 18);
		bx -= 4 + 20;
		root.add(new Button(Icon.UNDO, () -> undo(-1)).enabledWhen(() -> histPos > 0).tip("Undo\nThe last change")).bounds(bx, 3, 20, 18);
		int tx = 8;
		for (int i = 0; i < TABS.length; i++) {
			int k = i;
			int tw = Gfx.width(TABS[i]) + 16;
			root.add(new Button(TABS[i], () -> { tab = k; rebuild(); }).activeWhen(() -> tab == k)).bounds(tx, 25, tw, 18);
			tx += tw + 4;
		}
		pixels = null;
		leftNow = rightNow = midNow = null;
		switch (tab) {
			case 1 -> buildHeart();
			case 2 -> buildBackgrounds();
			case 3 -> buildWindows();
			case 4 -> buildDesigns();
			default -> buildParts();
		}
	}

	/**
	 * 2.12.3 (owner 2026-12-17: every change jumped back to the top): each change builds the lists again; the scroll
	 * places are kept per tab (and per part shown) and given back to the new lists.
	 */
	private static final java.util.Map<String, Double> SCROLLS = new java.util.HashMap<>();
	private ScrollBox leftNow, rightNow, midNow;
	private String keyNow = "", leftKey = "", midKey = "";

	private String scrollKey() {
		return tab + ":" + (tab == 0 ? part : tab == 3 ? winPart : "");
	}

	private void keepScrolls() {
		// (keys taken when the boxes were made: a tab button changes the tab before the lists are built again)
		if (leftNow != null) SCROLLS.put(leftKey, leftNow.scrollPos());
		if (rightNow != null) SCROLLS.put(keyNow, rightNow.scrollPos());
		if (midNow != null) SCROLLS.put(midKey, midNow.scrollPos());
	}

	@Override
	public void rebuild() {
		keepScrolls();
		super.rebuild();
	}

	private ScrollBox leftBox() {
		ScrollBox b = root.add(new ScrollBox());
		b.bounds(0, top, left, bottom - top);
		leftKey = "L" + tab;
		b.scrollTo(SCROLLS.getOrDefault(leftKey, 0.0));
		leftNow = b;
		return b;
	}

	private ScrollBox rightBox() {
		ScrollBox b = root.add(new ScrollBox());
		b.bounds(width - right, top, right, bottom - top);
		keyNow = "R" + scrollKey();
		b.scrollTo(SCROLLS.getOrDefault(keyNow, 0.0));
		rightNow = b;
		return b;
	}

	// ------------------------------------------------------------------ tab: parts

	private void buildParts() {
		ScrollBox lb = leftBox();
		int y = top + 4;
		putAt(lb, new Header("HUD PARTS"), 4, y, left - 8, 14);
		y += 16;
		for (int i = 0; i < PARTS.length; i++) {
			String id = PARTS[i];
			putAt(lb, new Row(PART_NAMES[i], () -> part.equals(id), () -> custom(id), () -> { part = id; rebuild(); }), 4, y, left - 8, 16);
			y += 17;
		}
		lb.contentH = y - top + 4;

		List<Object> items = new ArrayList<>();
		Design d = d();
		items.add(partName(part));
		boolean extra = extraBar(part);
		items.add(new Choice("Look", new String[] {extra ? "Off" : "Design", "Custom"}, () -> custom(part) ? 1 : 0, v -> {
			setCustom(part, v == 1);
			commit();
			rebuild();
		}).desc(extra ? "Off: not shown (the styles have no such bar)\nCustom: your own bar" : "Design: as the chosen standard design draws it\nCustom: your own setting"));
		if (custom(part) && d != null) {
			switch (part) {
				case "plate" -> bgEditor(items, d.plate.bg, true);
				case "slots" -> slotEditor(items, d, d.slots);
				case "sel" -> {
					Design.Sel s = d.sel;
					items.add(new Choice("Style", new String[] {"Ring", "Glow", "Filled"}, () -> idx(new String[] {"ring", "glow", "fill"}, s.style),
						v -> { s.style = new String[] {"ring", "glow", "fill"}[v]; commit(); }));
					items.add(colour("Colour", () -> s.color, v -> s.color = v));
					items.add(slider("Grow", 80, 160, 5, () -> s.grow, v -> s.grow = (int) Math.round(v), "%"));
					items.add(slider("Lift", 0, 10, 0.5, () -> s.lift, v -> s.lift = (float) v, " px"));
					items.add(new Note("Takes the slot shape of\n\"Slots\". Grow and Lift\nmove its item too."));
				}
				case "texts" -> textsEditor(items, d.texts);
				default -> barEditor(items, bar(d, part));
			}
		} else if (extra) {
			items.add(new Note("Switch \"Look\" to Custom to\nadd this bar. It starts\nabove the armour / food\nbar; drag it anywhere in\nthe preview."));
		} else {
			items.add(new Note("Drawn by the standard design.\nSwitch \"Look\" to Custom to\nchange it."));
		}
		if (!extra || custom(part)) fxEditor(items, part);
		layout(rightBox(), items);
		if (d != null && bar(d, part) != null && isBar(part) && custom(part)) root.add(new BarStage(this)).bounds(midX + 1, top, midW - 2, bottom - top - 14);
	}

	static String partName(String id) {
		for (int i = 0; i < PARTS.length; i++) if (PARTS[i].equals(id)) return PART_NAMES[i];
		return id;
	}

	boolean custom(String id) {
		Design d = d();
		if (d == null) return false;
		return switch (id) {
			case "plate" -> d.plate != null;
			case "slots" -> d.slots != null;
			case "sel" -> d.sel != null;
			case "xp" -> d.xp != null;
			case "armour" -> d.armour != null;
			case "food" -> d.food != null;
			case "health" -> d.health != null;
			case "air" -> d.air != null;
			case "mount" -> d.mount != null;
			case "saturation" -> d.saturation != null;
			case "texts" -> d.texts != null;
			default -> false;
		};
	}

	static boolean isBar(String id) {
		return id.equals("xp") || id.equals("armour") || id.equals("food") || extraBar(id);
	}

	void setCustom(String id, boolean on) {
		Design d = on ? edit() : d();
		if (d == null) return;
		switch (id) {
			case "plate" -> d.plate = on ? new Design.Plate() : null;
			case "slots" -> d.slots = on ? new Design.Slots() : null;
			case "sel" -> d.sel = on ? new Design.Sel() : null;
			case "xp" -> d.xp = on ? new Design.Bar() : null;
			case "armour" -> {
				d.armour = on ? new Design.Bar() : null;
				if (on) d.armour.color = 0xFF8EC5FF;
			}
			case "food" -> {
				d.food = on ? new Design.Bar() : null;
				if (on) d.food.color = 0xFFF2A65A;
			}
			case "health" -> {
				d.health = on ? new Design.Bar() : null;
				if (on) {
					d.health.byLevel = true;
					d.health.colorHalf = 0xFFF0C846;
					d.health.colorLow = 0xFFFF5050;
					d.health.color = 0xFF5AD76E;
				}
			}
			case "air" -> {
				d.air = on ? new Design.Bar() : null;
				if (on) {
					d.air.color = 0xFF7DD3FC;
					d.air.shape = "dots";
				}
			}
			case "mount" -> {
				d.mount = on ? new Design.Bar() : null;
				if (on) d.mount.color = 0xFFE8B84A;
			}
			case "saturation" -> {
				d.saturation = on ? new Design.Bar() : null;
				if (on) {
					d.saturation.color = 0xFFFFE58A;
					d.saturation.height = 1;
					d.saturation.shine = false;
					d.saturation.track = 0;
				}
			}
			case "texts" -> d.texts = on ? new Design.Texts() : null;
			default -> { }
		}
	}

	static Design.Bar bar(Design d, String id) {
		return switch (id) {
			case "armour" -> d.armour;
			case "food" -> d.food;
			case "health" -> d.health;
			case "air" -> d.air;
			case "mount" -> d.mount;
			case "saturation" -> d.saturation;
			case "xp" -> d.xp;
			default -> null;
		};
	}

	private void barEditor(List<Object> items, Design.Bar bar) {
		barEditor(items, bar, true);
	}

	private static Design.Slots copySlots(Design.Slots s) {
		return Design.GSON.fromJson(Design.GSON.toJson(s), Design.Slots.class);
	}

	private void barEditor(List<Object> items, Design.Bar bar, boolean colours) {
		Design d = d();
		// 2.17.0 (owner 2027-01-02): place, turn, line (curves), fill direction, icons
		if (colours) {
			items.add("Place");
			items.add(slider("Left / right", -240, 240, 0.5, () -> bar.x, v -> bar.x = (float) v, " px"));
			items.add(slider("Up / down", -160, 160, 0.5, () -> bar.y == 0 ? 0 : -bar.y, v -> bar.y = (float) -v, " px"));
			items.add(slider("Turn", -180, 180, 5, () -> bar.angle, v -> bar.angle = (float) v, "\u00B0"));
			items.add(new Comp[] {new Button("Reset place", () -> { bar.x = 0; bar.y = 0; bar.angle = 0; commit(); rebuild(); }).withIcon(Icon.RESET)
				.tip("Reset place\nBack to the style's place, not turned")});
			items.add(new Note("Drag it in the preview.\nTurn 90\u00B0 to stand it up."));
		}
		items.add("Line");
		String[] paths = {"line", "bend", "ring", "curve"};
		items.add(new Choice("Line", new String[] {"Straight", "Bend", "Ring", "Own curve"}, () -> idx(paths, bar.path), v -> { bar.path = paths[v]; commit(); rebuild(); })
			.desc("Straight: a plain bar\nBend: an arc through both ends\nRing: part of a circle (or all of it)\nOwn curve: drag its two handles in the preview"));
		switch (bar.path == null ? "line" : bar.path) {
			case "bend" -> items.add(slider("Bend", -100, 100, 5, () -> bar.bend, v -> bar.bend = (float) v, "%").fmt(v -> (v > 0 ? "Up " : v < 0 ? "Down " : "") + Math.round(Math.abs(v)) + "%"));
			case "ring" -> {
				items.add(slider("Radius", 4, 80, 0.5, () -> bar.ringRadius, v -> bar.ringRadius = (float) v, " px"));
				items.add(slider("Part of circle", 30, 360, 5, () -> bar.ringArc, v -> bar.ringArc = (float) v, "\u00B0"));
				items.add(new Note("Around the heart: move it\nthere (Place), set the\nradius."));
			}
			case "curve" -> {
				items.add(new Note("Drag the two round\nhandles in the preview."));
				items.add(new Comp[] {new Button("Reset curve", () -> { bar.curve = new float[] {24, -10, -24, -10}; commit(); rebuild(); }).withIcon(Icon.RESET)});
			}
			default -> { }
		}
		String[] fills = {"style", "start", "end", "centre", "ends"};
		items.add(new Choice("Fills", new String[] {"As the style", "From the start", "From the end", "From the middle", "From both ends"}, () -> idx(fills, bar.fill), v -> { bar.fill = fills[v]; commit(); })
			.desc("Where the fill starts: the bar's start (left),\nits end, the middle out or both ends in"));
		if (bar == d.air) items.add(sw("Always show", "Also when the air is full", () -> bar.always, v -> bar.always = v));
		items.add("Pictures");
		items.add(barFile("Fill picture", d, () -> bar.image, v -> bar.image = v));
		items.add(barFile("Track picture", d, () -> bar.trackImage, v -> bar.trackImage = v));
		if (!bar.image.isEmpty())
			items.add(new Choice("Fill", new String[] {"Reveal", "Squeeze", "Tile"}, () -> idx(new String[] {"reveal", "squeeze", "tile"}, bar.imageFit),
				v -> { bar.imageFit = new String[] {"reveal", "squeeze", "tile"}[v]; commit(); })
				.desc("Reveal: the picture shows up to the level\nSqueeze: the whole picture in the filled part\nTile: the picture repeats"));
		if (!bar.image.isEmpty() || !bar.trackImage.isEmpty())
			items.add(sw("Tint pictures", "Colour the pictures with Colour / Track", () -> bar.tintImage, v -> bar.tintImage = v));
		items.add(new Comp[] {new Button("Open folder", () -> open(d.folder())).withIcon(Icon.FOLDER).tip("Open folder\nPut PNG or GIF pictures for the bars here")});
		if (colours) {
		items.add("Colours");
		items.add(colour("Colour", () -> bar.color, v -> bar.color = v));
		items.add(sw("Gradient", "Colour runs to a second colour along the bar", () -> bar.color2 != 0, v -> bar.color2 = v ? CustomDraw.lighter(bar.color) : 0));
		if (bar.color2 != 0) items.add(colour("End colour", () -> bar.color2, v -> bar.color2 = v == 0 ? 1 : v));
		items.add(sw("Middle colour", "A third colour in the middle of the gradient", () -> bar.colorMid != 0, v -> { bar.colorMid = v ? 0xFFFFFFFF : 0; rebuild(); }));
		if (bar.colorMid != 0) items.add(colour("Middle", () -> bar.colorMid, v -> bar.colorMid = v == 0 ? 1 : v));
		items.add(colour("Track", () -> bar.track, v -> bar.track = v));
		items.add(sw("Outline", "A 1 px line around the bar", () -> bar.outline != 0, v -> bar.outline = v ? 0xFF000000 : 0));
		if (bar.outline != 0) items.add(colour("Outline colour", () -> bar.outline, v -> bar.outline = v == 0 ? 0x01000000 : v));
		} else {
			items.add(sw("Outline", "A 1 px line around the bar", () -> bar.outline != 0, v -> { bar.outline = v ? 0xFF000000 : 0; rebuild(); }));
			if (bar.outline != 0) items.add(colour("Outline colour", () -> bar.outline, v -> bar.outline = v == 0 ? 0x01000000 : v));
		}
		items.add(sw("Colour by level", "Full: Colour, half: Half colour, low: Low colour\n(like an HP bar: green, yellow, red)", () -> bar.byLevel, v -> { bar.byLevel = v; rebuild(); }));
		if (bar.byLevel) {
			items.add(colour("Half colour", () -> bar.colorHalf, v -> bar.colorHalf = v));
			items.add(colour("Low colour", () -> bar.colorLow, v -> bar.colorLow = v));
		}
		items.add("Shape");
		String[] shapes = {"bar", "wave", "spark", "dots", "icons"};
		items.add(new Choice("Form", new String[] {"Bar", "Wave", "Spark", "Dots", "Icons"}, () -> idx(shapes, bar.shape), v -> { bar.shape = shapes[v]; commit(); rebuild(); })
			.desc("Bar: a plain bar\nWave: the thickness swings (glowing wave)\nSpark: thin line with light knots\nDots: a row of dots\nIcons: a row of hearts, shields, stars ..."));
		if ("icons".equals(bar.shape)) {
			String[] names = {"Heart", "Shield", "Gem", "Star", "Drop", "Bolt", "Orb", "Moon", "Circle", "Square", "Diamond", "Hexagon", "Own picture"};
			items.add(new OptionGrid(CustomDraw.ICONS, names, 4, () -> idx(CustomDraw.ICONS, bar.icon), v -> { bar.icon = CustomDraw.ICONS[v]; commit(); rebuild(); },
				(g, i, cx, cy) -> {
					String sh = CustomDraw.ICONS[i];
					if (sh.equals("image")) Gfx.icon(g, Icon.UPLOAD, Math.round(cx) - 6, Math.round(cy) - 6, 12, Theme.TEXT, Theme.ACCENT);
					else if (CustomDraw.slotShape(sh)) {
						Design.Slots t = new Design.Slots();
						t.shape = sh;
						t.fill = 0xFF101114;
						t.border = Theme.TEXT;
						t.glow = false;
						CustomDraw.slot(g, t, cx - 6, cy - 6, 12);
					} else DynTex2.heartIcon(g, sh, cx, cy);
				}));
			if ("image".equals(bar.icon)) {
				items.add(barFile("Full icon", d, () -> bar.iconImage, v -> bar.iconImage = v));
				items.add(barFile("Empty icon", d, () -> bar.iconEmpty, v -> bar.iconEmpty = v));
				items.add(sw("Tint icon", "Colour the picture with Colour", () -> bar.tintImage, v -> bar.tintImage = v));
			}
			items.add(slider("Count", 3, 30, 1, () -> bar.icons, v -> bar.icons = (int) Math.round(v), ""));
			items.add(slider("Icon size", 0, 24, 0.5, () -> bar.iconSize, v -> bar.iconSize = (float) v, " px").fmt(v -> v <= 0 ? "Auto" : String.format(java.util.Locale.ROOT, "%.1f px", v)));
			items.add(sw("Half icons", "An icon can be half full (like Minecraft's hearts)", () -> bar.halfIcons, v -> bar.halfIcons = v));
		}
		String[] caps = {"round", "flat", "point"};
		items.add(new Choice("Ends", new String[] {"Round", "Flat", "Point"}, () -> idx(caps, bar.caps), v -> { bar.caps = caps[v]; commit(); })
			.desc("Round: by Rounding\nFlat: square ends\nPoint: the bar runs out to a tip"));
		items.add(slider("Thickness", 0, 8, 0.5, () -> bar.height, v -> bar.height = (float) v, " px").fmt(v -> v <= 0 ? "Style" : String.format(java.util.Locale.ROOT, "%.1f px", v)));
		items.add(slider("Rounding", 0, 6, 0.5, () -> bar.radius, v -> bar.radius = (float) v, " px").fmt(v -> v >= 6 ? "Pill" : String.format(java.util.Locale.ROOT, "%.1f px", v)));
		items.add(slider("Length", 30, 100, 5, () -> bar.length, v -> bar.length = (int) Math.round(v), "%"));
		items.add(slider("Pieces", 0, 20, 1, () -> bar.segments, v -> bar.segments = (int) Math.round(v), "").fmt(v -> v <= 1 ? "One bar" : String.valueOf((int) Math.round(v))));
		items.add("Effects");
		items.add(sw("Glow", "Soft light around the filled part", () -> bar.glow, v -> { bar.glow = v; rebuild(); }));
		if (bar.glow) {
			items.add(slider("Glow size", 0.5, 6, 0.5, () -> bar.glowSize, v -> bar.glowSize = (float) v, " px").fmt(v -> String.format(java.util.Locale.ROOT, "%.1f px", v)));
			items.add(sw("Own glow colour", "Glow in its own colour instead of the fill's", () -> bar.glowColor != 0, v -> { bar.glowColor = v ? 0xB0FFFFFF : 0; rebuild(); }));
			if (bar.glowColor != 0) items.add(colour("Glow colour", () -> bar.glowColor, v -> bar.glowColor = v == 0 ? 0x01000000 : v));
		}
		items.add(sw("Shine", "Light line on top of the fill", () -> bar.shine, v -> { bar.shine = v; rebuild(); }));
		if (bar.shine) items.add(slider("Shine", 5, 100, 5, () -> bar.shineStrength, v -> bar.shineStrength = (int) Math.round(v), "%"));
		items.add("Animation");
		String[] anims = {"none", "pulse", "flow", "shimmer"};
		items.add(new Choice("Moves", new String[] {"Still", "Pulse", "Flow", "Shimmer"}, () -> idx(anims, bar.anim), v -> { bar.anim = anims[v]; commit(); rebuild(); })
			.desc("Pulse: the fill gets lighter and darker\nFlow: a light band runs along the fill\nShimmer: wave and knots move"));
		if (!"none".equals(bar.anim)) items.add(slider("Speed", 1, 10, 1, () -> bar.animSpeed, v -> bar.animSpeed = (int) Math.round(v), ""));
		items.add(sw("Smooth fill", "The fill slides to a new level instead of jumping", () -> bar.smooth, v -> bar.smooth = v));
		items.add("Text");
		String[] texts = {"none", "value", "percent"};
		items.add(new Choice("Shows", new String[] {"Nothing", "Value", "Percent"}, () -> idx(texts, bar.text), v -> { bar.text = texts[v]; commit(); rebuild(); })
			.desc("Value: level, armour points, food, HP ...\nPercent: how full the bar is"));
		if (!"none".equals(bar.text)) {
			String[] pos = {"centre", "left", "right", "above", "below"};
			items.add(new Choice("Place", new String[] {"On it", "Left", "Right", "Above", "Below"}, () -> idx(pos, bar.textPos), v -> { bar.textPos = pos[v]; commit(); }));
			items.add(colour("Text colour", () -> bar.textColor, v -> bar.textColor = v));
			items.add(slider("Text size", 30, 150, 5, () -> bar.textSize, v -> bar.textSize = (int) Math.round(v), "%"));
			items.add(sw("Text shadow", "A dark shadow under the text", () -> bar.textShadow, v -> bar.textShadow = v));
		}
	}

	private void slotEditor(List<Object> items, Design d, Design.Slots s) {
		items.add("Shape");
		items.add(new OptionGrid(SLOT_SHAPES, SLOT_SHAPE_NAMES, 3, () -> idx(SLOT_SHAPES, s.shape), v -> {
			s.shape = SLOT_SHAPES[v];
			commit();
			rebuild();
		}, (g, i, cx, cy) -> {
			if (SLOT_SHAPES[i].equals("image")) Gfx.icon(g, Icon.UPLOAD, Math.round(cx) - 6, Math.round(cy) - 6, 12, Theme.TEXT, Theme.ACCENT);
			else {
				Design.Slots t = new Design.Slots();
				t.shape = SLOT_SHAPES[i];
				t.fill = 0xFF101114;
				t.border = Theme.TEXT;
				t.glow = false;
				CustomDraw.slot(g, t, cx - 7, cy - 7, 14);
			}
		}));
		if ("image".equals(s.shape)) {
			items.add(fileChoice("Picture", d, () -> s.image, v -> s.image = v));
			items.add(new Comp[] {new Button("Open folder", () -> open(d.folder())).withIcon(Icon.FOLDER).tip("Open folder\nPut a PNG or GIF for the slots here")});
		}
		items.add("Size");
		items.add(slider("Size", 60, 130, 5, () -> s.size, v -> s.size = (int) Math.round(v), "%"));
		if ("rounded".equals(s.shape)) items.add(slider("Rounding", 0, 10, 0.5, () -> s.corner, v -> s.corner = (float) v, " px"));
		items.add(slider("Border", 0, 3, 0.5, () -> s.borderWidth, v -> s.borderWidth = (float) v, " px"));
		items.add(new Choice("Border grows", new String[] {"Inside", "Both", "Outside"}, () -> idx(new String[] {"inside", "centre", "outside"}, s.borderAlign),
			v -> { s.borderAlign = new String[] {"inside", "centre", "outside"}[v]; commit(); }).desc("Inside: into the slot\nBoth: half in, half out\nOutside: around the slot"));
		items.add("Look");
		items.add(colour("Fill", () -> s.fill, v -> s.fill = v));
		items.add(colour("Border", () -> s.border, v -> s.border = v));
		items.add(sw("Glow", "Soft light around every slot", () -> s.glow, v -> s.glow = v));
		// 2.17.0 (owner 2027-01-02): arrangement, numbers, item counts
		items.add("Arrangement");
		String[] lays = {"style", "row", "arc", "column", "rows", "grid"};
		items.add(new Choice("Layout", new String[] {"As the style", "Row", "Arc", "Column", "Two rows", "3 x 3"}, () -> idx(lays, s.layout), v -> { s.layout = lays[v]; commit(); rebuild(); })
			.desc("As the style: the style's slot row\nRow: own spacing\nArc: the row bends\nColumn, two rows, 3 x 3: other shapes"));
		if (s.layout != null && !"style".equals(s.layout)) {
			items.add(slider("Gap", 0, 12, 0.5, () -> s.gap, v -> s.gap = (float) v, " px"));
			items.add(slider("Middle space", 0, 120, 1, () -> s.middle, v -> s.middle = (float) v, " px"));
			if ("arc".equals(s.layout)) items.add(slider("Bend", -40, 40, 1, () -> s.bend, v -> s.bend = (float) v, " px"));
			items.add(slider("Left / right", -240, 240, 1, () -> s.x, v -> s.x = (float) v, " px"));
			items.add(slider("Up / down", -160, 160, 1, () -> s.y, v -> s.y = (float) v, " px"));
			items.add(new Choice("Offhand", new String[] {"Left", "Right"}, () -> "right".equals(s.offhand) ? 1 : 0, v -> { s.offhand = v == 1 ? "right" : "left"; commit(); }));
			if (!d.base.equals("poxui") && !d.base.equals("minimal"))
				items.add(new Note("The style's plate fits its\nown row only: pick an own\nHotbar plate for a\nbackground."));
		}
		items.add("Slot numbers");
		items.add(sw("Slot numbers", "Small 1-9 in the corner of each slot\n(the same switch as in the settings)", () -> Config.slotNumbers, v -> { Config.slotNumbers = v; Config.save(); rebuild(); }));
		String[] corners = {"tl", "tr", "bl", "br"};
		String[] cornerNames = {"Top left", "Top right", "Bottom left", "Bottom right"};
		if (Config.slotNumbers) {
			items.add(new Choice("Corner", cornerNames, () -> idx(corners, s.numCorner), v -> { s.numCorner = corners[v]; commit(); }));
			items.add(slider("Number size", 50, 250, 10, () -> s.numSize, v -> s.numSize = (int) Math.round(v), "%"));
			items.add(sw("Own colour", "The numbers in an own colour (the selected one white)", () -> s.numColor != 0, v -> { s.numColor = v ? 0xFFB0B6C0 : 0; rebuild(); }));
			if (s.numColor != 0) items.add(colour("Number colour", () -> s.numColor, v -> s.numColor = v == 0 ? 0x01000000 : v));
			items.add(sw("Only selected", "Only the selected slot shows its number", () -> s.numSelOnly, v -> s.numSelOnly = v));
		}
		items.add("Item count");
		items.add(sw("Own look", "Size, corner and colour of the stack counts", () -> s.ownCount, v -> { s.ownCount = v; rebuild(); }));
		if (s.ownCount) {
			items.add(new Choice("Corner", cornerNames, () -> idx(corners, s.countCorner), v -> { s.countCorner = corners[v]; commit(); }));
			items.add(slider("Count size", 50, 200, 10, () -> s.countSize, v -> s.countSize = (int) Math.round(v), "%"));
			items.add(colour("Count colour", () -> s.countColor, v -> s.countColor = v));
		}
	}

	/** 2.17.0: font and look of the HUD texts. */
	private void textsEditor(List<Object> items, Design.Texts t) {
		items.add("Font");
		String[] fonts = {"default", "uniform"};
		items.add(new Choice("Font", new String[] {"Minecraft", "Unicode"}, () -> idx(fonts, t.font), v -> { t.font = fonts[v]; commit(); })
			.desc("Minecraft: the game's pixel font\nUnicode: the thin font of \"Force Unicode Font\""));
		items.add(sw("Bold", "All HUD texts bold", () -> t.bold, v -> t.bold = v));
		items.add(sw("Italic", "All HUD texts slanted", () -> t.italic, v -> t.italic = v));
		String[] shadows = {"style", "on", "off"};
		items.add(new Choice("Shadow", new String[] {"As drawn", "On", "Off"}, () -> idx(shadows, t.shadow), v -> { t.shadow = shadows[v]; commit(); }));
		items.add(sw("Outline", "A line around every letter", () -> t.outline, v -> { t.outline = v; rebuild(); }));
		if (t.outline) items.add(colour("Outline colour", () -> t.outlineColor, v -> t.outlineColor = v));
		items.add("Size and colour");
		items.add(slider("Size", 50, 200, 5, () -> t.size, v -> t.size = (int) Math.round(v), "%"));
		items.add(sw("One colour", "The numbers row, level and infos in one colour", () -> t.color != 0, v -> { t.color = v ? 0xFFFFFFFF : 0; rebuild(); }));
		if (t.color != 0) items.add(colour("Colour", () -> t.color, v -> t.color = v == 0 ? 0x01000000 : v));
		items.add(new Note("Heart number, bar texts\nand slot numbers keep\ntheir own size and colour."));
		items.add("Numbers row");
		items.add(sw("Numbers row", "Armour and food numbers under the hotbar\n(the same switch as in the settings)", () -> Config.statNumbers, v -> { Config.statNumbers = v; Config.save(); }));
		items.add(slider("Up / down", -20, 40, 0.5, () -> t.rowY, v -> t.rowY = (float) v, " px"));
		items.add("Item name");
		items.add(slider("Name size", 50, 250, 10, () -> t.nameSize, v -> t.nameSize = (int) Math.round(v), "%"));
		items.add(slider("Name up / down", -20, 60, 0.5, () -> t.nameY, v -> t.nameY = (float) v, " px"));
		items.add(sw("Background", "The dark plate behind the item name", () -> t.nameBg, v -> t.nameBg = v));
	}

	// ------------------------------------------------------------------ effects of a part (2.17.0)

	private static final Design.Fx NO_FX = new Design.Fx();

	/** The part's effects as they are (a blank one when none). */
	static Design.Fx fxOf(String id) {
		Design d = d();
		Design.Fx f = d == null || d.effects == null ? null : d.effects.get(id);
		return f == null ? NO_FX : f;
	}

	/** The part's effects to change (makes the own design copy and the entry). */
	Design.Fx fxEdit(String id) {
		Design d = edit();
		if (d.effects == null) d.effects = new java.util.LinkedHashMap<>();
		return d.effects.computeIfAbsent(id, k -> new Design.Fx());
	}

	/** Transparency, shadow, glow and animation of the whole part (also of parts drawn by the style). */
	private void fxEditor(List<Object> items, String id) {
		items.add("Part effects");
		Design.Fx f = fxOf(id);
		items.add(slider("Opacity", 10, 100, 5, () -> fxOf(id).opacity, v -> fxEdit(id).opacity = (int) Math.round(v), "%"));
		items.add(sw("Shadow", "A shadow under the whole part", () -> fxOf(id).shadow, v -> { fxEdit(id).shadow = v; rebuild(); }));
		if (f.shadow) {
			items.add(colour("Shadow colour", () -> fxOf(id).shadowColor, v -> fxEdit(id).shadowColor = v));
			items.add(slider("Shadow X", -4, 4, 0.5, () -> fxOf(id).shadowX, v -> fxEdit(id).shadowX = (float) v, " px"));
			items.add(slider("Shadow Y", -4, 4, 0.5, () -> fxOf(id).shadowY, v -> fxEdit(id).shadowY = (float) v, " px"));
		}
		items.add(sw("Glow", "Light around the whole part", () -> fxOf(id).glow, v -> { fxEdit(id).glow = v; rebuild(); }));
		if (f.glow) {
			items.add(colour("Glow colour", () -> fxOf(id).glowColor, v -> fxEdit(id).glowColor = v));
			items.add(slider("Glow size", 0.5, 4, 0.5, () -> fxOf(id).glowSize, v -> fxEdit(id).glowSize = (float) v, " px"));
		}
		String[] anims = {"none", "pulse", "breathe", "float", "wobble", "spin"};
		items.add(new Choice("Moves", new String[] {"Still", "Pulse", "Breathe", "Float", "Wobble", "Spin"}, () -> idx(anims, fxOf(id).anim), v -> { fxEdit(id).anim = anims[v]; commit(); rebuild(); })
			.desc("Pulse: fades in and out\nBreathe: grows and shrinks a little\nFloat: moves up and down\nWobble: tilts to both sides\nSpin: turns round"));
		if (!"none".equals(f.anim)) items.add(slider("Speed", 1, 10, 1, () -> fxOf(id).animSpeed, v -> fxEdit(id).animSpeed = (int) Math.round(v), ""));
	}

	// ------------------------------------------------------------------ tab: heart

	private void buildHeart() {
		Design d = d();
		Design.Heart h = d == null ? null : d.heart;
		ScrollBox lb = leftBox();
		int y = top + 4;
		putAt(lb, new Header("HEART SHAPE"), 4, y, left - 8, 14);
		y += 16;
		putAt(lb, new OptionGrid(HEART_SHAPES, HEART_SHAPE_NAMES, 2, () -> h == null ? 0 : idx(HEART_SHAPES, h.shape), v -> {
			if (v == 0) {
				Design dd = d();
				if (dd != null) dd.heart = null;
			} else {
				Design dd = edit();
				if (dd.heart == null) dd.heart = new Design.Heart();
				dd.heart.shape = HEART_SHAPES[v];
			}
			commit();
			rebuild();
		}, (g, i, cx, cy) -> {
			switch (HEART_SHAPES[i]) {
				case "design" -> Gfx.icon(g, Icon.HOTBAR, Math.round(cx) - 6, Math.round(cy) - 6, 12, Theme.TEXT, Theme.ACCENT);
				case "drawing" -> Gfx.icon(g, Icon.PENCIL, Math.round(cx) - 6, Math.round(cy) - 6, 12, Theme.TEXT, Theme.ACCENT);
				case "image" -> Gfx.icon(g, Icon.UPLOAD, Math.round(cx) - 6, Math.round(cy) - 6, 12, Theme.TEXT, Theme.ACCENT);
				case "none" -> Gfx.icon(g, Icon.EYE_OFF, Math.round(cx) - 6, Math.round(cy) - 6, 12, Theme.TEXT, Theme.ACCENT);
				default -> {
					DynTex2.heartIcon(g, HEART_SHAPES[i], cx, cy);
				}
			}
		}), 4, y, left - 8, (HEART_SHAPES.length + 1) / 2 * 30);
		y += (HEART_SHAPES.length + 1) / 2 * 30 + 6;
		lb.contentH = y - top + 4;

		List<Object> items = new ArrayList<>();
		items.add("Heart");
		if (h == null) {
			items.add(new Note("The standard design draws the\nheart. Pick a shape on the left\nto make your own."));
			fxEditor(items, "heart");
		} else {
			if ("image".equals(h.shape)) {
				items.add(fileChoice("Picture", d, () -> h.image, v -> h.image = v));
				items.add(new Comp[] {new Button("Open folder", () -> open(d.folder())).withIcon(Icon.FOLDER).tip("Open folder\nPut a PNG or GIF for the heart here")});
			}
			if (!"drawing".equals(h.shape) && !"image".equals(h.shape)) items.add(colour("Colour", () -> h.fill, v -> h.fill = v));
			items.add("Place and size");
			items.add(slider("Size", 50, 200, 5, () -> h.size, v -> h.size = (int) Math.round(v), "%"));
			items.add(slider("Up / down", -20, 20, 0.5, () -> h.up, v -> h.up = (float) v, " px"));
			items.add(slider("Width", 50, 200, 5, () -> h.width, v -> h.width = (int) Math.round(v), "%"));
			items.add(slider("Height", 50, 200, 5, () -> h.height, v -> h.height = (int) Math.round(v), "%"));
			// 2.17.0 (owner 2027-01-02)
			items.add(slider("Left / right", -80, 80, 0.5, () -> h.side, v -> h.side = (float) v, " px"));
			items.add(slider("Turn", -180, 180, 5, () -> h.angle, v -> h.angle = (float) v, "\u00B0"));
			String[] dirs = {"up", "down", "right", "left", "grow", "fade"};
			items.add(new Choice("Fills", new String[] {"From the bottom", "From the top", "From the left", "From the right", "Grows", "Fades"}, () -> idx(dirs, h.fillDir), v -> { h.fillDir = dirs[v]; commit(); })
				.desc("How the heart shows the health:\nfilled from a side, growing from the middle\nor fading out"));
			items.add("Number");
			items.add(new Choice("Shows", new String[] {"20", "10.0", "100%", "Off"}, () -> h.number, v -> { h.number = v; commit(); }));
			items.add(colour("Text", () -> h.textColor, v -> h.textColor = v));
			items.add(slider("Number size", 20, 300, 5, () -> h.numberSize, v -> h.numberSize = (int) Math.round(v), "%"));
			items.add(slider("Left / right", -20, 20, 0.5, () -> h.numberX, v -> h.numberX = (float) v, " px"));
			items.add(slider("Number up", -20, 20, 0.5, () -> h.numberY, v -> h.numberY = (float) v, " px"));
			items.add(sw("Shadow", "Dark shadow under the number", () -> h.numberShadow, v -> h.numberShadow = v));
			items.add(sw("Outline", "Outline around the number", () -> h.numberOutline, v -> { h.numberOutline = v; rebuild(); }));
			if (h.numberOutline) items.add(colour("Outline colour", () -> h.numberOutlineColor, v -> h.numberOutlineColor = v));
			items.add("Extras");
			items.add(sw("Ring", "A thin ring around the heart in the heart colour", () -> h.ring, v -> h.ring = v));
			items.add(sw("Beat when low", "The heart beats below the warning level\n(\"Animations\" must be on)", () -> h.beat, v -> h.beat = v));
			items.add(sw("Gold absorption", "Gold heart while you have absorption", () -> h.goldAbsorb, v -> h.goldAbsorb = v));
			items.add(sw("Flash when hurt", "A white flash and a small shake when you take damage", () -> h.hurtFlash, v -> h.hurtFlash = v));
			items.add(sw("Glow when healed", "A green light when you get health back", () -> h.healGlow, v -> h.healGlow = v));
			items.add("Rings");
			items.add(sw("Armour ring", "A ring around the heart fills with your armour points", () -> h.armourRing, v -> { h.armourRing = v; rebuild(); }));
			if (h.armourRing) items.add(colour("Armour colour", () -> h.armourColor, v -> h.armourColor = v));
			items.add(sw("Absorption ring", "A ring for the absorption hearts (golden apples ...)", () -> h.absorbRing, v -> { h.absorbRing = v; rebuild(); }));
			if (h.absorbRing) items.add(colour("Absorption colour", () -> h.absorbColor, v -> h.absorbColor = v));
			if ("drawing".equals(h.shape)) {
				items.add("Drawing");
				items.add(new Comp[] {
					new Button("Reset state", () -> {
						h.painted[Math.max(1, pixState)] = false;
						if (pixState == 0) {
							int[][] st = Art.pixelStates(null);
							Art.writeHeart(d, st);
							java.util.Arrays.fill(h.painted, false);
						} else {
							int[][] st = Art.pixelStates(d);
							st[pixState] = Art.stateFrom(st[0], pixState);
							Art.writeHeart(d, st);
						}
						commit();
						rebuild();
					}).withIcon(Icon.RESET).tip("Reset state\nFull: the built-in heart\nOther states: coloured from Full again")});
			}
			fxEditor(items, "heart");
		}
		layout(rightBox(), items);

		if (h != null && "drawing".equals(h.shape)) buildPixelEditor(d, h);
	}

	static int pixState;
	static int pixColour = 0xFFE0284F;
	static PixelEditor.Tool pixTool = PixelEditor.Tool.PENCIL;
	static boolean pixMirror = true;

	private void buildPixelEditor(Design d, Design.Heart h) {
		int[][] states = Art.pixelStates(d);
		int bar = 22, sbar = 30;
		int size = Math.min(midW - 20, bottom - top - bar - sbar - 26);
		size = Math.max(64, size / Art.PIX * Art.PIX);
		int ex = midX + (midW - size) / 2, ey = top + bar + 6;
		pixels = root.add(new PixelEditor(states));
		pixels.bounds(ex, ey, size, size);
		pixels.state = pixState;
		pixels.colour = pixColour;
		pixels.tool = pixTool;
		pixels.mirror = pixMirror;
		pixels.onChange = () -> {
			if (pixState > 0) h.painted[pixState] = true;
			else for (int s = 1; s < Art.STATES; s++) if (!h.painted[s]) states[s] = Art.stateFrom(states[0], s);
			Art.writeHeart(d, states);
			commit();
		};
		pixels.onPick = () -> pixColour = pixels.colour;
		// tools
		int tx = midX + 6;
		Object[][] tools = {{Icon.PENCIL, PixelEditor.Tool.PENCIL, "Pencil\nRight click: pick colour"}, {Icon.FILL, PixelEditor.Tool.FILL, "Fill"},
			{Icon.ERASER, PixelEditor.Tool.ERASER, "Eraser"}, {Icon.PICKER, PixelEditor.Tool.PICKER, "Pick colour"}};
		for (Object[] t : tools) {
			PixelEditor.Tool tool = (PixelEditor.Tool) t[1];
			root.add(new Button((Icon) t[0], () -> { pixTool = tool; pixels.tool = tool; }).activeWhen(() -> pixTool == tool).tip((String) t[2])).bounds(tx, top + 2, 20, 18);
			tx += 22;
		}
		root.add(new Button(Icon.MIRROR_X, () -> { pixMirror = !pixMirror; pixels.mirror = pixMirror; }).activeWhen(() -> pixMirror)
			.tip("Mirror\nThe right half follows the left one")).bounds(tx + 4, top + 2, 20, 18);
		root.add(new ColourRow(this, "Colour", () -> pixColour, v -> { pixColour = v; pixels.colour = v; })).bounds(midX + midW - 6 - 110, top + 2, 110, 18);
		// states
		int sy = ey + size + 6;
		int cell = Math.min(40, (midW - 12) / Art.STATES);
		int sx = midX + (midW - cell * Art.STATES) / 2;
		for (int s = 0; s < Art.STATES; s++) {
			int k = s;
			root.add(new StateCell(d, k, () -> pixState == k, () -> {
				pixState = k;
				pixels.state = k;
			})).bounds(sx + s * cell, sy, cell - 2, sbar);
		}
	}

	// ------------------------------------------------------------------ tab: backgrounds

	private void buildBackgrounds() {
		ScrollBox lb = leftBox();
		int y = top + 4;
		putAt(lb, new Header("HUD PANELS"), 4, y, left - 8, 14);
		y += 16;
		List<String[]> list = new ArrayList<>();
		list.add(new String[] {"*", "All panels"});
		list.add(new String[] {"plate", "Hotbar plate"});
		for (PoxPanel.Info i : PoxPanel.declared()) list.add(new String[] {i.id(), i.name()});
		for (String[] e : list) {
			String id = e[0];
			putAt(lb, new Row(e[1], () -> panel.equals(id), () -> panelBg(id) != null, () -> { panel = id; rebuild(); }), 4, y, left - 8, 16);
			y += 17;
		}
		lb.contentH = y - top + 4;

		List<Object> items = new ArrayList<>();
		String name = list.stream().filter(e -> e[0].equals(panel)).map(e -> e[1]).findFirst().orElse(panel);
		items.add(name);
		Design.Bg bg = panelBg(panel);
		items.add(new Choice("Type", BG_TYPE_NAMES, () -> bg == null ? 0 : idx(BG_TYPES, bg.type), v -> {
			Design dd = edit();
			if (v == 0) {
				if (panel.equals("plate")) dd.plate = null;
				else dd.panels.remove(panel);
			} else {
				Design.Bg b = panelBg(panel);
				if (b == null) {
					Design.Bg from = !panel.equals("*") && !panel.equals("plate") ? dd.panels.get("*") : null;
					b = from != null ? from.copy() : new Design.Bg();
					if (panel.equals("plate")) {
						dd.plate = new Design.Plate();
						dd.plate.bg = b;
					} else dd.panels.put(panel, b);
				}
				b.type = BG_TYPES[v];
			}
			commit();
			rebuild();
		}).desc(panel.equals("*") ? "For every HUD panel without its own setting\n(panels of all Pox mods)" : "Design: as the panel looks without a design"));
		if (bg != null) bgEditor(items, bg, false);
		else if (!panel.equals("*") && !panel.equals("plate") && panelBg("*") != null) items.add(new Note("Uses \"All panels\"."));
		if (!panel.equals("plate")) {
			items.add("Title");
			String[] al = panel.equals("*") ? new String[] {"left", "centre", "right"} : new String[] {"", "left", "centre", "right"};
			String[] alN = panel.equals("*") ? new String[] {"Left", "Centre", "Right"} : new String[] {"As all panels", "Left", "Centre", "Right"};
			String pid = panel;
			items.add(new Choice("Title", alN, () -> {
				Design dd = d();
				String t = dd == null || dd.titles == null ? null : dd.titles.get(pid);
				return idx(al, t == null ? (pid.equals("*") ? "left" : "") : t);
			}, v -> {
				Design dd = edit();
				if (al[v].isEmpty() || (pid.equals("*") && al[v].equals("left"))) dd.titles.remove(pid);
				else dd.titles.put(pid, al[v]);
				commit();
			}).desc("Where the panel's title sits: left, centre or right\n(info on the right moves left with a right title)"));
		}
		items.add("Pictures");
		items.add(new Comp[] {new Button("Open folder", () -> open(Design.backgrounds())).withIcon(Icon.FOLDER).tip("Open folder\nPut PNG or GIF pictures here\n(config/poxhud/backgrounds)")});
		layout(rightBox(), items);
	}

	/** Own background of a panel id ("*", "plate" or a PoxPanel id) or null. */
	static Design.Bg panelBg(String id) {
		Design d = d();
		if (d == null) return null;
		if (id.equals("plate")) return d.plate == null ? null : d.plate.bg;
		return d.panels.get(id);
	}

	private void bgEditor(List<Object> items, Design.Bg bg, boolean withType) {
		if (withType) {
			items.add(new Choice("Type", BG_TYPE_NAMES, () -> idx(BG_TYPES, bg.type), v -> { bg.type = BG_TYPES[v]; commit(); rebuild(); }));
		}
		switch (bg.type) {
			case "colour" -> items.add(colour("Colour", () -> bg.color, v -> bg.color = v));
			case "gradient" -> {
				items.add(colour("Top", () -> bg.color, v -> bg.color = v));
				items.add(colour("Bottom", () -> bg.color2, v -> bg.color2 = v));
			}
			case "image" -> {
				List<String> files = Art.backgroundFiles();
				if (files.isEmpty()) items.add(new Note("No pictures yet: put PNG or GIF\nfiles into the backgrounds folder."));
				else {
					String[] names = files.toArray(new String[0]);
					items.add(new Choice("Picture", names, () -> Math.max(0, files.indexOf(bg.image)), v -> { bg.image = names[v]; commit(); }));
					if (!files.contains(bg.image)) { bg.image = names[0]; }
				}
				items.add(new Choice("Fit", FIT_NAMES, () -> idx(FITS, bg.fit), v -> { bg.fit = FITS[v]; commit(); }));
				items.add(colour("Tint", () -> bg.tint, v -> bg.tint = v));
			}
			default -> { }
		}
		if (!"design".equals(bg.type) && !"none".equals(bg.type)) items.add(slider("Opacity", 0, 100, 5, () -> bg.opacity, v -> bg.opacity = (int) Math.round(v), "%"));
		if (!"design".equals(bg.type)) {
			items.add("Frame");
			items.add(new Choice("Style", FRAME_NAMES, () -> Math.max(0, idx(FRAMES, bg.frame)), v -> { bg.frame = FRAMES[v]; commit(); rebuild(); }));
			if (!"none".equals(bg.frame)) items.add(colour("Colour", () -> bg.frameColor, v -> bg.frameColor = v));
			items.add(new Choice("Corners", CORNER_NAMES, () -> idx(CORNERS, bg.corners), v -> { bg.corners = CORNERS[v]; commit(); rebuild(); }));
			if ("round".equals(bg.corners)) items.add(slider("Rounding", 1, 12, 1, () -> bg.radius, v -> bg.radius = (int) Math.round(v), " px"));
		}
	}

	// ------------------------------------------------------------------ tab: windows

	static String winPart = "windows";
	static int winPreview;
	/** Party tab: what a drag in the preview moves (0 tiles, 1 parts) and the part being edited. */
	static int partyDrag = 0;
	static String partyElem = "name";
	/** where the party preview was drawn: origin and scale (for the drag) */
	public static float partyOX, partyOY, partySc = 1;

	static final String[] WIN_PREVIEWS = {"textures/gui/container/generic_54.png", "textures/gui/container/inventory.png", "textures/gui/container/furnace.png"};
	static final String[] WIN_PREVIEW_NAMES = {"Chest", "Inventory", "Furnace"};

	private void buildWindows() {
		ScrollBox lb = leftBox();
		int y = top + 4;
		putAt(lb, new Header("WINDOWS"), 4, y, left - 8, 14);
		y += 16;
		putAt(lb, new Row("Inventory & chests", () -> winPart.equals("windows"), () -> d() != null && d().windows != null, () -> { winPart = "windows"; rebuild(); }), 4, y, left - 8, 16);
		y += 17;
		putAt(lb, new Row("Cobblemon party", () -> winPart.equals("party"), () -> d() != null && d().party != null, () -> { winPart = "party"; rebuild(); }), 4, y, left - 8, 16);
		y += 17;
		lb.contentH = y - top + 4;

		List<Object> items = new ArrayList<>();
		Design d = d();
		if (winPart.equals("party")) {
			items.add("Cobblemon party");
			items.add(new Choice("Look", new String[] {"Design", "Custom"}, () -> d != null && d.party != null ? 1 : 0, v -> {
				Design dd = v == 1 ? edit() : d();
				if (dd != null) dd.party = v == 1 ? new Design.Party() : null;
				commit();
				rebuild();
			}).desc("Tiles, text and bars of the party overlay"));
			if (d != null && d.party != null) {
				Design.Party pa = d.party;
				if (pa.tileOffsets == null || pa.tileOffsets.length < 12) pa.tileOffsets = new float[12];
				if (pa.elems == null) pa.elems = new java.util.LinkedHashMap<>();
				root.add(new PartyStage(this)).bounds(midX + 1, top, midW - 2, bottom - top - 14);
				items.add("Arrangement");
				String[] lays = {"", "staggered", "leader", "column", "row", "grid2", "grid3"};
				items.add(new Choice("Layout", new String[] {"As settings", "Staggered", "First large", "Column", "Row", "2 columns", "3 columns"},
					() -> idx(lays, pa.layout == null ? "" : pa.layout), v -> { pa.layout = lays[v]; commit(); })
					.desc("How the 6 tiles sit; Row: all side by side\nDrag tiles in the preview to move them one by one\n(\"Move HUD\" takes the new size)"));
				items.add(slider("Gap", -10, 20, 0.5, () -> pa.gap, v -> pa.gap = (float) v, " px"));
				items.add(slider("Tile size", 50, 200, 5, () -> pa.tileSize, v -> pa.tileSize = (int) Math.round(v), "%"));
				items.add(new Choice("Drag", new String[] {"Tiles", "Parts"}, () -> partyDrag, v -> { partyDrag = v; rebuild(); })
					.desc("What a drag in the preview moves:\nTiles: one tile\nParts: a part (name, ball, bars ...) in every tile\nEdges and middles snap like in Move HUD\n(Shift: no snapping)"));
				items.add(new Comp[] {new Button("Reset tile places", () -> { pa.tileOffsets = new float[12]; commit(); })});
				items.add("Parts of a tile");
				items.add(new Choice("Part", dev.pox.poxhotbar.party.PartyHud.ELEM_NAMES, () -> Math.max(0, java.util.Arrays.asList(dev.pox.poxhotbar.party.PartyHud.ELEMS).indexOf(partyElem)),
					v -> { partyElem = dev.pox.poxhotbar.party.PartyHud.ELEMS[v]; rebuild(); }).desc("Click a part in the preview to pick it\n(Drag: Parts)"));
				Design.Elem el = pa.elems.computeIfAbsent(partyElem, k -> new Design.Elem());
				boolean portrait = partyElem.equals("portrait");
				items.add(sw("Shown", "Show this part in every tile", () -> !el.hidden, v -> el.hidden = !v));
				if (!portrait) {
					items.add(slider("Left / right", -60, 60, 0.5, () -> el.x, v -> el.x = (float) v, " px"));
					items.add(slider("Up / down", -30, 30, 0.5, () -> el.y, v -> el.y = (float) v, " px"));
					items.add(slider("Size", 20, 300, 5, () -> el.size, v -> el.size = (int) Math.round(v), "%"));
				} else items.add(new Note("The portrait stays in its frame:\nhide it or show a picture there."));
				if (java.util.Set.of("name", "level", "gender", "fainted", "status").contains(partyElem)) {
					items.add(sw("Own colour", "Own colour for this part", () -> el.color != 0, v -> { el.color = v ? 0xFFFFFFFF : 0; rebuild(); }));
					if (el.color != 0) items.add(colour("Colour", () -> el.color, v -> el.color = v == 0 ? 0x01000000 : v));
				}
				items.add(barFile("Picture", d, () -> el.image, v -> el.image = v));
				items.add(new Comp[] {new Button("Open folder", () -> open(d.folder())).withIcon(Icon.FOLDER).tip("Open folder\nPNG or GIF pictures for the parts"),
					new Button("Reset part", () -> { pa.elems.remove(partyElem); commit(); rebuild(); })});
				items.add("Tile");
				items.add(sw("Own colours", "Own tile colours instead of the window colours", () -> pa.ownColours, v -> { pa.ownColours = v; rebuild(); }));
				if (pa.ownColours) {
					items.add(colour("Top", () -> pa.plateTop, v -> pa.plateTop = v));
					items.add(colour("Bottom", () -> pa.plateBottom, v -> pa.plateBottom = v));
					items.add(colour("Rim light", () -> pa.rimLight, v -> pa.rimLight = v));
					items.add(colour("Rim dark", () -> pa.rimDark, v -> pa.rimDark = v));
				}
				items.add(slider("Solid", 0, 100, 5, () -> pa.opacity, v -> pa.opacity = (int) Math.round(v), "%"));
				items.add(sw("Dim the others", "Tiles that are not selected are darker", () -> pa.dimOthers, v -> pa.dimOthers = v));
				if (pa.background == null) {
					pa.background = new Design.Bg();
					pa.background.type = "design";
				}
				items.add("Tile background");
				Design.Bg tb = pa.background;
				String[] tbT = {"design", "colour", "gradient", "image"};
				items.add(new Choice("Background", new String[] {"Style", "Colour", "Gradient", "Picture"}, () -> Math.max(0, idx(tbT, tb.type)), v -> { tb.type = tbT[v]; commit(); rebuild(); })
					.desc("Style: the tile colours above\nColour / Gradient: the tile itself in these colours\nPicture: a picture / GIF in the tile's shape"));
				switch (tb.type) {
					case "colour" -> items.add(colour("Colour", () -> tb.color, v -> tb.color = v));
					case "gradient" -> {
						items.add(colour("Top", () -> tb.color, v -> tb.color = v));
						items.add(colour("Bottom", () -> tb.color2, v -> tb.color2 = v));
					}
					case "image" -> {
						List<String> files = Art.backgroundFiles();
						if (files.isEmpty()) items.add(new Note("No pictures yet: put PNG or GIF\nfiles into the backgrounds folder."));
						else {
							String[] names = files.toArray(new String[0]);
							if (!files.contains(tb.image)) tb.image = names[0];
							items.add(new Choice("Picture", names, () -> Math.max(0, files.indexOf(tb.image)), v -> { tb.image = names[v]; commit(); }));
						}
						items.add(new Choice("Fit", FIT_NAMES, () -> idx(FITS, tb.fit), v -> { tb.fit = FITS[v]; commit(); }));
						items.add(colour("Tint", () -> tb.tint, v -> tb.tint = v));
						items.add(new Comp[] {new Button("Open folder", () -> open(Design.backgrounds())).withIcon(Icon.FOLDER).tip("Open folder\nPNG or GIF backgrounds")});
					}
					default -> { }
				}
				if (!"design".equals(tb.type)) items.add(slider("Opacity", 0, 100, 5, () -> tb.opacity, v -> tb.opacity = (int) Math.round(v), "%"));
				items.add("Text");
				items.add(colour("Name", () -> pa.name, v -> pa.name = v));
				items.add(colour("Level", () -> pa.level, v -> pa.level = v));
				items.add(slider("Name size", 50, 150, 5, () -> pa.nameSize, v -> pa.nameSize = (int) Math.round(v), "%"));
				items.add("Bar colours");
				items.add(colour("HP high", () -> pa.hpHigh, v -> pa.hpHigh = v));
				items.add(colour("HP middle", () -> pa.hpMid, v -> pa.hpMid = v));
				items.add(colour("HP low", () -> pa.hpLow, v -> pa.hpLow = v));
				items.add(colour("XP", () -> pa.xp, v -> pa.xp = v));
				items.add(colour("Track", () -> pa.track, v -> pa.track = v));
				items.add(sw("Own bar shape", "Rounding, pieces, pictures ... for the HP / XP bars", () -> pa.bars != null, v -> {
					if (v) {
						pa.bars = new Design.Bar();
						pa.bars.radius = 1;
					} else pa.bars = null;
					rebuild();
				}));
				if (pa.bars != null) {
					items.add("Bar shape");
					barEditor(items, pa.bars, false);
				}
			}
			items.add(new Note("The layout is in the settings\n(Cobblemon party)."));
		} else {
			items.add("Inventory & chests");
			// 2.13.3 (owner 2026-12-18: "too complicated"): a background for the whole window first, then the item
			// slots; picking either makes the window design own (and switches window styles on) by itself
			Design.Windows w0 = d == null ? null : d.windows;
			String bgType = w0 == null || w0.background == null ? "design" : w0.background.type;
			String[] bgT = {"design", "colour", "gradient", "image"};
			items.add(new Choice("Background", new String[] {"Style", "Colour", "Gradient", "Picture"}, () -> Math.max(0, idx(bgT, bgType)), v -> {
				Design.Windows w = ownWindows();
				if (w.background == null) w.background = windowBg();
				if ("design".equals(w.background.type) && v > 0) {
					// first own background: no frame line, round corners, solid (the older default had a frame)
					Design.Bg fresh = windowBg();
					fresh.color = w.background.color;
					fresh.color2 = w.background.color2;
					fresh.image = w.background.image;
					w.background = fresh;
				}
				w.background.type = bgT[v];
				commit();
				rebuild();
			}).desc("Style: the style's own plate\nColour / Gradient / Picture: replaces the plate\n(rim, slots and texts stay; GIFs move)"));
			if (w0 != null && w0.background != null && !"design".equals(w0.background.type)) {
				Design.Bg bg = w0.background;
				switch (bg.type) {
					case "colour" -> items.add(colour("Colour", () -> bg.color, v -> bg.color = v));
					case "gradient" -> {
						items.add(colour("Top", () -> bg.color, v -> bg.color = v));
						items.add(colour("Bottom", () -> bg.color2, v -> bg.color2 = v));
					}
					default -> {
						List<String> files = Art.backgroundFiles();
						if (files.isEmpty()) items.add(new Note("No pictures yet: put PNG or GIF\nfiles into the backgrounds folder."));
						else {
							String[] names = files.toArray(new String[0]);
							if (!files.contains(bg.image)) bg.image = names[0];
							items.add(new Choice("Picture", names, () -> Math.max(0, files.indexOf(bg.image)), v -> { bg.image = names[v]; commit(); }));
						}
						items.add(new Choice("Fit", FIT_NAMES, () -> idx(FITS, bg.fit), v -> { bg.fit = FITS[v]; commit(); }));
						items.add(colour("Tint", () -> bg.tint, v -> bg.tint = v));
						items.add(new Comp[] {new Button("Open folder", () -> open(Design.backgrounds())).withIcon(Icon.FOLDER).tip("Open folder\nPNG or GIF backgrounds (also used by the panels)")});
					}
				}
				items.add(slider("Opacity", 0, 100, 5, () -> bg.opacity, v -> bg.opacity = (int) Math.round(v), "%"));
				items.add(new Choice("Corners", CORNER_NAMES, () -> idx(CORNERS, bg.corners), v -> { bg.corners = CORNERS[v]; commit(); rebuild(); }));
				if ("round".equals(bg.corners)) items.add(slider("Rounding", 1, 12, 1, () -> bg.radius, v -> bg.radius = (int) Math.round(v), " px"));
			}
			items.add("Item slots");
			items.add(new Choice("Slots", new String[] {"Style", "Like hotbar", "Own"}, () -> w0 == null ? 0 : w0.slots != null ? 2 : w0.ownSlots ? 1 : 0, v -> {
				Design.Windows w = ownWindows();
				w.ownSlots = v == 1;
				Design dd = d();
				w.slots = v == 2 ? (dd != null && dd.slots != null ? copySlots(dd.slots) : new Design.Slots()) : null;
				commit();
				rebuild();
			}).desc("Style: the style's sockets\nLike hotbar: the Slots of the Parts tab\nOwn: shape, colours, border, picture just for windows"));
			if (w0 != null && w0.slots != null) slotEditor(items, d, w0.slots);
			items.add("Window style");
			String[] ids = new String[PoxHud.STYLE_IDS.length + 2], names = new String[ids.length];
			ids[0] = "off"; names[0] = "Off";
			ids[1] = "hotbar"; names[1] = "Same as hotbar";
			for (int k = 0; k < PoxHud.STYLE_IDS.length; k++) {
				ids[k + 2] = PoxHud.STYLE_IDS[k];
				names[k + 2] = PoxHud.STYLES[k];
			}
			items.add(new Choice("Style", names, () -> idx(ids, Config.screenStyle), v -> {
				Config.screenStyle = ids[v];
				Config.save();
				Design.windowsChanged();
			}).desc("Vanilla windows (inventory, chests, furnaces ...)\nin a hotbar style"));
			if (d != null && d.windows != null) {
				Design.Windows w = d.windows;
				if (w.background == null || "design".equals(w.background.type)) {
					items.add("Plate");
					items.add(colour("Top", () -> w.plateTop, v -> w.plateTop = v));
					items.add(colour("Bottom", () -> w.plateBottom, v -> w.plateBottom = v));
					items.add(slider("Opacity", 0, 100, 5, () -> w.opacity, v -> w.opacity = (int) Math.round(v), "%"));
					items.add(sw("Pattern", "Keep the style's pattern on the plate", () -> w.pattern, v -> w.pattern = v));
				}
				items.add("Wells and lists");
				items.add(slider("Opacity", 0, 100, 5, () -> w.darkOpacity, v -> w.darkOpacity = (int) Math.round(v), "%"));
				items.add(sw("Own colour", "Own colour for slot wells, lists and text fields", () -> w.well != 0, v -> { w.well = v ? 0xE0100C1C : 0; rebuild(); }));
				if (w.well != 0) items.add(colour("Colour", () -> w.well, v -> w.well = v == 0 ? 0x01000000 : v));
				items.add("Rim and text");
				items.add(colour("Rim light", () -> w.rimLight, v -> w.rimLight = v));
				items.add(colour("Rim dark", () -> w.rimDark, v -> w.rimDark = v));
				items.add(slider("Rim opacity", 0, 100, 5, () -> w.rimOpacity, v -> w.rimOpacity = (int) Math.round(v), "%"));
				items.add(colour("Labels", () -> w.label, v -> w.label = v));
				items.add(new Comp[] {new Button("Reset windows", () -> { Design dd = edit(); dd.windows = null; commit(); rebuild(); })
					.tip("Reset windows\nBack to the window style's own look")});
			}
			items.add(sw("Emblem", "The style's health symbol on the window rim", () -> Config.screenEmblem, v -> { Config.screenEmblem = v; Config.save(); }));
			items.add("Preview");
			items.add(new Choice("Shows", WIN_PREVIEW_NAMES, () -> winPreview, v -> { winPreview = v; }));
		}
		layout(rightBox(), items);
	}

	/** the design's own window part, made when missing; window styles switched on when they are off */
	private Design.Windows ownWindows() {
		Design dd = edit();
		if (dd.windows == null) dd.windows = new Design.Windows();
		if (Config.screenStyle == null || Config.screenStyle.equals("off")) {
			Config.screenStyle = "hotbar";
			Config.save();
		}
		return dd.windows;
	}

	/** a window background: no frame, round corners, solid */
	static Design.Bg windowBg() {
		Design.Bg b = new Design.Bg();
		b.type = "design";
		b.frame = "none";
		b.corners = "round";
		b.radius = 4;
		b.opacity = 100;
		b.fit = "cover";
		return b;
	}

	private void drawWindow(DrawContext g, int x0, int y0, int w, int h) {
		if (winPart.equals("party")) {
			float[] sz = dev.pox.poxhotbar.party.PartyHud.size();
			float sc = Math.max(0.5f, Math.min(2.5f, Math.min((w - 20) / sz[0], (h - 30) / sz[1])));
			g.getMatrices().push();
			partyOX = x0 + (w - sz[0] * sc) / 2f;
			partyOY = y0 + (h - sz[1] * sc) / 2f;
			partySc = sc;
			g.getMatrices().translate(partyOX, partyOY, 0);
			// depth squeezed: the tiles lift names and badges forward, which put them over the colour window (2.12.3)
			g.getMatrices().scale(sc, sc, 0.01f);
			try {
				dev.pox.poxhotbar.party.PartyHud.preview(g, 0, 0);
			} catch (Throwable ignored) {
			}
			g.getMatrices().pop();
			return;
		}
		if (dev.pox.poxhotbar.skin.ScreenSkins.styleId() == null) {
			Gfx.textCentered(g, "Window style is Off", x0 + w / 2, y0 + h / 2 - 4, Theme.TEXT_MUTED);
			return;
		}
		var id = net.minecraft.util.Identifier.of("minecraft", WIN_PREVIEWS[Math.max(0, Math.min(WIN_PREVIEWS.length - 1, winPreview))]);
		var t = dev.pox.poxhotbar.skin.ScreenSkins.preview(id);
		if (t == null || !t.ready()) {
			Gfx.textCentered(g, "No preview for this window", x0 + w / 2, y0 + h / 2 - 4, Theme.TEXT_MUTED);
			return;
		}
		int k = dev.pox.poxhotbar.skin.ScreenSkins.PREVIEW_K;
		int pw = 176, ph = winPreview == 0 ? 222 : 166;
		float sc = Math.min(1.5f, Math.min((w - 16) / (float) pw, (h - 24) / (float) ph));
		float dw = pw * sc, dh = ph * sc;
		float px = x0 + (w - dw) / 2f, py = y0 + (h - dh) / 2f;
		// the window's own background under it, as in the game (2.13.3)
		Design dw0 = d();
		if (dw0 != null && dw0.windows != null && dw0.windows.background != null && !"design".equals(dw0.windows.background.type)) {
			// in screen px (pictures are cut with a scissor, which does not follow a scaled matrix)
			Skin.fill(g, dw0.windows.background, Math.round(px), Math.round(py), Math.round(dw), Math.round(dh));
		}
		dev.pox.poxhotbar.Tint.draw(g, t, 0xFFFFFFFF, px, py, dw, dh, 0, 0, pw * k, ph * k);
		// 2.12.3 (owner 2026-12-17): the window's texts where the game writes them, in the label colour
		int lc = dev.pox.poxhotbar.skin.ScreenSkins.previewLabel();
		g.getMatrices().push();
		g.getMatrices().translate(px, py, 0);
		g.getMatrices().scale(sc, sc, 1);
		var tr = net.minecraft.client.MinecraftClient.getInstance().textRenderer;
		switch (winPreview) {
			case 0 -> {
				g.drawText(tr, "Large Chest", 8, 6, lc, false);
				g.drawText(tr, "Inventory", 8, ph - 94, lc, false);
			}
			case 1 -> g.drawText(tr, "Crafting", 97, 8, lc, false);
			default -> {
				g.drawText(tr, "Furnace", (pw - tr.getWidth("Furnace")) / 2, 6, lc, false);
				g.drawText(tr, "Inventory", 8, ph - 94, lc, false);
			}
		}
		g.getMatrices().pop();
	}

	// ------------------------------------------------------------------ tab: my designs

	private void buildDesigns() {
		ScrollBox mid = root.add(new ScrollBox());
		mid.bounds(0, top, width - right, bottom - top);
		midKey = "M" + tab;
		mid.scrollTo(SCROLLS.getOrDefault(midKey, 0.0));
		midNow = mid;
		int pad = 8, y = top + 6;
		int cw = Math.max(90, Math.min(130, (width - right - 2 * pad) / 3 - 4));
		int cols = Math.max(1, (width - right - 2 * pad + 4) / (cw + 4));
		putAt(mid, new Header("MY DESIGNS"), pad, y, width - right - 2 * pad, 14);
		y += 16;
		List<Design> own = Design.all();
		if (pick == null) pick = Config.customDesign.isEmpty() ? "std:" + Config.style : "own:" + Config.customDesign;
		int i = 0;
		for (Design d : own) {
			String key = "own:" + d.slug;
			putAt(mid, new Card(d.name, "based on " + styleName(d.base), d.base, d, () -> pick.equals(key), () -> key.equals("own:" + Config.customDesign),
				() -> { pick = key; rebuild(); }), pad + (i % cols) * (cw + 4), y + (i / cols) * 40, cw, 36);
			i++;
		}
		putAt(mid, new NewCard(() -> openPopup(Dialogs.prompt(this, "New design", "Name", "My design", "Create", name -> {
			if (name.isBlank()) return;
			Design d = Design.create(name.trim(), styleId());
			Design.use(d);
			pick = "own:" + d.slug;
			rebuild();
		}))), pad + (i % cols) * (cw + 4), y + (i / cols) * 40, cw, 36);
		i++;
		y += ((i + cols - 1) / cols) * 40 + 6;
		putAt(mid, new Header("STANDARD DESIGNS"), pad, y, width - right - 2 * pad, 14);
		y += 16;
		for (int k = 0; k < PoxHud.STYLES.length; k++) {
			String key = "std:" + k;
			int kk = k;
			putAt(mid, new Card(PoxHud.STYLES[k], "standard", PoxHud.STYLE_IDS[k], null, () -> pick.equals(key),
				() -> Config.customDesign.isEmpty() && Config.style == kk, () -> { pick = key; rebuild(); }),
				pad + (k % cols) * (cw + 4), y + (k / cols) * 40, cw, 36);
		}
		y += ((PoxHud.STYLES.length + cols - 1) / cols) * 40;
		mid.contentH = y - top + 6;

		List<Object> items = new ArrayList<>();
		if (pick.startsWith("own:")) {
			Design d = Design.bySlug(pick.substring(4));
			if (d == null) {
				pick = "std:" + Config.style;
				items.add(new Note("This design is gone."));
			} else {
				items.add(d.name);
				items.add(new Note("Based on " + styleName(d.base) + "\n" + d.changedParts() + " parts changed"));
				items.add(new Comp[] {new Button("Use this design", () -> { Design.use(d); rebuild(); }).style(Button.Style.ACCENT)
					.enabledWhen(() -> !d.slug.equals(Config.customDesign))});
				items.add(new Comp[] {
					new Button("Duplicate", () -> { Design c = d.duplicate(); pick = "own:" + c.slug; Design.refresh(); rebuild(); }).withIcon(Icon.COPY).tip("Duplicate\nA copy to change"),
					new Button("Rename", () -> openPopup(Dialogs.prompt(this, "Rename design", "Name", d.name, "Rename", n -> {
						if (n.isBlank()) return;
						d.name = n.trim();
						d.save();
						Design.refresh();
						rebuild();
					}))).withIcon(Icon.EDIT).tip("Rename")});
				items.add(new Comp[] {
					new Button("Export", () -> {
						try {
							Path out = d.export();
							open(out.getParent());
							openPopup(Dialogs.message("Exported", "Saved as " + out.getFileName() + " in\nconfig/poxhud/designs/export.\nGive it to a friend: they drop it into\nconfig/poxhud/designs."));
						} catch (Exception e) {
							openPopup(Dialogs.message("Export failed", String.valueOf(e.getMessage()), true));
						}
					}).withIcon(Icon.UPLOAD).tip("Export\nOne .poxdesign file to share"),
					new Button("Import", this::importDesigns).withIcon(Icon.DOWNLOAD).tip("Import\nOpens the designs folder: drop a\n.poxdesign file there, then Reload")});
				items.add(new Comp[] {new Button("Delete design", () -> openPopup(Dialogs.confirm("Delete design?", "\"" + d.name + "\" and its pictures are deleted.",
					"This cannot be undone.", "Delete", () -> {
						d.delete();
						pick = "std:" + Config.style;
						rebuild();
					}))).style(Button.Style.DANGER).withIcon(Icon.TRASH)});
			}
		} else {
			int k = Math.max(0, Math.min(PoxHud.STYLES.length - 1, Integer.parseInt(pick.substring(4))));
			items.add(PoxHud.STYLES[k]);
			items.add(new Note("Standard design: it never\nchanges. \"Customize\" makes\nyour own copy of it."));
			items.add(new Comp[] {new Button("Use this design", () -> { Design.useStandard(k); rebuild(); }).style(Button.Style.ACCENT)
				.enabledWhen(() -> !(Config.customDesign.isEmpty() && Config.style == k))});
			items.add(new Comp[] {new Button("Customize", () -> {
				Design d = Design.create("My " + PoxHud.STYLES[k], PoxHud.STYLE_IDS[k]);
				Design.use(d);
				pick = "own:" + d.slug;
				tab = 0;
				rebuild();
			}).withIcon(Icon.BRUSH).tip("Customize\nYour own copy of this design")});
			items.add(new Comp[] {new Button("Import", this::importDesigns).withIcon(Icon.DOWNLOAD).tip("Import\nOpens the designs folder: drop a\n.poxdesign file there, then Reload")});
		}
		items.add(new Comp[] {new Button("Reload", () -> { Design.refresh(); Art.changed(); rebuild(); }).withIcon(Icon.RESET).tip("Reload\nRead the designs folder again")});
		layout(rightBox(), items);
	}

	void importDesigns() {
		open(Design.root());
		openPopup(Dialogs.message("Import", "Drop .poxdesign files (or design folders)\ninto config/poxhud/designs, then press\nReload. They show up under My designs."));
	}

	static void open(Path dir) {
		try {
			Files.createDirectories(dir);
			Util.getOperatingSystem().open(dir.toFile());
		} catch (Exception ignored) {
		}
	}

	// ------------------------------------------------------------------ inspector helpers

	private ColourRow colour(String label, IntSupplier get, IntConsumer set) {
		ColourRow row = new ColourRow(this, label, get, v -> {
			set.accept(v);
			Art.changed();
			liveDirty = true;
			commitLater = true;
		});
		BENCH_ROWS.add(row);
		return row;
	}

	private static final List<ColourRow> BENCH_ROWS = new java.util.ArrayList<>();

	/** Test bench: scrolls the settings list down, builds the lists again (as any change does) and gives both places. */
	public static double[] benchScrollKeep(double notches) {
		if (!(net.minecraft.client.MinecraftClient.getInstance().currentScreen instanceof DesignerScreen ds) || ds.rightNow == null) return null;
		ScrollBox b = ds.rightNow;
		b.scroll(b.x + 4, b.y + 4, -notches);
		double before = b.scrollPos();
		ds.rebuild();
		ScrollBox n = ds.rightNow;
		double after = n == null ? -1 : n.scrollPos();
		return new double[] {before, after};
	}

	/** Test bench: chooses a part in the Parts tab. */
	public static void partForBench(String p) {
		part = p;
	}

	/**
	 * Test bench: drags the chosen bar (handle 0) or a handle of its own curve (1, 2) in the preview by dx, dy screen
	 * px; returns {x, y, curve...} of the bar afterwards, null when it could not be grabbed.
	 */
	public static float[] benchBarDrag(int handle, float dx, float dy) {
		if (!(net.minecraft.client.MinecraftClient.getInstance().currentScreen instanceof DesignerScreen ds)) return null;
		BarStage st = null;
		for (Comp c : ds.root.children) if (c instanceof BarStage b) st = b;
		Design.Bar b = st == null ? null : st.bar();
		CustomDraw.BarGeom q = b == null ? null : CustomDraw.GEOM.get(b);
		if (q == null) return null;
		double mx, my;
		float[] h = BarStage.handles(q, b);
		if (handle > 0) {
			if (h == null) return null;
			mx = h[(handle - 1) * 2];
			my = h[(handle - 1) * 2 + 1];
		} else {
			int i = q.pts.length / 4 * 2;
			float[] p = BarStage.screen(q, b, q.pts[i], q.pts[i + 1]);
			mx = p[0];
			my = p[1];
		}
		if (!st.click(mx, my, 0)) return null;
		for (int i = 1; i <= 4; i++) st.drag(mx + dx * i / 4f, my + dy * i / 4f, 0, dx / 4f, dy / 4f);
		st.release(mx + dx, my + dy, 0);
		float[] c = b.curve == null ? new float[4] : b.curve;
		return new float[] {b.x, b.y, c[0], c[1], c[2], c[3]};
	}

	/** Test bench: drags in the party preview from the middle of a tile (Drag: Tiles) by dx, dy screen px in steps. */
	public static float[] benchPartyDrag(int tile, float dx, float dy) {
		if (!(net.minecraft.client.MinecraftClient.getInstance().currentScreen instanceof DesignerScreen ds)) return null;
		PartyStage st = null;
		for (Comp c : ds.root.children) if (c instanceof PartyStage p) st = p;
		Design d = d();
		if (st == null || d == null || d.party == null) return null;
		partyDrag = 0;
		float[] p = dev.pox.poxhotbar.party.PartyHud.layout()[tile];
		double mx = partyOX + (p[0] + dev.pox.poxhotbar.skin.PartyArt.W * p[2] / 2f) * partySc;
		double my = partyOY + (p[1] + dev.pox.poxhotbar.skin.PartyArt.H * p[2] / 2f) * partySc;
		st.click(mx, my, 0);
		for (int i = 1; i <= 4; i++) st.drag(mx + dx * i / 4f, my + dy * i / 4f, 0, dx / 4f, dy / 4f);
		float[] out = {d.party.tileOffsets[2 * tile], d.party.tileOffsets[2 * tile + 1]};
		st.release(mx + dx, my + dy, 0);
		return out;
	}

	/** Test bench: opens the colour window of the n-th colour row shown and turns its hue (live change, window placement). */
	public static void benchColour(int n, float hue) {
		if (!(net.minecraft.client.MinecraftClient.getInstance().currentScreen instanceof DesignerScreen ds)) return;
		List<ColourRow> shown = new java.util.ArrayList<>();
		for (ColourRow c : BENCH_ROWS) if (c.screen == ds && c.w > 0 && c.y > 20 && c.y < ds.height - 20) shown.add(c);
		if (shown.size() <= n) return;
		ColourRow c = shown.get(n);
		if (ds.popups.isEmpty()) c.click(c.x + 2, c.y + 2, 0);
		if (!ds.popups.isEmpty() && ds.popups.get(ds.popups.size() - 1) instanceof ColourRow.Window w) {
			w.hue = hue;
			w.sat = 80;
			w.val = 90;
			w.apply();
		}
	}

	/**
	 * 2.12.3 (owner 2026-12-17: colours should change live): HUD shapes were already made again at once, but window
	 * pictures, the party tiles and their previews only on saving (closing the colour window). Now they are made again
	 * while the colour or slider moves, at most every 100 ms.
	 */
	private boolean liveDirty;
	private long liveAt;

	private void liveRefresh() {
		if (!liveDirty) return;
		long now = System.currentTimeMillis();
		if (now - liveAt < 100) return;
		liveAt = now;
		liveDirty = false;
		Design.windowsChanged();
	}

	/** Colour windows change live; saved when the window closes or the next action happens. */
	private boolean commitLater;

	@Override
	public void closePopup(dev.pox.poxhotbar.ui.Popup p) {
		super.closePopup(p);
		if (commitLater) {
			commitLater = false;
			commit();
		}
	}

	private Slider slider(String label, double min, double max, double step, java.util.function.DoubleSupplier get, java.util.function.DoubleConsumer set, String unit) {
		Slider s = new Slider(label, min, max, step, get, v -> {
			set.accept(v);
			Art.changed();
			liveDirty = true;
		}).fmt(v -> (step < 1 ? String.format(java.util.Locale.ROOT, "%.1f", v) : String.valueOf((int) Math.round(v))) + unit);
		s.onRelease = this::commit;
		return s;
	}

	private Switch sw(String label, String desc, BooleanSupplier get, Consumer<Boolean> set) {
		return new Switch(label, get, v -> {
			set.accept(v);
			commit();
		}).desc(desc);
	}

	private Choice fileChoice(String label, Design d, Supplier<String> get, Consumer<String> set) {
		List<String> files = new ArrayList<>();
		try {
			Files.createDirectories(d.folder());
			try (var s = Files.list(d.folder())) {
				for (Path p : s.toList()) {
					String n = p.getFileName().toString();
					if (Art.isPicture(n) && !n.equals("heart.png")) files.add(n);
				}
			}
		} catch (Exception ignored) {
		}
		files.sort(String.CASE_INSENSITIVE_ORDER);
		if (files.isEmpty()) files.add("(none: open the folder)");
		String[] names = files.toArray(new String[0]);
		if (!files.contains(get.get()) && !names[0].startsWith("(")) set.accept(names[0]);
		return new Choice(label, names, () -> Math.max(0, files.indexOf(get.get())), v -> {
			if (!names[v].startsWith("(")) {
				set.accept(names[v]);
				commit();
			}
		}).desc("PNG or GIF in the design's folder");
	}

	/** Puts a component into a scroll box at its place (the box remembers the place given before put). */
	static <T extends Comp> T putAt(ScrollBox box, T c, int x, int y, int w, int h) {
		c.bounds(x, y, w, h);
		return box.put(c);
	}

	/** Picture choice for a bar: "None" or a PNG / GIF from the design folder. */
	private Choice barFile(String label, Design d, Supplier<String> get, Consumer<String> set) {
		List<String> files = new ArrayList<>();
		files.add("None");
		try {
			Files.createDirectories(d.folder());
			try (var s = Files.list(d.folder())) {
				List<String> found = new ArrayList<>();
				for (Path p : s.toList()) {
					String n = p.getFileName().toString();
					if (Art.isPicture(n) && !n.equals("heart.png")) found.add(n);
				}
				found.sort(String.CASE_INSENSITIVE_ORDER);
				files.addAll(found);
			}
		} catch (Exception ignored) {
		}
		String[] names = files.toArray(new String[0]);
		return new Choice(label, names, () -> {
			String v = get.get();
			return v == null || v.isEmpty() ? 0 : Math.max(0, files.indexOf(v));
		}, v -> {
			set.accept(v == 0 ? "" : names[v]);
			commit();
			rebuild();
		}).desc("PNG or GIF in the design's folder\n(Open folder below)");
	}

	static int idx(String[] values, String v) {
		for (int i = 0; i < values.length; i++) if (values[i].equals(v)) return i;
		return 0;
	}

	/** Same layout as the settings screen: CAPS headers, rows, sliders, button rows. */
	private void layout(ScrollBox box, List<Object> items) {
		int x = width - right + 4, w = right - 8, y = top + 4;
		boolean first = true;
		for (Object o : items) {
			if (o instanceof String s) {
				if (!first) y += 4;
				putAt(box, new Header(s.toUpperCase()), x, y, w, 14);
				y += 16;
			} else if (o instanceof Slider sl) {
				box.put(sl.bounds(x + 2, y + 1, w - 2, 16));
				y += 19;
			} else if (o instanceof Comp[] row) {
				int bw = (w - 4 * (row.length - 1)) / row.length;
				for (int i = 0; i < row.length; i++) box.put(row[i].bounds(x + i * (bw + 4), y + 1, bw, 18));
				y += 22;
			} else if (o instanceof Note n) {
				int lines = n.text.split("\n").length;
				box.put(n.bounds(x, y, w, lines * 10 + 4));
				y += lines * 10 + 6;
			} else if (o instanceof OptionGrid og) {
				int rows = (og.values.length + og.cols - 1) / og.cols;
				box.put(og.bounds(x, y, w, rows * 30));
				y += rows * 30 + 4;
			} else if (o instanceof Comp c) {
				box.put(c.bounds(x, y, w, 18));
				y += 18;
			}
			first = false;
		}
		box.contentH = y - top + 6;
	}

	// ------------------------------------------------------------------ drawing

	@Override
	protected void paintBackground(DrawContext g) {
		Gfx.fill(g, 0, 0, width, height, Theme.BG);
		Gfx.fill(g, 0, 24 + 19, width, 1, Theme.PANEL_BORDER);
		if (tab != 4) Gfx.fill(g, 0, top, left, bottom - top, Theme.PANEL);
		Gfx.fill(g, width - right, top, right, bottom - top, Theme.PANEL);
		if (tab != 4) Gfx.fill(g, left - 1, top, 1, bottom - top, Theme.PANEL_BORDER);
		Gfx.fill(g, width - right, top, 1, bottom - top, Theme.PANEL_BORDER);
		Gfx.fill(g, 0, bottom, width, 1, Theme.PANEL_BORDER);
		Gfx.fill(g, 0, bottom + 1, width, height - bottom - 1, Theme.PANEL);
		if (tab == 0 || tab == 2 || tab == 3 || (tab == 1 && pixels == null)) drawStage(g);
	}

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		liveRefresh();
		Design d = d();
		String chip = d == null ? "Design: " + styleName(styleId()) + " (standard)" : "Design: " + d.name + " · based on " + styleName(d.base);
		int cx = 8 + Gfx.width("PoxHud") + Gfx.width("HUD Designer") + 40;
		int maxW = width - cx - 8 - 50 - 4 - 48 - 8;
		if (maxW > 40) Gfx.text(g, Gfx.trim(chip, maxW), cx, 8, Theme.TEXT_DIM);
		String st = d == null ? "Changes make your own copy of the standard design" : "Saved · config/poxhud/designs/" + d.slug;
		Gfx.text(g, Gfx.trim("Changes show live in the game behind this window", width / 2 - 8), 6, bottom + 3, Theme.TEXT_MUTED);
		Gfx.textRight(g, Gfx.trim(st, width / 2 - 8), width - 6, bottom + 3, d == null ? Theme.TEXT_MUTED : Theme.GOOD);
		if (tab == 2 && !Config.customDesign.isEmpty() && d != null && !d.base.equals(Config.activeStyleId()))
			Gfx.textCentered(g, "Another style is drawn here now (style by place)", midX + midW / 2, top + 4, Theme.CONFLICT);
	}

	/** The middle preview: backdrop, the hotbar (Parts, Heart) or sample panels (Backgrounds). */
	private void drawStage(DrawContext g) {
		int x0 = midX + 1, y0 = top, w = midW - 2, h = bottom - top;
		int bg = switch (backdrop) {
			case 1 -> 0xFF6E9FCF;
			case 2 -> 0xFF3A1414;
			default -> 0xFF1A1C20;
		};
		Gfx.fill(g, x0, y0, w, h, bg);
		for (int gx = x0; gx < x0 + w; gx += 16) Gfx.fill(g, gx, y0, 1, h, 0x0AFFFFFF);
		for (int gy = y0; gy < y0 + h; gy += 16) Gfx.fill(g, x0, gy, w, 1, 0x0AFFFFFF);
		if (backdrop == 1) Gfx.fill(g, x0, y0 + h * 2 / 3, w, h - h * 2 / 3, 0xFF5A8A3A);
		Gfx.text(g, "Backdrop: " + BACKDROPS[backdrop] + "  (click)", x0 + 6, y0 + h - 12, 0x99FFFFFF);
		g.enableScissor(x0, y0, x0 + w, y0 + h);
		try {
			if (tab == 2 && !panel.equals("plate")) drawPanels(g, x0, y0, w, h);
			else if (tab == 3) drawWindow(g, x0, y0, w, h);
			else drawHotbar(g, x0, y0, w, h);
		} finally {
			g.disableScissor();
		}
	}

	private void drawHotbar(DrawContext g, int x0, int y0, int w, int h) {
		if (client == null || client.player == null) {
			Gfx.textCentered(g, "Join a world to see the preview", x0 + w / 2, y0 + h / 2, Theme.TEXT_MUTED);
			return;
		}
		float zoom = Math.min(2.5f, Math.max(0.5f, (w - 16) / 300f));
		int cx = x0 + w / 2, b = y0 + h / 2 + 40;
		g.getMatrices().push();
		g.getMatrices().translate(cx, b, 0);
		g.getMatrices().scale(zoom, zoom, 1);
		g.getMatrices().translate(-cx, -b, 0);
		// 2.17.0: the bars note where they land (dragging them and their curve handles)
		CustomDraw.GEOM.clear();
		CustomDraw.RECORD = tab == 0;
		try {
			PoxHud.draw(g, client.player, cx, b, true);
		} finally {
			CustomDraw.RECORD = false;
		}
		g.getMatrices().pop();
	}

	private void drawPanels(DrawContext g, int x0, int y0, int w, int h) {
		List<String[]> show = new ArrayList<>();
		if (panel.equals("*")) {
			for (PoxPanel.Info i : PoxPanel.declared()) {
				show.add(new String[] {i.id(), i.name()});
				if (show.size() >= 4) break;
			}
			if (show.isEmpty()) show.add(new String[] {"*", "Panel"});
		} else {
			String name = panel;
			for (PoxPanel.Info i : PoxPanel.declared()) if (i.id().equals(panel)) name = i.name();
			show.add(new String[] {panel, name});
		}
		int pw = Math.min(150, (w - 30) / 2), ph = 60;
		for (int i = 0; i < show.size(); i++) {
			int px = x0 + 10 + (i % 2) * (pw + 10), py = y0 + 24 + (i / 2) * (ph + 10);
			Design.Bg bg = panelBg(show.get(i)[0]);
			if (bg == null) bg = panelBg("*");
			if (bg == null || !Skin.fill(g, bg, px, py, pw, ph)) Gfx.box(g, px, py, pw, ph, PoxPanel.BG, PoxPanel.BORDER);
			String tt = Gfx.trim(show.get(i)[1], pw - 12);
			int ta = Design.titleAlign(show.get(i)[0]);
			Gfx.text(g, tt, ta == 1 ? px + (pw - Gfx.width(tt)) / 2 : ta == 2 ? px + pw - 6 - Gfx.width(tt) : px + 6, py + 5, Theme.WHITE);
			Gfx.fill(g, px + 6, py + 15, pw - 12, 1, 0x33FFFFFF);
			String[][] rows = {{"Rounds", "28"}, {"Catches", "24"}, {"Eggs hatched", "8"}};
			for (int r = 0; r < rows.length; r++) {
				Gfx.text(g, rows[r][0], px + 6, py + 20 + r * 11, Theme.TEXT);
				Gfx.textRight(g, rows[r][1], px + pw - 6, py + 20 + r * 11, Theme.TEXT);
			}
		}
	}

	@Override
	protected boolean onEmptyClick(double mx, double my, int button) {
		if (mx >= midX && mx < midX + midW && my >= top && my < bottom && tab != 4 && pixels == null) {
			backdrop = (backdrop + 1) % BACKDROPS.length;
			return true;
		}
		return super.onEmptyClick(mx, my, button);
	}

	@Override
	public void close() {
		Config.save();
		if (client != null) client.setScreen(parent);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	// ------------------------------------------------------------------ small components

	/**
	 * The party preview as a place to drag in (2.13.0): Tiles moves one tile (its own offset), Parts moves the part under
	 * the mouse in every tile. The picked one gets a frame.
	 */
	static class PartyStage extends Comp {
		final DesignerScreen ds;
		int dragTile = -1;
		String dragElem;
		boolean moved;
		/** place without snapping while dragging (tile offset or part move) */
		float rawX, rawY;
		/** snap guides in screen coordinates (NaN = none) */
		float guideX = Float.NaN, guideY = Float.NaN;

		PartyStage(DesignerScreen ds) {
			this.ds = ds;
		}

		Design.Party pa() {
			Design d = d();
			return d == null ? null : d.party;
		}

		/** tile under the mouse and the point in its coordinates */
		float[] hit(double mx, double my) {
			float[][] lay = dev.pox.poxhotbar.party.PartyHud.layout();
			for (int i = lay.length - 1; i >= 0; i--) {
				float tx = (float) ((mx - partyOX) / partySc - lay[i][0]) / lay[i][2];
				float ty = (float) ((my - partyOY) / partySc - lay[i][1]) / lay[i][2];
				if (tx >= 0 && ty >= 0 && tx <= dev.pox.poxhotbar.skin.PartyArt.W && ty <= dev.pox.poxhotbar.skin.PartyArt.H) return new float[] {i, tx, ty};
			}
			return null;
		}

		/** the smallest part whose (moved, sized) box holds the point */
		String elemAt(float tx, float ty) {
			Design.Party pa = pa();
			String best = null;
			float bestA = Float.MAX_VALUE;
			for (int i = 0; i < dev.pox.poxhotbar.party.PartyHud.ELEMS.length; i++) {
				String k = dev.pox.poxhotbar.party.PartyHud.ELEMS[i];
				float[] b = box(pa, k, i);
				if (tx >= b[0] && ty >= b[1] && tx <= b[0] + b[2] && ty <= b[1] + b[3] && b[2] * b[3] < bestA) {
					bestA = b[2] * b[3];
					best = k;
				}
			}
			return best;
		}

		static float[] box(Design.Party pa, String k, int i) {
			float[] b = dev.pox.poxhotbar.party.PartyHud.ELEM_BOX[i];
			Design.Elem e = pa == null || pa.elems == null ? null : pa.elems.get(k);
			if (e == null) return b.clone();
			float s = Math.max(20, Math.min(400, e.size)) / 100f, cx = b[0] + b[2] / 2f + e.x, cy = b[1] + b[3] / 2f + e.y;
			return new float[] {cx - b[2] * s / 2f, cy - b[3] * s / 2f, b[2] * s, b[3] * s};
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0 || pa() == null) return false;
			float[] h = hit(mx, my);
			if (h == null) return false;
			moved = false;
			if (partyDrag == 0) {
				dragTile = (int) h[0];
				dragElem = null;
				rawX = pa().tileOffsets[2 * dragTile];
				rawY = pa().tileOffsets[2 * dragTile + 1];
			} else {
				String k = elemAt(h[1], h[2]);
				if (k == null) return false;
				dragElem = k;
				dragTile = (int) h[0];
				Design.Elem e0 = pa().elems.get(k);
				rawX = e0 == null ? 0 : e0.x;
				rawY = e0 == null ? 0 : e0.y;
				if (!k.equals(partyElem)) {
					partyElem = k;
					ds.rebuild();
				}
			}
			return true;
		}

		@Override
		public void drag(double mx, double my, int button, double dx, double dy) {
			Design.Party pa = pa();
			if (pa == null || dragTile < 0) return;
			float[][] lay = dev.pox.poxhotbar.party.PartyHud.layout();
			// 2.13.1 (owner 2026-12-17: "snap like Move HUD"): edges and middles snap to the other tiles / parts and
			// the tile's edges and middle; Shift or Move HUD's "Snap: Off" turns it off
			boolean snap = HudLayoutSnap.on() && !net.minecraft.client.gui.screen.Screen.hasShiftDown();
			guideX = guideY = Float.NaN;
			if (dragElem == null) {
				rawX += (float) dx / partySc;
				rawY += (float) dy / partySc;
				pa.tileOffsets[2 * dragTile] = rawX;
				pa.tileOffsets[2 * dragTile + 1] = rawY;
				if (snap) {
					lay = dev.pox.poxhotbar.party.PartyHud.layout();
					float W = dev.pox.poxhotbar.skin.PartyArt.W, H = dev.pox.poxhotbar.skin.PartyArt.H;
					float[] me = lay[dragTile];
					java.util.List<Float> xs = new java.util.ArrayList<>(), ys = new java.util.ArrayList<>();
					for (int i = 0; i < lay.length; i++) {
						if (i == dragTile) continue;
						float[] o = lay[i];
						xs.add(o[0]); xs.add(o[0] + W * o[2]); xs.add(o[0] + W * o[2] / 2f);
						ys.add(o[1]); ys.add(o[1] + H * o[2]); ys.add(o[1] + H * o[2] / 2f);
					}
					float lim = 4f / partySc;
					float[] cx = best(xs, new float[] {me[0], me[0] + W * me[2], me[0] + W * me[2] / 2f}, lim);
					float[] cy = best(ys, new float[] {me[1], me[1] + H * me[2], me[1] + H * me[2] / 2f}, lim);
					pa.tileOffsets[2 * dragTile] = rawX + cx[0];
					pa.tileOffsets[2 * dragTile + 1] = rawY + cy[0];
					// guides where the tile snapped (layout space -> screen, after the layout moved)
					float[][] l2 = dev.pox.poxhotbar.party.PartyHud.layout();
					float sx = l2[dragTile][0] - me[0] - cx[0], sy = l2[dragTile][1] - me[1] - cy[0];
					if (!Float.isNaN(cx[1])) guideX = partyOX + (cx[1] + sx) * partySc;
					if (!Float.isNaN(cy[1])) guideY = partyOY + (cy[1] + sy) * partySc;
				}
			} else {
				if (dragElem.equals("portrait")) return;
				Design.Elem e = pa.elems.computeIfAbsent(dragElem, k -> new Design.Elem());
				float k = partySc * lay[dragTile][2];
				rawX += (float) dx / k;
				rawY += (float) dy / k;
				e.x = rawX;
				e.y = rawY;
				if (snap) {
					int idx = java.util.Arrays.asList(dev.pox.poxhotbar.party.PartyHud.ELEMS).indexOf(dragElem);
					float W = dev.pox.poxhotbar.skin.PartyArt.W, H = dev.pox.poxhotbar.skin.PartyArt.H;
					java.util.List<Float> xs = new java.util.ArrayList<>(java.util.List.of(0f, W, W / 2f));
					java.util.List<Float> ys = new java.util.ArrayList<>(java.util.List.of(0f, H, H / 2f));
					for (int i = 0; i < dev.pox.poxhotbar.party.PartyHud.ELEMS.length; i++) {
						String o = dev.pox.poxhotbar.party.PartyHud.ELEMS[i];
						if (o.equals(dragElem)) continue;
						Design.Elem oe = pa.elems.get(o);
						if (oe != null && oe.hidden) continue;
						float[] b = box(pa, o, i);
						xs.add(b[0]); xs.add(b[0] + b[2]); xs.add(b[0] + b[2] / 2f);
						ys.add(b[1]); ys.add(b[1] + b[3]); ys.add(b[1] + b[3] / 2f);
					}
					float[] b = box(pa, dragElem, idx);
					float lim = 3f / k;
					float[] cx = best(xs, new float[] {b[0], b[0] + b[2], b[0] + b[2] / 2f}, lim);
					float[] cy = best(ys, new float[] {b[1], b[1] + b[3], b[1] + b[3] / 2f}, lim);
					e.x = rawX + cx[0];
					e.y = rawY + cy[0];
					float[] p = lay[dragTile];
					if (!Float.isNaN(cx[1])) guideX = partyOX + (p[0] + cx[1] * p[2]) * partySc;
					if (!Float.isNaN(cy[1])) guideY = partyOY + (p[1] + cy[1] * p[2]) * partySc;
				}
			}
			moved = true;
			ds.liveDirty = true;
		}

		/** best correction (and the line snapped to, NaN = none) moving any of mine onto any target within lim */
		static float[] best(java.util.List<Float> targets, float[] mine, float lim) {
			float bd = lim + 1, corr = 0, line = Float.NaN;
			for (float t : targets) for (float m : mine) {
				float d = Math.abs(t - m);
				if (d < bd) {
					bd = d;
					corr = t - m;
					line = t;
				}
			}
			return bd <= lim ? new float[] {corr, line} : new float[] {0, Float.NaN};
		}

		@Override
		public void release(double mx, double my, int button) {
			if (moved) ds.commit();
			moved = false;
			dragTile = -1;
			guideX = guideY = Float.NaN;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Design.Party pa = pa();
			if (pa == null) return;
			float[][] lay = dev.pox.poxhotbar.party.PartyHud.layout();
			if (dragTile >= 0) {
				if (!Float.isNaN(guideX)) Gfx.fill(g, Math.round(guideX), y, 1, h, 0xCC000000 | (Theme.ACCENT & 0xFFFFFF));
				if (!Float.isNaN(guideY)) Gfx.fill(g, x, Math.round(guideY), w, 1, 0xCC000000 | (Theme.ACCENT & 0xFFFFFF));
			}
			if (partyDrag == 0) {
				float[] h = over(mx, my) ? hit(mx, my) : null;
				if (h != null) {
					float[] p = lay[(int) h[0]];
					Gfx.outline(g, Math.round(partyOX + p[0] * partySc), Math.round(partyOY + p[1] * partySc),
						Math.round(dev.pox.poxhotbar.skin.PartyArt.W * p[2] * partySc), Math.round(dev.pox.poxhotbar.skin.PartyArt.H * p[2] * partySc), Theme.ACCENT);
				}
				return;
			}
			int idx = java.util.Arrays.asList(dev.pox.poxhotbar.party.PartyHud.ELEMS).indexOf(partyElem);
			if (idx < 0) return;
			float[] b = box(pa, partyElem, idx);
			for (float[] p : lay) {
				float k = partySc * p[2];
				int x = Math.round(partyOX + (p[0] + b[0] * p[2]) * partySc), y = Math.round(partyOY + (p[1] + b[1] * p[2]) * partySc);
				Gfx.outline(g, x - 1, y - 1, Math.round(b[2] * k) + 2, Math.round(b[3] * k) + 2, Theme.ACCENT);
			}
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	/**
	 * 2.17.0 (owner 2027-01-02): the chosen bar in the hotbar preview - drag it to move it, drag the round handles of an
	 * own curve to bend it. Shift moves in finer steps.
	 */
	static class BarStage extends Comp {
		final DesignerScreen ds;
		/** -1 none, 0 the bar, 1 / 2 the curve handles */
		int drag = -1;
		boolean moved;

		BarStage(DesignerScreen ds) {
			this.ds = ds;
		}

		Design.Bar bar() {
			Design d = d();
			return d == null ? null : DesignerScreen.bar(d, part);
		}

		static float[] screen(CustomDraw.BarGeom q, Design.Bar b, float lx, float ly) {
			float[] p = CustomDraw.moved(b, q.mid, q.cy, lx, ly);
			org.joml.Vector4f v = new org.joml.Vector4f(p[0], p[1], 0, 1).mul(q.m);
			return new float[] {v.x, v.y};
		}

		/** handle points of an own curve in screen px: {h1x, h1y, h2x, h2y, s0x, s0y, e0x, e0y} */
		static float[] handles(CustomDraw.BarGeom q, Design.Bar b) {
			if (q.ctrl == null || !"curve".equals(b.path)) return null;
			float[] c = q.ctrl;
			float[] h1 = screen(q, b, c[2], c[3]), h2 = screen(q, b, c[4], c[5]), s0 = screen(q, b, c[0], c[1]), e0 = screen(q, b, c[6], c[7]);
			return new float[] {h1[0], h1[1], h2[0], h2[1], s0[0], s0[1], e0[0], e0[1]};
		}

		boolean nearBar(CustomDraw.BarGeom q, Design.Bar b, double mx, double my) {
			float lim = Math.max(4f, q.h * q.m.m00() / 2f + 3);
			float[] prev = null;
			for (int i = 0; i + 1 < q.pts.length; i += 2) {
				float[] p = screen(q, b, q.pts[i], q.pts[i + 1]);
				if (prev != null && dist(mx, my, prev, p) <= lim) return true;
				prev = p;
			}
			return false;
		}

		static double dist(double mx, double my, float[] a, float[] b) {
			double dx = b[0] - a[0], dy = b[1] - a[1], l = dx * dx + dy * dy;
			double t = l <= 0 ? 0 : Math.max(0, Math.min(1, ((mx - a[0]) * dx + (my - a[1]) * dy) / l));
			return Math.hypot(mx - (a[0] + t * dx), my - (a[1] + t * dy));
		}

		@Override
		public boolean click(double mx, double my, int button) {
			Design.Bar b = bar();
			CustomDraw.BarGeom q = b == null ? null : CustomDraw.GEOM.get(b);
			if (button != 0 || q == null) return false;
			float[] h = handles(q, b);
			moved = false;
			if (h != null && Math.hypot(mx - h[0], my - h[1]) <= 5) drag = 1;
			else if (h != null && Math.hypot(mx - h[2], my - h[3]) <= 5) drag = 2;
			else if (nearBar(q, b, mx, my)) drag = 0;
			else return false;
			return true;
		}

		@Override
		public void drag(double mx, double my, int button, double dx, double dy) {
			Design.Bar b = bar();
			CustomDraw.BarGeom q = b == null ? null : CustomDraw.GEOM.get(b);
			if (b == null || q == null || drag < 0) return;
			float k = Math.max(0.05f, q.m.m00());
			if (net.minecraft.client.gui.screen.Screen.hasShiftDown()) k *= 4;
			float lx = (float) dx / k, ly = (float) dy / k;
			if (drag == 0) {
				b.x += lx;
				b.y += ly;
			} else {
				// the handle moves in the bar's own (turned) coordinates
				double a = Math.toRadians(-b.angle);
				float rx = (float) (lx * Math.cos(a) - ly * Math.sin(a)), ry = (float) (lx * Math.sin(a) + ly * Math.cos(a));
				if (b.curve == null || b.curve.length < 4) b.curve = new float[] {24, -10, -24, -10};
				else b.curve = b.curve.clone();
				int o = drag == 1 ? 0 : 2;
				b.curve[o] += rx;
				b.curve[o + 1] += ry;
			}
			moved = true;
			Art.changed();
		}

		@Override
		public void release(double mx, double my, int button) {
			Design.Bar b = bar();
			if (moved && b != null) {
				b.x = Math.round(b.x * 2) / 2f;
				b.y = Math.round(b.y * 2) / 2f;
				ds.commit();
				ds.rebuild();
			}
			moved = false;
			drag = -1;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Design.Bar b = bar();
			CustomDraw.BarGeom q = b == null ? null : CustomDraw.GEOM.get(b);
			if (q == null) return;
			boolean hot = drag >= 0 || (over(mx, my) && nearBar(q, b, mx, my));
			float[] h = handles(q, b);
			if (hot || h != null) {
				// the line the bar follows
				float[] prev = null;
				for (int i = 0; i + 1 < q.pts.length; i += 2) {
					float[] p = screen(q, b, q.pts[i], q.pts[i + 1]);
					if (prev != null) line(g, prev[0], prev[1], p[0], p[1], hot ? 0xCC000000 | (Theme.ACCENT & 0xFFFFFF) : 0x66FFFFFF);
					prev = p;
				}
			}
			if (h != null) {
				line(g, h[4], h[5], h[0], h[1], 0xAAFFFFFF);
				line(g, h[6], h[7], h[2], h[3], 0xAAFFFFFF);
				for (int i = 0; i < 4; i += 2) {
					boolean on = drag == 1 + i / 2 || Math.hypot(mx - h[i], my - h[i + 1]) <= 5;
					CustomDraw.round(g, h[i] - 3, h[i + 1] - 3, 6, 6, 3, on ? Theme.WHITE : Theme.ACCENT, on ? Theme.WHITE : Theme.ACCENT);
				}
			}
		}

		/** 1 px line in screen px. */
		static void line(DrawContext g, float x0, float y0, float x1, float y1, int c) {
			float dx = x1 - x0, dy = y1 - y0, l = (float) Math.hypot(dx, dy);
			if (l < 0.01f) return;
			float nx = -dy / l * 0.5f, ny = dx / l * 0.5f;
			dev.pox.poxhotbar.Tint.colorQuads(g, new float[] {x0 + nx, y0 + ny, x0 - nx, y0 - ny, x1 - nx, y1 - ny, x1 + nx, y1 + ny}, new int[] {c, c, c, c}, 1);
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	/** Move HUD's "Snap" setting, shared with the designer's party preview. */
	static final class HudLayoutSnap {
		static boolean on() {
			try {
				return dev.pox.poxhotbar.editor.HudLayout.get().snap;
			} catch (Throwable t) {
				return true;
			}
		}
	}

	static class Header extends Comp {
		final String text;

		Header(String text) {
			this.text = text;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.header(g, text, x, y + 3, w);
		}
	}

	static class Note extends Comp {
		final String text;

		Note(String text) {
			this.text = text;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			String[] l = text.split("\n");
			for (int i = 0; i < l.length; i++) Gfx.text(g, Gfx.trim(l[i], w - 8), x + 4, y + 2 + i * 10, Theme.TEXT_MUTED);
		}
	}

	/** List row: name and DESIGN / CUSTOM tag. */
	static class Row extends Comp {
		final String label;
		final BooleanSupplier on, own;
		final Runnable action;

		Row(String label, BooleanSupplier on, BooleanSupplier own, Runnable action) {
			this.label = label;
			this.on = on;
			this.own = own;
			this.action = action;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean sel = on.getAsBoolean(), hover = over(mx, my);
			if (sel) Gfx.box(g, x, y, w, h, Theme.SELECTED, Theme.ACCENT);
			else if (hover) Gfx.fill(g, x, y, w, h, Theme.ROW_HOVER);
			boolean c = own.getAsBoolean();
			Gfx.fill(g, x + 4, y + 5, 6, 6, c ? Theme.GOOD : Theme.PANEL_BORDER);
			String tag = c ? "CUSTOM" : "";
			int tw = tag.isEmpty() ? 0 : Gfx.width(tag) / 2 + 4;
			Gfx.text(g, Gfx.trim(label, w - 18 - tw), x + 14, y + 4, sel ? Theme.WHITE : Theme.TEXT);
			if (!tag.isEmpty()) {
				g.getMatrices().push();
				g.getMatrices().translate(x + w - tw, y + 6, 0);
				g.getMatrices().scale(0.5f, 0.5f, 1);
				Gfx.text(g, tag, 0, 0, Theme.GOOD);
				g.getMatrices().pop();
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			action.run();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	interface CellDrawer {
		void draw(DrawContext g, int index, float cx, float cy);
	}

	/** Grid of options with a picture each (slot shapes, heart shapes). */
	static class OptionGrid extends Comp {
		final String[] values, names;
		final int cols;
		final IntSupplier get;
		final IntConsumer set;
		final CellDrawer drawer;

		OptionGrid(String[] values, String[] names, int cols, IntSupplier get, IntConsumer set, CellDrawer drawer) {
			this.values = values;
			this.names = names;
			this.cols = cols;
			this.get = get;
			this.set = set;
			this.drawer = drawer;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int cw = (w - 2 * (cols - 1)) / cols, ch = 28;
			for (int i = 0; i < values.length; i++) {
				int cx = x + (i % cols) * (cw + 2), cy = y + (i / cols) * (ch + 2);
				boolean on = get.getAsInt() == i, hover = mx >= cx && mx < cx + cw && my >= cy && my < cy + ch;
				Gfx.box(g, cx, cy, cw, ch, on ? Theme.SELECTED : Theme.INPUT_BG, on ? Theme.ACCENT : hover ? Theme.TEXT_DIM : Theme.PANEL_BORDER);
				drawer.draw(g, i, cx + cw / 2f, cy + 10);
				g.getMatrices().push();
				g.getMatrices().translate(cx + cw / 2f, cy + 20, 0);
				g.getMatrices().scale(0.5f, 0.5f, 1);
				String n = names[i];
				Gfx.text(g, n, -Gfx.width(n) / 2, 0, on ? Theme.WHITE : Theme.TEXT_DIM);
				g.getMatrices().pop();
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			int cw = (w - 2 * (cols - 1)) / cols, ch = 28;
			int c = (int) ((mx - x) / (cw + 2)), r = (int) ((my - y) / (ch + 2));
			int i = r * cols + c;
			if (c < 0 || c >= cols || i < 0 || i >= values.length) return false;
			set.accept(i);
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	/** One heart state under the pixel editor. */
	static class StateCell extends Comp {
		final Design d;
		final int state;
		final BooleanSupplier on;
		final Runnable action;

		StateCell(Design d, int state, BooleanSupplier on, Runnable action) {
			this.d = d;
			this.state = state;
			this.on = on;
			this.action = action;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean sel = on.getAsBoolean();
			Gfx.box(g, x, y, w, h, sel ? Theme.SELECTED : Theme.INPUT_BG, sel ? Theme.ACCENT : over(mx, my) ? Theme.TEXT_DIM : Theme.PANEL_BORDER);
			var t = Art.pixelHeart(d);
			dev.pox.poxhotbar.Tint.draw(g, t, 0xFFFFFFFF, x + w / 2f - 8, y + 2, 16, 16, state * Art.PIX, 0, Art.PIX, Art.PIX);
			g.getMatrices().push();
			g.getMatrices().translate(x + w / 2f, y + h - 7, 0);
			g.getMatrices().scale(0.5f, 0.5f, 1);
			String n = Art.STATE_NAMES[state];
			boolean painted = state == 0 || (d.heart != null && d.heart.painted != null && d.heart.painted[state]);
			Gfx.text(g, n, -Gfx.width(n) / 2, 0, painted ? Theme.WHITE : Theme.TEXT_MUTED);
			g.getMatrices().pop();
		}

		@Override
		public boolean click(double mx, double my, int button) {
			action.run();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	/** Design card in "My designs": the base style's plate small, name, line below. */
	static class Card extends Comp {
		final String name, sub, base;
		final Design d;
		final BooleanSupplier on, used;
		final Runnable action;

		Card(String name, String sub, String base, Design d, BooleanSupplier on, BooleanSupplier used, Runnable action) {
			this.name = name;
			this.sub = sub;
			this.base = base;
			this.d = d;
			this.on = on;
			this.used = used;
			this.action = action;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean sel = on.getAsBoolean();
			Gfx.box(g, x, y, w, h, sel ? Theme.SELECTED : Theme.PANEL, sel ? Theme.ACCENT : over(mx, my) ? Theme.TEXT_DIM : Theme.PANEL_BORDER);
			// small picture of the plate
			int px = x + 4, py = y + 3, pw = w - 8, ph = 14;
			g.enableScissor(px, py, px + pw, py + ph);
			try {
				boolean drawn = false;
				if (d != null && d.plate != null && d.plate.bg != null) drawn = Skin.fill(g, d.plate.bg, px, py, pw, ph);
				if (!drawn) {
					ArtStyle st = null;
					for (int k = 0; k < ArtStyle.IDS.length; k++) if (ArtStyle.IDS[k].equals(base)) st = ArtStyle.get(k);
					if (st != null) {
						float s = pw / 300f;
						g.getMatrices().push();
						g.getMatrices().translate(px + pw / 2f, py + ph / 2f + 28 * s, 0);
						g.getMatrices().scale(s, s, 1);
						st.drawBase(g, 0, 0, true, 0xFFFFFFFF);
						g.getMatrices().pop();
					} else Gfx.box(g, px, py, pw, ph, base.equals("minimal") ? 0x66000000 : Theme.PANEL_LIGHT, Theme.PANEL_BORDER);
				}
			} finally {
				g.disableScissor();
			}
			Gfx.text(g, Gfx.trim(name, w - 8), x + 4, y + 19, Theme.WHITE);
			g.getMatrices().push();
			g.getMatrices().translate(x + 4, y + 28, 0);
			g.getMatrices().scale(0.5f, 0.5f, 1);
			Gfx.text(g, used.getAsBoolean() ? "IN USE" : sub.toUpperCase(), 0, 0, used.getAsBoolean() ? Theme.GOOD : Theme.TEXT_MUTED);
			g.getMatrices().pop();
		}

		@Override
		public boolean click(double mx, double my, int button) {
			action.run();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	static class NewCard extends Comp {
		final Runnable action;

		NewCard(Runnable action) {
			this.action = action;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int c = over(mx, my) ? Theme.TEXT : Theme.PANEL_BORDER;
			for (int i = 0; i < w; i += 4) {
				Gfx.fill(g, x + i, y, 2, 1, c);
				Gfx.fill(g, x + i, y + h - 1, 2, 1, c);
			}
			for (int i = 0; i < h; i += 4) {
				Gfx.fill(g, x, y + i, 1, 2, c);
				Gfx.fill(g, x + w - 1, y + i, 1, 2, c);
			}
			Gfx.icon(g, Icon.PLUS, x + w / 2 - 5, y + 7, 10, Theme.TEXT, Theme.ACCENT);
			Gfx.textCentered(g, "New design", x + w / 2, y + 21, Theme.TEXT_DIM);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			action.run();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	/** Small outline of a heart shape for the shape grid. */
	static final class DynTex2 {
		static void heartIcon(DrawContext g, String shape, float cx, float cy) {
			var t = Art.heartShape(shape);
			int n = t.height();
			float s = 14f / Art.HEART * n / Art.K;
			dev.pox.poxhotbar.Tint.draw(g, t, Theme.TEXT, cx - s / 2f, cy - s / 2f, s, s, n, 0, n, n);
		}
	}
}
