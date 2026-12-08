package dev.poxshapes;

import dev.poxshapes.shape.Section;
import dev.poxshapes.shape.ShapeRuntime;
import net.minecraft.block.Block;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;

/**
 * "Only one block type": the guide shows one block type clearly (the one in your hand, or one you chose) and dims
 * or hides all others. The guide beam then also looks for that block type only.
 */
public final class Focus {
    private Focus() {}

    /** Key of the focus ("minecraft:stone_bricks", or a list for "in my inventory"), or null. */
    public static String current;
    /** Block ids in focus. */
    public static java.util.Set<String> ids = java.util.Set.of();
    private static long ticks;

    static void tick(MinecraftClient mc) {
        java.util.Set<String> s = null;
        if (Settings.focusMode == 1 && mc.player != null) {
            ItemStack st = mc.player.getMainHandStack();
            if (st != null && !st.isEmpty() && st.getItem() instanceof BlockItem bi) s = java.util.Set.of(Registries.BLOCK.getId(bi.getBlock()).toString());
        } else if (Settings.focusMode == 2 && Settings.focusBlock != null && !Settings.focusBlock.isEmpty()) {
            s = new java.util.TreeSet<>(java.util.Arrays.asList(Settings.focusBlock.split(",")));   // one block or several
        } else if (Settings.focusMode == 3 && mc.player != null) {
            // "what can I build now": every block you carry (checked twice a second)
            if (ticks++ % 10 != 0 && current != null && current.startsWith("inv:")) return;
            java.util.TreeSet<String> t = new java.util.TreeSet<>();
            for (var e : Inv.counts().entrySet()) {
                try {
                    var it = Registries.ITEM.get(net.minecraft.util.Identifier.of(e.getKey()));
                    if (it instanceof BlockItem bi) t.add(Registries.BLOCK.getId(bi.getBlock()).toString());
                } catch (Exception ignored) {}
            }
            s = t;
            current = "inv:" + String.join(",", t);
            ids = t;
            return;
        }
        ids = s == null ? java.util.Set.of() : s;
        current = s == null ? null : String.join(",", s);
    }

    /** True if the palette entry is the focused block. Shapes without that block are not dimmed at all. */
    public static boolean matches(ShapeRuntime rt, int pv) {
        String f = current;
        if (f == null || rt.paletteBlocks == null) return true;
        if (!f.equals(rt.focusKey) || rt.focusMatch == null || rt.focusMatch.length != rt.paletteBlocks.length) {
            boolean[] m = new boolean[rt.paletteBlocks.length];
            boolean any = false;
            for (int i = 0; i < m.length; i++) {
                if (rt.paletteBlocks[i] instanceof Block b && ids.contains(Registries.BLOCK.getId(b).toString())) { m[i] = true; any = true; }
            }
            if (!any && Settings.focusMode != 3) java.util.Arrays.fill(m, true);
            rt.focusMatch = m;
            rt.focusKey = f;
        }
        return pv < 0 || pv >= rt.focusMatch.length || rt.focusMatch[pv];
    }

    /** True if this block of the shape is dimmed / hidden by the focus. */
    public static boolean out(ShapeRuntime rt, Section s, int i) {
        if (current == null || s.pal == null) return false;
        return !matches(rt, s.palAt(i) - 1);
    }

    /** Focus on a block (or switch it off with null). */
    public static void choose(Block b) {
        if (b == null) { Settings.focusMode = 0; Stats.toast("Focus off"); }
        else {
            Settings.focusMode = 2;
            Settings.focusBlock = Registries.BLOCK.getId(b).toString();
            Stats.toast("Focus: " + b.getName().getString());
        }
        ShapeManager.markDirty();
    }

    /** True if the block is one of the chosen ones (focus on chosen blocks). */
    public static boolean has(Block b) {
        if (b == null || Settings.focusMode != 2 || Settings.focusBlock == null || Settings.focusBlock.isEmpty()) return false;
        String id = Registries.BLOCK.getId(b).toString();
        for (String s : Settings.focusBlock.split(",")) if (s.equals(id)) return true;
        return false;
    }

    /** How many blocks are chosen (focus on chosen blocks), else 0. */
    public static int chosen() {
        return Settings.focusMode != 2 || Settings.focusBlock == null || Settings.focusBlock.isEmpty() ? 0 : Settings.focusBlock.split(",").length;
    }

    /** Adds a block to the chosen ones or takes it out again; with none left the focus goes off. */
    public static void toggle(Block b) {
        String id = Registries.BLOCK.getId(b).toString();
        java.util.TreeSet<String> t = new java.util.TreeSet<>();
        if (chosen() > 0) t.addAll(java.util.Arrays.asList(Settings.focusBlock.split(",")));
        if (!t.remove(id)) t.add(id);
        if (t.isEmpty()) { Settings.focusMode = 0; Stats.toast("Focus off"); }
        else {
            Settings.focusMode = 2;
            Settings.focusBlock = String.join(",", t);
            Stats.toast(t.size() == 1 ? "Focus: " + shown(t.first()) : "Focus: " + t.size() + " blocks");
        }
        ShapeManager.markDirty();
    }

    private static String shown(String id) {
        try { return Registries.BLOCK.get(net.minecraft.util.Identifier.of(id)).getName().getString(); } catch (Exception e) { return id; }
    }

    /** Name of the focused block for the HUD. */
    public static String name() {
        if (current == null) return null;
        if (Settings.focusMode == 3) return "what I carry (" + ids.size() + " blocks)";
        if (ids.size() > 1) return shown(ids.iterator().next()) + " + " + (ids.size() - 1) + " more";
        try {
            return Registries.BLOCK.get(net.minecraft.util.Identifier.of(current)).getName().getString();
        } catch (Exception e) { return current; }
    }
}
