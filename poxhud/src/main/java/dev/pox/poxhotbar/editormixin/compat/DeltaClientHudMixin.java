package dev.pox.poxhotbar.editormixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * The Cobblemon Delta server's client mod draws many HUD parts from one HUD listener (dungeon, raid, nest, relic,
 * adventure ... one after the other). This mixin adds nothing itself: it only makes the editor's mixin plugin see the
 * class, which then gives every part drawn in such a listener its own "Move HUD" element
 * ({@code EditorMixinPlugin.splitListenerCalls}). Its excavation HUD draws two parts (the stability bar at the top,
 * the find card at the bottom) from one method: those become parts too (2.13.2). Only applies when that mod is
 * installed. The adventure HUD (2.13.4) likewise: right panel (with its luck tip), left panel (modifiers, with their
 * tips), banner, particles, vignette.
 */
@Pseudo
@Mixin(targets = {"com.symstudios.deltaclient.DeltaClient", "dev.delta.deltamod.client.excavation.ExcavationHud",
	"com.symstudios.deltaclient.gui.adventure.AdventureHudRenderer"}, remap = false)
public abstract class DeltaClientHudMixin {
}
