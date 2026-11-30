package dev.pox.poxhotbar.todo;

import net.minecraft.client.MinecraftClient;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.Ingredient;
import net.minecraft.recipe.Recipe;
import net.minecraft.recipe.RecipeEntry;
import net.minecraft.recipe.RecipeType;
import net.minecraft.recipe.ShapedRecipe;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Crafting planner: the ways to make an item from the recipes the server sent to the client (one level: the direct
 * ingredients; an ingredient can be planned as its own goal). Works on any server, nothing is sent.
 */
public final class Recipes {
	private Recipes() {}

	/**
	 * One way to get an item. kind: "craft", "smelt" or "collect" (no recipe, just gather it).
	 * grid: the cells as shown in the small crafting window (9 cells for crafting, 1 for smelting), each a list of
	 * item ids that fit (empty = empty cell).
	 */
	public record Option(String id, String kind, int yield, List<TodoStore.Part> parts, List<List<String>> grid) {
		public String label() {
			return switch (kind) {
				case "craft" -> "Crafting";
				case "smelt" -> "Smelting";
				default -> "Collect only";
			};
		}
	}

	public static String id(Item item) {
		return Registries.ITEM.getId(item).toString();
	}

	public static Item item(String id) {
		Identifier i = id == null ? null : Identifier.tryParse(id);
		return i == null ? net.minecraft.item.Items.AIR : Registries.ITEM.get(i);
	}

	public static ItemStack stack(String id) {
		Item it = item(id);
		return it == net.minecraft.item.Items.AIR ? ItemStack.EMPTY : new ItemStack(it);
	}

	/** All ways to get the item: crafting recipes (best first), smelting, then "collect only". */
	public static List<Option> options(String itemId) {
		List<Option> craft = new ArrayList<>(), later = new ArrayList<>(), smelt = new ArrayList<>();
		MinecraftClient mc = MinecraftClient.getInstance();
		Item target = item(itemId);
		if (mc.world != null && target != net.minecraft.item.Items.AIR) {
			try {
				for (RecipeEntry<?> e : mc.world.getRecipeManager().values()) {
					Recipe<?> r = e.value();
					boolean isCraft = r.getType() == RecipeType.CRAFTING, isSmelt = r.getType() == RecipeType.SMELTING;
					if (!isCraft && !isSmelt) continue;
					ItemStack out = r.getResult(mc.world.getRegistryManager());
					if (out == null || out.isEmpty() || out.getItem() != target) continue;
					List<Ingredient> ings = r.getIngredients();
					if (ings == null || ings.isEmpty()) continue;
					Option o = build(e.id().toString(), isCraft ? "craft" : "smelt", Math.max(1, out.getCount()), r, ings);
					if (o == null) continue;
					if (isSmelt) smelt.add(o);
					else if (reversible(o, target, mc)) later.add(o);
					else craft.add(o);
				}
			} catch (Throwable t) {
				// a modded recipe that cannot be read: keep what was found
			}
		}
		// furnace: raw materials before ores (ores are usually mined with Silk Touch only)
		smelt.sort(java.util.Comparator.comparingInt(o -> o.parts().get(0).items.stream().allMatch(i -> i.endsWith("_ore")) ? 1 : 0));
		List<Option> all = new ArrayList<>(craft);
		all.addAll(smelt);
		all.addAll(later);
		all.add(new Option(null, "collect", 1, new ArrayList<>(), List.of()));
		return all;
	}

	private static Option build(String id, String kind, int yield, Recipe<?> r, List<Ingredient> ings) {
		List<List<String>> grid = new ArrayList<>();
		Map<String, TodoStore.Part> parts = new LinkedHashMap<>();
		int w = 3, h = 3;
		if (r instanceof ShapedRecipe s) {
			w = s.getWidth();
			h = s.getHeight();
		}
		if (kind.equals("smelt")) {
			w = 1;
			h = 1;
		}
		List<List<String>> cells = new ArrayList<>();
		for (Ingredient ing : ings) {
			List<String> alts = new ArrayList<>();
			if (ing != null && !ing.isEmpty()) {
				TreeSet<String> seen = new TreeSet<>();
				for (ItemStack st : ing.getMatchingStacks()) if (!st.isEmpty() && seen.add(id(st.getItem()))) alts.add(id(st.getItem()));
			}
			cells.add(alts);
			if (alts.isEmpty()) continue;
			String key = String.join(",", new TreeSet<>(alts));
			TodoStore.Part p = parts.computeIfAbsent(key, k -> {
				TodoStore.Part np = new TodoStore.Part();
				np.items = new ArrayList<>(alts);
				np.perCraft = 0;
				return np;
			});
			p.perCraft++;
			if (kind.equals("smelt")) break; // furnace: one input
		}
		if (parts.isEmpty()) return null;
		if (kind.equals("smelt")) {
			grid.add(cells.get(0));
		} else if (r instanceof ShapedRecipe) {
			// shaped: put the pattern into the top left of the 3x3 grid
			for (int y = 0; y < 3; y++)
				for (int x = 0; x < 3; x++) grid.add(x < w && y < h && y * w + x < cells.size() ? cells.get(y * w + x) : List.of());
		} else {
			for (int i = 0; i < 9; i++) grid.add(i < cells.size() ? cells.get(i) : List.of());
		}
		return new Option(id, kind, yield, new ArrayList<>(parts.values()), grid);
	}

	/** True for "un-crafting" (iron ingots from an iron block when the block is made of ingots): shown last. */
	private static boolean reversible(Option o, Item target, MinecraftClient mc) {
		if (o.parts().size() != 1) return false;
		List<String> from = o.parts().get(0).items;
		try {
			for (RecipeEntry<?> e : mc.world.getRecipeManager().values()) {
				Recipe<?> r = e.value();
				if (r.getType() != RecipeType.CRAFTING) continue;
				ItemStack out = r.getResult(mc.world.getRegistryManager());
				if (out == null || out.isEmpty() || !from.contains(id(out.getItem()))) continue;
				for (Ingredient ing : r.getIngredients()) if (ing != null && ing.test(new ItemStack(target))) return true;
			}
		} catch (Throwable ignored) {
		}
		return false;
	}

	/** Name for an ingredient: "Iron Ingot", or "Any Planks" when several items fit. */
	public static String partName(List<String> items) {
		if (items == null || items.isEmpty()) return "?";
		String first = stack(items.get(0)).getName().getString();
		if (items.size() == 1) return first;
		String[] common = first.split(" ");
		int keep = common.length;
		for (String id : items) {
			String[] w = stack(id).getName().getString().split(" ");
			int k = 0;
			while (k < keep && k < w.length && common[common.length - 1 - k].equals(w[w.length - 1 - k])) k++;
			keep = k;
		}
		if (keep == 0) return first + " (or similar)";
		StringBuilder sb = new StringBuilder("Any");
		for (int i = common.length - keep; i < common.length; i++) sb.append(' ').append(common[i]);
		return sb.toString();
	}

	/** The item shown for a cell / part: cycles through the alternatives once a second. */
	public static ItemStack shown(List<String> items) {
		if (items == null || items.isEmpty()) return ItemStack.EMPTY;
		int i = (int) ((System.currentTimeMillis() / 1000) % items.size());
		return stack(items.get(i));
	}

	/** Fills a goal entry from an option. */
	public static void apply(TodoStore.Entry e, Option o) {
		e.recipe = o.kind().equals("collect") ? null : o.id();
		e.yield = o.yield();
		e.parts = new ArrayList<>();
		for (TodoStore.Part p : o.parts()) {
			TodoStore.Part c = new TodoStore.Part();
			c.items = new ArrayList<>(p.items);
			c.perCraft = p.perCraft;
			e.parts.add(c);
		}
	}
}
