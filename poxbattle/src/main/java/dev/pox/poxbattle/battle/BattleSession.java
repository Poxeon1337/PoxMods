package dev.pox.poxbattle.battle;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.PoxBattle;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.engine.Engine;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * One battle: the player (p1) against a trainer (p2) in the engine. The player picks in the battle screen, the
 * trainer's choice is computed on the engine thread with what the "Opponent sees" settings allow.
 */
public final class BattleSession {
	private static int counter;

	public final String id = "battle" + (++counter);
	public final Trainers.Trainer trainer;
	public final Trainers.Level level;
	public final Rules rules;
	public final List<TeamSet> myTeam, theirTeam;
	/** Daily challenge: the day (epoch day) this battle is for, 0 = a normal battle. */
	public long daily;
	/** The saved replay of this battle once it is over (null when replays are off). */
	public volatile java.nio.file.Path replayFile;
	public final boolean seesTeam, seesMoves, seesItems, seesStats;
	public final int thinkMs;

	public volatile JsonObject state;              // PB.state
	public final List<String> log = Collections.synchronizedList(new ArrayList<>());
	public volatile List<String> myChoices = List.of();
	public volatile boolean opponentThinking, started, failed;
	public volatile String winner = "", error = "";
	private volatile boolean busy;
	/** Damage calculator result (PB.calc) for the current position, null while computing / off. */
	public volatile JsonObject calc;
	public volatile boolean calcCrit;
	private volatile boolean calcRunning, calcAgain;
	/** Best of 3 / gauntlet this battle belongs to (null = a single battle). */
	public Series series;
	/** Elo change once the battle is over (Records), and whether it was counted. */
	public volatile int eloDelta;
	public volatile boolean recorded;
	/** Every step of the battle for the replay: {turn, state, log: [lines]}. */
	private final List<JsonObject> frames = Collections.synchronizedList(new ArrayList<>());
	/** The battle's dice and every choice in the order it was entered ({s: side, c: choice, f: step it led to}): a replay can be played again up to any step. */
	private String seedStr = "";
	private final JsonArray picks = new JsonArray();
	/** "What if": the same dice and the first choices of an earlier battle are played first, then the player goes on. */
	public String branchSeed = "";
	public List<String[]> branchPicks = List.of();
	/** What the models on the stage should play, in order: {side, kind (physical / special / status / recoil / faint / cry), Pokemon name}. Taken by the battle window. */
	public final java.util.concurrent.ConcurrentLinkedQueue<String[]> anims = new java.util.concurrent.ConcurrentLinkedQueue<>();

	/** Test bench: events found so far. */
	public volatile int animEvents;

	private void animsFrom(String[] lines) {
		int before = anims.size();
		try { animsFrom0(lines); } finally { animEvents += Math.max(0, anims.size() - before); }
	}

	private void animsFrom0(String[] lines) {
		String lastRecoil = "";
		for (String l : lines) {
			String[] p = l.split("\\|", -1);
			if (p.length < 3 || p[2].length() < 5 || !(p[2].startsWith("p1") || p[2].startsWith("p2"))) continue;
			String side = p[2].substring(0, 2), who = nameOf(p[2]).replaceFirst("^[Tt]he opposing ", "");
			switch (p[1]) {
				case "move" -> {
					dev.pox.poxbattle.data.Data.Move mv = p.length > 3 ? dev.pox.poxbattle.data.Data.get().moveById.get(dev.pox.poxbattle.data.Data.toId(p[3])) : null;
					String cat = mv == null ? "physical" : mv.cat().toLowerCase(Locale.ROOT);
					anims.add(new String[]{side, cat.equals("special") || cat.equals("status") ? cat : "physical", who});
					lastRecoil = "";
				}
				case "-damage" -> {
					// a hit by a move, once per move (not poison, weather, recoil damage ...)
					if (l.contains("[from]") || lastRecoil.equals(side)) continue;
					lastRecoil = side;
					anims.add(new String[]{side, "recoil", who});
				}
				case "faint" -> anims.add(new String[]{side, "faint", who});
				case "switch", "drag" -> anims.add(new String[]{side, "cry", who});
				default -> {}
			}
		}
	}

	/** Lead hint of the team preview: species -> one-on-ones it wins against the opponent's team (common sets). */
	public volatile Map<String, Integer> leadWins = Map.of();
	public volatile String leadBest = "";
	private boolean leadAsked;

	/** Works the lead hint out once (in the background). The opponent's Pokemon count with their most used ranked set, not their real one. */
	public void askLeadHint() {
		if (leadAsked || state == null) return;
		leadAsked = true;
		dev.pox.poxbattle.data.Data d = dev.pox.poxbattle.data.Data.get();
		List<TeamSet> foes = new ArrayList<>();
		for (TeamSet t : theirTeam) {
			if (t.species.isEmpty()) continue;
			TeamSet common = d.ranked.peek(t.species) == null ? null : dev.pox.poxbattle.data.TeamGen.set(t.species, 0, rules, d);
			if (common == null || common.moves.isEmpty()) {
				// no usage for it: only what the preview shows, the species with a plain set of its strongest moves is not known - leave it out
				continue;
			}
			foes.add(common);
		}
		if (foes.isEmpty()) return;
		dev.pox.poxbattle.data.Analysis.run(myTeam, foes, rules).thenAccept(r -> {
			Map<String, Integer> wins = new LinkedHashMap<>();
			String best = ""; int bestScore = -1;
			for (int i = 0; i < r.mine.size(); i++) {
				int w = 0, fast = 0;
				for (dev.pox.poxbattle.data.Analysis.Threat t : r.threats) {
					if (i >= t.vs.size()) continue;
					if (dev.pox.poxbattle.data.Analysis.checks(t.vs.get(i))) w++;
					if (t.vs.get(i).faster > 0) fast++;
				}
				wins.put(r.mine.get(i).species, w);
				if (w * 10 + fast > bestScore) { bestScore = w * 10 + fast; best = r.mine.get(i).species; }
			}
			leadWins = wins;
			leadTotal = r.threats.size();
			leadBest = best;
		}).exceptionally(t -> null);
	}
	public volatile int leadTotal;

	/** Scenario training: starts from a saved position; the opponent answers by a fixed rule (see data/Scenarios). */
	public dev.pox.poxbattle.data.Scenarios.Scenario scenario;

	/** Practice from a replay or a scenario: not counted in the stats. */
	public boolean practice() { return scenario != null || !branchSeed.isEmpty(); }

	/** The same battle again (rematch): same teams, and the same starting point for a scenario or a "what if". */
	public BattleSession again() {
		BattleSession b = new BattleSession(trainer, level, rules, myTeam, theirTeam);
		b.branchSeed = branchSeed; b.branchPicks = branchPicks; b.scenario = scenario;
		return b;
	}

	private void pick(String side, String choice) {
		JsonObject o = new JsonObject();
		o.addProperty("s", side); o.addProperty("c", choice); o.addProperty("f", frames.size());
		synchronized (picks) { picks.add(o); }
	}

	private CompletableFuture<String> enter(String side, String choice) {
		return Engine.get().call("choose", id, side, choice).thenApply(err -> { if (err.isEmpty()) pick(side, choice); return err; });
	}

	/** The opponent's choice: the trainer's thinking, or the fixed rule of a scenario. */
	private CompletableFuture<String> think() {
		return scenario != null ? Engine.get().aiCall("fixed", id, "p2", trainer.name) : Engine.get().decide(id, level.engine, view(), thinkMs, trainer.name);
	}

	public BattleSession(Trainers.Trainer trainer, Trainers.Level level, Rules rules, List<TeamSet> mine, List<TeamSet> theirs) {
		this.trainer = trainer; this.level = level; this.rules = rules; this.myTeam = mine; this.theirTeam = theirs;
		Config c = Config.get();
		this.seesTeam = c.seesTeam; this.seesMoves = c.seesMoves; this.seesItems = c.seesItems; this.seesStats = c.seesStats;
		this.thinkMs = c.thinkMs;
	}

	public String playerName() {
		if (scenario != null) return scenario.p1();
		var p = net.minecraft.client.MinecraftClient.getInstance().player;
		return p == null ? "You" : p.getName().getString();
	}

	public CompletableFuture<Void> start() {
		long seed = new Random().nextLong();
		seedStr = !branchSeed.isEmpty() ? branchSeed : (seed & 0xFFFF) + "," + ((seed >> 16) & 0xFFFF) + "," + ((seed >> 32) & 0xFFFF) + "," + ((seed >> 48) & 0xFFFF);
		CompletableFuture<String> begin = scenario != null ? Engine.get().call("cloneFrom", scenario.snap(), id, scenario.seed())
			: Engine.get().call("start", id, rules.name, playerName(), TeamSet.forEngine(myTeam), trainer.name, TeamSet.forEngine(theirTeam), seedStr);
		for (String[] bp : branchPicks) begin = begin.thenCompose(v -> enter(bp[0], bp[1])).thenApply(err -> {
			if (!err.isEmpty()) throw new IllegalStateException("This replay does not fit the current game data any more");
			return err;
		});
		return begin
			.thenCompose(v -> refresh())
			.thenRun(() -> started = true)
			.exceptionally(t -> { failed = true; error = String.valueOf(t.getCause() != null ? t.getCause().getMessage() : t.getMessage()); PoxBattle.LOG.error("PoxBattle start", t); return null; });
	}

	public boolean busy() { return busy || opponentThinking; }

	/**
	 * The player's choice ("move 1", "move 2 mega", "switch 3", "team 2" ...). Fair order: the trainer decides FIRST,
	 * on the battle as it is before the player's choice is entered, so it can never see it; then both choices are
	 * entered and the turn is played. (Up to 0.1.7 the player's choice was entered first and every copy the trainer
	 * thought on had it locked in: it played against the player's real move.)
	 */
	private volatile boolean takeBack;
	/** True while the last choice can still be taken back (the opponent is still thinking about this turn). */
	public volatile boolean canTakeBack;

	/** Takes the last choice back while the opponent has not decided yet; the turn is chosen again. */
	public void takeBack() { if (canTakeBack) takeBack = true; }

	public CompletableFuture<String> choose(String choice) {
		if (busy) return CompletableFuture.completedFuture("busy");
		if (!myChoices.isEmpty() && !myChoices.contains(choice) && !myChoices.contains(choice.replace(" mega", ""))) return CompletableFuture.completedFuture("Not possible now");
		busy = true;
		takeBack = false;
		canTakeBack = true;
		return decideTrainer().thenCompose(c2 -> {
			canTakeBack = false;
			if (takeBack) { takeBack = false; busy = false; return CompletableFuture.completedFuture("taken back"); }
			return enter("p1", choice).thenCompose(err -> {
				if (!err.isEmpty()) { busy = false; return CompletableFuture.completedFuture(err); }
				CompletableFuture<String> entered = c2.isEmpty() ? CompletableFuture.completedFuture("") : enter("p2", c2);
				// the trainer may have to choose again alone afterwards (a switch after a faint at the end of the turn)
				return entered.thenCompose(e2 -> pendingOnlyForOpponent())
					.thenCompose(again -> again ? opponentTurn() : CompletableFuture.completedFuture(null))
					.thenCompose(v -> refresh()).thenApply(v -> { busy = false; return ""; });
			});
		}).exceptionally(t -> { busy = false; opponentThinking = false; canTakeBack = false; return t.getMessage(); });
	}

	/** The trainer's choice for the current request, decided without the player's choice ("" = it has nothing to choose). */
	private CompletableFuture<String> decideTrainer() {
		return Engine.get().call("choices", id, "p2").thenCompose(list -> {
			if (JsonParser.parseString(list).getAsJsonArray().isEmpty()) return CompletableFuture.completedFuture("");
			opponentThinking = true;
			return think()
				.whenComplete((c, t) -> opponentThinking = false);
		});
	}

	/** If the trainer has to choose (also alone, e.g. after its Pokemon fainted), it does so. */
	private CompletableFuture<Void> opponentTurn() {
		return Engine.get().call("choices", id, "p2").thenCompose(list -> {
			JsonArray arr = JsonParser.parseString(list).getAsJsonArray();
			if (arr.isEmpty()) return CompletableFuture.completedFuture(null);
			opponentThinking = true;
			return think()
				.thenCompose(c -> c.isEmpty() ? CompletableFuture.completedFuture("") : enter("p2", c))
				.thenCompose(err -> {
					opponentThinking = false;
					// the trainer may have to choose again right away (e.g. a switch after a faint at the end of the turn)
					return pendingOnlyForOpponent().thenCompose(again -> again ? opponentTurn() : CompletableFuture.completedFuture(null));
				});
		});
	}

	private CompletableFuture<Boolean> pendingOnlyForOpponent() {
		return Engine.get().call("choices", id, "p1").thenCombine(Engine.get().call("choices", id, "p2"), (a, b) ->
			JsonParser.parseString(a).getAsJsonArray().isEmpty() && !JsonParser.parseString(b).getAsJsonArray().isEmpty());
	}

	public CompletableFuture<Void> refresh() {
		return Engine.get().call("state", id).thenCompose(st -> {
			state = JsonParser.parseString(st).getAsJsonObject();
			if (state.get("ended").getAsBoolean()) winner = state.get("winner").getAsString();
			return Engine.get().call("readLog", id);
		}).thenCompose(lines -> {
			JsonArray added = new JsonArray();
			// not for the first read (a scenario or "what if" starts with the whole log of what came before)
			if (!frames.isEmpty() || (scenario == null && branchSeed.isEmpty())) animsFrom(lines.split("\n"));
			for (String l : lines.split("\n")) { String t = LogText.of(l, this); if (t != null) { log.add(t); added.add(t); } }
			JsonObject f = new JsonObject();
			f.addProperty("turn", state.get("turn").getAsInt());
			f.add("state", state);
			f.add("log", added);
			frames.add(f);
			if (!winner.isEmpty() && !recorded) record();
			return Engine.get().call("choices", id, "p1");
		}).thenAccept(ch -> {
			List<String> l = new ArrayList<>();
			JsonParser.parseString(ch).getAsJsonArray().forEach(x -> l.add(x.getAsString()));
			myChoices = l;
			updateCalc();
		});
	}

	/**
	 * Recomputes the damage calculator (in the background, never blocks). The opponent's set is what the player can
	 * know: revealed moves / item / ability from the battle, the rest guessed from the Delta ranked usage.
	 */
	public void updateCalc() {
		if (!Config.get().calc || !winner.isEmpty() || state == null) { calc = null; return; }
		synchronized (this) {
			if (calcRunning) { calcAgain = true; return; }
			calcRunning = true;
		}
		Engine.get().call("calc", id, "p1", guesses("p2", false, false, false), calcCrit).whenComplete((res, err) -> {
			if (err == null && res != null && !res.isEmpty()) {
				try { calc = JsonParser.parseString(res).getAsJsonObject(); } catch (Exception ignored) {}
			}
			boolean again;
			synchronized (this) { calcRunning = false; again = calcAgain; calcAgain = false; }
			if (again) updateCalc();
		});
	}

	public void toggleCrit() { calcCrit = !calcCrit; updateCalc(); }

	/** Guessed sets for the hidden parts of one side (most common Delta ranked set), used moves are kept. */
	private String guesses(String side, boolean knowMoves, boolean knowItems, boolean knowStats) {
		JsonObject st = state;
		JsonObject guesses = new JsonObject();
		if (st == null) return "{}";
		Data d = Data.get();
		for (var e : st.getAsJsonObject(side).getAsJsonArray("team")) {
			JsonObject p = e.getAsJsonObject();
			TeamSet guess = TeamGen.set(p.get("species").getAsString(), 0, rules, d);
			if (guess == null) continue;
			JsonObject g = new JsonObject();
			if (!knowMoves) {
				JsonArray keep = new JsonArray(), moves = new JsonArray();
				for (var m : p.getAsJsonArray("moves")) if (m.getAsJsonObject().get("used").getAsBoolean()) keep.add(m.getAsJsonObject().get("id").getAsString());
				guess.moves.forEach(moves::add);
				g.add("keep", keep);
				g.add("moves", moves);
			}
			if (!knowItems) { g.addProperty("item", Data.toId(guess.item)); g.addProperty("ability", guess.ability); }
			if (!knowStats) {
				JsonObject evs = new JsonObject();
				for (int s = 0; s < 6; s++) evs.addProperty(TeamSet.STATS[s], guess.evs[s]);
				g.add("evs", evs);
				g.addProperty("nature", guess.nature);
			}
			guesses.add(p.get("uuid").getAsString(), g);
		}
		return guesses.toString();
	}

	/** Species name of a protocol ident like "p2a: pb3-1234" (Cobblemon's Showdown names Pokemon by id). */
	public String nameOf(String ident) {
		if (ident == null) return "?";
		int c = ident.indexOf(':');
		String side = ident.length() >= 2 ? ident.substring(0, 2) : "";
		String uuid = c >= 0 ? ident.substring(c + 1).trim() : ident;
		JsonObject st = state;
		if (st != null && st.has(side)) {
			for (var e : st.getAsJsonObject(side).getAsJsonArray("team")) {
				JsonObject p = e.getAsJsonObject();
				if (p.get("uuid").getAsString().equals(uuid)) {
					String n = p.get("species").getAsString();
					return side.equals("p2") ? "the opposing " + n : n;
				}
			}
		}
		return uuid;
	}

	/** Score of the finished battle for the player: 1 won, 0.5 tie, 0 lost. */
	public double score() {
		return winner.equals("tie") ? 0.5 : winner.equals(trainer.name) ? 0 : 1;
	}

	/** Counts the result (Elo, wins / losses, series) and saves the replay. */
	private synchronized void record() {
		if (recorded) return;
		recorded = true;
		double score = score();
		try {
			if (scenario != null) { if (score >= 1) dev.pox.poxbattle.data.Scenarios.solved(scenario); return; }
			if (!practice()) {
				eloDelta = Records.finish(trainer.id, level, score);
				if (daily > 0) Records.daily(daily, score >= 1);
				if (series != null) series.result(score);
			}
			if (!Config.get().replays) return;
			JsonObject r = new JsonObject();
			r.addProperty("trainer", trainer.name);
			r.addProperty("trainerId", trainer.id);
			r.addProperty("level", level.label);
			r.addProperty("rules", rules.name);
			r.addProperty("player", playerName());
			r.addProperty("result", (score >= 1 ? "Won" : score <= 0 ? "Lost" : "Tie") + (practice() ? " (what if)" : ""));
			r.addProperty("seed", seedStr);
			synchronized (picks) { r.add("picks", picks.deepCopy()); }
			r.addProperty("time", System.currentTimeMillis());
			r.addProperty("delta", eloDelta);
			r.addProperty("elo", Records.get().elo);
			r.addProperty("turns", state.get("turn").getAsInt());
			if (series != null) r.addProperty("series", series.label());
			r.addProperty("mine", TeamSet.format(myTeam));
			r.addProperty("theirs", TeamSet.format(theirTeam));
			JsonArray fr = new JsonArray();
			synchronized (frames) { frames.forEach(fr::add); }
			r.add("frames", fr);
			replayFile = Records.saveReplay(r);
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: could not record the battle", e);
		}
	}

	public CompletableFuture<Void> forfeit() {
		return Engine.get().call("forfeit", id, "p1").thenCompose(v -> refresh());
	}

	public void close() {
		Engine.get().call("close", id);
	}

	/**
	 * What the trainer may know about the player's team: hidden parts are replaced by guesses from the Delta ranked
	 * usage (the most common set), moves already used in this battle are kept. Bench Pokemon that were never seen
	 * are not considered as switch targets without team preview.
	 */
	private String view() {
		JsonObject v = new JsonObject();
		JsonObject st = state;
		if (st == null) return "{}";
		JsonArray team = st.getAsJsonObject("p1").getAsJsonArray("team");
		JsonArray hidden = new JsonArray();
		for (int i = 0; i < team.size(); i++) {
			if (!seesTeam && !team.get(i).getAsJsonObject().get("revealed").getAsBoolean()) hidden.add(i + 1);
		}
		if (!(seesMoves && seesItems && seesStats))
			v.add("guesses", JsonParser.parseString(guesses("p1", seesMoves, seesItems, seesStats)));
		v.add("hiddenSlots", hidden);
		return new Gson().toJson(v);
	}
}
