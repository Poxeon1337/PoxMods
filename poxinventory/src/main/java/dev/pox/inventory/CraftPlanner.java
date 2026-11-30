package dev.pox.inventory;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.recipe.Ingredient;
import net.minecraft.recipe.Recipe;
import net.minecraft.recipe.RecipeEntry;
import net.minecraft.registry.Registries;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Crafting planner: for a wanted item it reads the crafting recipe (from the recipes the server sent)
 * and lists every ingredient with how much is in the inventory, in remembered containers and missing.
 */
public final class CraftPlanner {
	private CraftPlanner() {}

	/** A craftable item and its recipes. */
	public static final class Target {
		public final String id;
		public final ItemStack icon;
		public final String name;
		public final List<Recipe<?>> recipes = new ArrayList<>();

		Target(String id, ItemStack icon) {
			this.id = id;
			this.icon = icon;
			this.name = icon.getName().getString();
		}
	}

	/** One ingredient line of a plan. */
	public static final class Need {
		public final List<String> ids;     // accepted item ids (alternatives)
		public final ItemStack icon;
		public final String name;
		public long need, inventory, storage;

		Need(List<String> ids, ItemStack icon, String name) {
			this.ids = ids;
			this.icon = icon;
			this.name = name;
		}

		public long missing() {
			return Math.max(0, need - inventory - storage);
		}
	}

	private static Map<String, Target> index;
	private static Object indexOwner;

	/** All craftable items, built once per world (recipes come from the server). */
	public static Map<String, Target> targets() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return Map.of();
		if (index != null && indexOwner == mc.world) return index;
		Map<String, Target> m = new LinkedHashMap<>();
		try {
			for (RecipeEntry<?> e : mc.world.getRecipeManager().values()) {
				Recipe<?> r = e.value();
				if (!(r instanceof CraftingRecipe)) continue;
				ItemStack out = r.getResult(mc.world.getRegistryManager());
				if (out == null || out.isEmpty() || r.getIngredients().isEmpty()) continue;
				String id = String.valueOf(Registries.ITEM.getId(out.getItem()));
				m.computeIfAbsent(id, k -> new Target(k, out.copyWithCount(1))).recipes.add(r);
			}
		} catch (Exception ex) {
			PoxInventoryClient.LOG.warn("[PoxInventory] could not read recipes: " + ex);
		}
		index = m;
		indexOwner = mc.world;
		return m;
	}

	public static int resultCount(Recipe<?> r) {
		MinecraftClient mc = MinecraftClient.getInstance();
		ItemStack out = r.getResult(mc.world.getRegistryManager());
		return Math.max(1, out.getCount());
	}

	/** Ingredient lines for `amount` items made with recipe r. */
	public static List<Need> plan(Recipe<?> r, long amount) {
		long crafts = (amount + resultCount(r) - 1) / resultCount(r);
		Map<String, Need> lines = new LinkedHashMap<>();
		for (Ingredient ing : r.getIngredients()) {
			ItemStack[] options = ing.getMatchingStacks();
			if (options == null || options.length == 0) continue;
			TreeSet<String> ids = new TreeSet<>();
			for (ItemStack o : options) ids.add(String.valueOf(Registries.ITEM.getId(o.getItem())));
			String key = String.join(",", ids);
			Need n = lines.get(key);
			if (n == null) {
				String name = options[0].getName().getString();
				if (ids.size() > 1) name = "Any " + name + " (" + ids.size() + " kinds)";
				n = new Need(new ArrayList<>(ids), options[0].copyWithCount(1), name);
				lines.put(key, n);
			}
			n.need += crafts;
		}
		List<Need> out = new ArrayList<>(lines.values());
		Map<String, Long> inv = inventoryCounts();
		Map<String, Long> sto = storageCounts();
		for (Need n : out) {
			for (String id : n.ids) {
				n.inventory += inv.getOrDefault(id, 0L);
				n.storage += sto.getOrDefault(id, 0L);
			}
		}
		return out;
	}

	public static Map<String, Long> inventoryCounts() {
		Map<String, Long> m = new LinkedHashMap<>();
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null) return m;
		PlayerInventory inv = mc.player.getInventory();
		for (int i = 0; i < inv.size(); i++) {
			ItemStack st = inv.getStack(i);
			if (!st.isEmpty()) m.merge(String.valueOf(Registries.ITEM.getId(st.getItem())), (long) st.getCount(), Long::sum);
		}
		return m;
	}

	public static Map<String, Long> storageCounts() {
		Map<String, Long> m = new LinkedHashMap<>();
		for (StorageMemory.Entry e : StorageMemory.all()) {
			for (StorageMemory.Rec r : e.items) m.merge(r.id, (long) r.count, Long::sum);
		}
		return m;
	}

	public static void reset() {
		index = null;
		indexOwner = null;
	}
}
