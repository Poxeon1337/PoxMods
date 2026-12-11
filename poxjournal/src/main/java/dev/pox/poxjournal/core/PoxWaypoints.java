package dev.pox.poxjournal.core;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** Lets any Pox mod add a waypoint to a map mod that is installed (shared through {@link Share}). */
public final class PoxWaypoints {
	private PoxWaypoints() {}

	public interface Provider {
		boolean add(String name, String dimension, int x, int y, int z, int rgb);
	}

	/** Providers as functions of {name, dimension, x, y, z, rgb} returning a Boolean. */
	private static final List<Function<Object[], Object>> PROVIDERS = Share.get("poxmods:waypoints/v1", CopyOnWriteArrayList::new);

	public static void register(Provider p) {
		if (p != null) PROVIDERS.add(a -> p.add((String) a[0], (String) a[1], (Integer) a[2], (Integer) a[3], (Integer) a[4], (Integer) a[5]));
	}

	public static boolean available() {
		return !PROVIDERS.isEmpty();
	}

	public static boolean add(String name, String dimension, int x, int y, int z, int rgb) {
		for (Function<Object[], Object> p : PROVIDERS) {
			try {
				if (Boolean.TRUE.equals(p.apply(new Object[] {name, dimension, x, y, z, rgb}))) return true;
			} catch (Throwable t) {
				// a broken provider must not break the caller
			}
		}
		return false;
	}
}
