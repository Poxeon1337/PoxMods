package dev.pox.poxhub;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Tiny program that PoxHub starts when Minecraft closes. It waits until the game has ended (Windows keeps the loaded
 * mod files locked), then moves the old jars of plan.txt into poxhub-updates/backup and the downloaded ones into the
 * mods folder. It never starts the game. Copied out of the PoxHub jar as one class file: only the JDK, no other
 * PoxHub classes, no inner classes or lambdas.
 *
 * Usage: java -cp &lt;dir&gt; dev.pox.poxhub.Swap &lt;game pid&gt; &lt;poxhub-updates folder&gt; &lt;mods folder&gt;
 */
public final class Swap {
	private Swap() {}

	private static Path dir;

	public static void main(String[] args) {
		if (args.length < 3) return;
		dir = Path.of(args[1]);
		Path mods = Path.of(args[2]);
		try {
			long pid = Long.parseLong(args[0]);
			java.util.Optional<ProcessHandle> game = ProcessHandle.of(pid);
			long until = System.currentTimeMillis() + 10 * 60_000L;
			while (game.isPresent() && game.get().isAlive() && System.currentTimeMillis() < until) Thread.sleep(500);
			Thread.sleep(500);
			Path plan = dir.resolve("plan.txt");
			if (!Files.isRegularFile(plan)) return;
			List<String> lines = Files.readAllLines(plan, StandardCharsets.UTF_8);
			Path backup = dir.resolve("backup");
			Files.createDirectories(backup);
			for (String l : lines) {
				String[] p = l.split("\t");
				if (p.length != 2) continue;
				Path fresh = dir.resolve(p[1]);
				if (!Files.isRegularFile(fresh)) continue;
				if (!p[0].equals("-")) {
					Path old = Path.of(p[0]);
					if (Files.isRegularFile(old) && !move(old, backup.resolve(old.getFileName()))) {
						log("Could not move " + old + " (still in use?)");
						continue;
					}
				}
				if (move(fresh, mods.resolve(p[1]))) log("Updated: " + p[1]);
			}
			Files.deleteIfExists(plan);
		} catch (Exception e) {
			log("Failed: " + e);
		}
	}

	private static boolean move(Path from, Path to) {
		for (int i = 0; i < 40; i++) {
			try {
				Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
				return true;
			} catch (IOException e) {
				try {
					Thread.sleep(500);
				} catch (InterruptedException ex) {
					return false;
				}
			}
		}
		return false;
	}

	private static void log(String s) {
		try {
			Files.writeString(dir.resolve("log.txt"), LocalDateTime.now().withNano(0) + "  " + s + System.lineSeparator(),
				StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		} catch (IOException ignored) {
		}
	}
}
