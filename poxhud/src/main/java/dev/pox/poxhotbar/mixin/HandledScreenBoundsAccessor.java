package dev.pox.poxhotbar.mixin;

import net.minecraft.client.gui.screen.ingame.HandledScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Place and size of a container window (HUD Designer: picture behind the window). */
@Mixin(HandledScreen.class)
public interface HandledScreenBoundsAccessor {
	@Accessor("x")
	int poxhotbar$x();

	@Accessor("y")
	int poxhotbar$y();

	@Accessor("backgroundWidth")
	int poxhotbar$w();

	@Accessor("backgroundHeight")
	int poxhotbar$h();
}
