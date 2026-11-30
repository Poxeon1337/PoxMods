package dev.pox.poxbattle.battle;

import dev.pox.poxbattle.data.Records;
import dev.pox.poxbattle.data.Trainers;

import java.util.*;

/**
 * Several battles in a row: Best of 3 against one opponent, or the gauntlet (every named trainer from the easiest to
 * the hardest; one loss ends the run).
 */
public final class Series {
	public enum Mode { BO3, GAUNTLET }

	public final Mode mode;
	public int wins, losses;
	/** Gauntlet: the trainers in order and the one being played. */
	public final List<Trainers.Trainer> queue;
	public int index;
	private boolean counted, notified;
	/** Called once when the series is over (tournament matches). */
	public java.util.function.Consumer<Series> onOver;
	/** Shown instead of "Best of 3" (e.g. "Tournament semi final"). */
	public String title;

	private Series(Mode mode, List<Trainers.Trainer> queue) { this.mode = mode; this.queue = queue; }

	public static Series bestOf3() { return new Series(Mode.BO3, List.of()); }

	public static Series gauntlet() {
		List<Trainers.Trainer> q = new ArrayList<>();
		for (Trainers.Trainer t : Trainers.all()) if (t.kind == Trainers.Kind.TRAINER && t.level != null) q.add(t);
		q.sort(Comparator.comparingInt(t -> t.level.ordinal()));   // stable: the list order inside one difficulty
		return new Series(Mode.GAUNTLET, q);
	}

	public Trainers.Trainer current() { return queue.isEmpty() ? null : queue.get(Math.min(index, queue.size() - 1)); }

	/** Counts a finished game (score 1 win, 0.5 tie, 0 loss). */
	public void result(double score) {
		if (score >= 1) wins++;
		else if (score <= 0 || mode == Mode.GAUNTLET) losses++;   // a tie ends a gauntlet run too
		if (over() && mode == Mode.GAUNTLET && !counted) { counted = true; Records.gauntlet(wins, cleared()); }
		if (over() && onOver != null && !notified) { notified = true; onOver.accept(this); }
	}

	public boolean cleared() { return mode == Mode.GAUNTLET && losses == 0 && wins >= queue.size(); }

	public boolean over() {
		return mode == Mode.BO3 ? wins >= 2 || losses >= 2 : losses > 0 || wins >= queue.size();
	}

	/** Gauntlet: the next trainer after a win (null when the run is over). */
	public Trainers.Trainer next() {
		if (mode != Mode.GAUNTLET || over()) return null;
		index = wins;
		return current();
	}

	/** Short text for the battle screen ("Best of 3 · 1 - 0", "Gauntlet 3 / 7"). */
	public String label() {
		if (mode == Mode.BO3) return (title == null ? "Best of 3" : title) + " · " + wins + " - " + losses;
		return "Gauntlet · trainer " + Math.min(index + 1, queue.size()) + " / " + queue.size();
	}

	public String endText() {
		if (mode == Mode.BO3) return wins >= 2 ? "You won the series " + wins + " - " + losses : losses >= 2 ? "Series lost " + wins + " - " + losses : "Series " + wins + " - " + losses;
		if (cleared()) return "Gauntlet cleared: all " + queue.size() + " trainers beaten!";
		if (losses > 0) return "Gauntlet over: " + wins + " of " + queue.size() + " trainers beaten";
		return wins + " of " + queue.size() + " trainers beaten";
	}
}
