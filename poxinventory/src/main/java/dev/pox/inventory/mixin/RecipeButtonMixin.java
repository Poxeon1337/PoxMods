package dev.pox.inventory.mixin;

import dev.pox.inventory.LockedCraft;
import dev.pox.inventory.ui.Gfx;
import dev.pox.inventory.ui.Icon;
import dev.pox.inventory.ui.Theme;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.recipebook.AnimatedResultButton;
import net.minecraft.recipe.RecipeEntry;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Recipe book: a lock on recipes that only work with items from locked slots, and their names in the tooltip. */
@Mixin(AnimatedResultButton.class)
public abstract class RecipeButtonMixin {
	@Shadow
	public abstract RecipeEntry<?> currentRecipe();

	@Inject(method = "renderWidget", at = @At("TAIL"))
	private void poxinventory$lock(DrawContext g, int mouseX, int mouseY, float delta, CallbackInfo ci) {
		if (LockedCraft.lockedFor(currentRecipe()) == null) return;
		AnimatedResultButton self = (AnimatedResultButton) (Object) this;
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 200); // above the item
		Gfx.box(g, self.getX() + 1, self.getY() + 1, 11, 11, Theme.PANEL, Theme.CONFLICT);
		Gfx.icon(g, Icon.LOCK, self.getX() + 2, self.getY() + 2, 9, Theme.CONFLICT, Theme.CONFLICT);
		g.getMatrices().pop();
	}

	@Inject(method = "getTooltip()Ljava/util/List;", at = @At("RETURN"), cancellable = true)
	private void poxinventory$lockTip(CallbackInfoReturnable<List<Text>> cir) {
		String names = LockedCraft.lockedFor(currentRecipe());
		if (names == null) return;
		List<Text> l = new ArrayList<>(cir.getReturnValue());
		l.add(Text.literal("Can't craft: " + names + " locked").formatted(Formatting.GOLD));
		cir.setReturnValue(l);
	}
}
