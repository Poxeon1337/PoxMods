package dev.pox.poxhotbar.editormixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatInputSuggestor;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Command suggestions and hints of the chat are placed from the bottom of the screen; when the chat field was moved
 * with the chat (PoxKeyAtlas "Move HUD") they are shifted along, and their mouse handling with them.
 */
@Mixin(ChatInputSuggestor.class)
public abstract class ChatInputSuggestorMixin {
    @Shadow
    @Final
    Screen owner;

    @Shadow
    @Final
    TextFieldWidget textField;

    private int poxhud$dy() {
        if (!(owner instanceof ChatScreen) || textField == null) return 0;
        return textField.getY() - (owner.height - 12);
    }

    @WrapMethod(method = "render")
    private void poxhud$render(DrawContext ctx, int mouseX, int mouseY, Operation<Void> original) {
        int dy = poxhud$dy();
        if (dy == 0) {
            original.call(ctx, mouseX, mouseY);
            return;
        }
        ctx.getMatrices().push();
        ctx.getMatrices().translate(0f, (float) dy, 0f);
        try {
            original.call(ctx, mouseX, mouseY - dy);
        } finally {
            ctx.getMatrices().pop();
        }
    }

    @WrapMethod(method = "mouseClicked")
    private boolean poxhud$click(double mouseX, double mouseY, int button, Operation<Boolean> original) {
        return original.call(mouseX, mouseY - poxhud$dy(), button);
    }
}
