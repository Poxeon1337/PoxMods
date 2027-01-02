package dev.poxshapes;

import dev.poxshapes.api.SpaceHost;
import dev.poxshapes.route.Routes;
import dev.poxshapes.shape.Shape;
import net.minecraft.client.MinecraftClient;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * A place of its own for the live editor's tools: the world of another mod's window (see {@link SpaceHost}). It has its own
 * shapes, marks and path. They only take the place of the real ones while something of this space runs ({@link #run}), so
 * guides, HUD, layers and everything that builds after a plan never see them.
 */
public final class Space {
    /** "Dimension" of the shapes in a space. */
    public static final String DIM = "space";
    private static Space now;

    /** The space that is at work, null in the real world. */
    public static Space now() { return now; }

    /** The world the tools read: the space's, else the one the player is in. */
    public static World world() { return now != null ? now.host.world() : MinecraftClient.getInstance().world; }

    /** Runs something in the space it was started from (null: in the real world). */
    static void in(Space s, Runnable r) { if (s == null) r.run(); else s.run(r); }

    public final SpaceHost host;
    /** Called after undo / redo: the panel shows old values. */
    public Runnable after = () -> {};
    private boolean settings;
    final String key = "space-" + Long.toString(System.nanoTime(), 36);

    // what stands here while the real world is at work, and the other way round
    List<Shape> shapes = new ArrayList<>();
    int selected = -1, markFace = -1;
    String worldKey = key;
    int[] markA, markB;
    boolean markThrough;
    private final Routes.Held route = new Routes.Held();
    /** The buttons of the mouse are always those of the game here: right uses a tool, left takes away. */
    private boolean creative = true;

    public Space(SpaceHost host) { this.host = host; }

    public void run(Runnable r) {
        if (now == this) { r.run(); return; }
        if (now != null) throw new IllegalStateException("Another space is at work");
        swap();
        now = this;
        try { r.run(); } finally { now = null; swap(); }
    }

    public <T> T call(Supplier<T> s) {
        Object[] o = new Object[1];
        run(() -> o[0] = s.get());
        @SuppressWarnings("unchecked") T t = (T) o[0];
        return t;
    }

    private void swap() {
        ShapeManager.swap(this);
        route.swap();
        boolean c = Settings.liveCreative; Settings.liveCreative = creative; creative = c;
    }

    /** A step to undo, in the window's own list. */
    public void step(Runnable undo, Supplier<Runnable> redo) {
        host.step(() -> { run(undo); after.run(); }, redo == null ? null : again(redo));
    }

    private Supplier<Runnable> again(Supplier<Runnable> redo) {
        return () -> {
            Runnable u = call(redo);
            after.run();
            return u == null ? null : () -> { run(u); after.run(); };
        };
    }

    void dirty() { settings = true; host.changed(); }

    public void close() {
        for (Shape s : shapes) s.rt.gen++;
        if (settings) Storage.saveSettings();
    }
}
