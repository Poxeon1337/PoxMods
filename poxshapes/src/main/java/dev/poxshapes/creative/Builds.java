package dev.poxshapes.creative;

import dev.poxshapes.Palettes;
import dev.poxshapes.render.BlockStates;
import dev.poxshapes.shape.Blueprint;
import dev.poxshapes.shape.BlueprintModel;
import dev.poxshapes.shape.Shape;
import dev.poxshapes.shape.Voxels;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.BlockItem;
import net.minecraft.state.property.Property;


/** The blocks of shapes and blueprints, ready to be set (see {@link Changes}). */
public final class Builds {
    private Builds() {}

    /** The block in the main hand, or null. */
    public static BlockState hand() {
        var p = MinecraftClient.getInstance().player;
        return p != null && p.getMainHandStack().getItem() instanceof BlockItem b ? b.getBlock().getDefaultState() : null;
    }

    /** Shapes in one colour do not say which block they are made of. */
    public static boolean needsBlock(Shape s) { return s.rt.paletteStates == null && !s.demolish && !s.mods.cut; }

    /** A shape that stands in the world as a guide, with all its extras. {@code one}: the block for shapes in one colour. */
    public static Changes of(Shape s, BlockState one) {
        Changes c = new Changes();
        Voxels v = s.rt.vox;
        if (v == null) return c;
        Object[] pal = s.rt.paletteStates;
        boolean dig = s.demolish || s.mods.cut, level = s.type.id.equals("level");
        int ox = s.rt.ox, oy = s.rt.oy, oz = s.rt.oz;
        for (int i = 0; i < v.size; i++) {
            BlockState st = one;
            int t = v.tag(i) & 0xFFFF;
            if (pal != null) st = t > 0 && t <= pal.length && pal[t - 1] instanceof BlockState b ? b : t > 0 ? null : one;
            if (dig || level && v.y(i) > 0 || !s.removed.isEmpty() && s.removed.contains(BlueprintModel.pack(v.x(i), v.y(i), v.z(i)))) st = Changes.AIR;
            if (st != null) c.set(ox + v.x(i), oy + v.y(i), oz + v.z(i), st);
        }
        if (!dig) c.details(dev.poxshapes.Details.of(s));
        return c;
    }

    /** Generated blocks at a place. {@code pal}: block state texts per tag, or null for one colour. */
    public static Changes of(Voxels v, String[] pal, BlockState one, int ox, int oy, int oz, int turn) {
        Changes c = new Changes();
        if (v == null) return c;
        BlockState[] st = null;
        if (pal != null) {
            st = new BlockState[pal.length];
            for (int i = 0; i < pal.length; i++) st[i] = BlockStates.transform(BlockStates.parse(pal[i]), turn, false, false);
        }
        for (int i = 0; i < v.size; i++) {
            int t = v.tag(i) & 0xFFFF;
            BlockState b = st == null || t == 0 ? one : t <= st.length ? st[t - 1] : null;
            if (b != null) c.set(ox + v.x(i), oy + v.y(i), oz + v.z(i), b);
        }
        return c;
    }

    public static Changes blueprint(Blueprint b, int ox, int oy, int oz, int turn) {
        Voxels v = new Voxels();
        for (int i = 0; i < b.size(); i++) v.addTagged(b.xyz[3 * i], b.xyz[3 * i + 1], b.xyz[3 * i + 2], (b.pal[i] & 0xFFFF) + 1);
        Changes c = of(v.transformed(turn & 3, false, false), b.palette, null, ox, oy, oz, turn & 3);
        c.details(dev.poxshapes.Details.of(b, ox, oy, oz, turn & 3, false, false));
        return c;
    }

    /** What happens with the blocks that are there already (Settings.placeMode). */
    public static Changes mode(Changes c, int mode) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mode == 0 || mc.world == null || c.isEmpty()) return c;
        net.minecraft.util.math.BlockPos.Mutable p = new net.minecraft.util.math.BlockPos.Mutable();
        if (mode == 2) {
            Changes o = new Changes();
            for (var e : c.blocks.long2ObjectEntrySet()) {
                BlockState w = mc.world.getBlockState(p.set(e.getLongKey()));
                if (!w.isAir() && !w.isReplaceable()) continue;
                o.set(e.getLongKey(), e.getValue());
                o.contents(e.getLongKey(), c.data.get(e.getLongKey()));
            }
            for (var n : c.entities) if (mc.world.getBlockState(p.set(n.getInt("TileX"), n.getInt("TileY"), n.getInt("TileZ"))).getCollisionShape(mc.world, p).isEmpty()) o.entities.add(n);
            return o;
        }
        int[] b = c.box();
        if ((long) (b[3] - b[0] + 1) * (b[4] - b[1] + 1) * (b[5] - b[2] + 1) > 8_000_000L) return c;
        for (int y = b[1]; y <= b[4]; y++) for (int z = b[2]; z <= b[5]; z++) for (int x = b[0]; x <= b[3]; x++) {
            long k = Changes.key(x, y, z);
            if (!c.has(k) && !mc.world.getBlockState(p.set(x, y, z)).isAir()) c.set(k, Changes.AIR);
        }
        return c;
    }

    // ------------------------------------------------------------------ one block from another
    /** The new block with everything both have in common (a stair keeps its direction, a log its axis). */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static BlockState like(BlockState now, BlockState is) {
        for (Property p : is.getProperties()) if (now.contains(p)) try { now = now.with(p, is.get(p)); } catch (Exception ignored) { }
        return now;
    }

    /** Upside down: stairs, slabs, trapdoors, ... */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static BlockState flip(BlockState st) {
        for (Property p : st.getProperties()) {
            String v = p.name(st.get(p)), to = switch (v) {
                case "top" -> "bottom";
                case "bottom" -> "top";
                case "upper" -> "lower";
                case "lower" -> "upper";
                case "up" -> "down";
                case "down" -> "up";
                case "floor" -> "ceiling";
                case "ceiling" -> "floor";
                default -> null;
            };
            if (to == null && p.getName().equals("hanging")) to = v.equals("true") ? "false" : "true";
            if (to == null) continue;
            java.util.Optional o = p.parse(to);
            if (o.isPresent()) st = (BlockState) st.with(p, (Comparable) o.get());
        }
        return st;
    }

    /** R in the editor: the next direction this block can have. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static BlockState turned(BlockState st) {
        for (Property p : st.getProperties()) if (p.getName().equals("axis")) {
            java.util.List l = new java.util.ArrayList(p.getValues());
            return (BlockState) st.with(p, (Comparable) l.get((l.indexOf(st.get(p)) + 1) % l.size()));
        }
        return BlockStates.transform(st, 1, false, false);
    }

    // ------------------------------------------------------------------ what to fill with
    /** Gives the block for a place: one block, or a mix of several (palettes). */
    public interface Fill { BlockState at(int x, int y, int z); }

    public static Fill fill(BlockState one) { return one == null ? null : (x, y, z) -> one; }

    public static Fill fill(Palettes.Pal p, int[] box, long seed) {
        if (p == null || p.blocks.isEmpty()) return null;
        Palettes.Pal q = p.copy(p.name);
        BlockState[] st = new BlockState[q.blocks.size()];
        for (int i = 0; i < st.length; i++) st[i] = BlockStates.parse(q.blocks.get(i));
        return (x, y, z) -> st[Palettes.pick(q, x, y, z, box, seed)];
    }

}
