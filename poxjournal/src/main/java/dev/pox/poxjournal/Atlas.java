package dev.pox.poxjournal;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import pox.core.api.PoxClippings;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The atlas: pieces the player cut out of a map mod's map (PoxCore {@link PoxClippings}) and glued into the journal,
 * each with the places marked on it. The pictures lie in config/poxjournal/atlas/&lt;world&gt;/&lt;id&gt;.png.
 */
public final class Atlas {
	private Atlas() {}

	/** A place marked on a piece. */
	public static final class Mark {
		public String label = "";
		public int x, y, z, rgb;
	}

	/** One glued-in piece. */
	public static final class Piece {
		public long id;
		public long time;
		public String dim = "";
		/** Block area (x0/z0 top left on the picture, north up). */
		public int x0, z0, x1, z1;
		/** Picture size in pixels. */
		public int w, h;
		public String file = "";
		/** The player's caption ("" = the land's name). */
		public String caption = "";
		public List<Mark> marks = new ArrayList<>();
		/** Turned a little when glued (degrees). */
		public float tilt;

		public void fix() {
			if (dim == null) dim = "";
			if (file == null) file = "";
			if (caption == null) caption = "";
			if (marks == null) marks = new ArrayList<>();
		}

		public String title() {
			if (!caption.isEmpty()) return caption;
			int cx = (x0 + x1) / 2, cz = (z0 + z1) / 2;
			return "Around " + cx + ", " + cz;
		}

		public int blocksWide() {
			return Math.abs(x1 - x0);
		}
	}

	static Path folder() {
		String k = Store.key() == null ? "none" : Store.key();
		return FabricLoader.getInstance().getConfigDir().resolve("poxjournal").resolve("atlas").resolve(k);
	}

	/** The piece just glued in (the book shows it being stuck in), null when none. */
	public static Piece justGlued;

	public static void register() {
		PoxClippings.receiver(PoxJournal.MOD_ID, "the journal", Atlas::take);
	}

	/** A piece arrives: kept as a file and an entry, then the book opens at it. */
	static boolean take(PoxClippings.Clipping c) {
		if (!Store.loaded() || Store.readingOther() || c == null || c.png() == null) return false;
		Store.Data d = Store.data();
		Piece p = new Piece();
		p.id = d.nextId++;
		p.time = System.currentTimeMillis();
		p.dim = c.dimension() == null ? "" : c.dimension();
		p.x0 = c.x0();
		p.z0 = c.z0();
		p.x1 = c.x1();
		p.z1 = c.z1();
		p.file = p.id + ".png";
		p.tilt = (float) ((Math.random() - 0.5) * 4);
		if (c.title() != null && !c.title().isBlank()) p.caption = c.title();
		try (InputStream in = new ByteArrayInputStream(c.png()); NativeImage img = NativeImage.read(in)) {
			p.w = img.getWidth();
			p.h = img.getHeight();
		} catch (Exception e) {
			return false;
		}
		try {
			Files.createDirectories(folder());
			Files.write(folder().resolve(p.file), c.png());
		} catch (Exception e) {
			PoxJournal.LOG.warn("PoxJournal: could not keep the map piece", e);
			return false;
		}
		if (c.marks() != null) for (PoxClippings.Mark m : c.marks()) {
			if (p.marks.size() >= 12) break;
			// the same name at (nearly) the same place only once
			boolean twice = false;
			for (Mark k : p.marks) twice |= k.label.equals(m.label()) && Math.abs(k.x - m.x()) < 6 && Math.abs(k.z - m.z()) < 6;
			if (twice) continue;
			Mark k = new Mark();
			k.label = m.label() == null ? "" : m.label();
			k.x = m.x();
			k.y = m.y();
			k.z = m.z();
			k.rgb = m.rgb();
			p.marks.add(k);
		}
		d.atlas.add(p);
		Entry e = new Entry();
		e.kind = Kind.PLACE.name();
		e.title = "Map piece glued in: " + p.title();
		e.detail = "Atlas · " + p.blocksWide() + " blocks wide";
		e.dim = p.dim;
		e.x = (p.x0 + p.x1) / 2;
		e.z = (p.z0 + p.z1) / 2;
		e.y = 64;
		Store.add(e);
		Store.changed();
		justGlued = p;
		MinecraftClient.getInstance().setScreen(new dev.pox.poxjournal.book.BookScreen(null, false));
		return true;
	}

	public static void remove(Piece p) {
		if (!Store.loaded()) return;
		Store.data().atlas.remove(p);
		try {
			Files.deleteIfExists(folder().resolve(p.file));
		} catch (Exception ignored) {
		}
		Identifier id = TEX.remove(p.file);
		if (id != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
		Store.changed();
	}

	private static final Map<String, Identifier> TEX = new HashMap<>();
	private static int seq;

	/** The picture of a piece (loaded once), null when it is gone. */
	public static Identifier texture(Piece p) {
		Identifier id = TEX.get(p.file);
		if (id != null || TEX.containsKey(p.file)) return id;
		try (InputStream in = Files.newInputStream(folder().resolve(p.file))) {
			NativeImage img = NativeImage.read(in);
			NativeImageBackedTexture t = new NativeImageBackedTexture(img);
			id = Identifier.of("poxjournal", "atlas/" + (++seq));
			MinecraftClient.getInstance().getTextureManager().registerTexture(id, t);
			t.setFilter(true, false);
		} catch (Exception e) {
			id = null;
		}
		TEX.put(p.file, id);
		return id;
	}

	/** Frees the pictures (book closed or world left). */
	public static void free() {
		for (Identifier id : TEX.values()) if (id != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
		TEX.clear();
	}
}
