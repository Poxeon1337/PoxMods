package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.glfw.GLFW;

import java.util.*;

/**
 * Pokedex: every Pokemon in Pokedex order (one entry per Pokemon), with all its forms together (regional, Delta,
 * Mega, item forms ...). The selected form is shown large and can be turned by the player (drag, arrow keys; scroll
 * zooms; nothing turns by itself), with skin / Shiny, types, base stats, abilities and the item a form needs.
 */
public class PokedexScreen extends PbScreen {
	private static String lastBase = "", lastForm = "";
	private String query = "";
	private String base, form;
	private String skin = "";
	private boolean shiny;
	private float yaw = 35, pitch = 13, zoom = 1;
	private TileGrid list;
	/** Scroll position of the tiles, kept when another Pokemon is picked (the list must not move). */
	private static double listScroll = -1;
	// filter & sort (kept while the game runs)
	static final String[] SORTS = {"Dex no", "Name", "Base stats", "Speed", "Ranked usage", "Skins"};
	static final String[] SHOWS = {"All", "Favourites", "Delta & special", "Has skins", "Megas", "Legendary", "Mythical"};
	private static String sortBy = "Dex no", show = "All", type = "Any", skinGroup = "Any";
	/** Pokemon (group key) -> its skins: {form name, aspect}, each aspect once (the first form that has it). */
	private static final Map<String, List<String[]>> SKINS = new HashMap<>();
	/** Skin groups by how many Pokemon have them (most first); null until counted. */
	private static List<String> skinGroups;
	private static final char SEP = '\u0001';

	public PokedexScreen(Screen parent) {
		super("PoxBattle", parent);
		base = lastBase;
		form = lastForm;
	}

	/** Opens on one form (the test bench and links from other screens). */
	public PokedexScreen(Screen parent, String species) {
		this(parent);
		Data d = Data.get();
		Data.Species sp = d.speciesById.get(Data.toId(species));
		base = sp != null ? groupKey(sp) : "";
		form = d.speciesById.containsKey(Data.toId(species)) ? d.speciesById.get(Data.toId(species)).name() : "";
	}

	/** Opens on one form in one skin (from the list of new textures). */
	public PokedexScreen(Screen parent, String species, String skinAspect) {
		this(parent, species);
		skin = skinAspect == null ? "" : skinAspect;
		listScroll = -1;
	}

	/**
	 * Group of a form: its Pokedex number together with the first part of its base name, so "Diancie-Ruby" and
	 * "Hoopa-Delta-Unbound" join Diancie / Hoopa, while Delta's own Pokemon that share a number (Ampharia, Deciraptor)
	 * stay apart.
	 */
	static String groupKey(Data.Species s) {
		String base = Data.get().baseOf(s.name());
		String root = Data.toId(base.contains("-") ? base.substring(0, base.indexOf('-')) : base);
		return (s.num() >= 1 ? (int) s.num() : 0) + "|" + root;
	}

	/** Pokemon (base) -> its forms, base first; Pokedex order. */
	private static LinkedHashMap<String, List<Data.Species>> groups() {
		Data d = Data.get();
		Map<String, List<Data.Species>> g = new HashMap<>();
		// grouped by Pokedex number (Delta enters some forms with an own base name), own Delta Pokemon by base name
		for (Data.Species s : d.species) g.computeIfAbsent(groupKey(s), k -> new ArrayList<>()).add(s);
		List<String> keys = new ArrayList<>(g.keySet());
		keys.sort(Comparator.<String>comparingDouble(k -> {
			double n = g.get(k).get(0).num();
			return n >= 1 ? n : 1e6 - n;
		}).thenComparing(k -> k));
		LinkedHashMap<String, List<Data.Species>> out = new LinkedHashMap<>();
		for (String k : keys) {
			List<Data.Species> forms = g.get(k);
			forms.sort(Comparator.<Data.Species>comparingInt(s -> s.forme() == null || s.forme().isEmpty() ? (Data.toId(s.name()).equals(Data.toId(d.baseOf(s.name()))) ? 0 : 1) : 2)
				.thenComparingInt(s -> Data.itemOrBattleForm(s) ? 1 : 0).thenComparing(Data.Species::name));
			out.put(k, forms);
		}
		return out;
	}

	@Override
	protected void build() {
		root.add(new TitleBar(Icon.DEX_MON, "PoxBattle", "Pokedex")).bounds(0, 0, width, TITLE_H);
		{
			// the other dexes as their own buttons
			String[] names = {"PlushDex", "ItemDex", "AbilityDex", "MoveDex"};
			Runnable[] acts = {() -> client.setScreen(new PlushDexScreen(parent)), () -> client.setScreen(new InfoDexScreen(parent, InfoDexScreen.Kind.ITEM, "")),
				() -> client.setScreen(new InfoDexScreen(parent, InfoDexScreen.Kind.ABILITY, "")), () -> client.setScreen(new MoveDexScreen(parent, ""))};
			int bx = width - M;
			for (int i = 0; i < names.length; i++) {
				int bw = Gfx.width(names[i]) + 12;
				bx -= bw;
				root.add(new Button(names[i], acts[i])).bounds(bx, 3, bw, 18);
				bx -= 3;
			}
		}
		Data d = Data.get();
		int top = top(), bottom = bottom();
		if (!d.loaded()) { root.add(new Panel.Text("Loading the Pokemon data...", Theme.TEXT_MUTED)).bounds(M, top, 300, 10); return; }
		LinkedHashMap<String, List<Data.Species>> groups = groups();
		if (base.isEmpty() || !groups.containsKey(base)) base = groups.keySet().iterator().next();
		List<Data.Species> forms = groups.get(base);
		Data.Species cur = forms.stream().filter(s -> s.name().equals(form)).findFirst().orElse(forms.get(0));
		form = cur.name();
		lastBase = base; lastForm = form;

		// --- tiles of Pokemon (3 per row, 2 when the window is narrow / the GUI scale big)
		int listW = Math.min(250, width / 3);
		Panel lp = panel("Pokemon", M, top, listW, bottom - top);
		int fbw = Gfx.width("Filter" + (filters() > 0 ? " (" + filters() + ")" : "")) + 26;
		TextBox box = root.add(new TextBox(this, query, 40).placeholder("Search name or type...").onChange(q -> { query = q; list.scroll = 0; listScroll = 0; fillList(groups); }));
		box.bounds(M + 6, top + 20, listW - 12 - fbw - 4, 16);
		Button fb0 = root.add(new Button("Filter" + (filters() > 0 ? " (" + filters() + ")" : ""), null).withIcon(Icon.FILTER));
		fb0.action = () -> openPopup(filterPopup(M + listW, top + 20, groups));
		if (filters() > 0 || !sortBy.equals("Dex no")) fb0.style(Button.Style.ACCENT);
		fb0.tip("Sort (Dex no, name, base stats, speed, ranked usage, skins) and filter (Delta, skins, Megas, skin group, type)\nSkins are found by the search too (e.g. molten)");
		fb0.bounds(M + listW - 6 - fbw, top + 20, fbw, 16);
		list = root.add(new TileGrid());
		list.emptyText = "No Pokemon fits the search and filters";
		list.onSelect = t -> {
			String[] k = ((String) t.data).split(String.valueOf(SEP), -1);   // a skin tile carries form and skin too
			base = k[0];
			form = k.length > 1 ? k[1] : "";
			skin = k.length > 2 ? k[2] : "";
			listScroll = list.scroll;
			rebuild();
		};
		list.bounds(M + 4, top + 40, listW - 6, bottom - top - 42);
		fillList(groups);
		lp.rightText = list.tiles.size() + " / " + groups.size();

		// --- forms
		int x = M + listW + M, w = width - x - M;
		Data.Species b0 = forms.get(0);
		Panel fp = panel((b0.num() >= 1 ? "#" + (int) b0.num() + "  " : "") + d.baseOf(b0.name()), x, top, w, bottom - top);
		fp.rightText = forms.size() == 1 ? "1 form" : forms.size() + " forms";
		// the head in the colour of the Pokemon's first type
		if (!b0.types().isEmpty()) fp.headColor = Col.shade(TypeChips.COLORS.getOrDefault(b0.types().get(0), 0), 0.82f);
		int fx = x + 8, fy = top + 20;
		for (Data.Species f : forms) {
			String first = forms.get(0).name() + "-";
			// a form of a form says both ("ATOM-Mega", "Delta-Mega"): its own forme name alone is just "Mega"
			String label = d.isBondForm(f.name()) ? "Bond"
				: f != forms.get(0) && f.base() != null && !f.base().equals(forms.get(0).name()) && f.name().startsWith(first) ? f.name().substring(first.length())
				: f.forme() != null && !f.forme().isEmpty() ? f.forme()
				: f == forms.get(0) ? "Normal" : f.name().startsWith(first) ? f.name().substring(first.length()) : f.name();
			int bw = Gfx.width(label) + 14;
			if (fx + bw > x + w - 8) { fx = x + 8; fy += 18; }
			Button fb = root.add(new Button(label, () -> { form = f.name(); skin = ""; rebuild(); }));
			fb.activeWhen(() -> f.name().equals(form));
			if (d.isBondForm(f.name())) fb.tip(d.shownName(f) + "\nWhat the Pokemon turns into in a battle with its Bond ability (\"" + f.name() + "\" in the battle data)");
			else if (TeamGen.isSpecialForm(f)) fb.tip(f.name() + " (Delta / special form)");
			else fb.tip(f.name());
			fb.bounds(fx, fy, bw, 16);
			fx += bw + 3;
		}
		fy += 22;

		// --- big view (left) and info (right)
		int infoW = Math.min(220, w / 3);
		int vw = w - 16 - infoW - 8, vh = bottom - fy - 8;
		View view = root.add(new View());
		view.bounds(x + 8, fy, vw, vh);
		List<String> looks = Models.skins(cur.name());
		List<String> skins = new ArrayList<>(looks);
		skins.remove("radiant");
		int bx = x + 11, by = fy + 3;
		List<Comp> bar = new ArrayList<>();   // the buttons above the model, in order: wrapped into rows below
		// Shiny and Radiant are the two colour variants of a Pokemon: one or the other, never both
		Button sh = root.add(new Button("Shiny", () -> { shiny = !shiny; if (shiny && "radiant".equals(skin)) skin = ""; }));
		sh.activeWhen(() -> shiny || Models.shinyOnly(form, skin));
		sh.tip("Shiny colours (some skins exist only as shiny and are always shown that way)");
		int sw = Gfx.width("Shiny") + 10;
		sh.bounds(bx, by, sw, 14);
		bar.add(sh);
		int px = bx + sw + 2;
		{
			boolean hasRadiant = looks.contains("radiant");
			Button rad = root.add(new Button("Radiant", () -> { skin = "radiant".equals(skin) ? "" : "radiant"; if ("radiant".equals(skin)) shiny = false; }));
			rad.activeWhen(() -> "radiant".equals(skin));
			// Radiant is a look of the normal Pokemon: a skin has none
			rad.enabledWhen(() -> hasRadiant && (skin.isEmpty() || "radiant".equals(skin)));
			rad.tip(!hasRadiant ? "No Radiant look for this Pokemon in the loaded resources" : "Radiant colours (instead of Shiny; skins have no Radiant look)");
			rad.bounds(px, by, Gfx.width("Radiant") + 10, 14);
			bar.add(rad);
			px += Gfx.width("Radiant") + 12;
		}

		// puts this look (skin, shiny) on the Pokemon in the selected team, or adds the Pokemon to it
		{
			String teamName = Teams.names().contains(Config.get().team) ? Config.get().team : "";
			Button use = root.add(new Button("Use in team", () -> useInTeam(cur)).withIcon(Icon.PLUS));
			use.enabledWhen(() -> !teamName.isEmpty());
			use.tip(teamName.isEmpty() ? "No team selected yet (team builder)" : "Team \"" + teamName + "\": gives this Pokemon the look shown here (skin, shiny).\nNot in the team yet: adds it with its most used ranked set.");
			use.bounds(px, by, Gfx.width("Use in team") + 24, 14);
			bar.add(use);
			int ux = px + Gfx.width("Use in team") + 28;
			String favName = cur.name();
			Button fav = root.add(new Button("Favourite", () -> { Favorites.toggle(Favorites.POKEMON, favName); rebuild(); }).withIcon(Icon.STAR));
			fav.activeWhen(() -> Favorites.has(Favorites.POKEMON, favName));
			fav.tip("Star this Pokemon; the filter can show only your favourites");
			fav.bounds(ux, by, Gfx.width("Favourite") + 24, 14);
			bar.add(fav);
			int nx = ux + Gfx.width("Favourite") + 30;
			if (dev.pox.poxbattle.dev.Dev.PRESENT) {
				// save the model as it is shown (form, skin, Shiny / Radiant, the way it is turned)
				Button[] expRef = new Button[1];
				Button exp = root.add(new Button("Export", () -> {
					int ex = expRef[0].x, ey = expRef[0].y + 15;
					Set<String> lk = look();
					Models.Files f = Models.files(form, lk);
					List<String> parts = new ArrayList<>(List.of(Data.get().shownName(cur)));
					if (!skin.isEmpty()) parts.add(skin);
					if (lk.contains("shiny")) parts.add("shiny");
					float ya = yaw, pi = pitch;
					dev.pox.poxbattle.dev.Dev.exportMenu(this, ex, ey, String.join("_", parts),
						(g, bx2, by2, bw2, bh2) -> Models.drawTurnable(g, "export", form, lk, bx2, by2, bw2, bh2, 0.92f, ya, pi, 1f), f.model(), f.textures());
				}).withIcon(Icon.DOWNLOAD));
				exp.tip("Save this model in the look shown: picture, Blockbench files or 3D file");
				exp.bounds(nx - 2, by, Gfx.width("Export") + 24, 14);
				expRef[0] = exp;
				bar.add(exp);
				nx += Gfx.width("Export") + 28;
			}
			{
				// the model's poses and animations: a drop-down of what this model has
				Button[] anRef = new Button[1];
				Button an = root.add(new Button("Animation", () -> animationMenu(anRef[0].x, anRef[0].y + 15)).withIcon(Icon.PLAY));
				anRef[0] = an;
				an.enabledWhen(() -> Config.get().models && Config.get().modelAnimations);
				an.activeWhen(() -> !pose.isEmpty() && !pose.equals("BATTLE:"));   // the Mask button lights up on its own
				an.tip(Config.get().modelAnimations ? "Show the model in another pose (walking, sleeping, flying ...)\nor play one of its animations (cry, attacks, fainting ...)"
					: "Turn on \"Pokemon animations\" in the settings first");
				an.bounds(nx - 2, by, Gfx.width("Animation") + 24, 14);
				bar.add(an);
				nx += Gfx.width("Animation") + 28;
			}
			if (masked(form)) {
				// Ogerpon wears its mask only in battle: shows the model in its battle stance, mask on
				Button mk = root.add(new Button("Mask", () -> { pose = pose.startsWith("BATTLE:") ? "" : "BATTLE:"; posedForm = form; }));
				mk.activeWhen(() -> pose.startsWith("BATTLE:"));
				mk.tip("Show the mask on the face, as in battle\n(outside battles Ogerpon carries it hidden)");
				mk.bounds(nx - 2, by, Gfx.width("Mask") + 12, 14);
				bar.add(mk);
				nx += Gfx.width("Mask") + 16;
			}
			if (!useNote.isEmpty()) bar.add(root.add(new Panel.Text(useNote, Theme.GOOD)).bounds(nx, by + 3, Gfx.width(useNote) + 2, 10));
		}
		// too many buttons for the width (small windows, high GUI scale): they wrap into more rows, and the model moves
		// down by those rows so nothing lies on top of it
		{
			int limit = x + 8 + vw - 6, cx = bx, cy = by, rows = 1;
			for (Comp c : bar) {
				if (cx > bx && cx + c.w > limit) { cx = bx; cy += 16; rows++; }
				c.bounds(cx, cy + (c instanceof Panel.Text ? 3 : 0), c.w, c.h);
				cx += c.w + (c instanceof Panel.Text ? 0 : 4);
			}
			view.topFree = 20 + (rows - 1) * 16;
		}

		// skins: a list in the lower right of the picture (scrolls when there are many)
		if (!skins.isEmpty()) {
			int skW = Math.min(150, vw / 3), rows = skins.size() + 1;
			int listH = Math.min(Math.max(40, vh / 2), rows * 16 + 16);
			int lx = x + 8 + vw - skW - 4, ly = fy + vh - 22 - listH;
			view.rightFree = skW + 8;   // the model stays left of the list, nothing lies on top of it
			root.add(new Panel.Text("SKINS  " + skins.size(), Theme.TEXT_MUTED)).bounds(lx + 2, ly, skW - 4, 10);
			ListView sl = root.add(new ListView());
			sl.rowH = 16;
			List<ListView.Row> r = new ArrayList<>();
			r.add(new ListView.Row("Normal").data(""));
			for (String a2 : skins) r.add(new ListView.Row(Models.skinName(a2) + (Models.serverForm(cur.name(), a2) != null ? "  (form)" : "")).data(a2));
			sl.setRows(r);
			sl.selected = 0;
			for (int i = 0; i < r.size(); i++) if (r.get(i).data.equals(skin)) sl.selected = i;
			sl.onSelect = row -> skin = (String) row.data;
			sl.bounds(lx, ly + 12, skW, listH - 12);
		}
		int ry = fy + vh - 17;
		int tw = 16;
		root.add(new Button(Icon.ARROW_LEFT, () -> yaw += 45).tip("Turn left  [Left]")).bounds(x + 8 + vw - 3 * (tw + 2) - 3, ry, tw, 14);
		root.add(new Button(Icon.RESET, () -> { yaw = 35; pitch = 13; zoom = 1; }).tip("Front view  [Home]")).bounds(x + 8 + vw - 2 * (tw + 2) - 3, ry, tw, 14);
		root.add(new Button(Icon.ARROW_RIGHT, () -> yaw -= 45).tip("Turn right  [Right]")).bounds(x + 8 + vw - (tw + 2) - 3, ry, tw, 14);
		// info / moves / ranked tabs
		int ix = x + 8 + vw + 8;
		String[] tabs = {"Info", "Moves", "Ranked", "Evo"};
		// one row when every word fits, else two rows of two, so none is cut
		int widest = 0;
		for (String t : tabs) widest = Math.max(widest, Gfx.width(t) + 8);
		int perRow = (infoW - 6) / 4 >= widest ? 4 : 2;
		int tabW = (infoW - (perRow - 1) * 2) / perRow, tabRows = 4 / perRow;
		for (int i = 0; i < 4; i++) {
			int k = i;
			Button t = root.add(new Button(tabs[i], () -> { tab = k; rebuild(); }));
			t.activeWhen(() -> tab == k);
			t.bounds(ix + (i % perRow) * (tabW + 2), fy + (i / perRow) * 16, tabW, 14);
		}
		int iy = fy + 2 + tabRows * 16, ih = vh - 2 - tabRows * 16;
		if (tab == 0) root.add(new Info(cur)).bounds(ix, iy, infoW, ih);
		else if (tab == 1) movesTab(cur, ix, iy, infoW, ih);
		else if (tab == 2) rankedTab(cur, ix, iy, infoW, ih);
		else evoTab(cur, ix, iy, infoW, ih);
	}

	/** The evolution line of this form: from its first stage down every branch; a click opens that Pokemon. */
	private void evoTab(Data.Species sp, int x, int y, int w, int h) {
		Data d = Data.get();
		Data.Species rootSp = sp;
		Set<String> guard = new HashSet<>();
		while (rootSp.prevo() != null && !rootSp.prevo().isEmpty() && guard.add(rootSp.id())) {
			Data.Species p = d.speciesById.get(Data.toId(rootSp.prevo()));
			if (p == null) break;
			rootSp = p;
		}
		List<ListView.Row> rows = new ArrayList<>();
		evoRows(rootSp, 0, sp, rows, new HashSet<>());
		root.add(new Panel.Text(rows.size() <= 1 ? "DOES NOT EVOLVE" : "EVOLUTION LINE  " + rows.size(), Theme.TEXT_MUTED)).bounds(x, y + 2, w, 10);
		ListView lv = root.add(new ListView());
		lv.rowH = 24;
		lv.frame = false;
		lv.setRows(rows);
		for (int i = 0; i < rows.size(); i++) if (sp.name().equals(rows.get(i).data)) lv.selected = i;
		lv.onSelect = r -> { if (!sp.name().equals(r.data)) client.setScreen(new PokedexScreen(parent, (String) r.data)); };
		lv.bounds(x, y + 14, w, h - 14 - 13);
		Panel.Text note = root.add(new Panel.Text(Gfx.trim("From the battle data - the server can differ", w), Theme.TEXT_MUTED));
		note.bounds(x, y + h - 10, w, 10);
	}

	private void evoRows(Data.Species s, int depth, Data.Species cur, List<ListView.Row> rows, Set<String> seen) {
		if (!seen.add(s.id()) || depth > 6) return;
		String how = depth == 0 ? "first stage" : s.evo() == null || s.evo().isEmpty() ? "evolves" : s.evo();
		String name = s.name();
		ListView.Row r = new ListView.Row("  ".repeat(depth) + (depth > 0 ? "> " : "") + name).sub("  ".repeat(depth) + how).data(name);
		if (s == cur) r.color(Theme.ACCENT_LIGHT);
		if (Config.get().models) r.icon((g, ix, iy, size) -> Models.portrait(g, "evo", name, Set.of(), ix, iy, size, false));
		rows.add(r);
		if (s.evos() == null) return;
		for (String e : s.evos()) {
			Data.Species n = Data.get().speciesById.get(Data.toId(e));
			if (n != null) evoRows(n, depth + 1, cur, rows, seen);
		}
	}

	private static int tab;
	private int tabTicks;

	/** Test bench: shows a tab (0 info, 1 moves, 2 ranked, 3 evolution). */
	public void benchTab(int t) { tab = t; rebuild(); }

	@Override
	public void tick() {
		super.tick();
		// the ranked page and the learnset arrive in the background
		if (++tabTicks % 20 == 0 && tab == 2 && form != null && Data.get().ranked.peek(form) == null && Data.get().ranked.usageOf(form) > 0) rebuild();
	}
	private static final Map<String, List<String[]>> LEARN = new HashMap<>();
	private static int learnVersion;
	private static final Set<String> LEARN_LOADING = new HashSet<>();

	/** The moves this form learns, level-up first (by level), then TM, tutor, egg ...; click opens the MoveDex. */
	private void movesTab(Data.Species sp, int x, int y, int w, int h) {
		if (learnVersion != dev.pox.poxbattle.data.ServerMoves.version) { learnVersion = dev.pox.poxbattle.data.ServerMoves.version; LEARN.clear(); }
		List<String[]> l = LEARN.get(sp.id());
		if (l == null && LEARN_LOADING.add(sp.id())) {
			dev.pox.poxbattle.engine.Engine.get().call("learnsetHow", sp.id()).whenComplete((json, err) -> client.execute(() -> {
				LEARN_LOADING.remove(sp.id());
				List<String[]> rows = new ArrayList<>();
				if (json != null) for (var e : com.google.gson.JsonParser.parseString(json).getAsJsonArray()) {
					var o = e.getAsJsonObject();
					String from = "";
					if (o.has("from")) {
						List<String> names = new ArrayList<>();
						o.getAsJsonArray("from").forEach(n -> names.add(n.getAsString()));
						int more = o.get("fromCount").getAsInt() - names.size();
						from = names.isEmpty() ? "no parent found" : "from " + String.join(", ", names) + (more > 0 ? " +" + more : "");
					}
					rows.add(new String[]{o.get("id").getAsString(), o.get("how").getAsString(), from});
				}
				rows.sort(Comparator.<String[]>comparingInt(r -> order(r[1])).thenComparing(r -> r[0]));
				LEARN.put(sp.id(), rows);
				if (tab == 1) rebuild();
			}));
		}
		Data d = Data.get();
		ListView lv = root.add(new ListView());
		lv.rowH = 20;
		lv.emptyText = l == null ? "Loading the learnset..." : "No moves known";
		List<ListView.Row> rows = new ArrayList<>();
		// how to get each move: grouped by the way, egg moves with the parents that can pass them on
		String group = "";
		Set<String> eggMoves = new HashSet<>();
		if (l != null) for (String[] r : l) {
			Data.Move m = d.moveById.get(r[0]);
			if (m == null) continue;
			String g = r[1].startsWith("Lv") ? "LEVEL UP" : r[1].startsWith("TM") ? "TM" : r[1].startsWith("Tutor") ? "TUTOR" : r[1].startsWith("Egg") ? "EGG MOVES · BREEDING" : "OTHER";
			if (!g.equals(group)) { rows.add(ListView.Row.header(g)); group = g; }
			boolean egg = r[1].startsWith("Egg");
			if (egg) eggMoves.add(m.id());
			String what = m.type() + (m.cat().equals("Status") ? " status" : " " + m.bp());
			ListView.Row row = new ListView.Row(m.name()).sub(egg ? r[2] + (r[1].contains("(as ") ? " " + r[1].substring(r[1].indexOf("(as ")) : "") : r[1] + " · " + what).data(m.id());
			row.dot(TypeChips.COLORS.getOrDefault(m.type(), Theme.TEXT_MUTED));
			rows.add(row);
		}
		lv.setRows(rows);
		// an egg move opens the MoveDex with the parents for this Pokemon, any other move with everyone who learns it
		lv.onSelect = r -> client.setScreen(eggMoves.contains((String) r.data) ? new MoveDexScreen(this, (String) r.data, sp.name()) : new MoveDexScreen(this, (String) r.data));
		lv.bounds(x, y, w, h - 12);
		boolean server = dev.pox.poxbattle.data.ServerMoves.count > 0;
		Panel.Text src = root.add(new Panel.Text(Gfx.trim(server ? "As on the server" : "Join the server for its list", w), server ? Theme.TEXT_MUTED : Theme.CONFLICT));
		src.bounds(x, y + h - 10, w, 10);
	}

	/** Level-up moves first (lowest level first), then TM, tutor, egg and the rest. */
	private static int order(String how) {
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("Lv (\\d+)").matcher(how);
		if (m.find()) return Integer.parseInt(m.group(1));
		return how.startsWith("TM") ? 1000 : how.startsWith("Tutor") ? 1100 : how.startsWith("Egg") ? 1200 : 1300;
	}

	/** Delta ranked usage of this form: usage, abilities, items, moves, spreads, teammates. */
	private void rankedTab(Data.Species sp, int x, int y, int w, int h) {
		Data d = Data.get();
		dev.pox.poxbattle.data.Ranked.Usage u = d.ranked.of(sp.name());
		if (u == null) {
			boolean listed = d.ranked.usageOf(sp.name()) > 0;
			root.add(new Panel.Text(d.ranked.index.isEmpty() ? "Ranked usage is not loaded (offline?)"
				: listed ? "Loading the ranked page..." : "Not used in Delta ranked (" + Config.get().rankedElo + "+)", Theme.TEXT_MUTED)).bounds(x, y + 2, w, 10);
			return;
		}
		List<ListView.Row> rows = new ArrayList<>();
		rows.add(new ListView.Row("Usage").right(String.format(Locale.ROOT, "%.1f%%", u.usage)).data(""));
		section(rows, "Abilities", u.abilities, 3);
		section(rows, "Items", u.items, 5);
		section(rows, "Moves", u.moves, 8);
		if (!u.spreads.isEmpty()) {
			rows.add(ListView.Row.header("Spreads"));
			for (int i = 0; i < Math.min(3, u.spreads.size()); i++) {
				var s = u.spreads.get(i);
				rows.add(new ListView.Row(s.nature() + " " + s.evs()[0] + "/" + s.evs()[1] + "/" + s.evs()[2] + "/" + s.evs()[3] + "/" + s.evs()[4] + "/" + s.evs()[5])
					.right(String.format(Locale.ROOT, "%.0f%%", s.pct())).data(""));
			}
		}
		section(rows, "Teammates", u.teammates, 6);
		ListView lv = root.add(new ListView());
		lv.rowH = 14;
		lv.setRows(rows);
		lv.onSelect = r -> {
			String v = (String) r.data;
			if (v.startsWith("m:")) client.setScreen(new MoveDexScreen(this, v.substring(2)));
			else if (v.startsWith("p:")) client.setScreen(new PokedexScreen(parent, v.substring(2)));
			else if (v.startsWith("i:")) client.setScreen(new InfoDexScreen(this, InfoDexScreen.Kind.ITEM, v.substring(2)));
			else if (v.startsWith("a:")) client.setScreen(new InfoDexScreen(this, InfoDexScreen.Kind.ABILITY, v.substring(2)));
		};
		lv.bounds(x, y, w, h);
	}

	private static void section(List<ListView.Row> rows, String title, List<dev.pox.poxbattle.data.Ranked.Share> list, int n) {
		if (list.isEmpty()) return;
		rows.add(ListView.Row.header(title));
		String key = switch (title) { case "Moves" -> "m:"; case "Teammates" -> "p:"; case "Items" -> "i:"; case "Abilities" -> "a:"; default -> ""; };
		for (int i = 0; i < Math.min(n, list.size()); i++) {
			var s = list.get(i);
			if (s.name().equals("Other")) continue;
			String nm = Data.get().pretty(s.name());
			rows.add(new ListView.Row(nm).right(String.format(Locale.ROOT, "%.0f%%", s.pct())).data(key + nm));
		}
	}

	/** Test bench: sort / show, and the filter popup open. */
	public void benchFilter(String sort, String sh, boolean open) {
		sortBy = sort; show = sh; listScroll = -1; rebuild();
		if (open) openPopup(filterPopup(Math.min(250, width / 3) + M, top() + 20, groups()));
	}

	/** Test bench: a type chosen, the filter popup open. */
	public void benchType(String t) { type = t; listScroll = 0; rebuild(); if (!"Any".equals(t)) openPopup(filterPopup(Math.min(250, width / 3) + M, top() + 20, groups())); }

	/** Test bench: grabs the list's scroll bar at the top, drags it to the middle and holds it; the scroll values. */
	public String benchBar() {
		double before = list.scroll;
		boolean hit = list.click(list.x + list.w - 2, list.y + 3, 0);
		list.drag(list.x + list.w - 2, list.y + list.h / 2.0, 0, 0, 0);
		double mid = list.scroll;
		list.drag(list.x + list.w - 2, list.y + list.h + 50, 0, 0, 0);
		double end = list.scroll;
		list.drag(list.x + list.w - 2, list.y + list.h / 2.0, 0, 0, 0);
		return "hit " + hit + ", " + (int) before + " -> middle " + (int) mid + " -> below the end " + (int) end + " -> back to the middle " + (int) list.scroll;
	}

	private String useNote = "";
	/** Pose type the big model is shown in ("" = the usual one) and the form it was chosen for. */
	private String pose = "", posedForm = "";

	private static final Map<String, String> ANIM_NAMES = Map.ofEntries(Map.entry("cry", "Cry"), Map.entry("faint", "Faint"),
		Map.entry("physical", "Physical attack"), Map.entry("special", "Special attack"), Map.entry("status", "Status move"),
		Map.entry("recoil", "Hit"), Map.entry("win", "Win"), Map.entry("lose", "Lose"), Map.entry("blink", "Blink"),
		Map.entry("sleep", "Fall asleep"), Map.entry("eat", "Eat"), Map.entry("happy", "Happy"), Map.entry("sad", "Sad"));

	/** Pokemon whose mask is only on in battle (Ogerpon and its mask forms). */
	private static boolean masked(String name) {
		Data.Species sp = Data.get().speciesById.get(Data.toId(name));
		String base = sp == null || sp.base() == null || sp.base().isEmpty() ? name : sp.base();
		return base.startsWith("Ogerpon");
	}

	private static String animName(String id) {
		String n = ANIM_NAMES.get(id);
		if (n != null) return n;
		String t = id.replace('_', ' ').replace('-', ' ').trim();
		return t.isEmpty() ? id : Character.toUpperCase(t.charAt(0)) + t.substring(1);
	}

	/** Test bench: what the big model can do; "pose:FLY" / "play:cry" do that; "menu" opens the drop-down. */
	public String benchAnim(String what) {
		if (what.startsWith("pose:")) { pose = what.substring(5); posedForm = form; Models.pose("dex", pose); }
		else if (what.startsWith("play:")) Models.play("dex", what.substring(5));
		else if (what.equals("menu")) animationMenu(width / 3, 60);
		else if (what.equals("mask")) { pose = "BATTLE:"; posedForm = form; }
		else if (what.equals("nomask")) pose = "";
		return String.valueOf(Models.moves("dex"));
	}

	private void animationMenu(int x, int y) {
		List<List<String>> mv = Models.moves("dex");
		Menu m = new Menu(x, y);
		m.item("Normal (as in the Pokedex)", pose.isEmpty() ? "on" : null, () -> { pose = ""; Models.battlePose("dex", null); Models.pose("dex", ""); });
		for (String[] pt : Models.POSE_TYPES) {
			if (!mv.get(0).contains(pt[0]) || pt[0].equals("STAND") && mv.get(0).size() == 1) continue;
			String type = pt[0];
			m.item(pt[1], type.equals(pose) ? "on" : null, () -> { pose = type; posedForm = form; Models.pose("dex", type); });
		}
		for (String bp : Models.battlePoses("dex")) {
			String label = bp.replace('-', ' ').replace('_', ' ');
			label = "Battle stance" + (label.equalsIgnoreCase("battle standing") || label.equalsIgnoreCase("battle idle") ? "" : " (" + label + ")");
			m.item(label, ("BATTLE:" + bp).equals(pose) ? "on" : null, () -> { pose = "BATTLE:" + bp; posedForm = form; });
		}
		if (!mv.get(1).isEmpty()) {
			m.separator();
			for (String a : mv.get(1)) m.item("Play: " + animName(a), null, () -> Models.play("dex", a));
		}
		if (mv.get(0).isEmpty() && mv.get(1).isEmpty()) m.item("This model has no other poses or animations", null, () -> {}, () -> false);
		openPopup(m);
	}


	private void useInTeam(Data.Species cur) {
		String teamName = Config.get().team;
		List<TeamSet> team = Teams.load(teamName);
		Data d = Data.get();
		String baseId = Data.toId(d.baseOf(cur.name()));
		TeamSet hit = null;
		for (TeamSet s : team) if (Data.toId(s.species).equals(Data.toId(cur.name()))) hit = s;
		if (hit == null) for (TeamSet s : team) if (Data.toId(d.baseOf(s.species)).equals(baseId)) hit = s;   // another form of it
		if (hit != null) {
			hit.species = cur.name();
			hit.skin = skin;
			hit.shiny = shiny;
			useNote = hit.species + " in " + teamName + " now looks like this";
		} else if (team.size() >= 6) {
			useNote = teamName + " is full (6 Pokemon)";
		} else {
			TeamSet s = TeamGen.set(cur.name(), 0, Rules.byName(Config.get().rules), d);
			if (s == null) { s = new TeamSet(); s.species = cur.name(); s.ability = cur.abilities().getOrDefault("0", ""); }
			s.skin = skin;
			s.shiny = shiny;
			team.add(s);
			useNote = "Added " + cur.name() + " to " + teamName;
		}
		Teams.save(teamName, team);
		rebuild();
	}

	/** Test bench: the skin group filter and the search text. */
	/** Test bench: chooses a skin of the Pokemon shown ("" = none). */
	public void benchSkin(String k) { skin = k; shiny = false; rebuild(); }

	public void benchSkins(String group, String q) { skinGroup = group; query = q; listScroll = 0; rebuild(); }

	/** Test bench: the skin groups, and the filter popup. */
	public List<String> benchGroups(boolean open) {
		if (open) openPopup(filterPopup(Math.min(250, width / 3) + M, top() + 20, groups()));
		return skinGroups(groups());
	}

	/** Test bench: the "Show" filter. */
	public static void benchShow(String sh) { show = sh; }

	private static int filters() { return (show.equals("All") ? 0 : 1) + (type.equals("Any") ? 0 : 1) + (skinGroup.equals("Any") ? 0 : 1); }

	/** Group of a skin: "halloween2" / "halloween_community" -> "Halloween". */
	static String skinGroupOf(String aspect) {
		String a = aspect.toLowerCase(Locale.ROOT).replaceAll("_community$", "").replaceAll("[_\\- ]*\\d+$", "");
		return Models.skinName(a.isEmpty() ? aspect : a);
	}

	/** The skin groups there are, the ones most Pokemon have first (counted once over all Pokemon). */
	private static List<String> skinGroups(LinkedHashMap<String, List<Data.Species>> groups) {
		if (skinGroups != null) return skinGroups;
		Map<String, Integer> n = new HashMap<>();
		for (Map.Entry<String, List<Data.Species>> e : groups.entrySet()) {
			Set<String> mine = new HashSet<>();
			for (String[] sk : skinsOf(e.getKey(), e.getValue())) mine.add(skinGroupOf(sk[1]));
			for (String g : mine) n.merge(g, 1, Integer::sum);
		}
		List<String> out = new ArrayList<>(n.keySet());
		out.sort(Comparator.<String>comparingInt(g -> -n.get(g)).thenComparing(g -> g));
		skinGroups = out;
		return out;
	}

	private Popup filterPopup(int x, int y, LinkedHashMap<String, List<Data.Species>> groups) {
		List<String> types = new ArrayList<>(List.of("Any"));
		types.addAll(TypeChips.COLORS.keySet().stream().filter(t -> !t.equals("Stellar")).sorted().toList());
		// skin groups: the most common ones as buttons (the rest is found with the search field)
		List<String> all = skinGroups(groups), sk = new ArrayList<>(List.of("Any"));
		int max = height >= 340 ? 40 : 22;
		List<String> top = new ArrayList<>(all.subList(0, Math.min(max, all.size())));
		// not real skin themes (owner): still found with the search field
		top.removeIf(gname -> { String k = gname.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", ""); return k.contains("alphaeye") || k.contains("glasses"); });
		if (!skinGroup.equals("Any") && !top.contains(skinGroup)) top.add(skinGroup);
		top.sort(String::compareTo);   // A-Z, easier to find
		sk.addAll(top);
		List<TileGrid.FilterPopup.Group> g = new ArrayList<>(List.of(
			new TileGrid.FilterPopup.Group("Sort by", List.of(SORTS), () -> sortBy, v -> sortBy = v),
			new TileGrid.FilterPopup.Group("Show", List.of(SHOWS), () -> show, v -> show = v)));
		if (!all.isEmpty()) g.add(new TileGrid.FilterPopup.Group("Skin group" + (all.size() > max ? " (rarer ones: type the name in the search)" : ""), sk, () -> skinGroup, v -> skinGroup = v));
		g.add(new TileGrid.FilterPopup.Group("Type", types, () -> type, v -> type = v, BattleScreen::typeColor));
		TileGrid.FilterPopup fp = new TileGrid.FilterPopup(x, y, g, () -> { listScroll = 0; rebuild(); }, () -> { sortBy = "Dex no"; show = "All"; type = "Any"; skinGroup = "Any"; });
		fp.maxW = 400;
		return fp;
	}

	/** Number of skins of a Pokemon over all its forms (counted once per Pokemon). */
	private static int skins(String key, List<Data.Species> forms) { return skinsOf(key, forms).size(); }

	private static List<String[]> skinsOf(String key, List<Data.Species> forms) {
		return SKINS.computeIfAbsent(key, k -> {
			List<String[]> out = new ArrayList<>();
			for (Data.Species f : forms) for (String a : Models.skins(f.name())) if (!a.equals("radiant")) out.add(new String[]{f.name(), a});
			return out;
		});
	}

	private void fillList(LinkedHashMap<String, List<Data.Species>> groups) {
		if (list == null) return;
		Data d = Data.get();
		String q = query.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
		List<Map.Entry<String, List<Data.Species>>> hits = new ArrayList<>();
		for (Map.Entry<String, List<Data.Species>> e : groups.entrySet()) {
			List<Data.Species> forms = e.getValue();
			boolean hit = q.isEmpty();
			for (Data.Species s : forms) if (!hit && (s.name() + String.join("", s.types())).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "").contains(q)) hit = true;
			// a skin's name in the search (3 letters or more) finds the Pokemon that have it
			boolean skinHit = false;
			if (q.length() >= 3) for (String[] sk : skinsOf(e.getKey(), forms)) if (Data.toId(Models.skinName(sk[1])).contains(q)) skinHit = true;
			if (!hit && !skinHit) continue;
			if (!skinGroup.equals("Any") && skinsOf(e.getKey(), forms).stream().noneMatch(sk -> skinGroupOf(sk[1]).equals(skinGroup))) continue;
			if (!type.equals("Any") && forms.stream().noneMatch(f -> f.types().contains(type))) continue;
			switch (show) {
				case "Delta & special" -> { if (forms.stream().noneMatch(TeamGen::isSpecialForm)) continue; }
				case "Favourites" -> { if (forms.stream().noneMatch(f -> Favorites.has(Favorites.POKEMON, f.name())) && !Favorites.has(Favorites.POKEMON, e.getKey())) continue; }
				case "Has skins" -> { if (skins(e.getKey(), forms) == 0) continue; }
				case "Megas" -> { if (forms.stream().noneMatch(f -> f.name().contains("-Mega"))) continue; }
				case "Legendary" -> { if (forms.stream().noneMatch(d::isLegendary)) continue; }
				case "Mythical" -> { if (forms.stream().noneMatch(d::isMythical)) continue; }
				default -> {}
			}
			hits.add(e);
		}
		Comparator<Map.Entry<String, List<Data.Species>>> c = switch (sortBy) {
			case "Name" -> Comparator.comparing(e -> d.baseOf(e.getValue().get(0).name()).toLowerCase(Locale.ROOT));
			case "Base stats" -> Comparator.comparingInt(e -> -bst(e.getValue().get(0)));
			case "Speed" -> Comparator.comparingInt(e -> -e.getValue().get(0).stats().getOrDefault("spe", 0));
			case "Ranked usage" -> Comparator.comparingDouble(e -> -e.getValue().stream().mapToDouble(f -> d.ranked.usageOf(f.name())).max().orElse(0));
			case "Skins" -> Comparator.comparingInt(e -> -skins(e.getKey(), e.getValue()));
			default -> null;
		};
		if (c != null) hits.sort(c);
		List<TileGrid.Tile> tiles = new ArrayList<>();
		for (Map.Entry<String, List<Data.Species>> e : hits) {
			Data.Species b = e.getValue().get(0);
			String sub = switch (sortBy) {
				case "Base stats" -> "BST " + bst(b);
				case "Speed" -> "Spe " + b.stats().getOrDefault("spe", 0);
				case "Ranked usage" -> {
					double u = e.getValue().stream().mapToDouble(f -> d.ranked.usageOf(f.name())).max().orElse(0);
					yield u > 0 ? String.format(Locale.ROOT, "%.1f%%", u) : "-";
				}
				case "Skins" -> { int n = skins(e.getKey(), e.getValue()); yield n == 1 ? "1 skin" : n + " skins"; }
				case "Name" -> String.join("/", b.types());
				default -> b.num() >= 1 ? "#" + (int) b.num() : "Delta";
			};
			String head = b.name();
			boolean special = e.getValue().stream().anyMatch(TeamGen::isSpecialForm);
			// with a skin group or a skin in the search: one tile per fitting skin, shown in that skin
			List<String[]> shown = new ArrayList<>();
			boolean byName = q.isEmpty();
			for (Data.Species f : e.getValue()) if (!byName && (f.name() + String.join("", f.types())).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "").contains(q)) byName = true;
			boolean wantSkins = q.length() >= 3 || !skinGroup.equals("Any");   // the skins are only looked up when asked for
			if (wantSkins) for (String[] sk : skinsOf(e.getKey(), e.getValue())) {
				boolean inGroup = skinGroup.equals("Any") || skinGroupOf(sk[1]).equals(skinGroup);
				boolean inSearch = q.length() >= 3 && Data.toId(Models.skinName(sk[1])).contains(q);
				if (inGroup && (inSearch || (!skinGroup.equals("Any") && byName))) shown.add(sk);
			}
			if (byName && skinGroup.equals("Any")) {
				TileGrid.Tile t = new TileGrid.Tile(d.baseOf(b.name()), sub, e.getKey(),
					Config.get().models ? (g, x, y, size) -> Models.portrait(g, "dex", head, Set.of(), x, y, size, false) : null);
				if (special) t.color(Theme.ACCENT_LIGHT);
				tiles.add(t);
			}
			for (String[] sk : shown) {
				String fname = sk[0], aspect = sk[1];
				TileGrid.Tile t = new TileGrid.Tile(fname, Models.skinName(aspect), e.getKey() + SEP + fname + SEP + aspect,
					Config.get().models ? (g, x, y, size) -> Models.portrait(g, "dex", fname, Set.of(aspect), x, y, size, false) : null);
				if (special) t.color(Theme.ACCENT_LIGHT);
				tiles.add(t);
			}
		}
		list.setTiles(tiles);
		list.selected = base;
		if (!skin.isEmpty()) for (TileGrid.Tile t : tiles) if (((String) t.data).equals(base + SEP + form + SEP + skin)) list.selected = t.data;
		if (listScroll >= 0) list.scroll = listScroll;   // stays where it was when a Pokemon is picked
		else list.reveal();
	}

	private static int bst(Data.Species s) { return s.stats().values().stream().mapToInt(Integer::intValue).sum(); }

	/** Turns the view (test bench: small steps to check that nothing jumps). */
	public void turn(float dyaw) { yaw += dyaw; }
	/** Test bench: zoom factor. */
	public void zoomTo(float z) { zoom = z; }

	@Override
	protected boolean onKey(int key, int scan, int mods) {
		switch (key) {
			case GLFW.GLFW_KEY_LEFT -> yaw += 45;
			case GLFW.GLFW_KEY_RIGHT -> yaw -= 45;
			case GLFW.GLFW_KEY_UP -> pitch = Math.min(60, pitch + 15);
			case GLFW.GLFW_KEY_DOWN -> pitch = Math.max(-30, pitch - 15);
			case GLFW.GLFW_KEY_HOME -> { yaw = 35; pitch = 13; zoom = 1; }
			default -> { return false; }
		}
		return true;
	}

	@Override
	protected String status() {
		String note = dev.pox.poxbattle.dev.Dev.exportNote();
		return note.isEmpty() ? "Drag to turn · scroll to zoom · every form of a Pokemon together" : note;
	}

	private Set<String> look() {
		Set<String> s = new HashSet<>();
		if (!skin.isEmpty()) s.add(skin);
		if (shiny && !"radiant".equals(skin)) s.add("shiny");
		return s;
	}

	/** The selected form, large, turned only by the player, always centred and inside its box. */
	final class View extends Comp {
		float cx = Float.NaN, cy = Float.NaN;
		/** Width on the right taken by the skin list (the model is fitted into the rest). */
		int rightFree;
		/** Room above the model for the rows of buttons (20 for one row). */
		int topFree = 20;

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.INPUT_BG, Theme.PANEL_BORDER);
			g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
			// the free part of the picture: below the Shiny / Radiant buttons, above the turn buttons, left of the skins
			if (!pose.isEmpty() && !form.equals(posedForm)) pose = "";
			if (pose.startsWith("BATTLE:")) {
				String bp = pose.substring(7);
				if (bp.isEmpty()) { List<String> b = Models.battlePoses("dex"); bp = b.isEmpty() ? "battle-standing" : b.get(0); }
				Models.battlePose("dex", bp);
			} else {
				Models.battlePose("dex", null);
				if (pose.isEmpty()) Models.pose("dex", "");
			}
			Models.live = true;
			boolean drawn = Models.drawTurnable(g, "dex", form, look(), x, y + topFree, w - rightFree, h - topFree - 22, 0.92f, yaw, pitch, zoom);
			Models.live = false;
			boolean fit = true;
			g.draw();
			g.disableScissor();
			com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, net.minecraft.client.MinecraftClient.IS_SYSTEM_MAC);
			if (!drawn && fit) Gfx.textCentered(g, "No model loaded for " + form, x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED);
		}

		@Override public boolean click(double mx, double my, int button) { return button == 0; }

		@Override
		public void drag(double mx, double my, int button, double dx, double dy) {
			yaw -= (float) dx * 0.8f;
			pitch = Math.max(-30, Math.min(60, pitch + (float) dy * 0.5f));
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			zoom = (float) Math.max(0.5, Math.min(2.5, zoom * Math.pow(1.12, amount)));
			return true;
		}
	}

	/** Types, base stats, abilities, how to get the form. */
	final class Info extends Comp {
		final Data.Species s;
		int weightY = -100;
		Info(Data.Species s) { this.s = s; }

		@Override
		public String tooltipAt(double mx, double my) {
			if (my >= weightY - 1 && my < weightY + 9 && s.weightkg() > 0)
				return "Weight " + s.weightText() + "\nLow Kick / Grass Knot against it: " + s.lowKickPower() + " power\nHeavy Slam / Heat Crash depend on the weight too";
			return null;
		}

		// a form of the server picked in the skin list: the game's own data of it instead of the Pokemon's
		private String shownFor = null;
		private Data.Species shown;
		private boolean serverOnly;

		private Data.Species shown() {
			if (!skin.equals(shownFor)) {
				shownFor = skin;
				Models.ServerForm f = Models.serverForm(s.name(), skin);
				serverOnly = f != null;
				Map<String, String> ab = new LinkedHashMap<>();
				if (f != null) for (int i = 0; i < f.abilities().size(); i++) ab.put(String.valueOf(i), f.abilities().get(i));
				shown = f == null ? s : new Data.Species(Data.toId(f.name()), f.name(), f.types().isEmpty() ? s.types() : f.types(), f.stats().isEmpty() ? s.stats() : f.stats(),
					ab.isEmpty() ? s.abilities() : ab, "", s.base(), s.num(), null, null, f.weightkg() > 0 ? f.weightkg() : s.weightkg(), s.tags(), "", List.of(), "");
			}
			return shown;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			renderInfo(g, shown());
			if (serverOnly) Gfx.text(g, Gfx.trim("Form on the server - not in the battles yet", w), x, y + h - 10, Theme.CONFLICT);
		}

		private void renderInfo(DrawContext g, Data.Species s) {
			Data d = Data.get();
			int ly = y + 2;
			Gfx.text(g, Gfx.trim(Data.get().shownName(s), w), x, ly, TeamGen.isSpecialForm(s) ? Theme.ACCENT_LIGHT : Theme.WHITE);
			ly += 12;
			TypeChips.draw(g, s.types(), x, ly, false);
			ly += 14;
			Gfx.text(g, "Weight", x, ly, Theme.TEXT_DIM);
			Gfx.text(g, Gfx.trim(s.weightText(), w - 40), x + 40, ly, Theme.TEXT);
			weightY = ly;
			ly += 14;
			Gfx.text(g, "BASE STATS", x, ly, Theme.TEXT_MUTED);
			ly += 11;
			int total = 0;
			for (int i = 0; i < 6; i++) {
				int v = s.stats().getOrDefault(TeamSet.STATS[i], 0);
				total += v;
				Gfx.text(g, TeamSet.STAT_NAMES[i], x, ly, Theme.TEXT_DIM);
				Gfx.textRight(g, String.valueOf(v), x + 52, ly, Theme.TEXT);
				int bw = w - 58;
				int fill = Math.min(bw, Math.round(bw * Math.min(v, 255) / 255f));
				int col = v >= 120 ? 0xFF34D399 : v >= 90 ? 0xFF7AC74C : v >= 60 ? 0xFFF59E0B : 0xFFEF4444;
				Gfx.fill(g, x + 56, ly + 1, bw, 6, Theme.INPUT_BG);
				Gfx.fill(g, x + 56, ly + 1, fill, 6, col);
				ly += 10;
			}
			Gfx.text(g, "Total", x, ly, Theme.TEXT_DIM);
			Gfx.textRight(g, String.valueOf(total), x + 52, ly, Theme.WHITE);
			ly += 16;
			Gfx.text(g, "ABILITIES", x, ly, Theme.TEXT_MUTED);
			ly += 11;
			for (Map.Entry<String, String> a : s.abilities().entrySet()) {
				if (a.getValue() == null || a.getValue().isEmpty()) continue;
				// "S": an ability of its own kind - the Bond ability that turns the Pokemon into its Bond form
				boolean bond = "S".equals(a.getKey()) && a.getValue().endsWith(" Bond");
				String note = "H".equals(a.getKey()) ? "  (hidden)" : bond ? "  (Bond form)" : "S".equals(a.getKey()) ? "  (special)" : "";
				Gfx.text(g, Gfx.trim(a.getValue() + note, w), x, ly, "H".equals(a.getKey()) ? Theme.TEXT_DIM : bond ? Theme.ACCENT_LIGHT : Theme.TEXT);
				ly += 10;
			}
			ly += 6;
			Object req = s.req();
			if (req != null) {
				String item = req instanceof List<?> l && !l.isEmpty() ? String.valueOf(l.get(0)) : String.valueOf(req);
				Gfx.text(g, "NEEDS", x, ly, Theme.TEXT_MUTED);
				ly += 11;
				int ix = x;
				if (dev.pox.poxbattle.render.ItemIcons.draw(g, item, x, ly - 2, 11)) ix += 13;
				Gfx.text(g, Gfx.trim(item, w - (ix - x)), ix, ly, Theme.TEXT);
				ly += 10;
				if (s.battleOnly() != null) { Gfx.text(g, Gfx.trim("changes during the battle", w), x, ly, Theme.TEXT_DIM); ly += 10; }
				ly += 6;
			}
			String tier = d.tiers.tier(s.name());
			if (!tier.isEmpty()) Gfx.text(g, "Tier " + tier, x, ly, Theme.TEXT_DIM);
		}

		@Override public boolean over(double mx, double my) { return false; }
	}
}
