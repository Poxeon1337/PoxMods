package dev.pox.poxbattle.data;

import java.util.*;

/** One Pokemon of a team, read from / written as Showdown's team text (so teams can be pasted from Showdown). */
public final class TeamSet {
	public static final String[] STATS = {"hp", "atk", "def", "spa", "spd", "spe"};
	public static final String[] STAT_NAMES = {"HP", "Atk", "Def", "SpA", "SpD", "Spe"};

	public String nickname = "", species = "", item = "", ability = "", nature = "Serious", gender = "", teraType = "";
	/** Cobblemon aspect of a look (Delta skins such as "galaxy"), only for the models; "" = normal. Not sent to the engine. */
	public String skin = "";
	public int level = 0;   // 0 = by the rules (Ranked: 100)
	public boolean shiny;
	public final int[] evs = new int[6];
	public final int[] ivs = {31, 31, 31, 31, 31, 31};
	public final List<String> moves = new ArrayList<>();

	public TeamSet copy() {
		TeamSet t = parse(format()).stream().findFirst().orElse(new TeamSet());
		return t;
	}

	public int evTotal() { int n = 0; for (int e : evs) n += e; return n; }

	public static List<TeamSet> parse(String text) {
		List<TeamSet> out = new ArrayList<>();
		TeamSet cur = null;
		for (String raw : (text == null ? "" : text).split("\r?\n")) {
			String line = raw.trim();
			if (line.isEmpty()) { cur = null; continue; }
			if (cur == null) {
				cur = new TeamSet();
				out.add(cur);
				String head = line;
				int at = head.lastIndexOf(" @ ");
				if (at >= 0) { cur.item = head.substring(at + 3).trim(); head = head.substring(0, at).trim(); }
				if (head.endsWith(" (M)") || head.endsWith(" (F)")) { cur.gender = head.substring(head.length() - 2, head.length() - 1); head = head.substring(0, head.length() - 4).trim(); }
				int p = head.lastIndexOf('(');
				if (p > 0 && head.endsWith(")")) { cur.nickname = head.substring(0, p).trim(); cur.species = head.substring(p + 1, head.length() - 1).trim(); }
				else cur.species = head;
				continue;
			}
			if (line.startsWith("- ")) { if (cur.moves.size() < 4) cur.moves.add(line.substring(2).trim().replaceAll("^Hidden Power \\[(\\w+)]", "Hidden Power $1")); }
			else if (line.startsWith("Ability:")) cur.ability = line.substring(8).trim();
			else if (line.startsWith("Level:")) cur.level = parseInt(line.substring(6).trim(), 0);
			else if (line.startsWith("Shiny:")) cur.shiny = line.toLowerCase(Locale.ROOT).contains("yes");
			else if (line.startsWith("Skin:")) cur.skin = line.substring(5).trim();
			else if (line.startsWith("Tera Type:")) cur.teraType = line.substring(10).trim();
			else if (line.startsWith("EVs:")) spread(line.substring(4), cur.evs);
			else if (line.startsWith("IVs:")) spread(line.substring(4), cur.ivs);
			else if (line.endsWith(" Nature")) cur.nature = line.substring(0, line.length() - 7).trim();
		}
		return out;
	}

	private static void spread(String s, int[] into) {
		for (String part : s.split("/")) {
			String[] kv = part.trim().split("\\s+");
			if (kv.length < 2) continue;
			int i = index(kv[1]);
			if (i >= 0) into[i] = parseInt(kv[0], into[i]);
		}
	}

	public static int index(String statName) {
		String n = statName.toLowerCase(Locale.ROOT);
		for (int i = 0; i < 6; i++) if (STAT_NAMES[i].toLowerCase(Locale.ROOT).equals(n) || STATS[i].equals(n)) return i;
		return -1;
	}

	private static int parseInt(String s, int def) {
		try { return Integer.parseInt(s.trim()); } catch (Exception e) { return def; }
	}

	public String format() {
		StringBuilder b = new StringBuilder();
		b.append(nickname.isEmpty() ? species : nickname + " (" + species + ")");
		if (!gender.isEmpty()) b.append(" (").append(gender).append(")");
		if (!item.isEmpty()) b.append(" @ ").append(item);
		b.append('\n');
		if (!ability.isEmpty()) b.append("Ability: ").append(ability).append('\n');
		if (level > 0) b.append("Level: ").append(level).append('\n');
		if (shiny) b.append("Shiny: Yes\n");
		if (!skin.isEmpty()) b.append("Skin: ").append(skin).append('\n');
		if (!teraType.isEmpty()) b.append("Tera Type: ").append(teraType).append('\n');
		String ev = join(evs, 0);
		if (!ev.isEmpty()) b.append("EVs: ").append(ev).append('\n');
		if (!nature.isEmpty()) b.append(nature).append(" Nature\n");
		String iv = join(ivs, 31);
		if (!iv.isEmpty()) b.append("IVs: ").append(iv).append('\n');
		for (String m : moves) if (!m.isEmpty()) b.append("- ").append(m).append('\n');
		return b.toString();
	}

	private static String join(int[] v, int skip) {
		List<String> parts = new ArrayList<>();
		for (int i = 0; i < 6; i++) if (v[i] != skip) parts.add(v[i] + " " + STAT_NAMES[i]);
		return String.join(" / ", parts);
	}

	/** Delta / Ultra / ATOM ... forms (shown in blue). */
	public static boolean isSpecial(Data.Species sp) { return sp != null && TeamGen.isSpecialForm(sp); }

	/** The team for the battle engine: without the PoxBattle-only "Skin:" lines. */
	public static String forEngine(List<TeamSet> team) {
		// a Pokemon with the item of one of its forms enters as that form (Ogerpon + Wellspring Mask ->
		// Ogerpon-Wellspring), as Showdown's team validator would do; forms that change in battle (Zacian, Megas) stay
		List<TeamSet> out = new ArrayList<>();
		Data d = Data.get();
		for (TeamSet t : team) {
			Data.Species f = d.itemForm(t.species, t.item, false);
			if (f == null) { out.add(t); continue; }
			TeamSet c = parse(format(List.of(t))).get(0);
			c.species = f.name();
			out.add(c);
		}
		return format(out).replaceAll("(?m)^Skin: .*\\R", "");
	}

	/**
	 * Old saved teams may hold an item form directly ("Ogerpon-Wellspring"): turn it into the base Pokemon with the
	 * item, as the team builder picks them now. Returns true if something changed.
	 */
	public static boolean normalizeForms(List<TeamSet> team) {
		Data d = Data.get();
		boolean changed = false;
		for (TeamSet t : team) {
			Data.Species sp = d.speciesById.get(Data.toId(t.species));
			if (sp == null || sp.req() == null) continue;
			// a Mega (also of a Delta form): back to the Pokemon it evolves from, with its stone
			Data.Named stone = null;
			for (Data.Named i : d.items) if (i.mega() != null && i.from() != null && Data.toId(i.mega()).equals(sp.id())) stone = i;
			if (stone != null && d.speciesById.containsKey(Data.toId(stone.from()))) {
				t.species = d.speciesById.get(Data.toId(stone.from())).name();
				t.item = stone.name();
				changed = true;
				continue;
			}
			String base = d.baseOf(t.species);
			if (Data.toId(base).equals(Data.toId(t.species)) || !d.speciesById.containsKey(Data.toId(base))) continue;
			if (t.item.isEmpty() || !Data.requires(sp, t.item)) {
				Object r = sp.req();
				t.item = r instanceof List<?> l && !l.isEmpty() ? String.valueOf(l.get(0)) : String.valueOf(r);
			}
			t.species = d.speciesById.get(Data.toId(base)).name();
			changed = true;
		}
		return changed;
	}

	public static String format(List<TeamSet> team) {
		StringBuilder b = new StringBuilder();
		for (TeamSet s : team) b.append(s.format()).append('\n');
		return b.toString().trim() + "\n";
	}

	/** Stats as the battle computes them (Gen 3+ formula). */
	public int[] stats(Data.Species sp, int lv) {
		int[] out = new int[6];
		if (sp == null) return out;
		int[] plusMinus = Natures.of(nature);
		for (int i = 0; i < 6; i++) {
			int base = sp.stats().getOrDefault(STATS[i], 0);
			int core = (2 * base + ivs[i] + evs[i] / 4) * lv / 100;
			if (i == 0) out[i] = base == 1 ? 1 : core + lv + 10;
			else {
				int v = core + 5;
				if (plusMinus[0] == i) v = v * 110 / 100;
				if (plusMinus[1] == i) v = v * 90 / 100;
				out[i] = v;
			}
		}
		return out;
	}
}
