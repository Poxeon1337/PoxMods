package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.ui.*;

import java.util.*;
import java.util.function.Consumer;

/** A popup with a search field over a list (species, moves, items, abilities). Enter takes the first match. */
public class SearchPopup extends Popup {
	private final KScreen owner;
	private final List<ListView.Row> all;
	private final Consumer<ListView.Row> pick;
	private ListView list;
	private TextBox box;
	private String query = "";

	public SearchPopup(KScreen owner, String title, List<ListView.Row> rows, Consumer<ListView.Row> pick) {
		super(title);
		this.owner = owner;
		this.all = rows;
		this.pick = pick;
		this.closeOnOutside = true;
		this.titleIcon = Icon.SEARCH;
		this.onEnter = () -> {
			ListView.Row r = list == null ? null : list.rows.stream().filter(x -> !x.header).findFirst().orElse(null);
			if (r != null) take(r);
		};
	}

	@Override
	protected void build(int sw, int sh) {
		int w = Math.min(300, sw - 16), h = Math.min(260, sh - 16);
		center(sw, sh, w, h);
		box = add(new TextBox(owner, query, 40).placeholder("Search...").onChange(q -> { query = q; filter(); }));
		box.bounds(x + 8, contentY() + 4, w - 16, 16);
		box.onEnter = onEnter;
		list = add(new ListView());
		list.rowH = 18;
		list.bounds(x + 8, contentY() + 24, w - 16, h - (contentY() - y) - 54);
		list.onSelect = this::take;
		add(new Button("Cancel", this::close)).bounds(x + w - 8 - 60, y + h - 24, 60, 18);
		filter();
		owner.focusText(box);
	}

	private void take(ListView.Row r) {
		if (r == null || r.header) return;
		close();
		pick.accept(r);
	}

	private void filter() {
		if (list == null) return;
		String q = query.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
		List<ListView.Row> out = new ArrayList<>();
		for (ListView.Row r : all) {
			if (r.header) { if (q.isEmpty()) out.add(r); continue; }
			String hay = (r.label + " " + (r.sub == null ? "" : r.sub)).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", "").replace(" ", "");
			if (q.isEmpty() || hay.contains(q)) out.add(r);
		}
		list.setRows(out);
		list.scroll = 0;
	}
}
