package dev.pox.poxkeyatlas.ui;

import net.minecraft.client.gui.DrawContext;

import java.util.function.BooleanSupplier;

/** Square icon button in the dark style. */
public final class IconButton {
    public int x, y;
    public final int size;
    final String[] icon;
    final String tooltip;
    final BooleanSupplier active;
    final BooleanSupplier enabled;
    final Runnable action;

    public IconButton(int x, int y, int size, String[] icon, String tooltip, BooleanSupplier active,
                      BooleanSupplier enabled, Runnable action) {
        this.x = x;
        this.y = y;
        this.size = size;
        this.icon = icon;
        this.tooltip = tooltip;
        this.active = active;
        this.enabled = enabled;
        this.action = action;
    }

    public boolean contains(double mx, double my) {
        return Ui.inside(mx, my, x, y, size, size);
    }

    public boolean isEnabled() {
        return enabled.getAsBoolean();
    }

    public boolean click(double mx, double my) {
        if (contains(mx, my) && isEnabled()) {
            action.run();
            return true;
        }
        return false;
    }

    public void render(DrawContext ctx, int mx, int my, float opacity) {
        boolean on = isEnabled();
        boolean hover = on && contains(mx, my);
        boolean act = active.getAsBoolean();
        Ui.cutRect(ctx, x, y, size, size, Theme.argb(Math.max(0.85f, opacity), act ? Theme.darken(Theme.ACCENT, 0.3f) : Theme.PANEL_BORDER));
        Ui.rect(ctx, x + 1, y + 1, size - 2, size - 2, Theme.argb(opacity, hover ? Theme.ROW_HOVER : Theme.PANEL));
        int color = !on ? Theme.darken(Theme.TEXT_MUTED, 0.4f) : act ? Theme.ACCENT_LIGHT : hover ? 0xFFFFFF : Theme.TEXT_DIM;
        Icons.drawCentered(ctx, icon, x + size / 2, y + size / 2, Theme.opaque(color));
    }
}
