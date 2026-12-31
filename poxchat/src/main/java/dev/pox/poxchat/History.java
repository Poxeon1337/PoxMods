package dev.pox.poxchat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.text.Text;
import dev.pox.poxchat.core.PoxFiles;

import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Chat history that survives restarts, one folder per server: config/poxchat/history/&lt;server&gt;/&lt;day&gt;.jsonl
 * (time, plain text, the line with colours as JSON). Days older than the setting (max 30) are deleted.
 * Written by a background thread, so the game never waits for the disk.
 */
public final class History {
	private History() {}

	/** One stored line. */
	public static final class Entry {
		public final long time;
		public final String plain;
		public final String json;
		public final boolean hidden;
		private Text text;

		Entry(long time, String plain, String json, boolean hidden) {
			this.time = time;
			this.plain = plain;
			this.json = json;
			this.hidden = hidden;
		}

		/** The line with its colours and fonts (plain text if it cannot be read). */
		public Text text() {
			if (text == null) {
				try {
					text = json == null ? null : Text.Serialization.fromJson(json, registries());
				} catch (Exception e) {
					text = null;
				}
				if (text == null) text = Text.literal(plain);
			}
			return text;
		}
	}

	private record Pending(String server, long time, String plain, String json, boolean hidden) {}

	private static final LinkedBlockingQueue<Pending> queue = new LinkedBlockingQueue<>();
	private static volatile String server = "unknown";
	private static Thread writer;

	public static Path root() {
		return Config.dir().resolve("history");
	}

	/** Folder name for the server the player is on. */
	public static String currentServer() {
		return server;
	}

	public static void joined() {
		MinecraftClient mc = MinecraftClient.getInstance();
		ServerInfo info = mc.getCurrentServerEntry();
		String key;
		String label;
		if (mc.isInSingleplayer()) {
			key = "singleplayer";
			label = "Singleplayer";
		} else if (info != null) {
			key = info.address == null ? "server" : info.address;
			label = info.name == null || info.name.isBlank() ? key : info.name + " (" + key + ")";
		} else {
			key = "server";
			label = "Server";
		}
		key = key.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "_");
		if (key.isBlank()) key = "server";
		server = key;
		String lbl = label;
		String k = key;
		queue.add(new Pending(k, -1, lbl, null, false)); // writes the label file
	}

	private static RegistryWrapper.WrapperLookup registries() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.getNetworkHandler() != null) return mc.getNetworkHandler().getRegistryManager();
		return DynamicRegistryManager.of(Registries.REGISTRIES);
	}

	/** Called on the main thread for every chat line. */
	public static void add(Text text, String plain, boolean hidden) {
		String json = null;
		try {
			json = Text.Serialization.toJsonString(text, registries());
		} catch (Exception ignored) {
		}
		queue.add(new Pending(server, System.currentTimeMillis(), plain, json, hidden));
		start();
	}

	private static synchronized void start() {
		if (writer != null) return;
		writer = new Thread(History::writeLoop, "PoxChat history");
		writer.setDaemon(true);
		writer.start();
	}

	private static void writeLoop() {
		cleanUp();
		long lastClean = System.currentTimeMillis();
		List<Pending> batch = new ArrayList<>();
		while (true) {
			try {
				batch.add(queue.take());
				queue.drainTo(batch, 500);
				write(batch);
				batch.clear();
				if (System.currentTimeMillis() - lastClean > 3_600_000L) {
					cleanUp();
					lastClean = System.currentTimeMillis();
				}
			} catch (InterruptedException e) {
				return;
			} catch (Exception e) {
				PoxChat.LOG.warn("Could not write the chat history: " + e);
				batch.clear();
			}
		}
	}

	private static void write(List<Pending> batch) throws Exception {
		Path openFile = null;
		BufferedWriter out = null;
		try {
			for (Pending p : batch) {
				Path dir = root().resolve(p.server);
				Files.createDirectories(dir);
				if (p.time < 0) {
					Files.writeString(dir.resolve("server.txt"), p.plain, StandardCharsets.UTF_8);
					continue;
				}
				Path f = dir.resolve(day(p.time) + ".jsonl");
				if (!f.equals(openFile)) {
					if (out != null) out.close();
					out = Files.newBufferedWriter(f, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
					openFile = f;
				}
				JsonObject o = new JsonObject();
				o.addProperty("t", p.time);
				o.addProperty("s", p.plain);
				if (p.json != null) o.addProperty("j", p.json);
				if (p.hidden) o.addProperty("h", true);
				out.write(o.toString());
				out.write('\n');
			}
		} finally {
			if (out != null) out.close();
		}
	}

	private static String day(long time) {
		return LocalDate.ofInstant(Instant.ofEpochMilli(time), ZoneId.systemDefault()).toString();
	}

	/** Deletes days older than the setting (also from a modpack's copy of config/, else they are back at the next start). */
	public static void cleanUp() {
		LocalDate oldest = LocalDate.now().minusDays(Config.get().historyDays - 1L);
		for (Path dir : servers()) {
			try (Stream<Path> files = Files.list(dir)) {
				for (Path f : files.toList()) {
					LocalDate d = dateOf(f);
					if (d != null && d.isBefore(oldest)) PoxFiles.delete(f);
				}
			} catch (Exception ignored) {
			}
		}
	}

	private static LocalDate dateOf(Path f) {
		String n = f.getFileName().toString();
		if (!n.endsWith(".jsonl")) return null;
		try {
			return LocalDate.parse(n.substring(0, n.length() - 6));
		} catch (Exception e) {
			return null;
		}
	}

	/** Server folders that have a history, the current server first. */
	public static List<Path> servers() {
		List<Path> out = new ArrayList<>();
		try (Stream<Path> s = Files.list(root())) {
			s.filter(Files::isDirectory).forEach(out::add);
		} catch (Exception ignored) {
		}
		out.sort(Comparator.comparing((Path p) -> !p.getFileName().toString().equals(server)).thenComparing(Path::toString));
		return out;
	}

	/** Name shown for a server folder. */
	public static String label(Path dir) {
		try {
			return Files.readString(dir.resolve("server.txt"), StandardCharsets.UTF_8).strip();
		} catch (Exception e) {
			return dir.getFileName().toString();
		}
	}

	/**
	 * Lines of one server that pass the filter, newest first, at most {@code limit}. Runs on a background thread.
	 * @param cancelled checked between days, so a new search can stop an old one
	 */
	public static List<Entry> search(Path dir, Predicate<Entry> filter, int limit, java.util.function.BooleanSupplier cancelled) {
		List<Entry> out = new ArrayList<>();
		List<Path> days = new ArrayList<>();
		try (Stream<Path> s = Files.list(dir)) {
			s.filter(p -> dateOf(p) != null).forEach(days::add);
		} catch (Exception e) {
			return out;
		}
		days.sort(Comparator.comparing(History::dateOf).reversed());
		for (Path day : days) {
			if (cancelled.getAsBoolean()) break;
			List<Entry> list = new ArrayList<>();
			try {
				for (String raw : Files.readAllLines(day, StandardCharsets.UTF_8)) {
					if (raw.isBlank()) continue;
					try {
						JsonObject o = JsonParser.parseString(raw).getAsJsonObject();
						Entry e = new Entry(o.get("t").getAsLong(), o.get("s").getAsString(),
							o.has("j") ? o.get("j").getAsString() : null, o.has("h") && o.get("h").getAsBoolean());
						if (filter.test(e)) list.add(e);
					} catch (Exception ignored) {
					}
				}
			} catch (Exception ignored) {
			}
			for (int i = list.size() - 1; i >= 0 && out.size() < limit; i--) out.add(list.get(i));
			if (out.size() >= limit) break;
		}
		return out;
	}

	/** Deletes the history of one server (or all with null). */
	public static void delete(Path dir) {
		List<Path> dirs = dir == null ? servers() : List.of(dir);
		for (Path d : dirs) {
			try (Stream<Path> s = Files.walk(d)) {
				for (Path p : s.sorted(Comparator.reverseOrder()).toList()) PoxFiles.delete(p);
			} catch (Exception ignored) {
			}
		}
	}
}
