package dev.pox.poxkeyatlas.api;

import net.minecraft.client.gui.DrawContext;

/**
 * An extra page in the atlas, added by an add-on. The page gets a rectangle below the toolbar
 * and receives input while it is shown.
 */
public interface AtlasPage {
    /** Title shown in the toolbar, e.g. "Notes". */
    String title();

    /** Called whenever the page is shown or the screen is resized. Widgets must be (re)created here. */
    void init(PageContext ctx, int x, int y, int width, int height);

    void render(DrawContext ctx, int mouseX, int mouseY, float delta);

    default boolean mouseClicked(double mouseX, double mouseY, int button) {
        return false;
    }

    default boolean mouseReleased(double mouseX, double mouseY, int button) {
        return false;
    }

    default boolean mouseDragged(double mouseX, double mouseY, int button) {
        return false;
    }

    default boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        return false;
    }

    default boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return false;
    }

    default boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        return false;
    }

    default boolean charTyped(char chr, int modifiers) {
        return false;
    }

    /** True while the page wants Escape for itself (e.g. to cancel a key capture). */
    default boolean capturesEscape() {
        return false;
    }

    /** Called when the page is hidden or the atlas closes. */
    default void hide() {
    }
}
