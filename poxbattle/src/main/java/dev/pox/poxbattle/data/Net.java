package dev.pox.poxbattle.data;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.PoxBattle;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/** Downloads with a disk cache in config/poxbattle/cache. Offline mode only reads the cache. */
public final class Net {
	private static final HttpClient HTTP = HttpClient.newBuilder()
		.connectTimeout(Duration.ofSeconds(10))
		.followRedirects(HttpClient.Redirect.NORMAL)
		.build();

	private Net() {}

	public static Path cache(String name) {
		return PoxBattle.dir().resolve("cache").resolve(name);
	}

	/**
	 * The text of url, cached under name. A cached copy younger than maxAgeHours is used without asking the web;
	 * when the download fails, an older copy is used. Offline mode: cache only. Returns null when there is nothing.
	 */
	public static String get(String url, String name, double maxAgeHours) {
		Path f = cache(name);
		try {
			boolean have = Files.exists(f);
			if (have && (Config.get().offline || ageHours(f) < maxAgeHours)) return Files.readString(f);
			if (Config.get().offline) return null;
			String body = download(url);
			Files.createDirectories(f.getParent());
			Files.writeString(f, body);
			return body;
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: download of {} failed ({})", url, e.toString());
			try { return Files.exists(f) ? Files.readString(f) : null; } catch (IOException io) { return null; }
		}
	}

	private static final java.util.Set<String> REFRESHING = java.util.concurrent.ConcurrentHashMap.newKeySet();

	/**
	 * Like {@link #get}, but never waits for the network when a saved copy is there: the copy is returned at once and,
	 * when it is older than maxAgeHours, downloaded again in the background for the next time (onRefreshed runs after
	 * that download, may be null). Without a saved copy it downloads now.
	 */
	public static String cached(String url, String name, double maxAgeHours, Runnable onRefreshed) {
		Path f = cache(name);
		try {
			if (!Files.exists(f)) return get(url, name, maxAgeHours);
			String text = Files.readString(f);
			if (!Config.get().offline && ageHours(f) >= maxAgeHours && REFRESHING.add(name)) {
				Thread t = new Thread(() -> {
					try {
						String body = download(url);
						Files.writeString(f, body);
						if (onRefreshed != null) onRefreshed.run();
					} catch (Exception e) {
						PoxBattle.LOG.warn("PoxBattle: refresh of {} failed ({})", url, e.toString());
					} finally {
						REFRESHING.remove(name);
					}
				}, "PoxBattle refresh");
				t.setDaemon(true);
				t.setPriority(Thread.MIN_PRIORITY);
				t.start();
			}
			return text;
		} catch (Exception e) {
			return get(url, name, maxAgeHours);
		}
	}

	public static String download(String url) throws IOException, InterruptedException {
		HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
			.header("User-Agent", "PoxBattle (Minecraft mod)").GET().build();
		HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
		if (r.statusCode() / 100 != 2) throw new IOException("HTTP " + r.statusCode());
		return r.body();
	}

	public static double ageHours(Path f) throws IOException {
		return (System.currentTimeMillis() - Files.getLastModifiedTime(f).toMillis()) / 3_600_000.0;
	}

	public static String savedAt(String name) {
		try {
			Path f = cache(name);
			if (!Files.exists(f)) return null;
			return java.time.format.DateTimeFormatter.ofPattern("d MMM HH:mm").format(
				java.time.LocalDateTime.ofInstant(Files.getLastModifiedTime(f).toInstant(), java.time.ZoneId.systemDefault()));
		} catch (IOException e) { return null; }
	}
}
