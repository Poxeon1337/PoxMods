package dev.poxshapes.creative;

import dev.poxshapes.Settings;
import dev.poxshapes.ShapeManager;
import dev.poxshapes.Sounds;
import dev.poxshapes.Stats;
import dev.poxshapes.shape.Blueprint;
import dev.poxshapes.shape.Shape;
import dev.poxshapes.ui.Ui;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;

/** Creative: whole shapes and blueprints as real blocks, from the menus, the live editor and by key. */
public final class Placing {
    private Placing() {}

    /** Where messages go while the live editor is open (it hides the HUD). */
    public static java.util.function.Consumer<String> teller;

    static void tell(String t) { if (teller != null) teller.accept(t); else Stats.toast(t); }

    /** Most blocks of one build. */
    public static final int MAX = 4_000_000;

    /** Waits for its blocks (they are worked out on another thread). */
    private static Shape waiting;
    private static BlockState waitingBlock;
    private static long waitUntil;

    /** The guide that is selected (key). */
    public static void selected() {
        Shape s = ShapeManager.selected();
        if (s == null) { tell("Select a shape or blueprint first"); return; }
        shape(s, Builds.hand());
    }

    /**
     * Builds a guide that stands in the world. {@code one}: the block for shapes in one colour.
     * @return the step (to take it back), null when nothing happened or it still waits for its blocks
     */
    public static WorldWriter.Edit shape(Shape s, BlockState one) {
        String no = WorldWriter.why();
        if (no == null && !ShapeManager.inThisDim(s)) no = "It stands in another dimension";
        if (no != null) { tell(no); Sounds.danger(); return null; }
        if (s.rt.generating) {
            waiting = s; waitingBlock = one; waitUntil = System.currentTimeMillis() + 30_000;
            return null;
        }
        if (s.rt.total > MAX) { tell("Too big to build at once (" + Ui.num(s.rt.total) + " blocks, max " + Ui.num(MAX) + ")"); Sounds.danger(); return null; }
        if (Builds.needsBlock(s) && one == null) { tell("Hold the block you want in your main hand"); Sounds.danger(); return null; }
        Changes c = Builds.mode(Builds.of(s, one), Settings.placeMode);
        if (c.isEmpty()) { tell(Settings.placeMode == 2 ? "There is no free place for it" : "It has no blocks"); return null; }
        WorldWriter.Edit e = WorldWriter.begin(s.name);
        if (Settings.placeTakeGuide && !s.locked) {
            Shape gone = s;
            Blueprint lines = s.route.isEmpty() ? null : Blueprint.get(s.blueprint);      // paths take their blocks along when they go
            ShapeManager.delete(s);
            e.alsoUndo = () -> {
                if (lines != null && Blueprint.get(gone.blueprint) == null) try { Blueprint.save(lines); } catch (Exception x) { tell("The guide could not be brought back"); return; }
                ShapeManager.putBack(gone);
            };
            e.alsoRedo = () -> ShapeManager.delete(gone);
        }
        return go(e, c);
    }

    /** Builds a saved blueprint right away, without a guide. */
    public static WorldWriter.Edit blueprint(Blueprint b, int x, int y, int z, int turn) {
        String no = b == null ? "Blueprint not found" : WorldWriter.why();
        if (no != null) { tell(no); Sounds.danger(); return null; }
        if (b.size() > MAX) { tell("Too big to build at once (" + Ui.num(b.size()) + " blocks, max " + Ui.num(MAX) + ")"); Sounds.danger(); return null; }
        Changes c = Builds.mode(Builds.blueprint(b, x, y, z, turn), Settings.placeMode);
        if (c.isEmpty()) { tell("There is no free place for it"); return null; }
        return go(WorldWriter.begin(b.name), c);
    }

    /** From the menus: on the block in the crosshair, else where you stand. */
    public static WorldWriter.Edit blueprintHere(String name) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return null;
        int[] a = ShapeManager.crosshairBlock();
        int x = a != null ? a[0] : (int) Math.floor(mc.player.getX()), y = a != null ? a[1] + 1 : (int) Math.floor(mc.player.getY()), z = a != null ? a[2] : (int) Math.floor(mc.player.getZ());
        return blueprint(Blueprint.get(name), x, y, z, 0);
    }

    /** Sets the blocks and says what came of it. */
    public static WorldWriter.Edit go(WorldWriter.Edit e, Changes c) {
        e.onDone = () -> report(e);
        e.add(c, 1, WorldWriter.way() == WorldWriter.Way.DIRECT ? Settings.placeGrow : 0);
        return e;
    }

    public static void report(WorldWriter.Edit e) {
        int no = e.refused(), kept = e.kept(), n = e.changed();
        String t = e.name + ": " + Ui.num(n) + (n == 1 ? " block" : " blocks") + " placed";
        if (no > 0) t = Ui.num(no) + " blocks could not be placed (not allowed there or too far away)";
        else if (kept > 0) t += ", " + kept + (kept == 1 ? " chest" : " chests") + " left alone";
        tell(t);
        if (no > 0) Sounds.danger(); else Sounds.shapeDone();
    }

    /** Takes the last step back. */
    public static void undo() {
        WorldWriter.Edit e = WorldWriter.last();
        if (e == null) { tell("No real blocks to take back"); return; }
        if (e.undo()) { tell("Taken back: " + e.name); Sounds.click(); }
    }

    public static void tick() {
        Shape s = waiting;
        if (s == null) return;
        if (System.currentTimeMillis() > waitUntil || !ShapeManager.shapes.contains(s)) { waiting = null; return; }
        if (s.rt.generating) return;
        waiting = null;
        shape(s, waitingBlock);
    }
}
