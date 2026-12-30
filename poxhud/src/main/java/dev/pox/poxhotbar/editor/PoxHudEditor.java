package dev.pox.poxhotbar.editor;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import dev.pox.poxhotbar.core.PoxHud;

/**
 * Makes "Move HUD" the HUD editor of all Pox mods: parts they draw through the shared {@link PoxHud} become own
 * elements here (grouped by mod), and their "Move HUD" buttons open this editor.
 */
public final class PoxHudEditor implements PoxHud.Editor {
    private PoxHudEditor() {
    }

    public static void install() {
        if (!EditorGuard.ON) return; // an older PoxKeyAtlas still brings its own editor
        PoxHud.setEditor(new PoxHudEditor());
    }

    @Override
    public boolean isOpen() {
        return MinecraftClient.getInstance().currentScreen instanceof HudEditorScreen;
    }

    @Override
    public float[] area(String id) {
        var w = MinecraftClient.getInstance().getWindow();
        return HudSlots.area(id, w.getScaledWidth(), w.getScaledHeight());
    }

    @Override
    public void draw(DrawContext ctx, String id, String name, Runnable body) {
        // "minecraft:<part>" (e.g. minecraft:hotbar) follows that vanilla element instead of becoming an own one,
        // so overlays on top of it (PoxInventory's lock markers) move and scale together with it
        if (id.startsWith("minecraft:")) {
            HudSlots.Element vanilla = HudSlots.element(id.substring("minecraft:".length()));
            if (vanilla != null && vanilla.vanilla) {
                HudSlots.wrap(ctx, vanilla.id, body);
                return;
            }
        }
        HudSlots.wrap(ctx, HudSlots.registerPart(id, name), body);
    }

    @Override
    public void open(Screen parent) {
        MinecraftClient.getInstance().setScreen(new HudEditorScreen(parent));
    }
}
