package dev.poxshapes.shape;

import java.util.HashMap;
import java.util.Map;

/** Generated, client-side state of a shape. Owned by the client thread except {@link #gen}. */
public final class ShapeRuntime {
    /** Bumped on every rebuild request; workers abort when it changes. */
    public volatile int gen;
    public boolean generating;
    public String error;

    public Map<Long, Section> sections = new HashMap<>();
    public int total;
    public int sizeX, sizeY, sizeZ;
    public int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
    /** World bounds of the shape (for axis lines). */
    public int minX, maxX, minZ, maxZ;

    /** The whole shape from its origin {x0, y0, z0, x1, y1, z1}, also when only a part of it is shown; what it turns around. */
    public int[] full;
    public double pivotX, pivotZ;
    /** Blocks of the whole shape. */
    public int fullCount;

    /** Cached voxels so that moving the origin does not regenerate. */
    public String voxKey;
    public Voxels vox;
    /** Filled version of the shape (for inside / outside of hollow shapes), cached like {@link #vox}. */
    public String filledKey;
    public Voxels filled;
    /** Blueprint palette, resolved on the client thread: block ids, blocks, display colours. */
    public String[] palette;
    /** Palette before the material swaps of the shape (block state texts). */
    public String[] paletteSource;
    public Object[] paletteBlocks;
    public int[] paletteColors;
    public String[] paletteNames;
    /** Turned / mirrored block states for drawing mini blocks (Object = BlockState, keeps this class MC-free). */
    public Object[] paletteStates;
    /** Any block counts (the palette only gives the shape, e.g. slab top / bottom): no textures, nothing marked wrong. */
    public boolean paletteAny;
    /** Palette made by the extras (facade, mixes, weathering) instead of the type's / blueprint's one, and its groups. */
    public String[] extPalette;
    public int[] extGroups;
    /** Per palette entry: group (0 = none); blocks of one group count for each other. Blocks per entry for the check. */
    public int[] paletteGroups;
    /** Was a cut-out when built last time (its old area must be built again by the others when that changes). */
    public boolean wasCut;
    /** Per palette entry: 0 full block, 1 bottom slab, 2 top slab (drawn as half cubes). */
    public byte[] paletteHalf;

    /** True when the wrong-block check positions were computed for the current sections. */
    public boolean checkReady;
    /** Placed blocks changed: the buildable hanging blocks must be worked out again. */
    public volatile boolean reachDirty = true;

    /** Focus on one block type: key it was worked out for, and which palette entries match. */
    public String focusKey;
    public boolean[] focusMatch;

    /** Scaffolding (layer mode): suggested spots under hanging blocks, and spots where the player put a helper block. */
    public java.util.Set<Long> scaffoldHints = new java.util.HashSet<>();
    public java.util.Set<Long> scaffolds = new java.util.HashSet<>();

    /** Generated for this origin / dimension. */
    public int ox, oy, oz;

    public int placed() {
        int n = 0;
        for (Section s : sections.values()) n += s.placedCount;
        return n;
    }

    public Section at(int wx, int wy, int wz) {
        return sections.get(Section.key(wx >> 4, wy >> 4, wz >> 4));
    }

    /** True if the world block belongs to the shape and is not placed yet. */
    public boolean open(int wx, int wy, int wz) {
        Section s = at(wx, wy, wz);
        if (s == null) return false;
        int i = Section.index(wx & 15, wy & 15, wz & 15);
        return s.has(i) && !s.isPlaced(i);
    }

    public void closeMeshes() {
        for (Section s : sections.values()) s.closeMesh();
    }
}
