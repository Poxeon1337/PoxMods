package dev.pox.poxbattle.dev;

import dev.pox.poxbattle.ui.Switch;
import net.minecraft.client.MinecraftClient;

import java.util.List;

/** This build has no extra parts: nothing here does anything. */
public final class Dev {
	private Dev() {}

	public static final boolean PRESENT = false;

	public static void tick(MinecraftClient mc) {}

	public static List<Switch> switches() { return List.of(); }

	public static String status() { return ""; }

	public interface Shot { boolean draw(net.minecraft.client.gui.DrawContext g, int x, int y, int w, int h); }

	public static void exportMenu(dev.pox.poxbattle.ui.KScreen screen, int x, int y, String name, Shot shot,
	                              net.minecraft.util.Identifier model, List<net.minecraft.util.Identifier> textures) {}

	public static String exportNote() { return ""; }
}
