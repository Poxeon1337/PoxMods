package dev.pox.poxbattle.ui;

import net.minecraft.client.gui.DrawContext;

import java.util.function.BooleanSupplier;

/** Keyscope button: Normal / Hover / Active (accent) / Danger / Disabled. */
public class Button extends Comp {
	public enum Style { NORMAL, ACCENT, DANGER }

	public String label;
	public Icon icon;
	public Style style = Style.NORMAL;
	public Runnable action;
	/** If set and true, the button is drawn in the "active" accent state (used for tool and toggle buttons). */
	public BooleanSupplier active;
	public BooleanSupplier enabledIf;
	public int iconAccent = Theme.ACCENT;

	/** Icon size next to a text label. */
	public static final int LABEL_ICON = 11;

	public Button(String label, Runnable action) {
		this.label = label;
		this.action = action;
	}

	public Button(Icon icon, Runnable action) {
		this.icon = icon;
		this.action = action;
	}

	/** Own colour (0 = none), e.g. a Pokemon type: the button is tinted with it, and filled with it while on. */
	public int tint;

	public Button tint(int color) { tint = color; return this; }

	public Button style(Style s) {
		this.style = s;
		return this;
	}

	public Button activeWhen(BooleanSupplier s) {
		this.active = s;
		return this;
	}

	public Button enabledWhen(BooleanSupplier s) {
		this.enabledIf = s;
		return this;
	}

	public Button withIcon(Icon i) {
		this.icon = i;
		return this;
	}

	public boolean isOn() {
		return active != null && active.getAsBoolean();
	}

	public boolean isEnabled() {
		return enabled && (enabledIf == null || enabledIf.getAsBoolean());
	}

	/** Width that fits the label. */
	public int preferredWidth() {
		int w = 12;
		if (label != null) w += Gfx.width(label);
		if (icon != null) w += label == null ? Icon.SIZE : LABEL_ICON + 4;
		return w;
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		boolean en = isEnabled();
		boolean hover = en && over(mx, my);
		boolean on = isOn();
		int fill, border, text;
		if (!en) {
			fill = Theme.KEY_DISABLED;
			border = Theme.PANEL_BORDER;
			text = Theme.TEXT_MUTED;
		} else if (on || style == Style.ACCENT) {
			fill = hover ? Theme.ACCENT_HOVER : Theme.ACCENT;
			border = hover && !Theme.light() ? Theme.ACCENT_LIGHT : Theme.ACCENT;
			text = Theme.ON_COLOR;
		} else if (style == Style.DANGER) {
			fill = hover ? 0xFFB33434 : Theme.DANGER_FILL;
			border = Theme.DANGER;
			text = Theme.ON_COLOR;
		} else {
			fill = hover ? Theme.ROW_HOVER : Theme.PANEL_LIGHT;
			border = hover ? Theme.BORDER_HOVER : Theme.PANEL_BORDER;
			text = hover ? Theme.WHITE : Theme.TEXT;
		}
		if (en && tint != 0 && style == Style.NORMAL) {
			// a colour of its own (a Pokemon type): tinted while off, the full colour while on
			if (on) {
				fill = hover ? Col.lerp(tint, 0xFFFFFFFF, 0.15f) : tint;
				border = Theme.WHITE;
				int lum = ((tint >> 16 & 255) * 299 + (tint >> 8 & 255) * 587 + (tint & 255) * 114) / 1000;
				text = lum > 150 ? 0xFF101114 : 0xFFFFFFFF;
			} else {
				fill = Col.lerp(Theme.PANEL_LIGHT, tint, hover ? 0.6f : 0.45f);
				border = Col.lerp(Theme.PANEL_BORDER, tint, hover ? 1f : 0.8f);
				text = Theme.WHITE;
			}
		}
		Gfx.box(g, x, y, w, h, fill, border);
		int iconAcc = (on || style != Style.NORMAL) && en ? Theme.ON_COLOR : iconAccent;
		int dim = en ? (on || style != Style.NORMAL ? 0xCCFFFFFF : Theme.TEXT_MUTED) : Theme.KEY_DISABLED | 0xFF000000;
		if (label == null && icon != null) {
			int size = Math.max(8, Math.min(15, Math.min(w, h) - 5));
			Gfx.icon(g, icon, x + (w - size) / 2, y + (h - size) / 2, size, text, iconAcc, en ? dim : Theme.TEXT_MUTED);
		} else if (label != null) {
			int is = Math.min(LABEL_ICON, h - 4);
			int contentW = Gfx.width(label) + (icon != null ? is + 4 : 0);
			int cx = x + Math.max(4, (w - contentW) / 2);
			if (icon != null) {
				Gfx.icon(g, icon, cx, y + (h - is) / 2, is, text, iconAcc, en ? dim : Theme.TEXT_MUTED);
				cx += is + 4;
			}
			Gfx.text(g, Gfx.trim(label, w - (cx - x) - 3), cx, y + (h - 8) / 2, text);
		}
	}

	@Override
	public boolean click(double mx, double my, int button) {
		if (button != 0 || !isEnabled()) return false;
		if (action != null) action.run();
		return true;
	}

	@Override
	public boolean interactive() {
		return isEnabled();
	}
}
