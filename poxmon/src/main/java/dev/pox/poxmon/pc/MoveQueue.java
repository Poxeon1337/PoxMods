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
 * Moves the server does not take are tried again; after three rounds without progress the queue pauses and says why. Stop leaves everything where it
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

	/** Moves sent and not seen yet: where each Pokemon should be once the server took them. */
	private final Map<UUID, Pos> expected = new java.util.HashMap<>();
	private long sentAt;
	private int lastWrong = -1, stuck;
	private long unsettledSince;

	/**
	 * One step; called every tick and every frame while the PC is open. Sends up to {@link dev.pox.poxmon.Config#sortBatch}
	 * moves at once (1.24.1, owner: "faster, or a setting"), each built on where the earlier ones put the Pokemon, then
	 * waits until the client sees them all (or 1.5 s and a bit). The server checks the ids of both Pokemon of every move,
	 * so a move built on a wrong guess is refused, never done to another one; the next round starts from what is really
	 * there. Party moves go alone (the last party Pokemon may not leave).
	 */
	public void step(GlassPc pc) {
		if (finished || stopped || paused) return;
		PcStore store = pc.store;
		if (store.busy()) return;
		Map<UUID, Pos> where = store.where();
		if (!expected.isEmpty()) {
			boolean arrived = true;
			for (Map.Entry<UUID, Pos> e : expected.entrySet()) if (!e.getValue().equals(where.get(e.getKey()))) {
				arrived = false;
				break;
			}
			if (!arrived && System.currentTimeMillis() - sentAt < 1500 + 50L * expected.size()) return;
			expected.clear();
		}
		// half way through the server's answers the client may show a Pokemon twice, or not at all: wait for a clean state
		// (a Pokemon that stays missing for 2 s is taken as gone: released or traded meanwhile)
		int missing = 0;
		for (UUID u : plan.keySet()) if (!where.containsKey(u)) missing++;
		long t = System.currentTimeMillis();
		if (missing > 0 || store.whereDoubles > 0) {
			if (unsettledSince == 0) unsettledSince = t;
			if (t - unsettledSince < 2000) return;
		} else unsettledSince = 0;
		java.util.List<UUID> wrong = new java.util.ArrayList<>();
		for (Map.Entry<UUID, Pos> e : plan.entrySet()) {
			Pos at = where.get(e.getKey());
			if (at != null && !at.equals(e.getValue())) wrong.add(e.getKey()); // gone meanwhile (released, traded): left out
		}
		done = Math.max(done, total - wrong.size());
		if (wrong.isEmpty()) {
			finished = true;
			now = "";
			done = total;
			pc.say(title + ": done, " + moves + (moves == 1 ? " move" : " moves"), false);
			return;
		}
		if (lastWrong >= 0 && wrong.size() >= lastWrong) { // a round without progress
			if (++stuck >= 3) {
				stuck = 0;
				lastWrong = -1;
				UUID u = wrong.get(0);
				pause("The server did not take " + nameOf(pc, where.get(u)) + " → " + name(plan.get(u)) + ". Go on tries again.");
				return;
			}
		} else stuck = 0;
		lastWrong = wrong.size();
		// where everything is after the moves of this round
		Map<Pos, UUID> at = new java.util.HashMap<>();
		for (Map.Entry<UUID, Pos> e : where.entrySet()) at.put(e.getValue(), e.getKey());
		Map<UUID, Pos> loc = new java.util.HashMap<>(where);
		int batch = Math.max(1, dev.pox.poxmon.Config.get().sortBatch()), sent = 0;
		for (UUID u : wrong) {
			if (sent >= batch) break;
			Pos from = loc.get(u), to = plan.get(u);
			if (from == null || from.equals(to)) continue; // put in place by a swap of this round
			boolean party = from.party() || to.party();
			if (party && sent > 0) break; // party moves go alone
			if (party) {
				String why = store.blockReason(from, to);
				if (why != null) {
					pause(why);
					return;
				}
			}
			UUID other = at.get(to);
			if (sent == 0) now = nameOf(pc, from) + "  " + name(from) + " → " + name(to) + (batch > 1 ? "  (+" + (Math.min(batch, wrong.size()) - 1) + ")" : "");
			if (!store.sendMove(from, to, u, other)) break;
			at.put(to, u);
			if (other != null) {
				at.put(from, other);
				loc.put(other, from);
				expected.put(other, from);
			} else at.remove(from);
			loc.put(u, to);
			expected.put(u, to);
			moves++;
			sent++;
			if (party) break;
		}
		if (sent == 0) {
			pause("Nothing could be sent. Go on tries again.");
			return;
		}
		sentAt = System.currentTimeMillis();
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
			stuck = 0;
			lastWrong = -1;
			expected.clear();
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
