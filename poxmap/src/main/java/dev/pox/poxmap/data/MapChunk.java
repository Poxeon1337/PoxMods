package dev.pox.poxmap.data;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;

/**
 * What the map knows about one chunk: per column the surface (height, colour, block, water depth) and, separately,
 * the cave walls the player saw from where he stood. Nothing else is ever stored (no blocks below the surface that
 * were not seen).
 */
public final class MapChunk {
	public static final short NONE = Short.MIN_VALUE;
	/** Most cave wall blocks kept per chunk. */
	public static final int CAVE_MAX = 32000;

	/** Top y of the surface block per column (index z * 16 + x), {@link #NONE} = unknown. */
	public final short[] height = new short[256];
	/** Colour 0xRRGGBB of the surface (water already mixed with the ground below it). */
	public final int[] color = new int[256];
	/** Block of the surface (index into the map's {@link Palette}). */
	public final short[] block = new short[256];
	/** Water above the ground (0 = none). The surface block is then the water. */
	public final byte[] water = new byte[256];
	/**
	 * Lowest block of the column - the underside you see from below when the ground floats over the void (End islands,
	 * End cities). {@link #NONE} = the column stands on the bottom of the world (or old data without it).
	 */
	public final short[] bottom = new short[256];
	/** Block and colour of that underside (only used when {@link #bottom} is set): the lower walls are drawn with it. */
	public final short[] underBlock = new short[256];
	public final int[] underColor = new int[256];
	/**
	 * Second layer (1.4.0): what lies below the top body when there is an open gap between them - the ground under a
	 * roof, a bridge or a tree's leaves, an island under a ship. {@link #NONE} = none. Its block, colour and its own
	 * underside ({@link #NONE} = standing on the ground).
	 */
	public final short[] height2 = new short[256];
	public final short[] block2 = new short[256];
	public final int[] color2 = new int[256];
	public final short[] bottom2 = new short[256];
	/**
	 * 1.6.0: what lies under the top block - the first other block below it ({@link #midDepth} blocks down, 0 = not
	 * known / the top block all the way): walls show the top block only that far, then this one (grass on dirt, a rim
	 * of end stone bricks on blackstone, glass on a wall).
	 */
	public final short[] midBlock = new short[256];
	public final int[] midColor = new int[256];
	public final byte[] midDepth = new byte[256];
	/** 1.6.1: the block under the {@link #midBlock} run ({@link #baseDepth} blocks under the top; 0 = not known). */
	public final short[] baseBlock = new short[256];
	public final int[] baseColor = new int[256];
	public final byte[] baseDepth = new byte[256];

	// cave walls: packed position (y << 8 | z << 4 | x, y relative to -2048), colour and block
	public int caveCount;
	public int[] cavePos = new int[0];
	public int[] caveColor = new int[0];
	public short[] caveBlock = new short[0];
	// 1.5.0: block entities on the surface (chests, beds, signs ...): packed position and palette id of the full state
	public int[] entPos = new int[0];
	public short[] entState = new short[0];

	/** Replaces the block entities (true when they changed). */
	public boolean setEntities(int[] pos, short[] st) {
		if (Arrays.equals(pos, entPos) && Arrays.equals(st, entState)) return false;
		entPos = pos;
		entState = st;
		return true;
	}

	/** Changes with every edit (meshes compare it). */
	public int version;

	/**
	 * 1.12.0 building details: every block you could see from outside (or through glass), with its full state, so the
	 * map can draw it with the real block model near the middle of the view. Replaced as a whole, never changed in
	 * place (the mesh thread reads it without a lock).
	 */
	public static final class Detail {
		public static final Detail EMPTY = new Detail(new int[0], new short[0], new byte[0], new int[0], new short[0]);
		/** Packed positions ({@link #pack}), palette ids of the full states, open faces (bit = Direction id). */
		public final int[] pos;
		public final short[] st;
		public final byte[] face;
		/** The block entities among them (chests, signs ...), drawn by their own renderers. */
		public final int[] entPos;
		public final short[] entSt;

		public Detail(int[] pos, short[] st, byte[] face, int[] entPos, short[] entSt) {
			this.pos = pos;
			this.st = st;
			this.face = face;
			this.entPos = entPos;
			this.entSt = entSt;
		}

		public int size() {
			return pos.length;
		}

		/** This detail with the blocks of y0..y1-1 replaced. */
		public Detail replace(int y0, int y1, int[] npos, short[] nst, byte[] nface, int[] nep, short[] nes) {
			int keep = 0;
			for (int p : pos) { int y = py(p); if (y < y0 || y >= y1) keep++; }
			int[] p2 = new int[keep + npos.length];
			short[] s2 = new short[p2.length];
			byte[] f2 = new byte[p2.length];
			int k = 0;
			for (int i = 0; i < pos.length; i++) {
				int y = py(pos[i]);
				if (y >= y0 && y < y1) continue;
				p2[k] = pos[i]; s2[k] = st[i]; f2[k] = face[i]; k++;
			}
			System.arraycopy(npos, 0, p2, k, npos.length);
			System.arraycopy(nst, 0, s2, k, nst.length);
			System.arraycopy(nface, 0, f2, k, nface.length);
			int ekeep = 0;
			for (int p : entPos) { int y = py(p); if (y < y0 || y >= y1) ekeep++; }
			int[] ep = new int[ekeep + nep.length];
			short[] es = new short[ep.length];
			k = 0;
			for (int i = 0; i < entPos.length; i++) {
				int y = py(entPos[i]);
				if (y >= y0 && y < y1) continue;
				ep[k] = entPos[i]; es[k] = entSt[i]; k++;
			}
			System.arraycopy(nep, 0, ep, k, nep.length);
			System.arraycopy(nes, 0, es, k, nes.length);
			return new Detail(p2, s2, f2, ep, es);
		}

		/** Same blocks in the range y0..y1-1 as the given lists (then nothing needs to change). */
		public boolean same(int y0, int y1, int[] npos, short[] nst, byte[] nface, int[] nep) {
			java.util.Map<Integer, Long> have = new java.util.HashMap<>();
			int n = 0;
			for (int i = 0; i < pos.length; i++) {
				int y = py(pos[i]);
				if (y < y0 || y >= y1) continue;
				have.put(pos[i], ((long) st[i] << 8) | (face[i] & 0xFF));
				n++;
			}
			if (n != npos.length) return false;
			for (int i = 0; i < npos.length; i++) {
				Long v = have.get(npos[i]);
				if (v == null || v != (((long) nst[i] << 8) | (nface[i] & 0xFF))) return false;
			}
			int e = 0;
			for (int p : entPos) { int y = py(p); if (y >= y0 && y < y1) e++; }
			return e == nep.length;
		}
	}

	/** Building details ({@code null} = never recorded: the map draws the simple columns there). */
	public volatile Detail detail;
	/** All heights of the chunk were read once: the details are complete and replace the simple columns. */
	public volatile boolean detailDone;

	public MapChunk() {
		Arrays.fill(height, NONE);
		Arrays.fill(bottom, NONE);
		Arrays.fill(height2, NONE);
		Arrays.fill(bottom2, NONE);
	}

	/**
	 * Forgets the surface of one column (1.4.3: everything there was taken away, e.g. a glass dome over a shaft into
	 * the void - before, the old surface stayed forever). True when something was known.
	 */
	public boolean clear(int i) {
		if (height[i] == NONE && height2[i] == NONE) return false;
		height[i] = NONE;
		color[i] = 0;
		block[i] = 0;
		water[i] = 0;
		bottom[i] = NONE;
		underBlock[i] = 0;
		underColor[i] = 0;
		height2[i] = NONE;
		block2[i] = 0;
		color2[i] = 0;
		bottom2[i] = NONE;
		midDepth[i] = 0;
		midBlock[i] = 0;
		midColor[i] = 0;
		baseDepth[i] = 0;
		baseBlock[i] = 0;
		baseColor[i] = 0;
		return true;
	}

	public boolean known(int i) {
		return height[i] != NONE;
	}

	public static int pack(int lx, int y, int lz) {
		return ((y + 2048) << 8) | (lz << 4) | lx;
	}

	public static int px(int p) { return p & 15; }
	public static int pz(int p) { return (p >> 4) & 15; }
	public static int py(int p) { return (p >>> 8) - 2048; }

	/** Position -> index of the cave blocks, built when first needed (only while recording caves). */
	private it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap caveIdx;

	/** Index of a cave block, or -1. */
	public int caveIndex(int packed) {
		if (caveIdx == null) {
			caveIdx = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap(Math.max(16, caveCount));
			caveIdx.defaultReturnValue(-1);
			for (int i = 0; i < caveCount; i++) caveIdx.put(cavePos[i], i);
		}
		return caveIdx.get(packed);
	}

	/** Adds or updates a seen cave wall block. Returns true when something changed. */
	public boolean putCave(int packed, int rgb, short blk, int knownIndex) {
		int i = knownIndex >= 0 ? knownIndex : caveIndex(packed);
		if (i >= 0) {
			if (caveColor[i] == rgb && caveBlock[i] == blk) return false;
			caveColor[i] = rgb;
			caveBlock[i] = blk;
			version++;
			return true;
		}
		if (caveCount >= CAVE_MAX) return false;
		if (caveCount == cavePos.length) {
			int n = Math.max(64, cavePos.length * 2);
			cavePos = Arrays.copyOf(cavePos, n);
			caveColor = Arrays.copyOf(caveColor, n);
			caveBlock = Arrays.copyOf(caveBlock, n);
		}
		cavePos[caveCount] = packed;
		caveColor[caveCount] = rgb;
		caveBlock[caveCount] = blk;
		if (caveIdx != null) caveIdx.put(packed, caveCount);
		caveCount++;
		version++;
		return true;
	}

	/** A seen cave block that is air now (mined away). */
	public boolean removeCave(int index) {
		if (index < 0 || index >= caveCount) return false;
		if (caveIdx != null) caveIdx.remove(cavePos[index]);
		caveCount--;
		if (caveIdx != null && index != caveCount) caveIdx.put(cavePos[caveCount], index);
		cavePos[index] = cavePos[caveCount];
		caveColor[index] = caveColor[caveCount];
		caveBlock[index] = caveBlock[caveCount];
		version++;
		return true;
	}

	/** Copy for saving on the disk thread. */
	MapChunk copy() {
		MapChunk c = new MapChunk();
		System.arraycopy(height, 0, c.height, 0, 256);
		System.arraycopy(color, 0, c.color, 0, 256);
		System.arraycopy(block, 0, c.block, 0, 256);
		System.arraycopy(water, 0, c.water, 0, 256);
		System.arraycopy(bottom, 0, c.bottom, 0, 256);
		System.arraycopy(underBlock, 0, c.underBlock, 0, 256);
		System.arraycopy(underColor, 0, c.underColor, 0, 256);
		System.arraycopy(midBlock, 0, c.midBlock, 0, 256);
		System.arraycopy(midColor, 0, c.midColor, 0, 256);
		System.arraycopy(midDepth, 0, c.midDepth, 0, 256);
		System.arraycopy(baseBlock, 0, c.baseBlock, 0, 256);
		System.arraycopy(baseColor, 0, c.baseColor, 0, 256);
		System.arraycopy(baseDepth, 0, c.baseDepth, 0, 256);
		System.arraycopy(height2, 0, c.height2, 0, 256);
		System.arraycopy(block2, 0, c.block2, 0, 256);
		System.arraycopy(color2, 0, c.color2, 0, 256);
		System.arraycopy(bottom2, 0, c.bottom2, 0, 256);
		c.caveCount = caveCount;
		c.cavePos = Arrays.copyOf(cavePos, caveCount);
		c.caveColor = Arrays.copyOf(caveColor, caveCount);
		c.caveBlock = Arrays.copyOf(caveBlock, caveCount);
		c.entPos = entPos;   // replaced as a whole, never changed in place
		c.entState = entState;
		c.detail = detail;
		c.detailDone = detailDone;
		return c;
	}

	public int knownColumns() {
		int n = 0;
		for (short h : height) if (h != NONE) n++;
		return n;
	}

	/** Rough RAM use in bytes (for the memory limit). */
	public int bytes() {
		Detail d = detail;
		return 256 * 40 + 64 + cavePos.length * 10 + entPos.length * 6 + (d == null ? 0 : d.pos.length * 7 + d.entPos.length * 6);
	}

	// ------------------------------------------------------------------ file format

	void write(DataOutputStream out) throws IOException {
		int known = knownColumns();
		out.writeShort(known == 256 ? 256 : known);
		if (known == 256) {
			for (int i = 0; i < 256; i++) col(out, i);
		} else {
			for (int i = 0; i < 256; i++) if (height[i] != NONE) { out.writeByte(i); col(out, i); }
		}
		out.writeInt(caveCount);
		for (int i = 0; i < caveCount; i++) {
			out.writeInt(cavePos[i]);
			out.writeByte(caveColor[i] >> 16); out.writeByte(caveColor[i] >> 8); out.writeByte(caveColor[i]);
			out.writeShort(caveBlock[i]);
		}
		out.writeShort(entPos.length);
		for (int i = 0; i < entPos.length; i++) {
			out.writeInt(entPos[i]);
			out.writeShort(entState[i]);
		}
		// format 8: building details, sorted by position (small steps pack well)
		Detail d = detail;
		boolean has = d != null && detailDone;
		out.writeBoolean(has);
		if (has) {
			int n = d.pos.length;
			Integer[] order = new Integer[n];
			for (int i = 0; i < n; i++) order[i] = i;
			Arrays.sort(order, (a, b) -> Integer.compare(d.pos[a], d.pos[b]));
			out.writeInt(n);
			int prev = 0;
			for (int k = 0; k < n; k++) {
				int i = order[k];
				varInt(out, d.pos[i] - prev);
				prev = d.pos[i];
				out.writeShort(d.st[i]);
				out.writeByte(d.face[i]);
			}
			out.writeInt(d.entPos.length);
			for (int i = 0; i < d.entPos.length; i++) {
				out.writeInt(d.entPos[i]);
				out.writeShort(d.entSt[i]);
			}
		}
	}

	private static void varInt(DataOutputStream out, int v) throws IOException {
		while ((v & ~0x7F) != 0) {
			out.writeByte((v & 0x7F) | 0x80);
			v >>>= 7;
		}
		out.writeByte(v);
	}

	private static int readVarInt(DataInputStream in) throws IOException {
		int v = 0, shift = 0;
		while (true) {
			int b = in.readUnsignedByte();
			v |= (b & 0x7F) << shift;
			if ((b & 0x80) == 0) return v;
			shift += 7;
			if (shift > 35) throw new IOException("bad varint");
		}
	}

	private void col(DataOutputStream out, int i) throws IOException {
		out.writeShort(height[i]);
		out.writeByte(color[i] >> 16); out.writeByte(color[i] >> 8); out.writeByte(color[i]);
		out.writeShort(block[i]);
		out.writeByte(water[i]);
		out.writeShort(bottom[i]);
		if (bottom[i] != NONE) {
			out.writeShort(underBlock[i]);
			out.writeByte(underColor[i] >> 16); out.writeByte(underColor[i] >> 8); out.writeByte(underColor[i]);
		}
		out.writeShort(height2[i]);
		if (height2[i] != NONE) {
			out.writeShort(block2[i]);
			out.writeByte(color2[i] >> 16); out.writeByte(color2[i] >> 8); out.writeByte(color2[i]);
			out.writeShort(bottom2[i]);
		}
		out.writeByte(midDepth[i]);
		if (midDepth[i] != 0) {
			out.writeShort(midBlock[i]);
			out.writeByte(midColor[i] >> 16); out.writeByte(midColor[i] >> 8); out.writeByte(midColor[i]);
			out.writeByte(baseDepth[i]);
			if (baseDepth[i] != 0) {
				out.writeShort(baseBlock[i]);
				out.writeByte(baseColor[i] >> 16); out.writeByte(baseColor[i] >> 8); out.writeByte(baseColor[i]);
			}
		}
	}

	/** @param format 1 = PoxMap 1.0.0 (no underside), 2 = with underside, 3 = with the underside's block and colour, 4 = second layer, 5 = block entities, 6 = block under the top, 7 = and the one under that, 8 = building details */
	static MapChunk read(DataInputStream in, int format) throws IOException {
		MapChunk c = new MapChunk();
		int known = in.readUnsignedShort();
		if (known == 256) {
			for (int i = 0; i < 256; i++) c.readCol(in, i, format);
		} else {
			for (int k = 0; k < known; k++) c.readCol(in, in.readUnsignedByte(), format);
		}
		int n = in.readInt();
		if (n < 0 || n > CAVE_MAX) throw new IOException("bad cave count " + n);
		c.cavePos = new int[n];
		c.caveColor = new int[n];
		c.caveBlock = new short[n];
		for (int i = 0; i < n; i++) {
			c.cavePos[i] = in.readInt();
			c.caveColor[i] = (in.readUnsignedByte() << 16) | (in.readUnsignedByte() << 8) | in.readUnsignedByte();
			c.caveBlock[i] = in.readShort();
		}
		c.caveCount = n;
		if (format >= 5) {
			int e = in.readUnsignedShort();
			c.entPos = new int[e];
			c.entState = new short[e];
			for (int i = 0; i < e; i++) {
				c.entPos[i] = in.readInt();
				c.entState[i] = in.readShort();
			}
		}
		if (format >= 8 && in.readBoolean()) {
			int dn = in.readInt();
			if (dn < 0 || dn > 16 * 16 * 4096) throw new IOException("bad detail count " + dn);
			int[] pos = new int[dn];
			short[] st = new short[dn];
			byte[] face = new byte[dn];
			int prev = 0;
			for (int i = 0; i < dn; i++) {
				prev += readVarInt(in);
				pos[i] = prev;
				st[i] = in.readShort();
				face[i] = in.readByte();
			}
			int e = in.readInt();
			if (e < 0 || e > 65536) throw new IOException("bad detail entity count " + e);
			int[] ep = new int[e];
			short[] es = new short[e];
			for (int i = 0; i < e; i++) {
				ep[i] = in.readInt();
				es[i] = in.readShort();
			}
			c.detail = new Detail(pos, st, face, ep, es);
			c.detailDone = true;
		}
		return c;
	}

	private void readCol(DataInputStream in, int i, int format) throws IOException {
		height[i] = in.readShort();
		color[i] = (in.readUnsignedByte() << 16) | (in.readUnsignedByte() << 8) | in.readUnsignedByte();
		block[i] = in.readShort();
		water[i] = in.readByte();
		if (format >= 2) bottom[i] = in.readShort();
		if (bottom[i] != NONE) {
			if (format >= 3) {
				underBlock[i] = in.readShort();
				underColor[i] = (in.readUnsignedByte() << 16) | (in.readUnsignedByte() << 8) | in.readUnsignedByte();
			} else {
				underBlock[i] = block[i];   // older data: like before, the top block
				underColor[i] = color[i];
			}
		}
		if (format >= 4) {
			height2[i] = in.readShort();
			if (height2[i] != NONE) {
				block2[i] = in.readShort();
				color2[i] = (in.readUnsignedByte() << 16) | (in.readUnsignedByte() << 8) | in.readUnsignedByte();
				bottom2[i] = in.readShort();
			}
		}
		if (format >= 6) {
			midDepth[i] = in.readByte();
			if (midDepth[i] != 0) {
				midBlock[i] = in.readShort();
				midColor[i] = (in.readUnsignedByte() << 16) | (in.readUnsignedByte() << 8) | in.readUnsignedByte();
				if (format >= 7) {
					baseDepth[i] = in.readByte();
					if (baseDepth[i] != 0) {
						baseBlock[i] = in.readShort();
						baseColor[i] = (in.readUnsignedByte() << 16) | (in.readUnsignedByte() << 8) | in.readUnsignedByte();
					}
				}
			}
		}
	}
}
