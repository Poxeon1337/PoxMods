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
	/**
	 * Blocks the printer put down lately (position -> tick). Nothing is built against them until the server had time to
	 * answer: if the server turned one down (too fast, a protected area ...), a click on it would land in its empty
	 * place and put the next block there - the wrong block in the wrong place.
	 */
	private static final java.util.Map<Long, Long> fresh = new java.util.HashMap<>();
	private static long ticks;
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
	/** The server was last told the printer's look, not the player's own (set by the movement packet mixin). */
	public static boolean serverFake;
	/** The look last sent with the printer's movement packet. */
	public static float sentYaw, sentPitch;

	/** The look the server has now (what a click without its own look is judged by). */
	static float[] serverLook(ClientPlayerEntity p) {
		return serverFake ? new float[]{sentYaw, sentPitch} : new float[]{p.getYaw(), p.getPitch()};
	}
	/** True while the printer itself clicks; a click without it is the player's own. */
	public static boolean ownClick;
	/** Ticks the printer leaves the look alone after the player placed or used something by hand. */
	public static int handPause;

	/**
	 * The player is about to click by hand (`ClientPlayerInteractionManagerMixin`): the server must see the player's own
	 * look for it, else a trapdoor, stairs ... the player places would face the printer's direction.
	 */
	public static void beforeHandClick(ClientPlayerEntity p, net.minecraft.client.network.ClientPlayNetworkHandler net) {
		handPause = 20;
		lookDir = -1;
		if (serverFake && net != null) {
			net.sendPacket(new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.LookAndOnGround(p.getYaw(), p.getPitch(), p.isOnGround()));
			serverFake = false;
		}
	}
	private static final int[][] OFF = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

	public static void toggle(MinecraftClient mc) {
		on = !on;
		lookDir = -1;
		handPause = 0;
		fresh.clear();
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
	/** When the printer last put a sign down: the sign editor the game opens for it is closed again (the plan has no text). */
	private static long signAt;

	public static void tick(MinecraftClient mc) {
		ClientPlayerEntity p = mc.player;
		if (mc.currentScreen instanceof net.minecraft.client.gui.screen.ingame.AbstractSignEditScreen && System.currentTimeMillis() - signAt < 3000) {
			mc.currentScreen.close();
			signAt = 0;
		}
		if (!on || p == null || mc.world == null || mc.interactionManager == null || mc.getNetworkHandler() == null) { budget = 0; lookDir = -1; return; }
		if (mc.currentScreen != null || p.isSpectator() || p.isUsingItem()) { lookDir = -1; return; }
		// the player uses or hits something by hand: the printer keeps still for a second, so a chest opens at the first
		// click and nothing of the printer's (look, sneak, hand) gets in between
		if (mc.options.useKey.isPressed()) handPause = 20;
		else if (mc.options.attackKey.isPressed()) handPause = Math.max(handPause, 10);
		if (handPause > 0) { handPause--; lookDir = -1; waiting = "Paused while you use things"; return; }
		// riding (a mount, a flying Pokemon ...): the game sends the real look every tick and sneak means "get off" /
		// "go down", so no sneaking, and a look is sent right around its click only
		riding = p.hasVehicle();
		if (riding) { lookDir = -1; serverFake = false; }
		if (picking != null) {
			if (inHotbar(p, picking) < 0 && ++pickTicks < PICK_WAIT) { waiting = "Taking " + picking.getName().getString() + " out of the inventory"; return; }
			picking = null;
		}
		ticks++;
		if (fresh.size() > 512 || ticks % 100 == 0) fresh.values().removeIf(t -> ticks - t > 200);
		budget = Math.min(budget + Config.speed / 20.0, Math.max(1.0, Config.speed / 20.0) + 1);
		if (budget < 1) return;
		double reach = Math.min(Config.reach, p.getBlockInteractionRange());
		Vec3d eye = p.getEyePos();
		List<PoxShapesApi.Spot> spots = PoxShapesApi.missingNear(eye.x, eye.y, eye.z, reach, 512);
		Set<Block> none = new HashSet<>();
		String lack = null;
		int done = 0;
		boolean lookWanted = false;
		int nextLook = -1;
		float nextPitch = 0;
		int tries = 48;                                                     // spots per tick that may try every side and look
		for (PoxShapesApi.Spot s : spots) {
			if (budget < 1) break;
			BlockState want = s.state();
			if (want.contains(Properties.SLAB_TYPE) && want.get(Properties.SLAB_TYPE) == SlabType.DOUBLE)
				want = want.with(Properties.SLAB_TYPE, SlabType.BOTTOM);   // double slab: first the lower one, then the second on it
			Block b = want.getBlock();
			if (none.contains(b) || skip(want)) continue;
			BlockPos pos = new BlockPos(s.x(), s.y(), s.z());
			if (!want.canPlaceAt(mc.world, pos)) continue;                // a torch without its wall yet ...: later
			if (!want.getCollisionShape(mc.world, pos).isEmpty() && p.getBoundingBox().intersects(new Box(pos))) continue;
			int[] side = new int[1], lk = {Config.turn ? PoxShapesApi.placeHow(want)[0] : -1};
			BlockPos np = neighbour(mc, pos, want, side, lk, tries-- > 0);
			if (np == null) continue;                                    // nothing to click on yet that gives the right block
			int look = lk[0];
			float[] rot = look < 0 ? serverLook(p) : look == lookDir ? new float[]{lookYaw, lookPitch} : lookFor(p, look, pos);
			if (look >= 0 && !riding) {
				lookWanted = true;
				if (look != lookDir || lookSent < 1) {                     // the server has to see this look first
					if (nextLook < 0 && look != lookDir) { nextLook = look; nextPitch = rot[1]; }
					continue;
				}
			}
			int hold = hold(mc, b);
			if (hold < 0) { none.add(b); if (lack == null) lack = b.getName().getString(); continue; }
			if (hold == 0) break;                                         // asked from the inventory: placed when it is in the hotbar
			if (place(mc, pos, want, np, side[0], look)) { budget--; done++; printed++; }
		}
		if (nextLook >= 0 && (lookDir < 0 || done == 0)) {
			lookDir = nextLook;
			lookYaw = Float.isNaN(rotationFor(nextLook)[0]) ? p.getYaw() : rotationFor(nextLook)[0];
			lookPitch = nextPitch;
			lookSent = 0;
		} else if (!lookWanted) lookDir = -1;
		// second clicks: a single slab where the plan wants a double one (click it for the second); a trapdoor or
		// fence gate that is shut where the plan has it open, or the other way round (click it once)
		if (budget >= 1 && picking == null) {
			int rr = (int) Math.ceil(reach);
			BlockPos.Mutable q = new BlockPos.Mutable();
			outer:
			for (int y = (int) Math.floor(eye.y) - rr; y <= (int) Math.floor(eye.y) + rr; y++) {
				for (int x = (int) Math.floor(eye.x) - rr; x <= (int) Math.floor(eye.x) + rr; x++) {
					for (int z = (int) Math.floor(eye.z) - rr; z <= (int) Math.floor(eye.z) + rr; z++) {
						if (budget < 1) break outer;
						q.set(x, y, z);
						BlockState real = mc.world.getBlockState(q);
						boolean slab = real.contains(Properties.SLAB_TYPE) && real.get(Properties.SLAB_TYPE) != SlabType.DOUBLE;
						boolean opens = real.contains(Properties.OPEN) && (real.getBlock() instanceof net.minecraft.block.TrapdoorBlock
							|| real.getBlock() instanceof net.minecraft.block.FenceGateBlock) && !real.isOf(net.minecraft.block.Blocks.IRON_TRAPDOOR);
						if (!slab && !opens) continue;
						if (eye.squaredDistanceTo(x + 0.5, y + 0.5, z + 0.5) > reach * reach) continue;
						Long ft = fresh.get(q.asLong());
						if (ft != null && ticks - ft < confirmTicks(mc)) continue;   // the first click has to be on the server first
						BlockState want = PoxShapesApi.plannedAt(x, y, z);
						if (opens) {
							if (want != null && want.getBlock() == real.getBlock() && want.contains(Properties.OPEN)
								&& want.get(Properties.OPEN) != real.get(Properties.OPEN) && toggle(mc, q.toImmutable())) { budget--; done++; }
							continue;
						}
						if (want == null || want.getBlock() != real.getBlock() || !want.contains(Properties.SLAB_TYPE)
							|| want.get(Properties.SLAB_TYPE) != SlabType.DOUBLE || none.contains(real.getBlock())) continue;
						int hold = hold(mc, real.getBlock());
						if (hold < 0) { none.add(real.getBlock()); if (lack == null) lack = real.getBlock().getName().getString(); continue; }
						if (hold == 0) break outer;
						if (second(mc, q.toImmutable(), real)) { budget--; done++; printed++; }
					}
				}
			}
		}
		lacking = lack;
		waiting = done > 0 ? null : lack != null ? "No " + lack + " in the inventory" : spots.isEmpty() ? "Nothing to print in reach" : "Waiting for blocks to build on";
	}

	/** Blocks that cannot be printed right, so they are left out (as with other printers). */
	static boolean skip(BlockState st) {
		Block b = st.getBlock();
		if (b.asItem() == Items.AIR) return true;
		if (st.contains(Properties.DOUBLE_BLOCK_HALF) && st.get(Properties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) return true;  // comes with the lower half
		if (st.contains(Properties.BED_PART) && st.get(Properties.BED_PART) == BedPart.HEAD) return true;
		String id = Registries.BLOCK.getId(b).getPath();
		return id.equals("vine") || id.endsWith("lichen") || id.equals("sculk_vein");
	}

	/** A solid neighbour to click on, on a side that gives the right result. @return its position (side[0] = face clicked) or null */
	/** The look that will be sent for a direction (yaw, pitch). */
	private static float[] lookFor(ClientPlayerEntity p, int look, BlockPos pos) {
		float[] r = rotationFor(look);
		return new float[]{Float.isNaN(r[0]) ? p.getYaw() : r[0], aimPitch(p, look, pos)};
	}

	/** Ticks to wait before a block the printer put down may carry the next one: the server's answer has to be back. */
	private static int confirmTicks(MinecraftClient mc) {
		int ping = 100;
		var e = mc.getNetworkHandler() == null || mc.player == null ? null : mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
		if (e != null && e.getLatency() > 0) ping = e.getLatency();
		return Math.max(2, Math.min(40, (int) Math.ceil(ping / 50.0) + 2));
	}

	/** Where on the neighbour's side the click goes. */
	private static Vec3d hitPoint(BlockPos np, int side, BlockState want) {
		int[] so = OFF[side];
		double hx = np.getX() + 0.5 + so[0] * 0.5, hy = np.getY() + 0.5 + so[1] * 0.5, hz = np.getZ() + 0.5 + so[2] * 0.5;
		if (so[1] == 0) hy = np.getY() + PoxShapesApi.placeHeight(want);
		return new Vec3d(hx, hy, hz);
	}

	/**
	 * A neighbour to click on. Each one is tried the way the game itself would place the block (same click, same
	 * look): only a click that puts exactly the wanted block, turned the right way, into the right place is taken. So
	 * a slab next to another slab of the same kind is not merged into it, an upper slab never comes out as a lower one.
	 * @return its position (side[0] = face clicked) or null
	 */
	private static BlockPos neighbour(MinecraftClient mc, BlockPos pos, BlockState want, int[] side, int[] look, boolean everyWay) {
		int[] how = PoxShapesApi.placeHow(want);
		double hy = PoxShapesApi.placeHeight(want);
		java.util.List<Integer> order = new java.util.ArrayList<>();
		for (int i = 1; i < how.length; i++) order.add(how[i]);
		if (hy > 0.6 && order.size() == 1 && order.get(0) == 1) for (int d = 2; d < 6; d++) order.add(d);   // upper half: a side works too
		if (hy < 0.4) order.remove(Integer.valueOf(1));                    // lower half: never the block above
		ClientPlayerEntity p = mc.player;
		int[] looks = Config.turn ? new int[]{-1, 2, 3, 4, 5, 0, 1} : new int[]{-1};
		if (Config.turn && want.contains(Properties.ROTATION)) {             // signs, banners, heads: turned in 16 steps by the look
			int rr = want.get(Properties.ROTATION);
			look[0] = 100 + rr;
			looks = new int[]{100 + ((rr + 8) & 15), -1};                     // (heads count the other way round)
		}
		BlockPos q = tryClicks(mc, p, pos, want, order, look[0], hy, side);
		if (q != null || !everyWay) return q;
		// the usual click has nothing to click on (a trapdoor with no block behind it, ...): every side, every look
		java.util.List<Integer> all = java.util.List.of(0, 1, 2, 3, 4, 5);
		for (int l : looks) {
			if (l == look[0]) continue;
			q = tryClicks(mc, p, pos, want, all, l, 0.5, side);
			if (q != null) { look[0] = l; return q; }
		}
		// still nothing (a log hanging in the air, a beam with no block at its ends ...): click the empty place itself on
		// the side that gives the right block - the game puts the block there turned by that side
		if (Config.airPlace) {
			ItemStack stack = new ItemStack(want.getBlock());
			for (int l : looks) {
				float[] rot = l < 0 ? serverLook(p) : l == lookDir ? new float[]{lookYaw, lookPitch} : lookFor(p, l, pos);
				for (int s = 0; s < 6; s++) {
					if (predictsEither(mc, p, stack, pos, s, want, pos, rot, false)) { side[0] = s; look[0] = l; return pos; }
				}
			}
		}
		return null;
	}

	/** The first of these sides whose click, with this look, puts exactly the wanted block there. */
	private static BlockPos tryClicks(MinecraftClient mc, ClientPlayerEntity p, BlockPos pos, BlockState want, java.util.List<Integer> order, int look, double hy, int[] side) {
		float[] rot = look < 0 ? serverLook(p) : look == lookDir ? new float[]{lookYaw, lookPitch} : lookFor(p, look, pos);
		int wait = confirmTicks(mc);
		ItemStack stack = new ItemStack(want.getBlock());
		for (int d : order) {
			if (hy > 0.6 && d == 0) continue;                              // upper half: never on top of the block below
			BlockPos q = pos.add(OFF[d][0], OFF[d][1], OFF[d][2]);
			BlockState st = mc.world.getBlockState(q);
			if (st == null || st.isAir() || st.isReplaceable()) continue;
			if (st.getOutlineShape(mc.world, q).isEmpty()) continue;
			Long t = fresh.get(q.asLong());
			if (t != null && ticks - t < wait) continue;                   // just put down: the server may not have it yet
			int s = d ^ 1;
			if (!predictsEither(mc, p, stack, q, s, want, pos, rot, opens(mc, q))) continue;
			side[0] = s;
			return q;
		}
		return null;
	}

	private static final net.minecraft.state.property.Property<?>[] KEY = {Properties.FACING, Properties.HORIZONTAL_FACING, Properties.HOPPER_FACING,
		Properties.AXIS, Properties.HORIZONTAL_AXIS, Properties.BLOCK_HALF, Properties.SLAB_TYPE, Properties.BLOCK_FACE, Properties.ORIENTATION,
		Properties.HANGING, Properties.ATTACHMENT, Properties.DOUBLE_BLOCK_HALF, Properties.ROTATION, Properties.ATTACHED};

	/** Sneak with the click being placed now (set by `predictsEither`, used by `place`). */
	private static boolean clickSneak = true;
	/** The player rides something this tick; a riding click sent its own look. */
	private static boolean riding, ridingLook;

	/**
	 * The click with sneak (as usual), else - when the clicked block cannot be opened or switched - without it (a
	 * hanging sign hangs straight under a full block only when one does not sneak). Remembers which in clickSneak.
	 */
	private static boolean predictsEither(MinecraftClient mc, ClientPlayerEntity p, ItemStack stack, BlockPos q, int side, BlockState want, BlockPos pos, float[] rot, boolean opens) {
		boolean sneak = Config.sneak && !riding;
		if (sneak) {
			if (predicts(mc, p, stack, q, side, want, pos, rot, true)) { clickSneak = true; return true; }
			if (!opens && predicts(mc, p, stack, q, side, want, pos, rot, false)) { clickSneak = false; return true; }
			return false;
		}
		if (opens && Config.sneak) return false;                           // riding: never click something that would open
		if (predicts(mc, p, stack, q, side, want, pos, rot, false)) { clickSneak = false; return true; }
		return false;
	}

	/** Does this click put exactly the wanted block (the parts that matter) into the wanted place? */
	private static boolean predicts(MinecraftClient mc, ClientPlayerEntity p, ItemStack stack, BlockPos q, int side, BlockState want, BlockPos pos, float[] rot, boolean sneak) {
		float yaw = p.getYaw(), pitch = p.getPitch();
		try {
			p.setYaw(rot[0]);
			p.setPitch(rot[1]);
			BlockHitResult hit = new BlockHitResult(hitPoint(q, side, want), Direction.byId(side), q, false);
			net.minecraft.item.ItemPlacementContext ctx = new net.minecraft.item.ItemPlacementContext(p, Hand.MAIN_HAND, stack, hit) {
				@Override
				public boolean shouldCancelInteraction() { return sneak; }   // the player's own sneak flag is the key, not this
			};
			if (!ctx.getBlockPos().equals(pos) || !ctx.canPlace()) return false;          // would land in the clicked block (a slab merging ...)
			BlockState got;
			if (stack.getItem() instanceof net.minecraft.item.VerticallyAttachableBlockItem vi) {
				// signs, hanging signs, torches, banners, heads: the item takes the standing or the wall block by the side clicked
				Block standing = vi.getBlock();
				Direction attach = standing instanceof net.minecraft.block.HangingSignBlock ? Direction.UP : Direction.DOWN;
				Direction first = null;
				for (Direction d : ctx.getPlacementDirections()) if (d != attach.getOpposite()) { first = d; break; }
				if (first == attach) got = standing.getPlacementState(ctx);
				else got = want.getBlock() != standing ? want.getBlock().getPlacementState(ctx) : null;
				if (got != null && got.getBlock() != want.getBlock()) return false;
			} else got = want.getBlock().getPlacementState(ctx);
			if (got == null || !got.canPlaceAt(mc.world, pos)) return false;
			for (var k : KEY) if (want.contains(k) && (!got.contains(k) || !got.get(k).equals(want.get(k)))) return false;
			return true;
		} catch (Exception e) {
			return true;                                                   // a block that cannot be tried: as before
		} finally {
			p.setYaw(yaw);
			p.setPitch(pitch);
		}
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

	/** Puts the second slab into a single one: a click on its open side (top of a lower slab, bottom of an upper one). */
	private static boolean second(MinecraftClient mc, BlockPos pos, BlockState real) {
		ClientPlayerEntity p = mc.player;
		if (!p.getMainHandStack().isOf(real.getBlock().asItem())) return false;
		boolean lower = real.get(Properties.SLAB_TYPE) == SlabType.BOTTOM;
		Direction side = lower ? Direction.UP : Direction.DOWN;
		BlockHitResult hit = new BlockHitResult(new Vec3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5), side, pos, false);
		PoxShapesApi.placing(pos.getX(), pos.getY(), pos.getZ());
		ownClick = true;
		ActionResult r;
		try { r = mc.interactionManager.interactBlock(p, Hand.MAIN_HAND, hit); } finally { ownClick = false; }
		if (!r.isAccepted()) return false;
		p.swingHand(Hand.MAIN_HAND);
		fresh.put(pos.asLong(), ticks);
		return true;
	}

	/** Opens or shuts a trapdoor / fence gate with a click (never while sneaking: that would put a block down). */
	private static boolean toggle(MinecraftClient mc, BlockPos pos) {
		ClientPlayerEntity p = mc.player;
		if (p.isSneaking()) return false;
		BlockHitResult hit = new BlockHitResult(pos.toCenterPos(), Direction.UP, pos, false);
		ownClick = true;
		ActionResult r;
		try { r = mc.interactionManager.interactBlock(p, Hand.MAIN_HAND, hit); } finally { ownClick = false; }
		if (!r.isAccepted()) return false;
		p.swingHand(Hand.MAIN_HAND);
		fresh.put(pos.asLong(), ticks);
		return true;
	}

	static int inHotbar(ClientPlayerEntity p, Item item) {
		for (int i = 0; i < 9; i++) if (p.getInventory().getStack(i).isOf(item)) return i;
		return -1;
	}

	private static boolean place(MinecraftClient mc, BlockPos pos, BlockState want, BlockPos np, int side, int look) {
		ClientPlayerEntity p = mc.player;
		if (!p.getMainHandStack().isOf(want.getBlock().asItem())) return false;   // never with another block in the hand
		BlockHitResult hit = new BlockHitResult(hitPoint(np, side, want), Direction.byId(side), np, false);
		float yaw = p.getYaw(), pitch = p.getPitch();
		boolean turned = false, sneaked = false;
		ridingLook = false;
		var net = mc.getNetworkHandler();
		try {
			if (look >= 0 && riding) {                                     // riding: the look goes out right with the click, back after
				float[] rr = lookFor(p, look, pos);
				net.sendPacket(new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.LookAndOnGround(rr[0], rr[1], p.isOnGround()));
				p.setYaw(rr[0]);
				p.setPitch(rr[1]);
				turned = true;
				ridingLook = true;
			} else if (look >= 0) {                                        // the server has this look already (movement packet)
				p.setYaw(lookYaw);                                         // the game's own guess of the result uses it too
				p.setPitch(lookPitch);
				turned = true;
			}
			if (clickSneak && !p.isSneaking()) {                            // a click never opens, switches or flips what it lands on
				net.sendPacket(new ClientCommandC2SPacket(p, ClientCommandC2SPacket.Mode.PRESS_SHIFT_KEY));
				p.setSneaking(true);
				sneaked = true;
			}
			PoxShapesApi.placing(pos.getX(), pos.getY(), pos.getZ());
			ownClick = true;
			ActionResult r;
			try { r = mc.interactionManager.interactBlock(p, Hand.MAIN_HAND, hit); } finally { ownClick = false; }
			if (!r.isAccepted()) return false;
			p.swingHand(Hand.MAIN_HAND);
			fresh.put(pos.asLong(), ticks);
			if (want.getBlock() instanceof net.minecraft.block.AbstractSignBlock) signAt = System.currentTimeMillis();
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
			if (ridingLook) {
				net.sendPacket(new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.LookAndOnGround(yaw, pitch, p.isOnGround()));
				ridingLook = false;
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

	/** Yaw / pitch that looks in a direction (0 down, 1 up, 2 north, 3 south, 4 west, 5 east; 100 + r: the yaw that turns a sign to rotation r). */
	static float[] rotationFor(int d) {
		if (d >= 100) return new float[]{(d - 100) * 22.5f - 180f, 0f};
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
