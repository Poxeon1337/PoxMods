package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.data.Data;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;

import java.util.*;
import java.util.function.Consumer;

/**
 * Move search with filters: text, types (click the type chips), category, learnable only, and sorting by name,
 * power, accuracy, PP or ranked use. Enter takes the first move of the list.
 */
public class MovePopup extends Popup {
	public enum Sort { USE("Ranked use"), NAME("Name"), POWER("Power"), ACCURACY("Accuracy"), PP("PP");
		final String label; Sort(String l) { label = l; } }

	private static final List<String> TYPES = List.of("Normal", "Fire", "Water", "Electric", "Grass", "Ice", "Fighting", "Poison",
		"Ground", "Flying", "Psychic", "Bug", "Rock", "Ghost", "Dragon", "Dark", "Steel", "Fairy");
	// filters are kept between openings (the next slot is often searched the same way)
	private static final Set<String> types = new HashSet<>();
	private static String cat = "";
	private static boolean learnableOnly = true;
	private static Sort sort = Sort.USE;

	private final KScreen owner;
	private final Set<String> learnable;
	private final Map<String, Double> usage;
	private final Set<String> onSet;
	private final Consumer<String> pick;
	private ListView list;
	private String query = "";

	/** learnable: move ids (empty = unknown), usage: move id -> ranked %, onSet: moves the set already has. */
	public MovePopup(KScreen owner, String title, Set<String> learnable, Map<String, Double> usage, Set<String> onSet, Consumer<String> pick) {
		super(title);
		this.owner = owner;
		this.learnable = learnable == null ? Set.of() : learnable;
		this.usage = usage == null ? Map.of() : usage;
		this.onSet = onSet;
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
		int w = Math.min(340, sw - 16), h = Math.min(300, sh - 16);
		center(sw, sh, w, h);
		int y0 = contentY() + 4;
		TextBox box = add(new TextBox(owner, query, 40).placeholder("Search name or description...").onChange(q -> { query = q; filter(); }));
		box.bounds(x + 8, y0, w - 16, 16);
		box.onEnter = onEnter;
		// type chips, two rows of nine
		int cw = (w - 16) / 9;
		for (int i = 0; i < TYPES.size(); i++) {
			String t = TYPES.get(i);
			add(new TypeToggle(t)).bounds(x + 8 + (i % 9) * cw, y0 + 20 + (i / 9) * 13, cw - 2, 12);
		}
		int fy = y0 + 20 + 2 * 13 + 3;
		int bw = 44;
		String[][] cats = {{"", "All"}, {"Physical", "Phys"}, {"Special", "Spec"}, {"Status", "Status"}};
		for (int i = 0; i < cats.length; i++) {
			String c = cats[i][0];
			Button b = add(new Button(cats[i][1], () -> { cat = c; filter(); }));
			b.activeWhen(() -> cat.equals(c));
			b.bounds(x + 8 + i * (bw + 2), fy, bw, 14);
		}
		int lx = x + 8 + 4 * (bw + 2) + 4;
		Button learn = add(new Button("Learnable", () -> { learnableOnly = !learnableOnly; filter(); }));
		learn.activeWhen(() -> learnableOnly && !learnable.isEmpty());
		learn.enabledWhen(() -> !learnable.isEmpty());
		learn.tip(learnable.isEmpty() ? "Learnset not known for this Pokemon" : "Only moves this Pokemon can learn");
		int lw = Gfx.width("Learnable") + 10;
		learn.bounds(lx, fy, lw, 14);
		Button srt = add(new Button("Sort: " + sort.label, null));
		srt.action = () -> { sort = Sort.values()[(sort.ordinal() + 1) % Sort.values().length]; srt.label = "Sort: " + sort.label; filter(); };
		srt.tip("Click: next sort order");
		srt.bounds(lx + lw + 4, fy, x + w - 8 - (lx + lw + 4), 14);
		list = add(new ListView());
		list.rowH = 18;
		list.emptyText = "No move matches the filters";
		int ly = fy + 18;
		list.bounds(x + 8, ly, w - 16, y + h - 28 - ly);
		list.onSelect = this::take;
		add(new Button("Clear filters", () -> { types.clear(); cat = ""; query = ""; box.setText(""); filter(); })).bounds(x + 8, y + h - 24, 80, 18);
		add(new Button("Cancel", this::close)).bounds(x + w - 8 - 60, y + h - 24, 60, 18);
		filter();
		owner.focusText(box);
	}

	private void take(ListView.Row r) {
		if (r == null || r.header) return;
		close();
		pick.accept((String) r.data);
	}

	private void filter() {
		if (list == null) return;
		Data d = Data.get();
		String q = query.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
		List<Data.Move> out = new ArrayList<>();
		for (Data.Move m : d.moves) {
			if (!types.isEmpty() && !types.contains(m.type())) continue;
			if (!cat.isEmpty() && !cat.equals(m.cat())) continue;
			if (learnableOnly && !learnable.isEmpty() && !learnable.contains(m.id())) continue;
			if (!q.isEmpty()) {
				String hay = (m.name() + " " + m.desc()).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
				if (!hay.contains(q)) continue;
			}
			out.add(m);
		}
		Comparator<Data.Move> byName = Comparator.comparing(Data.Move::name);
		out.sort(switch (sort) {
			case NAME -> byName;
			case POWER -> Comparator.comparingInt((Data.Move m) -> -m.bp()).thenComparing(byName);
			case ACCURACY -> Comparator.comparingDouble((Data.Move m) -> -acc(m)).thenComparing(byName);
			case PP -> Comparator.comparingDouble((Data.Move m) -> -m.pp()).thenComparing(byName);
			case USE -> Comparator.comparingDouble((Data.Move m) -> -usage.getOrDefault(m.id(), 0.0)).thenComparing(byName);
		});
		List<ListView.Row> rows = new ArrayList<>();
		for (Data.Move m : out) {
			Object a = m.acc();
			String accTxt = a instanceof Number n ? Math.round(n.doubleValue()) + "%" : "-";
			String info = m.type() + " · " + (m.cat().equals("Status") ? "Status" : m.cat() + " " + m.bp()) + " · " + accTxt + " · " + (int) m.pp() + " PP"
				+ (m.pri() != 0 ? " · priority " + (m.pri() > 0 ? "+" : "") + (int) m.pri() : "");
			Double u = usage.get(m.id());
			ListView.Row r = new ListView.Row(m.name()).sub(info).data(m.name());
			if (u != null) r.right(String.format(Locale.ROOT, "%.0f%%", u));
			else if (!m.cat().equals("Status")) r.right(String.valueOf(m.bp()));
			if (onSet.contains(m.id())) r.color(Theme.TEXT_MUTED);
			if (d.approximated.contains(m.id())) r.dot(Theme.CONFLICT);
			// not allowed under the chosen rules: red, with the reason
			String why = dev.pox.poxbattle.data.Rules.byName(dev.pox.poxbattle.Config.get().rules).moveProblem(m.id());
			if (why != null) r.color(Theme.DANGER).right(why);
			rows.add(r);
		}
		list.setRows(rows);
		list.scroll = 0;
	}

	private static double acc(Data.Move m) { return m.acc() instanceof Number n ? n.doubleValue() : 101; }

	/** A type chip that switches its type filter on and off (several types = any of them). */
	final class TypeToggle extends Comp {
		final String type;
		TypeToggle(String type) { this.type = type; tip(type + " moves (click again to remove)"); }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean on = types.contains(type), hover = over(mx, my);
			int c = TypeChips.COLORS.getOrDefault(type, Theme.PANEL_LIGHT);
			int fill = on ? c : hover ? (c & 0x00FFFFFF) | 0x80000000 : (c & 0x00FFFFFF) | 0x40000000;
			Gfx.box(g, x, y, w, h, fill, on ? Theme.WHITE : Theme.PANEL_BORDER);
			String l = TypeChips.label(type, true);
			Gfx.textCentered(g, l, x + w / 2, y + 2, on ? Theme.ON_COLOR : Theme.light() ? Theme.TEXT : Theme.TEXT_DIM);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (!types.remove(type)) types.add(type);
			filter();
			return true;
		}

		@Override
		public boolean interactive() { return true; }
	}
}
