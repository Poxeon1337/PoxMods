package dev.pox.inventory;

import dev.pox.inventory.ui.Icon;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;

/**
 * Pick block (middle click on a block) takes the item from the inventory into the hotbar. The server chooses the
 * hotbar slot itself (an empty one, else the first one without enchantments from the selected slot on), which can
 * be a locked slot: then the locked item would go into the inventory. Here the swap goes into a slot that is not
 * locked instead; with every hotbar slot locked nothing happens and a pop-up says why.
 */
public final class PickGuard {
	private PickGuard() {}

	/** Runs at the start of the client tick, before the game handles the pick key. */
	public static void tick(MinecraftClient mc) {
		ClientPlayerEntity p = mc.player;
		if (!Config.lockPickGuard || p == null || mc.world == null || mc.interactionManager == null
			|| mc.currentScreen != null || p.isCreative() || p.isSpectator()) return;
		if (!mc.options.pickItemKey.wasPressed()) return; // this press is handled here (or handed back below)
		PlayerInventory inv = p.getInventory();
		ItemStack want = pickStack(mc);
		int from = want.isEmpty() ? -1 : inv.getSlotWithStack(want);
		if (from < 0 || PlayerInventory.isValidHotbarIndex(from) || !LockManager.isLocked(inv.getSwappableHotbarSlot())) {
			mc.doItemPick(); // nothing locked is touched: the normal pick block
			return;
		}
		int target = freeSlot(inv);
		if (target < 0) {
			Pickups.warn(Icon.LOCK, want, "Pick block: hotbar locked");
			Pickups.sound("block.note_block.bass", 0.7f, 0.5f);
			return;
		}
		// inventory rows have the same index in the player's own screen handler; SWAP with hotbar button = target
		mc.interactionManager.clickSlot(p.playerScreenHandler.syncId, from, target, SlotActionType.SWAP, p);
		inv.selectedSlot = target; // sent to the server with the next tick
	}

	/** What pick block would look for: the block or entity under the crosshair. */
	private static ItemStack pickStack(MinecraftClient mc) {
		HitResult hit = mc.crosshairTarget;
		if (hit instanceof BlockHitResult bhr && hit.getType() == HitResult.Type.BLOCK) {
			BlockState st = mc.world.getBlockState(bhr.getBlockPos());
			if (st.isAir()) return ItemStack.EMPTY;
			ItemStack s = st.getBlock().getPickStack(mc.world, bhr.getBlockPos(), st);
			return s == null ? ItemStack.EMPTY : s;
		}
		if (hit instanceof EntityHitResult ehr) {
			ItemStack s = ehr.getEntity().getPickBlockStack();
			return s == null ? ItemStack.EMPTY : s;
		}
		return ItemStack.EMPTY;
	}

	/** Like the game's choice, but never a locked slot: empty first, then without enchantments, then any. */
	private static int freeSlot(PlayerInventory inv) {
		int sel = inv.selectedSlot;
		for (int i = 0; i < 9; i++) {
			int s = (sel + i) % 9;
			if (!LockManager.isLocked(s) && inv.main.get(s).isEmpty()) return s;
		}
		for (int i = 0; i < 9; i++) {
			int s = (sel + i) % 9;
			if (!LockManager.isLocked(s) && !inv.main.get(s).hasEnchantments()) return s;
		}
		for (int i = 0; i < 9; i++) {
			int s = (sel + i) % 9;
			if (!LockManager.isLocked(s)) return s;
		}
		return -1;
	}
}
