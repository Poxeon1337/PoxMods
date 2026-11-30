package dev.pox.inventory;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Middle-click sorting. Plans the sort with {@link SortPlanner} and sends the clicks one by one with
 * an adjustable delay (anti-cheat friendly). Every click is checked against the prediction; on any
 * difference the sort stops and the cursor is emptied.
 */
public final class Sorter {
	private Sorter() {}

	private static List<Slot> cells;
	private static List<SortPlanner.Step> steps;
	private static List<ItemStack> typeStacks;
	private static int stepIndex, syncId;
	private static long nextAt;

	/** 0..1 progress of the running sort. */
	/** sorting a container with larger slots than the client knows: no check after each click */
	private static boolean big;
	private static boolean retried;
	private static List<Slot> retryRegion;
	private static int retrySync;
	private static long retryAt;

	public static float progress() {
		return steps == null || steps.isEmpty() ? 0f : stepIndex / (float) steps.size();
	}

	public static boolean running() {
		return steps != null;
	}

	/**
	 * Handles a middle click in a handled screen.
	 * @return true if the click was used for sorting (vanilla must not see it)
	 */
	public static boolean onMiddleClick(HandledScreen<?> screen, double mx, double my) {
		if (!Config.sortEnabled || screen instanceof CreativeInventoryScreen) return false;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.interactionManager == null) return false;
		ScreenHandler h = screen.getScreenHandler();
		Slot over = Slots.at(screen, mx, my);
		Slot ref;
		if (over != null) {
			if (over.hasStack()) return false; // filled slot: vanilla behaviour (e.g. creative clone)
			ref = over;
		} else {
			if (!Slots.insideBackground(screen, mx, my)) return false;
			ref = Slots.nearest(screen, mx, my);
			if (ref == null) return false;
		}
		if (!h.getCursorStack().isEmpty()) return false;
		if (running()) return true;

		List<Slot> region = new ArrayList<>();
		if (ref.inventory instanceof PlayerInventory) {
			int idx = ref.getIndex();
			if (idx > 35) return false; // armour / offhand area
			for (int pass = 0; pass < 2; pass++) {
				for (Slot s : h.slots) {
					if (!(s.inventory instanceof PlayerInventory)) continue;
					int i = s.getIndex();
					boolean main = i >= 9 && i <= 35, hotbar = i >= 0 && i <= 8;
					if (pass == 0 ? !main : !(hotbar && Config.sortHotbar)) continue;
					if (LockManager.isLocked(i) || SlotPlan.isAssigned(i)) continue;
					region.add(s);
				}
			}
			region.sort(Comparator.comparingInt(s -> s.getIndex() < 9 ? s.getIndex() + 100 : s.getIndex()));
		} else {
			for (Slot s : h.slots) if (s.inventory == ref.inventory) region.add(s);
			if (!Slots.isStorage(h)) {
				// screens of other mods: their slots can all share one inventory object (wrappers), the player's
				// inventory included. The player's 36 slots come last in every container screen: never sort them
				// together with the container (and never sort through a wrapper at all when clicked there).
				int n = h.slots.size();
				if (n < 36 + 9 || ref.id >= n - 36) return false;
				region.removeIf(s -> s.id >= n - 36 || s.inventory instanceof PlayerInventory || isPlayerStack(mc, s));
				if (!plainStorage(h, region)) return false;
			}
			region.sort(Comparator.comparingInt(s -> s.id));
		}
		if (region.size() < 2) return true;
		activeOrder = Config.sortOrder;
		if (!(ref.inventory instanceof PlayerInventory)) {
			StorageMemory.Entry e = StorageMemory.target(screen);
			if (e != null && e.sortOrder >= 0 && e.sortOrder < Config.SORT_ORDERS.length) activeOrder = e.sortOrder;
		}
		retried = false;
		retryRegion = null;
		start(h, region);
		return true;
	}

	/**
	 * Containers of other mods / servers (backpacks, bags ...): a block of at least 9 plain item slots in a screen
	 * that is no crafting, smelting, trading ... screen.
	 */
	/** The slot shows a stack that is in the player's inventory (same object): a wrapped player slot. */
	private static boolean isPlayerStack(MinecraftClient mc, Slot s) {
		ItemStack st = s.getStack();
		if (st.isEmpty()) return false;
		PlayerInventory inv = mc.player.getInventory();
		for (int i = 0; i < inv.size(); i++) if (inv.getStack(i) == st) return true;
		return false;
	}

	private static boolean plainStorage(ScreenHandler h, List<Slot> region) {
		if (region.size() < 9) return false;
		if (h instanceof net.minecraft.screen.AbstractRecipeScreenHandler<?, ?> || h instanceof net.minecraft.screen.MerchantScreenHandler
			|| h instanceof net.minecraft.screen.ForgingScreenHandler || h instanceof net.minecraft.screen.BrewingStandScreenHandler
			|| h instanceof net.minecraft.screen.EnchantmentScreenHandler || h instanceof net.minecraft.screen.BeaconScreenHandler
			|| h instanceof net.minecraft.screen.HopperScreenHandler && region.size() < 9) return false;
		for (Slot sl : region) {
			if (sl instanceof net.minecraft.screen.slot.CraftingResultSlot || sl instanceof net.minecraft.screen.slot.FurnaceOutputSlot
				|| sl instanceof net.minecraft.screen.slot.TradeOutputSlot || !sl.isEnabled()) return false;
		}
		return true;
	}

	private static void start(ScreenHandler h, List<Slot> region) {
		List<ItemStack> types = new ArrayList<>();
		int n = region.size();
		int[] type = new int[n], count = new int[n];
		for (int c = 0; c < n; c++) {
			ItemStack st = region.get(c).getStack();
			if (st.isEmpty()) {
				type[c] = -1;
				continue;
			}
			int t = -1;
			for (int k = 0; k < types.size(); k++) {
				if (ItemStack.areItemsAndComponentsEqual(types.get(k), st)) {
					t = k;
					break;
				}
			}
			if (t < 0) {
				t = types.size();
				types.add(st.copyWithCount(1));
			}
			type[c] = t;
			count[c] = st.getCount();
		}
		int nt = types.size();
		int[] max = new int[nt];
		for (int t = 0; t < nt; t++) {
			int m = types.get(t).getMaxCount();
			for (Slot s : region) m = Math.min(m, s.getMaxItemCount(types.get(t)));
			max[t] = Math.max(1, m);
		}
		// big containers of servers (e.g. backpacks with 128 per slot): the client does not know their slot size, it
		// shows up as stacks larger than normal. Stackable items get that many times their normal size (2x, 4x ...),
		// items that do not stack stay single.
		int factor = 1;
		for (int c = 0; c < n; c++) {
			if (type[c] < 0) continue;
			int normal = max[type[c]];
			if (normal > 1 && count[c] > normal) factor = Math.max(factor, (count[c] + normal - 1) / normal);
		}
		if (factor > 1) {
			factor = Integer.highestOneBit(factor - 1) << 1; // 2, 4, 8 ...
			for (int t = 0; t < nt; t++) if (max[t] > 1) max[t] *= factor;
		}
		big = factor > 1;
		// a stack still larger than its max cannot be planned safely
		for (int c = 0; c < n; c++) if (type[c] >= 0 && count[c] > max[type[c]]) return;

		int[] rank = rank(types, type, count);
		List<SortPlanner.Step> plan = SortPlanner.plan(type, count, max, rank);
		if (plan.isEmpty()) return;
		cells = region;
		steps = plan;
		typeStacks = types;
		stepIndex = 0;
		syncId = h.syncId;
		nextAt = System.currentTimeMillis();
		pump();
	}

	private static net.minecraft.component.ComponentType<?> foodType;

	/**
	 * Groups for the "Category" order: tools and weapons, armour, food, potions, materials (ores, ingots, gems,
	 * dusts ...), blocks, everything else. Inside a group the game's own order (creative order) is kept.
	 */
	static int category(ItemStack st) {
		net.minecraft.item.Item it = st.getItem();
		if (it instanceof net.minecraft.item.ToolItem || it instanceof net.minecraft.item.RangedWeaponItem
			|| it instanceof net.minecraft.item.TridentItem || it instanceof net.minecraft.item.ShearsItem
			|| it instanceof net.minecraft.item.FishingRodItem || it instanceof net.minecraft.item.FlintAndSteelItem
			|| it instanceof net.minecraft.item.MaceItem) return 0;
		if (it instanceof net.minecraft.item.ArmorItem || it instanceof net.minecraft.item.ElytraItem
			|| it instanceof net.minecraft.item.ShieldItem) return 1;
		if (foodType == null) foodType = Registries.DATA_COMPONENT_TYPE.get(net.minecraft.util.Identifier.of("minecraft", "food"));
		if (foodType != null && st.get(foodType) != null) return 2;
		if (it instanceof net.minecraft.item.PotionItem) return 3;
		String path = Registries.ITEM.getId(it).getPath();
		if (!(it instanceof net.minecraft.item.BlockItem) && (path.contains("ingot") || path.contains("nugget") || path.startsWith("raw_")
			|| path.contains("gem") || path.contains("dust") || path.equals("diamond") || path.equals("emerald")
			|| path.equals("coal") || path.equals("charcoal") || path.equals("redstone") || path.equals("lapis_lazuli")
			|| path.equals("quartz") || path.contains("shard") || path.contains("scrap"))) return 4;
		if (it instanceof net.minecraft.item.BlockItem) return 5;
		return 6;
	}

	/** Sort order for this container: its own (container settings) or the general one. */
	private static int activeOrder = 0;

	private static int[] rank(List<ItemStack> types, int[] type, int[] count) {
		int nt = types.size();
		Integer[] order = new Integer[nt];
		for (int t = 0; t < nt; t++) order[t] = t;
		String[] name = new String[nt], id = new String[nt];
		int[] raw = new int[nt], cat = new int[nt];
		long[] total = new long[nt];
		for (int t = 0; t < nt; t++) {
			ItemStack st = types.get(t);
			name[t] = st.getName().getString().toLowerCase();
			id[t] = String.valueOf(Registries.ITEM.getId(st.getItem()));
			raw[t] = Registries.ITEM.getRawId(st.getItem());
			cat[t] = category(st);
		}
		for (int c = 0; c < type.length; c++) if (type[c] >= 0) total[type[c]] += count[c];
		Comparator<Integer> cmp = switch (activeOrder) {
			case 1 -> Comparator.<Integer, String>comparing(t -> id[t]).thenComparing(t -> name[t]);
			case 2 -> Comparator.<Integer>comparingInt(t -> cat[t]).thenComparingInt(t -> raw[t]).thenComparing(t -> name[t]);
			case 3 -> Comparator.<Integer>comparingLong(t -> -total[t]).thenComparing(t -> name[t]);
			default -> Comparator.<Integer, String>comparing(t -> name[t]).thenComparing(t -> id[t]);
		};
		java.util.Arrays.sort(order, cmp);
		int[] rank = new int[nt];
		for (int r = 0; r < nt; r++) rank[order[r]] = r;
		return rank;
	}

	/** Sends due clicks. Called every client tick and every frame of the open screen. */
	public static void pump() {
		if (retryRegion != null && System.currentTimeMillis() >= retryAt) {
			List<Slot> r = retryRegion;
			retryRegion = null;
			MinecraftClient mc = MinecraftClient.getInstance();
			ScreenHandler h = mc.player == null ? null : mc.player.currentScreenHandler;
			if (h != null && h.syncId == retrySync && h.getCursorStack().isEmpty()) start(h, r);
		}
		if (steps == null) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.interactionManager == null || mc.player.currentScreenHandler == null
			|| mc.player.currentScreenHandler.syncId != syncId || !(mc.currentScreen instanceof HandledScreen<?>)) {
			stop();
			return;
		}
		long now = System.currentTimeMillis();
		int delay = Config.sortDelay;
		int guard = 0;
		while (steps != null && stepIndex < steps.size() && now >= nextAt && guard++ < 256) {
			SortPlanner.Step st = steps.get(stepIndex++);
			Slot slot = cells.get(st.cell());
			mc.interactionManager.clickSlot(syncId, slot.id, 0, SlotActionType.PICKUP, mc.player);
			if (!big && !matches(slot.getStack(), st)) {
				ItemStack a = slot.getStack();
				boolean larger = st.expType() >= 0 && !a.isEmpty() && a.getCount() > st.expCount()
					&& ItemStack.areItemsAndComponentsEqual(a, typeStacks.get(st.expType()));
				List<Slot> region = cells;
				abort(!larger || retried);
				if (larger && !retried) {
					// the container holds more per slot than the client knew: sort again, now with the larger size
					retried = true;
					retryRegion = region;
					retrySync = syncId;
					retryAt = now + 400;
				}
				return;
			}
			nextAt = delay <= 0 ? now : nextAt + delay;
			if (nextAt < now - 200) nextAt = now; // do not burst after a lag spike
		}
		if (steps != null && stepIndex >= steps.size()) stop();
	}

	private static boolean matches(ItemStack actual, SortPlanner.Step st) {
		if (st.expType() < 0) return actual.isEmpty();
		if (actual.isEmpty() || actual.getCount() != st.expCount()) return false;
		return ItemStack.areItemsAndComponentsEqual(actual, typeStacks.get(st.expType()));
	}

	/** Something differed from the plan: put the cursor stack back into an empty slot and stop. */
	private static void abort(boolean tell) {
		MinecraftClient mc = MinecraftClient.getInstance();
		List<Slot> region = cells;
		stop();
		if (mc.player == null || mc.interactionManager == null) return;
		ScreenHandler h = mc.player.currentScreenHandler;
		if (h != null && !h.getCursorStack().isEmpty() && region != null) {
			for (Slot s : region) {
				if (!s.hasStack()) {
					mc.interactionManager.clickSlot(h.syncId, s.id, 0, SlotActionType.PICKUP, mc.player);
					break;
				}
			}
		}
		if (tell) mc.player.sendMessage(Text.literal("PoxInventory: sorting stopped (inventory changed)."), true);
	}

	public static void stop() {
		steps = null;
		cells = null;
		typeStacks = null;
	}
}
