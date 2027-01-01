package dev.poxshapes;

import dev.poxshapes.render.ShapeRenderer;
import dev.poxshapes.ui.Hud;
import dev.poxshapes.ui.PoxScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** PoxShapes: client-side building guides (circles, spheres, domes ...). */
public final class PoxShapes implements ClientModInitializer {
    public static final String MOD_ID = "poxshapes";
    public static final Logger LOG = LoggerFactory.getLogger("PoxShapes");

    private static final String CATEGORY = "key.categories.poxshapes";
    public static KeyBinding OPEN, TOGGLE, LAYER_UP, LAYER_DOWN, LAYER_TOGGLE, CHECK_TOGGLE, LAYER_NEXT, MARK_A, MARK_B, LIVE, FOCUS, MATERIALS, NEXT_PROBLEM, IMPORT_CODE, PLANNER, RADIAL, PATH_POINT, SURFACE, LIGHT,
            ADJUST, COPY_PROPS, PASTE_PROPS, STEP_NEXT, STEP_PREV, PLACE_REAL, UNDO_REAL, TIMELAPSE;

    @Override
    public void onInitializeClient() {
        ShapesTasks.install(); // projects for to-do displays
        dev.poxshapes.ui.Hud.declarePanel();
        Storage.loadSettings();
        dev.poxshapes.ui.UiSettings.MOD_ID = "poxshapes";
        dev.poxshapes.ui.UiSettings.ICON_ATLAS = "/assets/poxshapes/textures/gui/icons.png";

        OPEN = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.open", 85, CATEGORY));          // U (K belongs to PoxInventory)
        TOGGLE = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.toggle", -1, CATEGORY));      // unbound
        LAYER_UP = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.layer_up", 266, CATEGORY));   // Page Up
        LAYER_DOWN = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.layer_down", 267, CATEGORY)); // Page Down
        LAYER_TOGGLE = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.layer_toggle", -1, CATEGORY));
        LAYER_NEXT = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.layer_next", 269, CATEGORY)); // End
        MARK_A = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.mark_a", -1, CATEGORY));
        MARK_B = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.mark_b", -1, CATEGORY));
        CHECK_TOGGLE = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.check_toggle", -1, CATEGORY));
        LIVE = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.live", -1, CATEGORY));
        FOCUS = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.focus", -1, CATEGORY));
        MATERIALS = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.materials", -1, CATEGORY));
        NEXT_PROBLEM = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.next_problem", -1, CATEGORY));
        IMPORT_CODE = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.import_code", -1, CATEGORY));
        PLANNER = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.planner", -1, CATEGORY));
        RADIAL = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.radial", 268, CATEGORY));   // Home, hold (next to Page Up / Down and End; the letters are all taken by other mods)
        PATH_POINT = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.path_point", -1, CATEGORY));
        SURFACE = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.surface", -1, CATEGORY));
        LIGHT = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.light", -1, CATEGORY));
        ADJUST = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.adjust", 342, CATEGORY));   // Left Alt (hold)
        COPY_PROPS = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.copy_props", -1, CATEGORY));
        PASTE_PROPS = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.paste_props", -1, CATEGORY));
        STEP_NEXT = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.step_next", -1, CATEGORY));
        STEP_PREV = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.step_prev", -1, CATEGORY));
        PLACE_REAL = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.place_real", -1, CATEGORY));
        TIMELAPSE = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.timelapse", -1, CATEGORY));
        UNDO_REAL = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxshapes.undo_real", -1, CATEGORY));
        ChatCodes.register();
        dev.poxshapes.creative.WorldWriter.register();
        dev.poxshapes.shape.Blueprint.slanter = Slant::turn;

        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((pl, w, hand, hit) -> {
            if (Inv.blockMerge(pl, w, hand, hit)) return net.minecraft.util.ActionResult.FAIL;
            if (w.isClient && pl == MinecraftClient.getInstance().player) Chests.used(w, hit.getBlockPos());
            return net.minecraft.util.ActionResult.PASS;
        });
        ClientTickEvents.START_CLIENT_TICK.register(CopyBuild::tick);
        ClientTickEvents.START_CLIENT_TICK.register(BuildWatch::tick);
        ClientTickEvents.START_CLIENT_TICK.register(PickBlock::tick);
        ClientTickEvents.END_CLIENT_TICK.register(FileWatch::tick);
        ClientTickEvents.END_CLIENT_TICK.register(PoxShapes::tick);
        ClientTickEvents.END_CLIENT_TICK.register(dev.poxshapes.ui.LiveEditorScreen::keepCamera);
        WorldRenderEvents.BEFORE_DEBUG_RENDER.register(ctx -> { if (Settings.renderStage == 0) ShapeRenderer.render(ctx); });
        WorldRenderEvents.AFTER_ENTITIES.register(ctx -> { if (Settings.renderStage == 1) ShapeRenderer.render(ctx); });
        WorldRenderEvents.LAST.register(ctx -> { if (Settings.renderStage == 2) ShapeRenderer.render(ctx); });
        WorldRenderEvents.AFTER_ENTITIES.register(ctx -> { if (dev.poxshapes.render.Timelapse.active != null) dev.poxshapes.render.Timelapse.render(ctx); else Details.render(ctx); });
        WorldRenderEvents.BEFORE_DEBUG_RENDER.register(dev.poxshapes.render.LiveRender::render);
        HudRenderCallback.EVENT.register(Hud::render);
        HudRenderCallback.EVENT.register((c, t) -> LightOverlay.renderHud(c));
        WorldRenderEvents.LAST.register(dev.poxshapes.render.Projector::capture);
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(() -> ShapeManager.onJoin(client)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ShapeManager.onDisconnect());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> { dev.poxshapes.route.Routes.flush(); ShapeManager.save(); });
        LOG.info("PoxShapes ready");
    }

    /** The first time in a world: which key opens the menu, and the quick menu does not share its key with another mod. */
    private static void firstSteps(MinecraftClient mc) {
        if (mc.player == null || mc.player.age < 60) return;
        if (!Settings.hinted) {
            Settings.hinted = true;
            if (!OPEN.isUnbound()) ShapeManager.tell("PoxShapes: press " + keyName(OPEN) + " to plan circles, domes, roofs or a copy of a build");
            Storage.saveSettings();
        }
        if (!Settings.radialMoved) {
            Settings.radialMoved = true;
            // its key was R up to 1.56, which other mods use too (send out a Pokemon, reload the shaders): then only one of them works
            net.minecraft.client.util.InputUtil.Key home = net.minecraft.client.util.InputUtil.fromKeyCode(268, 0);
            boolean twice = false, free = true;
            for (KeyBinding k : mc.options.allKeys) if (k != RADIAL) {
                twice |= !k.isUnbound() && k.equals(RADIAL);
                free &= !k.getBoundKeyTranslationKey().equals(home.getTranslationKey());
            }
            if (twice && free && RADIAL.getBoundKeyTranslationKey().equals("key.keyboard.r")) {
                RADIAL.setBoundKey(home);
                KeyBinding.updateKeysByCode();
                mc.options.write();
                ShapeManager.tell("PoxShapes: another mod uses R too, so the quick menu is on the key " + keyName(RADIAL) + " now");
            }
            Storage.saveSettings();
        }
    }

    private static void tick(MinecraftClient mc) {
        if (!Settings.hinted || !Settings.radialMoved) firstSteps(mc);
        while (OPEN.wasPressed()) {
            if (mc.currentScreen == null) mc.setScreen(new PoxScreen(null));
        }
        while (TOGGLE.wasPressed()) toggleShown(mc);
        while (LAYER_TOGGLE.wasPressed()) toggleLayers(mc);
        while (LIVE.wasPressed()) {
            if (mc.currentScreen == null && mc.world != null) mc.setScreen(new dev.poxshapes.ui.LiveEditorScreen(null));
        }
        while (CHECK_TOGGLE.wasPressed()) toggleCheck(mc);
        while (LAYER_NEXT.wasPressed()) ShapeManager.jumpToUnfinishedLayer();
        while (FOCUS.wasPressed()) toggleFocus(mc);
        while (MATERIALS.wasPressed()) {
            var sel = ShapeManager.selected();
            if (mc.currentScreen == null && sel != null) mc.setScreen(new dev.poxshapes.ui.MaterialScreen(null, sel));
        }
        while (NEXT_PROBLEM.wasPressed()) Problems.next();
        while (IMPORT_CODE.wasPressed()) ChatCodes.importPending();
        while (SURFACE.wasPressed()) {
            if (net.minecraft.client.gui.screen.Screen.hasControlDown()) Surface.undoLast(); else Surface.guideAtCrosshair(mc);
        }
        while (LIGHT.wasPressed()) {
            Settings.lightOverlay = !Settings.lightOverlay;
            Storage.saveSettings();
            Stats.toast(Settings.lightOverlay ? "Light level overlay on" : "Light level overlay off");
        }
        while (RADIAL.wasPressed()) if (mc.currentScreen == null) mc.setScreen(new dev.poxshapes.ui.RadialScreen());
        while (PATH_POINT.wasPressed()) {
            int[] b = ShapeManager.crosshairBlock();
            if (b != null) dev.poxshapes.route.Routes.keyPoint(b); else Stats.toast("Look at a block first");
        }
        while (PLANNER.wasPressed()) if (mc.currentScreen == null) mc.setScreen(new dev.poxshapes.ui.PlannerScreen(null));
        while (MARK_A.wasPressed()) ShapeManager.mark(true);
        while (MARK_B.wasPressed()) ShapeManager.mark(false);
        while (COPY_PROPS.wasPressed()) {
            var t = ShapeManager.shapeAtCrosshair();
            var sel = t != null ? t : ShapeManager.selected();
            if (sel != null) ShapeManager.copyProps(sel); else Stats.toast("Select a shape or look at one");
        }
        while (PASTE_PROPS.wasPressed()) { var sel = ShapeManager.selected(); if (sel != null) ShapeManager.pasteProps(sel); }
        while (PLACE_REAL.wasPressed()) dev.poxshapes.creative.Placing.selected();
        while (TIMELAPSE.wasPressed()) if (mc.currentScreen == null && mc.world != null) dev.poxshapes.ui.TimelapseScreen.open(null, ShapeManager.selected());
        while (UNDO_REAL.wasPressed()) dev.poxshapes.creative.Placing.undo();
        while (STEP_NEXT.wasPressed()) BuildGuide.step(1);
        while (STEP_PREV.wasPressed()) BuildGuide.step(-1);
        // holding "adjust": Page Up / Down move the selected shape instead of the layer
        if (Adjust.held(mc)) {
            while (LAYER_UP.wasPressed()) Adjust.move(0, 1, 0);
            while (LAYER_DOWN.wasPressed()) Adjust.move(0, -1, 0);
        }
        // the build guide uses the layer keys for its steps
        if (BuildGuide.active()) {
            while (LAYER_UP.wasPressed()) BuildGuide.step(1);
            while (LAYER_DOWN.wasPressed()) BuildGuide.step(-1);
        }
        while (LAYER_UP.wasPressed()) stepLayer(mc, 1);
        while (LAYER_DOWN.wasPressed()) stepLayer(mc, -1);
        Adjust.tick(mc);
        BuildGuide.tick(mc);
        ShapeManager.tick(mc);
        if (mc.world != null) dev.poxshapes.route.Routes.tick();
        Inv.tick(mc);
        Chests.tick(mc);
        Analysis.tick(mc);
        Plan.tick();
        ChatCodes.tick(mc);
        Overlays.tick(mc);
        LightOverlay.tick(mc);
        dev.poxshapes.creative.WorldWriter.tick(mc);
        dev.poxshapes.creative.Placing.tick();
    }

    public static void toggleShown(MinecraftClient mc) {
        Settings.showAll = !Settings.showAll;
        Stats.toast(Settings.showAll ? "Shapes shown" : "Shapes hidden");
        Sounds.toggle(Settings.showAll);
        ShapeManager.markDirty();
    }

    public static void toggleLayers(MinecraftClient mc) {
        if (Settings.layerMode == 0) {
            Settings.layerMode = 2;
            if (mc.player != null) Settings.fixedLayer = (int) Math.floor(mc.player.getY());
        } else Settings.layerMode = 0;
        Stats.toast("Layer mode: " + Settings.LAYER_MODES[Settings.layerMode]);
        Sounds.toggle(Settings.layerMode != 0);
        ShapeManager.markDirty();
    }

    public static void toggleCheck(MinecraftClient mc) {
        Settings.checkWrong = !Settings.checkWrong;
        ShapeManager.rebuildAll();
        Stats.toast(Settings.checkWrong ? "Wrong block check on" : "Wrong block check off");
        Sounds.toggle(Settings.checkWrong);
        ShapeManager.markDirty();
    }

    public static void toggleFocus(MinecraftClient mc) {
        if (Settings.focusMode != 0) Focus.choose(null);
        else {
            PickBlock.Target t = PickBlock.aim(mc, true);
            if (t != null && t.block() != null) Focus.choose(t.block());
            else { Settings.focusMode = 1; Stats.toast("Focus: block in your hand"); ShapeManager.markDirty(); }
        }
        Sounds.toggle(Settings.focusMode != 0);
    }

    public static void stepLayer(MinecraftClient mc, int d) {
        if (Settings.layerMode != 2) {
            int base = Settings.layerMode == 1 && mc.player != null ? (int) Math.floor(mc.player.getY()) : Settings.fixedLayer;
            if (Settings.layerMode == 0 && mc.player != null) base = (int) Math.floor(mc.player.getY()) - d;
            Settings.layerMode = 2;
            Settings.fixedLayer = base;
        }
        Settings.fixedLayer += d;
        Stats.toast("Layer Y " + Settings.fixedLayer);
        Sounds.step(d > 0);
        ShapeManager.markDirty();
    }

    public static String keyName(KeyBinding k) {
        if (k == null) return "-";
        if (k.isUnbound()) return "not set";
        return k.getBoundKeyLocalizedText().getString();
    }
}
