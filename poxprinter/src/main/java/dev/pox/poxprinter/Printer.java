package dev.pox.poxprinter;

import dev.poxshapes.api.PoxShapesApi;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.ChestType;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.block.enums.SlabType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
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

	private static long ticks;
	/** Places no click was found for lately (position -> tick to try every side and look again). */
	private static final java.util.Map<Long, Long> noWay = new java.util.HashMap<>();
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
	/** The look the server was told last, by whatever packet (`ClientConnectionMixin`); NaN: none yet. */
	private static volatile float toldYaw = Float.NaN, toldPitch = Float.NaN;
	/** That look was the printer's, not the player's. */
	private static volatile boolean toldOwn;

	public static void told(float yaw, float pitch) {
		if (Float.isNaN(toldYaw) || Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(yaw - toldYaw)) > 0.02f) Clicks.turned();
		toldYaw = yaw;
		toldPitch = pitch;
		toldOwn = lookDir >= 0 && Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(yaw - lookYaw)) < 0.02f;
	}

	/** The look the server has now (what a click without its own look is judged by). */
	static float[] serverLook(ClientPlayerEntity p) {
		return Float.isNaN(toldYaw) ? new float[]{p.getYaw(), p.getPitch()} : new float[]{toldYaw, toldPitch};
	}

	/** The server was told the printer's look and the player's own is another one. */
	public static boolean turned(ClientPlayerEntity p) { return toldOwn && !serverHas(p, p.getYaw(), p.getPitch()); }

	/** The server has this look. */
	private static boolean serverHas(ClientPlayerEntity p, float yaw, float pitch) {
		float[] l = serverLook(p);
		return Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(l[0] - yaw)) < 0.02f && Math.abs(l[1] - pitch) < 0.02f;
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
		if (net != null && turned(p)) {
			lookDir = -1;
			net.sendPacket(new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.LookAndOnGround(p.getYaw(), p.getPitch(), p.isOnGround()));
		}
		lookDir = -1;
	}

	private static final int[][] OFF = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

	public static void toggle(MinecraftClient mc) {
		on = !on;
		lookDir = -1;
		handPause = 0;
		Clicks.reset();
		Hotbar.reset();
		noWay.clear();
		printed = 0;
		lacking = null;
		waiting = null;
		if (mc.player != null) {
			mc.inGameHud.setOverlayMessage(net.minecraft.text.Text.literal(on ? "Printer on" : "Printer off")
				.styled(s -> s.withColor(on ? 0x34D399 : 0xA3A9B2)), false);
			if (Config.toggleSound) mc.player.playSound(net.minecraft.sound.SoundEvents.UI_BUTTON_CLICK.value(), 0.4f, on ? 1.4f : 0.9f);
		}
	}

	/** When the printer last put a sign down: the sign editor the game opens for it is closed again (the plan has no text). */
	private static long signAt;

	/** A block to print now: what, where, and how near its block is (Hotbar.rank). */
	private record Job(BlockPos pos, BlockState want, int rank) {}

	/** End of every client tick. */
	public static void tick(MinecraftClient mc) {
		ClientPlayerEntity p = mc.player;
		if (mc.currentScreen instanceof net.minecraft.client.gui.screen.ingame.AbstractSignEditScreen && System.currentTimeMillis() - signAt < 3000) {
			mc.currentScreen.close();
			signAt = 0;
		}
		if (!on || p == null || mc.world == null || mc.interactionManager == null || mc.getNetworkHandler() == null) { lookDir = -1; return; }
		Clicks.tick(mc);
		Hotbar.tick(p);
		if (mc.currentScreen != null || p.isSpectator() || p.isUsingItem()) { lookDir = -1; return; }
		// the player uses or hits something by hand: the printer keeps still for a second, so a chest opens at the first
		// click and nothing of the printer's (look, sneak, hand) gets in between
		if (mc.options.useKey.isPressed()) handPause = 20;
		else if (mc.options.attackKey.isPressed()) handPause = Math.max(handPause, 10);
		if (handPause > 0) { handPause--; lookDir = -1; waiting = "Paused while you use things"; return; }
		// riding (a mount, a flying Pokemon ...): the game sends the real look every tick and sneak means "get off" /
		// "go down", so no sneaking, and a look is sent right around its click only
		riding = p.hasVehicle();
		if (riding) lookDir = -1;
		ticks++;
		if (noWay.size() > 2048) noWay.clear();
		if (Clicks.jammed()) { waiting = "Waiting for the server"; return; }
		if (!Clicks.ready()) return;
		double reach = Math.min(Config.reach, p.getBlockInteractionRange());
		Vec3d eye = p.getEyePos();
		List<PoxShapesApi.Spot> spots = PoxShapesApi.missingNear(eye.x, eye.y, eye.z, reach, 512);
		// what is in the hand first, then what is in the hotbar, and only then something out of the inventory: every
		// change of the block costs the server's answer time
		java.util.Map<Item, Integer> ranks = new java.util.HashMap<>();
		List<Job> jobs = new java.util.ArrayList<>();
		boolean refused = false, answer = false;
		for (PoxShapesApi.Spot s : spots) {
			BlockState want = s.state();
			if (want.contains(Properties.SLAB_TYPE) && want.get(Properties.SLAB_TYPE) == SlabType.DOUBLE)
				want = want.with(Properties.SLAB_TYPE, SlabType.BOTTOM);   // double slab: first the lower one, then the second on it
			if (skip(want)) continue;
			BlockPos pos = new BlockPos(s.x(), s.y(), s.z());
			if (!Clicks.free(pos.asLong())) { if (Clicks.refusedOften(pos.asLong())) refused = true; continue; }
			if (!want.canPlaceAt(mc.world, pos)) continue;                // a torch without its wall yet ...: later
			if (inTheWay(mc, p, pos, want)) continue;
			if (!carried(mc, pos, want)) { answer = true; continue; }
			if (otherHalfFirst(mc, pos, want)) continue;
			jobs.add(new Job(pos, want, ranks.computeIfAbsent(want.getBlock().asItem(), i -> Hotbar.rank(p, i))));
		}
		Hotbar.BUSY.clear();
		jobs.sort(java.util.Comparator.comparingInt(Job::rank));             // (keeps lowest, nearest first within each)
		Set<Block> none = new HashSet<>();
		String lack = null;
		int done = 0;
		boolean lookWanted = false;
		int nextLook = -1;
		float nextPitch = 0;
		boolean headWaits = false;
		int tries = 48;                                                     // spots per tick that may try every side and look
		for (Job j : jobs) {
			if (!Clicks.ready()) break;
			BlockState want = j.want;
			Block b = want.getBlock();
			if (none.contains(b)) continue;
			if (j.rank == 3) { none.add(b); if (lack == null) lack = b.getName().getString(); continue; }
			if (j.rank == 2 && (done > 0 || nextLook >= 0) && p.isCreative()) break;
			BlockPos pos = j.pos;
			int[] side = new int[1], lk = {Config.turn ? PoxShapesApi.placeHow(want)[0] : -1};
			boolean every = tries > 0 && noWay.getOrDefault(pos.asLong(), 0L) <= ticks;
			unsure = false;
			BlockPos np = neighbour(mc, pos, want, side, lk, every);
			if (np == null) {                                             // nothing to click on yet that gives the right block
				if (unsure) { answer = true; if (j.rank < 2) Hotbar.BUSY.add(b.asItem()); }
				else if (every) { tries--; noWay.put(pos.asLong(), ticks + 6); }
				continue;
			}
			noWay.remove(pos.asLong());
			if (j.rank < 2) Hotbar.BUSY.add(b.asItem());
			int look = lk[0];
			float[] rot = look < 0 ? serverLook(p) : look == lookDir ? new float[]{lookYaw, lookPitch} : lookFor(p, look, pos);
			// out of the inventory as soon as it is known what comes next; the rest of the hotbar goes on meanwhile
			if (j.rank == 2 && !p.isCreative()) { if (Hotbar.hold(mc, b, true) == 0) break; continue; }
			if (look >= 0 && !riding) {
				lookWanted = true;
				if (look != lookDir || lookSent < 1) {                     // the server has to see this look first
					if (nextLook < 0 && look != lookDir) { nextLook = look; nextPitch = rot[1]; }
					continue;
				}
				if (!serverHas(p, lookYaw, lookPitch)) {                   // a teleport (or another mod) has turned the player since: once more
					mc.getNetworkHandler().sendPacket(new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.LookAndOnGround(lookYaw, lookPitch, p.isOnGround()));
					break;
				}
			}
			int hold = Hotbar.hold(mc, b, true);
			if (hold <= 0) { none.add(b); answer |= hold == 0; continue; }
			if (byHead(mc, p, want, np, side[0], pos, rot) && !Clicks.headTurned()) { headWaits = !riding; answer = true; continue; }
			if (place(mc, pos, want, np, side[0], look, rot)) done++;
		}
		if (headWaits) { if (done == 0) Clicks.askHead(mc); }               // (the look stays until they are placed)
		else if (nextLook >= 0 && (lookDir < 0 || done == 0)) {
			lookDir = nextLook;
			lookYaw = Float.isNaN(rotationFor(nextLook)[0]) ? p.getYaw() : rotationFor(nextLook)[0];
			lookPitch = nextPitch;
			lookSent = 0;
		} else if (!lookWanted) lookDir = -1;
		if (Clicks.ready()) {
			int r = secondClicks(mc, p, eye, reach, none, done > 0 || nextLook >= 0);
			if (r > 0) done++;
			else if (r < 0) answer = true;
			if (lack == null && lackSecond != null) lack = lackSecond;
		}
		lacking = lack;
		String picking = Hotbar.picking();
		waiting = done > 0 ? null : picking != null ? "Taking " + picking + " out of the inventory" : lack != null ? "No " + lack + " in the inventory"
			: refused ? "The server turns blocks down here" : answer ? "Waiting for the server" : spots.isEmpty() ? "Nothing to print in reach" : "Waiting for blocks to build on";
	}

	private static String lackSecond;

	/**
	 * Blocks that need more than one click: a single slab where the plan wants a double one, candles, pickles, eggs,
	 * petals and snow until there are enough, a door, trapdoor or fence gate that is shut where the plan has it open (or the
	 * other way round), the delay of a repeater, the mode of a comparator, the note of a note block.
	 * @return 1 clicked, -1 something waits for the server, 0 nothing to do
	 */
	private static int secondClicks(MinecraftClient mc, ClientPlayerEntity p, Vec3d eye, double reach, Set<Block> none, boolean busy) {
		lackSecond = null;
		int rr = (int) Math.ceil(reach), result = 0;
		BlockPos.Mutable q = new BlockPos.Mutable();
		BlockPos fetch = null;
		BlockState fetchState = null;
		for (int y = (int) Math.floor(eye.y) - rr; y <= (int) Math.floor(eye.y) + rr; y++) {
			for (int x = (int) Math.floor(eye.x) - rr; x <= (int) Math.floor(eye.x) + rr; x++) {
				for (int z = (int) Math.floor(eye.z) - rr; z <= (int) Math.floor(eye.z) + rr; z++) {
					if (!Clicks.ready()) return result;
					q.set(x, y, z);
					BlockState real = mc.world.getBlockState(q);
					if (real.isAir()) continue;
					var more = moreOf(real);
					var turn = more != null ? null : switchOf(real);
					if (more == null && turn == null) continue;
					if (eye.squaredDistanceTo(x + 0.5, y + 0.5, z + 0.5) > reach * reach) continue;
					BlockState want = PoxShapesApi.plannedAt(x, y, z);
					if (want == null || want.getBlock() != real.getBlock()) continue;
					if (turn != null) {
						if (!want.contains(turn) || want.get(turn).equals(real.get(turn))) continue;
						if (real.getBlock() instanceof net.minecraft.block.DoorBlock && !want.get(Properties.OPEN)) continue;   // never shuts a door the player has just opened
						if (!Clicks.free(q.asLong())) { result = result == 0 ? -1 : result; continue; }
						if (click(mc, q.toImmutable(), real, Direction.UP, 0.5, false)) result = 1;
						continue;
					}
					if (!needsMore(want, real, more) || none.contains(real.getBlock())) continue;
					if (!Clicks.free(q.asLong())) { result = result == 0 ? -1 : result; continue; }   // the first click has to be on the server first
					int rank = Hotbar.rank(p, real.getBlock().asItem());
					if (rank == 3) { none.add(real.getBlock()); if (lackSecond == null) lackSecond = real.getBlock().getName().getString(); continue; }
					if (rank == 2) { if (fetch == null) { fetch = q.toImmutable(); fetchState = real; } continue; }
					if (Hotbar.hold(mc, real.getBlock(), false) == 1 && addOne(mc, q.toImmutable(), real)) result = 1;
				}
			}
		}
		if (fetch != null && result <= 0 && !busy) {
			int h = Hotbar.hold(mc, fetchState.getBlock(), true);
			if (h == 1 && addOne(mc, fetch, fetchState)) return 1;
			if (h == 0) return -1;
		}
		return result;
	}

	/** The property that grows with every further block of its kind clicked onto it, or null. */
	private static net.minecraft.state.property.Property<?> moreOf(BlockState st) {
		if (st.contains(Properties.SLAB_TYPE)) return st.get(Properties.SLAB_TYPE) == SlabType.DOUBLE ? null : Properties.SLAB_TYPE;
		for (var k : COUNTS) if (st.contains(k) && st.getBlock().asItem() != Items.AIR) return k;
		return null;
	}

	private static final net.minecraft.state.property.IntProperty[] COUNTS = {Properties.CANDLES, Properties.PICKLES, Properties.LAYERS, Properties.EGGS, Properties.FLOWER_AMOUNT};

	private static boolean needsMore(BlockState want, BlockState real, net.minecraft.state.property.Property<?> k) {
		if (!want.contains(k)) return false;
		if (k == Properties.SLAB_TYPE) return want.get(Properties.SLAB_TYPE) == SlabType.DOUBLE;
		return want.get((net.minecraft.state.property.IntProperty) k) > real.get((net.minecraft.state.property.IntProperty) k);
	}

	/** The property an empty click on the block changes, or null. */
	private static net.minecraft.state.property.Property<?> switchOf(BlockState st) {
		Block b = st.getBlock();
		if ((b instanceof net.minecraft.block.TrapdoorBlock || b instanceof net.minecraft.block.FenceGateBlock) && b != net.minecraft.block.Blocks.IRON_TRAPDOOR) return Properties.OPEN;
		if (b instanceof net.minecraft.block.DoorBlock && b != net.minecraft.block.Blocks.IRON_DOOR && st.get(Properties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER) return Properties.OPEN;
		if (b == net.minecraft.block.Blocks.REPEATER) return Properties.DELAY;
		if (b == net.minecraft.block.Blocks.COMPARATOR) return Properties.COMPARATOR_MODE;
		if (b == net.minecraft.block.Blocks.DAYLIGHT_DETECTOR) return Properties.INVERTED;
		if (b == net.minecraft.block.Blocks.NOTE_BLOCK) return Properties.NOTE;
		return null;
	}

	/** One more of the same onto it: the second slab on the open side of the first, else a click on the top (never sneaking: that would put it beside). */
	private static boolean addOne(MinecraftClient mc, BlockPos pos, BlockState real) {
		if (!mc.player.getMainHandStack().isOf(real.getBlock().asItem())) return false;
		boolean slab = real.contains(Properties.SLAB_TYPE);
		Direction side = slab && real.get(Properties.SLAB_TYPE) != SlabType.BOTTOM ? Direction.DOWN : Direction.UP;
		return click(mc, pos, real, side, 0.5, true);
	}

	/** A click without sneak on a block that is there. */
	private static boolean click(MinecraftClient mc, BlockPos pos, BlockState real, Direction side, double hy, boolean puts) {
		ClientPlayerEntity p = mc.player;
		if (p.isSneaking() && !real.contains(Properties.SLAB_TYPE)) return false;
		BlockHitResult hit = new BlockHitResult(new Vec3d(pos.getX() + 0.5, pos.getY() + hy, pos.getZ() + 0.5), side, pos, false);
		if (puts) PoxShapesApi.placing(pos.getX(), pos.getY(), pos.getZ());
		return send(mc, p, hit, pos, real, puts);
	}

	/** The click itself; it counts until the server has answered it (Clicks). */
	private static boolean send(MinecraftClient mc, ClientPlayerEntity p, BlockHitResult hit, BlockPos pos, BlockState before, boolean puts) {
		int number = Clicks.number();
		ownClick = true;
		ActionResult r;
		try { r = mc.interactionManager.interactBlock(p, Hand.MAIN_HAND, hit); } finally { ownClick = false; }
		Clicks.sent(mc, pos, before, number, puts);
		if (!r.isAccepted()) return false;
		p.swingHand(Hand.MAIN_HAND);
		return true;
	}

	/** Somebody stands where the block has to go (the server would turn it down). */
	private static boolean inTheWay(MinecraftClient mc, ClientPlayerEntity p, BlockPos pos, BlockState want) {
		var shape = want.getCollisionShape(mc.world, pos);
		if (shape.isEmpty()) return false;
		return p.getBoundingBox().intersects(new Box(pos)) || !mc.world.canPlace(want, pos, net.minecraft.block.ShapeContext.absent());
	}

	/**
	 * Blocks that hang, stand or lean on others only when the server has all blocks around them; things that fall only on a
	 * block that is surely there - else they end up somewhere else.
	 */
	private static boolean carried(MinecraftClient mc, BlockPos pos, BlockState want) {
		Block b = want.getBlock();
		if (b instanceof net.minecraft.block.FallingBlock) {
			BlockPos d = pos.down();
			return !Clicks.open(d.asLong()) && !net.minecraft.block.FallingBlock.canFallThrough(mc.world.getBlockState(d));
		}
		if (want.contains(Properties.CHEST_TYPE) && want.contains(Properties.HORIZONTAL_FACING)) {
			// what the chests left and right of it have joined to has to be sure, so the clicks beside those count too
			Direction f = want.get(Properties.HORIZONTAL_FACING);
			return !Clicks.openAround(pos) && !Clicks.openAround(pos.offset(f.rotateYClockwise())) && !Clicks.openAround(pos.offset(f.rotateYCounterclockwise()));
		}
		if (b instanceof net.minecraft.block.AbstractChestBlock<?> || leans(mc, want)) return !Clicks.openAround(pos);
		return true;
	}

	/**
	 * Without sneak (riding, or switched off) a chest joins whatever single chest stands beside it, the one on its
	 * clockwise side first. So the right half of a pair is always put down first: then the left one can only join that.
	 */
	private static boolean otherHalfFirst(MinecraftClient mc, BlockPos pos, BlockState want) {
		if (Config.sneak && !riding || !want.contains(Properties.CHEST_TYPE) || want.get(Properties.CHEST_TYPE) != ChestType.LEFT) return false;
		BlockPos half = pos.offset(ChestBlock.getFacing(want));
		if (!mc.world.getBlockState(half).isReplaceable()) return false;
		BlockState o = PoxShapesApi.plannedAt(half.getX(), half.getY(), half.getZ());
		return o != null && o.getBlock() == want.getBlock() && o.get(Properties.CHEST_TYPE) == ChestType.RIGHT
			&& o.get(Properties.HORIZONTAL_FACING) == want.get(Properties.HORIZONTAL_FACING);
	}

	/** Alone until the other half of the pair stands there, then joined to that one: never to the chest of another pair beside it. */
	private static boolean chestFits(MinecraftClient mc, BlockState want, BlockState got, BlockPos pos) {
		ChestType w = want.get(Properties.CHEST_TYPE);
		if (w != ChestType.SINGLE) {
			BlockState o = mc.world.getBlockState(pos.offset(ChestBlock.getFacing(want)));
			if (o.getBlock() != want.getBlock() || o.get(Properties.CHEST_TYPE) != ChestType.SINGLE
				|| o.get(Properties.HORIZONTAL_FACING) != want.get(Properties.HORIZONTAL_FACING)) w = ChestType.SINGLE;
		}
		// two single chests side by side cannot be placed without sneak: with the setting off better so than not at all
		return got.get(Properties.CHEST_TYPE) == w || soft && !Config.sneak && !riding && want.get(Properties.CHEST_TYPE) == ChestType.SINGLE;
	}

	private static final java.util.Map<BlockState, Boolean> LEANS = new java.util.IdentityHashMap<>();

	/** The block cannot stand in the open air (torches, rails, carpets, doors, lanterns ...). */
	private static boolean leans(MinecraftClient mc, BlockState want) {
		return LEANS.computeIfAbsent(want, w -> {
			try { return !w.canPlaceAt(mc.world, new BlockPos(0, mc.world.getTopY() + 8, 0)); } catch (Exception e) { return true; }
		});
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

	/** Where on the neighbour's side the click goes. */
	private static Vec3d hitPoint(BlockPos np, int side, BlockState want) {
		int[] so = OFF[side];
		double hx = np.getX() + 0.5 + so[0] * 0.5, hy = np.getY() + 0.5 + so[1] * 0.5, hz = np.getZ() + 0.5 + so[2] * 0.5;
		if (so[1] == 0) hy = np.getY() + PoxShapesApi.placeHeight(want);
		else { hx += clickDx; hz += clickDz; }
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
		soft = false;
		BlockPos q = tryClicks(mc, p, pos, want, order, look[0], hy, side);
		if (q != null || !everyWay) return q;
		q = anyClick(mc, p, pos, want, looks, look, hy, side);
		if (q != null || unsure || !hasSoft(want)) return q;
		// a door whose hinge its walls decide, a rail that can only lie one way here ...: better so than not at all
		soft = true;
		try { return anyClick(mc, p, pos, want, looks, look, hy, side); } finally { soft = false; }
	}

	/** Every side with every look, then the empty place itself. */
	private static BlockPos anyClick(MinecraftClient mc, ClientPlayerEntity p, BlockPos pos, BlockState want, int[] looks, int[] look, double hy, int[] side) {
		BlockPos q;
		// the usual click has nothing to click on (a trapdoor with no block behind it, ...): every side, every look
		java.util.List<Integer> all = java.util.List.of(0, 1, 2, 3, 4, 5);
		for (int l : looks) {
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

	/**
	 * Pistons, dispensers, observers ... go by where the player's head points, and on the server the head follows the look
	 * only with the player's next tick there: a click right behind the look (both often arrive together) would
	 * still turn them the old way. So they wait until the server has surely had that tick (Clicks.headTurned).
	 */
	private static boolean byHead(MinecraftClient mc, ClientPlayerEntity p, BlockState want, BlockPos np, int side, BlockPos pos, float[] rot) {
		if (!want.contains(Properties.FACING) && !want.contains(Properties.ORIENTATION)) return false;
		ItemStack stack = new ItemStack(want.getBlock());
		for (int t = 90; t < 360; t += 90) if (!predicts(mc, p, stack, np, side, want, pos, new float[]{rot[0] + t, rot[1]}, clickSneak)) return true;
		return false;
	}

	/** The first of these sides whose click, with this look, puts exactly the wanted block there. */
	private static BlockPos tryClicks(MinecraftClient mc, ClientPlayerEntity p, BlockPos pos, BlockState want, java.util.List<Integer> order, int look, double hy, int[] side) {
		float[] rot = look < 0 ? serverLook(p) : look == lookDir ? new float[]{lookYaw, lookPitch} : lookFor(p, look, pos);
		ItemStack stack = new ItemStack(want.getBlock());
		for (int d : order) {
			if (hy > 0.6 && d == 0) continue;                              // upper half: never on top of the block below
			BlockPos q = pos.add(OFF[d][0], OFF[d][1], OFF[d][2]);
			BlockState st = mc.world.getBlockState(q);
			if (st == null || st.isAir() || st.isReplaceable()) continue;
			if (st.getOutlineShape(mc.world, q).isEmpty()) continue;
			int s = d ^ 1;
			if (!predictsEither(mc, p, stack, q, s, want, pos, rot, opens(mc, q))) continue;
			if (Clicks.open(q.asLong()) && !sameBelongsThere(mc, q, want)) { unsure = true; continue; }   // the server may not have it yet
			side[0] = s;
			return q;
		}
		return null;
	}

	/** A click was found, but the block to click on is not sure to be on the server yet. */
	private static boolean unsure;

	/**
	 * If the block to click on is missing on the server after all, the click lands in its empty place. That does no harm
	 * when the same plain block belongs there too (a wall, a pillar of one kind): so those go up without waiting.
	 */
	private static boolean sameBelongsThere(MinecraftClient mc, BlockPos q, BlockState want) {
		Block b = want.getBlock();
		if (b instanceof net.minecraft.block.FallingBlock || mc.world.getBlockState(q) != want || PoxShapesApi.plannedAt(q.getX(), q.getY(), q.getZ()) != want) return false;
		return want.isFullCube(mc.world, q) && !want.hasBlockEntity() && !want.contains(Properties.FACING) && !want.contains(Properties.HORIZONTAL_FACING);
	}

	/** Blocks the plan wants turned a way the surroundings may not allow: tried exactly first, then without these. */
	private static boolean soft;

	private static boolean hasSoft(BlockState want) {
		return want.contains(Properties.DOOR_HINGE) || want.contains(Properties.CHEST_TYPE) && !Config.sneak || railTurn(want) != null;
	}

	/** north_south / east_west of a straight, flat rail, else null (corners and slopes come from the rails around it). */
	private static net.minecraft.block.enums.RailShape railTurn(BlockState st) {
		var s = st.contains(Properties.RAIL_SHAPE) ? st.get(Properties.RAIL_SHAPE) : st.contains(Properties.STRAIGHT_RAIL_SHAPE) ? st.get(Properties.STRAIGHT_RAIL_SHAPE) : null;
		return s == net.minecraft.block.enums.RailShape.NORTH_SOUTH || s == net.minecraft.block.enums.RailShape.EAST_WEST ? s : null;
	}

	private static boolean softFits(BlockState want, BlockState got) {
		if (want.contains(Properties.DOOR_HINGE) && got.get(Properties.DOOR_HINGE) != want.get(Properties.DOOR_HINGE)) return false;
		if (railTurn(want) != null && railTurn(got) != railTurn(want)) return false;
		return true;
	}

	private static final net.minecraft.state.property.Property<?>[] KEY = {Properties.FACING, Properties.HORIZONTAL_FACING, Properties.HOPPER_FACING,
		Properties.AXIS, Properties.HORIZONTAL_AXIS, Properties.BLOCK_HALF, Properties.SLAB_TYPE, Properties.BLOCK_FACE, Properties.ORIENTATION,
		Properties.HANGING, Properties.ATTACHMENT, Properties.DOUBLE_BLOCK_HALF, Properties.ROTATION, Properties.ATTACHED, Properties.VERTICAL_DIRECTION};

	/** Sneak with the click being placed now (set by `predictsEither`, used by `place`). */
	private static boolean clickSneak = true;
	/** Where on the side that click goes (a door's hinge goes by the half of the block clicked on). */
	private static double clickDx, clickDz;
	private static final double[][] MIDDLE = {{0, 0}}, AROUND = {{0, 0}, {0.3, 0}, {-0.3, 0}, {0, 0.3}, {0, -0.3}};
	/** The player rides something this tick. */
	private static boolean riding;
	/**
	 * Riding: the look this click needs and the player's own {yaw, pitch, yaw, pitch}. Both go out around the click in one
	 * go (ClientConnectionMixin), so the server cannot turn the rider back with the mount in between.
	 */
	public static float[] ridingLook;

	/**
	 * The click with sneak (as usual), else - when the clicked block cannot be opened or switched - without it (a
	 * hanging sign hangs straight under a full block only when one does not sneak). Remembers which in clickSneak.
	 */
	private static boolean predictsEither(MinecraftClient mc, ClientPlayerEntity p, ItemStack stack, BlockPos q, int side, BlockState want, BlockPos pos, float[] rot, boolean opens) {
		for (double[] v : want.contains(Properties.DOOR_HINGE) && side < 2 ? AROUND : MIDDLE) {
			clickDx = v[0];
			clickDz = v[1];
			if (predictsSneak(mc, p, stack, q, side, want, pos, rot, opens)) return true;
		}
		return false;
	}

	private static boolean predictsSneak(MinecraftClient mc, ClientPlayerEntity p, ItemStack stack, BlockPos q, int side, BlockState want, BlockPos pos, float[] rot, boolean opens) {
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
			if (want.contains(Properties.CHEST_TYPE) && !chestFits(mc, want, got, pos)) return false;
			return soft || softFits(want, got);
		} catch (Exception e) {
			return true;                                                   // a block that cannot be tried: as before
		} finally {
			p.setYaw(yaw);
			p.setPitch(pitch);
		}
	}

	/** Pitch that looks at the block (for horizontal looks), so the look also points at what is placed. */
	private static float aimPitch(ClientPlayerEntity p, int look, BlockPos pos) {
		if (look <= 1) return rotationFor(look)[1];
		Vec3d eye = p.getEyePos();
		double dx = pos.getX() + 0.5 - eye.x, dy = pos.getY() + 0.5 - eye.y, dz = pos.getZ() + 0.5 - eye.z;
		return (float) Math.max(-89, Math.min(89, -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)))));
	}

	private static boolean place(MinecraftClient mc, BlockPos pos, BlockState want, BlockPos np, int side, int look, float[] rot) {
		ClientPlayerEntity p = mc.player;
		if (!p.getMainHandStack().isOf(want.getBlock().asItem())) return false;   // never with another block in the hand
		BlockHitResult hit = new BlockHitResult(hitPoint(np, side, want), Direction.byId(side), np, false);
		float yaw = p.getYaw(), pitch = p.getPitch();
		boolean turned = false, sneaked = false, stood = false;
		boolean key = p.input.sneaking;
		ridingLook = null;
		var net = mc.getNetworkHandler();
		try {
			// also when the last look told would do: a mount turns its rider back towards its own front on the server, without a word
			if (riding && (look >= 0 || turned(want))) {
				ridingLook = new float[]{rot[0], rot[1], yaw, pitch};
			}
			p.setYaw(rot[0]);                                              // the look the server has: the game's own guess of the result uses it too
			p.setPitch(rot[1]);
			turned = true;
			if (clickSneak && !p.isSneaking()) {                            // a click never opens, switches or flips what it lands on
				net.sendPacket(new ClientCommandC2SPacket(p, ClientCommandC2SPacket.Mode.PRESS_SHIFT_KEY));
				p.setSneaking(true);
				sneaked = true;
			} else if (!clickSneak && p.isSneaking() && !riding) {           // the sneak key is held, but this click needs to go without
				net.sendPacket(new ClientCommandC2SPacket(p, ClientCommandC2SPacket.Mode.RELEASE_SHIFT_KEY));
				stood = true;
			}
			if (sneaked || stood) p.input.sneaking = clickSneak;             // (so the game's own guess is the server's result)
			PoxShapesApi.placing(pos.getX(), pos.getY(), pos.getZ());
			if (!send(mc, p, hit, pos, mc.world.getBlockState(pos), true)) return false;
			if (want.getBlock() instanceof net.minecraft.block.AbstractSignBlock) signAt = System.currentTimeMillis();
			return true;
		} finally {
			p.input.sneaking = key;
			if (sneaked) {
				p.setSneaking(false);
				net.sendPacket(new ClientCommandC2SPacket(p, ClientCommandC2SPacket.Mode.RELEASE_SHIFT_KEY));
			} else if (stood) net.sendPacket(new ClientCommandC2SPacket(p, ClientCommandC2SPacket.Mode.PRESS_SHIFT_KEY));
			if (turned) {
				p.setYaw(yaw);
				p.setPitch(pitch);
			}
			ridingLook = null;                                             // (nothing was sent)
		}
	}

	/** Blocks that face by the look of whoever places them. */
	private static boolean turned(BlockState st) {
		return st.contains(Properties.HORIZONTAL_FACING) || st.contains(Properties.FACING) || st.contains(Properties.ROTATION) || st.contains(Properties.ORIENTATION)
			|| st.contains(Properties.HORIZONTAL_AXIS);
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
