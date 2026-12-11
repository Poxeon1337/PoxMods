package dev.pox.poxjournal.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Things that happened to the player, shared between Pox mods. A mod that notices
 * something {@link #post(Event) posts} it once; any mod can {@link #listen(Listener) listen} instead of hooking the
 * same place a second time.
 *
 * the shared itself posts {@link #DEATH} (the server's death message for the player, also with instant respawn) and
 * {@link #PICTURE} (screenshots saved with the game's screenshot key). Other mods post their own kinds, e.g. a map
 * mod a new {@link #WAYPOINT}, a picture mod its own pictures.
 *
 * Call on the client thread. API rule: methods and kinds are only ever added.
 */
public final class PoxEvents {
	private PoxEvents() {}

	/** The player died. Title: the death message ("Benny was slain by Zombie"); position: where he stood. */
	public static final String DEATH = "death";
	/** A picture was saved. Data "file": the file name in the game's screenshots folder. */
	public static final String PICTURE = "picture";
	/** The player made a waypoint. Title: its name. */
	public static final String WAYPOINT = "waypoint";

	/** One thing that happened. Build it with {@link #of(String, String)} and the setters. */
	public static final class Event {
		private final String type, title;
		private long time = System.currentTimeMillis();
		private String detail = "", dimension, source = "";
		private int x, y, z;
		private boolean hasPos;
		private final Map<String, String> data = new LinkedHashMap<>();

		private Event(String type, String title) {
			this.type = type == null ? "" : type;
			this.title = title == null ? "" : title;
		}

		public static Event of(String type, String title) {
			return new Event(type, title);
		}

		/** Where it happened (dimension id like "minecraft:overworld"). */
		public Event at(String dimension, int x, int y, int z) {
			this.dimension = dimension;
			this.x = x;
			this.y = y;
			this.z = z;
			this.hasPos = true;
			return this;
		}

		/** A second, smaller line. */
		public Event detail(String detail) {
			this.detail = detail == null ? "" : detail;
			return this;
		}

		/** Mod id of the mod that posted it. */
		public Event source(String modId) {
			this.source = modId == null ? "" : modId;
			return this;
		}

		public Event data(String key, String value) {
			if (key != null && value != null) data.put(key, value);
			return this;
		}

		public String type() { return type; }
		public String title() { return title; }
		public String detail() { return detail; }
		public long time() { return time; }
		public String source() { return source; }
		public boolean hasPos() { return hasPos; }
		public String dimension() { return dimension; }
		public int x() { return x; }
		public int y() { return y; }
		public int z() { return z; }
		public String data(String key) { return data.get(key); }
		public Map<String, String> data() { return Collections.unmodifiableMap(data); }
	}

	public interface Listener {
		void on(Event e);
	}

	/** Listeners as plain consumers of an event map (shared through Share, so all Pox mods hear each other). */
	private static final List<java.util.function.Consumer<Map<String, Object>>> LISTENERS = Share.get("poxmods:events/listeners/v1", CopyOnWriteArrayList::new);
	private static final List<Map<String, Object>> RECENT = Share.get("poxmods:events/recent/v1", ArrayList::new);

	private static Map<String, Object> toMap(Event e) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("type", e.type);
		m.put("title", e.title);
		m.put("time", e.time);
		m.put("detail", e.detail);
		m.put("source", e.source);
		if (e.hasPos) m.put("pos", new Object[] {e.dimension, e.x, e.y, e.z});
		m.put("data", new LinkedHashMap<>(e.data));
		return m;
	}

	@SuppressWarnings("unchecked")
	private static Event fromMap(Map<String, Object> m) {
		Event e = new Event((String) m.get("type"), (String) m.get("title"));
		e.time = (Long) m.get("time");
		e.detail((String) m.get("detail")).source((String) m.get("source"));
		Object[] p = (Object[]) m.get("pos");
		if (p != null) e.at((String) p[0], (Integer) p[1], (Integer) p[2], (Integer) p[3]);
		for (Map.Entry<String, String> d : ((Map<String, String>) m.get("data")).entrySet()) e.data(d.getKey(), d.getValue());
		return e;
	}

	public static void listen(Listener l) {
		if (l != null) LISTENERS.add(m -> l.on(fromMap(m)));
	}

	/** Tells every listener. A broken listener never stops the others or the poster. */
	public static void post(Event e) {
		if (e == null) return;
		Map<String, Object> m = toMap(e);
		synchronized (RECENT) {
			RECENT.add(m);
			while (RECENT.size() > 50) RECENT.remove(0);
		}
		for (java.util.function.Consumer<Map<String, Object>> l : LISTENERS) {
			try {
				l.accept(m);
			} catch (Throwable t) {
				// a broken listener must not break the others
			}
		}
	}

	/** The last 50 events (oldest first), for mods that look now and then instead of listening. */
	public static List<Event> recent() {
		List<Event> out = new ArrayList<>();
		synchronized (RECENT) {
			for (Map<String, Object> m : RECENT) out.add(fromMap(m));
		}
		return out;
	}
}
