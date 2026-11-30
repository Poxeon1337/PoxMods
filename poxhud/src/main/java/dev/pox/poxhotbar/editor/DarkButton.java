package dev.pox.poxhotbar.editor;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Text button in the dark style. */
public final class DarkButton {
    public int x, y, w, h;
    final Supplier<String> label;
    final Runnable action;
    BooleanSupplier enabled = () -> true;
    BooleanSupplier active = () -> false;
    boolean danger;

    public DarkButton(int x, int y, int w, int h, Supplier<String> label, Runnable action) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.label = label;
        this.action = action;
    }

    public DarkButton enabledWhen(BooleanSupplier s) {
        this.enabled = s;
        return this;
    }

    public DarkButton activeWhen(BooleanSupplier s) {
        this.active = s;
        return this;
    }

    public DarkButton danger() {
        this.danger = true;
        return this;
    }

    public boolean isEnabled() {
        return enabled.getAsBoolean();
    }

    public boolean contains(double mx, double my) {
        return Ui.inside(mx, my, x, y, w, h);
    }

    public boolean click(double mx, double my) {
        if (contains(mx, my) && enabled.getAsBoolean()) {
            action.run();
            return true;
        }
        return false;
    }

    public void render(DrawContext ctx, TextRenderer tr, int mx, int my) {
        // PoxUI keys (2026-11): face on an edge to the bottom right; pressed, pressed-in and unusable keys sit low
        boolean on = enabled.getAsBoolean();
        boolean hover = on && contains(mx, my);
        boolean act = active.getAsBoolean();
        boolean low = !on || act || (hover && org.lwjgl.glfw.GLFW.glfwGetMouseButton(net.minecraft.client.MinecraftClient.getInstance()
            .getWindow().getHandle(), org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT) == org.lwjgl.glfw.GLFW.GLFW_PRESS);
        int fw = w - 1, fh = h - 2, fy = low ? y + 2 : y;
        int base = !on ? 0x1C1E22 : act ? 0x1B3A6F : danger && hover ? Theme.darken(Theme.DANGER, 0.35f) : hover ? Theme.ROW_HOVER : Theme.PANEL_LIGHT;
        int border = !on ? 0x26292E : act ? Theme.ACCENT : Theme.PANEL_BORDER;
        if (!low) Ui.cutRect(ctx, x + 1, y + 2, fw, fh, Theme.opaque(danger ? 0x651C1C : 0x24272D));
        Ui.cutRect(ctx, x, fy, fw, fh, Theme.opaque(border));
        Ui.rect(ctx, x + 1, fy + 1, fw - 2, fh - 2, Theme.opaque(base));
        int color = !on ? Theme.TEXT_MUTED : act || hover ? 0xFFFFFF : Theme.TEXT;
        String text = Ui.trim(tr, label.get(), fw - 6);
        ctx.drawText(tr, text, x + (fw - tr.getWidth(text)) / 2, fy + (fh - 8) / 2, Theme.opaque(color), false);
    }
}
