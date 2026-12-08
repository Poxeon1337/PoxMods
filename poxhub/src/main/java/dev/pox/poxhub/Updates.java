package dev.pox.poxhub;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Looks at the newest release of the public Pox mods repository (no key needed, it is public) and downloads newer jars
 * on request. Nothing is replaced while the game runs: the jars wait in poxhub-updates/ and {@link Swap} puts them into
 * the mods folder after Minecraft has closed. The player restarts the game himself.
 */
public final class Updates {
	private Updates() {}

	public enum State { IDLE, CHECKING, DONE, FAILED }

	/** A newer version of an installed mod. */
	public static final class Update {
		public final PoxMods.Mod mod;
		public final String version, url, file;
		public volatile boolean downloaded;

		Update(PoxMods.Mod mod, String version, String url, String file) {
			this.mod = mod;
			this.version = version;
			this.url = url;
			this.file = file;
		}
	}

	private static final Pattern JAR = Pattern.compile("(Pox[A-Za-z0-9]+)-([0-9][0-9.]*)\\+([0-9.]+)-fabric\\.jar");
	private static final HttpClient HTTP = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
		.connectTimeout(Duration.ofSeconds(10)).build();

	public static volatile State state = State.IDLE;
	public static volatile String message = "";
	public static volatile String release = "";
	private static volatile Map<String, Update> updates = Map.of();
	public static volatile boolean downloading;

	public static Path dir() {
		return FabricLoader.getInstance().getGameDir().resolve("poxhub-updates");
	}

	/** Newer versions, by mod id. */
	public static Update of(String modId) {
		return updates.get(modId);
	}

	public static List<Update> open() {
		List<Update> l = new ArrayList<>();
		for (Update u : updates.values()) if (!u.downloaded) l.add(u);
		return l;
	}

	public static boolean anyDownloaded() {
		for (Update u : updates.values()) if (u.downloaded) return true;
		return Files.isRegularFile(dir().resolve("plan.txt"));
	}

	public static void check() {
		if (state == State.CHECKING) return;
		state = State.CHECKING;
		message = "Checking for updates...";
		CompletableFuture.runAsync(() -> {
			try {
				JsonObject rel = JsonParser.parseString(get("https://api.github.com/repos/" + PoxMods.REPO + "/releases/latest")).getAsJsonObject();
				release = rel.has("tag_name") ? rel.get("tag_name").getAsString() : "";
				String mc = FabricLoader.getInstance().getModContainer("minecraft").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("");
				Map<String, PoxMods.Mod> byName = new LinkedHashMap<>();
				for (PoxMods.Mod m : PoxMods.all()) byName.put(m.name.toLowerCase(Locale.ROOT), m);
				Map<String, Update> found = new LinkedHashMap<>();
				JsonArray assets = rel.getAsJsonArray("assets");
				for (JsonElement el : assets) {
					JsonObject a = el.getAsJsonObject();
					Matcher m = JAR.matcher(a.get("name").getAsString());
					if (!m.matches() || !m.group(3).equals(mc)) continue;
					PoxMods.Mod mod = byName.get(m.group(1).toLowerCase(Locale.ROOT));
					if (mod == null || PoxMods.compare(m.group(2), mod.version) <= 0) continue;
					Update old = updates.get(mod.id);
					Update u = new Update(mod, m.group(2), a.get("browser_download_url").getAsString(), a.get("name").getAsString());
					u.downloaded = old != null && old.downloaded && old.version.equals(u.version)
						|| Files.isRegularFile(dir().resolve(u.file));
					found.put(mod.id, u);
				}
				updates = found;
				int n = open().size();
				message = n == 0 ? (anyDownloaded() ? "Restart Minecraft to use the downloaded updates." : "All Pox mods are up to date.")
					: n == 1 ? "1 update available." : n + " updates available.";
				state = State.DONE;
			} catch (Exception e) {
				message = "Could not reach GitHub: " + e.getClass().getSimpleName();
				state = State.FAILED;
				PoxHub.LOG.warn("PoxHub: update check failed: " + e);
			}
		});
	}

	/** Downloads the given updates one after another; done() runs on the game thread with the number downloaded. */
	public static void download(List<Update> list, java.util.function.IntConsumer done) {
		if (downloading || list.isEmpty()) return;
		downloading = true;
		CompletableFuture.runAsync(() -> {
			int ok = 0;
			for (Update u : list) {
				if (u.downloaded) continue;
				message = "Downloading " + u.mod.name + " " + u.version + "...";
				try {
					Files.createDirectories(dir());
					Path part = dir().resolve(u.file + ".part");
					HttpRequest req = HttpRequest.newBuilder(URI.create(u.url)).timeout(Duration.ofMinutes(2))
						.header("User-Agent", "PoxHub").GET().build();
					HttpResponse<InputStream> r = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
					if (r.statusCode() != 200) throw new java.io.IOException("HTTP " + r.statusCode());
					try (InputStream in = r.body()) {
						Files.copy(in, part, StandardCopyOption.REPLACE_EXISTING);
					}
					if (!isJar(part)) throw new java.io.IOException("not a mod file");
					Files.move(part, dir().resolve(u.file), StandardCopyOption.REPLACE_EXISTING);
					plan(u);
					u.downloaded = true;
					ok++;
				} catch (Exception e) {
					PoxHub.LOG.warn("PoxHub: download of " + u.file + " failed: " + e);
					message = "Download of " + u.mod.name + " failed.";
				}
			}
			int n = ok;
			downloading = false;
			if (n > 0) message = "Restart Minecraft to use the downloaded updates.";
			net.minecraft.client.MinecraftClient.getInstance().execute(() -> done.accept(n));
		});
	}

	private static boolean isJar(Path p) {
		try (InputStream in = Files.newInputStream(p)) {
			byte[] b = in.readNBytes(2);
			return b.length == 2 && b[0] == 'P' && b[1] == 'K';
		} catch (Exception e) {
			return false;
		}
	}

	/** plan.txt: one line per mod "old jar <TAB> new jar file name" (a mod downloaded twice keeps one line). */
	private static synchronized void plan(Update u) throws java.io.IOException {
		Path plan = dir().resolve("plan.txt");
		List<String> lines = new ArrayList<>();
		if (Files.isRegularFile(plan)) {
			for (String l : Files.readAllLines(plan, StandardCharsets.UTF_8)) {
				String[] p = l.split("\t");
				if (p.length == 2 && u.mod.jar != null && p[0].equals(u.mod.jar.toString())) {
					if (!p[1].equals(u.file)) Files.deleteIfExists(dir().resolve(p[1]));
					continue;
				}
				lines.add(l);
			}
		}
		lines.add((u.mod.jar == null ? "-" : u.mod.jar.toString()) + "\t" + u.file);
		Files.write(plan, lines, StandardCharsets.UTF_8);
	}

	private static String get(String url) throws Exception {
		HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20))
			.header("Accept", "application/vnd.github+json").header("User-Agent", "PoxHub").GET().build();
		HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
		if (r.statusCode() == 403 || r.statusCode() == 429) throw new java.io.IOException("too many checks, try again later");
		if (r.statusCode() != 200) throw new java.io.IOException("HTTP " + r.statusCode());
		return r.body();
	}

	/**
	 * When Minecraft closes: start the small {@link Swap} program (same Java, a copy of its single class file) that
	 * waits until the game has ended and then swaps the jars. Nothing is restarted.
	 */
	public static void onGameClosing() {
		Path plan = dir().resolve("plan.txt");
		if (!Files.isRegularFile(plan)) return;
		try {
			Path cls = dir().resolve("helper/dev/pox/poxhub/Swap.class");
			Files.createDirectories(cls.getParent());
			try (InputStream in = Updates.class.getResourceAsStream("/dev/pox/poxhub/Swap.class")) {
				Files.copy(in, cls, StandardCopyOption.REPLACE_EXISTING);
			}
			String java = ProcessHandle.current().info().command().orElse("java");
			Path mods = FabricLoader.getInstance().getGameDir().resolve("mods");
			new ProcessBuilder(java, "-cp", dir().resolve("helper").toString(), "dev.pox.poxhub.Swap",
				"" + ProcessHandle.current().pid(), dir().toString(), mods.toString())
				.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
		} catch (Exception e) {
			PoxHub.LOG.warn("PoxHub: could not start the update helper: " + e);
		}
	}

	/** At start: a plan that was already carried out (or whose jars are gone) is cleared. */
	public static void tidyAtStart() {
		Path plan = dir().resolve("plan.txt");
		if (!Files.isRegularFile(plan)) return;
		try {
			List<String> keep = new ArrayList<>();
			for (String l : Files.readAllLines(plan, StandardCharsets.UTF_8)) {
				String[] p = l.split("\t");
				if (p.length != 2 || !Files.isRegularFile(dir().resolve(p[1]))) continue;
				keep.add(l);
			}
			if (keep.isEmpty()) Files.deleteIfExists(plan);
			else Files.write(plan, keep, StandardCharsets.UTF_8);
		} catch (Exception ignored) {
		}
	}
}
