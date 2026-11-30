package dev.poxshapes;

import dev.poxshapes.shape.ParamSpec;
import dev.poxshapes.shape.ShapeType;
import dev.poxshapes.shape.Thumb;
import dev.poxshapes.shape.Voxels;
import dev.poxshapes.ui.DynTex;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pictures of the shape types for the shape picker: each type is built once with its default settings on a
 * background thread and drawn as a small isometric picture (real block colours for types with blocks).
 */
public final class Thumbs {
    private Thumbs() {}

    public static final int SIZE = 64;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "PoxShapes thumbnails");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private static final Map<String, int[]> pixels = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> queued = new ConcurrentHashMap<>();
    private static final Map<String, DynTex> textures = new HashMap<>();

    /** The picture of a type (null while it is still being made). Call on the render thread. */
    public static DynTex get(ShapeType t) {
        DynTex tex = textures.get(t.id);
        if (tex != null) return tex;
        int[] px = pixels.get(t.id);
        if (px == null) { queue(t); return null; }
        tex = new DynTex("thumb_" + t.id);
        tex.upload(px, SIZE, SIZE);
        textures.put(t.id, tex);
        return tex;
    }

    private static void queue(ShapeType t) {
        if (queued.putIfAbsent(t.id, true) != null) return;
        WORKER.submit(() -> {
            try {
                Map<String, Double> m = new HashMap<>();
                for (ParamSpec s : t.params) m.put(s.key, s.def);
                ShapeType.P p = k -> m.getOrDefault(k, 0.0);
                ShapeType.TEXT.set("ABC");
                ShapeType.BLUEPRINT.set("");
                ShapeType.setFoot("");
                long t0 = System.currentTimeMillis();
                Voxels v = ShapeType.generate(t, p, () -> System.currentTimeMillis() - t0 > 1500);
                int[] cols = null;
                if (t.palette != null) {
                    String[] pal = t.palette.apply(p);
                    if (pal != null) {
                        cols = new int[pal.length];
                        for (int i = 0; i < pal.length; i++) cols[i] = ShapeManager.colorOf(pal[i]);
                    }
                }
                pixels.put(t.id, Thumb.render(v, cols, dev.poxshapes.ui.Theme.ACCENT, SIZE));
            } catch (Throwable e) {
                pixels.put(t.id, new int[SIZE * SIZE]);
            }
        });
    }

    /** Frees the textures (closing the picker keeps the pixels, so it opens fast next time). */
    public static void release() {
        for (DynTex d : textures.values()) d.close();
        textures.clear();
    }
}
