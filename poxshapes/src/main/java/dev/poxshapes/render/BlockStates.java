package dev.poxshapes.render;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Property;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.Identifier;

import java.util.Map;
import java.util.Optional;

/** Block states as text ("minecraft:oak_stairs[facing=east,half=bottom]") and turning / mirroring them. */
public final class BlockStates {
    private BlockStates() {}

    public static String toText(BlockState st) {
        StringBuilder b = new StringBuilder(Registries.BLOCK.getId(st.getBlock()).toString());
        Map<Property<?>, Comparable<?>> entries = st.getEntries();
        if (!entries.isEmpty()) {
            b.append('[');
            boolean first = true;
            for (Map.Entry<Property<?>, Comparable<?>> e : entries.entrySet()) {
                if (!first) b.append(',');
                first = false;
                b.append(e.getKey().getName()).append('=').append(valueName(e.getKey(), e.getValue()));
            }
            b.append(']');
        }
        return b.toString();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static String valueName(Property p, Comparable v) { return p.name(v); }

    /** Parses the text back; unknown properties are ignored, unknown blocks give null. */
    public static BlockState parse(String text) {
        try {
            text = compat(text);
            int br = text.indexOf('[');
            String id = br < 0 ? text : text.substring(0, br);
            Identifier rid = Identifier.of(id);
            if (!Registries.BLOCK.containsId(rid)) return null;   // unknown block (other mod or newer game version)
            Block block = Registries.BLOCK.get(rid);
            BlockState st = block.getDefaultState();
            if (br >= 0 && text.endsWith("]")) {
                for (String kv : text.substring(br + 1, text.length() - 1).split(",")) {
                    int eq = kv.indexOf('=');
                    if (eq <= 0) continue;
                    Property<?> p = block.getStateManager().getProperty(kv.substring(0, eq));
                    if (p != null) st = with(st, p, kv.substring(eq + 1));
                }
            }
            return st;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Blocks from newer Minecraft versions (e.g. pale oak from 1.21.4) don't exist in 1.21.1: they are replaced by the
     * closest 1.21.1 block, keeping the properties that still fit (stairs keep their direction etc.).
     * Returns the text unchanged when the block exists or nothing fits.
     */
    public static String compat(String text) {
        int br = text.indexOf('[');
        String id = br < 0 ? text : text.substring(0, br);
        String props = br < 0 ? "" : text.substring(br);
        try { if (Registries.BLOCK.containsId(Identifier.of(id))) return text; } catch (Exception e) { return text; }
        String r = newerBlock(id);
        return r == null ? text : r + props;
    }

    /** True if the block of this state text exists in this game (after {@link #compat}). */
    public static boolean known(String text) {
        try {
            String t = compat(text);
            int br = t.indexOf('[');
            return Registries.BLOCK.containsId(Identifier.of(br < 0 ? t : t.substring(0, br)));
        } catch (Exception e) { return false; }
    }

    /** Replacement id for a block added after 1.21.1, or null. */
    public static String newerBlock(String id) {
        String ns = "minecraft:";
        if (!id.contains(":")) id = ns + id;
        if (!id.startsWith(ns)) return null;
        String n = id.substring(ns.length());
        String r = switch (n) {
            // 1.21.4 pale garden
            case "pale_moss_block" -> "moss_block";
            case "pale_moss_carpet" -> "moss_carpet";
            case "pale_hanging_moss" -> "hanging_roots";
            case "creaking_heart" -> "stripped_birch_log";
            case "open_eyeblossom", "closed_eyeblossom" -> "white_tulip";
            case "potted_open_eyeblossom", "potted_closed_eyeblossom" -> "potted_white_tulip";
            case "resin_block" -> "orange_terracotta";
            case "resin_clump" -> "glow_lichen";
            case "resin_bricks", "chiseled_resin_bricks" -> "bricks";
            case "resin_brick_stairs" -> "brick_stairs";
            case "resin_brick_slab" -> "brick_slab";
            case "resin_brick_wall" -> "brick_wall";
            // 1.21.5
            case "leaf_litter", "wildflowers" -> "pink_petals";
            case "bush", "firefly_bush" -> "fern";
            case "short_dry_grass", "tall_dry_grass" -> "dead_bush";
            case "cactus_flower" -> "poppy";
            case "test_block", "test_instance_block" -> "structure_block";
            // 1.21.6
            case "dried_ghast" -> "skeleton_skull";
            // 1.21.9 copper age and renames
            case "iron_chain" -> "chain";
            case "copper_torch" -> "torch";
            case "copper_wall_torch" -> "wall_torch";
            default -> null;
        };
        if (r != null) return ns + r;
        if (n.contains("pale_oak")) return ns + n.replace("pale_oak", "birch");
        String base = n.replace("waxed_", "").replace("weathered_", "").replace("exposed_", "").replace("oxidized_", "");
        if (base.equals("copper_chest")) return ns + "chest";
        if (base.equals("copper_golem_statue")) return ns + "lightning_rod";
        if (base.equals("copper_lantern")) return ns + "lantern";
        if (base.equals("copper_bars")) return ns + "iron_bars";
        if (base.equals("copper_chain")) return ns + "chain";
        if (base.equals("lightning_rod")) return ns + "lightning_rod";
        if (n.endsWith("_shelf")) return ns + "bookshelf";
        return null;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState with(BlockState st, Property p, String value) {
        Optional o = p.parse(value);
        return o.isPresent() ? (BlockState) st.with(p, (Comparable) o.get()) : st;
    }

    /** In the mirror the left half of a double chest is the right one (the game leaves the halves as they are, and the pair falls apart). */
    private static BlockState mirror(BlockState st, BlockMirror m) {
        st = st.mirror(m);
        if (st.contains(net.minecraft.state.property.Properties.CHEST_TYPE))
            st = st.with(net.minecraft.state.property.Properties.CHEST_TYPE, st.get(net.minecraft.state.property.Properties.CHEST_TYPE).getOpposite());
        return st;
    }

    /** Same order as the shape transform: quarter turns clockwise, then mirror X (east-west), then mirror Z. */
    public static BlockState transform(BlockState st, int turn, boolean mirrorX, boolean mirrorZ) {
        if (st == null) return null;
        try {
            BlockRotation[] rots = BlockRotation.values();   // NONE, CLOCKWISE_90, CLOCKWISE_180, COUNTERCLOCKWISE_90
            BlockMirror[] mirrors = BlockMirror.values();    // NONE, LEFT_RIGHT, FRONT_BACK
            if ((turn & 3) != 0) st = st.rotate(rots[turn & 3]);
            if (mirrorX) st = mirror(st, mirrors[2]);
            if (mirrorZ) st = mirror(st, mirrors[1]);
        } catch (Exception ignored) {
        }
        return st;
    }
}
