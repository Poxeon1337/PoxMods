package dev.pox.inventory.mixin;

import dev.pox.inventory.LockedCraft;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.recipe.RecipeEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Recipe requests whose ingredients also lie in locked slots: laid in by {@link LockedCraft} instead. */
@Mixin(ClientPlayerInteractionManager.class)
public class ClickRecipeMixin {
	@Inject(method = "clickRecipe", at = @At("HEAD"), cancellable = true)
	private void poxinventory$lockedIngredients(int syncId, RecipeEntry<?> recipe, boolean craftAll, CallbackInfo ci) {
		if (LockedCraft.onRequest(syncId, recipe, craftAll)) ci.cancel();
	}
}
