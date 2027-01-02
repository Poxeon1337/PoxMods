package dev.pox.inventory;

import dev.pox.inventory.ui.Icon;
import dev.pox.inventory.ui.Theme;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/**
 * Works with the remembered containers in reach (about 4.5 blocks) without you opening them: each one is opened
 * (a normal right click is sent), the items are moved with PoxInventory's click delay, and it is closed again.
 * <ul>
 * <li>store: puts your items into the containers that already hold them, then fills up your assigned slots
 * (slot assignments with a target amount)</li>
 * <li>fetch: takes the wanted items (search window or the collection list) into your inventory</li>
 * </ul>
 * Off by default (setting "Nearby containers"), because a server sees containers being opened quickly.
 */
public final class NearbyChests {
	private NearbyChests() {}

	private static final double REACH = 4.5;
	private static final int IDLE = 0, OPENING = 1, WORKING = 2, CLOSED = 3;

	private static int state = IDLE;
	private static boolean storeMode;
	private static List<StorageMemory.Entry> targets = new ArrayList<>();
	private static List<CollectList.Want> wants = new ArrayList<>();
	private static int index, done;
	private static long since;

	public static boolean running() {
		return state != IDLE;
	}

	private static boolean ready(MinecraftClient mc, boolean asked) {
		if (!Config.nearbyChests && !asked) {
			Pickups.warn(Icon.WARN, null, "Turn on \"Nearby containers\" in the settings");
			return false;
		}
		if (mc.player == null || mc.interactionManager == null || running() || Sorter.running() || Transfers.running()) return false;
		if (mc.player.isSneaking()) {
			Pickups.warn(Icon.WARN, null, "Nearby containers: stop sneaking");
			return false;
		}
		return true;
	}

	/** Remembered containers whose block is in reach. */
	private static List<StorageMemory.Entry> inReach(MinecraftClient mc) {
		List<StorageMemory.Entry> out = new ArrayList<>();
		String dim = StorageMemory.currentDim();
		Vec3d eye = mc.player.getEyePos();
		for (StorageMemory.Entry e : StorageMemory.all()) {
			if (e.isEnder() || !dim.equals(e.dim) || e.pos == StorageMemory.NONE) continue;
			BlockPos p = e.blockPos();
			if (eye.squaredDistanceTo(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5) > REACH * REACH) continue;
			if (mc.world.getBlockEntity(p) == null) continue; // gone
			out.add(e);
		}
		out.sort((a, b) -> Double.compare(dist(mc, a), dist(mc, b)));
		return out;
	}

	private static double dist(MinecraftClient mc, StorageMemory.Entry e) {
		BlockPos p = e.blockPos();
		return mc.player.getEyePos().squaredDistanceTo(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
	}

	private static boolean holdsAny(StorageMemory.Entry e, java.util.function.BiPredicate<String, String> want) {
		for (StorageMemory.Rec r : e.items) if (r.inside == null && want.test(r.id, r.name)) return true;
		return false;
	}

	/** Store into nearby containers that hold the same items, then fill up assigned slots. */
	public static void store(MinecraftClient mc) {
		if (!ready(mc, false)) return;
		List<String> mine = new ArrayList<>();
		for (int i = 9; i < 36; i++) {
			ItemStack st = mc.player.getInventory().getStack(i);
			if (!st.isEmpty() && !LockManager.isLocked(i) && !SlotPlan.isAssigned(i)) mine.add(key(st));
		}
		boolean plan = !SlotPlan.all().isEmpty();
		List<StorageMemory.Entry> t = new ArrayList<>();
		for (StorageMemory.Entry e : inReach(mc)) if (plan || holdsAny(e, (id, n) -> mine.contains(id + "|" + n))) t.add(e);
		begin(mc, t, true, List.of());
	}

	/** Fetch these items (amounts) from nearby containers. */
	public static void fetch(MinecraftClient mc, List<CollectList.Want> list) {
		fetch(mc, list, false);
	}

	/** asked: another Pox mod's button for exactly this (works without the setting). @return false: nothing started */
	static boolean fetch(MinecraftClient mc, List<CollectList.Want> list, boolean asked) {
		if (!ready(mc, asked)) return false;
		List<CollectList.Want> copy = new ArrayList<>();
		for (CollectList.Want w : list) {
			CollectList.Want c = new CollectList.Want();
			c.id = w.id;
			c.name = w.name;
			c.amount = w.amount;
			copy.add(c);
		}
		List<StorageMemory.Entry> t = new ArrayList<>();
		for (StorageMemory.Entry e : inReach(mc))
			if (holdsAny(e, (id, n) -> copy.stream().anyMatch(w -> w.id.equals(id) && w.name.equals(n)))) t.add(e);
		begin(mc, t, false, copy);
		return running();
	}

	/** Containers in reach with one of these. */
	static int count(MinecraftClient mc, List<CollectList.Want> list) {
		int n = 0;
		if (mc.player != null && mc.world != null) for (StorageMemory.Entry e : inReach(mc))
			if (holdsAny(e, (id, name) -> list.stream().anyMatch(w -> w.id.equals(id) && w.name.equals(name)))) n++;
		return n;
	}

	private static String key(ItemStack st) {
		return Registries.ITEM.getId(st.getItem()) + "|" + st.getName().getString();
	}

	private static void begin(MinecraftClient mc, List<StorageMemory.Entry> t, boolean store, List<CollectList.Want> w) {
		if (t.isEmpty()) {
			Pickups.warn(Icon.WARN, null, store ? "No matching container in reach" : "Not in a container in reach");
			return;
		}
		if (mc.currentScreen instanceof HandledScreen<?> && mc.player.currentScreenHandler.getCursorStack().isEmpty()) mc.player.closeHandledScreen();
		else if (mc.currentScreen != null) mc.setScreen(null);
		targets = t;
		wants = w;
		storeMode = store;
		index = 0;
		done = 0;
		openNext(mc);
	}

	private static void openNext(MinecraftClient mc) {
		while (index < targets.size()) {
			StorageMemory.Entry e = targets.get(index);
			BlockPos p = e.blockPos();
			if (mc.world.getBlockEntity(p) == null) {
				index++;
				continue;
			}
			Vec3d eye = mc.player.getEyePos(), c = Vec3d.ofCenter(p);
			Direction face = Direction.getFacing(eye.x - c.x, eye.y - c.y, eye.z - c.z);
			Vec3d hit = c.add(face.getOffsetX() * 0.5, face.getOffsetY() * 0.5, face.getOffsetZ() * 0.5);
			state = OPENING;
			since = System.currentTimeMillis();
			mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, new BlockHitResult(hit, face, p, false));
			return;
		}
		finish(mc);
	}

	private static void finish(MinecraftClient mc) {
		state = IDLE;
		if (storeMode) Pickups.info(Icon.CHEST, null, done == 0 ? "Nothing to store" : "Stored into " + done + (done == 1 ? " container" : " containers"), Theme.GOOD);
		else {
			boolean all = wants.stream().allMatch(w -> w.amount <= 0);
			Pickups.info(all ? Icon.CHECK : Icon.WARN, null, all ? "Fetched from nearby containers" : "Not everything was found in reach",
				all ? Theme.GOOD : Theme.CONFLICT);
		}
		targets = new ArrayList<>();
		wants = new ArrayList<>();
	}

	public static void tick(MinecraftClient mc) {
		if (state == IDLE) return;
		ClientPlayerEntity p = mc.player;
		if (p == null || mc.interactionManager == null) {
			state = IDLE;
			return;
		}
		long now = System.currentTimeMillis();
		switch (state) {
			case OPENING -> {
				if (mc.currentScreen instanceof HandledScreen<?> hs && hs.getScreenHandler() != p.playerScreenHandler) {
					state = WORKING;
					since = now;
					if (storeMode) {
						Transfers.deposit(hs);
						if (!SlotPlan.all().isEmpty()) Transfers.restock(hs);
					} else {
						Transfers.take(hs, st -> {
							for (CollectList.Want w : wants) {
								if (w.amount > 0 && key(st).equals(w.id + "|" + w.name)) {
									w.amount -= st.getCount();
									return true;
								}
							}
							return false;
						});
					}
				} else if (now - since > 2000) { // did not open (blocked, protected ...): next one
					index++;
					openNext(mc);
				}
			}
			case WORKING -> {
				if (now - since < 150 || Transfers.running()) return;
				done++;
				p.closeHandledScreen();
				state = CLOSED;
				since = now;
			}
			case CLOSED -> {
				if (now - since < Math.max(120, Config.sortDelay * 2)) return;
				index++;
				if (!storeMode && wants.stream().allMatch(w -> w.amount <= 0)) {
					finish(mc);
					return;
				}
				openNext(mc);
			}
			default -> state = IDLE;
		}
	}
}
