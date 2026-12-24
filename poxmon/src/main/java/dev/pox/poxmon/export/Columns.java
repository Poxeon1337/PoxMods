package dev.pox.poxmon.export;

import dev.pox.poxmon.cobble.Dex;
import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.R;
import dev.pox.poxmon.cobble.SpeciesData;
import dev.pox.poxmon.pc.Marks;
import dev.pox.poxmon.pc.Teams;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * The columns of the export (1.27.0), in groups the player switches on or off in the export window. Every value is
 * what Cobblemon sent to this client; the "PoxMon" group adds the player's own marks and teams.
 */
final class Columns {
	private Columns() {}

	enum Group {
		BASIC("Basics", "Name, species, box and slot, Dex number, form, level, gender, shiny, types, skins"),
		BATTLE("Battle", "Nature (with + / - stat), ability, IVs, EVs, stats, Tera type, Dynamax"),
		MOVES("Moves", "The four moves (type, category, power, accuracy, PP) and the moves it knows besides"),
		ORIGIN("Origin", "Ball, original trainer, friendship, experience, held item, tradeable"),
		LOOKS("Looks", "Size, aspects, Cobblemon marks and ribbons, cosmetic item"),
		SPECIES("Species info", "Base stats and their total, egg groups, catch rate, labels (legendary ...), height, weight"),
		POXMON("Marks & teams", "Your PoxMon marks and the PoxMon teams it is in");

		final String label, tip;

		Group(String label, String tip) {
			this.label = label;
			this.tip = tip;
		}
	}

	/** How a value is shown (and coloured when colours are on). */
	enum Kind { TEXT, NUM, IV, EV, TYPE, YES, SIZE, PCT, DEC, NATURE, PERFECT }

	record Column(Group group, String header, double width, Kind kind, Function<Entry, Object> value) {}

	/** One Pokemon with everything the columns need, read on the game thread. */
	static final class Entry {
		final Mon m;
		String boxName = "", ot = "", activeMark = "", marks = "", poxMarks = "", teams = "", benched = "", cosmetic = "", heldId = "";
		String eggGroups = "", labels = "", characteristic = "";
		int dex, exp, friendship = -1, dmax, catchRate, bst;
		int[] stats = new int[6], base = new int[6];
		boolean gmax, tradeable = true;
		float height, weight;
		/** The picture (PNG) or null. */
		byte[] png;

		Entry(Mon m) {
			this.m = m;
		}

		boolean party() {
			return m.box < 0;
		}
	}

	/** Reads what {@link Mon} does not keep (game thread: Cobblemon objects are read by reflection). */
	static Entry read(Mon m, String boxName) {
		Entry e = new Entry(m);
		e.boxName = boxName;
		Object p = m.raw;
		Object species = R.call(p, "getSpecies");
		e.dex = R.i(R.call(species, "getNationalPokedexNumber"), 0);
		e.exp = R.i(R.call(p, "getExperience"), 0);
		e.friendship = R.i(R.call(p, "getFriendship"), -1);
		e.dmax = R.i(R.call(p, "getDmaxLevel"), 0);
		e.gmax = R.b(R.call(p, "getGmaxFactor"));
		Object tr = R.call(p, "getTradeable");
		e.tradeable = !(tr instanceof Boolean b) || b;
		e.ot = R.str(R.call(p, "getOriginalTrainerName"));
		Object[] keys = Mon.statKeys();
		for (int i = 0; i < 6; i++) e.stats[i] = R.i(R.call(p, "getStat", keys[i]), 0);
		Object am = R.call(p, "getActiveMark");
		e.activeMark = am == null ? "" : markName(am);
		if (R.call(p, "getMarks") instanceof Iterable<?> it) {
			List<String> l = new ArrayList<>();
			for (Object mk : it) l.add(markName(mk));
			e.marks = String.join(", ", l);
		}
		if (R.call(p, "getBenchedMoves") instanceof Iterable<?> it) {
			List<String> l = new ArrayList<>();
			for (Object b : it) {
				String n = R.str(R.call(R.call(b, "getMoveTemplate"), "getDisplayName"));
				if (!n.isEmpty()) l.add(n);
			}
			e.benched = String.join(", ", l);
		}
		Object cos = R.call(p, "getCosmeticItem");
		if (cos instanceof ItemStack st && !st.isEmpty()) e.cosmetic = st.getName().getString();
		Object held = R.call(p, "heldItemNoCopy$common");
		if (held == null) held = R.call(p, "heldItem");
		if (held instanceof ItemStack st && !st.isEmpty()) e.heldId = String.valueOf(net.minecraft.registry.Registries.ITEM.getId(st.getItem()));
		e.height = R.f(R.call(species, "getHeight"), 0) / 10f;  // decimetres -> metres
		e.weight = R.f(R.call(species, "getWeight"), 0) / 10f;  // hectograms -> kilograms
		Object ch = R.call(p, "getCharacteristic");
		if (ch != null) {
			Object st = R.call(ch, "getRelevantStat");
			int idx = -1;
			for (int i = 0; i < 6; i++) if (keys[i] == st) idx = i;
			if (idx >= 0) e.characteristic = Dex.STATS[idx] + " (" + R.i(R.call(ch, "getMod"), 0) + ")";
		}
		SpeciesData.Info info = m.info();
		if (info != null) {
			if (info.base() != null && info.base().length >= 6) {
				System.arraycopy(info.base(), 0, e.base, 0, 6);
				for (int v : e.base) e.bst += v;
			}
			List<String> eg = new ArrayList<>();
			for (String g : info.eggGroups()) eg.add(SpeciesData.eggLabel(g));
			e.eggGroups = String.join(", ", eg);
			e.catchRate = info.catchRate();
			List<String> lb = new ArrayList<>();
			for (String l : info.labels()) lb.add(nice(l));
			e.labels = String.join(", ", lb);
		}
		List<String> pm = new ArrayList<>();
		for (Marks.Tag t : Marks.of(m.uuid)) pm.add(t.name);
		e.poxMarks = String.join(", ", pm);
		List<String> tl = new ArrayList<>();
		for (Teams.Team t : Teams.containing(m.uuid)) tl.add(t.name);
		e.teams = String.join(", ", tl);
		return e;
	}

	private static String markName(Object mark) {
		Object n = R.call(mark, "getName");
		if (n instanceof Text t) return t.getString();
		String s = R.str(n);
		if (s.isEmpty()) s = R.str(R.call(mark, "getIdentifier"));
		String tr = Text.translatable(s).getString();
		return tr.isEmpty() ? s : tr;
	}

	/** "ultra_beast" -> "Ultra beast". */
	static String nice(String s) {
		if (s == null || s.isEmpty()) return "";
		int c = s.indexOf(':');
		if (c >= 0) s = s.substring(c + 1);
		s = s.replace('_', ' ').replace('-', ' ');
		return Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	/** "Adamant (+Atk -SpA)", "Hardy (neutral)". */
	static String nature(String n) {
		if (n == null || n.isEmpty()) return "";
		int[] ud = Dex.nature(n);
		if (ud[0] < 0) return n + " (neutral)";
		return n + " (+" + Dex.STATS[ud[0]] + " -" + Dex.STATS[ud[1]] + ")";
	}

	private static Object move(Entry e, int i, int what) {
		if (i >= e.m.moves.size()) return "";
		Mon.MoveInfo mv = e.m.moves.get(i);
		return switch (what) {
			case 0 -> mv.name();
			case 1 -> Dex.typeLabel(mv.type());
			case 2 -> nice(mv.category());
			case 3 -> mv.power() > 0 ? (Object) mv.power() : "";
			case 4 -> mv.accuracy() > 0 ? (Object) mv.accuracy() : "-";
			default -> mv.maxPp() > 0 ? (Object) mv.maxPp() : "";
		};
	}

	static String yes(boolean b) {
		return b ? "Yes" : "No";
	}

	static final List<Column> ALL = new ArrayList<>();

	private static void add(Group g, String h, double w, Kind k, Function<Entry, Object> f) {
		ALL.add(new Column(g, h, w, k, f));
	}

	static {
		Group B = Group.BASIC;
		add(B, "Name", 16, Kind.TEXT, e -> e.m.name);
		add(B, "Species", 14, Kind.TEXT, e -> e.m.speciesName);
		add(B, "Box", 7, Kind.NUM, e -> e.party() ? "Party" : (Object) (e.m.box + 1));
		add(B, "Slot", 6, Kind.NUM, e -> e.m.slot + 1);
		add(B, "Box name", 16, Kind.TEXT, e -> e.boxName);
		add(B, "Dex #", 7, Kind.NUM, e -> e.dex > 0 ? (Object) e.dex : "");
		add(B, "Form", 11, Kind.TEXT, e -> e.m.form().plain() ? "" : e.m.form().name());
		add(B, "Level", 7, Kind.NUM, e -> e.m.level);
		add(B, "Gender", 8, Kind.TEXT, e -> e.m.gender == 'M' ? "Male" : e.m.gender == 'F' ? "Female" : "-");
		add(B, "Shiny", 7, Kind.YES, e -> yes(e.m.shiny));
		add(B, "Type 1", 10, Kind.TYPE, e -> e.m.types.isEmpty() ? "" : Dex.typeLabel(e.m.types.get(0)));
		add(B, "Type 2", 10, Kind.TYPE, e -> e.m.types.size() < 2 ? "" : Dex.typeLabel(e.m.types.get(1)));
		add(B, "Skins", 14, Kind.TEXT, e -> String.join(", ", e.m.skins()));

		Group F = Group.BATTLE;
		add(F, "Nature", 22, Kind.NATURE, e -> nature(e.m.effectiveNature()));
		add(F, "Original nature", 14, Kind.TEXT, e -> e.m.mintedNature.isEmpty() ? "" : e.m.nature);
		add(F, "Ability", 16, Kind.TEXT, e -> e.m.ability);
		add(F, "Hidden ability", 9, Kind.YES, e -> yes(e.m.hiddenAbility));
		for (int i = 0; i < 6; i++) {
			int k = i;
			add(F, "IV " + Dex.STATS[i], 6.5, Kind.IV, e -> e.m.ivsKnown ? (Object) e.m.ivs[k] : "?");
		}
		add(F, "IV total", 8, Kind.NUM, e -> e.m.ivTotal());
		add(F, "IV %", 7, Kind.PCT, e -> e.m.ivPercent());
		add(F, "31s", 5.5, Kind.PERFECT, e -> e.m.perfectCount());
		for (int i = 0; i < 6; i++) {
			int k = i;
			add(F, "EV " + Dex.STATS[i], 6.5, Kind.EV, e -> e.m.evs[k]);
		}
		add(F, "EV total", 8, Kind.NUM, e -> e.m.evTotal());
		for (int i = 0; i < 6; i++) {
			int k = i;
			add(F, "Stat " + Dex.STATS[i], 7.5, Kind.NUM, e -> e.stats[k] > 0 ? (Object) e.stats[k] : "");
		}
		add(F, "Characteristic", 13, Kind.TEXT, e -> e.characteristic);
		add(F, "Tera type", 10, Kind.TYPE, e -> e.m.tera);
		add(F, "Dynamax level", 9, Kind.NUM, e -> e.dmax);
		add(F, "Gigantamax", 9, Kind.YES, e -> yes(e.gmax));

		Group M = Group.MOVES;
		for (int i = 0; i < 4; i++) {
			int k = i;
			add(M, "Move " + (i + 1), 15, Kind.TEXT, e -> move(e, k, 0));
			add(M, "Move " + (i + 1) + " type", 10, Kind.TYPE, e -> move(e, k, 1));
			add(M, "Move " + (i + 1) + " category", 10, Kind.TEXT, e -> move(e, k, 2));
			add(M, "Move " + (i + 1) + " power", 7, Kind.NUM, e -> move(e, k, 3));
			add(M, "Move " + (i + 1) + " accuracy", 8, Kind.NUM, e -> move(e, k, 4));
			add(M, "Move " + (i + 1) + " PP", 6, Kind.NUM, e -> move(e, k, 5));
		}
		add(M, "Other known moves", 30, Kind.TEXT, e -> e.benched);

		Group O = Group.ORIGIN;
		add(O, "Ball", 13, Kind.TEXT, e -> e.m.ball);
		add(O, "Original trainer", 16, Kind.TEXT, e -> e.ot);
		add(O, "Friendship", 9, Kind.NUM, e -> e.friendship >= 0 ? (Object) e.friendship : "");
		add(O, "Experience", 10, Kind.NUM, e -> e.exp);
		add(O, "Held item", 16, Kind.TEXT, e -> e.m.heldItem);
		add(O, "Held item ID", 22, Kind.TEXT, e -> e.heldId);
		add(O, "Tradeable", 9, Kind.YES, e -> yes(e.tradeable));
		add(O, "UUID", 38, Kind.TEXT, e -> String.valueOf(e.m.uuid));

		Group L = Group.LOOKS;
		add(L, "Size", 7, Kind.SIZE, e -> e.m.scale);
		add(L, "Aspects", 24, Kind.TEXT, e -> String.join(", ", e.m.aspects));
		add(L, "Active mark", 14, Kind.TEXT, e -> e.activeMark);
		add(L, "Marks & ribbons", 24, Kind.TEXT, e -> e.marks);
		add(L, "Cosmetic item", 14, Kind.TEXT, e -> e.cosmetic);

		Group S = Group.SPECIES;
		for (int i = 0; i < 6; i++) {
			int k = i;
			add(S, "Base " + Dex.STATS[i], 7.5, Kind.NUM, e -> e.bst > 0 ? (Object) e.base[k] : "");
		}
		add(S, "Base total", 9, Kind.NUM, e -> e.bst > 0 ? (Object) e.bst : "");
		add(S, "Egg groups", 18, Kind.TEXT, e -> e.eggGroups);
		add(S, "Catch rate", 9, Kind.NUM, e -> e.catchRate > 0 ? (Object) e.catchRate : "");
		add(S, "Labels", 22, Kind.TEXT, e -> e.labels);
		add(S, "Height (m)", 9, Kind.DEC, e -> e.height > 0 ? (Object) e.height : "");
		add(S, "Weight (kg)", 9, Kind.DEC, e -> e.weight > 0 ? (Object) e.weight : "");

		Group P = Group.POXMON;
		add(P, "PoxMon marks", 20, Kind.TEXT, e -> e.poxMarks);
		add(P, "PoxMon teams", 20, Kind.TEXT, e -> e.teams);
	}

	/** The columns of the chosen groups that are not switched off one by one (Advanced tab), in order. */
	static List<Column> of(java.util.Set<Group> groups, java.util.Set<String> hidden) {
		List<Column> l = new ArrayList<>();
		for (Column c : ALL) if (groups.contains(c.group()) && !hidden.contains(c.header())) l.add(c);
		return l;
	}

	static List<Column> inGroup(Group g) {
		List<Column> l = new ArrayList<>();
		for (Column c : ALL) if (c.group() == g) l.add(c);
		return l;
	}

	/** Explanations for the Advanced tab, where a header alone does not say enough. */
	static final java.util.Map<String, String> TIPS = java.util.Map.ofEntries(
		java.util.Map.entry("Name", "The nickname (the species name when it has none)"),
		java.util.Map.entry("Box", "Box number, \"Party\" for the party"),
		java.util.Map.entry("Box name", "The name the box has in the PC"),
		java.util.Map.entry("Form", "Alola, Galar, Delta ... (empty for the plain form)"),
		java.util.Map.entry("Skins", "Skins and variants (aspects that are not a form)"),
		java.util.Map.entry("Nature", "The nature that counts (the minted one if any), with its + and - stat"),
		java.util.Map.entry("Original nature", "Only filled when a mint changed the nature"),
		java.util.Map.entry("31s", "How many IVs are 31"),
		java.util.Map.entry("Characteristic", "Cobblemon's characteristic: the stat with the highest IV and its rest"),
		java.util.Map.entry("Other known moves", "Moves it knows besides the four (Cobblemon's benched moves)"),
		java.util.Map.entry("Held item ID", "The item's id, e.g. cobblemon:leftovers"),
		java.util.Map.entry("Aspects", "Every aspect the server gave it (shiny, forms, skins ...)"),
		java.util.Map.entry("Labels", "Legendary, mythical, ultra beast, paradox, generation ..."),
		java.util.Map.entry("UUID", "Cobblemon's unique id of this Pokemon"),
		java.util.Map.entry("PoxMon marks", "Your marks from PoxMon's PC"),
		java.util.Map.entry("PoxMon teams", "The PoxMon teams it is in"));

	static String text(Object v) {
		if (v == null) return "";
		if (v instanceof Float || v instanceof Double) return String.format(Locale.ROOT, "%.2f", ((Number) v).doubleValue());
		return String.valueOf(v);
	}
}
