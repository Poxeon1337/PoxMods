package dev.pox.inventory;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.WorldSavePath;

import java.nio.file.Path;

/** Identifies the current world (singleplayer save) or server, so locks and storage data stay separate. */
public final class WorldKey {
	private WorldKey() {}

	/** @return e.g. "sp_new_world" or "mp_play.example.net", or null when not in a world. */
	public static String current() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.world == null) return null;
		try {
			if (mc.isIntegratedServerRunning()) {
				IntegratedServer server = mc.getServer();
				if (server != null) {
					Path p = server.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize();
					Path name = p.getFileName();
					return "sp_" + clean(name == null ? "world" : name.toString());
				}
			}
			ServerInfo info = mc.getCurrentServerEntry();
			if (info != null && info.address != null) return "mp_" + clean(info.address);
		} catch (Exception e) {
			PoxInventoryClient.LOG.warn("[PoxInventory] world key: " + e);
		}
		return "mp_unknown";
	}

	public static String clean(String s) {
		StringBuilder b = new StringBuilder();
		for (char c : s.toLowerCase().toCharArray()) {
			b.append((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '.' || c == '-' ? c : '_');
		}
		String r = b.toString();
		if (r.length() > 80) r = r.substring(0, 80);
		return r.isEmpty() ? "world" : r;
	}
}
