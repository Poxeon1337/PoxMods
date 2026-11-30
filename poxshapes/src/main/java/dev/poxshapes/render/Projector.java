package dev.poxshapes.render;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Camera matrices of the last frame, so HUD parts can put text at world positions (light level numbers). */
public final class Projector {
    private static Matrix4f viewProj;
    private static double camX, camY, camZ;

    private Projector() {}

    public static void capture(WorldRenderContext ctx) {
        Matrix4f vp = new Matrix4f(ctx.projectionMatrix());
        vp.mul(ctx.positionMatrix());
        viewProj = vp;
        Vec3d c = ctx.camera().getPos();
        camX = c.x;
        camY = c.y;
        camZ = c.z;
    }

    public static boolean ready() {
        return viewProj != null;
    }

    /** World point -> GUI coordinates, or null when it is behind the camera or off screen. */
    public static float[] project(double x, double y, double z, int screenW, int screenH) {
        if (viewProj == null) return null;
        Vector4f v = new Vector4f((float) (x - camX), (float) (y - camY), (float) (z - camZ), 1.0F);
        viewProj.transform(v);
        if (v.w <= 0.0001F) return null;
        float nx = v.x / v.w, ny = v.y / v.w;
        if (Math.abs(nx) > 1 || Math.abs(ny) > 1) return null;
        return new float[]{(nx * 0.5F + 0.5F) * screenW, (1.0F - (ny * 0.5F + 0.5F)) * screenH};
    }
}
