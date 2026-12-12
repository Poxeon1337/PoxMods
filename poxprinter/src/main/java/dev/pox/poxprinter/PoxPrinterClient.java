package dev.pox.poxprinter;

import dev.pox.poxprinter.ui.UiSettings;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.option.KeyBinding;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** PoxPrinter: prints PoxShapes plans around the player. */
public final class PoxPrinterClient implements ClientModInitializer {
	public static final String MOD_ID = "poxprinter";
	public static final Logger LOG = LoggerFactory.getLogger("PoxPrinter");
	public static KeyBinding toggleKey, settingsKey;

	@Override
	public void onInitializeClient() {
		UiSettings.MOD_ID = MOD_ID;
		UiSettings.ICON_ATLAS = "/assets/poxprinter/textures/gui/icons.png";
		Config.load();
		toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxprinter.toggle", 280, "key.categories.poxprinter"));   // Caps Lock
		settingsKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxprinter.settings", -1, "key.categories.poxprinter"));
		Hud.declare();
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (toggleKey.wasPressed()) Printer.toggle(mc);
			while (settingsKey.wasPressed()) if (mc.currentScreen == null) mc.setScreen(new SettingsScreen(null));
			Printer.tick(mc);
		});
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> Printer.on = false);
		HudRenderCallback.EVENT.register((g, t) -> Hud.render(g));
		LOG.info("PoxPrinter " + version() + " ready");
	}

	public static String version() {
		return FabricLoader.getInstance().getModContainer(MOD_ID)
			.map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
	}
}
