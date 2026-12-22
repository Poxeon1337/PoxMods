package dev.pox.poxmon.pc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.pox.poxmon.cobble.PcStore;
import dev.pox.poxmon.cobble.PcStore.Pos;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Where Pokemon taken out of the PC came from (1.25.2, owner 2026-12-22: "move the Pokemon back to their places after
 * taking them out"). Every Pokemon the PC has shown keeps its last PC place in memory; when it turns up in the party
 * (dragged there, a team swap, Cobblemon's own PC ...) that place becomes its home, saved in
 * {@code config/poxmon/homes.json}. Back in the PC anywhere, it has no home any more. The PC draws a grey picture of
 * each home's Pokemon there and "Put back" moves them home.
 */
public final class Homes {
	private Homes() {}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("poxmon").resolve("homes.json");
	/** Most homes kept (oldest go first). */
	static final int MAX = 400;

	private static Map<UUID, Pos> homes;
	/** The last PC place of every Pokemon the PC has shown (this game only). */
	private static final Map<UUID, Pos> LAST = new HashMap<>();
	/**
	 * Sent into the party on purpose by Put back (no free PC place for it): no home this time. The value turns true once
	 * it is in the party; back in the PC after that, it counts like any other Pokemon again.
	 */
	private static final Map<UUID, Boolean> NO_HOME = new HashMap<>();

	private static final class Data {
		Map<String, int[]> homes = new LinkedHashMap<>();
	}

	private static Map<UUID, Pos> homes() {
		if (homes == null) {
			homes = new LinkedHashMap<>();
			try {
				if (Files.exists(FILE)) {
					Data d = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), Data.class);
					if (d != null && d.homes != null) for (Map.Entry<String, int[]> e : d.homes.entrySet()) {
						int[] v = e.getValue();
						if (v != null && v.length == 2 && v[0] >= 0 && v[1] >= 0) homes.put(UUID.fromString(e.getKey()), new Pos(v[0], v[1]));
					}
				}
			} catch (Exception ignored) {}
		}
		return homes;
	}

	private static void save() {
		try {
			Data d = new Data();
			for (Map.Entry<UUID, Pos> e : homes().entrySet()) d.homes.put(e.getKey().toString(), new int[] {e.getValue().box(), e.getValue().slot()});
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(d), StandardCharsets.UTF_8);
		} catch (Exception ignored) {}
	}

	/** Looks at where every Pokemon is now (PC and party) and updates the homes. */
	public static void track(Map<UUID, Pos> where) {
		if (where == null || where.isEmpty()) return;
		Map<UUID, Pos> h = homes();
		boolean changed = false;
		for (Map.Entry<UUID, Pos> e : where.entrySet()) {
			UUID u = e.getKey();
			Pos p = e.getValue();
			if (!p.party()) {
				if (Boolean.TRUE.equals(NO_HOME.get(u))) NO_HOME.remove(u);
				LAST.put(u, p);
				if (h.remove(u) != null) changed = true;
			} else if (NO_HOME.containsKey(u)) {
				NO_HOME.put(u, true);
			} else if (!h.containsKey(u)) {
				Pos last = LAST.get(u);
				if (last != null) {
					h.put(u, last);
					changed = true;
				}
			}
		}
		while (h.size() > MAX) {
			h.remove(h.keySet().iterator().next());
			changed = true;
		}
		if (changed) save();
	}

	/** The PC place {@code u} came from, or null. */
	public static Pos home(UUID u) {
		return u == null ? null : homes().get(u);
	}

	/** {@code u} goes into the party on purpose (no free PC place for it): it gets no home. */
	static void noHome(UUID u) {
		NO_HOME.put(u, false);
		if (homes().remove(u) != null) save();
	}

	/** The party Pokemon whose home is {@code p}, or null. */
	static Object partyMonHome(PcStore store, Pos p) {
		for (int i = 0; i < store.partySize(); i++) {
			Object o = store.at(new Pos(PcStore.PARTY, i));
			UUID u = PcStore.uuid(o);
			if (u != null && p.equals(home(u))) return o;
		}
		return null;
	}

	/** How many party Pokemon have a home in a PC that has it. */
	static int waiting(PcStore store) {
		int n = 0;
		for (int i = 0; i < store.partySize(); i++) {
			Pos h = home(PcStore.uuid(store.at(new Pos(PcStore.PARTY, i))));
			if (h != null && h.box() < store.boxes() && h.slot() < store.boxSize(h.box())) n++;
		}
		return n;
	}
}
