package dev.poxshapes;

import dev.poxshapes.ui.CaptureScreen;
import dev.poxshapes.ui.PoxScreen;
import dev.poxshapes.ui.Theme;
import dev.poxshapes.ui.Ui;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

import static dev.poxshapes.ui.Theme.*;

/**
 * "Copy a build": the menu closes, two clicks in the world mark opposite corners (far away blocks too), then a small window asks
 * for a name. The box follows the crosshair. Clicks break and place nothing meanwhile; Esc stops it.
 */
public final class CopyBuild {
    private CopyBuild() {}

    /** 0 off, 1 the first corner is next, 2 the second one. */
    private static int stage;
    private static int[] first, wasA, wasB;
    private static final double REACH = 120;

    public static boolean active() { return stage != 0; }

    public static void start() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.player == null) return;
        if (stage == 0) { wasA = ShapeManager.markA; wasB = ShapeManager.markB; }
        ShapeManager.markA = ShapeManager.markB = null;
        first = null;
        stage = 1;
        mc.setScreen(null);
        Sounds.toggle(true);
    }

    public static void cancel() {
        if (stage == 0) return;
        stage = 0;
        ShapeManager.markA = wasA;
        ShapeManager.markB = wasB;
        Sounds.toggle(false);
        Stats.toast("Copying stopped");
    }

    /** The world is left. */
    static void leave() { stage = 0; }

    private static int[] aim(MinecraftClient mc) {
        HitResult h = mc.player.raycast(REACH, 1f, false);
        if (!(h instanceof BlockHitResult b) || h.getType() != HitResult.Type.BLOCK) return null;
        BlockPos p = b.getBlockPos();
        return new int[]{p.getX(), p.getY(), p.getZ()};
    }

    /** At the start of the tick, before the game handles the clicks. */
    static void tick(MinecraftClient mc) {
        if (stage == 0) return;
        if (mc.world == null || mc.player == null) { stage = 0; return; }
        if (mc.currentScreen != null) {
            if (mc.currentScreen instanceof GameMenuScreen) { mc.setScreen(null); cancel(); }
            else if (mc.currentScreen instanceof PoxScreen) cancel();
            return;
        }
        int[] p = aim(mc);
        if (stage == 1) ShapeManager.markA = p;
        else { ShapeManager.markA = first; ShapeManager.markB = p; }
        if (!clicked(mc.options.attackKey) & !clicked(mc.options.useKey)) return;
        if (p == null) { Stats.toast("Too far away: go closer or aim at a block"); Sounds.danger(); return; }
        if (stage == 1) {
            first = p;
            stage = 2;
            Sounds.click();
        } else {
            stage = 0;
            Sounds.layerDone();
            mc.setScreen(new CaptureScreen());
        }
    }

    /** Takes the click away from the game. */
    private static boolean clicked(KeyBinding k) {
        boolean any = false;
        while (k.wasPressed()) any = true;
        k.setPressed(false);
        return any;
    }

    public static void render(DrawContext c) {
        if (stage == 0) return;
        String m = stage == 2 ? ShapeManager.measure() : null;
        String title = "Copy a build  " + stage + " / 2" + (m == null ? "" : "   " + m);
        String what = stage == 1 ? "Click a corner of the build, at the bottom" : "Click the opposite corner, at the top";
        int w = Math.max(Ui.width(title), Math.max(Ui.width(what), 210)) + 20, x = (c.getScaledWindowWidth() - w) / 2, y = 8;
        Ui.box(c, x, y, w, 40, a(PANEL, 0xF0), a(ACCENT));
        Ui.text(c, title, x + 10, y + 5, ACCENT_LIGHT);
        Ui.text(c, what, x + 10, y + 16, WHITE);
        Ui.text(c, stage == 1 ? "Esc: stop" : "You can walk around first  ·  Esc: stop", x + 10, y + 27, TEXT_DIM);
    }
}
