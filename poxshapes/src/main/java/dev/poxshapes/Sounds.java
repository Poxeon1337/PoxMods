package dev.poxshapes;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

/** Soft UI sounds (Keyscope rule: soft click on press, quiet tick on hover, can be turned off). */
public final class Sounds {
    private Sounds() {}

    private static final SoundEvent CLICK = SoundEvent.of(Identifier.of("minecraft", "ui.button.click"));
    private static final SoundEvent HAT = SoundEvent.of(Identifier.of("minecraft", "block.note_block.hat"));
    private static final SoundEvent CHIME = SoundEvent.of(Identifier.of("minecraft", "block.note_block.chime"));
    private static final SoundEvent BELL = SoundEvent.of(Identifier.of("minecraft", "block.note_block.bell"));
    private static final SoundEvent LEVEL = SoundEvent.of(Identifier.of("minecraft", "entity.player.levelup"));
    private static final SoundEvent BASS = SoundEvent.of(Identifier.of("minecraft", "block.note_block.bass"));

    private static long lastHover;

    static void play(SoundEvent e, float pitch, float vol) {
        if (!Settings.sounds || Settings.volume <= 0.001f) return;
        try {
            MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(e, pitch, vol * Settings.volume));
        } catch (Exception ignored) {
        }
    }

    public static void click() { play(CLICK, 1.15f, 0.22f); }
    public static void toggle(boolean on) { play(HAT, on ? 1.6f : 1.2f, 0.5f); }
    public static void danger() { play(BASS, 0.8f, 0.5f); }

    public static void hover() {
        if (!Settings.hoverSounds) return;
        long now = System.currentTimeMillis();
        if (now - lastHover < 40) return;
        lastHover = now;
        play(HAT, 2.0f, 0.12f);
    }

    public static void layerDone() { if (Settings.completionSounds) play(CHIME, 1.4f, 0.6f); }
    public static void shapeDone() { if (Settings.completionSounds) play(LEVEL, 1.2f, 0.4f); }
    public static void wrong() { play(BASS, 0.6f, 0.7f); }
    public static void step(boolean up) { play(BELL, up ? 1.5f : 1.2f, 0.25f); }
}
