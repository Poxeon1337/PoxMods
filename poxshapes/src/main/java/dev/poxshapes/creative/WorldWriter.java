package dev.poxshapes.creative;

import dev.poxshapes.Settings;
import dev.poxshapes.Space;
import dev.poxshapes.api.SpaceHost;
import dev.poxshapes.render.BlockStates;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.FallingBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.HorizontalConnectingBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.WallBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.inventory.Inventory;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.EmptyBlockView;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Sets real blocks for a player in Creative, a slice per tick so the game keeps running, and can take all of it back.
 * In a world of your own the blocks are set right away (chests, signs and so on keep what is in them); on a server only with
 * the game's own commands /fill and /setblock, so the server decides what is allowed.
 */
public final class WorldWriter {
    private WorldWriter() {}

    public enum Way { DIRECT, COMMANDS, NONE, SPACE }

    /** Most blocks /fill takes at once (the game's default). */
    static final int MAX_FILL = 32768;
    private static final long SLICE = 22_000_000L;
    /** Blocks all steps together may remember; the oldest steps are forgotten first. */
    private static final long MAX_KEPT = 8_000_000L;

    // ================================================================== may I?
    public static Way way() {
        if (Space.now() != null) return Way.SPACE;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!Settings.realBlocks || mc.player == null || mc.world == null || !mc.player.getAbilities().creativeMode) return Way.NONE;
        if (mc.getServer() != null) return Way.DIRECT;
        return mayCommand(mc) ? Way.COMMANDS : Way.NONE;
    }

    public static boolean allowed() { return way() != Way.NONE; }

    /** The menus only show the buttons in Creative. */
    public static boolean creative() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return Settings.realBlocks && mc.player != null && mc.player.getAbilities().creativeMode;
    }

    /** Why it does not work here, or null when it does. */
    public static String why() {
        if (Space.now() != null) return null;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!Settings.realBlocks) return "Real blocks are switched off in the settings";
        if (mc.player == null || mc.world == null) return "You are not in a world";
        if (!mc.player.getAbilities().creativeMode) return "Only in Creative";
        if (way() == Way.NONE) return "This server does not let you use /setblock";
        return null;
    }

    private static boolean mayCommand(MinecraftClient mc) {
        if (mc.getNetworkHandler() == null) return false;
        var root = mc.getNetworkHandler().getCommandDispatcher().getRoot();    // the server only sends what you may use
        return root.getChild("setblock") != null;
    }

    private static boolean mayFill(MinecraftClient mc) { return mc.getNetworkHandler().getCommandDispatcher().getRoot().getChild("fill") != null; }

    // ================================================================== steps to take back
    /** Everything one action did (a click, a brush stroke, a whole build): taken back and done again as one. */
    public static final class Edit {
        public final String name;
        private final List<Job> jobs = new ArrayList<>();
        private boolean undone, tooOld;
        /** Also belongs to it, e.g. the guide that was taken away. */
        public Runnable alsoUndo, alsoRedo;
        /** Called once when everything stands (client thread). */
        public Runnable onDone;
        private long cells;
        private final String world = here();
        /** The window of another mod it belongs to: that one sets the blocks and keeps the step. */
        private final Space space = Space.now();
        private SpaceHost.Step step;

        private Edit(String name) { this.name = name; }

        /**
         * Sets these blocks as part of this step.
         * @param join 0 nothing else, 1 fences, walls and stairs next to them join up, 2 the new blocks themselves too
         * @param seconds more than 0: they appear from the bottom up over that time (own worlds only)
         */
        public Edit add(Changes c, int join, double seconds) {
            if (c.isEmpty() && c.entities.isEmpty() || !allowed()) return this;
            if (space != null) {
                SpaceHost.Step st = space.host.set(name, new SpaceHost.Blocks(c.blocks, c.data, c.from, c.entities.size()), join, step,
                        () -> { if (alsoUndo != null) space.run(alsoUndo); space.after.run(); }, () -> { if (alsoRedo != null) space.run(alsoRedo); space.after.run(); });
                if (st != null) step = st;
                if (onDone != null) onDone.run();
                return this;
            }
            if (way() == Way.COMMANDS && merge(c, join)) return this;
            Job j = new Job(this, c, join, seconds);
            jobs.add(j);
            cells += j.pos.length;
            start(j);
            trim();
            return this;
        }

        /** Servers: while a part is still being sent, the next ones (a held brush) are put together, not sent one by one. */
        private boolean merge(Changes c, int join) {
            synchronized (queue) {
                Job l = jobs.isEmpty() ? null : jobs.get(jobs.size() - 1);
                if (l == null || l.src == null || !queue.contains(l)) return false;
                Changes m = new Changes();
                m.all(l.src);
                m.all(c);
                Job n = new Job(this, m, Math.max(l.join, join), 0);
                jobs.set(jobs.size() - 1, n);
                List<Job> q = new ArrayList<>(queue);
                q.set(q.indexOf(l), n);
                queue.clear();
                queue.addAll(q);
                cells += n.pos.length - l.pos.length;
                return true;
            }
        }

        public boolean canUndo() { return !undone && !tooOld && !jobs.isEmpty() && world.equals(here()); }

        public boolean undo() {
            if (tooOld) { Placing.tell("Too long ago to take it back"); return false; }
            if (undone || !ready()) return false;
            undone = true;
            onDone = null;
            for (int i = jobs.size() - 1; i >= 0; i--) { Job f = jobs.get(i); f.stop = true; start(new Job(f)); }
            if (alsoUndo != null) alsoUndo.run();
            return true;
        }

        public boolean redo() {
            if (!undone || tooOld || !ready()) return false;
            undone = false;
            for (int i = 0; i < jobs.size(); i++) {
                Job j = new Job(this, jobs.get(i).src, jobs.get(i).join, 0);
                jobs.set(i, j);
                start(j);
            }
            if (alsoRedo != null) alsoRedo.run();
            return true;
        }

        private boolean ready() {
            if (!world.equals(here())) { Placing.tell("That was in another world"); return false; }
            if (!allowed()) { Placing.tell(why()); return false; }
            return true;
        }

        public boolean running() { for (Job j : jobs) if (!j.over) return true; return false; }
        /** Blocks that are different now. */
        public int changed() { if (space != null) return step == null ? 0 : step.changed(); int n = 0; for (Job j : jobs) n += j.changed; return n; }
        /** Blocks that did not take (outside the world; servers: not allowed there or too far away). */
        public int refused() { if (space != null) return step == null ? 0 : step.outside(); int n = 0; for (Job j : jobs) n += j.refused; return n; }
        /** Servers: chests and the like that were left alone. */
        public int kept() { int n = 0; for (Job j : jobs) n += j.kept; return n; }
    }

    private static final ArrayDeque<Edit> history = new ArrayDeque<>();

    public static Edit begin(String name) {
        Edit e = new Edit(name);
        if (Space.now() != null) return e;
        history.push(e);
        while (history.size() > 300) history.removeLast().tooOld = true;
        return e;
    }

    private static void trim() {
        long n = 0;
        for (Edit e : history) n += e.cells;
        while (n > MAX_KEPT && history.size() > 1) {
            Edit e = history.removeLast();
            n -= e.cells;
            e.tooOld = true;
        }
    }

    /** The last step that can still be taken back, or null. */
    public static Edit last() {
        for (Edit e : history) if (e.canUndo()) return e;
        return null;
    }

    static String here() { return dev.poxshapes.ShapeManager.worldKey + "|" + dev.poxshapes.ShapeManager.currentDim(); }

    // ================================================================== the queue: one after the other
    private static final ArrayDeque<Job> queue = new ArrayDeque<>();
    private static volatile Job now;
    private static int busyTicks;

    public static boolean busy() { return now != null; }

    /** 0 .. 100 of what is running. */
    public static int progress() { Job j = now; return j == null ? 100 : j.percent(); }

    public static String running() { Job j = now; return j == null ? null : (j.of != null ? "Undo: " : "") + j.edit.name; }

    /** Stops what is running; what is there already stays and can be taken back. */
    public static void cancel() {
        synchronized (queue) {
            for (Job j : queue) { j.stop = true; j.over = true; }
            queue.clear();
            if (now != null) now.stop = true;
        }
    }

    private static void start(Job j) {
        synchronized (queue) { if (now == null) now = j; else queue.add(j); }
    }

    /** The world is left. */
    public static void forget() {
        synchronized (queue) { queue.clear(); now = null; }
        history.clear();
        quiet = 0;
        cool = 0;
    }

    private static void done(Job j) {
        j.over = true;
        synchronized (queue) { if (now == j) now = queue.poll(); }
        MinecraftClient.getInstance().execute(() -> {
            if (j.of == null && j.edit.onDone != null && !j.edit.running()) {
                Runnable r = j.edit.onDone;
                j.edit.onDone = null;
                r.run();
            }
        });
    }

    // ================================================================== one piece of work
    private static final class Job {
        final Edit edit;
        /** Set: puts back what this one changed. */
        final Job of;
        final Way way;
        final RegistryKey<World> dim;
        final Changes src;
        final int join;
        final double seconds;
        long[] pos;
        BlockState[] want;
        /** Contents to put in (only where there are some). */
        NbtCompound[] put;
        // what was there before; null = not touched
        BlockState[] old;
        NbtCompound[] oldData;
        final Long2ObjectLinkedOpenHashMap<BlockState> around = new Long2ObjectLinkedOpenHashMap<>();
        /** Entities that came with it. */
        final List<java.util.UUID> born = new ArrayList<>();
        boolean prepared;
        int phase, ticks;
        volatile int at, changed, refused, kept;
        volatile boolean stop, over;
        // servers
        List<String> commands;
        int sent, wait, tries;
        double budget;

        Job(Edit e, Changes c, int join, double seconds) {
            edit = e; of = null; src = c; this.join = join; this.seconds = seconds;
            way = way();
            dim = MinecraftClient.getInstance().world.getRegistryKey();
            pos = Changes.upwards(c.blocks.keySet().toLongArray());
            want = new BlockState[pos.length];
            for (int i = 0; i < pos.length; i++) want[i] = c.blocks.get(pos[i]);
        }

        /** Takes {@code f} back (knows what to do only once that one is over). */
        Job(Job f) {
            edit = f.edit; of = f; src = null; join = 0; seconds = 0;
            way = way() == Way.NONE ? f.way : way();
            dim = f.dim;
            pos = new long[0];
            want = new BlockState[0];
        }

        int percent() {
            if (way == Way.COMMANDS && commands != null) return (int) Math.min(100, 100L * sent / Math.max(1, commands.size()));
            return (int) Math.min(100, 100L * at / Math.max(1, pos.length));
        }

        private void prepareBack() {
            int n = 0;
            if (of.old != null) for (BlockState b : of.old) if (b != null) n++;
            pos = new long[n + of.around.size()];
            want = new BlockState[pos.length];
            put = new NbtCompound[pos.length];
            int i = 0;
            // the blocks first, then their neighbours (a neighbour never is one of the blocks)
            if (of.old != null) for (int k = 0; k < of.old.length; k++) if (of.old[k] != null) {
                pos[i] = of.pos[k];
                want[i] = of.old[k];
                put[i] = of.oldData == null ? null : of.oldData[k];
                i++;
            }
            for (var e : of.around.long2ObjectEntrySet()) { pos[i] = e.getLongKey(); want[i++] = e.getValue(); }
        }

        // -------------------------------------------------------------- own world: on the server's thread
        void slice(MinecraftServer srv) {
            ServerWorld w = srv.getWorld(dim);
            if (w == null) { done(this); return; }
            if (!prepared) {
                prepared = true;
                if (of != null) {
                    prepareBack();
                    for (java.util.UUID u : of.born) { net.minecraft.entity.Entity e = w.getEntity(u); if (e != null) e.discard(); }
                } else if (!src.from.isEmpty() || !src.data.isEmpty()) {
                    put = new NbtCompound[pos.length];
                    for (int i = 0; i < pos.length; i++) {
                        put[i] = src.data.get(pos[i]);
                        long f = src.from.get(pos[i]);
                        if (f == Changes.NOWHERE) continue;
                        BlockEntity be = w.getBlockEntity(BlockPos.fromLong(f));
                        if (be != null) put[i] = be.createNbtWithId(srv.getRegistryManager());
                    }
                }
                old = new BlockState[pos.length];
                oldData = new NbtCompound[pos.length];
            }
            long end = System.nanoTime() + SLICE;
            ticks++;
            if (phase == 0) {
                int to = seconds <= 0 ? pos.length : (int) Math.min(pos.length, Math.ceil(ticks * pos.length / (seconds * 20.0)));
                for (; at < to && !stop; at++) {
                    if ((at & 31) == 0 && System.nanoTime() > end) return;
                    one(w, srv, at);
                }
                if (at < pos.length && !stop) return;
                phase = 1;
                step = 0;
            }
            if (phase == 1) {
                if (of == null && join > 0 && Settings.placeJoin) for (; step < at; step++) {
                    if ((step & 31) == 0 && System.nanoTime() > end) return;
                    if (old[step] != null) joinUp(w, step);
                }
                phase = 2;
                step = 0;
                if (of == null && !stop) for (NbtCompound n : src.entities) try {
                    net.minecraft.entity.Entity e = net.minecraft.entity.EntityType.getEntityFromNbt(n, w).orElse(null);
                    if (e != null && w.spawnEntity(e)) born.add(e.getUuid());
                } catch (Exception e) { dev.poxshapes.PoxShapes.LOG.warn("PoxShapes: {} could not be set: {}", n.getString("id"), e.toString()); }
            }
            if (of == null && Settings.placeReact) for (; step < at; step++) {
                if ((step & 31) == 0 && System.nanoTime() > end) return;
                if (old[step] != null) react(w, step);
            }
            done(this);
        }

        private int step;

        private void one(ServerWorld w, MinecraftServer srv, int i) {
            BlockPos p = BlockPos.fromLong(pos[i]);
            if (w.isOutOfHeightLimit(p)) { refused++; return; }
            BlockState was = w.getBlockState(p), st = want[i];
            NbtCompound in = put == null ? null : put[i];
            if (was == st && in == null) return;
            BlockEntity be = w.getBlockEntity(p);
            if (be != null) {
                oldData[i] = be.createNbtWithId(srv.getRegistryManager());
                w.removeBlockEntity(p);              // gone before the block goes: nothing falls out
            }
            old[i] = was;
            set(w, p, st);
            if (in != null && st.hasBlockEntity()) {
                BlockEntity n = w.getBlockEntity(p);
                if (n != null) {
                    try { n.read(in, srv.getRegistryManager()); } catch (Exception e) { dev.poxshapes.PoxShapes.LOG.warn("Contents of the block at {} lost: {}", p.toShortString(), e.toString()); }
                    n.markDirty();
                    w.updateListeners(p, st, st, Block.NOTIFY_LISTENERS);
                }
            }
            changed++;
        }

        /** No drops, no neighbours, and nothing that starts to fall or flow by itself. */
        private static void set(ServerWorld w, BlockPos p, BlockState st) {
            w.setBlockState(p, st, Block.NOTIFY_LISTENERS | Block.FORCE_STATE | Block.SKIP_DROPS, 0);
            calm(w, p, st);
        }

        private static void calm(ServerWorld w, BlockPos p, BlockState st) {
            if (w.getBlockTickScheduler().isQueued(p, st.getBlock())) w.getBlockTickScheduler().clearNextTicks(new BlockBox(p));
            if (!st.getFluidState().isEmpty() && w.getFluidTickScheduler().isQueued(p, st.getFluidState().getFluid())) w.getFluidTickScheduler().clearNextTicks(new BlockBox(p));
        }

        private void joinUp(ServerWorld w, int i) {
            BlockPos p = BlockPos.fromLong(pos[i]);
            if (join == 2) fix(w, p, false);
            for (Direction d : Direction.values()) {
                BlockPos q = p.offset(d);
                boolean own = src.has(q.asLong());
                if (!own || join == 2) fix(w, q, !own);
            }
        }

        private void fix(ServerWorld w, BlockPos p, boolean outside) {
            BlockState st = w.getBlockState(p);
            if (!joins(st)) return;
            BlockState t = Block.postProcessState(st, w, p);
            if (t == st || t.getBlock() != st.getBlock()) return;
            if (outside && !around.containsKey(p.asLong())) around.put(p.asLong(), st);
            set(w, p, t);
        }

        /** The world goes on by itself: water flows, sand falls, torches without a wall drop. */
        private void react(ServerWorld w, int i) {
            BlockPos p = BlockPos.fromLong(pos[i]);
            BlockState st = w.getBlockState(p);
            w.updateNeighbors(p, st.getBlock());
            if (st.getBlock() instanceof FallingBlock) w.scheduleBlockTick(p, st.getBlock(), 2);
            if (!st.getFluidState().isEmpty()) w.scheduleFluidTick(p, st.getFluidState().getFluid(), st.getFluidState().getFluid().getTickRate(w));
        }

        // -------------------------------------------------------------- servers: commands, on the client's thread
        void commands(MinecraftClient mc) {
            ClientWorld w = mc.world;
            if (w == null || mc.getNetworkHandler() == null) { done(this); return; }
            if (!prepared) {
                prepared = true;
                if (of != null) prepareBack();
                old = new BlockState[pos.length];
                BlockPos.Mutable p = new BlockPos.Mutable();
                for (int i = 0; i < pos.length; i++) {
                    p.set(pos[i]);
                    if (w.isOutOfHeightLimit(p) || !w.getChunkManager().isChunkLoaded(p.getX() >> 4, p.getZ() >> 4)) { refused++; continue; }
                    BlockState was = w.getBlockState(p);
                    if (was == want[i]) continue;
                    if (of == null && Settings.placeKeepChests && was.hasBlockEntity() && w.getBlockEntity(p) instanceof Inventory) { kept++; continue; }
                    old[i] = was;
                }
                commands = write(mc, null);
                details(mc);
            }
            if (sent < commands.size() && !stop) {
                quiet = 80;
                boolean op = mc.player != null && mc.player.hasPermissionLevel(2);
                if (op) budget = Math.min(Settings.placeRate / 20.0 + 1, budget + Settings.placeRate / 20.0);
                while (sent < commands.size() && (op ? budget >= 1 : cool <= 120)) {
                    mc.getNetworkHandler().sendChatCommand(commands.get(sent++));
                    if (op) budget--; else cool += 20;       // the game counts 20 per message, takes 1 away per tick and throws you out at 200
                }
                wait = 0;
                return;
            }
            // look at what the server made of it
            if (wait++ < 30) return;
            quiet = 60;
            List<Integer> missing = new ArrayList<>();
            int ok = 0;
            BlockPos.Mutable p = new BlockPos.Mutable();
            for (int i = 0; i < pos.length; i++) {
                if (old[i] == null) continue;
                if (w.getBlockState(p.set(pos[i])).getBlock() == want[i].getBlock()) ok++; else missing.add(i);
            }
            if (!missing.isEmpty() && !stop && tries++ < 1 && missing.size() <= 4000) {     // once more, e.g. a torch that came before its wall
                commands = write(mc, missing);
                sent = 0;
                return;
            }
            changed = ok;
            refused += missing.size();
            done(this);
        }

        /** Texts, patterns and entities, when the server lets us. */
        private void details(MinecraftClient mc) {
            var root = mc.getNetworkHandler().getCommandDispatcher().getRoot();
            List<NbtCompound> all = of != null ? of.src.entities : src.entities;
            if (of == null && root.getChild("data") != null) for (var e : src.data.long2ObjectEntrySet()) {
                NbtCompound n = e.getValue().copy();
                n.remove("id");
                commands.add("data merge block " + Changes.x(e.getLongKey()) + " " + Changes.y(e.getLongKey()) + " " + Changes.z(e.getLongKey()) + " " + n);
            }
            if (root.getChild(of != null ? "kill" : "summon") == null) return;
            for (NbtCompound e : all) {
                var p = e.getList("Pos", net.minecraft.nbt.NbtElement.DOUBLE_TYPE);
                String at = " " + p.getDouble(0) + " " + p.getDouble(1) + " " + p.getDouble(2);
                if (of != null) { commands.add("kill @e[type=" + e.getString("id") + ",x=" + p.getDouble(0) + ",y=" + p.getDouble(1) + ",z=" + p.getDouble(2) + ",distance=..0.8,limit=1]"); continue; }
                NbtCompound n = e.copy();
                n.remove("id");
                n.remove("Pos");
                commands.add("summon " + e.getString("id") + at + " " + n);
            }
        }

        /** The commands for everything that has to change: what holds others first, then what hangs on it. */
        private List<String> write(MinecraftClient mc, List<Integer> only) {
            List<Long2ObjectOpenHashMap<BlockState>> parts = List.of(new Long2ObjectOpenHashMap<>(), new Long2ObjectOpenHashMap<>());
            if (only != null) for (int i : only) parts.get(holds(want[i]) ? 0 : 1).put(pos[i], want[i]);
            else for (int i = 0; i < pos.length; i++) if (old[i] != null) parts.get(holds(want[i]) ? 0 : 1).put(pos[i], want[i]);
            List<String> out = new ArrayList<>();
            boolean fill = mayFill(mc);
            for (Long2ObjectOpenHashMap<BlockState> part : parts) for (Boxes.Box<BlockState> b : Boxes.join(part, fill ? MAX_FILL : 1)) {
                String st = BlockStates.toText(b.what());
                out.add(b.volume() == 1 ? "setblock " + b.x0() + " " + b.y0() + " " + b.z0() + " " + st
                        : "fill " + b.x0() + " " + b.y0() + " " + b.z0() + " " + b.x1() + " " + b.y1() + " " + b.z1() + " " + st);
            }
            return out;
        }
    }

    /** Blocks that stand on their own (all others are set after them). */
    static boolean holds(BlockState st) {
        if (st.isAir()) return true;
        try { return Block.isShapeFullCube(st.getCollisionShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN)) || st.isOpaque(); } catch (Exception e) { return false; }
    }

    static boolean joins(BlockState st) {
        Block b = st.getBlock();
        return b instanceof HorizontalConnectingBlock || b instanceof WallBlock || b instanceof StairsBlock || b instanceof FenceGateBlock;
    }

    // ================================================================== ticks
    /** The answers of our own commands stay out of the chat for so many ticks. */
    private static int quiet, cool;

    public static void register() {
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(srv -> {
            Job j = now;
            if (j == null || j.way != Way.DIRECT) return;
            try { j.slice(srv); } catch (Throwable t) {
                dev.poxshapes.PoxShapes.LOG.error("PoxShapes: setting blocks failed", t);
                done(j);
            }
        });
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.ALLOW_GAME.register((m, overlay) -> quiet <= 0 || !ownAnswer(m));
    }

    static boolean ownAnswer(Text m) {
        return m.getContent() instanceof TranslatableTextContent t && (t.getKey().startsWith("commands.setblock.") || t.getKey().startsWith("commands.fill.")
                || t.getKey().startsWith("commands.summon.") || t.getKey().startsWith("commands.data.") || t.getKey().startsWith("commands.kill."));
    }

    public static void tick(MinecraftClient mc) {
        if (quiet > 0) quiet--;
        if (cool > 0) cool--;
        Job j = now;
        if (j == null) { busyTicks = 0; return; }
        if (j.way == Way.COMMANDS) try { j.commands(mc); } catch (Throwable t) {
            dev.poxshapes.PoxShapes.LOG.error("PoxShapes: setting blocks failed", t);
            done(j);
        }
        else if (j.way == Way.NONE) done(j);
        if (++busyTicks > 20 && busyTicks % 10 == 0 && now == j && Placing.teller == null) Placing.tell(running() + "...  " + j.percent() + " %");
    }
}
