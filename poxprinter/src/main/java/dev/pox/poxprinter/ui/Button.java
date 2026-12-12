package dev.pox.poxprinter.ui;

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

	// PoxUI keys (2026-11): face on an edge to the bottom right; pressed, pressed-in (active) and disabled keys sit low
	private boolean seen, lastEnabled;
	private long changedAt;
	private int breaks;
	private Fx.Cracks cracks;
	private int cracksW, cracksH;

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		boolean en = isEnabled();
		boolean hover = en && over(mx, my);
		boolean on = isOn();
		long now = System.currentTimeMillis();
		if (!seen) {
			seen = true;
			lastEnabled = en;
			// a key that cannot be used shows plain grey for a moment, then breaks
			changedAt = en ? now - 10_000 : now + 250;
			if (!en) breaks++;
		} else if (en != lastEnabled) {
			lastEnabled = en;
			changedAt = now;
			if (!en) {
				breaks++;
				Fx.crack();
				Fx.crumble(x, y + h, w);
			} else Fx.repair();
		}
		float since = Fx.motion() ? (now - changedAt) / 1000f : 10f;
		int fw = w - 1, fh = h - 2;
		boolean low = !en || on || held;
		boolean popped = now < popUntil && on, shocked = now < shockUntil && !en;
		if (popped) low = false;
		int fy = y;
		if (low) fy = y + 2;
		int wob = popped ? ((now / 70) % 2 == 0 ? 1 : -1) : 0;
		if (en && since < 0.2f && !on) fy = y + 2 - Math.min(2, (int) (since / 0.2f * 3)); // mending: rises in steps
		int fill, border, edge, text;
		if (!en) {
			boolean broken = since >= 0;
			fill = broken ? Fx.BROKEN_FACE : Fx.GREY_FACE;
			border = Fx.GREY_BORDER;
			edge = 0;
			text = broken ? Fx.BROKEN_TEXT : Theme.TEXT_MUTED;
		} else if (on) {
			fill = hover ? 0xFF22457F : Theme.SELECTED;
			border = Theme.ACCENT;
			edge = popped ? Fx.ACCENT_EDGE : 0;
			text = Theme.WHITE;
		} else if (style == Style.ACCENT) {
			fill = hover ? 0xFF4C8EF7 : Theme.ACCENT;
			border = fill;
			edge = Fx.ACCENT_EDGE;
			text = Theme.WHITE;
		} else if (style == Style.DANGER) {
			fill = hover ? 0xFFB33434 : Theme.DANGER_FILL;
			border = 0xFFC13A3A;
			edge = Fx.DANGER_EDGE;
			text = Theme.WHITE;
		} else {
			fill = hover ? Theme.ROW_HOVER : Theme.PANEL_LIGHT;
			border = hover ? 0xFF3C414A : Theme.PANEL_BORDER;
			edge = Fx.KEY_EDGE;
			text = hover ? Theme.WHITE : Theme.TEXT;
		}
		if (popped) fy = y - 2; // sprung out
		if (shocked && (now / 60) % 2 == 0) {
			fill = 0xFF3A3A1C;
			border = 0xFFF5D90B;
		}
		if (fy <= y && edge != 0) Gfx.box(g, x + 1 + wob, fy + 2, fw, fh, edge, edge);
		Gfx.box(g, x + wob, fy, fw, fh, fill, border);
		// cracks: grow in steps when the key breaks, shrink back when it mends
		float part = !en ? (since < 0 ? 0 : Math.min(1, since / 0.3f)) : (since < 0.25f ? 1 - since / 0.25f : 0);
		if (part > 0) {
			if (cracks == null || cracksW != fw - 2 || cracksH != fh - 2) {
				cracks = null;
				cracksW = fw - 2;
				cracksH = fh - 2;
			}
			if (cracks == null || cracks.seed != System.identityHashCode(this) * 31L + breaks)
				cracks = Fx.cracks(System.identityHashCode(this) * 31L + breaks, cracksW, cracksH);
			cracks.draw(g, x + 1, fy + 1, cracksW, cracksH, Math.round(part * 6) / 6f);
		}
		if (shocked) Fx.sparks(g, x, fy, fw, fh);
		int iconAcc = (on || style != Style.NORMAL) && en ? Theme.WHITE : iconAccent;
		int dim = en ? (on || style != Style.NORMAL ? 0xCCFFFFFF : Theme.TEXT_MUTED) : Theme.KEY_DISABLED | 0xFF000000;
		if (label == null && icon != null) {
			int size = Math.max(8, Math.min(15, Math.min(fw, fh) - 4));
			Gfx.icon(g, icon, x + (fw - size) / 2, fy + (fh - size) / 2, size, text, iconAcc, en ? dim : Theme.TEXT_MUTED);
		} else if (label != null) {
			int is = Math.min(LABEL_ICON, fh - 4);
			int contentW = Gfx.width(label) + (icon != null ? is + 4 : 0);
			int cx = x + Math.max(4, (fw - contentW) / 2);
			if (icon != null) {
				Gfx.icon(g, icon, cx, fy + (fh - is) / 2, is, text, iconAcc, en ? dim : Theme.TEXT_MUTED);
				cx += is + 4;
			}
			Gfx.text(g, Gfx.trim(label, fw - (cx - x) - 3), cx, fy + (fh - 8) / 2, text);
		}
	}

	// easter eggs: a pressed-in key pressed again and again pops out; a broken key clicked again and again gives a shock
	private final Fx.Burst pokes = new Fx.Burst(), zaps = new Fx.Burst();
	private long popUntil, shockUntil;

	/** Click on this key while it cannot be used (KScreen). */
	public void brokenClick() {
		if (Fx.eggs() && zaps.hit(5, 3000)) {
			shockUntil = System.currentTimeMillis() + 700;
			Fx.egg("zap");
		} else Fx.broken();
	}

	@Override
	public void pressSound() {
		if (isOn() && wasOn && Fx.eggs() && pokes.hit(6, 3000)) {
			popUntil = System.currentTimeMillis() + 1300;
			Fx.egg("popout");
		} else if (isOn() && wasOn) Fx.blocked();
		else if (style == Style.DANGER) Fx.danger();
		else Fx.press();
	}

	private boolean wasOn;

	@Override
	public boolean click(double mx, double my, int button) {
		if (button != 0 || !isEnabled()) return false;
		wasOn = isOn();
		if (action != null) action.run();
		return true;
	}

	@Override
	public boolean interactive() {
		return isEnabled();
	}
}
