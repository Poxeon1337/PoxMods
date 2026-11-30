package dev.pox.poxkeyatlas.core;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;

/** Opens the mod's screens: by a key (set it in Controls) and from Mod Menu, when that is installed. */
public final class PublicHub implements ClientModInitializer {
	static final List<PoxEntry> ENTRIES = new ArrayList<>();

	@Override
	public void onInitializeClient() {
		new dev.pox.poxkeyatlas.PoxKeyAtlasHub().registerPox(ENTRIES::add);
		if (!false || ENTRIES.isEmpty() || ENTRIES.get(0).screen() == null) return;
		PoxEntry e = ENTRIES.get(0);
		KeyBinding key = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxkeyatlas.open_screen",
			InputUtil.Type.KEYSYM, InputUtil.UNKNOWN_KEY.getCode(), "key.categories.poxkeyatlas"));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (key.wasPressed()) if (mc.currentScreen == null) mc.setScreen(e.screen().apply(null));
		});
	}

	/** The settings screen (or the main screen when the mod has no extra settings), for Mod Menu. */
	public static Screen settings(Screen parent) {
		for (PoxEntry e : ENTRIES) if (e.settingsScreen() != null) return e.settingsScreen().apply(parent);
		for (PoxEntry e : ENTRIES) if (e.screen() != null) return e.screen().apply(parent);
		return null;
	}

	static MinecraftClient mc() {
		return MinecraftClient.getInstance();
	}
}
