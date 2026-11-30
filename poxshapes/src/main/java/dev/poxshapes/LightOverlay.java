package dev.poxshapes;

import dev.poxshapes.render.Projector;
import dev.poxshapes.ui.Theme;
import dev.poxshapes.ui.Ui;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.LightType;

import java.util.ArrayList;
import java.util.List;

/**
 * Light level overlay (key or settings): a coloured square on every floor block around the player, colour per block
 * light (0 red = mobs can spawn, darker red when also no sky light; 1-7 orange to yellow; 8-15 green to cyan), the
 * number on blocks you can see (not through floors), the light level where you stand. Refreshed right after you
 * moved, otherwise every 4 ticks. Mode "Spawn spots" shows only light 0, "All levels" every floor block.
 */
public final class LightOverlay {
    private LightOverlay() {}

    /** {x, y, z, block light, sky light, number visible (1/0)} */
    public static volatile List<int[]> marks = List.of();
    private static int ticks, lx = Integer.MIN_VALUE, ly, lz;
    private static final LightType BLOCK = LightType.values()[1], SKY = LightType.values()[0];

    static void tick(MinecraftClient mc) {
        if (!Settings.lightOverlay || mc.world == null || mc.player == null
                || dev.poxshapes.api.PoxShapesApi.lightOverlayOwner() != null) {
            marks = List.of();
            lx = Integer.MIN_VALUE;
            return;
        }
        ticks++;
        int bx = (int) Math.floor(mc.player.getX()), by = (int) Math.floor(mc.player.getY()), bz = (int) Math.floor(mc.player.getZ());
        boolean moved = bx != lx || by != ly || bz != lz;
        if (!moved && ticks % 4 != 0) return;
        lx = bx;
        ly = by;
        lz = bz;
        scan(mc, Settings.lightRange);
    }

    private static void scan(MinecraftClient mc, int r) {
        List<int[]> out = new ArrayList<>();
        int px = lx, py = ly, pz = lz;
        BlockPos.Mutable p = new BlockPos.Mutable();
        for (int x = px - r; x <= px + r && out.size() < 4000; x++)
            for (int z = pz - r; z <= pz + r; z++) {
                if ((x - px) * (x - px) + (z - pz) * (z - pz) > r * r) continue;
                if (!mc.world.isChunkLoaded(x >> 4, z >> 4)) continue;
                for (int y = py - 6; y <= py + 4; y++) {
                    p.set(x, y, z);
                    if (!free(mc, p)) continue;
                    p.set(x, y - 1, z);
                    if (!solid(mc, p)) continue;
                    p.set(x, y + 1, z);
                    if (!free(mc, p)) continue; // mobs need two blocks of room
                    p.set(x, y, z);
                    int bl = mc.world.getLightLevel(BLOCK, p);
                    if (bl > 0 && !Settings.lightAll) continue;
                    out.add(new int[]{x, y, z, bl, mc.world.getLightLevel(SKY, p), 0});
                }
            }
        if (Settings.lightNumbers) {
            double ex = mc.player.getX(), ey = mc.player.getEyeY(), ez = mc.player.getZ();
            out.sort((a, b) -> Double.compare(d2(a, ex, ey, ez), d2(b, ex, ey, ez)));
            int checked = 0;
            for (int[] m : out) {
                if (checked++ >= 600 || d2(m, ex, ey, ez) > 14 * 14) break;
                m[5] = visible(mc, ex, ey, ez, m[0] + 0.5, m[1] + 0.1, m[2] + 0.5) ? 1 : 0;
            }
        }
        marks = out;
    }

    /** Colour per light level (RGB). */
    public static int color(int bl, int sl) {
        if (bl <= 0) return sl == 0 ? 0xDC2626 : 0xF05252;
        if (bl < 8) return lerp(0xF97316, 0xFACC15, (bl - 1) / 6.0F);
        return lerp(0x84CC16, 0x22D3EE, (bl - 8) / 7.0F);
    }

    /** Numbers on the visible blocks and the light level where you stand (HUD). */
    public static void renderHud(DrawContext g) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!Settings.lightOverlay || mc.player == null || mc.world == null || mc.options.hudHidden) return;
        if (dev.poxshapes.api.PoxShapesApi.lightOverlayOwner() != null) return;
        int sw = g.getScaledWindowWidth(), sh = g.getScaledWindowHeight();
        if (Settings.lightNumbers && Projector.ready()) {
            int drawn = 0;
            for (int[] m : marks) {
                if (m[5] != 1 || drawn >= 400) continue;
                float[] p = Projector.project(m[0] + 0.5, m[1] + 0.1, m[2] + 0.5, sw, sh);
                if (p == null) continue;
                String t = String.valueOf(m[3]);
                int tw = Ui.width(t);
                g.fill((int) p[0] - tw / 2 - 2, (int) p[1] - 5, (int) p[0] - tw / 2 + tw + 1, (int) p[1] + 4, 0x90000000);
                Ui.text(g, t, (int) p[0] - tw / 2, (int) p[1] - 4, color(m[3], m[4]));
                drawn++;
            }
        }
        if (Settings.lightHere) {
            BlockPos here = BlockPos.ofFloored(mc.player.getX(), mc.player.getY(), mc.player.getZ());
            int bl = mc.world.getLightLevel(BLOCK, here), sl = mc.world.getLightLevel(SKY, here);
            String t = "Light here: " + bl + "  (sky " + sl + ")";
            // a one-line Pox panel (same look and grid as the other Pox HUD panels)
            int w = dev.poxshapes.core.PoxPanel.width("poxshapes:light_here", (Ui.width(t) + 18 + 9) / 10 * 10);
            dev.poxshapes.core.PoxHud.draw(g, "poxshapes:light_here", "Light here", () -> {
                int x = sw / 2 - w / 2, y = sh - 90;
                dev.poxshapes.core.PoxPanel.frame(g, "poxshapes:light_here", x, y, w, 20, 0);
                g.fill(x + 6, y + 8, x + 10, y + 12, 0xFF000000 | color(bl, sl));
                Ui.text(g, Ui.fit(t, w - 19), x + 13, y + 6, Theme.TEXT);
            });
        }
    }

    private static boolean solid(MinecraftClient mc, BlockPos.Mutable p) {
        BlockState s = mc.world.getBlockState(p);
        if (s.isAir() || !s.getFluidState().isEmpty()) return false;
        try {
            VoxelShape sh = s.getOutlineShape(mc.world, p);
            if (sh == null || sh.isEmpty()) return false;
            var boxes = sh.getBoundingBoxes();
            if (boxes.size() != 1) return false;
            var b = boxes.get(0);
            return b.minX <= 1e-4 && b.minZ <= 1e-4 && b.maxX >= 1 - 1e-4 && b.maxZ >= 1 - 1e-4 && b.maxY >= 1 - 1e-4 && b.minY <= 1e-4;
        } catch (Throwable t) {
            return true;
        }
    }

    private static boolean free(MinecraftClient mc, BlockPos.Mutable p) {
        BlockState s = mc.world.getBlockState(p);
        if (!s.getFluidState().isEmpty()) return false;
        if (s.isAir()) return true;
        try {
            VoxelShape sh = s.getOutlineShape(mc.world, p);
            return sh == null || sh.isEmpty(); // grass, flowers: walkable
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean visible(MinecraftClient mc, double x0, double y0, double z0, double x1, double y1, double z1) {
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        int steps = (int) Math.ceil(len / 0.3);
        BlockPos.Mutable p = new BlockPos.Mutable();
        int tx = (int) Math.floor(x1), ty = (int) Math.floor(y1), tz = (int) Math.floor(z1);
        for (int i = 1; i < steps; i++) {
            double t = (double) i / steps;
            int bx = (int) Math.floor(x0 + dx * t), by = (int) Math.floor(y0 + dy * t), bz = (int) Math.floor(z0 + dz * t);
            if (bx == tx && by == ty && bz == tz) continue;
            p.set(bx, by, bz);
            if (solid(mc, p)) return false;
        }
        return true;
    }

    private static double d2(int[] m, double x, double y, double z) {
        double dx = m[0] + 0.5 - x, dy = m[1] - y, dz = m[2] + 0.5 - z;
        return dx * dx + dy * dy + dz * dz;
    }

    private static int lerp(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return (r << 16) | (g << 8) | bl;
    }
}
