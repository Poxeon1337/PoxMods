package dev.pox.poxbattle.data;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;

/**
 * Daily challenge: every day one fixed opponent (one of the default trainers) and two random teams of Delta ranked
 * sets, from a seed made of the date. Everyone with the same data gets the same challenge on the same day. A win
 * continues the daily streak ({@link Records#daily}).
 */
public final class Daily {
	private Daily() {}

	public static long today() { return LocalDate.now().toEpochDay(); }

	private static long seed(long day) { return day * 0x9E3779B97F4A7C15L + 0x5EED; }

	/** Today's opponent (always a default trainer with a level, so it does not depend on the player's changes). */
	public static Trainers.Trainer trainer(long day) {
		List<Trainers.Trainer> pool = new ArrayList<>();
		for (Trainers.Trainer t : Trainers.DEFAULTS) if (t.kind == Trainers.Kind.TRAINER && t.level != null) pool.add(t);
		return pool.get((int) Math.floorMod(seed(day), (long) pool.size()));
	}

	public static boolean doneToday() { return Records.get().dailyDone == today(); }

	/** Today's two teams {yours, theirs}; built in the background. */
	public static CompletableFuture<List<List<TeamSet>>> teams(long day, Data d) {
		Random r = new Random(seed(day));
		long a = r.nextLong(), b = r.nextLong();
		Trainers.Trainer t = trainer(day);
		return TeamGen.build(a, Trainers.Kind.RANDOM, 80, Trainers.Level.HARD, Rules.RANKED, d, false)
			.thenCombine(TeamGen.build(b, Trainers.Kind.RANDOM, 80, t.level, Rules.RANKED, d, false), List::of);
	}
}
