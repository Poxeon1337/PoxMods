package dev.pox.inventory.core;

import java.util.Random;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

/**
 * PoxUI look (API 30, 2026-11): the settings every mod's kit copy shares (animations, easter eggs, chosen click and
 * hover sound) and the UI sounds themselves.
 */
public final class PoxUi {
	private PoxUi() {}

	public static final String[] CLICKS = {"soft", "tock", "snap", "pop"};
	public static final String[] HOVERS = {"tick", "tap", "blip", "none"};
	private static final Random RND = new Random();

	/** Keys sinking, cracks, lever swing, tooltip fade. */
	public static boolean animations() {
		return UiPrefs.uiAnimations;
	}

	/** Small surprises when a control is used far too often. */
	public static boolean easterEggs() {
		return UiPrefs.uiEasterEggs && UiPrefs.uiAnimations;
	}

	/**
	 * Plays a UI sound: press, release, hover, on, off, danger, blocked, broken, crack, repair, notch, zap, popout,
	 * ploink. press / release / on / off use the chosen click sound, hover the chosen hover sound (or none).
	 * pitch 0.5..2, volume 0..1.
	 */
	public static void sound(String kind, float pitch, float volume) {
		String id;
		switch (kind) {
			case "press", "on", "off" -> id = "click_" + CLICKS[0];
			case "release" -> id = "release_" + CLICKS[0];
			case "hover" -> {
				String h = HOVERS[0];
				if (h.equals("none")) return;
				id = "hover_" + h;
			}
			default -> id = kind;
		}
		play(Identifier.of("poxinventory", "ui." + id), pitch, volume);
	}

	/** A note of the note block (harp, or bass two octaves lower); midi 54..78 (bass 30..54). */
	public static void note(int midi, boolean bass) {
		float pitch = (float) Math.pow(2, (midi - (bass ? 42 : 66)) / 12.0);
		play(Identifier.ofVanilla(bass ? "block.note_block.bass" : "block.note_block.harp"), pitch, bass ? 0.5f : 0.6f);
	}

	/** Any note: bass below F#3, harp up to F#5, bell above; notes out of range move by octaves. */
	public static void note(int midi) {
		while (midi < 30) midi += 12;
		while (midi > 102) midi -= 12;
		if (midi < 54) note(midi, true);
		else if (midi <= 78) note(midi, false);
		else play(Identifier.ofVanilla("block.note_block.bell"), (float) Math.pow(2, (midi - 90) / 12.0), 0.35f);
	}

	/**
	 * A note on a note-block instrument: harp, bass, flute, bell, guitar, chime, xylophone, iron_xylophone, cow_bell,
	 * didgeridoo, bit, banjo, pling, basedrum, snare, hat. Out of the instrument's two octaves the note moves by octaves.
	 */
	public static void note(int midi, String instrument, float volume) {
		int base = switch (instrument) {
			case "bass", "didgeridoo" -> 42;
			case "guitar" -> 54;
			case "flute", "cow_bell" -> 78;
			case "bell", "chime", "xylophone" -> 90;
			default -> 66;
		};
		while (midi < base - 12) midi += 12;
		while (midi > base + 12) midi -= 12;
		play(Identifier.ofVanilla("block.note_block." + instrument), (float) Math.pow(2, (midi - base) / 12.0), volume);
	}

	private static int[] moonlight, voices;

	/** Like {@link #moonlight()}, as triples (tick, midi, voice): voice 0 bass, 1 triplets, 2 melody. */
	public static synchronized int[] moonlightVoices() {
		if (voices == null) {
			java.util.List<Integer> v = new java.util.ArrayList<>();
			try (java.io.InputStream in = PoxUi.class.getResourceAsStream("/assets/poxinventory/moonlight.txt")) {
				if (in != null) for (String l : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\\n")) {
					if (l.isBlank() || l.startsWith("#")) continue;
					String[] p = l.trim().split(" ");
					v.add(Integer.parseInt(p[0]));
					v.add(Integer.parseInt(p[1]));
					v.add(p.length > 2 ? Integer.parseInt(p[2]) : 1);
				}
			} catch (Exception ignored) {
			}
			voices = v.stream().mapToInt(Integer::intValue).toArray();
		}
		return voices;
	}

	/**
	 * Beethoven's Moonlight Sonata, 1st movement (1801, public domain), for the concert easter egg: pairs of
	 * (tick, midi), tick = 1/48 of a whole note, sorted. Empty if the notes cannot be read.
	 */
	public static synchronized int[] moonlight() {
		if (moonlight == null) {
			java.util.List<Integer> v = new java.util.ArrayList<>();
			try (java.io.InputStream in = PoxUi.class.getResourceAsStream("/assets/poxinventory/moonlight.txt")) {
				if (in != null) for (String l : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\n")) {
					if (l.isBlank() || l.startsWith("#")) continue;
					String[] p = l.trim().split(" ");
					v.add(Integer.parseInt(p[0]));
					v.add(Integer.parseInt(p[1]));
				}
			} catch (Exception ignored) {
			}
			moonlight = v.stream().mapToInt(Integer::intValue).toArray();
		}
		return moonlight;
	}

	/** A little higher or lower each time: base * (1 +- range). */
	public static float vary(float base, float range) {
		return base * (1 - range + RND.nextFloat() * range * 2);
	}

	private static void play(Identifier id, float pitch, float volume) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc == null || mc.getSoundManager() == null) return;
		mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvent.of(id), Math.max(0.5f, Math.min(2f, pitch)), volume));
	}
}
