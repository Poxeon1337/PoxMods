package dev.poxshapes.api;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.block.BlockState;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.List;
import java.util.Map;

/**
 * The tools of the live editor inside a window of another mod ({@link PoxShapesApi#openSpace}). The window draws the 3D
 * view, moves the camera and passes on mouse and keys; all places on the screen count from the view's upper left corner.
 * Shapes, blueprints and paths float as {@link Piece}s until they are {@link #set}; area and terrain change the blocks
 * right away. What is planned in the real world is never touched. Client thread only. Since PoxShapes 1.60.0.
 */
public interface SpaceEditor {
	int NONE = -1, SHAPE = 0, BLUEPRINT = 1, EDIT = 2, AREA = 3, PATH = 4, TERRAIN = 5;

	/** The names of the tools, in this order. */
	List<String> NAMES = List.of("Shape", "Blueprint", "Edit", "Area", "Path", "Terrain");

	/** What each tool does, in one line. */
	List<String> TIPS = List.of("Puts a whole shape there: spheres, walls, roofs, stairs, trees ...", "Puts a saved blueprint there",
		"Pull a piece by its arrows, turn it, change its size, then set it", "Mark an area, then move, clone, stack, smear, turn, fill, replace or copy it",
		"Paths, roads, walls, fences, rivers, bridges, railways, tunnels along a line", "Round brush: raise, lower, smooth, cliffs, caves, river beds, plants, trees");

	/** Something that floats until it is set. {@code stamp} changes with its blocks, not when it is moved. */
	final class Piece {
		public final Object id;
		public String name;
		/** Where it is: {@link #blocks} and {@link #data} count from here. */
		public int x, y, z;
		public long stamp;
		public Long2ObjectMap<BlockState> blocks;
		public Map<Long, NbtCompound> data;
		public boolean selected;
		/** It is being pulled right now. */
		public boolean moving;

		public Piece(Object id) {
			this.id = id;
		}
	}

	/** How blocks that are there already are treated when a piece is set. */
	int REPLACE = 0, CLEAR = 1, ONLY_FREE = 2;

	int way();

	int tool();

	/** Takes a tool; the one that is taken already folds its panel away, or shows it again. */
	void tool(int tool);

	/** Where the panel ends: messages in the view begin there. */
	int right();

	/** Every frame, before anything else: size of the view and the camera. {@code looking}: the mouse turns the view, aim with the middle. */
	void view(int width, int height, Vec3d eye, float yaw, float pitch, double fov, boolean looking);

	/** Where the panel of the tool goes, and the lowest line it may reach. */
	void panel(int x, int y, int bottom);

	/** The names of the keys the window gives the tools (shown in the panel). */
	void keys(List<String> names);

	/** The panel and what belongs to it. {@code x, y}: the view's corner on the screen; the mouse counts from there. */
	void render(DrawContext g, int x, int y, double mx, double my);

	/** Arrows, marks, previews: into the 3D view, after the blocks. */
	void draw(Vec3d eye, Matrix4f view, Matrix4f projection);

	/** The mouse is over the panel. */
	boolean over(double mx, double my);

	/** A text field has the keyboard. */
	boolean typing();

	/** @return false: the click means nothing to the tool */
	boolean press(double mx, double my, int button);

	void drag(double mx, double my);

	void release(double mx, double my, int button);

	boolean scroll(double mx, double my, double by);

	/** @param letter the letter on the key (lower case), 0 when it has none */
	boolean key(int key, int scan, int mods, char letter);

	boolean type(char c, int mods);

	/** What to do next, or null. */
	String hint();

	/** What is under the cursor when it is a piece: its name, else null. */
	String aimed();

	/** Everything that floats, as it is now. */
	List<Piece> pieces();

	/** Makes the selected piece, or all of them, real blocks. */
	void set(boolean all);

	/** What floats, as text, to be read again with {@link #read}. */
	String write();

	void read(String text);

	/** Every game tick. */
	void tick();

	/** The window closes. */
	void close();
}
