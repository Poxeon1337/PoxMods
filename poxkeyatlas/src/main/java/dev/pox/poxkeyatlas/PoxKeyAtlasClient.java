package dev.pox.poxkeyatlas;

import dev.pox.poxkeyatlas.api.PoxKeyAtlasApi;
import dev.pox.poxkeyatlas.binding.Combos;
import dev.pox.poxkeyatlas.layout.LayoutManager;
import dev.pox.poxkeyatlas.ui.AtlasScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.screen.option.KeybindsScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PoxKeyAtlasClient implements ClientModInitializer {
    public static final String MOD_ID = "poxkeyatlas";
    public static final Logger LOGGER = LoggerFactory.getLogger("PoxKeyAtlas");

    private static KeyBinding openKey;
    private static KeyBinding keystrokesKey;

    @Override
    public void onInitializeClient() {
        migrateOldConfig();
        PoxKeyAtlasConfig.load();
        LayoutManager.load();
        Combos.load();

        // Unbound by default so it never collides with another mod. Bind it in Controls,
        // or use the "PoxKeyAtlas" button in the Key Binds screen.
        openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.poxkeyatlas.open",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN,
                "key.categories.poxkeyatlas"));

        keystrokesKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.poxkeyatlas.keystrokes",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN,
                "key.categories.poxkeyatlas"));
        net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register(
                (ctx, tick) -> dev.pox.poxkeyatlas.hud.KeystrokesHud.render(ctx));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (keystrokesKey.wasPressed()) {
                PoxKeyAtlasConfig cfg = PoxKeyAtlasConfig.get();
                cfg.keystrokes = !cfg.keystrokes;
                cfg.save();
            }
            while (openKey.wasPressed()) {
                if (client.currentScreen == null) {
                    client.setScreen(new AtlasScreen(null));
                }
            }
        });

        PoxKeyAtlasApi.loadAddons();

        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof KeybindsScreen) {
                Screens.getButtons(screen).add(ButtonWidget.builder(
                                Text.translatable("poxkeyatlas.button.open"),
                                button -> client.setScreen(new AtlasScreen(screen)))
                        .dimensions(width - 86, 6, 80, 20)
                        .build());
            }
        });
    }

    /** The mod used to be called Keyscope: carry its config folder over once. */
    private static void migrateOldConfig() {
        java.nio.file.Path dir = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir();
        java.nio.file.Path oldDir = dir.resolve("keyscope");
        java.nio.file.Path newDir = dir.resolve(MOD_ID);
        if (!java.nio.file.Files.isDirectory(oldDir) || java.nio.file.Files.exists(newDir)) {
            return;
        }
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(oldDir)) {
            for (java.nio.file.Path p : (Iterable<java.nio.file.Path>) files::iterator) {
                java.nio.file.Path target = newDir.resolve(oldDir.relativize(p).toString());
                if (java.nio.file.Files.isDirectory(p)) {
                    java.nio.file.Files.createDirectories(target);
                } else {
                    java.nio.file.Files.copy(p, target);
                }
            }
            LOGGER.info("Copied old Keyscope settings to config/{}", MOD_ID);
        } catch (Exception e) {
            LOGGER.warn("Could not copy old Keyscope settings", e);
        }
    }

    public static KeyBinding openKey() {
        return openKey;
    }
}
