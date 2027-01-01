package dev.poxshapes;

import dev.poxshapes.shape.Blueprint;
import dev.poxshapes.ui.BlueprintEditorScreen;
import dev.poxshapes.ui.LibraryScreen;
import dev.poxshapes.ui.PoxScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.List;

/**
 * Blueprint files that are replaced while the game runs (copied into the folder, downloaded again ...) are read again by
 * themselves: guides in the world, pictures, lists and materials follow. Looked for every 1.5 seconds, off the game's thread.
 */
final class FileWatch {
    private FileWatch() {}

    private static int ticks;
    private static boolean busy;

    static void tick(MinecraftClient mc) {
        if (++ticks % 30 != 0 || busy) return;
        busy = true;
        Util.getIoWorkerExecutor().execute(() -> {
            List<Blueprint.Changed> l = List.of();
            try { l = Blueprint.changedFiles(); } catch (Exception e) { PoxShapes.LOG.warn("PoxShapes: could not look for changed blueprints: {}", e.toString()); }
            List<Blueprint.Changed> found = l;
            mc.execute(() -> { busy = false; if (!found.isEmpty()) take(mc, found); });
        });
    }

    private static void take(MinecraftClient mc, List<Blueprint.Changed> l) {
        List<String> names = new ArrayList<>();
        for (Blueprint.Changed c : l) if (Blueprint.take(c)) {
            names.add(c.now().name);
            ShapeManager.blueprintChanged(c.now().name);
        }
        if (names.isEmpty()) return;
        PoxScreen.bpCacheAt = 0;
        if (mc.currentScreen instanceof LibraryScreen s) s.filesChanged();
        if (mc.currentScreen instanceof BlueprintEditorScreen s) s.fileChanged(names);
        Stats.toast(names.size() == 1 ? "\"" + names.get(0) + "\" has a new file: loaded again" : names.size() + " blueprints have new files: loaded again");
    }
}
