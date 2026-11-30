package dev.pox.poxhotbar;

import dev.pox.poxhotbar.editor.EditorGuard;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.stream.Stream;

/**
 * PoxHud is the renamed PoxHotbar and took over PoxKeyAtlas' "Move HUD" editor. Its settings are copied once from the
 * old places; the old files stay where they are (as a backup):
 * <ul>
 *   <li>config/poxhotbar.properties -> config/poxhud.properties, config/poxhotbar/ (own symbol ...) -> config/poxhud/
 *       (first start of PoxHud),</li>
 *   <li>config/poxkeyatlas/hud.json -> config/poxhud/hud.json (first start where PoxHud's editor runs: until then an
 *       older PoxKeyAtlas keeps saving the positions there).</li>
 * </ul>
 */
final class Migration {
	private Migration() {}

	static void run() {
		Path cfg = FabricLoader.getInstance().getConfigDir();
		try {
			Path newProps = cfg.resolve("poxhud.properties"), oldProps = cfg.resolve("poxhotbar.properties");
			if (!Files.exists(newProps) && Files.isRegularFile(oldProps)) {
				Files.copy(oldProps, newProps);
				EditorGuard.LOG.info("PoxHud: settings taken over from PoxHotbar");
			}
			Path newDir = cfg.resolve("poxhud"), oldDir = cfg.resolve("poxhotbar");
			Path marker = newDir.resolve(".from-poxhotbar");
			if (Files.isDirectory(oldDir) && !Files.exists(marker)) {
				Files.createDirectories(newDir);
				try (Stream<Path> files = Files.walk(oldDir)) {
					for (Path f : (Iterable<Path>) files::iterator) {
						Path to = newDir.resolve(oldDir.relativize(f).toString());
						if (Files.isDirectory(f)) Files.createDirectories(to);
						else if (!Files.exists(to)) Files.copy(f, to, StandardCopyOption.COPY_ATTRIBUTES);
					}
				}
				Files.writeString(marker, "files of config/poxhotbar copied here once\n");
			}
			if (EditorGuard.ON) {
				Path newLayout = newDir.resolve("hud.json"), oldLayout = cfg.resolve("poxkeyatlas").resolve("hud.json");
				if (!Files.exists(newLayout) && Files.isRegularFile(oldLayout)) {
					Files.createDirectories(newDir);
					Files.copy(oldLayout, newLayout);
					EditorGuard.LOG.info("PoxHud: HUD layout taken over from PoxKeyAtlas");
				}
			}
		} catch (IOException e) {
			EditorGuard.LOG.warn("PoxHud: could not take over the old settings", e);
		}
	}
}
