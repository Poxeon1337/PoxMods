package dev.pox.poxhotbar.skin;

import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteContents;
import net.minecraft.util.Identifier;

/**
 * A GUI sprite whose picture lives in its own texture (the repainted copy). It keeps the original
 * {@link SpriteContents} (size and nine-slice / tile metadata), so Minecraft draws it exactly like the original;
 * the UVs cover the whole repainted texture.
 */
public final class SkinSprite extends Sprite {
	public SkinSprite(Identifier texture, SpriteContents contents, int w, int h) {
		super(texture, contents, w, h, 0, 0);
	}
}
