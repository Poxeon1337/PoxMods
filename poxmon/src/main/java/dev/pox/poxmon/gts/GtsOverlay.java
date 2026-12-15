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
		if (hidingFor == null) {
			hudWas = mc.options.hudHidden;
			mc.options.hudHidden = true;
		}
		hidingFor = screen;
		double[] last = new double[] {-1, -1};
		boolean[] down = new boolean[1];

		ScreenEvents.beforeRender(screen).register((s, g, mx, my, delta) -> {
			s.setFocused(null); // its own text fields never take the keys
			g.enableScissor(0, 0, 0, 0); // nothing of the server's screen gets drawn
		});
		ScreenEvents.afterRender(screen).register((s, g, mx, my, delta) -> {
			g.disableScissor();
			// drag (turning the model): Fabric has no drag event, so follow the mouse while the button is down (from the click to the release)
			if (down[0] && last[0] >= 0 && (mx != last[0] || my != last[1])) win.mouseDragged(mx, my, 0, mx - last[0], my - last[1]);
			last[0] = mx;
			last[1] = my;
			g.getMatrices().push();
			g.getMatrices().translate(0, 0, 400);
			win.render(g, mx, my, delta);
			g.getMatrices().pop();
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
