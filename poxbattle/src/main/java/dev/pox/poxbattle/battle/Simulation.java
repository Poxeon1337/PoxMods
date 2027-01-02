package dev.pox.poxbattle.battle;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pox.poxbattle.PoxBattle;
import dev.pox.poxbattle.data.Rules;
import dev.pox.poxbattle.data.TeamSet;
import dev.pox.poxbattle.engine.Engine;

import java.util.*;

/**
 * Many battles of one team against another, played by the program (both sides with the same quick rule, or both
 * with mind games: guessing the other side's move or switch; both see everything): how often your team wins, which of your Pokemon faints first, how often each move is used. One step
 * per engine task, so the rest of PoxBattle stays usable while it runs. One simulation at a time; it goes on when its
 * window is closed.
 */
public final class Simulation {
	public final String myName, theirName;
	public final List<TeamSet> mine, theirs;
	public final Rules rules;
	public final int total;
	/** Both sides play mind games (slower, closer to a real player). */
	public final boolean mind;
	/** Your Pokemon that leads (1-6), 0 = the first of the team. */
	public final int lead;
	public volatile int done, wins, losses, ties, turnsSum;
	public final Map<String, Integer> firstFaint = new LinkedHashMap<>(), fainted = new LinkedHashMap<>(), moveUse = new LinkedHashMap<>();
	public volatile boolean running, stopped;
	public volatile String error = "";
	public final long started = System.currentTimeMillis();
	public volatile long finished;
	private volatile String battle = "";

	private static Simulation current;
	private Runnable onEnd;

	/** One simulation after the other against several teams (the ranked styles). */
	public static final class Suite {
		public final String myName;
		public final List<String> names = new ArrayList<>();
		public final List<Simulation> runs = Collections.synchronizedList(new ArrayList<>());
		public volatile boolean running = true, stopped;
		/** What the runs are, after the team's name ("against the ranked styles" when empty). */
		public volatile String title = "";
		private Suite(String myName) { this.myName = myName; }
		public void stop() { stopped = true; Simulation c = current(); if (c != null) c.stop(); }
	}
	private static Suite suite;

	public static synchronized Suite suite() { return suite; }

	public static synchronized Suite startSuite(String myName, List<TeamSet> mine, List<String> names, List<List<TeamSet>> teams, Rules rules, int each) {
		return startSuite(myName, mine, names, teams, null, rules, each, false);
	}

	/** leads: your leading Pokemon per run (null = always the first). */
	public static synchronized Suite startSuite(String myName, List<TeamSet> mine, List<String> names, List<List<TeamSet>> teams, List<Integer> leads, Rules rules, int each, boolean mind) {
		if (suite != null && suite.running) suite.stop();
		Suite s = new Suite(myName);
		s.names.addAll(names);
		suite = s;
		nextOf(s, mine, teams, leads, rules, each, mind, 0);
		return s;
	}

	/** Every Pokemon of your team leads once, against the same team. */
	public static synchronized Suite startLeads(String myName, List<TeamSet> mine, String theirName, List<TeamSet> theirs, Rules rules, int each, boolean mind) {
		List<String> names = new ArrayList<>();
		List<List<TeamSet>> teams = new ArrayList<>();
		List<Integer> leads = new ArrayList<>();
		for (int i = 0; i < mine.size(); i++) { names.add("Lead: " + mine.get(i).species); teams.add(theirs); leads.add(i + 1); }
		Suite s = startSuite(myName, mine, names, teams, leads, rules, each, mind);
		s.title = "leads against " + theirName;
		return s;
	}

	private static void nextOf(Suite s, List<TeamSet> mine, List<List<TeamSet>> teams, List<Integer> leads, Rules rules, int each, boolean mind, int i) {
		if (s.stopped || i >= teams.size()) { s.running = false; return; }
		Simulation sim;
		synchronized (Simulation.class) {
			if (current != null && current.running) current.stop();
			sim = new Simulation(s.myName, mine, s.names.get(i), teams.get(i), rules, each, mind, leads == null ? 0 : leads.get(i));
			current = sim;
		}
		sim.onEnd = () -> nextOf(s, mine, teams, leads, rules, each, mind, i + 1);
		s.runs.add(sim);
		sim.next();
	}

	public static synchronized Simulation current() { return current; }

	public static synchronized Simulation start(String myName, List<TeamSet> mine, String theirName, List<TeamSet> theirs, Rules rules, int total) {
		return start(myName, mine, theirName, theirs, rules, total, false);
	}

	public static synchronized Simulation start(String myName, List<TeamSet> mine, String theirName, List<TeamSet> theirs, Rules rules, int total, boolean mind) {
		if (suite != null && suite.running) suite.stop();
		suite = null;
		if (current != null && current.running) current.stop();
		current = new Simulation(myName, mine, theirName, theirs, rules, total, mind, 0);
		current.next();
		return current;
	}

	private Simulation(String myName, List<TeamSet> mine, String theirName, List<TeamSet> theirs, Rules rules, int total, boolean mind, int lead) {
		this.myName = myName; this.theirName = theirName; this.mine = mine; this.theirs = theirs; this.rules = rules; this.total = total;
		this.mind = mind; this.lead = lead;
		this.running = true;
	}

	public void stop() { stopped = true; }

	private void end() {
		running = false;
		finished = System.currentTimeMillis();
		if (onEnd != null) onEnd.run();
	}

	private void next() {
		if (stopped || done >= total) { end(); return; }
		Engine.get().aiCall("simStart", rules.name, TeamSet.forEngine(mine), TeamSet.forEngine(theirs), "{\"mind\":" + mind + ",\"lead\":" + lead + "}")
			.thenAccept(id -> { battle = id; step(); })
			.exceptionally(t -> { fail(t); return null; });
	}

	private void step() {
		if (stopped) { Engine.get().aiCall("simStop", battle); end(); return; }
		Engine.get().aiCall("simTurn", battle).thenAccept(res -> {
			if (res.isEmpty()) { step(); return; }
			record(JsonParser.parseString(res).getAsJsonObject());
			next();
		}).exceptionally(t -> { fail(t); return null; });
	}

	private void fail(Throwable t) {
		error = String.valueOf(t.getCause() != null ? t.getCause().getMessage() : t.getMessage());
		PoxBattle.LOG.warn("PoxBattle: simulation failed ({})", error);
		end();
	}

	private synchronized void record(JsonObject r) {
		String w = r.get("winner").getAsString();
		if (w.equals("p1")) wins++; else if (w.equals("p2")) losses++; else ties++;
		turnsSum += r.get("turns").getAsInt();
		String first = r.get("first").getAsString();
		if (!first.isEmpty()) firstFaint.merge(first, 1, Integer::sum);
		for (JsonElement e : r.getAsJsonArray("fainted")) fainted.merge(e.getAsString(), 1, Integer::sum);
		for (Map.Entry<String, JsonElement> e : r.getAsJsonObject("moves").entrySet()) moveUse.merge(e.getKey(), e.getValue().getAsInt(), Integer::sum);
		done++;
	}

	/** Seconds left, guessed from the battles done; -1 when unknown. */
	public int secondsLeft() {
		if (done == 0 || !running) return -1;
		long per = (System.currentTimeMillis() - started) / done;
		return (int) (per * (total - done) / 1000);
	}

	/** Moves of your sets that were never used ("Species: Move"). */
	public synchronized List<String> unusedMoves() {
		List<String> out = new ArrayList<>();
		if (done == 0) return out;
		for (TeamSet s : mine) for (String m : s.moves)
			if (!m.isEmpty() && moveUse.keySet().stream().noneMatch(k -> k.endsWith("|" + m) && sameMon(k.substring(0, k.indexOf('|')), s.species))) out.add(s.species + ": " + m);
		return out;
	}

	private static boolean sameMon(String a, String b) {
		String x = dev.pox.poxbattle.data.Data.toId(a), y = dev.pox.poxbattle.data.Data.toId(b);
		return x.startsWith(y) || y.startsWith(x);   // Mega forms count to their Pokemon
	}
}
