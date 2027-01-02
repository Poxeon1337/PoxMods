package dev.poxshapes.render;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.poxshapes.shape.BlueprintModel;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.render.*;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.HashSet;
import java.util.List;

/** World overlays of the live editor: the block under the mouse, the action preview and the selected shape. */
public final class LiveRender {
    private LiveRender() {}

    public static boolean active;
    /** The live editor's Edit tool shows the centre lines of the selected shape. */
    public static boolean axes;
    /** Block under the mouse (outline) and the cell an action would change (filled), or null. */
    public static int[] hover, target;
    public static int targetColor = 0x34D399;
    /** Many cells (shape / blueprint preview): relative to {@link #anchor}, packed with BlueprintModel.pack. */
    public static List<Long> preview = List.of();
    public static int[] anchor = {0, 0, 0};
    public static int previewColor = 0x34D399, previewVersion;
    /** Colour of every preview cell (null: all in {@link #previewColor}). */
    public static int[] previewTint;
    /** Only the tops of the cells: the ground under a round brush. */
    public static boolean previewFlat;
    /** Box of the selected shape (x0, y0, z0, x1, y1, z1) or null. */
    public static int[] selBox;
    /** The end where a part snaps to another one: {x0, y0, z0, x1, y1, z1} or null. */
    public static double[] joint;
    /** Move gizmo: centre (world), arrow length, hovered / dragged part (0 X, 1 Y, 2 Z, 3 centre, -1 none). */
    public static double[] gizmo;
    public static double gizmoLen = 3;
    public static int gizmoHot = -1;

    private static final Mesh SMALL = new Mesh(), PREVIEW = new Mesh();
    private static int previewBuilt = -1;
    private static boolean previewEmpty = true;
    private static int[] builtAnchor = {0, 0, 0};

    public static void render(WorldRenderContext ctx) {
        if (active) draw(ctx.camera().getPos(), ctx.positionMatrix(), ctx.projectionMatrix());
    }

    /** The overlays, seen from a place. */
    public static void draw(Vec3d cam, Matrix4f view, Matrix4f proj) {
        ShaderProgram shader = GameRenderer.getPositionColorProgram();
        if (shader == null) return;
        try {
            RenderSystem.setShader(GameRenderer::getPositionColorProgram);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            // preview of a shape / blueprint
            if (previewBuilt != previewVersion) {
                previewBuilt = previewVersion;
                builtAnchor = anchor.clone();
                List<Long> cells = preview;
                int[] tint = previewTint;
                boolean flat = previewFlat;
                previewEmpty = cells == null || cells.isEmpty();
                if (!previewEmpty) {
                    HashSet<Long> set = new HashSet<>(cells);
                    int n = Math.min(cells.size(), 80_000);
                    try (BufferAllocator a = new BufferAllocator(n * 6 * 4 * 16 + 1024)) {
                        BufferBuilder bb = new BufferBuilder(a, Mesh.quads(), VertexFormats.POSITION_COLOR);
                        int i = 0;
                        for (long k : cells) {
                            if (i++ >= n) break;
                            int x = BlueprintModel.x(k), y = BlueprintModel.y(k), z = BlueprintModel.z(k);
                            if (flat) { face(bb, 1, x + 0.06f, y, z + 0.06f, x + 0.94f, y + 1.04f, z + 0.94f, (120 << 24) | previewColor); continue; }
                            boolean[] hid = new boolean[6];
                            for (int d = 0; d < 6; d++) hid[d] = set.contains(BlueprintModel.pack(x + OFF[d][0], y + OFF[d][1], z + OFF[d][2]));
                            box(bb, x + 0.04f, y + 0.04f, z + 0.04f, x + 0.96f, y + 0.96f, z + 0.96f, tint != null && i <= tint.length ? tint[i - 1] : previewColor, tint != null ? 150 : 90, hid);
                        }
                        BuiltBuffer b = bb.endNullable();
                        previewEmpty = b == null;
                        if (b != null) PREVIEW.upload(b);
                    }
                }
            }
            if (!previewEmpty) {
                Matrix4f mv = new Matrix4f(view).translate((float) (builtAnchor[0] - cam.x), (float) (builtAnchor[1] - cam.y), (float) (builtAnchor[2] - cam.z));
                ShapeRenderer.forceDepth(false);
                RenderSystem.setShaderColor(1f, 1f, 1f, 0.35f);
                PREVIEW.draw(mv, proj, shader);
                RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
                ShapeRenderer.forceDepth(true);
                PREVIEW.draw(mv, proj, shader);
            }
            // hover outline, target box, selected shape box
            try (BufferAllocator a = new BufferAllocator(64 * 1024)) {
                BufferBuilder bb = new BufferBuilder(a, Mesh.quads(), VertexFormats.POSITION_COLOR);
                boolean any = false;
                if (hover != null) {
                    float x = (float) (hover[0] - cam.x), y = (float) (hover[1] - cam.y), z = (float) (hover[2] - cam.z);
                    edges(bb, x - 0.005f, y - 0.005f, z - 0.005f, x + 1.005f, y + 1.005f, z + 1.005f, 0.02f, 0xE6FFFFFF);
                    any = true;
                }
                if (target != null) {
                    float x = (float) (target[0] - cam.x), y = (float) (target[1] - cam.y), z = (float) (target[2] - cam.z);
                    box(bb, x + 0.03f, y + 0.03f, z + 0.03f, x + 0.97f, y + 0.97f, z + 0.97f, targetColor, 110, null);
                    edges(bb, x, y, z, x + 1, y + 1, z + 1, 0.025f, (230 << 24) | targetColor);
                    any = true;
                }
                if (joint != null) {
                    float x0 = (float) (joint[0] - cam.x), y0 = (float) (joint[1] - cam.y), z0 = (float) (joint[2] - cam.z), x1 = (float) (joint[3] - cam.x), y1 = (float) (joint[4] - cam.y), z1 = (float) (joint[5] - cam.z);
                    box(bb, x0, y0, z0, x1, y1, z1, 0x34D399, 70, null);
                    edges(bb, x0 - 0.03f, y0 - 0.03f, z0 - 0.03f, x1 + 0.03f, y1 + 0.03f, z1 + 0.03f, 0.05f, 0xF034D399);
                    any = true;
                }
                if (selBox != null) {
                    float x0 = (float) (selBox[0] - cam.x), y0 = (float) (selBox[1] - cam.y), z0 = (float) (selBox[2] - cam.z);
                    float x1 = (float) (selBox[3] + 1 - cam.x), y1 = (float) (selBox[4] + 1 - cam.y), z1 = (float) (selBox[5] + 1 - cam.z);
                    edges(bb, x0 - 0.02f, y0 - 0.02f, z0 - 0.02f, x1 + 0.02f, y1 + 0.02f, z1 + 0.02f, 0.06f, 0xE07EB0FF);
                    any = true;
                }
                if (gizmo != null) {
                    float gx = (float) (gizmo[0] - cam.x), gy = (float) (gizmo[1] - cam.y), gz = (float) (gizmo[2] - cam.z);
                    float L = (float) gizmoLen, t = L * 0.035f, hd = L * 0.11f;
                    int[] cols = {0xEF4444, 0x34D399, 0x3B82F6};
                    for (int ax = 0; ax < 3; ax++) {
                        int col = gizmoHot == ax ? 0xFDE047 : cols[ax];
                        float[] lo = {gx - t, gy - t, gz - t}, hi = {gx + t, gy + t, gz + t};
                        hi[ax] = (ax == 0 ? gx : ax == 1 ? gy : gz) + L;
                        lo[ax] = (ax == 0 ? gx : ax == 1 ? gy : gz) + L * 0.12f;
                        box(bb, lo[0], lo[1], lo[2], hi[0], hi[1], hi[2], col, 240, null);
                        float[] c = {gx, gy, gz};
                        c[ax] += L;
                        box(bb, c[0] - hd, c[1] - hd, c[2] - hd, c[0] + hd, c[1] + hd, c[2] + hd, col, 250, null);
                    }
                    float cs = L * 0.09f;
                    box(bb, gx - cs, gy - cs, gz - cs, gx + cs, gy + cs, gz + cs, gizmoHot == 3 ? 0xFDE047 : 0xFFFFFF, 240, null);
                    any = true;
                }
                BuiltBuffer b = any ? bb.endNullable() : null;
                if (b != null) {
                    SMALL.upload(b);
                    ShapeRenderer.forceDepth(false);
                    SMALL.draw(view, proj, shader);
                }
            }
        } finally {
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
        }
    }

    private static final int[][] OFF = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
    private static final float[] SHADE = {0.55f, 1f, 0.8f, 0.8f, 0.68f, 0.68f};

    private static void box(BufferBuilder bb, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, int a, boolean[] hidden) {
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

    private static void edges(BufferBuilder bb, float x0, float y0, float z0, float x1, float y1, float z1, float t, int argb) {
        float[][] e = {
                {x0, y0, z0, x1, y0 + t, z0 + t}, {x0, y1 - t, z0, x1, y1, z0 + t}, {x0, y0, z1 - t, x1, y0 + t, z1}, {x0, y1 - t, z1 - t, x1, y1, z1},
                {x0, y0, z0, x0 + t, y1, z0 + t}, {x1 - t, y0, z0, x1, y1, z0 + t}, {x0, y0, z1 - t, x0 + t, y1, z1}, {x1 - t, y0, z1 - t, x1, y1, z1},
                {x0, y0, z0, x0 + t, y0 + t, z1}, {x1 - t, y0, z0, x1, y0 + t, z1}, {x0, y1 - t, z0, x0 + t, y1, z1}, {x1 - t, y1 - t, z0, x1, y1, z1}};
        for (float[] q : e) for (int d = 0; d < 6; d++) face(bb, d, q[0], q[1], q[2], q[3], q[4], q[5], argb);
    }
}
