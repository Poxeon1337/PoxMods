package dev.pox.poxbattle.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pox.poxbattle.PoxBattle;
import dev.pox.poxbattle.engine.Engine;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Scenario training: a late position (2 - 3 Pokemon left on each side) taken from a battle the program played out,
 * which the player takes over. Every scenario can be won, and that is checked, not hoped: the opponent of a scenario
 * always answers by the same fixed rule and the dice are fixed, so the same choices always give the same battle; the
 * position is only kept after a line of choices was found that wins it. That line is saved as the solution.
 * Kept in config/poxbattle/scenarios (the newest {@link #KEEP}).
 */
public final class Scenarios {
	public static final int KEEP = 12;
	public static final String RIVAL = "Rival";

	public record Scenario(Path file, String rules, String mine, String theirs, String p1, String seed, String snap, List<String> line, List<String> choices,
	                       int adv, List<String> left1, List<String> left2, boolean solved, long time, String p2, boolean proven) {
		public String title() { return left1.size() + " against " + left2.size() + " · " + (adv > 70 ? "you are ahead" : adv < -10 ? "you are behind" : "even") + (proven ? "" : " · from a replay"); }
	}

	private static Path dir() { return PoxBattle.dir().resolve("scenarios"); }

	public static List<Scenario> all() {
		List<Scenario> out = new ArrayList<>();
		try {
			if (!Files.isDirectory(dir())) return out;
			try (var files = Files.list(dir())) {
				for (Path f : files.filter(p -> p.toString().endsWith(".json")).toList()) {
					try { out.add(read(f)); } catch (Exception e) { PoxBattle.LOG.warn("PoxBattle: unreadable scenario {}", f.getFileName()); }
				}
			}
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: could not list the scenarios", e);
		}
		out.sort(Comparator.comparingLong((Scenario s) -> -s.time()));
		return out;
	}

	private static List<String> strings(JsonArray a) {
		List<String> l = new ArrayList<>();
		for (JsonElement e : a) l.add(e.getAsString());
		return l;
	}

	private static Scenario read(Path f) throws Exception {
		JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
		return new Scenario(f, o.get("rules").getAsString(), o.get("mine").getAsString(), o.get("theirs").getAsString(), o.get("p1").getAsString(),
			o.get("seed").getAsString(), o.get("snap").getAsString(), strings(o.getAsJsonArray("line")), strings(o.getAsJsonArray("choices")), o.get("adv").getAsInt(),
			strings(o.getAsJsonArray("left1")), strings(o.getAsJsonArray("left2")), o.get("solved").getAsBoolean(), o.get("time").getAsLong(),
			o.has("p2") ? o.get("p2").getAsString() : RIVAL, !o.has("proven") || o.get("proven").getAsBoolean());
	}

	private static void write(Scenario s) throws Exception {
		JsonObject o = new JsonObject();
		o.addProperty("rules", s.rules()); o.addProperty("mine", s.mine()); o.addProperty("theirs", s.theirs()); o.addProperty("p1", s.p1());
		o.addProperty("seed", s.seed()); o.addProperty("snap", s.snap()); o.addProperty("adv", s.adv()); o.addProperty("solved", s.solved()); o.addProperty("time", s.time());
		o.addProperty("p2", s.p2()); o.addProperty("proven", s.proven());
		JsonArray l = new JsonArray(); s.line().forEach(l::add); o.add("line", l);
		JsonArray c = new JsonArray(); s.choices().forEach(c::add); o.add("choices", c);
		JsonArray a = new JsonArray(); s.left1().forEach(a::add); o.add("left1", a);
		JsonArray b = new JsonArray(); s.left2().forEach(b::add); o.add("left2", b);
		Files.createDirectories(dir());
		Files.writeString(s.file(), o.toString());
	}

	public static void solved(Scenario s) {
		if (s.solved()) return;
		try {
			write(new Scenario(s.file(), s.rules(), s.mine(), s.theirs(), s.p1(), s.seed(), s.snap(), s.line(), s.choices(), s.adv(), s.left1(), s.left2(), true, s.time(), s.p2(), s.proven()));
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: could not save the scenario", e);
		}
	}

	public static void delete(Scenario s) {
		try { Files.deleteIfExists(s.file()); } catch (Exception ignored) {}
	}

	// --- finding a new one -----------------------------------------------------------------------------------------

	/** A running search; one at a time. */
	public static final class Job {
		public volatile String status = "Building the teams...";
		public volatile boolean running = true, stop;
		public volatile Scenario result;
		public volatile String error = "";
		private List<TeamSet> mine, theirs;
		private final Rules rules;
		private final String p1;
		private int attempt;
		/** Positions checked so far. */
		public volatile int checked;
		private String battle = "";

		private int lo = -30, hi = 220, maxLine;
		private String p2 = RIVAL;
		private boolean fromReplay;

		private Job(Rules rules, String p1) { this.rules = rules; this.p1 = p1; }

		private void fail(String why) { error = why; running = false; }

		private void attempt() {
			if (stop) { running = false; return; }
			if (++attempt > (lo < -30 || maxLine > 0 ? 24 : 14)) { fail("No position found that can be won for sure - try again or use other teams"); return; }
			status = "Playing a battle out to a late position... (try " + attempt + ")";
			Engine.get().aiCall("scenStart", rules.name, TeamSet.forEngine(mine), TeamSet.forEngine(theirs), p1, RIVAL)
				.thenAccept(id -> { battle = id; turn(); }).exceptionally(t -> { fail(String.valueOf(t.getMessage())); return null; });
		}

		private void turn() {
			if (stop) { Engine.get().aiCall("scenStop", battle); running = false; return; }
			Engine.get().aiCall("scenTurn", battle, lo, hi).thenAccept(r -> {
				if (r.isEmpty()) { turn(); return; }
				if (r.equals("ended")) { attempt(); return; }
				long s = new Random().nextLong();
				String seed = (s & 0xFFFF) + "," + ((s >> 16) & 0xFFFF) + "," + ((s >> 32) & 0xFFFF) + "," + ((s >> 48) & 0xFFFF);
				begin(seed);
			}).exceptionally(t -> { fail(String.valueOf(t.getMessage())); return null; });
		}

		private void begin(String seed) {
			{
				Engine.get().aiCall("scenBegin", battle, seed).thenAccept(adv -> {
					checked++;
					status = "Checking that a position can be won... (" + checked + ")";
					verify();
				}).exceptionally(t -> { fail(String.valueOf(t.getMessage())); return null; });
			}
		}

		private void verify() {
			if (stop) { Engine.get().aiCall("scenStop", battle); running = false; return; }
			Engine.get().aiCall("scenVerify", battle, maxLine).thenAccept(r -> {
				if (r.isEmpty()) { verify(); return; }
				if (!r.equals("no")) { save(r, true); return; }
				if (!fromReplay) { status = "Playing on to another position..."; turn(); return; }
				// a replay position is kept either way (the owner: without the guarantee unless a solution is found)
				Engine.get().aiCall("scenKeep", battle).thenAccept(k -> save(k, false)).exceptionally(t -> { fail(String.valueOf(t.getMessage())); return null; });
			}).exceptionally(t -> { fail(String.valueOf(t.getMessage())); return null; });
		}

		private void save(String r, boolean proven) {
			try {
				JsonObject o = JsonParser.parseString(r).getAsJsonObject();
				List<String> line = new ArrayList<>(), choices = new ArrayList<>();
				for (JsonElement e : o.getAsJsonArray("line")) { JsonObject l = e.getAsJsonObject(); choices.add(l.get("choice").getAsString()); line.add("Turn " + l.get("turn").getAsInt() + ": " + l.get("text").getAsString()); }
				JsonArray names = o.getAsJsonArray("names");
				long now = System.currentTimeMillis();
				Scenario sc = new Scenario(dir().resolve(now + ".json"), rules.name, TeamSet.format(mine), TeamSet.format(theirs), p1, o.get("seed").getAsString(),
					o.get("snap").getAsString(), line, choices, o.get("adv").getAsInt(), strings(names.get(0).getAsJsonArray()), strings(names.get(1).getAsJsonArray()), false, now, p2, proven);
				write(sc);
				List<Scenario> all = all();
				for (int i = KEEP; i < all.size(); i++) delete(all.get(i));
				result = sc;
				running = false;
			} catch (Exception e) {
				fail("Could not save the scenario: " + e.getMessage());
			}
		}
	}

	private static Job job;

	public static synchronized Job job() { return job; }

	/** Starts the search (mine = null: a random ranked team for the player as well). */
	public static synchronized Job find(List<TeamSet> mine, Rules rules, String playerName, Data d) { return find(mine, rules, playerName, d, 0, 0); }

	/** A position of a saved battle (replay with dice and choices) as a scenario: picks = the choices up to the step. */
	public static synchronized Job fromReplay(Rules rules, String mine, String theirs, String p1, String p2, String seed, String picksJson) {
		if (job != null && job.running) job.stop = true;
		Job j = new Job(rules, p1);
		job = j;
		j.fromReplay = true;
		j.p2 = p2;
		j.mine = TeamSet.parse(mine);
		j.theirs = TeamSet.parse(theirs);
		j.status = "Playing the battle again up to this step...";
		Engine.get().aiCall("scenFromReplay", rules.name, TeamSet.forEngine(j.mine), TeamSet.forEngine(j.theirs), p1, p2, seed, picksJson).thenAccept(id -> {
			if (id.isEmpty()) { j.fail("This step cannot be a scenario (the battle is over there, or you have no move to choose)"); return; }
			j.battle = id;
			long s = new Random().nextLong();
			j.begin((s & 0xFFFF) + "," + ((s >> 16) & 0xFFFF) + "," + ((s >> 32) & 0xFFFF) + "," + ((s >> 48) & 0xFFFF));
		}).exceptionally(t -> { j.fail(String.valueOf(t.getMessage())); return null; });
		return j;
	}

	/** situation: 0 any, 1 ahead, 2 even, 3 behind; maxLine: longest solution allowed (0 = any). */
	public static synchronized Job find(List<TeamSet> mine, Rules rules, String playerName, Data d, int situation, int maxLine) {
		if (job != null && job.running) job.stop = true;
		Job j = new Job(rules, playerName);
		int[][] ranges = {{-30, 220}, {70, 220}, {-10, 70}, {-90, -10}};
		j.lo = ranges[situation][0]; j.hi = ranges[situation][1];
		j.maxLine = maxLine;
		job = j;
		Random rnd = new Random();
		CompletableFuture<List<TeamSet>> my = mine != null ? CompletableFuture.completedFuture(mine)
			: TeamGen.build(rnd.nextLong(), Trainers.Kind.RANDOM, 40, Trainers.Level.HARD, rules, d, true);
		my.thenCombine(TeamGen.build(rnd.nextLong(), Trainers.Kind.RANDOM, 40, Trainers.Level.HARD, rules, d, true), (a, b) -> {
			if (a == null || b == null || a.isEmpty() || b.isEmpty()) { j.fail("Could not build the teams (no ranked data?)"); return null; }
			j.mine = a; j.theirs = b;
			j.attempt();
			return null;
		}).exceptionally(t -> { j.fail(String.valueOf(t.getMessage())); return null; });
		return j;
	}
}
