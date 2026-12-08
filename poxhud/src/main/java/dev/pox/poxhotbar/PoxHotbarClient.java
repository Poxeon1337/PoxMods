package dev.pox.poxhotbar;

import dev.pox.poxhotbar.ui.UiSettings;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import dev.pox.poxhotbar.skin.ScreenSkins;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.resource.ResourceManager;
import net.minecraft.resource.ResourceType;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class PoxHotbarClient implements ClientModInitializer {
	public static KeyBinding openSettings, openEditor, openTodo;

	@Override
	public void onInitializeClient() {
		if (!dev.pox.poxhotbar.editor.EditorGuard.HUD) {
			// the old PoxHotbar is still installed: PoxHud stays off (its mixins too) until the updater took it out
			dev.pox.poxhotbar.editor.EditorGuard.LOG.warn("PoxHud: PoxHotbar is still installed - PoxHud stays off until it is removed (the Pox updater does that when Minecraft closes)");
			return;
		}
		Migration.run();
		Durability.declarePanel();
		dev.pox.poxhotbar.todo.TodoHud.declarePanel();
		Effects.declarePanel();
		Clock.declarePanel();
		dev.pox.poxhotbar.todo.TodoStore.offerToOthers(); // the Pox phone shows and ticks the lists too
		UiSettings.MOD_ID = "poxhotbar";
		UiSettings.ICON_ATLAS = "/assets/poxhotbar/textures/gui/icons.png";
		Config.load();
		Config.applyUi();
		// health, armour, food, XP ... are part of PoxHud's hotbar: the HUD editor does not offer the vanilla ones for
		// moving while it is on
		dev.pox.poxhotbar.core.PoxHud.replacesVanilla(PoxHud::active,
				"health", "armor", "food", "air", "mount_health", "experience", "held_item");
		dev.pox.poxhotbar.core.PoxHud.replacesVanilla(Effects::hidesVanilla, "effects");

		openSettings = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxhotbar.settings", GLFW.GLFW_KEY_H, "key.categories.poxhotbar"));
		openTodo = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxhud.todo", GLFW.GLFW_KEY_UNKNOWN, "key.categories.poxhotbar"));

		// "Move HUD" editor (taken over from PoxKeyAtlas; its key keeps the old id, so a binding stays)
		if (dev.pox.poxhotbar.editor.EditorGuard.ON) {
			dev.pox.poxhotbar.editor.HudLayout.load();
			openEditor = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxkeyatlas.hud_editor", GLFW.GLFW_KEY_UNKNOWN, "key.categories.poxhotbar"));
			dev.pox.poxhotbar.editor.PoxHudEditor.install();
			dev.pox.poxhotbar.editor.HudSlots.registerModParts();
		}

		// window designs: active only while a vanilla container screen is drawn
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!(screen instanceof HandledScreen<?>)) return;
			ScreenEvents.beforeRender(screen).register((s, ctx, mx, my, d) -> ScreenSkins.begin(s));
			ScreenEvents.afterRender(screen).register((s, ctx, mx, my, d) -> ScreenSkins.end(ctx, s));
		});
		ResourceManagerHelper.get(ResourceType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
			@Override
			public Identifier getFabricId() {
				return Identifier.of("poxhotbar", "window_skins");
			}

			@Override
			public void reload(ResourceManager manager) {
				ScreenSkins.invalidate();
				dev.pox.poxhotbar.party.PartyHud.invalidate();
			}
		});

		// Cobblemon party HUD (only does something with Cobblemon installed)
		net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register(dev.pox.poxhotbar.party.PartyHud::render);
		ClientTickEvents.START_CLIENT_TICK.register(client -> dev.pox.poxhotbar.party.PartyHud.tickCheck());

		net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register((g, t) ->
			dev.pox.poxhotbar.core.PoxHud.draw(g, Durability.PART, "Durability", () -> Durability.renderHud(g)));
		net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register((g, t) ->
			dev.pox.poxhotbar.core.PoxHud.draw(g, Effects.PART, "Effects", () -> Effects.renderHud(g)));
		net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register((g, t) ->
			dev.pox.poxhotbar.core.PoxHud.draw(g, Clock.PART, "Clock", () -> Clock.renderHud(g)));
		// to-do list (lists per server, item goals, lists of other Pox mods)
		net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register((g, t) ->
			dev.pox.poxhotbar.core.PoxHud.draw(g, dev.pox.poxhotbar.todo.TodoHud.PART, "To-do list", () -> dev.pox.poxhotbar.todo.TodoHud.render(g)));
		// Cobblemon battle screen in the hotbar style: the log takes clicks / wheel first, details panel after drawing
		net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!screen.getClass().getName().equals("com.cobblemon.mod.common.client.gui.battle.BattleGUI")) return;
			net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseClick(screen).register((sc, mx, my, b) ->
				!dev.pox.poxhotbar.party.BattleHud.mouseClicked(sc, mx, my, b));
			net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseScroll(screen).register((sc, mx, my, hh, v) ->
				!dev.pox.poxhotbar.party.BattleHud.mouseScrolled(mx, my, v));
			net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterRender(screen).register((sc, g, mx, my, d) ->
				dev.pox.poxhotbar.party.BattleHud.afterScreen(g, mx, my));
		});
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			PoxHud.tick(client);
			Durability.tick(client);
			Effects.tick(client);
			dev.pox.poxhotbar.todo.TodoHud.tick(client);
			while (openTodo.wasPressed()) {
				if (client.currentScreen == null) client.setScreen(new dev.pox.poxhotbar.todo.TodoScreen(null));
			}
			while (openSettings.wasPressed()) {
				if (client.currentScreen == null) client.setScreen(new SettingsScreen(null));
			}
			while (openEditor != null && openEditor.wasPressed()) {
				if (client.currentScreen == null) client.setScreen(new dev.pox.poxhotbar.editor.HudEditorScreen(null));
			}
		});
	}
}
