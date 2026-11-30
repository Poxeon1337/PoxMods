package dev.poxshapes;

import dev.poxshapes.shape.ParamSpec;
import dev.poxshapes.shape.Shape;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.math.Direction;
import org.lwjgl.glfw.GLFW;

/**
 * Changing the selected shape without opening the menu: hold the "adjust" key (Left Alt), then the mouse wheel
 * changes its size (Shift: the second size, e.g. the height), the arrow keys move it relative to where you look and
 * Page Up / Down move it up and down. Every change can be undone like any other (Ctrl+Z in the menu).
 */
public final class Adjust {
    private Adjust() {}

    private static final int[] ARROWS = {GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT};
    private static final long[] downSince = new long[4];
    private static final long[] lastRepeat = new long[4];
    private static String lastLabel = "";
    private static long labelUntil;

    public static boolean held(MinecraftClient mc) {
        return mc.currentScreen == null && mc.world != null && PoxShapes.ADJUST != null && !PoxShapes.ADJUST.isUnbound()
                && PoxShapes.ADJUST.isPressed() && ShapeManager.selected() != null;
    }

    /** What the wheel changes: the first size property (Shift: the second one). */
    static ParamSpec target(Shape s, boolean second) {
        ParamSpec first = null, sec = null;
        for (ParamSpec p : s.type.params) {
            if (p.kind != ParamSpec.Kind.INT && p.kind != ParamSpec.Kind.NUMBER) continue;
            if (!p.sectionName().equals("Size")) continue;
            if (first == null) first = p; else if (sec == null) sec = p;
        }
        if (first == null) for (ParamSpec p : s.type.params) if (p.kind == ParamSpec.Kind.INT || p.kind == ParamSpec.Kind.NUMBER) { first = p; break; }
        return second && sec != null ? sec : first;
    }

    /** @return true when the wheel was used for the shape (the hotbar must not change) */
    public static boolean scroll(double amount) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!held(mc) || amount == 0) return false;
        Shape s = ShapeManager.selected();
        if (s.locked) { Stats.toast("Shape is locked"); return true; }
        ParamSpec p = target(s, net.minecraft.client.gui.screen.Screen.hasShiftDown());
        if (p == null) { Stats.toast(s.type.name + " has no size to change"); return true; }
        double step = p.kind == ParamSpec.Kind.INT ? 1 : Math.max(0.5, p.step);
        if (net.minecraft.client.gui.screen.Screen.hasControlDown()) step *= 5;
        double old = s.get(p.key);
        s.set(p.key, old + Math.signum(amount) * step);
        if (s.get(p.key) != old) {
            ShapeManager.changed(s, true);
            Sounds.step(amount > 0);
        }
        show(p.label + "  " + p.format(s.get(p.key)));
        return true;
    }

    public static void tick(MinecraftClient mc) {
        if (!held(mc)) { java.util.Arrays.fill(downSince, 0); return; }
        long now = System.currentTimeMillis();
        long win = mc.getWindow().getHandle();
        for (int k = 0; k < 4; k++) {
            boolean down = InputUtil.isKeyPressed(win, ARROWS[k]);
            if (!down) { downSince[k] = 0; continue; }
            boolean fire = false;
            if (downSince[k] == 0) { downSince[k] = now; lastRepeat[k] = now; fire = true; }
            else if (now - downSince[k] > 350 && now - lastRepeat[k] > 90) { lastRepeat[k] = now; fire = true; }
            if (!fire) continue;
            Direction f = mc.player.getHorizontalFacing();
            Direction d = switch (k) {
                case 0 -> f;
                case 1 -> f.getOpposite();
                case 2 -> f.rotateYCounterclockwise();
                default -> f.rotateYClockwise();
            };
            move(d.getOffsetX(), 0, d.getOffsetZ());
        }
    }

    /** Moves the selected shape by whole blocks (or by the grid with "Snap all moves"). */
    public static void move(int dx, int dy, int dz) {
        Shape s = ShapeManager.selected();
        if (s == null) return;
        if (s.locked) { Stats.toast("Shape is locked"); return; }
        int g = Settings.snapMoves ? Math.max(1, Settings.snapGrid) : 1;
        s.x += dx * g; s.y += dy * g; s.z += dz * g;
        ShapeManager.changed(s, true);
        Sounds.step(dy >= 0);
        show(s.name + "  " + s.x + " / " + s.y + " / " + s.z);
    }

    private static void show(String text) {
        lastLabel = text;
        labelUntil = System.currentTimeMillis() + 1500;
    }

    /** Small label over the hotbar while adjusting (drawn by the HUD). */
    public static String label() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (held(mc) && System.currentTimeMillis() > labelUntil) {
            Shape s = ShapeManager.selected();
            ParamSpec p = target(s, false);
            return s.name + (p == null ? "" : "  ·  wheel: " + p.label) + "  ·  arrows: move";
        }
        return System.currentTimeMillis() < labelUntil ? lastLabel : null;
    }
}
