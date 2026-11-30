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
}
