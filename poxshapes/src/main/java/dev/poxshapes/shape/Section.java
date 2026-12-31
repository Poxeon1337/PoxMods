package dev.poxshapes.shape;

import dev.poxshapes.render.Mesh;

/** The blocks of one shape inside one 16x16x16 world section. Bit index = (ly << 8) | (lz << 4) | lx. */
public final class Section {
    public final int sx, sy, sz;
    public final long[] member = new long[64];
    public final long[] placed = new long[64];
    public int count, placedCount;
    public int minLy = 15, maxLy = 0;

    /** Wrong-block check: positions next to the shape that should stay empty. Null when the check is off. */
    public long[] cand, candIn, wrong;
    public int candCount, wrongCount;
    /** Mesh for the red "wrong block" boxes (render thread only). */
    public Mesh wrongMesh;
    public boolean wrongEmpty = true;

    /** Blueprint with exact check: positions holding a different block than the blueprint wants. */
    /** Blocks that only hang from blocks above them in the build (layer mode, "placeable blocks only"). */
    public long[] hang;

    public boolean isHang(int i) { return hang != null && (hang[i >> 6] & (1L << (i & 63))) != 0; }

    public void setHang(int i) {
        if (hang == null) hang = new long[64];
        hang[i >> 6] |= 1L << (i & 63);
    }

    /** Hanging blocks of a group that touches the build only at edges / corners (no face to place against). */
    public long[] diag;

    public boolean isDiag(int i) { return diag != null && (diag[i >> 6] & (1L << (i & 63))) != 0; }

    public void setDiag(int i) {
        if (diag == null) diag = new long[64];
        diag[i >> 6] |= 1L << (i & 63);
    }

    /** Hanging blocks that can be built right now: reachable face by face from a placed block (set on the main thread). */
    public volatile long[] reach;

    public boolean isReach(int i) { long[] r = reach; return r != null && (r[i >> 6] & (1L << (i & 63))) != 0; }

    /** "Remove" positions (demolition / levelling): done when the spot is empty. */
    public long[] rem;

    public boolean isRem(int i) { return rem != null && (rem[i >> 6] & (1L << (i & 63))) != 0; }

    public void setRem(int lx, int ly, int lz) {
        if (rem == null) rem = new long[64];
        int i = index(lx, ly, lz);
        rem[i >> 6] |= 1L << (i & 63);
    }

    /** Right block, but turned the wrong way (facing, axis, half ...): shown orange. */
    public long[] ori;
    public int oriCount;

    public boolean isOri(int i) { return ori != null && (ori[i >> 6] & (1L << (i & 63))) != 0; }

    /** @return true if the state changed */
    public boolean setOri(int i, boolean v) {
        if (ori == null) { if (!v) return false; ori = new long[64]; }
        long bit = 1L << (i & 63);
        boolean cur = (ori[i >> 6] & bit) != 0;
        if (cur == v) return false;
        if (v) { ori[i >> 6] |= bit; oriCount++; }
        else { ori[i >> 6] &= ~bit; oriCount--; }
        return true;
    }

    public long[] mis;
    public int misCount;

    public boolean isMis(int i) { return mis != null && (mis[i >> 6] & (1L << (i & 63))) != 0; }

    /** @return true if the state changed */
    public boolean setMis(int i, boolean v) {
        if (mis == null) { if (!v) return false; mis = new long[64]; }
        long bit = 1L << (i & 63);
        boolean cur = (mis[i >> 6] & bit) != 0;
        if (cur == v) return false;
        if (v) { mis[i >> 6] |= bit; misCount++; }
        else { mis[i >> 6] &= ~bit; misCount--; }
        return true;
    }

    /** Blueprint: palette index + 1 for each block (null for normal shapes). */
    public short[] pal;

    public void setPal(int lx, int ly, int lz, int v) {
        if (pal == null) pal = new short[4096];
        pal[index(lx, ly, lz)] = (short) v;
    }

    public int palAt(int i) { return pal == null ? 0 : pal[i]; }

    /** Mini block models (blueprints, render thread only). */
    public Mesh modelMesh;
    public boolean modelEmpty = true;
    /** Their see-through blocks (glass, ice ...), drawn after all others. */
    public Mesh clearMesh;
    public boolean clearEmpty = true;
    /** Mini blocks of the ghost layers (layer mode), drawn see-through. */
    public Mesh ghostMesh;
    public boolean ghostEmpty = true;
    /** Chests, signs, beds ...: blocks with textures of their own, null when there are none. */
    public java.util.List<dev.poxshapes.render.OwnLook.Drawn> ownMeshes;

    /** Mesh state (render thread only). */
    public Mesh mesh;
    public boolean dirty = true;
    public String builtKey;
    public boolean empty;

    /** Round-robin scan bookkeeping. */
    public long lastScan;

    public Section(int sx, int sy, int sz) { this.sx = sx; this.sy = sy; this.sz = sz; }

    public static long key(int sx, int sy, int sz) {
        return ((long) (sx & 0x3FFFFF) << 42) | ((long) (sz & 0x3FFFFF) << 20) | (sy & 0xFFFFF);
    }

    public static int index(int lx, int ly, int lz) { return (ly << 8) | (lz << 4) | lx; }

    public void addLocal(int lx, int ly, int lz) {
        int i = index(lx, ly, lz);
        long bit = 1L << (i & 63);
        if ((member[i >> 6] & bit) == 0) {
            member[i >> 6] |= bit;
            count++;
            if (ly < minLy) minLy = ly;
            if (ly > maxLy) maxLy = ly;
        }
    }

    /** Adds a check position. {@code inside} = inside the (filled) shape volume, e.g. the inner side of a hollow dome. */
    public void addCand(int lx, int ly, int lz, boolean inside) {
        if (cand == null) { cand = new long[64]; candIn = new long[64]; wrong = new long[64]; }
        int i = index(lx, ly, lz);
        long bit = 1L << (i & 63);
        if ((cand[i >> 6] & bit) != 0) return;
        cand[i >> 6] |= bit;
        if (inside) candIn[i >> 6] |= bit;
        candCount++;
        if (ly < minLy) minLy = ly;
        if (ly > maxLy) maxLy = ly;
    }

    public boolean isCand(int i) { return cand != null && (cand[i >> 6] & (1L << (i & 63))) != 0; }
    public boolean isWrong(int i) { return wrong != null && (wrong[i >> 6] & (1L << (i & 63))) != 0; }
    public boolean candInside(int i) { return candIn != null && (candIn[i >> 6] & (1L << (i & 63))) != 0; }

    /** @return true if the state changed */
    public boolean setWrong(int i, boolean v) {
        long bit = 1L << (i & 63);
        boolean cur = (wrong[i >> 6] & bit) != 0;
        if (cur == v) return false;
        if (v) { wrong[i >> 6] |= bit; wrongCount++; }
        else { wrong[i >> 6] &= ~bit; wrongCount--; }
        return true;
    }

    /** Wrong blocks on one side: 0 both, 1 outside only, 2 inside only. */
    public static boolean sideOk(int side, boolean inside) {
        return side == 0 || (side == 1 && !inside) || (side == 2 && inside);
    }

    public boolean has(int i) { return (member[i >> 6] & (1L << (i & 63))) != 0; }
    public boolean isPlaced(int i) { return (placed[i >> 6] & (1L << (i & 63))) != 0; }

    /** @return true if the state changed */
    public boolean setPlaced(int i, boolean v) {
        long bit = 1L << (i & 63);
        boolean cur = (placed[i >> 6] & bit) != 0;
        if (cur == v) return false;
        if (v) { placed[i >> 6] |= bit; placedCount++; }
        else { placed[i >> 6] &= ~bit; placedCount--; }
        return true;
    }

    /** Remaining (not placed) blocks in one local layer. */
    public int remainingInLayer(int ly) {
        int n = 0;
        for (int w = ly * 4; w < ly * 4 + 4; w++) n += Long.bitCount(member[w] & ~placed[w]);
        return n;
    }

    public int countInLayer(int ly) {
        int n = 0;
        for (int w = ly * 4; w < ly * 4 + 4; w++) n += Long.bitCount(member[w]);
        return n;
    }

    public void closeMesh() {
        if (mesh != null) { mesh.close(); mesh = null; }
        if (wrongMesh != null) { wrongMesh.close(); wrongMesh = null; }
        if (modelMesh != null) { modelMesh.close(); modelMesh = null; }
        if (clearMesh != null) { clearMesh.close(); clearMesh = null; }
        if (ghostMesh != null) { ghostMesh.close(); ghostMesh = null; }
        dev.poxshapes.render.OwnLook.close(ownMeshes);
        ownMeshes = null;
    }
}
