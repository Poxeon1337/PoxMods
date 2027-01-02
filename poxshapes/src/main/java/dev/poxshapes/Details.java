package dev.poxshapes;

import com.mojang.serialization.Dynamic;
import dev.poxshapes.shape.Blueprint;
import dev.poxshapes.shape.Shape;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.SharedConstants;
import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.world.World;
import net.minecraft.datafixer.Schemas;
import net.minecraft.datafixer.TypeReferences;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.decoration.BlockAttachedEntity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.entity.decoration.painting.PaintingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;

import java.util.*;

/**
 * The things of a build that are more than blocks: the text of signs, item frames, armour stands and paintings, banner
 * patterns, heads and pots. A captured blueprint takes them along ({@link Blueprint.Extra}); a guide shows each one
 * where it belongs until it is there, and blueprints set in Creative get them too.
 */
public final class Details {
    private Details() {}

    // ================================================================== taking them along
    /** What stays of an entity: how it looks, not who or where it is. */
    private static final Set<String> KEEP = Set.of("Item", "ItemRotation", "Invisible", "Fixed", "Facing", "facing", "variant", "ArmorItems", "HandItems", "Small", "ShowArms",
            "NoBasePlate", "Pose", "Rotation", "CustomName", "CustomNameVisible", "NoGravity", "Marker");

    public static boolean wanted(Entity e) {
        return e instanceof ItemFrameEntity || e instanceof PaintingEntity || e instanceof ArmorStandEntity && e.getId() >= 0;      // negative: our own camera
    }

    /** The entities of an area. {@code box}: x0, y0, z0, x1, y1, z1 (blocks) */
    static int captureEntities(World w, int[] box, Blueprint.Builder b) {
        int n = 0;
        Box area = new Box(box[0], box[1], box[2], box[3] + 1, box[4] + 1, box[5] + 1);
        for (Entity e : w.getOtherEntities(null, area.expand(0.01), Details::wanted)) {
            double x = e.getX(), y = e.getY(), z = e.getZ();
            if (e instanceof BlockAttachedEntity a) { BlockPos p = a.getAttachedBlockPos(); x = p.getX() + 0.5; y = p.getY() + 0.5; z = p.getZ() + 0.5; }
            if (!area.contains(x, y, z)) continue;
            try {
                NbtCompound all = e.writeNbt(new NbtCompound()), out = new NbtCompound();
                for (String k : all.getKeys()) if (KEEP.contains(k)) out.put(k, all.get(k));
                b.addExtra(EntityType.getId(e.getType()).toString(), x, y, z, name(e), out.toString());
                n++;
            } catch (Exception x2) { PoxShapes.LOG.warn("PoxShapes: could not take along {}: {}", e.getType(), x2.toString()); }
        }
        return n;
    }

    /** Text or pattern of a block, when it has some. */
    static boolean captureBlock(World w, BlockPos p, BlockState st, Blueprint.Builder b) {
        if (!st.hasBlockEntity()) return false;
        BlockEntity be = w.getBlockEntity(p);
        String text;
        if (be instanceof SignBlockEntity s) { text = lines(s); if (text.isEmpty()) return false; }
        else if (be instanceof BannerBlockEntity q) { if (q.getPatterns().layers().isEmpty()) return false; text = "Banner pattern"; }
        else if (be instanceof SkullBlockEntity q) { if (q.getOwner() == null) return false; text = "Head of " + q.getOwner().name().orElse("a player"); }
        else if (be instanceof DecoratedPotBlockEntity q) { if (q.getSherds().equals(Sherds.DEFAULT)) return false; text = "Decorated pot"; }
        else return false;
        NbtCompound n = be.createNbtWithId(w.getRegistryManager());
        n.remove("is_waxed");
        n.remove("item");
        b.addExtra(be instanceof SignBlockEntity ? "sign" : "block", p.getX() + 0.5, p.getY(), p.getZ() + 0.5, text, n.toString());
        return true;
    }

    private static String lines(SignBlockEntity s) {
        StringBuilder t = new StringBuilder();
        for (boolean front : new boolean[]{true, false}) for (Text m : s.getText(front).getMessages(false)) {
            String l = m.getString().trim();
            if (l.isEmpty()) continue;
            if (t.length() > 0) t.append(" / ");
            t.append(l);
        }
        return t.toString();
    }

    private static String name(Entity e) {
        if (e instanceof ItemFrameEntity f) return f.getHeldItemStack().isEmpty() ? "" : f.getHeldItemStack().getName().getString();
        if (e instanceof PaintingEntity p) return p.getVariant().getKey().map(k -> k.getValue().getPath().replace('_', ' ')).orElse("");
        if (e instanceof ArmorStandEntity a) {
            List<String> l = new ArrayList<>();
            for (EquipmentSlot s : SLOTS) if (!a.getEquippedStack(s).isEmpty()) l.add(a.getEquippedStack(s).getName().getString());
            return String.join(", ", l);
        }
        return "";
    }

    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};

    // ================================================================== turned like the build
    /** What an extra carries, in the format of this game version; null when it only has a name. */
    public static NbtCompound read(Blueprint.Extra e) {
        if (e.data().isEmpty()) return null;
        try {
            NbtCompound n = StringNbtReader.parse(e.data());
            if (!e.ofBlock()) n.putString("id", e.kind());
            int from = n.getInt("DataVersion"), now = SharedConstants.getGameVersion().getSaveVersion().getId();
            n.remove("DataVersion");
            if (from > 0 && from < now) {
                NbtElement up = Schemas.getFixer().update(e.ofBlock() ? TypeReferences.BLOCK_ENTITY : TypeReferences.ENTITY, new Dynamic<>(NbtOps.INSTANCE, n), from, now).getValue();
                if (up instanceof NbtCompound c) n = c;
            }
            return n;
        } catch (Exception x) {
            return null;
        }
    }

    private static final Direction[] FLAT = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};

    private static Direction side(Direction d, int turn, boolean mx, boolean mz) {
        if (d.getAxis() == Direction.Axis.Y) return d;
        for (int i = 0; i < (turn & 3); i++) d = d.rotateYClockwise();
        if (mx && d.getAxis() == Direction.Axis.X || mz && d.getAxis() == Direction.Axis.Z) d = d.getOpposite();
        return d;
    }

    /** Turns what an entity looks at. @return blocks a painting of even width moves along {x, z} (its middle lies on an edge) */
    private static int[] turned(NbtCompound n, String kind, int turn, boolean mx, boolean mz, boolean slant) {
        int[] shift = {0, 0};
        if (kind.equals("minecraft:painting")) {
            Direction d = side(FLAT[n.getByte("facing") & 3], turn, mx, mz);
            n.putByte("facing", (byte) d.getHorizontal());
            if (mx != mz && even(n)) { Direction l = d.rotateYCounterclockwise(); shift[0] = -l.getOffsetX(); shift[1] = -l.getOffsetZ(); }
        } else if (kind.endsWith("item_frame")) {
            Direction d = Direction.byId(n.getByte("Facing")), to = side(d, turn, mx, mz);
            n.putByte("Facing", (byte) to.getId());
            if (d.getAxis() == Direction.Axis.Y && (turn != 0 || slant)) {        // lying on the floor: the item turns
                int by = 2 * (turn & 3) + (slant ? 1 : 0);
                n.putByte("ItemRotation", (byte) Math.floorMod(n.getByte("ItemRotation") + (d == Direction.UP ? by : -by), 8));
            }
        } else if (n.contains("Rotation", NbtElement.LIST_TYPE)) {
            NbtList r = n.getList("Rotation", NbtElement.FLOAT_TYPE), o = new NbtList();
            float yaw = r.getFloat(0) + 90 * (turn & 3) + (slant ? 45 : 0);
            if (mx) yaw = -yaw;
            if (mz) yaw = 180 - yaw;
            o.add(NbtFloat.of(net.minecraft.util.math.MathHelper.wrapDegrees(yaw)));
            o.add(NbtFloat.of(r.getFloat(1)));
            n.put("Rotation", o);
        }
        return shift;
    }

    private static boolean even(NbtCompound n) {
        MinecraftClient mc = MinecraftClient.getInstance();
        try {
            return PaintingEntity.VARIANT_ENTRY_CODEC.parse(mc.world.getRegistryManager().getOps(NbtOps.INSTANCE), n.get("variant")).result().map(v -> v.value().width() % 2 == 0).orElse(false);
        } catch (Exception e) { return false; }
    }

    /** The extra in a build that is turned by 45 degrees ({@link Slant}), null when it has no place any more. */
    static Blueprint.Extra slanted(Blueprint.Extra e, double px, double pz, Map<Integer, Map<Long, BlockState>> cells) {
        double c = Math.sqrt(0.5), ux = e.x() - 0.5 - px, uz = e.z() - 0.5 - pz;
        double x = (ux - uz) * c + px + 0.5, z = (ux + uz) * c + pz + 0.5;
        if (e.ofBlock()) {
            int[] t = Slant.place(Math.floor(e.x()), Math.floor(e.z()), px, pz);
            Map<Long, BlockState> l = cells.get((int) Math.floor(e.y()));
            BlockState st = l == null ? null : l.get(((long) t[0] << 32) | (t[1] & 0xFFFFFFFFL));
            return st == null || !st.hasBlockEntity() ? null : e.at(t[0] + 0.5, e.y(), t[1] + 0.5);
        }
        NbtCompound n = read(e);
        if (n == null) return e.at(x, e.y(), z);
        boolean hangs = e.kind().equals("minecraft:painting") || e.kind().endsWith("item_frame");
        if (hangs) {
            int[] t = Slant.place(Math.floor(e.x()), Math.floor(e.z()), px, pz);
            int y = (int) Math.floor(e.y());
            boolean painting = e.kind().equals("minecraft:painting");
            Direction d = painting ? FLAT[n.getByte("facing") & 3] : Direction.byId(n.getByte("Facing"));
            // it looks for a wall it can hang on, like a ladder does
            boolean ok = d.getAxis() == Direction.Axis.Y;
            if (!ok) for (Direction q : new Direction[]{d, d.rotateYClockwise()}) for (int i = 0; i < 2 && !ok; i++) {
                int tx = t[0] + i * q.getOffsetX(), tz = t[1] + i * q.getOffsetZ();
                if (solid(cells, tx, y, tz) || !solid(cells, tx - q.getOffsetX(), y, tz - q.getOffsetZ())) continue;
                t = new int[]{tx, tz};
                if (painting) n.putByte("facing", (byte) q.getHorizontal()); else n.putByte("Facing", (byte) q.getId());
                ok = true;
            }
            if (!ok) return null;
            if (d.getAxis() == Direction.Axis.Y) turned(n, e.kind(), 0, false, false, true);
            x = t[0] + 0.5; z = t[1] + 0.5;
        } else turned(n, e.kind(), 0, false, false, true);
        return new Blueprint.Extra(e.kind(), x, e.y(), z, e.text(), n.toString());
    }

    private static boolean solid(Map<Integer, Map<Long, BlockState>> cells, int x, int y, int z) {
        Map<Long, BlockState> l = cells.get(y);
        BlockState st = l == null ? null : l.get(((long) x << 32) | (z & 0xFFFFFFFFL));
        return st != null && !st.getOutlineShape(net.minecraft.world.EmptyBlockView.INSTANCE, BlockPos.ORIGIN).isEmpty() && st.isOpaque();
    }

    // ================================================================== where they belong in the world
    /** One thing at its place. {@code nbt} null: only the name is known (old imports). */
    public static final class Place {
        public final Blueprint.Extra extra;
        public final NbtCompound nbt;
        public final double x, y, z;
        public final BlockPos pos;
        public boolean done;
        private Entity entity;
        private BlockEntity block;
        private boolean tried, broken;

        Place(Blueprint.Extra e, NbtCompound n, double x, double y, double z) {
            extra = e; nbt = n; this.x = x; this.y = y; this.z = z;
            pos = BlockPos.ofFloored(x, y + 0.01, z);
        }

        /** The entity to show, not part of the world. */
        public Entity entity(ClientWorld w) {
            if (tried) return entity;
            tried = true;
            entity = make(w);
            return entity;
        }

        Entity make(net.minecraft.world.World w) {
            if (nbt == null || extra.ofBlock()) return null;
            try { return EntityType.getEntityFromNbt(full(), w).orElse(null); } catch (Exception e) { return null; }
        }

        /** Everything the game needs to make the entity here. */
        public NbtCompound full() {
            NbtCompound n = nbt.copy();
            n.putString("id", extra.kind());
            NbtList p = new NbtList();
            for (double v : new double[]{x, y, z}) p.add(NbtDouble.of(v));
            n.put("Pos", p);
            n.putInt("TileX", pos.getX());
            n.putInt("TileY", pos.getY());
            n.putInt("TileZ", pos.getZ());
            return n;
        }
    }

    public static List<Place> of(Blueprint b, int ox, int oy, int oz, int turn, boolean mx, boolean mz) {
        List<Place> l = new ArrayList<>();
        if (b == null) return l;
        for (Blueprint.Extra e : b.extras) {
            double[] q = b.place(e, turn, mx, mz);
            NbtCompound n = read(e);
            int[] shift = {0, 0};
            if (n != null && !e.ofBlock()) shift = turned(n, e.kind(), turn, mx, mz, false);
            l.add(new Place(e, n, ox + q[0] + shift[0], oy + q[1], oz + q[2] + shift[1]));
        }
        return l;
    }

    private record Kept(Blueprint b, String key, List<Place> places) {}

    private static final Map<Shape, Kept> KEPT = new WeakHashMap<>();

    /** The details of a guide that stands in the world. */
    public static List<Place> of(Shape s) {
        if (s == null || !s.type.id.equals("blueprint")) return List.of();
        Blueprint b = Blueprint.get(s.blueprint);
        if (b == null || b.extras.isEmpty()) return List.of();
        String key = s.x + "," + s.y + "," + s.z + "/" + (s.turn & 3) + s.mirrorX + s.mirrorZ + s.dim + (s.part == null ? "" : java.util.Arrays.toString(Part.box(s)));
        Kept k = KEPT.get(s);
        if (k == null || k.b != b || !k.key.equals(key)) {
            List<Place> l = of(b, s.x, s.y, s.z, s.turn, s.mirrorX, s.mirrorZ);
            if (s.part != null) l.removeIf(p -> p.pos != null && p.extra.ofBlock() ? !Part.holds(s, p.pos.getX(), p.pos.getY(), p.pos.getZ()) : !Part.holds(s, p.x, p.y, p.z));
            KEPT.put(s, k = new Kept(b, key, l));
        }
        return k.places;
    }

    public static void forget() { KEPT.clear(); }

    // ================================================================== done?
    private static int ticks;

    static void tick(MinecraftClient mc) {
        if (mc.world == null || mc.player == null || ++ticks % 10 != 0 || !Settings.showExtras) return;
        for (Shape s : ShapeManager.shapes) {
            if (!ShapeManager.shown(s)) continue;
            for (Place p : of(s)) if (mc.player.squaredDistanceTo(p.x, p.y, p.z) < 64 * 64) p.done = done(mc.world, p);
        }
    }

    /** Is it there, with the same text or item? */
    static boolean done(ClientWorld w, Place p) {
        try {
            if (p.extra.ofBlock()) {
                BlockEntity be = w.getBlockEntity(p.pos);
                if (be == null) return false;
                if (p.nbt == null) return be instanceof SignBlockEntity s && !lines(s).isEmpty();
                if (be instanceof SignBlockEntity s) {
                    SignBlockEntity want = sign(p, s.getCachedState(), w);
                    return want == null || lines(want).equals(lines(s));
                }
                NbtCompound have = be.createNbt(w.getRegistryManager());
                for (String k : new String[]{"patterns", "sherds"}) if (p.nbt.contains(k) && !p.nbt.get(k).equals(have.get(k))) return false;
                return !p.nbt.contains("profile") || have.contains("profile");
            }
            boolean named = p.nbt == null;
            for (Entity e : w.getOtherEntities(null, new Box(p.x - 0.8, p.y - 0.8, p.z - 0.8, p.x + 0.8, p.y + 0.8, p.z + 0.8), q -> EntityType.getId(q.getType()).toString().equals(p.extra.kind()))) {
                if (named) return true;
                Entity want = p.entity(w);
                if (want == null) return true;
                if (e instanceof BlockAttachedEntity a && want instanceof BlockAttachedEntity b && (!a.getAttachedBlockPos().equals(b.getAttachedBlockPos()) || a.getHorizontalFacing() != b.getHorizontalFacing())) continue;
                if (e instanceof ItemFrameEntity a && want instanceof ItemFrameEntity b && !ItemStack.areItemsEqual(a.getHeldItemStack(), b.getHeldItemStack())) continue;
                if (e instanceof PaintingEntity a && want instanceof PaintingEntity b && !a.getVariant().equals(b.getVariant())) continue;
                if (e instanceof ArmorStandEntity a && want instanceof ArmorStandEntity b) {
                    boolean same = true;
                    for (EquipmentSlot s : SLOTS) if (!ItemStack.areItemsEqual(a.getEquippedStack(s), b.getEquippedStack(s))) same = false;
                    if (!same) continue;
                }
                return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    /** {done, all} of a shape. */
    public static int[] count(Shape s) {
        int[] n = {0, 0};
        for (Place p : of(s)) { n[1]++; if (p.done) n[0]++; }
        return n;
    }

    // ================================================================== what it takes
    /** Items for frames, stands and paintings: item -> {all, still missing}. */
    public static Map<net.minecraft.item.Item, int[]> items(Shape s) {
        Map<net.minecraft.item.Item, int[]> m = new LinkedHashMap<>();
        ClientWorld w = MinecraftClient.getInstance().world;
        if (w == null) return m;
        for (Place p : of(s)) {
            if (p.extra.ofBlock() || p.nbt == null) continue;
            Entity e = p.entity(w);
            List<ItemStack> l = new ArrayList<>();
            if (e instanceof ItemFrameEntity f) { l.add(new ItemStack(e.getType() == EntityType.GLOW_ITEM_FRAME ? Items.GLOW_ITEM_FRAME : Items.ITEM_FRAME)); l.add(f.getHeldItemStack()); }
            else if (e instanceof PaintingEntity) l.add(new ItemStack(Items.PAINTING));
            else if (e instanceof ArmorStandEntity a) { l.add(new ItemStack(Items.ARMOR_STAND)); for (EquipmentSlot q : SLOTS) l.add(a.getEquippedStack(q)); }
            for (ItemStack i : l) if (!i.isEmpty()) {
                int[] n = m.computeIfAbsent(i.getItem(), k -> new int[2]);
                n[0]++;
                if (!p.done) n[1]++;
            }
        }
        return m;
    }

    // ================================================================== drawing
    /** What is still missing, as it will look. */
    public static void render(WorldRenderContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!Settings.showExtras || !Settings.showAll || mc.world == null || ctx.consumers() == null || ctx.matrixStack() == null) return;
        var cam = ctx.camera().getPos();
        int[] layers = ShapeManager.layerRange();
        int n = 0;
        for (Shape s : ShapeManager.shapes) {
            if (!ShapeManager.shown(s)) continue;
            for (Place p : of(s)) {
                if (p.done || p.broken || p.nbt == null || cam.squaredDistanceTo(p.x, p.y, p.z) > 48 * 48 || layers != null && (p.pos.getY() < layers[0] || p.pos.getY() > layers[1])) continue;
                if (++n > 400) return;
                try { draw(mc, ctx, cam, p); } catch (Throwable t) { p.broken = true; }     // what cannot be drawn is not tried again
            }
        }
    }

    private static void draw(MinecraftClient mc, WorldRenderContext ctx, net.minecraft.util.math.Vec3d cam, Place p) {
        int light = 0xF000F0;
        float td = ctx.tickCounter().getTickDelta(false);
        if (!p.extra.ofBlock()) {
            Entity e = p.entity(mc.world);
            if (e == null) return;
            mc.getEntityRenderDispatcher().render(e, e.getX() - cam.x, e.getY() - cam.y, e.getZ() - cam.z, e.getYaw(), td, ctx.matrixStack(), ctx.consumers(), light);
            return;
        }
        BlockState st = planned(p.pos);
        BlockState there = mc.world.getBlockState(p.pos);
        if (st == null || !st.hasBlockEntity()) st = there;
        if (!(st.getBlock() instanceof BlockEntityProvider)) return;
        BlockEntity be = p.block == null || p.block.getCachedState() != st ? p.block = block(p, st, mc.world) : p.block;
        if (be == null) return;
        var m = ctx.matrixStack();
        m.push();
        m.translate(p.pos.getX() - cam.x, p.pos.getY() - cam.y, p.pos.getZ() - cam.z);
        if (there.getBlock() == st.getBlock()) { m.translate(0.5, 0.5, 0.5); m.scale(1.002f, 1.002f, 1.002f); m.translate(-0.5, -0.5, -0.5); }
        mc.getBlockEntityRenderDispatcher().renderEntity(be, m, ctx.consumers(), light, OverlayTexture.DEFAULT_UV);
        m.pop();
    }

    private static BlockState planned(BlockPos p) {
        return PickBlock.plannedAt(p.getX(), p.getY(), p.getZ());
    }

    private static BlockEntity block(Place p, BlockState st, ClientWorld w) {
        BlockEntity be = ((BlockEntityProvider) st.getBlock()).createBlockEntity(p.pos, st);
        if (be == null) return null;
        be.setWorld(w);
        be.read(p.nbt, w.getRegistryManager());
        return be;
    }

    private static SignBlockEntity sign(Place p, BlockState st, ClientWorld w) { return block(p, st, w) instanceof SignBlockEntity s ? s : null; }

    /** Frames around what is missing: {x0, y0, z0, x1, y1, z1}; without data a small box. */
    public static List<double[]> frames(Shape s, net.minecraft.util.math.Vec3d cam) {
        List<double[]> l = new ArrayList<>();
        ClientWorld w = MinecraftClient.getInstance().world;
        for (Place p : of(s)) {
            if (p.done || cam.squaredDistanceTo(p.x, p.y, p.z) > 64 * 64 || l.size() >= 2000) continue;
            if (p.nbt == null) { if (!p.extra.ofBlock()) l.add(new double[]{p.x - 0.18, p.y + 0.32, p.z - 0.18, p.x + 0.18, p.y + 0.68, p.z + 0.18, 1}); continue; }
            Entity e = p.entity(w);
            if (e == null) continue;
            Box b = e.getBoundingBox().expand(0.03);
            l.add(new double[]{b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, 0});
        }
        return l;
    }

    // ================================================================== signs write themselves
    /** The lines the plan wants on a sign, or null. */
    public static String[] textFor(BlockPos pos, boolean front) {
        ClientWorld w = MinecraftClient.getInstance().world;
        if (!Settings.fillSigns || w == null || !Settings.showAll) return null;
        for (Shape s : ShapeManager.shapes) {
            if (!ShapeManager.shown(s)) continue;
            for (Place p : of(s)) {
                if (!p.extra.kind().equals("sign") || p.nbt == null || !p.pos.equals(pos)) continue;
                SignBlockEntity q = sign(p, w.getBlockState(pos), w);
                if (q == null) return null;
                String[] l = new String[4];
                boolean any = false;
                for (int i = 0; i < 4; i++) { l[i] = q.getText(front).getMessage(i, false).getString(); any |= !l[i].isBlank(); }
                return any ? l : null;
            }
        }
        return null;
    }

}
