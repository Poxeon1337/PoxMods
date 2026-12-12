package dev.pox.poxprinter.ui;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.function.Consumer;

/** Wraps the vanilla text field so it fits into the component system. */
public class TextBox extends Comp {
	public final TextFieldWidget tf;
	private final KScreen screen;
	public Runnable onEnter;
	/** Runs when the box loses the focus (click elsewhere, Tab, Esc, another box). */
	public Runnable onBlur;
	public String placeholder;

	public TextBox(KScreen screen, String initial, int maxLength) {
		this.screen = screen;
		this.tf = new TextFieldWidget(Gfx.font(), 0, 0, 10, 14, Text.empty());
		this.tf.setMaxLength(maxLength);
		this.tf.setText(initial == null ? "" : initial);
		this.tf.setCursorToStart(false);
		this.tf.setDrawsBackground(false); // PoxUI draws a sunken field around it
	}

	public TextBox onChange(Consumer<String> listener) {
		tf.setChangedListener(listener);
		return this;
	}

	public TextBox placeholder(String p) {
		this.placeholder = p;
		return this;
	}

	public String text() {
		return tf.getText();
	}

	public void setText(String s) {
		tf.setText(s == null ? "" : s);
	}

	public void focus() {
		screen.focusText(this);
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		Fx.sunken(g, x, y, w, h, Theme.INPUT_BG, tf.isFocused() ? Theme.ACCENT_LIGHT : Theme.PANEL_BORDER);
		tf.setX(x + 4);
		tf.setY(y + (h - 8) / 2);
		tf.setWidth(w - 8);
		tf.setHeight(Math.max(8, h - 2));
		tf.render(g, mx, my, delta);
		if (placeholder != null && tf.getText().isEmpty() && !tf.isFocused()) {
			Gfx.text(g, Gfx.trim(placeholder, w - 8), x + 4, y + (h - 8) / 2, Theme.TEXT_MUTED);
		}
	}

	@Override
	public boolean click(double mx, double my, int button) {
		screen.focusText(this);
		tf.mouseClicked(mx, my, button);
		return true;
	}
}
