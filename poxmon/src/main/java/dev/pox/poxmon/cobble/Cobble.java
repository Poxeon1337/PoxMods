package dev.pox.poxmon.cobble;

import net.fabricmc.loader.api.FabricLoader;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Entry to Cobblemon's client state (party, PC, battle). Everything by reflection; null / empty when missing. */
public final class Cobble {
	private Cobble() {}

	public static final boolean LOADED = FabricLoader.getInstance().isModLoaded("cobblemon");

	private static Object client;

	public static Object client() {
		if (!LOADED) return null;
		if (client == null) client = R.staticField("com.cobblemon.mod.common.client.CobblemonClient", "INSTANCE");
		return client;
	}

	public static Object storage() {
		return R.call(client(), "getStorage");
	}

	/** The party as snapshots (empty slots left out). */
	public static List<Mon> party() {
		List<Mon> out = new ArrayList<>();
		Object party = R.call(storage(), "getParty");
		Object slots = R.call(party, "getSlots");
		if (slots instanceof List<?> l) for (Object p : l) {
			Mon m = Mon.of(p);
			if (m != null) out.add(m);
		}
		return out;
	}

	/** Every PC Pokemon the client knows (Cobblemon sends the player's whole PC when joining). */
	public static List<Mon> pc() {
		List<Mon> out = new ArrayList<>();
		Object pcs = R.call(storage(), "getPcStores");
		if (!(pcs instanceof Map<?, ?> map)) return out;
		for (Object pc : map.values()) {
			Object boxes = R.call(pc, "getBoxes");
			if (!(boxes instanceof List<?> bl)) continue;
			for (int b = 0; b < bl.size(); b++) {
				Object slots = R.call(bl.get(b), "getSlots");
				if (!(slots instanceof List<?> sl)) continue;
				for (int s = 0; s < sl.size(); s++) {
					Mon m = Mon.of(sl.get(s));
					if (m == null) continue;
					m.box = b;
					m.slot = s;
					out.add(m);
				}
			}
			break; // the player's own PC
		}
		return out;
	}

	public static int boxCount() {
		Object pcs = R.call(storage(), "getPcStores");
		if (!(pcs instanceof Map<?, ?> map) || map.isEmpty()) return 0;
		Object boxes = R.call(map.values().iterator().next(), "getBoxes");
		return boxes instanceof List<?> l ? l.size() : 0;
	}

	/** Party + PC. */
	public static List<Mon> all() {
		List<Mon> l = party();
		l.addAll(pc());
		return l;
	}

	public static Object battle() {
		return R.call(client(), "getBattle");
	}
}
