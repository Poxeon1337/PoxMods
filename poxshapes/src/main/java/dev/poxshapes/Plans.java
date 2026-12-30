package dev.poxshapes;

import dev.poxshapes.api.PoxShapesApi;
import dev.poxshapes.shape.Blueprint;
import dev.poxshapes.shape.Shape;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What other mods can ask for through {@link PoxShapesApi}: the marked area, block mixes, a plan made of given blocks. */
public final class Plans {
    private Plans() {}

    // ------------------------------------------------------------------ area
    public static int[] markedArea() {
        int[] a = ShapeManager.markA, b = ShapeManager.markB;
        if (a == null || b == null) return null;
        return new int[]{Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2]), Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2])};
    }

    public static void markArea(int[] box) {
        ShapeManager.markA = box == null ? null : new int[]{box[0], box[1], box[2]};
        ShapeManager.markB = box == null ? null : new int[]{box[3], box[4], box[5]};
    }

    // ------------------------------------------------------------------ mixes
    private static PoxShapesApi.Mix mix(Palettes.Pal p) {
        return new PoxShapesApi.Mix(List.copyOf(p.blocks), List.copyOf(p.weights), p.pattern);
    }

    private static Palettes.Pal pal(PoxShapesApi.Mix m) {
        Palettes.Pal p = new Palettes.Pal("Own blocks");
        p.blocks.addAll(m.blocks());
        for (int i = 0; i < m.blocks().size(); i++) p.weights.add(i < m.weights().size() ? Math.max(0, m.weights().get(i)) : 1);
        p.pattern = Math.max(0, Math.min(Palettes.PATTERNS.length - 1, m.pattern()));
        return p;
    }

    public static Map<String, PoxShapesApi.Mix> mixes() {
        Map<String, PoxShapesApi.Mix> out = new LinkedHashMap<>();
        for (Palettes.Pal p : Palettes.all()) if (!p.blocks.isEmpty()) out.putIfAbsent(p.name, mix(p));
        return out;
    }

    public static String write(PoxShapesApi.Mix m) { return m == null ? null : Palettes.inline(pal(m)); }

    public static PoxShapesApi.Mix read(String text) { return Palettes.isInline(text) ? mix(Palettes.parseInline(text)) : null; }

    public static PoxShapesApi.MixPicker picker(PoxShapesApi.Mix m, int[] box, long seed) {
        Palettes.Pal p = pal(m);       // an own copy that nobody changes any more: may be asked on any thread
        int[] b = box.clone();
        return (x, y, z) -> Palettes.pick(p, x, y, z, b, seed);
    }

    // ------------------------------------------------------------------ plans
    public static String show(String name, List<PoxShapesApi.Spot> blocks, boolean inPlace) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return "You are not in a world";
        if (blocks == null || blocks.isEmpty()) return "There is no block to build";
        name = name == null || name.isBlank() ? "Plan" : name.trim();
        Blueprint.Builder b = new Blueprint.Builder();
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = x0, z1 = x1;
        Map<net.minecraft.block.BlockState, Object[]> known = new java.util.IdentityHashMap<>();
        for (PoxShapesApi.Spot s : blocks) {
            Object[] k = known.computeIfAbsent(s.state(), st -> {
                int color;
                try { color = st.getMapColor(mc.world, BlockPos.ORIGIN).color; } catch (Exception e) { color = 0; }
                return new Object[]{dev.poxshapes.render.BlockStates.toText(st), color == 0 ? 0x9CA3AF : color};
            });
            b.add(s.x(), s.y(), s.z(), (String) k[0], (Integer) k[1]);
            x0 = Math.min(x0, s.x()); x1 = Math.max(x1, s.x()); z0 = Math.min(z0, s.z()); z1 = Math.max(z1, s.z());
        }
        int cx = Math.floorDiv(x0 + x1, 2), cz = Math.floorDiv(z0 + z1, 2), y = b.minY();
        try {
            Blueprint.save(b.build(name, cx, cz));
        } catch (Exception e) {
            PoxShapes.LOG.warn("Could not save the plan {}: {}", name, e.toString());
            return "Could not save the blueprint";
        }
        Shape s = null;
        if (inPlace) for (Shape o : new ArrayList<>(ShapeManager.shapes))       // made again: the same plan, not a second one
            if (o.type.id.equals("blueprint") && o.blueprint.equalsIgnoreCase(name) && ShapeManager.inThisDim(o) && !o.locked) s = o;
        ShapeManager.blueprintChanged(name);
        if (s == null) s = ShapeManager.placeBlueprint(name);
        if (s == null) return "Could not place the plan";
        if (inPlace) {
            s.x = cx; s.y = y; s.z = cz;
            s.turn = 0; s.mirrorX = s.mirrorZ = false; s.rep = 1;
            s.visible = true;
            s.alone = true;
            ShapeManager.changed(s, true);
        }
        ShapeManager.select(ShapeManager.shapes.indexOf(s));
        return null;
    }
}
