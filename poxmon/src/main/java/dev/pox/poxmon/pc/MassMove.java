package dev.pox.poxmon.pc;

import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.PcStore;
import dev.pox.poxmon.cobble.PcStore.Pos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Mass move (1.33.0, owner 2027-01-02: "the PC needs a mass move option to move Pokemon from chosen boxes into other
 * boxes, best like the Sort button"): which Pokemon of the "from" boxes go to which free places of the "to" boxes. The
 * plan goes to the same {@link MoveQueue} as sorting, so the moves are real, one after the other, with Pause / Stop.
 */
public final class MassMove {
	/** Boxes (0-based) to take Pokemon from and to put them into; a box is only in one of them. */
	public final TreeSet<Integer> from = new TreeSet<>(), to = new TreeSet<>();
	/** Which Pokemon of the "from" boxes move. */
	public Which which = Which.ALL;
	/** Box by box: the n-th "from" box goes into the n-th "to" box, on the same places where they are free. */
	public boolean samePlaces;

	public enum Which {
		ALL("All", "every Pokemon of the boxes"),
		HITS("Search", "only the hits of the PC search"),
		SHINY("Shiny", "only shiny ones"),
		MARKED("Marked", "only those with one of your marks"),
		UNMARKED("No mark", "only those without a mark");

		public final String label, sub;

		Which(String label, String sub) {
			this.label = label;
			this.sub = sub;
		}
	}

	public static final class Plan {
		public final Map<UUID, Pos> target = new LinkedHashMap<>();
		/** Pokemon that would move (after "which") and how many of them fit. */
		public int wanted, moves, free;
		/** Per box (index = box): Pokemon now and after. */
		public int[] now, after;
		public String problem;
	}

	boolean takes(Mon m) {
		return switch (which) {
			case ALL -> true;
			case HITS -> PcSearch.active() && PcSearch.matches(m);
			case SHINY -> m.shiny;
			case MARKED -> !Marks.of(m.uuid).isEmpty();
			case UNMARKED -> Marks.of(m.uuid).isEmpty();
		};
	}

	public Plan plan(GlassPc pc) {
		PcStore store = pc.store;
		Plan p = new Plan();
		int n = store.boxes();
		p.now = new int[n];
		p.after = new int[n];
		from.removeIf(b -> b < 0 || b >= n);
		to.removeIf(b -> b < 0 || b >= n || from.contains(b));
		for (int b = 0; b < n; b++)
			for (int s = 0; s < store.boxSize(b); s++) if (store.at(new Pos(b, s)) != null) p.now[b]++;
		System.arraycopy(p.now, 0, p.after, 0, n);
		if (from.isEmpty() || to.isEmpty()) {
			p.problem = from.isEmpty() ? "Pick the boxes to take Pokemon from" : "Pick the boxes to put them into";
			return p;
		}
		if (which == Which.HITS && !PcSearch.active()) {
			p.problem = "Search for something in the PC first (the search box above the boxes)";
			return p;
		}
		// the Pokemon that move, box by box, place by place
		List<List<Mon>> perBox = new ArrayList<>();
		for (int b : from) {
			List<Mon> l = new ArrayList<>();
			for (int s = 0; s < store.boxSize(b); s++) {
				Pos pos = new Pos(b, s);
				if (store.at(pos) == null) continue;
				Mon m = pc.monAt(pos);
				if (m != null && m.uuid != null && takes(m)) l.add(m);
			}
			perBox.add(l);
			p.wanted += l.size();
		}
		// the free places of the "to" boxes
		List<Pos> free = new ArrayList<>();
		for (int b : to)
			for (int s = 0; s < store.boxSize(b); s++) if (store.at(new Pos(b, s)) == null) free.add(new Pos(b, s));
		p.free = free.size();
		java.util.Set<Pos> taken = new java.util.HashSet<>();
		Map<UUID, Pos> whereNow = store.where();
		if (samePlaces) {
			// box by box: the same place in the paired box, else its next free place; what is left goes to any free place
			List<Integer> tos = new ArrayList<>(to);
			List<Mon> rest = new ArrayList<>();
			int i = 0;
			for (List<Mon> l : perBox) {
				int tb = i < tos.size() ? tos.get(i) : -1;
				for (Mon m : l) {
					Pos where = whereNow.get(m.uuid);
					Pos same = tb < 0 || where == null ? null : new Pos(tb, where.slot());
					if (same != null && same.slot() < store.boxSize(tb) && store.at(same) == null && taken.add(same)) {
						p.target.put(m.uuid, same);
						continue;
					}
					Pos next = null;
					if (tb >= 0)
						for (int s = 0; s < store.boxSize(tb) && next == null; s++) {
							Pos q = new Pos(tb, s);
							if (store.at(q) == null && !taken.contains(q)) next = q;
						}
					if (next != null) {
						taken.add(next);
						p.target.put(m.uuid, next);
					} else rest.add(m);
				}
				i++;
			}
			for (Mon m : rest)
				for (Pos q : free)
					if (taken.add(q)) {
						p.target.put(m.uuid, q);
						break;
					}
		} else {
			int k = 0;
			for (List<Mon> l : perBox)
				for (Mon m : l) {
					if (k >= free.size()) break;
					p.target.put(m.uuid, free.get(k++));
				}
		}
		p.moves = p.target.size();
		for (Map.Entry<UUID, Pos> e : p.target.entrySet()) {
			Pos w = whereNow.get(e.getKey());
			if (w != null && w.box() >= 0 && w.box() < n) p.after[w.box()]--;
			p.after[e.getValue().box()]++;
		}
		if (p.wanted == 0) p.problem = which == Which.ALL ? "The chosen boxes are empty" : "No Pokemon there is " + which.sub.replace("only ", "");
		else if (p.free == 0) p.problem = "The target boxes have no free place";
		return p;
	}

	/** "box 5", "boxes 1 – 3", "boxes 1, 4, 7 – 9". */
	public static String boxes(java.util.SortedSet<Integer> set) {
		if (set.isEmpty()) return "no box";
		StringBuilder b = new StringBuilder(set.size() == 1 ? "box " : "boxes ");
		Integer start = null, last = null;
		for (int v : set) {
			if (start == null) start = last = v;
			else if (v == last + 1) last = v;
			else {
				b.append(range(start, last)).append(", ");
				start = last = v;
			}
		}
		b.append(range(start, last));
		return b.toString();
	}

	private static String range(int a, int b) {
		return a == b ? String.valueOf(a + 1) : b == a + 1 ? (a + 1) + ", " + (b + 1) : (a + 1) + " – " + (b + 1);
	}
}
