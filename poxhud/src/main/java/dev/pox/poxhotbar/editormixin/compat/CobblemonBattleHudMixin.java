package dev.pox.poxhotbar.editormixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Cobblemon's battle overlay and battle log, and the Cobblemon Delta client's copies of them (2.14.0). Adds nothing
 * itself: the editor's mixin plugin sees the classes and makes the battle HUD's parts Move HUD elements
 * ({@code EditorMixinPlugin.splitBattle}): each side as a group, the battle log, the hint text (Delta: turn counter,
 * field effects). Only applies when those mods are installed.
 */
@Pseudo
@Mixin(targets = {"com.cobblemon.mod.common.client.gui.battle.BattleOverlay",
	"com.cobblemon.mod.common.client.gui.battle.widgets.BattleMessagePane",
	"com.symstudios.deltaclient.gui.battle.update.battle.BattleOverlay",
	"com.symstudios.deltaclient.gui.battle.update.battle.widgets.BattleMessagePane"}, remap = false)
public abstract class CobblemonBattleHudMixin {
}
