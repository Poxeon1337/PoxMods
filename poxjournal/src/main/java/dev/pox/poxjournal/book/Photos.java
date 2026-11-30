package dev.pox.poxjournal.book;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Small copies of the screenshots glued into the book. Read and made small on a worker thread, uploaded on the
 * client thread; freed when the book closes.
 */
public final class Photos {
	private Photos() {}

	private static final Map<String, Identifier> READY = new HashMap<>();
	private static final Set<String> LOADING = new HashSet<>();
	private static int seq;

	/** The picture for a file in the screenshots folder, null while it loads or when it is gone. */
	public static Identifier get(String file) {
		if (file == null || file.contains("/") || file.contains("\\") || file.contains("..")) return null;
		Identifier id = READY.get(file);
		if (id != null || LOADING.contains(file)) return id;
		LOADING.add(file);
		MinecraftClient mc = MinecraftClient.getInstance();
		File f = new File(new File(mc.runDirectory, "screenshots"), file);
		Util.getIoWorkerExecutor().execute(() -> {
			NativeImage small = null;
			try (InputStream in = Files.newInputStream(f.toPath()); NativeImage img = NativeImage.read(in)) {
				int w = 256, h = Math.max(1, img.getHeight() * 256 / Math.max(1, img.getWidth()));
				small = new NativeImage(w, h, false);
				img.resizeSubRectTo(0, 0, img.getWidth(), img.getHeight(), small);
			} catch (Exception e) {
				// gone or not readable: stays without picture
			}
			NativeImage done = small;
			mc.execute(() -> {
				if (done == null) return;
				Identifier tid = Identifier.of("poxjournal", "photo/" + (++seq));
				mc.getTextureManager().registerTexture(tid, new NativeImageBackedTexture(done));
				READY.put(file, tid);
			});
		});
		return null;
	}

	private static final Map<String, Float> ASPECT = new HashMap<>();

	/**
	 * Width / height of a screenshot (read from the PNG header, cheap and only once), so it is glued in unstretched -
	 * an ultrawide screen gives a wider, lower picture. 16:9 if it cannot be read.
	 */
	public static float aspect(String file) {
		if (file == null || file.contains("/") || file.contains("\\") || file.contains("..")) return 16 / 9f;
		Float a = ASPECT.get(file);
		if (a != null) return a;
		float r = 16 / 9f;
		File f = new File(new File(MinecraftClient.getInstance().runDirectory, "screenshots"), file);
		try (InputStream in = Files.newInputStream(f.toPath())) {
			byte[] b = in.readNBytes(24);
			if (b.length == 24 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
				int w = ((b[16] & 255) << 24) | ((b[17] & 255) << 16) | ((b[18] & 255) << 8) | (b[19] & 255);
				int h = ((b[20] & 255) << 24) | ((b[21] & 255) << 16) | ((b[22] & 255) << 8) | (b[23] & 255);
				if (w > 0 && h > 0) r = Math.max(0.5f, Math.min(5f, w / (float) h));
			}
		} catch (Exception ignored) {
			// gone: 16:9
		}
		ASPECT.put(file, r);
		return r;
	}

	public static void freeAll() {
		MinecraftClient mc = MinecraftClient.getInstance();
		for (Identifier id : READY.values()) mc.getTextureManager().destroyTexture(id);
		READY.clear();
		LOADING.clear();
	}
}
