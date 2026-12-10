package dev.pox.poxjournal.book;

import dev.pox.poxjournal.Config;
import dev.pox.poxjournal.Entry;
import dev.pox.poxjournal.Kind;
import dev.pox.poxjournal.Recorder;
import dev.pox.poxjournal.Store;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * A quick note without opening the book: a slip at the bottom of the screen, type, Enter keeps it (with the place where
 * you stand), Esc throws it away. The game goes on behind it.
 */
public class QuickNote extends Screen {
	private final StringBuilder text = new StringBuilder();
	private long openedAt;

	public QuickNote() {
		super(Text.literal("PoxJournal quick note"));
	}

	@Override
	protected void init() {
		openedAt = System.currentTimeMillis();
	}

	@Override
	public void renderBackground(DrawContext g, int mx, int my, float delta) {
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		Theme th = Theme.of(Config.get().theme);
		var hand = th.hand();
		var it = th.italic();
		float w = Math.min(width - 20, 320), h = 44;
		float a = Math.min(1, (System.currentTimeMillis() - openedAt) / 150f);
		float x = (width - w) / 2f, y = height - h - 52 + (1 - a) * 12;
		Quad.rect(g, th.tex("slip"), x, y, w, h, Quad.alpha(0xFFFFFFFF, a));
		Ink.draw(g, "A quick note", it, x + 12, y + 6, Quad.alpha(th.faded(), a));
		String hint = "Enter keeps it · Esc throws it away";
		Ink.draw(g, hint, th.small(), x + w - 12 - Ink.width(hint, th.small()), y + 7, Quad.alpha(th.faded(), a * 0.8f));
		String t = text.toString();
		boolean caret = System.currentTimeMillis() / 500 % 2 == 0;
		// the end of a long line stays in view
		String shown = t;
		while (Ink.width(shown, hand) > w - 30 && shown.length() > 1) shown = shown.substring(1);
		Ink.draw(g, shown + (caret ? "|" : ""), hand, x + 12, y + 20, Quad.alpha(th.noteInk(""), a));
		Ink.underline(g, x + 12, y + 32, w - 24, Quad.alpha(th.faded(), a * 0.6f));
	}

	@Override
	public boolean charTyped(char c, int mods) {
		if (c >= ' ' && text.length() < 160) text.append(c);
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (key == GLFW.GLFW_KEY_ESCAPE) {
			close();
			return true;
		}
		if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
			keep();
			return true;
		}
		if (key == GLFW.GLFW_KEY_BACKSPACE && !text.isEmpty()) {
			if ((mods & GLFW.GLFW_MOD_CONTROL) != 0) {
				String s = text.toString().stripTrailing();
				int cut = s.lastIndexOf(' ');
				text.setLength(Math.max(0, cut));
			} else text.deleteCharAt(text.length() - 1);
			return true;
		}
		if (key == GLFW.GLFW_KEY_V && (mods & GLFW.GLFW_MOD_CONTROL) != 0) {
			String clip = client.keyboard.getClipboard().replace('\n', ' ');
			text.append(clip, 0, Math.min(clip.length(), 160 - text.length()));
			return true;
		}
		return true;
	}

	/** Bench: type and keep. */
	public void type(String s) {
		text.append(s);
	}

	public void keep() {
		String t = text.toString().trim();
		if (!t.isEmpty() && Store.loaded()) {
			Entry e = new Entry();
			e.kind = Kind.NOTE.name();
			e.manual = true;
			e.title = t;
			if (!Store.readingOther()) Recorder.at(e, client);
			Store.add(e);
			client.getSoundManager().play(net.minecraft.client.sound.PositionedSoundInstance.master(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.3f));
		}
		close();
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
