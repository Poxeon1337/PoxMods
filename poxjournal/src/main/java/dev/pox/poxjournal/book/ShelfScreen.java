package dev.pox.poxjournal.book;

import dev.pox.poxjournal.Config;
import dev.pox.poxjournal.Store;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.RotationAxis;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * The shelf: one book per world / server standing side by side (only shown when there is more than one book). A click
 * takes a book out and opens it; another world's book can be read and written in, nothing is recorded into it.
 */
public class ShelfScreen extends Screen {
	private final Screen parent;
	private List<Store.Book> books;
	private int hover = -1;
	private long openedAt;

	public ShelfScreen(Screen parent) {
		super(Text.literal("PoxJournal shelf"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		books = Store.books();
		openedAt = System.currentTimeMillis();
	}

	private Theme theme() {
		return Theme.of(Config.get().theme);
	}

	/** Where book i stands: x, width, height (the shelf's top edge is the bottom of every book). */
	private float[] place(int i) {
		int n = books.size();
		float shelfW = Math.min(width - 40, n * 46f + 40);
		float x0 = (width - shelfW) / 2 + 20;
		float x = x0;
		for (int k = 0; k < i; k++) x += bookW(k) + 4;
		float bh = Math.min(height * 0.5f, 170) * (0.86f + 0.14f * ((books.get(i).key().hashCode() & 7) / 7f));
		return new float[] {x, bookW(i), bh};
	}

	private float bookW(int i) {
		int n = books.get(i).entries();
		float max = Math.min(52, (width - 80) / Math.max(1, books.size()) - 4);
		return Math.max(22, Math.min(max, 24 + n / 25f));
	}

	private float shelfY() {
		return height * 0.62f;
	}

	/** Each book its own leather colour (from its world). */
	private static int leather(String key) {
		int[] c = {0xFF7A4A28, 0xFF5E2A22, 0xFF3F4A2A, 0xFF2F3F55, 0xFF6B5530, 0xFF4A2F40, 0xFF5A3A1E, 0xFF34403E};
		return c[Math.floorMod(key.hashCode(), c.length)];
	}

	@Override
	public void renderBackground(DrawContext g, int mx, int my, float delta) {
		g.fill(0, 0, width, height, 0xCC0B0704);
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		renderBackground(g, mx, my, delta);
		Theme th = theme();
		float sy = shelfY();
		// the board the books stand on, and the wall behind
		Quad.rect(g, th.tex("shelf"), 0, sy - 6, width, 34, 0xFFFFFFFF);
		Quad.hshade(g, 0, sy + 28, width, 10, 0x88000000, 0x00000000);
		hover = -1;
		for (int i = 0; i < books.size(); i++) {
			float[] p = place(i);
			if (mx >= p[0] && mx < p[0] + p[1] && my >= sy - p[2] && my < sy) hover = i;
		}
		String current = currentKey();
		for (int i = 0; i < books.size(); i++) {
			Store.Book b = books.get(i);
			float[] p = place(i);
			float lift = i == hover ? 8 : 0;
			float x = p[0], w = p[1], h = p[2], y = sy - h - lift;
			Quad.rect(g, th.tex("spine"), x, y, w, h, leather(b.key()));
			Quad.hshade(g, x, y, 3, h, 0x66000000, 0x00000000);
			Quad.hshade(g, x + w - 3, y, 3, h, 0x00000000, 0x66000000);
			// the world's name, written down the spine in gold
			var m = g.getMatrices();
			m.push();
			m.translate(x + w / 2f + 4, y + 10, 0);
			m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(90));
			var st = th.small();
			Ink.draw(g, Ink.trim(b.name(), st, (int) (h - 24)), st, 0, 0, th.gold());
			m.pop();
			if (b.key().equals(current)) g.fill((int) x + 2, (int) (y + h - 9), (int) (x + w - 2), (int) (y + h - 6), th.gold());
		}
		// what is under the mouse
		var it = th.italic();
		String head = "Your journals";
		Ink.draw(g, head, th.title(), width / 2f - Ink.width(head, th.title()) * th.titleScale() / 2f, sy - Math.min(height * 0.5f, 170) - 40, 0xFFE8D8B4, th.titleScale());
		if (hover >= 0) {
			Store.Book b = books.get(hover);
			String l = b.name() + " · " + b.entries() + (b.entries() == 1 ? " entry" : " entries") + (b.last().isEmpty() ? "" : " · last " + b.last())
				+ (b.key().equals(current) ? " · this world" : "");
			Ink.draw(g, l, it, width / 2f - Ink.width(l, it) / 2f, sy + 40, 0xFFE8D8B4);
		} else {
			String l = "Take a book out to read it. Only the book of the world you are in writes itself.";
			Ink.draw(g, Ink.trim(l, it, width - 20), it, width / 2f - Math.min(width - 20, Ink.width(l, it)) / 2f, sy + 40, 0xFFB8A888);
		}
	}

	private static String currentKey() {
		return Store.readingOther() ? null : Store.key();
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (hover < 0 || System.currentTimeMillis() - openedAt < 150) return super.mouseClicked(mx, my, button);
		Store.Book b = books.get(hover);
		client.getSoundManager().play(net.minecraft.client.sound.PositionedSoundInstance.master(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.8f));
		if (!b.key().equals(Store.key()) || Store.readingOther()) Store.openOther(b.key());
		client.setScreen(new BookScreen(this, false, true));
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (key == GLFW.GLFW_KEY_ESCAPE) {
			close();
			return true;
		}
		return super.keyPressed(key, scan, mods);
	}

	@Override
	public void close() {
		client.setScreen(parent);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
