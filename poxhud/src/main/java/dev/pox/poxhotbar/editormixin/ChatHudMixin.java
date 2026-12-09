package dev.pox.poxhotbar.editormixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pox.poxhotbar.editor.HudSlots;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.ChatHud;
import org.spongepowered.asm.mixin.Mixin;

/**
 * The chat as a movable element. Mouse positions on the chat (hovering and clicking links, the message indicators) are turned back into the chat's
 * own coordinates, so they still hit the right line after the chat was moved or resized in "Move HUD".
 */
// priority 5000: the outermost wrap, so the chat's move is the same for every mod inside (PoxChat's guard sits at 4000)
@Mixin(value = ChatHud.class, priority = 5000)
public abstract class ChatHudMixin {
    /** The chat is one movable element, also when the open chat screen draws it (outside InGameHud). */
    @WrapMethod(method = "render")
    private void poxhud$render(net.minecraft.client.gui.DrawContext ctx, int tick, int mouseX, int mouseY, boolean focused,
                                    Operation<Void> original) {
        if (HudSlots.editorOpen && !focused) return; // the editor draws the open chat itself
        HudSlots.wrap(ctx, "chat", () -> original.call(ctx, tick, mouseX, mouseY, focused));
    }

    @WrapMethod(method = "toChatLineX")
    private double poxhud$lineX(double x, Operation<Double> original) {
        float[] t = transform();
        return original.call(t == null ? x : (x - t[0]) / t[2]);
    }

    @WrapMethod(method = "toChatLineY")
    private double poxhud$lineY(double y, Operation<Double> original) {
        float[] t = transform();
        return original.call(t == null ? y : (y - t[1]) / t[2]);
    }

    private static float[] transform() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return HudSlots.chatTransform(mc.getWindow().getScaledWidth(), mc.getWindow().getScaledHeight());
    }
}
