package dev.pox.poxhotbar.todo;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.pox.poxhotbar.editor.EditorGuard;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The to-do lists, one file per server (config/poxhud/todo/&lt;server&gt;.json). A server is its address, so switching
 * worlds / sub-servers on the same server keeps the lists. Singleplayer: one file per world folder.
 * Everything here runs on the client thread.
 */
public final class TodoStore {
	private TodoStore() {}

	// ------------------------------------------------------------------ data (plain fields for Gson)

	public static final class Data {
		public int version = 1;
		public String name = "";
		public List<TList> lists = new ArrayList<>();
		public String selected;
	}

	public static final class TList {
		public String id = UUID.randomUUID().toString().substring(0, 8);
		public String title = "List";
		public boolean hud = true;
		public List<Entry> entries = new ArrayList<>();

		public int doneCount() {
			int n = 0;
			for (Entry e : entries) if (!e.isNote() && e.done) n++;
			return n;
		}

		public int taskCount() {
			int n = 0;
			for (Entry e : entries) if (!e.isNote()) n++;
			return n;
		}
	}

	/** kind: "task" (tick by hand), "note" (no tick), "goal" (item goal, ticks itself when enough is in the inventory). */
	public static final class Entry {
		public String kind = "task";
		public String text = "";
		public boolean done;
		// goal
		public String item;
		public int count;
		public String recipe;      // recipe id, null: collect only
		public int yield = 1;      // items one craft makes
		public List<Part> parts = new ArrayList<>();

		public boolean isNote() {
			return "note".equals(kind);
		}

		public boolean isGoal() {
			return "goal".equals(kind) && item != null;
		}

		/** Crafts still needed when {@code have} of the goal item are in the inventory. */
		public int craftsLeft(int have) {
			int left = Math.max(0, count - have);
			return (left + Math.max(1, yield) - 1) / Math.max(1, yield);
		}
	}

	/** One ingredient of a goal: any of the items, perCraft per craft. */
	public static final class Part {
		public List<String> items = new ArrayList<>();
		public int perCraft = 1;
	}

	// ------------------------------------------------------------------ current server

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static Data data;
	private static String key;
	private static int revision;

	/** Lists of the current server, null when not in a world. */
	public static Data data() {
		return data;
	}

	/** Changes on every edit (the HUD rebuilds its lines then). */
	public static int revision() {
		return revision;
	}

	public static String key() {
		return key;
	}

	static Path folder() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxhud").resolve("todo");
	}

	/** File name part for the current server / world, null when there is none. */
	static String serverKey(MinecraftClient mc) {
		return dev.pox.poxhotbar.core.PoxWorld.key();
	}

	static String serverName(MinecraftClient mc) {
		return dev.pox.poxhotbar.core.PoxWorld.name();
	}

	/** Called every tick: loads the lists when the server changed. */
	public static void tick(MinecraftClient mc) {
		String k = serverKey(mc);
		if (k == null) {
			if (data != null) {
				data = null;
				key = null;
				revision++;
			}
			return;
		}
		if (k.equals(key)) return;
		key = k;
		data = load(k);
		String n = serverName(mc);
		if (!n.isEmpty()) data.name = n;
		revision++;
	}

	private static Data load(String k) {
		Path f = folder().resolve(k + ".json");
		if (Files.isRegularFile(f)) {
			try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
				Data d = GSON.fromJson(r, Data.class);
				if (d != null) {
					if (d.lists == null) d.lists = new ArrayList<>();
					for (TList l : d.lists) {
						if (l.entries == null) l.entries = new ArrayList<>();
						for (Entry e : l.entries) if (e.parts == null) e.parts = new ArrayList<>();
					}
					return d;
				}
			} catch (Exception e) {
				EditorGuard.LOG.warn("PoxHud to-do: could not read {}", f, e);
			}
		}
		Data d = new Data();
		TList first = new TList();
		first.title = "To do";
		d.lists.add(first);
		d.selected = first.id;
		return d;
	}

	/** Saves the current lists (after every change). */
	public static void save() {
		revision++;
		if (data == null || key == null) return;
		try {
			Files.createDirectories(folder());
			Path f = folder().resolve(key + ".json"), tmp = folder().resolve(key + ".json.tmp");
			Files.writeString(tmp, GSON.toJson(data), StandardCharsets.UTF_8);
			Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (Exception e) {
			EditorGuard.LOG.warn("PoxHud to-do: could not save", e);
		}
	}

	/** 2.2.0: our own lists are offered to other readers too (the Pox phone shows and ticks them). */
	public static final String TASKS_ID = "poxhud";

	public static void offerToOthers() {
		dev.pox.poxhotbar.core.PoxTasks.register(TASKS_ID, "To-do", new dev.pox.poxhotbar.core.PoxTasks.Provider() {
			@Override
			public List<dev.pox.poxhotbar.core.PoxTasks.TaskList> lists() {
				List<dev.pox.poxhotbar.core.PoxTasks.TaskList> out = new ArrayList<>();
				for (TList l : data().lists) {
					List<dev.pox.poxhotbar.core.PoxTasks.Task> tasks = new ArrayList<>();
					for (Entry e : l.entries) {
						if (e.isNote()) continue;
						tasks.add(e.isGoal() && e.item != null ? new dev.pox.poxhotbar.core.PoxTasks.Task(e.text, e.done, e.item, e.count)
							: dev.pox.poxhotbar.core.PoxTasks.Task.text(e.text, e.done));
					}
					out.add(new dev.pox.poxhotbar.core.PoxTasks.TaskList(l.id, l.title, tasks));
				}
				return out;
			}

			@Override
			public boolean setDone(String listId, int index, boolean done) {
				TList l = list(listId);
				if (l == null) return false;
				int i = 0;
				for (Entry e : l.entries) {
					if (e.isNote()) continue;
					if (i++ == index) {
						if (e.isGoal()) return false; // goals tick themselves
						e.done = done;
						save();
						return true;
					}
				}
				return false;
			}
		});
	}

	public static TList list(String id) {
		if (data == null || id == null) return null;
		for (TList l : data.lists) if (l.id.equals(id)) return l;
		return null;
	}

	/** For the bench: a fixed server key without a world. */
	static void useForTest(String k, Data d) {
		key = k;
		data = d;
		revision++;
	}
}
