package dev.pox.poxbattle.screen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pox.poxbattle.data.Data;
import dev.pox.poxbattle.engine.Engine;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;

/**
 * Type chart to look things up: the grid of all types (attacking type in the rows, defending type in the columns) and
 * a checker for one or two types or a Pokemon: what it is weak to, resists and is immune to, and what its abilities
 * change (Levitate, Flash Fire, Thick Fat ...). The chart comes from the loaded battle data.
 */
public class TypeChartScreen extends PbScreen {
	private static List<String> types = List.of();
	private static final Map<String, Map<String, Double>> CHART = new HashMap<>();   // defender -> attacker -> multiplier
	private static boolean asked;
	private static String t1 = "", t2 = "", pokemon = "";

	/** Abilities that change what a type does to their owner: ability id -> {type, multiplier}. */
	static final Map<String, Object[][]> ABILITY = new LinkedHashMap<>();
	static {
		ABILITY.put("levitate", new Object[][]{{"Ground", 0.0}});
		ABILITY.put("eartheater", new Object[][]{{"Ground", 0.0}});
		ABILITY.put("flashfire", new Object[][]{{"Fire", 0.0}});
		ABILITY.put("wellbakedbody", new Object[][]{{"Fire", 0.0}});
		ABILITY.put("waterabsorb", new Object[][]{{"Water", 0.0}});
		ABILITY.put("stormdrain", new Object[][]{{"Water", 0.0}});
		ABILITY.put("dryskin", new Object[][]{{"Water", 0.0}, {"Fire", 1.25}});
		ABILITY.put("voltabsorb", new Object[][]{{"Electric", 0.0}});
		ABILITY.put("lightningrod", new Object[][]{{"Electric", 0.0}});
		ABILITY.put("motordrive", new Object[][]{{"Electric", 0.0}});
		ABILITY.put("sapsipper", new Object[][]{{"Grass", 0.0}});
		ABILITY.put("thickfat", new Object[][]{{"Fire", 0.5}, {"Ice", 0.5}});
		ABILITY.put("heatproof", new Object[][]{{"Fire", 0.5}});
		ABILITY.put("waterbubble", new Object[][]{{"Fire", 0.5}});
		ABILITY.put("purifyingsalt", new Object[][]{{"Ghost", 0.5}});
		ABILITY.put("fluffy", new Object[][]{{"Fire", 2.0}});
	}

	public TypeChartScreen(Screen parent) {
		super("PoxBattle type chart", parent);
		load();
	}

	private void load() {
		if (asked || !Data.get().loaded()) return;
		asked = true;
		Engine.get().call("typeChart").thenAccept(json -> client.execute(() -> {
			JsonObject o = JsonParser.parseString(json).getAsJsonObject();
			List<String> names = new ArrayList<>();
			for (JsonElement e : o.getAsJsonArray("types")) names.add(e.getAsString());
			for (Map.Entry<String, JsonElement> d : o.getAsJsonObject("chart").entrySet()) {
				Map<String, Double> row = new HashMap<>();
				for (Map.Entry<String, JsonElement> a : d.getValue().getAsJsonObject().entrySet()) row.put(a.getKey(), a.getValue().getAsDouble());
				CHART.put(d.getKey(), row);
			}
			types = names;
			if (client.currentScreen == this) rebuild();
		}));
	}

	static double mult(String atk, String... defs) {
		double m = 1;
		for (String d : defs) if (d != null && !d.isEmpty()) m *= CHART.getOrDefault(d, Map.of()).getOrDefault(atk, 1.0);
		return m;
	}

	static String show(double m) { return m == 0 ? "0" : m == 0.25 ? "1/4" : m == 0.5 ? "1/2" : m == 1.25 ? "1.25" : m == (int) m ? (int) m + "x" : m + "x"; }

	@Override
	protected void build() {
		load();
		root.add(new TitleBar(Icon.SHIELD, "PoxBattle", "Type chart")).bounds(0, 0, width, TITLE_H);
		int top = top(), bottom = bottom();
		if (types.isEmpty()) { root.add(new Panel.Text(Data.get().loaded() ? "Loading the type chart..." : Data.get().status(), Theme.TEXT_MUTED)).bounds(M, top + 4, width - 2 * M, 10); return; }
		int n = types.size();
		int cell = Math.max(9, Math.min(15, Math.min((bottom - top - 40) / (n + 1), (width * 55 / 100 - 50) / n)));
		int gw = 46 + n * cell + 12;
		panel("Attacking type (rows) against defending type (columns)", M, top, gw, bottom - top);
		root.add(new Grid(cell)).bounds(M + 6, top + 20, gw - 12, (n + 1) * cell + 4);

		int x = M + gw + M, w = width - x - M;
		Panel cp = panel("Check a typing", x, top, w, bottom - top);
		cp.rightText = pokemon.isEmpty() ? (t1.isEmpty() ? "pick types or a Pokemon" : t1 + (t2.isEmpty() ? "" : " / " + t2)) : pokemon;
		int y = top + 22, bx = x + 8;
		for (String t : types) {
			int bw = Gfx.width(t) + 8;
			if (bx + bw > x + w - 8) { bx = x + 8; y += 16; }
			Button b = root.add(new Button(t, () -> pick(t)));
			b.activeWhen(() -> t.equals(t1) || t.equals(t2));
			b.bounds(bx, y, bw, 14);
			bx += bw + 2;
		}
		y += 20;
		int pw = Gfx.width("Pick a Pokemon") + 24;
		root.add(new Button("Pick a Pokemon", () -> openPopup(new SpeciesPopup(this, pokemon, sp -> {
			pokemon = sp.name();
			t1 = sp.types().get(0);
			t2 = sp.types().size() > 1 ? sp.types().get(1) : "";
			rebuild();
		}))).withIcon(Icon.SEARCH)).bounds(x + 8, y, pw, 16);
		root.add(new Button("Clear", () -> { t1 = ""; t2 = ""; pokemon = ""; rebuild(); })).bounds(x + 12 + pw, y, 44, 16);
		y += 22;
		if (t1.isEmpty()) {
			root.add(new Dialogs.Label("Click one or two types (or the column heads of the grid), or pick a Pokemon, to see what hits it hard and what it shrugs off.", w - 16)).bounds(x + 8, y, w - 16, 40);
			return;
		}
		// groups by multiplier
		double[] order = {4, 2, 0.5, 0.25, 0};
		String[] names = {"Very weak to (4x)", "Weak to (2x)", "Resists (1/2)", "Resists strongly (1/4)", "Immune to (0)"};
		int[] cols = {Theme.DANGER, Theme.CONFLICT, Theme.GOOD, Theme.GOOD, Theme.ACCENT_LIGHT};
		for (int k = 0; k < order.length; k++) {
			List<String> hit = new ArrayList<>();
			for (String a : types) if (mult(a, t1, t2) == order[k]) hit.add(a);
			if (hit.isEmpty()) continue;
			if (y + 24 > bottom - 4) break;
			root.add(new Panel.Text(names[k], cols[k])).bounds(x + 8, y, w - 16, 10);
			root.add(new Chips(hit)).bounds(x + 8, y + 11, w - 16, 12);
			y += 27;
		}
		// what the Pokemon's abilities change
		Data.Species sp = pokemon.isEmpty() ? null : Data.get().speciesById.get(Data.toId(pokemon));
		if (sp != null) {
			List<String> lines = new ArrayList<>();
			for (String ab : new LinkedHashSet<>(sp.abilities().values())) {
				Object[][] ch = ABILITY.get(Data.toId(ab));
				if (ch == null) continue;
				List<String> parts = new ArrayList<>();
				for (Object[] c : ch) {
					double base = mult((String) c[0], t1, t2), m = (Double) c[1];
					parts.add(c[0] + " " + show(m == 0 ? 0 : base * m) + " (instead of " + show(base) + ")");
				}
				lines.add("With " + ab + ": " + String.join(", ", parts));
			}
			if (!lines.isEmpty() && y + 12 < bottom - 4) {
				root.add(new Panel.Text("ABILITIES", Theme.TEXT_MUTED)).bounds(x + 8, y, w - 16, 10);
				root.add(new Dialogs.Label(String.join("\n", lines), w - 16)).bounds(x + 8, y + 12, w - 16, Math.max(10, bottom - y - 16));
			}
		}
	}

	private void pick(String t) {
		pokemon = "";
		if (t.equals(t1)) { t1 = t2; t2 = ""; }
		else if (t.equals(t2)) t2 = "";
		else if (t1.isEmpty()) t1 = t;
		else if (t2.isEmpty()) t2 = t;
		else { t1 = t2; t2 = t; }
		rebuild();
	}

	/** Type names as coloured chips in a row. */
	static final class Chips extends Comp {
		final List<String> list;
		Chips(List<String> list) { this.list = list; }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean small = TypeChips.width(list, false) > w;
			TypeChips.draw(g, list, x, y, small);
		}
		@Override public boolean over(double mx, double my) { return false; }
	}

	/** The grid: rows attack, columns defend. */
	final class Grid extends Comp {
		final int cell;
		Grid(int cell) { this.cell = cell; }

		private int col(double mx) { return (int) Math.floor((mx - x - 46) / cell); }
		private int row(double my) { return (int) Math.floor((my - y - cell) / cell); }

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int n = types.size(), hc = col(mx), hr = row(my);
			for (int i = 0; i < n; i++) {
				String t = types.get(i);
				int tc = TypeChips.COLORS.getOrDefault(t, Theme.TEXT_MUTED);
				// column head (defender): a colour block with the first letters
				int cx = x + 46 + i * cell;
				boolean pickd = t.equals(t1) || t.equals(t2);
				Gfx.fill(g, cx, y, cell - 1, cell - 1, tc);
				if (pickd) Gfx.box(g, cx - 1, y - 1, cell + 1, cell + 1, 0, Theme.WHITE);
				small(g, t.substring(0, Math.min(2, t.length())), cx + (cell - 1) / 2f, y + (cell - 8) / 2f + 1, 0xFF0E0F12);
				// row head (attacker)
				int ry = y + cell + i * cell;
				Gfx.fill(g, x, ry, 3, cell - 1, tc);
				Gfx.text(g, Gfx.trim(t, 40), x + 5, ry + (cell - 9) / 2, i == hr ? Theme.WHITE : Theme.TEXT_DIM);
			}
			for (int r = 0; r < n; r++) for (int c = 0; c < n; c++) {
				double m = mult(types.get(r), types.get(c));
				int cx = x + 46 + c * cell, cy = y + cell + r * cell;
				int bg = m == 2 ? 0xFF1F6B4E : m == 0.5 ? 0xFF6B3A1A : m == 0 ? 0xFF0E0F12 : (r == hr || c == hc ? Theme.ROW_HOVER : Theme.PANEL_LIGHT);
				Gfx.fill(g, cx, cy, cell - 1, cell - 1, bg);
				if (m != 1) small(g, m == 2 ? "2" : m == 0.5 ? "½" : "0", cx + (cell - 1) / 2f, cy + (cell - 8) / 2f + 1, m == 0 ? 0xFF8A919B : Theme.ON_COLOR);
			}
		}

		private void small(DrawContext g, String s, float cx, float cy, int color) {
			var m = g.getMatrices();
			m.push();
			m.translate(cx, cy, 0);
			float sc = cell >= 13 ? 1f : 0.75f;
			m.scale(sc, sc, 1);
			Gfx.textCentered(g, s, 0, 0, color);
			m.pop();
		}

		@Override
		public boolean click(double mx, double my, int button) {
			int c = col(mx);
			if (button == 0 && c >= 0 && c < types.size()) pick(types.get(c));
			return true;
		}

		@Override public boolean interactive() { return true; }

		@Override
		public String tooltipAt(double mx, double my) {
			int c = col(mx), r = row(my);
			if (c < 0 || c >= types.size()) return null;
			if (r < 0 || r >= types.size()) return "Defending type " + types.get(c) + "\nClick: check this type on the right";
			double m = mult(types.get(r), types.get(c));
			return types.get(r) + " move against " + types.get(c) + ": " + (m == 0 ? "no effect" : m == 2 ? "super effective (2x)" : m == 0.5 ? "not very effective (1/2)" : "normal (1x)");
		}
	}

	@Override
	protected String status() { return "Green: super effective · brown: not very effective · black: no effect · click a column head or the type buttons"; }
}
