package dev.pox.poxbattle.ui;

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
	private Consumer<String> listener;

	public TextBox(KScreen screen, String initial, int maxLength) {
		this.screen = screen;
		this.tf = new TextFieldWidget(Gfx.font(), 0, 0, 10, 14, Text.empty());
		this.tf.setMaxLength(maxLength);
		this.tf.setText(initial == null ? "" : initial);
		this.tf.setCursorToStart(false);
	}

	public TextBox onChange(Consumer<String> listener) {
		this.listener = listener;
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

	/** After a rebuild that keeps the typing going: the caret behind the text, so the next letter lands at the end. */
	public TextBox caretToEnd() {
		tf.setChangedListener(null);   // moving the caret is no change of the text
		tf.setCursorToEnd(false);
		tf.setChangedListener(listener);
		return this;
	}

	public void focus() {
		screen.focusText(this);
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		if (Theme.light()) {
			// the game's own field is black: in light mode the box is drawn here and only the text comes from the field
			Gfx.box(g, x, y, w, h, Theme.PANEL, tf.isFocused() ? Theme.ACCENT : Theme.PANEL_BORDER);
			tf.setDrawsBackground(false);
			tf.setEditableColor(Theme.TEXT);
			tf.setX(x + 4);
			tf.setY(y + (h - 8) / 2);
			tf.setWidth(w - 8);
			tf.setHeight(h);
		} else {
			tf.setDrawsBackground(true);
			tf.setEditableColor(0xE0E0E0);
			tf.setX(x);
			tf.setY(y);
			tf.setWidth(w);
			tf.setHeight(h);
		}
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
