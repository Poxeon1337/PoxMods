package dev.pox.inventory;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Moving items quickly: "store matching" (inventory -> container), "restock" (container -> your stacks)
 * and shift + drag over slots. Clicks are sent with the same delay as sorting.
 */
public final class Transfers {
	private Transfers() {}

	/** A job decides its next click from the live inventory state; false = finished. */
	interface Job {
		boolean step(ScreenHandler h);
	}

	private static Job job;
	private static final java.util.ArrayDeque<Job> queue = new java.util.ArrayDeque<>();
	private static int syncId, guard;
	private static long nextAt;

	public static boolean running() {
		return job != null;
	}

	private static void start(HandledScreen<?> s, Job j) {
		start(s.getScreenHandler(), j);
	}

	/** Runs the job now or after the running one (same screen only). */
	static void start(ScreenHandler h, Job j) {
		if (Sorter.running()) return;
		if (job != null) {
			if (h.syncId == syncId) queue.add(j);
			return;
		}
		if (!h.getCursorStack().isEmpty()) return;
		startFull(h, j);
	}

	/** Like start, but something may be on the cursor (the job puts it away). */
	static void startFull(ScreenHandler h, Job j) {
		if (Sorter.running() || job != null) return;
		job = j;
		syncId = h.syncId;
		guard = 0;
		nextAt = System.currentTimeMillis();
		pump();
	}

	public static void pump() {
		if (job == null) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.interactionManager == null || mc.player.currentScreenHandler == null
			|| mc.player.currentScreenHandler.syncId != syncId) {
			job = null;
			queue.clear();
			return;
		}
		long now = System.currentTimeMillis();
		int burst = 0;
		while (job != null && now >= nextAt && burst++ < 64) {
			if (guard++ > 600 || !job.step(mc.player.currentScreenHandler)) {
				job = queue.poll();
				guard = 0;
				if (job == null) return;
				continue;
			}
			nextAt = Config.sortDelay <= 0 ? now : nextAt + Config.sortDelay;
			if (nextAt < now - 200) nextAt = now;
		}
	}

	static void click(ScreenHandler h, Slot s, SlotActionType type) {
		click(h, s, 0, type);
	}

	static void click(ScreenHandler h, Slot s, int button, SlotActionType type) {
		MinecraftClient mc = MinecraftClient.getInstance();
		mc.interactionManager.clickSlot(h.syncId, s.id, button, type, mc.player);
	}

	static boolean isPlayer(Slot s) {
		return Slots.isPlayerSlot(s);
	}

	// ------------------------------------------------------------------ store matching

	public static void deposit(HandledScreen<?> screen) {
		deposit(screen, null);
	}

	/** Stores matching items; with rules only items matching the rules (and nothing else). */
	public static void deposit(HandledScreen<?> screen, Patterns rules) {
		ScreenHandler h0 = screen.getScreenHandler();
		List<ItemStack> inside = new ArrayList<>();
		for (Slot s : h0.slots) if (!isPlayer(s) && s.hasStack()) inside.add(s.getStack().copy());
		Set<Integer> done = new HashSet<>();
		start(screen, h -> {
			for (Slot s : h.slots) {
				if (!isPlayer(s) || done.contains(s.id) || !s.hasStack()) continue;
				int idx = s.getIndex();
				if (idx < 9 || idx > 35 || LockManager.isLocked(idx) || SlotPlan.isAssigned(idx)) continue; // main inventory only
				boolean match = false;
				if (rules != null) {
					ItemStack st = s.getStack();
					match = rules.matches(String.valueOf(net.minecraft.registry.Registries.ITEM.getId(st.getItem())), st.getName().getString());
				} else for (ItemStack in : inside) if (ItemStack.areItemsAndComponentsEqual(in, s.getStack())) { match = true; break; }
				done.add(s.id);
				if (!match) continue;
				click(h, s, SlotActionType.QUICK_MOVE);
				return true;
			}
			return false;
		});
	}

	// ------------------------------------------------------------------ add-ons (1.5.15)

	/**
	 * For add-ons: shift-clicks every container stack that {@code want} accepts into the player inventory,
	 * one click per step with PoxInventory's click delay, while there is room for it. Nothing happens while sorting
	 * runs or something is on the cursor. Public add-on API: only grows.
	 */
	public static void take(HandledScreen<?> screen, java.util.function.Predicate<ItemStack> want) {
		Set<Integer> done = new HashSet<>();
		start(screen, h -> {
			MinecraftClient mc = MinecraftClient.getInstance();
			for (Slot s : h.slots) {
				if (isPlayer(s) || done.contains(s.id) || !s.hasStack()) continue;
				done.add(s.id);
				ItemStack st = s.getStack();
				if (!want.test(st)) continue;
				if (mc.player == null || (mc.player.getInventory().getEmptySlot() < 0
					&& mc.player.getInventory().getOccupiedSlotWithRoomForStack(st) < 0)) continue;
				click(h, s, SlotActionType.QUICK_MOVE);
				return true;
			}
			return false;
		});
	}

	// ------------------------------------------------------------------ restock

	public static void restock(HandledScreen<?> screen) {
		SlotPlan.restockAssigned(screen.getScreenHandler());
		int[] origin = {-1};
		start(screen, h -> {
			ItemStack cursor = h.getCursorStack();
			if (cursor.isEmpty()) {
				for (Slot c : h.slots) {
					if (isPlayer(c) || !c.hasStack()) continue;
					if (partialFor(h, c.getStack()) != null) {
						origin[0] = c.id;
						click(h, c, SlotActionType.PICKUP);
						return true;
					}
				}
				return false;
			}
			Slot target = partialFor(h, cursor);
			if (target != null) {
				click(h, target, SlotActionType.PICKUP);
				return true;
			}
			// no room left in your stacks: put the rest back
			Slot back = origin[0] >= 0 ? h.getSlot(origin[0]) : null;
			if (back == null || back.hasStack()) {
				back = null;
				for (Slot c : h.slots) if (!isPlayer(c) && !c.hasStack()) { back = c; break; }
			}
			if (back == null) return false;
			click(h, back, SlotActionType.PICKUP);
			return true;
		});
	}

	/** A player stack (hotbar or main inventory) of the same item that still has room. */
	private static Slot partialFor(ScreenHandler h, ItemStack st) {
		for (Slot s : h.slots) {
			if (!isPlayer(s) || !s.hasStack()) continue;
			int idx = s.getIndex();
			if (idx > 35) continue;
			ItemStack p = s.getStack();
			if (p.getCount() < Math.min(p.getMaxCount(), s.getMaxItemCount(p)) && ItemStack.areItemsAndComponentsEqual(p, st)) return s;
		}
		return null;
	}

	// ------------------------------------------------------------------ shift + drag

	private static final Set<Integer> dragged = new HashSet<>();
	private static boolean dragActive;
	private static Boolean mouseTweaks;
	/** mouse position of the last frame (slots between two frames are reached too when the mouse moves fast) */
	private static double lastX, lastY;

	/** Hold shift and the left mouse button and move over slots: every slot is shift-clicked once. */
	public static void shiftDrag(HandledScreen<?> s, int mx, int my) {
		if (mouseTweaks == null) mouseTweaks = FabricLoader.getInstance().isModLoaded("mousetweaks");
		if (!Config.shiftDrag || mouseTweaks) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		boolean down = GLFW.glfwGetMouseButton(mc.getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
		if (!down || !Screen.hasShiftDown() || running() || Sorter.running()) {
			dragActive = false;
			dragged.clear();
			return;
		}
		if (!dragActive) { // the first slot was already moved by the normal shift click
			dragActive = true;
			Slot slot = Slots.at(s, mx, my);
			if (slot != null && slot.hasStack()) dragged.add(slot.id);
			lastX = mx;
			lastY = my;
			return;
		}
		// walk from the last frame's position to this one in small steps, so no slot is jumped over
		double dx = mx - lastX, dy = my - lastY;
		int steps = Math.max(1, (int) Math.ceil(Math.sqrt(dx * dx + dy * dy) / 4));
		for (int i = 1; i <= steps; i++) {
			Slot slot = Slots.at(s, (int) Math.round(lastX + dx * i / steps), (int) Math.round(lastY + dy * i / steps));
			if (slot != null) moveOnce(s, slot);
		}
		lastX = mx;
		lastY = my;
	}

	private static void moveOnce(HandledScreen<?> s, Slot slot) {
		// only slots that really were moved count as done: an empty slot passed over can still be moved later
		if (dragged.contains(slot.id) || !s.getScreenHandler().getCursorStack().isEmpty()) return;
		if (!slot.hasStack() || LockManager.isLocked(Slots.playerIndex(slot))) return;
		dragged.add(slot.id);
		// let the screen handle a normal shift click on the slot: works in every screen
		// (survival inventory, chests, creative tabs, other mods' screens)
		double cx = Slots.left(s) + slot.x + 8, cy = Slots.top(s) + slot.y + 8;
		s.mouseClicked(cx, cy, 0);
		s.mouseReleased(cx, cy, 0);
	}
}
