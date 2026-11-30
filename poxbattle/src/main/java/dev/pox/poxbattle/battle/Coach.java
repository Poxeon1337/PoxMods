package dev.pox.poxbattle.battle;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pox.poxbattle.data.Data;
import dev.pox.poxbattle.data.TeamSet;
import dev.pox.poxbattle.engine.Engine;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Coach review of a finished battle (from its replay): goes through every step and checks with the damage
 * calculator whether a clearly better move or switch was there. Only clear cases are reported:
 * a move that knocks out when the chosen one did not, a much stronger move, a teammate that would have taken little
 * from the move that hit hard (big mistake when your Pokemon fainted), and good turns (knock-outs, switches that took
 * little). Hazards, the opponent's next choice and luck are not looked at, so it is a hint, not a verdict.
 */
public final class Coach {
	public enum Kind { BIG, MISSED, GOOD }

	public record Tip(Kind kind, int turn, int frame, String title, String text) {}

	public static final class Report {
		public final List<Tip> tips = new ArrayList<>();
		public int switches, steps;
		public double dealt, taken;
		public final List<String> neverUsed = new ArrayList<>();
		public final Map<String, Integer> betterSwitch = new HashMap<>();
	}

	private static final Pattern USED = Pattern.compile("^(.+?) used (.+?)!$");
	private static final Pattern GO = Pattern.compile("^Go! (.+?)!$");

	private final JsonObject rep;
	private final String rules;
	private final List<TeamSet> mine, theirs;
	private final Report report = new Report();

	public Coach(JsonObject replay) {
		this.rep = replay;
		this.rules = replay.has("rules") ? replay.get("rules").getAsString() : "Ranked";
		this.mine = TeamSet.parse(replay.has("mine") ? replay.get("mine").getAsString() : "");
		this.theirs = TeamSet.parse(replay.has("theirs") ? replay.get("theirs").getAsString() : "");
	}

	static String clean(String s) { return s.replaceAll("\u0001.|\u0002", ""); }

	private static JsonObject active(JsonObject st, String side) {
		if (st == null) return null;
		JsonArray a = st.getAsJsonObject(side).getAsJsonArray("active");
		return a.isEmpty() || a.get(0).isJsonNull() ? null : a.get(0).getAsJsonObject();
	}

	private static JsonObject member(JsonObject st, String side, String species) {
		for (JsonElement e : st.getAsJsonObject(side).getAsJsonArray("team")) {
			JsonObject p = e.getAsJsonObject();
			if (p.get("species").getAsString().equals(species)) return p;
		}
		return null;
	}

	private static int pct(JsonObject p) {
		int max = p.get("maxhp").getAsInt();
		return max <= 0 ? 0 : (int) Math.ceil(p.get("hp").getAsInt() * 100.0 / max);
	}

	/** The set of a Pokemon from the state (by species, else its base species: Mega forms). */
	private static TeamSet setOf(List<TeamSet> team, JsonObject p) {
		String id = Data.toId(p.get("species").getAsString()), base = Data.toId(p.has("baseSpecies") ? p.get("baseSpecies").getAsString() : "");
		for (TeamSet s : team) if (Data.toId(s.species).equals(id)) return s;
		for (TeamSet s : team) if (Data.toId(s.species).equals(base) || Data.toId(Data.get().baseOf(s.species)).equals(base)) return s;
		return null;
	}

	private static JsonObject cond(JsonObject p) {
		JsonObject c = new JsonObject();
		c.addProperty("hp", pct(p));
		JsonObject b = new JsonObject();
		if (p.has("boosts")) for (Map.Entry<String, JsonElement> e : p.getAsJsonObject("boosts").entrySet())
			if (!e.getKey().equals("accuracy") && !e.getKey().equals("evasion") && e.getValue().getAsInt() != 0) b.add(e.getKey(), e.getValue());
		c.add("boosts", b);
		c.addProperty("status", p.get("status").getAsString());
		return c;
	}

	/** Damage of every move of a against b, in percent of b's max HP {name -> {min, max}}. */
	private CompletableFuture<Map<String, double[]>> calc(TeamSet a, JsonObject pa, TeamSet b, JsonObject pb, String weather) {
		JsonObject o = new JsonObject();
		o.add("a", cond(pa));
		o.add("b", cond(pb));
		if (weather != null && !weather.isEmpty()) o.addProperty("weather", weather);
		return Engine.get().call("calcPair", rules, TeamSet.forEngine(List.of(a)), TeamSet.forEngine(List.of(b)), o.toString()).thenApply(json -> {
			Map<String, double[]> out = new LinkedHashMap<>();
			JsonObject r = JsonParser.parseString(json).getAsJsonObject();
			if (r.has("error")) return out;
			JsonObject ra = r.getAsJsonObject("a");
			int max = Math.max(1, ra.get("targetMax").getAsInt());
			for (JsonElement e : ra.getAsJsonArray("moves")) {
				JsonObject row = e.getAsJsonObject();
				JsonArray rolls = row.getAsJsonArray("rolls");
				if (rolls == null || rolls.isEmpty()) continue;
				int lo = Integer.MAX_VALUE, hi = 0;
				for (JsonElement x : rolls) { lo = Math.min(lo, x.getAsInt()); hi = Math.max(hi, x.getAsInt()); }
				out.put(row.get("name").getAsString(), new double[]{lo * 100.0 / max, hi * 100.0 / max});
			}
			return out;
		});
	}

	/** Runs the review; progress gets the number of steps done. */
	public CompletableFuture<Report> run(IntConsumer progress) {
		List<JsonObject> frames = new ArrayList<>();
		for (JsonElement e : rep.getAsJsonArray("frames")) frames.add(e.getAsJsonObject());
		report.steps = frames.size();
		Set<String> used = new HashSet<>();
		CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);
		for (int i = 1; i < frames.size(); i++) {
			int fi = i;
			JsonObject s0 = frames.get(i - 1).getAsJsonObject("state"), s1 = frames.get(i).getAsJsonObject("state");
			JsonObject my = active(s0, "p1"), th = active(s0, "p2");
			JsonObject myNow = active(s1, "p1");
			if (myNow != null) used.add(myNow.get("species").getAsString());
			if (my == null || th == null) continue;
			used.add(my.get("species").getAsString());
			String mySp = my.get("species").getAsString(), thSp = th.get("species").getAsString();
			String myMove = null, theirMove = null, switchedTo = null;
			for (JsonElement l : frames.get(i).getAsJsonArray("log")) {
				String line = clean(l.getAsString());
				Matcher m = USED.matcher(line);
				if (m.matches()) {
					if (m.group(1).startsWith("The opposing ")) { if (theirMove == null && m.group(1).endsWith(thSp)) theirMove = m.group(2); }
					else if (myMove == null && m.group(1).equals(mySp)) myMove = m.group(2);
				}
				Matcher g = GO.matcher(line);
				if (g.matches() && !g.group(1).equals(mySp) && !my.get("fainted").getAsBoolean() && switchedTo == null) switchedTo = g.group(1);
			}
			JsonObject my1 = member(s1, "p1", mySp), th1 = member(s1, "p2", thSp);
			if (my1 == null || th1 == null) continue;
			int myLost = pct(my) - pct(my1), thLost = pct(th) - pct(th1);
			boolean myFainted = my1.get("fainted").getAsBoolean(), thFainted = th1.get("fainted").getAsBoolean();
			report.dealt += Math.max(0, thLost);
			report.taken += Math.max(0, myLost);
			if (switchedTo != null) report.switches++;
			int turn = s0.get("turn").getAsInt();
			TeamSet mySet = setOf(mine, my), thSet = setOf(theirs, th);
			if (mySet == null || thSet == null) continue;
			String weather = s0.has("weather") ? s0.get("weather").getAsString() : "";
			String mm = myMove, tm = theirMove, sw = switchedTo;
			chain = chain.thenCompose(v -> {
				progress.accept(fi);
				CompletableFuture<Void> step = CompletableFuture.completedFuture(null);
				// 1. a better move
				if (mm != null) step = step.thenCompose(x -> calc(mySet, my, thSet, th, weather).thenAccept(dmg -> {
					double[] u = dmg.get(mm);
					if (u == null) return;
					String best = null;
					double[] b = null;
					for (Map.Entry<String, double[]> e : dmg.entrySet()) if (b == null || e.getValue()[0] + e.getValue()[1] > b[0] + b[1]) { best = e.getKey(); b = e.getValue(); }
					int hp = pct(th);
					if (best == null || best.equals(mm)) {
						if (thFainted) report.tips.add(new Tip(Kind.GOOD, turn, fi, mySp + " knocked out " + thSp, mm + " was the right move here."));
						return;
					}
					if (b[0] >= hp && u[1] < hp && !thFainted)
						report.tips.add(new Tip(Kind.MISSED, turn, fi, best + " would have knocked out " + thSp,
							String.format(Locale.ROOT, "%s did %.0f-%.0f%%; %s does %.0f-%.0f%% and %s had %d%% left.", mm, u[0], u[1], best, b[0], b[1], thSp, hp)));
					else if ((b[0] + b[1]) >= 2 * (u[0] + u[1]) && (b[0] + b[1]) / 2 - (u[0] + u[1]) / 2 >= 25 && !thFainted)
						report.tips.add(new Tip(Kind.MISSED, turn, fi, "A much stronger move was there",
							String.format(Locale.ROOT, "%s: %.0f-%.0f%%, %s: %.0f-%.0f%% against %s.", mm, u[0], u[1], best, b[0], b[1], thSp)));
					else if (thFainted) report.tips.add(new Tip(Kind.GOOD, turn, fi, mySp + " knocked out " + thSp, "With " + mm + "."));
				}));
				// 2. a teammate would have taken the hit much better
				if (tm != null && sw == null && (myLost >= 50 || myFainted)) {
					JsonArray team = s0.getAsJsonObject("p1").getAsJsonArray("team");
					List<CompletableFuture<double[]>> tries = new ArrayList<>();
					List<String> names = new ArrayList<>();
					for (JsonElement e : team) {
						JsonObject p = e.getAsJsonObject();
						if (p.get("active").getAsBoolean() || p.get("fainted").getAsBoolean()) continue;
						TeamSet bs = setOf(mine, p);
						if (bs == null) continue;
						names.add(p.get("species").getAsString());
						tries.add(calc(thSet, th, bs, p, weather).thenApply(d -> d.get(tm)));
					}
					if (!tries.isEmpty()) step = step.thenCompose(x -> CompletableFuture.allOf(tries.toArray(new CompletableFuture[0])).thenAccept(y -> {
						String bestName = null;
						double bestPct = 999;
						for (int k = 0; k < tries.size(); k++) {
							double[] d = tries.get(k).join();
							if (d != null && d[1] < bestPct) { bestPct = d[1]; bestName = names.get(k); }
						}
						if (bestName != null && bestPct <= 25) {
							report.betterSwitch.merge(bestName, 1, Integer::sum);
							report.tips.add(new Tip(myFainted ? Kind.BIG : Kind.MISSED, turn, fi,
								"You stayed in with " + mySp + " against " + thSp,
								String.format(Locale.ROOT, "%s %s %s. %s would have taken at most %.0f%% from it.", tm,
									myFainted ? "knocked out" : "took " + myLost + "% of", mySp, bestName, bestPct)));
						}
					}));
				}
				// 3. a good switch
				if (sw != null && tm != null) {
					JsonObject in = member(s1, "p1", sw), in0 = member(s0, "p1", sw);
					if (in != null && in0 != null) {
						int took = pct(in0) - pct(in);
						if (took <= 15 && !in.get("fainted").getAsBoolean())
							report.tips.add(new Tip(Kind.GOOD, turn, fi, "Good switch to " + sw, sw + " took only " + Math.max(0, took) + "% from " + tm + "."));
					}
				}
				return step;
			});
		}
		return chain.thenApply(v -> {
			for (TeamSet s : mine) {
				boolean was = false;
				for (String u : used) if (Data.toId(u).startsWith(Data.toId(s.species))) was = true;
				if (!was) report.neverUsed.add(s.species);
			}
			// mistakes first, then by turn; at most 4 good turns
			report.tips.sort(Comparator.comparingInt((Tip t) -> t.kind().ordinal()).thenComparingInt(Tip::turn));
			int good = 0;
			for (Iterator<Tip> it = report.tips.iterator(); it.hasNext(); ) if (it.next().kind() == Kind.GOOD && ++good > 4) it.remove();
			return report;
		});
	}
}
