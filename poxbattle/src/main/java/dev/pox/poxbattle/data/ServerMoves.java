package dev.pox.poxbattle.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.pox.poxbattle.PoxBattle;
import dev.pox.poxbattle.engine.Engine;
import net.minecraft.client.MinecraftClient;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * The learnsets the game itself uses: Cobblemon's species data as the server sent it on joining (level-up, TM and egg
 * moves of every Pokemon and form). The calculator's data file does not know every move a Pokemon gets on the server
 * (egg moves above all), so this is laid over it. Read a few seconds after joining a server, saved to
 * cache/server/learnsets.json and used from there when not connected. Read-only, nothing is sent.
 */
public final class ServerMoves {
	private ServerMoves() {}

	private static Object readFor;        // the connection the lists were read for
	private static int wait;
	private static boolean liveApplied;
	private static volatile String live;  // read in this game session (used when the data loads after joining)
	/** Pokemon with a server learnset in the engine right now; 0 = only the calculator's data. */
	public static volatile int count;
	/** Counts up whenever the lists in the engine changed: windows that cached learn data ask again. */
	public static volatile int version;

	private static Path file() { return PoxBattle.dir().resolve("cache").resolve("server").resolve("learnsets.json"); }

	/** Client tick: after joining a server (once per connection, when Cobblemon's species are there). */
	public static void tick(MinecraftClient mc) {
		// what was read goes into the engine as soon as its data is loaded (that can be before or after joining)
		if (live != null && !liveApplied && Data.get().loaded()) {
			liveApplied = true;
			Engine.get().call("serverLearnsets", live).whenComplete((n, err) -> {
				if (err != null) PoxBattle.LOG.warn("PoxBattle: the server's learnsets were not taken ({})", err.toString());
				else applied(n);
			});
		}
		Object conn = mc.getNetworkHandler();
		if (conn == null || mc.world == null) { wait = 0; return; }
		if (conn == readFor || ++wait < 100) return;
		wait = 0;
		try {
			String json = read();
			if (json == null) return;   // Cobblemon's species are not there yet: again in a moment
			readFor = conn;
			if (mc.getCurrentServerEntry() != null) {
				Files.createDirectories(file().getParent());
				Files.writeString(file(), json, StandardCharsets.UTF_8);
			}
			live = json;
			liveApplied = false;
		} catch (Throwable t) {
			readFor = conn;
			PoxBattle.LOG.warn("PoxBattle: the server's learnsets could not be read ({})", t.toString());
		}
	}

	/** While the data loads (engine worker): the saved copy of the last server visit. */
	public static void applySaved(Engine e) {
		try {
			if (live != null) return;   // read in this session: the tick puts it in
			if (Files.exists(file())) applied(e.now("serverLearnsets", Files.readString(file(), StandardCharsets.UTF_8)));
		} catch (Throwable t) {
			PoxBattle.LOG.warn("PoxBattle: saved server learnsets could not be used ({})", t.toString());
		}
	}

	private static void applied(String n) {
		try { count = Integer.parseInt(n.trim()); } catch (Exception ignored) {}
		version++;
		if (Data.get().loaded()) Data.get().refreshLearnable();
	}

	/** Test bench: reads now and says what came out. */
	public static String benchRead() {
		MinecraftClient mc = MinecraftClient.getInstance();
		try {
			String json = read();
			return "connection " + (mc.getNetworkHandler() != null) + ", world " + (mc.world != null) + ", read " + (json == null ? "nothing" : json.length() + " chars, "
				+ com.google.gson.JsonParser.parseString(json).getAsJsonObject().size() + " Pokemon") + ", in the engine " + count
				+ " | read by the tick " + (live != null) + ", handed on " + liveApplied + ", data loaded " + Data.get().loaded();
		} catch (Throwable t) {
			return "failed: " + t;
		}
	}

	private static Object call(Object o, String m) throws Exception {
		Method x = o.getClass().getMethod(m);
		x.setAccessible(true);
		return x.invoke(o);
	}

	/** {showdownId: {L: {move: level}, M: [..], E: [..]}} from Cobblemon's species registry, or null without Cobblemon / before it is filled. */
	static String read() throws Exception {
		Class<?> reg = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies", false, ServerMoves.class.getClassLoader());
		Collection<?> all = (Collection<?>) reg.getMethod("getSpecies").invoke(null);
		if (all == null || all.isEmpty()) return null;
		JsonObject out = new JsonObject();
		for (Object sp : all) {
			put(out, (String) call(sp, "showdownId"), call(sp, "getMoves"));
			for (Object form : (List<?>) call(sp, "getForms")) put(out, (String) call(form, "showdownId"), call(form, "getMoves"));
		}
		return out.size() == 0 ? null : out.toString();
	}

	private static void put(JsonObject out, String id, Object learnset) throws Exception {
		if (id == null || id.isEmpty() || learnset == null || out.has(id)) return;
		JsonObject o = new JsonObject(), lv = new JsonObject();
		for (Map.Entry<?, ?> e : ((Map<?, ?>) call(learnset, "getLevelUpMoves")).entrySet())
			for (Object mv : (List<?>) e.getValue()) { String n = (String) call(mv, "getName"); if (!lv.has(n)) lv.addProperty(n, (Integer) e.getKey()); }
		JsonArray tm = new JsonArray(), egg = new JsonArray();
		for (Object mv : (List<?>) call(learnset, "getTmMoves")) tm.add((String) call(mv, "getName"));
		for (Object mv : (List<?>) call(learnset, "getEggMoves")) egg.add((String) call(mv, "getName"));
		if (lv.size() == 0 && tm.isEmpty() && egg.isEmpty()) return;
		o.add("L", lv); o.add("M", tm); o.add("E", egg);
		out.add(id, o);
	}
}
