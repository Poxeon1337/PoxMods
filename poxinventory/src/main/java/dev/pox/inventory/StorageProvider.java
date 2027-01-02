package dev.pox.inventory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Offers the storage memory to other Pox mods through {@code PoxStorage} (material lists, to-do lists ...),
 * so they need no second chest memory. Built at most once a second. Containers without a fixed place (ender chest
 * "*ender", others) get a dimension starting with "*".
 */
final class StorageProvider implements dev.pox.inventory.core.PoxStorage.Provider {
	private List<dev.pox.inventory.core.PoxStorage.Container> cache = List.of();
	private long builtAt;

	static void install() {
		dev.pox.inventory.core.PoxStorage.register(new StorageProvider());
	}

	@Override
	public List<dev.pox.inventory.core.PoxStorage.Container> containers() {
		long now = System.currentTimeMillis();
		if (now - builtAt < 1000) return cache;
		builtAt = now;
		List<dev.pox.inventory.core.PoxStorage.Container> out = new ArrayList<>();
		for (StorageMemory.Entry e : StorageMemory.all()) {
			Map<String, Integer> items = new HashMap<>();
			for (StorageMemory.Rec r : e.items) if (r.id != null && r.count > 0) items.merge(r.id, r.count, Integer::sum);
			int x = 0, y = 0, z = 0;
			String dim = e.dim;
			if (e.pos == StorageMemory.NONE && dim != null && !dim.startsWith("*")) dim = "*" + dim; // no fixed place
			if (e.pos != StorageMemory.NONE) {
				var p = e.blockPos();
				x = p.getX();
				y = p.getY();
				z = p.getZ();
			}
			out.add(new dev.pox.inventory.core.PoxStorage.Container(dim, x, y, z, e.time, Map.copyOf(items)));
		}
		cache = List.copyOf(out);
		return cache;
	}

}
