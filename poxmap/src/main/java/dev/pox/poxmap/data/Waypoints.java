package dev.pox.poxmap.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.pox.poxmap.Config;
import dev.pox.poxmap.PoxMap;
import net.minecraft.client.MinecraftClient;

import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Waypoints of the current server world (all dimensions in one file: {@code <root>/waypoints/<world>.json}). */
public final class Waypoints {
	private Waypoints() {}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	/** Chat colours, in the order Xaero's Minimap numbers them (its files store the index). */
	public static final int[] COLORS = {
		0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
		0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};
	/** Colours offered for new waypoints (bright ones first). */
	public static final int[] PICK = {0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFAA00, 0xFFFFFF,
		0x3B82F6, 0x34D399, 0xA855F7, 0xF97316};

	public static final class Waypoint {
		public String name = "Waypoint";
		public int x, y, z;
		public int color = 0x5555FF;
		/** Dimension id, e.g. "minecraft:overworld". */
		public String dim = "minecraft:overworld";
		public boolean visible = true;
		/** "point" or "death". */
		public String kind = "point";
		public long created = System.currentTimeMillis();

		public boolean death() {
			return "death".equals(kind);
		}
	}

	/** A waypoint as shown in a dimension: the real one, or one from the other dimension at x/8 or x*8. */
	public record Shown(Waypoint wp, int x, int y, int z, boolean converted) {}

	private static final List<Waypoint> list = new CopyOnWriteArrayList<>();
	private static Path file;
	public static volatile int version;

	public static List<Waypoint> all() {
		return list;
	}

	public static boolean loaded() {
		return file != null;
	}

	public static void load(Path rootDir, String worldId) {
		Path f = rootDir.resolve("waypoints").resolve(worldId + ".json");
		if (f.equals(file)) return;
		file = f;
		list.clear();
		try {
			if (Files.exists(f)) {
				List<Waypoint> l = GSON.fromJson(Files.readString(f), new TypeToken<List<Waypoint>>() {}.getType());
				if (l != null) for (Waypoint w : l) if (w != null) list.add(w);
			}
		} catch (Exception e) {
			PoxMap.LOG.warn("[PoxMap] waypoints could not be read: " + e);
		}
		version++;
	}

	public static void unload() {
		file = null;
		list.clear();
		version++;
	}

	public static void save() {
		version++;
		if (file == null) return;
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, GSON.toJson(new ArrayList<>(list)));
		} catch (Exception e) {
			PoxMap.LOG.warn("[PoxMap] waypoints could not be saved: " + e);
		}
	}

	/** A waypoint the player made (also told to other mods as the shared event WAYPOINT). */
	public static void add(Waypoint w) {
		list.add(w);
		save();
		dev.pox.poxmap.core.PoxEvents.post(dev.pox.poxmap.core.PoxEvents.Event.of(dev.pox.poxmap.core.PoxEvents.WAYPOINT, w.name).source("poxmap")
			.at(w.dim, w.x, w.y, w.z));
	}

	/** the shared {@link dev.pox.poxmap.core.PoxWaypoints}: another mod makes a waypoint (not posted back as an event). */
	public static boolean addFromMod(String name, String dim, int x, int y, int z, int rgb) {
		if (!loaded()) return false;
		Waypoint w = new Waypoint();
		w.name = name == null || name.isBlank() ? "Waypoint" : name.substring(0, Math.min(40, name.length()));
		w.dim = dim == null ? "minecraft:overworld" : dim;
		w.x = x; w.y = y; w.z = z;
		w.color = rgb & 0xFFFFFF;
		list.add(w);
		save();
		return true;
	}

	/** 1.3.0: the waypoint the player is guided to (brighter, wider beam; distance and direction above the hotbar). */
	public static volatile Waypoint focus;

	public static void remove(Waypoint w) {
		if (focus == w) focus = null;
		list.remove(w);
		save();
	}

	/** Waypoints to show in a dimension (with the other dimension's ones converted, setting). */
	public static List<Shown> shown(String dim) {
		List<Shown> out = new ArrayList<>();
		boolean conv = Config.get().otherDimension;
		for (Waypoint w : list) {
			if (w.dim.equals(dim)) out.add(new Shown(w, w.x, w.y, w.z, false));
			else if (conv && dim.equals("minecraft:the_nether") && w.dim.equals("minecraft:overworld") && !w.death())
				out.add(new Shown(w, Math.floorDiv(w.x, 8), w.y, Math.floorDiv(w.z, 8), true));
			else if (conv && dim.equals("minecraft:overworld") && w.dim.equals("minecraft:the_nether") && !w.death())
				out.add(new Shown(w, w.x * 8, w.y, w.z * 8, true));
		}
		return out;
	}

	/** A death point where the player died (keeps the newest few). */
	public static void death(String dim, int x, int y, int z) {
		Waypoint w = new Waypoint();
		w.name = "Death " + java.time.LocalTime.now().withNano(0).withSecond(0);
		w.kind = "death";
		w.color = 0xFF5555;
		w.dim = dim;
		w.x = x; w.y = y; w.z = z;
		list.add(w);
		List<Waypoint> deaths = new ArrayList<>();
		for (Waypoint d : list) if (d.death()) deaths.add(d);
		deaths.sort((a, b) -> Long.compare(a.created, b.created));
		while (deaths.size() > Config.get().keepDeaths) list.remove(deaths.remove(0));
		save();
	}

	// ------------------------------------------------------------------ import from Xaero's Minimap

	/** Folders Xaero's Minimap may keep waypoints in (newer and older versions). */
	public static List<Path> xaeroRoots() {
		Path game = MinecraftClient.getInstance().runDirectory.toPath();
		List<Path> out = new ArrayList<>();
		for (Path base : new Path[] {game.resolve("xaero").resolve("minimap"), game.resolve("XaeroWaypoints")}) {
			if (!Files.isDirectory(base)) continue;
			try (DirectoryStream<Path> ds = Files.newDirectoryStream(base)) {
				for (Path p : ds) if (Files.isDirectory(p) && !p.getFileName().toString().equals("backup")) out.add(p);
			} catch (Exception ignored) {
			}
		}
		return out;
	}

	/** Xaero's folder for the current server (same naming as PoxMap's root), or null. */
	public static Path xaeroRootFor(String root) {
		for (Path p : xaeroRoots()) if (p.getFileName().toString().equalsIgnoreCase(root)) return p;
		return null;
	}

	/**
	 * Imports all waypoint sets of one Xaero server folder into the current world. Same name at the same place is not
	 * added twice. Returns the number of new waypoints.
	 */
	public static int importXaero(Path xaeroRoot) {
		int added = 0;
		try (DirectoryStream<Path> dims = Files.newDirectoryStream(xaeroRoot)) {
			for (Path d : dims) {
				String dn = d.getFileName().toString();
				if (!Files.isDirectory(d) || !dn.startsWith("dim%")) continue;
				String dim = xaeroDim(dn.substring(4));
				try (DirectoryStream<Path> files = Files.newDirectoryStream(d, "*.txt")) {
					for (Path f : files) added += importFile(f, dim);
				}
			}
		} catch (Exception e) {
			PoxMap.LOG.warn("[PoxMap] Xaero import failed: " + e);
		}
		if (added > 0) save();
		return added;
	}

	static String xaeroDim(String s) {
		return switch (s) {
			case "0" -> "minecraft:overworld";
			case "-1" -> "minecraft:the_nether";
			case "1" -> "minecraft:the_end";
			default -> s.contains("$") ? s.replaceFirst("\\$", ":").replace('%', '/') : "minecraft:" + s;
		};
	}

	private static int importFile(Path f, String dim) throws Exception {
		int added = 0;
		for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
			// waypoint:name:initials:x:y:z:color:disabled:type:set:rotate_on_tp:tp_yaw:visibility_type
			if (!line.startsWith("waypoint:")) continue;
			String[] p = line.split(":");
			if (p.length < 9) continue;
			try {
				Waypoint w = new Waypoint();
				w.name = p[1].replace("§§", ":");
				w.x = Integer.parseInt(p[3]);
				w.y = p[4].equals("~") ? 64 : Integer.parseInt(p[4]);
				w.z = Integer.parseInt(p[5]);
				int ci = Integer.parseInt(p[6]);
				w.color = COLORS[Math.max(0, Math.min(15, ci))];
				w.visible = !Boolean.parseBoolean(p[7]);
				w.kind = "1".equals(p[8]) ? "death" : "point";
				w.dim = dim;
				boolean dup = false;
				for (Waypoint o : list) if (o.dim.equals(w.dim) && o.x == w.x && o.z == w.z && o.name.equals(w.name)) { dup = true; break; }
				if (dup) continue;
				list.add(w);
				added++;
			} catch (NumberFormatException ignored) {
			}
		}
		return added;
	}
}
