package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;

/** Ranked usage: who went up, who went down and who is new since the player last looked. */
public class UsageNewsScreen extends PbScreen {
	private final List<UsageNews.Change> changes;
	private final String since;

	public UsageNewsScreen(Screen parent) {
		super("PoxBattle usage changes", parent);
		Data d = Data.get();
		changes = new ArrayList<>(UsageNews.changes(d));
		since = UsageNews.since();
		UsageNews.markSeen(d);   // seen now; the list stays on this screen
	}

	@Override
	protected void build() {
		Data d = Data.get();
		root.add(new TitleBar(Icon.LIST, "PoxBattle", "Ranked usage · what changed since " + since + " · now " + d.ranked.season.replace('-', ' '))).bounds(0, 0, width, TITLE_H);
		int top = top(), bottom = bottom();
		int cw = (width - 4 * M) / 3;
		List<UsageNews.Change> up = new ArrayList<>(), down = new ArrayList<>(), fresh = new ArrayList<>();
		for (UsageNews.Change c : changes) {
			if (c.rankBefore() < 0) fresh.add(c);
			else if (c.delta() >= 0 && c.rankNow() > 0) up.add(c);
			else down.add(c);
		}
		up.sort(Comparator.comparingDouble((UsageNews.Change c) -> -c.delta()));
		down.sort(Comparator.comparingDouble(UsageNews.Change::delta));
		fresh.sort(Comparator.comparingInt(UsageNews.Change::rankNow));
		column("Went up", up, M, top, cw, bottom - top, Theme.GOOD);
		column("Went down", down, M + cw + M, top, cw, bottom - top, Theme.CONFLICT);
		column("New in the list", fresh, M + 2 * (cw + M), top, cw, bottom - top, Theme.ACCENT_LIGHT);
	}

	private void column(String title, List<UsageNews.Change> list, int x, int y, int w, int h, int col) {
		panel(title, x, y, w, h).rightText = String.valueOf(list.size());
		ListView lv = root.add(new ListView());
		lv.rowH = 22;
		lv.frame = false;
		lv.emptyText = "Nothing";
		List<ListView.Row> rows = new ArrayList<>();
		for (UsageNews.Change c : list) {
			String nm = Data.get().pretty(c.name());
			String right = c.rankBefore() < 0 ? String.format(Locale.ROOT, "%.1f%%", c.now()) : c.rankNow() < 0 ? "gone" : String.format(Locale.ROOT, "%+.1f%%", c.delta());
			String sub = c.rankBefore() < 0 ? "new at place " + c.rankNow() : c.rankNow() < 0 ? "was place " + c.rankBefore() + String.format(Locale.ROOT, " with %.1f%%", c.before())
				: String.format(Locale.ROOT, "place %d -> %d · now %.1f%%", c.rankBefore(), c.rankNow(), c.now());
			ListView.Row r = new ListView.Row(nm).sub(sub).right(right).dot(col).data(nm);
			if (Config.get().models) r.icon((g, ix, iy, size) -> Models.portrait(g, "un", nm, Set.of(), ix, iy, size, false));
			rows.add(r);
		}
		lv.setRows(rows);
		lv.onSelect = r -> client.setScreen(new PokedexScreen(this, (String) r.data));
		lv.bounds(x + 4, y + 20, w - 8, h - 24);
	}

	@Override
	protected String status() { return "Click a Pokemon for its Pokedex page · the button on Home comes back with the next change"; }
}
