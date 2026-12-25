package dev.pox.poxmon;

import dev.pox.poxmon.battle.BattleHelp;
import dev.pox.poxmon.cobble.Cobble;
import dev.pox.poxmon.pc.PcOverlay;
import dev.pox.poxmon.ui.UiSettings;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * PoxMon: everything for Cobblemon in one client mod. Without Cobblemon only the hub tile (with a hint) exists.
 * Cobblemon is never referenced at compile time; all of it goes through {@link dev.pox.poxmon.cobble.R}.
 */
public final class PoxMon implements ClientModInitializer {
	public static final String MOD_ID = "poxmon";
	public static final Logger LOG = LoggerFactory.getLogger("PoxMon");

	public static KeyBinding calcKey, panelKey, raidKey, researchKey, researchNextKey, wonderKey;

	@Override
	public void onInitializeClient() {
		Config.load();
		UiSettings.MOD_ID = MOD_ID;
		UiSettings.ICON_ATLAS = "/assets/poxmon/textures/gui/icons.png";
		applyUiSettings();
		if (!Cobble.LOADED) {
			LOG.info("PoxMon: Cobblemon is not installed; only the hint is shown");
			return;
		}
		calcKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxmon.calc", InputUtil.Type.KEYSYM,
			GLFW.GLFW_KEY_UNKNOWN, "key.categories.poxmon"));
		panelKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxmon.pcpanel", InputUtil.Type.KEYSYM,
			GLFW.GLFW_KEY_UNKNOWN, "key.categories.poxmon"));
		raidKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxmon.raid", InputUtil.Type.KEYSYM,
			GLFW.GLFW_KEY_UNKNOWN, "key.categories.poxmon"));
		researchKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxmon.research", InputUtil.Type.KEYSYM,
			GLFW.GLFW_KEY_UNKNOWN, "key.categories.poxmon"));
		researchNextKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxmon.researchnext", InputUtil.Type.KEYSYM,
			GLFW.GLFW_KEY_UNKNOWN, "key.categories.poxmon"));
		wonderKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxmon.wondertrade", InputUtil.Type.KEYSYM,
			GLFW.GLFW_KEY_UNKNOWN, "key.categories.poxmon"));
		// raid plugins may tell a stat reset in a server message instead of the battle log (player chat never counts)
		net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME.register((msg, overlay) -> {
			if (overlay) return;
			String s = msg.getString();
			dev.pox.poxmon.battle.RaidHud.chat(s);
			dev.pox.poxmon.track.WonderTrade.message(s);
		});
		// server notes sent as chat without a player behind them (Wonder Trade pool and trades)
		// 1.30.0: every chat line too (a player's own line never starts with the server's Wonder Trade sign)
		net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.CHAT.register((msg, signed, sender, params, at) ->
			dev.pox.poxmon.track.WonderTrade.message(msg.getString()));
		net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.COMMAND.register(dev.pox.poxmon.track.WonderTrade::command);
		// new resources (a server's pack with its own forms) or a new server (its species): measure the models again
		net.fabricmc.fabric.api.resource.ResourceManagerHelper.get(net.minecraft.resource.ResourceType.CLIENT_RESOURCES).registerReloadListener(
			new net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener() {
				@Override public net.minecraft.util.Identifier getFabricId() { return net.minecraft.util.Identifier.of(MOD_ID, "models"); }
				@Override public void reload(net.minecraft.resource.ResourceManager manager) { dev.pox.poxmon.pc.Models.measureAgain(); dev.pox.poxmon.cobble.Forms.clear(); }
			});
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register((h, sender, mc) -> {
			dev.pox.poxmon.pc.Models.measureAgain();
			dev.pox.poxmon.cobble.Forms.clear();
			dev.pox.poxmon.track.WonderTrade.joined();
		});
		// 1.31.0: the Wonder Trade list knows when you were away (what was taken meanwhile got no line here)
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> dev.pox.poxmon.track.WonderTrade.leftServer());
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> dev.pox.poxmon.track.WonderTrade.leftServer());
		// battle messages straight from Cobblemon's packets (after every mod has set up its receivers)
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STARTED.register(mc -> dev.pox.poxmon.battle.MessageHook.install());
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (raidKey.wasPressed()) dev.pox.poxmon.battle.RaidHud.nextRound();
			while (calcKey.wasPressed()) BattleHelp.toggleDamage();
			while (researchKey.wasPressed()) if (mc.currentScreen == null) mc.setScreen(new dev.pox.poxmon.screen.ResearchScreen(null));
			while (researchNextKey.wasPressed()) dev.pox.poxmon.track.ResearchHud.keyNext();
			while (wonderKey.wasPressed()) if (mc.currentScreen == null) mc.setScreen(new dev.pox.poxmon.screen.WonderTradeScreen(null));
			try {
				dev.pox.poxmon.battle.BattleLog.tick();
				dev.pox.poxmon.track.Tracker.tick(mc);
				dev.pox.poxmon.track.SpawnAlert.tick(mc);
				dev.pox.poxmon.battle.RaidHud.tick();
				dev.pox.poxmon.track.WonderTrade.tick(mc);
				dev.pox.poxmon.export.Exporter.tick(mc);
			} catch (Throwable t) {
				LOG.warn("PoxMon: tick failed: {}", t.toString());
			}
		});
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			try {
				if (screen instanceof net.minecraft.client.gui.screen.ChatScreen)
					net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseClick(screen).register(
						(s, mx, my, b) -> !dev.pox.poxmon.track.ResearchHud.click(mx, my, b));
				dev.pox.poxmon.track.WonderTrade.screenOpened(mc, screen);
				PcOverlay.attach(screen);
				BattleHelp.attach(screen);
				dev.pox.poxmon.gts.GtsOverlay.attach(mc, screen, w, h); // the server's GTS: PoxMon's look drawn over it
				dev.pox.poxmon.pc.GlassPc.maybeReplace(mc, screen); // last: may open PoxMon's PC instead
			} catch (Throwable t) {
				LOG.warn("PoxMon: overlay failed for {}: {}", screen.getClass().getName(), t.toString());
			}
		});
		HudRenderCallback.EVENT.register(BattleHelp::hud);
		HudRenderCallback.EVENT.register((g, t) -> {
			try {
				dev.pox.poxmon.track.Tracker.hud(g);
				dev.pox.poxmon.track.SpawnAlert.hud(g);
				dev.pox.poxmon.battle.RaidHud.hud(g, t);
				dev.pox.poxmon.track.ResearchHud.hud(g);
				dev.pox.poxmon.track.WonderTrade.hud(g);
			} catch (Throwable e) {
				LOG.warn("PoxMon: hud failed: {}", e.toString());
			}
		});
		BattleHelp.declarePanels();
		dev.pox.poxmon.battle.RaidHud.declarePanel();
		dev.pox.poxmon.track.Tracker.declarePanels();
		dev.pox.poxmon.track.SpawnAlert.declarePanel();
		dev.pox.poxmon.track.ResearchHud.declarePanel();
		dev.pox.poxmon.track.WonderTrade.declarePanel();
	}

	public static void applyUiSettings() {
		Config c = Config.get();
		UiSettings.tooltips = c.tooltips;
		UiSettings.sounds = c.uiSounds;
		UiSettings.hoverSounds = c.hoverSounds;
	}
}
