package dev.pox.poxjournal;

import dev.pox.poxjournal.book.Ink;
import dev.pox.poxjournal.book.Pages;
import dev.pox.poxjournal.book.Quad;
import dev.pox.poxjournal.book.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.RotationAxis;
import dev.pox.poxjournal.core.PoxHud;

import java.time.format.DateTimeFormatter;

/**
 * HUD note "new entry": a slip of the journal's paper with the entry in ink (the book's look, owner's exception from
 * PoxPanel), movable in the shared "Move HUD". Shows the newest entry for a few seconds; only fades in and out.
 */
public final class Hint {
	private Hint() {}

	public static final String PANEL = "poxjournal:hint";
	private static final long FADE = 300;

	private static Entry shown;
	private static long since;
	private static int more;

	public static void show(Entry e) {
		Config c = Config.get();
		if (!c.hint || e == null || e.manual) return;
		long now = System.currentTimeMillis();
		if (shown != null && now - since < c.hintSeconds * 1000L) more++;
		else more = 0;
		shown = e;
		since = now;
		if (c.hintSound) {
			MinecraftClient mc = MinecraftClient.getInstance();
			mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.0f, 0.6f));
		}
	}

	/** The entry on the note right now (null when none is shown). */
	public static Entry current() {
		if (shown == null || System.currentTimeMillis() - since > Config.get().hintSeconds * 1000L) return null;
		return shown;
	}

	public static void render(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.options.hudHidden || mc.player == null) return;
		Config c = Config.get();
		boolean editor = PoxHud.isEditorOpen();
		long now = System.currentTimeMillis(), life = c.hintSeconds * 1000L;
		Entry e = shown;
		if (e != null && now - since > life) e = shown = null;
		if (e == null && !editor) return;
		float a = 1f;
		if (e != null && c.hintFade) {
			long t = now - since;
			a = Math.min(1f, Math.min(t / (float) FADE, (life - t) / (float) FADE));
		}
		if (a <= 0.02f) return;
		Theme th = Theme.of(c.theme);
		String title = e == null ? "Slain by Zombie" : e.title;
		Kind kind = e == null ? Kind.DEATH : e.kind();
		String time = e == null ? "14:32" : e.local().format(DateTimeFormatter.ofPattern("HH:mm"));
		String lead = more > 0 ? "New (+" + more + ")" : "New in the journal";
		int w = 150, h = c.hintBig ? 40 : kind == Kind.PICTURE ? 36 : 28;
		int x = 2, y = g.getScaledWindowHeight() / 4;
		float alpha = a;
		PoxHud.draw(g, PANEL, "Journal: new entry", () -> {
			int fg = Quad.alpha(th.ink(), alpha), dim = Quad.alpha(th.faded(), alpha);
			var m = g.getMatrices();
			m.push();
			m.translate(x + w / 2f, y + h / 2f, 0);
			m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-1f));
			m.translate(-w / 2f, -h / 2f, 0);
			Quad.rect(g, th.tex("slip"), 0, 0, w, h, Quad.alpha(0xFFFFFFFF, alpha));
			Ink.draw(g, lead + (c.hintBig ? "" : ":"), th.italic(), 8, 5, dim);
			if (c.hintBig) Ink.draw(g, time, th.italic(), w - 8 - Ink.width(time, th.italic()), 5, dim);
			float ly = c.hintBig ? 17 : 15;
			Pages.symbol(g, th, symbolOf(kind), 8, ly, 7, Quad.alpha(Pages.ink(kind), alpha));
			Ink.draw(g, Ink.trim(title, th.body(), w - 28), th.body(), 18, ly, fg);
			if (c.hintBig || kind == Kind.PICTURE) {
				String key = PoxJournal.openKey.getBoundKeyLocalizedText().getString();
				Ink.draw(g, "[" + key + "] " + (kind == Kind.PICTURE ? "write a caption" : "open the journal"), th.small(), 8, c.hintBig ? 28 : 25, dim);
			}
			m.pop();
		});
	}

	public static final String LOST = "poxjournal:lost";

	/** After a death (world without keep-inventory): where the things lie and how long until they are gone. */
	public static void renderLost(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.options.hudHidden || mc.player == null) return;
		boolean editor = PoxHud.isEditorOpen();
		int left = Track.lostSecondsLeft();
		if (left < 0 && !editor) return;
		Theme th = Theme.of(Config.get().theme);
		String where = left < 0 ? "Your things: 120 64 -310" : "Your things: " + Track.lostX + " " + Track.lostY + " " + Track.lostZ;
		int s = Math.max(0, left);
		String time = left < 0 ? "4:12 left" : (s / 60) + ":" + String.format("%02d", s % 60) + " left";
		String dist = "";
		if (left >= 0 && Track.lostDim != null && Track.lostDim.equals(mc.world.getRegistryKey().getValue().toString())) {
			double dx = Track.lostX + 0.5 - mc.player.getX(), dz = Track.lostZ + 0.5 - mc.player.getZ();
			dist = Math.round(Math.sqrt(dx * dx + dz * dz)) + " blocks away";
		}
		int w = 150, h = 30;
		int x = 2, y = g.getScaledWindowHeight() / 4 + 46;
		String fd = dist;
		PoxHud.draw(g, LOST, "Journal: lost things", () -> {
			var m = g.getMatrices();
			m.push();
			m.translate(x + w / 2f, y + h / 2f, 0);
			m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(0.8f));
			m.translate(-w / 2f, -h / 2f, 0);
			Quad.rect(g, th.tex("slip"), 0, 0, w, h, 0xFFFFFFFF);
			Pages.symbol(g, th, "death", 8, 6, 7, Pages.ink(Kind.DEATH));
			Ink.draw(g, Ink.trim(where, th.body(), w - 28), th.body(), 18, 5, th.ink());
			Ink.draw(g, time, th.italic(), 18, 16, s < 60 && left >= 0 ? th.redInk() : th.faded());
			if (!fd.isEmpty()) Ink.draw(g, fd, th.small(), w - 8 - Ink.width(fd, th.small()), 17, th.faded());
			m.pop();
		});
	}

	private static String symbolOf(Kind k) {
		return switch (k) {
			case DEATH -> "death";
			case FIND -> "find";
			case PLACE -> "place";
			case POKEMON -> "pokemon";
			case BUILD -> "build";
			case PICTURE -> "picture";
			case ADVANCEMENT -> "advancement";
			case NOTE -> "note";
		};
	}
}
