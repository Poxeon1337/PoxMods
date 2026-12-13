package dev.pox.poxprinter;

import dev.poxshapes.api.PoxShapesApi;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.block.enums.SlabType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Properties;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The printer: while it is on, missing blocks of the shown PoxShapes plans around the player are put down like a
 * player would - the right block taken into the hand, a neighbouring block clicked on the right side, the view turned
 * for blocks that face a direction. Only empty places are filled; nothing is ever broken.
 */
public final class Printer {
	private Printer() {}

	/** Switched with the key; never saved, so the printer always starts off. */
	public static boolean on;
	/** Blocks printed since it was switched on. */
	public static int printed;
	/** Name of a block the plan needs here but the inventory does not have, or null. */
	public static String lacking;
	/** What the printer waits for when it prints nothing (for the HUD), or null. */
	public static String waiting;

	private static double budget;
	/**
	 * A block asked from the inventory into the hotbar: nothing is placed until the server's answer has arrived (the
	 * block shows up in the hotbar), else with a slow connection the hand could hold another block than the game
	 * thinks and the wrong block would be put down. Gives up after PICK_WAIT ticks.
	 */
	private static Item picking;
	private static int pickTicks;
	private static final int PICK_WAIT = 40;
	/**
	 * The direction the server is told the player looks in while blocks that face a direction are printed (-1 none).
	 * It goes out with the game's own movement packet (`ClientPlayerEntityMixin`), and the blocks are placed one
	 * tick later: servers that check the look of a placement against the movement packets then see the right one.
	 * The camera never turns.
	 */
	public static int lookDir = -1;
	/** Yaw / pitch sent for lookDir; how many movement packets carried it already. */
	public static float lookYaw, lookPitch;
	public static int lookSent;
	private static final int[][] OFF = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

	public static void toggle(MinecraftClient mc) {
		on = !on;
		lookDir = -1;
		picking = null;
		printed = 0;
		lacking = null;
		waiting = null;
		budget = 0;
		if (mc.player != null) {
			mc.inGameHud.setOverlayMessage(net.minecraft.text.Text.literal(on ? "Printer on" : "Printer off")
				.styled(s -> s.withColor(on ? 0x34D399 : 0xA3A9B2)), false);
			if (Config.toggleSound) mc.player.playSound(net.minecraft.sound.SoundEvents.UI_BUTTON_CLICK.value(), 0.4f, on ? 1.4f : 0.9f);
		}
	}

	/** End of every client tick. */
	public static void tick(MinecraftClient mc) {
		ClientPlayerEntity p = mc.player;
		if (!on || p == null || mc.world == null || mc.interactionManager == null || mc.getNetworkHandler() == null) { budget = 0; lookDir = -1; return; }
		if (mc.currentScreen != null || p.isSpectator() || p.isUsingItem()) { lookDir = -1; return; }
		if (picking != null) {
			if (inHotbar(p, picking) < 0 && ++pickTicks < PICK_WAIT) { waiting = "Taking " + picking.getName().getString() + " out of the inventory"; return; }
			picking = null;
		}
		budget = Math.min(budget + Config.speed / 20.0, Math.max(1.0, Config.speed / 20.0) + 1);
		if (budget < 1) return;
		double reach = Math.min(Config.reach, p.getBlockInteractionRange());
		Vec3d eye = p.getEyePos();
		List<PoxShapesApi.Spot> spots = PoxShapesApi.missingNear(eye.x, eye.y, eye.z, reach, 512);
		if (spots.isEmpty()) { waiting = "Nothing to print in reach"; lacking = null; lookDir = -1; return; }
		Set<Block> none = new HashSet<>();
		String lack = null;
		int done = 0;
		boolean lookWanted = false;
		int nextLook = -1;
		float nextPitch = 0;
		for (PoxShapesApi.Spot s : spots) {
			if (budget < 1) break;
			BlockState want = s.state();
			Block b = want.getBlock();
			if (none.contains(b) || skip(want)) continue;
			BlockPos pos = new BlockPos(s.x(), s.y(), s.z());
			if (!want.canPlaceAt(mc.world, pos)) continue;                // a torch without its wall yet ...: later
			if (!want.getCollisionShape(mc.world, pos).isEmpty() && p.getBoundingBox().intersects(new Box(pos))) continue;
			int[] side = new int[1];
			BlockPos np = neighbour(mc, pos, want, side);
			if (np == null) continue;                                    // nothing to click on yet
			int look = Config.turn ? PoxShapesApi.placeHow(want)[0] : -1;
			if (look >= 0) {
				lookWanted = true;
				if (look != lookDir || lookSent < 1) {                     // the server has to see this look first
					if (nextLook < 0 && look != lookDir) { nextLook = look; nextPitch = aimPitch(p, look, pos); }
					continue;
				}
			}
			int hold = hold(mc, b);
			if (hold < 0) { none.add(b); if (lack == null) lack = b.getName().getString(); continue; }
			if (hold == 0) break;                                         // asked from the inventory: placed when it is in the hotbar
			if (place(mc, pos, want, np, side[0], look)) { budget--; done++; printed++; }
		}
		if (nextLook >= 0 && (lookDir < 0 || done == 0)) {
			float[] r = rotationFor(nextLook);
			lookDir = nextLook;
			lookYaw = Float.isNaN(r[0]) ? p.getYaw() : r[0];
			lookPitch = nextLook <= 1 ? r[1] : nextPitch;
			lookSent = 0;
		} else if (!lookWanted) lookDir = -1;
		lacking = lack;
		waiting = done > 0 ? null : lack != null ? "No " + lack + " in the inventory" : "Waiting for blocks to build on";
	}

	/** Blocks that cannot be printed right, so they are left out (as with other printers). */
	static boolean skip(BlockState st) {
		Block b = st.getBlock();
		if (b.asItem() == Items.AIR) return true;
		if (st.contains(Properties.DOUBLE_BLOCK_HALF) && st.get(Properties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) return true;  // comes with the lower half
		if (st.contains(Properties.BED_PART) && st.get(Properties.BED_PART) == BedPart.HEAD) return true;
		if (st.contains(Properties.SLAB_TYPE) && st.get(Properties.SLAB_TYPE) == SlabType.DOUBLE) return true;
		if (st.contains(Properties.ROTATION)) return true;                // standing signs, banners, heads
		String id = Registries.BLOCK.getId(b).getPath();
		return id.contains("sign") || id.equals("vine") || id.endsWith("lichen") || id.equals("sculk_vein") || id.endsWith("_banner");
	}

	/** A solid neighbour to click on, on a side that gives the right result. @return its position (side[0] = face clicked) or null */
	private static BlockPos neighbour(MinecraftClient mc, BlockPos pos, BlockState want, int[] side) {
		int[] how = PoxShapesApi.placeHow(want);
		double hy = PoxShapesApi.placeHeight(want);
		java.util.List<Integer> order = new java.util.ArrayList<>();
		for (int i = 1; i < how.length; i++) order.add(how[i]);
		if (hy > 0.6 && order.size() == 1 && order.get(0) == 1) for (int d = 2; d < 6; d++) order.add(d);   // upper half: a side works too
		if (hy < 0.4) order.remove(Integer.valueOf(1));                    // lower half: never the block above
		for (int d : order) {
			if (hy > 0.6 && d == 0) continue;                              // upper half: never on top of the block below
			BlockPos q = pos.add(OFF[d][0], OFF[d][1], OFF[d][2]);
			BlockState st = mc.world.getBlockState(q);
			if (st == null || st.isAir() || st.isReplaceable() || !st.getFluidState().isEmpty() && st.isReplaceable()) continue;
			if (st.getOutlineShape(mc.world, q).isEmpty()) continue;
			side[0] = d ^ 1;
			return q;
		}
		return null;
	}

	/** Puts the block in the main hand. @return 1 in the hand, 0 moved from the inventory (wait a tick), -1 not there */
	static int hold(MinecraftClient mc, Block block) {
		ClientPlayerEntity p = mc.player;
		ItemStack stack = new ItemStack(block);
		Item item = stack.getItem();
		if (stack.isEmpty()) return -1;
		if (p.getMainHandStack().isOf(item)) return 1;
		PlayerInventory inv = p.getInventory();
		int h = inHotbar(p, item);
		if (h >= 0) { inv.selectedSlot = h; return 1; }
		if (p.isCreative()) {
			inv.addPickBlock(stack);
			mc.interactionManager.clickCreativeStack(p.getMainHandStack(), 36 + inv.selectedSlot);
			return 1;
		}
		for (int i = 9; i < inv.main.size(); i++) {
			if (inv.getStack(i).isOf(item)) {
				mc.interactionManager.pickFromInventory(i);
				picking = item;
				pickTicks = 0;
				return 0;
			}
		}
		return -1;
	}

	/** Pitch that looks at the block (for horizontal looks), so the look also points at what is placed. */
	private static float aimPitch(ClientPlayerEntity p, int look, BlockPos pos) {
		if (look <= 1) return rotationFor(look)[1];
		Vec3d eye = p.getEyePos();
		double dx = pos.getX() + 0.5 - eye.x, dy = pos.getY() + 0.5 - eye.y, dz = pos.getZ() + 0.5 - eye.z;
		return (float) Math.max(-89, Math.min(89, -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)))));
	}

	static int inHotbar(ClientPlayerEntity p, Item item) {
		for (int i = 0; i < 9; i++) if (p.getInventory().getStack(i).isOf(item)) return i;
		return -1;
	}

	private static boolean place(MinecraftClient mc, BlockPos pos, BlockState want, BlockPos np, int side, int look) {
		ClientPlayerEntity p = mc.player;
		if (!p.getMainHandStack().isOf(want.getBlock().asItem())) return false;   // never with another block in the hand
		int[] so = OFF[side];
		double hx = np.getX() + 0.5 + so[0] * 0.5, hy = np.getY() + 0.5 + so[1] * 0.5, hz = np.getZ() + 0.5 + so[2] * 0.5;
		if (so[1] == 0) hy = np.getY() + PoxShapesApi.placeHeight(want);
		BlockHitResult hit = new BlockHitResult(new Vec3d(hx, hy, hz), Direction.byId(side), np, false);
		float yaw = p.getYaw(), pitch = p.getPitch();
		boolean turned = false, sneaked = false;
		var net = mc.getNetworkHandler();
		try {
			if (look >= 0) {                                               // the server has this look already (movement packet)
				p.setYaw(lookYaw);                                         // the game's own guess of the result uses it too
				p.setPitch(lookPitch);
				turned = true;
			}
			if (Config.sneak && !p.isSneaking() && opens(mc, np)) {
				net.sendPacket(new ClientCommandC2SPacket(p, ClientCommandC2SPacket.Mode.PRESS_SHIFT_KEY));
				p.setSneaking(true);
				sneaked = true;
			}
			PoxShapesApi.placing(pos.getX(), pos.getY(), pos.getZ());
			ActionResult r = mc.interactionManager.interactBlock(p, Hand.MAIN_HAND, hit);
			if (!r.isAccepted()) return false;
			p.swingHand(Hand.MAIN_HAND);
			return true;
		} finally {
			if (sneaked) {
				p.setSneaking(false);
				net.sendPacket(new ClientCommandC2SPacket(p, ClientCommandC2SPacket.Mode.RELEASE_SHIFT_KEY));
			}
			if (turned) {
				p.setYaw(yaw);
				p.setPitch(pitch);
			}
		}
	}

	/** Clicking this block would open or switch it (chests, crafting tables, doors, levers ...). */
	private static boolean opens(MinecraftClient mc, BlockPos q) {
		if (mc.world.getBlockEntity(q) != null) return true;
		String id = Registries.BLOCK.getId(mc.world.getBlockState(q).getBlock()).getPath();
		return id.endsWith("_door") || id.endsWith("_trapdoor") || id.endsWith("_fence_gate") || id.endsWith("_button") || id.endsWith("table")
			|| id.equals("lever") || id.equals("anvil") || id.endsWith("_anvil") || id.equals("note_block") || id.equals("repeater") || id.equals("comparator")
			|| id.equals("loom") || id.equals("stonecutter") || id.equals("grindstone") || id.equals("cartography_table") || id.equals("crafter")
			|| id.equals("daylight_detector") || id.endsWith("_bed") || id.equals("respawn_anchor") || id.equals("cake") || id.equals("composter");
	}

	/** Yaw / pitch that looks in a direction (0 down, 1 up, 2 north, 3 south, 4 west, 5 east). */
	static float[] rotationFor(int d) {
		return switch (d) {
			case 0 -> new float[]{Float.NaN, 90f};
			case 1 -> new float[]{Float.NaN, -90f};
			case 2 -> new float[]{180f, 0f};
			case 3 -> new float[]{0f, 0f};
			case 4 -> new float[]{90f, 0f};
			default -> new float[]{-90f, 0f};
		};
	}
}
