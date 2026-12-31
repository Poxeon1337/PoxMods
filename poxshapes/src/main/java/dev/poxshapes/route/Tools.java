package dev.poxshapes.route;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;

import java.util.Set;

/** Blocks a plan wants that are made on the spot with a tool: a path with a shovel, farmland with a hoe, stripped logs with an axe. */
public final class Tools {
    private Tools() {}

    private static final Set<Block> TO_PATH = Set.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.COARSE_DIRT, Blocks.PODZOL, Blocks.MYCELIUM, Blocks.ROOTED_DIRT);
    private static final Set<Block> TO_FARM = Set.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.DIRT_PATH);

    /** What to do with the block that stands there so that it becomes the wanted one, null when it has to be replaced. */
    public static String how(Object want, Block have) {
        if (!(want instanceof Block w) || w == have) return null;
        if (w == Blocks.DIRT_PATH) return TO_PATH.contains(have) ? "Use a shovel on it" : null;
        if (w == Blocks.FARMLAND) return TO_FARM.contains(have) ? "Use a hoe on it" : null;
        if (w == Blocks.DIRT) return have == Blocks.COARSE_DIRT || have == Blocks.ROOTED_DIRT ? "Use a hoe on it" : null;
        String id = Registries.BLOCK.getId(w).toString();
        int c = id.indexOf(":stripped_");
        if (c > 0 && Registries.BLOCK.getId(have).toString().equals(id.substring(0, c + 1) + id.substring(c + 10))) return "Use an axe on it";
        return null;
    }

    /** The item one needs for a block (dirt for a path), the block's own item otherwise. */
    public static Item item(Block b) {
        if (b == Blocks.DIRT_PATH || b == Blocks.FARMLAND) return Items.DIRT;
        if (b == Blocks.WATER) return Items.WATER_BUCKET;
        if (b == Blocks.LAVA) return Items.LAVA_BUCKET;
        return b.asItem();
    }

    /** How a block that is made with a tool is named in the material list, null for all others. */
    public static String madeOf(Block b) {
        return b == Blocks.DIRT_PATH ? "dirt + shovel" : b == Blocks.FARMLAND ? "dirt + hoe" : null;
    }
}
