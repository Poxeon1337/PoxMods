package dev.pox.poxmap.scroll;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.entity.player.PlayerModelPart;
import net.minecraft.util.math.RotationAxis;

/**
 * The player's own bare arm (his skin, with the sleeve layer) reaching in from outside the screen, the hand at a point:
 * it holds the rollers while the scroll opens, brings the book, pushes a pin in (like the hand in PoxJournal).
 */
public final class Arms {
	private Arms() {}

	/**
	 * Arm with the hand at (hx, hy), the shoulder at (shX, shY) off the screen; size = arm thickness scale (GUI px per
	 * model unit * 16).
	 */
	public static void draw(DrawContext g, float hx, float hy, boolean right, float shX, float shY, float size) {
		MinecraftClient client = MinecraftClient.getInstance();
		AbstractClientPlayerEntity player = client.player;
		if (player == null) return;
		float ang = (float) Math.atan2(shY - hy, shX - hx);
		float reach = (float) Math.hypot(shX - hx, shY - hy), armLen = size * 12 / 16f;
		float stretch = Math.max(1, Math.min(2.2f, reach / armLen));
		var m = g.getMatrices();
		g.draw();
		m.push();
		m.translate(hx, hy, 400);
		m.multiply(RotationAxis.POSITIVE_Z.rotation(ang + (float) Math.PI / 2));
		m.scale(size, size * stretch, -size);
		m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(right ? 160 : -160));
		m.translate(right ? 6 / 16f : -6 / 16f, -11 / 16f, 0);
		DiffuseLighting.method_34742();
		VertexConsumerProvider.Immediate vc = client.getBufferBuilders().getEntityVertexConsumers();
		RenderSystem.enableDepthTest();
		try {
			// only the bare arm and sleeve of the skin (no armour or items other mods hang onto the arm)
			PlayerEntityRenderer r = (PlayerEntityRenderer) client.getEntityRenderDispatcher().getRenderer(player);
			var model = r.getModel();
			var arm = right ? model.rightArm : model.leftArm;
			var sleeve = right ? model.rightSleeve : model.leftSleeve;
			var skin = player.getSkinTextures().texture();
			int light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
			arm.resetTransform();
			arm.visible = true;
			arm.render(m, vc.getBuffer(RenderLayer.getEntitySolid(skin)), light, OverlayTexture.DEFAULT_UV);
			if (player.isPartVisible(right ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE)) {
				sleeve.resetTransform();
				sleeve.visible = true;
				sleeve.render(m, vc.getBuffer(RenderLayer.getEntityTranslucent(skin)), light, OverlayTexture.DEFAULT_UV);
			}
		} catch (Throwable ignored) {
			// another player model mod: no hand then
		}
		vc.draw();
		DiffuseLighting.enableGuiDepthLighting();
		m.pop();
		RenderSystem.disableDepthTest();
	}
}
