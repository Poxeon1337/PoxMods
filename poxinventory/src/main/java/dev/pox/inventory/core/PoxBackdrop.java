package dev.pox.inventory.core;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.PostEffectProcessor;
import net.minecraft.client.gui.DrawContext;

/**
 * Background of PoxUI screens and pop-ups. Free space of a screen (the parts without panels) and the space around
 * a pop-up are no longer solid: the game stays visible behind them. How it looks is one setting for all Pox mods
 *: clear, dimmed, blurred, blurred and dimmed, or solid as before.
 *
 * Screens call {@link #draw(DrawContext, int, int, float)} instead of filling the screen with the background
 * colour; modal pop-ups use {@link #popupScrim()} as their backdrop colour. Without a world (title screen) the
 * screen background is always solid.
 *
 * Added in API version 5. Call on the render thread.
 */
public final class PoxBackdrop {
	/** Background styles (stored by name). */
	public enum Mode {
		CLEAR("Clear"), DIM("Dim"), BLUR("Blur"), BLUR_DIM("Blur + dim"), SOLID("Solid");
		public final String label;
		Mode(String label) { this.label = label; }
	}

	/** Solid PoxUI background colour (BG token). */
	public static final int SOLID = 0xFF0E0F12;

	private static long lastBlurFrame = -1;
	private static boolean blurFailed;

	private PoxBackdrop() {}

	public static Mode mode() {
		return UiPrefs.backdrop;
	}

	/** True when the game can be seen behind PoxUI screens. */
	public static boolean seeThrough() {
		return UiPrefs.backdrop != Mode.SOLID && MinecraftClient.getInstance().world != null;
	}

	/** Draws the background of a full screen (call first, before the panels). */
	public static void draw(DrawContext g, int width, int height, float delta) {
		MinecraftClient mc = MinecraftClient.getInstance();
		Mode m = UiPrefs.backdrop;
		if (mc.world == null || m == Mode.SOLID) {
			g.fill(0, 0, width, height, SOLID);
			return;
		}
		if (m == Mode.BLUR || m == Mode.BLUR_DIM) blur(g, delta);
		if (m == Mode.DIM || m == Mode.BLUR_DIM) g.fill(0, 0, width, height, dimColor(UiPrefs.backdropDim));
	}

	/** Colour behind a modal pop-up (the screen under it stays visible). */
	public static int popupScrim() {
		return dimColor(UiPrefs.popupDim);
	}

	/** Dark BG colour with the given opacity in percent. */
	public static int dimColor(int percent) {
		int a = Math.max(0, Math.min(255, Math.round(percent * 2.55f)));
		return (a << 24) | (SOLID & 0x00FFFFFF);
	}

	/**
	 * Blurs what is already drawn (world and HUD), with the strength from the the shared settings, using Minecraft's own
	 * menu blur shader. Only once per frame. Falls back to dimming if the shader is not available (e.g. shader packs).
	 */
	public static void blur(DrawContext g, float delta) {
		MinecraftClient mc = MinecraftClient.getInstance();
		long frame = mc.getRenderTime();
		if (frame == lastBlurFrame) return;
		lastBlurFrame = frame;
		PostEffectProcessor p = blurFailed ? null : mc.gameRenderer.blurPostProcessor;
		if (p == null) {
			g.fill(0, 0, mc.getWindow().getScaledWidth(), mc.getWindow().getScaledHeight(), dimColor(35));
			return;
		}
		try {
			g.draw(); // flush what was drawn before (HUD), so it is blurred too
			p.setUniforms("Radius", Math.max(1, Math.min(10, UiPrefs.backdropBlur)));
			p.render(delta);
			mc.getFramebuffer().beginWrite(false);
		} catch (Throwable t) {
			blurFailed = true;
			UiPrefs.LOG.warn("poxinventory: background blur switched off: " + t);
		}
	}
}
