package dev.pox.poxbattle.battle;

import dev.pox.poxbattle.data.Records;

import java.util.*;

/**
 * Coach summary: the coach review of the last battles put together - which kind of mistake comes back most, which
 * Pokemon stayed on the bench, which one would often have been the better switch. One at a time, in the background.
 */
public final class CoachSummary {
	public static final int BATTLES = 10;
	public static final String[] KINDS = {"Stayed in and got knocked out", "Stayed in and took a big hit", "Missed a knock-out", "Used a much weaker move",
		"Knock-outs with the right move", "Good switches"};

	public volatile boolean running = true;
	public volatile int done, total;
	/** Per kind: how often it happened, and in how many battles. */
	public final int[] count = new int[KINDS.length], battles = new int[KINDS.length];
	public final Map<String, Integer> neverUsed = new TreeMap<>(), betterSwitch = new TreeMap<>();
	public int won, lost;

	private static CompletableSummary current;
	private record CompletableSummary(CoachSummary s) {}

	public static synchronized CoachSummary current() { return current == null ? null : current.s(); }

	static int kindOf(Coach.Tip t) {
		String x = t.title();
		if (x.startsWith("You stayed in")) return t.kind() == Coach.Kind.BIG ? 0 : 1;
		if (x.contains("would have knocked out")) return 2;
		if (x.startsWith("A much stronger move")) return 3;
		if (x.startsWith("Good switch")) return 5;
		if (t.kind() == Coach.Kind.GOOD) return 4;
		return -1;
	}

	public static synchronized CoachSummary start() {
		if (current != null && current.s().running) return current.s();
		CoachSummary s = new CoachSummary();
		current = new CompletableSummary(s);
		List<Records.Replay> reps = Records.replays();
		List<Records.Replay> use = reps.subList(0, Math.min(BATTLES, reps.size()));
		s.total = use.size();
		s.next(use, 0);
		return s;
	}

	private void next(List<Records.Replay> reps, int i) {
		if (i >= reps.size()) { running = false; return; }
		Records.Replay r = reps.get(i);
		try {
			new Coach(Records.load(r.file())).run(p -> {}).whenComplete((rep, err) -> {
				if (rep != null) synchronized (this) {
					if (r.result().startsWith("Won")) won++; else if (r.result().startsWith("Lost")) lost++;
					boolean[] seen = new boolean[KINDS.length];
					for (Coach.Tip t : rep.tips) { int k = kindOf(t); if (k >= 0) { count[k]++; seen[k] = true; } }
					for (int k = 0; k < KINDS.length; k++) if (seen[k]) battles[k]++;
					for (String n : rep.neverUsed) neverUsed.merge(n, 1, Integer::sum);
					rep.betterSwitch.forEach((n, c) -> betterSwitch.merge(n, c, Integer::sum));
				}
				done = i + 1;
				next(reps, i + 1);
			});
		} catch (Exception e) {
			done = i + 1;
			next(reps, i + 1);
		}
	}
}
