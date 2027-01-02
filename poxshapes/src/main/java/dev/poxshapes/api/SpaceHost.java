package dev.poxshapes.api;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.block.BlockState;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Map;
import java.util.function.Supplier;

/**
 * A world of another mod (shown in a window of its own) the tools of the live editor can work in, see
 * {@link PoxShapesApi#openSpace}. What the editor reads, aims at and changes there; everything on the client thread.
 * The blocks change right away, and there is one list of steps to undo: the other mod's.
 */
public interface SpaceHost {
	/** The world the tools read. */
	World world();

	/**
	 * What the camera aims at, or null.
	 *
	 * @param look   direction, length 1
	 * @param ground true: through plants down to what one can stand on, water counts (paths)
	 */
	BlockHitResult aim(Vec3d from, Vec3d look, double reach, boolean ground);

	/**
	 * Blocks to set (air: taken away). Places are packed like {@code BlockPos.asLong}.
	 *
	 * @param data     extra data (sign text, pattern ...) by place
	 * @param from     place -> the place its extra data is copied from (something was moved)
	 * @param entities item frames, paintings and stands that belong to it (not set, only counted)
	 */
	record Blocks(Long2ObjectMap<BlockState> states, Map<Long, NbtCompound> data, Long2LongMap from, int entities) {}

	/** What came of it. */
	interface Step {
		/** Blocks that are different now. */
		int changed();
		/** Places that lie outside of this world. */
		int outside();
	}

	/**
	 * Sets blocks as one step to undo.
	 *
	 * @param join     0 nothing else, 1 fences, walls and stairs next to them join up, 2 the new blocks themselves too
	 * @param more     what an earlier call gave back: these blocks belong to that step (a held brush), or null
	 * @param alsoUndo run when the step is taken back, {@code alsoRedo} when it is done again; either may be null
	 */
	Step set(String name, Blocks blocks, int join, Step more, Runnable alsoUndo, Runnable alsoRedo);

	/** A step without blocks (something was moved). {@code redo} does it again and gives back how to undo that; null: cannot be done again. */
	void step(Runnable undo, Supplier<Runnable> redo);

	void undo();

	void redo();

	/** The block the player has chosen, as text ({@code minecraft:oak_log[axis=y]}), or null. */
	String block();

	/** A short message for the player. */
	void say(String text, int color);

	/** Something that is saved with {@link SpaceEditor#write} has changed. */
	void changed();
}
