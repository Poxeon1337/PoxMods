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
	/** titles of containers that turned out to hold more per slot than the client knows (this game session) */
	private static final java.util.Set<String> bigScreens = new java.util.HashSet<>();
	private static boolean retryFast;
	// after the fast sort: wait for the server's last answer, then compare with the planned result
	private static boolean verifying;
	private static int[] finalType, finalCount;
	private static long vLastClick, vChangedAt;
	private static int vRev;
	private static boolean vAnswered;

	public static float progress() {
		if (careful != null) return careful.progress;
		if (stepper != null) return stepper.progress;
		return steps == null || steps.isEmpty() ? 0f : stepIndex / (float) steps.size();
	}

	public static boolean running() {
		return steps != null || verifying || careful != null || stepper != null || retryRegion != null;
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
			if (!Slots.isVanillaStorage(h)) {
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
		boolean container = !(ref.inventory instanceof PlayerInventory);
		String bag = container ? deltaBag(h) : null;
		if (bag != null) {
			// DeltaClient's bags: the game knows their real slot sizes and click rules (same code on both sides), but
			// the server writes the contents into the bag item after every click, so clicks on their way get
			// resyncs of older states: always the step-by-step sort on its own copy, checked at the end
			if (bag.equals("gem_bag")) pokeThenSort(mc, h, region); // the server packs gems into blocks first
			else startStepper(h, region);
			return true;
		}
		if (container && bigScreens.contains(screen.getTitle().getString())) {
			// this window turned out to differ from what the client predicts
			if (Slots.isVanillaStorage(h)) startCareful(h, region);
			else startStepper(h, region);
			return true;
		}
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
		if (big) {
			// a game window (chest) with more than the client knows: careful, waiting for the server each time;
			// a window of another mod knows its slot sizes: step by step from what the client shows
			if (Slots.isVanillaStorage(h)) startCareful(h, region);
			else startStepper(h, region);
			return;
		}
		// a stack still larger than its max cannot be planned safely
		for (int c = 0; c < n; c++) if (type[c] >= 0 && count[c] > max[type[c]]) return;

		int[] rank = rank(types, type, count);
		List<SortPlanner.Step> plan = SortPlanner.plan(type, count, max, rank);
		if (plan.isEmpty()) return;
		finalType = type.clone();
		finalCount = count.clone();
		for (SortPlanner.Step st : plan) {
			finalType[st.cell()] = st.expType();
			finalCount[st.cell()] = st.expType() < 0 ? 0 : st.expCount();
		}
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
		// last: things that look the same but differ (enchanted books, damaged tools, model data ...) by their data,
		// never by where they lie - else every move could change the order and the sorting would chase itself
		String[] data = new String[nt];
		for (int t = 0; t < nt; t++) data[t] = types.get(t).getComponentChanges().toString();
		cmp = cmp.thenComparing(t -> id[t]).thenComparing(t -> data[t]);
		java.util.Arrays.sort(order, cmp);
		int[] rank = new int[nt];
		for (int r = 0; r < nt; r++) rank[order[r]] = r;
		return rank;
	}

	// ------------------------------------------------------------------ DeltaClient's bags

	/** The type of a DeltaClient bag window ("plasma_bag", "gem_bag", "small_poke_bag" ...), else null. */
	static String deltaBag(ScreenHandler h) {
		try {
			net.minecraft.util.Identifier id = Registries.SCREEN_HANDLER.getId(h.getType());
			if (id != null && id.getNamespace().equals("delta") && (id.getPath().endsWith("_bag") || id.getPath().endsWith("backpack")))
				return id.getPath();
		} catch (RuntimeException e) { // windows without a type
		}
		return null;
	}

	/** How many normal stacks a slot of the region holds (Plasma Bag: 2). */
	private static int multiplier(List<Slot> region) {
		int m = region.get(0).getMaxItemCount(new ItemStack(net.minecraft.item.Items.COBBLESTONE));
		return Math.max(1, m / 64);
	}

	/**
	 * Gem bag: the server packs loose gems into blocks after every click (9 diamonds = 1 diamond block), the client
	 * does not. One harmless click first (an empty slot, else a stack picked up and put back), then the normal sort
	 * once the server has packed and sent the bag (nothing is packed again after that).
	 */
	private static void pokeThenSort(MinecraftClient mc, ScreenHandler h, List<Slot> region) {
		Slot empty = null;
		for (Slot sl : region) if (!sl.hasStack()) { empty = sl; break; }
		// (a pick up and put back is no poke: the server may pack a block into the emptied slot in between)
		if (!mc.player.isInCreativeMode()) {
			// a middle click on a slot does nothing outside creative, but the server still packs the bag after it
			mc.interactionManager.clickSlot(h.syncId, region.get(0).id, 2, SlotActionType.CLONE, mc.player);
		} else if (empty != null) mc.interactionManager.clickSlot(h.syncId, empty.id, 0, SlotActionType.PICKUP, mc.player);
		else {
			start(h, region);
			return;
		}
		retried = true; // a later difference stops the sort instead of starting over
		retryFast = true;
		retryRegion = region;
		retrySync = h.syncId;
		retryAt = System.currentTimeMillis() + Math.max(250, ping(mc) * 2 + 150);
	}

	// ------------------------------------------------------------------ step by step (exact client, own rules)

	/*
	 * For windows whose clicks the client predicts right but whose rules differ from a chest (DeltaClient's Plasma
	 * Bag: 128 per slot; from a stack over 64 a click takes only 64; nothing of another kind can be dropped onto a
	 * stack over 64). Each move is planned from what the client shows right now and only uses clicks these rules
	 * allow; no waiting for the server, only the click delay.
	 *  1. merge: the last stack of a kind onto the first not-full one (rest back).
	 *  2. kinds into place: into an empty slot, or the stack in the way goes to an empty slot first; in a full bag
	 *     two stacks are swapped (3 clicks, or 4 when one holds more than 64: its rest is swapped through).
	 *  3. the partial stack of a kind to the end of its block (filled up from the last one).
	 */
	private static final class Stepper {
		List<Slot> cells;
		int syncId, ci, steps, samePlan, rebuilds, from = -1, seenRev;
		int[] clicks;
		String lastPlan = "";
		long nextAt, lastClick, changedAt;
		boolean waiting, answered, verify, perMove;
		float progress;
		// own copy of the bag, kept by the bag's click rules (the client's view is replaced by older server states
		// while clicks are on their way)
		List<ItemStack> types;
		int[] type, count, base, cap;
		int curType = -1, curCount;
	}

	private static Stepper stepper;
	private static final int[] STUCK = new int[0];

	private static void startStepper(ScreenHandler h, List<Slot> region) {
		Stepper st = new Stepper();
		st.cells = region;
		st.syncId = h.syncId;
		st.nextAt = System.currentTimeMillis();
		st.seenRev = h.getRevision();
		readModel(st);
		stepper = st;
		pumpStepper(MinecraftClient.getInstance());
	}

	/** Takes the copy of the bag over from what the client shows. */
	private static void readModel(Stepper s) {
		int n = s.cells.size();
		if (s.types == null) s.types = new ArrayList<>();
		s.type = new int[n];
		s.count = new int[n];
		for (int i = 0; i < n; i++) {
			ItemStack st = s.cells.get(i).getStack();
			s.type[i] = -1;
			if (st.isEmpty()) continue;
			s.type[i] = typeOf(s, st);
			s.count[i] = st.getCount();
		}
		s.curType = -1;
		s.curCount = 0;
	}

	private static int typeOf(Stepper s, ItemStack st) {
		for (int k = 0; k < s.types.size(); k++) if (ItemStack.areItemsAndComponentsEqual(s.types.get(k), st)) return k;
		s.types.add(st.copyWithCount(1));
		int nt = s.types.size();
		s.base = java.util.Arrays.copyOf(s.base == null ? new int[0] : s.base, nt);
		s.cap = java.util.Arrays.copyOf(s.cap == null ? new int[0] : s.cap, nt);
		s.base[nt - 1] = st.getMaxCount();
		s.cap[nt - 1] = Math.max(1, s.cells.get(0).getMaxItemCount(st));
		return nt - 1;
	}

	/** Does on the copy what a left click on cell c does on the server (chest rules + the bag's own two). */
	private static void simulate(Stepper s, int c) {
		int t = s.type[c];
		if (s.curType < 0) {
			if (t < 0) return;
			int take = s.count[c] > s.base[t] ? s.base[t] : s.count[c]; // from a stack over a normal one: one normal
			s.curType = t;
			s.curCount = take;
			s.count[c] -= take;
			if (s.count[c] == 0) s.type[c] = -1;
		} else if (t < 0) {
			int put = Math.min(s.curCount, s.cap[s.curType]);
			s.type[c] = s.curType;
			s.count[c] = put;
			s.curCount -= put;
		} else if (t == s.curType) {
			int add = Math.min(s.curCount, s.cap[t] - s.count[c]);
			s.count[c] += add;
			s.curCount -= add;
		} else if (s.count[c] <= s.base[t] && s.curCount <= s.cap[s.curType]) { // swap (refused onto a big stack)
			int ot = t, oc = s.count[c];
			s.type[c] = s.curType;
			s.count[c] = s.curCount;
			s.curType = ot;
			s.curCount = oc;
		}
		if (s.curCount <= 0) {
			s.curType = -1;
			s.curCount = 0;
		}
	}

	/** True when the client (after the server's last answer) shows exactly the copy. */
	private static boolean modelMatches(Stepper s, ScreenHandler h) {
		if (!h.getCursorStack().isEmpty() || s.curType >= 0) return false;
		for (int i = 0; i < s.cells.size(); i++) {
			ItemStack st = s.cells.get(i).getStack();
			if (st.isEmpty() != (s.type[i] < 0)) return false;
			if (st.isEmpty()) continue;
			// item and amount only: some servers change item data on their own (lore, timers), that is no difference
			if (st.getCount() != s.count[i] || st.getItem() != s.types.get(s.type[i]).getItem()) return false;
		}
		return true;
	}

	private static void stopStepper(MinecraftClient mc, String msg) {
		Stepper st = stepper;
		stepper = null;
		if (st == null || mc.player == null || mc.interactionManager == null) return;
		ScreenHandler h = mc.player.currentScreenHandler;
		if (h != null && h.syncId == st.syncId && !h.getCursorStack().isEmpty()) {
			int c = cursorHome(st, h.getCursorStack());
			if (c >= 0) mc.interactionManager.clickSlot(h.syncId, st.cells.get(c).id, 0, SlotActionType.PICKUP, mc.player);
		}
		if (msg != null) mc.player.sendMessage(Text.literal("PoxInventory: " + msg), true);
	}

	/** Where the cursor stack can go: the slot it came from, a stack of its kind with room, an empty slot. */
	private static int cursorHome(Stepper st, ItemStack cur) {
		int n = st.cells.size();
		if (st.from >= 0 && st.from < n) {
			ItemStack f = st.cells.get(st.from).getStack();
			if (f.isEmpty() || ItemStack.areItemsAndComponentsEqual(f, cur) && f.getCount() < st.cells.get(st.from).getMaxItemCount(f)) return st.from;
		}
		for (int i = 0; i < n; i++) {
			ItemStack f = st.cells.get(i).getStack();
			if (!f.isEmpty() && ItemStack.areItemsAndComponentsEqual(f, cur) && f.getCount() < st.cells.get(i).getMaxItemCount(f)) return i;
		}
		for (int i = n - 1; i >= 0; i--) if (!st.cells.get(i).hasStack()) return i;
		return -1;
	}

	private static void waitForServer(Stepper st) {
		st.waiting = true;
		st.answered = false;
	}

	private static void pumpStepper(MinecraftClient mc) {
		Stepper st = stepper;
		ScreenHandler h = mc.player == null ? null : mc.player.currentScreenHandler;
		if (h == null || mc.interactionManager == null || h.syncId != st.syncId || !(mc.currentScreen instanceof HandledScreen<?>)) {
			stepper = null;
			return;
		}
		long now = System.currentTimeMillis();
		int delay = Config.sortDelay;
		if (h.getRevision() != st.seenRev) {
			st.seenRev = h.getRevision();
			st.changedAt = now;
			st.answered = true;
		}
		if (st.waiting) {
			// the server's answer to the last click is in when it sent something and then nothing for a moment
			long since = now - st.lastClick;
			boolean quiet = now - st.changedAt >= 100;
			boolean done = st.answered && quiet && since >= Math.max(60, delay)
				|| quiet && since >= ping(mc) * 2L + 300 || since >= 3000;
			if (!done) return;
			st.waiting = false;
			st.nextAt = Math.max(st.nextAt, now);
			if (st.verify) {
				st.verify = false;
				if (modelMatches(st, h)) {
					stepper = null; // done, and the server agrees
					return;
				}
				// the server shows something else: go on from what it shows (after three times move by move,
				// waiting for every answer)
				if (++st.rebuilds > 2) st.perMove = true;
				PoxInventoryClient.LOG.info("[PoxInventory] step sort: the server shows something else, going on from there (" + st.rebuilds + ")");
				if (st.rebuilds > 6) {
					stopStepper(mc, "sorting stopped (the container does not do what was expected)");
					return;
				}
			}
			if (!h.getCursorStack().isEmpty()) {
				int cell = cursorHome(st, h.getCursorStack());
				if (cell < 0) {
					stopStepper(mc, "sorting stopped (no room for the item on the cursor)");
					return;
				}
				mc.interactionManager.clickSlot(h.syncId, st.cells.get(cell).id, 0, SlotActionType.PICKUP, mc.player);
				st.lastClick = now;
				waitForServer(st); // then a fresh copy of what the server shows
				return;
			}
			readModel(st);
		}
		int guard = 0;
		while (stepper == st && now >= st.nextAt && guard++ < 256) {
			if (st.clicks != null && st.ci < st.clicks.length) {
				int cell = st.clicks[st.ci++];
				mc.interactionManager.clickSlot(h.syncId, st.cells.get(cell).id, 0, SlotActionType.PICKUP, mc.player);
				simulate(st, cell);
				st.lastClick = now;
				st.nextAt = delay <= 0 ? now : st.nextAt + delay;
				if (st.nextAt < now - 200) st.nextAt = now;
				continue;
			}
			if (st.clicks != null) { // a move is done
				st.clicks = null;
				if (st.perMove || st.curType >= 0) {
					waitForServer(st);
					return;
				}
			}
			int[] plan = planStepper(st);
			if (plan == null) { // everything in place on the copy: check with the server
				waitForServer(st);
				st.verify = true;
				return;
			}
			if (plan == STUCK) {
				stopStepper(mc, "sorting stopped (free one slot of the bag and sort again)");
				return;
			}
			String key = java.util.Arrays.toString(plan);
			if (key.equals(st.lastPlan)) {
				if (++st.samePlan > 2) { // the copy does not change: check with the server
					st.samePlan = 0;
					st.lastPlan = "";
					waitForServer(st);
					st.verify = true;
					return;
				}
			} else {
				st.lastPlan = key;
				st.samePlan = 0;
			}
			if (++st.steps > st.cells.size() * 12) {
				stopStepper(mc, "sorting stopped");
				return;
			}
			st.clicks = plan;
			st.ci = 0;
			st.from = plan[0];
		}
	}

	/** Clicks to drop (part of) src onto target of the same kind; what does not fit goes back to src. */
	private static int[] mergeClicks(int src, int target, int[] count, int base, int cap) {
		int picked = count[src] > base ? base : count[src]; // from a stack over a normal stack a click takes one
		return picked + count[target] > cap ? new int[] {src, target, src} : new int[] {src, target};
	}

	/** The clicks of the next move on the copy, null when everything is in place, STUCK when no move is left. */
	private static int[] planStepper(Stepper s) {
		int n = s.cells.size();
		List<ItemStack> types = s.types;
		int[] type = s.type, count = s.count, base = s.base == null ? new int[0] : s.base, cap = s.cap == null ? new int[0] : s.cap;
		int nt = types.size();

		// 1. merge
		for (int t = 0; t < nt; t++) {
			if (cap[t] <= 1) continue;
			int target = -1, src = -1;
			for (int i = 0; i < n; i++) {
				if (type[i] != t) continue;
				if (target < 0) {
					if (count[i] < cap[t]) target = i;
				} else src = i;
			}
			if (target >= 0 && src >= 0) return mergeClicks(src, target, count, base[t], cap[t]);
		}

		// 2. kinds into place (kinds no longer in the bag get no block)
		int[] rank = rank(types, type, count);
		int[] stacksOf = new int[nt];
		for (int i = 0; i < n; i++) if (type[i] >= 0) stacksOf[type[i]]++;
		Integer[] byRank = new Integer[nt];
		for (int t = 0; t < nt; t++) byRank[t] = t;
		java.util.Arrays.sort(byRank, Comparator.comparingInt(t -> rank[t]));
		int[] want = new int[n];
		java.util.Arrays.fill(want, -1);
		int[] blockStart = new int[nt], blockEnd = new int[nt];
		int p = 0;
		for (int r = 0; r < nt; r++) {
			int t = byRank[r];
			blockStart[t] = p;
			for (int k = 0; k < stacksOf[t]; k++) want[p++] = t;
			blockEnd[t] = p - 1;
		}
		int done = 0;
		for (int i = 0; i < n; i++) if (type[i] == want[i]) done++;
		s.progress = done / (float) Math.max(1, n);
		for (int i = 0; i < n; i++) {
			if (type[i] == want[i] || want[i] < 0) continue;
			int w = want[i], j = -1;
			for (int k = i + 1; k < n; k++) {
				if (type[k] != w || want[k] == type[k]) continue; // never take a stack that is already in place
				if (j < 0 || count[k] >= cap[w] && count[j] < cap[w]) j = k; // full stacks first, the partial one last
			}
			if (j < 0) for (int k = i + 1; k < n; k++) if (type[k] == w) { j = k; break; }
			if (j < 0) return STUCK;
			if (type[i] < 0) return new int[] {j, i}; // what is picked up fits into the empty slot
			int x = type[i];
			// the stack in the way goes to an empty slot (or onto its kind with room) behind it
			// (all of it at once: a rest left behind would be merged back first)
			int e = -1;
			for (int k = n - 1; k > i && e < 0; k--) if (k != j && type[k] < 0) e = k;
			for (int k = n - 1; k > i && e < 0; k--) if (k != j && type[k] == x && count[k] + count[i] <= cap[x]) e = k;
			if (e >= 0) return count[i] > base[x] ? new int[] {i, e, i, e} : new int[] {i, e}; // all of it fits there
			boolean bigI = count[i] > base[x], bigJ = count[j] > base[w];
			if (!bigI && !bigJ) return new int[] {j, i, j};
			if (bigI && !bigJ) return new int[] {i, j, i, j};
			if (!bigI) return new int[] {j, i, j, i};
			// both over a normal stack: first swap the one in the way with a small stack behind it
			for (int k = n - 1; k > i; k--) {
				if (k == j || type[k] < 0 || count[k] > base[type[k]]) continue;
				return new int[] {i, k, i, k};
			}
			return STUCK; // no move left (every stack over a normal stack and no free slot)
		}

		// 3. the partial stack at the end of its block
		for (int t = 0; t < nt; t++) {
			if (stacksOf[t] == 0) continue;
			int q = blockEnd[t];
			for (int a = blockStart[t]; a < q; a++) if (count[a] < cap[t]) return mergeClicks(q, a, count, base[t], cap[t]);
		}
		return null;
	}

	// ------------------------------------------------------------------ careful sorting (server confirmed)

	/*
	 * Containers whose slots hold more than the client knows (server backpacks with 128 per slot ...): the client
	 * cuts every stack it is sent down to 64, so it neither sees the real amounts nor predicts any click right.
	 * Each click therefore waits for the server, and the moves are planned from the item kinds only (what is in
	 * which slot is always right, only the amounts are not). The real amount of a stack shows on the cursor.
	 *  1. merge: the last stack of a kind is dropped onto the first stack of that kind that is not known to be full
	 *     (the server fills it up to its real size). Something left on the cursor = that slot is full; the rest goes
	 *     back. In the end every kind has full stacks and at most one partial one.
	 *  2. move: the kinds are put into place by swapping whole stacks, only ever onto another kind or an empty slot
	 *     (dropped onto the same kind a stack would merge instead of swap).
	 *  3. the partial stack of a kind goes to the end of its block: a full stack is dropped onto it (fills it) and
	 *     the rest goes where the full stack was.
	 */
	private static final int MERGE = 0, MOVE = 1, FIX = 2, READ = 3;

	private static final class Careful {
		List<Slot> cells;
		boolean[] full;
		int[] real; // real amount of a stack where known (seen on the cursor), else -1
		int syncId, steps, picked, dstBefore;
		int kind, src, dst, opIndex = -1; // opIndex -1 = no move running; clicks: src, dst, src (if cursor)
		String lastPlan = "";
		int samePlan, factor = 1;
		long clickAt, changedAt;
		int seenRev;
		boolean clicked;
		float progress;
	}

	private static Careful careful;

	private static void startCareful(ScreenHandler h, List<Slot> region) {
		Careful c = new Careful();
		c.cells = region;
		c.full = new boolean[region.size()];
		c.real = new int[region.size()];
		java.util.Arrays.fill(c.real, -1);
		for (int i = 0; i < region.size(); i++) {
			ItemStack st = region.get(i).getStack();
			c.full[i] = !st.isEmpty() && st.getMaxCount() <= 1;
		}
		c.syncId = h.syncId;
		c.seenRev = h.getRevision();
		c.changedAt = System.currentTimeMillis();
		careful = c;
	}

	private static int ping(MinecraftClient mc) {
		if (mc.getNetworkHandler() == null || mc.player == null) return 0;
		net.minecraft.client.network.PlayerListEntry e = mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
		return e == null ? 0 : Math.min(1000, Math.max(0, e.getLatency()));
	}

	private static void stopCareful(MinecraftClient mc, String msg) {
		Careful c = careful;
		careful = null;
		if (c == null || mc.player == null || mc.interactionManager == null) return;
		ScreenHandler h = mc.player.currentScreenHandler;
		if (h != null && h.syncId == c.syncId && !h.getCursorStack().isEmpty()) putDown(mc, h, c);
		if (msg != null) mc.player.sendMessage(Text.literal("PoxInventory: " + msg), true);
	}

	/** Never leave anything on the cursor: into the slot the move took it from if empty, else any empty slot. */
	private static boolean putDown(MinecraftClient mc, ScreenHandler h, Careful c) {
		Slot back = c.opIndex >= 0 && !c.cells.get(c.src).hasStack() ? c.cells.get(c.src) : null;
		if (back == null) for (Slot sl : c.cells) if (!sl.hasStack()) { back = sl; break; }
		if (back == null) return false;
		mc.interactionManager.clickSlot(h.syncId, back.id, 0, SlotActionType.PICKUP, mc.player);
		c.clicked = true;
		c.clickAt = System.currentTimeMillis();
		return true;
	}

	/** Plans the next move into c.kind / c.src / c.dst; false when everything is in place. */
	private static boolean planCareful(Careful c) {
		int n = c.cells.size();
		List<ItemStack> types = new ArrayList<>();
		int[] type = new int[n], weight = new int[n];
		for (int i = 0; i < n; i++) {
			ItemStack st = c.cells.get(i).getStack();
			type[i] = -1;
			if (st.isEmpty()) {
				c.full[i] = false;
				c.real[i] = -1;
				continue;
			}
			int t = -1;
			for (int k = 0; k < types.size(); k++) if (ItemStack.areItemsAndComponentsEqual(types.get(k), st)) { t = k; break; }
			if (t < 0) {
				t = types.size();
				types.add(st.copyWithCount(1));
			}
			type[i] = t;
			// the amount for the "Amount" order: full stacks count with the real slot size (seen on the cursor)
			weight[i] = st.getMaxCount() <= 1 ? 1 : c.full[i] ? st.getMaxCount() * c.factor
				: c.real[i] >= 0 ? c.real[i] : st.getCount();
		}
		int nt = types.size();

		// 1. merge
		for (int t = 0; t < nt; t++) {
			if (types.get(t).getMaxCount() <= 1) continue;
			int target = -1, src = -1;
			for (int i = 0; i < n; i++) {
				if (type[i] != t) continue;
				if (target < 0) {
					if (!c.full[i]) target = i;
				} else src = i;
			}
			if (target >= 0 && src >= 0) return plan(c, MERGE, src, target);
		}

		// the "Amount" order needs the real amounts: a partial stack that shows a full normal stack may hold more
		if (activeOrder == 3) {
			for (int i = 0; i < n; i++) {
				ItemStack st = c.cells.get(i).getStack();
				if (type[i] >= 0 && !c.full[i] && c.real[i] < 0 && st.getMaxCount() > 1 && st.getCount() >= st.getMaxCount())
					return plan(c, READ, i, i);
			}
		}

		// 2. kinds into place (order of the normal sorting, empty slots last)
		int[] rank = rank(types, type, weight);
		int[] stacksOf = new int[nt];
		for (int i = 0; i < n; i++) if (type[i] >= 0) stacksOf[type[i]]++;
		Integer[] byRank = new Integer[nt];
		for (int t = 0; t < nt; t++) byRank[t] = t;
		java.util.Arrays.sort(byRank, Comparator.comparingInt(t -> rank[t]));
		int[] want = new int[n];
		java.util.Arrays.fill(want, -1);
		int[] blockStart = new int[nt], blockEnd = new int[nt];
		int p = 0;
		for (int r = 0; r < nt; r++) {
			int t = byRank[r];
			blockStart[t] = p;
			for (int k = 0; k < stacksOf[t]; k++) want[p++] = t;
			blockEnd[t] = p - 1;
		}
		int done = 0;
		for (int i = 0; i < n; i++) if (type[i] == want[i]) done++;
		c.progress = 0.2f + 0.75f * done / Math.max(1, n);
		for (int i = 0; i < n; i++) {
			if (type[i] == want[i] || want[i] < 0) continue;
			int src = -1;
			for (int j = i + 1; j < n; j++) {
				if (type[j] != want[i] || want[j] == type[j]) continue; // never take a stack that is already in place
				if (src < 0 || c.full[j] && !c.full[src]) src = j; // full stacks first, the partial one last
			}
			if (src < 0) return false; // cannot happen: the stacks add up
			return plan(c, MOVE, src, i);
		}

		// 3. the partial stack at the end of its block
		for (int t = 0; t < nt; t++) {
			int q = blockEnd[t];
			if (!c.full[q]) continue;
			for (int a = blockStart[t]; a < q; a++) if (!c.full[a]) return plan(c, FIX, q, a);
		}
		return false;
	}

	private static boolean plan(Careful c, int kind, int src, int dst) {
		c.kind = kind;
		c.src = src;
		c.dst = dst;
		return true;
	}

	private static void pumpCareful(MinecraftClient mc) {
		Careful c = careful;
		ScreenHandler h = mc.player == null ? null : mc.player.currentScreenHandler;
		if (h == null || mc.interactionManager == null || h.syncId != c.syncId || !(mc.currentScreen instanceof HandledScreen<?>)) {
			careful = null;
			return;
		}
		long now = System.currentTimeMillis();
		if (h.getRevision() != c.seenRev) {
			c.seenRev = h.getRevision();
			c.changedAt = now;
		}
		// after a click: wait for the server (no slot updates for a moment), at least the click delay and the ping
		if (c.clicked) {
			// an answer came after the click and then nothing for a moment, or no answer for a long while
			boolean answered = c.changedAt > c.clickAt;
			long since = now - c.clickAt;
			boolean quiet = now - c.changedAt >= 120;
			boolean done = answered && quiet && since >= Math.max(Math.max(60, Config.sortDelay), ping(mc) * 3 / 2 + 40)
				|| quiet && since >= ping(mc) * 2L + 300 || since >= 3000;
			if (!done) return;
			c.clicked = false;
		}
		ItemStack cur = h.getCursorStack();
		boolean cursor = !cur.isEmpty();
		if (cursor && cur.getMaxCount() > 1) { // the real amount: the server's slot size
			int f = (cur.getCount() + cur.getMaxCount() - 1) / cur.getMaxCount();
			if (f > c.factor) c.factor = Integer.highestOneBit(f - 1) << 1;
		}
		if (c.opIndex == 1 && !cursor) c.opIndex = -1; // the stack was not picked up: plan again
		else if (c.opIndex == 1) {
			c.picked = cur.getCount(); // the real amount of the picked stack
			ItemStack d = c.cells.get(c.dst).getStack(); // and of the stack it goes onto, where known
			c.dstBefore = c.real[c.dst] >= 0 ? c.real[c.dst] : d.isEmpty() ? 0 : d.getCount() < d.getMaxCount() ? d.getCount() : -1;
		}
		else if (c.opIndex == 2) { // what the server did with the drop
			int left = cursor ? cur.getCount() : -1;
			if (c.kind == READ) {
				c.real[c.src] = cursor ? -1 : c.picked;
			} else if (c.kind == MOVE) {
				boolean f = c.full[c.src];
				c.full[c.src] = c.full[c.dst];
				c.full[c.dst] = f;
				c.real[c.dst] = c.picked;
				c.real[c.src] = left;
			} else { // MERGE / FIX: something left on the cursor = the slot dropped on is full now
				int before = c.dstBefore;
				c.full[c.dst] = cursor || c.full[c.dst];
				c.real[c.dst] = cursor ? -1 : before >= 0 && c.kind == MERGE ? before + c.picked : -1;
				c.full[c.src] = false;
				c.real[c.src] = left;
			}
		}
		if (c.opIndex == 2 && !cursor || c.opIndex >= 3) c.opIndex = -1;
		if (c.opIndex < 0) {
			if (cursor) { // something is left on the cursor: put it down first
				if (!putDown(mc, h, c)) stopCareful(mc, "sorting stopped (item on the cursor)");
				return;
			}
			if (!planCareful(c)) {
				careful = null; // done
				return;
			}
			String key = c.kind + ":" + c.src + ">" + c.dst;
			if (key.equals(c.lastPlan)) {
				if (++c.samePlan > 2) { // the server does not take this move
					stopCareful(mc, "sorting stopped (the container refused a move)");
					return;
				}
			} else {
				c.lastPlan = key;
				c.samePlan = 0;
			}
			if (++c.steps > c.cells.size() * 8) {
				stopCareful(mc, "sorting stopped");
				return;
			}
			c.opIndex = 0;
		}
		int cell = c.opIndex == 1 ? c.dst : c.src;
		c.opIndex++;
		mc.interactionManager.clickSlot(h.syncId, c.cells.get(cell).id, 0, SlotActionType.PICKUP, mc.player);
		c.clicked = true;
		c.clickAt = now;
	}

	/** Sends due clicks. Called every client tick and every frame of the open screen. */
	public static void pump() {
		if (verifying) {
			pumpVerify(MinecraftClient.getInstance());
			return;
		}
		if (stepper != null) {
			pumpStepper(MinecraftClient.getInstance());
			return;
		}
		if (careful != null) {
			pumpCareful(MinecraftClient.getInstance());
			return;
		}
		if (retryRegion != null && System.currentTimeMillis() >= retryAt) {
			List<Slot> r = retryRegion;
			retryRegion = null;
			MinecraftClient mc = MinecraftClient.getInstance();
			ScreenHandler h = mc.player == null ? null : mc.player.currentScreenHandler;
			if (h != null && h.syncId == retrySync && h.getCursorStack().isEmpty()) {
				if (retryFast) startStepper(h, r); // after the server had its turn (gem bag packing)
				else {
					if (mc.currentScreen != null) bigScreens.add(mc.currentScreen.getTitle().getString());
					if (Slots.isVanillaStorage(h)) startCareful(h, r); // larger slots than the client knew
					else startStepper(h, r);
				}
			}
			retryFast = false;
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
			// no check right after each click: on a server, updates of other things (an item in the inventory that
			// changes, a bag item ...) bring resyncs of an older state while clicks are on their way, and the client
			// briefly shows something else. The result is checked once, at the end.
			vLastClick = now;
			nextAt = delay <= 0 ? now : nextAt + delay;
			if (nextAt < now - 200) nextAt = now; // do not burst after a lag spike
		}
		if (steps != null && stepIndex >= steps.size()) {
			steps = null;
			verifying = true;
			vRev = mc.player.currentScreenHandler.getRevision();
			vChangedAt = now;
			vAnswered = false;
		}
	}

	/** The fast sort is sent: once the server has answered, compare; on a difference sort on from what it shows. */
	private static void pumpVerify(MinecraftClient mc) {
		ScreenHandler h = mc.player == null ? null : mc.player.currentScreenHandler;
		if (h == null || mc.interactionManager == null || h.syncId != syncId || !(mc.currentScreen instanceof HandledScreen<?>)) {
			verifying = false;
			stop();
			return;
		}
		long now = System.currentTimeMillis();
		if (h.getRevision() != vRev) {
			vRev = h.getRevision();
			vChangedAt = now;
			vAnswered = true;
		}
		long since = now - vLastClick;
		boolean quiet = now - vChangedAt >= 100;
		boolean done = vAnswered && quiet && since >= 60 || quiet && since >= ping(mc) * 2L + 300 || since >= 3000;
		if (!done) return;
		verifying = false;
		List<Slot> region = cells;
		boolean same = h.getCursorStack().isEmpty(), bigger = false;
		int at = -1;
		for (int c = 0; c < region.size(); c++) {
			ItemStack a = region.get(c).getStack();
			if (!a.isEmpty() && a.getCount() > Math.min(a.getMaxCount(), region.get(c).getMaxItemCount(a))) bigger = true;
			// item and amount only: some servers change item data on their own (lore, timers)
			boolean ok = finalType[c] < 0 ? a.isEmpty()
				: !a.isEmpty() && a.getCount() == finalCount[c] && a.getItem() == typeStacks.get(finalType[c]).getItem();
			if (!ok && at < 0) at = c;
			same &= ok;
		}
		stop();
		if (same) return;
		PoxInventoryClient.LOG.info("[PoxInventory] sort result differs from the plan (slot " + at + ", cursor "
			+ (h.getCursorStack().isEmpty() ? "empty" : "full") + "): sorting on");
		boolean container = !(region.get(0).inventory instanceof PlayerInventory);
		if (container && Slots.isVanillaStorage(h)) {
			// a game chest window whose result differs although the client predicts it exactly: the server does
			// something else (e.g. holds more per slot than it shows) - the careful way, which reads real amounts.
			// Remembered for the game session only when the server really shows more than a slot holds.
			if (bigger && mc.currentScreen != null) bigScreens.add(mc.currentScreen.getTitle().getString());
			startCareful(h, region);
		} else startStepper(h, region); // on from what the server shows, on its own copy, checked at the end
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

	/** Ends every kind of sorting (leaving the server). */
	public static void stopAll() {
		stop();
		verifying = false;
		careful = null;
		stepper = null;
		retryRegion = null;
		retryFast = false;
	}

	public static void stop() {
		steps = null;
		cells = null;
		typeStacks = null;
	}
}
