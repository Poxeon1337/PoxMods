package dev.pox.poxmap.data;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** 32 x 32 chunks of one map, one file r.&lt;x&gt;.&lt;z&gt;.pxm (gzip). Access is synchronized on the region. */
public final class Region {
	private static final int MAGIC_1 = 0x50584D31; // "PXM1" (1.0.0)
	private static final int MAGIC_2 = 0x50584D32; // "PXM2" (1.1.0): with the underside of every column
	private static final int MAGIC_3 = 0x50584D33; // "PXM3" (1.3.1): the underside's block and colour too
	private static final int MAGIC_4 = 0x50584D34; // "PXM4" (1.4.0): second layer (roofs, bridges, ships over islands)
	private static final int MAGIC_5 = 0x50584D35; // "PXM5" (1.5.0): block entities (chests, beds, signs ...)
	private static final int MAGIC_6 = 0x50584D36; // "PXM6" (1.6.0): the block under the top block
	private static final int MAGIC_7 = 0x50584D37; // "PXM7" (1.6.1): and the block under that
	private static final int MAGIC = 0x50584D38;   // "PXM8" (1.12.0): building details (blocks with their full state)

	public final int rx, rz;
	final MapChunk[] chunks = new MapChunk[1024];
	/** Grows with every change (the save and the meshes compare it). */
	public volatile int version;
	int savedVersion;
	long lastUse = System.nanoTime();

	Region(int rx, int rz) {
		this.rx = rx;
		this.rz = rz;
	}

	public synchronized MapChunk get(int lcx, int lcz) {
		return chunks[(lcz << 5) | lcx];
	}

	synchronized MapChunk getOrCreate(int lcx, int lcz) {
		int i = (lcz << 5) | lcx;
		if (chunks[i] == null) chunks[i] = new MapChunk();
		return chunks[i];
	}

	public synchronized int chunkCount() {
		int n = 0;
		for (MapChunk c : chunks) if (c != null) n++;
		return n;
	}

	synchronized int bytes() {
		int b = 4200;
		for (MapChunk c : chunks) if (c != null) b += c.bytes();
		return b;
	}

	boolean dirty() {
		return version != savedVersion;
	}

	/** Copies the chunks under the lock (fast); {@link #pack} compresses the copy on the disk thread. */
	synchronized MapChunk[] snapshot() {
		MapChunk[] copy = new MapChunk[1024];
		for (int i = 0; i < 1024; i++) if (chunks[i] != null) copy[i] = chunks[i].copy();
		savedVersion = version;
		return copy;
	}

	static int count(MapChunk[] chunks) {
		int n = 0;
		for (MapChunk c : chunks) if (c != null) n++;
		return n;
	}

	static byte[] pack(MapChunk[] chunks) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream(64 * 1024);
		try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes, 1 << 16))) {
			out.writeInt(MAGIC);
			out.writeShort(count(chunks));
			for (int i = 0; i < 1024; i++) {
				if (chunks[i] == null) continue;
				out.writeShort(i);
				chunks[i].write(out);
			}
		}
		return bytes.toByteArray();
	}

	static void writeFile(Path file, byte[] data) throws IOException {
		Files.createDirectories(file.getParent());
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		try (var out = new BufferedOutputStream(Files.newOutputStream(tmp))) {
			out.write(data);
		}
		Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	static Region read(Path file, int rx, int rz) throws IOException {
		Region r = new Region(rx, rz);
		try (InputStream raw = Files.newInputStream(file);
			 DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw, 1 << 16)))) {
			int magic = in.readInt();
			if (magic != MAGIC && magic != MAGIC_7 && magic != MAGIC_6 && magic != MAGIC_5 && magic != MAGIC_4 && magic != MAGIC_3 && magic != MAGIC_2 && magic != MAGIC_1) throw new IOException("not a PoxMap region");
			int format = magic == MAGIC ? 8 : magic == MAGIC_7 ? 7 : magic == MAGIC_6 ? 6 : magic == MAGIC_5 ? 5 : magic == MAGIC_4 ? 4 : magic == MAGIC_3 ? 3 : magic == MAGIC_2 ? 2 : 1;
			int n = in.readUnsignedShort();
			for (int k = 0; k < n; k++) {
				int i = in.readUnsignedShort();
				if (i >= 1024) throw new IOException("bad chunk index");
				r.chunks[i] = MapChunk.read(in, format);
			}
		}
		return r;
	}
}
