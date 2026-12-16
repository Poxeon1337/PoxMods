package dev.pox.poxmon.gts;

import net.minecraft.client.texture.NativeImage;
import org.w3c.dom.Node;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.ImageInputStream;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Reads an animated GIF into whole frames (offsets and disposal applied), shrunk to stay light. */
final class GifReader {
	private GifReader() {}

	static final long MAX_BYTES = 200L * 1024 * 1024;
	static final int MAX_FRAMES = 600, MAX_SIDE = 1920;

	static Backgrounds.Gif read(String name, Path file) throws Exception {
		try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
			ImageReader r = ImageIO.getImageReadersByFormatName("gif").next();
			r.setInput(in, false);
			int n = Math.min(MAX_FRAMES, r.getNumImages(true));
			if (n <= 0) throw new IllegalStateException("no frames");
			int cw = 0, ch = 0;
			Node screen = child(r.getStreamMetadata() == null ? null : r.getStreamMetadata().getAsTree("javax_imageio_gif_stream_1.0"), "LogicalScreenDescriptor");
			if (screen != null) {
				cw = num(screen, "logicalScreenWidth", 0);
				ch = num(screen, "logicalScreenHeight", 0);
			}
			if (cw <= 0 || ch <= 0) {
				cw = r.getWidth(0);
				ch = r.getHeight(0);
			}
			// shrink so all frames fit the memory budget (4 bytes a pixel) and no side is over MAX_SIDE
			double scale = Math.min(1, MAX_SIDE / (double) Math.max(cw, ch));
			double bytes = 4.0 * cw * ch * n * scale * scale;
			if (bytes > MAX_BYTES) scale *= Math.sqrt(MAX_BYTES / bytes);
			int ow = Math.max(1, (int) Math.round(cw * scale)), oh = Math.max(1, (int) Math.round(ch * scale));

			BufferedImage canvas = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_ARGB);
			Graphics2D cg = canvas.createGraphics();
			List<NativeImage> frames = new ArrayList<>();
			int[] ends = new int[n];
			int time = 0;
			try {
				for (int i = 0; i < n; i++) {
					BufferedImage img = r.read(i);
					IIOMetadata md = r.getImageMetadata(i);
					Node root = md.getAsTree("javax_imageio_gif_image_1.0");
					Node desc = child(root, "ImageDescriptor");
					Node ctl = child(root, "GraphicControlExtension");
					int x = desc == null ? 0 : num(desc, "imageLeftPosition", 0), y = desc == null ? 0 : num(desc, "imageTopPosition", 0);
					int delay = ctl == null ? 10 : num(ctl, "delayTime", 10);
					String disposal = ctl == null ? "none" : attr(ctl, "disposalMethod", "none");
					BufferedImage before = "restoreToPrevious".equals(disposal) ? copy(canvas) : null;
					cg.setComposite(AlphaComposite.SrcOver);
					cg.drawImage(img, x, y, null);
					frames.add(toNative(canvas, ow, oh));
					// like browsers: tiny delays count as 100 ms
					time += (delay < 2 ? 10 : delay) * 10;
					ends[i] = time;
					if ("restoreToBackgroundColor".equals(disposal)) {
						cg.setComposite(AlphaComposite.Clear);
						cg.fillRect(x, y, img.getWidth(), img.getHeight());
					} else if (before != null) {
						cg.setComposite(AlphaComposite.Src);
						cg.drawImage(before, 0, 0, null);
					}
				}
			} catch (Exception e) {
				for (NativeImage f : frames) f.close();
				throw e;
			} finally {
				cg.dispose();
				r.dispose();
			}
			return new Backgrounds.Gif(name, frames, ends);
		}
	}

	static BufferedImage copy(BufferedImage b) {
		BufferedImage c = new BufferedImage(b.getWidth(), b.getHeight(), BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = c.createGraphics();
		g.setComposite(AlphaComposite.Src);
		g.drawImage(b, 0, 0, null);
		g.dispose();
		return c;
	}

	static NativeImage toNative(BufferedImage canvas, int w, int h) {
		BufferedImage src = canvas;
		if (w != canvas.getWidth() || h != canvas.getHeight()) {
			src = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = src.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.setComposite(AlphaComposite.Src);
			g.drawImage(canvas, 0, 0, w, h, null);
			g.dispose();
		}
		int[] px = src.getRGB(0, 0, w, h, null, 0, w);
		NativeImage out = new NativeImage(w, h, false);
		for (int y = 0; y < h; y++)
			for (int x = 0; x < w; x++) {
				int c = px[y * w + x]; // ARGB -> ABGR
				out.setColor(x, y, (c & 0xFF00FF00) | (c & 0xFF) << 16 | (c >> 16) & 0xFF);
			}
		return out;
	}

	static Node child(Node n, String name) {
		if (n == null) return null;
		for (Node c = n.getFirstChild(); c != null; c = c.getNextSibling()) if (name.equals(c.getNodeName())) return c;
		return null;
	}

	static String attr(Node n, String a, String def) {
		Node v = n.getAttributes() == null ? null : n.getAttributes().getNamedItem(a);
		return v == null ? def : v.getNodeValue();
	}

	static int num(Node n, String a, int def) {
		try {
			return Integer.parseInt(attr(n, a, String.valueOf(def)));
		} catch (Exception e) {
			return def;
		}
	}
}
