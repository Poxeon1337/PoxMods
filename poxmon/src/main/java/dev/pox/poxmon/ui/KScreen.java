package dev.pox.poxmon.ui;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Base screen for all PoxUI screens. Draws the Keyscope background, dispatches input to
 * the component tree, manages popups, tooltips, text field focus and UI sounds.
 */
public abstract class KScreen extends Screen {
	protected final Container root = new Container();
	protected final List<Popup> popups = new ArrayList<>();
	private Comp dragging;
	private Container dragOwner;
	private TextBox focusedText;
	private Comp lastHover;
	private long hoverSince;

	protected KScreen(String title) {
		super(Text.literal(title));
	}

	@Override
	protected void init() {
		root.clear();
		root.bounds(0, 0, width, height);
		focusedText = null;
		dragging = null;
		Fx.screenOpened(this);
		build();
		for (Popup p : new ArrayList<>(popups)) p.layout(width, height);
	}

	/** Creates the components. Called on open and on every resize. */
	protected abstract void build();

	/** Re-runs {@link #build()} (e.g. after a setting changed). */
	public void rebuild() {
		init();
	}

	@Override
	public void renderBackground(DrawContext g, int mouseX, int mouseY, float delta) {
		// The PoxUI screens draw their own opaque background (no blur).
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		drawBackdrop(g, delta);
		boolean blocked = !popups.isEmpty();
		int rmx = blocked ? -10000 : mx, rmy = blocked ? -10000 : my;
		renderContent(g, rmx, rmy, delta);
		root.render(g, rmx, rmy, delta);
		renderOverlay(g, rmx, rmy, delta);

		// 3D models (Pokemon in the PC, GTS cards ...) reach far towards the camera: without a fresh depth buffer they
		// poke through popups
		if (!popups.isEmpty()) {
			g.draw();
			com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, net.minecraft.client.MinecraftClient.IS_SYSTEM_MAC);
		}
		for (int i = 0; i < popups.size(); i++) {
			Popup p = popups.get(i);
			boolean top = i == popups.size() - 1;
			g.getMatrices().push();
			g.getMatrices().translate(0, 0, 200 + i * 40);
			p.render(g, top ? mx : -10000, top ? my : -10000, delta);
			g.getMatrices().pop();
		}

		// hover sound + tooltip
		Comp hover = popups.isEmpty() ? root.hovered(mx, my) : popups.get(popups.size() - 1).hovered(mx, my);
		if (hover != lastHover) {
			lastHover = hover;
			hoverSince = System.currentTimeMillis();
			if (hover != null && hover.interactive() && hover.enabled && dragging == null) hoverSound();
		}
		if (hover != null && UiSettings.tooltips && dragging == null && System.currentTimeMillis() - hoverSince > 450) {
			String tip = hover.tooltipAt(mx, my);
			if (tip != null) {
				g.getMatrices().push();
				g.getMatrices().translate(0, 0, 500);
				float appear = UiSettings.animations ? (System.currentTimeMillis() - hoverSince - 450) / 120f : 1f;
				Gfx.tooltip(g, tip, mx, my, width, height, appear);
				g.getMatrices().pop();
			}
		}
		g.getMatrices().push();
		g.getMatrices().translate(0, 0, 600);
		Fx.drawOverlay(g, width, height);
		g.getMatrices().pop();
	}

	/** The screen background: the shared backdrop. A screen that lets the world show through draws its own. */
	protected void drawBackdrop(DrawContext g, float delta) {
		dev.pox.poxmon.core.PoxBackdrop.draw(g, width, height, delta);
	}

	/** Drawn before the components (e.g. viewports). */
	protected void renderContent(DrawContext g, int mx, int my, float delta) {}

	/** Drawn after the components, below popups. */
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {}

	// ------------------------------------------------------------------ popups

	public void openPopup(Popup p) {
		p.screen = this;
		p.layout(width, height);
		popups.add(p);
		dragging = null;
	}

	public void closePopup(Popup p) {
		if (focusedText != null && p.children.contains(focusedText)) unfocusText();
		popups.remove(p);
		if (p.onClosed != null) p.onClosed.run();
	}

	public boolean hasPopup() {
		return !popups.isEmpty();
	}

	public void closeAllPopups() {
		for (Popup p : new ArrayList<>(popups)) closePopup(p);
	}

	// ------------------------------------------------------------------ text focus

	public void focusText(TextBox box) {
		if (focusedText != null && focusedText != box) {
			focusedText.tf.setFocused(false);
			if (focusedText.onBlur != null) focusedText.onBlur.run();
		}
		focusedText = box;
		if (box != null) box.tf.setFocused(true);
	}

	public void unfocusText() {
		TextBox was = focusedText;
		if (focusedText != null) focusedText.tf.setFocused(false);
		focusedText = null;
		if (was != null && was.onBlur != null) was.onBlur.run();
	}

	public boolean isTyping() {
		return focusedText != null;
	}

	// ------------------------------------------------------------------ input

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		Container target = root;
		if (!popups.isEmpty()) {
			Popup top = popups.get(popups.size() - 1);
			if (!top.over(mx, my)) {
				if (top.closeOnOutside) closePopup(top);
				unfocusText();
				return true;
			}
			target = top;
		}
		Comp hit = target.clickChild(mx, my, button);
		if (!(hit instanceof TextBox)) unfocusText();
		if (hit != null) {
			dragging = hit;
			dragOwner = target;
			if (button == 0) hit.held = true;
			if (hit.interactive() && button == 0 && UiSettings.sounds) hit.pressSound();
			return true;
		}
		if (button == 0 && target.hovered(mx, my) instanceof Button b && !b.isEnabled()) b.brokenClick();
		if (target == root) return onEmptyClick(mx, my, button);
		return true;
	}

	/** Click that no component used. */
	protected boolean onEmptyClick(double mx, double my, int button) {
		return false;
	}

	@Override
	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		if (dragging != null) {
			dragging.drag(mx, my, button, dx, dy);
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		if (dragging != null) {
			Comp d = dragging;
			dragging = null;
			if (d.held) {
				d.held = false;
				if (d instanceof Button) Fx.release();
			}
			d.release(mx, my, button);
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
		if (!popups.isEmpty()) {
			popups.get(popups.size() - 1).scroll(mx, my, vertical);
			return true;
		}
		return root.scroll(mx, my, vertical);
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (focusedText != null) {
			if (key == GLFW.GLFW_KEY_ESCAPE) {
				unfocusText();
				return true;
			}
			if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
				TextBox box = focusedText;
				if (box.onEnter != null) box.onEnter.run();
				else unfocusText();
				return true;
			}
			if (key == GLFW.GLFW_KEY_TAB) {
				unfocusText();
				return true;
			}
			focusedText.tf.keyPressed(key, scan, mods);
			return true;
		}
		if (!popups.isEmpty()) {
			Popup top = popups.get(popups.size() - 1);
			if (key == GLFW.GLFW_KEY_ESCAPE) {
				closePopup(top);
				return true;
			}
			if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && top.onEnter != null) {
				top.onEnter.run();
				return true;
			}
			top.key(key, scan, mods);
			return true;
		}
		if (onKey(key, scan, mods)) return true;
		if (key == GLFW.GLFW_KEY_ESCAPE) {
			onEscape();
			return true;
		}
		return root.key(key, scan, mods);
	}

	@Override
	public boolean charTyped(char chr, int mods) {
		if (focusedText != null) {
			focusedText.tf.charTyped(chr, mods);
			return true;
		}
		return false;
	}

	/** Screen specific shortcuts. Not called while typing or while a popup is open. */
	protected boolean onKey(int key, int scan, int mods) {
		return false;
	}

	protected void onEscape() {
		close();
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}

	// ------------------------------------------------------------------ sounds

	private static final SoundEvent CLICK = SoundEvent.of(Identifier.of("minecraft", "ui.button.click"));

	public static void clickSound() {
		Fx.press();
	}

	public static void hoverSound() {
		Fx.hover();
	}
}
