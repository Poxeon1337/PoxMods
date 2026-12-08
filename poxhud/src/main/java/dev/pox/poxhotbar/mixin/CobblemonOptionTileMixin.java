package dev.pox.poxhotbar.mixin;

import dev.pox.poxhotbar.party.BattleHud;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.MutableText;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cobblemon's four battle commands (Fight, Switch, Catch / Bag, Run / Forfeit): moved to the place of the chosen
 * battle layout and drawn in the hotbar style. They stay Cobblemon's buttons, so clicking works as before.
 */
@Pseudo
@Mixin(targets = "com.cobblemon.mod.common.client.gui.battle.widgets.BattleOptionTile", remap = false)
public abstract class CobblemonOptionTileMixin {
	@Shadow @Mutable @Final private int x;
	@Shadow @Mutable @Final private int y;
	@Shadow @Final private MutableText text;

	@Shadow public abstract boolean isHovered(double mx, double my);

	@Inject(method = "<init>", at = @At("RETURN"), require = 0)
	private void poxhud$place(CallbackInfo ci) {
		if (!BattleHud.on()) return;
		int rank = BattleHud.rank(text);
		if (rank < 0) return;
		var w = MinecraftClient.getInstance().getWindow();
		int[] p = BattleHud.optionPos(rank, w.getScaledWidth(), w.getScaledHeight());
		x = p[0];
		y = p[1];
	}

	@Inject(method = {"method_25394", "render"}, at = @At("HEAD"), cancellable = true, require = 0)
	private void poxhud$render(DrawContext g, int mx, int my, float delta, CallbackInfo ci) {
		if (!BattleHud.on()) return;
		int rank = BattleHud.rank(text);
		if (rank < 0) return;
		BattleHud.option(g, x, y, text, rank, isHovered(mx, my));
		ci.cancel();
	}
}
