package dev.poxshapes.mixin;

import dev.poxshapes.Details;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.block.entity.SignText;
import net.minecraft.client.gui.screen.ingame.AbstractSignEditScreen;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A sign that has a text in the plan: the text already stands in the window, "Done" writes it. */
@Mixin(AbstractSignEditScreen.class)
public abstract class SignEditMixin {
    @Shadow @Final private SignBlockEntity blockEntity;
    @Shadow private SignText text;
    @Shadow @Final private String[] messages;
    @Shadow @Final private boolean front;

    @Inject(method = "init", at = @At("TAIL"))
    private void poxshapes$fill(CallbackInfo ci) {
        for (String m : messages) if (m != null && !m.isBlank()) return;       // something is written there already
        String[] l = Details.textFor(blockEntity.getPos(), front);
        if (l == null) return;
        for (int i = 0; i < messages.length && i < l.length; i++) {
            messages[i] = l[i];
            text = text.withMessage(i, Text.literal(l[i]));
        }
        blockEntity.setText(text, front);
    }
}
