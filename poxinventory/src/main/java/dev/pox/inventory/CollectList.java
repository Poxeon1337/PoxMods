package dev.pox.inventory;

import dev.pox.inventory.ui.Icon;
import dev.pox.inventory.ui.Theme;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Collection list: items you want to fetch from your storage, with an amount. "Route" marks the containers that
 * hold them, numbered in a short walking order; an item is ticked off as soon as you have the amount in your
 * inventory. Kept in config/poxinventory/collect.json.
 */
public final class CollectList {
	private CollectList() {}

	public static final class Want {
		public String id, name, look;
		public int amount;
	}

	private static List<Want> list;
	private static boolean announcedDone = true;

	private static Path file() {
		return Config.dir().resolve("collect.json");
	}

	@SuppressWarnings("unchecked")
	public static List<Want> list() {
		if (list == null) {
			list = new ArrayList<>();
			try {
				Path f = file();
				if (Files.exists(f) && Json.parse(Files.readString(f, StandardCharsets.UTF_8)) instanceof List<?> l) {
					for (Object o : l) {
						if (!(o instanceof Map<?, ?> m0)) continue;
						Map<String, Object> m = (Map<String, Object>) m0;
						Want w = new Want();
						w.id = Json.s(m, "id", "minecraft:air");
						w.name = Json.s(m, "n", w.id);
						w.look = Json.s(m, "lk", null);
						w.amount = Math.max(1, Json.i(m, "a", 1));
						list.add(w);
					}
				}
			} catch (Exception ignored) {
			}
		}
		return list;
	}

	private static void save() {
		List<Object> out = new ArrayList<>();
		for (Want w : list()) {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("id", w.id);
			m.put("n", w.name);
			if (w.look != null) m.put("lk", w.look);
			m.put("a", w.amount);
			out.add(m);
		}
		try {
			Files.createDirectories(Config.dir());
			Files.writeString(file(), Json.write(out), StandardCharsets.UTF_8);
		} catch (Exception ignored) {
		}
	}

	/** Adds the amount to the item's line (new line if it is not on the list yet). */
	public static void add(String id, String name, String look, int amount) {
		if (amount <= 0) return;
		for (Want w : list()) {
			if (w.id.equals(id) && w.name.equals(name)) {
				w.amount += amount;
				save();
				announcedDone = false;
				return;
			}
		}
		Want w = new Want();
		w.id = id;
		w.name = name;
		w.look = look;
		w.amount = amount;
		list().add(w);
		announcedDone = false;
		save();
	}

	public static void change(Want w, int delta) {
		w.amount = Math.max(1, w.amount + delta);
		announcedDone = false;
		save();
	}

	public static void remove(Want w) {
		list().remove(w);
		save();
	}

	public static void clear() {
		list().clear();
		save();
	}

	/** How many of this item are in the player inventory now. */
	public static int have(Want w) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null) return 0;
		PlayerInventory inv = mc.player.getInventory();
		int n = 0;
		for (int i = 0; i < inv.size(); i++) {
			ItemStack st = inv.getStack(i);
			if (!st.isEmpty() && w.id.equals(String.valueOf(Registries.ITEM.getId(st.getItem()))) && w.name.equals(st.getName().getString()))
				n += st.getCount();
		}
		return n;
	}

	public static boolean done(Want w) {
		return have(w) >= w.amount;
	}

	/** Every container (this dimension) with an item of the list that is not done yet. */
	public static List<StorageMemory.Entry> sources(List<Want> wants) {
		String dim = StorageMemory.currentDim();
		List<StorageMemory.Entry> out = new ArrayList<>();
		for (StorageMemory.Entry e : StorageMemory.all()) {
			if (e.isEnder() || !dim.equals(e.dim)) continue;
			boolean hit = false;
			for (StorageMemory.Rec r : e.items) {
				if (r.inside != null) continue;
				for (Want w : wants) if (r.id.equals(w.id) && r.name.equals(w.name)) hit = true;
				if (hit) break;
			}
			if (hit) out.add(e);
		}
		return out;
	}

	/** Marks the containers numbered #1, #2 ... in a short walking order (always the nearest next one). */
	public static int route() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null) return 0;
		List<Want> open = new ArrayList<>();
		for (Want w : list()) if (!done(w)) open.add(w);
		List<StorageMemory.Entry> left = sources(open);
		Vec3d at = mc.player.getPos();
		int n = 0;
		while (!left.isEmpty()) {
			StorageMemory.Entry best = null;
			double bd = Double.MAX_VALUE;
			for (StorageMemory.Entry e : left) {
				BlockPos p = e.blockPos();
				double d = at.squaredDistanceTo(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
				if (d < bd) {
					bd = d;
					best = e;
				}
			}
			left.remove(best);
			n++;
			Highlighter.mark(best, "#" + n + " ");
			BlockPos p = best.blockPos();
			at = new Vec3d(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
		}
		for (Want w : open) SlotFinder.find(w.id, w.name);
		return n;
	}

	private static int tick;

	/** Once a second: when every line is done, one pop-up says so. */
	public static void tick(MinecraftClient mc) {
		if (announcedDone || mc.player == null || ++tick % 20 != 0 || list().isEmpty()) return;
		for (Want w : list()) if (!done(w)) return;
		announcedDone = true;
		Pickups.info(Icon.CHECK, null, "Collection list complete", Theme.GOOD);
	}

	/** Items of the list as the "fetch" wishes for nearby containers (what is still missing). */
	public static List<Want> missing() {
		List<Want> out = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (Want w : list()) {
			int miss = w.amount - have(w);
			if (miss <= 0 || !seen.add(w.id + "|" + w.name)) continue;
			Want m = new Want();
			m.id = w.id;
			m.name = w.name;
			m.look = w.look;
			m.amount = miss;
			out.add(m);
		}
		return out;
	}
}
