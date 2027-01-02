package dev.pox.inventory;

import dev.pox.inventory.ui.Col;
import dev.pox.inventory.ui.Gfx;
import dev.pox.inventory.ui.Icon;
import dev.pox.inventory.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Smaller helpers: shulker box preview, stack totals and durability numbers on slots, junk dropping,
 * fast crafting from the recipe book (Ctrl + click) and the durability HUD.
 */
public final class Extras {
	private Extras() {}

	// ------------------------------------------------------------------ inventory overlays

	/** Called after a handled screen was drawn. */
	public static void afterRender(HandledScreen<?> s, DrawContext g, int mx, int my) {
		pumpFastRecipe();
		LockedCraft.render(s, g);
		if (Config.stackTotals || Config.durabilityPercent) slotNumbers(s, g);
		if (Config.shulkerPreview) shulkerPreview(s, g, mx, my);
	}

	private static void slotNumbers(HandledScreen<?> s, DrawContext g) {
		if (s instanceof CreativeInventoryScreen) return;
		Map<String, Integer> totals = new HashMap<>();
		if (Config.stackTotals) {
			for (Slot slot : s.getScreenHandler().slots) {
				if (!(slot.inventory instanceof PlayerInventory) || !slot.hasStack()) continue;
				totals.merge(Pickups.key(slot.getStack()), slot.getStack().getCount(), Integer::sum);
			}
		}
		int ox = Slots.left(s), oy = Slots.top(s);
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 320);
		for (Slot slot : s.getScreenHandler().slots) {
			if (!slot.isEnabled() || !slot.hasStack()) continue;
			ItemStack st = slot.getStack();
			int x = ox + slot.x, y = oy + slot.y;
			if (Config.stackTotals && slot.inventory instanceof PlayerInventory) {
				int total = totals.getOrDefault(Pickups.key(st), 0);
				if (total > st.getCount() && st.getMaxCount() > 1) small(g, SearchScreen.shortCount(total), x, y, 0xFFFFE08A, false);
			}
			if (Config.durabilityPercent && st.isDamageable() && st.getDamage() > 0) {
				int pct = ToolGuard.percentLeft(st);
				int c = ToolGuard.isProtected(st) ? Theme.DANGER : (pct <= 25 ? Theme.CONFLICT : Theme.GOOD);
				small(g, pct + "%", x, y, c, true);
			}
		}
		g.getMatrices().pop();
	}

	/** Half-size text in the top-left (or top-right) corner of a slot. */
	private static void small(DrawContext g, String text, int x, int y, int color, boolean right) {
		g.getMatrices().push();
		g.getMatrices().translate(right ? x + 16 : x, y, 0);
		g.getMatrices().scale(0.5f, 0.5f, 1f);
		int w = Gfx.width(text);
		g.drawText(Gfx.font(), text, right ? -w : 0, 0, color, true);
		g.getMatrices().pop();
	}

	private static final String[] DYES = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
		"light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};
	private static final int[] DYE_COLORS = {0xF9FFFE, 0xF9801D, 0xC74EBD, 0x3AB3DA, 0xFED83D, 0x80C71F, 0xF38BAA, 0x474F52,
		0x9D9D97, 0x169C9C, 0x8932B8, 0x3C44AA, 0x835432, 0x5E7C16, 0xB02E26, 0x1D1D21};

	/** Colour of a shulker box item (plain shulker box: its natural purple), or 0 for other containers. */
	static int shulkerColor(ItemStack st) {
		String id = String.valueOf(Registries.ITEM.getId(st.getItem()));
		if (!id.endsWith("shulker_box")) return 0;
		String path = id.substring(id.indexOf(':') + 1);
		for (int k = 0; k < DYES.length; k++) if (path.equals(DYES[k] + "_shulker_box")) return 0xFF000000 | DYE_COLORS[k];
		return 0xFF976997;
	}

	/** True while the hovered slot of the open screen holds a container item that gets the grid preview. */
	static boolean previewing(ItemStack stack) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!Config.shulkerPreview || !(mc.currentScreen instanceof HandledScreen<?> s)) return false;
		Slot h = Slots.hovered(s);
		return h != null && h.getStack() == stack && StorageMemory.containerOf(stack) != null;
	}

	/** Removes the vanilla tooltip (item list) of a previewed shulker box. */
	public static void tooltip(ItemStack stack, List<net.minecraft.text.Text> lines) {
		if (previewing(stack)) lines.clear();
	}

	private static void shulkerPreview(HandledScreen<?> s, DrawContext g, int mx, int my) {
		Slot hovered = Slots.hovered(s);
		if (hovered == null || !hovered.hasStack()) return;
		ItemStack box = hovered.getStack();
		ContainerComponent c = StorageMemory.containerOf(box);
		if (c == null) return;
		List<ItemStack> items = c.stream().toList();
		int cols = 9, rows = Math.max(1, (Math.max(items.size(), 27) + cols - 1) / cols);
		int w = cols * 18 + 8, h = rows * 18 + 8 + 12;
		int x = mx + 12, y = my - 12;
		if (x + w > s.width - 2) x = mx - w - 12;
		if (y + h > s.height - 2) y = s.height - h - 2;
		if (x < 2) x = 2;
		if (y < 2) y = 2;
		int col = shulkerColor(box);
		if (col == 0) col = Theme.LINE_A;
		int fill = 0xFF000000 | (Col.lerp(col, Theme.PANEL, 0.72f) & 0xFFFFFF); // opaque: nothing shines through
		int slotFill = 0xFF000000 | (Col.lerp(col, Theme.INPUT_BG, 0.85f) & 0xFFFFFF);
		int slotBorder = 0xFF000000 | (Col.lerp(col, Theme.PANEL, 0.55f) & 0xFFFFFF);
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 1200); // above any tooltip (vanilla tooltips use z 400)
		Gfx.box(g, x, y, w, h, fill, col);
		Gfx.text(g, Gfx.trim(box.getName().getString(), w - 10), x + 5, y + 4, Theme.WHITE);
		for (int i = 0; i < rows * cols; i++) {
			int sx = x + 4 + (i % cols) * 18, sy = y + 16 + (i / cols) * 18;
			Gfx.box(g, sx, sy, 18, 18, slotFill, slotBorder);
			if (i < items.size() && !items.get(i).isEmpty()) {
				g.drawItem(items.get(i), sx + 1, sy + 1);
				g.drawItemInSlot(Gfx.font(), items.get(i), sx + 1, sy + 1, null);
			}
		}
		if (items.stream().allMatch(ItemStack::isEmpty)) Gfx.textCentered(g, "Empty", x + w / 2, y + 16 + rows * 9 - 4, Theme.TEXT_DIM);
		g.getMatrices().pop();
	}

	// ------------------------------------------------------------------ fast recipe (Ctrl + click in the recipe book)

	private static int frSync = -1, frRevision;
	private static boolean frLaid; // the grid is laid in by LockedCraft, not by the server
	private static long frUntil;

	// bulk crafting (Ctrl + Shift + Alt): after every craft the same recipe is requested again from the server
	// (no second click on the recipe book: it can close or move its buttons) until nothing is left
	private static final int B_OFF = 0, B_FIRST = 1, B_WAIT_EMPTY = 2, B_WAIT_FILL = 3;
	private static int bState = B_OFF, bSync = -1, bRev, bRounds, bStuck;
	private static long bSince, bChanged;
	private static int bSeenRev, bHave;
	private static long bLastAsk;
	private static boolean bLaid; // this round is laid in by LockedCraft, not by the server
	private static net.minecraft.recipe.RecipeEntry<?> bRecipe;
	private static ItemStack bResult = ItemStack.EMPTY;

	/** Ctrl + left click outside the slots of a crafting screen: remember it, craft as soon as the grid is filled. */
	public static void onClick(HandledScreen<?> s, double mx, double my, int button) {
		if (!Config.fastRecipe || button != 0 || !Screen.hasControlDown()) return;
		ScreenHandler h = s.getScreenHandler();
		if (!(h instanceof CraftingScreenHandler) && !(h instanceof PlayerScreenHandler)) return;
		if (Slots.at(s, mx, my) != null) return;
		frSync = h.syncId;
		frRevision = h.getRevision();
		frUntil = System.currentTimeMillis() + 1500;
		bState = Config.bulkCraft && Screen.hasShiftDown() && Screen.hasAltDown() ? B_FIRST : B_OFF;
		bSync = h.syncId;
		bRounds = 0;
		bRecipe = null;
		bResult = ItemStack.EMPTY;
	}

	/** Crafting grid slots of the screen handler (result is slot 0). */
	private static int gridSize(ScreenHandler h) {
		return h instanceof CraftingScreenHandler ? 9 : 4;
	}

	private static boolean gridEmpty(ScreenHandler h) {
		for (int i = 1; i <= gridSize(h); i++) if (h.getSlot(i).hasStack()) return false;
		return true;
	}

	/** The recipe that is in the grid now (to request it again for the next rounds). */
	private static net.minecraft.recipe.RecipeEntry<?> recipeInGrid(MinecraftClient mc, ScreenHandler h) {
		int n = gridSize(h), w = n == 9 ? 3 : 2;
		List<ItemStack> stacks = new java.util.ArrayList<>();
		for (int i = 1; i <= n; i++) stacks.add(h.getSlot(i).getStack().copyWithCount(1));
		net.minecraft.recipe.input.CraftingRecipeInput in = net.minecraft.recipe.input.CraftingRecipeInput.create(w, w, stacks);
		net.minecraft.recipe.RecipeEntry<?> e = mc.world.getRecipeManager().getFirstMatch(net.minecraft.recipe.RecipeType.CRAFTING, in, mc.world).orElse(null);
		if (e != null) return e;
		// ingredients with extra data the client does not match: take a crafting recipe with the same result
		ItemStack want = h.getSlot(0).getStack();
		for (net.minecraft.recipe.RecipeEntry<net.minecraft.recipe.CraftingRecipe> r
				: mc.world.getRecipeManager().listAllOfType(net.minecraft.recipe.RecipeType.CRAFTING)) {
			ItemStack out = r.value().getResult(mc.world.getRegistryManager());
			if (!out.isEmpty() && out.getItem() == want.getItem() && out.getCount() == want.getCount()
				&& mc.player.getRecipeBook().contains(r)) return r;
		}
		return null;
	}

	private static void stopBulk(String why, int color) {
		// compressing: a finished recipe goes on with the next one (only "done" goes on; full / errors stop)
		if (color == Theme.GOOD && !compressQueue.isEmpty() && bState != B_OFF) {
			compressed += bRounds;
			bRecipe = compressQueue.poll();
			bResult = ItemStack.EMPTY;
			bRounds = 0;
			bStuck = 0;
			bState = B_WAIT_EMPTY;
			bSince = System.currentTimeMillis();
			return;
		}
		if (compressing && bState != B_OFF) {
			compressed += bRounds;
			compressQueue.clear();
			compressing = false;
			if (color == Theme.GOOD) why = compressed > 0 ? "Compressed" : "Nothing to compress";
		}
		if (bState != B_OFF && why != null && (bRounds > 0 || color != Theme.GOOD || "Nothing to compress".equals(why)))
			Pickups.info(color == Theme.GOOD ? Icon.CHECK : Icon.WARN, bResult.isEmpty() ? null : bResult, why, color);
		bState = B_OFF;
		bRecipe = null;
	}

	// ------------------------------------------------------------------ compress (crafting table)

	private static final java.util.ArrayDeque<net.minecraft.recipe.RecipeEntry<?>> compressQueue = new java.util.ArrayDeque<>();
	private static boolean compressing;
	private static int compressed;

	/**
	 * Crafts everything that has a 3x3 storage block (9 nuggets -> ingot, 9 ingots -> block, redstone, wheat ...)
	 * in an open crafting table, using the bulk crafting rounds. Only recipes that can be turned back (block -> 9),
	 * never with items from locked slots.
	 */
	public static void compress(HandledScreen<?> s) {
		MinecraftClient mc = MinecraftClient.getInstance();
		ScreenHandler h = s.getScreenHandler();
		if (!(h instanceof CraftingScreenHandler) || mc.player == null || mc.world == null || bState != B_OFF || frSync >= 0) return;
		PlayerInventory inv = mc.player.getInventory();
		Map<String, Integer> totals = new HashMap<>();
		Map<String, ItemStack> sample = new HashMap<>();
		java.util.Set<String> locked = new java.util.HashSet<>();
		for (int i = 0; i < 36; i++) {
			ItemStack st = inv.getStack(i);
			if (st.isEmpty() || st.getComponentChanges().size() > 0) continue; // plain items only
			String k = String.valueOf(Registries.ITEM.getId(st.getItem()));
			if (LockManager.isLocked(i)) locked.add(k);
			totals.merge(k, st.getCount(), Integer::sum);
			sample.putIfAbsent(k, st);
		}
		compressQueue.clear();
		for (Map.Entry<String, Integer> e : totals.entrySet()) {
			if (e.getValue() < 9 || locked.contains(e.getKey())) continue;
			net.minecraft.recipe.RecipeEntry<?> r = storageRecipe(mc, sample.get(e.getKey()));
			if (r != null) compressQueue.add(r);
		}
		if (compressQueue.isEmpty()) {
			Pickups.info(Icon.INFO, null, "Nothing to compress", Theme.TEXT_DIM);
			return;
		}
		compressing = true;
		compressed = 0;
		bSync = h.syncId;
		bRecipe = compressQueue.poll();
		bResult = ItemStack.EMPTY;
		bRounds = 0;
		bStuck = 0;
		bState = B_WAIT_EMPTY;
		bSince = System.currentTimeMillis() - 1000;
		bChanged = 0;
	}

	/** 9 of the item in a 3x3 grid gives a block that gives 9 of the item back: that recipe, else null. */
	private static net.minecraft.recipe.RecipeEntry<?> storageRecipe(MinecraftClient mc, ItemStack item) {
		net.minecraft.recipe.RecipeManager rm = mc.world.getRecipeManager();
		List<ItemStack> nine = new java.util.ArrayList<>();
		for (int i = 0; i < 9; i++) nine.add(item.copyWithCount(1));
		var r = rm.getFirstMatch(net.minecraft.recipe.RecipeType.CRAFTING, net.minecraft.recipe.input.CraftingRecipeInput.create(3, 3, nine), mc.world).orElse(null);
		if (r == null) return null;
		ItemStack out = r.value().getResult(mc.world.getRegistryManager());
		if (out.isEmpty() || out.getCount() != 1 || out.getItem() == item.getItem()) return null;
		var back = rm.getFirstMatch(net.minecraft.recipe.RecipeType.CRAFTING,
			net.minecraft.recipe.input.CraftingRecipeInput.create(1, 1, List.of(out.copyWithCount(1))), mc.world).orElse(null);
		if (back == null) return null;
		ItemStack again = back.value().getResult(mc.world.getRegistryManager());
		if (again.getItem() != item.getItem() || again.getCount() != 9) return null;
		if (!mc.player.getRecipeBook().contains(r)) return null; // the server only fills unlocked recipes
		return r;
	}

	private static long autoCompressAt;

	/** Auto compress: a crafting table opened while the inventory is (nearly) full. */
	public static void onScreenOpened(HandledScreen<?> s) {
		if (!Config.compress || !Config.compressAuto || !(s.getScreenHandler() instanceof CraftingScreenHandler)) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null) return;
		int free = 0;
		for (int i = 0; i < 36; i++) if (mc.player.getInventory().getStack(i).isEmpty()) free++;
		if (free <= 1) autoCompressAt = System.currentTimeMillis() + 300;
	}

	static void tickAutoCompress(MinecraftClient mc) {
		if (autoCompressAt == 0 || System.currentTimeMillis() < autoCompressAt) return;
		autoCompressAt = 0;
		if (mc.currentScreen instanceof HandledScreen<?> hs && hs.getScreenHandler() instanceof CraftingScreenHandler) compress(hs);
	}

	public static void pumpFastRecipe() {
		MinecraftClient mc = MinecraftClient.getInstance();
		tickAutoCompress(mc);
		LockedCraft.pump();
		if (frSync >= 0) pumpFirst(mc);
		if (bState == B_WAIT_EMPTY || bState == B_WAIT_FILL) pumpBulk(mc);
	}

	/** The click itself: the recipe book fills the grid, then the result is shift-clicked out. */
	private static void pumpFirst(MinecraftClient mc) {
		if (LockedCraft.running()) { // the ingredients are being laid in from slots that are not locked
			frUntil = System.currentTimeMillis() + 1500;
			frLaid = true;
			return;
		}
		if (frLaid) {
			frLaid = false;
			if (LockedCraft.result() != LockedCraft.Result.FILLED) { // only locked items, or it did not work
				frSync = -1;
				bState = B_OFF;
				return;
			}
		}
		if (mc.player == null || mc.interactionManager == null || System.currentTimeMillis() > frUntil) {
			frSync = -1;
			bState = B_OFF;
			return;
		}
		ScreenHandler h = mc.player.currentScreenHandler;
		if (h == null || h.syncId != frSync) {
			frSync = -1;
			bState = B_OFF;
			return;
		}
		if (h.getRevision() == frRevision) return; // the server has not filled the grid yet
		Slot result = h.getSlot(0);
		if (result == null || !result.hasStack()) return;
		frSync = -1;
		if (bState == B_FIRST) {
			bRecipe = mc.world == null ? null : recipeInGrid(mc, h);
			bResult = result.getStack().copyWithCount(1);
			if (bRecipe == null) { // unknown to the client (server-only recipe): one round only
				bState = B_OFF;
				Pickups.info(Icon.WARN, bResult, "Bulk crafting: recipe unknown, one round", Theme.CONFLICT);
			}
		}
		mc.interactionManager.clickSlot(h.syncId, 0, 0, SlotActionType.QUICK_MOVE, mc.player);
		if (bState == B_FIRST) {
			bRounds = 1;
			bStuck = 0;
			bHave = -1;
			long now = System.currentTimeMillis();
			bChanged = now;
			bSeenRev = h.getRevision();
			nextRound(mc, h, now, false, true);
		}
	}

	/**
	 * One round: craft out what is in the grid (unless just done) and at once ask for the recipe again. The server
	 * handles both in order, so the client does not wait in between - one answer from the server per round.
	 */
	private static void nextRound(MinecraftClient mc, ScreenHandler h, long now, boolean craft, boolean crafted) {
		if (craft) mc.interactionManager.clickSlot(h.syncId, 0, 0, SlotActionType.QUICK_MOVE, mc.player);
		bRev = h.getRevision();
		bLaid = LockedCraft.needed(bRecipe);
		if (bLaid) LockedCraft.begin(bRecipe, true, craft || crafted, ping(mc) * 2 + 400); // never from locked slots
		else mc.interactionManager.clickRecipe(h.syncId, bRecipe, true);
		bLastAsk = now;
		bState = B_WAIT_FILL;
		bSince = now;
	}

	static int ping(MinecraftClient mc) {
		if (mc.getNetworkHandler() == null || mc.player == null) return 0;
		net.minecraft.client.network.PlayerListEntry e = mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
		return e == null ? 0 : Math.min(1000, Math.max(0, e.getLatency()));
	}

	/** How many of the crafted item the player has (to see whether a round crafted anything). */
	private static int have(MinecraftClient mc) {
		if (bResult.isEmpty()) return -1;
		int n = 0;
		PlayerInventory inv = mc.player.getInventory();
		for (int i = 0; i < inv.size(); i++) if (ItemStack.areItemsAndComponentsEqual(inv.getStack(i), bResult)) n += inv.getStack(i).getCount();
		return n;
	}

	private static void pumpBulk(MinecraftClient mc) {
		ScreenHandler h = mc.player == null ? null : mc.player.currentScreenHandler;
		if (h == null || h.syncId != bSync || mc.interactionManager == null || bRecipe == null) {
			stopBulk(null, 0);
			return;
		}
		long now = System.currentTimeMillis();
		if (h.getRevision() != bSeenRev) { // the server is sending slot updates
			bSeenRev = h.getRevision();
			bChanged = now;
		}
		if (bState == B_WAIT_EMPTY) {
			// start of a compress recipe: wait until the server is quiet, craft out what is left, then ask
			if (now - bSince < 100 || now - bChanged < 150) {
				if (now - bSince > 4000) stopBulk("Bulk crafting: no answer from the server", Theme.CONFLICT);
				return;
			}
			bHave = -1;
			nextRound(mc, h, now, h.getSlot(0).hasStack() && !gridEmpty(h), false);
			return;
		}
		if (bLaid) { // laid in by clicks: the result comes one way to the server and back after the last click
			if (LockedCraft.running()) {
				bSince = bChanged = now;
				return;
			}
			if (LockedCraft.result() == LockedCraft.Result.LOCKED || LockedCraft.result() == LockedCraft.Result.NOTHING) {
				boolean locked = LockedCraft.result() == LockedCraft.Result.LOCKED;
				stopBulk(locked ? "Bulk crafting done, the rest is locked" : "Bulk crafting done", Theme.GOOD);
				return;
			}
			if (LockedCraft.result() == LockedCraft.Result.FAILED) {
				stopBulk("Bulk crafting stopped", Theme.CONFLICT);
				return;
			}
		}
		// B_WAIT_FILL: the server has answered when something came and then nothing for a moment (one tick)
		boolean answered = h.getRevision() != bRev;
		if (!answered || now - bChanged < 40) {
			// no slot update at all: the client already showed the result (nothing left to put in, or no room)
			long wait = bRounds > 0 ? ping(mc) * 2L + 400 : 4000;
			if (now - bSince > wait) {
				if (h.getSlot(0).hasStack() && !gridEmpty(h)) stopBulk("Bulk crafting: inventory full", Theme.CONFLICT);
				else if (bRounds > 0) stopBulk("Bulk crafting done", Theme.GOOD);
				else stopBulk("Bulk crafting: no answer from the server", Theme.CONFLICT);
			}
			return;
		}
		Slot result = h.getSlot(0);
		if (result.hasStack() && !gridEmpty(h)) {
			// at most 4 recipe requests a second: many servers (Paper ...) drop more than 5 a second
			if (now - bLastAsk < 250) return;
			if (bResult.isEmpty()) bResult = result.getStack().copyWithCount(1); // first round of a compress recipe
			else if (!ItemStack.areItemsAndComponentsEqual(bResult, result.getStack())) {
				stopBulk("Bulk crafting stopped: other recipe", Theme.CONFLICT);
				return;
			}
			// nothing more of the item after two rounds: the crafted items find no room
			int n = have(mc);
			if (bHave >= 0 && n <= bHave) {
				if (++bStuck >= 2) {
					stopBulk("Bulk crafting: inventory full", Theme.CONFLICT);
					return;
				}
			} else bStuck = 0;
			bHave = n;
			if (bRounds >= 500) {
				stopBulk("Bulk crafting done", Theme.GOOD);
				return;
			}
			bRounds++;
			nextRound(mc, h, now, true, false);
		} else if (now - bChanged > 250) {
			stopBulk("Bulk crafting done", Theme.GOOD); // the recipe found nothing more to put in
		}
	}

	// ------------------------------------------------------------------ junk

	private static Patterns junk;
	private static long junkAfter;

	/** A junk item was received: drop matching stacks from the next tick on. */
	public static void onReceived(String itemId, String name) {
		if (!Config.junkEnabled) return;
		if (junk == null || !junk.source().equals(Config.junkItems)) junk = new Patterns(Config.junkItems);
		if (junk.matches(itemId, name)) junkAfter = System.currentTimeMillis();
	}

	public static void tick(MinecraftClient mc) {
		pumpFastRecipe();
		if (junkAfter == 0 || !Config.junkEnabled || mc.player == null || mc.interactionManager == null) return;
		if (mc.currentScreen != null || mc.player.currentScreenHandler != mc.player.playerScreenHandler) return;
		if (System.currentTimeMillis() - junkAfter > 4000) {
			junkAfter = 0;
			return;
		}
		PlayerInventory inv = mc.player.getInventory();
		for (int i = 0; i < 36; i++) {
			ItemStack st = inv.getStack(i);
			if (st.isEmpty() || LockManager.isLocked(i) || SlotPlan.isAssigned(i)) continue;
			if (!junk.matches(String.valueOf(Registries.ITEM.getId(st.getItem())), st.getName().getString())) continue;
			int slotId = i < 9 ? 36 + i : i; // player screen handler slot ids
			mc.interactionManager.clickSlot(mc.player.playerScreenHandler.syncId, slotId, 1, SlotActionType.THROW, mc.player);
			return; // one stack per tick
		}
		junkAfter = 0;
	}

	// ------------------------------------------------------------------ durability HUD
}
