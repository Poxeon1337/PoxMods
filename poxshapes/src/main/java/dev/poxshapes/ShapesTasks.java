package dev.poxshapes;

import dev.poxshapes.shape.Shape;

import java.util.ArrayList;
import java.util.List;

/**
 * Offers the Plan tab's projects to a to-do display through {@code PoxTasks}: each project is a list with its
 * to-do lines (tickable) and the blocks its shapes still need (item tasks). Material lists are built at most every 3 s.
 */
final class ShapesTasks implements dev.poxshapes.core.PoxTasks.Provider {
	private List<dev.poxshapes.core.PoxTasks.TaskList> cache = List.of();
	private long builtAt;

	static void install() {
		dev.poxshapes.core.PoxTasks.register("poxshapes", "PoxShapes", new ShapesTasks());
	}

	@Override
	public List<dev.poxshapes.core.PoxTasks.TaskList> lists() {
		long now = System.currentTimeMillis();
		if (now - builtAt < 3000) return cache;
		builtAt = now;
		List<dev.poxshapes.core.PoxTasks.TaskList> out = new ArrayList<>();
		for (Plan.Project p : new ArrayList<>(Plan.projects)) {
			List<dev.poxshapes.core.PoxTasks.Task> tasks = new ArrayList<>();
			for (Plan.Item it : p.checklist) tasks.add(dev.poxshapes.core.PoxTasks.Task.text(it.text, it.done));
			// blocks the project's shapes still need (same numbers as the material list)
			java.util.Map<String, int[]> need = new java.util.LinkedHashMap<>();
			java.util.Map<String, String> names = new java.util.HashMap<>();
			for (Shape s : p.shapes()) {
				for (Materials.Row r : Materials.rows(s, false)) {
					if (r.itemId == null || r.left <= 0) continue;
					need.computeIfAbsent(r.itemId, k -> new int[1])[0] += r.left;
					names.putIfAbsent(r.itemId, r.name);
				}
			}
			for (var e : need.entrySet()) tasks.add(dev.poxshapes.core.PoxTasks.Task.item(names.get(e.getKey()), e.getKey(), e.getValue()[0]));
			if (!tasks.isEmpty()) out.add(new dev.poxshapes.core.PoxTasks.TaskList("project:" + p.name, p.name, List.copyOf(tasks)));
		}
		cache = List.copyOf(out);
		return cache;
	}

	@Override
	public boolean setDone(String listId, int index, boolean done) {
		for (Plan.Project p : Plan.projects) {
			if (!listId.equals("project:" + p.name)) continue;
			if (index < 0 || index >= p.checklist.size()) return false; // material lines cannot be ticked
			p.checklist.get(index).done = done;
			Plan.changed();
			builtAt = 0;
			return true;
		}
		return false;
	}
}
