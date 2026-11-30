package dev.pox.poxhotbar.editormixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pox.poxhotbar.editor.HudSlots;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The chat input field follows the chat when it was moved or resized in "Move HUD": as far below it as in vanilla and
 * exactly as wide as the chat's background.
 */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin extends Screen {
    @Shadow
    protected TextFieldWidget chatField;

    protected ChatScreenMixin(Text title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void poxhud$placeField(CallbackInfo ci) {
        float[] t = HudSlots.chatTransform(width, height);
        if (t == null || chatField == null || client == null) return;
        ChatHud chat = client.inGameHud.getChatHud();
        // vanilla chat background: x 0 .. (width units + 12) * chat scale, bottom at height - 40; the field sits as far
        // below it as in vanilla (y = bottom + 28) and its background is exactly as wide as the chat's
        double f = chat.getChatScale();
        float s = t[2];
        int units = (int) Math.ceil(chat.getWidth() / f);
        float left = t[0], right = t[0] + (float) ((units + 12) * f) * s;
        float bottom = t[1] + (height - 40) * s;
        int x = Math.max(2, Math.round(left) + 2);
        int w = Math.max(60, Math.min(width - x, Math.round(right) - x + 2));
        int y = Math.max(2, Math.min(height - 12, Math.round(bottom + 28)));
        chatField.setX(x);
        chatField.setY(y);
        chatField.setWidth(w);
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/DrawContext;fill(IIIII)V"))
    private void poxhud$fieldBackground(DrawContext ctx, int x1, int y1, int x2, int y2, int color, Operation<Void> original) {
        if (chatField != null && (chatField.getX() != 4 || chatField.getY() != height - 12)) {
            int x = chatField.getX(), y = chatField.getY();
            original.call(ctx, x - 2, y - 2, x + chatField.getWidth() - 2, y + 10, color);
        } else {
            original.call(ctx, x1, y1, x2, y2, color);
        }
    }
}
