package dev.pox.poxkeyatlas.api;

import net.minecraft.client.util.InputUtil;

import java.util.List;

/**
 * Something an add-on has put on a key (e.g. a note). Shown on the atlas next to normal key bindings.
 *
 * @param key       main key
 * @param modifiers extra keys that must be held (may be empty)
 * @param name      text shown in labels and tooltips
 * @param group     short category, e.g. "Note"
 * @param color     0xRRGGBB colour used for the key and the dot in lists
 * @param remove    called when the user removes it from the key in the atlas pop-up (may be null)
 */
public record Assignment(InputUtil.Key key, List<InputUtil.Key> modifiers, String name, String group, int color,
                         Runnable remove) {
}
