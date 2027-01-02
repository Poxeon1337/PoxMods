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
 * tips), banner, particles, vignette. 2.14.0: the dungeon, raid and relic HUDs likewise (vignette, panel, toasts,
 * particles, banner), so each frame in "Move HUD" covers only its own part. 2.17.1: the adventure panels' own
 * rectangles, hover places, tooltip and drag follow their moved parts ({@code EditorMixinPlugin.adventurePlaces}).
 */
@Pseudo
@Mixin(targets = {"com.symstudios.deltaclient.DeltaClient", "dev.delta.deltamod.client.excavation.ExcavationHud",
	"com.symstudios.deltaclient.gui.adventure.AdventureHudRenderer",
	"com.symstudios.deltaclient.gui.dungeonhud.DungeonHudRenderer",
	"com.symstudios.deltaclient.gui.raidhud.RaidHudRenderer",
	"com.symstudios.deltaclient.gui.relichud.RelicHudRenderer",
	// 2.17.1: rectangles, hover places and the own drag of the adventure panels follow their moved parts
	"com.symstudios.deltaclient.gui.adventure.AdventureHudState",
	"com.symstudios.deltaclient.gui.adventure.AdventureHudRenderer$Hover"}, remap = false)
public abstract class DeltaClientHudMixin {
}
