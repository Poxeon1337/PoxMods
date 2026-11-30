package dev.pox.poxbattle.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.engine.Engine;
import dev.pox.poxbattle.render.ItemIcons;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;

/**
 * Damage calculator: two Pokemon (A and B) with item, ability, nature, EVs, stat stages, status and HP; weather,
 * terrain, screens and critical hits. Every move of each side is calculated against the other with the engine's own
 * damage formula (all 16 rolls, PB.calcPair), with the chance to knock out in 1 to 4 hits.
 */
public class CalcScreen extends PbScreen {
	private static final String[] STAGE_KEYS = {"atk", "def", "spa", "spd", "spe"};
	private static final String[] STAGE_NAMES = {"Atk", "Def", "SpA", "SpD", "Spe"};
	private static final String[][] WEATHERS = {{"", "No weather"}, {"sunnyday", "Sun"}, {"raindance", "Rain"}, {"sandstorm", "Sand"}, {"snow", "Snow"}};
	private static final String[][] TERRAINS = {{"", "No terrain"}, {"electricterrain", "Electric T."}, {"grassyterrain", "Grassy T."}, {"mistyterrain", "Misty T."}, {"psychicterrain", "Psychic T."}};
	private static final String[][] STATUSES = {{"", "Healthy"}, {"brn", "Burned"}, {"par", "Paralyzed"}, {"psn", "Poisoned"}, {"tox", "Badly poisoned"}, {"slp", "Asleep"}, {"frz", "Frozen"}};
	private static final String[][] SCREENS = {{"reflect", "Reflect"}, {"lightscreen", "Light Screen"}, {"auroraveil", "Aurora Veil"}};

	/** One side of the calculation (kept while the game runs). */
	static final class Side {
		TeamSet set = new TeamSet();
		final int[] stages = new int[5];
		String status = "";
		int hp = 100;
		final Set<String> screens = new HashSet<>();
	}

	private static final Side[] SIDES = {new Side(), new Side()};
	private static int weather, terrain;
	private static boolean crit;
	/** The move shown large below the two sides: side 0 / 1 and its slot 0-3. */
	private static int selSide = 0, selSlot = 0;
	private static final int SIDE_H = 229;

	/** Text being typed in the EV / HP boxes (kept through rebuilds) and which box has the focus ("ev0", "hp1" ...). */
	private static final String[] evDraft = new String[2], hpDraft = new String[2];
	private String focus = "";
	private JsonObject result;
	private String lastKey = "", error = "";
	private boolean running;

	public CalcScreen(Screen parent) {
		super("PoxBattle damage calculator", parent);
		Data d = Data.get();
		if (SIDES[0].set.species.isEmpty()) {
			List<TeamSet> mine = Teams.load(Config.get().team);
			for (TeamSet t : mine) if (!t.species.isEmpty()) { SIDES[0].set = t.copy(); break; }
		}
		if (SIDES[1].set.species.isEmpty() && d.loaded()) {
			List<TeamSet> top = Analysis.topSets(1, rules(), d, true);
			if (top != null && !top.isEmpty()) SIDES[1].set = top.get(0).copy();
		}
	}

	private static Rules rules() { return Rules.byName(Config.get().rules); }

	// --- calculation ---------------------------------------------------------------------------------------------

	private String key() {
		StringBuilder b = new StringBuilder(rules().name).append(weather).append(terrain).append(crit);
		for (Side s : SIDES) b.append('|').append(s.set.format()).append(Arrays.toString(s.stages)).append(s.status).append(s.hp).append(new TreeSet<>(s.screens));
		return b.toString();
	}

	private void recalc() {
		if (SIDES[0].set.species.isEmpty() || SIDES[1].set.species.isEmpty() || !Data.get().loaded()) return;
		String k = key();
		if (k.equals(lastKey) || running) return;
		lastKey = k;
		running = true;
		JsonObject o = new JsonObject();
		String[] names = {"a", "b"};
		for (int i = 0; i < 2; i++) {
			JsonObject c = new JsonObject();
			JsonObject st = new JsonObject();
			for (int j = 0; j < 5; j++) if (SIDES[i].stages[j] != 0) st.addProperty(STAGE_KEYS[j], SIDES[i].stages[j]);
			c.add("boosts", st);
			c.addProperty("status", SIDES[i].status);
			c.addProperty("hp", SIDES[i].hp);
			o.add(names[i], c);
			JsonArray sc = new JsonArray();
			SIDES[i].screens.forEach(sc::add);
			o.add(names[i] + "Side", sc);
		}
		o.addProperty("weather", WEATHERS[weather][0]);
		o.addProperty("terrain", TERRAINS[terrain][0]);
		o.addProperty("crit", crit);
		Engine.get().call("calcPair", rules().name, TeamSet.forEngine(List.of(SIDES[0].set)), TeamSet.forEngine(List.of(SIDES[1].set)), o.toString())
			.whenComplete((json, err) -> client.execute(() -> {
				running = false;
				if (err != null) { error = "Calculation failed: " + err.getMessage(); result = null; }
				else {
					JsonObject r = JsonParser.parseString(json).getAsJsonObject();
					error = r.has("error") ? r.get("error").getAsString() : "";
					result = r.has("error") ? null : r;
				}
				rebuild();
			}));
	}

	@Override
	public void tick() {
		super.tick();
		if (!running && !key().equals(lastKey)) recalc();
	}

	// --- screen --------------------------------------------------------------------------------------------------

	@Override
	protected void build() {
		root.add(new TitleBar(Icon.SEARCH, "PoxBattle", "Damage calculator · " + rules().name + " · Lv " + (rules().level > 0 ? rules().level : 100))).bounds(0, 0, width, TITLE_H);
		DexMenu.add(this, root, width);
		int top = top(), bottom = bottom();
		// field bar
		int fx = M, fy = top;
		Button wb = root.add(new Button(WEATHERS[weather][1], () -> { weather = (weather + 1) % WEATHERS.length; rebuild(); }).withIcon(Icon.SWAP));
		wb.activeWhen(() -> weather != 0);
		wb.tip("Weather (click: next)");
		wb.bounds(fx, fy, 90, 16);
		fx += 94;
		Button tb = root.add(new Button(TERRAINS[terrain][1], () -> { terrain = (terrain + 1) % TERRAINS.length; rebuild(); }).withIcon(Icon.SWAP));
		tb.activeWhen(() -> terrain != 0);
		tb.tip("Terrain (click: next)");
		tb.bounds(fx, fy, 96, 16);
		fx += 100;
		Button cb = root.add(new Button("Critical hit", () -> { crit = !crit; rebuild(); }));
		cb.activeWhen(() -> crit);
		cb.tip("Every hit is a critical hit (ignores the attacker's lowered and the target's raised stages, and screens)");
		cb.bounds(fx, fy, 80, 16);
		fx += 84;
		root.add(new Button("Swap A / B", () -> { Side t = SIDES[0]; SIDES[0] = SIDES[1]; SIDES[1] = t; clearDrafts(); rebuild(); }).withIcon(Icon.SWAP)
			.tip("Swap the two Pokemon")).bounds(fx, fy, 84, 16);
		if (!error.isEmpty()) root.add(new Panel.Text(Gfx.trim(error, width - fx - 100), Theme.DANGER)).bounds(fx + 92, fy + 4, width - fx - 100, 10);

		int py = fy + 22, pw = (width - 3 * M) / 2;
		boolean room = bottom - py - SIDE_H - M >= 40;
		int sh = room ? SIDE_H : bottom - py;
		sidePanel(0, M, py, pw, sh);
		sidePanel(1, M + pw + M, py, pw, sh);
		if (room) resultPanel(M, py + sh + M, width - 2 * M, bottom - py - sh - M);
	}

	/** The selected move large: the range, the HP left, the knock-out chances and what went into the number. */
	private void resultPanel(int x, int y, int w, int h) {
		Side a = SIDES[selSide], b = SIDES[1 - selSide];
		String mv = selSlot < a.set.moves.size() ? a.set.moves.get(selSlot) : "";
		Panel p = panel(a.set.species.isEmpty() || mv.isEmpty() ? "Result" : a.set.species + "  →  " + b.set.species + "  ·  " + mv, x, y, w, h);
		p.rightText = "click a damage line to show it here";
		JsonObject res = result == null ? null : result.getAsJsonObject(selSide == 0 ? "a" : "b");
		JsonObject row = null;
		if (res != null && !mv.isEmpty()) {
			int idx = 0, want = indexAmong(a.set.moves, selSlot);
			for (JsonElement e : res.getAsJsonArray("moves")) { if (idx == want) { row = e.getAsJsonObject(); break; } idx++; }
		}
		int targetHp = res == null ? 0 : res.get("targetHp").getAsInt(), targetMax = res == null ? 0 : res.get("targetMax").getAsInt();
		int bigW = Math.min(260, w / 3), stepsW = Math.min(280, w / 3);
		if (h < 80) {   // little room: the range and KO on the left, the parts of the calculation in one line
			p.rightText = null;
			root.add(new BigResult(row, targetHp, targetMax)).bounds(x + 8, y + 20, bigW, h - 22);
			StringBuilder line = new StringBuilder();
			for (String[] st : steps(a, b, row, res)) line.append(line.length() == 0 ? "" : " · ").append(st[0]).append(" ").append(st[1]);
			root.add(new Dialogs.Label(line.toString(), w - 24 - bigW)).bounds(x + 16 + bigW, y + 20, w - 24 - bigW, h - 22);
			return;
		}
		root.add(new BigResult(row, targetHp, targetMax)).bounds(x + 8, y + 22, bigW, h - 28);
		root.add(new Rolls(row, targetHp, targetMax)).bounds(x + 8 + bigW + 10, y + 22, w - 16 - bigW - stepsW - 20, h - 28);
		root.add(new Steps(steps(a, b, row, res))).bounds(x + w - 8 - stepsW, y + 22, stepsW, h - 28);
	}

	/** What goes into the damage, as far as it can be read from the sets and the field. */
	private List<String[]> steps(Side a, Side b, JsonObject row, JsonObject res) {
		List<String[]> out = new ArrayList<>();
		if (row == null || res == null) return out;
		Data d = Data.get();
		Data.Move m = d.moveById.get(Data.toId(row.get("name").getAsString()));
		String cat = row.get("cat").getAsString(), type = row.get("type").getAsString();
		if (m == null || cat.equals("Status")) { out.add(new String[]{"Status move", "no damage"}); return out; }
		boolean phys = cat.equals("Physical");
		JsonObject sa = res.getAsJsonObject("stats"), sb = result.getAsJsonObject(selSide == 0 ? "b" : "a").getAsJsonObject("stats");
		int ai = phys ? 0 : 2, di = phys ? 1 : 3;
		out.add(new String[]{phys ? "Attack" : "Sp. Atk", sa.get(phys ? "atk" : "spa").getAsInt() + stage(a.stages[ai])});
		out.add(new String[]{phys ? "Defense" : "Sp. Def", sb.get(phys ? "def" : "spd").getAsInt() + stage(b.stages[di])});
		out.add(new String[]{"Power", (int) m.basePower() + (row.has("note") && !row.get("note").getAsString().isEmpty() ? " · " + row.get("note").getAsString() : "")});
		Data.Species sp = d.speciesById.get(Data.toId(a.set.species));
		boolean stab = sp != null && sp.types().contains(type);
		out.add(new String[]{"Same type (STAB)", stab ? "x 1.5" : "x 1"});
		if (row.has("eff")) { double e = row.get("eff").getAsDouble(); out.add(new String[]{"Type", e == 0 ? "no effect" : "x " + (e % 1 == 0 ? String.valueOf((int) e) : String.valueOf(e))}); }
		String wth = WEATHERS[weather][0];
		if ((wth.equals("raindance") && type.equals("Water")) || (wth.equals("sunnyday") && type.equals("Fire"))) out.add(new String[]{WEATHERS[weather][1], "x 1.5"});
		if ((wth.equals("raindance") && type.equals("Fire")) || (wth.equals("sunnyday") && type.equals("Water"))) out.add(new String[]{WEATHERS[weather][1], "x 0.5"});
		if (crit) out.add(new String[]{"Critical hit", "x 1.5"});
		if (phys && a.status.equals("brn")) out.add(new String[]{"Burned", "x 0.5"});
		if (!crit && (b.screens.contains("auroraveil") || b.screens.contains(phys ? "reflect" : "lightscreen"))) out.add(new String[]{"Screen", "x 0.5"});
		if (!a.set.item.isEmpty()) out.add(new String[]{"Item", a.set.item});
		if (!a.set.ability.isEmpty()) out.add(new String[]{"Ability", a.set.ability});
		out.add(new String[]{"Random roll", "85 - 100 %"});
		return out;
	}

	private static String stage(int st) { return st == 0 ? "" : " (" + (st > 0 ? "+" : "") + st + ")"; }

	private void sidePanel(int i, int x, int y, int w, int h) {
		Side s = SIDES[i];
		Data d = Data.get();
		Data.Species sp = d.speciesById.get(Data.toId(s.set.species));
		Panel p = panel("Pokemon " + (i == 0 ? "A" : "B"), x, y, w, h);
		JsonObject res = result == null ? null : result.getAsJsonObject(i == 0 ? "a" : "b");
		if (res != null) {
			JsonObject st = res.getAsJsonObject("stats");
			p.rightText = "HP " + st.get("hp").getAsInt() + " · Atk " + st.get("atk").getAsInt() + " · Def " + st.get("def").getAsInt()
				+ " · SpA " + st.get("spa").getAsInt() + " · SpD " + st.get("spd").getAsInt() + " · Spe " + st.get("spe").getAsInt();
			if (Gfx.width(p.rightText) > w - Gfx.width("POKEMON A") - 30)
				p.rightText = st.get("hp").getAsInt() + " / " + st.get("atk").getAsInt() + " / " + st.get("def").getAsInt() + " / "
					+ st.get("spa").getAsInt() + " / " + st.get("spd").getAsInt() + " / " + st.get("spe").getAsInt();
		}
		int pic = Config.get().models ? 56 : 0;
		if (pic > 0) root.add(new Portrait(s)).bounds(x + 8, y + 20, pic, pic);
		int cx = x + 8 + (pic > 0 ? pic + 6 : 0), cw = x + w - 8 - cx;
		int half = (cw - 4) / 2;
		// species + load
		root.add(new Button(s.set.species.isEmpty() ? "Choose Pokemon..." : s.set.species, () -> openPopup(new SpeciesPopup(this, s.set.species, ns -> {
			s.set.species = ns.name();
			Data.Species nsp = ns;
			if (!nsp.abilities().isEmpty()) s.set.ability = nsp.abilities().values().iterator().next();
			rebuild();
		}))).withIcon(Icon.ARROW_DOWN).tip(sp == null ? "Choose the Pokemon" : String.join(" / ", sp.types()))).bounds(cx, y + 20, half, 16);
		root.add(new Button("Load set", () -> loadMenu(s, cx + half + 4, y + 38)).withIcon(Icon.DOWNLOAD)
			.tip("A set from your teams, the most used Delta ranked set or a Smogon set")).bounds(cx + half + 4, y + 20, cw - half - 4, 16);
		// item / ability / nature
		int third = (cw - 8) / 3;
		root.add(new Button(s.set.item.isEmpty() ? "No item" : s.set.item, () -> pickItem(s)).tip("Item")).bounds(cx, y + 40, third, 16);
		root.add(new Button(s.set.ability.isEmpty() ? "Ability" : s.set.ability, () -> pickAbility(s, sp)).tip("Ability")).bounds(cx + third + 4, y + 40, third, 16);
		root.add(new Button(s.set.nature + " " + Natures.effect(s.set.nature), () -> pickNature(s)).tip("Nature")).bounds(cx + 2 * (third + 4), y + 40, cw - 2 * (third + 4), 16);
		// EVs
		TextBox ev = root.add(new TextBox(this, evDraft[i] != null ? evDraft[i] : evText(s.set), 60).placeholder("EVs, e.g. 252 Atk / 4 SpD / 252 Spe"));
		ev.onEnter = () -> {};
		ev.onChange(t -> { evDraft[i] = t; focus = "ev" + i; parseEvs(t, s.set); });
		if (focus.equals("ev" + i)) { focusText(ev); ev.caretToEnd(); }
		ev.tip("EVs like in Showdown: 252 Atk / 4 SpD / 252 Spe (IVs 31)");
		ev.bounds(cx, y + 60, cw, 16);
		int ry = y + 20 + Math.max(pic, 58) + 4;
		// stages
		int sw = (w - 16 - 4 * 3) / 5;
		for (int j = 0; j < 5; j++) {
			int k = j;
			StageButton b = root.add(new StageButton(s, k));
			b.bounds(x + 8 + j * (sw + 3), ry, sw, 16);
		}
		ry += 20;
		// status / HP / screens
		int stw = 104;
		root.add(new Button(statusName(s.status), () -> {
			int n = 0;
			for (int j = 0; j < STATUSES.length; j++) if (STATUSES[j][0].equals(s.status)) n = j;
			s.status = STATUSES[(n + 1) % STATUSES.length][0];
			rebuild();
		}).tip("Status (click: next). Burn halves physical damage")).bounds(x + 8, ry, stw, 16);
		TextBox hp = root.add(new TextBox(this, hpDraft[i] != null ? hpDraft[i] : s.hp + "", 3).placeholder("HP %"));
		hp.onChange(t -> { hpDraft[i] = t; focus = "hp" + i; try { int v = Integer.parseInt(t.trim()); if (v >= 1 && v <= 100) s.hp = v; } catch (Exception ignored) {} });
		if (focus.equals("hp" + i)) { focusText(hp); hp.caretToEnd(); }
		hp.tip("Current HP in percent (Multiscale, Sturdy, Focus Sash need 100)");
		hp.bounds(x + 8 + stw + 4, ry, 36, 16);
		root.add(new Panel.Text("% HP", Theme.TEXT_DIM)).bounds(x + 8 + stw + 44, ry + 4, 30, 10);
		int scx = x + 8 + stw + 78, scw = (x + w - 8 - scx - 8) / 3;
		for (int j = 0; j < 3; j++) {
			String id = SCREENS[j][0];
			Button b = root.add(new Button(SCREENS[j][1], () -> { if (!s.screens.remove(id)) s.screens.add(id); rebuild(); }));
			b.activeWhen(() -> s.screens.contains(id));
			b.tip(SCREENS[j][1] + " on this Pokemon's side (lowers the damage it takes)");
			b.bounds(scx + j * (scw + 4), ry, scw, 16);
		}
		ry += 24;
		// moves with the damage against the other side
		root.add(new Panel.Text("MOVES  →  damage to " + (SIDES[1 - i].set.species.isEmpty() ? "the other Pokemon" : SIDES[1 - i].set.species), Theme.TEXT_MUTED)).bounds(x + 8, ry, w - 16, 10);
		ry += 13;
		JsonArray moves = res == null ? null : res.getAsJsonArray("moves");
		int targetHp = res == null ? 0 : res.get("targetHp").getAsInt(), targetMax = res == null ? 0 : res.get("targetMax").getAsInt();
		int mw = Math.min(130, (w - 16) / 3);
		for (int j = 0; j < 4; j++) {
			int k = j;
			String mv = j < s.set.moves.size() ? s.set.moves.get(j) : "";
			Data.Move m = d.moveById.get(Data.toId(mv));
			Button b = root.add(new Button(mv.isEmpty() ? "-" : mv, () -> pickMove(s, k)));
			if (m != null) b.tip(MoveDexScreen.info(m) + (m.desc().isEmpty() ? "" : "\n" + m.desc()));
			b.bounds(x + 8, ry, mw, 18);
			JsonObject row = null;
			if (moves != null && !mv.isEmpty()) {
				int idx = 0;
				for (JsonElement e : moves) {
					// moves are returned in the set's order without the empty ones
					if (idx == indexAmong(s.set.moves, j)) { row = e.getAsJsonObject(); break; }
					idx++;
				}
			}
			DamageLine dl = root.add(new DamageLine(row, targetHp, targetMax));
			dl.onClick = () -> { selSide = i; selSlot = k; rebuild(); };
			dl.selected = selSide == i && selSlot == k;
			dl.bounds(x + 8 + mw + 6, ry, w - 22 - mw, 18);
			ry += 22;
		}
	}

	private void clearDrafts() { Arrays.fill(evDraft, null); Arrays.fill(hpDraft, null); focus = ""; }

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		focus = "";   // a click elsewhere ends typing; the box clicked takes the focus itself
		return super.mouseClicked(mx, my, button);
	}

	/** Position of move j among the set's non-empty moves. */
	private static int indexAmong(List<String> moves, int j) {
		int n = 0;
		for (int i = 0; i < j && i < moves.size(); i++) if (!moves.get(i).isEmpty()) n++;
		return n;
	}

	private static String statusName(String id) {
		for (String[] s : STATUSES) if (s[0].equals(id)) return s[1];
		return id;
	}

	static String evText(TeamSet s) {
		List<String> parts = new ArrayList<>();
		for (int i = 0; i < 6; i++) if (s.evs[i] > 0) parts.add(s.evs[i] + " " + TeamSet.STAT_NAMES[i]);
		return String.join(" / ", parts);
	}

	/** Reads "252 Atk / 4 SpD / 252 Spe" into the set; false when the text cannot be read. */
	static boolean parseEvs(String text, TeamSet s) {
		int[] evs = new int[6];
		if (!text.isBlank()) for (String part : text.split("/")) {
			String[] w = part.trim().split("\\s+");
			if (w.length != 2) return false;
			int v;
			try { v = Integer.parseInt(w[0]); } catch (Exception e) { return false; }
			int idx = -1;
			for (int i = 0; i < 6; i++) if (TeamSet.STAT_NAMES[i].equalsIgnoreCase(w[1])) idx = i;
			if (idx < 0 || v < 0 || v > 252) return false;
			evs[idx] = v;
		}
		System.arraycopy(evs, 0, s.evs, 0, 6);
		return true;
	}

	// --- pickers -------------------------------------------------------------------------------------------------

	private void loadMenu(Side s, int x, int y) {
		Data d = Data.get();
		List<ListView.Row> rows = new ArrayList<>();
		if (!s.set.species.isEmpty()) {
			TeamSet r = TeamGen.set(s.set.species, 0, rules(), d);
			if (r != null && !r.moves.isEmpty()) rows.add(new ListView.Row("Most used Delta ranked set").sub(r.item + " · " + r.nature + " · " + String.join(", ", r.moves)).data(r));
			for (Smogon.Entry e : d.smogon.of(s.set.species)) rows.add(new ListView.Row("Smogon " + e.format() + " · " + e.name()).sub(e.set().item + " · " + String.join(", ", e.set().moves)).data(e.set()));
		}
		for (String team : Teams.names()) {
			List<TeamSet> t = Teams.load(team);
			if (t.isEmpty()) continue;
			rows.add(ListView.Row.header("Team " + team));
			for (TeamSet m : t) if (!m.species.isEmpty()) rows.add(new ListView.Row(m.species).sub(m.item + " · " + String.join(", ", m.moves)).data(m));
		}
		if (rows.isEmpty()) rows.add(new ListView.Row("Nothing to load yet").data(null));
		openPopup(new SearchPopup(this, "Load a set", rows, r -> {
			if (r.data instanceof TeamSet t) { s.set = t.copy(); clearDrafts(); rebuild(); }
		}));
	}

	private void pickItem(Side s) {
		Data d = Data.get();
		List<ListView.Row> rows = new ArrayList<>();
		rows.add(new ListView.Row("None").data(""));
		List<Data.Named> list = new ArrayList<>(d.items);
		list.sort(Comparator.comparing(Data.Named::name));
		for (Data.Named i : list) {
			ListView.Row r = new ListView.Row(i.name()).sub(i.desc()).data(i.name());
			if (ItemIcons.has(i.name())) r.icon((g, x, y, size) -> ItemIcons.draw(g, i.name(), x, y, size));
			rows.add(r);
		}
		openPopup(new SearchPopup(this, "Item", rows, r -> { s.set.item = (String) r.data; rebuild(); }));
	}

	private void pickAbility(Side s, Data.Species sp) {
		Data d = Data.get();
		List<ListView.Row> rows = new ArrayList<>();
		if (sp != null) for (Map.Entry<String, String> e : sp.abilities().entrySet()) {
			Data.Named a = d.abilityById.get(Data.toId(e.getValue()));
			rows.add(new ListView.Row(e.getValue()).sub(a == null ? "" : a.desc()).right(e.getKey().equals("H") ? "Hidden" : null).data(e.getValue()));
		}
		rows.add(ListView.Row.header("All abilities"));
		for (Data.Named a : d.abilities) rows.add(new ListView.Row(a.name()).sub(a.desc()).data(a.name()));
		openPopup(new SearchPopup(this, "Ability", rows, r -> { s.set.ability = (String) r.data; rebuild(); }));
	}

	private void pickNature(Side s) {
		List<ListView.Row> rows = new ArrayList<>();
		for (String n : Natures.NAMES) rows.add(new ListView.Row(n).right(Natures.effect(n)).data(n));
		openPopup(new SearchPopup(this, "Nature", rows, r -> { s.set.nature = (String) r.data; rebuild(); }));
	}

	private void pickMove(Side s, int slot) {
		Set<String> onSet = new HashSet<>();
		for (String m : s.set.moves) onSet.add(Data.toId(m));
		openPopup(new MovePopup(this, "Move " + (slot + 1), Set.of(), Map.of(), onSet, mv -> {
			while (s.set.moves.size() <= slot) s.set.moves.add("");
			s.set.moves.set(slot, mv);
			rebuild();
		}));
	}

	// --- parts ---------------------------------------------------------------------------------------------------

	/** The Pokemon's picture (with the look its item gives, e.g. the Mega form). */
	static final class Portrait extends Comp {
		final Side s;
		Portrait(Side s) { this.s = s; }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.INPUT_BG, Theme.PANEL_BORDER);
			if (s.set.species.isEmpty()) return;
			Data d = Data.get();
			String look = d.lookSpecies(s.set);
			g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
			Models.portrait(g, "calc" + System.identityHashCode(s), look, Set.of(), x + 2, y + 2, w - 4, false);
			g.disableScissor();
		}
	}

	/** "Atk +1": left click raises, right click lowers the stage (-6 ... +6). */
	final class StageButton extends Comp {
		final Side s;
		final int k;
		StageButton(Side s, int k) { this.s = s; this.k = k; tip(STAGE_NAMES[k] + " stage: left click +1, right click -1"); }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int v = s.stages[k];
			Gfx.box(g, x, y, w, h, v > 0 ? 0xFF16352A : v < 0 ? 0xFF3A1E1E : over(mx, my) ? Theme.ROW_HOVER : Theme.PANEL_LIGHT, Theme.PANEL_BORDER);
			Gfx.textCentered(g, STAGE_NAMES[k] + " " + (v > 0 ? "+" : "") + v, x + w / 2, y + 4, v > 0 ? Theme.GOOD : v < 0 ? Theme.CONFLICT : Theme.TEXT_DIM);
		}
		@Override
		public boolean click(double mx, double my, int button) {
			s.stages[k] = Math.max(-6, Math.min(6, s.stages[k] + (button == 1 ? -1 : 1)));
			return true;
		}
		@Override public boolean interactive() { return true; }
	}

	/** Damage of one move: range, percent, hits to knock out (with the chance); the 16 rolls in the tooltip. */
	static final class DamageLine extends Comp {
		final JsonObject row;
		final int hp, max;
		Runnable onClick;
		boolean selected;

		@Override public boolean click(double mx, double my, int b) { if (b != 0 || onClick == null) return false; onClick.run(); return true; }
		@Override public boolean interactive() { return onClick != null; }
		DamageLine(JsonObject row, int hp, int max) { this.row = row; this.hp = hp; this.max = max; }

		int[] rolls() {
			JsonArray a = row == null ? null : row.getAsJsonArray("rolls");
			if (a == null || a.isEmpty()) return null;
			int[] r = new int[a.size()];
			for (int i = 0; i < r.length; i++) r[i] = a.get(i).getAsInt();
			Arrays.sort(r);
			return r;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, selected ? Theme.SELECTED : Theme.INPUT_BG, selected ? Theme.ACCENT : over(mx, my) && onClick != null ? Theme.TEXT_MUTED : Theme.PANEL_BORDER);
			if (row == null) return;
			int[] r = rolls();
			String note = row.has("note") ? row.get("note").getAsString() : "";
			if (r == null) { Gfx.text(g, row.get("cat").getAsString().equals("Status") ? "Status move" : note, x + 5, y + 5, Theme.TEXT_MUTED); return; }
			if (r[r.length - 1] == 0) { Gfx.text(g, note.isEmpty() ? "No damage" : note, x + 5, y + 5, Theme.TEXT_MUTED); return; }
			String pct = String.format(Locale.ROOT, "%.1f - %.1f%%", r[0] * 100.0 / max, r[r.length - 1] * 100.0 / max);
			String ko = koText(r, hp);
			int c = ko.contains("OHKO") ? Theme.DANGER : ko.contains("2HKO") ? Theme.CONFLICT : Theme.TEXT;
			Gfx.text(g, pct, x + 5, y + 5, Theme.WHITE);
			Gfx.text(g, Gfx.trim(ko + (note.isEmpty() ? "" : " · " + note), w - Gfx.width(pct) - 18), x + 12 + Gfx.width(pct), y + 5, c);
			// bar: the share of the target's HP (min dark, max light)
			int bw = w - 2;
			Gfx.fill(g, x + 1, y + h - 3, Math.min(bw, bw * r[r.length - 1] / Math.max(1, max)), 2, 0x60EF4444);
			Gfx.fill(g, x + 1, y + h - 3, Math.min(bw, bw * r[0] / Math.max(1, max)), 2, Theme.DANGER);
		}

		@Override
		public String tooltipAt(double mx, double my) {
			int[] r = rolls();
			if (r == null || r[r.length - 1] == 0) return null;
			StringBuilder b = new StringBuilder(r[0] + " - " + r[r.length - 1] + " damage of " + hp + " HP" + (hp < max ? " (" + max + " max)" : "") + "\nRolls: ");
			for (int i = 0; i < r.length; i++) b.append(i == 0 ? "" : ", ").append(r[i]);
			for (int n = 1; n <= 4; n++) {
				double ch = chance(r, hp, n);
				if (ch > 0) b.append(String.format(Locale.ROOT, "\n%d hit%s: %.1f%% to knock out", n, n > 1 ? "s" : "", ch * 100));
				if (ch >= 1) break;
			}
			if (row.has("eff")) {
				double e = row.get("eff").getAsDouble();
				if (e != 1) b.append("\n").append(e == 0 ? "No effect" : e > 1 ? "Super effective (x" + (e % 1 == 0 ? String.valueOf((int) e) : String.valueOf(e)) + ")" : "Not very effective (x" + e + ")");
			}
			return b.append("\nNo recovery, hazards or weather damage between the hits").toString();
		}

		/** Chance that n hits (each one of the 16 rolls, equally likely) take at least hp. */
		static double chance(int[] r, int hp, int n) {
			Map<Integer, Double> dist = new HashMap<>();
			dist.put(0, 1.0);
			for (int i = 0; i < n; i++) {
				Map<Integer, Double> next = new HashMap<>();
				for (Map.Entry<Integer, Double> e : dist.entrySet())
					for (int v : r) next.merge(Math.min(hp, e.getKey() + v), e.getValue() / r.length, Double::sum);
				dist = next;
			}
			return dist.getOrDefault(hp, 0.0);
		}

		static String koText(int[] r, int hp) {
			for (int n = 1; n <= 4; n++) {
				double ch = chance(r, hp, n);
				if (ch >= 1) return "guaranteed " + (n == 1 ? "OHKO" : n + "HKO");
				if (ch > 0) return String.format(Locale.ROOT, "%.1f%% chance to %s", ch * 100, n == 1 ? "OHKO" : n + "HKO");
			}
			return "5+ hits to knock out";
		}
	}

	/** The range in big numbers, the HP bar of the target after the hit (min dark, max light) and the KO text. */
	static final class BigResult extends Comp {
		final JsonObject row;
		final int hp, max;
		BigResult(JsonObject row, int hp, int max) { this.row = row; this.hp = hp; this.max = max; }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int[] r = new DamageLine(row, hp, max).rolls();
			if (row == null || r == null || r[r.length - 1] == 0) { Gfx.text(g, row == null ? "Choose two Pokemon with moves" : "No damage", x, y + 4, Theme.TEXT_MUTED); return; }
			String pct = String.format(Locale.ROOT, "%.1f - %.1f%%", r[0] * 100.0 / max, r[r.length - 1] * 100.0 / max);
			if (h < 52) {   // compact: one line each
				String ko = DamageLine.koText(r, hp);
				Gfx.text(g, pct, x, y + 2, Theme.WHITE);
				int ky = h >= 30 ? y + 12 : y + 2, kx = h >= 30 ? x : x + Gfx.width(pct) + 6;
				Gfx.text(g, Gfx.trim(ko, x + w - kx), kx, ky, ko.contains("OHKO") ? Theme.DANGER : ko.contains("2HKO") ? Theme.CONFLICT : Theme.TEXT);
				int left = Math.max(0, hp - r[0]), leftMin = Math.max(0, hp - r[r.length - 1]), by = Math.min(ky + 11, y + h - 4);
				Gfx.fill(g, x, by, w, 4, Theme.PANEL_LIGHT);
				Gfx.fill(g, x, by, w * left / Math.max(1, max), 4, 0x6034D399);
				Gfx.fill(g, x, by, w * leftMin / Math.max(1, max), 4, Theme.GOOD);
				return;
			}
			var m = g.getMatrices();
			m.push();
			m.translate(x, y + 2, 0);
			m.scale(2, 2, 1);
			Gfx.text(g, pct, 0, 0, Theme.WHITE);
			m.pop();
			int by = y + 22;
			Gfx.fill(g, x, by, w, 6, Theme.PANEL_LIGHT);
			int left = Math.max(0, hp - r[0]), leftMin = Math.max(0, hp - r[r.length - 1]);
			Gfx.fill(g, x, by, w * left / Math.max(1, max), 6, 0x6034D399);
			Gfx.fill(g, x, by, w * leftMin / Math.max(1, max), 6, Theme.GOOD);
			String ko = DamageLine.koText(r, hp);
			Gfx.text(g, Gfx.trim(ko, w), x, by + 10, ko.contains("OHKO") ? Theme.DANGER : ko.contains("2HKO") ? Theme.CONFLICT : Theme.TEXT);
			Gfx.text(g, Gfx.trim(r[0] + " - " + r[r.length - 1] + " of " + hp + " HP", w), x, by + 22, Theme.TEXT_MUTED);
		}
		@Override public boolean over(double mx, double my) { return false; }
	}

	/** The 16 rolls and the chance to knock out in 1-4 hits. */
	static final class Rolls extends Comp {
		final JsonObject row;
		final int hp, max;
		Rolls(JsonObject row, int hp, int max) { this.row = row; this.hp = hp; this.max = max; }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			int[] r = new DamageLine(row, hp, max).rolls();
			if (r == null || r[r.length - 1] == 0) return;
			Gfx.text(g, "ROLLS", x, y, Theme.TEXT_MUTED);
			StringBuilder b = new StringBuilder();
			for (int i = 0; i < r.length; i++) b.append(i == 0 ? "" : ", ").append(r[i]);
			List<String> lines = Dialogs.wrap(b.toString(), w);
			int ly = y + 11;
			for (String l : lines) { if (ly + 8 > y + h) break; Gfx.text(g, l, x, ly, Theme.TEXT_DIM); ly += 10; }
			ly += 4;
			for (int n = 1; n <= 4 && ly + 8 <= y + h; n++) {
				double ch = DamageLine.chance(r, hp, n);
				Gfx.text(g, n + (n == 1 ? " hit" : " hits"), x, ly, Theme.TEXT_MUTED);
				Gfx.text(g, String.format(Locale.ROOT, "%.1f%%", ch * 100), x + 40, ly, ch >= 1 ? Theme.GOOD : ch > 0 ? Theme.CONFLICT : Theme.TEXT_MUTED);
				ly += 10;
				if (ch >= 1) break;
			}
		}
		@Override public boolean over(double mx, double my) { return false; }
	}

	/** "How it is calculated": the parts that go into the damage. */
	static final class Steps extends Comp {
		final List<String[]> steps;
		Steps(List<String[]> steps) { this.steps = steps; }
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.text(g, "HOW IT IS CALCULATED", x, y, Theme.TEXT_MUTED);
			int ly = y + 11;
			for (String[] s : steps) {
				if (ly + 8 > y + h) break;
				Gfx.text(g, Gfx.trim(s[0], w / 2 - 4), x, ly, Theme.TEXT_DIM);
				Gfx.text(g, Gfx.trim(s[1], w / 2), x + w / 2, ly, Theme.TEXT);
				ly += 10;
			}
		}
		@Override public boolean over(double mx, double my) { return false; }
	}

	@Override
	protected String status() { return "Every move against the other Pokemon · hover a result for the rolls · right click a stage to lower it"; }
}
