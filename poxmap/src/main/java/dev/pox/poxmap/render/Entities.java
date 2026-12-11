package dev.pox.poxmap.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.VertexSorter;
import dev.pox.poxmap.PoxMap;
import dev.pox.poxmap.data.MapChunk;
import dev.pox.poxmap.data.MapStore;
import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.command.argument.BlockArgumentParser;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 1.5.0: block entities on the map (chests, shulker boxes, beds, signs, banners, skulls ...) drawn with Minecraft's own
 * block entity renderers, so they look like in the game - not as a cube with a texture guessed from their model.
 * Only when the map is zoomed in far enough that a block is at least {@link #MIN_PPB} pixels wide.
 */
public final class Entities {
	private Entities() {}

	/** Pixels per block from which block entities are drawn. */
	public static final double MIN_PPB = 1.0;
	/** Most block entities per frame (the nearest to the middle). */
	private static final int MAX = 3000;

	private static final Map<String, BlockState> states = new HashMap<>();
	private static final Map<Long, BlockEntity> cache = new HashMap<>();
	private static final java.util.Set<Long> bad = new java.util.HashSet<>();
	private static MapStore cacheFor;
	public static int lastDrawn;
	public static double lastMs;
	/** Bench: what was drawn (block entity type -> count, "!" = no renderer); only filled while true. */
	public static boolean countKinds;
	public static final Map<String, Integer> lastKinds = new java.util.TreeMap<>();

	public static void clear() {
		states.clear();
		cache.clear();
		bad.clear();
		cacheFor = null;
	}

	private static BlockState state(String s) {
		return states.computeIfAbsent(s, k -> {
			try {
				return BlockArgumentParser.block(Registries.BLOCK.getReadOnlyWrapper(), k, false).blockState();
			} catch (Exception e) {
				return null;
			}
		});
	}

	public static void draw(MapStore store, Matrix4f mvAtOrigin, Matrix4f proj, double ox, double oz, double cx, double cz,
			double radius, double ppb) {
		lastDrawn = 0;
		lastKinds.clear();
		long t0 = System.nanoTime();
		MinecraftClient mc = MinecraftClient.getInstance();
		if (ppb < MIN_PPB || mc.world == null) return;
		if (cacheFor != store) { clear(); cacheFor = store; }
		// collect, nearest first
		List<long[]> found = new ArrayList<>();
		int c0x = (int) Math.floor((cx - radius) / 16), c1x = (int) Math.floor((cx + radius) / 16);
		int c0z = (int) Math.floor((cz - radius) / 16), c1z = (int) Math.floor((cz + radius) / 16);
		for (int ccz = c0z; ccz <= c1z; ccz++) for (int ccx = c0x; ccx <= c1x; ccx++) {
			if (!store.hasRegion(ccx >> 5, ccz >> 5)) { ccx |= 31; continue; }
			MapChunk ch = store.chunk(ccx, ccz);
			if (ch == null) continue;
			// 1.12.0: with building details, the block entities seen through windows and doors too
			MapChunk.Detail det = ch.detail;
			boolean useDet = ch.detailDone && det != null;
			int[] pos = useDet ? det.entPos : ch.entPos;
			short[] st = useDet ? det.entSt : ch.entState;
			for (int i = 0; i < pos.length && i < st.length; i++) {
				int x = (ccx << 4) + MapChunk.px(pos[i]), z = (ccz << 4) + MapChunk.pz(pos[i]), y = MapChunk.py(pos[i]);
				double dx = x + 0.5 - cx, dz = z + 0.5 - cz;
				if (dx * dx + dz * dz > radius * radius) continue;
				found.add(new long[] {(long) (dx * dx + dz * dz), BlockPos.asLong(x, y, z), st[i]});
			}
		}
		if (found.isEmpty()) return;
		if (found.size() > MAX) {
			found.sort((a, b) -> Long.compare(a[0], b[0]));
			found = found.subList(0, MAX);
		}
		VertexConsumerProvider.Immediate buffers = mc.getBufferBuilders().getEntityVertexConsumers();
		var dispatcher = mc.getBlockEntityRenderDispatcher();
		MatrixStack ms = new MatrixStack();
		ms.multiplyPositionMatrix(mvAtOrigin);
		RenderSystem.backupProjectionMatrix();
		RenderSystem.setProjectionMatrix(proj, VertexSorter.BY_Z);
		var mvStack = RenderSystem.getModelViewStack();
		mvStack.pushMatrix();
		mvStack.identity();
		RenderSystem.applyModelViewMatrix();
		DiffuseLighting.enableGuiDepthLighting();
		try {
			for (long[] f : found) {
				long key = f[1] * 31 + f[2];
				if (bad.contains(key)) continue;
				BlockEntity be = cache.get(key);
				if (be == null) {
					BlockState bs = state(store.palette.name((int) f[2]));
					if (bs == null || !(bs.getBlock() instanceof BlockEntityProvider p)) continue;
					BlockPos bp = BlockPos.fromLong(f[1]);
					be = p.createBlockEntity(bp, bs);
					if (be == null) continue;
					be.setWorld(mc.world);
					if (cache.size() > 20000) cache.clear();
					cache.put(key, be);
				}
				BlockPos bp = be.getPos();
				ms.push();
				ms.translate(bp.getX() - ox, bp.getY(), bp.getZ() - oz);
				try {
					boolean none = dispatcher.renderEntity(be, ms, buffers, LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV);
					lastDrawn++;
					if (countKinds) lastKinds.merge(Registries.BLOCK_ENTITY_TYPE.getId(be.getType()) + (none ? "!" : ""), 1, Integer::sum);
				} catch (Exception e) {
					PoxMap.LOG.debug("[PoxMap] block entity not drawn: " + e);
					bad.add(key);
				}
				ms.pop();
			}
			buffers.draw();
			lastMs = (System.nanoTime() - t0) / 1e6;
		} finally {
			mvStack.popMatrix();
			RenderSystem.applyModelViewMatrix();
			RenderSystem.restoreProjectionMatrix();
		}
	}
}
