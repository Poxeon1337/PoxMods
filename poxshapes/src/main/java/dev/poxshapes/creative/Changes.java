package dev.poxshapes.creative;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;

/**
 * Blocks to set: place -> block (air = take away). For copies it also knows the place a block came from, so that signs and
 * chests keep what is in them. Places are packed with {@link BlockPos#asLong}.
 */
public final class Changes {
    public static final BlockState AIR = Blocks.AIR.getDefaultState();
    public static final long NOWHERE = Long.MIN_VALUE;

    public final Long2ObjectLinkedOpenHashMap<BlockState> blocks = new Long2ObjectLinkedOpenHashMap<>();
    /** Copies: where the contents (text, items) of this place come from. */
    final Long2LongOpenHashMap from = new Long2LongOpenHashMap();
    /** Contents carried along (clipboard). */
    public final Long2ObjectOpenHashMap<NbtCompound> data = new Long2ObjectOpenHashMap<>();

    /** Item frames, armour stands, paintings that come along: everything about each one, with its place. */
    public final java.util.List<NbtCompound> entities = new java.util.ArrayList<>();

    public Changes() { from.defaultReturnValue(NOWHERE); }

    public static long key(int x, int y, int z) { return BlockPos.asLong(x, y, z); }
    public static int x(long k) { return BlockPos.unpackLongX(k); }
    public static int y(long k) { return BlockPos.unpackLongY(k); }
    public static int z(long k) { return BlockPos.unpackLongZ(k); }

    public void set(int x, int y, int z, BlockState st) { set(key(x, y, z), st); }

    public void set(long k, BlockState st) {
        blocks.put(k, st);
        from.remove(k);
        data.remove(k);
    }

    /** A copy of the block at {@code src}, with its contents. */
    public void copy(long k, BlockState st, long src) {
        set(k, st);
        if (st.hasBlockEntity()) from.put(k, src);
    }

    public void contents(long k, NbtCompound n) { if (n != null) data.put(k, n); }

    /** The things of a build that are more than blocks (sign texts, item frames ...), where its blocks are set. */
    public void details(java.util.List<dev.poxshapes.Details.Place> l) {
        if (!dev.poxshapes.Settings.placeDetails) return;
        for (var p : l) {
            if (p.nbt == null) continue;
            if (!p.extra.ofBlock()) entities.add(p.full());
            else if (blocks.containsKey(p.pos.asLong()) && blocks.get(p.pos.asLong()).hasBlockEntity()) contents(p.pos.asLong(), p.nbt);
        }
    }

    /** Takes over everything of {@code o} (its blocks win). */
    public void all(Changes o) {
        for (var e : o.blocks.long2ObjectEntrySet()) set(e.getLongKey(), e.getValue());
        from.putAll(o.from);
        data.putAll(o.data);
        entities.addAll(o.entities);
    }

    public BlockState get(long k) { return blocks.get(k); }
    public boolean has(long k) { return blocks.containsKey(k); }
    public int size() { return blocks.size(); }
    public boolean isEmpty() { return blocks.isEmpty(); }

    /** All places from the bottom up. */
    static long[] upwards(long[] keys) {
        long[] k = keys.clone();
        for (int i = 0; i < k.length; i++) k[i] = Long.rotateRight(k[i], 12);      // y stands in the lowest 12 bits: moved to the top it sorts by height
        java.util.Arrays.sort(k);
        for (int i = 0; i < k.length; i++) k[i] = Long.rotateLeft(k[i], 12);
        return k;
    }

    /** {x0, y0, z0, x1, y1, z1} or null */
    public int[] box() {
        if (blocks.isEmpty()) return null;
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (long k : blocks.keySet().toLongArray()) {
            int x = x(k), y = y(k), z = z(k);
            b[0] = Math.min(b[0], x); b[1] = Math.min(b[1], y); b[2] = Math.min(b[2], z);
            b[3] = Math.max(b[3], x); b[4] = Math.max(b[4], y); b[5] = Math.max(b[5], z);
        }
        return b;
    }
}
