package dev.pox.poxmap;

import dev.pox.poxmap.data.CaveScan;
import dev.pox.poxmap.data.Capture;
import dev.pox.poxmap.data.MapStore;
import dev.pox.poxmap.data.WorldKey;
import dev.pox.poxmap.data.Waypoints;
import dev.pox.poxmap.render.MapRenderer;
import dev.pox.poxmap.render.WorldMarks;
import dev.pox.poxmap.screen.MapScreen;
import dev.pox.poxmap.ui.UiSettings;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * PoxMap: a 3D map of the explored world. The surface of every chunk the client loaded is recorded per server /
 * world / dimension (cave walls only where you saw them from where you stood), shown in a window you can turn and
 * zoom. Waypoints with beams in the world (the zoom key moved to PoxPhoto in 1.2.0). No players, mobs or hidden blocks, ever.
 */
public final class PoxMap implements ClientModInitializer {
	public static final String MOD_ID = "poxmap";
	public static final Logger LOG = LoggerFactory.getLogger("PoxMap");
	public static final String CATEGORY = "PoxMap";

	public static KeyBinding openKey, waypointKey;
	/** Field of view of the last frame, read from the real projection (so any zoom mod counts), for the waypoint labels. */
	public static volatile double lastFov = 70;

	private static ClientWorld lastWorld;
	private static int worldTicks;
	private static WorldKey worldKey;
	private static String worldId;
	private static long lastDeath;
	private static boolean lastFull;
	/** Measured cost of the map work in the game thread (ns, total) - for the settings / test bench. */
	public static long tickNanos, ticks;

	@Override
	public void onInitializeClient() {
		dev.pox.poxmap.core.PoxViewers.markPrivate("mod:poxmap"); // waypoint labels
		if (Boolean.getBoolean("poxmap.off")) return;   // test bench: run without PoxMap for comparison
		Config.load();
		dev.pox.poxmap.scroll.InkPass.register();
		UiSettings.MOD_ID = MOD_ID;
		UiSettings.ICON_ATLAS = "/assets/poxmap/textures/gui/icons.png";
		applyUiSettings();

		openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("Open map", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_N, CATEGORY));
		waypointKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("Waypoint here", InputUtil.Type.KEYSYM, InputUtil.UNKNOWN_KEY.getCode(), CATEGORY));

		ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> resetWorld());
		ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> mc.execute(PoxMap::leave));
		ClientChunkEvents.CHUNK_LOAD.register((w, chunk) -> Capture.enqueue(chunk.getPos().x, chunk.getPos().z));
		ClientTickEvents.END_CLIENT_TICK.register(PoxMap::tick);
		// 1.6.0: deaths come from the shared shared events (was an own mixin); other mods can make waypoints here
		dev.pox.poxmap.core.PoxEvents.listen(e -> {
			if (dev.pox.poxmap.core.PoxEvents.DEATH.equals(e.type()) && e.hasPos()) died(e.dimension(), e.x(), e.y(), e.z());
		});
		dev.pox.poxmap.core.PoxWaypoints.register(Waypoints::addFromMod);
		// other mods can open the map at a place (e.g. a diary entry)
		dev.pox.poxmap.core.PoxMapMarks.registerViewer((dim, x, y, z) -> {
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc.world == null || !dim.equals(mc.world.getRegistryKey().getValue().toString())) return false;
			mc.setScreen(MapScreen.open(mc.currentScreen));
			MapScreen.centerOn(x + 0.5, y, z + 0.5);
			return true;
		});
		WorldRenderEvents.START.register(ctx -> {
			float m11 = ctx.projectionMatrix().m11();
			if (m11 > 0) lastFov = Math.toDegrees(2 * Math.atan(1 / m11));
			// the labels use exactly the matrices the world was drawn with (zoom, view bobbing, any camera mod)
			WorldMarks.frame(ctx.positionMatrix(), ctx.projectionMatrix(), ctx.camera().getPos());
		});
		WorldRenderEvents.AFTER_TRANSLUCENT.register(WorldMarks::render);
		HudRenderCallback.EVENT.register((g, t) -> WorldMarks.renderLabels(g));
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> MapStore.shutdown());
	}

	public static void applyUiSettings() {
		Config c = Config.get();
		UiSettings.tooltips = c.tooltips;
		UiSettings.sounds = c.sounds;
		UiSettings.hoverSounds = c.hoverSounds;
	}

	public static boolean hidden() {
		return MinecraftClient.getInstance().options.hudHidden;
	}

	public static double currentFov() {
		return lastFov;
	}

	public static WorldKey worldKey() {
		return worldKey;
	}

	public static String worldId() {
		return worldId;
	}

	private static void resetWorld() {
		lastWorld = null;
		worldTicks = 0;
		WorldKey.manual = null;
	}

	private static void leave() {
		MapStore.closeCurrent();
		Waypoints.unload();
		Capture.reset();
		CaveScan.reset();
		worldKey = null;
		worldId = null;
		lastWorld = null;
	}

	/** Re-picks the world (after a manual choice on the map or a settings change). */
	public static void reopen() {
		worldTicks = 0;
		lastWorld = null;
	}

	/** Guide to the focused waypoint: distance and an arrow above the hotbar, off on arrival. */
	private static void guide(MinecraftClient mc) {
		Waypoints.Waypoint f = Waypoints.focus;
		if (f == null || mc.player == null || mc.world == null || mc.player.age % 5 != 0) return;
		Waypoints.Shown s = null;
		for (Waypoints.Shown x : Waypoints.shown(mc.world.getRegistryKey().getValue().toString())) if (x.wp() == f) s = x;
		if (s == null) {
			mc.player.sendMessage(net.minecraft.text.Text.literal(f.name + ": in another dimension"), true);
			return;
		}
		double dx = s.x() + 0.5 - mc.player.getX(), dz = s.z() + 0.5 - mc.player.getZ();
		double dist = Math.sqrt(dx * dx + dz * dz);
		if (dist < 4) {
			Waypoints.focus = null;
			mc.player.sendMessage(net.minecraft.text.Text.literal("Arrived at " + f.name).withColor(0x34D399), true);
			return;
		}
		double ang = Math.toDegrees(Math.atan2(-dx, dz)) - mc.player.getYaw();
		ang = ((ang % 360) + 540) % 360 - 180;
		String[] arrows = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
		String arrow = arrows[(int) Math.round(((ang + 360) % 360) / 45.0) % 8];
		int dy = s.y() - (int) Math.floor(mc.player.getY());
		mc.player.sendMessage(net.minecraft.text.Text.literal(arrow + " " + f.name + "  " + (int) dist + " m"
			+ (Math.abs(dy) > 3 ? (dy > 0 ? "  ▲" : "  ▼") + Math.abs(dy) : "")).withColor(f.color), true);
	}

	private static void tick(MinecraftClient mc) {
		guide(mc);
		ClientWorld w = mc.world;
		if (w == null || mc.player == null) return;
		long t0 = System.nanoTime();
		if (w != lastWorld) {
			lastWorld = w;
			worldTicks = 0;
			Capture.reset();
			CaveScan.reset();
		}
		worldTicks++;
		// the server sends the spawn point right after joining: wait a moment, then pick the map
		if (worldTicks == 10) openMap(mc, w);
		MapStore store = MapStore.current();
		// full detail switched on / off (add-on or setting): read the loaded chunks again
		boolean full = Config.get().fullDetail();
		if (full != lastFull) {
			lastFull = full;
			if (worldTicks > 10) Capture.enqueueLoaded(w, mc.player.getBlockPos(), mc.options.getClampedViewDistance() + 1);
		}
		if (store != null && worldTicks > 10) {
			Capture.tick(mc, store, 2_000_000L);
			CaveScan.tick(mc, store);
			store.tick();
		}
		while (openKey.wasPressed()) if (mc.currentScreen == null) mc.setScreen(MapScreen.open(null));
		while (waypointKey.wasPressed()) if (store != null) MapScreen.addWaypointHere(mc);
		tickNanos += System.nanoTime() - t0;
		ticks++;
	}

	/** the shared death event for the player (main thread): a death point where he stood. */
	public static void died(String dim, int x, int y, int z) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player == null || mc.world == null || dim == null) return;
		if (!Config.get().deathPoints || !Waypoints.loaded() || System.currentTimeMillis() - lastDeath < 1000) return;
		lastDeath = System.currentTimeMillis();
		Waypoints.death(dim, x, y, z);
	}

	private static void openMap(MinecraftClient mc, ClientWorld w) {
		String root = WorldKey.rootName();
		if (root == null) return;
		if (worldKey == null || !worldKey.root.equals(root)) worldKey = WorldKey.open(root);
		BlockPos spawn = w.getSpawnPos();
		boolean known = spawn != null && !(spawn.getX() == 0 && spawn.getY() == 0 && spawn.getZ() == 0);
		WorldKey.World world = worldKey.pick(known ? spawn : null);
		worldId = world.id;
		MapStore before = MapStore.current();
		MapStore store = MapStore.open(root, world.id, WorldKey.dimFolder(w.getRegistryKey()));
		Waypoints.load(worldKey.rootDir, world.id);
		if (store != before) {
			Capture.reset();
			mc.execute(MapRenderer::clear);
		}
		Capture.enqueueLoaded(w, mc.player.getBlockPos(), mc.options.getClampedViewDistance() + 1);
	}
}
