package dev.pox.poxhotbar.editor;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Lets "Move HUD" move HUDs that other mods draw from their own mixins into {@code InGameHud} (instead of Fabric's
 * HUD event): after all mixins are applied, every call to another mod's {@code @Inject} handler inside a
 * {@code InGameHud} method that has the draw context is wrapped in {@code HudSlots.beginMod / endMod}. Fabric names
 * merged handlers {@code handler$<id>$<modid>$<name>}, so the mod is known. Nothing else in the class is changed;
 * if anything looks unexpected the class is left alone.
 */
public final class EditorMixinPlugin implements IMixinConfigPlugin {
    private static final String SLOTS = "dev/pox/poxhotbar/editor/HudSlots";
    // own logger: this class runs while Minecraft classes are being prepared, so it must not touch the mod's classes
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("PoxHud");

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return EditorGuard.ON;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        if (Boolean.getBoolean("poxhud.debug")) LOG.info("Move HUD: postApply {} / {}", targetClassName, mixinClassName);
        if (EditorGuard.ON && mixinClassName.endsWith(".compat.DeltaClientHudMixin")) {
            try {
                if (targetClassName.endsWith(".AdventureHudState") || targetClassName.endsWith("$Hover")) {
                    int k = adventurePlaces(targetClass);
                    if (k > 0) LOG.info("Move HUD: {} prepared for moved panels ({} places)", targetClassName, k);
                    return;
                }
                int n = targetClassName.endsWith(".DeltaClient") ? splitListenerCalls(targetClass, "deltaclient")
                        : splitPartCalls(targetClass, "deltaclient", "render",
                                // the luck tip belongs to the right panel and moves with it
                                java.util.Map.of("renderLuckTooltip", "renderRightPanel"));
                if (targetClassName.endsWith(".AdventureHudRenderer")) n += adventurePlaces(targetClass);
                if (n > 0) LOG.info("Move HUD: {} HUD parts of the Delta client can be moved one by one", n);
            } catch (Throwable t) {
                LOG.warn("Move HUD: could not split the Delta client's HUD listeners", t);
            }
            return;
        }
        if (EditorGuard.ON && mixinClassName.endsWith(".compat.CobblemonBattleHudMixin")) {
            try {
                int n = splitBattle(targetClass);
                if (n > 0) LOG.info("Move HUD: battle HUD of {} prepared ({} places)", targetClassName, n);
            } catch (Throwable t) {
                LOG.warn("Move HUD: could not prepare the battle HUD of {}", targetClassName, t);
            }
            return;
        }
        if (!EditorGuard.ON || !mixinClassName.endsWith(".editormixin.InGameHudMixin")) return;
        try {
            int n = wrapHandlers(targetClass);
            if (n > 0) LOG.info("Move HUD: {} HUD hooks of other mods can be moved", n);
        } catch (Throwable t) {
            LOG.warn("Move HUD: could not prepare other mods' HUD hooks", t);
        }
    }

    /** Mod id -> names of its HUD handlers wrapped here (2.12.1: each becomes its own element when a mod has several). */
    static final java.util.Map<String, java.util.Set<String>> HANDLERS = new java.util.concurrent.ConcurrentHashMap<>();

    private static boolean skip(String mod) {
        return mod.equals("poxkeyatlas") || mod.equals("minecraft") || mod.equals("java")
                || mod.equals("mixinextras") || mod.startsWith("fabric");
    }

    /**
     * 2.12.2: a HUD listener method of another mod ({@code (DrawContext, RenderTickCounter)V}) that hands the draw
     * context to several other methods draws several HUD parts. Each such call is wrapped in
     * {@code HudSlots.beginPart / endPart} (its own element, named after the called class or method), and the method
     * starts with {@code HudSlots.container}: the listener's own element then does not move anything itself.
     * A listener with one such call is handled the same way, so its element gets the name of what it draws.
     */
    static int splitListenerCalls(ClassNode cn, String mod) {
        String resolved = "L" + FabricLoader.getInstance().getMappingResolver()
                .mapClassName("intermediary", "net.minecraft.class_332").replace('.', '/') + ";";
        List<String> names = List.of(resolved, "Lnet/minecraft/class_332;", "Lnet/minecraft/client/gui/DrawContext;");
        String tickResolved = "L" + FabricLoader.getInstance().getMappingResolver()
                .mapClassName("intermediary", "net.minecraft.class_9779").replace('.', '/') + ";";
        List<String> ticks = List.of(tickResolved, "Lnet/minecraft/class_9779;", "Lnet/minecraft/client/render/RenderTickCounter;");
        int count = 0;
        for (MethodNode m : cn.methods) {
            if (m.instructions == null || !m.desc.endsWith(")V")) continue;
            Type[] args = Type.getArgumentTypes(m.desc);
            if (args.length != 2 || !names.contains(args[0].getDescriptor()) || !ticks.contains(args[1].getDescriptor())) continue;
            String dcDesc = args[0].getDescriptor();
            int ctxLocal = (m.access & Opcodes.ACC_STATIC) != 0 ? 0 : 1;
            List<MethodInsnNode> calls = new java.util.ArrayList<>();
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (!(insn instanceof MethodInsnNode c) || c.name.equals("<init>")) continue;
                if (c.owner.startsWith("net/minecraft/") || c.owner.startsWith("java/") || c.owner.startsWith("kotlin/")
                        || c.owner.startsWith("com/mojang/") || c.owner.startsWith("dev/pox/")) continue;
                boolean takesCtx = false;
                for (Type t : Type.getArgumentTypes(c.desc)) if (t.getDescriptor().equals(dcDesc)) takesCtx = true;
                if (takesCtx) calls.add(c);
            }
            if (calls.isEmpty()) continue;
            InsnList head = new InsnList();
            head.add(new VarInsnNode(Opcodes.ALOAD, ctxLocal));
            head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "container", "(" + dcDesc + ")V", false));
            m.instructions.insert(head);
            for (MethodInsnNode c : calls) {
                String owner = c.owner.substring(c.owner.lastIndexOf('/') + 1);
                if (owner.contains("$")) owner = owner.substring(0, owner.indexOf('$'));
                String key = c.owner.equals(cn.name) ? owner + "." + c.name.replace("$default", "") : owner;
                InsnList before = new InsnList();
                before.add(new VarInsnNode(Opcodes.ALOAD, ctxLocal));
                before.add(new LdcInsnNode(mod));
                before.add(new LdcInsnNode(key));
                before.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "beginPart", "(" + dcDesc + "Ljava/lang/String;Ljava/lang/String;)V", false));
                InsnList after = new InsnList();
                after.add(new VarInsnNode(Opcodes.ALOAD, ctxLocal));
                after.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "endPart", "(" + dcDesc + ")V", false));
                m.instructions.insertBefore(c, before);
                m.instructions.insert(c, after);
                count++;
            }
            m.maxStack += 3;
        }
        return count;
    }

    /**
     * 2.13.2: a part's own drawing method ({@code method(DrawContext)}, e.g. the Delta client's ExcavationHud.render)
     * that draws several things through its own methods: each call becomes a part ("Excavation Stability",
     * "Excavation Target"), the method's element a container (see {@link #splitListenerCalls}).
     */
    static int splitPartCalls(ClassNode cn, String mod, String method, java.util.Map<String, String> sameAs) {
        return splitPartCalls(cn, mod, method, sameAs, drawContextNames());
    }

    public static int splitPartCalls(ClassNode cn, String mod, String method, java.util.Map<String, String> sameAs, List<String> names) {
        int count = 0;
        for (MethodNode m : cn.methods) {
            if (m.instructions == null || !m.name.equals(method) || !m.desc.endsWith(")V")) continue;
            Type[] args = Type.getArgumentTypes(m.desc);
            if (args.length < 1 || !names.contains(args[0].getDescriptor())) continue;
            String dcDesc = args[0].getDescriptor();
            int ctxLocal = (m.access & Opcodes.ACC_STATIC) != 0 ? 0 : 1;
            List<MethodInsnNode> calls = new java.util.ArrayList<>();
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (!(insn instanceof MethodInsnNode c) || !c.owner.equals(cn.name) || c.name.equals("<init>")) continue;
                Type[] ca = Type.getArgumentTypes(c.desc);
                if (ca.length > 0 && ca[0].getDescriptor().equals(dcDesc)) calls.add(c);
            }
            if (calls.size() < 2) continue;
            InsnList head = new InsnList();
            head.add(new VarInsnNode(Opcodes.ALOAD, ctxLocal));
            head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "container", "(" + dcDesc + ")V", false));
            m.instructions.insert(head);
            String owner = cn.name.substring(cn.name.lastIndexOf('/') + 1);
            for (MethodInsnNode c : calls) {
                InsnList before = new InsnList();
                before.add(new VarInsnNode(Opcodes.ALOAD, ctxLocal));
                before.add(new LdcInsnNode(mod));
                before.add(new LdcInsnNode(owner + "." + sameAs.getOrDefault(c.name, c.name)));
                before.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "beginPart", "(" + dcDesc + "Ljava/lang/String;Ljava/lang/String;)V", false));
                InsnList after = new InsnList();
                after.add(new VarInsnNode(Opcodes.ALOAD, ctxLocal));
                after.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "endPart", "(" + dcDesc + ")V", false));
                m.instructions.insertBefore(c, before);
                m.instructions.insert(c, after);
                count++;
            }
            m.maxStack += 3;
        }
        return count;
    }

    /**
     * 2.17.1: the Delta client's adventure HUD (build of 2027-01-01) with moved panels. Its renderer reads the mouse
     * once for the whole HUD and draws the tooltip after the panels; players drag, fold and scroll the panels in the
     * chat by the rectangles the panels note. Here: the mouse a panel gets is made local to its moved part
     * ({@code renderLeftPanel / renderRightPanel}), the rectangles it notes and the tooltip anchors ({@code Hover}) are
     * made screen places ({@code setLeftPanelRect / setRightPanelRect}, {@code Hover.<init>}), and the own drag's new
     * place is given back local ({@code setLeftPanelX / Y}, {@code setPanelX / Y}). Outside moved parts nothing changes.
     */
    public static int adventurePlaces(ClassNode cn) {
        int count = 0;
        for (MethodNode m : cn.methods) {
            if (m.instructions == null) continue;
            Type[] args = Type.getArgumentTypes(m.desc);
            InsnList head = new InsnList();
            boolean stat = (m.access & Opcodes.ACC_STATIC) != 0;
            int first = stat ? 0 : 1;
            if ((m.name.equals("renderLeftPanel") || m.name.equals("renderRightPanel")) && args.length == 4
                    && args[2].getSort() == Type.INT && args[3].getSort() == Type.INT) {
                for (int k = 0; k < 2; k++) {
                    int loc = first + 2 + k;
                    head.add(new VarInsnNode(Opcodes.ILOAD, loc));
                    head.add(new InsnNode(k == 0 ? Opcodes.ICONST_0 : Opcodes.ICONST_1));
                    head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "partLocal", "(II)I", false));
                    head.add(new VarInsnNode(Opcodes.ISTORE, loc));
                }
            } else if ((m.name.equals("setLeftPanelRect") || m.name.equals("setRightPanelRect")) && m.desc.equals("(IIII)V")) {
                head.add(new LdcInsnNode(m.name.equals("setLeftPanelRect") ? "delta:adventure/left" : "delta:adventure/right"));
                head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "markPart", "(Ljava/lang/String;)V", false));
                for (int k = 0; k < 4; k++) {
                    int loc = first + k;
                    head.add(new VarInsnNode(Opcodes.ILOAD, loc));
                    if (k < 2) {
                        head.add(new InsnNode(k == 0 ? Opcodes.ICONST_0 : Opcodes.ICONST_1));
                        head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "partScreen", "(II)I", false));
                    } else head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "partSize", "(I)I", false));
                    head.add(new VarInsnNode(Opcodes.ISTORE, loc));
                }
            } else if ((m.name.equals("setLeftPanelX") || m.name.equals("setLeftPanelY") || m.name.equals("setPanelX") || m.name.equals("setPanelY"))
                    && m.desc.equals("(Ljava/lang/Integer;)V")) {
                head.add(new VarInsnNode(Opcodes.ALOAD, first));
                head.add(new LdcInsnNode(m.name.startsWith("setLeft") ? "delta:adventure/left" : "delta:adventure/right"));
                head.add(new InsnNode(m.name.endsWith("X") ? Opcodes.ICONST_0 : Opcodes.ICONST_1));
                head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "markedLocal", "(Ljava/lang/Integer;Ljava/lang/String;I)Ljava/lang/Integer;", false));
                head.add(new VarInsnNode(Opcodes.ASTORE, first));
            } else if (m.name.equals("<init>") && cn.name.endsWith("$Hover") && args.length >= 3
                    && args[0].getSort() == Type.INT && args[1].getSort() == Type.INT && args[2].getSort() == Type.INT) {
                // left, right, centre y of the hovered line (before the super call: only the arguments are touched)
                for (int k = 0; k < 3; k++) {
                    head.add(new VarInsnNode(Opcodes.ILOAD, 1 + k));
                    head.add(new InsnNode(k < 2 ? Opcodes.ICONST_0 : Opcodes.ICONST_1));
                    head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "partScreen", "(II)I", false));
                    head.add(new VarInsnNode(Opcodes.ISTORE, 1 + k));
                }
            }
            if (head.size() == 0) continue;
            m.instructions.insert(head);
            m.maxStack = Math.max(m.maxStack, 3);
            count++;
        }
        return count;
    }

    static int wrapHandlers(ClassNode cn) {
        // DrawContext as it is called at runtime: intermediary in the game, Yarn names in a dev environment
        String resolved = "L" + FabricLoader.getInstance().getMappingResolver()
                .mapClassName("intermediary", "net.minecraft.class_332").replace('.', '/') + ";";
        List<String> names = List.of(resolved, "Lnet/minecraft/class_332;", "Lnet/minecraft/client/gui/DrawContext;");
        String dcDesc = null;
        for (MethodNode m : cn.methods) {
            for (Type t : Type.getArgumentTypes(m.desc)) {
                if (dcDesc == null && names.contains(t.getDescriptor())) dcDesc = t.getDescriptor();
            }
        }
        if (dcDesc == null) return 0;
        int count = 0;
        if (Boolean.getBoolean("poxhud.debug")) {
            for (MethodNode m : cn.methods) {
                int calls = 0;
                if (m.instructions != null) for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) if (i instanceof MethodInsnNode c && c.name.contains("$")) { calls++; LOG.info("Move HUD:   {} -> {}.{}{}", m.name, c.owner, c.name, c.desc); }
                LOG.info("Move HUD: method {}{} ({} $-calls)", m.name, m.desc, calls);
            }
        }
        for (MethodNode m : cn.methods) {
            int ctxLocal = -1;
            int local = (m.access & Opcodes.ACC_STATIC) != 0 ? 0 : 1;
            for (Type t : Type.getArgumentTypes(m.desc)) {
                if (t.getDescriptor().equals(dcDesc)) {
                    ctxLocal = local;
                    break;
                }
                local += t.getSize();
            }
            if (ctxLocal < 0 || m.instructions == null) continue;
            if (Boolean.getBoolean("poxhud.debug")) {
                for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) {
                    if (i instanceof MethodInsnNode c && c.name.startsWith("handler$")) LOG.info("Move HUD: {} calls {}.{}", m.name, c.owner, c.name);
                }
            }
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (!(insn instanceof MethodInsnNode call) || !call.owner.equals(cn.name) || !call.name.startsWith("handler$")) continue;
                String[] parts = call.name.split("\\$");
                if (parts.length < 4 || skip(parts[2])) continue;
                InsnList before = new InsnList();
                before.add(new VarInsnNode(Opcodes.ALOAD, ctxLocal));
                before.add(new LdcInsnNode(parts[2]));
                before.add(new LdcInsnNode(parts[3]));
                before.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "beginMod", "(" + dcDesc + "Ljava/lang/String;Ljava/lang/String;)V", false));
                HANDLERS.computeIfAbsent(parts[2], k -> java.util.concurrent.ConcurrentHashMap.newKeySet()).add(parts[3]);
                InsnList after = new InsnList();
                after.add(new VarInsnNode(Opcodes.ALOAD, ctxLocal));
                after.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "endMod", "(" + dcDesc + ")V", false));
                m.instructions.insertBefore(call, before);
                m.instructions.insert(call, after);
                m.maxStack += 3;
                count++;
            }
        }
        return count;
    }

    // ------------------------------------------------------------------ Cobblemon's battle HUD (2.14.0)

    private static List<String> drawContextNames() {
        String resolved = "L" + FabricLoader.getInstance().getMappingResolver()
                .mapClassName("intermediary", "net.minecraft.class_332").replace('.', '/') + ";";
        return List.of(resolved, "Lnet/minecraft/class_332;", "Lnet/minecraft/client/gui/DrawContext;");
    }

    private static boolean isReturn(int op) {
        return op >= Opcodes.IRETURN && op <= Opcodes.RETURN;
    }

    /** Adds {@code code} (made fresh for each place) before every return of {@code m}. */
    private static void beforeReturns(MethodNode m, java.util.function.Supplier<InsnList> code) {
        List<AbstractInsnNode> rets = new java.util.ArrayList<>();
        for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) if (isReturn(i.getOpcode())) rets.add(i);
        for (AbstractInsnNode r : rets) m.instructions.insertBefore(r, code.get());
    }

    /** Local index of the first boolean argument (-1: none). */
    private static int firstBoolean(MethodNode m) {
        int local = (m.access & Opcodes.ACC_STATIC) != 0 ? 0 : 1;
        for (Type t : Type.getArgumentTypes(m.desc)) {
            if (t.getSort() == Type.BOOLEAN) return local;
            local += t.getSize();
        }
        return -1;
    }

    /**
     * Cobblemon's battle overlay ({@code BattleOverlay}) and the Cobblemon Delta client's copy of it: each side's
     * drawing (tiles; Delta also nameplate, side effects, party column, info card) is wrapped in
     * {@code HudSlots.battleSide / battleEnd}, the hint text, Delta's turn counter and field effects in
     * {@code battlePart}; the mouse position Delta keeps in fields is moved back for moved parts, and the click areas
     * of its party columns are stored where they are shown. The battle log ({@code BattleMessagePane}, both mods) is
     * wrapped where it draws itself (HUD and battle screen), its mouse input moved back.
     */
    static int splitBattle(ClassNode cn) {
        var mr = FabricLoader.getInstance().getMappingResolver();
        return splitBattle(cn, drawContextNames(), (owner, m) -> mr.mapMethodName("intermediary", owner, m[0], m[1]));
    }

    /** As above with the names given (so the result can also be checked outside the game). */
    public static int splitBattle(ClassNode cn, List<String> names, java.util.function.BiFunction<String, String[], String> method) {
        return cn.name.endsWith("/BattleMessagePane") ? battlePane(cn, names, method) : battleOverlay(cn, names);
    }

    private static int battleOverlay(ClassNode cn, List<String> names) {
        int count = 0;
        for (MethodNode m : cn.methods) {
            if (m.instructions == null || (m.access & Opcodes.ACC_STATIC) != 0) continue;
            // mouse fields (Delta: set by its battle screen, read by hover checks)
            if (!m.name.startsWith("getMouse") && !m.name.startsWith("setMouse")) {
                for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) {
                    if (i.getOpcode() == Opcodes.GETFIELD && i instanceof FieldInsnNode f && f.owner.equals(cn.name)
                            && f.desc.equals("I") && (f.name.equals("mouseX") || f.name.equals("mouseY"))) {
                        InsnList fix = new InsnList();
                        fix.add(new InsnNode(f.name.equals("mouseX") ? Opcodes.ICONST_0 : Opcodes.ICONST_1));
                        fix.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battleMouse", "(II)I", false));
                        m.instructions.insert(i, fix);
                        m.maxStack += 1;
                        count++;
                    }
                }
            }
            if (m.name.equals("isPortraitHovered") && m.desc.startsWith("(FF")) {
                InsnList head = new InsnList();
                head.add(new VarInsnNode(Opcodes.FLOAD, 1));
                head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battleHoverAt", "(F)V", false));
                m.instructions.insert(head);
                beforeReturns(m, () -> {
                    InsnList l = new InsnList();
                    l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battleHoverDone", "()V", false));
                    return l;
                });
                m.maxStack += 1;
                count++;
                continue;
            }
            Type[] args = Type.getArgumentTypes(m.desc);
            if (args.length < 1 || !names.contains(args[0].getDescriptor()) || !m.desc.endsWith(")V")) continue;
            String dcDesc = args[0].getDescriptor();
            // the hint text ("choose an action") is drawn by the main drawing method, the one that draws the tiles
            boolean main = false;
            for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext())
                if (i instanceof MethodInsnNode c && c.owner.equals(cn.name) && c.name.equals("drawTile")) main = true;
            if (main) {
                List<MethodInsnNode> hints = new java.util.ArrayList<>();
                for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext())
                    if (i instanceof MethodInsnNode c && c.name.startsWith("drawScaledText") && c.owner.endsWith("RenderHelperKt")) hints.add(c);
                for (MethodInsnNode c : hints) {
                    InsnList before = new InsnList();
                    before.add(new VarInsnNode(Opcodes.ALOAD, 1));
                    before.add(new LdcInsnNode("battle_hint"));
                    before.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battlePart", "(" + dcDesc + "Ljava/lang/String;)V", false));
                    InsnList after = new InsnList();
                    after.add(new VarInsnNode(Opcodes.ALOAD, 1));
                    after.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battleEnd", "(" + dcDesc + ")V", false));
                    m.instructions.insertBefore(c, before);
                    m.instructions.insert(c, after);
                    count++;
                }
                m.maxStack += 3;
                continue;
            }
            InsnList head = new InsnList();
            if (args.length == 1 && flushesColumnPanel(m)) {
                // Delta (2026-12-30): the info card of a hovered party member is drawn after all columns; it moves with
                // the side whose column asked for it (remembered there, see below)
                head.add(new VarInsnNode(Opcodes.ALOAD, 1));
                head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battleKept", "(" + dcDesc + ")V", false));
                m.instructions.insert(head);
                beforeReturns(m, () -> {
                    InsnList l = new InsnList();
                    l.add(new VarInsnNode(Opcodes.ALOAD, 1));
                    l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battleEnd", "(" + dcDesc + ")V", false));
                    return l;
                });
                m.maxStack += 1;
                count++;
                continue;
            }
            switch (m.name) {
                case "drawTile", "drawNameplate", "drawSidedEffects", "drawPartyColumn", "renderExtendedBattleInfo" -> {
                    int flag = firstBoolean(m);
                    if (flag < 0) continue;
                    head.add(new VarInsnNode(Opcodes.ALOAD, 1));
                    head.add(new VarInsnNode(Opcodes.ILOAD, flag));
                    // drawTile: true = the player's side; the others: true = reversed (the opponent's side)
                    head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, m.name.equals("drawTile") ? "battleSide" : "battleSideRev",
                            "(" + dcDesc + "Z)V", false));
                }
                case "drawTurnCounter", "drawFieldIcons" -> {
                    head.add(new VarInsnNode(Opcodes.ALOAD, 1));
                    head.add(new LdcInsnNode(m.name.equals("drawTurnCounter") ? "battle_turn" : "battle_field"));
                    head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battlePart", "(" + dcDesc + "Ljava/lang/String;)V", false));
                }
                default -> {
                    continue;
                }
            }
            m.instructions.insert(head);
            beforeReturns(m, () -> {
                InsnList l = new InsnList();
                l.add(new VarInsnNode(Opcodes.ALOAD, 1));
                l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battleEnd", "(" + dcDesc + ")V", false));
                return l;
            });
            if (m.name.equals("drawPartyColumn")) {
                for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) {
                    if (i instanceof MethodInsnNode c && c.getOpcode() == Opcodes.INVOKEINTERFACE && c.owner.equals("java/util/Map")
                            && c.name.equals("put") && c.desc.equals("(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;")) {
                        m.instructions.set(c, new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battleBox",
                                "(Ljava/util/Map;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false));
                        break; // the column's click area is the first map it fills
                    }
                }
                columnExtras(m);
            }
            m.maxStack += 3;
            count++;
        }
        return count;
    }

    /** A method that draws the info card a party column asked for (Delta: {@code flushColumnPanel}). */
    private static boolean flushesColumnPanel(MethodNode m) {
        boolean reads = false, draws = false;
        for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) {
            if (i instanceof FieldInsnNode f && f.getOpcode() == Opcodes.GETFIELD && f.desc.endsWith("PendingColumnPanel;")) reads = true;
            if (i instanceof MethodInsnNode c && c.owner.endsWith("BattlePokemonInfoPanel") && c.name.startsWith("render")) draws = true;
        }
        return reads && draws;
    }

    /**
     * Delta's party column (2026-12-30 build): the info card it asks for remembers the side ({@code battleKeep}), the
     * card is kept on the screen by the moved position ({@code battleScreenH}), and the click areas for switching in
     * real-time battles are stored where they are shown ({@code battleAt}).
     */
    private static void columnExtras(MethodNode m) {
        for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) {
            if (i instanceof FieldInsnNode f && f.getOpcode() == Opcodes.PUTFIELD && f.desc.endsWith("PendingColumnPanel;")) {
                m.instructions.insert(i, new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battleKeep", "()V", false));
            } else if (i instanceof MethodInsnNode c && c.getOpcode() == Opcodes.INVOKEVIRTUAL && c.desc.equals("()I")
                    && (c.name.equals("method_4502") || c.name.equals("getScaledHeight"))) {
                m.instructions.insert(i, new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battleScreenH", "(I)I", false));
            } else if (i instanceof MethodInsnNode c && c.getOpcode() == Opcodes.INVOKESPECIAL && c.name.equals("<init>")
                    && c.owner.endsWith("$RealtimeSwitchPortraitHitbox") && c.desc.endsWith("FFFF)V")) {
                int base = m.maxLocals;
                m.maxLocals += 4;
                InsnList l = new InsnList();
                for (int k = 3; k >= 0; k--) l.add(new VarInsnNode(Opcodes.FSTORE, base + k));
                for (int k = 0; k < 4; k++) {
                    l.add(new VarInsnNode(Opcodes.FLOAD, base + k));
                    l.add(new InsnNode(k == 0 ? Opcodes.ICONST_0 : k == 1 ? Opcodes.ICONST_1 : Opcodes.ICONST_2));
                    l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battleAt", "(FI)F", false));
                }
                m.instructions.insertBefore(c, l);
            }
        }
    }

    private static int battlePane(ClassNode cn, List<String> names, java.util.function.BiFunction<String, String[], String> method) {
        int count = 0;
        // drawing (HUD and battle screen): the log is its own element, the mouse handed to it is moved back
        String render = method.apply("net.minecraft.class_339", new String[] {"method_48579", "(Lnet/minecraft/class_332;IIF)V"});
        for (MethodNode m : cn.methods) {
            if (m.instructions == null || !(m.name.equals(render) || m.name.equals("renderWidget"))) continue;
            Type[] args = Type.getArgumentTypes(m.desc);
            if (args.length != 4 || !names.contains(args[0].getDescriptor())) continue;
            String dcDesc = args[0].getDescriptor();
            InsnList head = new InsnList();
            head.add(new VarInsnNode(Opcodes.ALOAD, 1));
            head.add(new LdcInsnNode("battle_log"));
            head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battlePart", "(" + dcDesc + "Ljava/lang/String;)V", false));
            for (int axis = 0; axis < 2; axis++) {
                head.add(new VarInsnNode(Opcodes.ILOAD, 2 + axis));
                head.add(new InsnNode(axis == 0 ? Opcodes.ICONST_0 : Opcodes.ICONST_1));
                head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battleLogMouseI", "(II)I", false));
                head.add(new VarInsnNode(Opcodes.ISTORE, 2 + axis));
            }
            m.instructions.insert(head);
            beforeReturns(m, () -> {
                InsnList l = new InsnList();
                l.add(new VarInsnNode(Opcodes.ALOAD, 1));
                l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battleEnd", "(" + dcDesc + ")V", false));
                return l;
            });
            m.maxStack += 3;
            count++;
        }
        // mouse input (battle screen): moved back once, at the outermost call (the list's own code calls the others)
        String[][] input = {
                {"method_25402", "(DDI)Z", "mouseClicked"},
                {"method_25406", "(DDI)Z", "mouseReleased"},
                {"method_25403", "(DDIDD)Z", "mouseDragged"},
                {"method_25401", "(DDDD)Z", "mouseScrolled"},
                {"method_25405", "(DD)Z", "isMouseOver"}};
        for (String[] in : input) {
            String name = method.apply("net.minecraft.class_364", new String[] {in[0], in[1]});
            MethodNode own = null;
            for (MethodNode m : cn.methods) if (m.desc.equals(in[1]) && (m.name.equals(name) || m.name.equals(in[2]))) own = m;
            if (own == null) {
                // not its own: added, handing the moved-back position to the inherited one
                own = new MethodNode(Opcodes.ACC_PUBLIC, name, in[1], null, null);
                Type[] args = Type.getArgumentTypes(in[1]);
                own.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
                int local = 1;
                for (Type t : args) {
                    own.instructions.add(new VarInsnNode(t.getOpcode(Opcodes.ILOAD), local));
                    local += t.getSize();
                }
                own.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, cn.superName, name, in[1], false));
                own.instructions.add(new InsnNode(Opcodes.IRETURN));
                own.maxStack = local + 1;
                own.maxLocals = local;
                cn.methods.add(own);
            }
            InsnList head = new InsnList();
            for (int axis = 0; axis < 2; axis++) {
                head.add(new VarInsnNode(Opcodes.DLOAD, 1 + 2 * axis));
                head.add(new InsnNode(axis == 0 ? Opcodes.ICONST_0 : Opcodes.ICONST_1));
                head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battleLogMouse", "(DI)D", false));
                head.add(new VarInsnNode(Opcodes.DSTORE, 1 + 2 * axis));
            }
            head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battleLogEnter", "()V", false));
            own.instructions.insert(head);
            beforeReturns(own, () -> {
                InsnList l = new InsnList();
                l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SLOTS, "battleLogExit", "()V", false));
                return l;
            });
            own.maxStack += 3;
            count++;
        }
        return count;
    }
}
