package dev.pox.poxmon.pc;

import dev.pox.poxmon.cobble.PcStore;
import dev.pox.poxmon.cobble.PcStore.Pos;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Real moves one after the other (1.21.0, owner 2026-12-21: sorting and team swaps really move the Pokemon on the server,
 * so Cobblemon's own PC shows the same). The plan says where each Pokemon has to end up; every step moves one Pokemon to
 * its place (a swap when the place is taken, so the other one moves along) and waits for the server's answer before the
 * next. A Pokemon that reached its place is never moved again (no two share a place), so it ends after at most as many
 * moves as there are Pokemon in the plan.
 * <p>
 * A move the server does not take is tried once more; then the queue pauses and says why. Stop leaves everything where it
 * is right now: nothing is lost, the Pokemon just stay half sorted.
 */
public final class MoveQueue {
	public final String title;
	final Map<UUID, Pos> plan = new LinkedHashMap<>();
	public final int total;
	public int done, moves;
	public boolean paused, finished, stopped;
	public String problem = "";
	public String now = "";
	private UUID tried;
	private int tries;
	private final long startedAt = System.currentTimeMillis();
	private long pausedFor, pausedAt;

	public MoveQueue(String title, Map<UUID, Pos> plan, PcStore store) {
		this.title = title;
		this.plan.putAll(plan);
		Map<UUID, Pos> where = store.where();
		int wrong = 0;
		for (Map.Entry<UUID, Pos> e : plan.entrySet()) if (where.containsKey(e.getKey()) && !e.getValue().equals(where.get(e.getKey()))) wrong++;
		total = wrong;
	}

	/** Seconds left, from the moves so far (about 0.2 s each before the first one). */
	public int secondsLeft() {
		int left = Math.max(0, total - done);
		double per = moves > 2 ? (System.currentTimeMillis() - startedAt - pausedFor) / 1000.0 / moves : 0.2;
		return (int) Math.ceil(left * per);
	}

	/** One step; called every tick and every frame while the PC is open (it waits for the server by itself). */
	public void step(GlassPc pc) {
		if (finished || stopped || paused) return;
		PcStore store = pc.store;
		if (store.busy()) return;
		Map<UUID, Pos> where = store.where();
		UUID next = null;
		int wrong = 0;
		for (Map.Entry<UUID, Pos> e : plan.entrySet()) {
			Pos at = where.get(e.getKey());
			if (at == null || at.equals(e.getValue())) continue; // gone meanwhile (released, traded) or in place
			wrong++;
			if (next == null) next = e.getKey();
		}
		done = Math.max(done, total - wrong);
		if (next == null) {
			finished = true;
			now = "";
			done = total;
			pc.say(title + ": done, " + moves + (moves == 1 ? " move" : " moves"), false);
			return;
		}
		Pos from = where.get(next), to = plan.get(next);
		if (next.equals(tried)) {
			if (++tries > 2) { // asked twice, still not there: the server does not take it
				pause("The server did not take " + nameOf(pc, from) + " → " + name(to) + ". Go on tries again.");
				tries = 0;
				tried = null;
				return;
			}
		} else {
			tried = next;
			tries = 1;
		}
		String why = store.blockReason(from, to);
		if (why != null) {
			pause(why);
			return;
		}
		now = nameOf(pc, from) + "  " + name(from) + " → " + name(to);
		if (store.move(from, to)) moves++;
	}

	private void pause(String why) {
		paused = true;
		pausedAt = System.currentTimeMillis();
		problem = why;
	}

	static String name(Pos p) {
		if (p == null) return "?";
		return p.party() ? "Party " + (p.slot() + 1) : "Box " + (p.box() + 1) + " / " + (p.slot() + 1);
	}

	static String nameOf(GlassPc pc, Pos p) {
		var m = pc.monAt(p);
		return m == null ? "?" : m.name;
	}

	public void togglePause() {
		if (paused) {
			paused = false;
			problem = "";
			pausedFor += System.currentTimeMillis() - pausedAt;
		} else pause("");
	}

	public void stop() {
		stopped = true;
	}

	public boolean running() {
		return !finished && !stopped;
	}
}
