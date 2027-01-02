package dev.pox.inventory;

import dev.pox.inventory.ui.Gfx;
import dev.pox.inventory.ui.Icon;
import dev.pox.inventory.ui.Theme;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.Ingredient;
import net.minecraft.recipe.RecipeEntry;
import net.minecraft.recipe.RecipeMatcher;
import net.minecraft.recipe.ShapedRecipe;
import net.minecraft.screen.AbstractFurnaceScreenHandler;
import net.minecraft.screen.AbstractRecipeScreenHandler;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;

/**
 * Crafting never takes items from locked slots. A click in the recipe book lets the server fill the grid, and the
 * server knows nothing about locked slots: it takes the first matching stack, hotbar first. So when an ingredient
 * also lies in a locked slot, the request is not sent; the ingredients are laid into the grid from the other slots
 * with normal clicks (PoxInventory's click delay). If only the locked items would make the recipe possible, nothing
 * is moved and a notice names them; the recipe book shows a lock on such recipes.
 */
public final class LockedCraft {
	private LockedCraft() {}

	/** How the last request ended. */
	public enum Result { NONE, FILLED, NOTHING, LOCKED, FAILED }

	private static final int IDLE = 0, SETTLE = 1, FILL = 2, CHECK = 3;
	private static Plan plan;
	private static Result after = Result.FILLED;
	private static int state = IDLE;
	private static Result result = Result.NONE;
	private static long endedAt, since, changed;
	private static int syncId, startRevision, seenRevision, settleMs;
	private static RecipeEntry<?> recipe;
	private static boolean all, quiet;

	public static boolean running() {
		return state != IDLE;
	}

	public static Result result() {
		return result;
	}

	public static long endedAt() {
		return endedAt;
	}

	// ------------------------------------------------------------------ what counts

	/** Only plain items: the server itself never takes worn, enchanted, renamed or special items for a recipe. */
	static boolean plain(ItemStack st) {
		return !st.isEmpty() && st.getComponentChanges().isEmpty();
	}

	/** True when the server could take something from a locked slot for this recipe. */
	public static boolean needed(RecipeEntry<?> r) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (r == null || mc.player == null || !LockManager.anyLocked()) return false;
		PlayerInventory inv = mc.player.getInventory();
		for (int i = 0; i < 36; i++) {
			if (!LockManager.isLocked(i) || !plain(inv.getStack(i))) continue;
			for (Ingredient ing : r.value().getIngredients()) if (!ing.isEmpty() && ing.test(inv.getStack(i))) return true;
		}
		return false;
	}

	/** What can be used: the inventory (with or without the locked slots) and what already lies in the grid. */
	private static RecipeMatcher matcher(MinecraftClient mc, ScreenHandler h, boolean withLocked) {
		RecipeMatcher m = new RecipeMatcher();
		PlayerInventory inv = mc.player.getInventory();
		for (int i = 0; i < 36; i++)
			if (plain(inv.getStack(i)) && (withLocked || !LockManager.isLocked(i))) m.addInput(inv.getStack(i));
		if (h instanceof AbstractRecipeScreenHandler<?, ?> rh) for (int s : inputs(rh)) if (plain(h.getSlot(s).getStack())) m.addInput(h.getSlot(s).getStack());
		return m;
	}

	/** The recipe works only with items from locked slots. */
	public static boolean onlyLocked(RecipeEntry<?> r) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!needed(r)) return false;
		ScreenHandler h = mc.player.currentScreenHandler;
		return !matcher(mc, h, false).match(r.value(), null) && matcher(mc, h, true).match(r.value(), null);
	}

	private static final Map<Object, String> marks = new HashMap<>();
	private static long marksAt;

	/** For the recipe book: the locked ingredients that are missing for this recipe, null when they are not the reason. */
	public static String lockedFor(RecipeEntry<?> r) {
		if (!Config.lockRecipes || r == null || !LockManager.anyLocked()) return null;
		long now = System.currentTimeMillis();
		if (now - marksAt > 250) { // the book asks every frame
			marks.clear();
			marksAt = now;
		}
		String s = marks.computeIfAbsent(r.id(), k -> onlyLocked(r) ? names(r) : "");
		return s.isEmpty() ? null : s;
	}

	/** Names of the ingredients that lie in locked slots and of which the other slots have too little. */
	private static String names(RecipeEntry<?> r) {
		MinecraftClient mc = MinecraftClient.getInstance();
		PlayerInventory inv = mc.player.getInventory();
		Map<String, Integer> out = new LinkedHashMap<>();
		List<Ingredient> ings = r.value().getIngredients();
		for (Ingredient ing : ings) {
			if (ing.isEmpty()) continue;
			int cells = 0, free = 0;
			String name = null;
			for (Ingredient o : ings) if (o.equals(ing)) cells++;
			for (int i = 0; i < 36; i++) {
				ItemStack st = inv.getStack(i);
				if (!plain(st) || !ing.test(st)) continue;
				if (!LockManager.isLocked(i)) free += st.getCount();
				else if (name == null) name = st.getName().getString();
			}
			if (name != null && free < cells) out.put(name, 1);
		}
		if (out.isEmpty()) return "ingredients";
		return String.join(", ", out.keySet());
	}

	// ------------------------------------------------------------------ requests

	/** Slots of the grid (without the result), row by row. */
	static int[] inputs(AbstractRecipeScreenHandler<?, ?> h) {
		int n = h.getCraftingWidth() * h.getCraftingHeight(), res = h.getCraftingResultSlotIndex();
		int[] out = new int[n];
		for (int i = 0, s = 0; i < n; s++) if (s != res) out[i++] = s;
		return out;
	}

	/** Grid place of ingredient k in a grid with this many slots. */
	static int place(RecipeEntry<?> r, int k, int cells) {
		int width = cells == 9 ? 3 : cells == 4 ? 2 : 1;
		if (r.value() instanceof ShapedRecipe s) return k / s.getWidth() * width + k % s.getWidth();
		return k;
	}

	/** A recipe is about to be requested from the server (recipe book, other mods). @return true: handled here */
	public static boolean onRequest(int sync, RecipeEntry<?> r, boolean craftAll) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || r == null || mc.player.currentScreenHandler == null || mc.player.currentScreenHandler.syncId != sync) return false;
		if (!needed(r) || !mc.player.getRecipeBook().contains(r)) return false; // (not unlocked: the server ignores it)
		if (running()) return true;
		begin(r, craftAll, false, 0);
		return true;
	}

	/** Lays the recipe into the grid from slots that are not locked. afterCraft: wait for the server's answer first. */
	static void begin(RecipeEntry<?> r, boolean craftAll, boolean afterCraft, int answerMs) {
		MinecraftClient mc = MinecraftClient.getInstance();
		ScreenHandler h = mc.player.currentScreenHandler;
		recipe = r;
		all = craftAll;
		quiet = afterCraft;
		result = Result.NONE;
		syncId = h.syncId;
		startRevision = seenRevision = h.getRevision();
		since = changed = System.currentTimeMillis();
		settleMs = answerMs;
		state = SETTLE;
		if (!afterCraft) fill(mc, h);
	}

	private static void end(Result r) {
		state = IDLE;
		result = r;
		endedAt = System.currentTimeMillis();
	}

	static void pump() {
		if (state == IDLE) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		ScreenHandler h = mc.player == null ? null : mc.player.currentScreenHandler;
		if (h == null || h.syncId != syncId) {
			end(Result.NONE);
			return;
		}
		long now = System.currentTimeMillis();
		if (state == FILL) {
			since = changed = now;
			if (!Transfers.running()) state = CHECK;
			return;
		}
		if (h.getRevision() != seenRevision) {
			seenRevision = h.getRevision();
			changed = now;
		}
		if (state == CHECK) { // all clicks are out: wait until the server has shown the planned grid
			int ping = Extras.ping(mc);
			if (now - since >= ping + 50 && now - changed >= 50 && plan.done(h)) end(after);
			else if (now - since > ping * 2L + 1500) {
				if (!h.getCursorStack().isEmpty()) {
					Slot s = emptySlot(h);
					if (s != null) Transfers.click(h, s, SlotActionType.PICKUP);
				}
				tell("The server did not take the clicks, nothing was crafted", recipe);
				end(Result.FAILED);
			}
			return;
		}
		boolean answered = seenRevision != startRevision && now - changed >= 50;
		if (answered || now - since > settleMs) fill(mc, h);
	}

	private static void fill(MinecraftClient mc, ScreenHandler h) {
		RecipeMatcher free = matcher(mc, h, false);
		if (!free.match(recipe.value(), null)) {
			boolean locked = matcher(mc, h, true).match(recipe.value(), null);
			if (locked && !quiet) tell("Can't craft: " + names(recipe) + " locked", recipe);
			after = locked ? Result.LOCKED : Result.NOTHING;
			plan = quiet && known(h) ? Plan.emptyGrid((AbstractRecipeScreenHandler<?, ?>) h, recipe) : null;
			if (plan == null || plan.clicks.isEmpty() || !h.getCursorStack().isEmpty() || Transfers.running() || Sorter.running()) end(after);
			else click(mc, h); // bulk crafting is over: what is left in the grid goes back
			return;
		}
		if (!known(h)) {
			// windows of other mods: their slots are not known well enough, and the server could empty a locked slot
			tell("Locked slots hold an ingredient: put it in by hand", recipe);
			end(Result.LOCKED);
			return;
		}
		if (!h.getCursorStack().isEmpty() || Sorter.running() || Transfers.running()) {
			end(Result.NONE);
			return;
		}
		plan = Plan.of((AbstractRecipeScreenHandler<?, ?>) h, recipe, all);
		if (plan == null) {
			end(Result.NONE); // no room to empty the grid first
			return;
		}
		after = Result.FILLED;
		click(mc, h);
	}

	/** Windows whose slots are known. */
	static boolean known(ScreenHandler h) {
		return h instanceof CraftingScreenHandler || h instanceof PlayerScreenHandler || h instanceof AbstractFurnaceScreenHandler;
	}

	private static void click(MinecraftClient mc, ScreenHandler h) {
		state = FILL;
		ArrayDeque<Click> todo = new ArrayDeque<>(plan.clicks);
		Transfers.start(h, x -> {
			Click c = todo.poll();
			if (c == null) return false;
			mc.interactionManager.clickSlot(x.syncId, c.slot, c.button, c.type, mc.player);
			return true;
		});
	}

	private static Slot emptySlot(ScreenHandler h) {
		for (Slot s : h.slots) {
			int idx = Slots.playerIndex(s);
			if (idx >= 0 && idx <= 35 && !LockManager.isLocked(idx) && !s.hasStack()) return s;
		}
		return null;
	}

	// ------------------------------------------------------------------ the clicks

	record Click(int slot, int button, SlotActionType type) {}

	/**
	 * All clicks are worked out beforehand on a copy of the slots: every change in the grid makes the server send its
	 * state again, and with the way there and back that is an older one than the clicks already made.
	 */
	static final class Plan {
		final List<Click> clicks = new ArrayList<>();
		final ItemStack[] at; // the slots as they are after the clicks
		final int[] grid; // grid slots
		private final int[] want; // item id wanted in each grid slot (0 = empty)
		private final boolean[] free; // player slots that may be used
		private final RecipeEntry<?> recipe;
		private ItemStack cursor = ItemStack.EMPTY;
		private int target;
		private boolean onlyEmpty;

		/** @return null when it cannot be laid in (no room to empty the grid first) */
		static Plan of(AbstractRecipeScreenHandler<?, ?> h, RecipeEntry<?> recipe, boolean all) {
			Plan p = new Plan(h, recipe);
			return p.build(all) && p.cursor.isEmpty() ? p : null;
		}

		/** Only takes back what lies in the grid. */
		static Plan emptyGrid(AbstractRecipeScreenHandler<?, ?> h, RecipeEntry<?> recipe) {
			Plan p = new Plan(h, recipe);
			p.onlyEmpty = true;
			return p.clear() ? p : null;
		}

		private boolean clear() {
			for (int g : grid) {
				if (at[g].isEmpty()) continue;
				left(g);
				if (!putBack(-1)) return false;
			}
			return true;
		}

		/** Exactly these items (one id per grid slot, 0 = empty), target of each; whole: more than that is fine, fewer clicks. */
		static Plan laid(ScreenHandler h, int[] grid, RecipeEntry<?> recipe, int[] ids, int target, boolean whole) {
			Plan p = new Plan(h, grid, recipe);
			if (!p.clear()) return null;
			System.arraycopy(ids, 0, p.want, 0, p.want.length);
			p.target = target;
			return p.layAll(whole) && p.cursor.isEmpty() ? p : null;
		}

		/** Takes back what lies in these slots. */
		static Plan emptied(ScreenHandler h, int[] grid, RecipeEntry<?> recipe) {
			Plan p = new Plan(h, grid, recipe);
			p.onlyEmpty = true;
			return p.clear() ? p : null;
		}

		private Plan(AbstractRecipeScreenHandler<?, ?> h, RecipeEntry<?> recipe) {
			this(h, inputs(h), recipe);
		}

		private Plan(ScreenHandler h, int[] inputs, RecipeEntry<?> recipe) {
			this.recipe = recipe;
			grid = inputs;
			want = new int[grid.length];
			at = new ItemStack[h.slots.size()];
			free = new boolean[at.length];
			for (Slot s : h.slots) {
				at[s.id] = s.getStack().copy();
				int idx = Slots.playerIndex(s);
				free[s.id] = idx >= 0 && idx <= 35 && !LockManager.isLocked(idx);
			}
		}

		private boolean build(boolean all) {
			if (!all && matches()) target = at[grid[first()]].getCount() + 1; // the same recipe once more on top
			else {
				if (!clear() || !choose(all)) return false;
			}
			return layAll(all);
		}

		private boolean layAll(boolean all) {
			java.util.Set<Integer> seen = new java.util.HashSet<>();
			for (int id : want) {
				if (id == 0 || !seen.add(id)) continue;
				for (int n = 0; n < 40 && lay(id, all); n++) if (!cursor.isEmpty()) return false;
			}
			for (int i = 0; i < grid.length; i++) if (want[i] != 0 && at[grid[i]].getCount() < 1) return false;
			return true;
		}

		private int first() {
			for (int i = 0; i < want.length; i++) if (want[i] != 0) return i;
			return 0;
		}

		/** Grid place of ingredient k. */
		private int place(int k) {
			return LockedCraft.place(recipe, k, grid.length);
		}

		/** This recipe already lies in the grid and there is room for one more of each. */
		private boolean matches() {
			List<Ingredient> ings = recipe.value().getIngredients();
			java.util.Arrays.fill(want, 0);
			for (int k = 0; k < ings.size(); k++) {
				if (ings.get(k).isEmpty()) continue;
				int p = place(k);
				ItemStack st = p < grid.length ? at[grid[p]] : ItemStack.EMPTY;
				if (!plain(st) || !ings.get(k).test(st) || st.getCount() >= st.getMaxCount()) return false;
				want[p] = RecipeMatcher.getItemId(st);
			}
			for (int i = 0; i < grid.length; i++) if (want[i] == 0 && !at[grid[i]].isEmpty()) return false;
			return true;
		}

		/** Which item goes where and how many, like the server works it out, but without the locked slots. */
		private boolean choose(boolean all) {
			RecipeMatcher m = new RecipeMatcher();
			for (int i = 0; i < at.length; i++) if (free[i] && plain(at[i])) m.addInput(at[i]);
			int k = all ? m.countCrafts(recipe, null) : 1;
			IntList ids = new IntArrayList();
			if (k <= 0 || !m.match(recipe.value(), ids, k)) return false;
			java.util.Arrays.fill(want, 0);
			for (int i = 0; i < ids.size(); i++) {
				int id = ids.getInt(i);
				if (id == 0) continue;
				int p = place(i);
				if (p >= grid.length) return false;
				want[p] = id;
				k = Math.min(k, RecipeMatcher.getStackFromId(id).getMaxCount());
			}
			target = k;
			return true;
		}

		/** One stack of this item into the grid. @return false when nothing is left to do */
		private boolean lay(int id, boolean all) {
			List<Integer> needy = new ArrayList<>();
			int empty = 0, missing = 0;
			for (int i = 0; i < grid.length; i++) {
				if (want[i] != id || at[grid[i]].getCount() >= target) continue;
				needy.add(grid[i]);
				missing += target - at[grid[i]].getCount();
				if (at[grid[i]].isEmpty()) empty++;
			}
			if (needy.isEmpty()) return false;
			needy.sort(Comparator.comparingInt(g -> at[g].getCount()));
			ItemStack sample = RecipeMatcher.getStackFromId(id);
			int src = -1, have = 0;
			for (int i = 0; i < at.length; i++) {
				if (!free[i] || !plain(at[i]) || at[i].getItem() != sample.getItem()) continue;
				have += at[i].getCount();
				if (src < 0 || at[i].getCount() > at[src].getCount()) src = i;
			}
			if (src < 0) return false;
			int c = at[src].getCount(), n = needy.size();
			int q = Math.min(c / n, sample.getMaxCount() - at[needy.get(n - 1)].getCount());
			left(src);
			if (all && (n == 1 || empty > 0 && target > 1 && c >= target && have - c >= target * (empty - 1))) {
				left(needy.get(0)); // a whole stack into one place
			} else {
				if (all && q >= 2 && missing > 9) drag(needy, q); // spread evenly, like dragging with the left button
				while (!cursor.isEmpty()) { // one by one with the right button, always onto the lowest
					int low = -1;
					for (int g : needy) if (at[g].getCount() < target && (low < 0 || at[g].getCount() < at[low].getCount())) low = g;
					if (low < 0) break;
					right(low);
				}
			}
			putBack(src);
			return true;
		}

		private void left(int slot) {
			clicks.add(new Click(slot, 0, SlotActionType.PICKUP));
			if (cursor.isEmpty()) {
				cursor = at[slot];
				at[slot] = ItemStack.EMPTY;
			} else if (at[slot].isEmpty()) {
				at[slot] = cursor;
				cursor = ItemStack.EMPTY;
			} else {
				int move = Math.min(cursor.getCount(), at[slot].getMaxCount() - at[slot].getCount());
				at[slot].increment(move);
				cursor.decrement(move);
			}
		}

		private void right(int slot) {
			clicks.add(new Click(slot, 1, SlotActionType.PICKUP));
			if (at[slot].isEmpty()) at[slot] = cursor.copyWithCount(1);
			else at[slot].increment(1);
			cursor.decrement(1);
		}

		private void drag(List<Integer> slots, int each) {
			clicks.add(new Click(-999, ScreenHandler.packQuickCraftData(0, 0), SlotActionType.QUICK_CRAFT));
			for (int s : slots) clicks.add(new Click(s, ScreenHandler.packQuickCraftData(1, 0), SlotActionType.QUICK_CRAFT));
			clicks.add(new Click(-999, ScreenHandler.packQuickCraftData(2, 0), SlotActionType.QUICK_CRAFT));
			for (int s : slots) {
				if (at[s].isEmpty()) at[s] = cursor.copyWithCount(each);
				else at[s].increment(each);
			}
			cursor.decrement(each * slots.size());
		}

		/** What is on the cursor goes where it came from, onto a started stack or into an empty slot; never a locked one. */
		private boolean putBack(int origin) {
			while (!cursor.isEmpty()) {
				int to = -1;
				if (origin >= 0 && at[origin].isEmpty()) to = origin;
				for (int i = 0; i < at.length && to < 0; i++)
					if (free[i] && ItemStack.areItemsAndComponentsEqual(at[i], cursor) && at[i].getCount() < at[i].getMaxCount()) to = i;
				for (int i = 0; i < at.length && to < 0; i++) if (free[i] && at[i].isEmpty()) to = i;
				if (to < 0) return false;
				left(to);
			}
			return true;
		}

		/** The open window shows what was planned: the grid, an empty cursor and the recipe's result. */
		boolean done(ScreenHandler h) {
			return done(h, 0);
		}

		/** How often the recipe can be made from the planned grid. */
		int most() {
			int n = 64;
			for (int i = 0; i < grid.length; i++) if (want[i] != 0) n = Math.min(n, at[grid[i]].getCount());
			return n;
		}

		boolean done(ScreenHandler h, int result) {
			if (!h.getCursorStack().isEmpty()) return false;
			for (int g : grid) if (!ItemStack.areEqual(h.getSlot(g).getStack(), at[g])) return false;
			if (onlyEmpty || h instanceof AbstractFurnaceScreenHandler) return true;
			MinecraftClient mc = MinecraftClient.getInstance();
			return h.getSlot(result).getStack().getItem() == recipe.value().getResult(mc.world.getRegistryManager()).getItem();
		}
	}

	// ------------------------------------------------------------------ notice at the window

	private static String notice;
	private static long noticeAt;

	private static void tell(String text, RecipeEntry<?> r) {
		MinecraftClient mc = MinecraftClient.getInstance();
		notice = text;
		noticeAt = System.currentTimeMillis();
		ItemStack out = mc.world == null ? ItemStack.EMPTY : r.value().getResult(mc.world.getRegistryManager());
		Pickups.warn(Icon.LOCK, out.isEmpty() ? null : out.copyWithCount(1), text);
	}

	/** The notice above the open window (4 seconds). */
	static void render(HandledScreen<?> s, DrawContext g) {
		if (notice == null) return;
		if (System.currentTimeMillis() - noticeAt > 4000) {
			notice = null;
			return;
		}
		String t = Gfx.trim(notice, s.width - 40);
		int w = Gfx.width(t) + 24, x = Math.max(4, Math.min(s.width - w - 4, Slots.left(s) + (Slots.bgWidth(s) - w) / 2)), y = Math.max(4, Slots.top(s) - 44); // above the buttons
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 400);
		Gfx.box(g, x, y, w, 18, Theme.PANEL, Theme.CONFLICT);
		Gfx.icon(g, Icon.LOCK, x + 4, y + 3, 12, Theme.CONFLICT, Theme.CONFLICT);
		Gfx.text(g, t, x + 19, y + 5, Theme.TEXT);
		g.getMatrices().pop();
	}
}
