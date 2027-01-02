package dev.poxshapes.render;

import dev.poxshapes.Focus;
import dev.poxshapes.BuildWatch;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.poxshapes.PoxShapes;
import dev.poxshapes.Settings;
import dev.poxshapes.ShapeManager;
import dev.poxshapes.Stats;
import dev.poxshapes.shape.Section;
import dev.poxshapes.shape.Shape;
import dev.poxshapes.shape.ShapeRuntime;
import dev.poxshapes.ui.Theme;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.render.*;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import java.util.List;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.math.MatrixStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

/** Draws the shape cubes as translucent boxes, one cached vertex buffer per 16^3 section. */
public final class ShapeRenderer {
    private ShapeRenderer() {}

    private static final Mesh ORIGINS = new Mesh();
    private static boolean failed;

    private static Object lastModels;

    /**
     * After a resource reload (F3+T, a server resource pack, a modpack that reloads textures while joining) the block
     * texture atlas is laid out new. Textured guide blocks built before still point at the old places in the atlas and
     * show up plain or empty - so all guide meshes are rebuilt then.
     */
    private static void checkReload(MinecraftClient mc) {
        Object m;
        try { m = mc.getBakedModelManager().getMissingModel(); } catch (Throwable t) { return; }
        if (m != lastModels) {
            if (lastModels != null) ShapeManager.markAllMeshesDirty();
            lastModels = m;
        }
    }

    public static void render(WorldRenderContext ctx) {
        if (failed) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (Timelapse.active != null) return;
        boolean marks = ShapeManager.markA != null || ShapeManager.markB != null || Settings.mirrorOn || BuildWatch.recording || dev.poxshapes.route.Routes.handles();
        if (mc.world == null || ((!Settings.showAll || ShapeManager.shapes.isEmpty()) && !marks)) return;
        checkReload(mc);
        try {
            draw(ctx);
        } catch (Throwable t) {
            failed = true;
            PoxShapes.LOG.error("PoxShapes: rendering failed, shapes are disabled until restart", t);
        } finally {
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
        }
    }

    private static void draw(WorldRenderContext ctx) {
        Vec3d cam = ctx.camera().getPos();
        Matrix4f view = ctx.positionMatrix();
        Matrix4f proj = ctx.projectionMatrix();
        Frustum frustum = ctx.frustum();
        ShaderProgram shader = GameRenderer.getPositionColorProgram();
        if (shader == null) return;

        // the build guide shows its own step instead of layers
        int[] layer = dev.poxshapes.BuildGuide.active() ? null : currentLayer();
        String layerKey = layer == null ? "off" : layer[0] + ":" + layer[1] + ":" + layer[2] + ":" + layer[3];
        long now = System.currentTimeMillis();
        if (!layerKey.equals(lastLayerKey)) {
            if (lastLayerKey != null && Settings.anim() && Settings.animLayer) startTransition(lastLayer, layer, cam);
            else endTransition();
            lastLayerKey = layerKey;
            lastLayer = layer;
        }
        boolean transitionDone = transitionEnd != 0 && now >= transitionEnd;
        if (transitionDone) endTransition();
        expireAppears(now);
        if (!Settings.anim() && !appearing.isEmpty()) { for (Fade f : new ArrayList<>(fades)) if (f.kind == KIND_IN) cancelAppear(f.shape, f.key); }
        String globalKey = Settings.cubeSize + "|" + Settings.shading + "|" + Settings.hidePlaced + "|" + layerKey
                + "|" + Settings.checkWrong + ":" + Settings.checkSide + ":" + Settings.markMismatch + Settings.blueprintExact + Settings.markOrientation + "|" + Settings.layerStripes + Settings.layerCatchUp
                + "|" + Settings.colorMode + ":" + Settings.gradientTop + "|" + Settings.blueprintColors + Settings.mini() + "|" + Settings.cutMode + ":" + Settings.cutOffset
                + "|" + Focus.current + Settings.focusHide + Settings.hideInner + "|" + Settings.markOverlap + "|" + Settings.cubeStyle + "|" + dev.poxshapes.BuildGuide.key();
        wrongPass.clear();
        int lo = layer == null ? Integer.MIN_VALUE : layer[0] - layer[2];
        int hi = layer == null ? Integer.MAX_VALUE : layer[1] + layer[3];

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        // solid cubes write depth: the front blocks cover the ones behind (and real blocks cover them)
        RenderSystem.depthMask(Settings.solid());
        RenderSystem.enableCull();
        forceDepth(Settings.solid() || Settings.depthTest);

        double maxD = Settings.dist() + 14.0;
        double maxD2 = maxD * maxD;
        int rebuilds = 0;
        long budgetBlocks = transitionDone || forceRebuild ? 2_000_000 : 120_000;
        int maxRebuilds = transitionDone || forceRebuild ? 4096 : 64;
        forceRebuild = false;

        for (Shape s : ShapeManager.shapes) {
            if (!ShapeManager.shown(s)) continue;
            String key = globalKey + "|" + s.color + "|" + s.alpha + (s.route.isEmpty() ? "" : "|" + dev.poxshapes.route.Routes.toolOpen);
            for (Section sec : s.rt.sections.values()) {
                int bx = sec.sx << 4, by = sec.sy << 4, bz = sec.sz << 4;
                if ((by + sec.maxLy < lo && !Settings.layerCatchUp) || by + sec.minLy > hi) continue;
                double dx = bx + 8 - cam.x, dy = by + 8 - cam.y, dz = bz + 8 - cam.z;
                if (dx * dx + dy * dy + dz * dz > maxD2) continue;
                if (frustum != null && !frustum.isVisible(new Box(bx, by, bz, bx + 16, by + 16, bz + 16))) continue;
                if (sec.dirty || !key.equals(sec.builtKey)) {
                    if (rebuilds < maxRebuilds && budgetBlocks > 0) {
                        build(s, sec, key, layer);
                        rebuilds++;
                        budgetBlocks -= sec.count;
                    } else if (sec.mesh == null && sec.wrongMesh == null && sec.modelMesh == null && sec.clearMesh == null && sec.ghostMesh == null && sec.ownMeshes == null) continue;
                }
                Matrix4f mv = new Matrix4f(view).translate((float) (bx - cam.x), (float) (by - cam.y), (float) (bz - cam.z));
                if (!sec.wrongEmpty && sec.wrongMesh != null) wrongPass.add(new Object[]{sec.wrongMesh, mv});
                if (!sec.modelEmpty && sec.modelMesh != null) modelPass.add(new Object[]{sec.modelMesh, mv, (float) (dx * dx + dy * dy + dz * dz)});
                if (!sec.clearEmpty && sec.clearMesh != null) clearPass.add(new Object[]{sec.clearMesh, mv, (float) (dx * dx + dy * dy + dz * dz), new org.joml.Vector3f((float) (cam.x - bx), (float) (cam.y - by), (float) (cam.z - bz))});
                if (!sec.ghostEmpty && sec.ghostMesh != null) ghostPass.add(new Object[]{sec.ghostMesh, mv, (float) (dx * dx + dy * dy + dz * dz)});
                if (sec.ownMeshes != null) for (OwnLook.Drawn d : sec.ownMeshes) (d.ghost() ? ownGhosts : ownPass).add(new Object[]{d, mv});
                if (sec.empty || sec.mesh == null) continue;
                sec.mesh.draw(mv, proj, shader);
            }
        }
        RenderSystem.depthMask(false);
        if (!modelPass.isEmpty() || !ownPass.isEmpty()) {
            // nearest sections first: with depth writes this keeps far blocks from showing through near ones
            modelPass.sort((p, q) -> Float.compare((Float) p[2], (Float) q[2]));
            drawModels(ctx, proj);
        }
        if (!clearPass.isEmpty()) {
            // glass and other see-through blocks: far first, after everything that could stand behind them
            clearPass.sort((p, q) -> Float.compare((Float) q[2], (Float) p[2]));
            drawClear(ctx, proj);
        }
        if (!ghostPass.isEmpty() || !ownGhosts.isEmpty()) {
            // see-through: far first so blending stacks correctly, no depth writes
            ghostPass.sort((p, q) -> Float.compare((Float) q[2], (Float) p[2]));
            drawGhosts(ctx, proj);
        }
        if (!wrongPass.isEmpty()) {
            forceDepth(!Settings.wrongThroughWalls);
            for (Object[] o : wrongPass) ((Mesh) o[0]).draw((Matrix4f) o[1], proj, shader);
            wrongPass.clear();
        }
        forceDepth(Settings.depthTest);
        drawFades(ctx, cam, view, proj, shader, now);
        drawGuide(cam, view, proj, shader, now);
        drawHelpers(cam, view, proj, shader, now);
        drawAxes(cam, view, proj, shader);
        drawMarks(ctx.camera().getYaw(), cam, view, proj, shader);
        drawOrigins(cam, view, proj, shader);
    }

    private static final Mesh GUIDE = new Mesh();

    /** A soft light beam and a pulsing frame at the nearest missing block, visible through walls. */
    private static void drawGuide(Vec3d cam, Matrix4f view, Matrix4f proj, ShaderProgram shader, long now) {
        int[] g = dev.poxshapes.Problems.pin != null ? dev.poxshapes.Problems.pin : Settings.guideBeam ? Stats.guide : null;
        if (g == null) return;
        int bc = dev.poxshapes.Problems.pin != null ? dev.poxshapes.Problems.KIND_COLORS[dev.poxshapes.Problems.pinKind] : Theme.ACCENT_LIGHT;
        int r = (bc >> 16) & 255, gg = (bc >> 8) & 255, b = bc & 255;
        float pulse = Settings.animations ? 0.65f + 0.35f * (float) Math.sin(now / 250.0) : 1f;
        float x = (float) (g[0] + 0.5 - cam.x), y = (float) (g[1] - cam.y), z = (float) (g[2] + 0.5 - cam.z);
        try (BufferAllocator alloc = new BufferAllocator(64 * 6 * 4 * 16)) {
            BufferBuilder bb = new BufferBuilder(alloc, Mesh.quads(), VertexFormats.POSITION_COLOR);
            // frame: 12 thin bars around the block
            float h = 0.53f, t = 0.05f;
            int fa = Math.round(230 * pulse);
            for (int ax = 0; ax < 3; ax++) for (int s1 = -1; s1 <= 1; s1 += 2) for (int s2 = -1; s2 <= 1; s2 += 2) {
                float[] c = new float[3], e = new float[3];
                int u = (ax + 1) % 3, v = (ax + 2) % 3;
                c[ax] = 0; c[u] = s1 * h; c[v] = s2 * h;
                e[ax] = h + t; e[u] = t; e[v] = t;
                box(bb, x + c[0] - e[0], y + 0.5f + c[1] - e[1], z + c[2] - e[2], x + c[0] + e[0], y + 0.5f + c[1] + e[1], z + c[2] + e[2], fa, r, gg, b);
            }
            // beam: segments fading upwards
            dev.poxshapes.core.PoxBeam.column(bb, null, x, y + 1.1f, z, bc, Math.round(150 * pulse), 48f, dev.poxshapes.core.PoxBeam.WIDTH, true);
            BuiltBuffer built = bb.endNullable();
            if (built == null) return;
            GUIDE.upload(built);
        }
        forceDepth(false);
        GUIDE.draw(view, proj, shader);
        forceDepth(Settings.depthTest);
    }

    private static final Mesh HELPERS = new Mesh();

    /** Box outline drawn as dashes (half a block on, half off): used for cut-outs. */
    private static void dashedBox(BufferBuilder bb, float x0, float y0, float z0, float x1, float y1, float z1, int a, int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        float t = 0.035f;
        float[][] lines = {
                {x0, y0, z0, x1, y0, z0}, {x0, y1, z0, x1, y1, z0}, {x0, y0, z1, x1, y0, z1}, {x0, y1, z1, x1, y1, z1},
                {x0, y0, z0, x0, y1, z0}, {x1, y0, z0, x1, y1, z0}, {x0, y0, z1, x0, y1, z1}, {x1, y0, z1, x1, y1, z1},
                {x0, y0, z0, x0, y0, z1}, {x1, y0, z0, x1, y0, z1}, {x0, y1, z0, x0, y1, z1}, {x1, y1, z0, x1, y1, z1}};
        for (float[] l : lines) {
            float len = Math.abs(l[3] - l[0]) + Math.abs(l[4] - l[1]) + Math.abs(l[5] - l[2]);
            int n = Math.max(1, (int) Math.ceil(len / 0.5f));
            for (int k = 0; k < n; k += 2) {
                float f0 = k / (float) n, f1 = Math.min(1f, (k + 1) / (float) n);
                float ax = l[0] + (l[3] - l[0]) * f0, ay = l[1] + (l[4] - l[1]) * f0, az = l[2] + (l[5] - l[2]) * f0;
                float bx = l[0] + (l[3] - l[0]) * f1, by = l[1] + (l[4] - l[1]) * f1, bz = l[2] + (l[5] - l[2]) * f1;
                box(bb, Math.min(ax, bx) - t, Math.min(ay, by) - t, Math.min(az, bz) - t, Math.max(ax, bx) + t, Math.max(ay, by) + t, Math.max(az, bz) + t, a, r, g, b);
            }
        }
    }

    /** Scaffolding hints (yellow), helper blocks to take away (orange), the mirror plane and the recording area. */
    private static void drawHelpers(Vec3d cam, Matrix4f view, Matrix4f proj, ShaderProgram shader, long now) {
        Shape pick = Stats.shape;
        boolean scaff = pick != null && Settings.layerMode != 0 && (!pick.rt.scaffoldHints.isEmpty() || !pick.rt.scaffolds.isEmpty());
        boolean mirror = Settings.mirrorOn;
        boolean rec = BuildWatch.recording;
        var chests = Settings.chestHighlight ? Stats.chestTargets : java.util.List.<dev.poxshapes.Chests.Box>of();
        java.util.List<double[]> extras = new java.util.ArrayList<>();
        if (Settings.showExtras) for (Shape s : ShapeManager.shapes) {
            if (!ShapeManager.shown(s) || !s.type.id.equals("blueprint")) continue;
            extras.addAll(dev.poxshapes.Details.frames(s, cam));
        }
        String dim = ShapeManager.currentDim();
        boolean plan = Settings.showNotes && (!dev.poxshapes.Plan.notes.isEmpty() || !dev.poxshapes.Plan.measures.isEmpty());
        boolean zones = Settings.showZones && !dev.poxshapes.Plan.zones.isEmpty();
        var grid = dev.poxshapes.Overlays.grid;
        var spawn = dev.poxshapes.LightOverlay.marks;
        // cut-outs: red dashed outline of their box (they are not built, so their blocks are often not drawn)
        java.util.List<Shape> cutters = new java.util.ArrayList<>();
        for (Shape s : ShapeManager.shapes) if (s.mods.cut && ShapeManager.shown(s) && s.rt.total > 0) cutters.add(s);
        if (!scaff && !mirror && !rec && chests.isEmpty() && extras.isEmpty() && !plan && !zones && grid.isEmpty() && spawn.isEmpty()
                && !dev.poxshapes.route.Routes.handles() && cutters.isEmpty()) return;
        float camYaw = (float) Math.toRadians(MinecraftClient.getInstance().gameRenderer.getCamera().getYaw());
        float rx = (float) -Math.cos(camYaw), rz = (float) -Math.sin(camYaw);
        float pulse = Settings.animations ? 0.75f + 0.25f * (float) Math.sin(now / 300.0) : 1f;
        try (BufferAllocator alloc = new BufferAllocator(256 * 1024)) {
            BufferBuilder bb = new BufferBuilder(alloc, Mesh.quads(), VertexFormats.POSITION_COLOR);
            boolean any = false;
            for (Shape s : cutters) {
                var rt = s.rt;
                float x0 = (float) (rt.minX - cam.x), y0 = (float) (rt.minY - cam.y), z0 = (float) (rt.minZ - cam.z);
                float x1 = (float) (rt.maxX + 1 - cam.x), y1 = (float) (rt.maxY + 1 - cam.y), z1 = (float) (rt.maxZ + 1 - cam.z);
                dashedBox(bb, x0, y0, z0, x1, y1, z1, Math.round(230 * pulse), 0xEF4444);
                any = true;
            }
            if (scaff) {
                int n = 0;
                for (long k : pick.rt.scaffoldHints) {
                    if (n++ > 400) break;
                    float x = (float) (ShapeManager.wkx(k) - cam.x), y = (float) (ShapeManager.wky(k) - cam.y), z = (float) (ShapeManager.wkz(k) - cam.z);
                    edges(bb, x + 0.1f, y + 0.1f, z + 0.1f, x + 0.9f, y + 0.9f, z + 0.9f, 0.03f, Math.round(220 * pulse), 0xFDE047);
                    box(bb, x + 0.1f, y + 0.1f, z + 0.1f, x + 0.9f, y + 0.9f, z + 0.9f, 40, 0xFD, 0xE0, 0x47);
                    any = true;
                }
                for (long k : pick.rt.scaffolds) {
                    int wx = ShapeManager.wkx(k), wy = ShapeManager.wky(k), wz = ShapeManager.wkz(k);
                    boolean done = !pick.rt.open(wx, wy + 1, wz);    // the block it carried is placed: take it away
                    if (!done) continue;
                    float x = (float) (wx - cam.x), y = (float) (wy - cam.y), z = (float) (wz - cam.z);
                    edges(bb, x - 0.01f, y - 0.01f, z - 0.01f, x + 1.01f, y + 1.01f, z + 1.01f, 0.04f, 230, 0xF59E0B);
                    box(bb, x + 0.3f, y + 0.3f, z + 0.3f, x + 0.7f, y + 0.7f, z + 0.7f, 200, 0xF5, 0x9E, 0x0B);
                    any = true;
                }
            }
            var mc = MinecraftClient.getInstance();
            if (mirror && mc.player != null) {
                int py = (int) Math.floor(mc.player.getY());
                float y0 = (float) (py - 3 - cam.y), y1 = (float) (py + 9 - cam.y);
                int mode = Settings.mirrorAxis;
                if (mode == 0 || mode == 2) {
                    float x = (float) (Settings.mirrorX - cam.x);
                    float z0 = (float) (mc.player.getZ() - 16 - cam.z), z1 = (float) (mc.player.getZ() + 16 - cam.z);
                    quadBoth(bb, x, y0, z0, x, y0, z1, x, y1, z1, x, y1, z0, 30, 0xA8, 0x55, 0xF7);
                    for (float yy = y0; yy <= y1; yy += 2) box(bb, x - 0.02f, yy - 0.02f, z0, x + 0.02f, yy + 0.02f, z1, 120, 0xA8, 0x55, 0xF7);
                }
                if (mode == 1 || mode == 2) {
                    float z = (float) (Settings.mirrorZ - cam.z);
                    float x0 = (float) (mc.player.getX() - 16 - cam.x), x1 = (float) (mc.player.getX() + 16 - cam.x);
                    quadBoth(bb, x0, y0, z, x1, y0, z, x1, y1, z, x0, y1, z, 30, 0xA8, 0x55, 0xF7);
                    for (float yy = y0; yy <= y1; yy += 2) box(bb, x0, yy - 0.02f, z - 0.02f, x1, yy + 0.02f, z + 0.02f, 120, 0xA8, 0x55, 0xF7);
                }
                if (mode == 3) {
                    // radial symmetry: a pole at the centre and spokes to the copies
                    float x = (float) (Settings.mirrorX - cam.x), z = (float) (Settings.mirrorZ - cam.z);
                    box(bb, x - 0.06f, y0, z - 0.06f, x + 0.06f, y1, z + 0.06f, 160, 0xA8, 0x55, 0xF7);
                    int n = Math.max(2, Math.min(12, Settings.mirrorRadial));
                    float yy = (float) (py + 0.02 - cam.y);
                    for (int k = 0; k < n; k++) {
                        double a = 2 * Math.PI * k / n;
                        float ex = x + (float) Math.cos(a) * 12, ez = z + (float) Math.sin(a) * 12;
                        for (int t = 0; t <= 24; t++) {
                            float fx = x + (ex - x) * t / 24f, fz = z + (ez - z) * t / 24f;
                            box(bb, fx - 0.03f, yy, fz - 0.03f, fx + 0.03f, yy + 0.04f, fz + 0.03f, 140, 0xA8, 0x55, 0xF7);
                        }
                    }
                }
                any = true;
            }
            if (plan) {
                for (dev.poxshapes.Plan.Note n : dev.poxshapes.Plan.notes) {
                    if (!n.dim.equals(dim)) continue;
                    double ddx = n.x + 0.5 - cam.x, ddy = n.y + 0.5 - cam.y, ddz = n.z + 0.5 - cam.z;
                    double d2 = ddx * ddx + ddy * ddy + ddz * ddz;
                    if (d2 > 96 * 96) continue;
                    float x = (float) (n.x + 0.5 - cam.x), y = (float) (n.y - cam.y), z = (float) (n.z + 0.5 - cam.z);
                    int cr = (n.color >> 16) & 255, cg = (n.color >> 8) & 255, cb = n.color & 255;
                    box(bb, x - 0.03f, y + 0.05f, z - 0.03f, x + 0.03f, y + 1.1f, z + 0.03f, 200, cr, cg, cb);
                    box(bb, x - 0.12f, y + 1.1f, z - 0.12f, x + 0.12f, y + 1.34f, z + 0.12f, 230, cr, cg, cb);
                    float px = (float) Math.max(0.045, Math.min(0.12, Math.sqrt(d2) * 0.004));
                    List<String> lines = wrapNote(n.text, 22);
                    for (int li = 0; li < lines.size(); li++)
                        pixelText(bb, lines.get(li), x, y + 1.5f + (lines.size() - 1 - li) * px * 9, z, rx, rz, px, n.color);
                    any = true;
                }
                for (dev.poxshapes.Plan.Measure m : dev.poxshapes.Plan.measures) {
                    if (!m.dim.equals(dim)) continue;
                    float ax = (float) (m.a[0] + 0.5 - cam.x), ay = (float) (m.a[1] + 0.5 - cam.y), az = (float) (m.a[2] + 0.5 - cam.z);
                    float bx2 = (float) (m.b[0] + 0.5 - cam.x), by2 = (float) (m.b[1] + 0.5 - cam.y), bz2 = (float) (m.b[2] + 0.5 - cam.z);
                    if (ax * ax + ay * ay + az * az > 160 * 160 && bx2 * bx2 + by2 * by2 + bz2 * bz2 > 160 * 160) continue;
                    beam(bb, ax, ay, az, bx2, by2, bz2, 0.03f, 220, 0x7EB0FF);
                    for (float[] e : new float[][]{{ax, ay, az}, {bx2, by2, bz2}})
                        edges(bb, e[0] - 0.5f, e[1] - 0.5f, e[2] - 0.5f, e[0] + 0.5f, e[1] + 0.5f, e[2] + 0.5f, 0.02f, 200, 0x7EB0FF);
                    String label = (m.label == null || m.label.isEmpty() ? "" : m.label + " ") + String.format(java.util.Locale.ROOT, "%.1f", m.length() + 1);
                    pixelText(bb, label, (ax + bx2) / 2, (ay + by2) / 2 + 0.6f, (az + bz2) / 2, rx, rz, 0.07f, 0x7EB0FF);
                    any = true;
                }
            }
            if (zones) {
                for (dev.poxshapes.Plan.Zone zn : dev.poxshapes.Plan.zones) {
                    if (!zn.dim.equals(dim)) continue;
                    double nx = Math.max(zn.x0, Math.min(zn.x1 + 1, cam.x)), nz = Math.max(zn.z0, Math.min(zn.z1 + 1, cam.z));
                    if ((nx - cam.x) * (nx - cam.x) + (nz - cam.z) * (nz - cam.z) > 192 * 192) continue;
                    float x0 = (float) (zn.x0 - cam.x), y0 = (float) (zn.y0 - cam.y), z0 = (float) (zn.z0 - cam.z);
                    float x1 = (float) (zn.x1 + 1 - cam.x), y1 = (float) (zn.y1 + 1 - cam.y), z1 = (float) (zn.z1 + 1 - cam.z);
                    edges(bb, x0, y0, z0, x1, y1, z1, 0.06f, 230, zn.color);
                    // posts every 8 blocks along the bottom edge so the frame is easy to see from the inside
                    int zr = (zn.color >> 16) & 255, zg = (zn.color >> 8) & 255, zb = zn.color & 255;
                    for (float xx = x0; xx <= x1; xx += 8) { box(bb, xx - 0.04f, y0, z0 - 0.04f, xx + 0.04f, y0 + 1.5f, z0 + 0.04f, 180, zr, zg, zb); box(bb, xx - 0.04f, y0, z1 - 0.04f, xx + 0.04f, y0 + 1.5f, z1 + 0.04f, 180, zr, zg, zb); }
                    for (float zz = z0; zz <= z1; zz += 8) { box(bb, x0 - 0.04f, y0, zz - 0.04f, x0 + 0.04f, y0 + 1.5f, zz + 0.04f, 180, zr, zg, zb); box(bb, x1 - 0.04f, y0, zz - 0.04f, x1 + 0.04f, y0 + 1.5f, zz + 0.04f, 180, zr, zg, zb); }
                    String label = zn.name + (zn.owner.isEmpty() ? "" : " - " + zn.owner);
                    float lx = (float) Math.max(x0 + 1, Math.min(x1 - 1, 0)), lz = (float) Math.max(z0 + 1, Math.min(z1 - 1, 0));
                    pixelText(bb, label, lx, y1 + 0.6f, lz, rx, rz, 0.09f, zn.color);
                    any = true;
                }
            }
            if (dev.poxshapes.route.Routes.handles()) any |= routeHandles(bb, cam, rx, rz);
            if (!grid.isEmpty()) {
                int[] cols = {0x7EB0FF, 0x34D399, 0xF59E0B};
                for (int[] g : grid) {
                    float x = (float) (g[0] - cam.x), y = (float) (g[1] - cam.y) + 0.02f, z = (float) (g[2] - cam.z);
                    int c = cols[g[4]], a = g[4] == 0 ? 150 : 210;
                    float t = g[4] == 0 ? 0.025f : 0.045f;
                    if (g[3] == 1) box(bb, x - t, y, z, x + t, y + 0.03f, z + 1, a, (c >> 16) & 255, (c >> 8) & 255, c & 255);
                    else box(bb, x, y, z - t, x + 1, y + 0.03f, z + t, a, (c >> 16) & 255, (c >> 8) & 255, c & 255);
                }
                any = true;
            }
            if (!spawn.isEmpty()) {
                for (int[] q : spawn) {
                    float x = (float) (q[0] - cam.x), y = (float) (q[1] - cam.y) + 0.015f, z = (float) (q[2] - cam.z);
                    int c = dev.poxshapes.LightOverlay.color(q[3], q[4]);
                    if (q[3] == 0) box(bb, x + 0.15f, y, z + 0.15f, x + 0.85f, y + 0.03f, z + 0.85f, 120, (c >> 16) & 255, (c >> 8) & 255, c & 255);
                    else box(bb, x + 0.25f, y, z + 0.25f, x + 0.75f, y + 0.03f, z + 0.75f, 80, (c >> 16) & 255, (c >> 8) & 255, c & 255);
                }
                any = true;
            }
            for (double[] q : extras) {
                float x0 = (float) (q[0] - cam.x), y0 = (float) (q[1] - cam.y), z0 = (float) (q[2] - cam.z), x1 = (float) (q[3] - cam.x), y1 = (float) (q[4] - cam.y), z1 = (float) (q[5] - cam.z);
                if (q[6] > 0) box(bb, x0, y0, z0, x1, y1, z1, 200, 0xC0, 0x84, 0xFC);
                edges(bb, x0, y0, z0, x1, y1, z1, 0.012f, Math.round(200 * pulse), 0xC084FC);
                any = true;
            }
            for (dev.poxshapes.Chests.Box cb : chests) {
                double ddx = cb.x + 0.5 - cam.x, ddy = cb.y + 0.5 - cam.y, ddz = cb.z + 0.5 - cam.z;
                if (ddx * ddx + ddy * ddy + ddz * ddz > 96 * 96) continue;
                float x = (float) (cb.x - cam.x), y = (float) (cb.y - cam.y), z = (float) (cb.z - cam.z);
                edges(bb, x - 0.02f, y - 0.02f, z - 0.02f, x + 1.02f, y + 1.02f, z + 1.02f, 0.035f, Math.round(230 * pulse), 0x34D399);
                any = true;
            }
            if (rec && BuildWatch.recBox != null) {
                int[] q = BuildWatch.recBox;
                edges(bb, (float) (q[0] - cam.x), (float) (q[1] - cam.y), (float) (q[2] - cam.z),
                        (float) (q[3] + 1 - cam.x), (float) (q[4] + 1 - cam.y), (float) (q[5] + 1 - cam.z), 0.03f, Math.round(200 * pulse), 0xEF4444);
                any = true;
            }
            BuiltBuffer built = any ? bb.endNullable() : null;
            if (built == null) return;
            HELPERS.upload(built);
        }
        forceDepth(true);
        RenderSystem.disableCull();
        HELPERS.draw(view, proj, shader);
        RenderSystem.enableCull();
        forceDepth(Settings.depthTest);
    }

    /** The line that is being edited: its points to grab, the course between them, the spot under the cursor. */
    private static boolean routeHandles(BufferBuilder bb, Vec3d cam, float rx, float rz) {
        var route = dev.poxshapes.route.Routes.current();
        var res = dev.poxshapes.route.Routes.result();
        int cyan = 0x22D3EE, yellow = 0xFDE047, green = 0x34D399, orange = 0xFB923C;
        if (res != null) for (var one : res.lines) {
            double[] o = null;
            for (int i = 0; i < one.points.size(); i++) {
                if (i % 2 == 1 && i != one.points.size() - 1) continue;
                double[] q = one.points.get(i);
                if (o != null && Math.abs(q[0] - cam.x) < 200 && Math.abs(q[2] - cam.z) < 200)
                    beam(bb, (float) (o[0] + 0.5 - cam.x), (float) (o[1] + 1.12 - cam.y), (float) (o[2] + 0.5 - cam.z),
                            (float) (q[0] + 0.5 - cam.x), (float) (q[1] + 1.12 - cam.y), (float) (q[2] + 0.5 - cam.z), 0.035f, 210, cyan);
                o = q;
            }
        }
        for (int no = 0; no < route.lines(); no++) for (int i = 0; i < route.line(no).size(); i++) {
            var q = route.line(no).get(i);
            boolean hot = dev.poxshapes.route.Route.ref(no, i) == dev.poxshapes.route.Routes.hot, start = no > 0 && i == 0;
            float x = (float) (q.x + 0.5 - cam.x), y = (float) (q.y + 1 - cam.y), z = (float) (q.z + 0.5 - cam.z);
            float d = (float) Math.sqrt(x * x + y * y + z * z), s = Math.max(0.16f, Math.min(0.9f, d * 0.012f)) * (hot ? 1.45f : 1f) * (start ? 0.7f : 1f);
            int c = hot ? yellow : start ? orange : q.gate ? green : cyan;
            box(bb, x - 0.03f, y - 0.9f, z - 0.03f, x + 0.03f, y + 0.3f, z + 0.03f, 200, (c >> 16) & 255, (c >> 8) & 255, c & 255);
            box(bb, x - s, y + 0.3f, z - s, x + s, y + 0.3f + 2 * s, z + s, 235, (c >> 16) & 255, (c >> 8) & 255, c & 255);
            if (!start) pixelText(bb, (no > 0 ? no + "-" + i : "" + (i + 1)) + (q.gate ? " gate" : ""), x, y + 0.6f + 2 * s, z, rx, rz, Math.max(0.05f, Math.min(0.24f, d * 0.004f)), c);
        }
        double[] l = dev.poxshapes.route.Routes.hotLine;
        if (l != null) {
            float x = (float) (l[0] + 0.5 - cam.x), y = (float) (l[1] + 1.12 - cam.y), z = (float) (l[2] + 0.5 - cam.z);
            float s = Math.max(0.12f, Math.min(0.7f, (float) Math.sqrt(x * x + y * y + z * z) * 0.009f));
            box(bb, x - s, y - s, z - s, x + s, y + s, z + s, 240, 0xFD, 0xE0, 0x47);
        }
        // a way that is about to split off: from there to the cursor
        var split = dev.poxshapes.route.Routes.split;
        if (split != null) {
            double[] p = split.place(), to = l != null ? l : LiveRender.target == null ? null : new double[]{LiveRender.target[0], LiveRender.target[1], LiveRender.target[2]};
            float x = (float) (p[0] + 0.5 - cam.x), y = (float) (p[1] + 1.12 - cam.y), z = (float) (p[2] + 0.5 - cam.z);
            float s = Math.max(0.14f, Math.min(0.8f, (float) Math.sqrt(x * x + y * y + z * z) * 0.011f));
            box(bb, x - s, y - s, z - s, x + s, y + s, z + s, 240, 0xFB, 0x92, 0x3C);
            if (to != null) beam(bb, x, y, z, (float) (to[0] + 0.5 - cam.x), (float) (to[1] + 1.12 - cam.y), (float) (to[2] + 0.5 - cam.z), 0.05f, 220, orange);
        }
        return !route.points.isEmpty();
    }

    static List<String> wrapNote(String t, int max) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String w : t.toUpperCase(java.util.Locale.ROOT).split(" ")) {
            if (line.length() > 0 && line.length() + 1 + w.length() > max) { out.add(line.toString()); line.setLength(0); if (out.size() == 2) break; }
            if (line.length() > 0) line.append(' ');
            line.append(w);
        }
        if (line.length() > 0 && out.size() < 3) out.add(line.length() > max ? line.substring(0, max) : line.toString());
        return out;
    }

    /** Pixel letters (5x7 font) facing the camera, centred on (cx, y, cz). */
    static void pixelText(BufferBuilder bb, String text, float cx, float y, float cz, float rx, float rz, float px, int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        String t = text.toUpperCase(java.util.Locale.ROOT);
        int total = 0;
        for (char ch : t.toCharArray()) total += (ch == ' ' ? 3 : dev.poxshapes.shape.Font5x7.glyph(ch)[0].length()) + 1;
        float u = -total * px / 2f, top = y + 7 * px;
        for (char ch : t.toCharArray()) {
            if (ch == ' ') { u += 4 * px; continue; }
            String[] gl = dev.poxshapes.shape.Font5x7.glyph(ch);
            for (int row = 0; row < 7; row++) for (int col = 0; col < gl[row].length(); col++) {
                if (gl[row].charAt(col) != '#') continue;
                float u0 = u + col * px, u1 = u0 + px, v1 = top - row * px, v0 = v1 - px;
                float ax = cx + rx * u0, az = cz + rz * u0, bx2 = cx + rx * u1, bz2 = cz + rz * u1;
                quadBoth(bb, ax, v0, az, bx2, v0, bz2, bx2, v1, bz2, ax, v1, az, 230, r, g, b);
            }
            u += (gl[0].length() + 1) * px;
        }
    }

    /** Thin bar between two points (as a chain of small boxes). */
    static void beam(BufferBuilder bb, float x0, float y0, float z0, float x1, float y1, float z1, float t, int a, int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        int n = Math.max(1, Math.min(400, (int) Math.ceil(len / 0.25f)));
        for (int i = 0; i < n; i++) {
            float f0 = (float) i / n, f1 = (float) (i + 1) / n;
            float ax = x0 + dx * f0, ay = y0 + dy * f0, az = z0 + dz * f0, bx2 = x0 + dx * f1, by2 = y0 + dy * f1, bz2 = z0 + dz * f1;
            box(bb, Math.min(ax, bx2) - t, Math.min(ay, by2) - t, Math.min(az, bz2) - t, Math.max(ax, bx2) + t, Math.max(ay, by2) + t, Math.max(az, bz2) + t, a, r, g, b);
        }
    }

    private static final Mesh AXES = new Mesh();

    /** Round shapes (circle, sphere, stairs ...) are centred on their origin; others use the middle of their box. */
    static boolean round(Shape s) { return s.type.param("r") != null || s.type.param("rx") != null; }

    /** Centre (x, z) of a shape in world coordinates: the true centre of round shapes, also in even mode. */
    public static float[] centre(Shape s) {
        ShapeRuntime rt = s.rt;
        if (round(s)) {
            float off = s.get("even") >= 0.5 ? 0f : 0.5f;
            return new float[]{rt.ox + off, rt.oz + off};
        }
        return new float[]{(rt.minX + rt.maxX + 1) / 2f, (rt.minZ + rt.maxZ + 1) / 2f};
    }

    /** Centre lines (north-south and east-west) and a vertical centre line of the selected shape. */
    private static void drawAxes(Vec3d cam, Matrix4f view, Matrix4f proj, ShaderProgram shader) {
        if (!Settings.showAxes && !LiveRender.axes) return;
        Shape s = ShapeManager.selected();
        if (s == null || !ShapeManager.shown(s) || s.rt.total == 0) return;
        ShapeRuntime rt = s.rt;
        float[] cc = centre(s);
        float cx = cc[0], cz = cc[1];
        float y = rt.oy + 0.5f;
        int r = (Theme.ACCENT_LIGHT >> 16) & 255, g = (Theme.ACCENT_LIGHT >> 8) & 255, b = Theme.ACCENT_LIGHT & 255;
        float t = 0.04f;
        try (BufferAllocator alloc = new BufferAllocator(8 * 6 * 4 * 16 + 64 * 6 * 4 * 16)) {
            BufferBuilder bb = new BufferBuilder(alloc, Mesh.quads(), VertexFormats.POSITION_COLOR);
            float x0 = (float) (rt.minX - 1 - cam.x), x1 = (float) (rt.maxX + 2 - cam.x);
            float z0 = (float) (rt.minZ - 1 - cam.z), z1 = (float) (rt.maxZ + 2 - cam.z);
            float ccx = (float) (cx - cam.x), ccz = (float) (cz - cam.z), yy = (float) (y - cam.y);
            box(bb, x0, yy - t, ccz - t, x1, yy + t, ccz + t, 200, r, g, b);           // east-west
            box(bb, ccx - t, yy - t, z0, ccx + t, yy + t, z1, 200, r, g, b);           // north-south
            float y0 = (float) (rt.minY - cam.y), y1 = (float) (rt.maxY + 1 - cam.y);
            box(bb, ccx - t, y0, ccz - t, ccx + t, y1, ccz + t, 140, r, g, b);           // vertical
            // vertical centre lines of the other round shapes: lines that meet = shapes stacked exactly
            for (Shape o : ShapeManager.shapes) {
                if (o == s || !ShapeManager.shown(o) || o.rt.total == 0 || !round(o) || dev.poxshapes.LiveEdit.isLive(o)) continue;
                float[] oc = centre(o);
                if (Math.abs(oc[0] - cx) > 64 || Math.abs(oc[1] - cz) > 64) continue;
                boolean same = Math.abs(oc[0] - cx) < 0.01 && Math.abs(oc[1] - cz) < 0.01;
                int col = same ? 0x34D399 : 0xF59E0B;
                float ox = (float) (oc[0] - cam.x), oz = (float) (oc[1] - cam.z);
                box(bb, ox - t, (float) (o.rt.minY - cam.y), oz - t, ox + t, (float) (o.rt.maxY + 1 - cam.y), oz + t, 170, (col >> 16) & 255, (col >> 8) & 255, col & 255);
            }
            BuiltBuffer built = bb.endNullable();
            if (built == null) return;
            AXES.upload(built);
        }
        forceDepth(false);
        AXES.draw(view, proj, shader);
        forceDepth(Settings.depthTest);
    }

    private static final Mesh MARKS = new Mesh();
    private static final int MARK_A = 0x3B82F6, MARK_B = 0xF59E0B, MARK_BOX = 0x7EB0FF;

    /** Marker A / B: coloured frame, a short beam and a floating pixel letter; plus a box around the marked area. */
    /** Marked area and the line of the path tool, for the editor in a window of another mod. */
    public static void drawTools(float yaw, Vec3d cam, Matrix4f view, Matrix4f proj) {
        ShaderProgram shader = GameRenderer.getPositionColorProgram();
        if (shader == null) return;
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        drawMarks(yaw, cam, view, proj, shader);
        if (!dev.poxshapes.route.Routes.toolOpen) return;
        try (BufferAllocator alloc = new BufferAllocator(64 * 1024)) {
            BufferBuilder bb = new BufferBuilder(alloc, Mesh.quads(), VertexFormats.POSITION_COLOR);
            double a = Math.toRadians(yaw);
            BuiltBuffer built = routeHandles(bb, cam, (float) -Math.cos(a), (float) -Math.sin(a)) ? bb.endNullable() : null;
            if (built == null) return;
            HELPERS.upload(built);
        }
        // lines and points are seen through the blocks, so a line in a hollow is never lost
        forceDepth(false);
        RenderSystem.disableCull();
        HELPERS.draw(view, proj, shader);
        RenderSystem.enableCull();
        forceDepth(true);
    }

    private static void drawMarks(float yawDeg, Vec3d cam, Matrix4f view, Matrix4f proj, ShaderProgram shader) {
        int[] a = ShapeManager.markA, b = ShapeManager.markB;
        if (a == null && b == null) return;
        float yaw = (float) Math.toRadians(yawDeg);
        float rx = (float) -Math.cos(yaw), rz = (float) -Math.sin(yaw);    // camera "right" on the ground plane
        try (BufferAllocator alloc = new BufferAllocator(64 * 1024)) {
            BufferBuilder bb = new BufferBuilder(alloc, Mesh.quads(), VertexFormats.POSITION_COLOR);
            if (a != null && b != null) {
                // selection box: 12 thin edges + very light faces
                float x0 = (float) (Math.min(a[0], b[0]) - cam.x), y0 = (float) (Math.min(a[1], b[1]) - cam.y), z0 = (float) (Math.min(a[2], b[2]) - cam.z);
                float x1 = (float) (Math.max(a[0], b[0]) + 1 - cam.x), y1 = (float) (Math.max(a[1], b[1]) + 1 - cam.y), z1 = (float) (Math.max(a[2], b[2]) + 1 - cam.z);
                edges(bb, x0 - 0.005f, y0 - 0.005f, z0 - 0.005f, x1 + 0.005f, y1 + 0.005f, z1 + 0.005f, 0.012f, 150, MARK_BOX);
                int fr = (MARK_BOX >> 16) & 255, fg = (MARK_BOX >> 8) & 255, fb = MARK_BOX & 255;
                int fa = 8;
                // faces, both windings so they show from inside and outside
                float[][] f = {{x0, y0, z0, x1, y0, z1}, {x0, y1, z0, x1, y1, z1}};
                for (float[] q : f) { quadBoth(bb, q[0], q[1], q[2], q[3], q[1], q[2], q[3], q[1], q[5], q[0], q[1], q[5], fa, fr, fg, fb); }
                quadBoth(bb, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, fa, fr, fg, fb);
                quadBoth(bb, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, fa, fr, fg, fb);
                quadBoth(bb, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, fa, fr, fg, fb);
                quadBoth(bb, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, fa, fr, fg, fb);
                int ha = 84;                                           // the wall under the cursor (live editor, area tool)
                switch (ShapeManager.markFace) {
                    case 0 -> quadBoth(bb, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, ha, fr, fg, fb);
                    case 1 -> quadBoth(bb, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, ha, fr, fg, fb);
                    case 2 -> quadBoth(bb, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, ha, fr, fg, fb);
                    case 3 -> quadBoth(bb, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, ha, fr, fg, fb);
                    case 4 -> quadBoth(bb, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, ha, fr, fg, fb);
                    case 5 -> quadBoth(bb, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, ha, fr, fg, fb);
                    default -> { }
                }
            }
            if (a != null) marker(bb, a, cam, 'A', MARK_A, rx, rz);
            if (b != null) marker(bb, b, cam, 'B', MARK_B, rx, rz);
            BuiltBuffer built = bb.endNullable();
            if (built == null) return;
            MARKS.upload(built);
        }
        forceDepth(!ShapeManager.markThrough);   // hidden behind blocks, like real things in the world (not while its walls are moved)
        RenderSystem.disableCull();
        MARKS.draw(view, proj, shader);
        RenderSystem.enableCull();
        forceDepth(Settings.depthTest);
    }

    private static void marker(BufferBuilder bb, int[] p, Vec3d cam, char letter, int color, float rx, float rz) {
        float x0 = (float) (p[0] - cam.x), y0 = (float) (p[1] - cam.y), z0 = (float) (p[2] - cam.z);
        edges(bb, x0 - 0.01f, y0 - 0.01f, z0 - 0.01f, x0 + 1.01f, y0 + 1.01f, z0 + 1.01f, 0.018f, 200, color);
        int r = (color >> 16) & 255, g = (color >> 8) & 255, b = color & 255;
        box(bb, x0 + 0.48f, y0 + 1.02f, z0 + 0.48f, x0 + 0.52f, y0 + 1.45f, z0 + 0.52f, 140, r, g, b);
        // small pixel letter (5x7 font) facing the camera, above the block
        String[] gl = dev.poxshapes.shape.Font5x7.glyph(letter);
        float px = 0.055f, w = gl[0].length() * px;
        float cx = x0 + 0.5f, cz = z0 + 0.5f, top = y0 + 1.55f + 7 * px;
        for (int row = 0; row < 7; row++) for (int col = 0; col < gl[row].length(); col++) {
            if (gl[row].charAt(col) != '#') continue;
            float u0 = -w / 2 + col * px, u1 = u0 + px, v1 = top - row * px, v0 = v1 - px;
            float ax = cx + rx * u0, az = cz + rz * u0, bx2 = cx + rx * u1, bz2 = cz + rz * u1;
            quadBoth(bb, ax, v0, az, bx2, v0, bz2, bx2, v1, bz2, ax, v1, az, 210, r, g, b);
        }
    }

    /** 12 thin bars along the edges of a box. */
    private static void edges(BufferBuilder bb, float x0, float y0, float z0, float x1, float y1, float z1, float t, int a, int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        for (float y : new float[]{y0, y1}) for (float z : new float[]{z0, z1}) box(bb, x0, y - t, z - t, x1, y + t, z + t, a, r, g, b);
        for (float x : new float[]{x0, x1}) for (float z : new float[]{z0, z1}) box(bb, x - t, y0, z - t, x + t, y1, z + t, a, r, g, b);
        for (float x : new float[]{x0, x1}) for (float y : new float[]{y0, y1}) box(bb, x - t, y - t, z0, x + t, y + t, z1, a, r, g, b);
    }

    private static void quadBoth(BufferBuilder bb, float ax, float ay, float az, float bx, float by, float bz,
                                 float cx, float cy, float cz, float dx, float dy, float dz, int a, int r, int g, int b) {
        int col = (a << 24) | (r << 16) | (g << 8) | b;
        bb.vertex(ax, ay, az).color(col); bb.vertex(bx, by, bz).color(col); bb.vertex(cx, cy, cz).color(col); bb.vertex(dx, dy, dz).color(col);
    }

    private static void box(BufferBuilder bb, float x0, float y0, float z0, float x1, float y1, float z1, int a, int r, int g, int b) {
        cube(bb, (x0 + x1) / 2f, (y0 + y1) / 2f, (z0 + z1) / 2f, 0f, 0f, a, r, g, b, (x1 - x0) / 2f, (y1 - y0) / 2f, (z1 - z0) / 2f);
    }

    /**
     * Sets the depth test for real. Other mods (e.g. Sodium) may change the GL state directly, so the
     * cached state in RenderSystem can be wrong and a plain enable call would do nothing.
     * Toggling forces the actual GL calls.
     */
    static void forceDepth(boolean on) {
        if (on) {
            RenderSystem.disableDepthTest();
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(519); // GL_ALWAYS
            RenderSystem.depthFunc(515); // GL_LEQUAL: hidden behind blocks
        } else {
            RenderSystem.enableDepthTest();
            RenderSystem.disableDepthTest();
        }
    }

    /** {lowest, highest, ghost below 0/1, ghost above 0/1} or null when layer mode is off. */
    private static int[] currentLayer() {
        int[] r = ShapeManager.layerRange();
        if (r == null) return null;
        return new int[]{r[0], r[1], Settings.ghostLayer ? 1 : 0, Settings.ghostAbove ? 1 : 0};
    }

    /** Cut view: hides one side of the shape, measured from its origin. */
    static boolean cut(ShapeRuntime rt, int x, int y, int z) {
        int o = Settings.cutOffset;
        switch (Settings.cutMode) {
            case 1: return z < rt.oz + o;
            case 2: return z > rt.oz + o;
            case 3: return x < rt.ox + o;
            case 4: return x > rt.ox + o;
            case 5: return y > rt.oy + o;
            case 6: return y < rt.oy + o;
            default: return false;
        }
    }

    /** 0 = hidden, 1 = normal, 2 = ghost. */
    private static int clsY(int[] L, int wy) {
        if (L == null) return 1;
        if (wy >= L[0] && wy <= L[1]) return 1;
        if (L[2] == 1 && wy == L[0] - 1) return 2;
        if (L[3] == 1 && wy == L[1] + 1) return 2;
        return 0;
    }

    private static float alphaOf(int cls, float a) { return cls == 2 ? a * 0.3f : cls == 1 ? a : 0f; }

    // ------------------------------------------------------------------ animations
    private static final int KIND_LAYER = 0, KIND_OUT = 1, KIND_IN = 2;
    private static final int MODE_OUT = 0, MODE_IN = 1, MODE_ALPHA = 2;

    private static final class Fade {
        final float x, y, z; final int rgb; final float aFrom, aTo; final int mode, kind;
        final long start; final int dur;
        final Shape shape; final Section sec; final long key;
        Fade(float x, float y, float z, int rgb, float aFrom, float aTo, int mode, int kind, long start, int dur, Shape shape, Section sec, long key) {
            this.x = x; this.y = y; this.z = z; this.rgb = rgb; this.aFrom = aFrom; this.aTo = aTo; this.mode = mode; this.kind = kind;
            this.start = start; this.dur = dur; this.shape = shape; this.sec = sec; this.key = key;
        }
        /** Animates a normally shown cube (not only the faint ghost layer). */
        boolean alphaFull() { return Math.max(aFrom, aTo) >= shape.alpha * 0.99f; }
    }

    private static final Mesh FADES = new Mesh();
    private static final ArrayList<Fade> fades = new ArrayList<>();
    /** Cubes left out of the section meshes while a layer transition animates them. */
    private static final Map<Shape, HashSet<Long>> hidden = new HashMap<>();
    /** Cubes that are currently animating back in after a block was removed. */
    private static final Map<Shape, HashMap<Long, Fade>> appearing = new HashMap<>();
    private static final ArrayList<Section> touched = new ArrayList<>();
    private static long transitionEnd;
    private static String lastLayerKey;
    private static int[] lastLayer;
    private static boolean forceRebuild;
    private static final int MAX_LAYER_FADES = 30_000, MAX_POPS = 3_000;

    static int ms(int base) { return Math.max(40, Math.round(base / Math.max(0.1f, Settings.animSpeed))); }

    private static long pk(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    private static void endTransition() {
        if (transitionEnd == 0 && hidden.isEmpty()) return;
        hidden.clear();
        fades.removeIf(f -> f.kind == KIND_LAYER);
        for (Section sec : touched) sec.dirty = true;
        touched.clear();
        transitionEnd = 0;
        forceRebuild = true;
    }

    private static void startTransition(int[] from, int[] to, Vec3d cam) {
        endTransition();
        long now = System.currentTimeMillis();
        double maxD = Settings.dist() + 14.0, maxD2 = maxD * maxD;
        int count = 0, dur = ms(320);
        for (Shape s : ShapeManager.shapes) {
            if (!ShapeManager.shown(s)) continue;
            HashSet<Long> set = new HashSet<>();
            for (Section sec : s.rt.sections.values()) {
                int bx = sec.sx << 4, by = sec.sy << 4, bz = sec.sz << 4;
                if (!touchesEither(from, to, by + sec.minLy, by + sec.maxLy)) continue;
                double dx = bx + 8 - cam.x, dy = by + 8 - cam.y, dz = bz + 8 - cam.z;
                if (dx * dx + dy * dy + dz * dz > maxD2) continue;
                boolean any = false;
                for (int wi = 0; wi < 64; wi++) {
                    long bits = sec.member[wi];
                    while (bits != 0) {
                        int bit = Long.numberOfTrailingZeros(bits);
                        bits &= bits - 1;
                        int i = (wi << 6) | bit;
                        if (Settings.hidePlaced && sec.isPlaced(i)) continue;
                        int wy = by + (i >> 8);
                        int c0 = clsY(from, wy), c1 = clsY(to, wy);
                        if (c0 == c1) continue;
                        if (++count > MAX_LAYER_FADES) { endTransition(); return; }
                        int wx = bx + (i & 15), wz = bz + ((i >> 4) & 15);
                        int mode = c0 == 0 ? MODE_IN : c1 == 0 ? MODE_OUT : MODE_ALPHA;
                        long k = pk(wx, wy, wz);
                        fades.add(new Fade(wx, wy, wz, s.color, alphaOf(c0, s.alpha), alphaOf(c1, s.alpha), mode, KIND_LAYER, now, dur, s, sec, k));
                        set.add(k);
                        any = true;
                    }
                }
                if (any) { touched.add(sec); sec.dirty = true; }
            }
            if (!set.isEmpty()) hidden.put(s, set);
        }
        if (count > 0) transitionEnd = now + dur;
        forceRebuild = true;
    }

    private static boolean touchesEither(int[] a, int[] b, int minY, int maxY) {
        return touches(a, minY, maxY) || touches(b, minY, maxY);
    }

    private static boolean touches(int[] L, int minY, int maxY) {
        if (L == null) return true;
        return maxY >= L[0] - 1 && minY <= L[1] + 1;
    }

    /** A cube that just got filled by a block animates away instead of vanishing. */
    public static void popOut(Shape s, int x, int y, int z) {
        cancelAppear(s, pk(x, y, z));
        if (!Settings.anim() || !Settings.animPlace || !Settings.hidePlaced || !ShapeManager.shown(s) || fades.size() > MAX_POPS + MAX_LAYER_FADES) return;
        int c = clsY(currentLayer(), y);
        if (c == 0) return;
        fades.add(new Fade(x, y, z, s.color, alphaOf(c, s.alpha), 0f, MODE_OUT, KIND_OUT, System.currentTimeMillis(), ms(230), s, null, 0));
    }

    /** A cube whose block was removed animates back in. It stays out of the mesh until the animation ends. */
    public static void popIn(Shape s, Section sec, int x, int y, int z) {
        if (!Settings.anim() || !Settings.animRemove || !Settings.hidePlaced || !ShapeManager.shown(s) || fades.size() > MAX_POPS + MAX_LAYER_FADES) return;
        int c = clsY(currentLayer(), y);
        if (c == 0) return;
        long k = pk(x, y, z);
        cancelAppear(s, k);
        Fade f = new Fade(x, y, z, s.color, 0f, alphaOf(c, s.alpha), MODE_IN, KIND_IN, System.currentTimeMillis(), ms(280), s, sec, k);
        fades.add(f);
        appearing.computeIfAbsent(s, q -> new HashMap<>()).put(k, f);
    }

    private static void cancelAppear(Shape s, long k) {
        HashMap<Long, Fade> m = appearing.get(s);
        if (m == null) return;
        Fade f = m.remove(k);
        if (f != null) { fades.remove(f); if (f.sec != null) f.sec.dirty = true; }
    }

    /** Finished "appear" animations hand their cube back to the section mesh (same frame, no flicker). */
    private static void expireAppears(long now) {
        if (appearing.isEmpty()) return;
        for (var it = appearing.values().iterator(); it.hasNext(); ) {
            HashMap<Long, Fade> m = it.next();
            m.values().removeIf(f -> {
                if (now - f.start < f.dur) return false;
                fades.remove(f);
                if (f.sec != null) f.sec.dirty = true;
                forceRebuild = true;
                return true;
            });
            if (m.isEmpty()) it.remove();
        }
    }

    private static float easeOut(float t) { return 1f - (1f - t) * (1f - t) * (1f - t); }

    private static float easeOutBack(float t) {
        float c1 = 1.70158f, c3 = c1 + 1f;
        float u = t - 1f;
        return 1f + c3 * u * u * u + c1 * u * u;
    }

    /** Blueprint position of a fade as a textured mini block state, or null (plain cube). */
    private static BlockState miniState(Fade f) {
        if (!Settings.mini() || f.sec == null || f.sec.pal == null) return null;
        ShapeRuntime rt = f.shape.rt;
        if (rt.paletteStates == null || rt.paletteAny) return null;
        int pv = f.sec.palAt(Section.index((int) f.x & 15, (int) f.y & 15, (int) f.z & 15)) - 1;
        if (pv < 0 || pv >= rt.paletteStates.length || !(rt.paletteStates[pv] instanceof BlockState st)) return null;
        try {
            if (!OwnLook.of(st).isEmpty()) return st;
            if (st.getRenderType().ordinal() != 2) return null;   // 2 = MODEL
            BakedModel m = MinecraftClient.getInstance().getBlockRenderManager().getModel(st);
            return m == null || m.isBuiltin() ? null : st;
        } catch (Exception e) { return null; }
    }

    /** Colour of a fade cube: the block colour for blueprints (like the section mesh), else the shape colour. */
    private static int fadeColor(Fade f) {
        if (f.sec != null && f.sec.pal != null && Settings.blueprintColors && f.shape.rt.paletteColors != null && !f.shape.rt.paletteAny) {
            int pv = f.sec.palAt(Section.index((int) f.x & 15, (int) f.y & 15, (int) f.z & 15)) - 1;
            if (pv >= 0 && pv < f.shape.rt.paletteColors.length) return f.shape.rt.paletteColors[pv];
        }
        return f.rgb;
    }

    private static final Mesh MINI_FADES = new Mesh();
    private static final net.minecraft.util.math.random.Random FADE_RANDOM = net.minecraft.util.math.random.Random.create(42L);

    private static void drawFades(WorldRenderContext ctx, Vec3d cam, Matrix4f view, Matrix4f proj, ShaderProgram shader, long now) {
        if (fades.isEmpty()) return;
        fades.removeIf(f -> f.kind == KIND_OUT && now - f.start >= f.dur);
        if (fades.isEmpty()) return;
        float full = Settings.cubeSize;
        int style = Settings.animStyle;
        MinecraftClient mc = MinecraftClient.getInstance();
        boolean anyMini = false;
        try (BufferAllocator alloc = new BufferAllocator(Math.min(fades.size(), 40_000) * 6 * 4 * 16 + 1024);
             BufferAllocator talloc = new BufferAllocator(64 * 1024); OwnLook.Batch ownFades = new OwnLook.Batch()) {
            BufferBuilder bb = new BufferBuilder(alloc, Mesh.quads(), VertexFormats.POSITION_COLOR);
            BufferBuilder tb = new BufferBuilder(talloc, Mesh.quads(), VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL);
            MatrixStack ms = new MatrixStack();
            net.minecraft.util.math.Direction[] dirs = net.minecraft.util.math.Direction.values();
            int miniCount = 0;
            for (Fade f : fades) {
                float t = Math.max(0f, Math.min(1f, (now - f.start) / (float) f.dur));
                float alpha, scale = 1f, dy = 0f, rot = 0f;
                if (f.mode == MODE_ALPHA) {
                    alpha = f.aFrom + (f.aTo - f.aFrom) * easeOut(t);
                } else {
                    boolean in = f.mode == MODE_IN;
                    float base = in ? f.aTo : f.aFrom;
                    float v = in ? 1f - easeOut(t) : easeOut(t); // 0 = full cube, 1 = gone
                    float af;
                    switch (style) {
                        case 0 -> af = 1f - v;                                   // Fade
                        case 2 -> {                                              // Pop
                            if (in) { scale = Math.max(0f, easeOutBack(t)); af = Math.min(1f, t * 2.5f); }
                            else if (t < 0.3f) { scale = 1f + 0.18f * (t / 0.3f); af = 1f; }
                            else { float u = (t - 0.3f) / 0.7f; scale = 1.18f * (1f - easeOut(u)); af = 1f - u; }
                        }
                        case 3 -> { af = 1f - v; dy = 0.7f * v; }                 // Slide (rises away, drops in)
                        case 4 -> { af = 1f - v; scale = 1f - 0.6f * v; rot = v * (float) Math.PI; } // Spin
                        default -> { af = 1f - v; scale = 1f - 0.85f * v; }       // Shrink
                    }
                    alpha = base * af;
                }
                float sz = full * scale;
                if (alpha <= 0.01f || sz <= 0.01f) continue;
                BlockState mst = miniCount < 400 ? miniState(f) : null;
                if (mst != null) {
                    // the real (mini) block animates instead of a plain cube
                    float ma = Math.max(0f, Math.min(1f, alpha / Math.max(0.05f, f.shape.alpha))) * Settings.miniAlpha;
                    ms.push();
                    ms.translate((float) (f.x + 0.5 - cam.x), (float) (f.y + 0.5 + dy - cam.y), (float) (f.z + 0.5 - cam.z));
                    if (rot != 0f) ms.multiply(new org.joml.Quaternionf().rotationY(rot));
                    ms.scale(sz, sz, sz);
                    ms.translate(-0.5f, -0.5f, -0.5f);
                    try {
                        ownFades.add(OwnLook.of(mst), ms.peek().getPositionMatrix(), false, false, ma);
                        BakedModel model = mc.getBlockRenderManager().getModel(mst);
                        int tint = -2;
                        for (int d = -1; d < 6 && mst.getRenderType().ordinal() == 2; d++) {
                            FADE_RANDOM.setSeed(42L);
                            for (net.minecraft.client.render.model.BakedQuad q : model.getQuads(mst, d < 0 ? null : dirs[d], FADE_RANDOM)) {
                                float cr = 1f, cg = 1f, cb = 1f;
                                if (q.getColorIndex() != -1) {
                                    if (tint == -2) tint = mc.getBlockColors().getColor(mst, null, null, q.getColorIndex());
                                    if (tint != -1) { cr = ((tint >> 16) & 255) / 255f; cg = ((tint >> 8) & 255) / 255f; cb = (tint & 255) / 255f; }
                                }
                                tb.quad(ms.peek(), q, cr, cg, cb, ma, FULL_BRIGHT, 0);
                            }
                        }
                        anyMini = true;
                        miniCount++;
                        ms.pop();
                        continue;
                    } catch (Exception e) {
                        ms.pop();
                    }
                }
                int col = fadeColor(f);
                int ai = Math.max(1, Math.min(255, Math.round(alpha * 255)));
                int r = (col >> 16) & 255, g = (col >> 8) & 255, b = col & 255;
                cube(bb, (float) (f.x + 0.5 - cam.x), (float) (f.y + 0.5 + dy - cam.y), (float) (f.z + 0.5 - cam.z), sz / 2f, rot, ai, r, g, b);
            }
            BuiltBuffer built = bb.endNullable();
            if (built != null) { FADES.upload(built); FADES.draw(view, proj, shader); }
            BuiltBuffer tbuilt = anyMini ? tb.endNullable() : null;
            if (tbuilt != null) {
                MINI_FADES.upload(tbuilt);
                ShaderProgram tr = GameRenderer.getRenderTypeTranslucentProgram();
                if (tr != null) {
                    RenderSystem.setShader(GameRenderer::getRenderTypeTranslucentProgram);
                    if (tr.chunkOffset != null) tr.chunkOffset.set(0f, 0f, 0f);
                    RenderSystem.setShaderTexture(0, SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
                    ctx.lightmapTextureManager().enable();
                    MINI_FADES.draw(view, proj, tr);
                    ctx.lightmapTextureManager().disable();
                    RenderSystem.setShader(GameRenderer::getPositionColorProgram);
                }
            }
            List<OwnLook.Drawn> od = anyMini ? ownFades.upload() : null;
            if (od != null) {
                ShaderProgram tr = GameRenderer.getRenderTypeTranslucentProgram();
                if (tr != null) {
                    RenderSystem.setShader(GameRenderer::getRenderTypeTranslucentProgram);
                    if (tr.chunkOffset != null) tr.chunkOffset.set(0f, 0f, 0f);
                    ctx.lightmapTextureManager().enable();
                    for (OwnLook.Drawn d : od) OwnLook.draw(d, view, proj, tr);
                    ctx.lightmapTextureManager().disable();
                    RenderSystem.setShader(GameRenderer::getPositionColorProgram);
                }
                OwnLook.close(od);
            }
        }
    }

    private static final int[][] FACES = {{0, 1, 5, 4}, {2, 6, 7, 3}, {0, 2, 3, 1}, {4, 5, 7, 6}, {0, 4, 6, 2}, {1, 3, 7, 5}};
    private static final float[] FACE_SHADE = {0.55f, 1f, 0.8f, 0.8f, 0.68f, 0.68f};

    /** Cube around a centre, optionally rotated around the Y axis. */
    private static void cube(BufferBuilder bb, float cx, float cy, float cz, float h, float rot, int a, int r, int g, int b) {
        cube(bb, cx, cy, cz, 0f, rot, a, r, g, b, h, h, h);
    }

    /** Box around a centre with half sizes hx, hy, hz, optionally rotated around the Y axis. */
    private static void cube(BufferBuilder bb, float cx, float cy, float cz, float unused, float rot, int a, int r, int g, int b,
                             float hx, float hy, float hz) {
        float c = (float) Math.cos(rot), sn = (float) Math.sin(rot);
        float[] px = new float[8], py = new float[8], pz = new float[8];
        for (int i = 0; i < 8; i++) {
            float lx = (i & 1) != 0 ? hx : -hx, ly = (i & 2) != 0 ? hy : -hy, lz = (i & 4) != 0 ? hz : -hz;
            px[i] = cx + lx * c - lz * sn; py[i] = cy + ly; pz[i] = cz + lx * sn + lz * c;
        }
        for (int fi = 0; fi < 6; fi++) {
            int col = shade(a, r, g, b, FACE_SHADE[fi]);
            for (int v : FACES[fi]) bb.vertex(px[v], py[v], pz[v]).color(col);
        }
    }

    // ------------------------------------------------------------------ mesh building
    /** 0 = not drawn, 1 = normal, 2 = ghost layer. */
    private static int cls(ShapeRuntime rt, HashSet<Long> hide, HashMap<Long, Fade> app, int wx, int wy, int wz, int[] layer) {
        Section s = rt.at(wx, wy, wz);
        if (s == null) return 0;
        int i = Section.index(wx & 15, wy & 15, wz & 15);
        if (!s.has(i)) return 0;
        if (Settings.hidePlaced && s.isPlaced(i)) return 0;
        if (hide != null && hide.contains(pk(wx, wy, wz))) return 0;
        if (app != null && app.containsKey(pk(wx, wy, wz))) return 0;
        if (Settings.cutMode != 0 && cut(rt, wx, wy, wz)) return 0;
        if (dev.poxshapes.BuildGuide.on(rt)) return dev.poxshapes.BuildGuide.cls(wx, wy, wz);
        int c = clsY(layer, wy);
        if (layer != null && Settings.layerCatchUp) {
            // layer mode, "placeable blocks only": a block shows once it can be placed, i.e. a real block touches it.
            // A block that will never get a neighbour from the build (only air around it) shows in its own layer.
            if (c == 1 && !ShapeManager.placeable(rt, wx, wy, wz)) return 0;
            // a block of a lower layer that could not be placed comes back as soon as something touches it
            if (c != 1 && wy < layer[0] && ShapeManager.caughtUp(rt, wx, wy, wz)) c = 1;
        }
        if (c == 0) return 0;
        // inner blocks (all six sides belong to the shape) wait until a block next to them is placed
        if (Settings.hideInner && inner(rt, wx, wy, wz)) return 0;
        // focus on one block type: the others are dimmed or hidden
        if (Focus.current != null && Focus.out(rt, s, i)) return Settings.focusHide ? 0 : 2;
        return c;
    }

    private static boolean inner(ShapeRuntime rt, int x, int y, int z) {
        for (int[] d : DIRS) {
            Section n = rt.at(x + d[0], y + d[1], z + d[2]);
            if (n == null) return false;
            int j = Section.index((x + d[0]) & 15, (y + d[1]) & 15, (z + d[2]) & 15);
            if (!n.has(j) || n.isPlaced(j)) return false;
        }
        return true;
    }

    /** Another block of the same shape next to this spot (one that will be built later and can carry it). */
    private static boolean buildNeighbour(ShapeRuntime rt, int x, int y, int z) {
        for (int[] d : DIRS) {
            Section s = rt.at(x + d[0], y + d[1], z + d[2]);
            if (s != null && s.has(Section.index((x + d[0]) & 15, (y + d[1]) & 15, (z + d[2]) & 15))) return true;
        }
        return false;
    }

    private static final net.minecraft.util.math.BlockPos.Mutable SUP = new net.minecraft.util.math.BlockPos.Mutable();

    /** A real block next to this spot, so a block can be placed against it. */
    private static boolean supported(int x, int y, int z) {
        var w = MinecraftClient.getInstance().world;
        if (w == null) return false;
        for (int[] d : DIRS) {
            BlockState st = w.getBlockState(SUP.set(x + d[0], y + d[1], z + d[2]));
            if (st != null && !st.isAir() && !ShapeManager.isDecoration(st)) return true;
        }
        return false;
    }

    private static final ArrayList<Object[]> wrongPass = new ArrayList<>();
    private static final ArrayList<Object[]> modelPass = new ArrayList<>();
    private static final ArrayList<Object[]> clearPass = new ArrayList<>();

    private static final ArrayList<Object[]> ghostPass = new ArrayList<>();
    /** Chests, signs, beds ... ({@link OwnLook}): mesh with texture, matrix. */
    private static final ArrayList<Object[]> ownPass = new ArrayList<>(), ownGhosts = new ArrayList<>();

    /** Their faces are thin in places (chains, the back of a banner), so both sides are drawn. */
    private static void drawOwn(ArrayList<Object[]> l, Matrix4f proj, ShaderProgram tr) {
        if (l.isEmpty()) return;
        RenderSystem.disableCull();
        for (Object[] o : l) OwnLook.draw((OwnLook.Drawn) o[0], (Matrix4f) o[1], proj, tr);
        RenderSystem.enableCull();
    }

    /** Mini blocks of the ghost layers: the same textured blocks, only see-through. */
    private static void drawGhosts(WorldRenderContext ctx, Matrix4f proj) {
        ShaderProgram tr = GameRenderer.getRenderTypeTranslucentProgram();
        if (tr == null) { ghostPass.clear(); ownGhosts.clear(); return; }
        try {
            RenderSystem.setShader(GameRenderer::getRenderTypeTranslucentProgram);
            if (tr.chunkOffset != null) tr.chunkOffset.set(0f, 0f, 0f);
            RenderSystem.setShaderTexture(0, SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
            ctx.lightmapTextureManager().enable();
            RenderSystem.depthMask(false);
            RenderSystem.setShaderColor(1f, 1f, 1f, Math.max(0.08f, Math.min(1f, Settings.miniAlpha)) * 0.35f);
            for (Object[] o : ghostPass) ((Mesh) o[0]).draw((Matrix4f) o[1], proj, tr);
            drawOwn(ownGhosts, proj, tr);
        } finally {
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            ctx.lightmapTextureManager().disable();
            ghostPass.clear();
            ownGhosts.clear();
        }
    }

    /** See-through mini blocks (stained glass, ice ...): no depth writes, so what stands behind them stays visible. */
    private static void drawClear(WorldRenderContext ctx, Matrix4f proj) {
        ShaderProgram tr = GameRenderer.getRenderTypeTranslucentProgram();
        if (tr == null) { clearPass.clear(); return; }
        try {
            RenderSystem.setShader(GameRenderer::getRenderTypeTranslucentProgram);
            if (tr.chunkOffset != null) tr.chunkOffset.set(0f, 0f, 0f);
            RenderSystem.setShaderTexture(0, SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
            ctx.lightmapTextureManager().enable();
            RenderSystem.depthMask(false);
            RenderSystem.setShaderColor(1f, 1f, 1f, Settings.solid() ? 1f : Math.max(0.1f, Math.min(1f, Settings.miniAlpha)));
            Mesh.sortBudget();
            for (Object[] o : clearPass) {
                ((Mesh) o[0]).sortFrom((org.joml.Vector3f) o[3]);
                ((Mesh) o[0]).draw((Matrix4f) o[1], proj, tr);
            }
        } finally {
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            ctx.lightmapTextureManager().disable();
            clearPass.clear();
        }
    }

    /**
     * Mini blocks: drawn with the block atlas and Minecraft's cutout block shader, so the holes of glass, leaves and
     * doors are really open (with the translucent shader they wrote depth and hid the blocks behind them).
     */
    private static void drawModels(WorldRenderContext ctx, Matrix4f proj) {
        ShaderProgram tr = GameRenderer.getRenderTypeCutoutProgram();
        if (tr == null) { modelPass.clear(); ownPass.clear(); return; }
        try {
            RenderSystem.setShader(GameRenderer::getRenderTypeCutoutProgram);
            if (tr.chunkOffset != null) tr.chunkOffset.set(0f, 0f, 0f);   // left over from terrain rendering
            RenderSystem.setShaderTexture(0, SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
            ctx.lightmapTextureManager().enable();
            // write depth so mini blocks hide each other like real blocks (no see-through mess)
            RenderSystem.depthMask(true);
            // the cutout shader drops everything below 0.1
            float a = Settings.solid() ? 1f : Math.max(0.12f, Math.min(1f, Settings.miniAlpha));
            RenderSystem.setShaderColor(1f, 1f, 1f, a);
            if (a >= 1f) RenderSystem.disableBlend();
            for (Object[] o : modelPass) ((Mesh) o[0]).draw((Matrix4f) o[1], proj, tr);
            drawOwn(ownPass, proj, tr);
        } finally {
            RenderSystem.enableBlend();
            RenderSystem.depthMask(false);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            ctx.lightmapTextureManager().disable();
            modelPass.clear();
            ownPass.clear();
        }
    }

    /** 0 = no visible wrong block, 1 = normal, 2 = ghost layer. */
    private static boolean wChk;
    private static int wSide;
    /** The shape is a path, wall, river ...: blocks to swap get a blue outline (kind 2) instead of the red box. */
    private static boolean wRoute;

    private static int wrongAt(ShapeRuntime rt, int x, int y, int z, int[] layer) { return wrongAt(rt, x, y, z, layer, 0); }

    /** kind 0: wrong / keep empty / wrong type (red), kind 1: turned the wrong way (orange). */
    private static int wrongAt(ShapeRuntime rt, int x, int y, int z, int[] layer, int kind) {
        Section s = rt.at(x, y, z);
        if (s == null) return 0;
        int i = Section.index(x & 15, y & 15, z & 15);
        if (kind == 1) {
            if (!(Settings.markOrientation && s.isOri(i))) return 0;
        } else {
            boolean w = kind != 2 && wChk && s.isWrong(i) && Section.sideOk(wSide, s.candInside(i));
            if (!w && !(kind == (wRoute ? 2 : 0) && markMis() && s.isMis(i))) return 0;
        }
        if (Settings.cutMode != 0 && cut(rt, x, y, z)) return 0;
        return clsY(layer, y);
    }

    // face directions: axis (0 x, 1 y, 2 z) and sign
    private static final int[][] DIRS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final float[] DIR_SHADE = {0.75f, 0.75f, 1f, 0.6f, 0.88f, 0.88f};

    /**
     * Wrong blocks as one merged hull: touching wrong blocks share no inner faces, and only the outline of each
     * flat area gets a bright edge. Reads as "these areas are wrong" instead of a pile of boxes.
     */
    static boolean markMis() { return Settings.markMismatch; }

    private static void buildWrong(Shape shape, Section sec, int[] layer) {
        wChk = true;   // check positions only exist when a check is on (or for "keep empty" spots)
        wSide = ShapeManager.sideFor(shape);
        wRoute = !shape.route.isEmpty();
        boolean w = wChk && sec.wrong != null && sec.wrongCount > 0;
        boolean m = markMis() && sec.mis != null && sec.misCount > 0;
        boolean o = Settings.markOrientation && sec.ori != null && sec.oriCount > 0;
        if (!w && !m && !o) {
            sec.wrongEmpty = true;
            if (sec.wrongMesh != null) { sec.wrongMesh.close(); sec.wrongMesh = null; }
            return;
        }
        ShapeRuntime rt = shape.rt;
        int bx = sec.sx << 4, by = sec.sy << 4, bz = sec.sz << 4;
        final float E = 0.015f, LINE = 0.06f, LIFT = 0.003f;
        int cnt = (w ? sec.wrongCount : 0) + (m ? sec.misCount : 0) + (o ? sec.oriCount : 0);
        try (BufferAllocator alloc = new BufferAllocator(Math.min(cnt, 4096) * 6 * 5 * 4 * 16 + 1024)) {
            BufferBuilder bb = new BufferBuilder(alloc, Mesh.quads(), VertexFormats.POSITION_COLOR);
            for (int kind = 0; kind < 3; kind++) {
                if (kind == 0 && !w && !(m && !wRoute)) continue;
                if (kind == 1 && !o) continue;
                if (kind == 2 && !(m && wRoute)) continue;
                int base0 = kind == 0 ? Theme.DANGER : kind == 1 ? Theme.CONFLICT : Theme.ACCENT;
                int r = (base0 >> 16) & 255, g = (base0 >> 8) & 255, b = base0 & 255;
                int er = kind == 0 ? 0xFC : kind == 1 ? 0xFD : 0x7E, eg = kind == 0 ? 0xA5 : kind == 1 ? 0xD3 : 0xB0, eb = kind == 0 ? 0xA5 : kind == 1 ? 0x8A : 0xFF;   // light outline
                for (int wi = 0; wi < 64; wi++) {
                    long bits = kind == 1 ? sec.ori[wi] : kind == 2 ? sec.mis[wi] : (w ? sec.wrong[wi] : 0) | (m && !wRoute ? sec.mis[wi] : 0);
                    while (bits != 0) {
                        int bit = Long.numberOfTrailingZeros(bits);
                        bits &= bits - 1;
                        int i = (wi << 6) | bit;
                        int lx = i & 15, ly = i >> 8, lz = (i >> 4) & 15;
                        int x = bx + lx, y = by + ly, z = bz + lz;
                        int c = wrongAt(rt, x, y, z, layer, kind);
                        if (c == 0) continue;
                        int fillA = c == 2 ? 22 : 62, edgeA = c == 2 ? 70 : 205;
                        if (wRoute && kind > 0) fillA = 0;       // the new block is shown there, only the outline says what to do
                        for (int d = 0; d < 6; d++) {
                            if (wRoute && kind > 0 && d != 2) continue;       // seen from above, like a drawing on the ground
                            int[] n = DIRS[d];
                            if (wrongAt(rt, x + n[0], y + n[1], z + n[2], layer, kind) == c) continue; // inner face
                            int axis = n[0] != 0 ? 0 : n[1] != 0 ? 1 : 2;
                            int sign = n[0] + n[1] + n[2];
                            int ua = (axis + 1) % 3, va = (axis + 2) % 3; // u x v = normal axis
                            boolean[] cont = new boolean[4]; // u-, u+, v-, v+
                            for (int k = 0; k < 4; k++) {
                                int[] q = new int[3];
                                q[k < 2 ? ua : va] = (k % 2 == 0) ? -1 : 1;
                                int qx = x + q[0], qy = y + q[1], qz = z + q[2];
                                cont[k] = wrongAt(rt, qx, qy, qz, layer, kind) == c && wrongAt(rt, qx + n[0], qy + n[1], qz + n[2], layer, kind) != c;
                            }
                            float plane = sign > 0 ? 1f + E : -E;
                            float u0 = cont[0] ? 0f : -E, u1 = cont[1] ? 1f : 1f + E;
                            float v0 = cont[2] ? 0f : -E, v1 = cont[3] ? 1f : 1f + E;
                            float[] base = {lx, ly, lz};
                            int fill = shadeAlways(fillA, r, g, b, DIR_SHADE[d]);
                            if (fillA > 0) quad(bb, base, axis, ua, va, plane, u0, u1, v0, v1, sign < 0, fill);
                            int edge = (edgeA << 24) | (er << 16) | (eg << 8) | eb;
                            float pl = plane + (sign > 0 ? LIFT : -LIFT);
                            if (!cont[0]) quad(bb, base, axis, ua, va, pl, u0, u0 + LINE, v0, v1, sign < 0, edge);
                            if (!cont[1]) quad(bb, base, axis, ua, va, pl, u1 - LINE, u1, v0, v1, sign < 0, edge);
                            if (!cont[2]) quad(bb, base, axis, ua, va, pl, u0, u1, v0, v0 + LINE, sign < 0, edge);
                            if (!cont[3]) quad(bb, base, axis, ua, va, pl, u0, u1, v1 - LINE, v1, sign < 0, edge);
                        }
                    }
                }
            }
            BuiltBuffer built = bb.endNullable();
            if (built == null) {
                sec.wrongEmpty = true;
                if (sec.wrongMesh != null) { sec.wrongMesh.close(); sec.wrongMesh = null; }
            } else {
                sec.wrongEmpty = false;
                if (sec.wrongMesh == null) sec.wrongMesh = new Mesh();
                sec.wrongMesh.upload(built);
            }
        }
    }

    /** One quad in a face plane; corners counter-clockwise seen from the face normal (reversed for - faces). */
    private static void quad(BufferBuilder bb, float[] base, int axis, int ua, int va, float plane,
                             float u0, float u1, float v0, float v1, boolean reverse, int col) {
        float[][] uv = reverse ? new float[][]{{u0, v0}, {u0, v1}, {u1, v1}, {u1, v0}}
                               : new float[][]{{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
        for (float[] p : uv) {
            float[] q = new float[3];
            q[axis] = base[axis] + plane;
            q[ua] = base[ua] + p[0];
            q[va] = base[va] + p[1];
            bb.vertex(q[0], q[1], q[2]).color(col);
        }
    }

    /**
     * A thin frame on one face of a cube (0 down, 1 up, 2 north, 3 south, 4 west, 5 east), lifted a little off the
     * face. The winding matches the face (back faces are culled).
     */
    private static void frame(BufferBuilder bb, int face, float x0, float x1, float y0, float y1, float z0, float z1, float t, int col) {
        float e = 0.002f;
        switch (face) {
            case 0, 1 -> {
                float y = face == 0 ? y0 - e : y1 + e;
                boolean f = face == 0;
                quadY(bb, f, y, x0, x1, z0, z0 + t, col); quadY(bb, f, y, x0, x1, z1 - t, z1, col);
                quadY(bb, f, y, x0, x0 + t, z0 + t, z1 - t, col); quadY(bb, f, y, x1 - t, x1, z0 + t, z1 - t, col);
            }
            case 2, 3 -> {
                float z = face == 2 ? z0 - e : z1 + e;
                boolean f = face == 3;
                quadZ(bb, f, z, x0, x1, y0, y0 + t, col); quadZ(bb, f, z, x0, x1, y1 - t, y1, col);
                quadZ(bb, f, z, x0, x0 + t, y0 + t, y1 - t, col); quadZ(bb, f, z, x1 - t, x1, y0 + t, y1 - t, col);
            }
            default -> {
                float x = face == 4 ? x0 - e : x1 + e;
                boolean f = face == 4;
                quadX(bb, f, x, z0, z1, y0, y0 + t, col); quadX(bb, f, x, z0, z1, y1 - t, y1, col);
                quadX(bb, f, x, z0, z0 + t, y0 + t, y1 - t, col); quadX(bb, f, x, z1 - t, z1, y0 + t, y1 - t, col);
            }
        }
    }

    /** Quad facing up (flip = facing down). */
    private static void quadY(BufferBuilder bb, boolean flip, float y, float x0, float x1, float z0, float z1, int col) {
        if (flip) { bb.vertex(x0, y, z0).color(col); bb.vertex(x1, y, z0).color(col); bb.vertex(x1, y, z1).color(col); bb.vertex(x0, y, z1).color(col); }
        else { bb.vertex(x0, y, z0).color(col); bb.vertex(x0, y, z1).color(col); bb.vertex(x1, y, z1).color(col); bb.vertex(x1, y, z0).color(col); }
    }

    /** Quad facing north (flip = facing south). */
    private static void quadZ(BufferBuilder bb, boolean flip, float z, float x0, float x1, float y0, float y1, int col) {
        if (flip) { bb.vertex(x0, y0, z).color(col); bb.vertex(x1, y0, z).color(col); bb.vertex(x1, y1, z).color(col); bb.vertex(x0, y1, z).color(col); }
        else { bb.vertex(x0, y0, z).color(col); bb.vertex(x0, y1, z).color(col); bb.vertex(x1, y1, z).color(col); bb.vertex(x1, y0, z).color(col); }
    }

    /** Quad facing east (flip = facing west). */
    private static void quadX(BufferBuilder bb, boolean flip, float x, float z0, float z1, float y0, float y1, int col) {
        if (flip) { bb.vertex(x, y0, z0).color(col); bb.vertex(x, y0, z1).color(col); bb.vertex(x, y1, z1).color(col); bb.vertex(x, y1, z0).color(col); }
        else { bb.vertex(x, y0, z0).color(col); bb.vertex(x, y1, z0).color(col); bb.vertex(x, y1, z1).color(col); bb.vertex(x, y0, z1).color(col); }
    }

    private static int shadeAlways(int a, int r, int g, int b, float f) {
        return (a << 24) | (Math.round(r * f) << 16) | (Math.round(g * f) << 8) | Math.round(b * f);
    }

    private static void build(Shape s, Section sec, String key, int[] layer) {
        buildWrong(s, sec, layer);
        sec.dirty = false;
        sec.builtKey = key;
        ShapeRuntime rt = s.rt;
        HashSet<Long> hide = hidden.get(s);
        HashMap<Long, Fade> app = appearing.get(s);
        // while a line is drawn with the path tool it looks like the finished build: whole blocks without frames
        boolean finished = !s.route.isEmpty() && dev.poxshapes.route.Routes.toolOpen && Settings.mini();
        float size = finished ? 1f : Settings.cubeSize;
        boolean cull = size >= 0.999f;
        float a0 = 0.5f - size / 2f, a1 = 0.5f + size / 2f;
        int bx = sec.sx << 4, by = sec.sy << 4, bz = sec.sz << 4;
        int cap = Math.min(sec.count, 4096) * 6 * 4 * 16 + 1024;   // grows on its own when needed
        boolean mini = Settings.mini() && sec.pal != null && rt.paletteStates != null && !rt.paletteAny;
        BufferAllocator malloc = mini ? new BufferAllocator(Math.min(sec.count, 4096) * 24 * 4 * 32 + 4096) : null;
        BufferBuilder mbb = mini ? new BufferBuilder(malloc, Mesh.quads(), VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL) : null;
        BufferAllocator galloc = mini && (layer != null || Focus.current != null) ? new BufferAllocator(Math.min(sec.count, 4096) * 24 * 4 * 32 + 4096) : null;
        BufferBuilder gbb = galloc != null ? new BufferBuilder(galloc, Mesh.quads(), VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL) : null;
        // see-through blocks go into their own mesh (drawn after all others, without hiding anything)
        boolean[] clear = mini ? clearStates(rt) : null;
        boolean anyClear = false;
        if (clear != null) for (boolean q : clear) anyClear |= q;
        BufferAllocator calloc = anyClear ? new BufferAllocator(8192) : null;   // grows on its own when needed
        BufferBuilder cbb = calloc != null ? new BufferBuilder(calloc, Mesh.quads(), VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL) : null;
        MatrixStack ms = mini ? new MatrixStack() : null;
        MinecraftClient mc = MinecraftClient.getInstance();
        own = mini ? new OwnLook.Batch() : null;
        ownGhost = gbb;
        // other shapes that reach into this section: blocks both have are drawn white (easy to see what lines up)
        List<Shape> others = new ArrayList<>();
        if (Settings.markOverlap) {
            int sx0 = bx, sx1 = bx + 15, sy0 = by, sy1 = by + 15, sz0 = bz, sz1 = bz + 15;
            for (Shape o : ShapeManager.shapes) {
                if (o == s || !ShapeManager.shown(o) || o.rt.total == 0) continue;
                ShapeRuntime or = o.rt;
                if (or.maxX < sx0 || or.minX > sx1 || or.maxY < sy0 || or.minY > sy1 || or.maxZ < sz0 || or.minZ > sz1) continue;
                others.add(o);
            }
        }
        int style = Settings.cubeStyle;
        boolean solid = style == 3;
        boolean fill = style != 2, edges = style >= 1 && !finished;
        float et = Math.max(0.02f, Math.min(0.08f, size * 0.09f));
        if (edges || Settings.markOverlap) cap = cap * 4;
        try (BufferAllocator alloc = new BufferAllocator(cap)) {
            BufferBuilder bb = new BufferBuilder(alloc, Mesh.quads(), VertexFormats.POSITION_COLOR);
            int r = (s.color >> 16) & 255, g = (s.color >> 8) & 255, b = s.color & 255;
            for (int wi = 0; wi < 64; wi++) {
                long bits = sec.member[wi];
                while (bits != 0) {
                    int bit = Long.numberOfTrailingZeros(bits);
                    bits &= bits - 1;
                    int i = (wi << 6) | bit;
                    int lx = i & 15, ly = i >> 8, lz = (i >> 4) & 15;
                    int wx = bx + lx, wy = by + ly, wz = bz + lz;
                    int c = cls(rt, hide, app, wx, wy, wz, layer);
                    if (c == 0) continue;
                    if (!s.route.isEmpty() && mini && (sec.isMis(i) || sec.isOri(i))) {
                        // a path or a river lies in the ground: the new block is shown right over the old one
                        int pv = sec.pal[i] - 1;
                        boolean see = cbb != null && pv >= 0 && pv < clear.length && clear[pv];
                        if (see) hideSides(rt, hide, app, wx, wy, wz, pv, c, layer);
                        miniBlock(mc, c == 1 || gbb == null ? see ? cbb : mbb : gbb, ms, rt, pv, lx, ly, lz, 1.008f, true);
                        java.util.Arrays.fill(SIDE_OFF, false);
                        continue;
                    }
                    if (markMis() && sec.isMis(i)) continue;      // shown as a red box instead
                    boolean rem = sec.rem != null && sec.isRem(i);
                    if (rem) {
                        // a block to take away: red hull just outside the real block, so it can be seen
                        int ra = Math.max(4, Math.min(255, Math.round((c == 2 ? s.alpha * 0.3f : Math.max(0.35f, s.alpha)) * 255)));
                        remCube(bb, rt, hide, app, wx, wy, wz, lx, ly, lz, c, layer, ra);
                        continue;
                    }
                    boolean overlap = false;
                    for (int oi = 0; oi < others.size() && !overlap; oi++) {
                        Section os = others.get(oi).rt.at(wx, wy, wz);
                        if (os != null && os.has(i)) overlap = true;
                    }
                    // mini blocks (textured) keep their texture; a light frame shows each block, a white one shared blocks.
                    // Faded blocks (other layers, focus) get no frame, so they stay quiet in the background.
                    // faded blocks: see-through textured ghosts (drawn after the solid cubes, they never hide anything)
                    // slabs: half cubes (bottom / top half), all their faces drawn
                    int half = sec.pal != null && rt.paletteHalf != null && sec.pal[i] - 1 >= 0 && sec.pal[i] - 1 < rt.paletteHalf.length
                            ? rt.paletteHalf[sec.pal[i] - 1] : 0;
                    boolean cullHere = cull && half == 0;
                    int mpv = mini ? sec.pal[i] - 1 : -1;
                    if (cullHere && mpv >= 0) hideSides(rt, hide, app, wx, wy, wz, mpv, c, layer);
                    boolean drawnMini = (mini && c == 1 && miniBlock(mc, cbb != null && mpv >= 0 && mpv < clear.length && clear[mpv] ? cbb : mbb, ms, rt, mpv, lx, ly, lz, size))
                            || (gbb != null && c == 2 && miniBlock(mc, gbb, ms, rt, mpv, lx, ly, lz, size));
                    if (cullHere) java.util.Arrays.fill(SIDE_OFF, false);
                    if (drawnMini) {
                        if ((edges || overlap) && c == 1) {
                            float mx0 = lx + a0, mx1 = lx + a1, my0 = ly + a0, my1 = ly + a1, mz0 = lz + a0, mz1 = lz + a1;
                            int mcol = overlap ? 0xF0FFFFFF : solid ? 0xFF2A2E35 : 0x70FFFFFF;
                            int[][] nb = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
                            for (int fi = 0; fi < 6; fi++)
                                if (!cullHere || cls(rt, hide, app, wx + nb[fi][0], wy + nb[fi][1], wz + nb[fi][2], layer) != c)
                                    frame(bb, fi, mx0, mx1, my0, my1, mz0, mz1, overlap ? et * 1.6f : et * 0.7f, mcol);
                        }
                        continue;
                    }
                    int cr = r, cg = g, cb = b;
                    if (sec.pal != null && Settings.blueprintColors && rt.paletteColors != null && !rt.paletteAny) {
                        int pv = sec.pal[i] - 1;
                        if (pv >= 0 && pv < rt.paletteColors.length) {
                            int pc = rt.paletteColors[pv];
                            cr = (pc >> 16) & 255; cg = (pc >> 8) & 255; cb = pc & 255;
                        }
                    }
                    if (Settings.colorMode == 1 && rt.maxY > rt.minY) {
                        float t = (wy - rt.minY) / (float) (rt.maxY - rt.minY);
                        int gt = Settings.gradientTop;
                        cr = Math.round(cr + (((gt >> 16) & 255) - cr) * t);
                        cg = Math.round(cg + (((gt >> 8) & 255) - cg) * t);
                        cb = Math.round(cb + ((gt & 255) - cb) * t);
                    }
                    if (Settings.layerStripes && (wy & 1) != 0) { cr = cr * 3 / 4; cg = cg * 3 / 4; cb = cb * 3 / 4; }
                    float alpha = c == 2 ? s.alpha * 0.3f : s.alpha;
                    int a = Math.max(4, Math.min(255, Math.round(alpha * 255)));
                    if (solid && c == 1) a = 255;
                    boolean ghostFrame = solid && c == 2;   // faded blocks: just a faint frame, they must not hide anything
                    float x0 = lx + a0, x1 = lx + a1, y0 = ly + a0, y1 = ly + a1, z0 = lz + a0, z1 = lz + a1;
                    if (half == 1) y1 = ly + 0.5f; else if (half == 2) y0 = ly + 0.5f;
                    // edges: every block gets a frame on its visible faces, so single blocks are easy to tell apart
                    int ea = Math.min(220, c == 2 ? a + 20 : Math.max(120, a + 70));
                    int ecol = overlap ? 0xF0FFFFFF : solid ? shadeAlways(255, cr, cg, cb, 0.5f) : fill ? shadeAlways(ea, cr, cg, cb, 0.6f) : shadeAlways(ea, cr, cg, cb, 1f);
                    boolean edgesHere = (edges && c == 1) || overlap || ghostFrame;
                    if (ghostFrame) ecol = shadeAlways(45, cr, cg, cb, 1f);
                    float eth = overlap ? et * 1.6f : et;
                    // down
                    if (!cullHere || cls(rt, hide, app, wx, wy - 1, wz, layer) != c) {
                        int col = shade(a, cr, cg, cb, 0.55f);
                        if (fill && !ghostFrame) {
                            bb.vertex(x0, y0, z0).color(col); bb.vertex(x1, y0, z0).color(col);
                            bb.vertex(x1, y0, z1).color(col); bb.vertex(x0, y0, z1).color(col);
                        }
                        if (edgesHere) frame(bb, 0, x0, x1, y0, y1, z0, z1, eth, ecol);
                    }
                    // up
                    if (!cullHere || cls(rt, hide, app, wx, wy + 1, wz, layer) != c) {
                        int col = shade(a, cr, cg, cb, 1f);
                        if (fill && !ghostFrame) {
                            bb.vertex(x0, y1, z0).color(col); bb.vertex(x0, y1, z1).color(col);
                            bb.vertex(x1, y1, z1).color(col); bb.vertex(x1, y1, z0).color(col);
                        }
                        if (edgesHere) frame(bb, 1, x0, x1, y0, y1, z0, z1, eth, ecol);
                    }
                    // north (-z)
                    if (!cullHere || cls(rt, hide, app, wx, wy, wz - 1, layer) != c) {
                        int col = shade(a, cr, cg, cb, 0.8f);
                        if (fill && !ghostFrame) {
                            bb.vertex(x0, y0, z0).color(col); bb.vertex(x0, y1, z0).color(col);
                            bb.vertex(x1, y1, z0).color(col); bb.vertex(x1, y0, z0).color(col);
                        }
                        if (edgesHere) frame(bb, 2, x0, x1, y0, y1, z0, z1, eth, ecol);
                    }
                    // south (+z)
                    if (!cullHere || cls(rt, hide, app, wx, wy, wz + 1, layer) != c) {
                        int col = shade(a, cr, cg, cb, 0.8f);
                        if (fill && !ghostFrame) {
                            bb.vertex(x0, y0, z1).color(col); bb.vertex(x1, y0, z1).color(col);
                            bb.vertex(x1, y1, z1).color(col); bb.vertex(x0, y1, z1).color(col);
                        }
                        if (edgesHere) frame(bb, 3, x0, x1, y0, y1, z0, z1, eth, ecol);
                    }
                    // west (-x)
                    if (!cullHere || cls(rt, hide, app, wx - 1, wy, wz, layer) != c) {
                        int col = shade(a, cr, cg, cb, 0.68f);
                        if (fill && !ghostFrame) {
                            bb.vertex(x0, y0, z0).color(col); bb.vertex(x0, y0, z1).color(col);
                            bb.vertex(x0, y1, z1).color(col); bb.vertex(x0, y1, z0).color(col);
                        }
                        if (edgesHere) frame(bb, 4, x0, x1, y0, y1, z0, z1, eth, ecol);
                    }
                    // east (+x)
                    if (!cullHere || cls(rt, hide, app, wx + 1, wy, wz, layer) != c) {
                        int col = shade(a, cr, cg, cb, 0.68f);
                        if (fill && !ghostFrame) {
                            bb.vertex(x1, y0, z0).color(col); bb.vertex(x1, y1, z0).color(col);
                            bb.vertex(x1, y1, z1).color(col); bb.vertex(x1, y0, z1).color(col);
                        }
                        if (edgesHere) frame(bb, 5, x0, x1, y0, y1, z0, z1, eth, ecol);
                    }
                }
            }
            BuiltBuffer built = bb.endNullable();
            if (built == null) {
                sec.empty = true;
                if (sec.mesh != null) { sec.mesh.close(); sec.mesh = null; }
            } else {
                sec.empty = false;
                if (sec.mesh == null) sec.mesh = new Mesh();
                sec.mesh.upload(built);
            }
            BuiltBuffer mb = mbb != null ? mbb.endNullable() : null;
            if (mb == null) {
                sec.modelEmpty = true;
                if (sec.modelMesh != null) { sec.modelMesh.close(); sec.modelMesh = null; }
            } else {
                sec.modelEmpty = false;
                if (sec.modelMesh == null) sec.modelMesh = new Mesh();
                sec.modelMesh.upload(mb);
            }
            BuiltBuffer cb = cbb != null ? cbb.endNullable() : null;
            if (cb == null) {
                sec.clearEmpty = true;
                if (sec.clearMesh != null) { sec.clearMesh.close(); sec.clearMesh = null; }
            } else {
                sec.clearEmpty = false;
                if (sec.clearMesh == null) sec.clearMesh = new Mesh();
                sec.clearMesh.uploadSortable(cb);
            }
            BuiltBuffer gb = gbb != null ? gbb.endNullable() : null;
            if (gb == null) {
                sec.ghostEmpty = true;
                if (sec.ghostMesh != null) { sec.ghostMesh.close(); sec.ghostMesh = null; }
            } else {
                sec.ghostEmpty = false;
                if (sec.ghostMesh == null) sec.ghostMesh = new Mesh();
                sec.ghostMesh.upload(gb);
            }
            OwnLook.close(sec.ownMeshes);
            sec.ownMeshes = own == null ? null : own.upload();
        } finally {
            if (own != null) { own.close(); own = null; ownGhost = null; }
            if (malloc != null) malloc.close();
            if (calloc != null) calloc.close();
            if (galloc != null) galloc.close();
        }
    }

    /** Which blocks of the blueprint are see-through as a whole (stained glass, ice, slime, water ...). */
    private static boolean[] clearStates(ShapeRuntime rt) {
        boolean[] out = new boolean[rt.paletteStates.length];
        for (int i = 0; i < out.length; i++) {
            if (!(rt.paletteStates[i] instanceof BlockState st)) continue;
            try {
                var f = st.getFluidState();
                boolean fluid = !f.isEmpty() && st.getBlock() instanceof net.minecraft.block.FluidBlock;
                out[i] = (fluid ? RenderLayers.getFluidLayer(f) : RenderLayers.getBlockLayer(st)) == RenderLayer.getTranslucent();
            } catch (Throwable ignored) {}
        }
        return out;
    }

    /** Sides of the next mini block that are left out (down, up, north, south, west, east). */
    private static final boolean[] SIDE_OFF = new boolean[6];

    /** Whole blocks side by side: no sides between two blocks of the same glass (or ice, water ...), like in the world. */
    private static void hideSides(ShapeRuntime rt, HashSet<Long> hide, HashMap<Long, Fade> app, int wx, int wy, int wz, int pv, int c, int[] layer) {
        java.util.Arrays.fill(SIDE_OFF, false);
        if (pv >= rt.paletteStates.length || !(rt.paletteStates[pv] instanceof BlockState st) || st.isOpaque()) return;
        for (int d = 0; d < 6; d++) {
            var dir = MINI_DIRS[d];
            int nx = wx + dir.getOffsetX(), ny = wy + dir.getOffsetY(), nz = wz + dir.getOffsetZ();
            Section n = rt.at(nx, ny, nz);
            if (n == null || n.pal == null) continue;
            int q = n.pal[Section.index(nx & 15, ny & 15, nz & 15)] - 1;
            if (q < 0 || q >= rt.paletteStates.length || !(rt.paletteStates[q] instanceof BlockState ns)) continue;
            try { if (st.isSideInvisible(ns, dir) && cls(rt, hide, app, nx, ny, nz, layer) == c) SIDE_OFF[d] = true; } catch (Throwable ignored) {}
        }
    }

    /** One "remove" block: a red box slightly larger than the block; faces between two remove blocks are skipped. */
    private static void remCube(BufferBuilder bb, ShapeRuntime rt, HashSet<Long> hide, HashMap<Long, Fade> app, int wx, int wy, int wz,
                                int lx, int ly, int lz, int c, int[] layer, int a) {
        int r = (Theme.DANGER >> 16) & 255, g = (Theme.DANGER >> 8) & 255, b = Theme.DANGER & 255;
        float e = 0.012f;
        float x0 = lx - e, x1 = lx + 1 + e, y0 = ly - e, y1 = ly + 1 + e, z0 = lz - e, z1 = lz + 1 + e;
        for (int d = 0; d < 6; d++) {
            int[] n = DIRS[d];
            int nx = wx + n[0], ny = wy + n[1], nz = wz + n[2];
            Section ns = rt.at(nx, ny, nz);
            int ni = Section.index(nx & 15, ny & 15, nz & 15);
            if (ns != null && ns.rem != null && ns.isRem(ni) && cls(rt, hide, app, nx, ny, nz, layer) == c) continue;
            int col = shade(a, r, g, b, DIR_SHADE[d]);
            switch (d) {
                case 0 -> { bb.vertex(x1, y0, z0).color(col); bb.vertex(x1, y1, z0).color(col); bb.vertex(x1, y1, z1).color(col); bb.vertex(x1, y0, z1).color(col); }
                case 1 -> { bb.vertex(x0, y0, z0).color(col); bb.vertex(x0, y0, z1).color(col); bb.vertex(x0, y1, z1).color(col); bb.vertex(x0, y1, z0).color(col); }
                case 2 -> { bb.vertex(x0, y1, z0).color(col); bb.vertex(x0, y1, z1).color(col); bb.vertex(x1, y1, z1).color(col); bb.vertex(x1, y1, z0).color(col); }
                case 3 -> { bb.vertex(x0, y0, z0).color(col); bb.vertex(x1, y0, z0).color(col); bb.vertex(x1, y0, z1).color(col); bb.vertex(x0, y0, z1).color(col); }
                case 4 -> { bb.vertex(x0, y0, z1).color(col); bb.vertex(x1, y0, z1).color(col); bb.vertex(x1, y1, z1).color(col); bb.vertex(x0, y1, z1).color(col); }
                default -> { bb.vertex(x0, y0, z0).color(col); bb.vertex(x0, y1, z0).color(col); bb.vertex(x1, y1, z0).color(col); bb.vertex(x1, y0, z0).color(col); }
            }
        }
    }

    /**
     * Draws one blueprint block as a small textured model into the model buffer.
     * @return false if the block has no normal model (chests, signs, fluids ...) - then a coloured cube is used
     */
    private static OwnLook.Batch own;
    /** The buffer of the faded blocks while a section is built (their {@link OwnLook} is drawn faded too). */
    private static BufferBuilder ownGhost;
    private static final net.minecraft.util.math.random.Random MINI_RANDOM = net.minecraft.util.math.random.Random.create(42L);
    private static final net.minecraft.util.math.Direction[] MINI_DIRS = net.minecraft.util.math.Direction.values();

    /**
     * A small textured block. The block model's quads are written directly; when a model gives no quads this way
     * (models of other mods - connected textures, Fabric renderer models, chests ...) or fails, a cube with the
     * block's own texture (particle sprite) is drawn instead, so a guide never turns invisible or plain.
     */
    private static boolean miniBlock(MinecraftClient mc, BufferBuilder mbb, MatrixStack ms, ShapeRuntime rt, int pv,
                                     int lx, int ly, int lz, float size) { return miniBlock(mc, mbb, ms, rt, pv, lx, ly, lz, size, false); }

    /** {@code cover}: right over the block that stands there - blocks that are a little lower (dirt path) are drawn up to its top. */
    private static boolean miniBlock(MinecraftClient mc, BufferBuilder mbb, MatrixStack ms, ShapeRuntime rt, int pv,
                                     int lx, int ly, int lz, float size, boolean cover) {
        if (pv < 0 || pv >= rt.paletteStates.length || !(rt.paletteStates[pv] instanceof BlockState st)) return false;
        if (st.isAir()) return false;
        BakedModel model;
        try { model = mc.getBlockRenderManager().getModel(st); } catch (Throwable t) { return false; }
        if (model == null) return false;
        ms.push();
        ms.translate(lx + 0.5f, ly + 0.5f, lz + 0.5f);
        ms.scale(size, size, size);
        ms.translate(-0.5f, -0.5f, -0.5f);
        if (cover) {
            double top = 1;
            try { top = st.getOutlineShape(net.minecraft.world.EmptyBlockView.INSTANCE, net.minecraft.util.math.BlockPos.ORIGIN).getMax(net.minecraft.util.math.Direction.Axis.Y); } catch (Throwable ignored) {}
            if (top > 0.8 && top < 0.999) ms.scale(1f, (float) (1 / top), 1f);
        }
        try {
            int quads = 0;
            boolean modelOk = st.getRenderType().ordinal() == 2 && !model.isBuiltin();   // 2 = MODEL
            if (modelOk) {
                try {
                    int tint = -2;
                    for (int d = -1; d < 6; d++) {
                        if (d >= 0 && SIDE_OFF[d]) { quads++; continue; }
                        MINI_RANDOM.setSeed(42L);
                        for (net.minecraft.client.render.model.BakedQuad q : model.getQuads(st, d < 0 ? null : MINI_DIRS[d], MINI_RANDOM)) {
                            float cr = 1f, cg = 1f, cb = 1f;
                            if (q.getColorIndex() != -1) {
                                if (tint == -2) tint = mc.getBlockColors().getColor(st, null, null, q.getColorIndex());
                                if (tint != -1) { cr = ((tint >> 16) & 255) / 255f; cg = ((tint >> 8) & 255) / 255f; cb = (tint & 255) / 255f; }
                            }
                            mbb.quad(ms.peek(), q, cr, cg, cb, 1f, FULL_BRIGHT, 0);
                            quads++;
                        }
                    }
                } catch (Throwable t) {
                    quads = 0;
                }
            }
            if (own != null) {
                java.util.List<OwnLook.Part> look = OwnLook.of(st);
                if (!look.isEmpty()) {
                    own.add(look, ms.peek().getPositionMatrix(), false, mbb == ownGhost, 1f);
                    return true;
                }
            }
            if (quads > 0) return true;
            net.minecraft.client.texture.Sprite sp = null;
            try { sp = model.getParticleSprite(); } catch (Throwable ignored) {}
            if (sp == null) return false;
            // blocks with their own renderer whose look we could not get (OwnLook): their shape in the block's texture
            if (!modelOk && shapeBoxes(mbb, ms, st, sp)) return true;
            // fallback: a cube with the block's texture
            spriteTint = st.getFluidState().isIn(net.minecraft.registry.tag.FluidTags.WATER) ? 0x3F76E4 : 0xFFFFFF;
            spriteCube(mbb, ms.peek(), sp);
            spriteTint = 0xFFFFFF;
            return true;
        } finally {
            ms.pop();
        }
    }

    /**
     * The look of a block that has no model of its own: signs (standing, on the wall, hanging) as a board on a post /
     * chains, turned like the block; other blocks as the boxes of their outline. @return false if there is nothing
     */
    private static boolean shapeBoxes(BufferBuilder bb, MatrixStack ms, BlockState st, net.minecraft.client.texture.Sprite sp) {
        net.minecraft.block.Block b = st.getBlock();
        java.util.List<float[]> boxes = new java.util.ArrayList<>();
        float turn = 0;
        if (b instanceof net.minecraft.block.WallHangingSignBlock) {
            boxes.add(new float[]{1, 0, 7, 15, 10, 9});
            boxes.add(new float[]{0, 14, 6, 16, 16, 10});
            boxes.add(new float[]{3, 10, 7.5f, 4, 14, 8.5f});
            boxes.add(new float[]{12, 10, 7.5f, 13, 14, 8.5f});
            turn = -st.get(net.minecraft.state.property.Properties.HORIZONTAL_FACING).asRotation();
        } else if (b instanceof net.minecraft.block.HangingSignBlock) {
            boxes.add(new float[]{1, 0, 7, 15, 10, 9});
            boxes.add(new float[]{3, 10, 7.5f, 4, 16, 8.5f});
            boxes.add(new float[]{12, 10, 7.5f, 13, 16, 8.5f});
            turn = -st.get(net.minecraft.state.property.Properties.ROTATION) * 22.5f;
        } else if (b instanceof net.minecraft.block.WallSignBlock) {
            boxes.add(new float[]{0, 4.5f, 0, 16, 12.5f, 2});           // against the wall behind it (facing south: the north side)
            turn = -st.get(net.minecraft.state.property.Properties.HORIZONTAL_FACING).asRotation();
        } else if (b instanceof net.minecraft.block.AbstractSignBlock) {
            boxes.add(new float[]{0, 7, 7, 16, 15, 9});
            boxes.add(new float[]{7, 0, 7, 9, 7, 9});
            turn = -st.get(net.minecraft.state.property.Properties.ROTATION) * 22.5f;
        } else {
            try {
                for (net.minecraft.util.math.Box x : st.getOutlineShape(net.minecraft.world.EmptyBlockView.INSTANCE, net.minecraft.util.math.BlockPos.ORIGIN).getBoundingBoxes())
                    boxes.add(new float[]{(float) x.minX * 16, (float) x.minY * 16, (float) x.minZ * 16, (float) x.maxX * 16, (float) x.maxY * 16, (float) x.maxZ * 16});
            } catch (Throwable t) {
                return false;
            }
        }
        if (boxes.isEmpty()) return false;
        ms.push();
        try {
            if (turn != 0) {
                ms.translate(0.5f, 0, 0.5f);
                ms.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Y.rotationDegrees(turn));
                ms.translate(-0.5f, 0, -0.5f);
            }
            for (float[] x : boxes) spriteBox(bb, ms.peek(), x[0] / 16, x[1] / 16, x[2] / 16, x[3] / 16, x[4] / 16, x[5] / 16, sp);
        } finally {
            ms.pop();
        }
        return true;
    }

    /** A box inside the block (0..1) with the sprite cut to its size on each face. */
    private static void spriteBox(BufferBuilder bb, MatrixStack.Entry e, float x0, float y0, float z0, float x1, float y1, float z1,
                                  net.minecraft.client.texture.Sprite sp) {
        float du = sp.getMaxU() - sp.getMinU(), dv = sp.getMaxV() - sp.getMinV();
        java.util.function.BiFunction<Float, Float, float[]> uv = (a, c) -> new float[]{sp.getMinU() + du * a, sp.getMinU() + du * c};
        float[] ux = uv.apply(x0, x1), uz = uv.apply(z0, z1);
        float vy0 = sp.getMinV() + dv * (1 - y1), vy1 = sp.getMinV() + dv * (1 - y0);
        float vz0 = sp.getMinV() + dv * z0, vz1 = sp.getMinV() + dv * z1;
        sv(bb, e, x0, y0, z0, ux[0], vz1, 0, -1, 0); sv(bb, e, x1, y0, z0, ux[1], vz1, 0, -1, 0); sv(bb, e, x1, y0, z1, ux[1], vz0, 0, -1, 0); sv(bb, e, x0, y0, z1, ux[0], vz0, 0, -1, 0);
        sv(bb, e, x0, y1, z0, ux[0], vz0, 0, 1, 0); sv(bb, e, x0, y1, z1, ux[0], vz1, 0, 1, 0); sv(bb, e, x1, y1, z1, ux[1], vz1, 0, 1, 0); sv(bb, e, x1, y1, z0, ux[1], vz0, 0, 1, 0);
        sv(bb, e, x0, y0, z0, ux[1], vy1, 0, 0, -1); sv(bb, e, x0, y1, z0, ux[1], vy0, 0, 0, -1); sv(bb, e, x1, y1, z0, ux[0], vy0, 0, 0, -1); sv(bb, e, x1, y0, z0, ux[0], vy1, 0, 0, -1);
        sv(bb, e, x0, y0, z1, ux[0], vy1, 0, 0, 1); sv(bb, e, x1, y0, z1, ux[1], vy1, 0, 0, 1); sv(bb, e, x1, y1, z1, ux[1], vy0, 0, 0, 1); sv(bb, e, x0, y1, z1, ux[0], vy0, 0, 0, 1);
        sv(bb, e, x0, y0, z0, uz[0], vy1, -1, 0, 0); sv(bb, e, x0, y0, z1, uz[1], vy1, -1, 0, 0); sv(bb, e, x0, y1, z1, uz[1], vy0, -1, 0, 0); sv(bb, e, x0, y1, z0, uz[0], vy0, -1, 0, 0);
        sv(bb, e, x1, y0, z0, uz[1], vy1, 1, 0, 0); sv(bb, e, x1, y1, z0, uz[1], vy0, 1, 0, 0); sv(bb, e, x1, y1, z1, uz[0], vy0, 1, 0, 0); sv(bb, e, x1, y0, z1, uz[0], vy1, 1, 0, 0);
    }

    /** A unit cube (0..1) with one sprite on all six faces, full bright, normals per face. */
    private static void spriteCube(BufferBuilder bb, MatrixStack.Entry e, net.minecraft.client.texture.Sprite sp) {
        float u0 = sp.getMinU(), u1 = sp.getMaxU(), v0 = sp.getMinV(), v1 = sp.getMaxV();
        // down, up, north, south, west, east - same winding as the coloured cubes
        if (!SIDE_OFF[0]) { sv(bb, e, 0, 0, 0, u0, v1, 0, -1, 0); sv(bb, e, 1, 0, 0, u1, v1, 0, -1, 0); sv(bb, e, 1, 0, 1, u1, v0, 0, -1, 0); sv(bb, e, 0, 0, 1, u0, v0, 0, -1, 0); }
        if (!SIDE_OFF[1]) { sv(bb, e, 0, 1, 0, u0, v0, 0, 1, 0); sv(bb, e, 0, 1, 1, u0, v1, 0, 1, 0); sv(bb, e, 1, 1, 1, u1, v1, 0, 1, 0); sv(bb, e, 1, 1, 0, u1, v0, 0, 1, 0); }
        if (!SIDE_OFF[2]) { sv(bb, e, 0, 0, 0, u1, v1, 0, 0, -1); sv(bb, e, 0, 1, 0, u1, v0, 0, 0, -1); sv(bb, e, 1, 1, 0, u0, v0, 0, 0, -1); sv(bb, e, 1, 0, 0, u0, v1, 0, 0, -1); }
        if (!SIDE_OFF[3]) { sv(bb, e, 0, 0, 1, u0, v1, 0, 0, 1); sv(bb, e, 1, 0, 1, u1, v1, 0, 0, 1); sv(bb, e, 1, 1, 1, u1, v0, 0, 0, 1); sv(bb, e, 0, 1, 1, u0, v0, 0, 0, 1); }
        if (!SIDE_OFF[4]) { sv(bb, e, 0, 0, 0, u0, v1, -1, 0, 0); sv(bb, e, 0, 0, 1, u1, v1, -1, 0, 0); sv(bb, e, 0, 1, 1, u1, v0, -1, 0, 0); sv(bb, e, 0, 1, 0, u0, v0, -1, 0, 0); }
        if (!SIDE_OFF[5]) { sv(bb, e, 1, 0, 0, u1, v1, 1, 0, 0); sv(bb, e, 1, 1, 0, u1, v0, 1, 0, 0); sv(bb, e, 1, 1, 1, u0, v0, 1, 0, 0); sv(bb, e, 1, 0, 1, u0, v1, 1, 0, 0); }
    }

    private static int spriteTint = 0xFFFFFF;

    private static void sv(BufferBuilder bb, MatrixStack.Entry e, float x, float y, float z, float u, float v, float nx, float ny, float nz) {
        bb.vertex(e, x, y, z).color((spriteTint >> 16) & 255, (spriteTint >> 8) & 255, spriteTint & 255, 255).texture(u, v).light(FULL_BRIGHT).normal(e, nx, ny, nz);
    }

    private static final int FULL_BRIGHT = 0xF000F0;

    private static int shade(int a, int r, int g, int b, float f) {
        if (!Settings.shading) f = 1f;
        return (a << 24) | (Math.round(r * f) << 16) | (Math.round(g * f) << 8) | Math.round(b * f);
    }

    // ------------------------------------------------------------------ origins
    private static void drawOrigins(Vec3d cam, Matrix4f view, Matrix4f proj, ShaderProgram shader) {
        Shape sel = ShapeManager.selected();
        float pulse = 1f;
        if (Settings.animations) pulse = 0.8f + 0.2f * (float) Math.sin(System.currentTimeMillis() / 400.0);
        int r = (Settings.originColor >> 16) & 255, g = (Settings.originColor >> 8) & 255, b = Settings.originColor & 255;
        try (BufferAllocator alloc = new BufferAllocator(4096)) {
            BufferBuilder bb = new BufferBuilder(alloc, Mesh.quads(), VertexFormats.POSITION_COLOR);
            for (Shape s : ShapeManager.shapes) {
                if (!ShapeManager.shown(s)) continue;
                float size = Settings.originSize * (s == sel ? 1f : 0.7f);
                int a = Math.max(4, Math.min(255, Math.round(Settings.originAlpha * pulse * 255)));
                float h = size / 2f;
                float cx = (float) (s.x + 0.5 - cam.x), cy = (float) (s.y + 0.5 - cam.y), cz = (float) (s.z + 0.5 - cam.z);
                float x0 = cx - h, x1 = cx + h, y0 = cy - h, y1 = cy + h, z0 = cz - h, z1 = cz + h;
                int top = shade(a, r, g, b, 1f), side = shade(a, r, g, b, 0.8f), side2 = shade(a, r, g, b, 0.68f), btm = shade(a, r, g, b, 0.55f);
                bb.vertex(x0, y0, z0).color(btm); bb.vertex(x1, y0, z0).color(btm); bb.vertex(x1, y0, z1).color(btm); bb.vertex(x0, y0, z1).color(btm);
                bb.vertex(x0, y1, z0).color(top); bb.vertex(x0, y1, z1).color(top); bb.vertex(x1, y1, z1).color(top); bb.vertex(x1, y1, z0).color(top);
                bb.vertex(x0, y0, z0).color(side); bb.vertex(x0, y1, z0).color(side); bb.vertex(x1, y1, z0).color(side); bb.vertex(x1, y0, z0).color(side);
                bb.vertex(x0, y0, z1).color(side); bb.vertex(x1, y0, z1).color(side); bb.vertex(x1, y1, z1).color(side); bb.vertex(x0, y1, z1).color(side);
                bb.vertex(x0, y0, z0).color(side2); bb.vertex(x0, y0, z1).color(side2); bb.vertex(x0, y1, z1).color(side2); bb.vertex(x0, y1, z0).color(side2);
                bb.vertex(x1, y0, z0).color(side2); bb.vertex(x1, y1, z0).color(side2); bb.vertex(x1, y1, z1).color(side2); bb.vertex(x1, y0, z1).color(side2);
            }
            BuiltBuffer built = bb.endNullable();
            if (built == null) return;
            ORIGINS.upload(built);
        }
        RenderSystem.disableDepthTest(); // origins are always visible
        ORIGINS.draw(view, proj, shader);
    }
}
