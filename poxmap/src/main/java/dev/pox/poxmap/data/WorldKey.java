package dev.pox.poxmap.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.pox.poxmap.Config;
import dev.pox.poxmap.PoxMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Where a map lives on disk, named like Xaero's maps so the folders are easy to find:
 * {@code <game>/poxmap/<root>/<dimension>/<world>/}, waypoints in {@code <game>/poxmap/<root>/waypoints/<world>.json}.
 * <ul>
 * <li>root: "Multiplayer_&lt;server address&gt;" (or the server list name / base domain, setting), singleplayer: the
 * world folder name</li>
 * <li>dimension: "null" (overworld), "DIM-1" (Nether), "DIM1" (End), other mods' dimensions "DIM%namespace$path"</li>
 * <li>world: "mw$default"; more worlds on one address (lobby, farm world ...) are told apart by their spawn point
 * and get "mw$2", "mw$3" ... (they can be renamed and picked by hand on the map)</li>
 * </ul>
 */
public final class WorldKey {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	/** A world on a server root: folder id, shown name, spawn point it was seen with (null = not yet). */
	public static final class World {
		public String id;
		public String name;
		public int[] spawn;

		World(String id, String name) {
			this.id = id;
			this.name = name;
		}
	}

	public final String root;
	public final Path rootDir;
	public final List<World> worlds;
	/** The world picked by hand for this session (null = automatic). */
	public static String manual;

	private WorldKey(String root, Path rootDir, List<World> worlds) {
		this.root = root;
		this.rootDir = rootDir;
		this.worlds = worlds;
	}

	public static Path base() {
		return MinecraftClient.getInstance().runDirectory.toPath().resolve("poxmap");
	}

	/** Same characters as XaeroPlus replaces (Windows file names). */
	public static String sanitize(String s) {
		return s.replaceAll("[<>:\"/\\\\|?*]", "_").trim();
	}

	/** Root folder name of the current server / singleplayer world, or null (not in a world). */
	public static String rootName() {
		MinecraftClient mc = MinecraftClient.getInstance();
		IntegratedServer sp = mc.getServer();
		if (sp != null) {
			try {
				Path p = sp.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize();
				return sanitize(p.getFileName().toString());
			} catch (Exception e) {
				return "Singleplayer";
			}
		}
		ServerInfo info = mc.getCurrentServerEntry();
		if (info == null) return mc.world == null ? null : "Multiplayer_unknown";
		int mode = Config.get().folderName;
		if (mode == 1 && info.name != null && !info.name.isBlank()) return sanitize("Multiplayer_" + info.name);
		if (mode == 2) {
			try {
				String host = info.address;
				int colon = host.lastIndexOf(':');
				if (colon > 0 && host.indexOf(':') == colon) host = host.substring(0, colon);
				String d = com.google.common.net.InternetDomainName.from(host).topPrivateDomain().toString();
				return sanitize("Multiplayer_" + d);
			} catch (Exception ignored) {
				// an IP address or "localhost": fall back to the address
			}
		}
		return sanitize("Multiplayer_" + info.address);
	}

	/** Xaero World Map's dimension folder names. */
	public static String dimFolder(RegistryKey<net.minecraft.world.World> dim) {
		if (dim == null) return "null";
		if (dim.equals(net.minecraft.world.World.OVERWORLD)) return "null";
		if (dim.equals(net.minecraft.world.World.NETHER)) return "DIM-1";
		if (dim.equals(net.minecraft.world.World.END)) return "DIM1";
		Identifier id = dim.getValue();
		return sanitize("DIM%" + id.getNamespace() + "$" + id.getPath());
	}

	/** Xaero's Minimap's waypoint dimension folder names ("dim%0" ...), used by the import. */
	public static String xaeroWaypointDim(RegistryKey<net.minecraft.world.World> dim) {
		if (dim.equals(net.minecraft.world.World.OVERWORLD)) return "dim%0";
		if (dim.equals(net.minecraft.world.World.NETHER)) return "dim%-1";
		if (dim.equals(net.minecraft.world.World.END)) return "dim%1";
		Identifier id = dim.getValue();
		return "dim%" + id.getNamespace() + "$" + id.getPath().replace('/', '%');
	}

	public static WorldKey open(String root) {
		Path dir = base().resolve(root);
		List<World> list = new ArrayList<>();
		Path f = dir.resolve("worlds.json");
		try {
			if (Files.exists(f)) {
				List<World> l = GSON.fromJson(Files.readString(f), new TypeToken<List<World>>() {}.getType());
				if (l != null) for (World w : l) if (w != null && w.id != null) list.add(w);
			}
		} catch (Exception e) {
			PoxMap.LOG.warn("[PoxMap] worlds.json could not be read: " + e);
		}
		if (list.isEmpty()) list.add(new World("mw$default", "Default"));
		return new WorldKey(root, dir, list);
	}

	public void save() {
		try {
			Files.createDirectories(rootDir);
			Files.writeString(rootDir.resolve("worlds.json"), GSON.toJson(worlds));
		} catch (Exception e) {
			PoxMap.LOG.warn("[PoxMap] worlds.json could not be saved: " + e);
		}
	}

	public World byId(String id) {
		for (World w : worlds) if (w.id.equals(id)) return w;
		return null;
	}

	/**
	 * The world for a spawn point (null spawn = not known yet): the one seen with that spawn, the first one that has no
	 * spawn yet, or a new one (setting "worlds by spawn"; off: always the default world).
	 */
	public World pick(BlockPos spawn) {
		if (manual != null && byId(manual) != null) return byId(manual);
		if (!Config.get().worldsBySpawn || spawn == null) return worlds.get(0);
		for (World w : worlds)
			if (w.spawn != null && w.spawn.length == 3 && w.spawn[0] == spawn.getX() && w.spawn[1] == spawn.getY() && w.spawn[2] == spawn.getZ())
				return w;
		for (World w : worlds)
			if (w.spawn == null) {
				w.spawn = new int[] {spawn.getX(), spawn.getY(), spawn.getZ()};
				save();
				return w;
			}
		int n = worlds.size() + 1;
		while (byId("mw$" + n) != null) n++;
		World w = new World("mw$" + n, "World " + n);
		w.spawn = new int[] {spawn.getX(), spawn.getY(), spawn.getZ()};
		worlds.add(w);
		save();
		PoxMap.LOG.info("[PoxMap] new world on " + root + " (spawn " + spawn.toShortString() + "): " + w.id);
		return w;
	}

	/** Adds an empty world by hand. */
	public World add(String name) {
		int n = worlds.size() + 1;
		while (byId("mw$" + n) != null) n++;
		World w = new World("mw$" + n, name);
		worlds.add(w);
		save();
		return w;
	}
}
