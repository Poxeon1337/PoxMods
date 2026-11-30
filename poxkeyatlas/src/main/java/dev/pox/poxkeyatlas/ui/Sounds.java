package dev.pox.poxkeyatlas.ui;

import dev.pox.poxkeyatlas.PoxKeyAtlasConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;

import java.util.concurrent.ThreadLocalRandom;

/** UI sounds: typing for keyboard keys, clicking for mouse buttons, a soft tick for hovering. */
public final class Sounds {
    private static final SoundEvent KEY = SoundEvent.of(Identifier.of("poxkeyatlas", "ui.key"));
    private static final SoundEvent MOUSE = SoundEvent.of(Identifier.of("poxkeyatlas", "ui.mouse"));
    private static final SoundEvent HOVER = SoundEvent.of(Identifier.of("poxkeyatlas", "ui.hover"));
    private static final SoundEvent HOVER_MOUSE = SoundEvent.of(Identifier.of("poxkeyatlas", "ui.hover_mouse"));

    private static long lastHover;

    private Sounds() {
    }

    public static void key() {
        play(KEY, 0.94f + ThreadLocalRandom.current().nextFloat() * 0.12f, 0.9f);
    }

    public static void mouse() {
        play(MOUSE, 0.96f + ThreadLocalRandom.current().nextFloat() * 0.08f, 0.9f);
    }

    public static void hover(boolean mouseButton) {
        long now = Util.getMeasuringTimeMs();
        if (now - lastHover < 35) {
            return; // sweeping across many keys should not machine-gun
        }
        lastHover = now;
        float pitch = 0.97f + ThreadLocalRandom.current().nextFloat() * 0.06f;
        play(mouseButton ? HOVER_MOUSE : HOVER, pitch, mouseButton ? 0.55f : 0.45f);
    }

    private static void play(SoundEvent event, float pitch, float volume) {
        PoxKeyAtlasConfig cfg = PoxKeyAtlasConfig.get();
        if (!cfg.sounds || cfg.soundVolume <= 0f) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.getSoundManager() == null) {
            return;
        }
        client.getSoundManager().play(PositionedSoundInstance.master(event, pitch, volume * cfg.soundVolume));
    }
}
