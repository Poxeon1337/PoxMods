package dev.pox.poxbattle.engine;

import dev.pox.poxbattle.PoxBattle;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.Value;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The battle engine: Cobblemon's own Showdown, run in a private Graal JS context on one worker thread.
 * Showdown is not shipped with PoxBattle: it is unpacked once from the Cobblemon jar (data/cobblemon/showdown.zip)
 * into config/poxbattle/engine/&lt;cobblemon version&gt;. Graal itself also comes from Cobblemon.
 * Every call runs on the worker thread (a Graal context must only be used by one thread at a time).
 */
public final class Engine {
	private static final Engine INSTANCE = new Engine();
	public static Engine get() { return INSTANCE; }

	private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "PoxBattle engine");
		t.setDaemon(true);
		return t;
	});
	private Context ctx;
	private Value pb, ai;
	private volatile String status = "Not started";
	private volatile boolean ready;
	private CompletableFuture<Void> starting;

	private Engine() {}

	public boolean ready() { return ready; }
	public String status() { return status; }

	/** Starts the engine once (unpack Showdown, create the context, load the host scripts). */
	public synchronized CompletableFuture<Void> start() {
		if (starting != null) return starting;
		starting = CompletableFuture.runAsync(() -> {
			try {
				status = "Unpacking the battle engine...";
				Path dir = unpack();
				status = "Starting the battle engine...";
				ctx = Context.newBuilder("js")
					.allowIO(true)
					.allowExperimentalOptions(true)
					.allowHostAccess(HostAccess.NONE)
					.allowCreateThread(false)
					.allowNativeAccess(false)
					.allowCreateProcess(false)
					.option("engine.WarnInterpreterOnly", "false")
					.option("js.commonjs-require", "true")
					.option("js.commonjs-require-cwd", dir.toAbsolutePath().toString())
					.option("js.commonjs-core-modules-replacements", "buffer:buffer/,crypto:crypto-browserify,path:path-browserify")
					.build();
				ctx.eval("js", "globalThis.process = {cwd: function () { return ''; }, env: {}};");
				ctx.eval("js", resource("host.js"));
				ctx.eval("js", resource("ai.js"));
				pb = ctx.getBindings("js").getMember("PB");
				ai = ctx.getBindings("js").getMember("PBAI");
				ready = true;
				status = "Ready";
			} catch (Throwable t) {
				status = "Engine failed: " + t.getMessage();
				PoxBattle.LOG.error("PoxBattle engine failed to start", t);
				throw new RuntimeException(t);
			}
		}, worker);
		return starting;
	}

	/** Calls PB.&lt;fn&gt;(args...) on the worker thread; the result is a string. */
	public CompletableFuture<String> call(String fn, Object... args) {
		return start().thenApplyAsync(v -> callNow(fn, args), worker);
	}

	/** Calls PBAI.decide on the worker thread. */
	public CompletableFuture<String> decide(String battleId, String level, String viewJson, int budgetMs, String opponentName) {
		return start().thenApplyAsync(v -> ai.getMember("decide").execute(battleId, level, viewJson, budgetMs, opponentName).asString(), worker);
	}

	/** Calls a function of the AI script (PBAI) on the worker thread. */
	public CompletableFuture<String> aiCall(String fn, Object... args) {
		return start().thenApplyAsync(v -> {
			Value r = ai.getMember(fn).execute(args);
			return r.isNull() ? "" : r.isString() ? r.asString() : r.toString();
		}, worker);
	}

	/** Only from tasks already running on the worker thread. */
	String callNow(String fn, Object... args) {
		Value f = pb.getMember(fn);
		if (f == null || !f.canExecute()) throw new IllegalArgumentException("no engine function " + fn);
		Value r = f.execute(args);
		return r.isNull() ? "" : r.isString() ? r.asString() : r.toString();
	}

	/** Runs a task on the worker thread (for several calls in a row). */
	public <T> CompletableFuture<T> onWorker(java.util.function.Function<Engine, T> task) {
		return start().thenApplyAsync(v -> task.apply(this), worker);
	}

	public String now(String fn, Object... args) { return callNow(fn, args); }

	private static String resource(String name) throws IOException {
		try (InputStream in = Engine.class.getResourceAsStream("/assets/poxbattle/js/" + name)) {
			if (in == null) throw new IOException("missing " + name);
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	/** Unpacks Cobblemon's Showdown into config/poxbattle/engine/&lt;version&gt; (once per Cobblemon version). */
	private static Path unpack() throws IOException {
		Optional<ModContainer> cob = FabricLoader.getInstance().getModContainer("cobblemon");
		if (cob.isEmpty()) throw new IOException("Cobblemon is not installed");
		String version = cob.get().getMetadata().getVersion().getFriendlyString().replaceAll("[^A-Za-z0-9._+-]", "_");
		Path dir = PoxBattle.dir().resolve("engine").resolve(version);
		Path done = dir.resolve(".unpacked");
		if (Files.exists(done)) return dir;
		Optional<Path> zip = cob.get().findPath("data/cobblemon/showdown.zip");
		if (zip.isEmpty()) throw new IOException("Cobblemon has no Showdown bundle (data/cobblemon/showdown.zip)");
		Files.createDirectories(dir);
		try (ZipInputStream z = new ZipInputStream(Files.newInputStream(zip.get()))) {
			ZipEntry e;
			while ((e = z.getNextEntry()) != null) {
				Path out = dir.resolve(e.getName()).normalize();
				if (!out.startsWith(dir)) continue;
				if (e.isDirectory()) { Files.createDirectories(out); continue; }
				Files.createDirectories(out.getParent());
				Files.copy(z, out, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			}
		}
		Files.writeString(done, version);
		return dir;
	}
}
