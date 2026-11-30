package dev.poxshapes;

import dev.poxshapes.shape.Section;
import dev.poxshapes.shape.Shape;
import net.minecraft.client.MinecraftClient;

import java.util.ArrayList;
import java.util.List;

/** Everything that is not right yet in a shape: missing blocks, wrong types, wrong direction, blocks that should go. */
public final class Problems {
    private Problems() {}

    public static final int MISSING = 0, WRONG_TYPE = 1, TURNED = 2, EXTRA = 3;
    public static final String[] KIND_NAMES = {"Missing", "Wrong block", "Turned wrong", "Should be empty"};
    public static final int[] KIND_COLORS = {0x7EB0FF, 0xEF4444, 0xF59E0B, 0xEF4444};

    public record P(int kind, int x, int y, int z, int pv, double dist) {}

    /** Problems of the given kinds (bit mask), nearest first, at most {@code max}. */
    public static List<P> collect(Shape s, int mask, int max, int[] counts) {
        List<P> l = new ArrayList<>();
        var pl = MinecraftClient.getInstance().player;
        double px = pl == null ? s.x : pl.getX(), py = pl == null ? s.y : pl.getY(), pz = pl == null ? s.z : pl.getZ();
        int side = ShapeManager.sideFor(s);
        for (Section sec : s.rt.sections.values()) {
            int bx = sec.sx << 4, by = sec.sy << 4, bz = sec.sz << 4;
            for (int w = 0; w < 64; w++) {
                long miss = (sec.member[w] & ~sec.placed[w]);
                long mis = sec.mis == null || !Settings.markMismatch ? 0 : sec.mis[w];
                long ori = sec.ori == null || !Settings.markOrientation ? 0 : sec.ori[w];
                long extra = 0;
                if (sec.wrong != null && s.rt.checkReady) {
                    extra = sec.wrong[w];
                    if (side == 1) extra &= ~sec.candIn[w]; else if (side == 2) extra &= sec.candIn[w];
                }
                long[] bits = {miss & ~mis, mis, ori, extra};
                for (int k = 0; k < 4; k++) {
                    long b = bits[k];
                    if (b == 0) continue;
                    if (counts != null) counts[k] += Long.bitCount(b);
                    if ((mask & (1 << k)) == 0) continue;
                    while (b != 0) {
                        int bit = Long.numberOfTrailingZeros(b);
                        b &= b - 1;
                        int i = (w << 6) | bit;
                        int x = bx + (i & 15), y = by + (i >> 8), z = bz + ((i >> 4) & 15);
                        double d = Math.sqrt((x + 0.5 - px) * (x + 0.5 - px) + (y + 0.5 - py) * (y + 0.5 - py) + (z + 0.5 - pz) * (z + 0.5 - pz));
                        l.add(new P(k, x, y, z, sec.palAt(i) - 1, d));
                    }
                }
            }
        }
        l.sort((a, b) -> Double.compare(a.dist, b.dist));
        return l.size() > max ? new ArrayList<>(l.subList(0, max)) : l;
    }

    /** True while the problem is still there. */
    public static boolean still(Shape s, int kind, int x, int y, int z) {
        Section sec = s.rt.at(x, y, z);
        if (sec == null) return false;
        int i = Section.index(x & 15, y & 15, z & 15);
        return switch (kind) {
            case MISSING -> sec.has(i) && !sec.isPlaced(i);
            case WRONG_TYPE -> sec.isMis(i);
            case TURNED -> sec.isOri(i);
            default -> sec.isWrong(i);
        };
    }

    // ------------------------------------------------------------------ pinned target (beam to one problem)
    public static Shape pinShape;
    public static int[] pin;
    public static int pinKind;

    public static void pin(Shape s, P p) {
        pinShape = s;
        pin = new int[]{p.x, p.y, p.z};
        pinKind = p.kind;
        Stats.toast(KIND_NAMES[p.kind] + " at " + p.x + " " + p.y + " " + p.z);
    }

    /** Beam to the nearest problem of the selected shape (key "next problem"). */
    public static void next() {
        Shape s = ShapeManager.selected();
        if (s == null) { Stats.toast("No shape selected"); return; }
        List<P> l = collect(s, 0b1110, 1, null);
        if (l.isEmpty()) l = collect(s, 0b0001, 1, null);
        if (l.isEmpty()) { Stats.toast("Nothing left to fix"); pin = null; return; }
        pin(s, l.get(0));
    }

    static void tick() {
        if (pin != null && (pinShape == null || !ShapeManager.shapes.contains(pinShape) || !still(pinShape, pinKind, pin[0], pin[1], pin[2]))) {
            if (pinShape != null && pin != null && ShapeManager.shapes.contains(pinShape)) { Stats.toast("Fixed!"); Sounds.layerDone(); }
            pin = null;
            pinShape = null;
        }
    }
}
