package dev.poxshapes;

import com.google.gson.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.EnderChestBlockEntity;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.ScreenHandlerProvider;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Chest memory: when you open a chest, barrel, shulker box ... its contents are remembered (per world and
 * dimension). The material list shows how many of a block are in your chests, and chests holding missing
 * materials can be highlighted in the world.
 */
public final class Chests {
    private Chests() {}

    /** One remembered container. */
    public static final class Box {
        public final String dim;
        public final int x, y, z;
        public final Map<String, Integer> items = new LinkedHashMap<>();
        public long time;
        boolean ender;
        Box(String dim, int x, int y, int z) { this.dim = dim; this.x = x; this.y = y; this.z = z; }
    }

    private static final Map<String, Box> boxes = new LinkedHashMap<>();
    private static String loadedWorld;
    private static int[] openPos;
    private static String openDim;
    private static int snapshotTicks;
    private static boolean dirty;
    private static long saveAt;

    static String key(String dim, int x, int y, int z) { return dim + "|" + x + "|" + y + "|" + z; }

    public static Collection<Box> all() { return mem().values(); }

    // ------------------------------------------------------------------ PoxInventory
    /** PoxInventory already remembers every opened container: when it is installed, its memory is used instead of ours. */
    public static final boolean FROM_POXINVENTORY = FabricLoader.getInstance().isModLoaded("poxinventory");
    private static final Map<String, Box> external = new LinkedHashMap<>();
    private static long externalAt;

    private static Map<String, Box> mem() {
        if (!FROM_POXINVENTORY) return boxes;
        long now = System.currentTimeMillis();
        if (now - externalAt > 2000) { externalAt = now; readPoxInventory(); }
        return external;
    }

    /** Reads PoxInventory's storage memory through {@code PoxStorage} (no dependency between the mods). */
    private static void readPoxInventory() {
        external.clear();
        try {
            for (dev.poxshapes.core.PoxStorage.Container c : dev.poxshapes.core.PoxStorage.containers()) {
                if (c.dimension() == null || c.dimension().startsWith("*")) continue;
                Box b = new Box(c.dimension(), c.x(), c.y(), c.z());
                b.time = c.seenAt();
                c.items().forEach((id, n) -> { if (id != null && n > 0) b.items.merge(id, n, Integer::sum); });
                external.put(key(c.dimension(), c.x(), c.y(), c.z()), b);
            }
        } catch (Throwable t) {
            PoxShapes.LOG.debug("PoxShapes: could not read the storage memory: {}", t.toString());
        }
    }

    static void tick(MinecraftClient mc) {
        String world = ShapeManager.worldKey;
        if (world != null && !world.equals(loadedWorld)) load(world);
        if (mc.player == null || mc.world == null) { openPos = null; usedPos = null; return; }
        if (mc.currentScreen instanceof ScreenHandlerProvider<?> sp && Settings.chestMemory && !FROM_POXINVENTORY) {
            // only what opened because a container was clicked just now: menus of a server come by themselves
            if (openPos == null && usedPos != null && System.currentTimeMillis() - usedAt < 2500 && usedDim.equals(ShapeManager.currentDim())) {
                openPos = usedPos;
                openDim = usedDim;
                snapshotTicks = 0;
            }
            usedPos = null;
            if (openPos != null && (snapshotTicks++ % 5) == 2) snapshot(sp.getScreenHandler());
        } else {
            openPos = null;
        }
        if (!FROM_POXINVENTORY && !boxes.isEmpty() && ++ticks % 40 == 0) forgetGone(mc.world);
        if (dirty && System.currentTimeMillis() > saveAt) save();
    }

    private static int[] usedPos;
    private static String usedDim = "";
    private static long usedAt;
    private static int ticks;

    /** A block was clicked (client side); its menu opens when the server answers. */
    static void used(World w, BlockPos p) {
        if (FROM_POXINVENTORY) return;
        BlockState st = w.getBlockState(p);
        BlockEntity be = w.getBlockEntity(p);
        // blocks of other mods do not always say that they hold items
        boolean holds = be instanceof Inventory || be instanceof EnderChestBlockEntity
                || be != null && !Registries.BLOCK.getId(st.getBlock()).getNamespace().equals("minecraft");
        if (!holds) { usedPos = null; return; }
        if (st.getBlock() instanceof ChestBlock && st.get(ChestBlock.CHEST_TYPE) != ChestType.SINGLE) {
            // both halves of a double chest are one container, remembered at the smaller place
            BlockPos o = p.offset(ChestBlock.getFacing(st));
            BlockPos first = o.getX() < p.getX() || o.getZ() < p.getZ() ? o : p, second = first == p ? o : p;
            if (boxes.remove(key(ShapeManager.currentDim(), second.getX(), second.getY(), second.getZ())) != null) dirty = true;
            p = first;
        } else if (be instanceof EnderChestBlockEntity) {
            // every ender chest has the same things in it: only the last one counts
            dirty |= boxes.values().removeIf(b -> b.ender);
        }
        usedPos = new int[]{p.getX(), p.getY(), p.getZ()};
        usedDim = ShapeManager.currentDim();
        usedEnder = be instanceof EnderChestBlockEntity;
        usedAt = System.currentTimeMillis();
    }

    private static boolean usedEnder;

    /** Containers that are not there any more (only where the world is loaded). */
    private static void forgetGone(World w) {
        String dim = ShapeManager.currentDim();
        boolean any = boxes.values().removeIf(b -> b.dim.equals(dim) && w.isChunkLoaded(b.x >> 4, b.z >> 4) && !w.getBlockState(new BlockPos(b.x, b.y, b.z)).hasBlockEntity());
        if (any) { dirty = true; saveAt = System.currentTimeMillis() + 3000; }
    }

    private static void snapshot(ScreenHandler h) {
        if (h == null || h.slots == null) return;
        Map<String, Integer> items = new LinkedHashMap<>();
        int containerSlots = 0;
        for (Slot s : h.slots) {
            if (s == null || s.inventory instanceof PlayerInventory) continue;
            containerSlots++;
            ItemStack st = s.getStack();
            if (st == null || st.isEmpty()) continue;
            items.merge(Registries.ITEM.getId(st.getItem()).toString(), st.getCount(), Integer::sum);
        }
        if (containerSlots == 0) return;          // e.g. the player's own crafting screen
        String k = key(openDim, openPos[0], openPos[1], openPos[2]);
        Box b = boxes.computeIfAbsent(k, q -> new Box(openDim, openPos[0], openPos[1], openPos[2]));
        b.ender = usedEnder;
        if (!b.items.equals(items)) {
            b.items.clear();
            b.items.putAll(items);
            dirty = true;
            saveAt = System.currentTimeMillis() + 3000;
        }
        b.time = System.currentTimeMillis();
    }

    /** Total count of an item in remembered containers of this dimension, and how many containers hold it. */
    public static int[] count(String itemId) {
        String dim = ShapeManager.currentDim();
        int n = 0, c = 0;
        for (Box b : mem().values()) {
            if (!b.dim.equals(dim)) continue;
            Integer v = b.items.get(itemId);
            if (v != null && v > 0) { n += v; c++; }
        }
        return new int[]{n, c};
    }

    /** Containers in this dimension that hold any of the items. */
    public static List<Box> holding(Set<String> itemIds) {
        List<Box> l = new ArrayList<>();
        if (itemIds.isEmpty()) return l;
        String dim = ShapeManager.currentDim();
        for (Box b : mem().values()) {
            if (!b.dim.equals(dim)) continue;
            for (String id : itemIds) if (b.items.getOrDefault(id, 0) > 0) { l.add(b); break; }
        }
        return l;
    }

    public static void forgetAll() {
        boxes.clear();
        dirty = true;
        saveAt = 0;
        save();
    }

    public static int size() { return mem().size(); }

    // ------------------------------------------------------------------ files
    private static Path file(String world) {
        return FabricLoader.getInstance().getConfigDir().resolve("poxshapes").resolve("chests").resolve(world.replaceAll("[^A-Za-z0-9._-]", "_") + ".json");
    }

    private static void load(String world) {
        if (dirty && loadedWorld != null) save();
        boxes.clear();
        loadedWorld = world;
        dirty = false;
        try {
            Path f = file(world);
            if (!Files.exists(f)) return;
            JsonArray arr = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonArray();
            for (JsonElement e : arr) {
                JsonObject o = e.getAsJsonObject();
                Box b = new Box(o.get("dim").getAsString(), o.get("x").getAsInt(), o.get("y").getAsInt(), o.get("z").getAsInt());
                b.time = o.has("time") ? o.get("time").getAsLong() : 0;
                b.ender = o.has("ender");
                for (Map.Entry<String, JsonElement> it : o.getAsJsonObject("items").entrySet()) b.items.put(it.getKey(), it.getValue().getAsInt());
                boxes.put(key(b.dim, b.x, b.y, b.z), b);
            }
        } catch (Exception ex) {
            PoxShapes.LOG.warn("PoxShapes: could not read chest memory: {}", ex.toString());
        }
    }

    static void save() {
        if (loadedWorld == null) return;
        dirty = false;
        try {
            JsonArray arr = new JsonArray();
            for (Box b : boxes.values()) {
                JsonObject o = new JsonObject();
                o.addProperty("dim", b.dim);
                o.addProperty("x", b.x); o.addProperty("y", b.y); o.addProperty("z", b.z);
                o.addProperty("time", b.time);
                if (b.ender) o.addProperty("ender", true);
                JsonObject it = new JsonObject();
                for (Map.Entry<String, Integer> e : b.items.entrySet()) it.addProperty(e.getKey(), e.getValue());
                o.add("items", it);
                arr.add(o);
            }
            Path f = file(loadedWorld);
            Files.createDirectories(f.getParent());
            Files.writeString(f, arr.toString(), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            PoxShapes.LOG.warn("PoxShapes: could not save chest memory: {}", ex.toString());
        }
    }
}
