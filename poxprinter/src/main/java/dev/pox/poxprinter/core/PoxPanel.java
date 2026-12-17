package dev.pox.poxprinter.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One look for the info panels of all Pox mods: same background, border, rounded
 * corners, line height and padding; the height is always a multiple of {@link #UNIT}, the width a multiple of
 * {@link #UNIT} the player can change (in a HUD editor, e.g. "Move HUD"), and every row with an id can be switched
 * off by the player. Panels that touch each other (one below / beside the other) are joined: the corners on the
 * shared edge become square and the shared edge has one border line.
 *
 * <pre>
 *   // once, at start: the rows the player may switch off
 *   PoxPanel.declare("mymod:status", "My status", PoxPanel.row("speed", "Speed"), PoxPanel.row("target", "Target"));
 *   // every frame, inside PoxHud.draw(...)
 *   PoxPanel.Builder p = PoxPanel.begin("mymod:status", 160);
 *   p.header("MY MOD", "on");
 *   p.row("speed", "Speed", "4.3 m/s");
 *   p.draw(ctx, x, y);   // x / y: top left (use p.width() for right-aligned places)
 * </pre>
 *
 * Settings live in config/poxmods/panels.json. Call on the client (render) thread. API rule: only additions.
 */
public final class PoxPanel {
	private PoxPanel() {}

	/** Grid step for width and height (GUI pixels). */
	public static final int UNIT = 10;
	public static final int DEFAULT_WIDTH = 160, MIN_WIDTH = 60, MAX_WIDTH = 400;
	/** Line height of a normal row. */
	public static final int LINE = 10;
	/** Inner padding left / right and top / bottom. */
	public static final int PAD_X = 6, PAD_Y = 5;
	public static final int RADIUS = 3;

	// PoxUI colours
	public static final int BG = 0xE017191D, BORDER = 0xFF30343B, TEXT = 0xFFE6E8EB, TEXT_DIM = 0xFFA3A9B2,
		TEXT_MUTED = 0xFF6B717B, ACCENT = 0xFF3B82F6, GOOD = 0xFF34D399, WARN = 0xFFF59E0B, DANGER = 0xFFEF4444,
		WHITE = 0xFFFFFFFF, TRACK = 0xFF1F2227;

	/** A row the player can switch off. */
	public record RowInfo(String id, String label) {}

	public static RowInfo row(String id, String label) {
		return new RowInfo(id, label);
	}

	/** A declared panel: element id, name, its optional rows. */
	public record Info(String id, String name, List<RowInfo> rows) {}

	/** Declared panels as {id, name, rows as {id, label}}, shared by every Pox mod's copy of this class. */
	private static final Map<String, Object[]> DECLARED = Share.get("poxmods:panel/declared/v1", () -> Collections.synchronizedMap(new LinkedHashMap<>()));

	@SuppressWarnings("unchecked")
	private static Info toInfo(Object[] o) {
		if (o == null) return null;
		List<RowInfo> rows = new ArrayList<>();
		for (String[] r : (List<String[]>) o[2]) rows.add(new RowInfo(r[0], r[1]));
		return new Info((String) o[0], (String) o[1], rows);
	}

	/** Tells HUD editors which rows of this panel can be switched off (call once, e.g. in the client initializer). */
	public static void declare(String id, String name, RowInfo... rows) {
		List<String[]> r = new ArrayList<>();
		for (RowInfo ri : rows) r.add(new String[] {ri.id(), ri.label()});
		DECLARED.put(id, new Object[] {id, name, r});
	}

	public static Info info(String id) {
		return toInfo(DECLARED.get(id));
	}

	/** True when the HUD element with this id is (or was declared as) a Pox panel. */
	public static boolean isPanel(String id) {
		return DECLARED.containsKey(id) || RECTS.containsKey(id);
	}

	public static List<Info> declared() {
		List<Info> l = new ArrayList<>();
		for (Object[] o : List.copyOf(DECLARED.values())) l.add(toInfo(o));
		return l;
	}

	// ------------------------------------------------------------------ settings (width, hidden rows)

	/** Per panel {Integer width (0 = the mod's default), List of hidden rows}, shared by every Pox mod's copy. */
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Map<String, Object[]> SETTINGS = Share.get("poxmods:panel/settings/v1", PoxPanel::load);

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxmods").resolve("panels.json");
	}

	private static Map<String, Object[]> load() {
		Map<String, Object[]> m = new java.util.concurrent.ConcurrentHashMap<>();
		Path f = file();
		if (Files.isRegularFile(f)) {
			try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
				com.google.gson.JsonObject o = GSON.fromJson(r, com.google.gson.JsonObject.class);
				if (o != null) for (String id : o.keySet()) {
					com.google.gson.JsonObject p = o.getAsJsonObject(id);
					List<String> hidden = new java.util.concurrent.CopyOnWriteArrayList<>();
					if (p.has("hidden")) for (var h : p.getAsJsonArray("hidden")) hidden.add(h.getAsString());
					m.put(id, new Object[] {p.has("w") ? p.get("w").getAsInt() : 0, hidden});
				}
			} catch (Exception ignored) {
			}
		}
		return m;
	}

	@SuppressWarnings("unchecked")
	private static void save() {
		try {
			com.google.gson.JsonObject o = new com.google.gson.JsonObject();
			for (Map.Entry<String, Object[]> e : SETTINGS.entrySet()) {
				com.google.gson.JsonObject p = new com.google.gson.JsonObject();
				p.addProperty("w", (Integer) e.getValue()[0]);
				com.google.gson.JsonArray h = new com.google.gson.JsonArray();
				for (String s : (List<String>) e.getValue()[1]) h.add(s);
				p.add("hidden", h);
				o.add(e.getKey(), p);
			}
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(o), StandardCharsets.UTF_8);
		} catch (Exception ignored) {
		}
	}

	private static Object[] make(String id) {
		return SETTINGS.computeIfAbsent(id, k -> new Object[] {0, new java.util.concurrent.CopyOnWriteArrayList<String>()});
	}

	private static int snap(int w) {
		w = Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, w));
		return Math.round(w / (float) UNIT) * UNIT;
	}

	/** Width of the panel: the player's choice, else the mod's default (both on the grid). */
	public static int width(String id, int defaultWidth) {
		Object[] s = SETTINGS.get(id);
		int w = s == null ? 0 : (Integer) s[0];
		return snap(w > 0 ? w : defaultWidth);
	}

	/** True when the player chose a width (else the mod's default is used). */
	public static boolean hasWidth(String id) {
		Object[] s = SETTINGS.get(id);
		return s != null && (Integer) s[0] > 0;
	}

	/** Sets the width (0 = back to the mod's default). */
	public static void setWidth(String id, int w) {
		make(id)[0] = w <= 0 ? 0 : snap(w);
		save();
	}

	@SuppressWarnings("unchecked")
	public static boolean rowShown(String id, String row) {
		Object[] s = SETTINGS.get(id);
		return s == null || row == null || !((List<String>) s[1]).contains(row);
	}

	@SuppressWarnings("unchecked")
	public static void setRowShown(String id, String row, boolean shown) {
		List<String> hidden = (List<String>) make(id)[1];
		hidden.remove(row);
		if (!shown) hidden.add(row);
		save();
	}

	/** Width and rows back to the mod's defaults. */
	public static void reset(String id) {
		if (SETTINGS.remove(id) != null) save();
	}

	// ------------------------------------------------------------------ joining touching panels

	/** Screen rectangles (GUI pixels) of the panels drawn lately: x0, y0, x1, y1. */
	private static final Map<String, float[]> RECTS = Share.get("poxmods:panel/rects/v1", LinkedHashMap::new);
	private static final Map<String, Long> DRAWN_AT = Share.get("poxmods:panel/drawn_at/v1", LinkedHashMap::new);

	private static void forgetOld(long now) {
		// panels not drawn for a moment (switched off, hidden) no longer join
		DRAWN_AT.entrySet().removeIf(e -> {
			boolean old = now - e.getValue() > 300;
			if (old) RECTS.remove(e.getKey());
			return old;
		});
	}

	private static final Map<String, Integer> LAST_WIDTH = Share.get("poxmods:panel/last_width/v1", LinkedHashMap::new);

	/**
	 * Width the panel was last drawn with in its own units (before any scaling by the mod or a HUD editor), -1 when
	 * not drawn yet. Editors change the width from this value.
	 */
	public static int lastWidth(String id) {
		Integer w = LAST_WIDTH.get(id);
		return w == null ? -1 : w;
	}

	/** Where the panel was drawn last (screen GUI pixels {x, y, w, h}) or null. */
	public static float[] lastRect(String id) {
		float[] r = RECTS.get(id);
		return r == null ? null : new float[] {r[0], r[1], r[2] - r[0], r[3] - r[1]};
	}

	private static final float TOL = 1.01f;

	/**
	 * Parts of the edges of {@code me} covered by another panel, in screen pixels: {top, right, bottom, left}, each
	 * a list of {from, to} along that edge.
	 */
	private static List<List<float[]>> joins(String id, float[] me) {
		List<List<float[]>> out = new ArrayList<>();
		for (int i = 0; i < 4; i++) out.add(new ArrayList<>());
		for (Map.Entry<String, float[]> e : RECTS.entrySet()) {
			if (e.getKey().equals(id)) continue;
			float[] o = e.getValue();
			// above / below: horizontal overlap
			float hx0 = Math.max(me[0], o[0]), hx1 = Math.min(me[2], o[2]);
			if (hx1 - hx0 > 2) {
				if (Math.abs(o[3] - me[1]) <= TOL) out.get(0).add(new float[] {hx0, hx1});
				if (Math.abs(o[1] - me[3]) <= TOL) out.get(2).add(new float[] {hx0, hx1});
			}
			float vy0 = Math.max(me[1], o[1]), vy1 = Math.min(me[3], o[3]);
			if (vy1 - vy0 > 2) {
				if (Math.abs(o[0] - me[2]) <= TOL) out.get(1).add(new float[] {vy0, vy1});
				if (Math.abs(o[2] - me[0]) <= TOL) out.get(3).add(new float[] {vy0, vy1});
			}
		}
		return out;
	}

	private static boolean covers(List<float[]> spans, float at) {
		for (float[] s : spans) if (at >= s[0] - TOL && at <= s[1] + TOL) return true;
		return false;
	}

	// ------------------------------------------------------------------ drawing

	public static Builder begin(String id, int defaultWidth) {
		return new Builder(id, width(id, defaultWidth));
	}

	/** Draws something in a row: context, left x, top y, inner width. */
	public interface Painter {
		void paint(DrawContext g, int x, int y, int w);
	}

	private record Line(int h, Painter p) {}

	public static final class Builder {
		private final String id;
		private final int w;
		private final List<Line> lines = new ArrayList<>();
		private int accent;

		Builder(String id, int w) {
			this.id = id;
			this.w = w;
		}

		/** Panel width (on the grid). */
		public int width() {
			return w;
		}

		/** Inner width (without padding). */
		public int inner() {
			return w - 2 * PAD_X;
		}

		/** True when the row is not switched off (null = always shown); use it to skip work for hidden rows. */
		public boolean shown(String row) {
			return rowShown(id, row);
		}

		/** A thin coloured line on top of the panel (the mod's colour), 0 = none. */
		public Builder accent(int argb) {
			this.accent = argb;
			return this;
		}

		/** Height of everything added so far, rounded up to the grid. */
		public int height() {
			int h = 2 * PAD_Y;
			for (Line l : lines) h += l.h;
			return (int) Math.ceil(h / (float) UNIT) * UNIT;
		}

		public boolean isEmpty() {
			return lines.isEmpty();
		}

		/** Any row (null id: always shown). */
		public Builder custom(String row, int height, Painter p) {
			if (shown(row)) lines.add(new Line(height, p));
			return this;
		}

		/**
		 * Title row: muted caps on the left, small info on the right. As the panel's first row it is its title and
		 * follows {@link #titleAlign} (API 35): centred, or on the right with the info moved to the left.
		 */
		public Builder header(String left, String right) {
			boolean title = lines.isEmpty();
			String pid = id;
			return custom(null, LINE + 1, (g, x, y, iw) -> {
				String r = right == null ? "" : right;
				int rw = r.isEmpty() ? 0 : font().getWidth(r) + 6;
				String l = trim(left, iw - rw);
				int align = title ? titleAlign(pid) : TITLE_LEFT;
				if (align == TITLE_RIGHT) {
					g.drawText(font(), l, x + iw - font().getWidth(l), y, TEXT_MUTED, false);
					if (!r.isEmpty()) g.drawText(font(), r, x, y, TEXT_MUTED, false);
					return;
				}
				int lx = align == TITLE_CENTRE ? x + (iw - font().getWidth(l)) / 2 : x;
				g.drawText(font(), l, lx, y, TEXT_MUTED, false);
				if (!r.isEmpty()) g.drawText(font(), r, x + iw - font().getWidth(r), y, TEXT_MUTED, false);
			});
		}

		public Builder text(String row, String text, int color) {
			return custom(row, LINE, (g, x, y, iw) -> g.drawText(font(), trim(text, iw), x, y, color, false));
		}

		public Builder row(String row, String left, String right) {
			return row(row, left, right, TEXT_DIM, TEXT);
		}

		/** Label left, value right. */
		public Builder row(String row, String left, String right, int leftColor, int rightColor) {
			return custom(row, LINE, (g, x, y, iw) -> {
				String r = right == null ? "" : right;
				int rw = r.isEmpty() ? 0 : font().getWidth(r) + 6;
				g.drawText(font(), trim(left, iw - rw), x, y, leftColor, false);
				if (!r.isEmpty()) g.drawText(font(), trim(r, iw), x + iw - Math.min(iw, font().getWidth(r)), y, rightColor, false);
			});
		}

		/** Row with a small item icon in front. */
		public Builder item(String row, ItemStack icon, String left, String right, int leftColor, int rightColor) {
			return custom(row, LINE, (g, x, y, iw) -> {
				if (icon != null && !icon.isEmpty()) {
					g.getMatrices().push();
					g.getMatrices().translate(x, y - 1, 0);
					g.getMatrices().scale(0.5f, 0.5f, 1f);
					g.drawItem(icon, 0, 0);
					g.getMatrices().pop();
				}
				String r = right == null ? "" : right;
				int rw = r.isEmpty() ? 0 : font().getWidth(r) + 6;
				g.drawText(font(), trim(left, iw - 10 - rw), x + 10, y, leftColor, false);
				if (!r.isEmpty()) g.drawText(font(), r, x + iw - font().getWidth(r), y, rightColor, false);
			});
		}

		/** Progress bar 0..1. */
		public Builder bar(String row, float fraction, int color) {
			return custom(row, 6, (g, x, y, iw) -> {
				g.fill(x, y, x + iw, y + 4, TRACK);
				int fw = Math.round(iw * Math.max(0, Math.min(1, fraction)));
				if (fw > 0) g.fill(x, y, x + fw, y + 4, color);
			});
		}

		/** Small gap between groups of rows. */
		public Builder gap() {
			lines.add(new Line(4, (g, x, y, iw) -> {}));
			return this;
		}

		/** Thin line between groups. */
		public Builder separator() {
			lines.add(new Line(5, (g, x, y, iw) -> g.fill(x, y + 2, x + iw, y + 3, BORDER)));
			return this;
		}

		/** Draws the panel with its top left at x / y (current matrix); returns its height. */
		public int draw(DrawContext g, int x, int y) {
			int h = height();
			frame(g, id, x, y, w, h, accent);
			int ly = y + PAD_Y + 1;
			for (Line l : lines) {
				l.p.paint(g, x + PAD_X, ly, w - 2 * PAD_X);
				ly += l.h;
			}
			return h;
		}
	}

	/** Height on the grid for content of the given height (padding included). */
	public static int gridHeight(int contentHeight) {
		return (int) Math.ceil((contentHeight + 2 * PAD_Y) / (float) UNIT) * UNIT;
	}

	/**
	 * Only the panel background (for mods that draw their content themselves): rounded corners, joined to touching
	 * panels, remembered for the joins of the others. Use {@link #width(String, int)} and {@link #gridHeight(int)}
	 * for w / h so it fits the grid. accent: thin line on top (0 = none).
	 */
	/**
	 * Draws a panel's background in another look (e.g. a HUD design the player made). Corner flags: true = this
	 * corner is free (not joined to a touching panel). Return true when drawn: then the PoxUI background and border
	 * are left out. (API 2026-12-16)
	 */
	public interface Skin {
		boolean draw(DrawContext g, String id, int x, int y, int w, int h, boolean tl, boolean tr, boolean br, boolean bl);
	}

	private static final Object[] SKIN = Share.get("poxmods:panel/skin/v1", () -> new Object[1]);

	/** Sets the look of every panel's background (null: PoxUI). One mod sets it: the HUD that owns the layout. */
	public static void setSkin(Skin s) {
		SKIN[0] = s == null ? null : (java.util.function.Function<Object[], Object>) a -> s.draw((DrawContext) a[0], (String) a[1], (Integer) a[2], (Integer) a[3], (Integer) a[4], (Integer) a[5], (Boolean) a[6], (Boolean) a[7], (Boolean) a[8], (Boolean) a[9]);
	}

	/** Where a panel's title sits (API 35): left (default), centre, right. */
	public static final int TITLE_LEFT = 0, TITLE_CENTRE = 1, TITLE_RIGHT = 2;

	private static final Object[] TITLE_ALIGN = Share.get("poxmods:panel/title/v1", () -> new Object[1]);

	/** Sets the title place for every panel id (null: left). One mod sets it: the HUD that owns the layout. (API 35) */
	public static void setTitleAlign(java.util.function.ToIntFunction<String> f) {
		TITLE_ALIGN[0] = f;
	}

	/** Title place of a panel: {@link #TITLE_LEFT}, {@link #TITLE_CENTRE} or {@link #TITLE_RIGHT}. (API 35) */
	public static int titleAlign(String id) {
		@SuppressWarnings("unchecked") var f = (java.util.function.ToIntFunction<String>) TITLE_ALIGN[0];
		if (f == null) return TITLE_LEFT;
		try {
			return Math.max(TITLE_LEFT, Math.min(TITLE_RIGHT, f.applyAsInt(id)));
		} catch (Throwable t) {
			return TITLE_LEFT;
		}
	}

	/**
	 * x where a title (icon + text, width w) starts in a panel's title row from left to right, by its title place.
	 * Panels that draw their own title row use it; info on the right moves to the left when the title is on the right
	 * ({@link #titleAlign} == {@link #TITLE_RIGHT}). (API 35)
	 */
	public static int titleX(String id, int left, int right, int w) {
		return switch (titleAlign(id)) {
			case TITLE_CENTRE -> left + (right - left - w) / 2;
			case TITLE_RIGHT -> right - w;
			default -> left;
		};
	}

	public static void frame(DrawContext g, String id, int x, int y, int w, int h, int accent) {
		long now = System.currentTimeMillis();
		forgetOld(now);
		// where it lands on screen (translate / scale of the current matrix, e.g. a HUD editor's move)
		Matrix4f m = g.getMatrices().peek().getPositionMatrix();
		Vector4f a = m.transform(new Vector4f(x, y, 0, 1)), b = m.transform(new Vector4f(x + w, y + h, 0, 1));
		float[] me = {Math.min(a.x, b.x), Math.min(a.y, b.y), Math.max(a.x, b.x), Math.max(a.y, b.y)};
		float sx = (me[2] - me[0]) / Math.max(1, w), sy = (me[3] - me[1]) / Math.max(1, h);
		List<List<float[]>> j = joins(id, me);
		RECTS.put(id, me);
		DRAWN_AT.put(id, now);
		LAST_WIDTH.put(id, w);
		// corner square when its point lies on a neighbour's edge
		boolean tl = covers(j.get(0), me[0]) || covers(j.get(3), me[1]);
		boolean tr = covers(j.get(0), me[2]) || covers(j.get(1), me[1]);
		boolean br = covers(j.get(2), me[2]) || covers(j.get(1), me[3]);
		boolean bl = covers(j.get(2), me[0]) || covers(j.get(3), me[3]);
		Object sk = SKIN[0];
		if (sk instanceof java.util.function.Function<?, ?> fn) {
			boolean drawn = false;
			try {
				@SuppressWarnings("unchecked") java.util.function.Function<Object[], Object> f = (java.util.function.Function<Object[], Object>) fn;
				drawn = Boolean.TRUE.equals(f.apply(new Object[] {g, id, x, y, w, h, !tl, !tr, !br, !bl}));
			} catch (Throwable ignored) {
			}
			if (drawn) {
				if (accent != 0 && j.get(0).isEmpty()) g.fill(x + (tl ? 1 : RADIUS), y, x + w - (tr ? 1 : RADIUS), y + 1, accent);
				return;
			}
		}
		box(g, x, y, w, h, tl, tr, br, bl);
		// border; the top / left border is left out where a panel above / on the left draws its own
		edgeH(g, x, y, w, tl, tr, toLocal(j.get(0), me[0], sx, x));
		edgeH(g, x, y + h - 1, w, bl, br, List.of());
		edgeV(g, x, y, h, tl, bl, toLocal(j.get(3), me[1], sy, y));
		edgeV(g, x + w - 1, y, h, tr, br, List.of());
		if (accent != 0 && j.get(0).isEmpty()) g.fill(x + (tl ? 1 : RADIUS), y, x + w - (tr ? 1 : RADIUS), y + 1, accent);
	}

	private static List<float[]> toLocal(List<float[]> spans, float origin, float scale, int base) {
		List<float[]> out = new ArrayList<>();
		for (float[] s : spans) out.add(new float[] {base + (s[0] - origin) / scale, base + (s[1] - origin) / scale});
		return out;
	}

	/** Background with rounded (or square) corners. */
	private static void box(DrawContext g, int x, int y, int w, int h, boolean tl, boolean tr, boolean br, boolean bl) {
		int top = Math.min(RADIUS, h / 2), bottom = Math.min(RADIUS, h - top);
		if (h - top - bottom > 0) g.fill(x, y + top, x + w, y + h - bottom, BG);
		for (int r = 0; r < top; r++) {
			int in = inset(r);
			g.fill(x + (tl ? 0 : in), y + r, x + w - (tr ? 0 : in), y + r + 1, BG);
		}
		for (int r = 0; r < bottom; r++) {
			int in = inset(r);
			g.fill(x + (bl ? 0 : in), y + h - 1 - r, x + w - (br ? 0 : in), y + h - r, BG);
		}
		// rounded corner pixels of the border
		if (!tl) corner(g, x, y, 1, 1);
		if (!tr) corner(g, x + w - 1, y, -1, 1);
		if (!br) corner(g, x + w - 1, y + h - 1, -1, -1);
		if (!bl) corner(g, x, y + h - 1, 1, -1);
	}

	private static int inset(int row) {
		return switch (row) {
			case 0 -> 2;
			case 1 -> 1;
			default -> 0;
		};
	}

	private static void corner(DrawContext g, int x, int y, int dx, int dy) {
		px(g, x + 2 * dx, y);
		px(g, x + dx, y + dy);
		px(g, x, y + 2 * dy);
	}

	private static void px(DrawContext g, int x, int y) {
		g.fill(x, y, x + 1, y + 1, BORDER);
	}

	/** Horizontal border without the rounded ends, skipping the given spans. */
	private static void edgeH(DrawContext g, int x, int y, int w, boolean sqA, boolean sqB, List<float[]> skip) {
		int a = x + (sqA ? 0 : RADIUS), b = x + w - (sqB ? 0 : RADIUS);
		segments(a, b, skip, (s, e) -> g.fill(s, y, e, y + 1, BORDER));
	}

	private static void edgeV(DrawContext g, int x, int y, int h, boolean sqA, boolean sqB, List<float[]> skip) {
		int a = y + (sqA ? 0 : RADIUS), b = y + h - (sqB ? 0 : RADIUS);
		segments(a, b, skip, (s, e) -> g.fill(x, s, x + 1, e, BORDER));
	}

	private interface Seg {
		void draw(int from, int to);
	}

	private static void segments(int a, int b, List<float[]> skip, Seg seg) {
		int cur = a;
		List<float[]> sorted = new ArrayList<>(skip);
		sorted.sort((p, q) -> Float.compare(p[0], q[0]));
		for (float[] s : sorted) {
			int s0 = Math.max(a, Math.round(s[0])), s1 = Math.min(b, Math.round(s[1]));
			if (s1 <= s0) continue;
			if (s0 > cur) seg.draw(cur, s0);
			cur = Math.max(cur, s1);
		}
		if (cur < b) seg.draw(cur, b);
	}

	static TextRenderer font() {
		return MinecraftClient.getInstance().textRenderer;
	}

	/** Cuts the text with "..." to fit. */
	public static String trim(String s, int w) {
		if (s == null) return "";
		TextRenderer f = font();
		if (f.getWidth(s) <= w) return s;
		String dots = "...";
		int dw = f.getWidth(dots);
		if (w <= dw) return "";
		return f.trimToWidth(s, w - dw) + dots;
	}

	/** Ids of the panels drawn in the last moment (for editors). */
	public static Set<String> drawnRecently() {
		return Collections.unmodifiableSet(new HashSet<>(RECTS.keySet()));
	}

}
