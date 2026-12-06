package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.data.Textures;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.render.Plushes;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;

/**
 * The looks that are new or changed since the player last marked them as seen: Pokemon skins (and normal looks) and
 * plushies as tiles, each drawn in that look. A click opens it in the Pokedex / PlushDex.
 */
public class NewTexturesScreen extends PbScreen {
	private static double scroll;
	/** Dates ("d:time") and skin groups ("g:time|skin") the player closed; kept while the game runs. */
	private static final Set<String> CLOSED = new HashSet<>();

	/** When the list was opened the time before: what came after it is marked in the headers while this window is open. */
	private final long openedBefore;

	public NewTexturesScreen(Screen parent) {
		super("PoxBattle new textures", parent);
		openedBefore = Textures.lastOpened();
		Textures.opened();   // looking counts as seen; nothing has to be ticked off
	}

	@Override
	protected void build() {
		List<Textures.Entry> fresh = Textures.fresh();
		int unseen = Textures.unseenCount();
		long lastOpened = openedBefore;
		root.add(new TitleBar(Icon.STAR, "PoxBattle", "New textures · what the server's pack brought, and when")).bounds(0, 0, width, TITLE_H);
		int top = top(), bottom = bottom();
		panel("New and changed skins and plushies, newest first", M, top, width - 2 * M, bottom - top).rightText = fresh.size() + (unseen > 0 ? " · " + unseen + " since you last looked" : "");
		TileGrid grid = root.add(new WideGrid());
		grid.emptyText = "Nothing yet. This list fills when the server's resource pack brings new or changed skins or plushies.";
		boolean models = Config.get().models;
		Map<String, Plushes.Plush> plush = new HashMap<>();
		for (Plushes.Plush p : Plushes.all()) plush.put(p.base() + "|" + p.variant(), p);
		// by the time they were found (newest first), then by skin: all "Gingerbread" together, all "Bond" together
		java.text.SimpleDateFormat day = new java.text.SimpleDateFormat("d MMM yyyy, HH:mm", Locale.ENGLISH);
		TreeMap<Long, Map<String, List<Textures.Entry>>> byTime = new TreeMap<>(Comparator.reverseOrder());
		for (Textures.Entry e : fresh) {
			String group = e.plush() ? "Plushies" : e.skin().isEmpty() ? "Normal look" : Models.skinName(e.skin());
			byTime.computeIfAbsent(e.when() / 60000 * 60000, k -> new TreeMap<>()).computeIfAbsent(group, k -> new ArrayList<>()).add(e);
		}
		List<TileGrid.Tile> tiles = new ArrayList<>();
		List<String> keys = new ArrayList<>();   // every date and group there is, for "Close all"
		for (Map.Entry<Long, Map<String, List<Textures.Entry>>> t : byTime.entrySet()) {
			String dateKey = "d:" + t.getKey();
			int inDate = 0;
			for (List<Textures.Entry> l : t.getValue().values()) inDate += l.size();
			List<Map.Entry<String, List<Textures.Entry>>> groups = new ArrayList<>(t.getValue().entrySet());
			groups.sort((x, y) -> y.getValue().size() - x.getValue().size());
			boolean isNew = t.getKey() + 60000 > lastOpened, dated = false;
			for (Map.Entry<String, List<Textures.Entry>> gr : groups) {
				List<TileGrid.Tile> part = new ArrayList<>();
				gr.getValue().sort(Comparator.comparing(Textures.Entry::species));
				for (Textures.Entry e : gr.getValue()) {
					if (!e.plush()) {
						Set<String> asp = e.skin().isEmpty() ? Set.of() : Set.of(e.skin());
						part.add(new TileGrid.Tile(dev.pox.poxbattle.data.Data.get().shownName(e.species()), gr.getKey(), e,
							models ? (g, x, y, size) -> Models.portrait(g, "new", e.species(), asp, x, y, size, false) : null));
					} else {
						Plushes.Plush p = plush.get(e.species() + "|" + e.variant());
						if (p == null) continue;   // not in the resources loaded right now
						String name = p.name().split(" · ")[0];
						part.add(new TileGrid.Tile(name, p.variantName() + (e.color().isEmpty() ? "" : " · " + e.color()), e,
							models ? (g, x, y, size) -> Plushes.draw(g, p, e.color(), x, y, size, size, -25, 10, 1.25f) : null));
					}
				}
				if (part.isEmpty()) continue;
				// the date once per time, then one line per skin
				boolean dateClosed = CLOSED.contains(dateKey);
				if (!dated) {
					keys.add(dateKey);
					tiles.add(TileGrid.Tile.header((dateClosed ? "▶ " : "▼ ") + day.format(new Date(t.getKey())) + (dateClosed ? "  ·  " + inDate + " hidden" : ""), dateKey)
						.color(isNew ? Theme.ACCENT_LIGHT : Theme.TEXT_DIM));
					dated = true;
				}
				if (dateClosed) continue;
				String groupKey = "g:" + t.getKey() + "|" + gr.getKey();
				keys.add(groupKey);
				boolean closed = CLOSED.contains(groupKey);
				long changed = gr.getValue().stream().filter(Textures.Entry::changed).count();
				tiles.add(TileGrid.Tile.header((closed ? "▶ " : "▼ ") + gr.getKey() + "  ·  " + part.size() + (changed > 0 ? "  ·  " + changed + " changed" : ""), groupKey).color(Theme.TEXT_MUTED));
				if (!closed) tiles.addAll(part);
			}
		}
		grid.setTiles(tiles);
		grid.scroll = scroll;
		grid.onHeader = h -> {
			String k = (String) h.data;
			if (!CLOSED.remove(k)) CLOSED.add(k);
			scroll = grid.scroll;
			rebuild();
		};
		lastKeys = keys;
		boolean anyOpen = keys.stream().anyMatch(k -> !CLOSED.contains(k));
		Button all = root.add(new Button(anyOpen ? "Close all" : "Open all", () -> {
			if (anyOpen) CLOSED.addAll(keys); else CLOSED.clear();
			scroll = 0;
			rebuild();
		}));
		all.tip("Closes or opens every date and skin group. A click on a date or a skin line does it for that one");
		all.enabledWhen(() -> !keys.isEmpty());
		all.bounds(width - M - 70 - Gfx.width(fresh.size() + (unseen > 0 ? " · " + unseen + " since you last looked" : "")) - 12, top + 2, 64, 14);
		grid.onSelect = t -> {
			scroll = grid.scroll;
			Textures.Entry e = (Textures.Entry) t.data;
			if (e.plush()) client.setScreen(new PlushDexScreen(this, e.species(), e.variant(), e.color()));
			else client.setScreen(new PokedexScreen(this, e.species(), e.skin()));
		};
		grid.bounds(M + 6, top + 20, width - 2 * M - 10, bottom - top - 24);
	}

	private List<String> lastKeys = List.of();

	/** Test bench: closes every group but the first skin line. */
	public void benchCloseAllButFirst() {
		CLOSED.clear();
		boolean kept = false;
		for (String k : lastKeys) { if (k.startsWith("g:") && !kept) { kept = true; continue; } if (k.startsWith("g:")) CLOSED.add(k); }
		scroll = 0;
		rebuild();
	}

	@Override
	protected String status() { return "Click a tile to open it · click a date or skin line to close or open it · kept for " + Textures.KEEP_DAYS + " days"; }

	/** The tile grid over the whole width: as many columns as fit. */
	static final class WideGrid extends TileGrid {
		@Override public int cols() { return Math.max(3, w / 76); }
	}
}
