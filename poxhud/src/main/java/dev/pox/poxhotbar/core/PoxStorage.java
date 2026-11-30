package dev.pox.poxhotbar.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/** Chest contents one Pox mod remembers, for the others (shared through {@link Share}). */
public final class PoxStorage {
	private PoxStorage() {}

	public record Container(String dimension, int x, int y, int z, long seenAt, Map<String, Integer> items) {}

	public interface Provider {
		List<Container> containers();
	}

	/** Providers as plain suppliers of {dimension, x, y, z, seenAt, items}. */
	private static final List<Supplier<List<Object[]>>> PROVIDERS = Share.get("poxmods:storage/v1", CopyOnWriteArrayList::new);

	public static void register(Provider p) {
		if (p == null) return;
		PROVIDERS.add(() -> {
			List<Object[]> out = new ArrayList<>();
			for (Container c : p.containers()) out.add(new Object[] {c.dimension(), c.x(), c.y(), c.z(), c.seenAt(), c.items()});
			return out;
		});
	}

	public static boolean available() {
		return !PROVIDERS.isEmpty();
	}

	@SuppressWarnings("unchecked")
	public static List<Container> containers() {
		if (PROVIDERS.isEmpty()) return Collections.emptyList();
		List<Container> out = new ArrayList<>();
		for (Supplier<List<Object[]>> p : PROVIDERS) {
			try {
				List<Object[]> l = p.get();
				if (l != null) for (Object[] c : l)
					out.add(new Container((String) c[0], (Integer) c[1], (Integer) c[2], (Integer) c[3], (Long) c[4], (Map<String, Integer>) c[5]));
			} catch (Throwable t) {
				// a broken provider must not break the reader
			}
		}
		return out;
	}

	public static int count(String itemId) {
		int n = 0;
		for (Container c : containers()) n += c.items().getOrDefault(itemId, 0);
		return n;
	}
}
