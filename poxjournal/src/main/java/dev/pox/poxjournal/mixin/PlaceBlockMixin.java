package dev.pox.poxjournal.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pox.poxjournal.Builds;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;

/** Builds: a right click with a block that the game accepted counts as one placed block. @WrapMethod so others can hook too. */
@Mixin(ClientPlayerInteractionManager.class)
public abstract class PlaceBlockMixin {
	@WrapMethod(method = "interactBlock")
	private ActionResult poxjournal$place(ClientPlayerEntity player, Hand hand, BlockHitResult hit, Operation<ActionResult> original) {
		Item before = player.getStackInHand(hand).getItem();
		boolean replace = false;
		try {
			// the block goes into the clicked block when that can be replaced (grass, snow), else beside it
			replace = hit != null && player.getWorld().getBlockState(hit.getBlockPos()).isReplaceable();
		} catch (Throwable ignored) {
		}
		ActionResult r = original.call(player, hand, hit);
		try {
			if (r.isAccepted() && before instanceof BlockItem bi && hit != null) {
				var pos = replace ? hit.getBlockPos() : hit.getBlockPos().offset(hit.getSide());
				// the game places the block on the client at once: only count it when it is really there
				// (a right click on a chest with a block in the hand opens the chest and places nothing)
				if (player.getWorld().getBlockState(pos).isOf(bi.getBlock())) Builds.placed(pos);
			}
		} catch (Throwable ignored) {
			// never break placing blocks
		}
		return r;
	}
}
