package dev.pox.poxhotbar.editormixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pox.poxhotbar.editor.HudSlots;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.JumpingMount;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.scoreboard.ScoreboardObjective;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Wraps each part of the vanilla HUD in a movable slot. @WrapMethod keeps the matrix stack balanced
 * even if another mod cancels the method from inside.
 */
@Mixin(InGameHud.class)
public abstract class InGameHudMixin {
    @WrapMethod(method = "render")
    private void poxhud$frame(DrawContext ctx, RenderTickCounter tick, Operation<Void> original) {
        HudSlots.beginFrame();
        // In the HUD editor the HUD is drawn as if no menu were open: mods that hide their HUD in menus
        // (Cobblemon's party, minimaps ...) show it, so it can be placed.
        net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
        net.minecraft.client.gui.screen.Screen screen = mc.currentScreen;
        boolean editor = screen instanceof dev.pox.poxhotbar.editor.HudEditorScreen;
        if (editor) mc.currentScreen = null;
        try {
            original.call(ctx, tick);
        } finally {
            if (editor && mc.currentScreen == null) mc.currentScreen = screen;
            HudSlots.endFrame(ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight());
        }
    }

    @WrapMethod(method = "renderHotbar")
    private void poxhud$hotbar(DrawContext ctx, RenderTickCounter tick, Operation<Void> original) {
        HudSlots.wrap(ctx, "hotbar", () -> original.call(ctx, tick));
    }

    @WrapMethod(method = "renderStatusBars")
    private void poxhud$statusBars(DrawContext ctx, Operation<Void> original) {
        HudSlots.wrap(ctx, "air", () -> original.call(ctx));
    }

    @WrapMethod(method = "renderHealthBar")
    private void poxhud$health(DrawContext ctx, PlayerEntity player, int x, int y, int lines, int regenIndex,
                                    float maxHealth, int lastHealth, int health, int absorption, boolean blinking,
                                    Operation<Void> original) {
        HudSlots.wrap(ctx, "health", () -> original.call(ctx, player, x, y, lines, regenIndex, maxHealth, lastHealth,
                health, absorption, blinking));
    }

    @WrapMethod(method = "renderArmor")
    private static void poxhud$armor(DrawContext ctx, PlayerEntity player, int i, int j, int k, int x,
                                          Operation<Void> original) {
        HudSlots.wrap(ctx, "armor", () -> original.call(ctx, player, i, j, k, x));
    }

    @WrapMethod(method = "renderFood")
    private void poxhud$food(DrawContext ctx, PlayerEntity player, int top, int right, Operation<Void> original) {
        HudSlots.wrap(ctx, "food", () -> original.call(ctx, player, top, right));
    }

    @WrapMethod(method = "renderMountHealth")
    private void poxhud$mountHealth(DrawContext ctx, Operation<Void> original) {
        HudSlots.wrap(ctx, "mount_health", () -> original.call(ctx));
    }

    @WrapMethod(method = "renderExperienceBar")
    private void poxhud$xpBar(DrawContext ctx, int x, Operation<Void> original) {
        HudSlots.wrap(ctx, "experience", () -> original.call(ctx, x));
    }

    @WrapMethod(method = "renderExperienceLevel")
    private void poxhud$xpLevel(DrawContext ctx, RenderTickCounter tick, Operation<Void> original) {
        HudSlots.wrap(ctx, "experience", () -> original.call(ctx, tick));
    }

    @WrapMethod(method = "renderMountJumpBar")
    private void poxhud$jumpBar(JumpingMount mount, DrawContext ctx, int x, Operation<Void> original) {
        HudSlots.wrap(ctx, "experience", () -> original.call(mount, ctx, x));
    }

    @WrapMethod(method = "renderHeldItemTooltip")
    private void poxhud$heldItem(DrawContext ctx, Operation<Void> original) {
        HudSlots.wrap(ctx, "held_item", () -> original.call(ctx));
    }

    @WrapMethod(method = "renderCrosshair")
    private void poxhud$crosshair(DrawContext ctx, RenderTickCounter tick, Operation<Void> original) {
        HudSlots.wrap(ctx, "crosshair", () -> original.call(ctx, tick));
    }

    @WrapMethod(method = "renderStatusEffectOverlay")
    private void poxhud$effects(DrawContext ctx, RenderTickCounter tick, Operation<Void> original) {
        HudSlots.wrap(ctx, "effects", () -> original.call(ctx, tick));
    }

    @WrapMethod(method = "renderScoreboardSidebar(Lnet/minecraft/client/gui/DrawContext;Lnet/minecraft/scoreboard/ScoreboardObjective;)V")
    private void poxhud$scoreboard(DrawContext ctx, ScoreboardObjective objective, Operation<Void> original) {
        HudSlots.wrap(ctx, "scoreboard", () -> original.call(ctx, objective));
    }

    @WrapMethod(method = "renderOverlayMessage")
    private void poxhud$actionBar(DrawContext ctx, RenderTickCounter tick, Operation<Void> original) {
        HudSlots.wrap(ctx, "actionbar", () -> original.call(ctx, tick));
    }

    @WrapMethod(method = "renderTitleAndSubtitle")
    private void poxhud$title(DrawContext ctx, RenderTickCounter tick, Operation<Void> original) {
        HudSlots.wrap(ctx, "title", () -> original.call(ctx, tick));
    }

    // the chat is wrapped in ChatHudMixin (ChatHud.render): an open chat screen draws it itself, outside this class

    @WrapMethod(method = "renderPlayerList")
    private void poxhud$playerList(DrawContext ctx, RenderTickCounter tick, Operation<Void> original) {
        // selected in the HUD editor: shown as if Tab were held
        net.minecraft.client.option.KeyBinding tab = net.minecraft.client.MinecraftClient.getInstance().options.playerListKey;
        boolean preview = HudSlots.editorOpen && "playerlist".equals(HudSlots.previewing) && !tab.isPressed();
        if (preview) tab.setPressed(true);
        try {
            HudSlots.wrap(ctx, "playerlist", () -> original.call(ctx, tick));
        } finally {
            if (preview) tab.setPressed(false);
        }
    }
}
