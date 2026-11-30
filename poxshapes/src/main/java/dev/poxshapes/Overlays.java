package dev.poxshapes;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.LightType;

import java.util.ArrayList;
import java.util.List;

/**
 * Ground overlays around the player: chunk / region / map borders that follow the terrain. Computed every second,
 * drawn by the renderer. The light level overlay is {@link LightOverlay}.
 */
public final class Overlays {
    private Overlays() {}

    /** Grid segments on the ground: {x, y, z, axis (0 = along X, 1 = along Z), kind (0 chunk, 1 map, 2 region)}. */
    public static volatile List<int[]> grid = List.of();
    private static int tick;

    static void tick(MinecraftClient mc) {
        if (mc.world == null || mc.player == null) { grid = List.of(); return; }
        if (++tick % 20 != 0) return;
        boolean anyGrid = Settings.gridChunks || Settings.gridMap || Settings.gridRegion;
        grid = anyGrid ? buildGrid(mc) : List.of();
    }

    private static List<int[]> buildGrid(MinecraftClient mc) {
        var w = mc.world;
        Heightmap.Type surface = Heightmap.Type.values()[4];   // MOTION_BLOCKING
        int r = Settings.gridRange;
        int px = (int) Math.floor(mc.player.getX()), pz = (int) Math.floor(mc.player.getZ());
        List<int[]> out = new ArrayList<>();
        int[] steps = {16, 128, 512};
        boolean[] on = {Settings.gridChunks, Settings.gridMap, Settings.gridRegion};
        int[] offs = {0, 64, 0};   // map areas are centred on multiples of 128 (-64 .. 63)
        for (int k = 2; k >= 0; k--) {
            if (!on[k]) continue;
            int st = steps[k], off = offs[k];
            for (int line = Math.floorDiv(px - r - off, st) * st + off; line <= px + r; line += st) {
                if (line < px - r) continue;
                for (int z = pz - r; z <= pz + r; z++) {
                    if (!w.isChunkLoaded(line >> 4, z >> 4)) continue;
                    int y = Math.max(w.getTopY(surface, line, z), w.getTopY(surface, line - 1, z));
                    out.add(new int[]{line, y, z, 1, k});
                }
            }
            for (int line = Math.floorDiv(pz - r - off, st) * st + off; line <= pz + r; line += st) {
                if (line < pz - r) continue;
                for (int x = px - r; x <= px + r; x++) {
                    if (!w.isChunkLoaded(x >> 4, line >> 4)) continue;
                    int y = Math.max(w.getTopY(surface, x, line), w.getTopY(surface, x, line - 1));
                    out.add(new int[]{x, y, line, 0, k});
                }
            }
            if (out.size() > 60000) break;
        }
        return out;
    }
}
