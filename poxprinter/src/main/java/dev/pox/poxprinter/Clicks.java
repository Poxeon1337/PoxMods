package dev.pox.poxprinter;

import dev.pox.poxprinter.mixin.ClientWorldAccessor;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.PlaceableOnWaterItem;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The printer's clicks until the server has answered them. The game shows a block the moment it is clicked; whether it
 * is really there only the server knows. Every click carries a number and the server sends back the number it has got
 * to; from then on the game's world is the server's again. So nothing has to be guessed from the ping: a block counts
 * (and carries the next one) once its click is answered and it is still there, else the place is tried again after a
 * pause that grows each time.
 *
 * It also keeps the pace: by real time (a game that hung for a moment does not send ten clicks at once - many servers
 * throw away more than 8 within 300 ms without a word), and slower for a while when the server turns many down.
 */
public final class Clicks {
	private Clicks() {}

	/** A click on its way: what stood there before, its number, the hotbar slot used, and if it puts a new block. */
	record Click(long pos, BlockState before, int seq, int slot, long at, boolean block) {}

	/** A place the server turned down: how often, when to try again, and not counted for the pace yet. */
	private static final class Refused {
		int times;
		long until, sent;
		BlockState before;
		boolean fresh, block;
	}

	private static final Map<Long, Click> OPEN = new LinkedHashMap<>();
	private static final Map<Long, Refused> REFUSED = new HashMap<>();
	private static ClientWorld world;
	private static boolean answers;
	private static long lastClick, lastProbe;
	private static int probes;
	/** Answer time of the server, smoothed (ms). */
	private static double answerTime = 150;

	/** The last clicks (ms): at most PER_WINDOW within WINDOW ms leave the game. */
	private static final int PER_WINDOW = 7, WINDOW = 320;
	private static final long[] TIMES = new long[PER_WINDOW];
	private static int timesAt;
	private static double budget;
	private static long budgetAt;

	/** Blocks a second right now: the setting, or less when the server turned too many down. */
	static double rate = 20;
	/** The pace that was too much for the server (0: none yet). */
	private static double ceiling;
	private static int good, bad;
	private static long judgedFrom;
	/** Clicks the server turned down since the printer was switched on. */
	public static int turnedDown;

	/** The number of the last click before the server was told another direction to look in, and when; true once a later one is answered. */
	private static int turnedAfter = -1;
	private static long turnedAt;
	private static boolean head;

	/** The server is being told another direction to look in (Printer.told). */
	static void turned() {
		head = false;
		turnedAt = now();
		ClientWorld w = MinecraftClient.getInstance().world;
		turnedAfter = w == null ? -1 : ((ClientWorldAccessor) w).poxprinter$pending().getSequence();
	}

	/** The player's head points there on the server too: it answers clicks in its tick for the player, right before the head turns. */
	static boolean headTurned() { return head || !answers && now() - turnedAt > 1500; }

	/** Nothing else to click that would tell: an empty use of the hand, answered like a click. */
	static void askHead(MinecraftClient mc) {
		if (head || number() != turnedAfter && now() - lastProbe < 1500) return;
		probe(mc, now());
	}

	private static long now() { return System.nanoTime() / 1_000_000L; }

	/** The printer was switched on or off (clicks on their way stay known). */
	static void reset() {
		REFUSED.clear();
		budget = 0;
		budgetAt = now();
		rate = Config.speed;
		ceiling = 0;
		good = bad = 0;
		judgedFrom = 0;
		turnedDown = 0;
	}

	/** Every tick while the printer is on, also while it pauses. */
	static void tick(MinecraftClient mc) {
		if (world != mc.world) {                                            // another world or server: nothing known of it yet
			int t = turnedDown;
			reset();
			turnedDown = t;
			OPEN.clear();
			answers = head = false;
			probes = 0;
			answerTime = 150;
			world = mc.world;
		}
		long now = now();
		budget = Math.min(budget + (now - budgetAt) / 1000.0 * Math.min(rate, Config.speed), 2);
		budgetAt = now;
		for (Iterator<Map.Entry<Long, Refused>> it = REFUSED.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Long, Refused> e = it.next();
			Refused r = e.getValue();
			if (r.fresh && now >= r.until) {
				r.fresh = false;
				if (world.getBlockState(BlockPos.fromLong(e.getKey())) != r.before) {   // it came a little after the answer
					if (r.block) Printer.printed++;
					judge(r.sent, true);
					it.remove();
					continue;
				}
				turnedDown++;
				if (r.times == 1) judge(r.sent, false);                     // the same place again and again says nothing about the pace
			}
			if (now - r.until > 30000) it.remove();
		}
		if (OPEN.isEmpty()) { probes = 0; return; }
		Click first = OPEN.values().iterator().next();
		long age = now - first.at;
		// no answer and nothing else on the way: the click may have been thrown away, and the game would show a block
		// for ever that is not there. An empty use of the hand makes the server answer
		if (age > Math.max(1500, 4 * answerTime) && now - lastClick > 1200 && now - lastProbe > 2000 && probes < 3) { probes++; probe(mc, now); }
		if (age > (answers ? 15000 : 3000)) {                               // a server that never answers: by time then
			List<Click> late = new ArrayList<>();
			for (Click c : OPEN.values()) if (now - c.at > 1000) late.add(c);
			for (Click c : late) settle(c, now);
		}
	}

	private static void probe(MinecraftClient mc, long now) {
		ClientPlayerEntity p = mc.player;
		if (mc.currentScreen != null || p.isUsingItem() || Printer.handPause > 0) return;
		ItemStack s = p.getMainHandStack();
		if (!s.isEmpty() && (!(s.getItem() instanceof BlockItem) || s.getItem() instanceof PlaceableOnWaterItem || s.contains(DataComponentTypes.FOOD))) return;
		lastProbe = now;
		float yaw = p.getYaw(), pitch = p.getPitch();
		float[] look = Printer.serverLook(p);                               // (this packet carries a look too: the one the server has)
		p.setYaw(look[0]);
		p.setPitch(look[1]);
		Printer.ownClick = true;
		try { mc.interactionManager.interactItem(p, Hand.MAIN_HAND); } finally {
			Printer.ownClick = false;
			p.setYaw(yaw);
			p.setPitch(pitch);
		}
	}

	/** The server has worked through all clicks up to this number (`ClientWorldMixin`, right after the game's own part). */
	public static void answered(ClientWorld w, int seq) {
		if (w != world) return;
		long now = now();
		answers = true;
		if (seq > turnedAfter) head = true;
		probes = 0;
		List<Click> done = new ArrayList<>();
		for (Click c : OPEN.values()) if (c.seq <= seq) done.add(c);
		for (Click c : done) {
			answerTime += (now - c.at - answerTime) * 0.1;
			settle(c, now);
		}
	}

	private static void settle(Click c, long now) {
		OPEN.remove(c.pos);
		if (world.getBlockState(BlockPos.fromLong(c.pos)) != c.before) {
			REFUSED.remove(c.pos);
			if (c.block) Printer.printed++;
			judge(c.at, true);
			return;
		}
		Refused r = REFUSED.computeIfAbsent(c.pos, k -> new Refused());
		r.times++;
		r.fresh = true;
		r.before = c.before;
		r.block = c.block;
		r.sent = c.at;
		r.until = now + Math.min(8000, 250L << Math.min(5, r.times - 1));
	}

	/** Counts answered clicks and finds the pace this server takes. */
	private static void judge(long sent, boolean ok) {
		if (sent < judgedFrom) return;                                      // still from before the pace changed
		if (ok) good++; else bad++;
		int n = good + bad;
		if (n < 16) return;
		if (bad * 4 >= n) {
			ceiling = Math.min(rate, Config.speed) * 0.9;
			rate = Math.max(3, Math.min(rate, Config.speed) * 0.7);
			judgedFrom = now();
		} else if (bad * 10 < n && rate < Config.speed) rate = Math.min(Config.speed, rate < ceiling ? Math.min(ceiling, rate * 1.25) : rate + 0.5);
		good = bad = 0;
	}

	/** The pace is below the setting because the server turned too much down. */
	static boolean slowed() { return rate < Config.speed - 0.5; }

	/** May a click leave now? */
	static boolean ready() { return budget >= 1 && now() - TIMES[timesAt] >= WINDOW; }

	/** So many clicks without an answer: the server (or the line) hangs, wait for it. */
	static boolean jammed() { return OPEN.size() >= 40; }

	/** The server has not answered a click on this place yet. */
	static boolean open(long pos) { return OPEN.containsKey(pos); }

	/** Any of the six neighbours (or the place itself) still waits for its answer. */
	static boolean openAround(BlockPos p) {
		if (OPEN.isEmpty()) return false;
		return open(p.asLong()) || open(p.down().asLong()) || open(p.up().asLong()) || open(p.north().asLong()) || open(p.south().asLong())
			|| open(p.west().asLong()) || open(p.east().asLong());
	}

	/** Clicks with the block of this hotbar slot the server has not answered yet. */
	static int openWith(int slot) {
		int n = 0;
		for (Click c : OPEN.values()) if (c.slot == slot) n++;
		return n;
	}

	/** May this place be clicked (no click on its way, not just turned down)? */
	static boolean free(long pos) {
		if (OPEN.containsKey(pos)) return false;
		Refused r = REFUSED.get(pos);
		return r == null || now() >= r.until;
	}

	/** Places the server turned down several times and that are still empty. */
	static boolean refusedOften(long pos) {
		Refused r = REFUSED.get(pos);
		return r != null && r.times >= 4;
	}

	/** Number of the last click of the game (any click). */
	static int number() { return ((ClientWorldAccessor) world).poxprinter$pending().getSequence(); }

	/** A click of the printer has left: {@code numberBefore} is the number before it. */
	static void sent(MinecraftClient mc, BlockPos pos, BlockState before, int numberBefore, boolean block) {
		int seq = number();
		if (seq == numberBefore) return;                                    // the game did not send it
		long now = now();
		budget--;
		TIMES[timesAt] = now;
		timesAt = (timesAt + 1) % PER_WINDOW;
		lastClick = now;
		OPEN.put(pos.asLong(), new Click(pos.asLong(), before, seq, mc.player.getInventory().selectedSlot, now, block));
	}
}
