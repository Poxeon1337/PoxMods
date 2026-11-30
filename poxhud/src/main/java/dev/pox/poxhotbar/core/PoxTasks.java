package dev.pox.poxhotbar.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/** Task lists a Pox mod offers to a to-do list (PoxHud), shared through {@link Share}. */
public final class PoxTasks {
	private PoxTasks() {}

	public record Task(String text, boolean done, String itemId, int needed) {
		public static Task text(String text, boolean done) {
			return new Task(text, done, null, 0);
		}

		public static Task item(String text, String itemId, int needed) {
			return new Task(text, false, itemId, needed);
		}
	}

	public record TaskList(String id, String title, List<Task> tasks) {}

	public interface Provider {
		List<TaskList> lists();

		default boolean setDone(String listId, int index, boolean done) {
			return false;
		}
	}

	public record Source(String modId, String modName, TaskList list) {}

	/**
	 * Per mod id: {name, function}. The function takes {"lists"} and returns lists as {id, title, tasks} with tasks as
	 * {text, done, itemId, needed}, or takes {"done", listId, index, done} and returns a Boolean.
	 */
	private static final Map<String, Object[]> PROVIDERS = Share.get("poxmods:tasks/v1", ConcurrentHashMap::new);

	public static void register(String modId, String modName, Provider p) {
		if (modId == null || p == null) return;
		Function<Object[], Object> f = a -> {
			if ("done".equals(a[0])) return p.setDone((String) a[1], (Integer) a[2], (Boolean) a[3]);
			List<Object[]> out = new ArrayList<>();
			for (TaskList l : p.lists()) {
				List<Object[]> tasks = new ArrayList<>();
				for (Task t : l.tasks()) tasks.add(new Object[] {t.text(), t.done(), t.itemId(), t.needed()});
				out.add(new Object[] {l.id(), l.title(), tasks});
			}
			return out;
		};
		PROVIDERS.put(modId, new Object[] {modName == null ? modId : modName, f});
	}

	@SuppressWarnings("unchecked")
	public static List<Source> all() {
		if (PROVIDERS.isEmpty()) return Collections.emptyList();
		List<Source> out = new ArrayList<>();
		for (Map.Entry<String, Object[]> e : PROVIDERS.entrySet()) {
			try {
				List<Object[]> lists = (List<Object[]>) ((Function<Object[], Object>) e.getValue()[1]).apply(new Object[] {"lists"});
				if (lists == null) continue;
				for (Object[] l : lists) {
					List<Task> tasks = new ArrayList<>();
					for (Object[] t : (List<Object[]>) l[2]) tasks.add(new Task((String) t[0], (Boolean) t[1], (String) t[2], (Integer) t[3]));
					out.add(new Source(e.getKey(), (String) e.getValue()[0], new TaskList((String) l[0], (String) l[1], tasks)));
				}
			} catch (Throwable t) {
				// a broken provider must not break the reader
			}
		}
		return out;
	}

	@SuppressWarnings("unchecked")
	public static boolean setDone(String modId, String listId, int index, boolean done) {
		Object[] p = modId == null ? null : PROVIDERS.get(modId);
		if (p == null) return false;
		try {
			return Boolean.TRUE.equals(((Function<Object[], Object>) p[1]).apply(new Object[] {"done", listId, index, done}));
		} catch (Throwable t) {
			return false;
		}
	}
}
