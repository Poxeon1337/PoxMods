package dev.poxshapes.render;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.poxshapes.Details;
import dev.poxshapes.PoxShapes;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.block.Block;
import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.render.*;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.render.model.json.ModelOverrideList;
import net.minecraft.client.render.model.json.ModelTransformation;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.fluid.FluidState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockRenderView;
import net.minecraft.world.EmptyBlockView;
import net.minecraft.world.LightType;
import net.minecraft.world.biome.ColorResolver;
import net.minecraft.world.chunk.light.LightingProvider;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A build that grows before your eyes, drawn like real blocks and only on your screen, so it works in Survival and on
 * every server. The blocks are put in the order they appear and joined to small groups; a new group drops into place.
 */
public final class Timelapse implements AutoCloseable {
    public static final String[] ORDERS = {"Layer by layer", "Walls first, details last", "From the middle", "From one side", "Row by row"};
    /** What is playing now (the guides are not drawn meanwhile). */
    public static Timelapse active;

    /** Seconds a group needs to drop into place. */
    private static final double FALL = 0.38;

    public final int size, groups;
    /** Box of the build: x0, y0, z0, x1, y1, z1 (blocks). */
    public final int[] box;
    private final long[] pos;
    private final BlockState[] states;
    private final Long2IntOpenHashMap rank;
    private final Mesh[] solid, clear;
    private final int[] topOf;
    private final List<Object[]> entities = new ArrayList<>();       // {group, block entity}
    private final List<Details.Place> details;
    private int built;

    /** Set every frame by the screen: seconds since the start, seconds the building takes, and where it is shown. */
    public double at, length = 20;
    public int dx, dy, dz;

    public Timelapse(Map<Long, BlockState> blocks, List<Details.Place> details, int order, double yaw) {
        this.details = details;
        size = blocks.size();
        pos = new long[size];
        int i = 0;
        box = new int[]{Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (long k : blocks.keySet()) {
            pos[i++] = k;
            int x = BlockPos.unpackLongX(k), y = BlockPos.unpackLongY(k), z = BlockPos.unpackLongZ(k);
            box[0] = Math.min(box[0], x); box[1] = Math.min(box[1], y); box[2] = Math.min(box[2], z);
            box[3] = Math.max(box[3], x); box[4] = Math.max(box[4], y); box[5] = Math.max(box[5], z);
        }
        sort(blocks, order, yaw);
        states = new BlockState[size];
        groups = Math.max(1, Math.min(size, Math.min(700, Math.max(60, size / 6))));
        rank = new Long2IntOpenHashMap(size);
        rank.defaultReturnValue(-1);
        topOf = new int[groups];
        int top = box[1];
        for (i = 0; i < size; i++) {
            states[i] = blocks.get(pos[i]);
            int g = group(i);
            rank.put(pos[i], i);
            top = Math.max(top, BlockPos.unpackLongY(pos[i]));
            topOf[g] = top;
        }
        solid = new Mesh[groups];
        clear = new Mesh[groups];
    }

    private int group(int i) { return (int) ((long) i * groups / size); }

    private void sort(Map<Long, BlockState> blocks, int order, double yaw) {
        double cx = (box[0] + box[3]) / 2.0, cy = box[1], cz = (box[2] + box[5]) / 2.0, sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw));
        long[][] key = new long[size][];
        for (int i = 0; i < size; i++) {
            int x = BlockPos.unpackLongX(pos[i]), y = BlockPos.unpackLongY(pos[i]), z = BlockPos.unpackLongZ(pos[i]);
            double ang = (Math.atan2(z - cz, x - cx) / (2 * Math.PI) + 1.5 + y * 0.13) % 1;       // once round, every layer a little further
            double v = switch (order) {
                case 1 -> kind(blocks.get(pos[i])) * 1e6 + (y - cy) * 1000 + ang * 999;
                case 2 -> Math.sqrt((x - cx) * (x - cx) + (z - cz) * (z - cz) + (y - cy) * (y - cy) * 1.4) * 1000 + ang * 100;
                case 3 -> (((x - cx) * cos + (z - cz) * sin) + 4096) * 1000 + (y - cy) * 6;
                case 4 -> (y - cy) * 1e6 + (z - box[2]) * 1000 + ((z & 1) == 0 ? x - box[0] : box[3] - x);
                default -> (y - cy) * 1000 + ang * 999;
            };
            key[i] = new long[]{(long) (v * 16), pos[i]};
        }
        java.util.Arrays.sort(key, (a, b) -> a[0] != b[0] ? Long.compare(a[0], b[0]) : Long.compare(a[1], b[1]));
        for (int i = 0; i < size; i++) pos[i] = key[i][1];
    }

    private static int kind(BlockState st) {
        if (st.isOpaqueFullCube(EmptyBlockView.INSTANCE, BlockPos.ORIGIN)) return 0;
        Block b = st.getBlock();
        return b instanceof net.minecraft.block.StairsBlock || b instanceof net.minecraft.block.SlabBlock || b instanceof net.minecraft.block.WallBlock ? 1
                : b instanceof net.minecraft.block.TransparentBlock || b instanceof net.minecraft.block.PaneBlock || b instanceof net.minecraft.block.LeavesBlock ? 2 : 3;
    }

    // ================================================================== meshes
    public boolean ready() { return built >= groups; }

    /** 0 .. 1 of the preparation. */
    public double prepared() { return built / (double) groups; }

    /** Makes meshes for so long. */
    public void prepare(long nanos) {
        long end = System.nanoTime() + nanos;
        while (built < groups && System.nanoTime() < end) { mesh(built); built++; }
    }

    private void mesh(int g) {
        MinecraftClient mc = MinecraftClient.getInstance();
        var brm = mc.getBlockRenderManager();
        int from = (int) (((long) g * size + groups - 1) / groups), to = (int) (((long) (g + 1) * size + groups - 1) / groups);
        try (BufferAllocator a = new BufferAllocator(1 << 16); BufferAllocator b = new BufferAllocator(1 << 12)) {
            BufferBuilder sb = new BufferBuilder(a, Mesh.quads(), VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL), cb = new BufferBuilder(b, Mesh.quads(), VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL);
            MatrixStack ms = new MatrixStack();
            Full full = new Full(mc);
            Random r = Random.create();
            for (int i = from; i < to && i < size; i++) {
                BlockState st = states[i];
                BlockPos p = BlockPos.fromLong(pos[i]);
                try {
                    FluidState f = st.getFluidState();
                    if (!f.isEmpty()) {
                        boolean see = RenderLayers.getFluidLayer(f) == RenderLayer.getTranslucent();
                        brm.renderFluid(p, new Early(full, g), new Moved(see ? cb : sb, p.getX() - (p.getX() & 15) - box[0], p.getY() - (p.getY() & 15) - box[1], p.getZ() - (p.getZ() & 15) - box[2]), st, f);
                    }
                    if (st.getRenderType() == BlockRenderType.MODEL) {
                        boolean see = RenderLayers.getBlockLayer(st) == RenderLayer.getTranslucent();
                        ms.push();
                        ms.translate(p.getX() - box[0], p.getY() - box[1], p.getZ() - box[2]);
                        // light and shade from the whole build, but only faces that are covered already are left out
                        brm.getModelRenderer().render(full, new Open(brm.getModel(st), new Early(full, g), st, p), st, p, ms, see ? cb : sb, false, r, st.getRenderingSeed(p), OverlayTexture.DEFAULT_UV);
                        ms.pop();
                    }
                    // signs, banners, chests, pots ... are drawn by their own renderers
                    if (st.getBlock() instanceof BlockEntityProvider q && entities.size() < 1500) {
                        BlockEntity be = q.createBlockEntity(p, st);
                        if (be != null && mc.getBlockEntityRenderDispatcher().get(be) != null) {
                            be.setWorld(mc.world);
                            for (Details.Place d : details) if (d.extra.ofBlock() && d.nbt != null && d.pos.equals(p)) be.read(d.nbt, mc.world.getRegistryManager());
                            entities.add(new Object[]{g, be});
                        }
                    }
                } catch (Throwable t) {
                    if (!warned) { warned = true; PoxShapes.LOG.warn("PoxShapes: time-lapse leaves out {}: {}", st, t.toString()); }
                    while (!ms.isEmpty()) ms.pop();
                }
            }
            solid[g] = upload(sb);
            clear[g] = upload(cb);
        }
    }

    private boolean warned;

    private static Mesh upload(BufferBuilder b) {
        BuiltBuffer d = b.endNullable();
        if (d == null) return null;
        Mesh m = new Mesh();
        m.upload(d);
        return m;
    }

    // ================================================================== drawing
    /** Groups that are there (or on their way) at a time. */
    private double shown() { return length <= 0 ? groups : at / length * groups; }

    /** The highest block that is there, for the camera. */
    public int top() {
        int n = (int) Math.min(groups - 1, Math.max(0, shown()));
        return topOf[n] + dy;
    }

    public static void render(WorldRenderContext ctx) {
        Timelapse t = active;
        if (t == null || !t.ready()) return;
        try { t.draw(ctx); } catch (Throwable e) {
            PoxShapes.LOG.error("PoxShapes: time-lapse failed", e);
            active = null;
        }
    }

    private void draw(WorldRenderContext ctx) {
        Vec3d cam = ctx.camera().getPos();
        Matrix4f view = ctx.positionMatrix(), proj = ctx.projectionMatrix();
        double n = shown(), each = length / groups;
        int last = (int) Math.min(groups, Math.ceil(n));
        ShaderProgram cut = GameRenderer.getRenderTypeCutoutMippedProgram(), tr = GameRenderer.getRenderTypeTranslucentProgram();
        if (cut == null || tr == null) return;
        try {
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            RenderSystem.setShaderTexture(0, SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
            ctx.lightmapTextureManager().enable();
            RenderSystem.setShader(GameRenderer::getRenderTypeCutoutMippedProgram);
            if (cut.chunkOffset != null) cut.chunkOffset.set(0f, 0f, 0f);
            for (int g = 0; g < last; g++) if (solid[g] != null) solid[g].draw(at(view, cam, g, each), proj, cut);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(false);
            RenderSystem.setShader(GameRenderer::getRenderTypeTranslucentProgram);
            if (tr.chunkOffset != null) tr.chunkOffset.set(0f, 0f, 0f);
            for (int g = 0; g < last; g++) if (clear[g] != null) clear[g].draw(at(view, cam, g, each), proj, tr);
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            ctx.lightmapTextureManager().disable();
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (ctx.consumers() == null || ctx.matrixStack() == null) return;
        MatrixStack ms = ctx.matrixStack();
        for (Object[] e : entities) {
            int g = (Integer) e[0];
            if (g >= last) continue;
            BlockEntity be = (BlockEntity) e[1];
            ms.push();
            ms.translate(be.getPos().getX() + dx - cam.x, be.getPos().getY() + dy + drop(g, each) - cam.y, be.getPos().getZ() + dz - cam.z);
            try { mc.getBlockEntityRenderDispatcher().renderEntity(be, ms, ctx.consumers(), 0xF000F0, OverlayTexture.DEFAULT_UV); } catch (Throwable ignored) {}
            ms.pop();
        }
        // frames, stands and paintings come last
        if (at < length || mc.world == null) return;
        for (Details.Place d : details) {
            var en = d.entity(mc.world);
            if (en == null) continue;
            try {
                mc.getEntityRenderDispatcher().render(en, en.getX() + dx - cam.x, en.getY() + dy - cam.y, en.getZ() + dz - cam.z, en.getYaw(), ctx.tickCounter().getTickDelta(false), ms, ctx.consumers(), 0xF000F0);
            } catch (Throwable ignored) {}
        }
    }

    /** How far above its place a group still is. */
    private double drop(int g, double each) {
        double t = (at - g * each) / FALL;
        if (t >= 1) return 0;
        t = Math.max(0, t);
        return (1 - t) * (1 - t) * (1 - t) * 2.2;
    }

    private Matrix4f at(Matrix4f view, Vec3d cam, int g, double each) {
        return new Matrix4f(view).translate((float) (box[0] + dx - cam.x), (float) (box[1] + dy + drop(g, each) - cam.y), (float) (box[2] + dz - cam.z));
    }

    @Override
    public void close() {
        if (active == this) active = null;
        for (Mesh m : solid) if (m != null) m.close();
        for (Mesh m : clear) if (m != null) m.close();
    }

    // ================================================================== the build as a world of its own
    private class Full implements BlockRenderView {
        final MinecraftClient mc;
        Full(MinecraftClient mc) { this.mc = mc; }
        @Override public BlockState getBlockState(BlockPos p) { int i = rank.get(p.asLong()); return i < 0 ? Blocks.AIR.getDefaultState() : states[i]; }
        @Override public BlockEntity getBlockEntity(BlockPos p) { return null; }
        @Override public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
        @Override public float getBrightness(Direction d, boolean shaded) { return mc.world.getBrightness(d, shaded); }
        @Override public LightingProvider getLightingProvider() { return mc.world.getLightingProvider(); }
        @Override public int getColor(BlockPos p, ColorResolver r) { return mc.world.getColor(p, r); }
        @Override public int getLightLevel(LightType t, BlockPos p) { return t == LightType.SKY ? 15 : 0; }
        @Override public int getBaseLightLevel(BlockPos p, int darkness) { return 15 - darkness; }
        @Override public boolean isSkyVisible(BlockPos p) { return true; }
        @Override public int getHeight() { return mc.world.getHeight(); }
        @Override public int getBottomY() { return mc.world.getBottomY(); }
    }

    /** Only what is there when this group lands. */
    private final class Early extends Full {
        final int g;
        Early(Full f, int g) { super(f.mc); this.g = g; }
        @Override public BlockState getBlockState(BlockPos p) { int i = rank.get(p.asLong()); return i < 0 || group(i) > g ? Blocks.AIR.getDefaultState() : states[i]; }
    }

    /** A block model without the faces that are covered when the block lands. */
    private record Open(BakedModel m, Early w, BlockState own, BlockPos p) implements BakedModel {
        @Override public List<BakedQuad> getQuads(BlockState st, Direction d, Random r) {
            if (d != null && !Block.shouldDrawSide(own, w, p, d, p.offset(d))) return List.of();
            return m.getQuads(st, d, r);
        }
        @Override public boolean useAmbientOcclusion() { return m.useAmbientOcclusion(); }
        @Override public boolean hasDepth() { return m.hasDepth(); }
        @Override public boolean isSideLit() { return m.isSideLit(); }
        @Override public boolean isBuiltin() { return m.isBuiltin(); }
        @Override public Sprite getParticleSprite() { return m.getParticleSprite(); }
        @Override public ModelTransformation getTransformation() { return m.getTransformation(); }
        @Override public ModelOverrideList getOverrides() { return m.getOverrides(); }
    }

    /** Fluids are written relative to their chunk section: moved to where the build starts. */
    private record Moved(VertexConsumer to, float x, float y, float z) implements VertexConsumer {
        @Override public VertexConsumer vertex(float a, float b, float c) { to.vertex(a + x, b + y, c + z); return this; }
        @Override public VertexConsumer color(int r, int g, int b, int a) { to.color(r, g, b, a); return this; }
        @Override public VertexConsumer texture(float u, float v) { to.texture(u, v); return this; }
        @Override public VertexConsumer overlay(int u, int v) { to.overlay(u, v); return this; }
        @Override public VertexConsumer light(int u, int v) { to.light(u, v); return this; }
        @Override public VertexConsumer normal(float a, float b, float c) { to.normal(a, b, c); return this; }
    }
}
