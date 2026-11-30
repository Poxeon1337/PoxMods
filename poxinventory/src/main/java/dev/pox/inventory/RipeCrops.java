package dev.pox.inventory;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.pox.inventory.ui.Gfx;
import dev.pox.inventory.ui.Theme;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.CropBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Property;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Ripe crops (farm helper): ripe plants around the player (also from other mods: crop blocks or blocks with a full
 * "age") get a green frame on top, a small HUD box counts them. Scanned once a second; not visible through blocks.
 */
public final class RipeCrops {
	private RipeCrops() {}

	private static final Set<String> AGE_CROPS = Set.of("minecraft:nether_wart", "minecraft:cocoa", "minecraft:sweet_berry_bush",
		"minecraft:torchflower_crop", "minecraft:pitcher_crop");
	private static final IdentityHashMap<Block, Boolean> CANDIDATE = new IdentityHashMap<>();
	private static volatile List<int[]> ripe = List.of();
	private static int ticks;
	private static VertexFormat.DrawMode quads;
	private static boolean failed;

	public static int count() {
		return ripe.size();
	}

	private static boolean candidate(Block b) {
		Boolean c = CANDIDATE.get(b);
		if (c == null) {
			String id = String.valueOf(Registries.BLOCK.getId(b));
			c = b instanceof CropBlock || AGE_CROPS.contains(id) || b.getClass().getSimpleName().toLowerCase().contains("crop");
			CANDIDATE.put(b, c);
		}
		return c;
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static boolean ripe(BlockState s) {
		Block b = s.getBlock();
		if (!candidate(b)) return false;
		try {
			if (b instanceof CropBlock cb) return cb.isMature(s);
			for (Property<?> p : s.getProperties()) {
				if (!p.getName().equals("age")) continue;
				int max = 0;
				for (Object v : p.getValues()) if (v instanceof Integer i && i > max) max = i;
				Object cur = s.get((Property) p);
				return cur instanceof Integer i && i >= max;
			}
		} catch (Throwable ignored) {
			// unknown block: not ripe
		}
		return false;
	}

	public static void tick(MinecraftClient mc) {
		if (!Config.ripeCrops || mc.world == null || mc.player == null) {
			ripe = List.of();
			return;
		}
		if (++ticks % 20 != 0) return;
		int r = Config.ripeCropsRadius;
		int px = (int) Math.floor(mc.player.getX()), py = (int) Math.floor(mc.player.getY()), pz = (int) Math.floor(mc.player.getZ());
		List<int[]> out = new ArrayList<>();
		BlockPos.Mutable p = new BlockPos.Mutable();
		for (int x = px - r; x <= px + r && out.size() < 4000; x++)
			for (int z = pz - r; z <= pz + r; z++)
				for (int y = py - 6; y <= py + 6; y++) {
					p.set(x, y, z);
					BlockState s = mc.world.getBlockState(p);
					if (!s.isAir() && ripe(s)) out.add(new int[] {x, y, z});
				}
		ripe = out;
	}

	public static void render(WorldRenderContext ctx) {
		List<int[]> list = ripe;
		if (list.isEmpty() || failed || !modes()) return;
		Vec3d cam = ctx.camera().getPos();
		net.minecraft.client.util.math.MatrixStack ms = ctx.matrixStack();
		if (ms == null) ms = new net.minecraft.client.util.math.MatrixStack();
		Matrix4f m = new Matrix4f(ms.peek().getPositionMatrix());
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableCull();
		RenderSystem.depthMask(false);
		RenderSystem.enableDepthTest();
		RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		RenderSystem.setShader(GameRenderer::getPositionColorProgram);
		try {
			BufferBuilder bb = Tessellator.getInstance().begin(quads, VertexFormats.POSITION_COLOR);
			for (int[] c : list) {
				float x = (float) (c[0] - cam.x), y = (float) (c[1] - cam.y) + 0.98f, z = (float) (c[2] - cam.z);
				flat(bb, m, x + 0.1f, z + 0.1f, x + 0.9f, z + 0.9f, y, 0x34D399, 48);
				float t = 0.05f;
				flat(bb, m, x + 0.1f, z + 0.1f, x + 0.9f, z + 0.1f + t, y + 0.005f, 0x34D399, 200);
				flat(bb, m, x + 0.1f, z + 0.9f - t, x + 0.9f, z + 0.9f, y + 0.005f, 0x34D399, 200);
				flat(bb, m, x + 0.1f, z + 0.1f, x + 0.1f + t, z + 0.9f, y + 0.005f, 0x34D399, 200);
				flat(bb, m, x + 0.9f - t, z + 0.1f, x + 0.9f, z + 0.9f, y + 0.005f, 0x34D399, 200);
			}
			BuiltBuffer built = bb.endNullable();
			if (built != null) BufferRenderer.drawWithGlobalProgram(built);
		} catch (Throwable t) {
			failed = true;
			PoxInventoryClient.LOG.warn("[PoxInventory] ripe crop frames disabled: " + t);
		} finally {
			RenderSystem.depthMask(true);
			RenderSystem.enableCull();
			RenderSystem.disableBlend();
		}
	}

	private static void flat(BufferBuilder bb, Matrix4f m, float x0, float z0, float x1, float z1, float y, int c, int a) {
		int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
		bb.vertex(m, x0, y, z0).color(r, g, b, a);
		bb.vertex(m, x0, y, z1).color(r, g, b, a);
		bb.vertex(m, x1, y, z1).color(r, g, b, a);
		bb.vertex(m, x1, y, z0).color(r, g, b, a);
	}

	private static boolean modes() {
		if (quads != null) return true;
		for (VertexFormat.DrawMode d : VertexFormat.DrawMode.values())
			if (d.glMode == 4 && d.firstVertexCount == 4 && d.additionalVertexCount == 4) quads = d;
		if (quads == null) for (VertexFormat.DrawMode d : VertexFormat.DrawMode.values()) if (d.name().equals("QUADS")) quads = d;
		if (quads == null) failed = true;
		return quads != null;
	}

	/** "12 ripe crops" box above the hotbar (movable through PoxHud). */
	public static void renderHud(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (ripe.isEmpty() || mc.options.hudHidden || mc.currentScreen != null) return;
		String t = ripe.size() + (ripe.size() == 1 ? " ripe crop" : " ripe crops");
		// a one-line Pox panel (same look and grid as the other Pox HUD panels)
		int w = dev.pox.inventory.core.PoxPanel.width("poxinventory:crops", (Gfx.width(t) + 18 + 9) / 10 * 10);
		int x = g.getScaledWindowWidth() / 2 - w / 2, y = g.getScaledWindowHeight() - 110;
		dev.pox.inventory.core.PoxPanel.frame(g, "poxinventory:crops", x, y, w, 20, 0);
		Gfx.fill(g, x + 6, y + 8, 4, 4, Theme.GOOD);
		Gfx.text(g, Gfx.trim(t, w - 19), x + 13, y + 6, Theme.TEXT);
	}
}
