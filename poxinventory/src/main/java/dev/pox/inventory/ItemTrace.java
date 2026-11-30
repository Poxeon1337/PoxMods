package dev.pox.inventory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Item trace: a log of where an item was seen, stored, taken or lost.
 * Kept per world / server (config/poxinventory/storage/&lt;world&gt;.trace.json), newest last, capped.
 */
public final class ItemTrace {
	private ItemTrace() {}

	public static final class Event {
		public long time;
		public String id, name, what, where, dim;
		public long count, pos = StorageMemory.NONE;
	}

	private static final int MAX = 4000;
	private static String key;
	private static final List<Event> events = new ArrayList<>();
	private static boolean dirty;
	private static long lastSave;

	private static Path file(String k) {
		return Config.dir().resolve("storage").resolve(k + ".trace.json");
	}

	@SuppressWarnings("unchecked")
	private static boolean ensure() {
		String k = WorldKey.current();
		if (k == null) return false;
		if (k.equals(key)) return true;
		flush();
		key = k;
		events.clear();
		try {
			if (Files.exists(file(k))) {
				Object o = Json.parse(Files.readString(file(k), StandardCharsets.UTF_8));
				if (o instanceof List<?> l) {
					for (Object x : l) {
						Map<String, Object> m = (Map<String, Object>) x;
						Event e = new Event();
						e.time = Json.l(m, "t", 0);
						e.id = Json.s(m, "id", "");
						e.name = Json.s(m, "n", e.id);
						e.count = Json.l(m, "c", 0);
						e.what = Json.s(m, "w", "");
						e.where = Json.s(m, "at", null);
						e.dim = Json.s(m, "d", null);
						e.pos = Json.l(m, "p", StorageMemory.NONE);
						events.add(e);
					}
				}
			}
		} catch (Exception e) {
			PoxInventoryClient.LOG.warn("[PoxInventory] could not read item trace: " + e);
		}
		return true;
	}

	/** Adds an event. container may be null (e.g. lost items). */
	public static void add(String id, String name, long count, String what, StorageMemory.Entry container) {
		if (!Config.traceEnabled || !ensure()) return;
		Event e = new Event();
		e.time = System.currentTimeMillis();
		e.id = id;
		e.name = name;
		e.count = count;
		e.what = what;
		if (container != null) {
			e.where = StorageMemory.nameOf(container);
			e.dim = container.dim;
			e.pos = container.pos;
		}
		events.add(e);
		while (events.size() > MAX) events.remove(0);
		dirty = true;
		if (System.currentTimeMillis() - lastSave > 10_000) flush();
	}

	/** Events of one item, newest first. */
	public static List<Event> of(String id) {
		List<Event> out = new ArrayList<>();
		if (!ensure()) return out;
		for (int i = events.size() - 1; i >= 0; i--) if (events.get(i).id.equals(id)) out.add(events.get(i));
		return out;
	}

	public static void flush() {
		if (!dirty || key == null) return;
		dirty = false;
		lastSave = System.currentTimeMillis();
		List<Object> l = new ArrayList<>();
		for (Event e : events) {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("t", e.time);
			m.put("id", e.id);
			m.put("n", e.name);
			m.put("c", e.count);
			m.put("w", e.what);
			if (e.where != null) m.put("at", e.where);
			if (e.dim != null) m.put("d", e.dim);
			if (e.pos != StorageMemory.NONE) m.put("p", e.pos);
			l.add(m);
		}
		try {
			Path f = file(key);
			Files.createDirectories(f.getParent());
			Files.writeString(f, Json.write(l), StandardCharsets.UTF_8);
		} catch (Exception ex) {
			PoxInventoryClient.LOG.warn("[PoxInventory] could not save item trace: " + ex);
		}
	}

	public static void onLeave() {
		flush();
		key = null;
		events.clear();
	}
}
