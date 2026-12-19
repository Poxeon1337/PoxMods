package dev.pox.poxmon.battle;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pox.poxmon.Config;
import dev.pox.poxmon.PoxMon;
import dev.pox.poxmon.cobble.Cobble;
import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.R;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * Exact numbers from a battle engine (owner 2026-12-19: "speed and damage calc must be right"). When PoxBattle is
 * installed, its door {@code dev.pox.poxbattle.api.PoxBattleAdvice.numbers} plays the position with Cobblemon's own
 * Showdown - the same rules the server uses: abilities, items, boosts, weather, screens, every move's own formula -
 * and gives the engine's 16 damage rolls of each move and both speeds. What PoxMon does not know of the opponent
 * (EVs, nature, unseen ability / item / moves) PoxBattle fills with the most common set. Asked off the game thread
 * whenever the position changes; PoxMon's own estimate stands in until the answer is there, and without PoxBattle.
 */
public final class Sim {
	private Sim() {}

	private static final String API = "dev.pox.poxbattle.api.PoxBattleAdvice";
	private static Method numbers;
	private static boolean tried;
	private static volatile JsonObject result;
	private static volatile String asked = "", answered = "";
	private static volatile boolean busy;
	private static volatile long busySince;
	public static volatile String state = "";
	/** An older PoxBattle cannot take weather / terrain ("setting weather without a source"): asked without them. */
	private static volatile boolean noField;

	public static boolean on() {
		if (!Config.get().battleEngine) return false;
		if (!tried) {
			tried = true;
			if (FabricLoader.getInstance().isModLoaded("poxbattle")) try {
				Class<?> c = Class.forName(API);
				if (c.getField("VERSION").getInt(null) >= 2) numbers = c.getMethod("numbers", String.class);
			} catch (Throwable t) {
				PoxMon.LOG.info("PoxMon: PoxBattle's numbers are not there ({}), using PoxMon's own estimate", t.toString());
			}
			state = numbers == null ? "" : "starting";
		}
		return numbers != null;
	}

	/** Bench: the last answer is for exactly this position. */
	public static boolean fresh(Fight f) {
		try {
			return f != null && answered.equals(position(f));
		} catch (Throwable t) {
			return false;
		}
	}

	/** The last answer when it is about this opponent (never asks: for previews of other own Pokemon). */
	public static JsonObject last(Fight f) {
		JsonObject r = result;
		if (f == null || f.foeUuid == null || r == null || !r.has("foe") || !r.get("foe").isJsonObject()) return null;
		return foeKey(f).equals(str(r.getAsJsonObject("foe"), "uuid")) ? r : null;
	}

	/** The engine's numbers for this fight, or null (no engine, not ready yet, or for other Pokemon). */
	public static JsonObject get(Fight f) {
		if (f == null || f.me == null || f.foeUuid == null || f.foeShowdown.isEmpty() || !on()) return null;
		String pos;
		try {
			pos = position(f);
		} catch (Throwable t) {
			return null;
		}
		long now = System.currentTimeMillis();
		if (!pos.equals(asked) && (!busy || now - busySince > 20_000)) ask(pos);
		JsonObject r = result;
		if (r == null || !r.has("foe") || !r.get("foe").isJsonObject()) return null;
		return foeKey(f).equals(str(r.getAsJsonObject("foe"), "uuid")) ? r : null;
	}

	@SuppressWarnings("unchecked")
	private static void ask(String pos) {
		asked = pos;
		busy = true;
		busySince = System.currentTimeMillis();
		try {
			CompletableFuture<String> cf = (CompletableFuture<String>) numbers.invoke(null, pos);
			cf.whenComplete((s, t) -> {
				busy = false;
				if (t != null || s == null) {
					state = "failed";
					return;
				}
				try {
					JsonObject o = JsonParser.parseString(s).getAsJsonObject();
					if (o.has("error")) {
						String err = String.valueOf(o.get("error"));
						if (!state.startsWith("error")) PoxMon.LOG.info("PoxMon: PoxBattle's engine: {}", err);
						state = "error";
						// no old numbers for a new position: the estimate stands in
						result = null;
						if (err.contains("without a source") && !noField) {
							noField = true;
							asked = "";
						}
						return;
					}
					result = o;
					answered = pos;
					state = "ready";
				} catch (Throwable e) {
					state = "error";
				}
			});
		} catch (Throwable t) {
			busy = false;
			state = "error";
		}
	}

	static String foeKey(Fight f) {
		return "foe-" + f.foeUuid;
	}

	// ------------------------------------------------------------------ position

	static String position(Fight f) {
		JsonObject pos = new JsonObject();
		JsonArray mine = new JsonArray();
		boolean activeIn = false;
		for (Mon m : Cobble.party()) {
			boolean active = f.me.uuid != null && f.me.uuid.equals(m.uuid);
			activeIn |= active;
			mine.add(own(f, m, active));
		}
		if (!activeIn) mine.add(own(f, f.me, true));
		JsonObject my = new JsonObject();
		my.add("team", mine);
		conditions(my, BattleLog.allySide);
		pos.add("mine", my);

		JsonObject foe = new JsonObject();
		foe.addProperty("uuid", foeKey(f));
		foe.addProperty("species", f.foeShowdown);
		foe.addProperty("level", f.foeLevel);
		foe.addProperty("hp", Math.round(f.foeHp * 1000) / 1000.0);
		String st = status(f.foeStatus);
		if (!st.isEmpty()) foe.addProperty("status", st);
		foe.addProperty("active", true);
		foe.add("boosts", boosts(f.foeStages));
		BattleLog.Seen seen = BattleLog.of(f.foeName);
		if (!seen.abilityId.isEmpty()) foe.addProperty("ability", seen.abilityId);
		if (!seen.itemId.isEmpty()) foe.addProperty("item", seen.itemId);
		else if (f.wild) foe.addProperty("item", ""); // wild Pokemon: no guessed item (Eviolite, Scarf ...)
		if (f.wild) {
			// wild Pokemon are not trained: no EVs (nature unknown: neutral)
			JsonObject evs = new JsonObject();
			for (String k : new String[] {"hp", "atk", "def", "spa", "spd", "spe"}) evs.addProperty(k, 0);
			foe.add("evs", evs);
		}
		if (!seen.moveIds.isEmpty()) {
			JsonArray mv = new JsonArray();
			for (String id : seen.moveIds) if (mv.size() < 4) mv.add(id);
			foe.add("moves", mv);
		}
		JsonArray ft = new JsonArray();
		ft.add(foe);
		JsonObject fo = new JsonObject();
		fo.add("team", ft);
		conditions(fo, BattleLog.foeSide);
		pos.add("foe", fo);
		String w = switch (BattleLog.weather) {
			case "rain" -> "raindance";
			case "sun" -> "sunnyday";
			case "sand" -> "sandstorm";
			case "hail" -> "hail";
			case "snow" -> "snow";
			default -> "";
		};
		if (!w.isEmpty() && !noField) pos.addProperty("weather", w);
		if (!BattleLog.terrain.isEmpty() && !noField) pos.addProperty("terrain", BattleLog.terrain + "terrain");
		pos.addProperty("wild", f.wild);
		return pos.toString();
	}

	private static JsonObject own(Fight f, Mon m, boolean active) {
		JsonObject o = new JsonObject();
		o.addProperty("uuid", String.valueOf(m.uuid));
		Object form = m.raw == null ? null : R.call(m.raw, "getForm");
		String sp = form == null ? "" : R.str(R.call(form, "showdownId"));
		o.addProperty("species", sp.isEmpty() ? m.speciesName : sp);
		o.addProperty("level", m.level);
		o.addProperty("nature", m.effectiveNature().toLowerCase(Locale.ROOT));
		if (!m.abilityId.isEmpty()) o.addProperty("ability", m.abilityId);
		o.addProperty("item", itemId(m));
		JsonArray mv = new JsonArray();
		Object ms = m.raw == null ? null : R.call(R.call(m.raw, "getMoveSet"), "getMoves");
		if (ms instanceof List<?> l) for (Object x : l) {
			Object t = R.call(x, "getTemplate");
			String id = R.str(R.call(t != null ? t : x, "getName"));
			if (!id.isEmpty()) mv.add(id);
		}
		o.add("moves", mv);
		JsonObject evs = new JsonObject(), ivs = new JsonObject();
		String[] k = {"hp", "atk", "def", "spa", "spd", "spe"};
		for (int i = 0; i < 6; i++) {
			evs.addProperty(k[i], m.evs[i]);
			ivs.addProperty(k[i], m.ivs[i]);
		}
		o.add("evs", evs);
		o.add("ivs", ivs);
		double hp;
		String st;
		if (active) {
			hp = f.myHp;
			st = status(f.myStatus);
			o.add("boosts", boosts(f.myStages));
		} else {
			float cur = R.f(R.call(m.raw, "getCurrentHealth"), 1), max = R.f(R.call(m.raw, "getHp"), 0);
			hp = max > 0 ? cur / max : 1;
			Object ps = R.call(m.raw, "getStatus");
			st = ps == null ? "" : status(R.str(R.call(R.call(ps, "getStatus"), "getName")));
		}
		o.addProperty("hp", Math.round(hp * 1000) / 1000.0);
		if (!st.isEmpty()) o.addProperty("status", st);
		o.addProperty("active", active);
		o.addProperty("fainted", hp <= 0);
		int fr = m.raw == null ? -1 : R.i(R.call(m.raw, "getFriendship"), -1);
		if (fr >= 0) o.addProperty("happiness", fr);
		return o;
	}

	private static String itemId(Mon m) {
		Object held = m.raw == null ? null : R.call(m.raw, "heldItemNoCopy$common");
		if (held == null && m.raw != null) held = R.call(m.raw, "heldItem");
		if (!(held instanceof ItemStack st) || st.isEmpty()) return "";
		return Registries.ITEM.getId(st.getItem()).getPath().replaceAll("[^a-z0-9]", "");
	}

	private static JsonObject boosts(int[] s) {
		JsonObject b = new JsonObject();
		String[] k = {"atk", "def", "spa", "spd", "spe", "accuracy", "evasion"};
		for (int i = 0; i < 7; i++) if (s[i] != 0) b.addProperty(k[i], s[i]);
		return b;
	}

	private static void conditions(JsonObject side, java.util.Set<String> set) {
		if (set.isEmpty()) return;
		JsonArray a = new JsonArray();
		for (String c : set) {
			JsonObject o = new JsonObject();
			o.addProperty("id", c);
			a.add(o);
		}
		side.add("conditions", a);
	}

	/** Cobblemon's status name ("burn", "paralysis", "poisonbadly" ...) as the engine's id. */
	static String status(String s) {
		String l = s == null ? "" : s.toLowerCase(Locale.ROOT);
		if (l.isEmpty()) return "";
		if (l.contains("badly") || l.contains("toxic")) return "tox";
		if (l.contains("poison")) return "psn";
		if (l.contains("burn")) return "brn";
		if (l.contains("paraly")) return "par";
		if (l.contains("sleep")) return "slp";
		if (l.contains("frozen") || l.contains("freeze")) return "frz";
		return "";
	}

	// ------------------------------------------------------------------ reading the answer

	/** The answer's entry for one of your Pokemon (by its id), or null. */
	static JsonObject mine(JsonObject r, java.util.UUID uuid) {
		if (r == null || uuid == null || !r.has("mine")) return null;
		for (JsonElement e : r.getAsJsonArray("mine"))
			if (e.isJsonObject() && uuid.toString().equals(str(e.getAsJsonObject(), "uuid"))) return e.getAsJsonObject();
		return null;
	}

	/** One move of a list ("moves" or "theirs") by its id. */
	static JsonObject move(JsonObject entry, String list, String id) {
		if (entry == null || id == null || !entry.has(list)) return null;
		String want = id.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
		for (JsonElement e : entry.getAsJsonArray(list))
			if (e.isJsonObject() && want.equals(str(e.getAsJsonObject(), "id"))) return e.getAsJsonObject();
		return null;
	}

	static String str(JsonObject o, String k) {
		return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : "";
	}

	static double num(JsonObject o, String k) {
		return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsDouble() : 0;
	}

	static boolean flag(JsonObject o, String k) {
		return o != null && o.has(k) && o.get(k).isJsonPrimitive() && o.get(k).getAsBoolean();
	}
}
