package dev.pox.poxjournal.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** Marks one mod gives and a map mod draws, shared between the mods through {@link Share} (only Java types). */
public final class PoxMapMarks {
	private PoxMapMarks() {}

	public record Mark(String dimension, int x, int y, int z, int rgb, String label) {}

	public interface Source {
		List<Mark> marks(String dimension);
	}

	public interface Viewer {
		boolean show(String dimension, int x, int y, int z);
	}

	/** Sources as functions dimension -> list of {dimension, x, y, z, rgb, label}. */
	private static final Map<String, Function<String, List<Object[]>>> SOURCES = Share.get("poxmods:mapmarks/v1", ConcurrentHashMap::new);
	/** Viewers as functions of {dimension, x, y, z} returning a Boolean. */
	private static final List<Function<Object[], Object>> VIEWERS = Share.get("poxmods:mapviewers/v1", CopyOnWriteArrayList::new);

	public static void source(String owner, Source s) {
		if (s == null) {
			SOURCES.remove(owner);
			return;
		}
		SOURCES.put(owner, dim -> {
			List<Object[]> out = new ArrayList<>();
			for (Mark m : s.marks(dim)) out.add(new Object[] {m.dimension(), m.x(), m.y(), m.z(), m.rgb(), m.label()});
			return out;
		});
	}

	public static List<Mark> marks(String dimension) {
		List<Mark> out = new ArrayList<>();
		for (Function<String, List<Object[]>> s : SOURCES.values()) {
			try {
				for (Object[] a : s.apply(dimension))
					out.add(new Mark((String) a[0], (Integer) a[1], (Integer) a[2], (Integer) a[3], (Integer) a[4], (String) a[5]));
			} catch (Throwable t) {
				// a broken source must not break the map
			}
		}
		return out;
	}

	public static void registerViewer(Viewer v) {
		if (v != null) VIEWERS.add(a -> v.show((String) a[0], (Integer) a[1], (Integer) a[2], (Integer) a[3]));
	}

	public static boolean canShow() {
		return !VIEWERS.isEmpty();
	}

	public static boolean show(String dimension, int x, int y, int z) {
		for (Function<Object[], Object> v : VIEWERS) {
			try {
				if (Boolean.TRUE.equals(v.apply(new Object[] {dimension, x, y, z}))) return true;
			} catch (Throwable t) {
				// a broken viewer must not break the caller
			}
		}
		return false;
	}
}
