package dev.pox.poxbattle;

import dev.pox.poxbattle.data.Data;
import dev.pox.poxbattle.screen.HomeScreen;
import dev.pox.poxbattle.ui.UiSettings;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/** PoxBattle: a battle simulator for Cobblemon. Opened with its own key (default P) or from Mod Menu. */
public class PoxBattle implements ClientModInitializer {
	public static final String ID = "poxbattle";
	public static final Logger LOG = LoggerFactory.getLogger("PoxBattle");
	private static KeyBinding openKey;

	public static Path dir() {
		return FabricLoader.getInstance().getConfigDir().resolve(ID);
	}

	@Override
	public void onInitializeClient() {
		UiSettings.MOD_ID = ID;
		UiSettings.ICON_ATLAS = "/assets/poxbattle/textures/gui/icons.png";
		Config.load();
		dev.pox.poxbattle.ui.Theme.apply(Config.get().light);
		Config.applyUi();
		openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxbattle.open", InputUtil.Type.KEYSYM,
			GLFW.GLFW_KEY_P, "key.categories.poxbattle"));
		// new resources (game start, a server's pack): the looks are compared again at the next open (data/Textures)
		net.fabricmc.fabric.api.resource.ResourceManagerHelper.get(net.minecraft.resource.ResourceType.CLIENT_RESOURCES).registerReloadListener(
			new net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener() {
				@Override public net.minecraft.util.Identifier getFabricId() { return net.minecraft.util.Identifier.of("poxbattle", "textures"); }
				@Override public void reload(net.minecraft.resource.ResourceManager manager) { dev.pox.poxbattle.data.Textures.resourcesReloaded(); }
			});
		// loads in the background once the game is up, so the first open does not wait (Settings > Data)
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
			if (Config.get().preload) Data.get().ensureLoaded();
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			dev.pox.poxbattle.data.ServerMoves.tick(mc);
			dev.pox.poxbattle.dev.Dev.tick(mc);
			while (openKey.wasPressed()) {
				if (mc.currentScreen == null) open(mc);
			}
		});
	}

	/** The window PoxBattle was left from with Ctrl+Esc / Shift+Esc; the key opens it again once. */
	public static net.minecraft.client.gui.screen.Screen resume;

	public static void open(MinecraftClient mc) {
		Data.get().ensureLoaded();
		if (resume != null) {
			net.minecraft.client.gui.screen.Screen r = resume;
			resume = null;
			mc.setScreen(r);
			return;
		}
		mc.setScreen(new HomeScreen(mc.currentScreen));
	}
}
