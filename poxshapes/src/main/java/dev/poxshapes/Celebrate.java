package dev.poxshapes;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.particle.ParticleTypes;

/**
 * A short reward when something is finished: a banner in the middle of the screen that pops in ("LAYER DONE",
 * "STEP 12 / 48", "SHAPE COMPLETE") with the chime, and a few sparkles around you for a whole shape. Only on this
 * client (particles are local). Settings: "Done banner".
 */
public final class Celebrate {
    private Celebrate() {}

    private static String title, sub;
    private static int color;
    private static long since;
    private static final long SHOW_MS = 1800;

    public static void layerDone(int y, int left) {
        show("LAYER DONE", "Y " + y + (left > 0 ? "  ·  " + left + " blocks to go" : ""), dev.poxshapes.ui.Theme.GOOD);
    }

    public static void stepDone(int step, int of) {
        show("STEP " + step + " / " + of + " DONE", "Next step is shown", dev.poxshapes.ui.Theme.GOOD);
    }

    public static void shapeDone(String name) {
        show("SHAPE COMPLETE", name, dev.poxshapes.ui.Theme.ACCENT_LIGHT);
        sparkle();
    }

    private static void show(String t, String s, int c) {
        if (!Settings.doneBanner) return;
        title = t; sub = s; color = c; since = System.currentTimeMillis();
    }

    /** Happy sparkles around the player (client-side particles only). */
    private static void sparkle() {
        if (!Settings.doneBanner) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.player == null) return;
        var r = mc.world.random;
        for (int i = 0; i < 40; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = 0.6 + r.nextDouble() * 1.6;
            mc.world.addParticle(i % 3 == 0 ? ParticleTypes.FIREWORK : ParticleTypes.HAPPY_VILLAGER,
                    mc.player.getX() + Math.cos(a) * d, mc.player.getY() + 0.3 + r.nextDouble() * 2, mc.player.getZ() + Math.sin(a) * d,
                    0, 0.05 + r.nextDouble() * 0.1, 0);
        }
    }

    /** Drawn by the HUD: pops in, stays, fades out. */
    public static void render(DrawContext c) {
        if (title == null) return;
        long t = System.currentTimeMillis() - since;
        if (t > SHOW_MS) { title = null; return; }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.options.hudHidden) return;
        float in = Math.min(1f, t / 160f);
        float pop = in < 1 ? 0.6f + 0.55f * in : 1.15f - 0.15f * Math.min(1f, (t - 160) / 200f);
        float alpha = t < SHOW_MS - 400 ? 1f : Math.max(0f, (SHOW_MS - t) / 400f);
        int a = Math.round(alpha * 255);
        if (a < 8) return;
        int cx = c.getScaledWindowWidth() / 2, cy = c.getScaledWindowHeight() / 3;
        var tr = mc.textRenderer;
        c.getMatrices().push();
        c.getMatrices().translate(cx, cy, 200);
        c.getMatrices().scale(2f * pop, 2f * pop, 1f);
        int w = tr.getWidth(title);
        int bw = w + 12;
        c.fill(-bw / 2, -5, bw / 2, 13, (Math.round(alpha * 200) << 24) | dev.poxshapes.ui.Theme.BG);
        c.fill(-bw / 2, 12, -bw / 2 + Math.round(bw * Math.min(1f, t / 600f)), 13, (a << 24) | color);
        c.drawText(tr, title, -w / 2, 0, (a << 24) | color, false);
        c.getMatrices().pop();
        if (sub != null && !sub.isEmpty()) {
            int sw = tr.getWidth(sub);
            c.drawText(tr, sub, cx - sw / 2, cy + Math.round(32 * pop), (a << 24) | dev.poxshapes.ui.Theme.TEXT_DIM, false);
        }
    }
}
