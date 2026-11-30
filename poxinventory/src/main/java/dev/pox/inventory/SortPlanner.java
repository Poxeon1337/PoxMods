package dev.pox.inventory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Plans an inventory sort as a list of plain left clicks (PICKUP) and simulates them exactly like
 * the server does: pick up, place, merge (same type) or swap (different type).
 * Pure Java, no Minecraft classes, so it can be tested on its own.
 */
public final class SortPlanner {
	/** One click on a cell and the content the cell must have afterwards. */
	public record Step(int cell, int expType, int expCount) {}

	private final int n;
	private final int[] type, count, max;
	private int curType = -1, curCount;
	private final List<Step> steps = new ArrayList<>();

	/**
	 * @param types   type id per cell (-1 = empty); equal ids stack together
	 * @param counts  item count per cell
	 * @param maxByType max stack size per type id
	 */
	private SortPlanner(int[] types, int[] counts, int[] maxByType) {
		this.n = types.length;
		this.type = types.clone();
		this.count = counts.clone();
		this.max = maxByType;
	}

	/**
	 * @param rank sort position per type id (lower first)
	 * @return the clicks, in order. Empty if nothing has to move.
	 */
	public static List<Step> plan(int[] types, int[] counts, int[] maxByType, int[] rank) {
		SortPlanner p = new SortPlanner(types, counts, maxByType);
		p.merge();
		p.arrange(rank);
		p.finishCursor();
		return p.steps;
	}

	/** Final state after applying the plan (for tests). */
	public static int[][] simulate(int[] types, int[] counts, int[] maxByType, List<Step> steps) {
		SortPlanner p = new SortPlanner(types, counts, maxByType);
		for (Step s : steps) p.click(s.cell);
		return new int[][] {p.type, p.count, {p.curType, p.curCount}};
	}

	// ------------------------------------------------------------------ simulation

	private void click(int c) {
		if (curType < 0) {
			if (type[c] < 0) return;
			curType = type[c];
			curCount = count[c];
			type[c] = -1;
			count[c] = 0;
		} else if (type[c] < 0) {
			type[c] = curType;
			count[c] = curCount;
			curType = -1;
			curCount = 0;
		} else if (type[c] == curType) {
			int move = Math.min(curCount, max[curType] - count[c]);
			if (move <= 0) return;
			count[c] += move;
			curCount -= move;
			if (curCount == 0) curType = -1;
		} else {
			int t = type[c], k = count[c];
			type[c] = curType;
			count[c] = curCount;
			curType = t;
			curCount = k;
		}
		steps.add(new Step(c, type[c], count[c]));
	}

	// ------------------------------------------------------------------ phase 1: merge partial stacks

	private void merge() {
		int types = max.length;
		for (int t = 0; t < types; t++) {
			for (int guard = 0; guard < 200; guard++) {
				List<Integer> partial = new ArrayList<>();
				for (int c = 0; c < n; c++) if (type[c] == t && count[c] < max[t]) partial.add(c);
				if (partial.size() < 2) break;
				int j = partial.get(partial.size() - 1);
				click(j);
				for (int i : partial) {
					if (i == j || curType < 0) continue;
					click(i);
				}
				if (curType >= 0) click(j);
			}
		}
	}

	// ------------------------------------------------------------------ phase 2: put every stack at its place

	private int[] desType, desCount;

	private void arrange(int[] rank) {
		List<int[]> stacks = new ArrayList<>();
		for (int c = 0; c < n; c++) if (type[c] >= 0) stacks.add(new int[] {type[c], count[c]});
		stacks.sort(Comparator.<int[]>comparingInt(s -> rank[s[0]]).thenComparingInt(s -> s[0]).thenComparingInt(s -> -s[1]));
		desType = new int[n];
		desCount = new int[n];
		Arrays.fill(desType, -1);
		for (int k = 0; k < stacks.size(); k++) {
			desType[k] = stacks.get(k)[0];
			desCount[k] = stacks.get(k)[1];
		}

		for (int p = 0; p < n; p++) {
			for (int guard = 0; guard < 4 * n + 8 && type[p] != desType[p]; guard++) {
				if (type[p] >= 0) {
					click(p);
				} else {
					int q = -1;
					for (int c = 0; c < n; c++) {
						if (type[c] == desType[p] && type[c] != desType[c]) { q = c; break; }
					}
					if (q < 0) break; // should not happen
					click(q);
				}
				for (int inner = 0; inner < 4 * n + 8 && curType >= 0; inner++) {
					int t = -1;
					for (int c = 0; c < n; c++) {
						if (desType[c] == curType && type[c] != curType) { t = c; break; }
					}
					if (t < 0) break;
					click(t);
				}
			}
		}

		// phase 3: within a type the partial stack goes last
		for (int t = 0; t < max.length; t++) {
			int last = -1, partialAt = -1;
			for (int c = 0; c < n; c++) {
				if (desType[c] != t) continue;
				last = c;
				if (type[c] == t && count[c] < max[t]) partialAt = c;
			}
			if (last < 0 || partialAt < 0 || partialAt == last) continue;
			if (count[last] != max[t]) continue;
			click(last);       // pick up the full stack
			click(partialAt);  // fill the partial one, the rest stays on the cursor
			click(last);       // put the rest back at the end
		}
	}

	private void finishCursor() {
		if (curType < 0) return;
		for (int c = 0; c < n; c++) {
			if (type[c] < 0) {
				click(c);
				return;
			}
		}
	}

	/** Desired layout after {@link #plan}; used by tests. */
	public static int[][] desired(int[] types, int[] counts, int[] maxByType, int[] rank) {
		SortPlanner p = new SortPlanner(types, counts, maxByType);
		p.merge();
		p.arrange(rank);
		return new int[][] {p.desType, p.desCount};
	}
}
