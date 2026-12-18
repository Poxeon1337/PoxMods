package dev.pox.poxhotbar.editor;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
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
                int n = targetClassName.endsWith(".DeltaClient") ? splitListenerCalls(targetClass, "deltaclient")
                        : splitPartCalls(targetClass, "deltaclient", "render",
                                // the luck tip belongs to the right panel and moves with it
                                java.util.Map.of("renderLuckTooltip", "renderRightPanel"));
                if (n > 0) LOG.info("Move HUD: {} HUD parts of the Delta client can be moved one by one", n);
            } catch (Throwable t) {
                LOG.warn("Move HUD: could not split the Delta client's HUD listeners", t);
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
        String resolved = "L" + FabricLoader.getInstance().getMappingResolver()
                .mapClassName("intermediary", "net.minecraft.class_332").replace('.', '/') + ";";
        List<String> names = List.of(resolved, "Lnet/minecraft/class_332;", "Lnet/minecraft/client/gui/DrawContext;");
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
}
