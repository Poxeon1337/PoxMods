package dev.pox.poxhub;

import dev.pox.poxhub.ui.Gfx;
import dev.pox.poxhub.ui.Icon;
import dev.pox.poxhub.ui.Theme;
import dev.pox.poxhub.ui.UiSettings;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** PoxHub: one place for the installed Pox mods, their settings and their updates. */
public final class PoxHub implements ClientModInitializer {
	public static final Logger LOG = LoggerFactory.getLogger("PoxHub");
	private static final int SIZE = 20, GAP = 4;

	@Override
	public void onInitializeClient() {
		Config.load();
		UiSettings.MOD_ID = "poxhub";
		UiSettings.ICON_ATLAS = "/assets/poxhub/textures/gui/icons.png";
		applyUi();
		Updates.tidyAtStart();
		if (Config.checkOnStart) Updates.check();

		KeyBinding key = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxhub.open", InputUtil.Type.KEYSYM,
			InputUtil.UNKNOWN_KEY.getCode(), "key.categories.poxhub"));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (key.wasPressed()) if (mc.currentScreen == null) mc.setScreen(new HubScreen(null));
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> Updates.onGameClosing());
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> addButton(mc, screen));
	}

	static void applyUi() {
		UiSettings.tooltips = Config.tooltips;
		UiSettings.sounds = Config.sounds;
		UiSettings.hoverSounds = Config.hoverSounds;
		dev.pox.poxhub.core.PoxBackdrop.Mode m;
		try {
			m = dev.pox.poxhub.core.PoxBackdrop.Mode.valueOf(Config.background);
		} catch (IllegalArgumentException e) {
			m = dev.pox.poxhub.core.PoxBackdrop.Mode.BLUR_DIM;
		}
		dev.pox.poxhub.core.UiPrefs.backdrop = m;
		dev.pox.poxhub.core.UiPrefs.backdropDim = 65;
	}

	/**
	 * The main menu: Minecraft's own title screen, or the screen a modpack puts in its place (Cobblemon Delta draws its
	 * own), told by its "Singleplayer" and "Multiplayer" buttons while no world is open.
	 */
	private static boolean isTitle(MinecraftClient client, Screen screen) {
		if (screen instanceof TitleScreen) return true;
		return client.world == null && labelled(screen, "menu.singleplayer") != null && labelled(screen, "menu.multiplayer") != null;
	}

	/** The button with this translated label, null when the screen has none. */
	private static ClickableWidget labelled(Screen screen, String key) {
		for (ClickableWidget b : Screens.getButtons(screen)) {
			if (b.getMessage() != null && b.getMessage().getContent() instanceof TranslatableTextContent t && key.equals(t.getKey())) return b;
		}
		return null;
	}

	/** The 20x20 PoxHub button: pause menu left of "Back to Game", title screen left of "Singleplayer". */
	private static void addButton(MinecraftClient client, Screen screen) {
		boolean title = isTitle(client, screen);
		if (title ? !Config.titleButton : !(screen instanceof GameMenuScreen menu) || !menu.shouldShowMenu() || !Config.pauseButton) return;
		List<ClickableWidget> buttons = Screens.getButtons(screen);
		ClickableWidget ref = labelled(screen, title ? "menu.singleplayer" : "menu.returnToGame");
		int x = ref != null ? ref.getX() - GAP - SIZE : 4, y = ref != null ? ref.getY() : 4;
		// another mod already sits there: move further left
		while (x - SIZE - GAP >= 2 && occupied(buttons, x, y)) x -= SIZE + GAP;
		ButtonWidget button = ButtonWidget.builder(Text.empty(), b -> client.setScreen(new HubScreen(screen)))
			.dimensions(x, y, SIZE, SIZE).tooltip(Tooltip.of(Text.literal("PoxHub"))).build();
		buttons.add(button);
		ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> {
			if (!button.visible) return;
			int is = 14;
			Gfx.icon(ctx, Icon.APPS, button.getX() + (SIZE - is) / 2, button.getY() + (SIZE - is) / 2, is, Theme.WHITE, Theme.ACCENT, 0xFFB8BEC8);
			// a dot when an update waits
			if (!Updates.open().isEmpty()) {
				Gfx.fill(ctx, button.getX() + SIZE - 6, button.getY() + 2, 4, 4, Theme.CONFLICT);
			}
		});
	}

	private static boolean occupied(List<ClickableWidget> buttons, int x, int y) {
		for (ClickableWidget b : buttons) {
			if (b.visible && x < b.getX() + b.getWidth() && x + SIZE > b.getX() && y < b.getY() + b.getHeight() && y + SIZE > b.getY()) return true;
		}
		return false;
	}
}
