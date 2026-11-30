package dev.pox.poxkeyatlas.api;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.widget.TextFieldWidget;

/** What the atlas offers to an add-on page. */
public interface PageContext {
    TextRenderer textRenderer();

    /** Registers a text field so it receives typing and focus. Render it yourself in AtlasPage.render. */
    void addField(TextFieldWidget field);

    void removeField(TextFieldWidget field);

    /** Gives keyboard focus to an element (or null to clear it). */
    void focus(Element element);

    /** Focused element, if any. */
    Element focused();

    /** Rebuilds the keyboard pages, e.g. after the add-on changed its assignments. */
    void refreshAtlas();

    /** Panel opacity chosen in the settings (0..1). */
    float panelOpacity();

    int screenWidth();

    int screenHeight();
}
