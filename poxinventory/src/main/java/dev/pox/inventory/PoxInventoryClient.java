package dev.pox.inventory;

import dev.pox.inventory.ui.UiSettings;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.option.KeyBinding;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** PoxInventory: slot locking, middle-click sorting and a searchable memory of opened containers. Client only. */
public class PoxInventoryClient implements ClientModInitializer {
	public static final String MOD_ID = "poxinventory";
	public static final Logger LOG = LoggerFactory.getLogger("PoxInventory");

	public static KeyBinding searchKey;
	public static KeyBinding lockKey;
	public static KeyBinding recentKey;
	public static KeyBinding noteKey;
	public static KeyBinding whereKey;
	public static KeyBinding nearbyKey;

	@Override
	public void onInitializeClient() {
		UiSettings.MOD_ID = MOD_ID;
		UiSettings.ICON_ATLAS = "/assets/poxinventory/textures/gui/icons.png";
		Config.load();
		StorageProvider.install(); // storage memory for other Pox mods
		dev.pox.inventory.core.PoxSlots.register(LockManager::isLocked); // mods that move items by themselves leave locked slots alone

		searchKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxinventory.search", 75 /* K */, "key.categories.poxinventory"));
		recentKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxinventory.recent", 74 /* J */, "key.categories.poxinventory"));
		lockKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxinventory.lock", -1 /* unbound */, "key.categories.poxinventory"));
		noteKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxinventory.note", 89 /* Y, in inventories */, "key.categories.poxinventory"));
		whereKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxinventory.whereto", 86 /* V */, "key.categories.poxinventory"));
		nearbyKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxinventory.nearby", -1 /* unbound */, "key.categories.poxinventory"));
		dev.pox.inventory.core.PoxPanel.declare(StorageTools.PREVIEW_ID, "Container preview");

		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((pl, w, hand, hit) -> {
			if (w.isClient) StorageMemory.onUseBlock(w, hit.getBlockPos());
			return net.minecraft.util.ActionResult.PASS;
		});
		ClientTickEvents.START_CLIENT_TICK.register(client -> {
			ToolGuard.startTick(client);
			InventoryUi.startTick(client);
			PickGuard.tick(client);
		});
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			Sorter.pump();
			Transfers.pump();
			StorageMemory.tick(client);
			Pickups.tick(client);
			Highlighter.tick(client);
			Extras.tick(client);
			RipeCrops.tick(client);
			SlotPlan.tick(client);
			TradeMemory.tick(client);
			NearbyChests.tick(client);
			CollectList.tick(client);
			while (whereKey.wasPressed()) {
				if (client.currentScreen == null && client.player != null) StorageTools.whereTo(client);
			}
			while (nearbyKey.wasPressed()) {
				if (client.currentScreen == null && client.player != null) NearbyChests.store(client);
			}
			while (searchKey.wasPressed()) {
				if (client.currentScreen == null && client.player != null) client.setScreen(new SearchScreen(null, SearchScreen.TAB_STORAGE));
			}
			while (recentKey.wasPressed()) {
				if (client.currentScreen == null && client.player != null) client.setScreen(new SearchScreen(null, SearchScreen.TAB_RECENT));
			}
		});

		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (screen instanceof HandledScreen<?> hs) {
				ScreenMouseEvents.allowMouseClick(screen).register(InventoryUi::allowClick);
				ScreenMouseEvents.allowMouseRelease(screen).register(InventoryUi::allowRelease);
				ScreenMouseEvents.allowMouseScroll(screen).register(InventoryUi::allowScroll);
				ScreenKeyboardEvents.allowKeyPress(screen).register(InventoryUi::allowKey);
				ScreenEvents.afterRender(screen).register((s, g, mx, my, d) -> InventoryUi.afterRender(s, g, mx, my));
				ScreenEvents.remove(screen).register(s -> {
					InventoryUi.onScreenClosed(s);
					StorageMemory.onScreenRemoved(s);
				});
				StorageMemory.onScreenOpened(hs);
				TradeMemory.onScreenOpened(hs);
				Extras.onScreenOpened(hs);
			}
		});

		WorldRenderEvents.AFTER_TRANSLUCENT.register(Highlighter::render);
		WorldRenderEvents.AFTER_TRANSLUCENT.register(RipeCrops::render);
		ItemTooltipCallback.EVENT.register((stack, ctx, type, lines) -> InventoryUi.tooltip(stack, lines));
		ItemTooltipCallback.EVENT.register((stack, ctx, type, lines) -> ItemNotes.tooltip(stack, lines));
		// runs after all other mods added their lines, so the vanilla shulker tooltip is really empty
		net.minecraft.util.Identifier late = net.minecraft.util.Identifier.of(MOD_ID, "late");
		ItemTooltipCallback.EVENT.addPhaseOrdering(net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, late);
		ItemTooltipCallback.EVENT.register(late, (stack, ctx, type, lines) -> Extras.tooltip(stack, lines));
		HudRenderCallback.EVENT.register((g, counter) -> {
			// HUD parts go through the shared PoxHud: with PoxKeyAtlas they are moved in its "Move HUD" editor.
			// The lock markers belong to the hotbar ("minecraft:hotbar") and follow it when it is moved.
			dev.pox.inventory.core.PoxHud.draw(g, "minecraft:hotbar", "Hotbar", () -> InventoryUi.renderHotbarLocks(g));
			Highlighter.renderHud(g); // tags at world positions, not movable
			dev.pox.inventory.core.PoxHud.draw(g, "poxinventory:pickups", "Item pop-ups", () -> Pickups.renderHud(g));
			dev.pox.inventory.core.PoxHud.draw(g, "poxinventory:crops", "Ripe crops", () -> RipeCrops.renderHud(g));
			dev.pox.inventory.core.PoxHud.draw(g, StorageTools.PREVIEW_ID, "Container preview", () -> StorageTools.renderPreview(g));
		});

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(LockManager::refresh));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
			Sorter.stopAll();
			Highlighter.clear();
			StorageMemory.onLeave();
			LockManager.onLeave();
			TradeMemory.onLeave();
			Pickups.reset();
			CraftPlanner.reset();
		}));
	}

	public static String keyName(KeyBinding k) {
		try {
			return k.getBoundKeyLocalizedText().getString();
		} catch (Exception e) {
			return "?";
		}
	}
}
