package dev.pox.poxbattle.screen;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.data.Data;
import dev.pox.poxbattle.engine.Engine;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;

/**
 * MoveDex: every move with filters (name / description, types, category, sorting) on the left; the chosen move with
 * its numbers and description on the right, and every Pokemon that learns it (searchable, with how it learns it).
 * Clicking a Pokemon opens it in the Pokedex.
 */
public class MoveDexScreen extends PbScreen {
	private static final List<String> TYPES = List.of("Normal", "Fire", "Water", "Electric", "Grass", "Ice", "Fighting", "Poison",
		"Ground", "Flying", "Psychic", "Bug", "Rock", "Ghost", "Dragon", "Dark", "Steel", "Fairy");
	private enum Sort { NAME("Name"), POWER("Power"), ACCURACY("Accuracy"), PP("PP"), PRIORITY("Priority");
		final String label; Sort(String l) { label = l; } }

	public record Learner(String name, String how) {}

	/** move id -> learners (filled once per move from the engine). */
	private static final Map<String, List<Learner>> LEARNERS = new HashMap<>();
	private static final Set<String> LOADING = new HashSet<>();

	// filters stay while the game runs
	private static final Set<String> types = new HashSet<>();
	private static String cat = "", query = "", monQuery = "", lastMove = "";
	private static Sort sort = Sort.NAME;
	private static boolean allForms, favOnly;
	private static double listScroll;

	private String move;
	private ListView moves, mons;
	/** Set when opened from a Pokemon's egg move: the list shows the parents that can pass the move to it. */
	private String eggFor;
	private static final Map<String, List<Learner>> PARENTS = new HashMap<>();
	private static final Map<String, String> GROUPS = new HashMap<>();
	private static int learnVersion;

	public MoveDexScreen(Screen parent, String move, String eggFor) {
		this(parent, move);
		this.eggFor = eggFor;
	}

	public MoveDexScreen(Screen parent, String move) {
		super("PoxBattle MoveDex", parent);
		this.move = move == null || move.isEmpty() ? lastMove : Data.toId(move);
	}

	@Override
	public void tick() {
		super.tick();
		if (!move.isEmpty() && LEARNERS.containsKey(move) && mons != null && mons.rows.isEmpty() && mons.emptyText.startsWith("Loading")) rebuild();
	}

	@Override
	protected void build() {
		root.add(new TitleBar(Icon.DEX_MOVE, "PoxBattle", "MoveDex")).bounds(0, 0, width, TITLE_H);
		DexMenu.add(this, root, width);
		Data d = Data.get();
		int top = top(), bottom = bottom();
		int lw = Math.min(330, width * 2 / 5);
		panel("Moves", M, top, lw, bottom - top).rightText = d.moves.size() + "";
		int y = top + 20;
		TextBox box = root.add(new TextBox(this, query, 40).placeholder("Search name or description...").onChange(q -> { query = q; filterMoves(); }));
		box.bounds(M + 6, y, lw - 12, 16);
		y += 20;
		int cw = (lw - 12) / 9;
		for (int i = 0; i < TYPES.size(); i++) root.add(new TypeToggle(TYPES.get(i))).bounds(M + 6 + (i % 9) * cw, y + (i / 9) * 13, cw - 2, 12);
		y += 29;
		String[][] cats = {{"", "All"}, {"Physical", "Phys"}, {"Special", "Spec"}, {"Status", "Status"}};
		int bw = 40;
		for (int i = 0; i < cats.length; i++) {
			String c = cats[i][0];
			Button b = root.add(new Button(cats[i][1], () -> { cat = c; filterMoves(); }));
			b.activeWhen(() -> cat.equals(c));
			b.bounds(M + 6 + i * (bw + 2), y, bw, 14);
		}
		int sx = M + 6 + 4 * (bw + 2) + 4;
		Button favB = root.add(new Button(Icon.STAR, () -> { favOnly = !favOnly; filterMoves(); }));
		favB.activeWhen(() -> favOnly);
		favB.tip("Only your favourite moves");
		favB.bounds(sx, y, 16, 14);
		sx += 18;
		Button srt = root.add(new Button("Sort: " + sort.label, null));
		srt.action = () -> { sort = Sort.values()[(sort.ordinal() + 1) % Sort.values().length]; srt.label = "Sort: " + sort.label; filterMoves(); };
		srt.tip("Click: next sort order");
		srt.bounds(sx, y, M + lw - 6 - sx, 14);
		y += 18;
		moves = root.add(new ListView());
		moves.rowH = 18;
		moves.emptyText = d.loaded() ? "No move matches the filters" : "Loading data...";
		moves.onSelect = r -> { move = (String) r.data; lastMove = move; listScroll = moves.scroll; rebuild(); };
		moves.bounds(M + 4, y, lw - 8, bottom - y - 4);
		filterMoves();
		moves.scroll = listScroll;

		// the chosen move
		int rx = M + lw + M, rw = width - rx - M;
		Data.Move m = d.moveById.get(move);
		panel(m == null ? "Move" : m.name(), rx, top, rw, bottom - top);
		if (m == null) {
			root.add(new Panel.Text("Choose a move on the left", Theme.TEXT_MUTED)).bounds(rx + 8, top + 24, rw - 16, 10);
			return;
		}
		int dy = top + 22;
		Button star = root.add(new Button("Favourite", () -> { dev.pox.poxbattle.data.Favorites.toggle(dev.pox.poxbattle.data.Favorites.MOVE, m.id()); rebuild(); }).withIcon(Icon.STAR));
		star.activeWhen(() -> dev.pox.poxbattle.data.Favorites.has(dev.pox.poxbattle.data.Favorites.MOVE, m.id()));
		star.bounds(rx + rw - 8 - Gfx.width("Favourite") - 24, top + 2, Gfx.width("Favourite") + 24, 14);
		root.add(new Facts(m)).bounds(rx + 8, dy, rw - 16, 24);
		dy += 28;
		Dialogs.Label desc = root.add(new Dialogs.Label(m.desc().isEmpty() ? "No description" : m.desc(), rw - 16));
		int lines = Math.max(1, Math.min(4, (Gfx.width(m.desc()) + rw - 17) / (rw - 16) + 1));
		desc.bounds(rx + 8, dy, rw - 16, lines * 10);
		dy += lines * 10 + 8;

		if (learnVersion != dev.pox.poxbattle.data.ServerMoves.version) { learnVersion = dev.pox.poxbattle.data.ServerMoves.version; LEARNERS.clear(); PARENTS.clear(); }
		String eggKey = eggFor == null ? null : move + "|" + Data.toId(eggFor);
		List<Learner> all = eggKey == null ? LEARNERS.get(move) : PARENTS.get(eggKey);
		if (all == null && eggKey == null) load(move);
		if (all == null && eggKey != null && LOADING.add(eggKey)) {
			String forId = Data.toId(eggFor), mv = move;
			Engine.get().call("eggParents", forId, mv).thenCombine(Engine.get().call("eggGroupsOf", forId), (a, b) -> new String[]{a, b}).whenComplete((res, err) -> client.execute(() -> {
				LOADING.remove(eggKey);
				PARENTS.put(eggKey, res == null ? List.of() : new Gson().fromJson(res[0], new TypeToken<List<Learner>>() {}.getType()));
				List<String> gr = res == null ? List.of() : new Gson().fromJson(res[1], new TypeToken<List<String>>() {}.getType());
				GROUPS.put(forId, String.join(" / ", gr));
				if (mv.equals(move)) rebuild();
			}));
		}
		if (eggFor != null) {
			String gr = GROUPS.getOrDefault(Data.toId(eggFor), "");
			String eggText = "Egg move for " + eggFor + ": breed with a parent that knows it" + (gr.isEmpty() ? "" : " (egg group " + gr + ")")
				+ ". Usual breeding rules - the server's can differ.";
			int ew = rw - 16 - 84, eggLines = Math.max(2, Math.min(5, Gfx.width(eggText) / Math.max(40, ew - 30) + 1));
			Dialogs.Label egg = root.add(new Dialogs.Label(eggText, ew));
			egg.bounds(rx + 8, dy, ew, eggLines * 10);
			Button allB = root.add(new Button("All learners", () -> { eggFor = null; rebuild(); }));
			allB.tip("Show every Pokemon that learns this move");
			allB.bounds(rx + rw - 8 - 80, dy + 2, 80, 16);
			dy += eggLines * 10 + 6;
		}
		List<Learner> shown = new ArrayList<>();
		if (all != null) for (Learner l : all) {
			Data.Species sp = d.speciesById.get(Data.toId(l.name()));
			if (!allForms && sp != null && hiddenForm(sp)) continue;
			if (!monQuery.isEmpty() && !Data.toId(l.name()).contains(Data.toId(monQuery)) && !l.how().toLowerCase(Locale.ROOT).contains(monQuery.toLowerCase(Locale.ROOT))) continue;
			shown.add(l);
		}
		root.add(new Panel.Text((eggFor != null ? "PARENTS: " : "LEARNED BY ") + (all == null ? "..." : shown.size() + (shown.size() == countVisible(all) ? "" : " of " + countVisible(all)) + " POKEMON"), Theme.TEXT_MUTED))
			.bounds(rx + 8, dy, rw - 16, 10);
		dy += 13;
		int fw = Gfx.width("All forms") + 12;
		TextBox mb = root.add(new TextBox(this, monQuery, 30).placeholder("Search Pokemon or \"Lv\", \"TM\", \"Egg\"...").onChange(q -> { monQuery = q; focusMon = true; rebuild(); }));
		mb.bounds(rx + 8, dy, rw - 16 - fw - 4, 16);
		Button af = root.add(new Button("All forms", () -> { allForms = !allForms; rebuild(); }));
		af.activeWhen(() -> allForms);
		af.tip("Also show Mega, Gigantamax and other battle-only forms");
		af.bounds(rx + rw - 8 - fw, dy, fw, 16);
		dy += 20;
		mons = root.add(new ListView());
		mons.rowH = 20;
		mons.emptyText = all == null ? "Loading the learnsets..." : (eggFor != null ? "No parent found in its egg groups" : "No Pokemon learns it") + (monQuery.isEmpty() ? "" : " (with this search)");
		List<ListView.Row> rows = new ArrayList<>();
		for (Learner l : shown) {
			Data.Species sp = d.speciesById.get(Data.toId(l.name()));
			ListView.Row r = new ListView.Row(l.name()).sub(l.how()).data(l.name());
			if (sp != null) r.right(sp.num() >= 1 ? "#" + (int) sp.num() : "Delta");
			if (Config.get().models) { String n = l.name(); r.icon((g, x, yy, size) -> Models.portrait(g, "mdx", n, Set.of(), x, yy, size, false)); }
			rows.add(r);
		}
		mons.setRows(rows);
		mons.onSelect = r -> client.setScreen(new PokedexScreen(this, (String) r.data));
		mons.bounds(rx + 6, dy, rw - 12, bottom - dy - 4);
		if (focusMon) { focusText(mb); mb.caretToEnd(); focusMon = false; }
	}

	/** Keeps typing in the Pokemon search after the list is rebuilt. */
	private boolean focusMon;

	@Override
	public void rebuild() {
		if (moves != null) listScroll = moves.scroll;
		super.rebuild();
	}

	private static boolean hiddenForm(Data.Species sp) {
		String f = sp.forme() == null ? "" : sp.forme();
		return Data.itemOrBattleForm(sp) || f.contains("Mega") || f.contains("Primal") || f.contains("Gmax");
	}

	private static int countVisible(List<Learner> all) {
		if (allForms) return all.size();
		int n = 0;
		for (Learner l : all) { Data.Species sp = Data.get().speciesById.get(Data.toId(l.name())); if (sp == null || !hiddenForm(sp)) n++; }
		return n;
	}

	private void load(String id) {
		if (!LOADING.add(id)) return;
		Engine.get().call("learners", id).whenComplete((json, err) -> client.execute(() -> {
			LOADING.remove(id);
			List<Learner> l = json == null ? List.of() : new Gson().fromJson(json, new TypeToken<List<Learner>>() {}.getType());
			LEARNERS.put(id, l);
			if (id.equals(move)) rebuild();
		}));
	}

	private void filterMoves() {
		if (moves == null) return;
		Data d = Data.get();
		String q = query.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
		List<Data.Move> out = new ArrayList<>();
		for (Data.Move m : d.moves) {
			if (!types.isEmpty() && !types.contains(m.type())) continue;
			if (!cat.isEmpty() && !cat.equals(m.cat())) continue;
			if (favOnly && !dev.pox.poxbattle.data.Favorites.has(dev.pox.poxbattle.data.Favorites.MOVE, m.id())) continue;
			if (!q.isEmpty() && !(m.name() + " " + m.desc()).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "").contains(q)) continue;
			out.add(m);
		}
		Comparator<Data.Move> byName = Comparator.comparing(Data.Move::name);
		out.sort(switch (sort) {
			case NAME -> byName;
			case POWER -> Comparator.comparingInt((Data.Move m) -> -m.bp()).thenComparing(byName);
			case ACCURACY -> Comparator.comparingDouble((Data.Move m) -> -(m.acc() instanceof Number n ? n.doubleValue() : 101)).thenComparing(byName);
			case PP -> Comparator.comparingDouble((Data.Move m) -> -m.pp()).thenComparing(byName);
			case PRIORITY -> Comparator.comparingDouble((Data.Move m) -> -m.pri()).thenComparing(byName);
		});
		List<ListView.Row> rows = new ArrayList<>();
		int sel = -1;
		for (Data.Move m : out) {
			ListView.Row r = new ListView.Row(m.name()).sub(info(m)).data(m.id());
			if (!m.cat().equals("Status")) r.right(String.valueOf(m.bp()));
			r.dot(TypeChips.COLORS.getOrDefault(m.type(), Theme.TEXT_MUTED));
			if (m.id().equals(move)) sel = rows.size();
			rows.add(r);
		}
		moves.setRows(rows);
		moves.selected = sel;
		moves.scroll = 0;
	}

	static String info(Data.Move m) {
		String acc = m.acc() instanceof Number n ? Math.round(n.doubleValue()) + "%" : "-";
		return m.type() + " · " + (m.cat().equals("Status") ? "Status" : m.cat() + " " + m.bp()) + " · " + acc + " · " + (int) m.pp() + " PP"
			+ (m.pri() != 0 ? " · priority " + (m.pri() > 0 ? "+" : "") + (int) m.pri() : "");
	}

	/** Type chip, category and the numbers of the move in one line, big enough to read at a glance. */
	static final class Facts extends Comp {
		final Data.Move m;
		Facts(Data.Move m) { this.m = m; }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			TypeChips.draw(g, List.of(m.type()), x, y, false);
			int fx = x + TypeChips.width(List.of(m.type()), false) + 8;
			String acc = m.acc() instanceof Number n ? Math.round(n.doubleValue()) + "%" : "never misses";
			String[][] facts = {{"Category", m.cat()}, {"Power", m.cat().equals("Status") ? "-" : String.valueOf(m.bp())},
				{"Accuracy", acc}, {"PP", String.valueOf((int) m.pp()) + " (max " + (int) (m.pp() * 8 / 5) + ")"},
				{"Priority", (m.pri() > 0 ? "+" : "") + (int) m.pri()}};
			for (String[] f : facts) {
				int fw = Math.max(Gfx.width(f[0]), Gfx.width(f[1])) + 12;
				if (fx + fw > x + w) break;
				Gfx.text(g, f[0], fx, y, Theme.TEXT_MUTED);
				Gfx.text(g, f[1], fx, y + 11, Theme.WHITE);
				fx += fw;
			}
		}
	}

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
			Gfx.textCentered(g, TypeChips.label(type, true), x + w / 2, y + 2, on ? Theme.ON_COLOR : Theme.light() ? Theme.TEXT : Theme.TEXT_DIM);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (!types.remove(type)) types.add(type);
			filterMoves();
			return true;
		}

		@Override
		public boolean interactive() { return true; }
	}

	@Override
	protected String status() { return "Click a move to see who learns it · click a Pokemon to open it in the Pokedex"; }

	/** Test bench: opens a move directly. */
	public String benchMonQuery() { return monQuery; }
	public double benchMonBoxY() { for (var c : root.children) if (c instanceof TextBox t && t.placeholder != null && t.placeholder.startsWith("Search Pokemon")) return t.y + 8; return 0; }
	public void benchMove(String id) { move = Data.toId(id); rebuild(); }
}
