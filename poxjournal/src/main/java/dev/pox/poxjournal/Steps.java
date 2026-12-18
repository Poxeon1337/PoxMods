package dev.pox.poxjournal;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.DispenserBlockEntity;
import net.minecraft.block.entity.EnderChestBlockEntity;
import net.minecraft.block.entity.HopperBlockEntity;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.AbstractInventoryScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Footprints and opened chests (owner 2026-12-18, design "B"): while it is switched on, the player leaves inked boot
 * prints on the ground that fade and go after a set time (other players' steps in blue ink), and chests the player
 * opened sparkle with golden dust and old letters drawn into the lid. Both are drawn like the world itself - hidden by
 * walls, seen through glass - and both are gone when the player changes world or leaves.
 */
public final class Steps {
	private Steps() {}

	/** One boot print: centre, the way the foot points (unit x / z), left or right foot, when, whose. */
	record Print(double x, double y, double z, float fx, float fz, boolean left, long time, boolean own) {}

	/** Minutes a print stays (0 = until the world is left); the steps of the setting. */
	public static final int[] MINUTES = {1, 2, 5, 10, 15, 30, 60, 0};
	static final int OWN_COLOR = 0x3A2412, OTHER_COLOR = 0x1F3F7A;
	private static final double STEP = 0.62, SIDE = 0.12, LENGTH = 0.36, WIDTH = 0.18;
	private static final int MAX_OWN = 5000, MAX_OTHERS = 4000;
	private static final Identifier TEX = Identifier.of("poxjournal", "textures/world/footprint.png");

	private static final ArrayDeque<Print> prints = new ArrayDeque<>();
	private static int others;
	/** Where the last print was put, per walker (own = the player's id). */
	private static final Map<UUID, double[]> last = new HashMap<>();
	private static final Map<UUID, Boolean> foot = new HashMap<>();
	private static final Set<Long> opened = new HashSet<>();
	private static String dim;
	private static BlockPos clicked;
	private static long clickedAt;
	private static int ticks;
	private static boolean failed;
	private static VertexFormat.DrawMode quads;
	private static final Random rnd = new Random();

	/** Leaving the world (or a new connection): everything goes. */
	public static void clear() {
		prints.clear();
		others = 0;
		last.clear();
		foot.clear();
		opened.clear();
		clicked = null;
	}

	/** The key: footprints on / off, with a line above the hotbar. */
	public static void toggle(MinecraftClient mc) {
		Config c = Config.get();
		c.footprints = !c.footprints;
		c.save();
		if (!c.footprints) {
			prints.clear();
			others = 0;
			last.clear();
		}
		if (mc.player != null) mc.player.sendMessage(Text.literal("Footprints: " + (c.footprints ? "on" : "off")), true);
	}

	// ------------------------------------------------------------------ chests
	/** A right click on a block: if it holds a chest-like container, the next container screen is it. */
	public static void clickedBlock(BlockPos pos) {
		if (!Config.get().chestMarks) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null || !container(mc.world.getBlockEntity(pos))) return;
		clicked = pos.toImmutable();
		clickedAt = System.currentTimeMillis();
	}

	/** A screen opened: a container screen shortly after the click marks that container (both halves of a big chest). */
	public static void screenOpened(Screen s) {
		if (clicked == null || !(s instanceof HandledScreen<?>) || s instanceof AbstractInventoryScreen<?>) return;
		BlockPos pos = clicked;
		clicked = null;
		if (System.currentTimeMillis() - clickedAt > 2000 || !Config.get().chestMarks) return;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return;
		opened.add(pos.asLong());
		BlockState st = mc.world.getBlockState(pos);
		if (st.getBlock() instanceof ChestBlock && st.contains(ChestBlock.CHEST_TYPE) && st.get(ChestBlock.CHEST_TYPE) != ChestType.SINGLE) {
			Direction d = ChestBlock.getFacing(st);
			opened.add(pos.offset(d).asLong());
		}
	}

	static boolean container(BlockEntity be) {
		if (be instanceof EnderChestBlockEntity) return true;
		return be instanceof LootableContainerBlockEntity && !(be instanceof HopperBlockEntity) && !(be instanceof DispenserBlockEntity);
	}

	/** Chests the player opened in this world (for the bench). */
	public static int openedCount() {
		return opened.size();
	}

	/** Marks a container as opened (for the bench). */
	public static void markOpened(BlockPos pos) {
		opened.add(pos.asLong());
	}

	// ------------------------------------------------------------------ walking
	public static void tick(MinecraftClient mc) {
		ClientPlayerEntity p = mc.player;
		if (p == null || mc.world == null) return;
		String d = mc.world.getRegistryKey().getValue().toString();
		if (!d.equals(dim)) {
			clear();
			dim = d;
		}
		Config c = Config.get();
		ticks++;
		if (c.footprints) {
			walker(p, true);
			if (c.footprintsOthers) {
				for (AbstractClientPlayerEntity o : mc.world.getPlayers())
					if (o != p && !o.isSpectator() && !o.isInvisible()) walker(o, false);
			}
			if (ticks % 20 == 0) prune(c);
		}
		if (c.chestMarks && !opened.isEmpty() && ticks % 2 == 0) sparkle(mc);
	}

	private static void walker(net.minecraft.entity.player.PlayerEntity e, boolean own) {
		UUID id = e.getUuid();
		double x = e.getX(), y = e.getY(), z = e.getZ();
		double[] l = last.get(id);
		boolean grounded = e.isOnGround() && !e.hasVehicle() && !e.isSubmergedInWater() && !e.isFallFlying()
			&& !e.getAbilities().flying && !e.isSpectator();
		if (l == null || !grounded) {
			if (l == null || Math.abs(y - l[1]) > 2) last.put(id, new double[] {x, y, z});
			return;
		}
		double dx = x - l[0], dz = z - l[2], dist = Math.hypot(dx, dz);
		if (dist > 6) { // teleported or loaded far away: start again here
			last.put(id, new double[] {x, y, z});
			return;
		}
		if (dist < STEP) return;
		float fx = (float) (dx / dist), fz = (float) (dz / dist);
		boolean left = !foot.getOrDefault(id, false);
		foot.put(id, left);
		// right of the walking direction (seen from above): (-fz, fx)
		double side = left ? -SIDE : SIDE;
		prints.addLast(new Print(x - fz * side, y, z + fx * side, fx, fz, left, System.currentTimeMillis(), own));
		if (!own) others++;
		last.put(id, new double[] {x, y, z});
		while (prints.size() > MAX_OWN + MAX_OTHERS || others > MAX_OTHERS) drop();
	}

	private static void drop() {
		Print p = prints.pollFirst();
		if (p != null && !p.own()) others--;
	}

	private static void prune(Config c) {
		if (c.footprintMinutes <= 0) return;
		long cut = System.currentTimeMillis() - c.footprintMinutes * 60_000L;
		while (!prints.isEmpty() && prints.peekFirst().time() < cut) drop();
	}

	/** Footprints in this world now (for the bench). */
	public static int count() {
		return prints.size();
	}

	/** Puts a print (for the bench). */
	public static void addPrint(double x, double y, double z, float fx, float fz, boolean left, long ageMs, boolean own) {
		prints.addLast(new Print(x, y, z, fx, fz, left, System.currentTimeMillis() - ageMs, own));
		if (!own) others++;
	}

	// ------------------------------------------------------------------ drawing
	/** Golden dust on the edges of each opened container nearby and now and then old letters drawn into its lid. */
	private static void sparkle(MinecraftClient mc) {
		Vec3d eye = mc.player.getPos();
		DustParticleEffect dust = new DustParticleEffect(new Vector3f(0.96f, 0.74f, 0.30f), 1.0f);
		for (Iterator<Long> it = opened.iterator(); it.hasNext(); ) {
			BlockPos bp = BlockPos.fromLong(it.next());
			if (bp.getSquaredDistance(eye) > 40 * 40) continue;
			if (mc.world.isChunkLoaded(bp.getX() >> 4, bp.getZ() >> 4) && !container(mc.world.getBlockEntity(bp))) {
				it.remove(); // broken or gone
				continue;
			}
			double x0 = bp.getX() + 1 / 16.0, y0 = bp.getY(), z0 = bp.getZ() + 1 / 16.0, s = 14 / 16.0, h = 14 / 16.0;
			for (int i = 0; i < 6; i++) {
				double[] p = {x0 + rnd.nextDouble() * s, y0 + rnd.nextDouble() * h, z0 + rnd.nextDouble() * s};
				int axis = rnd.nextInt(3);
				double[] lo = {x0, y0, z0}, hi = {x0 + s, y0 + h, z0 + s};
				for (int k = 0; k < 3; k++) if (k != axis) p[k] = rnd.nextBoolean() ? lo[k] : hi[k];
				mc.world.addImportantParticle(dust, true, p[0], p[1], p[2], 0, 0, 0);
			}
			if (ticks % 8 == 0) {
				// the glyph flies from start + velocity back to start: letters drawn into the lid
				mc.world.addImportantParticle(ParticleTypes.ENCHANT, true, bp.getX() + 0.5, y0 + h + 0.05, bp.getZ() + 0.5,
					rnd.nextDouble() * 1.4 - 0.7, rnd.nextDouble() * 0.8 + 0.4, rnd.nextDouble() * 1.4 - 0.7);
			}
		}
	}

	/** The prints as stamped ink on the ground, after the solid world and before glass and water. */
	public static void render(WorldRenderContext ctx) {
		Config c = Config.get();
		if (!c.footprints || prints.isEmpty() || failed || !modes()) return;
		Vec3d cam = ctx.camera().getPos();
		net.minecraft.client.util.math.MatrixStack ms = ctx.matrixStack();
		if (ms == null) ms = new net.minecraft.client.util.math.MatrixStack();
		Matrix4f m = new Matrix4f(ms.peek().getPositionMatrix());
		long now = System.currentTimeMillis();
		long life = c.footprintMinutes > 0 ? c.footprintMinutes * 60_000L : 0;
		List<Print> near = new ArrayList<>();
		for (Print p : prints) {
			double dx = p.x() - cam.x, dz = p.z() - cam.z;
			if (dx * dx + dz * dz < 72 * 72 && Math.abs(p.y() - cam.y) < 48 && (p.own() || c.footprintsOthers)) near.add(p);
		}
		if (near.isEmpty()) return;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableCull();
		RenderSystem.depthMask(false);
		RenderSystem.enableDepthTest();
		RenderSystem.enablePolygonOffset();
		RenderSystem.polygonOffset(-1f, -10f);
		RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);
		RenderSystem.setShaderTexture(0, TEX);
		try {
			BufferBuilder bb = Tessellator.getInstance().begin(quads, VertexFormats.POSITION_TEXTURE_COLOR);
			for (Print p : near) {
				float a = alpha(now - p.time(), life);
				if (a <= 0.01f) continue;
				int col = p.own() ? OWN_COLOR : OTHER_COLOR;
				int r = (col >> 16) & 255, g = (col >> 8) & 255, b = col & 255, al = (int) (a * 200);
				float cx = (float) (p.x() - cam.x), cy = (float) (p.y() - cam.y) + 0.015f, cz = (float) (p.z() - cam.z);
				float fx = p.fx(), fz = p.fz(), rx = -fz, rz = fx;
				float hl = (float) LENGTH / 2, hw = (float) WIDTH / 2;
				// u 0 = the print's left edge, v 0 = the toe; the right foot is the mirrored left one
				float u0 = p.left() ? 0 : 1, u1 = 1 - u0;
				bb.vertex(m, cx + fx * hl - rx * hw, cy, cz + fz * hl - rz * hw).texture(u0, 0).color(r, g, b, al);
				bb.vertex(m, cx + fx * hl + rx * hw, cy, cz + fz * hl + rz * hw).texture(u1, 0).color(r, g, b, al);
				bb.vertex(m, cx - fx * hl + rx * hw, cy, cz - fz * hl + rz * hw).texture(u1, 1).color(r, g, b, al);
				bb.vertex(m, cx - fx * hl - rx * hw, cy, cz - fz * hl - rz * hw).texture(u0, 1).color(r, g, b, al);
			}
			BuiltBuffer built = bb.endNullable();
			if (built != null) BufferRenderer.drawWithGlobalProgram(built);
		} catch (Throwable t) {
			failed = true;
			PoxJournal.LOG.warn("[PoxJournal] footprints disabled: " + t);
		} finally {
			RenderSystem.polygonOffset(0f, 0f);
			RenderSystem.disablePolygonOffset();
			RenderSystem.depthMask(true);
			RenderSystem.enableCull();
			RenderSystem.disableBlend();
		}
	}

	/** Fresh prints are full ink; they pale with age and fade out at the end of their time. */
	static float alpha(long age, long life) {
		if (life <= 0) return (float) (0.45 + 0.55 * Math.exp(-age / 600_000.0));
		float r = 1f - age / (float) life;
		if (r <= 0) return 0;
		float a = 0.4f + 0.6f * Math.min(1f, r / 0.6f);
		if (r < 0.15f) a *= r / 0.15f;
		return a;
	}

	private static boolean modes() {
		if (quads != null) return true;
		for (VertexFormat.DrawMode d : VertexFormat.DrawMode.values())
			if (d.glMode == 4 && d.firstVertexCount == 4 && d.additionalVertexCount == 4) quads = d;
		if (quads == null) for (VertexFormat.DrawMode d : VertexFormat.DrawMode.values()) if (d.name().equals("QUADS")) quads = d;
		if (quads == null) failed = true;
		return quads != null;
	}
}
