package dev.pox.poxmon.breed;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.cobble.Cobble;
import dev.pox.poxmon.cobble.Dex;
import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.SpeciesData;
import dev.pox.poxmon.pc.Draw;
import dev.pox.poxmon.screen.Base;
import dev.pox.poxmon.screen.SettingsScreen;
import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Dialogs;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.ListView;
import dev.pox.poxmon.ui.Panel;
import dev.pox.poxmon.ui.Popup;
import dev.pox.poxmon.ui.TextBox;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Breeding planner (owner's choice: draft A). Left: the target (species, nature, hidden ability, which IVs must be
 * 31). Right: every pair from party + boxes that can give that egg, best first, with the items each parent holds.
 */
public final class PlannerScreen extends Base {
	private static final int LEFT_W = 172;
	private List<Mon> mons = new ArrayList<>();
	private List<Breeding.Pair> pairs = new ArrayList<>();
	private int pool, leftOut, impossible;
	private ListView list;
	private Breeding.Pair selected;
	private int lx, ly, lw, lh, dx, dy, dw, dh;

	public PlannerScreen(Screen parent) {
		super(parent, Icon.HEART, "Breeding planner");
	}

	@Override
	protected void init() {
		mons = Cobble.all();
		recompute();
		super.init();
	}

	private void recompute() {
		Config.Target t = Config.get().target;
		leftOut = 0;
		for (Mon m : mons) if (m.neutered()) leftOut++;
		pool = mons.size();
		pairs = t.species.isEmpty() ? new ArrayList<>() : Breeding.best(mons, t, 200);
		// pairs that can never give the target are only listed when nothing better exists
		impossible = 0;
		if (pairs.stream().anyMatch(p -> p.chance > 0)) {
			impossible = (int) pairs.stream().filter(p -> p.chance <= 0).count();
			pairs.removeIf(p -> p.chance <= 0);
		}
		if (pairs.size() > 60) pairs = new ArrayList<>(pairs.subList(0, 60));
		selected = pairs.isEmpty() ? null : pairs.get(0);
	}

	@Override
	protected void build() {
		titleBar();
		Config.Target t = Config.get().target;
		int top = TITLE_H + 8, bottom = height - STATUS_H - 8;
		root.add(new Button(Icon.GEAR, () -> MinecraftClient.getInstance().setScreen(new SettingsScreen(this))).tip("Settings"))
			.bounds(width - 26, 3, 18, 18);
		root.add(new Button("Box analysis", () -> MinecraftClient.getInstance().setScreen(new AnalysisScreen(this))).withIcon(Icon.SEARCH)
			.tip("Every breedable line in your boxes: what a finished one needs\n(Delta ranked set through PoxBattle) and how far you are"))
			.bounds(width - 26 - 4 - 84, 4, 84, 16);

		// ---- target
		lx = 8;
		ly = top;
		lw = Math.min(LEFT_W, width / 3);
		lh = bottom - top;
		root.add(new Panel("Target")).bounds(lx, ly, lw, lh);
		int y = ly + 22, x = lx + 6, w = lw - 12;
		SpeciesData.Info ti = SpeciesData.get(t.species);
		String sp = t.species.isEmpty() ? "Pick species..." : ti != null ? ti.name() : t.species;
		root.add(new Button(sp, this::pickSpecies).tip("The Pokemon you want to hatch")).bounds(x + 46, y, w - 46, 16);
		y += 20;
		root.add(new Button(t.nature.isEmpty() ? "Any" : t.nature, this::pickNature).tip("Wanted nature (Everstone)")).bounds(x + 46, y, w - 46, 16);
		y += 20;
		root.add(new Button(t.hiddenAbility ? "Hidden" : "Any", () -> {
			t.hiddenAbility = !t.hiddenAbility;
			changed();
		}).activeWhen(() -> t.hiddenAbility).tip("Wanted: hidden ability (from the mother, 60 %)")).bounds(x + 46, y, w - 46, 16);
		y += 26;
		int bw = (w - 5 * 2) / 6;
		for (int i = 0; i < 6; i++) {
			int idx = i;
			root.add(new Button(t.perfect[i] ? "31" : "any", () -> {
				t.perfect[idx] = !t.perfect[idx];
				changed();
			}).activeWhen(() -> t.perfect[idx]).tip(Dex.STATS[i] + ": must be 31 or any")).bounds(x + i * (bw + 2), y + 22, bw, 16);
		}
		root.add(new Button("Reset target", () -> {
			Config.get().target = new Config.Target();
			changed();
		})).bounds(x, ly + lh - 22, w, 16);

		// ---- pairs
		int rx = lx + lw + 8, rw = width - rx - 8;
		dh = 64;
		dx = rx;
		dw = rw;
		dy = bottom - dh;
		list = root.add(new ListView());
		list.rowH = 22;
		list.emptyText = t.species.isEmpty() ? "Pick a target species on the left" : "No pair in your boxes gives this egg";
		list.bounds(rx, top + 14, rw, dy - top - 14 - 6);
		List<ListView.Row> rows = new ArrayList<>();
		for (Breeding.Pair p : pairs) {
			Mon f = p.mother, o = p.mother == p.a ? p.b : p.a;
			String items = "Destiny Knot: " + p.knotOn + (p.everstoneOn.isEmpty() ? "" : " - Everstone: " + p.everstoneOn);
			ListView.Row r = new ListView.Row(label(f) + "  x  " + label(o)).sub(items + (p.warnings.isEmpty() ? "" : " - " + p.warnings.get(0)))
				.right(Breeding.chanceText(p.chance)).data(p);
			r.dot(p.chance >= 1 / 8.0 ? Theme.GOOD : p.chance >= 1 / 64.0 ? Theme.ACCENT_LIGHT : p.chance > 0 ? Theme.TEXT_MUTED : Theme.CONFLICT);
			rows.add(r);
		}
		list.setRows(rows);
		if (selected != null) list.selected = pairs.indexOf(selected);
		list.onSelect = r -> selected = (Breeding.Pair) r.data;
		root.add(new Panel("Why")).bounds(dx, dy, dw, dh);
	}

	private static String label(Mon m) {
		return m.name + " " + m.genderMark() + " (" + m.where() + ")";
	}

	private void changed() {
		Config.get().save();
		recompute();
		rebuild();
	}

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		super.renderOverlay(g, mx, my, delta);
		Config.Target t = Config.get().target;
		int x = lx + 6, w = lw - 12, y = ly + 22;
		Gfx.text(g, "Species", x, y + 4, Theme.TEXT_DIM);
		Gfx.text(g, "Nature", x, y + 24, Theme.TEXT_DIM);
		Gfx.text(g, "Ability", x, y + 44, Theme.TEXT_DIM);
		Draw.header(g, "IVS", null, x, y + 64, w, 0);
		int bw = (w - 5 * 2) / 6;
		for (int i = 0; i < 6; i++) Gfx.textCentered(g, Dex.STATS[i], x + i * (bw + 2) + bw / 2, y + 76, Theme.TEXT_MUTED);
		int ry = y + 112;
		Draw.header(g, "RULES", null, x, ry, w, 0);
		ry += 12;
		for (String l : Dialogs.wrap("Usual rules: Destiny Knot passes 5 IVs, Everstone the nature, hidden ability from the mother (60 %). "
			+ (Config.get().leaveOutNeutered ? "Neutered Pokemon are left out." : ""), w)) {
			if (ry > ly + lh - 40) break;
			Gfx.text(g, l, x, ry, Theme.TEXT_MUTED);
			ry += 10;
		}
		SpeciesData.Info ti = SpeciesData.get(t.species);
		if (ti != null) {
			ry += 4;
			Gfx.text(g, Gfx.trim("Egg groups: " + String.join(", ", ti.eggGroups().stream().map(SpeciesData::eggLabel).toList()), w), x, ry, Theme.TEXT_DIM);
		}

		int rx = list.x;
		Draw.header(g, "BEST PAIRS FROM YOUR PARTY AND BOXES", pool + " Pokemon" + (leftOut > 0 && Config.get().leaveOutNeutered ? " - " + leftOut + " neutered left out" : ""),
			rx, list.y - 12, list.w, Theme.TEXT_MUTED);

		if (selected != null) {
			Breeding.Pair p = selected;
			int tx = dx + 8, ty = dy + 22;
			Gfx.text(g, Gfx.trim("Egg: " + speciesName(Breeding.eggSpecies(p.a, p.b)) + " - per egg: " + Breeding.chanceText(p.chance), dw - 16), tx, ty,
				p.chance > 0 ? Theme.GOOD : Theme.CONFLICT);
			String iv = "IVs " + pct(p.ivChance) + ", nature " + pct(p.natureChance) + (t.hiddenAbility ? ", hidden ability " + pct(p.abilityChance) : "")
				+ " - about " + p.expectedPerfect + " of the wanted IVs perfect";
			Gfx.text(g, Gfx.trim(iv, dw - 16), tx, ty + 11, Theme.TEXT);
			Gfx.text(g, Gfx.trim(p.mother.name + ": " + Breeding.parentLine(p.mother) + "   |   " + other(p).name + ": " + Breeding.parentLine(other(p)), dw - 16),
				tx, ty + 22, Theme.TEXT_DIM);
			if (!p.warnings.isEmpty()) Gfx.text(g, Gfx.trim(String.join(" - ", p.warnings), dw - 16), tx, ty + 33, Theme.CONFLICT);
		} else {
			Gfx.text(g, "Select a pair to see why it is good.", dx + 8, dy + 22, Theme.TEXT_MUTED);
		}
	}

	private static Mon other(Breeding.Pair p) {
		return p.mother == p.a ? p.b : p.a;
	}

	private static String pct(double v) {
		if (v >= 0.995) return "100 %";
		if (v <= 0) return "0 %";
		return v >= 0.1 ? Math.round(v * 100) + " %" : String.format(Locale.ROOT, "%.1f %%", v * 100);
	}

	private static String speciesName(String id) {
		SpeciesData.Info i = SpeciesData.get(id);
		return i == null ? id : i.name();
	}

	@Override
	protected String status() {
		if (Config.get().target.species.isEmpty()) return "Pick a target - the list uses every Pokemon of your party and PC";
		return pairs.size() + " pairs" + (impossible > 0 ? " (" + impossible + " more can never give the target)" : "")
			+ " - items: Destiny Knot (5 IVs) and Everstone (nature)";
	}

	// ------------------------------------------------------------------ pickers

	private void pickSpecies() {
		Map<String, String> owned = new LinkedHashMap<>();
		for (Mon m : mons) {
			SpeciesData.Info i = SpeciesData.get(m.speciesId);
			if (i != null && !i.undiscovered() && !i.ditto()) owned.putIfAbsent(SpeciesData.strip(m.speciesId), i.name());
		}
		List<ListView.Row> rows = new ArrayList<>();
		rows.add(ListView.Row.header("In your boxes"));
		owned.entrySet().stream().sorted(Map.Entry.comparingByValue()).forEach(e -> rows.add(new ListView.Row(e.getValue()).data(e.getKey())));
		rows.add(ListView.Row.header("All species"));
		for (SpeciesData.Info i : SpeciesData.all()) if (!i.undiscovered() && !i.ditto()) rows.add(new ListView.Row(i.name()).data(i.id()));
		openPopup(new Picker("Target species", rows, id -> {
			Config.get().target.species = "cobblemon:" + id;
			changed();
		}));
	}

	private void pickNature() {
		List<ListView.Row> rows = new ArrayList<>();
		rows.add(new ListView.Row("Any").data(""));
		for (String n : Dex.NATURE_NAMES) {
			int[] e = Dex.nature(n);
			rows.add(new ListView.Row(n).right(e[0] < 0 ? "neutral" : "+" + Dex.STATS[e[0]] + " -" + Dex.STATS[e[1]]).data(n));
		}
		openPopup(new Picker("Nature", rows, n -> {
			Config.get().target.nature = n;
			changed();
		}));
	}

	/** List popup with a search field. */
	private final class Picker extends Popup {
		private final List<ListView.Row> all;
		private final java.util.function.Consumer<String> onPick;
		private String query = "";

		Picker(String title, List<ListView.Row> rows, java.util.function.Consumer<String> onPick) {
			super(title);
			this.all = rows;
			this.onPick = onPick;
			closeOnOutside = true;
		}

		@Override
		protected void build(int sw, int sh) {
			center(sw, sh, 220, Math.min(300, sh - 20));
			int cy = contentY();
			// the search field is made once per layout and never rebuilt while typing (rebuilding it lost the cursor
			// and mixed up the letters): typing only filters the list below it
			TextBox box = add(new TextBox(PlannerScreen.this, query, 40));
			box.bounds(x + 6, cy, w - 12, 16);
			ListView lv = add(new ListView());
			lv.bounds(x + 6, cy + 22, w - 12, y + h - cy - 28);
			lv.onSelect = r -> {
				close();
				onPick.accept((String) r.data);
			};
			filter(lv);
			box.onChange(q -> {
				query = q;
				filter(lv);
			});
			focusLater = box;
		}

		private void filter(ListView lv) {
			String q = query.toLowerCase(Locale.ROOT).trim();
			List<ListView.Row> rows = new ArrayList<>();
			for (ListView.Row r : all) if (r.header ? q.isEmpty() : r.label.toLowerCase(Locale.ROOT).contains(q)) rows.add(r);
			lv.setRows(rows);
			lv.scroll = 0;
		}

		TextBox focusLater;

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			super.render(g, mx, my, delta);
			if (focusLater != null) {
				PlannerScreen.this.focusText(focusLater);
				focusLater = null;
			}
		}
	}
}
