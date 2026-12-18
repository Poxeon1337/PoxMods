package dev.pox.poxmap.screen;

import dev.pox.poxmap.Config;
import dev.pox.poxmap.PoxMap;
import dev.pox.poxmap.data.CaveScan;
import dev.pox.poxmap.data.Capture;
import dev.pox.poxmap.data.MapStore;
import dev.pox.poxmap.render.MapRenderer;
import dev.pox.poxmap.ui.Button;
import dev.pox.poxmap.ui.Comp;
import dev.pox.poxmap.ui.TextBox;
import dev.pox.poxmap.ui.Gfx;
import dev.pox.poxmap.ui.Icon;
import dev.pox.poxmap.ui.KScreen;
import dev.pox.poxmap.ui.Panel;
import dev.pox.poxmap.ui.Slider;
import dev.pox.poxmap.ui.Switch;
import dev.pox.poxmap.ui.Theme;
import dev.pox.poxmap.ui.TitleBar;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/** PoxMap settings (mod list gear or the gear on the map). Every change is saved at once. */
public class SettingsScreen extends KScreen {
	private static final int TITLE_H = 24, STATUS_H = 16, ROW = 18, SL = 16, GAP = 4;

	private final Screen parent;
	private int scrollY, contentH;
	private TitleBar titleBar;

	public SettingsScreen(Screen parent) {
		super("PoxMap - Settings");
		this.parent = parent;
	}

	@Override
	protected void build() {
		titleBar = new TitleBar(Icon.MAP, "PoxMap", "Settings");
		titleBar.bounds(0, 0, width, TITLE_H);
		boolean two = width >= 500;
		int colW = two ? Math.min(280, (width - 24) / 2) : Math.min(300, width - 16);
		int left = two ? (width - 2 * colW - 8) / 2 : (width - colW) / 2;
		int x1 = left, x2 = two ? left + colW + 8 : left;
		int top = TITLE_H + 8;
		int maxScroll = Math.max(0, contentH - (height - TITLE_H - STATUS_H - 16));
		scrollY = Math.max(0, Math.min(scrollY, maxScroll));
		int y = top - scrollY;
		int y1 = y;
		y1 = mapPanel(x1, y1, colW) + 8;
		y1 = cameraPanel(x1, y1, colW) + 8;
		y1 = cavesPanel(x1, y1, colW) + 8;
		int y2 = two ? y : y1;
		y2 = waypointPanel(x2, y2, colW) + 8;
		y2 = worldsPanel(x2, y2, colW) + 8;
		y2 = seedPanel(x2, y2, colW) + 8;
		y2 = interfacePanel(x2, y2, colW) + 8;
		contentH = Math.max(y1, y2) - (top - scrollY);
	}

	/** Test bench: scroll down to a place and build again. */
	public void benchScroll(int y) {
		scrollY = y;
		rebuild();
	}

	private Config c() {
		return Config.get();
	}

	private int mapPanel(int x, int y, int w) {
		Panel p = root.add(new Panel("Map"));
		int cy = y + 22;
		cy = choice(x, cy, w, "Map window", new String[] {"Scroll", "Pixel scroll", "Plain"}, () -> c().look, v -> c().look = v,
			"Scroll: the map as an old parchment scroll with a book for the menus.\nPixel scroll: the same in the Minecraft pixel look.\nPlain: this dark window.");
		cy = choice(x, cy, w, "Look", new String[] {"Colours", "Textures"}, () -> Math.max(0, c().style), v -> {
			c().style = v;
			MinecraftClient.getInstance().execute(MapRenderer::clear);
		}, "Colours: calm flat colours, fastest.\nTextures: the real block textures, about twice the memory.");
		cy = sw(x, cy, w, "Light and shadow on slopes", () -> c().relief, v -> { c().relief = v; MapRenderer.clear(); },
			"Slopes facing north-west are lighter, like on a map");
		cy = sw(x, cy, w, "See through glass", () -> c().seeThroughGlass, v -> { c().seeThroughGlass = v; MapRenderer.clear(); },
			"You can look through glass roofs and walls on the map: the glass is drawn light and see-through (colour look and the ink map)");
		cy = sw(x, cy, w, "Record building details", () -> c().recordDetail, v -> c().recordDetail = v,
			"Remembers the blocks you saw with their exact shape, so the map can draw them like in the game");
		cy = note(x, cy, w, "Remembers every block you saw on buildings and ground with its exact shape (stairs, fences, "
			+ "windows, overhangs), also behind glass. Load: disk low (about 1 KB per chunk), game low.");
		cy = choice(x, cy, w, "Detail near", new String[] {"Off", "Small", "Medium", "Large", "Huge"}, () -> c().detailRange,
			v -> c().detailRange = v, "Off: the simple map everywhere.\nSmall 64, Medium 128, Large 256, Huge 512 blocks around the middle.");
		cy = note(x, cy, w, "How far from the middle of the map blocks are drawn with their real models; further out the map "
			+ "stays simple. Graphics load: Small low, Medium medium, Large high, Huge very high.");
		cy = choice(x, cy, w, "Detail far away", new String[] {"Less", "Normal", "More"}, () -> c().detail, v -> c().detail = v,
			"How fine the ground stays when zoomed out. Less = faster");
		cy = slider(x, cy, w, "Memory", 16, 512, 16, () -> c().memoryMb, v -> c().memoryMb = (int) v,
			v -> (int) v + " MB each", "Most RAM for map data and most graphics memory for map pictures.\nMore keeps more of the map ready.");
		cy = slider(x, cy, w, "Angle when opening", 30, 90, 5, () -> c().startPitch, v -> c().startPitch = (int) v,
			v -> (int) v == 90 ? "From above" : (int) v + " deg", "30 = flat, 90 = straight down");
		cy = sw(x, cy, w, "Open the map on me", () -> c().openOnPlayer, v -> c().openOnPlayer = v,
			"Off: the map opens where you left it");
		MapStore st = MapStore.current();
		if (st != null) cy = label(x, cy, w, String.format(Locale.ROOT, "This map: %,d chunks, %.0f MB RAM, %.0f MB graphics",
			st.chunkTotal(), st.ramMb(), MapRenderer.gpuVertices() * 16 / 1048576.0));
		return finish(p, x, y, w, cy + 4);
	}

	private int cameraPanel(int x, int y, int w) {
		Panel p = root.add(new Panel("Camera"));
		int cy = y + 22;
		cy = choice(x, cy, w, "Moves", new String[] {"Smooth", "Fade", "Off"}, () -> c().cameraMode, v -> c().cameraMode = v,
			"Smooth: the map glides at a limited speed, no overshoot.\nFade: a short dark fade instead of flying.\nOff: no animation, it jumps.");
		cy = slider(x, cy, w, "Speed", 1, 10, 1, () -> c().cameraSpeed, v -> c().cameraSpeed = (int) v,
			v -> "" + (int) v, "How fast smooth moves are (1 = very calm)");
		cy = sw(x, cy, w, "Soft turning while dragging", () -> c().smoothDrag, v -> c().smoothDrag = v,
			"Off: the view follows the mouse exactly");
		return finish(p, x, y, w, cy + 4);
	}

	private int cavesPanel(int x, int y, int w) {
		Panel p = root.add(new Panel("Caves"));
		int cy = y + 22;
		cy = sw(x, cy, w, "Record caves", () -> c().caves, v -> c().caves = v,
			"Underground, the walls you can see from where you stand are recorded.\nOnly blocks with a free line to you, nothing behind walls.");
		cy = slider(x, cy, w, "Range", 8, 32, 1, () -> c().caveRange, v -> c().caveRange = (int) v,
			v -> (int) v + " blocks", "How far from you walls are recorded");
		cy = sw(x, cy, w, "Cave layer when underground", () -> c().autoCaves, v -> c().autoCaves = v,
			"The map opens with the cave layer when you are underground");
		if (dev.pox.poxmap.api.PoxMapApi.fullDetailRequested())
			cy = sw(x, cy, w, "Full detail (" + dev.pox.poxmap.api.PoxMapApi.fullDetailBy() + ")", () -> c().addonDetail, v -> c().addonDetail = v,
				"An add-on lets the map record everything the game has loaded: every floor under every roof and all caves of the loaded chunks, not only what you saw.");
		if (PoxMap.ticks > 0) cy = label(x, cy, w, String.format(Locale.ROOT, "Cost: %.2f ms per tick (surface %.2f, caves %.2f)",
			PoxMap.tickNanos / 1e6 / PoxMap.ticks, Capture.nanosSpent / 1e6 / PoxMap.ticks, CaveScan.nanosSpent / 1e6 / PoxMap.ticks));
		return finish(p, x, y, w, cy + 4);
	}

	private int waypointPanel(int x, int y, int w) {
		Panel p = root.add(new Panel("Waypoints"));
		int cy = y + 22;
		cy = sw(x, cy, w, "Beams in the world", () -> c().beams, v -> c().beams = v, "A light beam over every waypoint");
		cy = sw(x, cy, w, "Beams through walls", () -> c().beamsThroughWalls, v -> c().beamsThroughWalls = v,
			"Off: blocks in front hide the beam");
		cy = slider(x, cy, w, "Beam height", 8, 256, 8, () -> c().beamHeight, v -> c().beamHeight = (int) v,
			v -> (int) v + " blocks", "How tall the beams are");
		cy = sw(x, cy, w, "Name and distance", () -> c().labels, v -> c().labels = v, "A small label at every waypoint");
		cy = slider(x, cy, w, "Fade out near", 0, 32, 1, () -> c().fadeNear, v -> c().fadeNear = (int) v,
			v -> (int) v == 0 ? "Never" : (int) v + " blocks", "Beams and labels fade when you come this close");
		cy = slider(x, cy, w, "Show up to", 0, 10000, 250, () -> c().maxDistance, v -> c().maxDistance = (int) v,
			v -> (int) v == 0 ? "Any distance" : (int) v + " blocks", "Waypoints further away are not shown in the world");
		cy = sw(x, cy, w, "Death points", () -> c().deathPoints, v -> c().deathPoints = v, "A waypoint where you died");
		cy = slider(x, cy, w, "Keep death points", 1, 20, 1, () -> c().keepDeaths, v -> c().keepDeaths = (int) v,
			v -> "" + (int) v, "The oldest goes when there are more");
		cy = sw(x, cy, w, "Overworld / Nether (x/8)", () -> c().otherDimension, v -> c().otherDimension = v,
			"Overworld waypoints are shown in the Nether at the matching place (x/8) and the other way round (marked *)");
		return finish(p, x, y, w, cy + 4);
	}

	private int worldsPanel(int x, int y, int w) {
		Panel p = root.add(new Panel("Worlds"));
		int cy = y + 22;
		cy = choice(x, cy, w, "Server folder", new String[] {"Address", "List name", "Domain"}, () -> c().folderName, v -> {
			c().folderName = v;
			PoxMap.reopen();
		}, "Name of a server's map folder (like Xaero's maps):\nAddress = what you typed to join (Multiplayer_<address>)\n"
			+ "List name = its name in your server list\nDomain = play.example.net and mc.example.net share one map");
		cy = sw(x, cy, w, "Tell worlds apart by spawn", () -> c().worldsBySpawn, v -> { c().worldsBySpawn = v; PoxMap.reopen(); },
			"A server that sends you to other worlds under the same address (lobby, farm world ...) gets one map per world");
		cy = label(x, cy, w, "Folder: <game>/poxmap/<server>/<dimension>/<world>");
		return finish(p, x, y, w, cy + 4);
	}

	/** 1.13.0: the world's seed, for biomes and structures everywhere. */
	private int seedPanel(int x, int y, int w) {
		Panel p = root.add(new Panel("Seed"));
		int cy = y + 22;
		MinecraftClient mc = MinecraftClient.getInstance();
		boolean own = mc.getServer() != null && mc.world != null;
		if (own) {
			cy = label(x, cy, w, "Your own world: its seed is known.");
		} else if (MapStore.current() != null) {
			Long t = dev.pox.poxmap.seed.Seeds.typed();
			TextBox box = root.add(new TextBox(this, t == null ? "" : String.valueOf(t), 40));
			box.placeholder("The seed of this server's world");
			int bw = 46;
			box.bounds(x + 8, cy + 1, w - 16 - 2 * (bw + 4), 16);
			box.onEnter = () -> useSeed(box.text());
			root.add(new Button("Use", () -> useSeed(box.text())).tip("Use this seed for this server (also a text seed, like the game takes it)"))
				.bounds(x + w - 8 - 2 * bw - 4, cy, bw, 18);
			root.add(new Button("Clear", () -> { dev.pox.poxmap.seed.Seeds.setTyped(null); rebuild(); }).tip("Forget the seed for this server"))
				.bounds(x + w - 8 - bw, cy, bw, 18);
			cy += 22;
			cy = note(x, cy, w, "Saved for this server and world only. Without a seed nothing of this is shown.");
			cy = sw(x, cy, w, "Take the seed from other mods", () -> c().seedFromMods, v -> c().seedFromMods = v,
				"If another mod already knows the seed of this world, it is used when none is typed in");
		} else {
			cy = label(x, cy, w, "Join a world to set its seed.");
		}
		root.add(new LiveText(this::seedState, this::seedColor)).bounds(x + 8, cy, w - 16, 10);
		cy += 14;
		cy = sw(x, cy, w, "Biomes on the map", () -> c().seedBiomes, v -> c().seedBiomes = v, "Biome names (and colours in the plain window) everywhere");
		cy = choice(x, cy, w, "Biome look", new String[] {"Names", "Colours", "Both"}, () -> c().seedBiomeLook, v -> c().seedBiomeLook = v,
			"Plain window: names on the map, colours under it, or both.\nThe scroll draws biomes in ink (patterns and names).");
		cy = sw(x, cy, w, "Structures on the map", () -> c().seedStructures, v -> c().seedStructures = v,
			"Where villages, temples, monuments, strongholds ... start");
		cy = note(x, cy, w, "Worked out in the background from the seed, the way the game does it (also with the world "
			+ "generation of your installed mods). Load: processor low (short bursts when you look at a new area), disk none, graphics low.");
		cy = sw(x, cy, w, "Check against the real world", () -> c().seedCheck, v -> c().seedCheck = v,
			"Compares the biomes the server sends with the ones from the seed");
		cy = note(x, cy, w, "Mods or data packs only on the server, or other settings there, can make the world differ "
			+ "from the seed - the check shows how well it fits.");
		return finish(p, x, y, w, cy + 4);
	}

	private void useSeed(String text) {
		String t = text == null ? "" : text.trim();
		if (t.isEmpty()) {
			dev.pox.poxmap.seed.Seeds.setTyped(null);
		} else {
			long v;
			try {
				v = Long.parseLong(t);
			} catch (NumberFormatException e) {
				v = t.hashCode();   // a text seed, as the game turns it into a number
			}
			dev.pox.poxmap.seed.Seeds.setTyped(v);
			dev.pox.poxmap.seed.Seeds.ready();
		}
		rebuild();
	}

	private String seedState() {
		Long seed = dev.pox.poxmap.seed.Seeds.seed();
		if (seed == null) return "No seed.";
		String st = dev.pox.poxmap.seed.Seeds.state();
		if (!st.isEmpty()) return st;
		var src = dev.pox.poxmap.seed.Seeds.source();
		String from = switch (src) {
			case OWN_WORLD -> "Own world";
			case FROM_MOD -> "From another mod";
			default -> "Typed in";
		};
		Boolean hash = src == dev.pox.poxmap.seed.Seeds.Source.OWN_WORLD ? null : dev.pox.poxmap.seed.Seeds.fitsHash(seed);
		if (Boolean.FALSE.equals(hash)) return from + ": does not match the server's seed hash (wrong seed, or the server hides it)";
		int fit = dev.pox.poxmap.seed.Seeds.fitPercent();
		if (fit < 0) return from + ": " + seed + " - checking against the world...";
		return from + ": fits this world " + fit + "% (" + dev.pox.poxmap.seed.Seeds.checked() + " chunks checked)";
	}

	private int seedColor() {
		Long seed = dev.pox.poxmap.seed.Seeds.seed();
		if (seed == null) return Theme.TEXT_MUTED;
		var src = dev.pox.poxmap.seed.Seeds.source();
		if (src != dev.pox.poxmap.seed.Seeds.Source.OWN_WORLD && Boolean.FALSE.equals(dev.pox.poxmap.seed.Seeds.fitsHash(seed))) return Theme.CONFLICT;
		int fit = dev.pox.poxmap.seed.Seeds.fitPercent();
		if (fit < 0) return Theme.TEXT_DIM;
		return fit >= 90 ? Theme.GOOD : Theme.CONFLICT;
	}

	/** A line of text that is asked for every frame. */
	private static final class LiveText extends dev.pox.poxmap.ui.Comp {
		final java.util.function.Supplier<String> text;
		final java.util.function.IntSupplier color;

		LiveText(java.util.function.Supplier<String> text, java.util.function.IntSupplier color) {
			this.text = text;
			this.color = color;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.text(g, Gfx.trim(text.get(), w), x, y + 1, color.getAsInt());
		}
	}

	private int interfacePanel(int x, int y, int w) {
		Panel p = root.add(new Panel("Interface"));
		int cy = y + 22;
		cy = sw(x, cy, w, "Tooltips", () -> c().tooltips, v -> { c().tooltips = v; PoxMap.applyUiSettings(); }, null);
		cy = sw(x, cy, w, "Click sounds", () -> c().sounds, v -> { c().sounds = v; PoxMap.applyUiSettings(); }, null);
		cy = sw(x, cy, w, "Hover sounds", () -> c().hoverSounds, v -> { c().hoverSounds = v; PoxMap.applyUiSettings(); }, null);
		return finish(p, x, y, w, cy + 4);
	}

	// ------------------------------------------------------------------ helpers

	private int finish(Panel p, int x, int y, int w, int cy) {
		p.bounds(x, y, w, cy - y);
		root.children.remove(p);
		root.children.add(0, p);
		return cy;
	}

	/** A short explanation under a setting (dim, wrapped to the panel). */
	private int note(int x, int cy, int w, String text) {
		int max = w - 20;
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String next = line.length() == 0 ? word : line + " " + word;
			if (Gfx.width(next) > max && line.length() > 0) {
				root.add(new Panel.Text(line.toString(), Theme.TEXT_MUTED)).bounds(x + 10, cy, max, 10);
				cy += 10;
				line = new StringBuilder(word);
			} else line = new StringBuilder(next);
		}
		if (line.length() > 0) {
			root.add(new Panel.Text(line.toString(), Theme.TEXT_MUTED)).bounds(x + 10, cy, max, 10);
			cy += 10;
		}
		return cy + 4;
	}

	private int label(int x, int cy, int w, String text) {
		root.add(new Panel.Text(text, Theme.TEXT_DIM)).bounds(x + 8, cy + 2, w - 16, 10);
		return cy + 14;
	}

	private int sw(int x, int cy, int w, String label, BooleanSupplier get, Consumer<Boolean> set, String tip) {
		Switch s = root.add(new Switch(label, get, v -> {
			set.accept(v);
			Config.get().save();
		}));
		if (tip != null) s.desc(tip);
		s.bounds(x + 4, cy, w - 8, ROW);
		return cy + ROW;
	}

	private int slider(int x, int cy, int w, String label, double min, double max, double step, DoubleSupplier get, DoubleConsumer set,
			DoubleFunction<String> fmt, String tip) {
		Slider s = root.add(new Slider(label, min, max, step, get, set));
		s.fmt(fmt);
		s.onRelease = () -> Config.get().save();
		s.tip(label + "\n" + tip);
		s.bounds(x + 8, cy + 1, w - 16, SL);
		return cy + SL + GAP;
	}

	private int choice(int x, int cy, int w, String label, String[] options, IntSupplier get, IntConsumer set, String tip) {
		root.add(new Choice(label, options, get, v -> {
			set.accept(v);
			Config.get().save();
		}).tip(tip)).bounds(x + 4, cy, w - 8, ROW);
		return cy + ROW + 2;
	}

	/** Label and a row of option buttons (one is on). */
	private static final class Choice extends Comp {
		final String label;
		final String[] options;
		final IntSupplier get;
		final IntConsumer set;

		Choice(String label, String[] options, IntSupplier get, IntConsumer set) {
			this.label = label;
			this.options = options;
			this.get = get;
			this.set = set;
		}

		private int optW() {
			int m = 0;
			for (String o : options) m = Math.max(m, Gfx.width(o) + 10);
			return Math.min(m, (w - 60) / options.length);
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean hover = over(mx, my);
			if (hover) Gfx.fill(g, x, y, w, h, Theme.ROW_HOVER);
			int ow = optW(), bx = x + w - 2 - ow * options.length;
			Gfx.text(g, Gfx.trim(label, bx - x - 8), x + 4, y + (h - 8) / 2, hover ? Theme.WHITE : Theme.TEXT);
			int cur = get.getAsInt();
			for (int i = 0; i < options.length; i++) {
				boolean on = i == cur;
				int ox = bx + i * ow;
				Gfx.box(g, ox, y + 2, ow - 1, h - 4, on ? Theme.ACCENT : Theme.PANEL_LIGHT, on ? Theme.ACCENT : Theme.PANEL_BORDER);
				Gfx.textCentered(g, Gfx.trim(options[i], ow - 4), ox + ow / 2, y + (h - 8) / 2, on ? Theme.WHITE : Theme.TEXT_DIM);
			}
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			int ow = optW(), bx = x + w - 2 - ow * options.length;
			if (mx < bx) {
				set.accept((get.getAsInt() + 1) % options.length);
				return true;
			}
			int i = (int) ((mx - bx) / ow);
			if (i >= 0 && i < options.length) set.accept(i);
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	// ------------------------------------------------------------------ frame

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		Gfx.fill(g, 0, 0, width, TITLE_H, Theme.BG);
		titleBar.render(g, mx, my, delta);
		int sy = height - STATUS_H;
		Gfx.fill(g, 0, sy, width, STATUS_H, Theme.PANEL);
		Gfx.fill(g, 0, sy, width, 1, Theme.PANEL_BORDER);
		Gfx.text(g, Gfx.trim("Changes are saved immediately  -  keys: Options > Controls > PoxMap", width - 80), 8, sy + 4, Theme.TEXT_MUTED);
		Gfx.textRight(g, "Esc: back", width - 8, sy + 4, Theme.TEXT_MUTED);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
		if (!hasPopup() && contentH > height - TITLE_H - STATUS_H - 16) {
			Comp hit = root.hovered(mx, my);
			if (!(hit instanceof Slider)) {
				scrollY -= (int) Math.signum(vertical) * 20;
				rebuild();
				return true;
			}
		}
		return super.mouseScrolled(mx, my, horizontal, vertical);
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (!hasPopup() && (my < TITLE_H || my >= height - STATUS_H)) return true;
		return super.mouseClicked(mx, my, button);
	}

	@Override
	public void close() {
		Config.get().save();
		// came from a map window in another look: open the map in the chosen one
		if (parent instanceof MapScreen ms && (parent instanceof ScrollScreen) != (Config.get().look != 2)) {
			client.setScreen(MapScreen.open(ms.parent));
			return;
		}
		client.setScreen(parent);
	}
}
