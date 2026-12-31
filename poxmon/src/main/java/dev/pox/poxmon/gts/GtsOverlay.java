package dev.pox.poxmon.gts;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.cobble.Gts;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.glfw.GLFW;

/**
 * PoxMon's GTS look drawn over the server's own GTS screen (owner 2026-12-15: "drübermalen"). The server's screen stays
 * open and keeps talking to the server (its states, sessions, its own close); PoxMon only paints: everything the server
 * screen draws is clipped away (an empty scissor around its render), {@link GtsWindow} is drawn on top and gets all
 * clicks, scrolls and keys. Typed characters come from the key presses (letters, digits, "." "," for prices and search).
 */
public final class GtsOverlay {
	private GtsOverlay() {}

	private static boolean hudWas;
	private static Screen hidingFor;

	/** AFTER_INIT of any screen (also on resize): attach to the server's GTS screen. */
	public static void attach(MinecraftClient mc, Screen screen, int w, int h) {
		if (!Config.get().glassGts || !Gts.isGtsScreen(screen)) return;
		GtsWindow win = GtsWindow.forHost(screen);
		win.init(mc, w, h);
		dev.pox.poxmon.PoxMon.LOG.info("PoxMon GTS: drawing over the server's window ({})", screen.getClass().getName());
		Gts.diag();
		if (hidingFor == null) {
			hudWas = mc.options.hudHidden;
			mc.options.hudHidden = true;
		}
		hidingFor = screen;
		double[] last = new double[] {-1, -1};
		boolean[] down = new boolean[1];

		ScreenEvents.beforeRender(screen).register((s, g, mx, my, delta) -> {
			s.setFocused(null); // its own text fields never take the keys
			benchT0 = System.nanoTime();
			if (skips(s)) return; // 1.32.2: it does not draw at all (ScreenRenderMixin), nothing to take away again
			g.draw();
			snapshot(mc); // the world as it is before the server's screen paints anything
		});
		ScreenEvents.afterRender(screen).register((s, g, mx, my, delta) -> {
			g.draw();
			long t1 = System.nanoTime();
			if (!skips(s)) restore(mc); // everything the server's screen painted (also its tooltips and models) is gone again
			else com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, MinecraftClient.IS_SYSTEM_MAC);
			// drag (turning the model): Fabric has no drag event, so follow the mouse while the button is down (from the click to the release)
			if (down[0] && last[0] >= 0 && (mx != last[0] || my != last[1])) win.mouseDragged(mx, my, 0, mx - last[0], my - last[1]);
			last[0] = mx;
			last[1] = my;
			g.getMatrices().push();
			g.getMatrices().translate(0, 0, 400);
			win.render(g, mx, my, delta);
			g.getMatrices().pop();
			g.draw();
			long t2 = System.nanoTime();
			benchServerNs += t1 - benchT0;
			benchOursNs += t2 - t1;
			benchFrames++;
		});
		ScreenEvents.afterTick(screen).register(s -> win.tick());
		ScreenMouseEvents.allowMouseClick(screen).register((s, mx, my, b) -> {
			win.mouseClicked(mx, my, b);
			if (b == 0) {
				down[0] = true;
				last[0] = mx;
				last[1] = my;
			}
			return false;
		});
		ScreenMouseEvents.allowMouseRelease(screen).register((s, mx, my, b) -> {
			if (b == 0) down[0] = false;
			win.mouseReleased(mx, my, b);
			return false;
		});
		ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, h2, v) -> {
			win.mouseScrolled(mx, my, h2, v);
			return false;
		});
		ScreenKeyboardEvents.allowKeyPress(screen).register((s, key, scan, mods) -> {
			char c = win.isTyping() ? typed(key, scan, mods) : 0;
			if (c != 0) win.charTyped(c, mods);
			else win.keyPressed(key, scan, mods);
			return false; // the server's screen sees no keys (Esc is handled by PoxMon's window: it closes the server's screen)
		});
		ScreenKeyboardEvents.allowKeyRelease(screen).register((s, key, scan, mods) -> false);
		ScreenEvents.remove(screen).register(s -> {
			if (hidingFor == s) {
				hidingFor = null;
				// a new server screen (next state) attaches again in the same frame; only restore when none follows
				MinecraftClient.getInstance().execute(() -> {
					if (hidingFor == null) MinecraftClient.getInstance().options.hudHidden = hudWas;
				});
			}
		});
	}

	/** Test bench only: skip the server's screen even when the setting says otherwise (null: as set). */
	public static Boolean benchSkip;

	/** Does the server's GTS screen under PoxMon's window skip its own drawing (1.32.2)? */
	public static boolean skips(Screen s) {
		return s != null && s == hidingFor && (benchSkip != null ? benchSkip : !Config.get().gtsServerDraws);
	}

	/** Test bench only: time per frame (the server's screen with putting the world back, PoxMon's window). */
	private static long benchT0, benchServerNs, benchOursNs, benchFrames;

	public static void benchReset() {
		benchServerNs = benchOursNs = benchFrames = 0;
	}

	public static String benchTimes() {
		double f = Math.max(1, benchFrames);
		return String.format(java.util.Locale.ROOT, "%d frames, server screen %.2f ms, PoxMon window %.2f ms per frame, fps %d", benchFrames,
			benchServerNs / f / 1e6, benchOursNs / f / 1e6, MinecraftClient.getInstance().getCurrentFps());
	}

	private static net.minecraft.client.gl.SimpleFramebuffer snap;
	private static boolean haveSnap;

	static void snapshot(MinecraftClient mc) {
		haveSnap = false;
		try {
			net.minecraft.client.gl.Framebuffer main = mc.getFramebuffer();
			int w = main.textureWidth, h = main.textureHeight;
			if (snap == null) snap = new net.minecraft.client.gl.SimpleFramebuffer(w, h, false, MinecraftClient.IS_SYSTEM_MAC);
			else if (snap.textureWidth != w || snap.textureHeight != h) snap.resize(w, h, MinecraftClient.IS_SYSTEM_MAC);
			blit(main.fbo, snap.fbo, w, h);
			main.beginWrite(false);
			haveSnap = true;
		} catch (Throwable t) {
			dev.pox.poxmon.PoxMon.LOG.warn("PoxMon GTS: snapshot failed: {}", t.toString());
		}
	}

	static void restore(MinecraftClient mc) {
		if (!haveSnap) return;
		net.minecraft.client.gl.Framebuffer main = mc.getFramebuffer();
		blit(snap.fbo, main.fbo, main.textureWidth, main.textureHeight);
		main.beginWrite(false);
		com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, MinecraftClient.IS_SYSTEM_MAC);
	}

	static void blit(int from, int to, int w, int h) {
		com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, from);
		com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER, to);
		com.mojang.blaze3d.platform.GlStateManager._glBlitFrameBuffer(0, 0, w, h, 0, 0, w, h, org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT,
			org.lwjgl.opengl.GL11.GL_NEAREST);
		com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_FRAMEBUFFER, 0);
	}

	/** The character a key press types (keyboard layout aware), 0 for none. */
	static char typed(int key, int scan, int mods) {
		if (key == GLFW.GLFW_KEY_SPACE) return ' ';
		if ((mods & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SUPER)) != 0) return 0;
		String n = GLFW.glfwGetKeyName(key, scan);
		char c;
		if (n != null && n.length() == 1) c = n.charAt(0);
		else if (key >= GLFW.GLFW_KEY_A && key <= GLFW.GLFW_KEY_Z) c = (char) ('a' + key - GLFW.GLFW_KEY_A);
		else if (key >= GLFW.GLFW_KEY_0 && key <= GLFW.GLFW_KEY_9) c = (char) ('0' + key - GLFW.GLFW_KEY_0);
		else if (key >= GLFW.GLFW_KEY_KP_0 && key <= GLFW.GLFW_KEY_KP_9) c = (char) ('0' + key - GLFW.GLFW_KEY_KP_0);
		else if (key == GLFW.GLFW_KEY_PERIOD || key == GLFW.GLFW_KEY_KP_DECIMAL) c = '.';
		else if (key == GLFW.GLFW_KEY_COMMA) c = ',';
		else if (key == GLFW.GLFW_KEY_MINUS) c = '-';
		else return 0;
		if ((mods & GLFW.GLFW_MOD_SHIFT) != 0) c = Character.toUpperCase(c);
		return c;
	}
}
