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
 * Sorting a range of boxes (1.21.0, owner 2026-12-21): by name, National Dex, level, IV total, shiny / radiant, type,
 * size or marks, up or down, with a second key. The plan says where every Pokemon of the range goes; {@link MoveQueue}
 * carries it out with real moves. The party is never touched.
 */
public final class Sorter {
	public enum Key {
		NAME("Name", "A to Z, nickname or species"),
		DEX("National Dex", "Forms stay with their species"),
		LEVEL("Level", "Low to high"),
		IVS("IV total", "0 to 186, perfect ones together"),
		SHINY("Shiny & Radiant", "Radiant, shiny, then the rest"),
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
				case TYPE -> m.types.isEmpty() ? "" : m.types.get(0);
				case MARKS -> String.valueOf(Marks.rank(m.uuid));
				default -> null;
			};
		}

		public boolean groups() {
			return this == NAME || this == SHINY || this == TYPE || this == MARKS;
		}
	}

	static int dex(Mon m) {
		SpeciesList.Entry e = SpeciesList.get(m.speciesId.substring(m.speciesId.indexOf(':') + 1)); // "cobblemon:eevee"
		if (e == null) e = SpeciesList.get(m.speciesName);
		return e == null || e.dex() <= 0 ? 99999 : e.dex();
	}

	/** 0 radiant, 1 shiny, 2 the rest. */
	static int shinyRank(Mon m) {
		for (String a : m.aspects) if (a.toLowerCase(Locale.ROOT).contains("radiant")) return 0;
		for (String s : m.skins()) if (s.toLowerCase(Locale.ROOT).contains("radiant")) return 0;
		return m.shiny ? 1 : 2;
	}

	public int from, to;
	public Key key = Key.NAME, then = Key.LEVEL;
	public boolean down, thenDown = true, thenOn = true, closeGaps = true, groupBoxes;

	/** The result of planning: where each Pokemon goes, counts per box before and after. */
	public static final class Plan {
		public final Map<UUID, Pos> target = new LinkedHashMap<>();
		public final List<Pos> places = new ArrayList<>();
		public int[] now, after;
		public int pokemon, places0, moves;
		public String problem;
	}

	public Comparator<Mon> comparator() {
		Comparator<Mon> c = key.order();
		if (down) c = c.reversed();
		if (thenOn && then != key) {
			Comparator<Mon> t = then.order();
			if (thenDown) t = t.reversed();
			c = c.thenComparing(t);
		}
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
				String gr = groupBoxes && key.groups() ? key.group(m) : null;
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
