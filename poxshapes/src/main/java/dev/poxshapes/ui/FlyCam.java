package dev.poxshapes.ui;

import dev.poxshapes.PoxShapes;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.Perspective;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.util.math.Vec3d;

/**
 * A camera that leaves the player: an invisible entity of the client world the game looks through while a screen is open
 * (live editor, time-lapse). The player stays where he is.
 */
final class FlyCam {
    private static final int CAM_ID = -424_242;
    /** The camera that is in use, or null. */
    private static FlyCam active;

    private final ArmorStandEntity cam;
    private final Entity before;
    private final boolean hudBefore;
    private final Perspective viewBefore;
    final float eye;
    double x, y, z;
    float yaw, pitch;

    private FlyCam(MinecraftClient mc, boolean hideHud) {
        before = mc.getCameraEntity();
        hudBefore = mc.options.hudHidden;
        viewBefore = mc.options.getPerspective();
        Vec3d e = mc.gameRenderer.getCamera().getPos();
        yaw = mc.gameRenderer.getCamera().getYaw();
        pitch = mc.gameRenderer.getCamera().getPitch();
        cam = new ArmorStandEntity(mc.world, e.x, e.y, e.z);
        cam.setInvisible(true);
        cam.setNoGravity(true);
        cam.setId(CAM_ID);
        // like the Freecam mod: the camera entity is part of the (client) world, else the game falls back to the player
        try { mc.world.addEntity(cam); } catch (Exception x) { PoxShapes.LOG.warn("PoxShapes: camera not added to the world: {}", x.toString()); }
        eye = cam.getStandingEyeHeight();
        x = e.x; y = e.y - eye; z = e.z;
        put();
        mc.setCameraEntity(cam);
        if (hideHud) mc.options.hudHidden = true;
        mc.options.setPerspective(Perspective.values()[0]);   // first person
        active = this;
    }

    /** Null without a world. */
    static FlyCam open(MinecraftClient mc, boolean hideHud) { return mc.player == null || mc.world == null ? null : new FlyCam(mc, hideHud); }

    void put(double x, double y, double z, float yaw, float pitch) {
        this.x = x; this.y = y; this.z = z; this.yaw = yaw; this.pitch = pitch;
        put();
    }

    /**
     * Puts the entity at its place. The previous position / rotation are set too: the game interpolates between
     * "previous" and "now" every frame.
     */
    private void put() {
        cam.setPosition(x, y, z);
        cam.setYaw(yaw);
        cam.setPitch(pitch);
        cam.prevX = cam.lastRenderX = x;
        cam.prevY = cam.lastRenderY = y;
        cam.prevZ = cam.lastRenderZ = z;
        cam.prevYaw = yaw;
        cam.prevPitch = pitch;
        cam.setBodyYaw(yaw);
        cam.setHeadYaw(yaw);
        cam.bodyYaw = cam.prevBodyYaw = yaw;
        cam.headYaw = cam.prevHeadYaw = yaw;
    }

    /** Every frame: other mods or the game may have switched back to the player. */
    void hold(MinecraftClient mc) { if (mc.getCameraEntity() != cam) mc.setCameraEntity(cam); }

    /** Every client tick: the same, and the entity's own tick turned it (living entities face their body direction). */
    static void keep(MinecraftClient mc) {
        if (active == null) return;
        active.hold(mc);
        active.put();
    }

    void close(MinecraftClient mc) {
        if (active == this) active = null;
        try { if (mc.world != null) mc.world.removeEntity(CAM_ID, Entity.RemovalReason.values()[1]); } catch (Exception ignored) {}   // DISCARDED
        mc.setCameraEntity(before != null && before != cam ? before : mc.player);
        mc.options.hudHidden = hudBefore;
        if (viewBefore != null) mc.options.setPerspective(viewBefore);
    }
}
