package dev.pox.poxbattle.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pox.poxbattle.data.Data;
import dev.pox.poxbattle.data.Rules;
import dev.pox.poxbattle.data.TeamGen;
import dev.pox.poxbattle.data.TeamSet;
import dev.pox.poxbattle.engine.Engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * A second opinion on a battle position for other mods (a battle helper that wants to mark the suggested move, a
 * training tool ...), called by reflection, so neither mod needs the other. Only text goes in and out (JSON).
 * The position is played ahead with PoxBattle's own engine and data, the same way its trainers think.
 *
 * <pre>
 * position: {"mine": {"team": [mon ...], "conditions": [{"id": "spikes", "layers": 2}], "rules": [rule ...]},
 *            "foe":  {"team": [mon ...], "conditions": [...], "rules": [...]},
 *            "weather": "", "terrain": "",
 *            "request": {"moves": [{"id": "return", "pp": 20, "disabled": false}], "canMega": false,
 *                        "trapped": false, "forceSwitch": false},
 *            "level": "hard", "budgetMs": 1500}
 * mon:      {"uuid": "...", "species": "persian", "level": 75, "gender": "M", "nature": "jolly", "ability": "technician",
 *            "item": "", "moves": ["fakeout", ...], "evs": {"hp": 4, ...}, "ivs": {...},
 *            "hp": 0.63, "status": "par", "boosts": {"atk": 1}, "active": true, "fainted": false,
 *            "movesMade": 2,   (how often an active one has acted since it came in: first-turn moves need it)
 *            "happiness": 255} (friendship, for Return and Frustration; 255 when left out - since version 2)
 * rule:     a house rule of a server the engine has no data for, for one side (since version 2):
 *           {"who": uuid | species | "" for all, "type": "Normal", "power": 1.5}   moves of that type are that much stronger
 *           ("flag": "bite" or "move": "explosion" in place of or beside "type"; "all": true for every move)
 *           {"who": ..., "stat": "atk" | "def" | "spa" | "spd" | "spe", "mult": 1.5}
 * answer:   {"choice": "move", "move": "return", "slot": 4, "mega": false} | {"choice": "switch", "uuid": "..."}
 *           | {"choice": "none", "why": "..."}
 * numbers:  {"foe": {"uuid", "species", "hp", "maxhp", "speed", "status", "types"},
 *            "mine": [{"uuid", "species", "active", "hp", "maxhp", "speed", "status",
 *                      "moves":  [{"id", "min", "max", "avg" (percent of the opponent's full HP, the engine's 16 rolls),
 *                                  "ko" (percent of the rolls that knock it out now), "acc", "priority", "type", "category",
 *                                  "status", "immune", and when true: "recoil", "drain", "charge", "recharge", "selfKo",
 *                                  "selfDrop", "firstTurn", "locks", "unsure", "flinch"; since version 3 also "drops"
 *                                  ({"def": -1, ...}: what it surely does to its user's stat stages), "recoilShare" and
 *                                  "drainShare" (of the damage done)}],
 *                      "theirs": [the opponent's moves against this one, same fields, percent of this one's full HP]}]}
 *           | {"error": "..."}
 *           A mon of the other side may carry "bars" (since version 3): HP bars it has left, the one in use counted
 *           (some servers' bosses have more than one: a hit that would knock it out leaves it at 1 HP and at the end of
 *           the turn it is back at full HP); the numbers count with it ("ko" then means: this bar is gone).
 *           Since version 4 a position may ask for more: "deep": true, or {"mega": true, "tera": "Fire"} with the one-time
 *           change the active one may still make. The answer then also has "foes" (every other opponent that is known and
 *           can fight, each with its own "mine" list; lowest, middle and highest roll instead of all 16), "traits" of
 *           every Pokemon (what its ability and item do all the time), "fx" of a move (what it does besides damage: "st" a
 *           status with "ch" percent, "self" / "foe" stat stages, "heal", "cost", "protect", "hazard", "screen", "weather",
 *           "terrain", "room", "vol", "phaze", "haze", "clear", "out", "knock", "fl" flinch percent), "contact", "ohko", and
 *           "mega" / "tera": the active one's numbers after that change against every opponent ("vs").
 * </pre>
 * What a mon of either side leaves out (moves, item, ability, nature, EVs) is filled with its most common set from
 * the data PoxBattle has (ranked usage, then Smogon's sets, then its own builds); moves that are given stay first.
 * Nothing here changes PoxBattle.
 */
public final class PoxBattleAdvice {
	private PoxBattleAdvice() {}

	/** Version of this door (raised when the position or the answer learns something new). */
	public static final int VERSION = 4;

	/** Starts the engine and the data if they are not running yet; true once both are ready. */
	public static boolean start() {
		Data d = Data.get();
		if (!d.loaded()) d.ensureLoaded();
		return ready();
	}

	public static boolean ready() {
		return Engine.get().ready() && Data.get().loaded();
	}

	/** What the engine or the data are doing right now ("Ready", "Starting the battle engine...", an error). */
	public static String status() {
		return Data.get().status();
	}

	/**
	 * The best choice in this position, worked out off the game thread. Completes with the answer JSON (see the
	 * class text); with {@code {"choice": "none", ...}} when the position cannot be played.
	 */
	public static CompletableFuture<String> best(String positionJson) {
		Data d = Data.get();
		return d.ensureLoaded().thenCompose(v -> {
			String full;
			try {
				full = complete(positionJson, d);
			} catch (Throwable t) {
				return CompletableFuture.completedFuture(none("position not readable: " + t.getMessage()));
			}
			return Engine.get().aiCall("advise", full);
		}).exceptionally(t -> none(String.valueOf(t.getMessage())));
	}

	private static String none(String why) {
		JsonObject o = new JsonObject();
		o.addProperty("choice", "none");
		o.addProperty("why", why);
		return o.toString();
	}

	/**
	 * The numbers behind a position (since version 2): what every move of each of "mine" does to the opponent's active
	 * Pokemon, what its moves do back and the speeds - for a caller that shows damage beside the moves or decides
	 * itself. A few dozen milliseconds, off the game thread. Completes with the numbers JSON (see the class text).
	 */
	public static CompletableFuture<String> numbers(String positionJson) {
		Data d = Data.get();
		return d.ensureLoaded().thenCompose(v -> {
			String full;
			try {
				full = complete(positionJson, d);
			} catch (Throwable t) {
				return CompletableFuture.completedFuture("{\"error\":\"position not readable\"}");
			}
			return Engine.get().aiCall("numbers", full);
		}).exceptionally(t -> "{\"error\":\"" + String.valueOf(t.getMessage()).replace('"', '\'').replace('\\', '/') + "\"}");
	}

	/** Fills what the caller does not know with the most common set of each Pokemon. */
	static String complete(String positionJson, Data d) {
		JsonObject pos = JsonParser.parseString(positionJson).getAsJsonObject();
		for (String side : new String[] {"mine", "foe"}) {
			if (!pos.has(side) || !pos.get(side).isJsonObject()) continue;
			JsonElement team = pos.getAsJsonObject(side).get("team");
			if (team == null || !team.isJsonArray()) continue;
			for (JsonElement e : team.getAsJsonArray()) if (e.isJsonObject()) fill(e.getAsJsonObject(), d);
		}
		return pos.toString();
	}

	private static String str(JsonObject o, String k) {
		return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : "";
	}

	private static void fill(JsonObject mon, Data d) {
		String species = str(mon, "species");
		String sid = Data.toId(species);
		Data.Species sp = d.speciesById.get(sid);
		// a form the data has no entry of its own for: the longest known start of the name (the engine does the same)
		boolean form = sp == null;
		for (int k = sid.length() - 1; k >= 3 && sp == null; k--) sp = d.speciesById.get(sid.substring(0, k));
		if (sp == null) return; // the engine may still know it (a Pokemon only the game's data has)
		if (!form) mon.addProperty("species", sp.name());
		List<String> moves = new ArrayList<>();
		if (mon.has("moves") && mon.get("moves").isJsonArray())
			for (JsonElement m : mon.getAsJsonArray("moves")) if (m.isJsonPrimitive() && d.moveById.containsKey(Data.toId(m.getAsString()))) moves.add(m.getAsString());
		boolean needMoves = moves.size() < 4, needItem = !mon.has("item"), needAbility = str(mon, "ability").isEmpty();
		boolean needSpread = !mon.has("evs") && str(mon, "nature").isEmpty();
		if (!needMoves && !needItem && !needAbility && !needSpread) return;
		TeamSet guess = null;
		try {
			guess = TeamGen.set(sp.name(), 0, Rules.FREE, d);
		} catch (Throwable ignored) {
			// no set for it: what is known has to do
		}
		if (guess == null || guess.moves.isEmpty()) guess = byType(sp, guess);
		if (needMoves) {
			for (String m : guess.moves) {
				if (moves.size() >= 4) break;
				boolean have = false;
				for (String k : moves) if (Data.toId(k).equals(Data.toId(m))) have = true;
				if (!have && !m.isEmpty()) moves.add(m);
			}
			JsonArray a = new JsonArray();
			moves.forEach(a::add);
			mon.add("moves", a);
		}
		if (needItem) mon.addProperty("item", guess.item);
		if (needAbility) mon.addProperty("ability", guess.ability.isEmpty() ? sp.abilities().getOrDefault("0", "") : guess.ability);
		if (needSpread) {
			JsonObject evs = new JsonObject();
			for (int s = 0; s < 6; s++) evs.addProperty(TeamSet.STATS[s], guess.evs[s]);
			mon.add("evs", evs);
			mon.addProperty("nature", guess.nature);
		}
	}

	/** One strong, plain move of each of its types - for a Pokemon nothing is known about. */
	private static final Map<String, String> PLAIN = Map.ofEntries(
		Map.entry("normal", "Body Slam"), Map.entry("fire", "Flamethrower"), Map.entry("water", "Surf"), Map.entry("electric", "Thunderbolt"),
		Map.entry("grass", "Energy Ball"), Map.entry("ice", "Ice Beam"), Map.entry("fighting", "Close Combat"), Map.entry("poison", "Sludge Bomb"),
		Map.entry("ground", "Earthquake"), Map.entry("flying", "Air Slash"), Map.entry("psychic", "Psychic"), Map.entry("bug", "X-Scissor"),
		Map.entry("rock", "Stone Edge"), Map.entry("ghost", "Shadow Ball"), Map.entry("dragon", "Dragon Claw"), Map.entry("dark", "Dark Pulse"),
		Map.entry("steel", "Iron Head"), Map.entry("fairy", "Moonblast"));

	private static TeamSet byType(Data.Species sp, TeamSet base) {
		TeamSet s = base != null ? base : new TeamSet();
		s.species = sp.name();
		for (String t : sp.types()) {
			String m = PLAIN.get(t.toLowerCase(java.util.Locale.ROOT));
			if (m != null && !s.moves.contains(m)) s.moves.add(m);
		}
		if (s.moves.isEmpty()) s.moves.add("Body Slam");
		if (s.ability.isEmpty()) s.ability = sp.abilities().getOrDefault("0", "");
		return s;
	}
}
