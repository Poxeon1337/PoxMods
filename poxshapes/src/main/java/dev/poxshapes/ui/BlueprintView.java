package dev.poxshapes.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.poxshapes.render.BlockStates;
import dev.poxshapes.render.Mesh;
import dev.poxshapes.render.OwnLook;
import dev.poxshapes.shape.Blueprint;
import dev.poxshapes.shape.BlueprintModel;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.*;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.EmptyBlockView;
import org.joml.Matrix4f;

import java.util.*;

import static dev.poxshapes.ui.Theme.*;

/**
 * Draws a {@link BlueprintModel} as real textured blocks inside a GUI rectangle (orthographic orbit view).
 * Meshes are kept per 16^3 chunk and only rebuilt where something changed. Render thread only.
 */
public final class BlueprintView implements AutoCloseable {
    public final BlueprintModel model;
    public final BlueprintModel.View view = new BlueprintModel.View();
    /** Layer filter: blocks above cutY are hidden (or all but cutY with onlyLayer). */
    public int cutY = Integer.MAX_VALUE;
    public boolean onlyLayer;
    public boolean grid = true, showSelection = true;

    /** Hover / tool preview, set by the owner each frame. */
    public BlueprintModel.Hit hover;
    public int ghostX, ghostY, ghostZ, ghostColor;
    public boolean ghost;
    /** Block shown at the ghost position (Add tool), or null for a coloured box. */
    public BlockState ghostState;
    /** Multi-block preview (box / line / face brush, shapes, paste): cells, colour, and a version to rebuild. */
    public java.util.List<Long> previewCells = java.util.List.of();
    public int previewColor = ACCENT, previewVersion;
    private int previewBuilt = -1;
    private boolean previewEmpty = true;
    private final Mesh previewMesh = new Mesh();
    /** Screen rectangle of a marquee selection (x0, y0, x1, y1) or null. */
    public int[] marquee;
    private final Mesh ghostMesh = new Mesh();
    /** Box preview (shift + click): corners, or null. */
    public int[] box;
    public int boxColor = ACCENT;

    /** Per 16^3 chunk: textured blocks, coloured cubes, see-through blocks (glass, ice ...). */
    private final HashMap<Long, Mesh[]> chunks = new HashMap<>();
    /** Chests, signs, beds ... of the chunks: they have textures of their own. */
    private final HashMap<Long, List<OwnLook.Drawn>> own = new HashMap<>();
    private final Mesh overlay = new Mesh(), selMesh = new Mesh();
    private boolean selEmpty = true;
    private int selBuiltSel = -1, selBuiltVer = -1;
    private String filterKey = "";
    private boolean fitted;

    // palette data
    private BlockState[] states = new BlockState[0];
    private boolean[] full = new boolean[0], textured = new boolean[0], clear = new boolean[0];
    private String[] names = new String[0];
    private final Random random = Random.create(42L);

    public BlueprintView(BlueprintModel model) { this.model = model; }

    /** A view for a saved blueprint (read only use, e.g. the preview in the menu). */
    public static BlueprintView of(Blueprint b) { return new BlueprintView(BlueprintModel.of(b)); }

    // ------------------------------------------------------------------ palette
    private void palette() {
        int n = model.palette.size();
        if (states.length == n) return;
        int old = states.length;
        states = Arrays.copyOf(states, n);
        full = Arrays.copyOf(full, n);
        textured = Arrays.copyOf(textured, n);
        clear = Arrays.copyOf(clear, n);
        names = Arrays.copyOf(names, n);
        MinecraftClient mc = MinecraftClient.getInstance();
        for (int i = old; i < n; i++) {
            BlockState st = BlockStates.parse(model.palette.get(i));
            states[i] = st;
            String id = model.palette.get(i);
            int br = id.indexOf('[');
            names[i] = br < 0 ? id : id.substring(0, br);
            if (st == null) continue;
            try { names[i] = st.getBlock().getName().getString(); } catch (Exception ignored) {}
            if (st.isAir()) names[i] = "Keep empty";
            try {
                BakedModel m = mc.getBlockRenderManager().getModel(st);
                textured[i] = st.getRenderType().ordinal() == 2 && m != null && !m.isBuiltin();  // 2 = MODEL
            } catch (Exception e) { textured[i] = false; }
            try { clear[i] = textured[i] && RenderLayers.getBlockLayer(st) == RenderLayer.getTranslucent(); }
            catch (Exception e) { clear[i] = false; }
            try { full[i] = textured[i] && st.isOpaque() && st.isFullCube(EmptyBlockView.values()[0], BlockPos.ORIGIN); }
            catch (Exception e) { full[i] = false; }
        }
    }

    public BlockState state(int p) { palette(); return p >= 0 && p < states.length ? states[p] : null; }
    public String name(int p) { palette(); return p >= 0 && p < names.length ? names[p] : "?"; }

    // ------------------------------------------------------------------ camera
    public void fit(int w, int h) {
        if (model.isEmpty()) { view.fit(-3, 0, -3, 4, 3, 4, w, h); return; }
        view.fit(model.minX(), model.minY(), model.minZ(), model.maxX() + 1, model.maxY() + 1, model.maxZ() + 1, w, h);
    }

    public double radius() {
        if (model.isEmpty()) return 5;
        double dx = model.sizeX(), dy = model.sizeY(), dz = model.sizeZ();
        return Math.sqrt(dx * dx + dy * dy + dz * dz) / 2 + 2;
    }

    public void zoom(double amount) {
        view.scale = BlueprintModel.View.clampScale(view.scale * Math.pow(1.15, amount), radius());
    }

    public void rotate(double dx, double dy) {
        view.yaw += dx * 0.011;
        view.pitch = Math.max(Math.toRadians(-89), Math.min(Math.toRadians(89), view.pitch + dy * 0.011));
    }

    public int floorY() { return model.isEmpty() ? 0 : model.minY(); }

    // ------------------------------------------------------------------ drawing
    /** Draws the model into the rectangle. Call with the GUI matrices (inside Screen.render). */
    public void render(DrawContext c, int x, int y, int w, int h) {
        if (!fitted) { fit(w, h); fitted = true; }
        view.sx = x + w / 2.0;
        view.sy = y + h / 2.0;
        palette();
        rebuild();

        c.enableScissor(x, y, x + w, y + h);
        Matrix4f proj = RenderSystem.getProjectionMatrix();
        Matrix4f mv = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(c.getMatrices().peek().getPositionMatrix())
                .translate((float) (view.sx + view.panX), (float) (view.sy + view.panY), 0f)
                .scale((float) view.scale, (float) -view.scale, (float) view.scale)
                .rotateX((float) view.pitch).rotateY((float) view.yaw)
                .translate((float) -view.ox, (float) -view.oy, (float) -view.oz);
        MinecraftClient mc = MinecraftClient.getInstance();
        RenderSystem.clear(256, MinecraftClient.IS_SYSTEM_MAC);   // GL_DEPTH_BUFFER_BIT: our own depth for the 3D view
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(515);                              // LEQUAL
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        try {
            // textured blocks: the cutout shader leaves the holes of glass, leaves and doors really open (no depth there)
            ShaderProgram cut = GameRenderer.getRenderTypeCutoutProgram(), tr = GameRenderer.getRenderTypeTranslucentProgram();
            if (cut != null) {
                RenderSystem.setShader(GameRenderer::getRenderTypeCutoutProgram);
                if (cut.chunkOffset != null) cut.chunkOffset.set(0f, 0f, 0f);
                RenderSystem.setShaderTexture(0, SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
                mc.gameRenderer.getLightmapTextureManager().enable();
                RenderSystem.depthMask(true);
                RenderSystem.enableCull();      // only the sides facing the viewer, like in the world
                RenderSystem.disableBlend();
                for (Mesh[] m : chunks.values()) if (m[0] != null) m[0].draw(mv, proj, cut);
                RenderSystem.disableCull();
                for (List<OwnLook.Drawn> l : own.values()) for (OwnLook.Drawn d : l) OwnLook.draw(d, mv, proj, cut);
                RenderSystem.enableBlend();
                mc.gameRenderer.getLightmapTextureManager().disable();
            }
            ShaderProgram pc = GameRenderer.getPositionColorProgram();
            if (pc != null) {
                RenderSystem.setShader(GameRenderer::getPositionColorProgram);
                for (Mesh[] m : chunks.values()) if (m[1] != null) m[1].draw(mv, proj, pc);
            }
            if (tr != null) drawClear(mv, proj, tr, mc);
            if (pc != null) {
                RenderSystem.setShader(GameRenderer::getPositionColorProgram);
                // overlays: no depth writes so they never hide blocks
                RenderSystem.depthMask(false);
                if (showSelection) {
                    buildSelection();
                    if (!selEmpty) {
                        RenderSystem.disableDepthTest();
                        RenderSystem.setShaderColor(1f, 1f, 1f, 0.3f);   // faint through blocks
                        selMesh.draw(mv, proj, pc);
                        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
                        RenderSystem.enableDepthTest();
                        selMesh.draw(mv, proj, pc);
                    }
                }
                if (buildOverlay()) overlay.draw(mv, proj, pc);
            }
            drawPreview(mv, proj);
            drawGhost(mv, proj, mc);
        } finally {
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.clear(256, MinecraftClient.IS_SYSTEM_MAC);   // the rest of the GUI draws on top
            c.disableScissor();
        }
        // compass letters on the floor
        if (grid) {
            double fy = floorY();
            double x0 = model.isEmpty() ? -3 : model.minX() - 1.5, x1 = model.isEmpty() ? 4 : model.maxX() + 2.5;
            double z0 = model.isEmpty() ? -3 : model.minZ() - 1.5, z1 = model.isEmpty() ? 4 : model.maxZ() + 2.5;
            double mx = (x0 + x1) / 2, mz = (z0 + z1) / 2;
            compass(c, "N", mx, fy, z0, x, y, w, h);
            compass(c, "S", mx, fy, z1, x, y, w, h);
            compass(c, "W", x0, fy, mz, x, y, w, h);
            compass(c, "E", x1, fy, mz, x, y, w, h);
        }
    }

    /**
     * Glass, ice and other see-through blocks: after everything solid, far chunks first and without writing depth, so
     * whatever stands behind them stays visible. Only the sides facing the viewer, like in the world.
     */
    private void drawClear(Matrix4f mv, Matrix4f proj, ShaderProgram tr, MinecraftClient mc) {
        ArrayList<Map.Entry<Float, Mesh>> far = new ArrayList<>();
        for (Map.Entry<Long, Mesh[]> e : chunks.entrySet()) {
            Mesh m = e.getValue()[2];
            if (m == null) continue;
            long k = e.getKey();
            far.add(Map.entry(mv.transformPosition(BlueprintModel.x(k) * 16f + 8, BlueprintModel.y(k) * 16f + 8, BlueprintModel.z(k) * 16f + 8, new org.joml.Vector3f()).z, m));
        }
        if (far.isEmpty()) return;
        far.sort(Map.Entry.comparingByKey());   // the bigger z is nearer in the GUI
        RenderSystem.setShader(GameRenderer::getRenderTypeTranslucentProgram);
        if (tr.chunkOffset != null) tr.chunkOffset.set(0f, 0f, 0f);
        RenderSystem.setShaderTexture(0, SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
        mc.gameRenderer.getLightmapTextureManager().enable();
        RenderSystem.depthMask(false);
        RenderSystem.enableCull();
        // the way the viewer looks, in blueprint coordinates (the same for the whole picture: no perspective here)
        org.joml.Vector3f to = new org.joml.Vector3f(mv.m02(), mv.m12(), mv.m22()).normalize();
        Mesh.sortBudget();
        for (Map.Entry<Float, Mesh> e : far) {
            e.getValue().sortAlong(to);
            e.getValue().draw(mv, proj, tr);
        }
        RenderSystem.disableCull();
        RenderSystem.depthMask(true);
        mc.gameRenderer.getLightmapTextureManager().disable();
    }

    private void closeAll() {
        for (Mesh[] m : chunks.values()) close(m);
        chunks.clear();
        for (List<OwnLook.Drawn> l : own.values()) OwnLook.close(l);
        own.clear();
    }

    private static void close(Mesh[] m) { for (Mesh q : m) if (q != null) q.close(); }

    private void compass(DrawContext c, String s, double px, double py, double pz, int x, int y, int w, int h) {
        double[] g = view.project(px, py, pz);
        int gx = (int) Math.round(g[0]), gy = (int) Math.round(g[1]);
        if (gx < x + 4 || gx > x + w - 4 || gy < y + 4 || gy > y + h - 10) return;
        Ui.textCentered(c, s, gx, gy - 4, s.equals("N") ? DANGER : TEXT_MUTED);
    }

    /** Projects a model point to the screen ({x, y}). */
    public double[] screen(double x, double y, double z) { return view.project(x, y, z); }

    // ------------------------------------------------------------------ meshes
    private String filter() { return cutY + ":" + onlyLayer; }

    private boolean shown(int x, int y, int z) { return model.visible(x, y, z, cutY, onlyLayer); }

    private void rebuild() {
        String fk = filter();
        if (!fk.equals(filterKey)) {
            filterKey = fk;
            closeAll();
            model.allDirty();
        }
        if (model.dirtyChunks.isEmpty()) return;
        long until = System.nanoTime() + 14_000_000L;   // keep the frame rate up while a big model loads
        ArrayList<Long> todo = new ArrayList<>(model.dirtyChunks);
        // group the blocks of the chunks we rebuild now (one pass over the model)
        HashSet<Long> batch = new HashSet<>();
        for (int i = 0; i < todo.size() && batch.size() < 48; i++) batch.add(todo.get(i));
        HashMap<Long, ArrayList<Long>> blocks = model.byChunk(batch);
        for (long ck : batch) {
            model.dirtyChunks.remove(ck);
            buildChunk(ck, blocks.get(ck));
            if (System.nanoTime() > until) break;
        }
    }

    private static final int FULL_BRIGHT = 0xF000F0;
    private static final float[] SHADE = {0.5f, 1f, 0.8f, 0.8f, 0.6f, 0.6f};  // DOWN UP NORTH SOUTH WEST EAST
    private static final int[][] OFF = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    private void buildChunk(long ck, ArrayList<Long> list) {
        Mesh[] old = chunks.remove(ck);
        if (old != null) close(old);
        OwnLook.close(own.remove(ck));
        if (list == null || list.isEmpty()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        Direction[] dirs = Direction.values();
        Mesh[] out = new Mesh[3];
        int n = list.size();
        try (BufferAllocator ta = new BufferAllocator(Math.min(n, 4096) * 6 * 4 * 32 + 8192);
             BufferAllocator ca = new BufferAllocator(Math.min(n, 4096) * 6 * 4 * 16 + 1024);
             BufferAllocator ga = new BufferAllocator(8192);      // grows on its own when needed
             OwnLook.Batch oa = new OwnLook.Batch()) {
            BufferBuilder tb = new BufferBuilder(ta, Mesh.quads(), VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL);
            BufferBuilder cb = new BufferBuilder(ca, Mesh.quads(), VertexFormats.POSITION_COLOR);
            BufferBuilder gb = new BufferBuilder(ga, Mesh.quads(), VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL);
            MatrixStack ms = new MatrixStack();
            for (long k : list) {
                int x = BlueprintModel.x(k), y = BlueprintModel.y(k), z = BlueprintModel.z(k);
                if (!shown(x, y, z)) continue;
                int p = model.get(k);
                if (p < 0 || p >= states.length) continue;
                boolean[] hidden = new boolean[6];
                boolean any = false;
                for (int d = 0; d < 6; d++) {
                    int nx = x + OFF[d][0], ny = y + OFF[d][1], nz = z + OFF[d][2];
                    int q = shown(nx, ny, nz) ? model.get(nx, ny, nz) : -1;
                    hidden[d] = q >= 0 && q < full.length && full[q] && (p >= states.length || states[p] == null || !states[p].isAir());
                    if (!hidden[d]) any = true;
                    // no sides between two blocks of the same glass (or water, ice ...), like in the world
                    if (!hidden[d] && q >= 0 && q < states.length && states[q] != null && states[p] != null) {
                        try { hidden[d] = states[p].isSideInvisible(states[q], dirs[d]); } catch (Exception ignored) {}
                    }
                }
                if (!any) continue;  // buried block
                BlockState st = states[p];
                if (st != null && st.isAir()) {     // "keep empty" marker (live editor): small red box
                    colorBox(cb, x + 0.3f, y + 0.3f, z + 0.3f, x + 0.7f, y + 0.7f, z + 0.7f, DANGER, 150, null);
                    continue;
                }
                List<OwnLook.Part> look = OwnLook.of(st);
                if (!look.isEmpty()) {
                    oa.add(look, new Matrix4f().translate(x, y, z), true, false, 1f);
                    if (!textured[p]) continue;
                }
                if (textured[p] && st != null && texturedBlock(mc, clear[p] ? gb : tb, ms, st, dirs, hidden, x, y, z, k)) continue;
                int col = model.colors.get(p);
                if (col == 0) col = 0x9CA3AF;
                colorCube(cb, x, y, z, 0f, col, 235, hidden);
            }
            BuiltBuffer t = tb.endNullable();
            if (t != null) { out[0] = new Mesh(); out[0].upload(t); }
            BuiltBuffer cbuilt = cb.endNullable();
            if (cbuilt != null) { out[1] = new Mesh(); out[1].upload(cbuilt); }
            BuiltBuffer gbuilt = gb.endNullable();
            if (gbuilt != null) { out[2] = new Mesh(); out[2].uploadSortable(gbuilt); }
            List<OwnLook.Drawn> od = oa.upload();
            if (od != null) own.put(ck, od);
        }
        if (out[0] != null || out[1] != null || out[2] != null) chunks.put(ck, out);
    }

    private boolean texturedBlock(MinecraftClient mc, BufferBuilder tb, MatrixStack ms, BlockState st, Direction[] dirs,
                                  boolean[] hidden, int x, int y, int z, long k) {
        BakedModel m;
        try { m = mc.getBlockRenderManager().getModel(st); } catch (Exception ex) { return false; }
        if (m == null) return false;
        ms.push();
        try {
            ms.translate((float) x, (float) y, (float) z);
            MatrixStack.Entry e = ms.peek();
            for (int d = -1; d < 6; d++) {
                if (d >= 0 && hidden[d]) continue;
                random.setSeed(k * 31L + 7);
                List<BakedQuad> quads = m.getQuads(st, d < 0 ? null : dirs[d], random);
                for (BakedQuad q : quads) {
                    float shade = q.hasShade() ? SHADE[q.getFace().ordinal()] : 1f;
                    float r = shade, g = shade, b = shade;
                    if (q.getColorIndex() != -1) {
                        int tint = mc.getBlockColors().getColor(st, null, null, q.getColorIndex());
                        if (tint != -1) {
                            r *= ((tint >> 16) & 255) / 255f; g *= ((tint >> 8) & 255) / 255f; b *= (tint & 255) / 255f;
                        }
                    }
                    tb.quad(e, q, r, g, b, 1f, FULL_BRIGHT, 0);
                }
            }
            return true;
        } catch (Exception ex) {
            return false;
        } finally {
            ms.pop();
        }
    }

    /** Axis-aligned box (outset by {@code e}) with shaded faces; {@code hidden} skips faces (may be null). */
    private static void colorCube(BufferBuilder bb, double bx, double by, double bz, float e, int rgb, int a, boolean[] hidden) {
        colorBox(bb, (float) bx - e, (float) by - e, (float) bz - e, (float) bx + 1 + e, (float) by + 1 + e, (float) bz + 1 + e, rgb, a, hidden);
    }

    static void colorBox(BufferBuilder bb, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, int a, boolean[] hidden) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        for (int d = 0; d < 6; d++) {
            if (hidden != null && hidden[d]) continue;
            float s = SHADE[d];
            int col = (a << 24) | (Math.round(r * s) << 16) | (Math.round(g * s) << 8) | Math.round(b * s);
            face(bb, d, x0, y0, z0, x1, y1, z1, col);
        }
    }

    private static void face(BufferBuilder bb, int d, float x0, float y0, float z0, float x1, float y1, float z1, int col) {
        switch (d) {
            case 0 -> { bb.vertex(x0, y0, z0).color(col); bb.vertex(x1, y0, z0).color(col); bb.vertex(x1, y0, z1).color(col); bb.vertex(x0, y0, z1).color(col); }
            case 1 -> { bb.vertex(x0, y1, z0).color(col); bb.vertex(x0, y1, z1).color(col); bb.vertex(x1, y1, z1).color(col); bb.vertex(x1, y1, z0).color(col); }
            case 2 -> { bb.vertex(x0, y0, z0).color(col); bb.vertex(x0, y1, z0).color(col); bb.vertex(x1, y1, z0).color(col); bb.vertex(x1, y0, z0).color(col); }
            case 3 -> { bb.vertex(x0, y0, z1).color(col); bb.vertex(x1, y0, z1).color(col); bb.vertex(x1, y1, z1).color(col); bb.vertex(x0, y1, z1).color(col); }
            case 4 -> { bb.vertex(x0, y0, z0).color(col); bb.vertex(x0, y0, z1).color(col); bb.vertex(x0, y1, z1).color(col); bb.vertex(x0, y1, z0).color(col); }
            default -> { bb.vertex(x1, y0, z0).color(col); bb.vertex(x1, y1, z0).color(col); bb.vertex(x1, y1, z1).color(col); bb.vertex(x1, y0, z1).color(col); }
        }
    }

    /** Edges of a box as thin strips on its faces (seen from any side). */
    static void outline(BufferBuilder bb, float x0, float y0, float z0, float x1, float y1, float z1, float t, int argb) {
        float[][] e = {
                {x0, y0, z0, x1, y0 + t, z0 + t}, {x0, y1 - t, z0, x1, y1, z0 + t}, {x0, y0, z1 - t, x1, y0 + t, z1}, {x0, y1 - t, z1 - t, x1, y1, z1},
                {x0, y0, z0, x0 + t, y1, z0 + t}, {x1 - t, y0, z0, x1, y1, z0 + t}, {x0, y0, z1 - t, x0 + t, y1, z1}, {x1 - t, y0, z1 - t, x1, y1, z1},
                {x0, y0, z0, x0 + t, y0 + t, z1}, {x1 - t, y0, z0, x1, y0 + t, z1}, {x0, y1 - t, z0, x0 + t, y1, z1}, {x1 - t, y1 - t, z0, x1, y1, z1}};
        for (float[] q : e) for (int d = 0; d < 6; d++) face(bb, d, q[0], q[1], q[2], q[3], q[4], q[5], argb);
    }

    private void buildSelection() {
        if (selBuiltSel == model.selVersion && selBuiltVer == model.version && filterKey.equals(filter())) return;
        selBuiltSel = model.selVersion;
        selBuiltVer = model.version;
        if (model.sel.isEmpty()) { selEmpty = true; return; }
        int n = Math.min(model.sel.size(), 60_000);
        try (BufferAllocator a = new BufferAllocator(n * 6 * 4 * 16 + 1024)) {
            BufferBuilder bb = new BufferBuilder(a, Mesh.quads(), VertexFormats.POSITION_COLOR);
            int i = 0;
            for (long k : model.sel) {
                if (i++ >= n) break;
                int x = BlueprintModel.x(k), y = BlueprintModel.y(k), z = BlueprintModel.z(k);
                if (!shown(x, y, z)) continue;
                boolean[] hid = new boolean[6];
                for (int d = 0; d < 6; d++) {
                    int nx = x + OFF[d][0], ny = y + OFF[d][1], nz = z + OFF[d][2];
                    hid[d] = shown(nx, ny, nz) && model.selected(nx, ny, nz);
                }
                colorCube(bb, x, y, z, 0.03f, ACCENT_LIGHT, 95, hid);
            }
            BuiltBuffer b = bb.endNullable();
            selEmpty = b == null;
            if (b != null) selMesh.upload(b);
        }
    }

    private boolean buildOverlay() {
        try (BufferAllocator a = new BufferAllocator(64 * 1024)) {
            BufferBuilder bb = new BufferBuilder(a, Mesh.quads(), VertexFormats.POSITION_COLOR);
            boolean any = false;
            if (grid) {
                float fy = floorY() + 0.002f;
                int x0, x1, z0, z1;
                if (model.isEmpty()) { x0 = -4; x1 = 5; z0 = -4; z1 = 5; }
                else { x0 = model.minX() - 1; x1 = model.maxX() + 2; z0 = model.minZ() - 1; z1 = model.maxZ() + 2; }
                int step = Math.max(1, (Math.max(x1 - x0, z1 - z0) + 127) / 128);
                float t = (float) Math.max(0.025, 1.0 / view.scale);
                int col = (40 << 24) | 0x9CA3AF;
                for (int x = x0; x <= x1; x += step) { flat(bb, x - t / 2, fy, z0, x + t / 2, z1, col); }
                for (int z = z0; z <= z1; z += step) { flat(bb, x0, fy, z - t / 2, x1, z + t / 2, col); }
                // origin of the blueprint (where the shape's origin goes)
                int oc = (200 << 24) | DANGER;
                flat(bb, 0.3f, fy + 0.001f, 0.3f, 0.7f, 0.7f, oc);
                any = true;
            }
            float lt = (float) Math.max(0.03, 1.5 / view.scale);
            if (hover != null && !hover.ground) {
                outline(bb, hover.x - 0.01f, hover.y - 0.01f, hover.z - 0.01f, hover.x + 1.01f, hover.y + 1.01f, hover.z + 1.01f, lt, 0xE6FFFFFF);
                any = true;
            }
            if (ghost) {
                int gc = ghostColor & 0xFFFFFF;
                if (!ghostTextured()) colorBox(bb, ghostX + 0.02f, ghostY + 0.02f, ghostZ + 0.02f, ghostX + 0.98f, ghostY + 0.98f, ghostZ + 0.98f, gc, 110, null);
                outline(bb, ghostX, ghostY, ghostZ, ghostX + 1f, ghostY + 1f, ghostZ + 1f, lt, (230 << 24) | gc);
                any = true;
            }
            if (box != null) {
                float bx0 = Math.min(box[0], box[3]), by0 = Math.min(box[1], box[4]), bz0 = Math.min(box[2], box[5]);
                float bx1 = Math.max(box[0], box[3]) + 1, by1 = Math.max(box[1], box[4]) + 1, bz1 = Math.max(box[2], box[5]) + 1;
                colorBox(bb, bx0 - 0.02f, by0 - 0.02f, bz0 - 0.02f, bx1 + 0.02f, by1 + 0.02f, bz1 + 0.02f, boxColor, 40, null);
                outline(bb, bx0 - 0.02f, by0 - 0.02f, bz0 - 0.02f, bx1 + 0.02f, by1 + 0.02f, bz1 + 0.02f, lt, (220 << 24) | boxColor);
                any = true;
            }
            if (!any) return false;
            BuiltBuffer b = bb.endNullable();
            if (b == null) return false;
            overlay.upload(b);
            return true;
        }
    }

    /** Thin horizontal quad (both sides drawn: culling is off). */
    private static void flat(BufferBuilder bb, float x0, float y, float z0, float x1, float z1, int col) {
        bb.vertex(x0, y, z0).color(col); bb.vertex(x0, y, z1).color(col); bb.vertex(x1, y, z1).color(col); bb.vertex(x1, y, z0).color(col);
    }

    private void drawPreview(Matrix4f mv, Matrix4f proj) {
        if (previewBuilt != previewVersion) {
            previewBuilt = previewVersion;
            java.util.List<Long> cells = previewCells;
            if (cells == null || cells.isEmpty()) previewEmpty = true;
            else {
                java.util.HashSet<Long> set = new java.util.HashSet<>(cells);
                int n = Math.min(cells.size(), 60_000);
                try (BufferAllocator a = new BufferAllocator(n * 6 * 4 * 16 + 1024)) {
                    BufferBuilder bb = new BufferBuilder(a, Mesh.quads(), VertexFormats.POSITION_COLOR);
                    int i = 0;
                    for (long k : cells) {
                        if (i++ >= n) break;
                        int x = BlueprintModel.x(k), y = BlueprintModel.y(k), z = BlueprintModel.z(k);
                        boolean[] hid = new boolean[6];
                        for (int d = 0; d < 6; d++) hid[d] = set.contains(BlueprintModel.pack(x + OFF[d][0], y + OFF[d][1], z + OFF[d][2]));
                        colorCube(bb, x, y, z, 0.02f, previewColor, 120, hid);
                    }
                    BuiltBuffer b = bb.endNullable();
                    previewEmpty = b == null;
                    if (b != null) previewMesh.upload(b);
                }
            }
        }
        if (previewEmpty) return;
        ShaderProgram pc = GameRenderer.getPositionColorProgram();
        if (pc == null) return;
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        RenderSystem.depthMask(false);
        RenderSystem.disableDepthTest();
        RenderSystem.setShaderColor(1f, 1f, 1f, 0.35f);       // faint where it is hidden
        previewMesh.draw(mv, proj, pc);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.enableDepthTest();
        previewMesh.draw(mv, proj, pc);
    }

    private boolean ghostTextured() {
        if (ghostState == null) return false;
        if (!OwnLook.of(ghostState).isEmpty()) return true;
        try {
            BakedModel m = MinecraftClient.getInstance().getBlockRenderManager().getModel(ghostState);
            return ghostState.getRenderType().ordinal() == 2 && m != null && !m.isBuiltin();
        } catch (Exception e) { return false; }
    }

    /** The brush block, see-through, where the Add tool would put it. */
    private void drawGhost(Matrix4f mv, Matrix4f proj, MinecraftClient mc) {
        if (!ghost || !ghostTextured()) return;
        ShaderProgram tr = GameRenderer.getRenderTypeTranslucentProgram();
        if (tr == null) return;
        List<OwnLook.Drawn> od;
        boolean plain = false;
        try (BufferAllocator a = new BufferAllocator(64 * 1024); OwnLook.Batch oa = new OwnLook.Batch()) {
            oa.add(OwnLook.of(ghostState), new Matrix4f().translate(ghostX, ghostY, ghostZ), true, false, 1f);
            od = oa.upload();
            BufferBuilder tb = new BufferBuilder(a, Mesh.quads(), VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL);
            if (ghostState.getRenderType().ordinal() == 2 && texturedBlock(mc, tb, new MatrixStack(), ghostState, Direction.values(), new boolean[6], ghostX, ghostY, ghostZ, 0L)) {
                BuiltBuffer b = tb.endNullable();
                if (b != null) { ghostMesh.upload(b); plain = true; }
            }
        }
        if (!plain && od == null) return;
        RenderSystem.setShader(GameRenderer::getRenderTypeTranslucentProgram);
        if (tr.chunkOffset != null) tr.chunkOffset.set(0f, 0f, 0f);
        RenderSystem.setShaderTexture(0, SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
        mc.gameRenderer.getLightmapTextureManager().enable();
        RenderSystem.depthMask(false);
        float pulse = 0.55f + 0.15f * (float) Math.sin(System.currentTimeMillis() / 250.0);
        RenderSystem.setShaderColor(1f, 1f, 1f, pulse);
        if (plain) ghostMesh.draw(mv, proj, tr);
        if (od != null) for (OwnLook.Drawn d : od) OwnLook.draw(d, mv, proj, tr);
        OwnLook.close(od);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        mc.gameRenderer.getLightmapTextureManager().disable();
    }

    @Override
    public void close() {
        closeAll();
        overlay.close();
        selMesh.close();
        ghostMesh.close();
        previewMesh.close();
        previewBuilt = -1;
        // can be drawn again later (e.g. after the block picker): rebuild everything then
        filterKey = "";
        selBuiltSel = -1;
    }

    // ------------------------------------------------------------------ preview widget for the menu
    /** Small turntable preview of a saved blueprint: drag to turn, click and scroll to zoom, double click opens the editor. */
    public static final class Preview extends Widgets.W {
        /** One cached view per slot ("saved", "import"), so menu rebuilds do not reload anything. */
        private static final Map<String, Slot> SLOTS = new HashMap<>();

        private static final class Slot {
            String key, loadingKey, error;
            BlueprintView view;
            volatile Blueprint loaded;
            volatile String loadedKey, failedKey, failMsg;
        }

        final String slot;
        final java.util.function.Supplier<String> keyOf;
        final java.util.function.Function<String, Blueprint> loader;
        final Runnable open;
        final String emptyText, hoverText;
        boolean dragging, moved;
        double lastX, lastY;
        long lastClick, lastFrame;

        /** Preview of a saved blueprint by name. */
        public Preview(java.util.function.Supplier<String> name, Runnable open) {
            this("saved", () -> { String n = name.get(); return n == null ? null : n + "@" + Blueprint.version(n); },
                    k -> Blueprint.get(k.substring(0, k.lastIndexOf('@'))), open, "No blueprint", "Drag to turn \u00b7 double click to edit");
        }

        /**
         * @param keyOf  identifies what to show (null = nothing); a new key loads again
         * @param loader runs on a background thread
         */
        public Preview(String slot, java.util.function.Supplier<String> keyOf, java.util.function.Function<String, Blueprint> loader,
                       Runnable open, String emptyText, String hoverText) {
            this.slot = slot; this.keyOf = keyOf; this.loader = loader; this.open = open; this.emptyText = emptyText; this.hoverText = hoverText;
        }

        BlueprintView get() {
            String key = keyOf.get();
            Slot sl = SLOTS.computeIfAbsent(slot, k -> new Slot());
            if (key == null) return null;
            if (!key.equals(sl.key)) {
                if (sl.view != null) sl.view.close();
                sl.view = null; sl.key = key; sl.error = null;
                if (!key.equals(sl.loadingKey)) {
                    sl.loadingKey = key;
                    Thread t = new Thread(() -> {
                        try {
                            Blueprint b = loader.apply(key);
                            if (b == null) { sl.failMsg = "Could not read it"; sl.failedKey = key; }
                            else { sl.loaded = b; sl.loadedKey = key; }
                        } catch (Throwable e) { sl.failMsg = String.valueOf(e.getMessage()); sl.failedKey = key; }
                    }, "PoxShapes preview");
                    t.setDaemon(true);
                    t.start();
                }
            }
            if (sl.view == null && key.equals(sl.loadedKey) && sl.loaded != null) {
                sl.view = of(sl.loaded);
                sl.view.grid = true;
                sl.loaded = null;
                sl.loadingKey = null;
            }
            if (sl.view == null && key.equals(sl.failedKey)) { sl.error = sl.failMsg; sl.loadingKey = null; }
            return sl.view;
        }

        boolean loading() {
            Slot sl = SLOTS.get(slot);
            String key = keyOf.get();
            return sl != null && key != null && sl.view == null && sl.error == null && key.equals(sl.key);
        }

        /** Frees the GPU buffers (when the menu closes). */
        public static void releaseCache() {
            for (Slot sl : SLOTS.values()) if (sl.view != null) sl.view.close();
            SLOTS.clear();
        }

        @Override public void render(DrawContext c, int mx, int my, boolean hover) {
            c.fill(x, y, x + w, y + h, a(0x0B0C0F));
            BlueprintView v = get();
            long now = System.currentTimeMillis();
            if (v != null) {
                if (!dragging && lastFrame != 0 && Settings_animations()) v.view.yaw += (now - lastFrame) * 0.00035;
                v.render(c, x + 1, y + 1, w - 2, h - 2);
                String s = Ui.num(v.model.size()) + " blocks";
                Ui.text(c, s, x + 5, y + 5, TEXT_DIM);
                Ui.textRight(c, v.model.sizeX() + " × " + v.model.sizeY() + " × " + v.model.sizeZ(), x + w - 5, y + 5, TEXT_MUTED);
                if (hover) Ui.textCentered(c, hoverText, x + w / 2, y + h - 12, TEXT_MUTED);
            } else if (loading()) {
                Ui.textCentered(c, "Loading" + ".".repeat((int) (now / 300 % 4)), x + w / 2, y + h / 2 - 4, TEXT_DIM);
            } else {
                Slot sl = SLOTS.get(slot);
                String err = keyOf.get() != null && sl != null && sl.error != null ? Ui.fit(sl.error, w - 10) : emptyText;
                Ui.textCentered(c, err, x + w / 2, y + h / 2 - 4, sl != null && sl.error != null && keyOf.get() != null ? CONFLICT : TEXT_MUTED);
            }
            lastFrame = now;
            c.drawBorder(x, y, w, h, a(hover ? 0x3A3F47 : PANEL_BORDER));
        }

        private static boolean Settings_animations() { return dev.poxshapes.Settings.animations; }

        @Override public boolean click(double mx, double my, int b) {
            if (!over(mx, my)) return false;
            long now = System.currentTimeMillis();
            if (now - lastClick < 350 && open != null) { lastClick = 0; dragging = false; open.run(); return true; }
            lastClick = now;
            dragging = true; moved = false; lastX = mx; lastY = my;
            return true;
        }

        @Override public void drag(double mx, double my) {
            if (!dragging) return;
            BlueprintView v = get();
            if (v != null) v.rotate(mx - lastX, my - lastY);
            lastX = mx; lastY = my;
        }

        @Override public void release() { dragging = false; }

        @Override public boolean scroll(double mx, double my, double amount) {
            BlueprintView v = get();
            if (v == null) return false;
            v.zoom(amount);
            return true;
        }
    }
}
