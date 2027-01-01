package dev.pox.inventory;

import dev.pox.inventory.ui.Button;
import dev.pox.inventory.ui.Col;
import dev.pox.inventory.ui.Comp;
import dev.pox.inventory.ui.Gfx;
import dev.pox.inventory.ui.Icon;
import dev.pox.inventory.ui.KScreen;
import dev.pox.inventory.ui.Menu;
import dev.pox.inventory.ui.TextBox;
import dev.pox.inventory.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.Recipe;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Compact PoxInventory window (about the size of a large chest, the world stays visible).
 * Tabs: Storage (all remembered items as a chest grid), Craft (crafting planner), Stats (storage
 * statistics), Recent (received / lost items) and Farm (items per hour).
 */
public class SearchScreen extends KScreen {
	public static final int TAB_STORAGE = 0, TAB_CRAFT = 1, TAB_STATS = 2, TAB_RECENT = 3, TAB_FARM = 4, TAB_MAP = 5, TAB_TRADES = 6, TAB_TRACE = 7, TAB_REPAIR = 8, TAB_LIST = 9;
	private static final String[] TAB_NAMES = {"Storage", "Craft", "Stats", "Recent", "Farm", "Map", "Trades", "History", "Repair", "Collection list"};
	private static final Icon[] TAB_ICONS = {Icon.CHEST, Icon.GRID, Icon.CHART, Icon.CLOCK, Icon.BOLT, Icon.MAP, Icon.USER, Icon.LIST, Icon.SHIELD, Icon.PIN};
	private static final int[] TAB_ORDER = {TAB_STORAGE, TAB_CRAFT, TAB_MAP, TAB_STATS, TAB_RECENT, TAB_FARM, TAB_TRADES, TAB_REPAIR, TAB_LIST};
	private static final int COLS = 9, ROWS = 6, CELL = 18;
	private static final int W = 7 + COLS * CELL + 4 + 3 + 7, H = 182;

	private final Screen parent;
	private int tab;
	private static final String[] queries = new String[TAB_NAMES.length]; // one search text per tab (grows with the tabs)

	static {
		java.util.Arrays.fill(queries, "");
	}
	private static String traceId, traceName;
	private double lastMx, lastMy;
	private static boolean allDims, showLost;
	/** marked grid items: key -> {item id, name} */
	private static final Map<String, String[]> markedItems = new HashMap<>();
	private static final Set<String> markedKeys = markedItems.keySet();
	/** item ids highlighted automatically from the last search (not marked by hand) */
	private static final Set<String> autoFound = new HashSet<>();
	/** a mark was set or removed while this window was open: no automatic highlight on close */
	private boolean marksTouched;
	// craft tab
	private static String craftTarget;
	private static int craftRecipe;
	private static long craftAmount = 1;

	private int px, py, cx, cy, cw, ch;
	private TextBox query;
	private ItemGrid grid;
	private Lines lines;
	private String status = "", flash = "";
	private long flashUntil, lastLive;

	private static final Map<String, ItemStack> iconCache = new HashMap<>();

	public SearchScreen(Screen parent) {
		this(parent, TAB_STORAGE);
	}

	public SearchScreen(Screen parent, int tab) {
		super("PoxInventory");
		this.parent = parent;
		this.tab = tab;
		this.opaque = false;
		SlotFinder.active(); // marks whose time is over are cleared before the window shows them
	}

	// ------------------------------------------------------------------ helpers

	static ItemStack stack(String id) {
		return iconCache.computeIfAbsent(id, k -> {
			Identifier ident = Identifier.tryParse(k);
			Item item = ident == null ? null : Registries.ITEM.get(ident);
			return item == null ? ItemStack.EMPTY : new ItemStack(item);
		});
	}

	/** The mark time is over: items no longer count as marked (the search window shows them unmarked again). */
	static void marksExpired() {
		markedItems.clear();
		autoFound.clear();
	}

	private static boolean holds(List<StorageMemory.Rec> items, String id, String name) {
		if (items != null) for (StorageMemory.Rec r : items) if (r.id.equals(id) && (name == null || name.equals(r.name))) return true;
		return false;
	}

	/**
	 * Called when a container was saved after a visit: marked items taken out of it lose their mark when no other
	 * remembered container holds them, and the container loses its world marker when it holds no marked item any more.
	 */
	static void onContainerSaved(StorageMemory.Entry e, List<StorageMemory.Rec> before) {
		if ((markedItems.isEmpty() && autoFound.isEmpty()) || before == null) return;
		List<StorageMemory.Entry> all = null;
		boolean taken = false;
		for (java.util.Iterator<Map.Entry<String, String[]>> it = markedItems.entrySet().iterator(); it.hasNext(); ) {
			String[] v = it.next().getValue();
			if (!holds(before, v[0], v[1]) || holds(e.items, v[0], v[1])) continue;
			taken = true;
			if (all == null) all = StorageMemory.all();
			boolean elsewhere = false;
			for (StorageMemory.Entry o : all) if (o != e && holds(o.items, v[0], v[1])) { elsewhere = true; break; }
			if (!elsewhere) {
				it.remove();
				SlotFinder.forget(v[0], v[1]);
			}
		}
		for (java.util.Iterator<String> it = autoFound.iterator(); it.hasNext(); ) {
			String id = it.next();
			if (!holds(before, id, null) || holds(e.items, id, null)) continue;
			taken = true;
			if (all == null) all = StorageMemory.all();
			boolean elsewhere = false;
			for (StorageMemory.Entry o : all) if (o != e && holds(o.items, id, null)) { elsewhere = true; break; }
			if (!elsewhere) {
				it.remove();
				SlotFinder.forget(id, null);
			}
		}
		if (!taken || e.pos == StorageMemory.NONE) return;
		for (String[] v : markedItems.values()) if (holds(e.items, v[0], v[1])) return;
		for (String id : autoFound) if (holds(e.items, id, null)) return;
		Highlighter.unmark(e.pos);
		if (e.partner != StorageMemory.NONE) Highlighter.unmark(e.partner);
	}

	private static String modOf(String id) {
		int c = id.indexOf(':');
		return c < 0 ? "minecraft" : id.substring(0, c);
	}

	/** Position of the item in the item registry (creative / JEI order), unknown items last. */
	private static int rawId(String id) {
		Identifier ident = Identifier.tryParse(id);
		return ident == null || !Registries.ITEM.containsId(ident) ? Integer.MAX_VALUE : Registries.ITEM.getRawId(Registries.ITEM.get(ident));
	}

	static String where(StorageMemory.Entry e, double dist) {
		if (e.isEnder()) return "any ender chest";
		if (dist >= 0) return Math.round(dist) + " m";
		String d = e.dim;
		int c = d.indexOf(':');
		String name = c >= 0 ? d.substring(c + 1) : d;
		return switch (name) {
			case "the_nether" -> "Nether";
			case "the_end" -> "The End";
			case "overworld" -> "Overworld";
			default -> name;
		};
	}

	static String age(long time) {
		long s = Math.max(0, (System.currentTimeMillis() - time) / 1000);
		if (s < 60) return "now";
		if (s < 3600) return (s / 60) + " min";
		if (s < 86400) return (s / 3600) + " h";
		return (s / 86400) + " d";
	}

	static String shortCount(long n) {
		if (n < 1000) return String.valueOf(n);
		if (n < 10_000) return String.format("%.1fk", n / 1000.0).replace(",", ".");
		if (n < 1_000_000) return (n / 1000) + "k";
		return String.format("%.1fM", n / 1_000_000.0).replace(",", ".");
	}

	static String grouped(long n) {
		StringBuilder b = new StringBuilder(Long.toString(n));
		for (int i = b.length() - 3; i > 0; i -= 3) b.insert(i, ',');
		return b.toString();
	}

	static double dist(StorageMemory.Entry e) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (e.isEnder() || !e.dim.equals(StorageMemory.currentDim()) || mc.player == null) return -1;
		BlockPos bp = e.blockPos();
		return Math.sqrt(mc.player.getPos().squaredDistanceTo(bp.getX() + 0.5, bp.getY() + 0.5, bp.getZ() + 0.5));
	}

	static boolean matches(StorageMemory.Entry e, StorageMemory.Rec r, String q) {
		if (q.startsWith("@")) {
			String ns = q.substring(1);
			return !ns.isEmpty() && r.id.startsWith(ns);
		}
		return r.name.toLowerCase().contains(q) || r.id.contains(q)
			|| (r.extra != null && r.extra.toLowerCase().contains(q))
			|| (r.inside != null && r.inside.toLowerCase().contains(q))
			|| (e.label != null && !e.label.isEmpty() && e.label.toLowerCase().contains(q))
			|| noteMatches(r, q);
	}

	private static boolean noteMatches(StorageMemory.Rec r, String q) {
		if (!Config.itemNotes) return false;
		String n = ItemNotes.get(r.id, r.name);
		return n != null && n.toLowerCase().contains(q);
	}

	private void flash(String s) {
		flash = s;
		flashUntil = System.currentTimeMillis() + 3000;
	}

	/** Marks every container (this dimension) holding one of the ids. */
	private void markIds(List<String> ids) {
		for (String id : ids) SlotFinder.find(id, null);
		Set<String> set = new HashSet<>(ids);
		int n = 0;
		double nearest = Double.MAX_VALUE;
		for (StorageMemory.Entry e : StorageMemory.all()) {
			double d = dist(e);
			if (d < 0) continue;
			for (StorageMemory.Rec r : e.items) {
				if (set.contains(r.id)) {
					Highlighter.mark(e);
					n++;
					nearest = Math.min(nearest, d);
					break;
				}
			}
		}
		flash(n == 0 ? "Not stored in this dimension" : "Marked " + n + (n == 1 ? " container" : " containers") + ", nearest " + Math.round(nearest) + " m");
	}

	// ------------------------------------------------------------------ storage data

	/** One item kind across all remembered containers. */
	static final class GridItem {
		String key, id, name, extra;
		ItemStack icon;
		long total, newest;
		double nearest = Double.MAX_VALUE;
		final List<Loc> locs = new ArrayList<>();
	}

	record Loc(StorageMemory.Entry entry, String inside, long count, double dist) {}

	private List<GridItem> collect(String q) {
		String dim = StorageMemory.currentDim();
		Map<String, GridItem> map = new LinkedHashMap<>();
		for (StorageMemory.Entry e : StorageMemory.all()) {
			boolean here = e.isEnder() || e.dim.equals(dim);
			if (!here && !allDims) continue;
			double d = dist(e);
			for (StorageMemory.Rec r : e.items) {
				if (!q.isEmpty() && !matches(e, r, q)) continue;
				String k = r.id + "|" + r.name + "|" + (r.extra == null ? "" : r.extra) + "|" + (r.look == null ? "" : r.look);
				GridItem gi = map.get(k);
				if (gi == null) {
					gi = new GridItem();
					gi.key = k;
					gi.id = r.id;
					gi.name = r.name;
					gi.extra = r.extra;
					ItemStack lk = StorageMemory.lookStack(r.look);
					gi.icon = lk != null && !lk.isEmpty() ? lk : stack(r.id);
					map.put(k, gi);
				}
				gi.total += r.count;
				gi.newest = Math.max(gi.newest, e.time);
				if (d >= 0) gi.nearest = Math.min(gi.nearest, d);
				gi.locs.add(new Loc(e, r.inside, r.count, d));
			}
		}
		List<GridItem> list = new ArrayList<>(map.values());
		Comparator<GridItem> byName = Comparator.comparing(g -> g.name.toLowerCase());
		list.sort(switch (Config.searchSort) {
			case 1 -> byName;
			case 2 -> Comparator.<GridItem>comparingDouble(g -> g.nearest).thenComparing(byName);
			// like JEI: Minecraft first, then mods A to Z, inside a mod the game's own (registry) order
			case 3 -> Comparator.<GridItem>comparingInt(g -> modOf(g.id).equals("minecraft") ? 0 : 1)
				.thenComparing(g -> modOf(g.id))
				.thenComparingInt(g -> rawId(g.id))
				.thenComparing(byName)
				.thenComparing(g -> g.key);
			case 4 -> Comparator.<GridItem>comparingLong(g -> -g.newest).thenComparing(byName);
			default -> Comparator.<GridItem>comparingLong(g -> -g.total).thenComparing(byName);
		});
		for (GridItem gi : list) gi.locs.sort(Comparator.comparingDouble(l -> l.dist < 0 ? Double.MAX_VALUE : l.dist));
		return list;
	}

	private String storageTooltip(GridItem gi) {
		StringBuilder b = new StringBuilder(gi.name);
		if (gi.extra != null && !gi.extra.isEmpty()) b.append('\n').append(Gfx.trim(gi.extra.split(" \\| ")[0], 180));
		b.append("\nTotal: ").append(grouped(gi.total));
		int shown = 0;
		for (Loc l : gi.locs) {
			if (shown++ == 5) {
				b.append("\n+").append(gi.locs.size() - 5).append(" more");
				break;
			}
			String name = StorageMemory.nameOf(l.entry);
			if (l.inside != null) name += " > " + l.inside;
			b.append("\n").append(Gfx.trim(name, 120)).append(" · ").append(where(l.entry, l.dist)).append(": ").append(grouped(l.count));
		}
		b.append(markedKeys.contains(gi.key) ? "\nClick: remove mark" : "\nClick: mark in the world");
		String note = Config.itemNotes ? ItemNotes.get(gi.id, gi.name) : null;
		if (note != null) b.append("\nNote: ").append(Gfx.trim(note, 180));
		b.append("\nRight click: list, fetch, note, history ...");
		return b.toString();
	}

	private void storageClick(GridItem gi, int button) {
		if (button == 1) {
			boolean craftable = CraftPlanner.targets().containsKey(gi.id);
			Menu menu = new Menu((int) lastMx, (int) lastMy);
			menu.item(markedKeys.contains(gi.key) ? "Remove mark" : "Mark containers", null, () -> storageClick(gi, 0));
			menu.item("History", null, () -> {
				traceId = gi.id;
				traceName = gi.name;
				switchTab(TAB_TRACE);
			});
			menu.item("Plan crafting", null, () -> openCraft(gi.id), () -> craftable);
			menu.item("Show on map", null, () -> {
				queries[TAB_MAP] = gi.name;
				switchTab(TAB_MAP);
			});
			int stackSize = gi.icon == null || gi.icon.isEmpty() ? 64 : gi.icon.getMaxCount();
			menu.item("Add to collection list", null, () -> {
				CollectList.add(gi.id, gi.name, null, (int) Math.min(stackSize, gi.total));
				flash("Added to the collection list");
			});
			menu.item("Fetch 1 stack nearby", null, () -> fetchNearby(gi, stackSize));
			menu.item("Fetch all nearby", null, () -> fetchNearby(gi, (int) Math.min(Integer.MAX_VALUE, gi.total)));
			menu.item("Note ...", null, () -> {
				if (gi.icon != null && !gi.icon.isEmpty()) client.setScreen(new NoteScreen(this, gi.icon, gi.id, gi.name));
			}, () -> Config.itemNotes);
			openPopup(menu);
			return;
		}
		if (markedKeys.remove(gi.key)) {
			marksTouched = true;
			SlotFinder.forget(gi.id, gi.name);
			autoFound.remove(gi.id);
			// keep the world marker of containers that also hold another still marked item
			Set<StorageMemory.Entry> keep = new HashSet<>();
			if (grid != null) for (GridItem o : grid.items) if (markedKeys.contains(o.key)) for (Loc l : o.locs) keep.add(l.entry);
			for (Loc l : gi.locs) if (l.entry.pos != StorageMemory.NONE && !keep.contains(l.entry)) Highlighter.unmark(l.entry.pos);
			flash("Mark removed");
			return;
		}
		int n = 0;
		Set<StorageMemory.Entry> done = new HashSet<>();
		for (Loc l : gi.locs) {
			if (l.dist >= 0 && done.add(l.entry)) {
				Highlighter.mark(l.entry);
				n++;
			}
		}
		if (n == 0) {
			flash(gi.locs.get(0).entry.isEnder() ? "It is in your ender chest" : "Not in this dimension");
			return;
		}
		markedItems.put(gi.key, new String[] {gi.id, gi.name});
		marksTouched = true;
		autoFound.remove(gi.id);
		SlotFinder.find(gi.id, gi.name);
		flash("Marked " + n + (n == 1 ? " container" : " containers") + ", nearest " + Math.round(gi.nearest) + " m");
	}

	private void openCraft(String id) {
		craftTarget = id;
		craftRecipe = 0;
		craftAmount = 1;
		switchTab(TAB_CRAFT);
	}

	// ------------------------------------------------------------------ layout

	private void switchTab(int t) {
		tab = t;
		rebuild();
	}

	@Override
	protected void build() {
		px = (width - W) / 2;
		py = Math.max(4, (height - H) / 2);
		cx = px + 7;
		cy = py + 55;
		cw = COLS * CELL + 6;
		ch = ROWS * CELL;
		int x = cx, y = py;
		grid = null;
		lines = null;

		int tabStep = TAB_ORDER.length > 7 ? 15 : 17;
		for (int i = 0; i < TAB_ORDER.length; i++) root.add(new Tab(TAB_ORDER[i])).bounds(px + 4 + i * tabStep, y + 2, tabStep - 1, 15);
		root.add(new Button(Icon.GEAR, () -> client.setScreen(new SettingsScreen(this))).tip("Settings"))
			.bounds(px + W - 4 - 32, y + 2, 15, 15);
		root.add(new Button(Icon.CLOSE, this::close).tip("Close  [Esc]")).bounds(px + W - 4 - 15, y + 2, 15, 15);

		int ty = y + 21;
		int boxW = COLS * CELL + 7 - 18;
		boolean craftDetail = tab == TAB_CRAFT && craftTarget != null && CraftPlanner.targets().containsKey(craftTarget);
		query = null;
		if (tab != TAB_STATS && tab != TAB_FARM && tab != TAB_TRACE && tab != TAB_LIST && !craftDetail) {
			query = root.add(new TextBox(this, queries[tab], 60));
			query.placeholder(switch (tab) {
				case TAB_STORAGE -> "Search name, ID or @mod";
				case TAB_CRAFT -> "Item to craft";
				case TAB_MAP -> "Highlight containers with ...";
				case TAB_TRADES -> "Search trades, e.g. mending";
				case TAB_REPAIR -> "Filter damaged items";
				default -> "Filter";
			});
			query.bounds(x, ty, tab == TAB_CRAFT || tab == TAB_TRADES || tab == TAB_REPAIR ? COLS * CELL + 7 : tab == TAB_STORAGE ? boxW - 18 : boxW, 16);
			query.onChange(s -> {
				queries[tab] = s;
				refresh();
			});
		}

		switch (tab) {
			case TAB_STORAGE -> {
				root.add(new Button(Icon.MAP, () -> {
					allDims = !allDims;
					refresh();
				}).activeWhen(() -> allDims).tip("All dimensions\nAlso show items stored in other dimensions."))
					.bounds(x + boxW + 2, ty, 16, 16);
				root.add(new Button(Icon.COPY, this::exportList).tip("Copy list\nCopies the items shown (with amount and\nwhere they are) to the clipboard."))
					.bounds(x + boxW - 16, ty, 16, 16);
				root.add(new SortRow()).bounds(x, y + 40, cw, 12);
				grid = root.add(new ItemGrid(this::storageTooltip, this::storageClick));
				grid.empty = () -> StorageMemory.all().isEmpty() ? "Open chests to remember them" : "Nothing found";
			}
			case TAB_CRAFT -> {
				if (craftDetail) buildCraftDetail(x, ty);
				else {
					root.add(new InfoRow(() -> "Choose an item to plan its crafting")).bounds(x, y + 40, cw, 12);
					grid = root.add(new ItemGrid(gi -> gi.name + "\nClick: plan crafting", (gi, b) -> openCraft(gi.id)));
					grid.empty = () -> "No recipe found";
					grid.showCounts = false;
				}
			}
			case TAB_STATS -> {
				root.add(new InfoRow(() -> "Remembered containers of this world")).bounds(x, ty + 3, cw, 12);
				lines = root.add(new Lines());
				lines.bounds(x, ty + 18, cw, ch + 16);
			}
			case TAB_RECENT -> {
				root.add(new Button(Icon.TRASH, () -> {
					if (showLost) Pickups.clearLost();
					else Pickups.clearHistory();
					refresh();
				}).tip("Clear this list")).bounds(x + boxW + 2, ty, 16, 16);
				root.add(new Segment()).bounds(x, y + 40, cw, 12);
				lines = root.add(new Lines());
			}
			case TAB_FARM -> {
				Button start = new Button(Pickups.farmRunning ? "Pause" : (Pickups.farmStart == 0 ? "Start" : "Resume"), () -> {
					Pickups.farmToggle();
					rebuild();
				}).withIcon(Pickups.farmRunning ? Icon.PAUSE : Icon.PLAY);
				if (!Pickups.farmRunning) start.style(Button.Style.ACCENT);
				root.add(start).bounds(x, ty, 74, 16);
				root.add(new Button("Reset", () -> {
					Pickups.farmReset();
					rebuild();
				}).withIcon(Icon.RESET)).bounds(x + 78, ty, 64, 16);
				root.add(new InfoRow(() -> {
					long ms = Pickups.farmElapsed();
					long total = 0;
					for (Pickups.Pick p : Pickups.farm.values()) total += p.count;
					String time = String.format("%d:%02d:%02d", ms / 3600000, (ms / 60000) % 60, (ms / 1000) % 60);
					String rate = ms > 5000 ? shortCount(Math.round(total * 3600000.0 / ms)) + "/h" : "-";
					String state = Pickups.farmRunning ? "Running " : (Pickups.farmStart == 0 ? "Not started " : "Paused ");
					return state + time + " · " + shortCount(total) + " items · " + rate;
				})).bounds(x, y + 40, cw, 12);
				lines = root.add(new Lines());
			}
			case TAB_MAP -> {
				root.add(new Button(Icon.HOME, () -> {
					MapView.panX = 0;
					MapView.panZ = 0;
				}).tip("Centre on you")).bounds(x + boxW + 2, ty, 16, 16);
				root.add(new InfoRow(() -> "Drag, wheel to zoom, click to mark")).bounds(x, y + 40, cw, 12);
				root.add(new MapView()).bounds(cx, cy, cw, ch);
			}
			case TAB_TRADES -> {
				root.add(new InfoRow(() -> "Villagers whose trades you have opened")).bounds(x, y + 40, cw, 12);
				lines = root.add(new Lines());
			}
			case TAB_REPAIR -> {
				root.add(new InfoRow(() -> "Damaged tools and armour, most worn first")).bounds(x, y + 40, cw, 12);
				lines = root.add(new Lines());
			}
			case TAB_LIST -> {
				int bw = (COLS * CELL + 7 - 18 - 4) / 2;
				root.add(new Button("Route", () -> {
					int n = CollectList.route();
					flash(n == 0 ? "Nothing on the list is stored in this dimension" : "Marked " + n + (n == 1 ? " container" : " containers") + " in walking order");
				}).withIcon(Icon.MAP).tip("Marks the containers with the items\nnumbered #1, #2 ... in a short walking order.")).bounds(x, ty, bw, 16);
				root.add(new Button("Fetch nearby", () -> {
					List<CollectList.Want> miss = CollectList.missing();
					if (miss.isEmpty()) {
						flash("You have everything");
						return;
					}
					client.setScreen(null);
					NearbyChests.fetch(client, miss);
				}).withIcon(Icon.DOWNLOAD).tip("Takes what is still missing from the\nremembered containers in reach.\n(Setting \"Nearby containers\")")).bounds(x + bw + 2, ty, bw, 16);
				root.add(new Button(Icon.TRASH, () -> {
					CollectList.clear();
					refresh();
				}).tip("Clear the list")).bounds(x + COLS * CELL + 7 - 16, ty, 16, 16);
				root.add(new InfoRow(() -> "Add items: right click them in Storage or Craft")).bounds(x, y + 40, cw, 12);
				lines = root.add(new Lines());
			}
			case TAB_TRACE -> {
				root.add(new Button(Icon.UNDO, () -> switchTab(TAB_STORAGE)).tip("Back to storage")).bounds(x, ty, 16, 16);
				ItemStack icon = stack(traceId == null ? "minecraft:air" : traceId);
				root.add(new Comp() {
					@Override
					public void render(DrawContext g, int mx, int my, float d) {
						g.drawItem(icon, x, y);
						Gfx.text(g, Gfx.trim(traceName == null ? "" : traceName, w - 20), x + 19, y + 4, Theme.WHITE);
					}
				}).bounds(x + 20, ty, cw - 20, 16);
				root.add(new InfoRow(() -> "Where this item was seen, stored and taken")).bounds(x, y + 40, cw, 12);
				lines = root.add(new Lines());
			}
			default -> { }
		}
		if (grid != null) grid.bounds(cx, cy, cw, ch);
		if (lines != null && tab != TAB_STATS) lines.bounds(cx, cy, cw, ch);
		root.add(new Footer()).bounds(cx, py + H - 15, cw, 11);
		refresh();
	}

	private void buildCraftDetail(int x, int ty) {
		CraftPlanner.Target t = CraftPlanner.targets().get(craftTarget);
		int right = x + COLS * CELL + 7;
		root.add(new Button(Icon.UNDO, () -> {
			craftTarget = null;
			rebuild();
		}).tip("Back to the item list")).bounds(x, ty, 16, 16);
		root.add(new Comp() {
			@Override
			public void render(DrawContext g, int mx, int my, float d) {
				g.drawItem(t.icon, x, y);
				Gfx.text(g, Gfx.trim(t.name, w - 20), x + 19, y + 4, Theme.WHITE);
			}
		}).bounds(x + 20, ty, right - 16 - 30 - 16 - 4 - (x + 20), 16);
		root.add(new Button(Icon.MINUS, () -> {
			craftAmount = Math.max(1, craftAmount - (Screen.hasShiftDown() ? 16 : 1));
			refresh();
		}).tip("Less  (Shift: -16)")).bounds(right - 16 - 30 - 16, ty, 16, 16);
		root.add(new Comp() {
			@Override
			public void render(DrawContext g, int mx, int my, float d) {
				Gfx.box(g, x, y, w, h, Theme.INPUT_BG, Theme.PANEL_BORDER);
				Gfx.textCentered(g, "x" + craftAmount, x + w / 2, y + 4, Theme.TEXT);
			}

			@Override
			public boolean scroll(double mx, double my, double a) {
				craftAmount = Math.max(1, Math.min(9999, craftAmount + (a > 0 ? 1 : -1)));
				refresh();
				return true;
			}

			@Override
			public String tooltipAt(double mx, double my) {
				return "Amount  (mouse wheel)";
			}
		}).bounds(right - 16 - 30, ty, 30, 16);
		root.add(new Button(Icon.PLUS, () -> {
			craftAmount = Math.min(9999, craftAmount + (Screen.hasShiftDown() ? 16 : 1));
			refresh();
		}).tip("More  (Shift: +16)")).bounds(right - 16, ty, 16, 16);
		root.add(new InfoRow(() -> {
			int n = t.recipes.size();
			Recipe<?> r = t.recipes.get(Math.floorMod(craftRecipe, n));
			long per = CraftPlanner.resultCount(r);
			long crafts = (craftAmount + per - 1) / per;
			return crafts + (crafts == 1 ? " craft" : " crafts") + (per > 1 ? " (" + per + " each)" : "")
				+ (n > 1 ? " · recipe " + (Math.floorMod(craftRecipe, n) + 1) + "/" + n : "");
		}) {
			@Override
			public boolean click(double mx, double my, int b) {
				craftRecipe += b == 1 ? -1 : 1;
				refresh();
				return true;
			}

			@Override
			public String tooltipAt(double mx, double my) {
				return t.recipes.size() > 1 ? "Click: next recipe, right click: previous" : null;
			}
		}).bounds(x, py + 40, cw, 12);
		lines = root.add(new Lines());
	}

	// ------------------------------------------------------------------ data per tab

	private void refresh() {
		String q = query == null ? "" : query.text().trim().toLowerCase();
		status = "";
		switch (tab) {
			case TAB_STORAGE -> {
				grid.items = collect(q);
				grid.clampScroll();
				long total = 0;
				for (GridItem gi : grid.items) total += gi.total;
				if (!grid.items.isEmpty()) status = grid.items.size() + " kinds · " + shortCount(total) + " items · " + StorageMemory.all().size() + " cont.";
			}
			case TAB_CRAFT -> {
				if (grid != null) {
					List<GridItem> list = new ArrayList<>();
					for (CraftPlanner.Target t : CraftPlanner.targets().values()) {
						if (!q.isEmpty() && !t.name.toLowerCase().contains(q) && !t.id.contains(q)) continue;
						GridItem gi = new GridItem();
						gi.key = t.id;
						gi.id = t.id;
						gi.name = t.name;
						gi.icon = t.icon;
						list.add(gi);
					}
					list.sort(Comparator.comparing(g -> g.name.toLowerCase()));
					grid.items = list;
					grid.clampScroll();
					status = list.size() + " craftable items";
				} else if (lines != null) refreshCraft();
			}
			case TAB_STATS -> refreshStats();
			case TAB_TRADES -> refreshTrades(q);
			case TAB_REPAIR -> refreshRepair(q);
			case TAB_LIST -> refreshList();
			case TAB_TRACE -> refreshTrace();
			case TAB_MAP -> status = StorageMemory.all().size() + " containers remembered";
			case TAB_RECENT -> {
				List<Line> l = new ArrayList<>();
				List<Pickups.Pick> src = showLost ? Pickups.lost : Pickups.history;
				for (Pickups.Pick p : src) {
					if (!q.isEmpty() && !p.name.toLowerCase().contains(q) && !p.id.contains(q)) continue;
					Line line = Line.item(p.icon, p.name, (showLost ? "-" : "+") + p.count + "  " + age(p.time));
					line.rightColor = showLost ? Theme.DANGER : Theme.GOOD;
					if (showLost && p.reason != null) line.sub = p.reason;
					line.tip = p.name + (showLost ? "\nLost: " + p.reason : "") + "\nClick: show in storage";
					line.onClick = b -> {
						queries[TAB_STORAGE] = p.name;
						switchTab(TAB_STORAGE);
					};
					l.add(line);
				}
				lines.set(l, src.isEmpty() ? (showLost ? "Nothing lost so far" : "No items received yet") : "Nothing found");
				status = src.size() + (showLost ? " losses" : " entries") + " this session";
			}
			case TAB_FARM -> {
				List<Pickups.Pick> picks = new ArrayList<>(Pickups.farm.values());
				picks.sort(Comparator.comparingLong(p -> -p.count));
				long ms = Pickups.farmElapsed();
				List<Line> l = new ArrayList<>();
				for (Pickups.Pick p : picks) {
					String rate = ms > 5000 ? "  " + shortCount(Math.round(p.count * 3600000.0 / ms)) + "/h" : "";
					l.add(Line.item(p.icon, p.name, "x" + shortCount(p.count) + rate));
				}
				lines.set(l, Pickups.farmStart == 0 ? "Press Start, then farm" : "No items yet");
				status = "Counts items arriving in your inventory";
			}
			default -> { }
		}
	}

	private void refreshCraft() {
		CraftPlanner.Target t = CraftPlanner.targets().get(craftTarget);
		Recipe<?> r = t.recipes.get(Math.floorMod(craftRecipe, t.recipes.size()));
		List<CraftPlanner.Need> needs = CraftPlanner.plan(r, craftAmount);
		List<Line> l = new ArrayList<>();
		long missing = 0;
		for (CraftPlanner.Need n : needs) {
			long miss = n.missing();
			missing += miss;
			String right = miss > 0 ? "missing " + grouped(miss) : (n.inventory >= n.need ? "in inventory" : "in storage");
			Line line = Line.item(n.icon, grouped(n.need) + "x " + n.name, right);
			line.rightColor = miss > 0 ? Theme.DANGER : (n.inventory >= n.need ? Theme.GOOD : Theme.ACCENT_LIGHT);
			line.tip = n.name + "\nNeeded: " + grouped(n.need) + "\nInventory: " + grouped(n.inventory)
				+ "\nStorage: " + grouped(n.storage) + (miss > 0 ? "\nMissing: " + grouped(miss) : "")
				+ (n.storage > 0 ? "\nClick: mark containers" : "");
			line.onClick = b -> {
				if (n.storage > 0) markIds(n.ids);
			};
			l.add(line);
		}
		if (!needs.isEmpty()) {
			Line add = Line.text("+ Add what is in storage to the collection list", null);
			add.tip = "Puts the ingredients you still have to fetch\nfrom your containers on the collection list.";
			add.onClick = b -> {
				int n = 0;
				for (CraftPlanner.Need nd : needs) {
					long fetch = Math.min(nd.storage, Math.max(0, nd.need - nd.inventory));
					if (fetch <= 0 || nd.ids.isEmpty()) continue;
					CollectList.add(nd.ids.get(0), nd.name, null, (int) Math.min(Integer.MAX_VALUE, fetch));
					n++;
				}
				flash(n == 0 ? "Nothing to fetch from storage" : n + (n == 1 ? " item" : " items") + " added to the collection list");
			};
			l.add(add);
		}
		lines.set(l, "This recipe has no ingredients");
		status = missing == 0 ? "You have everything" : grouped(missing) + " items missing";
	}

	private void fetchNearby(GridItem gi, int amount) {
		CollectList.Want w = new CollectList.Want();
		w.id = gi.id;
		w.name = gi.name;
		w.amount = Math.max(1, amount);
		client.setScreen(null);
		NearbyChests.fetch(client, List.of(w));
	}

	/** Copies the shown storage items (amount, where) to the clipboard, e.g. for selling. */
	private void exportList() {
		if (grid == null || grid.items.isEmpty()) {
			flash("Nothing to copy");
			return;
		}
		StringBuilder b = new StringBuilder();
		for (GridItem gi : grid.items) {
			b.append(grouped(gi.total)).append("x ").append(gi.name);
			String note = Config.itemNotes ? ItemNotes.get(gi.id, gi.name) : null;
			if (note != null) b.append("  (").append(note).append(')');
			b.append('\n');
			for (Loc l : gi.locs) {
				String name = StorageMemory.nameOf(l.entry);
				if (l.inside != null) name += " > " + l.inside;
				b.append("    ").append(grouped(l.count)).append("  ").append(name);
				if (!l.entry.isEnder() && l.entry.pos != StorageMemory.NONE) {
					BlockPos p = l.entry.blockPos();
					b.append(" (").append(p.getX()).append(' ').append(p.getY()).append(' ').append(p.getZ()).append(')');
				}
				b.append('\n');
			}
		}
		client.keyboard.setClipboard(b.toString());
		flash("Copied " + grid.items.size() + " items to the clipboard");
	}

	private void refreshRepair(String q) {
		List<Line> l = new ArrayList<>();
		record Worn(Line line, float pct) {}
		List<Worn> worn = new ArrayList<>();
		if (client.player != null) {
			net.minecraft.entity.player.PlayerInventory inv = client.player.getInventory();
			for (int i = 0; i < inv.size(); i++) {
				ItemStack st = inv.getStack(i);
				if (st.isEmpty() || !st.isDamageable() || st.getDamage() <= 0) continue;
				String name = st.getName().getString();
				if (!q.isEmpty() && !name.toLowerCase().contains(q)) continue;
				int max = st.getMaxDamage(), left = max - st.getDamage();
				worn.add(new Worn(repairLine(st, name, left, max, StorageMemory.hasMending(st), i >= 36 ? "Worn now" : "Inventory", null), left / (float) max));
			}
		}
		for (StorageMemory.Entry e : StorageMemory.all()) {
			for (StorageMemory.Rec r : e.items) {
				if (r.maxDur <= 0) continue;
				if (!q.isEmpty() && !r.name.toLowerCase().contains(q) && !r.id.contains(q)) continue;
				double d = dist(e);
				String where = StorageMemory.nameOf(e) + (r.inside != null ? " > " + r.inside : "") + " · " + where(e, d);
				ItemStack icon = StorageTools.icon(r);
				for (int k = 0; k < r.count; k++)
					worn.add(new Worn(repairLine(icon, r.name, r.dur, r.maxDur, r.mending, where, d >= 0 ? e : null), r.dur / (float) r.maxDur));
			}
		}
		worn.sort(Comparator.comparingDouble(Worn::pct));
		for (Worn w : worn) l.add(w.line());
		lines.set(l, "Nothing is damaged");
		status = worn.isEmpty() ? "" : worn.size() + (worn.size() == 1 ? " damaged item" : " damaged items");
	}

	private Line repairLine(ItemStack icon, String name, int left, int max, boolean mending, String where, StorageMemory.Entry markable) {
		float pct = max <= 0 ? 1f : left / (float) max;
		Line line = Line.item(icon, name, Math.round(pct * 100) + "%");
		line.sub = where + (mending ? " · Mending" : "");
		line.bar = pct;
		line.barColor = pct < 0.15f ? Theme.DANGER : pct < 0.4f ? Theme.CONFLICT : Theme.GOOD;
		line.rightColor = line.barColor;
		line.tip = name + "\nDurability: " + left + " / " + max + (mending ? "\nHas Mending" : "") + "\n" + where
			+ (markable != null ? "\nClick: mark the container" : "");
		if (markable != null) line.onClick = b -> {
			Highlighter.mark(markable);
			flash("Marked " + StorageMemory.nameOf(markable));
		};
		return line;
	}

	private void refreshList() {
		List<Line> l = new ArrayList<>();
		int done = 0;
		Map<String, Long> stored = new HashMap<>();
		for (StorageMemory.Entry e : StorageMemory.all())
			for (StorageMemory.Rec r : e.items) stored.merge(r.id + "|" + r.name, (long) r.count, Long::sum);
		for (CollectList.Want w : CollectList.list()) {
			int have = CollectList.have(w);
			boolean ok = have >= w.amount;
			if (ok) done++;
			StorageMemory.Rec fake = new StorageMemory.Rec();
			fake.id = w.id;
			fake.look = w.look;
			Line line = Line.item(StorageTools.icon(fake), grouped(w.amount) + "x " + w.name, ok ? "\u2714 done" : grouped(have) + " / " + grouped(w.amount));
			line.rightColor = ok ? Theme.GOOD : Theme.TEXT_DIM;
			long st = stored.getOrDefault(w.id + "|" + w.name, 0L);
			line.sub = ok ? "in your inventory" : (st > 0 ? grouped(st) + " in storage" : "not in storage");
			line.bar = Math.min(1f, have / (float) w.amount);
			line.barColor = ok ? Theme.GOOD : Theme.ACCENT;
			line.tip = w.name + "\nClick: change the amount or remove";
			line.onClick = b -> {
				Menu menu = new Menu((int) lastMx, (int) lastMy);
				menu.item("+1", null, () -> { CollectList.change(w, 1); refresh(); });
				menu.item("+16", null, () -> { CollectList.change(w, 16); refresh(); });
				menu.item("+64", null, () -> { CollectList.change(w, 64); refresh(); });
				menu.item("-1", null, () -> { CollectList.change(w, -1); refresh(); });
				menu.item("-16", null, () -> { CollectList.change(w, -16); refresh(); });
				menu.item("Remove", null, () -> { CollectList.remove(w); refresh(); });
				openPopup(menu);
			};
			l.add(line);
		}
		lines.set(l, "The list is empty");
		int n = CollectList.list().size();
		status = n == 0 ? "" : done + " of " + n + " done";
	}

	private void refreshStats() {
		List<StorageMemory.Entry> all = StorageMemory.all();
		List<Line> l = new ArrayList<>();
		long total = 0, slots = 0, used = 0;
		Map<String, Long> byItem = new HashMap<>(), byMod = new HashMap<>();
		Map<String, String> names = new HashMap<>();
		for (StorageMemory.Entry e : all) {
			slots += e.slots;
			used += e.used;
			for (StorageMemory.Rec r : e.items) {
				total += r.count;
				byItem.merge(r.id, (long) r.count, Long::sum);
				names.putIfAbsent(r.id, r.name);
				int c = r.id.indexOf(':');
				byMod.merge(c > 0 ? r.id.substring(0, c) : r.id, (long) r.count, Long::sum);
			}
		}
		if (all.isEmpty()) {
			lines.set(l, "Open chests to see statistics");
			return;
		}
		l.add(Line.header("Overview"));
		l.add(Line.text("Containers", grouped(all.size())));
		l.add(Line.text("Items", grouped(total) + "  (" + byItem.size() + " kinds)"));
		if (slots > 0) {
			Line fill = Line.text("Slots used", grouped(used) + " / " + grouped(slots));
			fill.bar = used / (float) slots;
			fill.barColor = used >= slots * 0.9 ? Theme.CONFLICT : Theme.ACCENT;
			l.add(fill);
		}

		List<StorageMemory.Entry> full = new ArrayList<>();
		for (StorageMemory.Entry e : all) if (e.slots > 0) full.add(e);
		full.sort(Comparator.comparingDouble(e -> -(e.used / (double) e.slots)));
		if (!full.isEmpty()) {
			l.add(Line.header("Fullest containers"));
			for (int i = 0; i < Math.min(6, full.size()); i++) {
				StorageMemory.Entry e = full.get(i);
				float f = e.used / (float) e.slots;
				double d = dist(e);
				Line line = Line.text(StorageMemory.nameOf(e) + " · " + where(e, d), Math.round(f * 100) + "%");
				line.bar = f;
				line.barColor = f >= 0.9f ? Theme.CONFLICT : (e.color != 0 ? e.color : Theme.ACCENT);
				line.rightColor = f >= 0.9f ? Theme.CONFLICT : Theme.TEXT_DIM;
				line.tip = StorageMemory.nameOf(e) + "\n" + e.used + " of " + e.slots + " slots used" + (d >= 0 ? "\nClick: mark in the world" : "");
				line.onClick = b -> {
					if (d >= 0) {
						Highlighter.mark(e);
						flash("Marked " + StorageMemory.nameOf(e) + ", " + Math.round(d) + " m");
					}
				};
				l.add(line);
			}
		}

		l.add(Line.header("Most stored"));
		List<Map.Entry<String, Long>> items = new ArrayList<>(byItem.entrySet());
		items.sort(Map.Entry.<String, Long>comparingByValue().reversed());
		long top = items.isEmpty() ? 1 : items.get(0).getValue();
		for (int i = 0; i < Math.min(6, items.size()); i++) {
			Map.Entry<String, Long> en = items.get(i);
			Line line = Line.item(stack(en.getKey()), names.get(en.getKey()), grouped(en.getValue()));
			line.bar = en.getValue() / (float) top;
			line.barColor = Theme.LINE_B;
			l.add(line);
		}

		l.add(Line.header("By mod"));
		List<Map.Entry<String, Long>> mods = new ArrayList<>(byMod.entrySet());
		mods.sort(Map.Entry.<String, Long>comparingByValue().reversed());
		for (int i = 0; i < Math.min(6, mods.size()); i++) {
			Map.Entry<String, Long> en = mods.get(i);
			Line line = Line.text(en.getKey(), Math.round(en.getValue() * 100.0 / Math.max(1, total)) + "%");
			line.bar = en.getValue() / (float) Math.max(1, total);
			line.barColor = Theme.CATEGORY[i % Theme.CATEGORY.length];
			l.add(line);
		}
		lines.set(l, "");
		status = full.size() < all.size() ? "Open old containers once to see their fill level" : "";
	}

	private void refreshTrades(String q) {
		List<Line> l = new ArrayList<>();
		String dim = StorageMemory.currentDim();
		MinecraftClient mc = MinecraftClient.getInstance();
		List<TradeMemory.Trader> traders = TradeMemory.all();
		int count = 0;
		for (TradeMemory.Trader t : traders) {
			BlockPos bp = BlockPos.fromLong(t.pos);
			double d = mc.player != null && t.dim.equals(dim) ? Math.sqrt(mc.player.getPos().squaredDistanceTo(bp.getX() + 0.5, bp.getY(), bp.getZ() + 0.5)) : -1;
			for (TradeMemory.Offer o : t.offers) {
				String hay = (o.sell.name + " " + o.sell.id + " " + o.sell.extra + " " + o.buy1.name + " " + (o.buy2 == null ? "" : o.buy2.name) + " " + t.name).toLowerCase();
				if (!q.isEmpty() && !hay.contains(q)) continue;
				String label = (o.sell.count > 1 ? o.sell.count + "x " : "") + (o.sell.extra.isEmpty() ? o.sell.name : o.sell.extra);
				Line line = Line.item(stack(o.sell.id), label, d >= 0 ? Math.round(d) + " m" : "far");
				line.sub = "\u2190 " + o.buy1.count + " " + o.buy1.name + (o.buy2 != null ? " + " + o.buy2.count + " " + o.buy2.name : "");
				line.rightColor = o.disabled ? Theme.DANGER : Theme.TEXT_DIM;
				line.tip = o.sell.name + (o.sell.extra.isEmpty() ? "" : "\n" + o.sell.extra)
					+ "\nCosts: " + o.buy1.count + " " + o.buy1.name + (o.buy2 != null ? " + " + o.buy2.count + " " + o.buy2.name : "")
					+ "\n" + t.name + " · seen " + age(t.time) + " ago" + (o.disabled ? "\nSold out at that time" : "")
					+ (d >= 0 ? "\nClick: mark the villager's last position" : "") + "\nRight click: forget this villager";
				line.onClick = b -> {
					if (b == 1) {
						TradeMemory.forget(t);
						refresh();
					} else if (d >= 0) {
						Highlighter.markPos(t.dim, t.pos, t.name, 0xFF22C55E);
						flash("Marked " + t.name + ", " + Math.round(d) + " m");
					}
				};
				l.add(line);
				count++;
			}
		}
		lines.set(l, traders.isEmpty() ? "Open a villager's trades to remember them" : "No trade found");
		status = count + " trades · " + traders.size() + " villagers";
	}

	private void refreshTrace() {
		List<Line> l = new ArrayList<>();
		if (traceId != null) {
			for (ItemTrace.Event e : ItemTrace.of(traceId)) {
				String n = (e.count > 0 ? "+" : "") + e.count;
				Line line = Line.text(n + " " + e.what, age(e.time));
				line.sub = e.where != null ? "\u00b7 " + e.where : null;
				line.rightColor = Theme.TEXT_MUTED;
				boolean here = e.pos != StorageMemory.NONE && StorageMemory.currentDim().equals(e.dim);
				line.tip = e.name + "\n" + n + " " + e.what + (e.where != null ? "\nin " + e.where : "") + "\n" + age(e.time) + " ago"
					+ (here ? "\nClick: mark the container" : "");
				line.onClick = b -> {
					if (!here) return;
					for (StorageMemory.Entry en : StorageMemory.all()) {
						if (en.pos == e.pos && e.dim.equals(en.dim)) {
							Highlighter.mark(en);
							flash("Marked " + StorageMemory.nameOf(en));
							return;
						}
					}
					Highlighter.markPos(e.dim, e.pos, e.where == null ? "Container" : e.where, Theme.ACCENT);
					flash("Container is gone, marked its old place");
				};
				l.add(line);
			}
		}
		lines.set(l, "Nothing recorded yet");
		status = l.size() + " events";
	}

	/** Top-down map of the remembered containers around the player. */
	private final class MapView extends Comp {
		static double panX, panZ;
		static double zoom = 3;
		private double dragX, dragY;
		private boolean dragged;

		private record Dot(StorageMemory.Entry e, int x, int y, boolean hit) {}

		private List<Dot> dots(String q) {
			List<Dot> out = new ArrayList<>();
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc.player == null) return out;
			Vec3d p = mc.player.getPos();
			double ox = p.x + panX, oz = p.z + panZ;
			String dim = StorageMemory.currentDim();
			for (StorageMemory.Entry e : StorageMemory.all()) {
				if (e.isEnder() || !e.dim.equals(dim)) continue;
				BlockPos bp = e.blockPos();
				int sx = (int) Math.round(x + w / 2.0 + (bp.getX() + 0.5 - ox) * zoom);
				int sy = (int) Math.round(y + h / 2.0 + (bp.getZ() + 0.5 - oz) * zoom);
				if (sx < x + 2 || sy < y + 2 || sx > x + w - 3 || sy > y + h - 3) continue;
				boolean hit = false;
				if (!q.isEmpty()) {
					for (StorageMemory.Rec r : e.items) if (matches(e, r, q)) { hit = true; break; }
				}
				out.add(new Dot(e, sx, sy, hit));
			}
			return out;
		}

		private Dot at(double mx, double my) {
			Dot best = null;
			double bd = 6 * 6;
			for (Dot d : dots(query == null ? "" : query.text().trim().toLowerCase())) {
				double dd = (d.x - mx) * (d.x - mx) + (d.y - my) * (d.y - my);
				if (dd < bd) { bd = dd; best = d; }
			}
			return best;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.INPUT_BG, Theme.PANEL_BORDER);
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc.player == null) return;
			g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
			Vec3d p = mc.player.getPos();
			double ox = p.x + panX, oz = p.z + panZ;
			// chunk grid
			if (zoom >= 2) {
				int step = 16;
				double startX = Math.floor((ox - w / 2.0 / zoom) / step) * step, startZ = Math.floor((oz - h / 2.0 / zoom) / step) * step;
				for (double bx = startX; bx < ox + w / 2.0 / zoom; bx += step) {
					int sx = (int) Math.round(x + w / 2.0 + (bx - ox) * zoom);
					Gfx.fill(g, sx, y + 1, 1, h - 2, 0xFF181A1E);
				}
				for (double bz = startZ; bz < oz + h / 2.0 / zoom; bz += step) {
					int sy = (int) Math.round(y + h / 2.0 + (bz - oz) * zoom);
					Gfx.fill(g, x + 1, sy, w - 2, 1, 0xFF181A1E);
				}
			}
			String q = query == null ? "" : query.text().trim().toLowerCase();
			Dot hover = at(mx, my);
			int size = (int) Math.max(3, Math.min(8, zoom));
			float pulse = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 180.0);
			for (Dot d : dots(q)) {
				StorageMemory.Entry e = d.e;
				int c;
				if (!q.isEmpty()) c = d.hit ? Theme.ACCENT_LIGHT : 0xFF3A3E46;
				else if (e.color != 0) c = e.color;
				else if (e.slots > 0) c = Col.lerp(Theme.GOOD, Theme.CONFLICT, Math.min(1f, e.used / (float) e.slots));
				else c = Theme.LINE_A;
				int sz = d.hit ? size + 2 : size;
				if (d.hit) Gfx.fill(g, d.x - sz / 2 - 1, d.y - sz / 2 - 1, sz + 2, sz + 2, Col.withAlpha(Theme.ACCENT, (int) (80 + 120 * pulse)));
				Gfx.fill(g, d.x - sz / 2, d.y - sz / 2, sz, sz, c);
				if (d == hover) Gfx.rectOutline(g, d.x - sz / 2 - 2, d.y - sz / 2 - 2, sz + 4, sz + 4, Theme.WHITE);
			}
			// player: dot + view direction
			int px0 = (int) Math.round(x + w / 2.0 - panX * zoom), pz0 = (int) Math.round(y + h / 2.0 - panZ * zoom);
			double yaw = Math.toRadians(mc.player.getYaw());
			for (int i = 0; i < 7; i++) {
				int lx = (int) Math.round(px0 - Math.sin(yaw) * i), lz = (int) Math.round(pz0 + Math.cos(yaw) * i);
				Gfx.fill(g, lx, lz, 1, 1, Theme.WHITE);
			}
			Gfx.fill(g, px0 - 2, pz0 - 2, 4, 4, Theme.WHITE);
			Gfx.fill(g, px0 - 1, pz0 - 1, 2, 2, Theme.DANGER);
			g.disableScissor();
			Gfx.text(g, "N", x + w / 2 - 2, y + 3, Theme.TEXT_MUTED);
			Gfx.textRight(g, (int) Math.round(16 * zoom) + "px = 16 blocks", x + w - 4, y + h - 10, Theme.TEXT_MUTED);
		}

		@Override
		public String tooltipAt(double mx, double my) {
			Dot d = at(mx, my);
			if (d == null) return null;
			StorageMemory.Entry e = d.e;
			BlockPos bp = e.blockPos();
			return StorageMemory.nameOf(e) + "\n" + Math.round(dist(e)) + " m · Y " + bp.getY()
				+ "\n" + e.items.size() + " kinds of items" + (e.slots > 0 ? " · " + Math.round(e.used * 100.0 / e.slots) + "% full" : "")
				+ "\nClick: mark in the world";
		}

		@Override
		public boolean click(double mx, double my, int button) {
			dragX = mx;
			dragY = my;
			dragged = false;
			return true;
		}

		@Override
		public void drag(double mx, double my, int button, double dx, double dy) {
			if (Math.abs(mx - dragX) + Math.abs(my - dragY) > 3) dragged = true;
			panX -= dx / zoom;
			panZ -= dy / zoom;
		}

		@Override
		public void release(double mx, double my, int button) {
			if (dragged) return;
			Dot d = at(mx, my);
			if (d != null) {
				Highlighter.mark(d.e);
				flash("Marked " + StorageMemory.nameOf(d.e) + ", " + Math.round(dist(d.e)) + " m");
			}
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			zoom = Math.max(0.5, Math.min(12, zoom * (amount > 0 ? 1.25 : 0.8)));
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	// ------------------------------------------------------------------ components

	private final class Tab extends Comp {
		final int id;

		Tab(int id) {
			this.id = id;
			this.tooltip = TAB_NAMES[id];
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean on = tab == id, hover = over(mx, my);
			if (on) Gfx.box(g, x, y, w, h, Theme.SELECTED, Theme.ACCENT);
			else if (hover) Gfx.box(g, x, y, w, h, Theme.ROW_HOVER, Theme.PANEL_BORDER);
			Gfx.icon(g, TAB_ICONS[id], x + 3, y + 2, 11, on || hover ? Theme.WHITE : Theme.TEXT_DIM, on ? Theme.ACCENT_LIGHT : Theme.ACCENT);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button == 0 && tab != id) switchTab(id);
			return true;
		}

		@Override
		public boolean interactive() {
			return tab != id;
		}
	}

	private static final String[] SORT_HINTS = {"most first", "A to Z", "closest first", "like JEI", "newest first"};

	/** Shows how the grid is sorted; click opens the list of orders, the mouse wheel switches. */
	private final class SortRow extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean hover = over(mx, my);
			String label = Config.SEARCH_SORTS[Config.searchSort];
			int x0 = x;
			Gfx.icon(g, Icon.SLIDERS, x0, y + 1, 9, hover ? Theme.WHITE : Theme.TEXT_DIM, Theme.ACCENT);
			x0 += 12;
			Gfx.text(g, "Sorted by", x0, y + 2, Theme.TEXT_MUTED);
			x0 += Gfx.width("Sorted by") + 4;
			Gfx.text(g, label, x0, y + 2, hover ? Theme.WHITE : Theme.ACCENT_LIGHT);
			x0 += Gfx.width(label) + 2;
			Gfx.icon(g, Icon.DOWN, x0, y + 3, 7, hover ? Theme.WHITE : Theme.ACCENT_LIGHT, Theme.ACCENT_LIGHT);
			x0 += 9;
			Gfx.textRight(g, Gfx.trim(SORT_HINTS[Config.searchSort], x + w - x0 - 4), x + w, y + 2, Theme.TEXT_MUTED);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			Menu menu = new Menu(x, y + h + 1);
			for (int i = 0; i < Config.SEARCH_SORTS.length; i++) {
				int k = i;
				menu.item(Config.SEARCH_SORTS[i], i == Config.searchSort ? "✓" : SORT_HINTS[i], () -> {
					Config.searchSort = k;
					Config.save();
					refresh();
				});
			}
			openPopup(menu);
			return true;
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			int n = Config.SEARCH_SORTS.length;
			Config.searchSort = (Config.searchSort + (amount < 0 ? 1 : n - 1)) % n;
			Config.save();
			refresh();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			return "Click: choose the sort order\nMouse wheel: next / previous";
		}
	}

	/** "Received | Lost" switch of the recent tab. */
	private final class Segment extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int hw = 60;
			for (int i = 0; i < 2; i++) {
				boolean on = (i == 1) == showLost;
				int sx = x + i * (hw + 2);
				boolean hover = mx >= sx && mx < sx + hw && my >= y && my < y + h;
				Gfx.box(g, sx, y, hw, h, on ? Theme.SELECTED : (hover ? Theme.ROW_HOVER : Theme.PANEL_LIGHT),
					on ? (i == 1 ? Theme.DANGER : Theme.ACCENT) : Theme.PANEL_BORDER);
				Gfx.textCentered(g, i == 0 ? "Received" : "Lost", sx + hw / 2, y + 2, on ? Theme.WHITE : Theme.TEXT_DIM);
			}
			if (w - 124 > Gfx.width("newest first")) Gfx.textRight(g, "newest first", x + w, y + 2, Theme.TEXT_MUTED);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			boolean lost = mx >= x + 62;
			if (mx < x + 122 && lost != showLost) {
				showLost = lost;
				refresh();
			}
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	/** One line of text below the toolbar. */
	private class InfoRow extends Comp {
		final Supplier<String> text;

		InfoRow(Supplier<String> text) {
			this.text = text;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.text(g, Gfx.trim(text.get(), w), x, y + 2, Theme.TEXT_DIM);
		}
	}

	/** Chest-like grid of items. */
	private final class ItemGrid extends Comp {
		List<GridItem> items = new ArrayList<>();
		int scrollRow;
		boolean showCounts = true;
		Supplier<String> empty = () -> "";
		final Function<GridItem, String> tip;
		final BiConsumer<GridItem, Integer> onClick;

		ItemGrid(Function<GridItem, String> tip, BiConsumer<GridItem, Integer> onClick) {
			this.tip = tip;
			this.onClick = onClick;
		}

		int rowsTotal() {
			return (items.size() + COLS - 1) / COLS;
		}

		void clampScroll() {
			scrollRow = Math.max(0, Math.min(scrollRow, rowsTotal() - ROWS));
		}

		GridItem at(double mx, double my) {
			if (mx < x || my < y || mx >= x + COLS * CELL || my >= y + ROWS * CELL) return null;
			int c = (int) ((mx - x) / CELL), r = (int) ((my - y) / CELL);
			int i = (scrollRow + r) * COLS + c;
			return i >= 0 && i < items.size() ? items.get(i) : null;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			GridItem hover = at(mx, my);
			for (int r = 0; r < ROWS; r++) {
				for (int c = 0; c < COLS; c++) {
					int sx = x + c * CELL, sy = y + r * CELL;
					int i = (scrollRow + r) * COLS + c;
					GridItem gi = i < items.size() ? items.get(i) : null;
					boolean marked = gi != null && tab == TAB_STORAGE && markedKeys.contains(gi.key);
					int border = marked ? Theme.ACCENT : (gi != null && gi == hover ? 0xFF3C414A : Theme.PANEL_BORDER);
					Gfx.box(g, sx, sy, CELL, CELL, gi != null && gi == hover ? Theme.ROW_HOVER : Theme.INPUT_BG, border);
					if (gi == null) continue;
					g.drawItem(gi.icon, sx + 1, sy + 1);
					if (showCounts && gi.total > 1) drawCount(g, shortCount(gi.total), sx + 1, sy + 1);
				}
			}
			scrollbar(g, x + COLS * CELL + 3, y, ROWS * CELL, rowsTotal(), ROWS, scrollRow);
			if (items.isEmpty()) {
				g.getMatrices().push();
				g.getMatrices().translate(0, 0, 250);
				Gfx.textCentered(g, empty.get(), x + COLS * CELL / 2, y + ROWS * CELL / 2 - 4, Theme.TEXT_MUTED);
				g.getMatrices().pop();
			}
		}

		private void drawCount(DrawContext g, String s, int ix, int iy) {
			int w = Gfx.width(s);
			float sc = w > 16 ? 0.75f : 1f;
			g.getMatrices().push();
			g.getMatrices().translate(ix + 17, iy + 17, 200);
			g.getMatrices().scale(sc, sc, 1);
			g.drawText(Gfx.font(), s, -w, -8, Theme.WHITE, true);
			g.getMatrices().pop();
		}

		@Override
		public String tooltipAt(double mx, double my) {
			GridItem gi = at(mx, my);
			return gi == null ? null : tip.apply(gi);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (mx >= x + COLS * CELL) {
				int total = rowsTotal();
				if (total > ROWS) scrollRow = (int) Math.round((my - y) / (ROWS * CELL) * (total - ROWS));
				clampScroll();
				return true;
			}
			GridItem gi = at(mx, my);
			lastMx = mx;
			lastMy = my;
			if (gi != null && (button == 0 || button == 1)) onClick.accept(gi, button);
			return true;
		}

		@Override
		public void drag(double mx, double my, int button, double dx, double dy) {
			if (mx >= x + COLS * CELL - 2) click(mx, my, button);
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			scrollRow -= (int) Math.signum(amount);
			clampScroll();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	private static void scrollbar(DrawContext g, int bx, int by, int bh, int total, int visible, int pos) {
		Gfx.fill(g, bx, by, 2, bh, Theme.PANEL_BORDER);
		if (total > visible) {
			int th = Math.max(8, bh * visible / total);
			int tyy = by + (bh - th) * pos / Math.max(1, total - visible);
			Gfx.fill(g, bx, tyy, 2, th, Theme.LINE_A);
		}
	}

	/** A row of the list views (recent, farm, craft, stats). */
	static final class Line {
		boolean header;
		ItemStack icon;
		String label, right, sub, tip;
		int rightColor = Theme.TEXT_DIM;
		float bar = -1;
		int barColor = Theme.ACCENT;
		Consumer<Integer> onClick;

		static Line item(ItemStack icon, String label, String right) {
			Line l = new Line();
			l.icon = icon;
			l.label = label;
			l.right = right;
			return l;
		}

		static Line text(String label, String right) {
			return item(null, label, right);
		}

		static Line header(String s) {
			Line l = new Line();
			l.header = true;
			l.label = s;
			return l;
		}

		int height() {
			return header ? 14 : (icon != null ? 18 : 13);
		}
	}

	/** Scrollable list of lines inside a framed box. */
	private final class Lines extends Comp {
		List<Line> list = new ArrayList<>();
		String empty = "";
		int scroll;

		void set(List<Line> l, String emptyText) {
			list = l;
			empty = emptyText;
			clamp();
		}

		int contentH() {
			int s = 0;
			for (Line l : list) s += l.height();
			return s;
		}

		void clamp() {
			scroll = Math.max(0, Math.min(scroll, contentH() - (h - 2)));
		}

		Line at(double mx, double my) {
			if (!over(mx, my)) return null;
			int yy = y + 1 - scroll;
			for (Line l : list) {
				if (my >= yy && my < yy + l.height()) return l.header ? null : l;
				yy += l.height();
			}
			return null;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.INPUT_BG, Theme.PANEL_BORDER);
			if (list.isEmpty()) {
				Gfx.textCentered(g, empty, x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED);
				return;
			}
			clamp();
			Line hover = at(mx, my);
			g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
			int yy = y + 1 - scroll, iw = w - 6;
			for (Line l : list) {
				int lh = l.height();
				if (yy + lh >= y && yy <= y + h) {
					if (l.header) {
						Gfx.text(g, l.label.toUpperCase(), x + 4, yy + 4, Theme.TEXT_MUTED);
					} else {
						if (l == hover && (l.onClick != null || l.tip != null)) Gfx.fill(g, x + 1, yy, iw, lh, Theme.ROW_HOVER);
						if (l.bar >= 0) {
							Gfx.fill(g, x + 4, yy + lh - 2, iw - 6, 1, Theme.PANEL_BORDER);
							Gfx.fill(g, x + 4, yy + lh - 2, Math.round((iw - 6) * Math.min(1f, l.bar)), 1, l.barColor);
						}
						int tx = x + 4;
						if (l.icon != null) {
							g.drawItem(l.icon, tx, yy + 1);
							tx += 20;
						}
						int rw = l.right == null ? 0 : Gfx.width(l.right) + 6;
						int ty = l.icon != null ? yy + 5 : yy + 2;
						String label = Gfx.trim(l.label, x + iw - tx - rw);
						Gfx.text(g, label, tx, ty, l == hover ? Theme.WHITE : Theme.TEXT);
						if (l.sub != null) {
							int lw = Gfx.width(label) + 5;
							Gfx.text(g, Gfx.trim(l.sub, Math.max(0, x + iw - tx - rw - lw)), tx + lw, ty, Theme.TEXT_MUTED);
						}
						if (l.right != null) Gfx.textRight(g, l.right, x + iw - 2, ty, l.rightColor);
					}
				}
				yy += lh;
			}
			g.disableScissor();
			scrollbar(g, x + w - 4, y + 1, h - 2, contentH(), h - 2, scroll);
		}

		@Override
		public String tooltipAt(double mx, double my) {
			Line l = at(mx, my);
			return l == null ? null : l.tip;
		}

		@Override
		public boolean click(double mx, double my, int button) {
			Line l = at(mx, my);
			if (l != null && l.onClick != null) l.onClick.accept(button);
			return true;
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			scroll -= (int) (amount * 18);
			clamp();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}

	/** Status line; "Clear marks" link on the right while something is marked. */
	private final class Footer extends Comp {
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean fl = System.currentTimeMillis() < flashUntil;
			String left = fl ? flash : status;
			int linkW = 0;
			if (Highlighter.count() > 0) {
				String link = "Clear marks";
				linkW = Gfx.width(link) + 6;
				boolean hv = mx >= x + w - linkW + 6 && mx < x + w && my >= y && my < y + h;
				Gfx.textRight(g, link, x + w, y + 2, hv ? Theme.WHITE : Theme.ACCENT_LIGHT);
			}
			Gfx.text(g, Gfx.trim(left, w - linkW), x, y + 2, fl ? Theme.TEXT_DIM : Theme.TEXT_MUTED);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (Highlighter.count() > 0 && mx >= x + w - Gfx.width("Clear marks")) {
				Highlighter.clear();
				SlotFinder.clear();
				markedKeys.clear();
				autoFound.clear();
				marksTouched = true;
				flash("Marks cleared");
				return true;
			}
			return false;
		}
	}

	// ------------------------------------------------------------------ screen

	@Override
	protected void renderContent(DrawContext g, int mx, int my, float delta) {
		Gfx.box(g, px, py, W, H, 0xF017191D, Theme.PANEL_BORDER);
		Gfx.fill(g, px + 1, py + 18, W - 2, 1, Theme.PANEL_BORDER);
		long now = System.currentTimeMillis();
		if ((tab == TAB_FARM || tab == TAB_RECENT || tab == TAB_LIST) && now - lastLive > 1000) { // lists that change while open
			lastLive = now;
			refresh();
		}
	}

	@Override
	protected boolean onEmptyClick(double mx, double my, int button) {
		if (mx < px || my < py || mx >= px + W || my >= py + H) close();
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (key == GLFW.GLFW_KEY_ESCAPE && !hasPopup()) {
			close();
			return true;
		}
		if (!isTyping() && !hasPopup() && (client.options.inventoryKey.matchesKey(key, scan)
			|| (PoxInventoryClient.searchKey.matchesKey(key, scan) && tab == TAB_STORAGE)
			|| (PoxInventoryClient.recentKey.matchesKey(key, scan) && tab == TAB_RECENT))) {
			close();
			return true;
		}
		return super.keyPressed(key, scan, mods);
	}

	@Override
	public boolean charTyped(char chr, int mods) {
		if (Config.typeToSearch && !isTyping() && !hasPopup() && query != null && chr >= ' ') focusText(query);
		return super.charTyped(chr, mods);
	}

	@Override
	public void close() {
		// the automatic highlight of the last search is replaced (or dropped when the search was cleared)
		for (String a : autoFound) SlotFinder.forget(a, null);
		autoFound.clear();
		// searched but nothing marked or unmarked: still highlight the found items when a container is opened
		if (!marksTouched && tab == TAB_STORAGE && grid != null && !queries[TAB_STORAGE].isBlank() && markedKeys.isEmpty()
			&& !grid.items.isEmpty() && grid.items.size() <= 40) {
			for (GridItem gi : grid.items) {
				SlotFinder.find(gi.id, gi.name);
				autoFound.add(gi.id);
			}
		}
		client.setScreen(parent);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
