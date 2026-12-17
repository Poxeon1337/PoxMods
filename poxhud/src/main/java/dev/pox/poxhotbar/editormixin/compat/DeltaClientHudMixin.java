package dev.pox.poxhotbar.editormixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * The Cobblemon Delta server's client mod draws many HUD parts from one HUD listener (dungeon, raid, nest, relic,
 * adventure ... one after the other). This mixin adds nothing itself: it only makes the editor's mixin plugin see the
 * class, which then gives every part drawn in such a listener its own "Move HUD" element
 * ({@code EditorMixinPlugin.splitListenerCalls}). Only applies when that mod is installed.
 */
@Pseudo
@Mixin(targets = "com.symstudios.deltaclient.DeltaClient", remap = false)
public abstract class DeltaClientHudMixin {
}
