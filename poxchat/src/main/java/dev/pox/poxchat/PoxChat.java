package dev.pox.poxchat;

import dev.pox.poxchat.ui.UiSettings;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ChatScreen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * PoxChat: a better chat for servers. Tabs with own rules (and a prefix like "/p" for what you type in them),
 * highlighted name and keywords, a searchable history per server, merged / hidden spam and Windows notifications
 * while the game is in the background. Works on the vanilla chat, so server formats and other chat mods stay intact.
 */
public final class PoxChat implements ClientModInitializer {
	public static final String MOD_ID = "poxchat";
	public static final Logger LOG = LoggerFactory.getLogger("PoxChat");

	private static boolean chatWasOpen;
	/** Joined a world on the current connection already (server networks send a new join for every world switch). */
	private static boolean connected;

	/**
	 * A world was joined. Only a new connection starts the chat state afresh (partner tabs, counts, last partner):
	 * switching worlds / servers inside a network (CobblemonDelta) keeps it (owner: tabs closed on world switches).
	 */
	public static void joined() {
		if (!connected) ChatLogic.reset();
		connected = true;
		History.joined();
	}

	/** Previous / next chat tab while the chat is open (Options > Controls, not set by default). */
	public static net.minecraft.client.option.KeyBinding prevTab, nextTab;

	@Override
	public void onInitializeClient() {
		prevTab = net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.registerKeyBinding(new net.minecraft.client.option.KeyBinding(
			"key.poxchat.prev_tab", net.minecraft.client.util.InputUtil.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_UNKNOWN, "PoxChat"));
		nextTab = net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.registerKeyBinding(new net.minecraft.client.option.KeyBinding(
			"key.poxchat.next_tab", net.minecraft.client.util.InputUtil.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_UNKNOWN, "PoxChat"));
		Config.load();
		UiSettings.MOD_ID = MOD_ID;
		UiSettings.ICON_ATLAS = "/assets/poxchat/textures/gui/icons.png";
		applyUiSettings();

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> joined());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			ChatLogic.reset();
			connected = false;
		});
		ClientTickEvents.END_CLIENT_TICK.register(PoxChat::tick);
		// on a server, "Word: text" is only a player line if Word is an online player (or has a badge in front)
		Line.playerCheck = name -> {
			MinecraftClient mc = MinecraftClient.getInstance();
			var nh = mc.getNetworkHandler();
			if (nh == null || mc.isInSingleplayer() || nh.getPlayerList().isEmpty()) return true;
			return nh.getPlayerListEntry(name) != null;
		};
		// the panel's search field (a real text field of the chat screen) and its keys
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!(screen instanceof ChatScreen cs)) return;
			ChatPanel.attach(cs, Screens.getButtons(cs));
		});
	}

	/** The closed chat can show everything while the open one shows the tab: rebuild when it opens / closes. */
	private static void tick(MinecraftClient mc) {
		boolean open = mc.currentScreen instanceof ChatScreen;
		if (open != chatWasOpen) {
			chatWasOpen = open;
			if (!open) {
				ChatPanel.closed();
				CopyMenu.close();
			}
			Config c = Config.get();
			if (c.tabs && !c.closedChatShowsTab && !ChatTab.ALL.equals(c.activeTab)) ChatLogic.refresh(mc.inGameHud.getChatHud());
		}
	}

	public static void applyUiSettings() {
		Config c = Config.get();
		UiSettings.tooltips = c.tooltips;
		UiSettings.sounds = c.sounds;
		UiSettings.hoverSounds = c.hoverSounds;
	}

	/** After a setting changed that decides what the chat shows. */
	public static void changed() {
		Config.get().save();
		ChatLogic.settingsChanged();
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.inGameHud != null) ChatLogic.refresh(mc.inGameHud.getChatHud());
	}
}
