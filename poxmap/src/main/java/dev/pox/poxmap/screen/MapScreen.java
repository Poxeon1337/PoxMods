package dev.pox.poxmap.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.pox.poxmap.Config;
import dev.pox.poxmap.PoxMap;
import dev.pox.poxmap.data.CaveScan;
import dev.pox.poxmap.data.MapChunk;
import dev.pox.poxmap.data.MapStore;
import dev.pox.poxmap.data.Region;
import dev.pox.poxmap.data.WorldKey;
import dev.pox.poxmap.data.Waypoints;
import dev.pox.poxmap.render.MapRenderer;
import dev.pox.poxmap.ui.Button;
import dev.pox.poxmap.ui.Comp;
import dev.pox.poxmap.ui.Dialogs;
import dev.pox.poxmap.ui.Gfx;
import dev.pox.poxmap.ui.Icon;
import dev.pox.poxmap.ui.KScreen;
import dev.pox.poxmap.ui.ListView;
import dev.pox.poxmap.ui.Popup;
import dev.pox.poxmap.ui.Slider;
import dev.pox.poxmap.ui.Theme;
import dev.pox.poxmap.ui.TitleBar;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The map window: the explored world in 3D (a flat, even view without perspective, which is calmer for the eyes),
 * waypoints on the left, layer and view controls. Camera moves are smooth with a speed limit, fade, or instant
 * (setting); dragging turns the view, right drag moves it, the wheel zooms.
 */
public class MapScreen extends KScreen {
	private static final int TITLE_H = 24, STATUS_H = 16, SIDE_W = 156;
	private static final double MIN_PITCH = Math.toRadians(30);
	static final double MAX_PITCH = Math.toRadians(90);

	/** Camera: target point, yaw, pitch (radians), zoom (GUI pixels per block). */
	static final class Cam {
		double tx, ty = 64, tz, yaw = Math.toRadians(-30), pitch = Math.toRadians(55), ppb = 3;

		Cam copy() {
			Cam c = new Cam();
			c.tx = tx; c.ty = ty; c.tz = tz; c.yaw = yaw; c.pitch = pitch; c.ppb = ppb;
			return c;
		}
	}

	static Cam cam, want;
	static boolean caves;
	static int cut = 64;
	static boolean cutFollows = true;
	private static String camFor;

	protected final Screen parent;
	private TitleBar titleBar;
	private ListView list;
	protected MapView view;
	private long lastFrame;
	/** Fade: 0 = none; going from 0 to 1 and back, the jump happens at the dark point. */
	private double fade;
	private Cam fadeTo;
	Waypoints.Waypoint selected;
	private String hoverText = "";
	private int lastWpVersion = -1;

	public MapScreen(Screen parent) {
		super("PoxMap");
		this.parent = parent;
	}

	/** Cutting a piece out for another mod (a journal's atlas). */
	final Cutter cutter = new Cutter(this);

	/** The map window in the chosen look: the old scroll (1.7.0) or the plain window. */
	public static Screen open(Screen parent) {
		return Config.get().look == 2 ? new MapScreen(parent) : new ScrollScreen(parent);
	}

	// ------------------------------------------------------------------ building

	@Override
	protected void build() {
		initCamera();
		buildFrame();
	}

	/** Camera for this world (centred on the player when wanted), on open and resize. */
	private boolean camDone;

	protected void initCamera() {
		MinecraftClient mc = MinecraftClient.getInstance();
		MapStore store = MapStore.current();
		String key = store == null ? "" : store.root + "/" + store.worldId + "/" + store.dim;
		boolean first = cam == null || !key.equals(camFor);
		// only when the window opens (1.9.6: a rebuild - switching surface / caves, resizing - kept setting the
		// layer back to what the player's spot asked for, so the choice did not stay)
		if (camDone && !first) {
			want = cam.copy();
			return;
		}
		camDone = true;
		if (first || Config.get().openOnPlayer) {
			if (cam == null || first) {
				cam = new Cam();
				cam.pitch = Math.toRadians(Config.get().startPitch);
			}
			if (mc.player != null) {
				cam.tx = mc.player.getX();
				cam.ty = mc.player.getY();
				cam.tz = mc.player.getZ();
			}
			camFor = key;
			if (mc.player != null) {
				caves = Config.get().autoCaves && (CaveScan.isUnderground(mc) || mc.world.getDimension().hasCeiling());
				if (cutFollows) cut = mc.player.getBlockY() + 1;
			}
		}
		want = cam.copy();
	}

	/** The PoxUI frame: title bar, side panel, status bar. */
	protected void buildFrame() {
		MinecraftClient mc = MinecraftClient.getInstance();
		MapStore store = MapStore.current();
		WorldKey wk = PoxMap.worldKey();
		String dimName = mc.world == null ? "" : dimName(mc.world.getRegistryKey().getValue().toString());
		WorldKey.World w = wk == null || store == null ? null : wk.byId(store.worldId);
		titleBar = root.add(new TitleBar(Icon.MAP, "PoxMap", dimName + (w == null ? "" : "  -  " + w.name)));
		titleBar.bounds(0, 0, width, TITLE_H);
		int bx = width - 4 - 20;
		root.add(new Button(Icon.CLOSE, this::close).tip("Close  [Esc]")).bounds(bx, 2, 20, 20);
		bx -= 22;
		root.add(new Button(Icon.GEAR, () -> client.setScreen(new SettingsScreen(this))).tip("Settings")).bounds(bx, 2, 20, 20);
		// back to the old scroll (the look is chosen in its book or in the settings)
		int sw = Gfx.width("Scroll") + 24;
		bx -= sw + 4;
		root.add(new Button("Scroll", () -> {
			Config.get().look = 0;
			Config.get().save();
			client.setScreen(MapScreen.open(parent));
		}).withIcon(Icon.MAP).tip("Show the map as the old parchment scroll again (painted or pixel: in its book)")).bounds(bx, 3, sw, 18);
		int ww = Math.min(120, Math.max(60, Gfx.width("World: " + (w == null ? "-" : w.name)) + 24));
		bx -= ww + 4;
		root.add(new Button("World: " + (w == null ? "-" : w.name), this::openWorlds).withIcon(Icon.GLOBE)
			.tip("Which map of this server is shown (worlds are told apart by their spawn point)")).bounds(bx, 3, ww, 18);

		boolean narrow = width < 420;
		int side = narrow ? 0 : SIDE_W;
		int top = TITLE_H, bottom = height - STATUS_H;
		if (!narrow) buildSide(top, bottom);
		view = root.add(new MapView());
		view.bounds(side, top, width - side, bottom - top);

		if (Config.get().style < 0) openPopup(stylePopup(true));
	}

	/** 1.13.0: the side panel shows the search for places from the seed instead of the waypoints. */
	static boolean findTab;
	/** Search: structures (false) or biomes (true), the text, the last results. */
	static boolean findBiomes;
	static String findText = "";
	private static List<dev.pox.poxmap.seed.Seeds.Hit> findHits = new ArrayList<>();
	private static boolean findBusy;
	private ListView findList;

	private void buildSide(int top, int bottom) {
		root.add(new SideBack()).bounds(0, top, SIDE_W, bottom - top);
		int x = 4, w = SIDE_W - 8, y = top + 6;
		int tw = (w - 4) / 2;
		root.add(new Button("Waypoints", () -> { findTab = false; rebuild(); }).activeWhen(() -> !findTab)).bounds(x, y, tw, 16);
		root.add(new Button("Find", () -> { findTab = true; rebuild(); }).activeWhen(() -> findTab)
			.tip("Biomes and structures worked out from the world's seed")).bounds(x + tw + 4, y, w - tw - 4, 16);
		y += 20;
		if (findTab) {
			buildFind(x, y, w, bottom);
			return;
		}
		int listH = Math.max(40, (bottom - top) - 14 - 6 - 20 - 6 - 104);
		list = root.add(new ListView());
		list.bounds(x, y, w, listH);
		list.emptyText = "No waypoints yet";
		list.onSelect = r -> { if (r.data instanceof Waypoints.Shown s) { selected = s.wp(); flyTo(s.x() + 0.5, s.y(), s.z() + 0.5, false); } };
		list.onActivate = r -> { if (r.data instanceof Waypoints.Shown s) openPopup(new WaypointPopup(this, s.wp(), false)); };
		fillList();
		y += listH + 4;
		int bw = (w - 12) / 4;
		root.add(new Button(Icon.PLUS, () -> openPopup(new WaypointPopup(this, newAtPlayer(), true))).tip("New waypoint at your position")).bounds(x, y, bw, 18);
		root.add(new Button(Icon.EDIT, () -> { if (selected != null) openPopup(new WaypointPopup(this, selected, false)); })
			.enabledWhen(() -> selected != null).tip("Edit the selected waypoint (double click)")).bounds(x + bw + 4, y, bw, 18);
		root.add(new Button(Icon.TRASH, () -> { if (selected != null) deleteWaypoint(selected); }).style(Button.Style.DANGER)
			.enabledWhen(() -> selected != null).tip("Delete the selected waypoint  [Del]")).bounds(x + 2 * (bw + 4), y, bw, 18);
		root.add(new Button(Icon.DOWNLOAD, this::openImport).tip("Import waypoints from Xaero's Minimap")).bounds(x + 3 * (bw + 4), y, w - 3 * (bw + 4), 18);
		y += 24;
		root.add(new Header("View")).bounds(x, y, w, 12);
		y += 14;
		int hw = (w - 4) / 2;
		root.add(new Button("Surface", () -> setCaves(false)).activeWhen(() -> !caves).tip("The ground as seen from above")).bounds(x, y, hw, 18);
		root.add(new Button("Caves", () -> setCaves(true)).activeWhen(() -> caves)
			.tip("Cave walls you saw from where you stood, cut at a height")).bounds(x + hw + 4, y, w - hw - 4, 18);
		y += 22;
		MinecraftClient mc = MinecraftClient.getInstance();
		int minY = mc.world == null ? -64 : mc.world.getBottomY(), maxY = mc.world == null ? 320 : mc.world.getTopY();
		Slider s = root.add(new Slider("Cut", minY, maxY, 1, () -> cut, v -> { cut = (int) v; cutFollows = false; }));
		s.fmt(v -> "Y " + (int) v + (cutFollows ? " (you)" : ""));
		s.tip("Caves: blocks above this height are hidden. Follows your height until you move it.");
		s.bounds(x, y, w, 16);
		s.visible = caves;
		y += 20;
		root.add(new Button("Center on me", this::centerOnMe).withIcon(Icon.USER).tip("Fly back to your position  [Space]")).bounds(x, y, w, 18);
		y += 22;
		root.add(new Button("From above", () -> { want.pitch = MAX_PITCH; }).tip("Look straight down")).bounds(x, y, hw, 18);
		root.add(new Button("Angled", () -> { want.pitch = Math.toRadians(Config.get().startPitch < 80 ? Config.get().startPitch : 55); })
			.tip("Look at the ground at an angle")).bounds(x + hw + 4, y, w - hw - 4, 18);
	}

	private void buildFind(int x, int y, int w, int bottom) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (dev.pox.poxmap.seed.Seeds.seed() == null) {
			root.add(new Header("No seed")).bounds(x, y, w, 12);
			y += 16;
			for (String l : new String[] {"The seed of this world", "is not known. Type it in", "the settings to see", "biomes and structures."}) {
				root.add(new dev.pox.poxmap.ui.Panel.Text(l, Theme.TEXT_DIM)).bounds(x, y, w, 10);
				y += 11;
			}
			y += 6;
			root.add(new Button("Settings", () -> client.setScreen(new SettingsScreen(this))).withIcon(Icon.GEAR)).bounds(x, y, w, 18);
			return;
		}
		dev.pox.poxmap.ui.TextBox box = root.add(new dev.pox.poxmap.ui.TextBox(this, findText, 40));
		box.placeholder(findBiomes ? "Biome, e.g. cherry" : "Name, e.g. village (empty: all)");
		box.onChange(t -> { findText = t; runFind(); });
		box.bounds(x, y, w, 16);
		y += 20;
		int hw = (w - 4) / 2;
		root.add(new Button("Structures", () -> { findBiomes = false; findHits = new ArrayList<>(); rebuild(); runFind(); })
			.activeWhen(() -> !findBiomes)).bounds(x, y, hw, 16);
		root.add(new Button("Biomes", () -> { findBiomes = true; findHits = new ArrayList<>(); rebuild(); runFind(); })
			.activeWhen(() -> findBiomes)).bounds(x + hw + 4, y, w - hw - 4, 16);
		y += 20;
		root.add(new Header("Nearest")).bounds(x, y, w, 12);
		y += 14;
		int listH = Math.max(40, bottom - y - 6 - 22 - 18 - 22 - 22);
		findList = root.add(new ListView());
		findList.rowH = 22;
		findList.bounds(x, y, w, listH);
		findList.emptyText = findBusy ? "Working it out..." : dev.pox.poxmap.seed.Seeds.ready() == null ? dev.pox.poxmap.seed.Seeds.state() : "Nothing found nearby";
		findList.onSelect = r -> { if (r.data instanceof dev.pox.poxmap.seed.Seeds.Hit h) flyTo(h.x() + 0.5, h.y(), h.z() + 0.5, false); };
		findList.onActivate = r -> { if (r.data instanceof dev.pox.poxmap.seed.Seeds.Hit h) newWaypointAt(h); };
		fillFind();
		y += listH + 4;
		root.add(new Button("Show", () -> { var r = findList.selectedRow(); if (r != null && r.data instanceof dev.pox.poxmap.seed.Seeds.Hit h) flyTo(h.x() + 0.5, h.y(), h.z() + 0.5, false); })
			.enabledWhen(() -> findList.selectedRow() != null)).bounds(x, y, hw, 18);
		root.add(new Button("+ Waypoint", () -> { var r = findList.selectedRow(); if (r != null && r.data instanceof dev.pox.poxmap.seed.Seeds.Hit h) newWaypointAt(h); })
			.enabledWhen(() -> findList.selectedRow() != null)).bounds(x + hw + 4, y, w - hw - 4, 18);
		y += 24;
		root.add(new Header("On the map")).bounds(x, y, w, 12);
		y += 14;
		root.add(new Button("Biomes", () -> { Config.get().seedBiomes = !Config.get().seedBiomes; Config.get().save(); })
			.activeWhen(() -> Config.get().seedBiomes).tip("Biome names and colours from the seed")).bounds(x, y, hw, 18);
		root.add(new Button("Structures", () -> { Config.get().seedStructures = !Config.get().seedStructures; Config.get().save(); })
			.activeWhen(() -> Config.get().seedStructures).tip("Where structures start, from the seed")).bounds(x + hw + 4, y, w - hw - 4, 18);
		if (findHits.isEmpty() && !findBusy) runFind();
	}

	private void newWaypointAt(dev.pox.poxmap.seed.Seeds.Hit h) {
		Waypoints.Waypoint wp = newAtPlayer();
		wp.name = h.name();
		wp.x = h.x(); wp.y = h.y() == 0 ? 64 : h.y(); wp.z = h.z();
		openPopup(new WaypointPopup(this, wp, true));
	}

	/** Searches around the player (or the map's middle when there is no player). */
	void runFind() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || dev.pox.poxmap.seed.Seeds.ready() == null) return;
		String dim = mc.world.getRegistryKey().getValue().toString();
		int px = mc.player == null ? (int) cam.tx : mc.player.getBlockX(), pz = mc.player == null ? (int) cam.tz : mc.player.getBlockZ();
		findBusy = true;
		String text = findText.trim().toLowerCase(Locale.ROOT);
		if (findBiomes) {
			if (text.isEmpty()) { findBusy = false; findHits = new ArrayList<>(); fillFind(); return; }
			dev.pox.poxmap.seed.Seeds.findBiome(dim, text, px, pz, 4000, 12, hits -> { findBusy = false; findHits = hits; fillFind(); });
		} else {
			java.util.Set<String> names = new java.util.HashSet<>();
			for (String n : dev.pox.poxmap.seed.Seeds.structureNames(dim)) if (text.isEmpty() || n.toLowerCase(Locale.ROOT).contains(text)) names.add(n);
			if (names.isEmpty()) { findBusy = false; findHits = new ArrayList<>(); fillFind(); return; }
			dev.pox.poxmap.seed.Seeds.findStructures(dim, names, px, pz, 3000, 30, hits -> { findBusy = false; findHits = hits; fillFind(); });
		}
	}

	private void fillFind() {
		if (findList == null) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		List<ListView.Row> rows = new ArrayList<>();
		for (var h : findHits) {
			double dx = mc.player == null ? 0 : h.x() - mc.player.getX(), dz = mc.player == null ? 0 : h.z() - mc.player.getZ();
			double d = Math.hypot(dx, dz);
			String dist = (d >= 1000 ? String.format(Locale.ROOT, "%.1fk", d / 1000) : String.valueOf((int) d)) + " " + SeedLayer.shortDirection(dx, dz);
			String sub = h.kind() < 0 ? "biome" : (h.detail().isEmpty() ? "" : h.detail() + " - ") + (h.seen() ? "been there" : "from the seed");
			int kind = h.kind();
			ListView.Row r = new ListView.Row(h.name()).sub(sub).right(dist).data(h)
				.color(h.seen() ? Theme.GOOD : Theme.TEXT);
			if (kind >= 0) r.icon((g, ix, iy, size) -> SeedLayer.symbol(g, kind, ix, iy, size, 0xFFFFFFFF));
			rows.add(r);
		}
		findList.setRows(rows);
		findList.emptyText = findBusy ? "Working it out..." : "Nothing found nearby";
	}

	void setCaves(boolean on) {
		caves = on;
		rebuild();
	}

	void fillList() {
		if (list == null) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return;
		List<ListView.Row> rows = new ArrayList<>();
		int sel = -1;
		for (Waypoints.Shown s : Waypoints.shown(mc.world.getRegistryKey().getValue().toString())) {
			double d = mc.player == null ? 0 : Math.sqrt(mc.player.squaredDistanceTo(s.x() + 0.5, mc.player.getY(), s.z() + 0.5));
			ListView.Row r = new ListView.Row(s.wp().name + (s.converted() ? " *" : ""))
				.right(d >= 1000 ? String.format(Locale.ROOT, "%.1fk", d / 1000) : (int) d + "m")
				.dot(0xFF000000 | s.wp().color).data(s)
				.color(s.wp().visible ? Theme.TEXT : Theme.TEXT_MUTED);
			if (s.wp() == selected) sel = rows.size();
			rows.add(r);
		}
		list.setRows(rows);
		list.selected = sel;
		lastWpVersion = Waypoints.version;
	}

	static String dimName(String id) {
		return switch (id) {
			case "minecraft:overworld" -> "Overworld";
			case "minecraft:the_nether" -> "Nether";
			case "minecraft:the_end" -> "The End";
			default -> id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
		};
	}

	// ------------------------------------------------------------------ waypoints

	static Waypoints.Waypoint newAtPlayer() {
		MinecraftClient mc = MinecraftClient.getInstance();
		Waypoints.Waypoint w = new Waypoints.Waypoint();
		int n = Waypoints.all().size() + 1;
		w.name = "Waypoint " + n;
		w.color = Waypoints.PICK[(n - 1) % Waypoints.PICK.length];
		if (mc.player != null) { w.x = mc.player.getBlockX(); w.y = mc.player.getBlockY(); w.z = mc.player.getBlockZ(); }
		if (mc.world != null) w.dim = mc.world.getRegistryKey().getValue().toString();
		return w;
	}

	/** Key "Waypoint here": adds one at once (renamed on the map later). */
	public static void addWaypointHere(MinecraftClient mc) {
		if (!Waypoints.loaded() || mc.player == null) return;
		Waypoints.Waypoint w = newAtPlayer();
		Waypoints.add(w);
		mc.player.sendMessage(Text.literal("Waypoint \"" + w.name + "\" added (" + w.x + " " + w.y + " " + w.z + ")"), true);
	}

	/** Asks once, then deletes (also the death points). */
	void deleteWaypoint(Waypoints.Waypoint wp) {
		openPopup(Dialogs.confirm("Delete waypoint", "\"" + wp.name + "\" is removed.", null, "Delete", () -> {
			Waypoints.remove(wp);
			if (selected == wp) selected = null;
			fillList();
		}));
	}

	/** Coordinates to the clipboard ("x y z"), shown in the status bar for a moment. */
	void copyCoords(int x, int y, int z) {
		String c = x + " " + y + " " + z;
		MinecraftClient.getInstance().keyboard.setClipboard(c);
		flash("Copied: " + c);
	}

	private String flashText;
	private long flashUntil;

	void flash(String text) {
		flashText = text;
		flashUntil = System.currentTimeMillis() + 2500;
	}

	/** GUI position of a waypoint's label on the map (test bench). */
	public double[] markerPos(Waypoints.Waypoint wp) {
		double[] p = view.project(wp.x + 0.5, wp.y, wp.z + 0.5);
		return new double[] {p[0], p[1] - Math.max(10, Math.min(28, 6 * cam.ppb)) - 6};
	}

	/** Right click without moving: what you can do with this waypoint / place. Public for the test bench. */
	public void openContextMenu(int mx, int my) {
		Waypoints.Waypoint hit = view.markerAt(mx, my);
		dev.pox.poxmap.ui.Menu m = new dev.pox.poxmap.ui.Menu(mx, my);
		dev.pox.poxmap.seed.Seeds.Mark sm = hit == null ? seedAt(mx, my) : null;
		if (sm != null) {
			var f = sm.f();
			int fy = f.y() == 0 ? 64 : f.y();
			m.item("New waypoint here...", null, () -> {
					Waypoints.Waypoint wp = newAtPlayer();
					wp.name = sm.name();
					wp.x = f.x(); wp.y = fy; wp.z = f.z();
					openPopup(new WaypointPopup(this, wp, true));
				})
				.item("Guide me there", null, () -> guideTo(sm.name(), f.x(), fy, f.z()))
				.item("Copy coordinates", null, () -> copyCoords(f.x(), fy, f.z()))
				.item("Center here", null, () -> flyTo(f.x() + 0.5, fy, f.z() + 0.5, true));
			openPopup(m);
			return;
		}
		if (hit != null) {
			selected = hit;
			fillList();
			boolean guided = Waypoints.focus == hit;
			m.item("Edit...", null, () -> openPopup(new WaypointPopup(this, hit, false)))
				.item(guided ? "Stop guiding" : "Guide me there", null, () -> Waypoints.focus = guided ? null : hit)
				.item(hit.visible ? "Hide in the world" : "Show in the world", null, () -> { hit.visible = !hit.visible; Waypoints.save(); })
				.item("Copy coordinates", null, () -> copyCoords(hit.x, hit.y, hit.z))
				.item("Center here", null, () -> flyTo(hit.x + 0.5, hit.y, hit.z + 0.5, true))
				.separator()
				.danger("Delete", () -> deleteWaypoint(hit));
		} else {
			double[] p = view.pick(mx, my);
			if (p == null) return;
			int bx = (int) Math.floor(p[0]), by = (int) Math.round(p[1]), bz = (int) Math.floor(p[2]);
			m.item("New waypoint here...", null, () -> {
					Waypoints.Waypoint wp = newAtPlayer();
					wp.x = bx; wp.y = by; wp.z = bz;
					openPopup(new WaypointPopup(this, wp, true));
				})
				.item("Copy coordinates", null, () -> copyCoords(bx, by, bz))
				.item("Center here", null, () -> flyTo(bx + 0.5, by, bz + 0.5, true));
			if (Cutter.available()) m.separator().item("Cut out for " + Cutter.label() + "...", null, cutter::enter);
		}
		openPopup(m);
	}

	void openImport() {
		List<Path> roots = Waypoints.xaeroRoots();
		if (roots.isEmpty()) {
			openPopup(Dialogs.message("Import from Xaero's Minimap", "No waypoints of Xaero's Minimap were found in this game folder (xaero/minimap or XaeroWaypoints)."));
			return;
		}
		WorldKey wk = PoxMap.worldKey();
		Path mine = wk == null ? null : Waypoints.xaeroRootFor(wk.root);
		Popup p = new Popup("Import from Xaero's Minimap") {
			ListView l;

			@Override
			protected void build(int sw, int sh) {
				int w = Math.min(300, sw - 16), h = Math.min(220, sh - 16);
				center(sw, sh, w, h);
				int cy = contentY() + 2;
				add(new Dialogs.Label("Pick the server folder. All its waypoints are added to this world (none twice).", w - 16))
					.bounds(x + 8, cy, w - 16, 20);
				l = add(new ListView());
				l.bounds(x + 8, cy + 24, w - 16, h - (cy + 24 - y) - 30);
				List<ListView.Row> rows = new ArrayList<>();
				int sel = -1;
				for (Path r : roots) {
					if (r.equals(mine)) sel = rows.size();
					rows.add(new ListView.Row(r.getFileName().toString()).right(r.equals(mine) ? "this server" : "").data(r));
				}
				l.setRows(rows);
				l.selected = sel;
				l.onActivate = r -> go();
				add(new Button("Cancel", this::close)).bounds(x + w - 8 - 60 - 4 - 60, y + h - 24, 60, 18);
				add(new Button("Import", this::go).style(Button.Style.ACCENT).enabledWhen(() -> l.selectedRow() != null)).bounds(x + w - 8 - 60, y + h - 24, 60, 18);
			}

			void go() {
				ListView.Row r = l.selectedRow();
				if (r == null) return;
				close();
				int n = Waypoints.importXaero((Path) r.data);
				fillList();
				MapScreen.this.openPopup(Dialogs.message("Import from Xaero's Minimap",
					n == 0 ? "Nothing new: these waypoints are already here." : n + " waypoint" + (n == 1 ? "" : "s") + " imported."));
			}
		};
		openPopup(p);
	}

	void openWorlds() {
		WorldKey wk = PoxMap.worldKey();
		MapStore store = MapStore.current();
		if (wk == null || store == null) return;
		Popup p = new Popup("Maps of this server") {
			ListView l;

			@Override
			protected void build(int sw, int sh) {
				int w = Math.min(280, sw - 16), h = Math.min(220, sh - 16);
				center(sw, sh, w, h);
				int cy = contentY() + 2;
				add(new Dialogs.Label("Worlds are told apart by their spawn point. Pick one by hand if a world was not recognised.", w - 16))
					.bounds(x + 8, cy, w - 16, 20);
				l = add(new ListView());
				l.bounds(x + 8, cy + 24, w - 16, h - (cy + 24 - y) - 30);
				List<ListView.Row> rows = new ArrayList<>();
				rows.add(new ListView.Row("Automatic").right(WorldKey.manual == null ? "on" : "").data("auto"));
				int sel = 0;
				for (WorldKey.World wd : wk.worlds) {
					if (WorldKey.manual != null && wd.id.equals(store.worldId)) sel = rows.size();
					rows.add(new ListView.Row(wd.name).right(wd.id.equals(store.worldId) ? "shown" : wd.id).data(wd));
				}
				l.setRows(rows);
				l.selected = sel;
				l.onActivate = r -> pick();
				int bw = 60;
				add(new Button("New", () -> MapScreen.this.openPopup(Dialogs.prompt(MapScreen.this, "New map", "Name", "World " + (wk.worlds.size() + 1), "Add", n -> {
					wk.add(n.isBlank() ? "World" : n.trim());
					layout(sw, sh);
				})))).bounds(x + 8, y + h - 24, bw, 18);
				add(new Button("Rename", () -> {
					ListView.Row r = l.selectedRow();
					if (r == null || !(r.data instanceof WorldKey.World wd)) return;
					MapScreen.this.openPopup(Dialogs.prompt(MapScreen.this, "Rename map", "Name", wd.name, "Rename", n -> {
						if (!n.isBlank()) { wd.name = n.trim(); wk.save(); }
						layout(sw, sh);
						MapScreen.this.rebuild();
					}));
				}).enabledWhen(() -> l.selectedRow() != null && l.selectedRow().data instanceof WorldKey.World)).bounds(x + 8 + bw + 4, y + h - 24, bw, 18);
				add(new Button("Show", this::pick).style(Button.Style.ACCENT)).bounds(x + w - 8 - bw, y + h - 24, bw, 18);
			}

			void pick() {
				ListView.Row r = l.selectedRow();
				if (r == null) return;
				WorldKey.manual = r.data instanceof WorldKey.World wd ? wd.id : null;
				close();
				PoxMap.reopen();
				MapScreen.this.client.setScreen(MapScreen.open(parent));
			}
		};
		openPopup(p);
	}

	/** First start (or settings): colours or block textures. */
	Popup stylePopup(boolean firstTime) {
		Popup p = new Popup("Map look") {
			@Override
			protected void build(int sw, int sh) {
				int w = Math.min(300, sw - 16);
				Dialogs.Label l = new Dialogs.Label(firstTime
					? "How should the map look? You can change it later in the settings."
					: "How should the map look?", w - 16);
				center(sw, sh, w, 22 + l.h + 6 + 2 * 46 + 8);
				int cy = contentY() + 2;
				add(l).bounds(x + 8, cy, w - 16, l.h);
				cy += l.h + 6;
				add(new Choice("Colours", "Calm, flat colours with light and shadow. Fastest, least memory.", 0)).bounds(x + 8, cy, w - 16, 42);
				add(new Choice("Block textures", "The real block textures from above. Needs about twice the memory.", 1)).bounds(x + 8, cy + 46, w - 16, 42);
			}

			final class Choice extends Comp {
				final String name, desc;
				final int value;

				Choice(String name, String desc, int value) {
					this.name = name;
					this.desc = desc;
					this.value = value;
				}

				@Override
				public void render(DrawContext g, int mx, int my, float delta) {
					boolean on = Config.get().style == value, hover = over(mx, my);
					Gfx.box(g, x, y, w, h, on ? Theme.SELECTED : hover ? Theme.ROW_HOVER : Theme.PANEL_LIGHT, on ? Theme.ACCENT : Theme.PANEL_BORDER);
					// small sample of the look
					int sx = x + 6, sy = y + 6;
					for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) {
						int c = value == 0 ? ((i + j) % 3 == 0 ? 0xFF5E9E4E : 0xFF6FAF5C) : ((i * 7 + j * 3) % 4 < 2 ? 0xFF5B8C3E : 0xFF7BA34F);
						Gfx.fill(g, sx + i * 7, sy + j * 7, 7, 7, c);
						if (value == 1 && (i + j) % 2 == 0) Gfx.fill(g, sx + i * 7 + 2, sy + j * 7 + 3, 2, 2, 0xFF4A7A30);
					}
					Gfx.text(g, name, x + 40, y + 7, Theme.WHITE);
					List<String> lines = Dialogs.wrap(desc, w - 46);
					for (int k = 0; k < lines.size() && k < 2; k++) Gfx.text(g, lines.get(k), x + 40, y + 19 + k * 10, Theme.TEXT_DIM);
				}

				@Override
				public boolean click(double mx, double my, int button) {
					if (button != 0) return false;
					Config.get().style = value;
					Config.get().save();
					MinecraftClient.getInstance().execute(MapRenderer::clear);
					close();
					return true;
				}

				@Override
				public boolean interactive() {
					return true;
				}
			}
		};
		p.titleIcon = Icon.MAP;
		if (firstTime) p.onClosed = () -> {
			if (Config.get().style < 0) { Config.get().style = 0; Config.get().save(); }
		};
		return p;
	}

	// ------------------------------------------------------------------ camera

	void centerOnMe() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null) return;
		if (cutFollows || caves) { cutFollows = true; cut = mc.player.getBlockY() + 1; }
		flyTo(mc.player.getX(), mc.player.getY(), mc.player.getZ(), false);
	}

	/** Moves the camera target there: smooth (speed limit), with a fade, or at once. */
	void flyTo(double x, double y, double z, boolean keepZoom) {
		int mode = Config.get().cameraMode;
		if (mode == 1) {
			Cam t = want.copy();
			t.tx = x; t.ty = y; t.tz = z;
			fadeTo = t;
			if (fade <= 0) fade = 0.0001;
			return;
		}
		want.tx = x; want.ty = y; want.tz = z;
		if (mode == 2) { cam.tx = x; cam.ty = y; cam.tz = z; }
	}

	/** Eases the camera towards the wanted one (called every frame). */
	void animate() {
		long now = System.nanoTime();
		double dt = lastFrame == 0 ? 0.016 : Math.min(0.1, (now - lastFrame) / 1e9);
		lastFrame = now;
		Config c = Config.get();
		if (fade > 0) {
			// 0 -> 1 in 0.18 s (dark), jump, 1 -> 2 back (2 = done)
			fade += dt / 0.18;
			if (fadeTo != null && fade >= 1) {
				cam.tx = want.tx = fadeTo.tx; cam.ty = want.ty = fadeTo.ty; cam.tz = want.tz = fadeTo.tz;
				fadeTo = null;
				fade = 1;
			}
			if (fade >= 2) fade = 0;
		}
		if (!c.animated()) {
			Cam keep = want.copy();
			cam = keep;
			want = keep.copy();
			return;
		}
		boolean dragging = view != null && view.dragging;
		double rotRate = c.smoothDrag ? 18 : 1000;
		double k = 1 - Math.exp(-dt * (dragging ? rotRate : 4 + c.cameraSpeed * 1.2));
		cam.yaw += (want.yaw - cam.yaw) * k;
		cam.pitch += (want.pitch - cam.pitch) * k;
		double kz = 1 - Math.exp(-dt * (8 + c.cameraSpeed));
		cam.ppb = Math.exp(Math.log(cam.ppb) + (Math.log(want.ppb) - Math.log(cam.ppb)) * kz);
		// moving: eased, but never faster than a few screen widths per second (no fast sweeps over the map)
		double dx = want.tx - cam.tx, dy = want.ty - cam.ty, dz = want.tz - cam.tz;
		double d = Math.sqrt(dx * dx + dz * dz);
		if (dragging && view.panning) {
			double kp = 1 - Math.exp(-dt * rotRate);
			cam.tx += dx * kp; cam.ty += dy * kp; cam.tz += dz * kp;
		} else if (d > 0.001 || Math.abs(dy) > 0.001) {
			double kp = 1 - Math.exp(-dt * (2 + c.cameraSpeed * 0.8));
			double step = d * kp;
			double viewW = (view == null ? 400 : view.w) / cam.ppb;
			double maxStep = viewW * (0.5 + c.cameraSpeed * 0.18) * dt;
			double f = d < 1e-6 ? kp : Math.min(step, maxStep) / d;
			cam.tx += dx * f; cam.tz += dz * f; cam.ty += dy * Math.min(1, kp);
		}
	}

	/** Moves the camera target at once (test bench). */
	public static void centerOn(double x, double y, double z) {
		if (cam == null) cam = new Cam();
		cam.tx = x; cam.ty = y; cam.tz = z;
		want = cam.copy();
	}

	/** Sets the view at once (angle in degrees, zoom in GUI pixels per block, layer); also used by the test bench. */
	public static void setView(double yawDeg, double pitchDeg, double ppb, Boolean caveLayer) {
		if (cam == null) cam = new Cam();
		cam.yaw = Math.toRadians(yawDeg);
		cam.pitch = Math.max(MIN_PITCH, Math.min(MAX_PITCH, Math.toRadians(pitchDeg)));
		cam.ppb = clampPpb(ppb);
		if (caveLayer != null) caves = caveLayer;
		want = cam.copy();
	}

	// ------------------------------------------------------------------ the 3D view

	/** GUI pixels per block limits. */
	private static double clampPpb(double v) {
		return Math.max(0.12, Math.min(24, v));
	}

	/** Height of the map surface (or -inf) at a block. Reads only regions already in RAM. */
	static int heightAt(MapStore store, int x, int z) {
		Region r = store.region(x >> 9, z >> 9);
		if (r == null) return Integer.MIN_VALUE;
		MapChunk c;
		synchronized (r) { c = r.get((x >> 4) & 31, (z >> 4) & 31); }
		if (c == null) return Integer.MIN_VALUE;
		short h = c.height[((z & 15) << 4) | (x & 15)];
		return h == MapChunk.NONE ? Integer.MIN_VALUE : h + 1;
	}

	public final class MapView extends Comp {
		boolean dragging, panning;
		double downX, downY, moved;
		long downAt;
		long lastClick;
		private Matrix4f lastMv;
		private double lastCx, lastCy;
		/** What of the view is drawn (the scroll shows only the unrolled part): GUI x range. */
		float clipX0 = Float.NaN, clipX1 = Float.NaN;

		/** Rotation part (world -> view, without the target offset). */
		private Matrix4f rotation() {
			return new Matrix4f().scale((float) cam.ppb, (float) -cam.ppb, (float) cam.ppb)
				.rotateX((float) cam.pitch).rotateY((float) cam.yaw);
		}

		/** World point -> GUI position (x, y, depth). */
		double[] project(double wx, double wy, double wz) {
			Vector3f v = rotation().transformPosition(new Vector3f((float) (wx - cam.tx), (float) (wy - cam.ty), (float) (wz - cam.tz)));
			return new double[] {x + w / 2.0 + v.x, y + h / 2.0 + v.y, v.z};
		}

		/** GUI point -> world point (x, z) on the flat plane at height {@code py}, or null. */
		double[] onPlane(double mx, double my, double py) {
			Matrix4f inv = rotation().invert();
			double vx = mx - (x + w / 2.0), vy = my - (y + h / 2.0);
			Vector3f o = inv.transformPosition(new Vector3f((float) vx, (float) vy, 0f));
			Vector3f dir = inv.transformDirection(new Vector3f(0, 0, 1)).normalize();
			if (Math.abs(dir.y) < 1e-4) return null;
			double t = ((py - cam.ty) - o.y) / dir.y;
			return new double[] {cam.tx + o.x + dir.x * t, cam.tz + o.z + dir.z * t};
		}

		/** GUI point -> world point on the map surface (or the cut plane in the cave layer), or null. */
		double[] pick(double mx, double my) {
			MapStore store = MapStore.current();
			if (store == null) return null;
			Matrix4f inv = rotation().invert();
			double vx = mx - (x + w / 2.0), vy = my - (y + h / 2.0);
			Vector3f dir = inv.transformDirection(new Vector3f(0, 0, -1)).normalize();
			// march from high above the target towards the ground
			double range = Math.max(w, h) / cam.ppb * 2 + 400;
			Vector3f start = inv.transformPosition(new Vector3f((float) vx, (float) vy, (float) (range * cam.ppb)));
			double sx = cam.tx + start.x, sy = cam.ty + start.y, sz = cam.tz + start.z;
			double step = Math.max(0.5, 0.75 / cam.ppb);
			for (double t = 0; t < range * 2; t += step) {
				double px = sx + dir.x * t, py = sy + dir.y * t, pz = sz + dir.z * t;
				if (caves) {
					if (py <= cut + 1) return new double[] {px, cut, pz};
					continue;
				}
				if (py < -128) return null;
				int hgt = heightAt(store, (int) Math.floor(px), (int) Math.floor(pz));
				if (hgt != Integer.MIN_VALUE && py <= hgt) return new double[] {px, hgt, pz};
			}
			return null;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			MapStore store = MapStore.current();
			MinecraftClient mc = MinecraftClient.getInstance();
			int sx0 = Float.isNaN(clipX0) ? x : Math.max(x, (int) Math.floor(clipX0)), sx1 = Float.isNaN(clipX1) ? x + w : Math.min(x + w, (int) Math.ceil(clipX1));
			if (sx1 <= sx0) return;
			boolean ink = inkLook();
			if (!ink && fillBackground()) Gfx.fill(g, x, y, w, h, Theme.BG);
			if (store == null || mc.world == null) {
				noMap(g, this);
				return;
			}
			if (cutFollows && mc.player != null) cut = mc.player.getBlockY() + 1;
			g.draw();
			double cx = x + w / 2.0, cy = y + h / 2.0;
			Matrix4f mvRot = new Matrix4f(g.getMatrices().peek().getPositionMatrix()).translate((float) cx, (float) cy, 0f).mul(rotation());
			// the groups are placed relative to a point near the target (small floats)
			double ox = Math.floor(cam.tx / 512) * 512, oz = Math.floor(cam.tz / 512) * 512;
			Matrix4f mv = new Matrix4f(mvRot).translate((float) (ox - cam.tx), (float) -cam.ty, (float) (oz - cam.tz));
			int gw = mc.getWindow().getScaledWidth(), gh = mc.getWindow().getScaledHeight();
			Matrix4f proj = new Matrix4f().setOrtho(0, gw, gh, 0, -60000, 60000);
			double half = Math.sqrt(w * w / 4.0 + Math.pow(h / 2.0 / Math.max(0.2, Math.sin(cam.pitch)), 2)) / cam.ppb;
			double radius = half + 64 + (caves ? 0 : 160 / Math.max(0.3, Math.tan(cam.pitch)));
			int lod = MapRenderer.lodFor(cam.ppb);
			g.enableScissor(sx0, y, sx1, y + h);
			boolean inked = ink && dev.pox.poxmap.scroll.InkPass.begin();
			RenderSystem.clear(256, MinecraftClient.IS_SYSTEM_MAC);
			RenderSystem.enableDepthTest();
			RenderSystem.depthFunc(515);
			RenderSystem.depthMask(true);
			RenderSystem.disableBlend();
			RenderSystem.disableCull();
			try {
				MapRenderer.draw(store, mv, proj, ox, oz, cam.tx, cam.tz, radius, lod, caves, cut);
				if (!caves) dev.pox.poxmap.render.Entities.draw(store, mv, proj, ox, oz, cam.tx, cam.tz, Math.min(radius, half + 32), cam.ppb);
				// 1.13.0: biome colours from the seed as a sheet under the land (not in ink: the scroll draws patterns)
				Config sc = Config.get();
				if (!ink && !caves && sc.seedBiomes && sc.seedBiomeLook != 0 && dev.pox.poxmap.seed.Seeds.active())
					dev.pox.poxmap.render.SeedPlane.draw(mc.world.getRegistryKey().getValue().toString(), mv, proj, ox, oz, cam.tx, cam.tz, half + 64, 205);
			} finally {
				RenderSystem.enableCull();
				RenderSystem.enableBlend();
				RenderSystem.clear(256, MinecraftClient.IS_SYSTEM_MAC);
				RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
			}
			lastMv = mv;
			lastCx = cx;
			lastCy = cy;
			double fadeA = fade <= 0 ? 0 : fade <= 1 ? fade : 2 - fade;
			if (inked) dev.pox.poxmap.scroll.InkPass.end(g, x, y, w, h, inkPixel(), (float) (1 - Math.max(0, Math.min(1, fadeA))));
			if (cutter.wantsCapture()) cutter.capture(g, this);
			drawSeed(g, this, mc, mx, my);
			drawWaypoints(g, this, mc, mx, my);
			g.disableScissor();
			if (!ink && fade > 0) {
				Gfx.fill(g, x, y, w, h, ((int) (Math.max(0, Math.min(1, fadeA)) * 255) << 24) | (Theme.BG & 0xFFFFFF));
			}
			if (!drawCompass(g, this)) return;
			// compass: where north is
			int ccx = x + w - 18, ccy = y + 18;
			Gfx.box(g, ccx - 12, ccy - 12, 24, 24, Theme.PANEL, Theme.PANEL_BORDER);
			double[] a0 = project(cam.tx, cam.ty, cam.tz), a1 = project(cam.tx, cam.ty, cam.tz - 10);
			double ddx = a1[0] - a0[0], ddy = a1[1] - a0[1], len = Math.sqrt(ddx * ddx + ddy * ddy);
			if (len > 1e-6) { ddx /= len; ddy /= len; } else { ddx = 0; ddy = -1; }
			Gfx.fill(g, ccx - 1, ccy - 1, 2, 2, Theme.TEXT_MUTED);
			Gfx.text(g, "N", (int) Math.round(ccx + ddx * 7 - 2), (int) Math.round(ccy + ddy * 7 - 3), Theme.DANGER);
		}

		void drawMarkers(DrawContext g, MinecraftClient mc, int mx, int my) {
			String dim = mc.world.getRegistryKey().getValue().toString();
			for (Waypoints.Shown s : Waypoints.shown(dim)) {
				if (!s.wp().visible && s.wp() != selected) continue;
				double[] p = project(s.x() + 0.5, s.y(), s.z() + 0.5);
				int px = (int) Math.round(p[0]), py = (int) Math.round(p[1]);
				int pole = (int) Math.max(10, Math.min(28, 6 * cam.ppb));
				int col = 0xFF000000 | s.wp().color;
				boolean sel = s.wp() == selected;
				Gfx.fill(g, px - 1, py - pole, 2, pole, s.converted() ? (col & 0x99FFFFFF) : col);
				Gfx.fill(g, px - 2, py - 1, 4, 3, col);
				String name = s.wp().name;
				int tw = Gfx.width(name) + 8;
				int lx = px - tw / 2, ly = py - pole - 12;
				Gfx.box(g, lx, ly, tw, 12, sel ? Theme.SELECTED : Theme.PANEL, sel ? Theme.ACCENT : col);
				Gfx.text(g, name, lx + 4, ly + 2, Theme.TEXT);
			}
			if (mc.player != null && mc.world != null) {
				double[] p = project(mc.player.getX(), mc.player.getY(), mc.player.getZ());
				double yaw = Math.toRadians(mc.player.getYaw());
				double[] q = project(mc.player.getX() - Math.sin(yaw) * 4, mc.player.getY(), mc.player.getZ() + Math.cos(yaw) * 4);
				float ang = (float) Math.atan2(q[1] - p[1], q[0] - p[0]);
				g.getMatrices().push();
				g.getMatrices().translate(p[0], p[1], 0);
				g.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotation(ang));
				Gfx.icon(g, Icon.ARROW_RIGHT, -6, -6, 12, Theme.WHITE, Theme.ACCENT);
				g.getMatrices().pop();
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0 && button != 1) return false;
			dragging = true;
			panning = button == 1;
			downX = mx;
			downY = my;
			moved = 0;
			downAt = System.currentTimeMillis();
			if (button == 0) {
				long now = System.currentTimeMillis();
				boolean dbl = now - lastClick < 300;
				lastClick = now;
				Waypoints.Waypoint hit = markerAt(mx, my);
				if (hit == null && seedAt(mx, my) != null) {
					dragging = false;
					openContextMenu((int) mx, (int) my);
					return true;
				}
				if (hit != null) {
					selected = hit;
					if (dbl) openPopup(new WaypointPopup(MapScreen.this, hit, false));
					fillList();
				} else if (dbl) {
					double[] p = pick(mx, my);
					if (p != null) {
						Waypoints.Waypoint wp = newAtPlayer();
						wp.x = (int) Math.floor(p[0]); wp.y = (int) Math.round(p[1]); wp.z = (int) Math.floor(p[2]);
						openPopup(new WaypointPopup(MapScreen.this, wp, true));
					}
				}
			}
			return true;
		}

		Waypoints.Waypoint markerAt(double mx, double my) {
			return waypointAt(this, mx, my);
		}

		Waypoints.Waypoint plainMarkerAt(double mx, double my) {
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc.world == null) return null;
			for (Waypoints.Shown s : Waypoints.shown(mc.world.getRegistryKey().getValue().toString())) {
				double[] p = project(s.x() + 0.5, s.y(), s.z() + 0.5);
				int pole = (int) Math.max(10, Math.min(28, 6 * cam.ppb));
				int tw = Gfx.width(s.wp().name) + 8;
				if (mx >= p[0] - tw / 2.0 && mx <= p[0] + tw / 2.0 && my >= p[1] - pole - 12 && my <= p[1]) return s.wp();
			}
			return null;
		}

		@Override
		public void drag(double mx, double my, int button, double dx, double dy) {
			moved += Math.abs(dx) + Math.abs(dy);
			if (panning && moved < 4) return;   // a short right click opens the menu instead of moving
			if (panning) {
				double right = dx / want.ppb, fwd = dy / (want.ppb * Math.max(0.3, Math.sin(want.pitch)));
				double c = Math.cos(want.yaw), s = Math.sin(want.yaw);
				// screen right = (cos yaw, sin yaw), screen up (into the picture) = (sin yaw, -cos yaw)
				want.tx += -right * c + fwd * s;
				want.tz += -right * s - fwd * c;
				if (!Config.get().animated()) { cam.tx = want.tx; cam.tz = want.tz; }
			} else {
				want.yaw += dx * 0.008;
				want.pitch = Math.max(MIN_PITCH, Math.min(MAX_PITCH, want.pitch + dy * 0.006));
			}
		}

		@Override
		public void release(double mx, double my, int button) {
			boolean menu = panning && moved < 4 && System.currentTimeMillis() - downAt < 500;
			dragging = false;
			panning = false;
			if (menu) openContextMenu((int) mx, (int) my);
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			want.ppb = clampPpb(want.ppb * Math.pow(1.18, amount));
			return true;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			return null;
		}
	}

	// ------------------------------------------------------------------ hooks for the scroll look (ScrollScreen)

	/** The map is drawn as ink on paper (the scroll). */
	protected boolean inkLook() {
		return false;
	}

	/** The view's own dark background (the scroll shows its paper instead). */
	protected boolean fillBackground() {
		return true;
	}

	/** Size of the ink pixels (pixel look), 0 = smooth. */
	protected float inkPixel() {
		return 0;
	}

	protected void noMap(DrawContext g, MapView v) {
		Gfx.textCentered(g, "No map here yet", v.x + v.w / 2, v.y + v.h / 2 - 4, Theme.TEXT_MUTED);
	}

	/** 1.13.0: biomes and structures from the seed (plain look: names and plates). */
	protected void drawSeed(DrawContext g, MapView v, MinecraftClient mc, int mx, int my) {
		SeedLayer.draw(g, v, null, mx, my);
	}

	/** The structure from the seed under the mouse, or null. */
	dev.pox.poxmap.seed.Seeds.Mark seedAt(double mx, double my) {
		var h = SeedLayer.hover;
		if (h == null) return null;
		double dx = SeedLayer.hoverX - mx, dy = SeedLayer.hoverY - my;
		return dx * dx + dy * dy <= 12 * 12 ? h : null;
	}

	/** A waypoint for a place from the seed, and the guide towards it. */
	void guideTo(String name, int x, int y, int z) {
		Waypoints.Waypoint wp = newAtPlayer();
		wp.name = name;
		wp.x = x; wp.y = y; wp.z = z;
		Waypoints.add(wp);
		Waypoints.focus = wp;
		selected = wp;
		fillList();
	}

	/** Waypoint marks and the player on the map. */
	protected void drawWaypoints(DrawContext g, MapView v, MinecraftClient mc, int mx, int my) {
		drawModMarks(g, v, mc, mx, my);
		v.drawMarkers(g, mc, mx, my);
	}

	/**
	 * Marks other Pox mods give: a small dot in their colour,
	 * the text of the one under the mouse.
	 */
	protected void drawModMarks(DrawContext g, MapView v, MinecraftClient mc, int mx, int my) {
		if (mc.world == null) return;
		java.util.List<dev.pox.poxmap.core.PoxMapMarks.Mark> marks = dev.pox.poxmap.core.PoxMapMarks.marks(mc.world.getRegistryKey().getValue().toString());
		if (marks.isEmpty()) return;
		dev.pox.poxmap.core.PoxMapMarks.Mark hover = null;
		double hp0 = 0, hp1 = 0, best = 7 * 7;
		for (dev.pox.poxmap.core.PoxMapMarks.Mark mk : marks) {
			double[] p = v.project(mk.x() + 0.5, mk.y(), mk.z() + 0.5);
			if (!Float.isNaN(v.clipX0) && (p[0] < v.clipX0 || p[0] > v.clipX1)) continue;
			if (p[0] < v.x || p[0] > v.x + v.w || p[1] < v.y || p[1] > v.y + v.h) continue;
			drawModMark(g, (float) p[0], (float) p[1], 0xFF000000 | mk.rgb());
			double d = (p[0] - mx) * (p[0] - mx) + (p[1] - my) * (p[1] - my);
			if (d < best) {
				best = d;
				hover = mk;
				hp0 = p[0];
				hp1 = p[1];
			}
		}
		if (hover != null && hover.label() != null && !hover.label().isEmpty()) drawModMarkLabel(g, hover.label(), (float) hp0, (float) hp1);
	}

	protected void drawModMark(DrawContext g, float px, float py, int argb) {
		int x = Math.round(px), y = Math.round(py);
		Gfx.fill(g, x - 3, y - 3, 6, 6, 0xFF101114);
		Gfx.fill(g, x - 2, y - 2, 4, 4, argb);
	}

	protected void drawModMarkLabel(DrawContext g, String text, float px, float py) {
		String t = Gfx.trim(text, 200);
		int tw = Gfx.width(t) + 8;
		int lx = Math.round(px) - tw / 2, ly = Math.round(py) - 18;
		Gfx.box(g, lx, ly, tw, 12, Theme.PANEL, Theme.PANEL_BORDER);
		Gfx.text(g, t, lx + 4, ly + 2, Theme.TEXT);
	}

	/** The waypoint mark under the mouse. */
	protected Waypoints.Waypoint waypointAt(MapView v, double mx, double my) {
		return v.plainMarkerAt(mx, my);
	}

	/** The small compass in the view's corner; false: drawn elsewhere (the scroll's brass compass). */
	protected boolean drawCompass(DrawContext g, MapView v) {
		return true;
	}

	// ------------------------------------------------------------------ screen

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		animate();
		if (Waypoints.version != lastWpVersion) fillList();
		super.render(g, mx, my, delta);
	}

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		int y0 = height - STATUS_H;
		Gfx.fill(g, 0, y0, width, STATUS_H, Theme.PANEL);
		Gfx.fill(g, 0, y0, width, 1, Theme.PANEL_BORDER);
		MapStore store = MapStore.current();
		String left;
		if (view != null && view.over(mx, my) && !view.dragging) {
			double[] p = view.pick(mx, my);
			hoverText = p == null ? "" : "X " + (int) Math.floor(p[0]) + "  Y " + (int) Math.round(p[1]) + "  Z " + (int) Math.floor(p[2]);
		}
		left = hoverText.isEmpty() ? "Drag: turn  -  Right drag: move  -  Right click: menu  -  Wheel: zoom" : hoverText;
		if (flashText != null && System.currentTimeMillis() < flashUntil) left = flashText;
		Gfx.text(g, Gfx.trim(left, width / 2), 6, y0 + 4, Theme.TEXT_DIM);
		if (store != null) {
			String r = String.format(Locale.ROOT, "%,d chunks", store.chunkTotal()) + (caves ? "  -  caves up to Y " + cut : "");
			// 1.13.0: how well the seed fits the real world
			if (dev.pox.poxmap.seed.Seeds.seed() != null && Config.get().seedCheck) {
				int fit = dev.pox.poxmap.seed.Seeds.fitPercent();
				r = (fit < 0 ? "Seed: checking..." : "Seed fits " + fit + "% (" + dev.pox.poxmap.seed.Seeds.checked() + " checked)") + "  -  " + r;
			}
			Gfx.textRight(g, r, width - 6, y0 + 4, Theme.GOOD);
		}
		cutter.draw(g, mx, my, null);
	}

	// ------------------------------------------------------------------ while cutting, the mouse marks the piece

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (cutter.active && !hasPopup()) return cutter.click(mx, my, button);
		return super.mouseClicked(mx, my, button);
	}

	@Override
	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		if (cutter.active && !hasPopup()) return cutter.dragged(mx, my);
		return super.mouseDragged(mx, my, button, dx, dy);
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		if (cutter.active && !hasPopup()) return cutter.released();
		return super.mouseReleased(mx, my, button);
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (cutter.active && !hasPopup() && cutter.key(key)) return true;
		return super.keyPressed(key, scan, mods);
	}

	/** Test bench: cut this frame (GUI px) out for the receiving mod. */
	public void benchCut(float x0, float y0, float x1, float y1) {
		cutter.benchCut(x0, y0, x1, y1);
	}

	/** Test bench: start marking a piece. */
	public void benchCutStart() {
		cutter.benchStart();
	}

	/** Test bench: hold the cut at this moment (ms). */
	public void benchCutAt(long ms) {
		cutter.benchAt(ms);
	}

	/** Test bench: -1 not cutting, 0 marking, 1 / 2 cutting. */
	public int benchCutPhase() {
		return cutter.benchPhase();
	}

	/** Test bench: the side panel shows the search (Find) or the waypoints. */
	public static void benchFind(boolean on) {
		findTab = on;
	}

	/** Test bench: the map view's place (x, y, w, h). */
	public int[] benchView() {
		return view == null ? null : new int[] {view.x, view.y, view.w, view.h};
	}

	@Override
	protected boolean onKey(int key, int scan, int mods) {
		if (key == GLFW.GLFW_KEY_SPACE) { centerOnMe(); return true; }
		if (key == GLFW.GLFW_KEY_DELETE && selected != null && !hasPopup()) { deleteWaypoint(selected); return true; }
		if (PoxMap.openKey != null && PoxMap.openKey.matchesKey(key, scan)) { close(); return true; }
		double step = 24 / Math.max(0.25, want.ppb);
		double c = Math.cos(want.yaw), s = Math.sin(want.yaw);
		switch (key) {
			case GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_UP -> { want.tx += s * step; want.tz -= c * step; return true; }
			case GLFW.GLFW_KEY_S, GLFW.GLFW_KEY_DOWN -> { want.tx -= s * step; want.tz += c * step; return true; }
			case GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_LEFT -> { want.tx -= c * step; want.tz -= s * step; return true; }
			case GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_RIGHT -> { want.tx += c * step; want.tz += s * step; return true; }
			case GLFW.GLFW_KEY_EQUAL, GLFW.GLFW_KEY_KP_ADD -> { want.ppb = clampPpb(want.ppb * 1.4); return true; }
			case GLFW.GLFW_KEY_MINUS, GLFW.GLFW_KEY_KP_SUBTRACT -> { want.ppb = clampPpb(want.ppb / 1.4); return true; }
			default -> { return false; }
		}
	}

	@Override
	public void close() {
		client.setScreen(parent);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	/** Opaque background of the side panel. */
	static final class SideBack extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.fill(g, x, y, w, h, Theme.PANEL);
			Gfx.fill(g, x + w - 1, y, 1, h, Theme.PANEL_BORDER);
		}
	}

	/** Small CAPS section title with a line. */
	static final class Header extends Comp {
		final String text;

		Header(String text) {
			this.text = text;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.header(g, text, x, y, w);
		}
	}
}
