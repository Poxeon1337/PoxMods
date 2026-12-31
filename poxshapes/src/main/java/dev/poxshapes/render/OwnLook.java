package dev.poxshapes.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Blocks the game draws with a renderer of their own and textures outside the block atlas: chests, shulker boxes, beds, signs,
 * banners, heads, decorated pots, the bell in its frame ... Their renderer runs once per block state, the faces it draws are
 * kept, so a guide shows a chest (single or half of a double one, turned the right way) and not a box of planks.
 */
public final class OwnLook {
    private OwnLook() {}

    /** Faces with one texture: 8 numbers per corner (x, y, z, u, v, normal), colour per corner. Inside the block (0..1). */
    public record Part(Identifier texture, float[] v, int[] colour) {}

    /** A finished mesh and its texture. */
    public record Drawn(Identifier texture, Mesh mesh, boolean ghost) {}

    private static final Map<BlockState, List<Part>> LOOKS = new IdentityHashMap<>();
    private static final int MAX_CORNERS = 24_000;
    /** Far below the world: renderers that ask the world about their place find nothing there. */
    private static final BlockPos NOWHERE = new BlockPos(0, -4000, 0);

    /** Changes when the textures are loaded again: their places in the atlases are different then. */
    private static Object loaded;

    /** What the block's own renderer draws; empty for ordinary blocks and when it cannot be said. Render thread. */
    public static List<Part> of(BlockState st) {
        if (st == null || !(st.getBlock() instanceof BlockEntityProvider)) return List.of();
        MinecraftClient mc = MinecraftClient.getInstance();
        Object now = mc.getBakedModelManager().getMissingModel();
        if (now != loaded) { LOOKS.clear(); loaded = now; }
        List<Part> l = LOOKS.get(st);
        if (l == null) {
            if (mc.world == null) return List.of();
            LOOKS.put(st, l = look(mc, st));
        }
        return l;
    }

    private static List<Part> look(MinecraftClient mc, BlockState st) {
        // blocks with a model of their own only get more to it when we know what comes (the bell, the book of a lectern)
        boolean hasModel = st.getRenderType().ordinal() == 2;
        if (hasModel && !Registries.BLOCK.getId(st.getBlock()).getNamespace().equals("minecraft")) return List.of();
        try {
            BlockEntity be = ((BlockEntityProvider) st.getBlock()).createBlockEntity(NOWHERE, st);
            if (be == null) return List.of();
            BlockEntityRenderer<BlockEntity> r = mc.getBlockEntityRenderDispatcher().get(be);
            if (r == null) return List.of();
            be.setWorld(mc.world);
            Map<Identifier, Catch> got = new LinkedHashMap<>();
            Catch none = new Catch();
            MatrixStack ms = new MatrixStack();
            if (st.getBlock() instanceof ShulkerBoxBlock && st.contains(ShulkerBoxBlock.FACING)) {
                Direction d = st.get(ShulkerBoxBlock.FACING);       // asks the world, so it always stands upright here
                ms.translate(0.5f, 0.5f, 0.5f);
                ms.multiply(d.getRotationQuaternion());
                ms.translate(-0.5f, -0.5f, -0.5f);
            }
            r.render(be, 0f, ms, layer -> {
                Identifier t = texture(layer);
                return t == null ? none : got.computeIfAbsent(t, k -> new Catch());
            }, 0xF000F0, OverlayTexture.DEFAULT_UV);
            List<Part> out = new ArrayList<>();
            int n = 0;
            for (var e : got.entrySet()) {
                Part p = e.getValue().part(e.getKey());
                if (p != null) { out.add(p); n += p.colour.length; }
            }
            return n > MAX_CORNERS ? List.of() : List.copyOf(out);
        } catch (Throwable t) {
            dev.poxshapes.PoxShapes.LOG.warn("PoxShapes: no picture of {}: {}", st, t.toString());
            return List.of();
        }
    }

    private static final Pattern TEXTURE = Pattern.compile("texture\\[Optional\\[([a-z0-9_.-]+:[a-z0-9_./-]+)]");

    /** The texture a render layer draws with (it only says so in its description), null for layers without one. */
    private static Identifier texture(RenderLayer l) {
        if (l.getDrawMode() != Mesh.quads() || !l.getVertexFormat().has(net.minecraft.client.render.VertexFormatElement.UV_0)) return null;
        Matcher m = TEXTURE.matcher(l.toString());
        return m.find() ? Identifier.tryParse(m.group(1)) : null;
    }

    /** Keeps the corners a renderer hands over. */
    private static final class Catch implements VertexConsumer {
        private float[] v = new float[8 * 24];
        private int[] c = new int[24];
        private int n = -1;

        @Override public VertexConsumer vertex(float x, float y, float z) {
            if (n + 1 >= MAX_CORNERS) return this;
            n++;
            if (n >= c.length) { v = java.util.Arrays.copyOf(v, v.length * 2); c = java.util.Arrays.copyOf(c, c.length * 2); }
            v[n * 8] = x; v[n * 8 + 1] = y; v[n * 8 + 2] = z;
            c[n] = -1;
            return this;
        }
        @Override public VertexConsumer color(int r, int g, int b, int a) { if (n >= 0) c[n] = (a << 24) | (r << 16) | (g << 8) | b; return this; }
        @Override public VertexConsumer texture(float u, float w) { if (n >= 0) { v[n * 8 + 3] = u; v[n * 8 + 4] = w; } return this; }
        @Override public VertexConsumer overlay(int u, int w) { return this; }
        @Override public VertexConsumer light(int u, int w) { return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { if (n >= 0) { v[n * 8 + 5] = x; v[n * 8 + 6] = y; v[n * 8 + 7] = z; } return this; }

        Part part(Identifier t) {
            int k = (n + 1) / 4 * 4;
            return k == 0 ? null : new Part(t, java.util.Arrays.copyOf(v, k * 8), java.util.Arrays.copyOf(c, k));
        }
    }

    // ================================================================== meshes
    /** Collects the faces of many blocks, one mesh per texture. */
    public static final class Batch implements AutoCloseable {
        private record Key(Identifier texture, boolean ghost) {}
        private final Map<Key, BufferAllocator> room = new LinkedHashMap<>();
        private final Map<Key, BufferBuilder> to = new HashMap<>();
        private final Vector3f p = new Vector3f();

        /**
         * @param at    where the block (0..1) goes
         * @param shade the sides darker than the top, like blocks in the menus
         */
        public void add(List<Part> look, Matrix4f at, boolean shade, boolean ghost, float alpha) {
            for (Part q : look) {
                Key k = new Key(q.texture, ghost);
                BufferBuilder bb = to.get(k);
                if (bb == null) {
                    BufferAllocator a = new BufferAllocator(8192);      // grows on its own when needed
                    room.put(k, a);
                    to.put(k, bb = new BufferBuilder(a, Mesh.quads(), VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL));
                }
                for (int i = 0; i < q.colour.length; i++) {
                    int o = i * 8, c = q.colour[i];
                    float nx = q.v[o + 5], ny = q.v[o + 6], nz = q.v[o + 7];
                    float f = !shade ? 1f : Math.abs(ny) > 0.7f ? ny > 0 ? 1f : 0.5f : Math.abs(nz) > Math.abs(nx) ? 0.8f : 0.6f;
                    at.transformPosition(q.v[o], q.v[o + 1], q.v[o + 2], p);
                    bb.vertex(p.x, p.y, p.z)
                            .color(Math.round(((c >> 16) & 255) * f), Math.round(((c >> 8) & 255) * f), Math.round((c & 255) * f), Math.round((c >>> 24) * alpha))
                            .texture(q.v[o + 3], q.v[o + 4]).light(0xF000F0).normal(nx, ny, nz);
                }
            }
        }

        /** Hands the meshes over (null when there are none). */
        public List<Drawn> upload() {
            List<Drawn> l = null;
            for (Key k : room.keySet()) {
                BuiltBuffer b = to.get(k).endNullable();
                if (b == null) continue;
                Mesh m = new Mesh();
                m.upload(b);
                if (l == null) l = new ArrayList<>(2);
                l.add(new Drawn(k.texture, m, k.ghost));
            }
            return l;
        }

        @Override public void close() { for (BufferAllocator a : room.values()) a.close(); }
    }

    public static void close(List<Drawn> l) { if (l != null) for (Drawn d : l) d.mesh.close(); }

    /** Draws one mesh with its own texture; the block shader is set already. Leaves the texture as it is. */
    public static void draw(Drawn d, Matrix4f mv, Matrix4f proj, ShaderProgram shader) {
        RenderSystem.setShaderTexture(0, d.texture);
        d.mesh.draw(mv, proj, shader);
    }
}
