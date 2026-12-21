package dev.pox.poxmon.pc;

import dev.pox.poxmon.cobble.Dex;
import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.PcStore;
import dev.pox.poxmon.cobble.PcStore.Pos;
import dev.pox.poxmon.cobble.SpeciesList;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Sorting a range of boxes (1.21.0, owner 2026-12-21): by name, National Dex, level, IV total, shiny / radiant, skin,
 * type, size or marks. Since 1.25.0 (owner 2026-12-21) any of them combine: a numbered list, 1 counts most, each with
 * its own direction (e.g. 1 Skin A to Z, 2 Shiny, 3 Name). The plan says where every Pokemon of the range goes; {@link MoveQueue}
 * carries it out with real moves. The party is never touched.
 */
public final class Sorter {
	public enum Key {
		NAME("Name", "A to Z, nickname or species"),
		DEX("National Dex", "Forms stay with their species"),
		LEVEL("Level", "Low to high"),
		IVS("IV total", "0 to 186, perfect ones together"),
		SHINY("Shiny & Radiant", "Radiant, shiny, then the rest"),
		SKIN("Skin", "A to Z by skin name, no skin last"),
		FORM("Form", "A to Z: Delta, Omega ..., plain forms last"),
		TYPE("Type", "By first type, in the type chart's order"),
		SIZE("Size", "Smallest to biggest"),
		MARKS("Marks", "In the order of your mark list");

		public final String label, sub;

		Key(String label, String sub) {
			this.label = label;
			this.sub = sub;
		}

		/** Ascending order of this key (descending is the reverse). */
		Comparator<Mon> order() {
			return switch (this) {
				case NAME -> Comparator.comparing(m -> m.name.toLowerCase(Locale.ROOT));
				case DEX -> Comparator.comparingInt(Sorter::dex);
				case LEVEL -> Comparator.comparingInt(m -> m.level);
				case IVS -> Comparator.comparingInt(Mon::ivTotal);
				case SHINY -> Comparator.comparingInt(Sorter::shinyRank); // ascending = radiant first
				case SKIN -> Comparator.comparing(Sorter::skin);
				case FORM -> Comparator.comparing(Sorter::form);
				case TYPE -> Comparator.comparingInt(m -> m.types.isEmpty() ? 99 : Math.max(0, Dex.typeIndex(m.types.get(0))));
				case SIZE -> Comparator.comparingDouble(m -> m.scale);
				case MARKS -> Comparator.comparingInt(m -> Marks.rank(m.uuid));
			};
		}

		/** What "a group" is for "new box per group" (null: this key has no groups). */
		String group(Mon m) {
			return switch (this) {
				case NAME -> m.name.isEmpty() ? "" : m.name.substring(0, 1).toUpperCase(Locale.ROOT);
				case SHINY -> String.valueOf(shinyRank(m));
				case SKIN -> skin(m);
				case FORM -> form(m);
				case TYPE -> m.types.isEmpty() ? "" : m.types.get(0);
				case MARKS -> String.valueOf(Marks.rank(m.uuid));
				default -> null;
			};
		}

		public boolean groups() {
			return this == NAME || this == SHINY || this == SKIN || this == FORM || this == TYPE || this == MARKS;
		}
	}

	static int dex(Mon m) {
		SpeciesList.Entry e = SpeciesList.get(m.speciesId.substring(m.speciesId.indexOf(':') + 1)); // "cobblemon:eevee"
		if (e == null) e = SpeciesList.get(m.speciesName);
		return e == null || e.dex() <= 0 ? 99999 : e.dex();
	}

	/** The skin a Pokemon is sorted by: the first of its skins A to Z (lower case), "" without one (1.25.0). */
	public static String skin(Mon m) {
		String best = "";
		for (String sk : m.skins()) {
			String l = sk.toLowerCase(Locale.ROOT);
			if (best.isEmpty() || l.compareTo(best) < 0) best = l;
		}
		return best;
	}

	/** The form a Pokemon is sorted by (lower case), "" for the plain form (1.25.1). */
	public static String form(Mon m) {
		return m.form().name().toLowerCase(Locale.ROOT);
	}

	/** {@code k} up or down; by skin or form, Pokemon without one stay at the end both ways. */
	private static Comparator<Mon> ordered(Key k, boolean down) {
		Comparator<Mon> c = k.order();
		if (down) c = c.reversed();
		if (k == Key.SKIN) c = Comparator.<Mon>comparingInt(m -> skin(m).isEmpty() ? 1 : 0).thenComparing(c);
		if (k == Key.FORM) c = Comparator.<Mon>comparingInt(m -> form(m).isEmpty() ? 1 : 0).thenComparing(c);
		return c;
	}

	/** 0 radiant, 1 shiny, 2 the rest. */
	public static int shinyRank(Mon m) {
		for (String a : m.aspects) if (a.toLowerCase(Locale.ROOT).contains("radiant")) return 0;
		for (String s : m.skins()) if (s.toLowerCase(Locale.ROOT).contains("radiant")) return 0;
		return m.shiny ? 1 : 2;
	}

	public int from, to;
	/** The orders in use, the first counts most (never empty). */
	public final List<Key> keys = new ArrayList<>(List.of(Key.NAME));
	/** The orders that go the other way (Z to A, high first ...). */
	public final java.util.EnumSet<Key> desc = java.util.EnumSet.noneOf(Key.class);
	public boolean closeGaps = true, groupBoxes;

	/** The order that counts most (its groups start new boxes). */
	public Key first() {
		return keys.isEmpty() ? Key.NAME : keys.get(0);
	}

	public boolean down(Key k) {
		return desc.contains(k);
	}

	/** 1 for the order that counts most, 2 for the next ...; 0 when {@code k} is not used. */
	public int rank(Key k) {
		return keys.indexOf(k) + 1;
	}

	/** Uses {@code k} as the last order, or stops using it (the last one in use stays). */
	public void toggle(Key k) {
		if (keys.contains(k)) {
			if (keys.size() > 1) keys.remove(k);
		} else keys.add(k);
	}

	/** Gives {@code k} the number {@code r} (1 counts most); the others close up behind it. */
	public void setRank(Key k, int r) {
		if (!keys.remove(k)) return;
		keys.add(Math.max(0, Math.min(keys.size(), r - 1)), k);
	}

	public void flip(Key k) {
		if (!desc.remove(k)) desc.add(k);
	}

	/** Only {@code k}, up or down (and the other directions as they were). */
	public void only(Key k, boolean down) {
		keys.clear();
		keys.add(k);
		if (down) desc.add(k);
		else desc.remove(k);
	}

	/** {@code k} as the next order, up or down. */
	public void then(Key k, boolean down) {
		if (!keys.contains(k)) keys.add(k);
		if (down) desc.add(k);
		else desc.remove(k);
	}

	/** "Skin, Shiny & Radiant, Name" */
	public String label() {
		StringBuilder b = new StringBuilder();
		for (Key k : keys) b.append(b.length() == 0 ? "" : ", ").append(k.label);
		return b.toString();
	}

	/** The result of planning: where each Pokemon goes, counts per box before and after. */
	public static final class Plan {
		public final Map<UUID, Pos> target = new LinkedHashMap<>();
		public final List<Pos> places = new ArrayList<>();
		public int[] now, after;
		public int pokemon, places0, moves;
		public String problem;
	}

	public Comparator<Mon> comparator() {
		Comparator<Mon> c = null;
		for (Key k : keys) c = c == null ? ordered(k, down(k)) : c.thenComparing(ordered(k, down(k)));
		if (c == null) c = ordered(Key.NAME, false);
		return c.thenComparing(m -> m.name.toLowerCase(Locale.ROOT)).thenComparing(m -> m.uuid.toString());
	}

	public Plan plan(GlassPc pc) {
		PcStore store = pc.store;
		Plan p = new Plan();
		int a = Math.max(0, Math.min(from, to)), b = Math.min(store.boxes() - 1, Math.max(from, to));
		int n = b - a + 1;
		p.now = new int[n];
		p.after = new int[n];
		List<Mon> mons = new ArrayList<>();
		List<Pos> occupied = new ArrayList<>();
		Map<UUID, Pos> at = new LinkedHashMap<>();
		for (int box = a; box <= b; box++) {
			int size = store.boxSize(box);
			for (int s = 0; s < size; s++) {
				Pos pos = new Pos(box, s);
				p.places.add(pos);
				Object o = store.at(pos);
				if (o == null) continue;
				Mon m = pc.monAt(pos);
				if (m == null || m.uuid == null) continue;
				mons.add(m);
				occupied.add(pos);
				at.put(m.uuid, pos);
				p.now[box - a]++;
			}
		}
		p.pokemon = mons.size();
		p.places0 = p.places.size();
		mons.sort(comparator());
		if (closeGaps || groupBoxes) {
			int box = a, slot = 0;
			String last = null;
			for (Mon m : mons) {
				String gr = groupBoxes && first().groups() ? first().group(m) : null;
				if (gr != null && last != null && !gr.equals(last) && slot > 0) { // a new group starts a new box
					box++;
					slot = 0;
				}
				last = gr;
				while (box <= b && slot >= store.boxSize(box)) {
					box++;
					slot = 0;
				}
				if (box > b) {
					p.problem = "Does not fit: one box per group needs more boxes than the range has";
					break;
				}
				p.target.put(m.uuid, new Pos(box, slot));
				p.after[box - a]++;
				slot++;
			}
		} else { // empty places stay where they are
			for (int i = 0; i < mons.size(); i++) {
				Pos t = occupied.get(i);
				p.target.put(mons.get(i).uuid, t);
				p.after[t.box() - a]++;
			}
		}
		for (Map.Entry<UUID, Pos> e : p.target.entrySet()) if (!e.getValue().equals(at.get(e.getKey()))) p.moves++;
		return p;
	}
}
