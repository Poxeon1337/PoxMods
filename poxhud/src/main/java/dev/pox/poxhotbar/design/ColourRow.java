package dev.pox.poxhotbar.design;

import dev.pox.poxhotbar.ui.Button;
import dev.pox.poxhotbar.ui.Col;
import dev.pox.poxhotbar.ui.Comp;
import dev.pox.poxhotbar.ui.Gfx;
import dev.pox.poxhotbar.ui.KScreen;
import dev.pox.poxhotbar.ui.Popup;
import dev.pox.poxhotbar.ui.Slider;
import dev.pox.poxhotbar.ui.TextBox;
import dev.pox.poxhotbar.ui.Theme;
import net.minecraft.client.gui.DrawContext;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/** A colour setting: label, swatch and hex; a click opens the colour window (hue, saturation, brightness, alpha). */
public class ColourRow extends Comp {
	final String label;
	final IntSupplier get;
	final IntConsumer set;
	final KScreen screen;

	public ColourRow(KScreen screen, String label, IntSupplier get, IntConsumer set) {
		this.screen = screen;
		this.label = label;
		this.get = get;
		this.set = set;
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		boolean hover = over(mx, my);
		if (hover) Gfx.fill(g, x, y, w, h, Theme.ROW_HOVER);
		int c = get.getAsInt();
		Gfx.text(g, Gfx.trim(label, w - 70), x + 4, y + (h - 8) / 2, hover ? Theme.WHITE : Theme.TEXT);
		String hex = hex(c);
		int bx = x + w - 2 - 58;
		Gfx.box(g, bx, y + (h - 14) / 2, 58, 14, Theme.INPUT_BG, hover ? Theme.ACCENT : Theme.PANEL_BORDER);
		Gfx.swatch(g, bx + 2, y + (h - 14) / 2 + 2, 10, 10, c);
		Gfx.text(g, hex.substring(0, Math.min(7, hex.length())), bx + 15, y + (h - 8) / 2, Theme.TEXT_DIM);
	}

	@Override
	public boolean click(double mx, double my, int button) {
		if (button != 0) return false;
		Window win = new Window(screen, label, get, set);
		win.anchorY = y;
		screen.openPopup(win);
		return true;
	}

	@Override
	public boolean interactive() {
		return true;
	}

	static String hex(int argb) {
		String s = String.format("%06X", argb & 0xFFFFFF);
		int a = Col.a(argb);
		return "#" + s + (a == 255 ? "" : String.format("%02X", a));
	}

	static final int[] PRESETS = {0xFFFFFFFF, 0xFFE6E8EB, 0xFF6B717B, 0xFF17191D, 0xFF000000, 0xFF3B82F6, 0xFF2DE2E6, 0xFF34D399,
		0xFF8BC34A, 0xFFF2C230, 0xFFF59E0B, 0xFFFF7A2F, 0xFFEF4444, 0xFFE0284F, 0xFFFF4FD8, 0xFF8C7BE0, 0xFFA88BFF, 0xFFC99A5B};

	/** The colour window. */
	static class Window extends Popup {
		final IntSupplier get;
		final IntConsumer set;
		final KScreen screen;
		float hue, sat, val;
		int alpha;
		TextBox hexBox;
		/** Y of the colour row: the window opens at the left, level with it, and does not cover the preview. */
		int anchorY = -1;

		Window(KScreen screen, String label, IntSupplier get, IntConsumer set) {
			super(label);
			this.screen = screen;
			this.get = get;
			this.set = set;
			closeOnOutside = true;
			modal = false; // no dark veil: the preview and the HUD behind show each change at once
			read(get.getAsInt());
		}

		void read(int c) {
			float[] hsv = java.awt.Color.RGBtoHSB((c >> 16) & 255, (c >> 8) & 255, c & 255, null);
			hue = hsv[0] * 360;
			sat = hsv[1] * 100;
			val = hsv[2] * 100;
			alpha = Col.a(c);
		}

		int colour() {
			int rgb = java.awt.Color.HSBtoRGB(hue / 360f, sat / 100f, val / 100f) & 0xFFFFFF;
			return (alpha << 24) | rgb;
		}

		void apply() {
			set.accept(colour());
			if (hexBox != null && !screen.isTyping()) hexBox.setText(hex(colour()));
		}

		@Override
		protected void build(int sw, int sh) {
			int w = 200;
			int wh = 22 + 4 * 20 + 22 + 2 * 14 + 30;
			center(sw, sh, w, wh);
			if (anchorY >= 0) bounds(6, Math.max(26, Math.min(sh - wh - 6, anchorY - 30)), w, wh);
			int cy = contentY() + 2;
			Slider sh1 = add(new Slider("Hue", 0, 360, 1, () -> hue, v -> { hue = (float) v; apply(); }).fmt(v -> (int) Math.round(v) + "°"));
			sh1.bounds(x + 8, cy, w - 16, 16);
			add(new Slider("Saturation", 0, 100, 1, () -> sat, v -> { sat = (float) v; apply(); }).fmt(v -> (int) Math.round(v) + "%")).bounds(x + 8, cy + 20, w - 16, 16);
			add(new Slider("Brightness", 0, 100, 1, () -> val, v -> { val = (float) v; apply(); }).fmt(v -> (int) Math.round(v) + "%")).bounds(x + 8, cy + 40, w - 16, 16);
			add(new Slider("Opacity", 0, 255, 1, () -> alpha, v -> { alpha = (int) Math.round(v); apply(); }).fmt(v -> Math.round(v * 100 / 255) + "%")).bounds(x + 8, cy + 60, w - 16, 16);
			hexBox = add(new TextBox(screen, hex(colour()), 9));
			hexBox.bounds(x + 8, cy + 82, 80, 16);
			hexBox.onChange(t -> {
				Integer c = parse(t);
				if (c != null) {
					read(c);
					set.accept(c);
				}
			});
			int py = cy + 104;
			int n = PRESETS.length, per = 9, cell = (w - 16) / per;
			for (int i = 0; i < n; i++) {
				int c = PRESETS[i];
				add(new Swatch(c, () -> {
					read(c | 0xFF000000);
					alpha = Col.a(get.getAsInt());
					apply();
				})).bounds(x + 8 + (i % per) * cell, py + (i / per) * 14, cell - 2, 12);
			}
			add(new Button("Done", this::close).style(Button.Style.ACCENT)).bounds(x + w - 8 - 54, y + h - 24, 54, 18);
		}
	}

	static Integer parse(String t) {
		String s = t.trim().replace("#", "");
		try {
			if (s.length() == 6) return 0xFF000000 | Integer.parseInt(s, 16);
			if (s.length() == 8) {
				long v = Long.parseLong(s, 16);
				int rgb = (int) (v >> 8) & 0xFFFFFF, a = (int) (v & 255);
				return (a << 24) | rgb;
			}
		} catch (NumberFormatException ignored) {
		}
		return null;
	}

	static class Swatch extends Comp {
		final int c;
		final Runnable action;

		Swatch(int c, Runnable action) {
			this.c = c;
			this.action = action;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.fill(g, x, y, w, h, c);
			Gfx.outline(g, x, y, w, h, over(mx, my) ? Theme.WHITE : Theme.PANEL_BORDER);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			action.run();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}
}
