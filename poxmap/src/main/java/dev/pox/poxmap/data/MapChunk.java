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
		return c;
	}

	public int knownColumns() {
		int n = 0;
		for (short h : height) if (h != NONE) n++;
		return n;
	}

	/** Rough RAM use in bytes (for the memory limit). */
	public int bytes() {
		return 256 * 40 + 64 + cavePos.length * 10 + entPos.length * 6;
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

	/** @param format 1 = PoxMap 1.0.0 (no underside), 2 = with underside, 3 = with the underside's block and colour, 4 = second layer, 5 = block entities, 6 = block under the top, 7 = and the one under that */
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
