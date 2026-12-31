package dev.poxshapes;

import dev.poxshapes.shape.Shape;
import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;

import java.util.ArrayList;
import java.util.List;

/** Material list of a shape with what you carry and what is in your chests; also the shopping list text. */
public final class Materials {
    private Materials() {}

    public static final class Row {
        public int pv, total, left, have, chest, chests;
        public String name, sourceId, itemId;
        public Object block;
        /** Not a block: an item frame, an armour stand or something in it. */
        public Item item;
        /** Still to get after the inventory (and the chests). */
        public int toGet() { return Math.max(0, left - have); }
        public int toGetAfterChests() { return Math.max(0, left - have - chest); }
    }

    public static List<Row> rows(Shape s, boolean layerOnly) {
        List<Row> out = new ArrayList<>();
        if (s == null || s.rt.palette == null) return out;
        int[] r = layerOnly ? ShapeManager.layerRange() : null;
        int[][] m = r == null ? Stats.materials(s) : Stats.materials(s, r[0], r[1]);
        var inv = Inv.counts();
        for (int[] q : m) {
            Row row = new Row();
            row.pv = q[0]; row.total = q[1]; row.left = q[2];
            row.name = s.rt.paletteNames != null && q[0] < s.rt.paletteNames.length && s.rt.paletteNames[q[0]] != null ? s.rt.paletteNames[q[0]] : "?";
            row.block = s.rt.paletteBlocks != null && q[0] < s.rt.paletteBlocks.length ? s.rt.paletteBlocks[q[0]] : null;
            String src = s.rt.paletteSource != null && q[0] < s.rt.paletteSource.length ? s.rt.paletteSource[q[0]] : null;
            if (src != null) { int br = src.indexOf('['); row.sourceId = br < 0 ? src : src.substring(0, br); }
            if (row.block instanceof Block b) {
                Item it = dev.poxshapes.route.Tools.item(b);
                String made = dev.poxshapes.route.Tools.madeOf(b);
                if (made != null) row.name += " (" + made + ")";
                if (it != null) {
                    row.itemId = Registries.ITEM.getId(it).toString();
                    row.have = inv.getOrDefault(row.itemId, 0);
                    int[] c = Chests.count(row.itemId);
                    row.chest = c[0]; row.chests = c[1];
                }
            }
            out.add(row);
        }
        // item frames, armour stands, paintings and what is in and on them
        if (r == null) for (var e : Details.items(s).entrySet()) {
            Row row = new Row();
            row.pv = -1; row.total = e.getValue()[0]; row.left = e.getValue()[1];
            row.item = e.getKey();
            row.itemId = Registries.ITEM.getId(row.item).toString();
            row.name = row.item.getName().getString();
            row.have = inv.getOrDefault(row.itemId, 0);
            int[] c = Chests.count(row.itemId);
            row.chest = c[0]; row.chests = c[1];
            out.add(row);
        }
        return out;
    }

    /** Text for the clipboard / a file: everything still to get. */
    public static String shoppingList(Shape s, List<Row> rows, boolean useChests) {
        StringBuilder b = new StringBuilder();
        b.append("Shopping list - ").append(s.name).append(Part.on(s) ? " (" + Part.label(s) + ")" : "").append('\n');
        int total = 0;
        for (Row r : rows) {
            int n = useChests ? r.toGetAfterChests() : r.toGet();
            if (n <= 0) continue;
            total += n;
            b.append(String.format(java.util.Locale.US, "%,7d  %-28s %s%n", n, r.name, stacks(n)));
        }
        if (total == 0) b.append("Nothing to get - you have everything.\n");
        else b.append(String.format(java.util.Locale.US, "Total: %,d blocks (%s)%n", total, stacks(total)));
        return b.toString();
    }

    public static String stacks(int n) {
        if (n >= 1728) return String.format(java.util.Locale.US, "%.1f shulker boxes", n / 1728.0);
        int st = n / 64, rest = n % 64;
        return st > 0 ? st + " x 64" + (rest > 0 ? " + " + rest : "") : n + "";
    }
}
