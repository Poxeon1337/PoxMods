package dev.pox.inventory.core;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Names for block positions (e.g. a chest's label), shared by the Pox mods through {@link Share}. */
public final class PoxLabels {
	private PoxLabels() {}

	private static final Map<String, Map<String, String>> BY_OWNER = Share.get("poxmods:labels/v1", ConcurrentHashMap::new);
	private static final AtomicInteger VERSION = Share.get("poxmods:labels/version/v1", AtomicInteger::new);

	private static String key(String dimension, int x, int y, int z) {
		return dimension + "|" + x + "|" + y + "|" + z;
	}

	public static void put(String owner, String dimension, int x, int y, int z, String label) {
		Map<String, String> m = BY_OWNER.computeIfAbsent(owner, k -> new ConcurrentHashMap<>());
		String k = key(dimension, x, y, z);
		if (label == null || label.isEmpty()) {
			if (m.remove(k) != null) VERSION.incrementAndGet();
		} else if (!label.equals(m.put(k, label))) VERSION.incrementAndGet();
	}

	public static void clear(String owner) {
		Map<String, String> m = BY_OWNER.remove(owner);
		if (m != null && !m.isEmpty()) VERSION.incrementAndGet();
	}

	public static String get(String dimension, int x, int y, int z) {
		String k = key(dimension, x, y, z);
		for (Map<String, String> m : BY_OWNER.values()) {
			String s = m.get(k);
			if (s != null) return s;
		}
		return null;
	}

	public static int version() {
		return VERSION.get();
	}
}
